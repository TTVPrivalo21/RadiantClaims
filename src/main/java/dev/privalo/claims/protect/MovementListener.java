package dev.privalo.claims.protect;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimFlag;
import dev.privalo.claims.util.Fx;
import dev.privalo.claims.util.Locs;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Entering and leaving claims: banned players are pushed back softly towards the outside, and the
 * entry-greeting / entry-farewell flags show a title or action bar.
 */
public final class MovementListener implements Listener {

    private final RadiantClaims plugin;
    private final Map<UUID, Integer> current = new HashMap<>();
    private final Map<UUID, Long> lastBanMessage = new HashMap<>();

    public MovementListener(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()
                && from.getWorld().equals(to.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        Claim target = plugin.claims().at(to);
        if (target != null && target.isBanned(player.getUniqueId()) && !plugin.claims().bypassing(player)) {
            Claim origin = plugin.claims().at(from);
            if (origin == target) {
                // already inside (banned while there, or joined inside): send them out
                eject(player, target);
                return;
            }
            Location back = from.clone();
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            event.setTo(back);
            Vector push = new Vector(from.getX() - target.box().centerX(), 0, from.getZ() - target.box().centerZ());
            if (push.lengthSquared() > 0.0001) {
                double strength = plugin.getConfig().getDouble("bans.push-strength", 0.6);
                player.setVelocity(push.normalize().multiply(strength).setY(0.25));
            }
            banMessage(player, target);
            return;
        }
        update(player, target);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        Claim target = plugin.claims().at(event.getTo());
        if (target != null && target.isBanned(player.getUniqueId()) && !plugin.claims().bypassing(player)
                && plugin.claims().at(event.getFrom()) != target) {
            event.setCancelled(true);
            banMessage(player, target);
            return;
        }
        update(player, target);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Claim claim = plugin.claims().at(player.getLocation());
        if (claim != null && claim.isBanned(player.getUniqueId()) && !plugin.claims().bypassing(player)) {
            eject(player, claim);
            return;
        }
        current.put(player.getUniqueId(), claim == null ? 0 : claim.id());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        current.remove(event.getPlayer().getUniqueId());
        lastBanMessage.remove(event.getPlayer().getUniqueId());
    }

    private void banMessage(Player player, Claim claim) {
        long now = System.currentTimeMillis();
        Long last = lastBanMessage.get(player.getUniqueId());
        if (last == null || now - last > 2000) {
            lastBanMessage.put(player.getUniqueId(), now);
            plugin.msg().sendBar(player, "banned-enter", "name", claim.name());
            Fx.sound(player, plugin.getConfig().getString("sounds.denied", ""));
        }
    }

    /** Moves the player just outside the claim (kick of a visitor, banned player inside). */
    public void eject(Player player, Claim claim) {
        Location outside = outside(player.getLocation(), claim);
        if (outside == null) {
            World world = player.getWorld();
            outside = world.getSpawnLocation();
        }
        player.teleportAsync(outside);
        current.put(player.getUniqueId(), 0);
        plugin.msg().send(player, "ejected", "name", claim.name());
    }

    /** First standing spot outside the claim walking away from its center. */
    public Location outside(Location location, Claim claim) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        Vector direction = new Vector(location.getX() - claim.box().centerX(), 0, location.getZ() - claim.box().centerZ());
        if (direction.lengthSquared() < 0.0001) {
            direction = new Vector(1, 0, 0);
        }
        direction.normalize();
        int limit = Math.max(claim.box().sizeX(), claim.box().sizeZ()) + 32;
        for (int step = 1; step <= limit; step++) {
            int x = (int) Math.floor(location.getX() + direction.getX() * step);
            int z = (int) Math.floor(location.getZ() + direction.getZ() * step);
            if (plugin.claims().at(world.getName(), x, location.getBlockY(), z) == null
                    && plugin.claims().at(world.getName(), x, world.getHighestBlockYAt(x, z) + 1, z) == null) {
                Location spot = Locs.surface(world, x, z, location);
                spot.setYaw(location.getYaw());
                return spot;
            }
        }
        return null;
    }

    private void update(Player player, Claim target) {
        int id = target == null ? 0 : target.id();
        Integer previous = current.put(player.getUniqueId(), id);
        if (previous == null || previous == id) {
            return;
        }
        if (previous != 0) {
            Claim left = plugin.claims().byId(previous);
            if (left != null && plugin.flags().value(left, ClaimFlag.ENTRY_FAREWELL)) {
                announce(player, left, "farewell");
            }
        }
        if (target != null && plugin.flags().value(target, ClaimFlag.ENTRY_GREETING)) {
            announce(player, target, "greeting");
        }
    }

    private void announce(Player player, Claim claim, String kind) {
        String[] kv = {"name", Text.escape(claim.name()), "owner", claim.ownerName(), "id", String.valueOf(claim.id())};
        String mode = plugin.getConfig().getString("entry.mode", "TITLE").toUpperCase(Locale.ROOT);
        String title = Messages.apply(plugin.getConfig().getString("entry." + kind + ".title", ""), kv);
        String subtitle = Messages.apply(plugin.getConfig().getString("entry." + kind + ".subtitle", ""), kv);
        String bar = Messages.apply(plugin.getConfig().getString("entry." + kind + ".actionbar", ""), kv);
        if (mode.equals("TITLE") || mode.equals("BOTH")) {
            player.showTitle(Title.title(Text.parse(title), Text.parse(subtitle),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1800), Duration.ofMillis(500))));
        }
        if (mode.equals("ACTIONBAR") || mode.equals("BOTH")) {
            player.sendActionBar(Text.parse(bar));
        }
        Fx.sound(player, plugin.getConfig().getString("entry." + kind + ".sound", ""));
    }
}

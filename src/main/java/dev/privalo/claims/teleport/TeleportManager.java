package dev.privalo.claims.teleport;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimType;
import dev.privalo.claims.util.Durations;
import dev.privalo.claims.util.Fx;
import dev.privalo.claims.util.Locs;
import dev.privalo.claims.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Claim teleports with warmup (cancelled when moving, taking damage or entering combat via RadiantPvP)
 * and a cooldown. Admins with radiantclaims.admin skip warmup and cooldown when teleport.admin-instant is true.
 */
public final class TeleportManager implements Listener {

    private record Pending(BukkitTask task, Location origin) {
    }

    private final RadiantClaims plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public TeleportManager(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    /** Safe spot of a claim: its home, otherwise on top of the protection block, otherwise the surface. */
    public Location target(Claim claim) {
        Location home = Locs.parse(claim.home());
        if (home != null) {
            return home;
        }
        World world = Bukkit.getWorld(claim.world());
        if (world == null) {
            return null;
        }
        if (claim.type() == ClaimType.BLOCK) {
            Location above = new Location(world, claim.protectorX() + 0.5, claim.protectorY() + 1, claim.protectorZ() + 0.5);
            if (Locs.safe(above)) {
                return above;
            }
            return Locs.surface(world, claim.protectorX() + 1, claim.protectorZ(), null);
        }
        return Locs.surface(world, claim.protectorX(), claim.protectorZ(), null);
    }

    public void teleport(Player player, Claim claim) {
        Location target = target(claim);
        if (target == null) {
            plugin.msg().send(player, "world-not-loaded", "world", claim.world());
            return;
        }
        boolean admin = player.hasPermission("radiantclaims.admin") && plugin.getConfig().getBoolean("teleport.admin-instant", true);
        if (!admin) {
            if (plugin.pvp().inCombat(player) && plugin.getConfig().getBoolean("teleport.block-in-combat", true)) {
                plugin.msg().send(player, "teleport-in-combat");
                return;
            }
            long now = System.currentTimeMillis();
            Long until = cooldowns.get(player.getUniqueId());
            if (until != null && until > now) {
                plugin.msg().send(player, "teleport-cooldown", "time", Text.time((until - now + 999) / 1000));
                return;
            }
        }
        cancel(player, null);
        long warmup = admin ? 0 : Durations.seconds(plugin.getConfig().getString("teleport.warmup", "5s"), 5);
        if (warmup <= 0) {
            complete(player, target, claim, admin);
            return;
        }
        plugin.msg().send(player, "teleport-warmup", "name", claim.name(), "time", String.valueOf(warmup));
        Fx.sound(player, plugin.getConfig().getString("sounds.teleport-warmup", ""));
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pending.remove(player.getUniqueId());
            if (!player.isOnline()) {
                return;
            }
            if (plugin.pvp().inCombat(player) && plugin.getConfig().getBoolean("teleport.block-in-combat", true)) {
                plugin.msg().send(player, "teleport-in-combat");
                return;
            }
            complete(player, target, claim, false);
        }, warmup * 20L);
        pending.put(player.getUniqueId(), new Pending(task, player.getLocation()));
    }

    private void complete(Player player, Location target, Claim claim, boolean admin) {
        if (claim.isBanned(player.getUniqueId()) && !plugin.claims().bypassing(player)) {
            plugin.msg().send(player, "banned-enter", "name", claim.name());
            return;
        }
        player.teleportAsync(target).thenAccept(success -> {
            if (!success) {
                plugin.msg().send(player, "teleport-failed");
                return;
            }
            plugin.msg().send(player, "teleported", "name", claim.name());
            Fx.sound(player, plugin.getConfig().getString("sounds.teleport", ""));
        });
        if (!admin) {
            long cooldown = Durations.seconds(plugin.getConfig().getString("teleport.cooldown", "30s"), 30);
            if (cooldown > 0) {
                cooldowns.put(player.getUniqueId(), System.currentTimeMillis() + cooldown * 1000L);
            }
        }
    }

    /** Cancels a pending warmup; {@code reason} is the message key sent (null: silent). */
    public void cancel(Player player, String reason) {
        Pending p = pending.remove(player.getUniqueId());
        if (p != null) {
            p.task().cancel();
            if (reason != null) {
                plugin.msg().send(player, reason);
                Fx.sound(player, plugin.getConfig().getString("sounds.denied", ""));
            }
        }
    }

    public void cancelAll() {
        for (Pending p : pending.values()) {
            p.task().cancel();
        }
        pending.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Pending p = pending.get(event.getPlayer().getUniqueId());
        if (p == null || !plugin.getConfig().getBoolean("teleport.cancel-on-move", true)) {
            return;
        }
        Location to = event.getTo();
        if (!to.getWorld().equals(p.origin().getWorld()) || to.distanceSquared(p.origin()) > 0.25) {
            cancel(event.getPlayer(), "teleport-cancelled-move");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && pending.containsKey(player.getUniqueId())
                && plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) {
            cancel(player, "teleport-cancelled-damage");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer(), null);
        long now = System.currentTimeMillis();
        cooldowns.values().removeIf(until -> until <= now);
    }
}

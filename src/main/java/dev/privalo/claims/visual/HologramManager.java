package dev.privalo.claims.visual;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimType;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Optional TextDisplay above each protection block. Displays are not persistent (never saved with the chunk):
 * they are spawned when the chunk loads and removed when it unloads, so a crash never leaves stray holograms.
 */
public final class HologramManager implements Listener {

    private final RadiantClaims plugin;
    private final Map<Integer, UUID> displays = new HashMap<>();

    public HologramManager(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("holograms.enabled", true);
    }

    /** Spawns holograms for every claim in currently loaded chunks (enable / reload). */
    public void spawnAll() {
        removeAll();
        for (Claim claim : plugin.claims().all()) {
            refresh(claim);
        }
    }

    public void removeAll() {
        for (UUID uuid : new ArrayList<>(displays.values())) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) {
                entity.remove();
            }
        }
        displays.clear();
    }

    /** Re-creates the hologram of a claim (or removes it when hidden/disabled/unloaded). */
    public void refresh(Claim claim) {
        remove(claim);
        if (!enabled() || !claim.hologram() || claim.type() != ClaimType.BLOCK) {
            return;
        }
        World world = Bukkit.getWorld(claim.world());
        if (world == null || !world.isChunkLoaded(claim.protectorX() >> 4, claim.protectorZ() >> 4)) {
            return;
        }
        double offset = plugin.getConfig().getDouble("holograms.height", 1.6);
        Location location = new Location(world, claim.protectorX() + 0.5, claim.protectorY() + offset, claim.protectorZ() + 0.5);
        String text = String.join("\n", plugin.getConfig().getStringList("holograms.lines"));
        String rendered = Messages.apply(text, "name", Text.escape(claim.name()), "owner", claim.ownerName(),
                "id", String.valueOf(claim.id()), "tier", plugin.menus().items().tierLabel(claim),
                "members", String.valueOf(claim.members().size()));
        TextDisplay display = world.spawn(location, TextDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.text(Text.parse(rendered));
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setShadowed(true);
            entity.setSeeThrough(false);
            entity.setBackgroundColor(Color.fromARGB(plugin.getConfig().getInt("holograms.background-alpha", 96), 4, 47, 46));
            entity.setViewRange((float) plugin.getConfig().getDouble("holograms.view-range", 0.5));
        });
        displays.put(claim.id(), display.getUniqueId());
    }

    public void remove(Claim claim) {
        UUID uuid = displays.remove(claim.id());
        if (uuid != null) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) {
                entity.remove();
            }
        }
    }

    private List<Claim> protectorsIn(Chunk chunk) {
        List<Claim> list = new ArrayList<>();
        String world = chunk.getWorld().getName();
        for (Claim claim : plugin.claims().inChunk(world, chunk.getX(), chunk.getZ())) {
            if (claim.type() == ClaimType.BLOCK && claim.protectorX() >> 4 == chunk.getX() && claim.protectorZ() >> 4 == chunk.getZ()) {
                list.add(claim);
            }
        }
        return list;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!enabled()) {
            return;
        }
        Chunk chunk = event.getChunk();
        for (Claim claim : protectorsIn(chunk)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.claims().byId(claim.id()) == claim) {
                    refresh(claim);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        for (Claim claim : protectorsIn(event.getChunk())) {
            remove(claim);
        }
    }
}

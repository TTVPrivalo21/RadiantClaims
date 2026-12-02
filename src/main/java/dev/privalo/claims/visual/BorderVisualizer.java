package dev.privalo.claims.visual;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Box;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimType;
import dev.privalo.claims.util.Durations;
import dev.privalo.claims.util.Fx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /claim view: draws the claim border with emerald dust (only the viewer sees it) and optional glowing
 * BlockDisplay markers on the corners, hidden from everyone else and removed after visual.duration.
 */
public final class BorderVisualizer implements Listener {

    /** Edge between two horizontal points (block-edge coordinates). */
    private record Segment(double x1, double z1, double x2, double z2) {
    }

    private record Session(int claimId, BukkitTask task, List<UUID> displays) {
    }

    private final RadiantClaims plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public BorderVisualizer(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public void show(Player player, Claim claim) {
        stop(player);
        World world = Bukkit.getWorld(claim.world());
        if (world == null || !world.equals(player.getWorld())) {
            plugin.msg().send(player, "view-other-world", "world", claim.world());
            return;
        }
        List<Segment> segments = segments(claim);
        long duration = Math.max(1, Durations.seconds(plugin.getConfig().getString("visual.duration", "15s"), 15));
        int interval = Math.max(2, plugin.getConfig().getInt("visual.interval-ticks", 10));
        List<UUID> displays = plugin.getConfig().getBoolean("visual.block-display", true)
                ? spawnCorners(player, world, claim, segments) : new ArrayList<>();
        boolean particles = plugin.getConfig().getBoolean("visual.particles", true);
        Color color = Fx.color(plugin.getConfig().getString("visual.color", "#10B981"));
        Color pillar = Fx.color(plugin.getConfig().getString("visual.corner-color", "#A7F3D0"));
        long end = System.currentTimeMillis() + duration * 1000L;
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || System.currentTimeMillis() > end || !player.getWorld().equals(world)) {
                stop(player);
                return;
            }
            if (particles) {
                draw(player, claim, segments, color, pillar);
            }
        }, 0L, interval);
        sessions.put(player.getUniqueId(), new Session(claim.id(), task, displays));
        plugin.msg().send(player, "view-shown", "name", claim.name(), "time", String.valueOf(duration));
    }

    private List<Segment> segments(Claim claim) {
        List<Segment> list = new ArrayList<>();
        if (claim.type() == ClaimType.BLOCK) {
            Box b = claim.box();
            double x1 = b.minX();
            double x2 = b.maxX() + 1;
            double z1 = b.minZ();
            double z2 = b.maxZ() + 1;
            list.add(new Segment(x1, z1, x2, z1));
            list.add(new Segment(x2, z1, x2, z2));
            list.add(new Segment(x2, z2, x1, z2));
            list.add(new Segment(x1, z2, x1, z1));
            return list;
        }
        Set<Long> chunks = claim.chunks();
        for (long key : chunks) {
            int cx = Box.keyX(key);
            int cz = Box.keyZ(key);
            double x1 = cx << 4;
            double z1 = cz << 4;
            double x2 = x1 + 16;
            double z2 = z1 + 16;
            if (!chunks.contains(Box.chunkKey(cx, cz - 1))) {
                list.add(new Segment(x1, z1, x2, z1));
            }
            if (!chunks.contains(Box.chunkKey(cx + 1, cz))) {
                list.add(new Segment(x2, z1, x2, z2));
            }
            if (!chunks.contains(Box.chunkKey(cx, cz + 1))) {
                list.add(new Segment(x1, z2, x2, z2));
            }
            if (!chunks.contains(Box.chunkKey(cx - 1, cz))) {
                list.add(new Segment(x1, z1, x1, z2));
            }
        }
        return list;
    }

    private void draw(Player player, Claim claim, List<Segment> segments, Color color, Color pillar) {
        Location eye = player.getLocation();
        double maxDistance = plugin.getConfig().getDouble("visual.max-distance", 48);
        double maxSq = maxDistance * maxDistance;
        double step = Math.max(0.25, plugin.getConfig().getDouble("visual.step", 1.0));
        Box box = claim.box();
        double y = Math.max(box.minY(), Math.min(box.maxY() + 1, eye.getY() + 0.3));
        for (Segment s : segments) {
            double dx = s.x2() - s.x1();
            double dz = s.z2() - s.z1();
            double length = Math.sqrt(dx * dx + dz * dz);
            int points = Math.max(1, (int) Math.ceil(length / step));
            for (int i = 0; i <= points; i++) {
                double x = s.x1() + dx * i / points;
                double z = s.z1() + dz * i / points;
                double ox = x - eye.getX();
                double oz = z - eye.getZ();
                if (ox * ox + oz * oz > maxSq) {
                    continue;
                }
                Fx.dust(player, x, y, z, color, 1.2f);
                Fx.dust(player, x, y + 1.5, z, color, 0.9f);
            }
            double ox = s.x1() - eye.getX();
            double oz = s.z1() - eye.getZ();
            if (ox * ox + oz * oz <= maxSq) {
                for (double h = -2; h <= 4; h += 0.5) {
                    double py = y + h;
                    if (py >= box.minY() && py <= box.maxY() + 1) {
                        Fx.dust(player, s.x1(), py, s.z1(), pillar, 1.4f);
                    }
                }
            }
        }
    }

    private List<UUID> spawnCorners(Player player, World world, Claim claim, List<Segment> segments) {
        Set<Long> corners = new LinkedHashSet<>();
        for (Segment s : segments) {
            corners.add(Box.chunkKey((int) Math.floor(s.x1()), (int) Math.floor(s.z1())));
            corners.add(Box.chunkKey((int) Math.floor(s.x2()), (int) Math.floor(s.z2())));
        }
        int max = Math.max(0, plugin.getConfig().getInt("visual.max-displays", 48));
        Material material = Material.matchMaterial(plugin.getConfig().getString("visual.corner-block", "LIME_STAINED_GLASS"));
        if (material == null || !material.isBlock()) {
            material = Material.LIME_STAINED_GLASS;
        }
        Color glow = Fx.color(plugin.getConfig().getString("visual.color", "#10B981"));
        List<UUID> spawned = new ArrayList<>();
        Box box = claim.box();
        for (long corner : corners) {
            if (spawned.size() >= max) {
                break;
            }
            int x = Box.keyX(corner);
            int z = Box.keyZ(corner);
            // corners on the max edges sit one block outside the box: step back inside
            int bx = x > box.maxX() ? x - 1 : x;
            int bz = z > box.maxZ() ? z - 1 : z;
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                continue;
            }
            int y = Math.max(box.minY(), Math.min(box.maxY(), world.getHighestBlockYAt(bx, bz) + 1));
            var data = material.createBlockData();
            BlockDisplay display = world.spawn(new Location(world, bx, y, bz), BlockDisplay.class, entity -> {
                entity.setPersistent(false);
                entity.setVisibleByDefault(false);
                entity.setBlock(data);
                entity.setGlowing(true);
                entity.setGlowColorOverride(glow);
            });
            player.showEntity(plugin, display);
            spawned.add(display.getUniqueId());
        }
        return spawned;
    }

    public void stop(Player player) {
        Session session = sessions.remove(player.getUniqueId());
        if (session != null) {
            end(session);
        }
    }

    private static void end(Session session) {
        session.task().cancel();
        for (UUID uuid : session.displays()) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) {
                entity.remove();
            }
        }
    }

    /** Stops every view of a removed claim. */
    public void forget(Claim claim) {
        sessions.values().removeIf(session -> {
            if (session.claimId() == claim.id()) {
                end(session);
                return true;
            }
            return false;
        });
    }

    public void stopAll() {
        for (Session session : sessions.values()) {
            end(session);
        }
        sessions.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer());
    }
}

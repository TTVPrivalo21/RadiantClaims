package dev.privalo.claims.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.Locale;

/** Location ⇄ "world;x;y;z;yaw;pitch" and small helpers. */
public final class Locs {

    private Locs() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    public static String serialize(Location location) {
        if (location == null || location.getWorld() == null) {
            return "";
        }
        return String.format(Locale.ROOT, "%s;%.2f;%.2f;%.2f;%.1f;%.1f", location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
    }

    /** Null when empty, malformed or the world is not loaded. */
    public static Location parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String[] parts = text.split(";");
        if (parts.length < 4) {
            return null;
        }
        World world = Bukkit.getWorld(parts[0]);
        if (world == null) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[1]);
            double y = Double.parseDouble(parts[2]);
            double z = Double.parseDouble(parts[3]);
            float yaw = parts.length > 4 ? Float.parseFloat(parts[4]) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5]) : 0f;
            return new Location(world, x, y, z, yaw, pitch);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** Standing spot on top of the highest block at x/z (keeps the looking direction of {@code facing}). */
    public static Location surface(World world, int x, int z, Location facing) {
        int y = world.getHighestBlockYAt(x, z) + 1;
        Location location = new Location(world, x + 0.5, y, z + 0.5);
        if (facing != null) {
            location.setYaw(facing.getYaw());
            location.setPitch(facing.getPitch());
        }
        return location;
    }

    /** True when a player fits (two passable blocks) and the block below is solid. */
    public static boolean safe(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return false;
        }
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        return world.getBlockAt(x, y, z).isPassable() && world.getBlockAt(x, y + 1, z).isPassable()
                && world.getBlockAt(x, y - 1, z).getType().isSolid();
    }
}

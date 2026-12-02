package dev.privalo.claims.claim;

import org.bukkit.Material;
import org.bukkit.World;

import java.util.List;

/** A protection block tier from blocks.yml → tiers.&lt;key&gt;. */
public record Tier(String key, int order, Material material, String name, List<String> lore,
                   int radiusX, int radiusZ, boolean fullHeight, int heightUp, int heightDown,
                   double price, double upgradePrice, String permission, int maxPerPlayer,
                   long placeCooldownSeconds, boolean glow) {

    /** Box protected by this tier around a protection block at x/y/z. */
    public Box boxAt(World world, int x, int y, int z) {
        int min = world.getMinHeight();
        int max = world.getMaxHeight() - 1;
        int minY = fullHeight ? min : Math.max(min, y - heightDown);
        int maxY = fullHeight ? max : Math.min(max, y + heightUp);
        return new Box(x - radiusX, minY, z - radiusZ, x + radiusX, maxY, z + radiusZ);
    }

    public int sizeX() {
        return radiusX * 2 + 1;
    }

    public int sizeZ() {
        return radiusZ * 2 + 1;
    }

    /** Height in blocks, or -1 for bedrock-to-sky. */
    public int sizeY() {
        return fullHeight ? -1 : heightUp + heightDown + 1;
    }

    public boolean hasPermission() {
        return permission != null && !permission.isBlank();
    }
}

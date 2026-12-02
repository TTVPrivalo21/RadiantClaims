package dev.privalo.claims.hook;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Box;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Optional WorldGuard check through reflection (no compile-time dependency): a claim box may not overlap a
 * protected region. Equivalent to
 * {@code container.get(adapt(world)).getApplicableRegions(new ProtectedCuboidRegion(id, min, max))}.
 */
public final class WorldGuardHook {

    private final RadiantClaims plugin;
    private Object container;
    private Method adaptWorld;
    private Method getManager;
    private Method blockVector;
    private Constructor<?> cuboid;
    private Method applicable;
    private Method regionId;
    private final Set<String> ignored = new HashSet<>();

    public WorldGuardHook(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        container = null;
        ignored.clear();
        for (String id : plugin.getConfig().getStringList("worldguard.ignored-regions")) {
            ignored.add(id.toLowerCase(Locale.ROOT));
        }
        ignored.add("__global__");
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (worldGuard == null || !worldGuard.isEnabled()) {
            return;
        }
        try {
            ClassLoader loader = worldGuard.getClass().getClassLoader();
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard", true, loader);
            Class<?> platformClass = Class.forName("com.sk89q.worldguard.internal.platform.WorldGuardPlatform", true, loader);
            Class<?> containerClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionContainer", true, loader);
            Class<?> weWorld = Class.forName("com.sk89q.worldedit.world.World", true, loader);
            Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, loader);
            Class<?> vector = Class.forName("com.sk89q.worldedit.math.BlockVector3", true, loader);
            Class<?> regionClass = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion", true, loader);
            Class<?> cuboidClass = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion", true, loader);
            Class<?> managerClass = Class.forName("com.sk89q.worldguard.protection.managers.RegionManager", true, loader);

            Object instance = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(instance);
            container = platformClass.getMethod("getRegionContainer").invoke(platform);
            getManager = containerClass.getMethod("get", weWorld);
            adaptWorld = adapter.getMethod("adapt", World.class);
            blockVector = vector.getMethod("at", int.class, int.class, int.class);
            cuboid = cuboidClass.getConstructor(String.class, vector, vector);
            applicable = managerClass.getMethod("getApplicableRegions", regionClass);
            regionId = regionClass.getMethod("getId");
            plugin.getLogger().info("WorldGuard detectado: los terrenos no podrán solaparse con sus regiones.");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            plugin.getLogger().warning("No se pudo enlazar con WorldGuard (" + ex.getClass().getSimpleName() + "); se ignoran sus regiones.");
            container = null;
        }
    }

    public boolean available() {
        return container != null;
    }

    /** True when the box overlaps a WorldGuard region that is not ignored (and the check is enabled). */
    public boolean blocks(World world, Box box) {
        if (container == null || !plugin.getConfig().getBoolean("worldguard.prevent-overlap", true)) {
            return false;
        }
        try {
            Object manager = getManager.invoke(container, adaptWorld.invoke(null, world));
            if (manager == null) {
                return false;
            }
            Object min = blockVector.invoke(null, box.minX(), box.minY(), box.minZ());
            Object max = blockVector.invoke(null, box.maxX(), box.maxY(), box.maxZ());
            Object probe = cuboid.newInstance("radiantclaims_probe", min, max);
            Object set = applicable.invoke(manager, probe);
            if (set instanceof Iterable<?> regions) {
                for (Object region : regions) {
                    Object id = regionId.invoke(region);
                    if (id != null && !ignored.contains(String.valueOf(id).toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().fine("WorldGuard: no se pudo comprobar la región (" + ex.getClass().getSimpleName() + ").");
            return false;
        }
    }
}

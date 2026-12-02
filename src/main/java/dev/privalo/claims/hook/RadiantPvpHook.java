package dev.privalo.claims.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Soft detection of RadiantPvP (reflection, no dependency): {@code RadiantPvP#combat().isTagged(Player)} is used to
 * block claim teleports while in combat. The pvp flag itself is enforced by the protection listener before
 * RadiantPvP's combat tag listener runs.
 */
public final class RadiantPvpHook {

    private Plugin pvp;
    private Method combat;
    private Method isTagged;

    public void setup(Logger logger) {
        pvp = null;
        Plugin found = Bukkit.getPluginManager().getPlugin("RadiantPvP");
        if (found == null || !found.isEnabled()) {
            return;
        }
        try {
            combat = found.getClass().getMethod("combat");
            Object manager = combat.invoke(found);
            if (manager == null) {
                return;
            }
            isTagged = manager.getClass().getMethod("isTagged", Player.class);
            pvp = found;
            logger.info("RadiantPvP detectado: se respeta su etiqueta de combate en los teletransportes.");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            logger.warning("RadiantPvP encontrado pero su API no es compatible (" + ex.getClass().getSimpleName() + ").");
            pvp = null;
        }
    }

    public boolean available() {
        return pvp != null && pvp.isEnabled();
    }

    public boolean inCombat(Player player) {
        if (!available()) {
            return false;
        }
        try {
            Object manager = combat.invoke(pvp);
            Object result = manager == null ? null : isTagged.invoke(manager, player);
            return result instanceof Boolean tagged && tagged;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }
}

package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimManager;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.util.Fx;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Admin actions shared by /claim admin and the admin GUIs. */
public final class AdminActions {

    private AdminActions() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    public static void toggleBypass(RadiantClaims plugin, Player player) {
        if (!player.hasPermission("radiantclaims.bypass")) {
            plugin.msg().send(player, "no-permission");
            return;
        }
        boolean on = plugin.claims().toggleBypass(player);
        plugin.msg().send(player, on ? "bypass-on" : "bypass-off");
        Fx.sound(player, plugin.getConfig().getString("sounds.success", ""));
    }

    public static void reload(RadiantClaims plugin, CommandSender sender) {
        long ms = plugin.reloadAll();
        plugin.msg().send(sender, "reloaded", "ms", String.valueOf(ms), "tiers", String.valueOf(plugin.tiers().all().size()));
    }

    /** Gives protection blocks of a tier (stacks of 64, the rest dropped at the feet). */
    public static void give(RadiantClaims plugin, CommandSender sender, Player target, Tier tier, int amount) {
        int left = Math.max(1, Math.min(2304, amount));
        int given = left;
        while (left > 0) {
            int stack = Math.min(64, left);
            ClaimManager.give(target, plugin.tiers().item(tier, stack));
            left -= stack;
        }
        plugin.msg().send(sender, "admin-given", "player", target.getName(), "amount", String.valueOf(given), "tier", tier.key());
        if (!sender.equals(target)) {
            plugin.msg().send(target, "admin-received", "amount", String.valueOf(given), "tier", tier.key());
        }
        Fx.sound(target, plugin.getConfig().getString("sounds.purchase", ""));
    }

    /** Force-deletes a claim from the admin tools (the block returns to the owner when configured). */
    public static void forceDelete(RadiantClaims plugin, CommandSender sender, Claim claim) {
        boolean giveBack = plugin.getConfig().getBoolean("admin.force-delete-returns-block", true);
        plugin.claims().delete(claim, giveBack ? ClaimManager.Drop.PENDING : ClaimManager.Drop.DESTROY, null);
        plugin.msg().send(sender, "admin-deleted", "id", String.valueOf(claim.id()), "name", claim.name(), "owner", claim.ownerName());
        plugin.getLogger().info("[Admin] " + sender.getName() + " eliminó a la fuerza el terreno #" + claim.id() + " '"
                + claim.name() + "' de " + claim.ownerName() + (giveBack ? " (bloque devuelto)." : "."));
    }
}

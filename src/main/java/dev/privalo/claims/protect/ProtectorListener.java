package dev.privalo.claims.protect;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimManager;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.gui.ClaimMenu;
import dev.privalo.claims.util.Fx;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Protection blocks: placing one creates the claim (or is cancelled with the reason), the block itself can
 * never be broken (sneak-breaking by the owner collects it when allowed), right-clicking it opens the claim
 * menu, and protection items cannot be crafted with or burnt as fuel.
 */
public final class ProtectorListener implements Listener {

    private final RadiantClaims plugin;

    public ProtectorListener(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Tier tier = plugin.tiers().tierOf(event.getItemInHand());
        if (tier == null) {
            if (plugin.tiers().isProtectionItem(event.getItemInHand())) {
                event.setCancelled(true);
                plugin.msg().send(event.getPlayer(), "unknown-protection-item");
            }
            return;
        }
        if (plugin.claims().createBlockClaim(event.getPlayer(), tier, event.getBlockPlaced()) == null) {
            event.setCancelled(true);
            Fx.sound(event.getPlayer(), plugin.getConfig().getString("sounds.denied", ""));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Claim claim = plugin.claims().protectorAt(block);
        if (claim == null) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.isSneaking() && plugin.getConfig().getBoolean("claims.sneak-break-collects", true)
                && plugin.claims().role(player, claim) == ClaimRole.OWNER) {
            plugin.claims().delete(claim, ClaimManager.Drop.GIVE, player);
            plugin.msg().send(player, "claim-collected", "name", claim.name());
            Fx.sound(player, plugin.getConfig().getString("sounds.claim-removed", ""));
            return;
        }
        plugin.msg().send(player, "protector-use-gui");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) {
            return;
        }
        Claim claim = plugin.claims().protectorAt(event.getClickedBlock());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() && event.getItem() != null && !event.getItem().getType().isAir()) {
            return;
        }
        event.setCancelled(true);
        boolean admin = plugin.claims().bypassing(player);
        if (admin || claim.roleOf(player.getUniqueId()).atLeast(ClaimRole.MEMBER)) {
            new ClaimMenu(plugin, player, claim, admin).open();
            return;
        }
        plugin.msg().send(player, "protector-info", "name", claim.name(), "owner", claim.ownerName(),
                "tier", plugin.menus().items().tierLabel(claim), "id", String.valueOf(claim.id()));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (plugin.tiers().isProtectionItem(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFuel(FurnaceBurnEvent event) {
        if (plugin.tiers().isProtectionItem(event.getFuel())) {
            event.setCancelled(true);
        }
    }
}

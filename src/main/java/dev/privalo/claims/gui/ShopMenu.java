package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.util.Fx;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Protection shop (/claim shop, shop.enabled): every tier with its icon, exact size, price, permission and
 * what it protects. Left-click buys (with an optional confirmation); nothing is charged when the inventory
 * is full or the player lacks the permission.
 */
public final class ShopMenu extends Menu {

    private final int page;
    private final Runnable back;

    public ShopMenu(RadiantClaims plugin, Player viewer, int page, Runnable back) {
        super(plugin, viewer);
        this.page = page;
        this.back = back;
    }

    /** Opens the shop or explains that it is disabled. */
    public static void openFor(RadiantClaims plugin, Player player, Runnable back) {
        if (!plugin.getConfig().getBoolean("shop.enabled", true)) {
            plugin.msg().send(player, "shop-disabled");
            Fx.sound(player, plugin.getConfig().getString("sounds.denied", ""));
            return;
        }
        new ShopMenu(plugin, player, 0, back).open();
    }

    @Override
    protected String title() {
        return items().title("shop");
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        set(4, items().button("balance", "balance", plugin.economy().balance(viewer)), null);
        String protections = String.join("\n", plugin.guiConfig().getStringList("shop-protections"));
        paged(plugin.tiers().all(), page, tier -> icon(tier, protections), tier -> click -> {
            if (click.isLeftClick()) {
                buy(tier);
            } else if (click.isRightClick()) {
                preview(tier);
            }
        }, newPage -> new ShopMenu(plugin, viewer, newPage, back).open());
        if (back != null) {
            set(49, items().button("back"), click -> back.run());
        } else {
            set(49, items().button("close"), click -> close());
        }
    }

    private ItemStack icon(Tier tier, String protections) {
        List<String> kv = new ArrayList<>(List.of(plugin.tiers().placeholders(tier)));
        boolean allowed = !tier.hasPermission() || viewer.hasPermission(tier.permission());
        kv.add("status");
        kv.add(plugin.msg().raw(allowed ? "shop-status-available" : "shop-status-locked"));
        kv.add("protections");
        kv.add(protections);
        kv.add("name");
        kv.add(tier.name());
        return items().decorate(new ItemStack(tier.material()), "shop-tier", kv.toArray(String[]::new));
    }

    private void preview(Tier tier) {
        plugin.msg().sendPlain(viewer, "shop-preview", plugin.tiers().placeholders(tier));
    }

    private void buy(Tier tier) {
        if (!plugin.getConfig().getBoolean("shop.enabled", true)) {
            plugin.msg().send(viewer, "shop-disabled");
            close();
            return;
        }
        if (tier.hasPermission() && !viewer.hasPermission(tier.permission())) {
            plugin.msg().send(viewer, "tier-no-permission", "permission", tier.permission());
            Fx.sound(viewer, plugin.getConfig().getString("sounds.denied", ""));
            return;
        }
        if (!plugin.economy().usable()) {
            plugin.msg().send(viewer, "no-economy");
            return;
        }
        if (plugin.getConfig().getBoolean("shop.confirm-purchase", true)) {
            new ConfirmMenu(plugin, viewer, items().title("confirm-purchase", "tier", tier.key()),
                    items().decorate(new ItemStack(tier.material()), "purchase-confirm", plugin.tiers().placeholders(tier)),
                    () -> complete(tier), this::open).open();
            return;
        }
        complete(tier);
    }

    private void complete(Tier tier) {
        ItemStack item = plugin.tiers().item(tier, 1);
        if (!fits(viewer, item)) {
            plugin.msg().send(viewer, "inventory-full");
            Fx.sound(viewer, plugin.getConfig().getString("sounds.denied", ""));
            return;
        }
        if (!plugin.economy().charge(viewer, tier.price())) {
            Fx.sound(viewer, plugin.getConfig().getString("sounds.denied", ""));
            return;
        }
        viewer.getInventory().addItem(item);
        plugin.msg().send(viewer, "shop-purchased", "tier", tier.key(), "price", plugin.economy().format(tier.price()));
        plugin.msg().sendBar(viewer, "shop-purchased-bar", "tier", tier.key());
        Fx.sound(viewer, plugin.getConfig().getString("sounds.purchase", ""));
        Fx.burst(viewer.getLocation().add(0, 1, 0));
        if (plugin.getConfig().getBoolean("shop.reopen-after-purchase", true)) {
            open();
        }
    }

    /** True when the item can be added without dropping anything. */
    public static boolean fits(Player player, ItemStack item) {
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                return true;
            }
            if (slot.isSimilar(item) && slot.getAmount() + item.getAmount() <= slot.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }
}

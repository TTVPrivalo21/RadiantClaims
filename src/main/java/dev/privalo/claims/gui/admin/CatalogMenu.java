package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.gui.Menu;
import dev.privalo.claims.gui.PlayerPickerMenu;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Protection block catalog: left-click gives one to yourself, shift-left a stack, right-click picks an
 * online player to receive one. The top button shows and toggles shop.enabled.
 */
public final class CatalogMenu extends Menu {

    private final int page;

    public CatalogMenu(RadiantClaims plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("admin-catalog");
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        boolean shop = plugin.getConfig().getBoolean("shop.enabled", true);
        set(4, items().button("shop-status", "state", items().state(shop)), click -> {
            plugin.getConfig().set("shop.enabled", !shop);
            plugin.saveConfig();
            plugin.msg().send(viewer, !shop ? "shop-enabled-now" : "shop-disabled-now");
            open();
        });
        paged(plugin.tiers().all(), page, this::icon, tier -> click -> {
            if (click.isRightClick()) {
                new PlayerPickerMenu(plugin, viewer, items().title("pick-player", "tier", tier.key()), target -> {
                    AdminActions.give(plugin, viewer, target, tier, 1);
                    open();
                }, this::open, 0).open();
                return;
            }
            int amount = click.isShiftClick() ? plugin.guiConfig().getInt("catalog-stack", 16) : 1;
            AdminActions.give(plugin, viewer, viewer, tier, amount);
        }, newPage -> new CatalogMenu(plugin, viewer, newPage).open());
        set(49, items().button("back"), click -> new AdminMenu(plugin, viewer).open());
    }

    private ItemStack icon(Tier tier) {
        List<String> kv = new ArrayList<>(List.of(plugin.tiers().placeholders(tier)));
        kv.add("name");
        kv.add(tier.name());
        kv.add("order");
        kv.add(String.valueOf(tier.order()));
        return items().decorate(new ItemStack(tier.material()), "catalog-tier", kv.toArray(String[]::new));
    }
}

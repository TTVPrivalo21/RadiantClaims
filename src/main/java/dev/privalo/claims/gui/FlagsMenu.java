package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.FlagRegistry;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Paged flag toggles with icon, description, state and the role needed to change each one. */
public final class FlagsMenu extends Menu {

    private final Claim claim;
    private final boolean admin;
    private final int page;

    public FlagsMenu(RadiantClaims plugin, Player viewer, Claim claim, boolean admin, int page) {
        super(plugin, viewer);
        this.claim = claim;
        this.admin = admin;
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("flags", "name", claim.name());
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<FlagRegistry.Settings> flags = plugin.flags().visible();
        paged(flags, page, settings -> icon(settings), settings -> click -> {
            if (plugin.claims().byId(claim.id()) != claim) {
                plugin.msg().send(viewer, "claim-gone");
                close();
                return;
            }
            if (plugin.actions().toggleFlag(viewer, claim, admin, settings.flag())) {
                open();
            }
        }, newPage -> new FlagsMenu(plugin, viewer, claim, admin, newPage).open());
        set(49, items().button("back"), click -> new ClaimMenu(plugin, viewer, claim, admin).open());
    }

    private ItemStack icon(FlagRegistry.Settings settings) {
        boolean on = plugin.flags().value(claim, settings.flag());
        List<String> lore = new ArrayList<>(settings.description());
        lore.addAll(plugin.guiConfig().getStringList("flag-lore"));
        ItemStack item = items().build(settings.material(), settings.name(), lore,
                "state", items().state(on), "role", items().roleName(settings.minRole()), "flag", settings.flag().key());
        if (on) {
            ItemMeta meta = item.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        return item;
    }
}

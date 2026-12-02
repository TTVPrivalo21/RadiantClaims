package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** "My claims" (/claim list): owned claims first, then claims where the viewer is a member. Left: teleport, right: manage. */
public final class ClaimListMenu extends Menu {

    private final int page;

    public ClaimListMenu(RadiantClaims plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("my-claims", "count", String.valueOf(plugin.claims().owned(viewer.getUniqueId()).size()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Claim> claims = plugin.claims().accessible(viewer.getUniqueId());
        paged(claims, page, claim -> {
            ClaimRole role = claim.roleOf(viewer.getUniqueId());
            return items().decorate(new ItemStack(items().icon(claim)), "claim-entry", items().claimPlaceholders(claim, role));
        }, claim -> click -> {
            if (plugin.claims().byId(claim.id()) != claim) {
                plugin.msg().send(viewer, "claim-gone");
                open();
                return;
            }
            if (click.isRightClick()) {
                new ClaimMenu(plugin, viewer, claim, false).open();
                return;
            }
            close();
            plugin.teleports().teleport(viewer, claim);
        }, newPage -> new ClaimListMenu(plugin, viewer, newPage).open());
        int max = plugin.claims().maxClaims(viewer);
        set(4, items().button("limits", "owned", String.valueOf(plugin.claims().owned(viewer.getUniqueId()).size()),
                "max", max == Integer.MAX_VALUE ? "∞" : String.valueOf(max)), null);
        if (plugin.getConfig().getBoolean("shop.enabled", true)) {
            set(48, items().button("shop"), click -> new ShopMenu(plugin, viewer, 0, this::open).open());
        }
        if (plugin.getConfig().getBoolean("chunks.enabled", true)) {
            set(50, items().button("chunk-map"), click -> new ChunkMapMenu(plugin, viewer, this::open).open());
        }
        set(49, items().button("close"), click -> close());
    }
}

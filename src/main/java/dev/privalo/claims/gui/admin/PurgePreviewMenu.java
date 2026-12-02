package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.gui.Menu;
import dev.privalo.claims.purge.PurgeService;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** Purge preview: every candidate claim with its owner and days of inactivity. Click teleports to it. */
public final class PurgePreviewMenu extends Menu {

    private final int days;
    private final boolean giveBack;
    private final int page;

    public PurgePreviewMenu(RadiantClaims plugin, Player viewer, int days, boolean giveBack, int page) {
        super(plugin, viewer);
        this.days = days;
        this.giveBack = giveBack;
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("purge-preview", "days", String.valueOf(days));
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<PurgeService.Candidate> candidates = plugin.purge().candidates(days);
        paged(candidates, page, candidate -> {
            String[] base = items().claimPlaceholders(candidate.claim(), ClaimRole.OWNER);
            String[] kv = java.util.Arrays.copyOf(base, base.length + 2);
            kv[base.length] = "days";
            kv[base.length + 1] = String.valueOf(candidate.days());
            return items().decorate(new ItemStack(items().icon(candidate.claim())), "purge-candidate", kv);
        }, candidate -> click -> {
            if (plugin.claims().byId(candidate.claim().id()) == candidate.claim()) {
                close();
                plugin.teleports().teleport(viewer, candidate.claim());
            }
        }, newPage -> new PurgePreviewMenu(plugin, viewer, days, giveBack, newPage).open());
        set(48, items().button("back"), click -> new MaintenanceMenu(plugin, viewer, days, giveBack).open());
        set(50, items().button("purge-run", "days", String.valueOf(days), "count", String.valueOf(candidates.size()),
                        "owners", String.valueOf(PurgeService.owners(candidates).size()),
                        "action", plugin.msg().raw(giveBack ? "purge-action-return" : "purge-action-delete")),
                click -> MaintenanceMenu.confirmPurge(plugin, viewer, days, giveBack, candidates.size(), this::open));
    }
}

package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.gui.ConfirmMenu;
import dev.privalo.claims.gui.Menu;
import dev.privalo.claims.purge.PurgeService;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

/**
 * Maintenance and purge: choose the inactivity threshold, preview the candidates, choose RETURN/DELETE,
 * run the purge after a confirmation, toggle the automatic purge, bypass mode and reload.
 */
public final class MaintenanceMenu extends Menu {

    private final int days;
    private final boolean giveBack;

    public MaintenanceMenu(RadiantClaims plugin, Player viewer, int days, boolean giveBack) {
        super(plugin, viewer);
        this.days = Math.max(1, Math.min(3650, days));
        this.giveBack = giveBack;
    }

    @Override
    protected String title() {
        return items().title("admin-maintenance");
    }

    @Override
    protected int rows() {
        return 5;
    }

    @Override
    protected void build() {
        List<PurgeService.Candidate> candidates = plugin.purge().candidates(days);
        Map<String, Integer> owners = PurgeService.owners(candidates);
        String action = plugin.msg().raw(giveBack ? "purge-action-return" : "purge-action-delete");
        String[] kv = {"days", String.valueOf(days), "count", String.valueOf(candidates.size()),
                "owners", String.valueOf(owners.size()), "action", action};

        set(10, items().button("days-down", kv), click -> new MaintenanceMenu(plugin, viewer,
                days - (click.isRightClick() || click.isShiftClick() ? 10 : 1), giveBack).open());
        set(11, items().button("purge-days", kv), null);
        set(12, items().button("days-up", kv), click -> new MaintenanceMenu(plugin, viewer,
                days + (click.isRightClick() || click.isShiftClick() ? 10 : 1), giveBack).open());
        set(13, items().button("purge-preview", kv), click -> new PurgePreviewMenu(plugin, viewer, days, giveBack, 0).open());
        set(14, items().button("purge-action", kv), click -> new MaintenanceMenu(plugin, viewer, days, !giveBack).open());
        set(15, items().button("purge-run", kv), click -> confirmPurge(plugin, viewer, days, giveBack, candidates.size(),
                () -> new MaintenanceMenu(plugin, viewer, days, giveBack).open()));
        boolean auto = plugin.getConfig().getBoolean("purge.auto-enabled", false);
        set(16, items().button("purge-auto", "state", items().state(auto),
                "hours", String.valueOf(plugin.getConfig().getLong("purge.check-interval-hours", 24)),
                "days", String.valueOf(plugin.purge().defaultDays())), click -> {
            plugin.getConfig().set("purge.auto-enabled", !auto);
            plugin.saveConfig();
            plugin.purge().reload();
            plugin.msg().send(viewer, !auto ? "purge-auto-on" : "purge-auto-off");
            open();
        });
        set(29, items().button("bypass", "state", items().state(plugin.claims().bypassing(viewer))), click -> {
            AdminActions.toggleBypass(plugin, viewer);
            open();
        });
        set(31, items().button("reload"), click -> {
            AdminActions.reload(plugin, viewer);
            open();
        });
        set(33, items().button("storage-info", "backend", plugin.storage().backendName(),
                "claims", String.valueOf(plugin.claims().all().size())), click -> {
            plugin.claims().flush();
            plugin.msg().send(viewer, "storage-flushed");
        });
        set(40, items().button("back"), click -> new AdminMenu(plugin, viewer).open());
    }

    /** Confirmation screen shared by this menu and the preview. */
    static void confirmPurge(RadiantClaims plugin, Player viewer, int days, boolean giveBack, int count, Runnable back) {
        if (count == 0) {
            plugin.msg().send(viewer, "purge-nothing", "days", String.valueOf(days));
            return;
        }
        String action = plugin.msg().raw(giveBack ? "purge-action-return" : "purge-action-delete");
        new ConfirmMenu(plugin, viewer, plugin.menus().items().title("confirm-purge", "count", String.valueOf(count)),
                plugin.menus().items().button("purge-confirm", "days", String.valueOf(days), "count", String.valueOf(count),
                        "action", action), () -> {
            int removed = plugin.purge().execute(days, giveBack, viewer.getName());
            plugin.msg().send(viewer, "purge-done", "count", String.valueOf(removed), "days", String.valueOf(days), "action", action);
        }, back).open();
    }
}

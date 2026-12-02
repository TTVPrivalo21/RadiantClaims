package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.gui.Menu;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** /claim admin: global claim browser, protection block catalog, maintenance/purge, bypass and reload. */
public final class AdminMenu extends Menu {

    public AdminMenu(RadiantClaims plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String title() {
        return items().title("admin");
    }

    @Override
    protected int rows() {
        return 5;
    }

    @Override
    protected void build() {
        Set<UUID> owners = new HashSet<>();
        for (Claim claim : plugin.claims().all()) {
            owners.add(claim.owner());
        }
        set(4, items().button("admin-stats", "claims", String.valueOf(plugin.claims().all().size()),
                "owners", String.valueOf(owners.size()), "shop", items().state(plugin.getConfig().getBoolean("shop.enabled", true)),
                "auto", items().state(plugin.getConfig().getBoolean("purge.auto-enabled", false)),
                "backend", plugin.storage().backendName()), null);
        set(20, items().button("admin-browser"), click -> new ClaimBrowserMenu(plugin, viewer).open());
        set(22, items().button("admin-catalog"), click -> new CatalogMenu(plugin, viewer, 0).open());
        set(24, items().button("admin-maintenance"), click -> new MaintenanceMenu(plugin, viewer, plugin.purge().defaultDays(),
                plugin.purge().returnBlocks()).open());
        set(30, items().button("bypass", "state", items().state(plugin.claims().bypassing(viewer))), click -> {
            AdminActions.toggleBypass(plugin, viewer);
            open();
        });
        set(32, items().button("reload"), click -> {
            AdminActions.reload(plugin, viewer);
            open();
        });
        set(40, items().button("close"), click -> close());
    }
}

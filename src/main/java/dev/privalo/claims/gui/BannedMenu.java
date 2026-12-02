package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Players banned from a claim: click unbans; bottom row bans a new player (chat prompt). CO_OWNER and up. */
public final class BannedMenu extends Menu {

    private final Claim claim;
    private final boolean admin;
    private final int page;

    public BannedMenu(RadiantClaims plugin, Player viewer, Claim claim, boolean admin, int page) {
        super(plugin, viewer);
        this.claim = claim;
        this.admin = admin;
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("banned", "name", claim.name(), "count", String.valueOf(claim.banned().size()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Map.Entry<UUID, String>> entries = new ArrayList<>(claim.banned().entrySet());
        paged(entries, page, entry -> items().head("banned-player", entry.getKey(), "player", entry.getValue()),
                entry -> click -> {
                    if (plugin.claims().byId(claim.id()) == claim
                            && plugin.actions().unban(viewer, claim, admin, entry.getKey(), entry.getValue())) {
                        open();
                    }
                }, newPage -> new BannedMenu(plugin, viewer, claim, admin, newPage).open());
        set(48, items().button("back"), click -> new ClaimMenu(plugin, viewer, claim, admin).open());
        set(49, items().button("add-ban"), click -> {
            if (!plugin.actions().require(viewer, claim, ClaimRole.CO_OWNER, admin)) {
                return;
            }
            plugin.input().ask(viewer, "prompt-ban", text -> {
                if (plugin.claims().byId(claim.id()) == claim) {
                    plugin.actions().ban(viewer, claim, admin, text);
                    new BannedMenu(plugin, viewer, claim, admin, page).open();
                }
            });
        });
    }
}

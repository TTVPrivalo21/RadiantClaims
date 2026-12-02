package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Members of a claim (online first, then by role): left-click promotes, right-click demotes,
 * shift-click removes. Bottom row: add member (chat prompt), banned list and back.
 */
public final class MembersMenu extends Menu {

    private final Claim claim;
    private final boolean admin;
    private final int page;

    public MembersMenu(RadiantClaims plugin, Player viewer, Claim claim, boolean admin, int page) {
        super(plugin, viewer);
        this.claim = claim;
        this.admin = admin;
        this.page = page;
    }

    @Override
    protected String title() {
        return items().title("members", "name", claim.name(), "count", String.valueOf(claim.members().size()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    private boolean gone() {
        if (plugin.claims().byId(claim.id()) != claim) {
            plugin.msg().send(viewer, "claim-gone");
            close();
            return true;
        }
        return false;
    }

    @Override
    protected void build() {
        List<Map.Entry<UUID, Claim.Member>> entries = new ArrayList<>(claim.members().entrySet());
        entries.sort(Comparator.<Map.Entry<UUID, Claim.Member>, Boolean>comparing(e -> Bukkit.getPlayer(e.getKey()) == null)
                .thenComparing(e -> -e.getValue().role().ordinal())
                .thenComparing(e -> e.getValue().name().toLowerCase(java.util.Locale.ROOT)));
        paged(entries, page, entry -> {
            boolean online = Bukkit.getPlayer(entry.getKey()) != null;
            return items().head("member", entry.getKey(), "player", entry.getValue().name(),
                    "role", items().roleName(entry.getValue().role()),
                    "status", plugin.guiConfig().getString(online ? "states.online" : "states.offline", online ? "online" : "offline"));
        }, entry -> click -> {
            if (gone()) {
                return;
            }
            UUID uuid = entry.getKey();
            boolean changed;
            if (click.isShiftClick()) {
                changed = plugin.actions().kick(viewer, claim, admin, uuid, entry.getValue().name());
            } else if (click.isRightClick()) {
                changed = plugin.actions().demote(viewer, claim, admin, uuid);
            } else {
                changed = plugin.actions().promote(viewer, claim, admin, uuid);
            }
            if (changed) {
                open();
            }
        }, newPage -> new MembersMenu(plugin, viewer, claim, admin, newPage).open());

        set(48, items().button("back"), click -> new ClaimMenu(plugin, viewer, claim, admin).open());
        set(49, items().button("add-member"), click -> {
            if (gone() || !plugin.actions().require(viewer, claim, ClaimRole.OFFICER, admin)) {
                return;
            }
            plugin.input().ask(viewer, "prompt-add-member", text -> {
                if (plugin.claims().byId(claim.id()) == claim) {
                    plugin.actions().addMember(viewer, claim, admin, text);
                    new MembersMenu(plugin, viewer, claim, admin, page).open();
                }
            });
        });
        set(50, items().button("banned", items().claimPlaceholders(claim, plugin.actions().roleOf(viewer, claim, admin))), click -> {
            if (!gone() && plugin.actions().require(viewer, claim, ClaimRole.CO_OWNER, admin)) {
                new BannedMenu(plugin, viewer, claim, admin, 0).open();
            }
        });
    }
}

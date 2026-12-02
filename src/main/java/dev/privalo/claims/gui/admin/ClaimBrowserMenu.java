package dev.privalo.claims.gui.admin;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.gui.ClaimMenu;
import dev.privalo.claims.gui.ConfirmMenu;
import dev.privalo.claims.gui.Menu;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Every claim on the server, filterable by owner, world and inactivity. Left-click teleports, right-click
 * manages it as admin (flags, members, owner), shift-click force-deletes after a confirmation.
 * The filter is remembered per admin while they are online.
 */
public final class ClaimBrowserMenu extends Menu {

    /** Active filters and page. */
    public record Filter(String player, String world, boolean inactiveOnly, int page) {

        public static final Filter NONE = new Filter(null, null, false, 0);

        Filter page(int newPage) {
            return new Filter(player, world, inactiveOnly, newPage);
        }
    }

    private final Filter filter;

    public ClaimBrowserMenu(RadiantClaims plugin, Player viewer) {
        this(plugin, viewer, plugin.menus().filter(viewer.getUniqueId()));
    }

    public ClaimBrowserMenu(RadiantClaims plugin, Player viewer, Filter filter) {
        super(plugin, viewer);
        this.filter = filter;
        plugin.menus().setFilter(viewer.getUniqueId(), filter);
    }

    @Override
    protected String title() {
        return items().title("admin-browser", "count", String.valueOf(entries().size()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    private List<Claim> entries() {
        long limit = System.currentTimeMillis() - plugin.purge().defaultDays() * 86_400_000L;
        List<Claim> list = new ArrayList<>();
        for (Claim claim : plugin.claims().all()) {
            if (filter.player() != null && !claim.ownerName().equalsIgnoreCase(filter.player())) {
                continue;
            }
            if (filter.world() != null && !claim.world().equalsIgnoreCase(filter.world())) {
                continue;
            }
            if (filter.inactiveOnly() && plugin.claims().lastSeen(claim.owner()) > limit) {
                continue;
            }
            list.add(claim);
        }
        return list;
    }

    @Override
    protected void build() {
        paged(entries(), filter.page(), claim -> items().decorate(new ItemStack(items().icon(claim)), "admin-claim-entry",
                items().claimPlaceholders(claim, ClaimRole.OWNER)), claim -> click -> {
            if (plugin.claims().byId(claim.id()) != claim) {
                plugin.msg().send(viewer, "claim-gone");
                open();
                return;
            }
            if (click.isShiftClick()) {
                new ConfirmMenu(plugin, viewer, items().title("confirm-delete", "id", String.valueOf(claim.id())),
                        items().decorate(new ItemStack(items().icon(claim)), "delete-confirm",
                                items().claimPlaceholders(claim, ClaimRole.OWNER)), () -> {
                    if (plugin.claims().byId(claim.id()) == claim) {
                        AdminActions.forceDelete(plugin, viewer, claim);
                    }
                    new ClaimBrowserMenu(plugin, viewer, filter).open();
                }, this::open).open();
            } else if (click.isRightClick()) {
                new ClaimMenu(plugin, viewer, claim, true).open();
            } else {
                close();
                plugin.teleports().teleport(viewer, claim);
            }
        }, page -> new ClaimBrowserMenu(plugin, viewer, filter.page(page)).open());

        String none = plugin.msg().raw("filter-none");
        set(47, items().button("filter-player", "value", filter.player() == null ? none : filter.player()), click -> {
            if (click.isRightClick()) {
                new ClaimBrowserMenu(plugin, viewer, new Filter(null, filter.world(), filter.inactiveOnly(), 0)).open();
                return;
            }
            plugin.input().ask(viewer, "prompt-filter-player", text ->
                    new ClaimBrowserMenu(plugin, viewer, new Filter(text, filter.world(), filter.inactiveOnly(), 0)).open());
        });
        set(48, items().button("filter-world", "value", filter.world() == null ? none : filter.world()), click -> {
            if (click.isRightClick()) {
                new ClaimBrowserMenu(plugin, viewer, new Filter(filter.player(), null, filter.inactiveOnly(), 0)).open();
                return;
            }
            new ClaimBrowserMenu(plugin, viewer, new Filter(filter.player(), nextWorld(filter.world()), filter.inactiveOnly(), 0)).open();
        });
        set(49, items().button("back"), click -> new AdminMenu(plugin, viewer).open());
        set(50, items().button("filter-inactive", "state", items().state(filter.inactiveOnly()),
                "days", String.valueOf(plugin.purge().defaultDays())), click ->
                new ClaimBrowserMenu(plugin, viewer, new Filter(filter.player(), filter.world(), !filter.inactiveOnly(), 0)).open());
        set(51, items().button("filter-clear"), click -> new ClaimBrowserMenu(plugin, viewer, Filter.NONE).open());
    }

    /** Cycles through loaded worlds: none → first → ... → last → none. */
    private static String nextWorld(String current) {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            return null;
        }
        if (current == null) {
            return worlds.get(0).getName();
        }
        for (int i = 0; i < worlds.size(); i++) {
            if (worlds.get(i).getName().equalsIgnoreCase(current)) {
                return i + 1 < worlds.size() ? worlds.get(i + 1).getName() : null;
            }
        }
        return worlds.get(0).getName();
    }
}

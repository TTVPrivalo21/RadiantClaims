package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.ClaimType;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.gui.admin.ClaimBrowserMenu;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * Main menu of one claim: details, members, bans, flags, upgrade, border view, hologram, shop, my claims,
 * rename, home/teleport, chunk map and collect/delete. Opened by /claim, by right-clicking the protection
 * block, or by an admin from the claim browser ({@code admin} = full rights, extra "set owner" button).
 */
public final class ClaimMenu extends Menu {

    private final Claim claim;
    private final boolean admin;

    public ClaimMenu(RadiantClaims plugin, Player viewer, Claim claim, boolean admin) {
        super(plugin, viewer);
        this.claim = claim;
        this.admin = admin;
    }

    @Override
    protected String title() {
        return items().title(admin ? "claim-admin" : "claim", "name", claim.name(), "id", String.valueOf(claim.id()));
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
        ClaimRole role = plugin.actions().roleOf(viewer, claim, admin);
        String[] kv = items().claimPlaceholders(claim, role);
        set(4, items().decorate(new ItemStack(items().icon(claim)), "info", kv), null);

        set(20, items().button("members", kv), click -> {
            if (!gone()) {
                new MembersMenu(plugin, viewer, claim, admin, 0).open();
            }
        });
        set(21, items().button("banned", kv), click -> {
            if (!gone() && plugin.actions().require(viewer, claim, ClaimRole.CO_OWNER, admin)) {
                new BannedMenu(plugin, viewer, claim, admin, 0).open();
            }
        });
        set(22, items().button("flags", kv), click -> {
            if (!gone()) {
                new FlagsMenu(plugin, viewer, claim, admin, 0).open();
            }
        });
        upgradeButton(kv);
        set(24, items().button("view", kv), click -> {
            if (!gone()) {
                close();
                plugin.visualizer().show(viewer, claim);
            }
        });

        set(29, items().button("hologram", "state", items().state(claim.hologram())), click -> {
            if (!gone() && plugin.actions().toggleHologram(viewer, claim, admin)) {
                open();
            }
        });
        if (plugin.getConfig().getBoolean("shop.enabled", true)) {
            set(30, items().button("shop"), click -> new ShopMenu(plugin, viewer, 0, this::open).open());
        } else {
            set(30, items().button("shop-disabled"), click -> plugin.msg().send(viewer, "shop-disabled"));
        }
        set(31, items().button("my-claims"), click -> new ClaimListMenu(plugin, viewer, 0).open());
        set(32, items().button("rename", kv), click -> {
            if (gone() || !plugin.actions().require(viewer, claim, ClaimRole.CO_OWNER, admin)) {
                return;
            }
            plugin.input().ask(viewer, "prompt-rename", text -> {
                if (plugin.claims().byId(claim.id()) == claim && plugin.actions().rename(viewer, claim, admin, text)) {
                    open();
                }
            }, "name", claim.name());
        });
        set(33, items().button("home", kv), click -> {
            if (gone()) {
                return;
            }
            if (click.isRightClick()) {
                if (plugin.actions().setHome(viewer, claim, admin)) {
                    open();
                }
                return;
            }
            if (plugin.actions().require(viewer, claim, ClaimRole.MEMBER, admin)) {
                close();
                plugin.teleports().teleport(viewer, claim);
            }
        });

        if (claim.type() == ClaimType.CHUNK && plugin.getConfig().getBoolean("chunks.enabled", true)) {
            set(38, items().button("chunk-map"), click -> new ChunkMapMenu(plugin, viewer, this::open).open());
        }
        if (admin) {
            set(42, items().button("set-owner", kv), this::setOwner);
        }
        set(40, items().button("remove", kv), this::remove);
        if (admin) {
            set(49, items().button("back"), click -> new ClaimBrowserMenu(plugin, viewer).open());
        } else {
            set(49, items().button("close"), click -> close());
        }
    }

    private void upgradeButton(String[] kv) {
        if (claim.type() != ClaimType.BLOCK) {
            set(23, items().button("upgrade-unavailable", kv), click -> plugin.msg().send(viewer, "upgrade-chunk-claim"));
            return;
        }
        Tier current = plugin.tiers().get(claim.tier());
        Tier next = plugin.claims().nextTier(claim);
        if (current == null || next == null) {
            set(23, items().button("upgrade-max", kv), click -> plugin.msg().send(viewer, "upgrade-max"));
            return;
        }
        double cost = plugin.tiers().upgradeCost(current, next);
        String[] upgrade = {"next", next.key(), "size", plugin.tiers().size(next), "price", plugin.economy().format(cost),
                "current", current.key()};
        ItemStack icon = items().decorate(new ItemStack(next.material()), "upgrade", upgrade);
        set(23, icon, click -> {
            if (gone() || !plugin.actions().require(viewer, claim, ClaimRole.CO_OWNER, admin)) {
                return;
            }
            new ConfirmMenu(plugin, viewer, items().title("confirm-upgrade", "next", next.key()),
                    items().decorate(new ItemStack(next.material()), "upgrade-confirm", upgrade), () -> {
                if (plugin.claims().byId(claim.id()) == claim && plugin.claims().upgrade(viewer, claim)) {
                    open();
                }
            }, this::open).open();
        });
    }

    private void setOwner(ClickType click) {
        if (gone()) {
            return;
        }
        plugin.input().ask(viewer, "prompt-set-owner", text -> {
            if (plugin.claims().byId(claim.id()) == claim && plugin.actions().transfer(viewer, claim, true, text)) {
                plugin.getLogger().info("[Admin] " + viewer.getName() + " cambió el dueño del terreno #" + claim.id()
                        + " a " + claim.ownerName() + ".");
                open();
            }
        }, "name", claim.name());
    }

    private void remove(ClickType click) {
        if (gone() || !plugin.actions().require(viewer, claim, ClaimRole.OWNER, admin)) {
            return;
        }
        String[] kv = items().claimPlaceholders(claim, ClaimRole.OWNER);
        new ConfirmMenu(plugin, viewer, items().title("confirm-remove", "name", claim.name()),
                items().decorate(new ItemStack(items().icon(claim)), "remove-confirm", kv), () -> {
            if (plugin.claims().byId(claim.id()) == claim) {
                plugin.actions().collect(viewer, claim, admin);
            }
        }, this::open).open();
    }
}

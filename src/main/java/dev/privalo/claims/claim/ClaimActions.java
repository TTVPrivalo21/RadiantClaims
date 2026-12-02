package dev.privalo.claims.claim;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.util.Fx;
import dev.privalo.claims.util.Locs;
import dev.privalo.claims.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Every claim management action shared by commands and GUIs, with the role rules of the hierarchy:
 * MEMBER builds and uses; OFFICER adds members, kicks members/visitors and edits basic flags; CO_OWNER
 * manages almost everything (roles up to OFFICER, bans, home, name, hologram, upgrade, every flag);
 * OWNER also transfers and removes. {@code admin} = acting from the admin panel (full rights).
 */
public final class ClaimActions {

    private final RadiantClaims plugin;

    public ClaimActions(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    /** Role of the actor (OWNER when acting as admin or in bypass). */
    public ClaimRole roleOf(Player actor, Claim claim, boolean admin) {
        return admin ? ClaimRole.OWNER : plugin.claims().role(actor, claim);
    }

    /** Sends role-required and returns false when the actor's role is below {@code min}. */
    public boolean require(Player actor, Claim claim, ClaimRole min, boolean admin) {
        if (roleOf(actor, claim, admin).atLeast(min)) {
            return true;
        }
        plugin.msg().send(actor, "role-required", "role", plugin.menus().items().roleName(min));
        Fx.sound(actor, plugin.getConfig().getString("sounds.denied", ""));
        return false;
    }

    private void saved(Claim claim) {
        plugin.claims().markDirty(claim);
    }

    private PlayerData target(Player actor, String name) {
        PlayerData data = plugin.claims().findPlayer(name);
        if (data == null) {
            plugin.msg().send(actor, "player-unknown", "player", Text.escape(name));
        }
        return data;
    }

    private static void notify(UUID uuid, Runnable action) {
        if (Bukkit.getPlayer(uuid) != null) {
            action.run();
        }
    }

    public boolean addMember(Player actor, Claim claim, boolean admin, String name) {
        if (!require(actor, claim, ClaimRole.OFFICER, admin)) {
            return false;
        }
        PlayerData target = target(actor, name);
        if (target == null) {
            return false;
        }
        if (target.uuid().equals(claim.owner())) {
            plugin.msg().send(actor, "already-owner", "player", target.name());
            return false;
        }
        if (claim.isBanned(target.uuid())) {
            plugin.msg().send(actor, "add-banned", "player", target.name());
            return false;
        }
        if (claim.roleOf(target.uuid()) != ClaimRole.VISITOR) {
            plugin.msg().send(actor, "already-member", "player", target.name());
            return false;
        }
        int max = plugin.getConfig().getInt("claims.max-members", 0);
        if (max > 0 && claim.members().size() >= max) {
            plugin.msg().send(actor, "members-full", "max", String.valueOf(max));
            return false;
        }
        claim.setMember(target.uuid(), target.name(), ClaimRole.MEMBER);
        saved(claim);
        plugin.holograms().refresh(claim);
        plugin.msg().send(actor, "member-added", "player", target.name(), "name", claim.name());
        notify(target.uuid(), () -> plugin.msg().send(Bukkit.getPlayer(target.uuid()), "member-added-target",
                "name", claim.name(), "owner", claim.ownerName()));
        Fx.sound(actor, plugin.getConfig().getString("sounds.success", ""));
        return true;
    }

    /** Removes a member, or sends a visitor out of the claim. */
    public boolean kick(Player actor, Claim claim, boolean admin, String name) {
        if (!require(actor, claim, ClaimRole.OFFICER, admin)) {
            return false;
        }
        PlayerData target = target(actor, name);
        if (target == null) {
            return false;
        }
        return kick(actor, claim, admin, target.uuid(), target.name());
    }

    public boolean kick(Player actor, Claim claim, boolean admin, UUID uuid, String name) {
        if (!require(actor, claim, ClaimRole.OFFICER, admin)) {
            return false;
        }
        ClaimRole actorRole = roleOf(actor, claim, admin);
        ClaimRole targetRole = claim.roleOf(uuid);
        if (targetRole != ClaimRole.VISITOR) {
            if (targetRole.atLeast(actorRole) && !admin) {
                plugin.msg().send(actor, "role-too-high", "player", name);
                return false;
            }
            claim.removeMember(uuid);
            saved(claim);
            plugin.holograms().refresh(claim);
            plugin.msg().send(actor, "member-removed", "player", name, "name", claim.name());
            notify(uuid, () -> plugin.msg().send(Bukkit.getPlayer(uuid), "member-removed-target", "name", claim.name()));
            return true;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && claim.equals(plugin.claims().at(online.getLocation())) && !plugin.claims().bypassing(online)) {
            plugin.movement().eject(online, claim);
            plugin.msg().send(actor, "visitor-kicked", "player", name);
            return true;
        }
        plugin.msg().send(actor, "not-member", "player", name);
        return false;
    }

    public boolean promote(Player actor, Claim claim, boolean admin, UUID uuid) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        ClaimRole current = claim.roleOf(uuid);
        String name = claim.members().containsKey(uuid) ? claim.members().get(uuid).name() : "?";
        ClaimRole next = current == ClaimRole.VISITOR || current == ClaimRole.OWNER ? null : current.promoted();
        if (next == null || next == ClaimRole.OWNER) {
            plugin.msg().send(actor, "cannot-promote", "player", name);
            return false;
        }
        if (!admin && next.atLeast(roleOf(actor, claim, false))) {
            plugin.msg().send(actor, "role-too-high", "player", name);
            return false;
        }
        claim.setMember(uuid, name, next);
        saved(claim);
        plugin.msg().send(actor, "member-promoted", "player", name, "role", plugin.menus().items().roleName(next));
        notify(uuid, () -> plugin.msg().send(Bukkit.getPlayer(uuid), "role-changed-target", "name", claim.name(),
                "role", plugin.menus().items().roleName(next)));
        return true;
    }

    public boolean demote(Player actor, Claim claim, boolean admin, UUID uuid) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        ClaimRole current = claim.roleOf(uuid);
        String name = claim.members().containsKey(uuid) ? claim.members().get(uuid).name() : "?";
        if (!admin && current.atLeast(roleOf(actor, claim, false))) {
            plugin.msg().send(actor, "role-too-high", "player", name);
            return false;
        }
        ClaimRole previous = current.demoted();
        if (previous == null) {
            plugin.msg().send(actor, "cannot-demote", "player", name);
            return false;
        }
        claim.setMember(uuid, name, previous);
        saved(claim);
        plugin.msg().send(actor, "member-demoted", "player", name, "role", plugin.menus().items().roleName(previous));
        notify(uuid, () -> plugin.msg().send(Bukkit.getPlayer(uuid), "role-changed-target", "name", claim.name(),
                "role", plugin.menus().items().roleName(previous)));
        return true;
    }

    public boolean ban(Player actor, Claim claim, boolean admin, String name) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        PlayerData target = target(actor, name);
        if (target == null) {
            return false;
        }
        if (target.uuid().equals(claim.owner())) {
            plugin.msg().send(actor, "cannot-ban-owner");
            return false;
        }
        if (!admin && claim.roleOf(target.uuid()).atLeast(roleOf(actor, claim, false))) {
            plugin.msg().send(actor, "role-too-high", "player", target.name());
            return false;
        }
        if (claim.isBanned(target.uuid())) {
            plugin.msg().send(actor, "already-banned", "player", target.name());
            return false;
        }
        claim.ban(target.uuid(), target.name());
        saved(claim);
        plugin.holograms().refresh(claim);
        plugin.msg().send(actor, "player-banned", "player", target.name(), "name", claim.name());
        Player online = Bukkit.getPlayer(target.uuid());
        if (online != null) {
            plugin.msg().send(online, "player-banned-target", "name", claim.name());
            if (claim.equals(plugin.claims().at(online.getLocation())) && !plugin.claims().bypassing(online)) {
                plugin.movement().eject(online, claim);
            }
        }
        return true;
    }

    public boolean unban(Player actor, Claim claim, boolean admin, UUID uuid, String name) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        if (!claim.unban(uuid)) {
            plugin.msg().send(actor, "not-banned", "player", name);
            return false;
        }
        saved(claim);
        plugin.msg().send(actor, "player-unbanned", "player", name, "name", claim.name());
        return true;
    }

    public boolean unban(Player actor, Claim claim, boolean admin, String name) {
        for (var entry : claim.banned().entrySet()) {
            if (entry.getValue().equalsIgnoreCase(name)) {
                return unban(actor, claim, admin, entry.getKey(), entry.getValue());
            }
        }
        PlayerData target = target(actor, name);
        return target != null && unban(actor, claim, admin, target.uuid(), target.name());
    }

    public boolean rename(Player actor, Claim claim, boolean admin, String name) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        String clean = name.replaceAll("[<>]", "").trim();
        int max = Math.max(3, plugin.getConfig().getInt("claims.max-name-length", 32));
        if (clean.length() < 2 || clean.length() > max) {
            plugin.msg().send(actor, "invalid-name", "max", String.valueOf(max));
            return false;
        }
        claim.setName(clean);
        saved(claim);
        plugin.holograms().refresh(claim);
        plugin.msg().send(actor, "claim-renamed", "name", Text.escape(clean));
        Fx.sound(actor, plugin.getConfig().getString("sounds.success", ""));
        return true;
    }

    public boolean setHome(Player actor, Claim claim, boolean admin) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        Location location = actor.getLocation();
        if (!claim.contains(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ())) {
            plugin.msg().send(actor, "home-outside");
            return false;
        }
        claim.setHome(Locs.serialize(location));
        saved(claim);
        plugin.msg().send(actor, "home-set", "name", claim.name());
        Fx.sound(actor, plugin.getConfig().getString("sounds.success", ""));
        return true;
    }

    public boolean toggleFlag(Player actor, Claim claim, boolean admin, ClaimFlag flag) {
        FlagRegistry.Settings settings = plugin.flags().settings(flag);
        if (settings == null || !settings.enabled()) {
            plugin.msg().send(actor, "flag-unknown", "flag", flag.key());
            return false;
        }
        if (!require(actor, claim, settings.minRole(), admin)) {
            return false;
        }
        boolean value = !plugin.flags().value(claim, flag);
        claim.setFlag(flag, value);
        saved(claim);
        plugin.msg().send(actor, "flag-toggled", "flag", settings.name(), "state", plugin.menus().items().state(value));
        return true;
    }

    public boolean toggleHologram(Player actor, Claim claim, boolean admin) {
        if (!require(actor, claim, ClaimRole.CO_OWNER, admin)) {
            return false;
        }
        if (!plugin.getConfig().getBoolean("holograms.enabled", true) || claim.type() != ClaimType.BLOCK) {
            plugin.msg().send(actor, "holograms-disabled");
            return false;
        }
        claim.setHologram(!claim.hologram());
        saved(claim);
        plugin.holograms().refresh(claim);
        plugin.msg().send(actor, "hologram-toggled", "state", plugin.menus().items().state(claim.hologram()));
        return true;
    }

    public boolean transfer(Player actor, Claim claim, boolean admin, String name) {
        if (!require(actor, claim, ClaimRole.OWNER, admin)) {
            return false;
        }
        PlayerData target = target(actor, name);
        if (target == null) {
            return false;
        }
        if (target.uuid().equals(claim.owner())) {
            plugin.msg().send(actor, "already-owner", "player", target.name());
            return false;
        }
        if (!admin && claim.roleOf(target.uuid()) == ClaimRole.VISITOR) {
            plugin.msg().send(actor, "transfer-not-member", "player", target.name());
            return false;
        }
        Player online = Bukkit.getPlayer(target.uuid());
        if (!admin && online != null && plugin.getConfig().getBoolean("claims.transfer-respects-limits", true)
                && plugin.claims().owned(target.uuid()).size() >= plugin.claims().maxClaims(online)) {
            plugin.msg().send(actor, "transfer-limit", "player", target.name());
            return false;
        }
        plugin.claims().transfer(claim, target.uuid(), target.name(), !admin);
        plugin.msg().send(actor, "claim-transferred", "name", claim.name(), "player", target.name());
        if (online != null) {
            plugin.msg().send(online, "claim-transferred-target", "name", claim.name());
        }
        return true;
    }

    /** Removes the claim; the block goes to the owner (now when the owner acts, on their next join otherwise). */
    public boolean collect(Player actor, Claim claim, boolean admin) {
        if (!require(actor, claim, ClaimRole.OWNER, admin)) {
            return false;
        }
        boolean ownerActs = actor.getUniqueId().equals(claim.owner());
        plugin.claims().delete(claim, ownerActs ? ClaimManager.Drop.GIVE : ClaimManager.Drop.PENDING, ownerActs ? actor : null);
        plugin.msg().send(actor, "claim-collected", "name", claim.name());
        Fx.sound(actor, plugin.getConfig().getString("sounds.claim-removed", ""));
        if (admin && !ownerActs) {
            plugin.getLogger().info("[Admin] " + actor.getName() + " eliminó el terreno #" + claim.id() + " '" + claim.name()
                    + "' de " + claim.ownerName() + ".");
        }
        return true;
    }
}

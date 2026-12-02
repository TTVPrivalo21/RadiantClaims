package dev.privalo.claims.command;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.PlayerData;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.gui.admin.AdminActions;
import dev.privalo.claims.gui.admin.AdminMenu;
import dev.privalo.claims.gui.admin.ClaimBrowserMenu;
import dev.privalo.claims.purge.PurgeService;
import dev.privalo.claims.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /claim admin [gui|list|info|tp|delete|setowner|give|purge|bypass|reload] (radiantclaims.admin). */
final class AdminCommand {

    private static final List<String> SUBCOMMANDS = List.of("gui", "list", "info", "tp", "delete", "setowner", "give", "purge",
            "bypass", "reload");

    private final RadiantClaims plugin;

    AdminCommand(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    void execute(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "gui" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui", "menu" -> {
                if (sender instanceof Player player) {
                    new AdminMenu(plugin, player).open();
                } else {
                    plugin.msg().send(sender, "players-only");
                }
            }
            case "list" -> list(sender, args.length > 1 ? args[1] : null);
            case "info" -> withClaim(sender, args, 1, claim -> ClaimCommand.sendInfo(plugin, sender, claim, ClaimRole.OWNER));
            case "tp" -> withClaim(sender, args, 1, claim -> {
                if (sender instanceof Player player) {
                    plugin.teleports().teleport(player, claim);
                } else {
                    plugin.msg().send(sender, "players-only");
                }
            });
            case "delete" -> withClaim(sender, args, 1, claim -> AdminActions.forceDelete(plugin, sender, claim));
            case "setowner" -> withClaim(sender, args, 1, claim -> setOwner(sender, claim, args.length > 2 ? args[2] : null));
            case "give" -> give(sender, args);
            case "purge" -> purge(sender, args);
            case "bypass" -> {
                if (sender instanceof Player player) {
                    AdminActions.toggleBypass(plugin, player);
                } else {
                    plugin.msg().send(sender, "players-only");
                }
            }
            case "reload" -> AdminActions.reload(plugin, sender);
            default -> plugin.msg().sendPlain(sender, "help-admin");
        }
    }

    private void withClaim(CommandSender sender, String[] args, int index, java.util.function.Consumer<Claim> action) {
        if (args.length <= index || !args[index].matches("\\d{1,9}")) {
            plugin.msg().send(sender, "usage", "usage", "/claim admin " + args[0] + " <id>");
            return;
        }
        Claim claim = plugin.claims().byId(Integer.parseInt(args[index]));
        if (claim == null) {
            plugin.msg().send(sender, "claim-not-found", "id", args[index]);
            return;
        }
        action.accept(claim);
    }

    private void list(CommandSender sender, String player) {
        if (sender instanceof Player admin) {
            new ClaimBrowserMenu(plugin, admin, new ClaimBrowserMenu.Filter(player, null, false, 0)).open();
            return;
        }
        int shown = 0;
        for (Claim claim : plugin.claims().all()) {
            if (player != null && !claim.ownerName().equalsIgnoreCase(player)) {
                continue;
            }
            plugin.msg().sendPlain(sender, "admin-list-entry", plugin.menus().items().claimPlaceholders(claim, ClaimRole.OWNER));
            shown++;
        }
        plugin.msg().send(sender, "admin-list-total", "count", String.valueOf(shown));
    }

    private void setOwner(CommandSender sender, Claim claim, String name) {
        if (name == null) {
            plugin.msg().send(sender, "usage", "usage", "/claim admin setowner <id> <jugador>");
            return;
        }
        PlayerData target = plugin.claims().findPlayer(name);
        if (target == null) {
            plugin.msg().send(sender, "player-unknown", "player", Text.escape(name));
            return;
        }
        String previous = claim.ownerName();
        plugin.claims().transfer(claim, target.uuid(), target.name(), false);
        plugin.msg().send(sender, "admin-owner-set", "id", String.valueOf(claim.id()), "player", target.name());
        plugin.getLogger().info("[Admin] " + sender.getName() + " cambió el dueño del terreno #" + claim.id() + ": "
                + previous + " -> " + target.name() + ".");
    }

    private void give(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.msg().send(sender, "usage", "usage", "/claim admin give <jugador> <tier> [cantidad]");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            plugin.msg().send(sender, "player-offline", "player", Text.escape(args[1]));
            return;
        }
        Tier tier = plugin.tiers().get(args[2]);
        if (tier == null) {
            plugin.msg().send(sender, "tier-unknown", "tier", Text.escape(args[2]));
            return;
        }
        int amount = args.length > 3 && args[3].matches("\\d{1,4}") ? Integer.parseInt(args[3]) : 1;
        AdminActions.give(plugin, sender, target, tier, amount);
    }

    /** /claim admin purge [days] [confirm]: preview first, purge only with "confirm". */
    private void purge(CommandSender sender, String[] args) {
        int days = plugin.purge().defaultDays();
        boolean confirm = false;
        for (int i = 1; i < args.length; i++) {
            if (args[i].matches("\\d{1,4}")) {
                days = Math.max(1, Integer.parseInt(args[i]));
            } else if (args[i].equalsIgnoreCase("confirm")) {
                confirm = true;
            }
        }
        boolean giveBack = plugin.purge().returnBlocks();
        String action = plugin.msg().raw(giveBack ? "purge-action-return" : "purge-action-delete");
        List<PurgeService.Candidate> candidates = plugin.purge().candidates(days);
        if (candidates.isEmpty()) {
            plugin.msg().send(sender, "purge-nothing", "days", String.valueOf(days));
            return;
        }
        if (confirm) {
            int removed = plugin.purge().execute(days, giveBack, sender.getName());
            plugin.msg().send(sender, "purge-done", "count", String.valueOf(removed), "days", String.valueOf(days), "action", action);
            return;
        }
        Map<String, Integer> owners = PurgeService.owners(candidates);
        plugin.msg().sendPlain(sender, "purge-preview-header", "count", String.valueOf(candidates.size()),
                "days", String.valueOf(days), "owners", String.valueOf(owners.size()), "action", action);
        int shown = 0;
        for (Map.Entry<String, Integer> owner : owners.entrySet()) {
            if (shown++ >= 15) {
                plugin.msg().sendPlain(sender, "purge-preview-more", "count", String.valueOf(owners.size() - 15));
                break;
            }
            long maxDays = 0;
            for (PurgeService.Candidate candidate : candidates) {
                if (candidate.claim().ownerName().equals(owner.getKey())) {
                    maxDays = Math.max(maxDays, candidate.days());
                }
            }
            plugin.msg().sendPlain(sender, "purge-preview-owner", "player", owner.getKey(),
                    "count", String.valueOf(owner.getValue()), "days", String.valueOf(maxDays));
        }
        plugin.msg().sendPlain(sender, "purge-preview-confirm", "days", String.valueOf(days));
    }

    List<String> complete(String[] args) {
        if (args.length <= 1) {
            return ClaimCommand.filter(SUBCOMMANDS, args.length == 0 ? "" : args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            switch (sub) {
                case "info", "tp", "delete", "setowner" -> {
                    List<String> ids = new ArrayList<>();
                    for (Claim claim : plugin.claims().all()) {
                        ids.add(String.valueOf(claim.id()));
                    }
                    return ClaimCommand.filter(ids, args[1]);
                }
                case "list" -> {
                    return ClaimCommand.filter(plugin.claims().knownNames(), args[1]);
                }
                case "give" -> {
                    List<String> names = new ArrayList<>();
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        names.add(online.getName());
                    }
                    return ClaimCommand.filter(names, args[1]);
                }
                case "purge" -> {
                    return ClaimCommand.filter(List.of(String.valueOf(plugin.purge().defaultDays()), "7", "14", "60", "90"), args[1]);
                }
                default -> {
                    return List.of();
                }
            }
        }
        if (args.length == 3) {
            switch (sub) {
                case "setowner" -> {
                    return ClaimCommand.filter(plugin.claims().knownNames(), args[2]);
                }
                case "give" -> {
                    List<String> tiers = new ArrayList<>();
                    for (Tier tier : plugin.tiers().all()) {
                        tiers.add(tier.key());
                    }
                    return ClaimCommand.filter(tiers, args[2]);
                }
                case "purge" -> {
                    return ClaimCommand.filter(List.of("confirm"), args[2]);
                }
                default -> {
                    return List.of();
                }
            }
        }
        if (args.length == 4 && sub.equals("give")) {
            return ClaimCommand.filter(List.of("1", "8", "16", "64"), args[3]);
        }
        return List.of();
    }
}

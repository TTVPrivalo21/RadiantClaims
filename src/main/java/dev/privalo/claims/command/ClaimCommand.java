package dev.privalo.claims.command;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimFlag;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.FlagRegistry;
import dev.privalo.claims.gui.ClaimListMenu;
import dev.privalo.claims.gui.ClaimMenu;
import dev.privalo.claims.gui.FlagsMenu;
import dev.privalo.claims.gui.MembersMenu;
import dev.privalo.claims.gui.ShopMenu;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** /claim and its subcommands; /claim admin ... is handled by {@link AdminCommand}. /unclaim is an alias of /claim unclaim. */
public final class ClaimCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("help", "menu", "list", "info", "view", "shop", "chunk", "unclaim",
            "map", "sethome", "tp", "transfer", "add", "remove", "kick", "promote", "demote", "ban", "unban", "rename", "flags",
            "flag", "members", "upgrade", "delete", "admin");

    private final RadiantClaims plugin;
    private final AdminCommand admin;

    public ClaimCommand(RadiantClaims plugin) {
        this.plugin = plugin;
        this.admin = new AdminCommand(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("unclaim")) {
            if (sender instanceof Player player) {
                plugin.claims().unclaimChunk(player, player.getWorld(), player.getLocation().getBlockX() >> 4,
                        player.getLocation().getBlockZ() >> 4);
            } else {
                plugin.msg().send(sender, "players-only");
            }
            return true;
        }
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            if (!sender.hasPermission("radiantclaims.admin")) {
                plugin.msg().send(sender, "no-permission");
                return true;
            }
            admin.execute(sender, Arrays.copyOfRange(args, Math.min(1, args.length), args.length));
            return true;
        }
        if (sub.equals("help")) {
            plugin.msg().sendPlain(sender, "help");
            if (sender.hasPermission("radiantclaims.admin")) {
                plugin.msg().sendPlain(sender, "help-admin");
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            plugin.msg().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("radiantclaims.use")) {
            plugin.msg().send(player, "no-permission");
            return true;
        }
        String arg = args.length > 1 ? args[1] : null;
        switch (sub) {
            case "menu", "gui" -> openMain(player);
            case "list" -> new ClaimListMenu(plugin, player, 0).open();
            case "info" -> info(player, arg);
            case "view" -> view(player);
            case "shop" -> ShopMenu.openFor(plugin, player, null);
            case "chunk" -> plugin.claims().claimChunk(player, player.getWorld(), player.getLocation().getBlockX() >> 4,
                    player.getLocation().getBlockZ() >> 4);
            case "unclaim" -> plugin.claims().unclaimChunk(player, player.getWorld(), player.getLocation().getBlockX() >> 4,
                    player.getLocation().getBlockZ() >> 4);
            case "map" -> map(player);
            case "sethome" -> withClaim(player, claim -> plugin.actions().setHome(player, claim, false));
            case "tp", "home" -> teleport(player, arg);
            case "transfer" -> withTarget(player, arg, (claim, name) -> plugin.actions().transfer(player, claim, false, name));
            case "add", "invite", "trust" -> withTarget(player, arg, (claim, name) -> plugin.actions().addMember(player, claim, false, name));
            case "remove", "untrust", "kick" -> withTarget(player, arg, (claim, name) -> plugin.actions().kick(player, claim, false, name));
            case "promote", "demote" -> withTarget(player, arg, (claim, name) -> {
                var data = plugin.claims().findPlayer(name);
                if (data == null) {
                    plugin.msg().send(player, "player-unknown", "player", Text.escape(name));
                    return;
                }
                if (sub.equals("promote")) {
                    plugin.actions().promote(player, claim, false, data.uuid());
                } else {
                    plugin.actions().demote(player, claim, false, data.uuid());
                }
            });
            case "ban" -> withTarget(player, arg, (claim, name) -> plugin.actions().ban(player, claim, false, name));
            case "unban" -> withTarget(player, arg, (claim, name) -> plugin.actions().unban(player, claim, false, name));
            case "rename" -> {
                if (args.length < 2) {
                    plugin.msg().send(player, "usage", "usage", "/claim rename <nombre>");
                    return true;
                }
                String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                withClaim(player, claim -> plugin.actions().rename(player, claim, false, name));
            }
            case "flags" -> withClaim(player, claim -> new FlagsMenu(plugin, player, claim, plugin.claims().bypassing(player), 0).open());
            case "flag" -> flag(player, arg);
            case "members" -> withClaim(player, claim -> new MembersMenu(plugin, player, claim, plugin.claims().bypassing(player), 0).open());
            case "upgrade" -> withClaim(player, claim -> {
                if (plugin.actions().require(player, claim, ClaimRole.CO_OWNER, false)) {
                    plugin.claims().upgrade(player, claim);
                }
            });
            case "delete", "collect" -> withClaim(player, claim -> {
                if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                    plugin.msg().send(player, "delete-confirm-hint", "name", claim.name());
                    return;
                }
                plugin.actions().collect(player, claim, false);
            });
            default -> plugin.msg().send(player, "unknown-subcommand", "label", label);
        }
        return true;
    }

    private void openMain(Player player) {
        Claim claim = plugin.claims().at(player.getLocation());
        boolean bypass = plugin.claims().bypassing(player);
        if (claim != null && (bypass || claim.roleOf(player.getUniqueId()).atLeast(ClaimRole.MEMBER))) {
            new ClaimMenu(plugin, player, claim, bypass).open();
            return;
        }
        new ClaimListMenu(plugin, player, 0).open();
    }

    /** Claim the player stands in (message when none). */
    private Claim here(Player player) {
        Claim claim = plugin.claims().at(player.getLocation());
        if (claim == null) {
            plugin.msg().send(player, "not-in-claim");
        }
        return claim;
    }

    private void withClaim(Player player, java.util.function.Consumer<Claim> action) {
        Claim claim = here(player);
        if (claim != null) {
            action.accept(claim);
        }
    }

    private void withTarget(Player player, String name, java.util.function.BiConsumer<Claim, String> action) {
        if (name == null || name.isBlank()) {
            plugin.msg().send(player, "usage", "usage", "/claim <subcomando> <jugador>");
            return;
        }
        Claim claim = here(player);
        if (claim != null) {
            action.accept(claim, name);
        }
    }

    private void info(Player player, String arg) {
        Claim claim = arg != null && arg.matches("\\d+") ? plugin.claims().byId(Integer.parseInt(arg)) : plugin.claims().at(player.getLocation());
        if (claim == null) {
            plugin.msg().send(player, arg == null ? "not-in-claim" : "claim-not-found", "id", arg == null ? "" : arg);
            return;
        }
        sendInfo(plugin, player, claim, claim.roleOf(player.getUniqueId()));
    }

    /** Multi-line claim information (also used by /claim admin info). */
    static void sendInfo(RadiantClaims plugin, CommandSender sender, Claim claim, ClaimRole role) {
        StringBuilder flags = new StringBuilder();
        for (FlagRegistry.Settings settings : plugin.flags().visible()) {
            if (!flags.isEmpty()) {
                flags.append("<gray>, ");
            }
            flags.append(plugin.flags().value(claim, settings.flag()) ? "<#34D399>" : "<#6B7280>").append(settings.flag().key());
        }
        String[] base = plugin.menus().items().claimPlaceholders(claim, role);
        String[] kv = Arrays.copyOf(base, base.length + 2);
        kv[base.length] = "flags";
        kv[base.length + 1] = flags.toString();
        plugin.msg().sendPlain(sender, "info", kv);
    }

    private void view(Player player) {
        Claim claim = plugin.claims().at(player.getLocation());
        if (claim == null) {
            List<Claim> owned = plugin.claims().owned(player.getUniqueId());
            for (Claim candidate : owned) {
                if (candidate.world().equals(player.getWorld().getName())) {
                    claim = candidate;
                    break;
                }
            }
        }
        if (claim == null) {
            plugin.msg().send(player, "not-in-claim");
            return;
        }
        plugin.visualizer().show(player, claim);
    }

    private void teleport(Player player, String arg) {
        List<Claim> accessible = plugin.claims().accessible(player.getUniqueId());
        if (arg == null) {
            if (accessible.isEmpty()) {
                plugin.msg().send(player, "no-claims");
                return;
            }
            if (accessible.size() > 1) {
                new ClaimListMenu(plugin, player, 0).open();
                return;
            }
            plugin.teleports().teleport(player, accessible.get(0));
            return;
        }
        for (Claim claim : accessible) {
            if (String.valueOf(claim.id()).equals(arg) || claim.name().equalsIgnoreCase(arg)) {
                plugin.teleports().teleport(player, claim);
                return;
            }
        }
        plugin.msg().send(player, "claim-not-found", "id", Text.escape(arg));
    }

    private void flag(Player player, String key) {
        ClaimFlag flag = ClaimFlag.byKey(key);
        if (flag == null) {
            plugin.msg().send(player, "flag-unknown", "flag", key == null ? "?" : Text.escape(key));
            return;
        }
        withClaim(player, claim -> plugin.actions().toggleFlag(player, claim, plugin.claims().bypassing(player), flag));
    }

    /** Chat map of nearby chunks (claims of any kind are shown). */
    private void map(Player player) {
        int radiusX = Math.max(2, Math.min(15, plugin.getConfig().getInt("chunks.map-radius-x", 8)));
        int radiusZ = Math.max(2, Math.min(8, plugin.getConfig().getInt("chunks.map-radius-z", 4)));
        int centerX = player.getLocation().getBlockX() >> 4;
        int centerZ = player.getLocation().getBlockZ() >> 4;
        String world = player.getWorld().getName();
        plugin.msg().sendPlain(player, "map-header", "x", String.valueOf(centerX), "z", String.valueOf(centerZ));
        String hover = plugin.msg().raw("map-cell-hover");
        for (int dz = -radiusZ; dz <= radiusZ; dz++) {
            StringBuilder line = new StringBuilder();
            for (int dx = -radiusX; dx <= radiusX; dx++) {
                int cx = centerX + dx;
                int cz = centerZ + dz;
                Claim claim = plugin.claims().atChunk(world, cx, cz);
                String cell;
                if (dx == 0 && dz == 0) {
                    cell = plugin.msg().raw("map-cell-you");
                } else if (claim == null) {
                    cell = plugin.msg().raw("map-cell-wild");
                } else if (claim.owner().equals(player.getUniqueId())) {
                    cell = plugin.msg().raw("map-cell-own");
                } else if (claim.roleOf(player.getUniqueId()).atLeast(ClaimRole.MEMBER)) {
                    cell = plugin.msg().raw("map-cell-member");
                } else {
                    cell = plugin.msg().raw("map-cell-other");
                }
                String text = Messages.apply(hover, "x", String.valueOf(cx), "z", String.valueOf(cz),
                        "owner", claim == null ? "-" : claim.ownerName(), "name", claim == null ? "-" : Text.escape(claim.name()));
                line.append("<hover:show_text:'").append(text.replace("'", "")).append("'>").append(cell).append("</hover>");
            }
            player.sendMessage(Text.parse(line.toString()));
        }
        plugin.msg().sendPlain(player, "map-legend");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("unclaim")) {
            return List.of();
        }
        if (args.length == 1) {
            List<String> options = new ArrayList<>(SUBCOMMANDS);
            if (!sender.hasPermission("radiantclaims.admin")) {
                options.remove("admin");
            }
            return filter(options, args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin") && sender.hasPermission("radiantclaims.admin")) {
            return admin.complete(Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 2) {
            switch (sub) {
                case "transfer", "add", "invite", "trust", "remove", "untrust", "kick", "promote", "demote", "ban", "unban" -> {
                    List<String> names = new ArrayList<>();
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        names.add(online.getName());
                    }
                    return filter(names, args[1]);
                }
                case "flag" -> {
                    List<String> keys = new ArrayList<>();
                    for (FlagRegistry.Settings settings : plugin.flags().visible()) {
                        keys.add(settings.flag().key());
                    }
                    return filter(keys, args[1]);
                }
                case "tp", "home", "info" -> {
                    if (sender instanceof Player player) {
                        List<String> ids = new ArrayList<>();
                        for (Claim claim : plugin.claims().accessible(player.getUniqueId())) {
                            ids.add(String.valueOf(claim.id()));
                        }
                        return filter(ids, args[1]);
                    }
                    return List.of();
                }
                case "delete", "collect" -> {
                    return filter(List.of("confirm"), args[1]);
                }
                default -> {
                    return List.of();
                }
            }
        }
        return List.of();
    }

    static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(option);
            }
        }
        return out;
    }
}

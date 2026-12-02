package dev.privalo.claims.hook;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Locale;

/**
 * %radiantclaims_current_owner|name|id|tier|role%, %radiantclaims_owned_count%, %radiantclaims_max_claims%,
 * %radiantclaims_in_claim%. "current" is the claim the player is standing in.
 */
public final class ClaimsExpansion extends PlaceholderExpansion {

    private final RadiantClaims plugin;

    public ClaimsExpansion(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "radiantclaims";
    }

    @Override
    public String getAuthor() {
        return String.join(", ", plugin.getPluginMeta().getAuthors());
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer offline, String params) {
        if (offline == null) {
            return "";
        }
        String key = params.toLowerCase(Locale.ROOT);
        String none = plugin.getConfig().getString("placeholders.none", "-");
        switch (key) {
            case "owned_count":
                return String.valueOf(plugin.claims().owned(offline.getUniqueId()).size());
            case "max_claims": {
                Player online = offline.getPlayer();
                if (online == null) {
                    return none;
                }
                int max = plugin.claims().maxClaims(online);
                return max == Integer.MAX_VALUE ? "∞" : String.valueOf(max);
            }
            default:
                break;
        }
        Player player = offline.getPlayer();
        Claim claim = player == null ? null : plugin.claims().at(player.getLocation());
        return switch (key) {
            case "in_claim" -> claim != null ? plugin.getConfig().getString("placeholders.in-claim", "true")
                    : plugin.getConfig().getString("placeholders.not-in-claim", "false");
            case "current_owner" -> claim == null ? none : claim.ownerName();
            case "current_name" -> claim == null ? none : claim.name();
            case "current_id" -> claim == null ? none : String.valueOf(claim.id());
            case "current_tier" -> claim == null ? none : plugin.menus().items().tierLabel(claim);
            case "current_role" -> {
                if (claim == null) {
                    yield none;
                }
                ClaimRole role = claim.roleOf(player.getUniqueId());
                yield plugin.menus().items().roleName(role);
            }
            default -> null;
        };
    }
}

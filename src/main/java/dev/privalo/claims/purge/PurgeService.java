package dev.privalo.claims.purge;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimManager;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Inactivity purge. By default (purge.auto-enabled: false) it only runs when staff asks for it, always after a
 * preview of the candidates; servers can enable the periodic check. RETURN keeps the protection block for the
 * owner (given on their next join), DELETE removes it. Every purged claim is logged to the console.
 */
public final class PurgeService {

    /** A claim whose owner has been offline for {@code days} days. */
    public record Candidate(Claim claim, long days) {
    }

    private final RadiantClaims plugin;
    private BukkitTask autoTask;

    public PurgeService(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public int defaultDays() {
        return Math.max(1, plugin.getConfig().getInt("purge.inactive-days", 30));
    }

    public boolean returnBlocks() {
        return !plugin.getConfig().getString("purge.action", "RETURN").trim().equalsIgnoreCase("DELETE");
    }

    /** Claims whose owner is offline and was last seen {@code days} or more days ago (oldest first). */
    public List<Candidate> candidates(int days) {
        Set<String> exempt = new HashSet<>();
        for (String entry : plugin.getConfig().getStringList("purge.exempt-players")) {
            exempt.add(entry.toLowerCase(Locale.ROOT));
        }
        long now = System.currentTimeMillis();
        List<Candidate> list = new ArrayList<>();
        for (Claim claim : plugin.claims().all()) {
            if (Bukkit.getPlayer(claim.owner()) != null || exempt.contains(claim.ownerName().toLowerCase(Locale.ROOT))
                    || exempt.contains(claim.owner().toString())) {
                continue;
            }
            long last = plugin.claims().lastSeen(claim.owner());
            if (last <= 0) {
                last = claim.created();
            }
            long inactive = (now - last) / 86_400_000L;
            if (inactive >= days) {
                list.add(new Candidate(claim, inactive));
            }
        }
        list.sort(Comparator.comparingLong(Candidate::days).reversed());
        return list;
    }

    /** Owner name → number of claims among the candidates. */
    public static Map<String, Integer> owners(List<Candidate> candidates) {
        Map<String, Integer> owners = new LinkedHashMap<>();
        for (Candidate candidate : candidates) {
            owners.merge(candidate.claim().ownerName(), 1, Integer::sum);
        }
        return owners;
    }

    /** Purges every candidate; returns how many claims were removed. */
    public int execute(int days, boolean giveBack, String actor) {
        List<Candidate> candidates = candidates(days);
        String action = giveBack ? "RETURN" : "DELETE";
        for (Candidate candidate : candidates) {
            Claim claim = candidate.claim();
            plugin.claims().delete(claim, giveBack ? ClaimManager.Drop.PENDING : ClaimManager.Drop.DESTROY, null);
            plugin.getLogger().info("[Purga] #" + claim.id() + " '" + claim.name() + "' de " + claim.ownerName() + " ("
                    + candidate.days() + " días inactivo, " + claim.world() + " " + claim.protectorX() + ", " + claim.protectorY()
                    + ", " + claim.protectorZ() + ") eliminado [" + action + "] por " + actor + ".");
        }
        plugin.getLogger().info("[Purga] " + actor + ": " + candidates.size() + " terreno(s) con ≥ " + days
                + " días de inactividad eliminados (" + action + ").");
        if (!candidates.isEmpty()) {
            plugin.claims().flush();
        }
        return candidates.size();
    }

    /** (Re)schedules the automatic purge when purge.auto-enabled is true. */
    public void reload() {
        if (autoTask != null) {
            autoTask.cancel();
            autoTask = null;
        }
        if (!plugin.getConfig().getBoolean("purge.auto-enabled", false)) {
            return;
        }
        long hours = Math.max(1, plugin.getConfig().getLong("purge.check-interval-hours", 24));
        long period = hours * 3600L * 20L;
        autoTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> execute(defaultDays(), returnBlocks(), "AUTO"),
                20L * 300L, period);
        plugin.getLogger().info("Purga automática activa: cada " + hours + " h, terrenos con ≥ " + defaultDays() + " días inactivos.");
    }

    public void shutdown() {
        if (autoTask != null) {
            autoTask.cancel();
            autoTask = null;
        }
    }
}

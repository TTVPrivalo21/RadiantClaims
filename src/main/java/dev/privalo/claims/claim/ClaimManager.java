package dev.privalo.claims.claim;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.storage.ClaimSnapshot;
import dev.privalo.claims.storage.PlayerSnapshot;
import dev.privalo.claims.storage.StorageService;
import dev.privalo.claims.util.Durations;
import dev.privalo.claims.util.Fx;
import dev.privalo.claims.util.Locs;
import dev.privalo.claims.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every claim in memory with a per-chunk spatial index (lookups are O(claims in that chunk)), the rules to
 * create, extend, upgrade and remove claims, player data (last seen, pending blocks) and the dirty tracking
 * that the autosave task flushes to the storage thread.
 */
public final class ClaimManager implements Listener {

    /** What happens to the protection block when a claim is removed. */
    public enum Drop {
        /** The block is given to a player now (collect). */
        GIVE,
        /** The block is stored for the owner and given on their next join (purge RETURN). */
        PENDING,
        /** The block disappears. */
        DESTROY
    }

    private final RadiantClaims plugin;
    private final Map<Integer, Claim> claims = new LinkedHashMap<>();
    private final Map<String, Map<Long, List<Claim>>> index = new HashMap<>();
    private final Map<Integer, List<Long>> indexed = new HashMap<>();
    private final Map<String, Claim> protectors = new HashMap<>();
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private final Set<Integer> dirtyClaims = new LinkedHashSet<>();
    private final Set<UUID> dirtyPlayers = new LinkedHashSet<>();
    private final Set<UUID> bypass = new HashSet<>();
    private final Map<UUID, Map<String, Long>> placeCooldowns = new HashMap<>();
    private int nextId = 1;
    private BukkitTask saveTask;

    public ClaimManager(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    // ── lifecycle ──

    public void load(StorageService.Loaded loaded) {
        claims.clear();
        index.clear();
        indexed.clear();
        protectors.clear();
        players.clear();
        for (ClaimSnapshot snapshot : loaded.claims()) {
            Claim claim = Claim.fromSnapshot(snapshot);
            claims.put(claim.id(), claim);
            reindex(claim);
            nextId = Math.max(nextId, claim.id() + 1);
        }
        for (PlayerSnapshot snapshot : loaded.players()) {
            players.put(snapshot.uuid(), PlayerData.fromSnapshot(snapshot));
        }
        long now = System.currentTimeMillis();
        for (Player online : Bukkit.getOnlinePlayers()) {
            touch(online, now);
        }
    }

    /** (Re)starts the autosave task with storage.save-interval. */
    public void startAutosave() {
        if (saveTask != null) {
            saveTask.cancel();
        }
        long seconds = Math.max(10, Durations.seconds(plugin.getConfig().getString("storage.save-interval", "60s"), 60));
        saveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flush, seconds * 20L, seconds * 20L);
    }

    /** Sends every changed claim and player to the storage thread. */
    public void flush() {
        if (!dirtyClaims.isEmpty()) {
            List<ClaimSnapshot> snapshots = new ArrayList<>();
            for (int id : dirtyClaims) {
                Claim claim = claims.get(id);
                if (claim != null) {
                    snapshots.add(claim.snapshot());
                }
            }
            dirtyClaims.clear();
            plugin.storage().saveClaims(snapshots);
        }
        if (!dirtyPlayers.isEmpty()) {
            List<PlayerSnapshot> snapshots = new ArrayList<>();
            for (UUID uuid : dirtyPlayers) {
                PlayerData data = players.get(uuid);
                if (data != null) {
                    snapshots.add(data.snapshot());
                }
            }
            dirtyPlayers.clear();
            plugin.storage().savePlayers(snapshots);
        }
    }

    public void shutdown() {
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
        long now = System.currentTimeMillis();
        for (Player online : Bukkit.getOnlinePlayers()) {
            touch(online, now);
        }
        flush();
    }

    public void markDirty(Claim claim) {
        dirtyClaims.add(claim.id());
    }

    // ── spatial index ──

    private void reindex(Claim claim) {
        unindex(claim);
        List<Long> keys = claim.touchedChunks();
        Map<Long, List<Claim>> world = index.computeIfAbsent(claim.world(), k -> new HashMap<>());
        for (long key : keys) {
            world.computeIfAbsent(key, k -> new ArrayList<>(2)).add(claim);
        }
        indexed.put(claim.id(), keys);
        if (claim.type() == ClaimType.BLOCK) {
            protectors.put(blockKey(claim.world(), claim.protectorX(), claim.protectorY(), claim.protectorZ()), claim);
        }
    }

    private void unindex(Claim claim) {
        List<Long> keys = indexed.remove(claim.id());
        Map<Long, List<Claim>> world = index.get(claim.world());
        if (keys != null && world != null) {
            for (long key : keys) {
                List<Claim> list = world.get(key);
                if (list != null) {
                    list.remove(claim);
                    if (list.isEmpty()) {
                        world.remove(key);
                    }
                }
            }
        }
        protectors.values().remove(claim);
    }

    private static String blockKey(String world, int x, int y, int z) {
        return world + ':' + x + ':' + y + ':' + z;
    }

    // ── lookups ──

    public Claim at(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        return at(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public Claim at(String world, int x, int y, int z) {
        Map<Long, List<Claim>> chunks = index.get(world);
        if (chunks == null) {
            return null;
        }
        List<Claim> list = chunks.get(Box.chunkKey(x >> 4, z >> 4));
        if (list == null) {
            return null;
        }
        for (Claim claim : list) {
            if (claim.contains(world, x, y, z)) {
                return claim;
            }
        }
        return null;
    }

    /** Any claim touching that chunk column (chunk map). */
    public Claim atChunk(String world, int chunkX, int chunkZ) {
        Map<Long, List<Claim>> chunks = index.get(world);
        List<Claim> list = chunks == null ? null : chunks.get(Box.chunkKey(chunkX, chunkZ));
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /** Claims touching a chunk column (copy). */
    public List<Claim> inChunk(String world, int chunkX, int chunkZ) {
        Map<Long, List<Claim>> chunks = index.get(world);
        List<Claim> list = chunks == null ? null : chunks.get(Box.chunkKey(chunkX, chunkZ));
        return list == null ? List.of() : new ArrayList<>(list);
    }

    public Claim protectorAt(Block block) {
        return protectors.get(blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public Claim byId(int id) {
        return claims.get(id);
    }

    public Collection<Claim> all() {
        return Collections.unmodifiableCollection(claims.values());
    }

    public List<Claim> owned(UUID owner) {
        List<Claim> list = new ArrayList<>();
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(owner)) {
                list.add(claim);
            }
        }
        return list;
    }

    /** Claims owned plus claims where the player is a member (owned first). */
    public List<Claim> accessible(UUID uuid) {
        List<Claim> list = owned(uuid);
        for (Claim claim : claims.values()) {
            ClaimRole role = claim.roleOf(uuid);
            if (role != ClaimRole.OWNER && role.atLeast(ClaimRole.MEMBER)) {
                list.add(claim);
            }
        }
        return list;
    }

    /** Claims intersecting the box, ignoring {@code ignore}; other owners count with the configured gap. */
    public Claim firstOverlap(String world, Box box, Claim ignore, UUID owner) {
        int gap = Math.max(0, plugin.getConfig().getInt("claims.min-gap", 0));
        Box wide = box.expand(gap);
        Map<Long, List<Claim>> chunks = index.get(world);
        if (chunks == null) {
            return null;
        }
        for (int cx = wide.minX() >> 4; cx <= wide.maxX() >> 4; cx++) {
            for (int cz = wide.minZ() >> 4; cz <= wide.maxZ() >> 4; cz++) {
                List<Claim> list = chunks.get(Box.chunkKey(cx, cz));
                if (list == null) {
                    continue;
                }
                for (Claim claim : list) {
                    if (claim == ignore) {
                        continue;
                    }
                    Box test = claim.owner().equals(owner) ? box : wide;
                    if (claim.intersects(world, test)) {
                        return claim;
                    }
                }
            }
        }
        return null;
    }

    /** Effective role: OWNER for players in bypass mode. */
    public ClaimRole role(Player player, Claim claim) {
        if (bypassing(player)) {
            return ClaimRole.OWNER;
        }
        return claim.roleOf(player.getUniqueId());
    }

    // ── limits ──

    /** Highest radiantclaims.limit.&lt;n&gt; (unlimited → no limit), or limits.default-claims. */
    public int maxClaims(Player player) {
        return permissionLimit(player, "radiantclaims.limit.", plugin.getConfig().getInt("limits.default-claims", 3));
    }

    /** Highest radiantclaims.chunks.&lt;n&gt;, or chunks.max-per-player. */
    public int maxChunks(Player player) {
        return permissionLimit(player, "radiantclaims.chunks.", plugin.getConfig().getInt("chunks.max-per-player", 16));
    }

    private static int permissionLimit(Player player, String prefix, int fallback) {
        if (player.hasPermission(prefix + "unlimited")) {
            return Integer.MAX_VALUE;
        }
        int best = -1;
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            String permission = info.getPermission().toLowerCase(Locale.ROOT);
            if (info.getValue() && permission.startsWith(prefix)) {
                String number = permission.substring(prefix.length());
                if (number.matches("\\d{1,6}")) {
                    best = Math.max(best, Integer.parseInt(number));
                }
            }
        }
        return best >= 0 ? best : fallback;
    }

    public int countTier(UUID owner, String tier) {
        int count = 0;
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(owner) && claim.tier().equalsIgnoreCase(tier)) {
                count++;
            }
        }
        return count;
    }

    public int countChunks(UUID owner) {
        int count = 0;
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(owner) && claim.type() == ClaimType.CHUNK) {
                count += claim.chunks().size();
            }
        }
        return count;
    }

    public boolean worldDisabled(World world) {
        for (String name : plugin.getConfig().getStringList("claims.disabled-worlds")) {
            if (name.equalsIgnoreCase(world.getName())) {
                return true;
            }
        }
        return false;
    }

    // ── creation ──

    /** Creates a claim around a just-placed protection block; returns null (message sent) when not allowed. */
    public Claim createBlockClaim(Player player, Tier tier, Block block) {
        World world = block.getWorld();
        UUID uuid = player.getUniqueId();
        if (worldDisabled(world)) {
            plugin.msg().send(player, "world-disabled");
            return null;
        }
        if (tier.hasPermission() && !player.hasPermission(tier.permission())) {
            plugin.msg().send(player, "tier-no-permission", "permission", tier.permission());
            return null;
        }
        long now = System.currentTimeMillis();
        Long until = placeCooldowns.getOrDefault(uuid, Map.of()).get(tier.key());
        if (until != null && until > now && !player.hasPermission("radiantclaims.bypass")) {
            plugin.msg().send(player, "place-cooldown", "time", dev.privalo.claims.util.Text.time((until - now + 999) / 1000));
            return null;
        }
        int max = maxClaims(player);
        if (owned(uuid).size() >= max) {
            plugin.msg().send(player, "limit-reached", "max", String.valueOf(max));
            return null;
        }
        if (tier.maxPerPlayer() > 0 && countTier(uuid, tier.key()) >= tier.maxPerPlayer()) {
            plugin.msg().send(player, "tier-limit-reached", "max", String.valueOf(tier.maxPerPlayer()));
            return null;
        }
        Box box = tier.boxAt(world, block.getX(), block.getY(), block.getZ());
        Claim overlap = firstOverlap(world.getName(), box, null, uuid);
        if (overlap != null) {
            plugin.msg().send(player, "overlap-claim", "owner", overlap.ownerName(), "name", overlap.name());
            return null;
        }
        if (plugin.worldGuard().blocks(world, box)) {
            plugin.msg().send(player, "overlap-region");
            return null;
        }
        int id = nextId++;
        String name = Messages.apply(plugin.getConfig().getString("claims.default-name", "%player% #%id%"),
                "player", player.getName(), "id", String.valueOf(id));
        Claim claim = new Claim(id, uuid, player.getName(), name, world.getName(), ClaimType.BLOCK, tier.key(),
                block.getX(), block.getY(), block.getZ(), box, now);
        claim.setHologram(plugin.getConfig().getBoolean("holograms.default-visible", true));
        claims.put(id, claim);
        reindex(claim);
        markDirty(claim);
        if (tier.placeCooldownSeconds() > 0) {
            placeCooldowns.computeIfAbsent(uuid, k -> new HashMap<>()).put(tier.key(), now + tier.placeCooldownSeconds() * 1000L);
        }
        plugin.msg().send(player, "claim-created", "name", claim.name(), "id", String.valueOf(id),
                "size", plugin.tiers().size(tier));
        Fx.sound(player, plugin.getConfig().getString("sounds.claim-created", ""));
        Fx.burst(block.getLocation().add(0.5, 1.2, 0.5));
        plugin.holograms().refresh(claim);
        if (plugin.getConfig().getBoolean("visual.show-on-create", true)) {
            plugin.visualizer().show(player, claim);
        }
        return claim;
    }

    /** /claim chunk: claims the chunk (extends an adjacent own chunk claim or starts a new one). */
    public Claim claimChunk(Player player, World world, int chunkX, int chunkZ) {
        UUID uuid = player.getUniqueId();
        if (!plugin.getConfig().getBoolean("chunks.enabled", true)) {
            plugin.msg().send(player, "chunks-disabled");
            return null;
        }
        if (!player.hasPermission("radiantclaims.chunk")) {
            plugin.msg().send(player, "no-permission");
            return null;
        }
        if (worldDisabled(world)) {
            plugin.msg().send(player, "world-disabled");
            return null;
        }
        Box box = Box.chunk(chunkX, chunkZ, world.getMinHeight(), world.getMaxHeight() - 1);
        Claim existing = firstOverlap(world.getName(), box, null, uuid);
        if (existing != null) {
            plugin.msg().send(player, existing.owner().equals(uuid) ? "chunk-already-yours" : "chunk-taken",
                    "owner", existing.ownerName(), "name", existing.name());
            return null;
        }
        if (plugin.worldGuard().blocks(world, box)) {
            plugin.msg().send(player, "overlap-region");
            return null;
        }
        int maxChunks = maxChunks(player);
        if (countChunks(uuid) >= maxChunks) {
            plugin.msg().send(player, "chunk-limit", "max", String.valueOf(maxChunks));
            return null;
        }
        long key = Box.chunkKey(chunkX, chunkZ);
        Claim target = null;
        boolean hasChunkClaims = false;
        for (Claim claim : owned(uuid)) {
            if (claim.type() != ClaimType.CHUNK || !claim.world().equals(world.getName())) {
                continue;
            }
            hasChunkClaims = true;
            if (claim.chunks().contains(Box.chunkKey(chunkX + 1, chunkZ)) || claim.chunks().contains(Box.chunkKey(chunkX - 1, chunkZ))
                    || claim.chunks().contains(Box.chunkKey(chunkX, chunkZ + 1)) || claim.chunks().contains(Box.chunkKey(chunkX, chunkZ - 1))) {
                target = claim;
                break;
            }
        }
        if (target == null) {
            if (hasChunkClaims && !plugin.getConfig().getBoolean("chunks.allow-separate", true)) {
                plugin.msg().send(player, "chunk-not-adjacent");
                return null;
            }
            int max = maxClaims(player);
            if (owned(uuid).size() >= max) {
                plugin.msg().send(player, "limit-reached", "max", String.valueOf(max));
                return null;
            }
        }
        double price = Math.max(0, plugin.getConfig().getDouble("chunks.price-per-chunk", 0));
        if (!plugin.economy().charge(player, price)) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (target == null) {
            int id = nextId++;
            String name = Messages.apply(plugin.getConfig().getString("claims.default-name", "%player% #%id%"),
                    "player", player.getName(), "id", String.valueOf(id));
            Location surface = Locs.surface(world, (chunkX << 4) + 8, (chunkZ << 4) + 8, null);
            target = new Claim(id, uuid, player.getName(), name, world.getName(), ClaimType.CHUNK, "",
                    surface.getBlockX(), surface.getBlockY(), surface.getBlockZ(), box, now);
            target.setHologram(false);
            target.addChunk(key);
            claims.put(id, target);
        } else {
            target.addChunk(key);
        }
        target.recomputeChunkBox(world.getMinHeight(), world.getMaxHeight() - 1);
        reindex(target);
        markDirty(target);
        plugin.msg().send(player, "chunk-claimed", "x", String.valueOf(chunkX), "z", String.valueOf(chunkZ),
                "name", target.name(), "price", plugin.economy().format(price),
                "chunks", String.valueOf(countChunks(uuid)), "max", maxChunks == Integer.MAX_VALUE ? "∞" : String.valueOf(maxChunks));
        Fx.sound(player, plugin.getConfig().getString("sounds.claim-created", ""));
        if (plugin.getConfig().getBoolean("visual.show-on-create", true)) {
            plugin.visualizer().show(player, target);
        }
        return target;
    }

    /** /unclaim: removes one chunk from a chunk claim (the claim is deleted when it was the last one). */
    public boolean unclaimChunk(Player player, World world, int chunkX, int chunkZ) {
        Claim claim = atChunk(world.getName(), chunkX, chunkZ);
        if (claim == null) {
            plugin.msg().send(player, "not-in-claim");
            return false;
        }
        if (claim.type() != ClaimType.CHUNK) {
            plugin.msg().send(player, "unclaim-block-claim");
            return false;
        }
        if (!role(player, claim).atLeast(ClaimRole.OWNER)) {
            plugin.msg().send(player, "owner-only");
            return false;
        }
        if (!claim.removeChunk(Box.chunkKey(chunkX, chunkZ))) {
            plugin.msg().send(player, "not-in-claim");
            return false;
        }
        if (claim.chunks().isEmpty()) {
            delete(claim, Drop.DESTROY, null);
        } else {
            claim.recomputeChunkBox(world.getMinHeight(), world.getMaxHeight() - 1);
            Location home = Locs.parse(claim.home());
            if (home != null && !claim.contains(world.getName(), home.getBlockX(), home.getBlockY(), home.getBlockZ())) {
                claim.setHome("");
            }
            reindex(claim);
            markDirty(claim);
        }
        plugin.msg().send(player, "chunk-unclaimed", "x", String.valueOf(chunkX), "z", String.valueOf(chunkZ));
        Fx.sound(player, plugin.getConfig().getString("sounds.claim-removed", ""));
        return true;
    }

    // ── upgrade ──

    /** Next tier for a block claim, or null (chunk claim, unknown or top tier). */
    public Tier nextTier(Claim claim) {
        if (claim.type() != ClaimType.BLOCK) {
            return null;
        }
        Tier current = plugin.tiers().get(claim.tier());
        return current == null ? null : plugin.tiers().next(current);
    }

    /** Upgrades the protection block to the next tier keeping members, roles, name, home and flags. */
    public boolean upgrade(Player player, Claim claim) {
        if (claim.type() != ClaimType.BLOCK) {
            plugin.msg().send(player, "upgrade-chunk-claim");
            return false;
        }
        Tier current = plugin.tiers().get(claim.tier());
        if (current == null) {
            plugin.msg().send(player, "upgrade-unknown-tier", "tier", claim.tier());
            return false;
        }
        Tier next = plugin.tiers().next(current);
        if (next == null) {
            plugin.msg().send(player, "upgrade-max");
            return false;
        }
        if (next.hasPermission() && !player.hasPermission(next.permission()) && !bypassing(player)) {
            plugin.msg().send(player, "tier-no-permission", "permission", next.permission());
            return false;
        }
        World world = Bukkit.getWorld(claim.world());
        if (world == null) {
            plugin.msg().send(player, "world-not-loaded", "world", claim.world());
            return false;
        }
        if (next.maxPerPlayer() > 0 && countTier(claim.owner(), next.key()) >= next.maxPerPlayer()) {
            plugin.msg().send(player, "tier-limit-reached", "max", String.valueOf(next.maxPerPlayer()));
            return false;
        }
        Box box = next.boxAt(world, claim.protectorX(), claim.protectorY(), claim.protectorZ());
        Claim overlap = firstOverlap(world.getName(), box, claim, claim.owner());
        if (overlap != null) {
            plugin.msg().send(player, "upgrade-overlap", "owner", overlap.ownerName(), "name", overlap.name());
            return false;
        }
        if (plugin.worldGuard().blocks(world, box)) {
            plugin.msg().send(player, "overlap-region");
            return false;
        }
        double cost = plugin.tiers().upgradeCost(current, next);
        if (!plugin.economy().charge(player, cost)) {
            return false;
        }
        claim.setTier(next.key());
        claim.setBox(box);
        reindex(claim);
        markDirty(claim);
        Block block = world.getBlockAt(claim.protectorX(), claim.protectorY(), claim.protectorZ());
        block.setType(next.material(), false);
        plugin.holograms().refresh(claim);
        plugin.msg().send(player, "claim-upgraded", "name", claim.name(), "tier", next.key(),
                "size", plugin.tiers().size(next), "price", plugin.economy().format(cost));
        Fx.sound(player, plugin.getConfig().getString("sounds.claim-upgraded", ""));
        Fx.burst(block.getLocation().add(0.5, 1.2, 0.5));
        plugin.visualizer().show(player, claim);
        return true;
    }

    // ── removal / ownership ──

    /**
     * Deletes a claim. BLOCK claims lose their physical protection block; {@code drop} decides whether the
     * item goes to {@code receiver} now, waits for the owner's next join, or disappears.
     */
    public void delete(Claim claim, Drop drop, Player receiver) {
        claims.remove(claim.id());
        unindex(claim);
        dirtyClaims.remove(claim.id());
        plugin.storage().deleteClaim(claim.id());
        plugin.holograms().remove(claim);
        plugin.visualizer().forget(claim);
        if (claim.type() != ClaimType.BLOCK) {
            return;
        }
        Tier tier = plugin.tiers().get(claim.tier());
        World world = Bukkit.getWorld(claim.world());
        if (world != null) {
            Block block = world.getBlockAt(claim.protectorX(), claim.protectorY(), claim.protectorZ());
            if (tier == null || block.getType() == tier.material()) {
                block.setType(org.bukkit.Material.AIR, false);
            }
        }
        if (tier == null) {
            return;
        }
        if (drop == Drop.GIVE && receiver != null) {
            give(receiver, plugin.tiers().item(tier, 1));
        } else if (drop == Drop.PENDING || (drop == Drop.GIVE && receiver == null)) {
            PlayerData data = players.computeIfAbsent(claim.owner(), k -> new PlayerData(k, claim.ownerName(), 0));
            data.addPending(tier.key(), 1);
            dirtyPlayers.add(claim.owner());
        }
    }

    /** Gives an item, dropping what does not fit at the player's feet. */
    public static void give(Player player, ItemStack item) {
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
    }

    /** Changes the owner (transfer or admin setowner); the old owner stays as CO_OWNER when asked. */
    public void transfer(Claim claim, UUID newOwner, String newOwnerName, boolean keepPrevious) {
        claim.transfer(newOwner, newOwnerName, keepPrevious);
        markDirty(claim);
        plugin.holograms().refresh(claim);
    }

    // ── bypass ──

    public boolean bypassing(Player player) {
        return bypass.contains(player.getUniqueId()) && player.hasPermission("radiantclaims.bypass");
    }

    /** Toggles bypass mode; returns the new state. */
    public boolean toggleBypass(Player player) {
        if (!bypass.remove(player.getUniqueId())) {
            bypass.add(player.getUniqueId());
            return true;
        }
        return false;
    }

    // ── players ──

    public PlayerData data(UUID uuid) {
        return players.get(uuid);
    }

    /** Last time seen in ms (online players: now; unknown: 0). */
    public long lastSeen(UUID uuid) {
        if (Bukkit.getPlayer(uuid) != null) {
            return System.currentTimeMillis();
        }
        PlayerData data = players.get(uuid);
        return data == null ? 0 : data.lastSeen();
    }

    /** Known player by name (online first, then stored data), or null. */
    public PlayerData findPlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            touch(online, System.currentTimeMillis());
            return players.get(online.getUniqueId());
        }
        for (PlayerData data : players.values()) {
            if (data.name().equalsIgnoreCase(name)) {
                return data;
            }
        }
        return null;
    }

    /** Names of every stored player (tab completion of offline names). */
    public List<String> knownNames() {
        List<String> names = new ArrayList<>();
        for (PlayerData data : players.values()) {
            names.add(data.name());
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    private void touch(Player player, long now) {
        PlayerData data = players.computeIfAbsent(player.getUniqueId(), k -> new PlayerData(k, player.getName(), now));
        data.setName(player.getName());
        data.setLastSeen(now);
        dirtyPlayers.add(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        touch(player, System.currentTimeMillis());
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(player.getUniqueId()) && !claim.ownerName().equals(player.getName())) {
                claim.setOwnerName(player.getName());
                markDirty(claim);
            }
        }
        PlayerData data = players.get(player.getUniqueId());
        if (data == null || data.pending().isEmpty()) {
            return;
        }
        Map<String, Integer> pending = new LinkedHashMap<>(data.pending());
        data.clearPending();
        dirtyPlayers.add(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            int total = 0;
            for (Map.Entry<String, Integer> entry : pending.entrySet()) {
                Tier tier = plugin.tiers().get(entry.getKey());
                if (tier == null) {
                    continue;
                }
                int left = entry.getValue();
                while (left > 0) {
                    int amount = Math.min(64, left);
                    give(player, plugin.tiers().item(tier, amount));
                    left -= amount;
                    total += amount;
                }
            }
            if (total > 0) {
                plugin.msg().send(player, "pending-delivered", "amount", String.valueOf(total));
            }
        }, 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        touch(event.getPlayer(), System.currentTimeMillis());
        placeCooldowns.remove(event.getPlayer().getUniqueId());
    }
}

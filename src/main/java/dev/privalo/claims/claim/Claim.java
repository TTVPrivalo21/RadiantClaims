package dev.privalo.claims.claim;

import dev.privalo.claims.storage.ClaimSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One claim. Only touched on the main thread; {@link #snapshot()} produces the immutable copy the storage
 * thread writes. Flags store only explicit values: missing ones follow flags.yml defaults.
 */
public final class Claim {

    /** A member: last known name and role. */
    public static final class Member {
        private String name;
        private ClaimRole role;

        Member(String name, ClaimRole role) {
            this.name = name;
            this.role = role;
        }

        public String name() {
            return name == null ? "?" : name;
        }

        public ClaimRole role() {
            return role;
        }
    }

    private final int id;
    private final String world;
    private final ClaimType type;
    private final long created;
    private UUID owner;
    private String ownerName;
    private String name;
    private String tier;
    private int protectorX;
    private int protectorY;
    private int protectorZ;
    private Box box;
    private final Set<Long> chunks = new LinkedHashSet<>();
    private final Map<UUID, Member> members = new LinkedHashMap<>();
    private final Map<UUID, String> banned = new LinkedHashMap<>();
    private final Map<ClaimFlag, Boolean> flags = new EnumMap<>(ClaimFlag.class);
    private String home = "";
    private boolean hologram = true;

    public Claim(int id, UUID owner, String ownerName, String name, String world, ClaimType type, String tier,
                 int protectorX, int protectorY, int protectorZ, Box box, long created) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.name = name;
        this.world = world;
        this.type = type;
        this.tier = tier == null ? "" : tier;
        this.protectorX = protectorX;
        this.protectorY = protectorY;
        this.protectorZ = protectorZ;
        this.box = box;
        this.created = created;
    }

    // ── geometry ──

    public boolean contains(String worldName, int x, int y, int z) {
        if (!world.equals(worldName) || !box.contains(x, y, z)) {
            return false;
        }
        return type == ClaimType.BLOCK || chunks.contains(Box.chunkKey(x >> 4, z >> 4));
    }

    /** True when any block of {@code other} (same world) belongs to this claim. */
    public boolean intersects(String worldName, Box other) {
        if (!world.equals(worldName) || !box.intersects(other)) {
            return false;
        }
        if (type == ClaimType.BLOCK) {
            return true;
        }
        for (int cx = other.minX() >> 4; cx <= other.maxX() >> 4; cx++) {
            for (int cz = other.minZ() >> 4; cz <= other.maxZ() >> 4; cz++) {
                if (chunks.contains(Box.chunkKey(cx, cz))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Chunk keys this claim touches (for the spatial index). */
    public List<Long> touchedChunks() {
        if (type == ClaimType.CHUNK) {
            return new ArrayList<>(chunks);
        }
        List<Long> keys = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                keys.add(Box.chunkKey(cx, cz));
            }
        }
        return keys;
    }

    /** Recomputes the bounding box of a chunk claim after chunks were added or removed. */
    void recomputeChunkBox(int minY, int maxY) {
        if (chunks.isEmpty()) {
            return;
        }
        int minCx = Integer.MAX_VALUE;
        int minCz = Integer.MAX_VALUE;
        int maxCx = Integer.MIN_VALUE;
        int maxCz = Integer.MIN_VALUE;
        for (long key : chunks) {
            minCx = Math.min(minCx, Box.keyX(key));
            maxCx = Math.max(maxCx, Box.keyX(key));
            minCz = Math.min(minCz, Box.keyZ(key));
            maxCz = Math.max(maxCz, Box.keyZ(key));
        }
        box = new Box(minCx << 4, minY, minCz << 4, (maxCx << 4) + 15, maxY, (maxCz << 4) + 15);
    }

    /** Horizontal area in blocks (box area for BLOCK, 256 per chunk for CHUNK). */
    public int area() {
        return type == ClaimType.CHUNK ? chunks.size() * 256 : box.sizeX() * box.sizeZ();
    }

    // ── roles ──

    public ClaimRole roleOf(UUID uuid) {
        if (uuid == null) {
            return ClaimRole.VISITOR;
        }
        if (uuid.equals(owner)) {
            return ClaimRole.OWNER;
        }
        Member member = members.get(uuid);
        return member == null ? ClaimRole.VISITOR : member.role;
    }

    public void setMember(UUID uuid, String playerName, ClaimRole role) {
        if (role == null || role == ClaimRole.VISITOR || role == ClaimRole.OWNER) {
            members.remove(uuid);
            return;
        }
        Member member = members.get(uuid);
        if (member == null) {
            members.put(uuid, new Member(playerName, role));
        } else {
            member.role = role;
            if (playerName != null && !playerName.isEmpty()) {
                member.name = playerName;
            }
        }
    }

    public boolean removeMember(UUID uuid) {
        return members.remove(uuid) != null;
    }

    public Map<UUID, Member> members() {
        return Collections.unmodifiableMap(members);
    }

    public boolean isBanned(UUID uuid) {
        return banned.containsKey(uuid);
    }

    public void ban(UUID uuid, String playerName) {
        banned.put(uuid, playerName);
        members.remove(uuid);
    }

    public boolean unban(UUID uuid) {
        return banned.remove(uuid) != null;
    }

    public Map<UUID, String> banned() {
        return Collections.unmodifiableMap(banned);
    }

    /** New owner: the old one becomes CO_OWNER, the new one leaves the member and ban lists. */
    public void transfer(UUID newOwner, String newOwnerName, boolean keepPreviousAsCoOwner) {
        UUID previous = owner;
        String previousName = ownerName;
        members.remove(newOwner);
        banned.remove(newOwner);
        owner = newOwner;
        ownerName = newOwnerName;
        if (keepPreviousAsCoOwner && previous != null && !previous.equals(newOwner)) {
            members.put(previous, new Member(previousName, ClaimRole.CO_OWNER));
        }
    }

    // ── flags ──

    public Boolean explicitFlag(ClaimFlag flag) {
        return flags.get(flag);
    }

    public void setFlag(ClaimFlag flag, boolean value) {
        flags.put(flag, value);
    }

    public String encodeFlags() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<ClaimFlag, Boolean> entry : flags.entrySet()) {
            if (!out.isEmpty()) {
                out.append(',');
            }
            out.append(entry.getKey().key()).append('=').append(entry.getValue() ? '1' : '0');
        }
        return out.toString();
    }

    void decodeFlags(String text) {
        flags.clear();
        if (text == null || text.isBlank()) {
            return;
        }
        for (String part : text.split(",")) {
            String[] kv = part.split("=", 2);
            ClaimFlag flag = ClaimFlag.byKey(kv[0]);
            if (flag != null && kv.length == 2) {
                flags.put(flag, kv[1].trim().equals("1") || kv[1].trim().equalsIgnoreCase("true"));
            }
        }
    }

    // ── chunks ──

    public Set<Long> chunks() {
        return Collections.unmodifiableSet(chunks);
    }

    boolean addChunk(long key) {
        return chunks.add(key);
    }

    boolean removeChunk(long key) {
        return chunks.remove(key);
    }

    // ── persistence ──

    public ClaimSnapshot snapshot() {
        List<ClaimSnapshot.MemberEntry> memberList = new ArrayList<>();
        for (Map.Entry<UUID, Member> entry : members.entrySet()) {
            memberList.add(new ClaimSnapshot.MemberEntry(entry.getKey(), entry.getValue().name(), entry.getValue().role.name()));
        }
        List<ClaimSnapshot.BanEntry> banList = new ArrayList<>();
        for (Map.Entry<UUID, String> entry : banned.entrySet()) {
            banList.add(new ClaimSnapshot.BanEntry(entry.getKey(), entry.getValue()));
        }
        StringBuilder chunkText = new StringBuilder();
        for (long key : chunks) {
            if (!chunkText.isEmpty()) {
                chunkText.append(';');
            }
            chunkText.append(Box.keyX(key)).append(',').append(Box.keyZ(key));
        }
        return new ClaimSnapshot(id, owner, ownerName(), name, world, type.name(), tier, protectorX, protectorY, protectorZ,
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), chunkText.toString(),
                encodeFlags(), home, hologram, created, memberList, banList);
    }

    public static Claim fromSnapshot(ClaimSnapshot s) {
        ClaimType type = "CHUNK".equalsIgnoreCase(s.type()) ? ClaimType.CHUNK : ClaimType.BLOCK;
        Claim claim = new Claim(s.id(), s.owner(), s.ownerName(), s.name(), s.world(), type, s.tier(),
                s.protectorX(), s.protectorY(), s.protectorZ(),
                new Box(Math.min(s.minX(), s.maxX()), Math.min(s.minY(), s.maxY()), Math.min(s.minZ(), s.maxZ()),
                        Math.max(s.minX(), s.maxX()), Math.max(s.minY(), s.maxY()), Math.max(s.minZ(), s.maxZ())),
                s.created());
        if (s.chunks() != null && !s.chunks().isBlank()) {
            for (String part : s.chunks().split(";")) {
                String[] xz = part.split(",");
                if (xz.length == 2 && xz[0].trim().matches("-?\\d+") && xz[1].trim().matches("-?\\d+")) {
                    claim.chunks.add(Box.chunkKey(Integer.parseInt(xz[0].trim()), Integer.parseInt(xz[1].trim())));
                }
            }
        }
        for (ClaimSnapshot.MemberEntry member : s.members()) {
            claim.setMember(member.uuid(), member.name(), ClaimRole.parse(member.role()));
        }
        for (ClaimSnapshot.BanEntry ban : s.bans()) {
            claim.banned.put(ban.uuid(), ban.name());
        }
        claim.decodeFlags(s.flags());
        claim.home = s.home() == null ? "" : s.home();
        claim.hologram = s.hologram();
        return claim;
    }

    // ── accessors ──

    public int id() {
        return id;
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName == null ? "?" : ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String world() {
        return world;
    }

    public ClaimType type() {
        return type;
    }

    public String tier() {
        return tier;
    }

    void setTier(String tier) {
        this.tier = tier;
    }

    public int protectorX() {
        return protectorX;
    }

    public int protectorY() {
        return protectorY;
    }

    public int protectorZ() {
        return protectorZ;
    }

    public Box box() {
        return box;
    }

    void setBox(Box box) {
        this.box = box;
    }

    public long created() {
        return created;
    }

    public String home() {
        return home;
    }

    public void setHome(String home) {
        this.home = home == null ? "" : home;
    }

    public boolean hologram() {
        return hologram;
    }

    public void setHologram(boolean hologram) {
        this.hologram = hologram;
    }
}

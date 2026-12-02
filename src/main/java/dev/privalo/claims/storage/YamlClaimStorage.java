package dev.privalo.claims.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** YAML backend: data/claims.yml and data/players.yml, kept in memory on the storage thread and rewritten on each save. */
public final class YamlClaimStorage implements ClaimStorage {

    private final File claimsFile;
    private final File playersFile;
    private YamlConfiguration claims = new YamlConfiguration();
    private YamlConfiguration players = new YamlConfiguration();

    public YamlClaimStorage(File folder) {
        this.claimsFile = new File(folder, "claims.yml");
        this.playersFile = new File(folder, "players.yml");
    }

    @Override
    public void open() throws Exception {
        File folder = claimsFile.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IllegalStateException("No se pudo crear la carpeta " + folder);
        }
        claims = new YamlConfiguration();
        players = new YamlConfiguration();
        if (claimsFile.isFile()) {
            claims.load(claimsFile);
        }
        if (playersFile.isFile()) {
            players.load(playersFile);
        }
    }

    @Override
    public List<ClaimSnapshot> loadClaims() {
        List<ClaimSnapshot> list = new ArrayList<>();
        ConfigurationSection root = claims.getConfigurationSection("claims");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection c = root.getConfigurationSection(key);
            UUID owner = c == null ? null : ClaimStorage.uuid(c.getString("owner"));
            if (owner == null || !key.matches("\\d+")) {
                continue;
            }
            List<ClaimSnapshot.MemberEntry> members = new ArrayList<>();
            ConfigurationSection m = c.getConfigurationSection("members");
            if (m != null) {
                for (String uuidText : m.getKeys(false)) {
                    UUID uuid = ClaimStorage.uuid(uuidText);
                    if (uuid != null) {
                        members.add(new ClaimSnapshot.MemberEntry(uuid, m.getString(uuidText + ".name", "?"),
                                m.getString(uuidText + ".role", "MEMBER")));
                    }
                }
            }
            List<ClaimSnapshot.BanEntry> bans = new ArrayList<>();
            ConfigurationSection b = c.getConfigurationSection("bans");
            if (b != null) {
                for (String uuidText : b.getKeys(false)) {
                    UUID uuid = ClaimStorage.uuid(uuidText);
                    if (uuid != null) {
                        bans.add(new ClaimSnapshot.BanEntry(uuid, b.getString(uuidText, "?")));
                    }
                }
            }
            list.add(new ClaimSnapshot(Integer.parseInt(key), owner, c.getString("owner-name", "?"), c.getString("name", "#" + key),
                    c.getString("world", "world"), c.getString("type", "BLOCK"), c.getString("tier", ""),
                    c.getInt("protector.x"), c.getInt("protector.y"), c.getInt("protector.z"),
                    c.getInt("min.x"), c.getInt("min.y"), c.getInt("min.z"), c.getInt("max.x"), c.getInt("max.y"), c.getInt("max.z"),
                    c.getString("chunks", ""), c.getString("flags", ""), c.getString("home", ""), c.getBoolean("hologram", true),
                    c.getLong("created"), members, bans));
        }
        return list;
    }

    @Override
    public List<PlayerSnapshot> loadPlayers() {
        List<PlayerSnapshot> list = new ArrayList<>();
        ConfigurationSection root = players.getConfigurationSection("players");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            UUID uuid = ClaimStorage.uuid(key);
            if (uuid != null) {
                list.add(new PlayerSnapshot(uuid, root.getString(key + ".name", "?"), root.getLong(key + ".last-seen"),
                        root.getString(key + ".pending", "")));
            }
        }
        return list;
    }

    @Override
    public void saveClaims(List<ClaimSnapshot> list) throws Exception {
        for (ClaimSnapshot s : list) {
            String path = "claims." + s.id();
            claims.set(path, null);
            claims.set(path + ".owner", s.owner().toString());
            claims.set(path + ".owner-name", s.ownerName());
            claims.set(path + ".name", s.name());
            claims.set(path + ".world", s.world());
            claims.set(path + ".type", s.type());
            claims.set(path + ".tier", s.tier());
            claims.set(path + ".protector.x", s.protectorX());
            claims.set(path + ".protector.y", s.protectorY());
            claims.set(path + ".protector.z", s.protectorZ());
            claims.set(path + ".min.x", s.minX());
            claims.set(path + ".min.y", s.minY());
            claims.set(path + ".min.z", s.minZ());
            claims.set(path + ".max.x", s.maxX());
            claims.set(path + ".max.y", s.maxY());
            claims.set(path + ".max.z", s.maxZ());
            claims.set(path + ".chunks", s.chunks());
            claims.set(path + ".flags", s.flags());
            claims.set(path + ".home", s.home());
            claims.set(path + ".hologram", s.hologram());
            claims.set(path + ".created", s.created());
            for (ClaimSnapshot.MemberEntry m : s.members()) {
                claims.set(path + ".members." + m.uuid() + ".name", m.name());
                claims.set(path + ".members." + m.uuid() + ".role", m.role());
            }
            for (ClaimSnapshot.BanEntry b : s.bans()) {
                claims.set(path + ".bans." + b.uuid(), b.name());
            }
        }
        claims.save(claimsFile);
    }

    @Override
    public void deleteClaim(int id) throws Exception {
        claims.set("claims." + id, null);
        claims.save(claimsFile);
    }

    @Override
    public void savePlayers(List<PlayerSnapshot> list) throws Exception {
        for (PlayerSnapshot p : list) {
            String path = "players." + p.uuid();
            players.set(path + ".name", p.name());
            players.set(path + ".last-seen", p.lastSeen());
            players.set(path + ".pending", p.pending());
        }
        players.save(playersFile);
    }

    @Override
    public void close() throws Exception {
        if (!claims.getKeys(false).isEmpty()) {
            claims.save(claimsFile);
        }
        if (!players.getKeys(false).isEmpty()) {
            players.save(playersFile);
        }
    }

    @Override
    public String name() {
        return "YAML";
    }
}

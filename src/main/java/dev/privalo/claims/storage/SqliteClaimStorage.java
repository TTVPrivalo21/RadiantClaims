package dev.privalo.claims.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** SQLite backend (claims.db) using the driver bundled with Paper. */
public final class SqliteClaimStorage implements ClaimStorage {

    private static final String COLUMNS = "id, owner, owner_name, name, world, type, tier, px, py, pz, min_x, min_y, min_z, "
            + "max_x, max_y, max_z, chunks, flags, home, hologram, created";

    private final File file;
    private Connection connection;

    public SqliteClaimStorage(File file) {
        this.file = file;
    }

    @Override
    public void open() throws Exception {
        Class.forName("org.sqlite.JDBC");
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("CREATE TABLE IF NOT EXISTS radiantclaims_claims (id INTEGER PRIMARY KEY, owner TEXT NOT NULL, "
                    + "owner_name TEXT NOT NULL, name TEXT NOT NULL, world TEXT NOT NULL, type TEXT NOT NULL, tier TEXT NOT NULL, "
                    + "px INTEGER NOT NULL, py INTEGER NOT NULL, pz INTEGER NOT NULL, min_x INTEGER NOT NULL, min_y INTEGER NOT NULL, "
                    + "min_z INTEGER NOT NULL, max_x INTEGER NOT NULL, max_y INTEGER NOT NULL, max_z INTEGER NOT NULL, "
                    + "chunks TEXT NOT NULL DEFAULT '', flags TEXT NOT NULL DEFAULT '', home TEXT NOT NULL DEFAULT '', "
                    + "hologram INTEGER NOT NULL DEFAULT 1, created INTEGER NOT NULL)");
            statement.execute("CREATE TABLE IF NOT EXISTS radiantclaims_members (claim_id INTEGER NOT NULL, uuid TEXT NOT NULL, "
                    + "name TEXT NOT NULL, role TEXT NOT NULL, PRIMARY KEY (claim_id, uuid))");
            statement.execute("CREATE TABLE IF NOT EXISTS radiantclaims_bans (claim_id INTEGER NOT NULL, uuid TEXT NOT NULL, "
                    + "name TEXT NOT NULL, PRIMARY KEY (claim_id, uuid))");
            statement.execute("CREATE TABLE IF NOT EXISTS radiantclaims_players (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, "
                    + "last_seen INTEGER NOT NULL, pending TEXT NOT NULL DEFAULT '')");
        }
    }

    @Override
    public List<ClaimSnapshot> loadClaims() throws SQLException {
        Map<Integer, List<ClaimSnapshot.MemberEntry>> members = new HashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT claim_id, uuid, name, role FROM radiantclaims_members")) {
            while (rs.next()) {
                UUID uuid = ClaimStorage.uuid(rs.getString("uuid"));
                if (uuid != null) {
                    members.computeIfAbsent(rs.getInt("claim_id"), k -> new ArrayList<>())
                            .add(new ClaimSnapshot.MemberEntry(uuid, rs.getString("name"), rs.getString("role")));
                }
            }
        }
        Map<Integer, List<ClaimSnapshot.BanEntry>> bans = new HashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT claim_id, uuid, name FROM radiantclaims_bans")) {
            while (rs.next()) {
                UUID uuid = ClaimStorage.uuid(rs.getString("uuid"));
                if (uuid != null) {
                    bans.computeIfAbsent(rs.getInt("claim_id"), k -> new ArrayList<>())
                            .add(new ClaimSnapshot.BanEntry(uuid, rs.getString("name")));
                }
            }
        }
        List<ClaimSnapshot> claims = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT " + COLUMNS + " FROM radiantclaims_claims")) {
            while (rs.next()) {
                UUID owner = ClaimStorage.uuid(rs.getString("owner"));
                if (owner == null) {
                    continue;
                }
                int id = rs.getInt("id");
                claims.add(new ClaimSnapshot(id, owner, rs.getString("owner_name"), rs.getString("name"), rs.getString("world"),
                        rs.getString("type"), rs.getString("tier"), rs.getInt("px"), rs.getInt("py"), rs.getInt("pz"),
                        rs.getInt("min_x"), rs.getInt("min_y"), rs.getInt("min_z"), rs.getInt("max_x"), rs.getInt("max_y"),
                        rs.getInt("max_z"), rs.getString("chunks"), rs.getString("flags"), rs.getString("home"),
                        rs.getInt("hologram") != 0, rs.getLong("created"),
                        members.getOrDefault(id, List.of()), bans.getOrDefault(id, List.of())));
            }
        }
        return claims;
    }

    @Override
    public List<PlayerSnapshot> loadPlayers() throws SQLException {
        List<PlayerSnapshot> players = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT uuid, name, last_seen, pending FROM radiantclaims_players")) {
            while (rs.next()) {
                UUID uuid = ClaimStorage.uuid(rs.getString("uuid"));
                if (uuid != null) {
                    players.add(new PlayerSnapshot(uuid, rs.getString("name"), rs.getLong("last_seen"), rs.getString("pending")));
                }
            }
        }
        return players;
    }

    @Override
    public void saveClaims(List<ClaimSnapshot> claims) throws SQLException {
        if (claims.isEmpty()) {
            return;
        }
        connection.setAutoCommit(false);
        try (PreparedStatement upsert = connection.prepareStatement("INSERT OR REPLACE INTO radiantclaims_claims (" + COLUMNS
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)");
             PreparedStatement clearMembers = connection.prepareStatement("DELETE FROM radiantclaims_members WHERE claim_id = ?");
             PreparedStatement clearBans = connection.prepareStatement("DELETE FROM radiantclaims_bans WHERE claim_id = ?");
             PreparedStatement member = connection.prepareStatement(
                     "INSERT OR REPLACE INTO radiantclaims_members (claim_id, uuid, name, role) VALUES (?,?,?,?)");
             PreparedStatement ban = connection.prepareStatement(
                     "INSERT OR REPLACE INTO radiantclaims_bans (claim_id, uuid, name) VALUES (?,?,?)")) {
            for (ClaimSnapshot c : claims) {
                int i = 1;
                upsert.setInt(i++, c.id());
                upsert.setString(i++, c.owner().toString());
                upsert.setString(i++, c.ownerName());
                upsert.setString(i++, c.name());
                upsert.setString(i++, c.world());
                upsert.setString(i++, c.type());
                upsert.setString(i++, c.tier());
                upsert.setInt(i++, c.protectorX());
                upsert.setInt(i++, c.protectorY());
                upsert.setInt(i++, c.protectorZ());
                upsert.setInt(i++, c.minX());
                upsert.setInt(i++, c.minY());
                upsert.setInt(i++, c.minZ());
                upsert.setInt(i++, c.maxX());
                upsert.setInt(i++, c.maxY());
                upsert.setInt(i++, c.maxZ());
                upsert.setString(i++, c.chunks());
                upsert.setString(i++, c.flags());
                upsert.setString(i++, c.home());
                upsert.setInt(i++, c.hologram() ? 1 : 0);
                upsert.setLong(i, c.created());
                upsert.executeUpdate();
                clearMembers.setInt(1, c.id());
                clearMembers.executeUpdate();
                clearBans.setInt(1, c.id());
                clearBans.executeUpdate();
                for (ClaimSnapshot.MemberEntry m : c.members()) {
                    member.setInt(1, c.id());
                    member.setString(2, m.uuid().toString());
                    member.setString(3, m.name());
                    member.setString(4, m.role());
                    member.addBatch();
                }
                member.executeBatch();
                for (ClaimSnapshot.BanEntry b : c.bans()) {
                    ban.setInt(1, c.id());
                    ban.setString(2, b.uuid().toString());
                    ban.setString(3, b.name());
                    ban.addBatch();
                }
                ban.executeBatch();
            }
            connection.commit();
        } catch (SQLException ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    @Override
    public void deleteClaim(int id) throws SQLException {
        try (PreparedStatement members = connection.prepareStatement("DELETE FROM radiantclaims_members WHERE claim_id = ?");
             PreparedStatement bans = connection.prepareStatement("DELETE FROM radiantclaims_bans WHERE claim_id = ?");
             PreparedStatement claim = connection.prepareStatement("DELETE FROM radiantclaims_claims WHERE id = ?")) {
            members.setInt(1, id);
            members.executeUpdate();
            bans.setInt(1, id);
            bans.executeUpdate();
            claim.setInt(1, id);
            claim.executeUpdate();
        }
    }

    @Override
    public void savePlayers(List<PlayerSnapshot> players) throws SQLException {
        if (players.isEmpty()) {
            return;
        }
        connection.setAutoCommit(false);
        try (PreparedStatement upsert = connection.prepareStatement(
                "INSERT OR REPLACE INTO radiantclaims_players (uuid, name, last_seen, pending) VALUES (?,?,?,?)")) {
            for (PlayerSnapshot p : players) {
                upsert.setString(1, p.uuid().toString());
                upsert.setString(2, p.name());
                upsert.setLong(3, p.lastSeen());
                upsert.setString(4, p.pending());
                upsert.addBatch();
            }
            upsert.executeBatch();
            connection.commit();
        } catch (SQLException ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    @Override
    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }

    @Override
    public String name() {
        return "SQLite";
    }
}

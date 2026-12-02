package dev.privalo.claims.storage;

import java.util.List;
import java.util.UUID;

/** Persistence backend. Every method is only called from the storage thread. */
public interface ClaimStorage {

    void open() throws Exception;

    List<ClaimSnapshot> loadClaims() throws Exception;

    List<PlayerSnapshot> loadPlayers() throws Exception;

    void saveClaims(List<ClaimSnapshot> claims) throws Exception;

    void deleteClaim(int id) throws Exception;

    void savePlayers(List<PlayerSnapshot> players) throws Exception;

    void close() throws Exception;

    String name();

    /** Parses a stored UUID, null when malformed (the row is then skipped). */
    static UUID uuid(String text) {
        if (text == null || text.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}

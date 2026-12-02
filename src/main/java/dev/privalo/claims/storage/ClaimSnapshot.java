package dev.privalo.claims.storage;

import java.util.List;
import java.util.UUID;

/** Immutable copy of a claim taken on the main thread and written by the storage thread. */
public record ClaimSnapshot(int id, UUID owner, String ownerName, String name, String world, String type, String tier,
                            int protectorX, int protectorY, int protectorZ,
                            int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                            String chunks, String flags, String home, boolean hologram, long created,
                            List<MemberEntry> members, List<BanEntry> bans) {

    /** A member with a stored role (MEMBER, OFFICER or CO_OWNER). */
    public record MemberEntry(UUID uuid, String name, String role) {
    }

    /** A player banned from the claim. */
    public record BanEntry(UUID uuid, String name) {
    }
}

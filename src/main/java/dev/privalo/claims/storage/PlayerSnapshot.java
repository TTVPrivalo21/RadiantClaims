package dev.privalo.claims.storage;

import java.util.UUID;

/** Player data: last known name, last time seen (ms) and protection blocks waiting to be given back ("tier:amount,..."). */
public record PlayerSnapshot(UUID uuid, String name, long lastSeen, String pending) {
}

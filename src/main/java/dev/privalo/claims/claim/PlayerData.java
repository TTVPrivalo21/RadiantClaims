package dev.privalo.claims.claim;

import dev.privalo.claims.storage.PlayerSnapshot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Name, last time seen and protection blocks waiting to be given back (purge with action RETURN). */
public final class PlayerData {

    private final UUID uuid;
    private String name;
    private long lastSeen;
    private final Map<String, Integer> pending = new LinkedHashMap<>();

    public PlayerData(UUID uuid, String name, long lastSeen) {
        this.uuid = uuid;
        this.name = name;
        this.lastSeen = lastSeen;
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name == null ? "?" : name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long lastSeen() {
        return lastSeen;
    }

    public void setLastSeen(long lastSeen) {
        this.lastSeen = lastSeen;
    }

    public void addPending(String tier, int amount) {
        pending.merge(tier, amount, Integer::sum);
    }

    public Map<String, Integer> pending() {
        return Collections.unmodifiableMap(pending);
    }

    public void clearPending() {
        pending.clear();
    }

    public PlayerSnapshot snapshot() {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Integer> entry : pending.entrySet()) {
            if (!text.isEmpty()) {
                text.append(',');
            }
            text.append(entry.getKey()).append(':').append(entry.getValue());
        }
        return new PlayerSnapshot(uuid, name(), lastSeen, text.toString());
    }

    public static PlayerData fromSnapshot(PlayerSnapshot snapshot) {
        PlayerData data = new PlayerData(snapshot.uuid(), snapshot.name(), snapshot.lastSeen());
        if (snapshot.pending() != null && !snapshot.pending().isBlank()) {
            for (String part : snapshot.pending().split(",")) {
                String[] kv = part.split(":", 2);
                if (kv.length == 2 && kv[1].trim().matches("\\d{1,6}")) {
                    data.pending.merge(kv[0].trim(), Integer.parseInt(kv[1].trim()), Integer::sum);
                }
            }
        }
        return data;
    }
}

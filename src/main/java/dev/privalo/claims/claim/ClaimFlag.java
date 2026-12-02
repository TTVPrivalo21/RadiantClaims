package dev.privalo.claims.claim;

/** Per-claim flags; defaults, icons and who may edit them live in flags.yml → flags.&lt;key&gt;. */
public enum ClaimFlag {
    PVP("pvp"),
    EXPLOSIONS("explosions"),
    MOB_SPAWNING("mob-spawning"),
    MOB_GRIEFING("mob-griefing"),
    FIRE_SPREAD("fire-spread"),
    CONTAINER_ACCESS("container-access"),
    DOOR_USE("door-use"),
    REDSTONE_USE("redstone-use"),
    CROP_TRAMPLE("crop-trample"),
    LEAF_DECAY("leaf-decay"),
    ENDER_PEARL("ender-pearl"),
    WATER_FLOW("water-flow"),
    LAVA_FLOW("lava-flow"),
    ENTRY_GREETING("entry-greeting"),
    ENTRY_FAREWELL("entry-farewell");

    private final String key;

    ClaimFlag(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static ClaimFlag byKey(String key) {
        for (ClaimFlag flag : values()) {
            if (flag.key.equalsIgnoreCase(key == null ? "" : key.trim())) {
                return flag;
            }
        }
        return null;
    }
}

package dev.privalo.claims.claim;

import dev.privalo.claims.RadiantClaims;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Flag defaults, icons, descriptions and the minimum role to edit them (flags.yml → flags.&lt;key&gt;). */
public final class FlagRegistry {

    /** Settings of one flag. */
    public record Settings(ClaimFlag flag, boolean defaultValue, String material, String name, List<String> description,
                           ClaimRole minRole, boolean enabled) {
    }

    private final RadiantClaims plugin;
    private final Map<ClaimFlag, Settings> settings = new EnumMap<>(ClaimFlag.class);

    public FlagRegistry(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        settings.clear();
        ConfigurationSection root = plugin.flagsConfig().getConfigurationSection("flags");
        for (ClaimFlag flag : ClaimFlag.values()) {
            ConfigurationSection section = root == null ? null : root.getConfigurationSection(flag.key());
            if (section == null) {
                settings.put(flag, new Settings(flag, false, "PAPER", flag.key(), List.of(), ClaimRole.CO_OWNER, true));
                continue;
            }
            ClaimRole minRole = ClaimRole.parseAny(section.getString("min-role", "CO_OWNER"), ClaimRole.CO_OWNER);
            if (!minRole.atLeast(ClaimRole.OFFICER)) {
                minRole = ClaimRole.OFFICER;
            }
            settings.put(flag, new Settings(flag, section.getBoolean("default", false), section.getString("material", "PAPER"),
                    section.getString("name", flag.key()), section.getStringList("description"), minRole,
                    section.getBoolean("enabled", true)));
        }
    }

    public Settings settings(ClaimFlag flag) {
        return settings.get(flag);
    }

    /** Explicit value of the claim, or the flags.yml default. */
    public boolean value(Claim claim, ClaimFlag flag) {
        Boolean explicit = claim.explicitFlag(flag);
        if (explicit != null) {
            return explicit;
        }
        Settings s = settings.get(flag);
        return s != null && s.defaultValue();
    }

    /** Flags shown in the GUI and accepted by commands (enabled: true). */
    public List<Settings> visible() {
        List<Settings> list = new ArrayList<>();
        for (Settings s : settings.values()) {
            if (s.enabled()) {
                list.add(s);
            }
        }
        return list;
    }
}

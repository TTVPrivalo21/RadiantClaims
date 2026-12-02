import dev.privalo.claims.claim.ClaimFlag;
import dev.privalo.claims.util.Durations;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Offline validation of RadiantClaims' shipped YAML (no server needed): syntax, required keys, durations,
 * enums, materials, protection tiers, flags, GUI titles/buttons, sounds, colours, MiniMessage parsing and
 * that every dash-separated literal used in the code exists as a key in some .yml file.
 *
 * Usage: java ValidateYaml &lt;resources-dir&gt; &lt;comma-separated-literals-from-code&gt;
 */
public final class ValidateYaml {

    private static final List<String> errors = new ArrayList<>();
    private static final List<String> warnings = new ArrayList<>();
    private static final MiniMessage MM = MiniMessage.miniMessage();
    /** Literals that are storage keys (data/*.yml), not keys of the shipped files. */
    private static final Set<String> CODE_ONLY_LITERALS = Set.of("owner-name", "last-seen");

    private static final List<String> TITLES = List.of("claim", "claim-admin", "members", "banned", "flags", "my-claims", "shop",
            "chunk-map", "confirm-upgrade", "confirm-remove", "confirm-purchase", "confirm-delete", "confirm-purge", "pick-player",
            "admin", "admin-browser", "admin-catalog", "admin-maintenance", "purge-preview");
    private static final List<String> ITEMS = List.of("previous", "next", "back", "close", "empty", "confirm", "cancel", "info",
            "members", "banned", "flags", "upgrade", "upgrade-max", "upgrade-unavailable", "view", "hologram", "shop", "shop-disabled",
            "my-claims", "rename", "home", "chunk-map", "set-owner", "remove", "remove-confirm", "upgrade-confirm", "member",
            "add-member", "banned-player", "add-ban", "claim-entry", "limits", "balance", "shop-tier", "purchase-confirm",
            "map-legend", "map-wild", "map-wild-here", "map-own", "map-own-here", "map-member", "map-member-here", "map-other",
            "map-other-here", "admin-stats", "admin-browser", "admin-catalog", "admin-maintenance", "admin-claim-entry",
            "delete-confirm", "filter-player", "filter-world", "filter-inactive", "filter-clear", "shop-status", "catalog-tier",
            "pick-player", "days-down", "days-up", "purge-days", "purge-preview", "purge-action", "purge-run", "purge-confirm",
            "purge-candidate", "purge-auto", "bypass", "reload", "storage-info");
    private static final Set<String> ROLES = Set.of("OFFICER", "CO_OWNER", "OWNER");

    public static void main(String[] args) {
        File dir = new File(args[0]);
        String[] literals = args.length > 1 && !args[1].isBlank() ? args[1].split(",") : new String[0];

        YamlConfiguration config = load(dir, "config.yml");
        YamlConfiguration blocks = load(dir, "blocks.yml");
        YamlConfiguration flags = load(dir, "flags.yml");
        YamlConfiguration gui = load(dir, "gui.yml");
        YamlConfiguration plugin = load(dir, "plugin.yml");
        if (!errors.isEmpty()) {
            finish();
            return;
        }

        // plugin.yml
        require(plugin, "plugin.yml", "name", "version", "main", "api-version");
        if (!"${project.version}".equals(plugin.getString("version"))) {
            errors.add("plugin.yml: version debe ser ${project.version} (Maven/build-local.sh la sustituyen; .last-version la compara al arrancar)");
        }
        for (String command : List.of("claim", "unclaim")) {
            if (!plugin.isConfigurationSection("commands." + command)) {
                errors.add("plugin.yml: falta el comando '" + command + "'");
            }
        }
        for (String permission : List.of("radiantclaims.use", "radiantclaims.admin", "radiantclaims.bypass", "radiantclaims.chunk")) {
            if (!plugin.isConfigurationSection("permissions." + permission)) {
                errors.add("plugin.yml: falta el permiso '" + permission + "'");
            }
        }

        // config.yml
        oneOf(config, "config.yml", "storage.type", "sqlite", "yaml");
        oneOf(config, "config.yml", "update-checker.source", "github", "spigot");
        oneOf(config, "config.yml", "purge.action", "RETURN", "DELETE");
        oneOf(config, "config.yml", "entry.mode", "TITLE", "ACTIONBAR", "BOTH");
        duration(config, "config.yml", "storage.save-interval", "teleport.warmup", "teleport.cooldown", "visual.duration");
        bool(config, "config.yml", "shop.enabled", "shop.confirm-purchase", "purge.auto-enabled", "chunks.enabled",
                "economy.free-without-vault", "holograms.enabled", "visual.particles", "visual.block-display", "worldguard.prevent-overlap",
                "update-checker.enabled", "update-checker.notify-admins-on-join");
        positiveInt(config, "config.yml", "purge.check-interval-hours", "purge.inactive-days", "limits.default-claims",
                "chunks.max-per-player", "claims.max-name-length");
        if (config.getBoolean("purge.auto-enabled", true)) {
            warnings.add("config.yml: purge.auto-enabled está en true (por defecto el staff decide la purga manualmente)");
        }
        if (!config.getString("update-checker.github-repo", "").equals("TTVPrivalo21/RadiantClaims")) {
            errors.add("config.yml: update-checker.github-repo debe ser TTVPrivalo21/RadiantClaims");
        }
        if (!config.isInt("update-checker.spigot-resource-id") || config.getInt("update-checker.spigot-resource-id") < 0) {
            errors.add("config.yml: update-checker.spigot-resource-id debe ser un número entero >= 0 (0 = buscar por autor)");
        }
        if (!config.getString("update-checker.spigot-author-url", "").matches("https://www\\.spigotmc\\.org/resources/authors/[^/]*\\.\\d+/?")) {
            errors.add("config.yml: update-checker.spigot-author-url no tiene el formato .../authors/nombre.ID/");
        }
        for (String path : List.of("visual.color", "visual.corner-color")) {
            if (!config.getString(path, "").matches("#[0-9A-Fa-f]{6}")) {
                errors.add("config.yml: " + path + " debe ser un color #RRGGBB");
            }
        }
        material("config.yml visual.corner-block", config.getString("visual.corner-block"));
        ConfigurationSection sounds = config.getConfigurationSection("sounds");
        if (sounds != null) {
            for (String key : sounds.getKeys(false)) {
                sound("config.yml sounds." + key, sounds.getString(key));
            }
        }
        for (String kind : List.of("greeting", "farewell")) {
            for (String field : List.of("title", "subtitle", "actionbar")) {
                miniMessage("config.yml entry." + kind + "." + field, config.getString("entry." + kind + "." + field));
            }
            sound("config.yml entry." + kind + ".sound", config.getString("entry." + kind + ".sound"));
        }
        for (String line : config.getStringList("holograms.lines")) {
            miniMessage("config.yml holograms.lines", line);
        }
        ConfigurationSection messages = config.getConfigurationSection("messages");
        if (messages == null) {
            errors.add("config.yml: falta la sección messages");
        } else {
            for (String key : messages.getKeys(false)) {
                miniMessage("config.yml messages." + key, messages.getString(key));
            }
        }

        // blocks.yml
        ConfigurationSection tiers = blocks.getConfigurationSection("tiers");
        if (tiers == null || tiers.getKeys(false).isEmpty()) {
            errors.add("blocks.yml: no hay tiers");
        } else {
            Set<Integer> orders = new HashSet<>();
            Set<String> materials = new HashSet<>();
            for (String key : tiers.getKeys(false)) {
                String where = "blocks.yml tiers." + key;
                ConfigurationSection tier = tiers.getConfigurationSection(key);
                if (tier == null) {
                    errors.add(where + ": debe ser una sección");
                    continue;
                }
                if (!key.matches("[a-z0-9_]+")) {
                    errors.add(where + ": la clave debe ser minúsculas, números y _");
                }
                if (!tier.isInt("order") || !orders.add(tier.getInt("order"))) {
                    errors.add(where + ".order: debe ser un entero único");
                }
                String material = tier.getString("material", "");
                material(where + ".material", material);
                if (!materials.add(material.toUpperCase())) {
                    warnings.add(where + ".material: otro tier usa el mismo material (" + material + ")");
                }
                for (String field : List.of("radius-x", "radius-z", "height-up", "height-down", "max-per-player")) {
                    if (!tier.isInt(field) || tier.getInt(field) < 0) {
                        errors.add(where + "." + field + ": debe ser un entero ≥ 0");
                    }
                }
                if (!tier.isBoolean("full-height")) {
                    errors.add(where + ".full-height: debe ser true/false");
                }
                if (!tier.isBoolean("full-height") || !tier.getBoolean("full-height")) {
                    if (tier.getInt("height-up") + tier.getInt("height-down") < 1) {
                        errors.add(where + ": sin full-height necesita height-up + height-down ≥ 1");
                    }
                }
                if (tier.getDouble("price", -1) < 0) {
                    errors.add(where + ".price: debe ser ≥ 0");
                }
                if (!tier.contains("upgrade-price") || !(tier.get("upgrade-price") instanceof Number)) {
                    errors.add(where + ".upgrade-price: debe ser un número (-1 = diferencia de precios)");
                }
                if (!Durations.valid(tier.getString("place-cooldown", "0s"))) {
                    errors.add(where + ".place-cooldown: duración inválida");
                }
                miniMessage(where + ".name", tier.getString("name"));
                for (String line : tier.getStringList("lore")) {
                    miniMessage(where + ".lore", line);
                }
            }
        }

        // flags.yml
        for (ClaimFlag flag : ClaimFlag.values()) {
            String where = "flags.yml flags." + flag.key();
            ConfigurationSection section = flags.getConfigurationSection("flags." + flag.key());
            if (section == null) {
                errors.add(where + ": falta el flag");
                continue;
            }
            if (!section.isBoolean("default")) {
                errors.add(where + ".default: debe ser true/false");
            }
            if (!ROLES.contains(section.getString("min-role", ""))) {
                errors.add(where + ".min-role: debe ser OFFICER, CO_OWNER u OWNER");
            }
            material(where + ".material", section.getString("material"));
            miniMessage(where + ".name", section.getString("name"));
            for (String line : section.getStringList("description")) {
                miniMessage(where + ".description", line);
            }
        }

        // gui.yml
        material("gui.yml filler", gui.getString("filler"));
        material("gui.yml inner-filler", gui.getString("inner-filler"));
        material("gui.yml chunk-claim-material", gui.getString("chunk-claim-material"));
        sound("gui.yml click-sound", gui.getString("click-sound"));
        for (String role : List.of("visitor", "member", "officer", "co_owner", "owner")) {
            if (!gui.isString("roles." + role)) {
                errors.add("gui.yml: falta roles." + role);
            }
        }
        for (String state : List.of("enabled", "disabled", "online", "offline")) {
            if (!gui.isString("states." + state)) {
                errors.add("gui.yml: falta states." + state);
            }
        }
        for (String title : TITLES) {
            if (!gui.isString("titles." + title)) {
                errors.add("gui.yml: falta titles." + title);
            } else {
                miniMessage("gui.yml titles." + title, gui.getString("titles." + title));
            }
        }
        for (String item : ITEMS) {
            ConfigurationSection section = gui.getConfigurationSection("items." + item);
            if (section == null) {
                errors.add("gui.yml: falta items." + item);
                continue;
            }
            material("gui.yml items." + item + ".material", section.getString("material"));
            miniMessage("gui.yml items." + item + ".name", section.getString("name"));
            for (String line : section.getStringList("lore")) {
                miniMessage("gui.yml items." + item + ".lore", line);
            }
        }
        for (String path : List.of("flag-lore", "shop-protections")) {
            for (String line : gui.getStringList(path)) {
                miniMessage("gui.yml " + path, line);
            }
        }

        // literals used in the code: message keys / YAML keys must exist
        Set<String> knownKeys = new HashSet<>();
        for (YamlConfiguration yaml : List.of(config, blocks, flags, gui, plugin)) {
            for (String path : yaml.getKeys(true)) {
                knownKeys.add(path.substring(path.lastIndexOf('.') + 1));
            }
        }
        int checked = 0;
        for (String literal : literals) {
            String key = literal.trim();
            if (key.isEmpty() || CODE_ONLY_LITERALS.contains(key)) {
                continue;
            }
            checked++;
            if (!knownKeys.contains(key)) {
                errors.add("código: la clave '" + key + "' no existe en ningún .yml");
            }
        }
        System.out.println("Literales del código comprobados: " + checked);
        finish();
    }

    private static YamlConfiguration load(File dir, String name) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(new File(dir, name));
        } catch (Exception ex) {
            errors.add(name + ": YAML inválido: " + ex.getMessage());
        }
        return yaml;
    }

    private static void require(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            if (!yaml.contains(path)) {
                errors.add(file + ": falta '" + path + "'");
            }
        }
    }

    private static void oneOf(YamlConfiguration yaml, String file, String path, String... allowed) {
        String value = yaml.getString(path);
        for (String option : allowed) {
            if (option.equalsIgnoreCase(value)) {
                return;
            }
        }
        errors.add(file + ": " + path + " debe ser uno de " + String.join("/", allowed) + " (es '" + value + "')");
    }

    private static void duration(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            if (!Durations.valid(yaml.getString(path))) {
                errors.add(file + ": " + path + " no es una duración válida ('" + yaml.getString(path) + "')");
            }
        }
    }

    private static void bool(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            if (!yaml.isBoolean(path)) {
                errors.add(file + ": " + path + " debe ser true/false");
            }
        }
    }

    private static void positiveInt(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            if (!yaml.isInt(path) || yaml.getInt(path) <= 0) {
                errors.add(file + ": " + path + " debe ser un entero > 0");
            }
        }
    }

    private static void material(String where, String name) {
        if (name == null || Material.matchMaterial(name) == null) {
            errors.add(where + ": material inválido '" + name + "'");
        }
    }

    private static void miniMessage(String where, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        try {
            String probe = text.replaceAll("%[a-z_]+%", "x");
            MM.deserialize(probe);
            int open = probe.length() - probe.replace("<", "").length();
            int close = probe.length() - probe.replace(">", "").length();
            if (open != close) {
                errors.add(where + ": '<' y '>' desequilibrados");
            }
        } catch (RuntimeException ex) {
            errors.add(where + ": MiniMessage inválido: " + ex.getMessage());
        }
    }

    private static void sound(String where, String spec) {
        if (spec == null || spec.isEmpty()) {
            return;
        }
        if (!spec.matches("(minecraft:)?[a-z0-9_.]+(:\\d+(\\.\\d+)?){0,2}")) {
            errors.add(where + ": sonido '" + spec + "' debe ser clave.del.sonido:volumen:tono");
        }
    }

    private static void finish() {
        for (String warning : warnings) {
            System.out.println("AVISO  " + warning);
        }
        for (String error : errors) {
            System.out.println("ERROR  " + error);
        }
        if (!errors.isEmpty()) {
            System.out.println("VALIDACIÓN FALLIDA: " + errors.size() + " error(es)");
            System.exit(1);
        }
        System.out.println("YAML OK: config.yml, blocks.yml, flags.yml, gui.yml, plugin.yml");
    }
}

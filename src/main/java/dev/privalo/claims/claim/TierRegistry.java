package dev.privalo.claims.claim;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.util.Durations;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Protection tiers from blocks.yml, sorted by "order" (the upgrade path). Protection items carry the tier key in
 * their PersistentDataContainer, so renamed or re-coloured copies of the same material are never mistaken for one.
 */
public final class TierRegistry {

    private final RadiantClaims plugin;
    private final NamespacedKey key;
    private final Map<String, Tier> tiers = new LinkedHashMap<>();

    public TierRegistry(RadiantClaims plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "tier");
    }

    public void reload() {
        tiers.clear();
        YamlConfiguration config = plugin.blocksConfig();
        ConfigurationSection section = config.getConfigurationSection("tiers");
        List<Tier> loaded = new ArrayList<>();
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection t = section.getConfigurationSection(id);
                if (t == null) {
                    continue;
                }
                Material material = Material.matchMaterial(t.getString("material", "STONE"));
                if (material == null || !material.isBlock() || !material.isItem() || material.isAir()) {
                    plugin.getLogger().warning("blocks.yml: tier '" + id + "' tiene un material inválido ('"
                            + t.getString("material") + "'); se omite.");
                    continue;
                }
                loaded.add(new Tier(id.toLowerCase(Locale.ROOT), t.getInt("order", loaded.size() + 1), material,
                        t.getString("name", id), t.getStringList("lore"),
                        Math.max(0, t.getInt("radius-x", 5)), Math.max(0, t.getInt("radius-z", 5)),
                        t.getBoolean("full-height", false), Math.max(0, t.getInt("height-up", 10)),
                        Math.max(0, t.getInt("height-down", 10)), Math.max(0, t.getDouble("price", 0)),
                        t.getDouble("upgrade-price", -1), t.getString("permission", ""),
                        Math.max(0, t.getInt("max-per-player", 0)),
                        Durations.seconds(t.getString("place-cooldown", "0s"), 0), t.getBoolean("glow", true)));
            }
        }
        loaded.sort(Comparator.comparingInt(Tier::order));
        for (Tier tier : loaded) {
            tiers.put(tier.key(), tier);
        }
        plugin.getLogger().info("Bloques de protección cargados: " + tiers.size() + ".");
    }

    public List<Tier> all() {
        return new ArrayList<>(tiers.values());
    }

    public Tier get(String id) {
        return id == null ? null : tiers.get(id.toLowerCase(Locale.ROOT));
    }

    /** Next tier in the upgrade path, or null at the top. */
    public Tier next(Tier tier) {
        boolean found = false;
        for (Tier candidate : tiers.values()) {
            if (found) {
                return candidate;
            }
            found = candidate.key().equals(tier.key());
        }
        return null;
    }

    /** Price to upgrade from {@code from} to {@code to}: explicit upgrade-price or the price difference. */
    public double upgradeCost(Tier from, Tier to) {
        if (to.upgradePrice() >= 0) {
            return to.upgradePrice();
        }
        return Math.max(0, to.price() - from.price());
    }

    /** "21 × 32 × 21" (or the configured full-height label). */
    public String size(Tier tier) {
        String height = tier.fullHeight() ? plugin.msg().raw("full-height-label") : String.valueOf(tier.sizeY());
        return tier.sizeX() + " × " + height + " × " + tier.sizeZ();
    }

    /** Placeholders shared by item lore, the shop and messages. */
    public String[] placeholders(Tier tier) {
        return new String[]{"tier", tier.key(), "size", size(tier), "x", String.valueOf(tier.sizeX()),
                "y", tier.fullHeight() ? plugin.msg().raw("full-height-label") : String.valueOf(tier.sizeY()),
                "z", String.valueOf(tier.sizeZ()), "price", plugin.economy().format(tier.price()),
                "limit", tier.maxPerPlayer() <= 0 ? plugin.msg().raw("unlimited-label") : String.valueOf(tier.maxPerPlayer()),
                "permission", tier.hasPermission() ? tier.permission() : plugin.msg().raw("no-permission-label"),
                "cooldown", Text.time(tier.placeCooldownSeconds())};
    }

    public ItemStack item(Tier tier, int amount) {
        ItemStack item = new ItemStack(tier.material(), Math.max(1, Math.min(64, amount)));
        ItemMeta meta = item.getItemMeta();
        String[] kv = placeholders(tier);
        meta.displayName(Text.parse("<!italic>" + Messages.apply(tier.name(), kv)));
        List<Component> lore = new ArrayList<>();
        for (String line : tier.lore()) {
            lore.add(Text.parse("<!italic>" + Messages.apply(line, kv)));
        }
        meta.lore(lore);
        if (tier.glow()) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, tier.key());
        item.setItemMeta(meta);
        return item;
    }

    /** Tier of a protection item, or null for any other item. */
    public Tier tierOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return get(id);
    }

    public boolean isProtectionItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }
}

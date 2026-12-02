package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.ClaimType;
import dev.privalo.claims.claim.Tier;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GUI buttons built from gui.yml → items.&lt;key&gt; (material, name, lore with %placeholders%). */
public final class Items {

    private final RadiantClaims plugin;

    Items(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public String title(String key, String... kv) {
        return Messages.apply(plugin.guiConfig().getString("titles." + key, key), kv);
    }

    public ItemStack filler() {
        return pane(plugin.guiConfig().getString("filler", "GREEN_STAINED_GLASS_PANE"), Material.GREEN_STAINED_GLASS_PANE);
    }

    public ItemStack innerFiller() {
        return pane(plugin.guiConfig().getString("inner-filler", "BLACK_STAINED_GLASS_PANE"), Material.BLACK_STAINED_GLASS_PANE);
    }

    private static ItemStack pane(String name, Material fallback) {
        Material material = Material.matchMaterial(name == null ? "" : name);
        ItemStack item = new ItemStack(material == null || material.isAir() || !material.isItem() ? fallback : material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" "));
        meta.setHideTooltip(true);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack button(String key, String... kv) {
        ConfigurationSection section = plugin.guiConfig().getConfigurationSection("items." + key);
        String material = section == null ? "PAPER" : section.getString("material", "PAPER");
        return build(material, section == null ? key : section.getString("name", key),
                section == null ? List.of() : section.getStringList("lore"), kv);
    }

    /** Any material/name/lore combination (flags use their own icon and text from flags.yml). */
    public ItemStack build(String materialName, String name, List<String> lore, String... kv) {
        Material material = Material.matchMaterial(materialName == null ? "PAPER" : materialName);
        if (material == null || material.isAir() || !material.isItem()) {
            material = Material.PAPER;
        }
        return decorate(new ItemStack(material), name, lore, kv);
    }

    /** Puts the name and lore of items.&lt;key&gt; on an existing item (e.g. a protection block icon). */
    public ItemStack decorate(ItemStack base, String key, String... kv) {
        ConfigurationSection section = plugin.guiConfig().getConfigurationSection("items." + key);
        return decorate(base, section == null ? key : section.getString("name", key),
                section == null ? List.of() : section.getStringList("lore"), kv);
    }

    private ItemStack decorate(ItemStack item, String name, List<String> loreLines, String... kv) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name, kv));
        List<Component> lore = new ArrayList<>();
        for (String line : loreLines) {
            for (String part : Messages.apply(line, kv).split("\n")) {
                lore.add(line(part));
            }
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    /** Same as {@link #button} but showing the given player's skin when the material is a head. */
    public ItemStack head(String key, UUID owner, String... kv) {
        ItemStack item = button(key, kv);
        if (item.getType() == Material.PLAYER_HEAD && item.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(Bukkit.getOfflinePlayer(owner));
            item.setItemMeta(skull);
        }
        return item;
    }

    /** Icon material of a claim: its tier's block, or the chunk-claim material. */
    public Material icon(Claim claim) {
        if (claim.type() == ClaimType.BLOCK) {
            Tier tier = plugin.tiers().get(claim.tier());
            if (tier != null) {
                return tier.material();
            }
        }
        Material chunk = Material.matchMaterial(plugin.guiConfig().getString("chunk-claim-material", "GRASS_BLOCK"));
        return chunk == null || !chunk.isItem() ? Material.GRASS_BLOCK : chunk;
    }

    public String roleName(ClaimRole role) {
        return plugin.guiConfig().getString("roles." + role.key(), role.name());
    }

    public String state(boolean on) {
        return plugin.guiConfig().getString(on ? "states.enabled" : "states.disabled", on ? "ON" : "OFF");
    }

    /** Tier key, or the chunk label for chunk claims. */
    public String tierLabel(Claim claim) {
        if (claim.type() == ClaimType.CHUNK) {
            return Messages.apply(plugin.msg().raw("chunk-tier-label"), "chunks", String.valueOf(claim.chunks().size()));
        }
        return claim.tier();
    }

    /** "21 × 32 × 21" of a claim's real box (chunk claims: chunk count). */
    public String size(Claim claim) {
        if (claim.type() == ClaimType.CHUNK) {
            return tierLabel(claim);
        }
        String height = claim.box().sizeY() >= 300 ? plugin.msg().raw("full-height-label") : String.valueOf(claim.box().sizeY());
        return claim.box().sizeX() + " × " + height + " × " + claim.box().sizeZ();
    }

    /** Placeholders describing a claim (used by many buttons). */
    public String[] claimPlaceholders(Claim claim, ClaimRole viewerRole) {
        long days = Math.max(0, (System.currentTimeMillis() - plugin.claims().lastSeen(claim.owner())) / 86_400_000L);
        return new String[]{"name", Text.escape(claim.name()), "id", String.valueOf(claim.id()), "owner", claim.ownerName(),
                "world", claim.world(), "x", String.valueOf(claim.protectorX()), "y", String.valueOf(claim.protectorY()),
                "z", String.valueOf(claim.protectorZ()), "size", size(claim), "tier", tierLabel(claim),
                "members", String.valueOf(claim.members().size()), "banned", String.valueOf(claim.banned().size()),
                "role", roleName(viewerRole), "inactive", String.valueOf(days),
                "type", plugin.guiConfig().getString("types." + claim.type().name().toLowerCase(java.util.Locale.ROOT), claim.type().name())};
    }

    private static Component line(String template, String... kv) {
        return Text.parse("<!italic>" + Messages.apply(template, kv));
    }
}

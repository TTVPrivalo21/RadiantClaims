package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Protects every RadiantClaims GUI: any click or drag while one is open is cancelled (top and bottom
 * inventory, shift-clicks, number keys, double clicks), actions run one tick later with a short anti-spam
 * cooldown, and the state is cleared when the inventory closes or the player leaves.
 */
public final class MenuManager implements Listener {

    private static final long CLICK_COOLDOWN_MS = 150;

    private final RadiantClaims plugin;
    private final Items items;
    private final Map<UUID, Menu> open = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<UUID, dev.privalo.claims.gui.admin.ClaimBrowserMenu.Filter> filters = new HashMap<>();

    public MenuManager(RadiantClaims plugin) {
        this.plugin = plugin;
        this.items = new Items(plugin);
    }

    public Items items() {
        return items;
    }

    /** Last claim browser filter of an admin (kept while online). */
    public dev.privalo.claims.gui.admin.ClaimBrowserMenu.Filter filter(UUID uuid) {
        return filters.getOrDefault(uuid, dev.privalo.claims.gui.admin.ClaimBrowserMenu.Filter.NONE);
    }

    public void setFilter(UUID uuid, dev.privalo.claims.gui.admin.ClaimBrowserMenu.Filter filter) {
        filters.put(uuid, filter);
    }

    void track(Player player, Menu menu) {
        open.put(player.getUniqueId(), menu);
    }

    public void closeAll() {
        for (UUID uuid : new ArrayList<>(open.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.closeInventory();
            }
        }
        open.clear();
        lastClick.clear();
    }

    private static Menu menuOf(Inventory inventory) {
        return inventory != null && inventory.getHolder(false) instanceof Menu menu ? menu : null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        Menu menu = menuOf(event.getView().getTopInventory());
        if (menu == null) {
            return;
        }
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (!(event.getWhoClicked() instanceof Player player) || slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }
        ClickType type = event.getClick();
        if (type == ClickType.DOUBLE_CLICK || type == ClickType.NUMBER_KEY || type == ClickType.DROP || type == ClickType.CONTROL_DROP) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastClick.get(player.getUniqueId());
        if (last != null && now - last < CLICK_COOLDOWN_MS) {
            return;
        }
        lastClick.put(player.getUniqueId(), now);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && open.get(player.getUniqueId()) == menu) {
                menu.click(slot, type);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (menuOf(event.getView().getTopInventory()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(InventoryMoveItemEvent event) {
        if (menuOf(event.getSource()) != null || menuOf(event.getDestination()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        Menu menu = menuOf(event.getInventory());
        if (menu != null && open.get(event.getPlayer().getUniqueId()) == menu) {
            open.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        open.remove(uuid);
        lastClick.remove(uuid);
        filters.remove(uuid);
    }
}

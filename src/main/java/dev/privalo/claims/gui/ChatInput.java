package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * One-line chat prompts used by the GUIs (rename, add member, ban, filter by player). The next chat
 * message is captured (never broadcast) and handed to the callback on the main thread; "cancel"/"cancelar"
 * aborts and the prompt expires after gui.yml → prompt-timeout seconds.
 */
public final class ChatInput implements Listener {

    private record Prompt(Consumer<String> callback, BukkitTask timeout) {
    }

    private final RadiantClaims plugin;
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public ChatInput(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    /** Closes the GUI, sends the prompt message and waits for the next chat line. */
    public void ask(Player player, String messageKey, Consumer<String> callback, String... kv) {
        cancel(player.getUniqueId());
        player.closeInventory();
        plugin.msg().send(player, messageKey, kv);
        plugin.msg().send(player, "prompt-cancel-hint");
        long seconds = Math.max(5, plugin.guiConfig().getLong("prompt-timeout", 60));
        BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (prompts.remove(player.getUniqueId()) != null && player.isOnline()) {
                plugin.msg().send(player, "prompt-expired");
            }
        }, seconds * 20L);
        prompts.put(player.getUniqueId(), new Prompt(callback, timeout));
    }

    private void cancel(UUID uuid) {
        Prompt prompt = prompts.remove(uuid);
        if (prompt != null) {
            prompt.timeout().cancel();
        }
    }

    public void clear() {
        for (Prompt prompt : prompts.values()) {
            prompt.timeout().cancel();
        }
        prompts.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Prompt prompt = prompts.remove(player.getUniqueId());
        if (prompt == null) {
            return;
        }
        event.setCancelled(true);
        prompt.timeout().cancel();
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (text.isEmpty() || text.equalsIgnoreCase("cancel") || text.equalsIgnoreCase("cancelar")) {
                plugin.msg().send(player, "prompt-cancelled");
                return;
            }
            prompt.callback().accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer().getUniqueId());
    }
}

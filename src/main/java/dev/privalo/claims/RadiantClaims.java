package dev.privalo.claims;

import dev.privalo.claims.claim.ClaimActions;
import dev.privalo.claims.claim.ClaimManager;
import dev.privalo.claims.claim.FlagRegistry;
import dev.privalo.claims.claim.TierRegistry;
import dev.privalo.claims.command.ClaimCommand;
import dev.privalo.claims.economy.Economy;
import dev.privalo.claims.gui.ChatInput;
import dev.privalo.claims.gui.MenuManager;
import dev.privalo.claims.hook.RadiantPvpHook;
import dev.privalo.claims.hook.WorldGuardHook;
import dev.privalo.claims.protect.MovementListener;
import dev.privalo.claims.protect.ProtectionListener;
import dev.privalo.claims.protect.ProtectorListener;
import dev.privalo.claims.purge.PurgeService;
import dev.privalo.claims.storage.StorageService;
import dev.privalo.claims.teleport.TeleportManager;
import dev.privalo.claims.update.UpdateChecker;
import dev.privalo.claims.update.Versions;
import dev.privalo.claims.util.ConfigFile;
import dev.privalo.claims.util.Messages;
import dev.privalo.claims.visual.BorderVisualizer;
import dev.privalo.claims.visual.HologramManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** RadiantClaims: protection-block and chunk claims with roles, flags, shop, GUIs and inactivity purge. */
public final class RadiantClaims extends JavaPlugin {

    private final Messages messages = new Messages();
    private final ConfigFile blocksFile = new ConfigFile(this, "blocks.yml");
    private final ConfigFile flagsFile = new ConfigFile(this, "flags.yml");
    private final ConfigFile guiFile = new ConfigFile(this, "gui.yml");

    private StorageService storage;
    private ClaimManager claims;
    private ClaimActions actions;
    private TierRegistry tiers;
    private FlagRegistry flags;
    private Economy economy;
    private WorldGuardHook worldGuard;
    private RadiantPvpHook pvp;
    private MenuManager menus;
    private ChatInput input;
    private BorderVisualizer visualizer;
    private HologramManager holograms;
    private TeleportManager teleports;
    private MovementListener movement;
    private PurgeService purge;
    private UpdateChecker updates;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        checkVersion();
        loadFiles();

        economy = new Economy(this);
        worldGuard = new WorldGuardHook(this);
        pvp = new RadiantPvpHook();
        tiers = new TierRegistry(this);
        flags = new FlagRegistry(this);
        tiers.reload();
        flags.reload();
        menus = new MenuManager(this);
        input = new ChatInput(this);
        visualizer = new BorderVisualizer(this);
        holograms = new HologramManager(this);
        teleports = new TeleportManager(this);
        movement = new MovementListener(this);
        actions = new ClaimActions(this);
        purge = new PurgeService(this);
        updates = new UpdateChecker(this);
        claims = new ClaimManager(this);
        storage = new StorageService(this);
        try {
            claims.load(storage.start());
        } catch (Exception ex) {
            getLogger().severe("No se pudieron cargar los terrenos (" + ex.getMessage() + "). El plugin se desactiva para no perder datos.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(claims, this);
        pm.registerEvents(new ProtectionListener(this), this);
        pm.registerEvents(new ProtectorListener(this), this);
        pm.registerEvents(movement, this);
        pm.registerEvents(menus, this);
        pm.registerEvents(input, this);
        pm.registerEvents(visualizer, this);
        pm.registerEvents(holograms, this);
        pm.registerEvents(teleports, this);
        pm.registerEvents(updates, this);

        ClaimCommand command = new ClaimCommand(this);
        register("claim", command);
        register("unclaim", command);

        // other plugins (Vault economy, WorldGuard, RadiantPvP) finish enabling first
        getServer().getScheduler().runTask(this, () -> {
            economy.setup();
            worldGuard.setup();
            pvp.setup(getLogger());
            holograms.spawnAll();
        });
        claims.startAutosave();
        purge.reload();

        if (pm.getPlugin("PlaceholderAPI") != null) {
            try {
                new dev.privalo.claims.hook.ClaimsExpansion(this).register();
                getLogger().info("PlaceholderAPI detectado: placeholders %radiantclaims_*% registrados.");
            } catch (LinkageError ex) {
                getLogger().warning("No se pudo registrar la expansión de PlaceholderAPI: " + ex.getMessage());
            }
        }
        updates.check();
        getLogger().info("RadiantClaims " + getPluginMeta().getVersion() + " activado.");
    }

    @Override
    public void onDisable() {
        if (purge != null) {
            purge.shutdown();
        }
        if (teleports != null) {
            teleports.cancelAll();
        }
        if (input != null) {
            input.clear();
        }
        if (menus != null) {
            menus.closeAll();
        }
        if (visualizer != null) {
            visualizer.stopAll();
        }
        if (holograms != null) {
            holograms.removeAll();
        }
        if (claims != null && storage != null) {
            claims.shutdown();
            storage.shutdown();
        }
    }

    private void register(String name, ClaimCommand executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Comando /" + name + " no declarado en plugin.yml");
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    private void loadFiles() {
        reloadConfig();
        messages.load(getConfig());
        blocksFile.load();
        flagsFile.load();
        guiFile.load();
    }

    /** /claim admin reload: every YAML file and every module. Returns the time it took in ms. */
    public long reloadAll() {
        long start = System.currentTimeMillis();
        menus.closeAll();
        loadFiles();
        tiers.reload();
        flags.reload();
        economy.setup();
        worldGuard.setup();
        pvp.setup(getLogger());
        claims.startAutosave();
        purge.reload();
        holograms.spawnAll();
        updates.check();
        return System.currentTimeMillis() - start;
    }

    /**
     * Compares the jar version with plugins/RadiantClaims/.last-version, prints "versión anterior -> versión nueva"
     * (or the first install) when it changed, and only then rewrites the file.
     */
    private void checkVersion() {
        String current = getPluginMeta().getVersion();
        File file = new File(getDataFolder(), ".last-version");
        try {
            Files.createDirectories(getDataFolder().toPath());
            if (!file.isFile()) {
                getLogger().info("RadiantClaims " + current + " instalado por primera vez.");
            } else {
                String previous = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
                if (previous.equals(current)) {
                    return;
                }
                String direction = Versions.compare(previous, current) > 0 ? "DOWNGRADE" : "ACTUALIZACIÓN";
                getLogger().warning("============================================================");
                getLogger().warning(" RadiantClaims " + direction + " detectada: " + (previous.isEmpty() ? "desconocida" : previous) + " -> " + current);
                getLogger().warning(" Revisa el README. Las claves nuevas se añaden solas a tus");
                getLogger().warning(" archivos .yml con su valor por defecto.");
                getLogger().warning("============================================================");
            }
            Files.writeString(file.toPath(), current, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            getLogger().warning("No se pudo leer/escribir .last-version: " + ex.getMessage());
        }
    }

    // ── accessors ──

    public Messages msg() {
        return messages;
    }

    public YamlConfiguration blocksConfig() {
        return blocksFile.get();
    }

    public YamlConfiguration flagsConfig() {
        return flagsFile.get();
    }

    public YamlConfiguration guiConfig() {
        return guiFile.get();
    }

    public StorageService storage() {
        return storage;
    }

    public ClaimManager claims() {
        return claims;
    }

    public ClaimActions actions() {
        return actions;
    }

    public TierRegistry tiers() {
        return tiers;
    }

    public FlagRegistry flags() {
        return flags;
    }

    public Economy economy() {
        return economy;
    }

    public WorldGuardHook worldGuard() {
        return worldGuard;
    }

    public RadiantPvpHook pvp() {
        return pvp;
    }

    public MenuManager menus() {
        return menus;
    }

    public ChatInput input() {
        return input;
    }

    public BorderVisualizer visualizer() {
        return visualizer;
    }

    public HologramManager holograms() {
        return holograms;
    }

    public TeleportManager teleports() {
        return teleports;
    }

    public MovementListener movement() {
        return movement;
    }

    public PurgeService purge() {
        return purge;
    }

    public UpdateChecker updates() {
        return updates;
    }
}

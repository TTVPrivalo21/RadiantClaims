package dev.privalo.claims.storage;

import dev.privalo.claims.RadiantClaims;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Runs every storage operation on one dedicated thread, so the main thread never waits for disk I/O
 * (except the initial load on enable and the final flush on disable). SQLite falls back to YAML when the
 * database cannot be opened.
 */
public final class StorageService {

    /** Everything stored, read once on enable. */
    public record Loaded(List<ClaimSnapshot> claims, List<PlayerSnapshot> players) {
    }

    private final RadiantClaims plugin;
    private ExecutorService executor;
    private ClaimStorage backend;

    public StorageService(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    /** Opens the configured backend and reads everything (blocks until done). */
    public Loaded start() throws Exception {
        executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "RadiantClaims-Storage");
            thread.setDaemon(true);
            return thread;
        });
        String type = plugin.getConfig().getString("storage.type", "sqlite").trim().toLowerCase(Locale.ROOT);
        File data = new File(plugin.getDataFolder(), "data");
        if (!data.isDirectory() && !data.mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta data/.");
        }
        ClaimStorage chosen = type.equals("yaml") ? new YamlClaimStorage(data) : new SqliteClaimStorage(new File(data, "claims.db"));
        Future<Loaded> future = executor.submit(() -> {
            try {
                chosen.open();
                backend = chosen;
            } catch (Exception ex) {
                if (chosen instanceof YamlClaimStorage) {
                    throw ex;
                }
                plugin.getLogger().severe("No se pudo abrir SQLite (" + ex.getMessage() + "); se usa YAML como respaldo.");
                ClaimStorage fallback = new YamlClaimStorage(data);
                fallback.open();
                backend = fallback;
            }
            return new Loaded(backend.loadClaims(), backend.loadPlayers());
        });
        Loaded loaded = future.get(30, TimeUnit.SECONDS);
        plugin.getLogger().info("Almacenamiento " + backend.name() + ": " + loaded.claims().size() + " terreno(s), "
                + loaded.players().size() + " jugador(es).");
        return loaded;
    }

    public String backendName() {
        return backend == null ? "?" : backend.name();
    }

    public void saveClaims(List<ClaimSnapshot> claims) {
        if (!claims.isEmpty()) {
            run("guardar terrenos", () -> backend.saveClaims(claims));
        }
    }

    public void deleteClaim(int id) {
        run("borrar el terreno #" + id, () -> backend.deleteClaim(id));
    }

    public void savePlayers(List<PlayerSnapshot> players) {
        if (!players.isEmpty()) {
            run("guardar jugadores", () -> backend.savePlayers(players));
        }
    }

    /** Waits for pending writes and closes the backend (on disable). */
    public void shutdown() {
        if (executor == null) {
            return;
        }
        run("cerrar el almacenamiento", () -> backend.close());
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("El almacenamiento tardó más de 15 s en cerrarse; puede haberse perdido el último guardado.");
                executor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /** One storage task. */
    @FunctionalInterface
    private interface Task {
        void run() throws Exception;
    }

    private void run(String what, Task task) {
        if (executor == null || executor.isShutdown() || backend == null) {
            return;
        }
        executor.execute(() -> {
            try {
                task.run();
            } catch (Exception ex) {
                plugin.getLogger().warning("Error al " + what + " (" + backendName() + "): " + ex.getMessage());
            }
        });
    }
}

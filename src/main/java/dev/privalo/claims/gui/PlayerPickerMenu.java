package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Paged list of online players; clicking one hands it to the callback (admin "give block to..."). */
public final class PlayerPickerMenu extends Menu {

    private final String titleText;
    private final Consumer<Player> onPick;
    private final Runnable back;
    private final int page;

    public PlayerPickerMenu(RadiantClaims plugin, Player viewer, String titleText, Consumer<Player> onPick, Runnable back, int page) {
        super(plugin, viewer);
        this.titleText = titleText;
        this.onPick = onPick;
        this.back = back;
        this.page = page;
    }

    @Override
    protected String title() {
        return titleText;
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort(Comparator.comparing(p -> p.getName().toLowerCase(java.util.Locale.ROOT)));
        paged(players, page, target -> items().head("pick-player", target.getUniqueId(), "player", target.getName()),
                target -> click -> {
                    if (!target.isOnline()) {
                        plugin.msg().send(viewer, "player-offline", "player", target.getName());
                        open();
                        return;
                    }
                    onPick.accept(target);
                }, newPage -> new PlayerPickerMenu(plugin, viewer, titleText, onPick, back, newPage).open());
        set(49, items().button("back"), click -> back.run());
    }
}

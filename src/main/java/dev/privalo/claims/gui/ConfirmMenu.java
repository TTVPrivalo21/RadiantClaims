package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Generic yes/no screen: the info item in the middle, confirm on the left, cancel on the right. */
public final class ConfirmMenu extends Menu {

    private final String titleText;
    private final ItemStack info;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    public ConfirmMenu(RadiantClaims plugin, Player viewer, String titleText, ItemStack info, Runnable onConfirm, Runnable onCancel) {
        super(plugin, viewer);
        this.titleText = titleText;
        this.info = info;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    @Override
    protected String title() {
        return titleText;
    }

    @Override
    protected int rows() {
        return 3;
    }

    @Override
    protected void build() {
        set(11, items().button("confirm"), click -> {
            close();
            onConfirm.run();
        });
        set(13, info, null);
        set(15, items().button("cancel"), click -> {
            if (onCancel != null) {
                onCancel.run();
            } else {
                close();
            }
        });
    }
}

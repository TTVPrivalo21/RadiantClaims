package dev.privalo.claims.economy;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.hook.VaultHook;
import dev.privalo.claims.util.Text;
import org.bukkit.entity.Player;

/**
 * Prices of the shop, upgrades and chunks. With Vault the money is withdrawn; without Vault everything is
 * free when economy.free-without-vault is true, otherwise paid actions are refused.
 */
public final class Economy {

    private final RadiantClaims plugin;
    private final VaultHook vault = new VaultHook();

    public Economy(RadiantClaims plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        vault.setup(plugin.getLogger());
    }

    public boolean vault() {
        return vault.available();
    }

    /** True when paid actions can happen (Vault present or free mode). */
    public boolean usable() {
        return vault.available() || plugin.getConfig().getBoolean("economy.free-without-vault", true);
    }

    /** Price shown to players: Vault's format, "Gratis" when 0 or when free without Vault. */
    public String format(double amount) {
        if (amount <= 0 || (!vault.available() && plugin.getConfig().getBoolean("economy.free-without-vault", true))) {
            return plugin.msg().raw("free-label");
        }
        if (vault.available()) {
            return vault.format(amount);
        }
        return plugin.getConfig().getString("economy.symbol", "$") + Text.number(amount);
    }

    public String balance(Player player) {
        if (!vault.available()) {
            return plugin.msg().raw("no-economy-label");
        }
        return vault.format(vault.balance(player));
    }

    /**
     * Charges the player; sends the reason and returns false when not possible (no economy, not enough money).
     */
    public boolean charge(Player player, double amount) {
        if (amount <= 0) {
            return true;
        }
        if (!vault.available()) {
            if (plugin.getConfig().getBoolean("economy.free-without-vault", true)) {
                return true;
            }
            plugin.msg().send(player, "no-economy");
            return false;
        }
        if (!vault.has(player, amount)) {
            plugin.msg().send(player, "not-enough-money", "price", vault.format(amount), "balance", vault.format(vault.balance(player)));
            return false;
        }
        if (!vault.withdraw(player, amount)) {
            plugin.msg().send(player, "payment-failed");
            return false;
        }
        return true;
    }

    /** Gives money back (failed operation after charging). */
    public void refund(Player player, double amount) {
        if (amount > 0 && vault.available()) {
            vault.deposit(player, amount);
        }
    }
}

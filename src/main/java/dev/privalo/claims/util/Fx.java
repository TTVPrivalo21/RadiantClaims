package dev.privalo.claims.util;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

import java.util.Locale;

/** Native sounds and emerald particles parsed from config strings. */
public final class Fx {

    public static final Color EMERALD = Color.fromRGB(0x10, 0xB9, 0x81);
    public static final Color EMERALD_LIGHT = Color.fromRGB(0x34, 0xD3, 0x99);
    public static final Color EMERALD_PALE = Color.fromRGB(0xA7, 0xF3, 0xD0);
    public static final Color DENIED = Color.fromRGB(0xEF, 0x44, 0x44);

    private Fx() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    /** "entity.player.levelup:1:1.2" → plays it for one player at their position. */
    public static void sound(Player player, String spec) {
        Sound parsed = Sound.parse(spec);
        if (parsed != null && player != null) {
            player.playSound(player.getLocation(), parsed.key(), parsed.volume(), parsed.pitch());
        }
    }

    /** Plays a sound in the world at a location (everyone nearby hears it). */
    public static void sound(Location location, String spec) {
        Sound parsed = Sound.parse(spec);
        if (parsed != null && location.getWorld() != null) {
            location.getWorld().playSound(location, parsed.key(), parsed.volume(), parsed.pitch());
        }
    }

    /** Parsed sound spec. */
    public record Sound(String key, float volume, float pitch) {

        public static Sound parse(String spec) {
            if (spec == null || spec.isBlank()) {
                return null;
            }
            String[] parts = spec.trim().split(":");
            int index = 0;
            String key = parts[index++].toLowerCase(Locale.ROOT);
            if (key.equals("minecraft") && parts.length > 1) {
                key = parts[index++].toLowerCase(Locale.ROOT);
            }
            float volume = 1f;
            float pitch = 1f;
            try {
                if (parts.length > index) {
                    volume = Float.parseFloat(parts[index++]);
                }
                if (parts.length > index) {
                    pitch = Float.parseFloat(parts[index]);
                }
            } catch (NumberFormatException ex) {
                return null;
            }
            return new Sound(key, volume, pitch);
        }
    }

    /** One dust particle only the given player sees. */
    public static void dust(Player player, double x, double y, double z, Color color, float size) {
        player.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, new Particle.DustOptions(color, size));
    }

    /** "#10B981" → Color (emerald when malformed). */
    public static Color color(String hex) {
        if (hex == null) {
            return EMERALD;
        }
        String value = hex.trim().replace("#", "");
        if (!value.matches("[0-9A-Fa-f]{6}")) {
            return EMERALD;
        }
        return Color.fromRGB(Integer.parseInt(value, 16));
    }

    /** Green sparkle burst at a location (claim created, upgraded, purchase done). */
    public static void burst(Location location) {
        if (location.getWorld() != null) {
            location.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, location, 24, 0.6, 0.6, 0.6, 0.05);
        }
    }
}

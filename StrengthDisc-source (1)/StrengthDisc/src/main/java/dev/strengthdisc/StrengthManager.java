package dev.strengthdisc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

/** Stores each player's Strength on the player itself, so it survives restarts. */
public final class StrengthManager {

    private final StrengthDiscPlugin plugin;
    private final NamespacedKey key;

    public StrengthManager(StrengthDiscPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "strength");
    }

    public int min() {
        return plugin.getConfig().getInt("strength.min", -5);
    }

    public int max() {
        return plugin.getConfig().getInt("strength.max", 5);
    }

    public int get(Player player) {
        int start = plugin.getConfig().getInt("strength.starting", 0);
        int value = player.getPersistentDataContainer().getOrDefault(key, PersistentDataType.INTEGER, start);
        return clamp(value);
    }

    public int set(Player player, int value) {
        int clamped = clamp(value);
        player.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, clamped);
        return clamped;
    }

    /** Adds (or subtracts) strength and returns the new value. */
    public int add(Player player, int delta) {
        return set(player, get(player) + delta);
    }

    public boolean isMax(Player player) {
        return get(player) >= max();
    }

    public int clamp(int value) {
        return Math.max(min(), Math.min(max(), value));
    }

    public static String format(int strength) {
        return strength > 0 ? "+" + strength : String.valueOf(strength);
    }

    public void showActionBar(Player player) {
        int s = get(player);
        NamedTextColor color = s > 0 ? NamedTextColor.RED : (s < 0 ? NamedTextColor.GRAY : NamedTextColor.WHITE);
        player.sendActionBar(Component.text("Strength: " + format(s), color));
    }
}

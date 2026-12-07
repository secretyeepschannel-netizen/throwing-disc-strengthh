package dev.strengthdisc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Builds and recognises the Strength Disc and Strength Shard items. */
public final class DiscItem {

    private final StrengthDiscPlugin plugin;
    private final NamespacedKey discKey;
    private final NamespacedKey shardKey;

    public DiscItem(StrengthDiscPlugin plugin) {
        this.plugin = plugin;
        this.discKey = new NamespacedKey(plugin, "strength_disc");
        this.shardKey = new NamespacedKey(plugin, "strength_shard");
    }

    public NamespacedKey discKey() {
        return discKey;
    }

    public ItemStack createDisc() {
        ItemStack item = new ItemStack(Material.MUSIC_DISC_STAL);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Strength Disc", NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Right-click to throw.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Ricochets, pierces, and returns.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Damage grows with your Strength.", NamedTextColor.DARK_RED)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        meta.getPersistentDataContainer().set(discKey, PersistentDataType.BYTE, (byte) 1);
        if (meta instanceof Damageable damageable) {
            damageable.setMaxDamage(plugin.getConfig().getInt("disc.durability", 250));
            damageable.setDamage(0);
        }
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createShard() {
        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Strength Shard", NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("Right-click to absorb +1 Strength.", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(shardKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isDisc(ItemStack item) {
        return hasTag(item, discKey);
    }

    public boolean isShard(ItemStack item) {
        return hasTag(item, shardKey);
    }

    private boolean hasTag(ItemStack item, NamespacedKey key) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** Wears the disc down by one throw. Returns true if it just broke. */
    public boolean wear(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof Damageable damageable) {
            int max = damageable.hasMaxDamage()
                    ? damageable.getMaxDamage()
                    : plugin.getConfig().getInt("disc.durability", 250);
            damageable.setDamage(damageable.getDamage() + 1);
            item.setItemMeta(meta);
            return damageable.getDamage() >= max;
        }
        return false;
    }
}

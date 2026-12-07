package dev.strengthdisc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class DiscListener implements Listener {

    private final StrengthDiscPlugin plugin;
    private final Map<UUID, Long> lastThrow = new HashMap<>();

    public DiscListener(StrengthDiscPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        ItemStack item = event.getItem();
        if (hand == null || item == null) {
            return;
        }

        Player player = event.getPlayer();

        if (plugin.items().isDisc(item)) {
            event.setCancelled(true); // Don't put it in a jukebox.
            throwDisc(player, hand);
        } else if (plugin.items().isShard(item)) {
            event.setCancelled(true);
            absorbShard(player, hand);
        }
    }

    private void throwDisc(Player player, EquipmentSlot hand) {
        long cooldownMs = (long) (plugin.getConfig().getDouble("disc.cooldown-seconds", 0.5) * 1000);
        long now = System.currentTimeMillis();
        Long last = lastThrow.get(player.getUniqueId());
        if (last != null && now - last < cooldownMs) {
            return;
        }
        lastThrow.put(player.getUniqueId(), now);

        ItemStack held = player.getInventory().getItem(hand);
        if (!plugin.items().isDisc(held)) {
            return;
        }

        ItemStack thrown = held.clone();
        thrown.setAmount(1);
        if (held.getAmount() > 1) {
            held.setAmount(held.getAmount() - 1);
        } else {
            player.getInventory().setItem(hand, null);
        }

        new DiscFlight(plugin, player, thrown).start();
        plugin.strength().showActionBar(player);
    }

    private void absorbShard(Player player, EquipmentSlot hand) {
        StrengthManager strength = plugin.strength();
        if (strength.isMax(player)) {
            player.sendMessage(Component.text("You are already at max Strength.", NamedTextColor.GRAY));
            return;
        }
        ItemStack held = player.getInventory().getItem(hand);
        if (!plugin.items().isShard(held)) {
            return;
        }
        held.setAmount(held.getAmount() - 1);
        player.getInventory().setItem(hand, held.getAmount() <= 0 ? null : held);

        strength.add(player, 1);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        strength.showActionBar(player);
    }

    /** Strength SMP rule: a player kill gives the killer Strength, and costs the victim Strength. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) {
            return;
        }
        var cfg = plugin.getConfig();
        StrengthManager strength = plugin.strength();

        int gained = cfg.getInt("strength.gain-per-kill", 1);
        int lost = cfg.getInt("strength.loss-per-death", 1);

        strength.add(killer, gained);
        strength.add(victim, -lost);

        killer.sendMessage(Component.text("Kill! Strength is now " + StrengthManager.format(strength.get(killer)) + ".",
                NamedTextColor.RED));
        victim.sendMessage(Component.text("You died. Strength is now " + StrengthManager.format(strength.get(victim)) + ".",
                NamedTextColor.GRAY));
        killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 0.8f);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        lastThrow.remove(player.getUniqueId());
        // Copy first: forceReturn() removes the flight from the live set.
        for (DiscFlight flight : new ArrayList<>(plugin.flights())) {
            if (flight.owner().equals(player)) {
                flight.forceReturn();
            }
        }
    }
}

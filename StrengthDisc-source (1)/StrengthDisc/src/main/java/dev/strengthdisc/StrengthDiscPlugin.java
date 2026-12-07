package dev.strengthdisc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class StrengthDiscPlugin extends JavaPlugin implements TabExecutor {

    private StrengthManager strength;
    private DiscItem items;
    private final Set<DiscFlight> flights = new HashSet<>();
    private NamespacedKey recipeKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.strength = new StrengthManager(this);
        this.items = new DiscItem(this);

        Bukkit.getPluginManager().registerEvents(new DiscListener(this), this);

        for (String name : List.of("strength", "strengthdisc", "withdraw")) {
            var command = getCommand(name);
            if (command != null) {
                command.setExecutor(this);
                command.setTabCompleter(this);
            }
        }

        registerRecipe();
    }

    @Override
    public void onDisable() {
        for (DiscFlight flight : new ArrayList<>(flights)) {
            flight.forceReturn();
        }
        flights.clear();
        if (recipeKey != null) {
            Bukkit.removeRecipe(recipeKey);
        }
    }

    public StrengthManager strength() {
        return strength;
    }

    public DiscItem items() {
        return items;
    }

    public Set<DiscFlight> flights() {
        return flights;
    }

    private void registerRecipe() {
        if (recipeKey != null) {
            Bukkit.removeRecipe(recipeKey);
            recipeKey = null;
        }
        if (!getConfig().getBoolean("disc.recipe-enabled", true)) {
            return;
        }
        recipeKey = new NamespacedKey(this, "strength_disc");
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, items.createDisc());
        recipe.shape(" I ", "IDI", " I ");
        recipe.setIngredient('I', Material.IRON_INGOT);
        recipe.setIngredient('D', Material.DIAMOND);
        Bukkit.addRecipe(recipe);
    }

    // ------------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase()) {
            case "strength" -> handleStrength(sender, args);
            case "strengthdisc" -> handleDisc(sender, args);
            case "withdraw" -> handleWithdraw(sender);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void handleStrength(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) {
                msg(sender, "Your Strength: " + StrengthManager.format(strength.get(p)), NamedTextColor.RED);
            } else {
                msg(sender, "Usage: /strength <player>", NamedTextColor.GRAY);
            }
            return;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("reload")) {
            if (!sender.hasPermission("strengthdisc.admin")) {
                msg(sender, "You don't have permission.", NamedTextColor.RED);
                return;
            }
            reloadConfig();
            registerRecipe();
            msg(sender, "StrengthDisc config reloaded.", NamedTextColor.GREEN);
            return;
        }

        if (sub.equals("set")) {
            if (!sender.hasPermission("strengthdisc.admin")) {
                msg(sender, "You don't have permission.", NamedTextColor.RED);
                return;
            }
            if (args.length < 3) {
                msg(sender, "Usage: /strength set <player> <amount>", NamedTextColor.GRAY);
                return;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                msg(sender, "Player not found.", NamedTextColor.RED);
                return;
            }
            int amount;
            try {
                amount = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                msg(sender, "Amount must be a whole number.", NamedTextColor.RED);
                return;
            }
            int now = strength.set(target, amount);
            msg(sender, target.getName() + " now has Strength " + StrengthManager.format(now) + ".", NamedTextColor.GREEN);
            strength.showActionBar(target);
            return;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            msg(sender, "Player not found.", NamedTextColor.RED);
            return;
        }
        msg(sender, target.getName() + "'s Strength: " + StrengthManager.format(strength.get(target)), NamedTextColor.RED);
    }

    private void handleDisc(CommandSender sender, String[] args) {
        if (!sender.hasPermission("strengthdisc.admin")) {
            msg(sender, "You don't have permission.", NamedTextColor.RED);
            return;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("give")) {
            msg(sender, "Usage: /strengthdisc give [player]", NamedTextColor.GRAY);
            return;
        }
        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            msg(sender, "Specify a player.", NamedTextColor.GRAY);
            return;
        }
        if (target == null) {
            msg(sender, "Player not found.", NamedTextColor.RED);
            return;
        }
        giveOrDrop(target, items.createDisc());
        msg(sender, "Gave a Strength Disc to " + target.getName() + ".", NamedTextColor.GREEN);
    }

    private void handleWithdraw(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            msg(sender, "Only players can withdraw Strength.", NamedTextColor.RED);
            return;
        }
        if (strength.get(player) <= strength.min()) {
            msg(sender, "You have no Strength to withdraw.", NamedTextColor.RED);
            return;
        }
        strength.add(player, -1);
        giveOrDrop(player, items.createShard());
        strength.showActionBar(player);
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        var leftover = player.getInventory().addItem(stack);
        leftover.values().forEach(s -> player.getWorld().dropItemNaturally(player.getLocation(), s));
    }

    private void msg(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String name = command.getName().toLowerCase();
        if (name.equals("strength")) {
            if (args.length == 1) {
                out.addAll(onlineNames());
                if (sender.hasPermission("strengthdisc.admin")) {
                    out.add("set");
                    out.add("reload");
                }
            } else if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
                out.addAll(onlineNames());
            }
        } else if (name.equals("strengthdisc")) {
            if (args.length == 1) {
                out.add("give");
            } else if (args.length == 2) {
                out.addAll(onlineNames());
            }
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase();
        out.removeIf(s -> !s.toLowerCase().startsWith(prefix));
        return out;
    }

    private List<String> onlineNames() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            names.add(p.getName());
        }
        return names;
    }
}

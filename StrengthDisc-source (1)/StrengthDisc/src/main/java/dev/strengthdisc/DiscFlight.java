package dev.strengthdisc;

import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * One thrown disc. It flies out, ricochets off blocks, slices through every mob it
 * touches, then boomerangs back to the thrower.
 */
public final class DiscFlight extends BukkitRunnable {

    private final StrengthDiscPlugin plugin;
    private final Player owner;
    private final World world;
    private final ItemStack item;
    private final ItemDisplay display;

    private final double baseSpeed;
    private final double returnSpeed;
    private final double maxRange;
    private final double hitRadius;
    private final int maxTicks;
    private final int maxBounces;
    private final double bounceGain;
    private final double maxSpeed;
    private final double damage;
    private final boolean empowered;

    private final Location pos;
    private Vector vel;
    private boolean returning = false;
    private boolean finished = false;
    private int bounces = 0;
    private int ticks = 0;
    private double travelled = 0;
    private float spin = 0f;
    private final Set<UUID> hitThisLeg = new HashSet<>();

    public DiscFlight(StrengthDiscPlugin plugin, Player owner, ItemStack item) {
        this.plugin = plugin;
        this.owner = owner;
        this.world = owner.getWorld();
        this.item = item;

        var cfg = plugin.getConfig();
        this.baseSpeed = cfg.getDouble("disc.speed", 1.3);
        this.returnSpeed = cfg.getDouble("disc.return-speed", 1.7);
        this.maxRange = cfg.getDouble("disc.max-range", 28.0);
        this.hitRadius = cfg.getDouble("disc.hit-radius", 0.9);
        this.maxTicks = cfg.getInt("disc.max-flight-ticks", 200);
        this.bounceGain = cfg.getDouble("disc.bounce-speed-gain", 1.08);
        this.maxSpeed = baseSpeed * cfg.getDouble("disc.max-speed-multiplier", 1.8);

        StrengthManager strength = plugin.strength();
        int s = strength.get(owner);
        this.empowered = strength.isMax(owner);
        this.damage = Math.max(
                cfg.getDouble("disc.min-damage", 1.0),
                cfg.getDouble("disc.base-damage", 6.0) + s * cfg.getDouble("disc.damage-per-strength", 1.5));
        this.maxBounces = cfg.getInt("disc.base-bounces", 3)
                + (empowered ? cfg.getInt("disc.max-strength-bonus-bounces", 2) : 0);

        Vector dir = owner.getEyeLocation().getDirection().normalize();
        this.pos = owner.getEyeLocation().add(dir.clone().multiply(0.6)).subtract(0, 0.2, 0);
        this.vel = dir.multiply(baseSpeed);

        Location spawn = pos.clone();
        this.display = world.spawn(spawn, ItemDisplay.class, d -> {
            ItemStack shown = item.clone();
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(new Transformation(
                    new Vector3f(),
                    new AxisAngle4f((float) Math.toRadians(90), 1f, 0f, 0f),
                    new Vector3f(0.9f, 0.9f, 0.9f),
                    new AxisAngle4f()));
            d.setTeleportDuration(1);
            d.setPersistent(false);
            d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
            if (empowered) {
                d.setGlowing(true);
                d.setGlowColorOverride(Color.RED);
            }
        });

        world.playSound(pos, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 1.3f);
    }

    public Player owner() {
        return owner;
    }

    public void start() {
        plugin.flights().add(this);
        runTaskTimer(plugin, 1L, 1L);
    }

    @Override
    public void run() {
        if (finished) {
            return;
        }
        if (!owner.isOnline() || owner.isDead() || !owner.getWorld().equals(world)) {
            dropAtDisc();
            return;
        }
        if (++ticks > maxTicks) {
            if (!returning) {
                startReturn();
            }
            if (ticks > maxTicks + 100) {
                // Failsafe: the thrower could not be reached, so hand the disc over directly.
                finishAndReturn();
                return;
            }
        }

        if (returning) {
            tickReturn();
        } else {
            tickOutbound();
        }
        if (finished) {
            return;
        }

        hitEntities();
        updateDisplay();
    }

    private void tickOutbound() {
        if (!pos.getBlock().isPassable()) {
            startReturn();
            return;
        }

        double len = vel.length();
        Vector dir = vel.clone().normalize();
        RayTraceResult ray = world.rayTraceBlocks(pos, dir, len, FluidCollisionMode.NEVER, true);

        if (ray != null) {
            Vector hit = ray.getHitPosition();
            BlockFace face = ray.getHitBlockFace();
            Vector normal = face != null ? face.getDirection() : dir.clone().multiply(-1);

            pos.setX(hit.getX() + normal.getX() * 0.15);
            pos.setY(hit.getY() + normal.getY() * 0.15);
            pos.setZ(hit.getZ() + normal.getZ() * 0.15);

            // Reflect the velocity off the surface and speed up slightly.
            double dot = vel.dot(normal);
            vel.subtract(normal.clone().multiply(2 * dot));
            double newSpeed = Math.min(vel.length() * bounceGain, maxSpeed);
            vel.normalize().multiply(newSpeed);

            bounces++;
            hitThisLeg.clear();
            world.playSound(pos, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.0f, 1.2f + bounces * 0.1f);
            world.spawnParticle(Particle.CRIT, pos, 8, 0.15, 0.15, 0.15, 0.2);

            if (bounces > maxBounces) {
                startReturn();
            }
        } else {
            pos.add(vel);
            travelled += len;
            if (travelled >= maxRange) {
                startReturn();
            }
        }

        trail();
    }

    private void tickReturn() {
        Location target = owner.getLocation().add(0, 1.0, 0);
        Vector to = target.toVector().subtract(pos.toVector());
        double dist = to.length();
        if (dist <= 1.3) {
            finishAndReturn();
            return;
        }
        vel = to.normalize().multiply(Math.min(returnSpeed, dist));
        pos.add(vel);
        trail();
    }

    private void startReturn() {
        returning = true;
        hitThisLeg.clear();
        world.playSound(pos, Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.4f);
    }

    private void trail() {
        if (empowered) {
            world.spawnParticle(Particle.END_ROD, pos, 2, 0.05, 0.05, 0.05, 0.0);
        } else {
            world.spawnParticle(Particle.CRIT, pos, 1, 0.05, 0.05, 0.05, 0.0);
        }
    }

    private void hitEntities() {
        for (Entity entity : world.getNearbyEntities(pos, hitRadius, hitRadius, hitRadius)) {
            if (!(entity instanceof LivingEntity target)
                    || entity instanceof ArmorStand
                    || entity.equals(owner)
                    || target.isDead()
                    || hitThisLeg.contains(entity.getUniqueId())) {
                continue;
            }
            if (target instanceof Player p
                    && (p.getGameMode() == GameMode.SPECTATOR || !world.getPVP())) {
                continue;
            }

            hitThisLeg.add(entity.getUniqueId());
            target.setNoDamageTicks(0);
            // Damaging "as" the owner means a kill credits the owner (getKiller()).
            target.damage(damage, owner);

            world.playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0f, 0.9f);
            world.spawnParticle(Particle.CRIT, target.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.3);
        }
    }

    private void updateDisplay() {
        spin += 38f;
        Location l = pos.clone();
        l.setYaw(spin);
        l.setPitch(0f);
        if (display.isValid()) {
            display.teleport(l);
        }
    }

    /** Disc made it home: wear it down and hand it back. */
    private void finishAndReturn() {
        if (finished) {
            return;
        }
        cleanup();

        if (plugin.items().wear(item)) {
            owner.getWorld().playSound(owner.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
            owner.sendMessage(net.kyori.adventure.text.Component.text("Your Strength Disc broke!",
                    net.kyori.adventure.text.format.NamedTextColor.RED));
            return;
        }

        var leftover = owner.getInventory().addItem(item);
        if (!leftover.isEmpty()) {
            HashMap<Integer, ItemStack> rest = new HashMap<>(leftover);
            for (ItemStack stack : rest.values()) {
                owner.getWorld().dropItemNaturally(owner.getLocation(), stack);
            }
        }
        owner.playSound(owner.getLocation(), Sound.ITEM_TRIDENT_RETURN, 0.7f, 1.8f);
    }

    /** Thrower vanished (quit, died, changed world): leave the disc where it is. */
    private void dropAtDisc() {
        if (finished) {
            return;
        }
        cleanup();
        world.dropItemNaturally(pos, item);
    }

    /** Plugin disabling or thrower quitting: give the disc straight back if possible. */
    public void forceReturn() {
        if (finished) {
            return;
        }
        if (owner.isOnline() && !owner.isDead()) {
            finishAndReturn();
        } else {
            dropAtDisc();
        }
    }

    private void cleanup() {
        finished = true;
        plugin.flights().remove(this);
        if (display.isValid()) {
            display.remove();
        }
        try {
            cancel();
        } catch (IllegalStateException ignored) {
            // Not scheduled yet or already cancelled.
        }
    }
}

package com.dotaCraft.Manager;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class AttackManager implements Listener {

    private final Map<UUID, Integer> lastInputTick = new HashMap<>();
    private final Map<UUID, Integer> lastEntityHitTick = new HashMap<>();
    private final Set<UUID> activeAttackingPlayers = new HashSet<>();

    public AttackManager() {
        startAttackLoop();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLeftClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        int currentTick = Bukkit.getCurrentTick();

        Integer hitTick = lastEntityHitTick.get(player.getUniqueId());
        if (hitTick != null && (currentTick - hitTick) <= 1) {
            return;
        }

        registerPlayerInput(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;

        event.setCancelled(true);
        lastEntityHitTick.put(player.getUniqueId(), Bukkit.getCurrentTick());

        registerPlayerInput(player);
    }

    private void registerPlayerInput(Player player) {
        Hero hero = HeroManager.getHero(player);
        if (hero == null) return;

        int currentTick = Bukkit.getCurrentTick();
        Integer prevTick = lastInputTick.get(player.getUniqueId());

        if (prevTick != null && prevTick == currentTick) {
            return;
        }

        lastInputTick.put(player.getUniqueId(), currentTick);
        activeAttackingPlayers.add(player.getUniqueId());

        tryExecuteAttack(hero);
    }

    private void startAttackLoop() {
        new BukkitRunnable() {
            @Override
            public void run() {
                int currentTick = Bukkit.getCurrentTick();
                Iterator<UUID> iterator = activeAttackingPlayers.iterator();

                while (iterator.hasNext()) {
                    UUID uuid = iterator.next();
                    Player player = Bukkit.getPlayer(uuid);

                    if (player == null || !player.isOnline()) {
                        iterator.remove();
                        lastInputTick.remove(uuid);
                        lastEntityHitTick.remove(uuid);
                        continue;
                    }

                    Hero hero = HeroManager.getHero(player);
                    if (hero == null) {
                        iterator.remove();
                        lastInputTick.remove(uuid);
                        lastEntityHitTick.remove(uuid);
                        continue;
                    }

                    Integer lastTick = lastInputTick.get(uuid);

                    if (lastTick == null || (currentTick - lastTick) > 2) {
                        iterator.remove();
                        lastInputTick.remove(uuid);
                        continue;
                    }

                    tryExecuteAttack(hero);
                }
            }
        }.runTaskTimer(DotaCraft.getInstance(), 1L, 1L);
    }

    private void tryExecuteAttack(Hero hero) {
        if (hero.isChanneling()) {
            return;
        }

        if (!hero.canAttack()) {
            return;
        }

        hero.resetAttackCooldown();
        performAttack(hero);
    }

    private void performAttack(Hero attackerHero) {
        Player player = attackerHero.getPlayer();
        player.swingMainHand();

        double range = attackerHero.getAttackRange();
        Entity primaryTarget = findPrimaryTarget(player, range);

        if (primaryTarget == null) return;

        double damage = attackerHero.getMainDamage();

        if (attackerHero.isRanged()) {
            attackerHero.launchProjectile(attackerHero, primaryTarget, damage);
        } else {
            DamageManager.dealDamage(attackerHero, primaryTarget, damage, Ability.DamageTypes.PHYSICAL);
        }
    }

    private Entity findPrimaryTarget(Player player, double range) {
        Location eyeLoc = player.getEyeLocation();
        Vector dir = eyeLoc.getDirection();

        var rayTrace = player.getWorld().rayTraceEntities(
                eyeLoc,
                dir,
                range,
                0.25,
                entity -> ((entity instanceof LivingEntity && !(entity instanceof ArmorStand)) || entity instanceof Interaction)
                        && !entity.equals(player)
                        && !entity.isInvulnerable()
        );

        if (rayTrace != null && rayTrace.getHitEntity() != null) {
            return rayTrace.getHitEntity();
        }

        Entity bestTarget = null;
        double closestAngle = Math.toRadians(8);

        for (Entity entity : player.getNearbyEntities(range, range, range)) {
            if (entity instanceof org.bukkit.entity.ArmorStand || entity instanceof org.bukkit.entity.Display) {
                continue;
            }
            if ((!(entity instanceof LivingEntity) && !(entity instanceof Interaction))
                    || entity.equals(player)
                    || entity.isInvulnerable()) {
                continue;
            }

            Location targetCenter = entity.getLocation().add(0, entity.getHeight() / 2.0, 0);
            Vector toTarget = targetCenter.subtract(eyeLoc).toVector();

            double distance = toTarget.length();
            if (distance > range) continue;

            double angle = dir.angle(toTarget);

            if (angle < closestAngle) {
                closestAngle = angle;
                bestTarget = entity;
            }
        }

        return bestTarget;
    }
}
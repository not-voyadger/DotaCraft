package com.dotaCraft.Hero.impl.invoker;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Item.Item;
import com.dotaCraft.Manager.DamageManager;
import com.dotaCraft.Manager.HeroManager;
import com.dotaCraft.Manager.IconManager;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;

public class GhostWalk extends Ability {

    public static final String ICON = ""; //TODO
    private static final String effectIcon = "\uE511";
    private double[] movementSpeedBonus = {-20, -15, -10, -5, 0, 5, 10, 15, 20}; // percent
    private double[] manaRegen = { 2, 4, 6, 8, 10, 12, 14, 16, 18};
    private double[] healthRegen = { 2, 4, 6, 8, 10, 12, 14, 16, 18};

    public GhostWalk() {
        super(
                DamageTypes.NONE,
                AbilityTypes.NO_TARGET,
                TargetTypes.NONE,
                DispelTypes.NONE,
                new double[] {0, 0, 0, 0, 0, 0, 0},
                new double[] {175, 175, 175, 175, 175, 175, 175},
                new double[] {0, 0, 0, 0, 0, 0, 0},
                new double[] {40, 40, 40, 40, 40, 40, 40},
                new double[] {0, 0, 0, 0, 0, 0, 0},
                0,
                new double[] {450, 450, 450, 450, 450, 450, 450},
                new double[] {50, 50, 50, 50, 50, 50, 50},
                1,
                7,
                0,
                false,
                false,
                true,
                ICON
        );
    }

    @Override
    public boolean cast(Hero hero) {
        Player player = hero.getPlayer();
        Location targetLoc = player.getLocation();
        World world = targetLoc.getWorld();

        int currentWexLevel = 0;
        int currentQuasLevel = 0;

        int totalTicks = (int) getDuration(getAbilityLevel()) * 20;

        if (hero instanceof Invoker invoker) {
            currentWexLevel = invoker.getWexLevel();
            currentQuasLevel = invoker.getQuasLevel();
        }

        //movement speed and mana regen boost based of wex level
        double manaBonus = manaRegen[currentWexLevel - 1];
        double moveSpeedBonus = (currentWexLevel > 0) ? movementSpeedBonus[currentWexLevel] : 0;
        hero.addBonusMoveSpeedPercent(moveSpeedBonus); //something is wrong here

        //slowness and healthregen based on quas level
        double healthBonus = healthRegen[currentQuasLevel - 1];

        IconManager.spawnPositiveIcon(player, effectIcon, totalTicks);

        new BukkitRunnable() {
            int ticks = 0;
            boolean isDebuffed = false;
            boolean speedReverted = false;

            private void revertSpeedBonus() {
                if (!speedReverted) {
                    hero.addBonusMoveSpeedPercent(-moveSpeedBonus);
                    speedReverted = true;
                }
            }

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= totalTicks) {
                    revertSpeedBonus();
                    isDebuffed = false;
                    cancel();
                    return;
                }

                List<LivingEntity> validVictims = new ArrayList<>();
                for (Entity entity : world.getNearbyEntities(targetLoc, getEffectRadius(getAbilityLevel()), 3.0, getEffectRadius(getAbilityLevel()))) {
                    if (!(entity instanceof LivingEntity victim)
                            || entity instanceof ArmorStand
                            || entity.equals(hero.getPlayer())) {
                        continue;
                    }

                    if (victim instanceof Player targetPlayer) {
                        Hero targetHero = HeroManager.getHero(targetPlayer);
                        if (targetHero != null && targetHero.getTeam().equalsIgnoreCase(hero.getTeam())) {
                            continue;
                        }
                    }

                    validVictims.add(victim);
                }

                if ((!validVictims.isEmpty()) && isDebuffed == false) {
                    for (LivingEntity victim : validVictims) {
                        //slow victims based on quas level
                        isDebuffed = true;
                    }
                }

                if (ticks % 20 == 0) {
                    hero.addMana(manaBonus);
                    hero.addHealth(healthBonus);
                }

                ticks++;
            }
        }.runTaskTimer(DotaCraft.getInstance(), 0L, 1L);
        return true;
    }
}

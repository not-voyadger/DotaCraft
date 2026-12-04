package com.dotaCraft.Manager;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Objective.Objective;
import com.dotaCraft.Objective.Tower;
import com.dotaCraft.Units.LaneCreep;
import com.dotaCraft.Units.NeutralCreep;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

public class DamageManager {

    public static double dealDamage(Hero attacker, Entity target, double rawDamage, Ability.DamageTypes damageType) {
        if (target == null || target.isDead()) return 0;

        Hero targetHero = (target instanceof Player playerTarget) ? HeroManager.getHero(playerTarget) : null;

        NeutralCreep neutralCreep = DotaCraft.getInstance().getNeutralManager().getActiveCreep(target.getUniqueId());
        LaneCreep laneCreep = DotaCraft.getInstance().getCreepLaneManager().getActiveLaneCreep(target);

        double finalDamage = rawDamage;
        boolean isCrit = false;

        if (damageType == Ability.DamageTypes.PHYSICAL && attacker != null) {
            double critChance = attacker.getCritChance();

            if (critChance > 0 && ThreadLocalRandom.current().nextDouble(100.0) < critChance) {
                double critMultiplier = attacker.getCritMultiplier();
                finalDamage *= critMultiplier;
                isCrit = true;
            }
        }

        if (damageType == Ability.DamageTypes.PHYSICAL) {
            double armor = targetHero != null ? targetHero.getArmor() : 0.0;
            double reduction = calculateArmorReduction(armor);
            finalDamage *= (1.0 - reduction);
        } else if (damageType == Ability.DamageTypes.MAGICAL) {
            double magicResist = targetHero != null ? targetHero.getMagicResist() : 0.25;
            finalDamage *= (1.0 - magicResist);
        } else if (damageType == Ability.DamageTypes.PURE) {
            // Pure damage
        }

        // Passives
        if (targetHero != null) {
            Ability innate = targetHero.getInnateAbility();
            if (innate != null && innate.getAbilityLevel() > 0) {
                finalDamage = innate.onTakeDamage(targetHero, attacker, finalDamage, damageType, Ability.DamageSource.ATTACK);
            }

            for (int i = 0; i < 6; i++) {
                Ability ability = targetHero.getAbilityInSlot(i);
                if (ability != null && ability.getAbilityLevel() > 0) {
                    finalDamage = ability.onTakeDamage(targetHero, attacker, finalDamage, damageType, Ability.DamageSource.ATTACK);
                }
            }
        }

        Objective targetObjective = null;
        for (Objective obj : DotaCraft.getInstance().getObjectiveManager().getActiveObjectives()) {
            if (!obj.isAlive()) continue;

            if (obj.getEntity() != null && obj.getEntity().getUniqueId().equals(target.getUniqueId())) {
                targetObjective = obj;
                break;
            }

            if (obj instanceof Tower tower && tower.getNameHologram() != null) {
                if (tower.getNameHologram().getUniqueId().equals(target.getUniqueId())) {
                    targetObjective = obj;
                    break;
                }
            }

            if (obj.getLocation() != null && target.getLocation() != null
                    && obj.getLocation().getWorld().equals(target.getWorld())) {

                double dx = obj.getLocation().getX() - target.getLocation().getX();
                double dz = obj.getLocation().getZ() - target.getLocation().getZ();
                double dy = obj.getLocation().getY() - target.getLocation().getY();

                if ((dx * dx + dz * dz) <= 2.25 && Math.abs(dy) <= 5.0) {
                    targetObjective = obj;
                    break;
                }
            }
        }

        if (finalDamage <= 0) return 0;

        //Bukkit.getLogger().info("Target entity type: " + target.getType());

        if (targetHero != null) {
            targetHero.setCurrentHealth((int) Math.max(0, targetHero.getCurrentHealth() - finalDamage));
            targetHero.setLastAttacker(attacker);

            if (attacker != null && attacker.getPlayer() != null && attacker.getTeam() != null
                    && targetHero.getTeam() != null && !attacker.getTeam().equalsIgnoreCase(targetHero.getTeam())) {

                for (LaneCreep creep : DotaCraft.getInstance().getCreepLaneManager().getAllActiveCreeps()) {
                    if (creep.getTeam() != null && creep.getTeam().equalsIgnoreCase(targetHero.getTeam())) {
                        creep.onEnemyHeroAttackAlly(attacker.getPlayer());
                    }
                }
            }

            if (targetHero.getCurrentHealth() <= 0) {
                onHeroDeath(attacker, targetHero);
            }
        }
        else if (targetObjective != null) {
            targetObjective.takeDamage(attacker, finalDamage);
            target.playEffect(org.bukkit.EntityEffect.HIT);
        }
        else if (neutralCreep != null) {
            neutralCreep.takeDamage(finalDamage, attacker);

            if (neutralCreep.isDead()) {
                DotaCraft.getInstance().getNeutralManager().removeActiveCreep(target.getUniqueId());
            }
        }
        else if (laneCreep != null) {
            laneCreep.takeDamage(finalDamage, attacker);
        }
        else if (target instanceof LivingEntity living) {
            living.setNoDamageTicks(0);
            living.damage(finalDamage, attacker != null ? attacker.getPlayer() : null);
        }

        if (isCrit) {
            HologramManager.spawnCritIndicator(target, finalDamage);
        } else {
            HologramManager.spawnDamageIndicator(target, finalDamage, damageType);
        }

        return finalDamage;
    }

    public static double dealDamageFromAbility(Hero attacker, LivingEntity target, double rawDamage, Ability.DamageTypes damageType) {
        if (target == null || target.isDead()) return 0;

        double finalDamage = rawDamage;

        // if (attacker != null) {
        //     finalDamage *= (1.0 + attacker.getSpellAmp());
        // }

        return processAndApplyDamage(attacker, target, finalDamage, damageType, false);
    }

    public static double dealDamageFromAbility(Hero attacker, LivingEntity target, double rawDamage, Ability ability) {
        return dealDamageFromAbility(attacker, target, rawDamage, ability.getDamageType());
    }

    private static double processAndApplyDamage(Hero attacker, LivingEntity target, double rawDamage, Ability.DamageTypes damageType, boolean isCrit) {
        Hero targetHero = (target instanceof Player playerTarget) ? HeroManager.getHero(playerTarget) : null;
        NeutralCreep neutralCreep = DotaCraft.getInstance().getNeutralManager().getActiveCreep(target.getUniqueId());
        LaneCreep laneCreep = DotaCraft.getInstance().getCreepLaneManager().getActiveLaneCreep(target);

        double finalDamage = rawDamage;

        if (damageType == Ability.DamageTypes.PHYSICAL) {
            double armor = targetHero != null ? targetHero.getArmor() : 0.0;
            double reduction = calculateArmorReduction(armor);
            finalDamage *= (1.0 - reduction);

        } else if (damageType == Ability.DamageTypes.MAGICAL) {
            double magicResist = targetHero != null ? targetHero.getMagicResist() : 0.25;
            finalDamage *= (1.0 - magicResist);

        } else if (damageType == Ability.DamageTypes.PURE) {
            // Pure is not reduced.
        }

        if (targetHero != null) {
            Ability innate = targetHero.getInnateAbility();
            if (innate != null && innate.getAbilityLevel() > 0) {
                finalDamage = innate.onTakeDamage(targetHero, attacker, finalDamage, damageType, Ability.DamageSource.ABILITY);
            }

            for (int i = 0; i < 6; i++) {
                Ability ability = targetHero.getAbilityInSlot(i);
                if (ability != null && ability.getAbilityLevel() > 0) {
                    finalDamage = ability.onTakeDamage(targetHero, attacker, finalDamage, damageType, Ability.DamageSource.ABILITY);
                }
            }
        }

        if (finalDamage <= 0) return 0;

        if (targetHero != null) {
            targetHero.setCurrentHealth((int) Math.max(0, targetHero.getCurrentHealth() - finalDamage));
            targetHero.setLastAttacker(attacker);

            if (targetHero.getCurrentHealth() <= 0) {
                onHeroDeath(attacker, targetHero);
            }
        } else if (neutralCreep != null) {
            neutralCreep.takeDamage(finalDamage, attacker);

            if (neutralCreep.isDead()) {
                DotaCraft.getInstance().getNeutralManager().removeActiveCreep(target.getUniqueId());
            }
        }
        else if (laneCreep != null) {
            laneCreep.takeDamage(finalDamage, attacker);
        } else {
            target.setNoDamageTicks(0);
            double newHealth = Math.max(0, target.getHealth() - finalDamage);
            target.setHealth(newHealth);
        }

        if (isCrit) {
            HologramManager.spawnCritIndicator(target, finalDamage);
        } else {
            HologramManager.spawnDamageIndicator(target, finalDamage, damageType);
        }

        return finalDamage;
    }

    private static double calculateArmorReduction(double armor) {
        if (armor >= 0) {
            return (0.06 * armor) / (1 + 0.06 * armor);
        } else {
            return -((0.06 * Math.abs(armor)) / (1 + 0.06 * Math.abs(armor)));
        }
    }

    private static void onHeroDeath(Hero killer, Hero victim) {
        if (killer != null) {
            killer.getPlayer().sendMessage("§a[Kills] You've killed " + victim.getHeroName() + "!");
        }
        victim.getPlayer().sendMessage("§c[Death] You died!");
    }
}
package com.dotaCraft.Hero.impl.axe;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Manager.DamageManager;
import com.dotaCraft.Manager.IconManager;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.util.BoundingBox;

public class CounterHelix extends Ability {

    public static final String ICON = ""; //TODO
    public static final String EFFECT_ICON = "\uE512";
    private int[] attacksNeeded = {7, 6, 5, 4};

    int currentHits = 0;
    int hitsNeeded = attacksNeeded[getAbilityLevel() - 1];

    double radius = getEffectRadius(getAbilityLevel());

    public CounterHelix() {
        super(
                DamageTypes.PURE,
                AbilityTypes.PASSIVE,
                TargetTypes.ENEMY,
                DispelTypes.NONE,
                new double[] { 100, 120, 140, 160},
                new double[] { 0, 0, 0, 0},
                new double[] { 0, 0, 0, 0},
                new double[] { 0.3, 0.3, 0.3, 0.3},
                new double[] { 0, 0, 0, 0},
                0,
                new double[] { 275, 275, 275, 275},
                new double[] { 0, 0, 0, 0},
                1,
                4,
                0,
                false,
                true,
                false,
                ICON
        );
    }

    @Override
    public void onLearn(Hero hero) {
        updateEffectIcon(hero);
    }

    @Override
    public boolean cast(Hero hero) {
        return false;
    }

    @Override
    public double onTakeDamage(Hero hero, Hero attacker, double incomingDamage, DamageTypes damageType, DamageSource source) {
        Player player = hero.getPlayer();
        World world = player.getWorld();

        Location axeLoc = player.getLocation();

        if (source == DamageSource.ATTACK) {
            currentHits++;

            if (isOnCooldown()) {
                return incomingDamage;
            }

            if (currentHits == hitsNeeded) {
                currentHits = 0;
                startCooldown();

                BoundingBox searchBox = BoundingBox.of(axeLoc, radius, 2.5, radius);

                for (Entity entity : world.getNearbyEntities(searchBox)) {
                    if (entity instanceof LivingEntity && !(entity instanceof ArmorStand) && !entity.equals(player) && this.isValidTarget(hero, entity)) {
                        //TODO: animation here + sound
                        world.spawnEntity(axeLoc, EntityType.WIND_CHARGE);
                        DamageManager.dealDamage(hero, entity, getDamage(getAbilityLevel()), DamageTypes.PURE);
                    }
                }
            }
        }

        updateEffectIcon(hero);

        return incomingDamage;
    }

    private void updateEffectIcon(Hero hero) {
        Player player = hero.getPlayer();
        if (player == null || !player.isOnline()) return;

        int attacksLeft = hitsNeeded - currentHits;

        IconManager.spawnPositiveIconWithStack(player, EFFECT_ICON, attacksLeft);
    }
}

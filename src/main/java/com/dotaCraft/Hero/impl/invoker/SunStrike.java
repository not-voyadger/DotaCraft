package com.dotaCraft.Hero.impl.invoker;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Manager.DamageManager;
import com.dotaCraft.Manager.HeroManager;
import org.bukkit.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;

public class SunStrike extends Ability {

    public static final String ICON = ""; //TODO

    public SunStrike() {
        super(
                DamageTypes.PURE,
                AbilityTypes.POINT_TARGET,
                TargetTypes.NONE,
                DispelTypes.NONE,
                new double[] {175, 215, 255, 295, 335, 375, 415, 455, 495},
                new double[] {175, 175, 175, 175, 175, 175, 175, 175, 175},
                new double[] {0, 0, 0, 0, 0, 0, 0},
                new double[] {23, 23, 23, 23, 23, 23, 23},
                new double[] {-1, -1,-1, -1, -1, -1, -1}, // whole map
                1.7,
                new double[] {175, 175, 175, 175, 175, 175, 175, 175, 175},
                new double[] {0, 0, 0, 0, 0, 0, 0},
                1,
                7,
                0,
                false,
                true,
                false,
                ICON
        );
    }

    @Override
    public boolean cast(Hero hero) {
        Player player = hero.getPlayer();
        player.sendMessage("[DEBUG]: Casted sunstrike");
        if (player == null || !player.isOnline()) return false;

        if (this.isOnCooldown()) {
            player.getWorld().playSound(player.getLocation(), "dotacraft:ui.ui_deny_cooldown", 0.5f, 1.0f);
            return false;
        }

        DotaCraft.getInstance().getMapTargetManager().startMapTargeting(
                hero,
                targetLoc -> executeSunStrike(hero, targetLoc),
                null
        );

        return false;
    }

    private void executeSunStrike(Hero hero, Location targetLoc) {
        Player caster = hero.getPlayer();
        if (caster == null || !caster.isOnline()) return;

        int exortLevel = getExortLevel(hero);
        double manaCost = getManaCost(exortLevel);

        if (this.isOnCooldown() || hero.getCurrentMana() < manaCost) {
            return;
        }

        hero.useMana(manaCost);
        this.startCooldown();

        double totalDamage = getDamage(exortLevel);
        double radiusBlocks = getEffectRadius(exortLevel); // 175 units -> ~2.625 blocks
        int delayTicks = (int) Math.round(getCastPoint() * 20.0); // (1.7 s)

        World world = targetLoc.getWorld();
        if (world == null) return;

        for (Player p : Bukkit.getOnlinePlayers()) {
            Hero h = HeroManager.getHero(p);
            if (h != null && h.getTeam().equalsIgnoreCase(hero.getTeam())) {
                p.getWorld().playSound(targetLoc, "dotacraft:invoker.sun_strike", 0.8f, 1.0f);
            }
        }

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks >= delayTicks) {
                    detonateSunStrike(hero, targetLoc, totalDamage, radiusBlocks);
                    cancel();
                    return;
                }

                drawWarningCircleForAllies(hero.getTeam(), targetLoc, radiusBlocks);
                ticks += 2;
            }
        }.runTaskTimer(DotaCraft.getInstance(), 0L, 2L);
    }

    private void detonateSunStrike(Hero hero, Location center, double totalDamage, double radius) {
        World world = center.getWorld();
        if (world == null) return;

        for (double y = 0; y <= 15.0; y += 0.5) {
            Location beamLoc = center.clone().add(0, y, 0);
            world.spawnParticle(Particle.FLAME, beamLoc, 50, radius * 0.4, 0.2, radius * 0.4, 0.02);
            world.spawnParticle(Particle.LAVA, beamLoc, 20, radius * 0.3, 0.2, radius * 0.3, 0.0);
        }

        List<LivingEntity> validVictims = new ArrayList<>();
        for (Entity entity : world.getNearbyEntities(center, radius, 3.0, radius)) {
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

        if (!validVictims.isEmpty()) {
            double splitDamage = totalDamage / validVictims.size();
            for (LivingEntity victim : validVictims) {
                DamageManager.dealDamageFromAbility(hero, victim, splitDamage, getDamageType());
            }
        }
    }

    private void drawWarningCircleForAllies(String casterTeam, Location center, double radius) {
        int points = 24;
        Particle.DustOptions sunDust = new Particle.DustOptions(Color.fromRGB(255, 170, 0), 1.2f);

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Hero viewerHero = HeroManager.getHero(viewer);
            if (viewerHero == null || !viewerHero.getTeam().equalsIgnoreCase(casterTeam)) {
                continue;
            }

            for (int i = 0; i < points; i++) {
                double angle = 2 * Math.PI * i / points;
                double x = Math.cos(angle) * radius;
                double z = Math.sin(angle) * radius;
                Location pLoc = center.clone().add(x, 0.15, z);
                viewer.spawnParticle(Particle.DUST, pLoc, 1, 0, 0, 0, 0, sunDust);
            }
        }
    }

    private int getExortLevel(Hero hero) {
        for (int i = 0; i < 6; i++) {
            if (hero.getAbilityInSlot(i) instanceof Exort exort) {
                return Math.max(1, exort.getAbilityLevel());
            }
        }
        return 1;
    }
}

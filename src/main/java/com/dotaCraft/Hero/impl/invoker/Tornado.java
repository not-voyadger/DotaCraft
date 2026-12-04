package com.dotaCraft.Hero.impl.invoker;

import com.dotaCraft.Ability.Ability;
import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

public class Tornado extends Ability {

    public static final String ICON = ""; //TODO

    public Tornado() {
        super(
                DamageTypes.MAGICAL,
                AbilityTypes.POINT_TARGET,
                TargetTypes.ENEMY,
                DispelTypes.NONE,
                new double[] { 45, 90, 135, 180, 225, 270, 315, 360},
                new double[] { 150, 150, 150, 150, 150, 150, 150, 150},
                new double[] { 0, 0, 0, 0, 0, 0, 0, 0},
                new double[] { 30, 30, 30, 30, 30, 30, 30, 30},
                new double[] { 1500, 1800, 2100, 2400, 2700, 3000, 3300, 3600},
                0.05,
                new double[] {200, 200, 200, 200, 200, 200, 200, 200} ,
                new double[] { 0.85, 1.1, 1.35, 1.6, 1.85, 2.1, 2.35, 2.6},
                1,
                8,
                2,
                false,
                true,
                false,
                ICON
        );
    }

    @Override
    public boolean cast(Hero hero) {
        Player player = hero.getPlayer();
        if (player == null || !player.isOnline()) return false;

        double radius = getEffectRadius(getAbilityLevel());
        double maxDistance = getCastRange(getAbilityLevel());
        Location startLoc = player.getLocation();
        World world = player.getWorld();

        Vector stepVector = startLoc.getDirection().setY(0).normalize().multiply(1.2);
        Vector tossVector = new Vector(0, 0.65, 0).add(stepVector.clone().normalize().multiply(0.15));

        final Set<Entity> hitEntities = new HashSet<>();

        new BukkitRunnable() {
            private double currentDistance = 0;
            private final Location currentLoc = startLoc.clone();

            @Override
            public void run() {
                if (!player.isOnline() || currentDistance >= maxDistance) {
                    cancel();
                    return;
                }

                currentLoc.add(stepVector);
                currentDistance += 1.2;

                Block targetBlock = getSurfaceBlock(currentLoc);
                if (targetBlock == null) return;

                Location tornadoLoc = targetBlock.getLocation();

                spawnTornado(targetBlock);

                //tornado effect
                world.spawnEntity(tornadoLoc, EntityType.WIND_CHARGE);

                BoundingBox searchBox = BoundingBox.of(tornadoLoc, radius, 2.5, radius);
            }
        }.runTaskTimer(DotaCraft.getInstance(), 0L, 1L);

        return true;
    }

    private Block getSurfaceBlock(Location loc) {
        Block b = loc.getBlock();
        for (int i = 0; i < 4; i++) {
            if (b.getType() != Material.AIR && b.getRelative(BlockFace.UP).getType() == Material.AIR) {
                return b.getRelative(BlockFace.UP);
            }
            b = b.getRelative(BlockFace.DOWN);
        }
        return loc.getBlock();
    }

    private void spawnTornado(Block block) {}
}

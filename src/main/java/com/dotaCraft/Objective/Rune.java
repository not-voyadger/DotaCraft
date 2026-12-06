package com.dotaCraft.Objective;

import com.dotaCraft.DotaCraft;
import com.dotaCraft.Item.Item;
import com.dotaCraft.Item.impl.Bottle;
import com.dotaCraft.Manager.IconManager;
import com.dotaCraft.Manager.MessageManager;
import org.bukkit.Location;
import com.dotaCraft.Hero.Hero;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public class Rune extends Objective {

    public enum RuneType {DOUBLE_DAMAGE, HASTE, SHIELD, REGENERATION, INVISIBILITY, ILLUSION, ARCANE, BOUNTY, WATER};

    final Location location;
    private final RuneType type;

    private static int runeDurationInTicks = 1800;

    public Rune(Location location, RuneType type) {
        super(
                "rune",
                null,
                0,
                0,
                0,
                0,
                0,
                location,
                0
        );
        this.location = location;
        this.type = type;
    }

    @Override
    public void spawn(Location loc) {
        // TODO: spawn logic
    }

    public static Rune spawn(Location loc, RuneType type) {
        Rune rune = new Rune(loc, type);
        return rune;
    }

    public RuneType getType() {
        return type;
    }

    public Location getLocation() {
        return location;
    }

    @Override
    protected void updateNameTag() {

    }

    private void claimRune(Hero hero, Rune rune) {
        Player player = hero.getPlayer();

        if (hero == null || rune == null) return;

        for (int slot = 0; slot < 6; slot++) {
            Item item = hero.getItemInSlot(slot);

            if (item instanceof Bottle bottle && bottle.storedRune == null) {

                RuneType runeToStore = rune.getType();
                bottle.storeRune(runeToStore);

                MessageManager.broadcastPlayerStoringRuneToBottle(player, hero.getTeam(), runeToStore);

                // TODO: update bottle icon depending on rune

                if (hero.getPlayer() != null) {
                    player.getWorld().playSound(player.getLocation(), "dotacraft:items.bottle_store", 0.5f, 1.0f);
                }
                return;
            }
        }

        Rune.activateRune(hero, rune.getType());
    }

    public static void activateRune(Hero hero, RuneType type) {
        Player player = hero.getPlayer();

        if (hero == null || type == null) return;

        switch (type) {
            case ARCANE:
                String ARCANE_EFFECT = "";
                IconManager.spawnPositiveIcon(player, ARCANE_EFFECT, 1000);
                //sound
                //logic
            case HASTE:
                String HASTE_EFFECT = "";
                IconManager.spawnPositiveIcon(player, HASTE_EFFECT, runeDurationInTicks); // not sure about duration here
                //sound
                //logic
            case BOUNTY:
                hero.addGold(40);
                //FIXME: if 1st rune - 40, next runes 36 + (9 * amount of 5 minute intervals)
            case SHIELD:
                String SHIELD_EFFECT = "";
                IconManager.spawnPositiveIcon(player, SHIELD_EFFECT, 6750);
                //sound
                //logic
            case ILLUSION:
                //sound
                //logic
            case INVISIBILITY:
                String INVISIBILITY_EFFECT = "";
                IconManager.spawnPositiveIcon(player, INVISIBILITY_EFFECT, 900);
                //sound
                //logic
            case REGENERATION:
                String REGENERATION_EFFECT = "";
                IconManager.spawnPositiveIcon(player, REGENERATION_EFFECT, 600);
                //sound

                new BukkitRunnable() {

                    double healthPerSecond = hero.getMaxHealth() * 0.06; // 6%
                    double manaPerSecond = hero.getMaxMana() * 0.06; // 6%

                    int secondsLived = 0;

                    @Override
                    public void run() {

                        boolean isFull = hero.getCurrentHealth() >= hero.getMaxHealth()
                                && hero.getCurrentMana() >= hero.getMaxMana();

                        if (!player.isOnline() || hero.isHeroDead() || secondsLived >= 30 || isFull) {
                            IconManager.removePositiveIcon(player, REGENERATION_EFFECT);
                            cancel();
                            return;
                        }

                        hero.addHealth(healthPerSecond);
                        hero.addMana(manaPerSecond);

                        secondsLived++;
                    }

                }.runTaskTimer(DotaCraft.getInstance(), 0L, 20L);

            case DOUBLE_DAMAGE:
                String DOUBLE_DAMAGE_EFFECT = "";
                IconManager.spawnPositiveIcon(player, DOUBLE_DAMAGE_EFFECT, 900);
                //sound
                //logic
            case WATER:
                hero.addMana(80);
                hero.addHealth(40);
        }
    }
}

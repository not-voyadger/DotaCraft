package com.dotaCraft.Hero.impl.axe;

import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Utils.ModelEngineHook;
import com.ticxo.modelengine.api.model.ActiveModel;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class Axe extends Hero {

    private static final String MODEL_ID = "axe_model";
    private ActiveModel activeModel;
    private boolean hasModel = false;

    public Axe(Player player) {
        super(
                player,
                "axe",
                Attribute.STRENGTH,
                25,
                18,
                18,
                4.5,
                0.9,
                2.7,
                1.5,
                1.6,
                1.7,
                AttackType.MELEE,
                150,
                0.0,
                31,
                35,
                315
        );

        addAbility(1, new BattleHunger());
        addAbility(3, new CullingBlade());
        addAbility(2, new CounterHelix());

        applyAxeModel();
    }

    public void applyAxeModel() {
        Player player = getPlayer();
        if (player == null || !Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            return;
        }

        player.setSilent(true);
        player.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 1, false, false
        ));

        this.activeModel = ModelEngineHook.applyModel(player, MODEL_ID, 1.0f);
        this.hasModel = (this.activeModel != null);
    }

    public void removeAxeModel() {
        Player player = getPlayer();
        if (player != null && Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            ModelEngineHook.removeModel(player, MODEL_ID);
            this.activeModel = null;
            this.hasModel = false;
        }

        if (player != null && player.isOnline()) {
            player.setSilent(false);
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
    }

    public ActiveModel getActiveModel() {
        return activeModel;
    }

    public boolean hasModel() {
        return hasModel;
    }
}

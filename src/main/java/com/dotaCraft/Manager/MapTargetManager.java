package com.dotaCraft.Manager;

import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Objective.Objective;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.*;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class MapTargetManager implements Listener {

    private static final double MAP_SIZE = 300.0;
    private static final double MIN_X = -294.0;
    private static final double MAX_X = MIN_X + MAP_SIZE; // 6.0
    private static final double MAX_Z = 78.0;
    private static final double MIN_Z = MAX_Z - MAP_SIZE;
    private static final double DEFAULT_Y = -60.0;

    private static class TargetingSession {
        final Hero hero;
        final ItemStack previousMainHand;
        final int heldSlot;
        float lastYaw;
        float lastPitch;
        double exactMapX;
        double exactMapZ;
        int cursorMapX;
        int cursorMapZ;
        final Consumer<Location> onConfirm;
        final Runnable onCancel;

        TargetingSession(Hero hero, ItemStack previousMainHand, int heldSlot, Location startLoc,
                         Consumer<Location> onConfirm, Runnable onCancel) {
            this.hero = hero;
            this.previousMainHand = previousMainHand;
            this.heldSlot = heldSlot;
            this.lastYaw = startLoc.getYaw();
            this.lastPitch = startLoc.getPitch();
            this.cursorMapX = worldToMapCoord(startLoc.getX(), MIN_X, MAX_X);
            this.cursorMapZ = worldToMapCoord(startLoc.getZ(), MIN_Z, MAX_Z);
            this.exactMapX = this.cursorMapX;
            this.exactMapZ = this.cursorMapZ;
            this.onConfirm = onConfirm;
            this.onCancel = onCancel;
        }
    }

    private final Map<UUID, TargetingSession> activeSessions = new ConcurrentHashMap<>();

    public void startMapTargeting(Hero hero, Consumer<Location> onConfirm, Runnable onCancel) {
        Player player = hero.getPlayer();
        if (player == null || !player.isOnline()) return;

        cancelSession(player, false);

        Location startLoc = player.getLocation().clone();
        startLoc.setPitch(50.0f);
        player.teleport(startLoc);

        int heldSlot = player.getInventory().getHeldItemSlot();
        ItemStack mainHandBackup = player.getInventory().getItem(heldSlot);
        if (mainHandBackup != null) {
            mainHandBackup = mainHandBackup.clone();
        }

        TargetingSession session = new TargetingSession(
                hero,
                mainHandBackup,
                heldSlot,
                player.getLocation(),
                onConfirm,
                onCancel
        );

        activeSessions.put(player.getUniqueId(), session);

        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) mapItem.getItemMeta();
        MapView view = Bukkit.createMap(player.getWorld());
        view.getRenderers().clear();
        view.addRenderer(new DotaMinimapRenderer(session));

        meta.setMapView(view);
        meta.displayName(net.kyori.adventure.text.Component.text("§eChoose target"));
        mapItem.setItemMeta(meta);

        player.getInventory().setItem(heldSlot, mapItem);
    }

    public boolean isTargeting(Player player) {
        return activeSessions.containsKey(player.getUniqueId());
    }

    public void cancelSession(Player player, boolean invokeCallback) {
        TargetingSession session = activeSessions.remove(player.getUniqueId());
        if (session == null) {
            cleanupStrayMap(player);
            return;
        }

        if (player.isOnline()) {
            player.getInventory().setItem(session.heldSlot, session.previousMainHand);
            cleanupStrayMap(player);
        }

        if (invokeCallback && session.onCancel != null) {
            session.onCancel.run();
        }
    }

    private void cleanupStrayMap(Player player) {
        if (!player.isOnline()) return;
        if (player.getInventory().getItemInOffHand().getType() == Material.FILLED_MAP) {
            player.getInventory().setItemInOffHand(null);
        }
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item != null && item.getType() == Material.FILLED_MAP) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        TargetingSession session = activeSessions.get(player.getUniqueId());
        if (session == null) return;

        if (event.hasChangedOrientation()) {
            float newYaw = event.getTo().getYaw();
            float newPitch = event.getTo().getPitch();

            float deltaYaw = normalizeAngle(newYaw - session.lastYaw);
            float deltaPitch = newPitch - session.lastPitch;

            double sensitivity = 0.5;
            session.exactMapX = Math.max(-128.0, Math.min(127.0, session.exactMapX + deltaYaw * sensitivity));
            session.exactMapZ = Math.max(-128.0, Math.min(127.0, session.exactMapZ + deltaPitch * sensitivity));

            session.cursorMapX = (int) Math.round(session.exactMapX);
            session.cursorMapZ = (int) Math.round(session.exactMapZ);

            Location lockedLook = event.getTo().clone();
            lockedLook.setYaw(session.lastYaw);
            lockedLook.setPitch(50.0f);
            session.lastPitch = 50.0f;
            event.setTo(lockedLook);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSlotChange(PlayerItemHeldEvent event) {
        if (isTargeting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (isTargeting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDropItem(PlayerDropItemEvent event) {
        if (isTargeting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && isTargeting(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        TargetingSession session = activeSessions.get(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);

        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            cancelSession(player, true);
            player.sendMessage("§cTarget removed.");
            return;
        }

        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            World world = player.getWorld();
            double worldX = mapToWorldCoord(session.cursorMapX, MIN_X, MAX_X);
            double worldZ = mapToWorldCoord(session.cursorMapZ, MIN_Z, MAX_Z);

            int blockX = (int) Math.round(worldX);
            int blockZ = (int) Math.round(worldZ);
            double targetY = resolveGroundY(world, blockX, blockZ);

            Location targetLocation = new Location(world, worldX, targetY, worldZ);

            activeSessions.remove(player.getUniqueId());
            player.getInventory().setItem(session.heldSlot, session.previousMainHand);

            session.onConfirm.accept(targetLocation);
        }
    }

    private double resolveGroundY(World world, int x, int z) {
        Block highest = world.getHighestBlockAt(x, z);
        if (!highest.getType().isAir() && highest.getY() <= 0) {
            return highest.getY() + 1.0;
        }
        for (int y = -20; y >= -64; y--) {
            Block b = world.getBlockAt(x, y, z);
            if (b.getType().isSolid() && world.getBlockAt(x, y + 1, z).getType().isAir()) {
                return y + 1.0;
            }
        }
        return DEFAULT_Y;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancelSession(event.getPlayer(), false);
    }

    private static class DotaMinimapRenderer extends MapRenderer {
        private final TargetingSession session;
        private boolean backgroundDrawn = false;

        DotaMinimapRenderer(TargetingSession session) {
            super(true);
            this.session = session;
        }

        @Override
        public void render(MapView map, MapCanvas canvas, Player player) {
            if (!backgroundDrawn) {
                for (int x = 0; x < 128; x++) {
                    for (int y = 0; y < 128; y++) {
                        canvas.setPixelColor(x, y, new java.awt.Color(28, 36, 32));
                    }
                }
                backgroundDrawn = true;
            }

            MapCursorCollection cursors = new MapCursorCollection();

            cursors.addCursor(new MapCursor(
                    (byte) session.cursorMapX,
                    (byte) session.cursorMapZ,
                    (byte) 0,
                    MapCursor.Type.TARGET_X,
                    true
            ));

            for (Objective obj : DotaCraft.getInstance().getObjectiveManager().getActiveObjectives()) {
                if (!obj.isAlive()) continue;
                int mx = worldToMapCoord(obj.getLocation().getX(), MIN_X, MAX_X);
                int mz = worldToMapCoord(obj.getLocation().getZ(), MIN_Z, MAX_Z);
                MapCursor.Type icon = obj.getTeam().equalsIgnoreCase("radiant")
                        ? MapCursor.Type.BANNER_GREEN
                        : MapCursor.Type.BANNER_RED;
                cursors.addCursor(new MapCursor((byte) mx, (byte) mz, (byte) 8, icon, true));
            }

            canvas.setCursors(cursors);
        }
    }

    private static int worldToMapCoord(double worldCoord, double min, double max) {
        double ratio = (worldCoord - min) / (max - min);
        return clamp((int) Math.round(ratio * 255.0 - 128.0), -128, 127);
    }

    private static double mapToWorldCoord(int mapCoord, double min, double max) {
        double ratio = (mapCoord + 128.0) / 255.0;
        return min + ratio * (max - min);
    }

    private static float normalizeAngle(float angle) {
        angle %= 360.0f;
        if (angle >= 180.0f) angle -= 360.0f;
        if (angle < -180.0f) angle += 360.0f;
        return angle;
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
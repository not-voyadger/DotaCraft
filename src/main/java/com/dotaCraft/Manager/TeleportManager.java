package com.dotaCraft.Manager;

import com.dotaCraft.DotaCraft;
import com.dotaCraft.Hero.Hero;
import com.dotaCraft.Objective.Objective;
import com.dotaCraft.Objective.Tower;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TeleportManager implements Listener {

    public static final int TP_INVENTORY_SLOT = 9;

    private static final double MAP_SIZE = 300.0;
    private static final double MIN_X = -294.0;
    private static final double MAX_X = MIN_X + MAP_SIZE;
    private static final double MAX_Z = 78.0;
    private static final double MIN_Z = MAX_Z - MAP_SIZE;

    private static final double SNAP_RADIUS_MAP_PX = 14.0;
    private static final int TELEPORT_CHANNEL_TICKS = 60; // 3 секунды
    private static final double TELEPORT_MANA_COST = 75.0;
    private static final long TELEPORT_COOLDOWN_MS = 80_000L; // 80 сек

    private final List<Tower> trackedTowers = new ArrayList<>();
    private final Set<String> destroyedTowerNames = ConcurrentHashMap.newKeySet();
    private final Map<String, Location> teamFountains = new HashMap<>();

    private final Map<UUID, TeleportSelectSession> selectSessions = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> channelingTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public static class TeleportPoint {
        public final String name;
        public final Location worldLocation;
        public final int mapX;
        public final int mapZ;

        public TeleportPoint(String name, Location worldLocation) {
            this.name = name;
            this.worldLocation = worldLocation;
            this.mapX = worldToMapCoord(worldLocation.getX(), MIN_X, MAX_X);
            this.mapZ = worldToMapCoord(worldLocation.getZ(), MIN_Z, MAX_Z);
        }
    }

    private static class TeleportSelectSession {
        final Hero hero;
        final ItemStack previousMainHand;
        final int heldSlot;
        float lastYaw;
        float lastPitch;
        double exactMapX;
        double exactMapZ;
        int cursorMapX;
        int cursorMapZ;

        TeleportSelectSession(Hero hero, ItemStack previousMainHand, int heldSlot, Location startLoc) {
            this.hero = hero;
            this.previousMainHand = previousMainHand;
            this.heldSlot = heldSlot;
            this.lastYaw = startLoc.getYaw();
            this.lastPitch = startLoc.getPitch();
            this.cursorMapX = worldToMapCoord(startLoc.getX(), MIN_X, MAX_X);
            this.cursorMapZ = worldToMapCoord(startLoc.getZ(), MIN_Z, MAX_Z);
            this.exactMapX = this.cursorMapX;
            this.exactMapZ = this.cursorMapZ;
        }
    }

    public void registerFountain(String team, Location location) {
        teamFountains.put(team.toLowerCase(), location);
    }

    /**
     * Synchronizes towers state from ObjectiveManager
     */
    public void refreshTowerStates() {
        trackedTowers.clear();
        for (Objective obj : DotaCraft.getInstance().getObjectiveManager().getActiveObjectives()) {
            if (obj instanceof Tower tower) {
                if (tower.isAlive()) {
                    trackedTowers.add(tower);
                    destroyedTowerNames.remove(tower.getName());
                } else {
                    destroyedTowerNames.add(tower.getName());
                }
            }
        }
    }

    public boolean isTowerDestroyed(String towerName) {
        return destroyedTowerNames.contains(towerName);
    }

    /**
     * Dynamic check of tower's coordinates
     */
    public List<TeleportPoint> getAvailableTeleportPoints(Hero hero, World world) {
        refreshTowerStates();

        List<TeleportPoint> points = new ArrayList<>();
        String team = hero.getTeam().toLowerCase();

        Location fountain = teamFountains.get(team);
        if (fountain != null && fountain.getWorld() != null && fountain.getWorld().equals(world)) {
            points.add(new TeleportPoint("Base Fountain", fountain));
        } else if (team.contains("radiant")) {
            points.add(new TeleportPoint("Radiant Fountain", new Location(world, -280.0, -39.0, 62.0)));
        } else if (team.contains("dire")) {
            points.add(new TeleportPoint("Dire Fountain", new Location(world, -27.0, -39.0, -187.0)));
        }

        for (Tower tower : trackedTowers) {
            if (!tower.isAlive() || isTowerDestroyed(tower.getName())) continue;
            if (!tower.getTeam().equalsIgnoreCase(team)) continue;
            if (tower.getLocation() == null || !tower.getLocation().getWorld().equals(world)) continue;

            points.add(new TeleportPoint(tower.getName(), tower.getLocation()));
        }

        return points;
    }

    /**
     * Creates scroll item
     */
    public static ItemStack createTpScrollItem() {
        ItemStack tpItem = new ItemStack(Material.PAPER);
        ItemMeta meta = tpItem.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("§bTown Portal Scroll"));
            meta.setCustomModelData(2001);
            tpItem.setItemMeta(meta);
        }
        return tpItem;
    }

    public boolean isTpScrollItem(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasCustomModelData() && meta.getCustomModelData() == 2001;
    }

    public void giveTpScrollToPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        player.getInventory().setItem(TP_INVENTORY_SLOT, createTpScrollItem());
    }

    public void startTeleportTargeting(Hero hero) {
        Player player = hero.getPlayer();
        if (player == null || !player.isOnline()) return;

        if (isSelecting(player) || isChanneling(player)) {
            return;
        }

        long now = System.currentTimeMillis();
        long cdEnd = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now < cdEnd) {
            double rem = (cdEnd - now) / 1000.0;
            player.sendMessage(String.format("§c[TP] Reload: %.1f s.", rem));
            player.getWorld().playSound(player.getLocation(), "dotacraft:ui.ui_deny_cooldown", 0.6f, 1.0f);
            return;
        }

        if (hero.getCurrentMana() < TELEPORT_MANA_COST) {
            player.sendMessage("§b[TP] Not enough mana! Needed: " + (int) TELEPORT_MANA_COST);
            player.getWorld().playSound(player.getLocation(), "dotacraft:ui.ui_deny_mana", 0.8f, 1.0f);
            return;
        }

        if (DotaCraft.getInstance().getMapTargetManager() != null) {
            DotaCraft.getInstance().getMapTargetManager().cancelSession(player, false);
        }

        Location startLoc = player.getLocation().clone();
        startLoc.setPitch(50.0f);
        player.teleport(startLoc);

        int heldSlot = player.getInventory().getHeldItemSlot();
        ItemStack mainHandBackup = player.getInventory().getItem(heldSlot);
        if (mainHandBackup != null) {
            mainHandBackup = mainHandBackup.clone();
        }

        TeleportSelectSession session = new TeleportSelectSession(hero, mainHandBackup, heldSlot, player.getLocation());
        selectSessions.put(player.getUniqueId(), session);

        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) mapItem.getItemMeta();
        MapView view = Bukkit.createMap(player.getWorld());
        view.getRenderers().clear();
        view.addRenderer(new TeleportMapRenderer(this, session));

        meta.setMapView(view);
        meta.displayName(Component.text("§aPick teleport target"));
        mapItem.setItemMeta(meta);

        player.getInventory().setItem(heldSlot, mapItem);
    }

    public boolean isSelecting(Player player) {
        return selectSessions.containsKey(player.getUniqueId());
    }

    public boolean isChanneling(Player player) {
        return channelingTasks.containsKey(player.getUniqueId());
    }

    public void cancelSelection(Player player) {
        TeleportSelectSession session = selectSessions.remove(player.getUniqueId());
        if (session == null) return;

        if (player.isOnline()) {
            player.getInventory().setItem(session.heldSlot, session.previousMainHand);
            cleanupStrayMap(player);
        }
    }

    private void cleanupStrayMap(Player player) {
        if (!player.isOnline()) return;
        for (int i = 0; i < 9; i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item != null && item.getType() == Material.FILLED_MAP) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    private TeleportPoint findNearestValidPoint(TeleportSelectSession session, World world) {
        List<TeleportPoint> validPoints = getAvailableTeleportPoints(session.hero, world);
        TeleportPoint best = null;
        double minDistSq = SNAP_RADIUS_MAP_PX * SNAP_RADIUS_MAP_PX;

        for (TeleportPoint point : validPoints) {
            double dx = point.mapX - session.cursorMapX;
            double dz = point.mapZ - session.cursorMapZ;
            double distSq = dx * dx + dz * dz;
            if (distSq <= minDistSq) {
                minDistSq = distSq;
                best = point;
            }
        }
        return best;
    }

    private void beginTeleportChanneling(Hero hero, TeleportPoint targetPoint) {
        Player player = hero.getPlayer();
        if (player == null || !player.isOnline()) return;

        if (!hero.useMana(TELEPORT_MANA_COST)) {
            player.sendMessage("§b[DEBUG] Not enough mana!");
            return;
        }

        cooldowns.put(player.getUniqueId(), System.currentTimeMillis() + TELEPORT_COOLDOWN_MS);
        hero.setChanneling(true);

        Location startLoc = player.getLocation().clone();
        Location destination = resolveSafeLandingLocation(targetPoint.worldLocation);

        player.sendMessage("§a[DEBUG] Teleporting to §e" + targetPoint.name);
        player.getWorld().playSound(startLoc, Sound.BLOCK_PORTAL_TRIGGER, 0.7f, 1.4f);

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || hero.isHeroDead()) {
                    stopChanneling(player, hero);
                    cancel();
                    return;
                }

                if (player.getLocation().distanceSquared(startLoc) > 0.15) {
                    player.sendMessage("§c[DEBUG] Teleportation denied due to movement!");
                    player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 0.8f);
                    stopChanneling(player, hero);
                    cancel();
                    return;
                }

                boolean targetStillAlive = getAvailableTeleportPoints(hero, player.getWorld()).stream()
                        .anyMatch(p -> p.name.equals(targetPoint.name));
                if (!targetStillAlive) {
                    player.sendMessage("§c[DEBUG] Teleportation denied due to tower destruction!");
                    stopChanneling(player, hero);
                    cancel();
                    return;
                }

                spawnTeleportParticles(startLoc, destination, (double) ticks / TELEPORT_CHANNEL_TICKS);

                if (ticks >= TELEPORT_CHANNEL_TICKS) {
                    destination.setYaw(player.getLocation().getYaw());
                    destination.setPitch(player.getLocation().getPitch());
                    player.teleport(destination);

                    player.getWorld().playSound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                    player.getWorld().spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 50, 0.4, 0.8, 0.4, 0.2);

                    stopChanneling(player, hero);
                    cancel();
                    return;
                }

                ticks += 2;
            }
        }.runTaskTimer(DotaCraft.getInstance(), 0L, 2L);

        channelingTasks.put(player.getUniqueId(), task);
    }

    private void stopChanneling(Player player, Hero hero) {
        channelingTasks.remove(player.getUniqueId());
        hero.setChanneling(false);
    }

    private void spawnTeleportParticles(Location from, Location to, double progress) {
        double angle = progress * Math.PI * 6;
        double radius = 1.1;
        double x = Math.cos(angle) * radius;
        double z = Math.sin(angle) * radius;
        double y = progress * 2.2;

        from.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, from.clone().add(x, y, z), 2, 0, 0, 0, 0);
        to.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, to.clone().add(x, y, z), 2, 0, 0, 0, 0);
    }

    private Location resolveSafeLandingLocation(Location towerLoc) {
        World world = towerLoc.getWorld();
        Location candidate = towerLoc.clone().add(2.5, 0, 2.5);
        int x = candidate.getBlockX();
        int z = candidate.getBlockZ();

        for (int y = candidate.getBlockY() + 3; y >= candidate.getBlockY() - 5; y--) {
            Block b = world.getBlockAt(x, y, z);
            if (b.getType().isSolid() && world.getBlockAt(x, y + 1, z).getType().isAir()) {
                return new Location(world, x + 0.5, y + 1.0, z + 0.5);
            }
        }
        return candidate;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (isSelecting(player)) {
            event.setCancelled(true);
            return;
        }

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        boolean clickedTpSlot = event.getClickedInventory() != null
                && event.getClickedInventory().equals(player.getInventory())
                && event.getSlot() == TP_INVENTORY_SLOT;

        if (clickedTpSlot || isTpScrollItem(current) || isTpScrollItem(cursor)) {
            event.setCancelled(true);

            Hero hero = HeroManager.getHero(player);
            if (hero != null) {
                Bukkit.getScheduler().runTask(DotaCraft.getInstance(), () -> {
                    player.closeInventory();
                    startTeleportTargeting(hero);
                });
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (isSelecting(player) || isTpScrollItem(event.getOldCursor()) || event.getRawSlots().contains(TP_INVENTORY_SLOT)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        TeleportSelectSession session = selectSessions.get(player.getUniqueId());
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
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        TeleportSelectSession session = selectSessions.get(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);
        Action action = event.getAction();

        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            cancelSelection(player);
            return;
        }

        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            TeleportPoint chosenPoint = findNearestValidPoint(session, player.getWorld());

            if (chosenPoint == null) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }

            cancelSelection(player);
            beginTeleportChanneling(session.hero, chosenPoint);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSlotChange(PlayerItemHeldEvent event) {
        if (isSelecting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (isSelecting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (isSelecting(player) || isTpScrollItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        cancelSelection(player);
        BukkitTask task = channelingTasks.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
        }
    }

    private static class TeleportMapRenderer extends MapRenderer {
        private final TeleportManager manager;
        private final TeleportSelectSession session;
        private boolean backgroundDrawn = false;

        TeleportMapRenderer(TeleportManager manager, TeleportSelectSession session) {
            super(true);
            this.manager = manager;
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

            List<TeleportPoint> validPoints = manager.getAvailableTeleportPoints(session.hero, player.getWorld());
            TeleportPoint hoveredPoint = manager.findNearestValidPoint(session, player.getWorld());

            for (TeleportPoint point : validPoints) {
                cursors.addCursor(new MapCursor(
                        (byte) point.mapX,
                        (byte) point.mapZ,
                        (byte) 8,
                        MapCursor.Type.BANNER_GREEN,
                        true
                ));
            }

            MapCursor.Type cursorType = (hoveredPoint != null)
                    ? MapCursor.Type.TARGET_POINT
                    : MapCursor.Type.TARGET_X;

            cursors.addCursor(new MapCursor(
                    (byte) session.cursorMapX,
                    (byte) session.cursorMapZ,
                    (byte) 0,
                    cursorType,
                    true
            ));

            canvas.setCursors(cursors);
        }
    }

    private static int worldToMapCoord(double worldCoord, double min, double max) {
        double ratio = (worldCoord - min) / (max - min);
        return clamp((int) Math.round(ratio * 255.0 - 128.0), -128, 127);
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
package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Directional;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class ChestManager {

    public static class LootEntry {
        public ItemStack item;
        public int chance;

        public LootEntry(ItemStack item, int chance) {
            this.item = item;
            this.chance = chance;
        }
    }

    private final RandomChest plugin;
    private final WorldGuardHook wgHook = new WorldGuardHook();
    private final Map<Integer, BukkitTask> activeTasks = new HashMap<>();
    private final Map<Integer, UUID> hologramIds = new HashMap<>();
    private final Map<Integer, Integer> remainingTimes = new HashMap<>();

    public ChestManager(RandomChest plugin) {
        this.plugin = plugin;
    }

    public void loadAndStartAll() {
        for (String idStr : getAllChestIds()) {
            try {
                int id = Integer.parseInt(idStr);
                Location existingLoc = getLocation(id);
                if (existingLoc != null) wgHook.createChestRegion(id, existingLoc);
                startChestCycle(id);
            } catch (NumberFormatException ignored) {}
        }
    }

    public void shutdownAll() {
        activeTasks.values().forEach(BukkitTask::cancel);
        activeTasks.clear();
        for (int id : new ArrayList<>(hologramIds.keySet())) {
            removeHologram(id);
        }
    }

    public void createChestSpawn(int id, Location loc, BlockFace facing) {
        String path = "chests." + id;
        plugin.getConfig().set(path + ".world", loc.getWorld().getName());
        plugin.getConfig().set(path + ".x", loc.getBlockX());
        plugin.getConfig().set(path + ".y", loc.getBlockY());
        plugin.getConfig().set(path + ".z", loc.getBlockZ());
        plugin.getConfig().set(path + ".facing", facing.name());
        if (!plugin.getConfig().contains(path + ".interval")) {
            plugin.getConfig().set(path + ".interval", 60);
        }
        plugin.saveConfig();
        wgHook.createChestRegion(id, loc);
        startChestCycle(id);
    }

    public BlockFace getFacing(int id) {
        String faceStr = plugin.getConfig().getString("chests." + id + ".facing", "NORTH");
        try {
            BlockFace face = BlockFace.valueOf(faceStr);
            if (face == BlockFace.NORTH || face == BlockFace.SOUTH || face == BlockFace.EAST || face == BlockFace.WEST) {
                return face;
            }
        } catch (IllegalArgumentException ignored) {}
        return BlockFace.NORTH;
    }

    public boolean deleteChest(int id) {
        if (!exists(id)) return false;

        BukkitTask task = activeTasks.remove(id);
        if (task != null) task.cancel();

        Location loc = getLocation(id);
        removeHologram(id);

        if (loc != null) {
            wgHook.removeChestRegion(id, loc.getWorld());
            Location holoCenter = loc.clone().add(0.5, 1.25, 0.5);
            for (Entity nearby : holoCenter.getWorld().getNearbyEntities(holoCenter, 1.5, 2.0, 1.5)) {
                if (nearby instanceof TextDisplay && nearby.getScoreboardTags().contains("randomchest_holo_" + id)) {
                    nearby.remove();
                }
            }
            if (loc.getBlock().getType() == Material.CHEST) {
                loc.getBlock().setType(Material.AIR);
            }
        }

        plugin.getConfig().set("chests." + id, null);
        plugin.saveConfig();
        return true;
    }

    public boolean isProtectedChest(Location blockLoc) {
        for (String idStr : getAllChestIds()) {
            try {
                int id = Integer.parseInt(idStr);
                Location chestLoc = getLocation(id);
                if (chestLoc != null && chestLoc.getWorld().equals(blockLoc.getWorld())
                        && chestLoc.getBlockX() == blockLoc.getBlockX()
                        && chestLoc.getBlockY() == blockLoc.getBlockY()
                        && chestLoc.getBlockZ() == blockLoc.getBlockZ()) {
                    return true;
                }
            } catch (NumberFormatException ignored) {}
        }
        return false;
    }

    public boolean exists(int id) {
        return plugin.getConfig().contains("chests." + id);
    }

    public List<String> getAllChestIds() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("chests");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
    }

    public List<String> getNextFreeIds(int count) {
        List<String> free = new ArrayList<>();
        int candidate = 1;
        while (free.size() < count) {
            if (!exists(candidate)) {
                free.add(String.valueOf(candidate));
            }
            candidate++;
        }
        return free;
    }

    public int getInterval(int id) {
        return plugin.getConfig().getInt("chests." + id + ".interval", 60);
    }

    public int getMinItems(int id) {
        return plugin.getConfig().getInt("chests." + id + ".minItems", 1);
    }

    public int getMaxItems(int id) {
        return plugin.getConfig().getInt("chests." + id + ".maxItems", 27);
    }

    public Location getLocation(int id) {
        String path = "chests." + id;
        String worldName = plugin.getConfig().getString(path + ".world");
        World world = worldName != null ? Bukkit.getWorld(worldName) : null;
        if (world == null) return null;
        return new Location(
                world,
                plugin.getConfig().getInt(path + ".x"),
                plugin.getConfig().getInt(path + ".y"),
                plugin.getConfig().getInt(path + ".z")
        );
    }

    public LootEntry[] getLootEntries(int id) {
        List<LootEntry> entries = new ArrayList<>(Collections.nCopies(53, null));
        ConfigurationSection itemsSec = plugin.getConfig().getConfigurationSection("chests." + id + ".items");
        if (itemsSec == null) return entries.toArray(new LootEntry[0]);

        for (String slotKey : itemsSec.getKeys(false)) {
            try {
                int slot = Integer.parseInt(slotKey);
                if (slot >= 0 && slot < 53) {
                    ItemStack item = itemsSec.getItemStack(slotKey + ".item");
                    int chance = itemsSec.getInt(slotKey + ".chance", 100);
                    if (item != null && !item.getType().isAir()) {
                        entries.set(slot, new LootEntry(item, chance));
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
        return entries.toArray(new LootEntry[0]);
    }

    public void saveAllData(int id, LootEntry[] rawEntries, int intervalSeconds, int minItems, int maxItems) {
        List<LootEntry> entries = rawEntries != null ? Arrays.asList(rawEntries) : List.of();
        String path = "chests." + id;
        plugin.getConfig().set(path + ".interval", intervalSeconds);
        plugin.getConfig().set(path + ".minItems", minItems);
        plugin.getConfig().set(path + ".maxItems", maxItems);
        plugin.getConfig().set(path + ".items", null);

        for (int i = 0; i < Math.min(entries.size(), 53); i++) {
            LootEntry entry = entries.get(i);
            if (entry != null && entry.item != null && !entry.item.getType().isAir()) {
                plugin.getConfig().set(path + ".items." + i + ".item", entry.item);
                plugin.getConfig().set(path + ".items." + i + ".chance", entry.chance);
            }
        }
        plugin.saveConfig();
        startChestCycle(id);
    }

    public void startChestCycle(int id) {
        startChestCycleWithTime(id, getInterval(id), true);
    }

    public void startChestCycleWithTime(int id, int initialSeconds, boolean refillNow) {
        BukkitTask oldTask = activeTasks.remove(id);
        if (oldTask != null) oldTask.cancel();

        Location loc = getLocation(id);
        if (loc == null) return;

        if (refillNow) {
            refillWorldChest(id, loc);
        }

        BukkitTask task = new BukkitRunnable() {
            int timeLeft = initialSeconds;

            @Override
            public void run() {
                if (!exists(id)) {
                    remainingTimes.remove(id);
                    removeHologram(id);
                    this.cancel();
                    return;
                }

                if (timeLeft <= 0) {
                    refillWorldChest(id, loc);
                    timeLeft = getInterval(id);
                }

                remainingTimes.put(id, timeLeft);
                updateHologram(id, loc, timeLeft);
                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        activeTasks.put(id, task);
    }

    public int getRemainingTime(int id) {
        return remainingTimes.getOrDefault(id, getInterval(id));
    }

    public Integer getChestIdAt(Location blockLoc) {
        for (String idStr : getAllChestIds()) {
            try {
                int id = Integer.parseInt(idStr);
                Location chestLoc = getLocation(id);
                if (chestLoc != null && chestLoc.getWorld().equals(blockLoc.getWorld())
                        && chestLoc.getBlockX() == blockLoc.getBlockX()
                        && chestLoc.getBlockY() == blockLoc.getBlockY()
                        && chestLoc.getBlockZ() == blockLoc.getBlockZ()) {
                    return id;
                }
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    public void syncChestTime(int targetId, int sourceId) {
        int sourceInterval = getInterval(sourceId);
        int sourceRemaining = getRemainingTime(sourceId);
        plugin.getConfig().set("chests." + targetId + ".interval", sourceInterval);
        plugin.saveConfig();
        startChestCycleWithTime(targetId, sourceRemaining, false);
    }

    public int syncAllChestsTime(int sourceId) {
        int sourceInterval = getInterval(sourceId);
        int sourceRemaining = getRemainingTime(sourceId);
        int count = 0;

        for (String idStr : getAllChestIds()) {
            try {
                int targetId = Integer.parseInt(idStr);
                if (targetId == sourceId) continue;
                plugin.getConfig().set("chests." + targetId + ".interval", sourceInterval);
                startChestCycleWithTime(targetId, sourceRemaining, false);
                count++;
            } catch (NumberFormatException ignored) {}
        }
        plugin.saveConfig();
        return count;
    }

    public int pasteChestFrom(int sourceId, Location targetLoc, BlockFace facing) {
        int newId = Integer.parseInt(getNextFreeIds(1).get(0));
        String newPath = "chests." + newId;
        int interval = getInterval(sourceId);
        int remaining = getRemainingTime(sourceId);

        plugin.getConfig().set(newPath + ".world", targetLoc.getWorld().getName());
        plugin.getConfig().set(newPath + ".x", targetLoc.getBlockX());
        plugin.getConfig().set(newPath + ".y", targetLoc.getBlockY());
        plugin.getConfig().set(newPath + ".z", targetLoc.getBlockZ());
        plugin.getConfig().set(newPath + ".facing", facing.name());
        plugin.getConfig().set(newPath + ".interval", interval);
        plugin.getConfig().set(newPath + ".minItems", getMinItems(sourceId));
        plugin.getConfig().set(newPath + ".maxItems", getMaxItems(sourceId));

        LootEntry[] entries = getLootEntries(sourceId);
        for (int i = 0; i < entries.length; i++) {
            if (entries[i] != null && entries[i].item != null) {
                plugin.getConfig().set(newPath + ".items." + i + ".item", entries[i].item.clone());
                plugin.getConfig().set(newPath + ".items." + i + ".chance", entries[i].chance);
            }
        }
        plugin.saveConfig();
        wgHook.createChestRegion(newId, targetLoc);
        startChestCycleWithTime(newId, remaining, true);
        return newId;
    }

    private void refillWorldChest(int id, Location loc) {
        Block block = loc.getBlock();
        if (block.getType() != Material.CHEST) {
            block.setType(Material.CHEST);
        }

        if (block.getBlockData() instanceof Directional directional) {
            directional.setFacing(getFacing(id));
            block.setBlockData(directional);
        }

        if (block.getState() instanceof Chest chest) {
            Inventory inv = chest.getBlockInventory();
            inv.clear();

            LootEntry[] entries = getLootEntries(id);
            List<LootEntry> validEntries = new ArrayList<>();
            List<ItemStack> rolledItems = new ArrayList<>();

            for (LootEntry entry : entries) {
                if (entry != null && entry.item != null) {
                    validEntries.add(entry);
                    int roll = ThreadLocalRandom.current().nextInt(1, 101);
                    if (roll <= entry.chance) {
                        rolledItems.add(entry.item.clone());
                    }
                }
            }

            if (validEntries.isEmpty()) return;

            int minItems = Math.max(0, getMinItems(id));
            int maxItems = Math.max(minItems, getMaxItems(id));
            int targetCount = (minItems == maxItems)
                    ? minItems
                    : ThreadLocalRandom.current().nextInt(minItems, maxItems + 1);
            targetCount = Math.min(targetCount, inv.getSize());

            // Если выпало больше максимума — перемешиваем и обрезаем до targetCount
            if (rolledItems.size() > targetCount) {
                Collections.shuffle(rolledItems);
                rolledItems = new ArrayList<>(rolledItems.subList(0, targetCount));
            }

            // Если по шансам выпало меньше минимума — добираем случайными вещами из списка с учетом их весов (шансов)
            int safetyCounter = 0;
            while (rolledItems.size() < targetCount && safetyCounter < 500) {
                safetyCounter++;
                LootEntry candidate = validEntries.get(ThreadLocalRandom.current().nextInt(validEntries.size()));
                if (ThreadLocalRandom.current().nextInt(1, 101) <= candidate.chance) {
                    rolledItems.add(candidate.item.clone());
                }
            }

            if (rolledItems.isEmpty()) return;

            List<Integer> availableSlots = new ArrayList<>();
            for (int i = 0; i < inv.getSize(); i++) {
                availableSlots.add(i);
            }
            Collections.shuffle(availableSlots);

            int count = Math.min(rolledItems.size(), availableSlots.size());
            for (int i = 0; i < count; i++) {
                inv.setItem(availableSlots.get(i), rolledItems.get(i));
            }
        }
    }

    private void updateHologram(int id, Location blockLoc, int secondsLeft) {
        if (!blockLoc.getWorld().isChunkLoaded(blockLoc.getBlockX() >> 4, blockLoc.getBlockZ() >> 4)) {
            return;
        }
        Location holoLoc = blockLoc.clone().add(0.5, 1.25, 0.5);
        TextDisplay display = getOrCreateHologram(id, holoLoc);
        if (display == null) return;

        int mins = secondsLeft / 60;
        int secs = secondsLeft % 60;
        String formattedTime = String.format("%d:%02d", mins, secs);

        Component text = Component.text(formattedTime, NamedTextColor.GREEN, TextDecoration.BOLD);

        display.text(text);
    }

    private TextDisplay getOrCreateHologram(int id, Location holoLoc) {
        UUID existingUuid = hologramIds.get(id);
        if (existingUuid != null) {
            Entity entity = Bukkit.getEntity(existingUuid);
            if (entity instanceof TextDisplay td && td.isValid()) {
                return td;
            }
        }

        for (Entity nearby : holoLoc.getWorld().getNearbyEntities(holoLoc, 3.0, 3.0, 3.0)) {
            if (nearby instanceof TextDisplay && nearby.getScoreboardTags().contains("randomchest_holo_" + id)) {
                nearby.remove();
            }
        }

        TextDisplay display = (TextDisplay) holoLoc.getWorld().spawnEntity(holoLoc, EntityType.TEXT_DISPLAY);
        display.setBillboard(Display.Billboard.CENTER);
        display.setBackgroundColor(Color.fromARGB(140, 0, 0, 0));
        display.setShadowed(true);
        display.setPersistent(false);
        display.addScoreboardTag("randomchest_holo_" + id);
        hologramIds.put(id, display.getUniqueId());
        return display;
    }

    private void removeHologram(int id) {
        UUID uuid = hologramIds.remove(id);
        if (uuid != null) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) entity.remove();
        }
    }
}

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
import org.bukkit.block.Chest;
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
    private final Map<Integer, BukkitTask> activeTasks = new HashMap<>();
    private final Map<Integer, UUID> hologramIds = new HashMap<>();

    public ChestManager(RandomChest plugin) {
        this.plugin = plugin;
    }

    public void loadAndStartAll() {
        for (String idStr : getAllChestIds()) {
            try {
                int id = Integer.parseInt(idStr);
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

    public void createChestSpawn(int id, Location loc) {
        String path = "chests." + id;
        plugin.getConfig().set(path + ".world", loc.getWorld().getName());
        plugin.getConfig().set(path + ".x", loc.getBlockX());
        plugin.getConfig().set(path + ".y", loc.getBlockY());
        plugin.getConfig().set(path + ".z", loc.getBlockZ());
        if (!plugin.getConfig().contains(path + ".interval")) {
            plugin.getConfig().set(path + ".interval", 60);
        }
        plugin.saveConfig();
        startChestCycle(id);
    }

    public boolean deleteChest(int id) {
        if (!exists(id)) return false;

        BukkitTask task = activeTasks.remove(id);
        if (task != null) task.cancel();

        Location loc = getLocation(id);
        removeHologram(id);

        if (loc != null) {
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

    public void saveAllData(int id, LootEntry[] rawEntries, int intervalSeconds) {
        List<LootEntry> entries = rawEntries != null ? java.util.Arrays.asList(rawEntries) : List.of();
        String path = "chests." + id;
        plugin.getConfig().set(path + ".interval", intervalSeconds);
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
        BukkitTask oldTask = activeTasks.remove(id);
        if (oldTask != null) oldTask.cancel();

        Location loc = getLocation(id);
        if (loc == null) return;

        refillWorldChest(id, loc);
        int interval = getInterval(id);

        BukkitTask task = new BukkitRunnable() {
            int timeLeft = interval;

            @Override
            public void run() {
                if (!exists(id)) {
                    removeHologram(id);
                    this.cancel();
                    return;
                }

                if (timeLeft <= 0) {
                    refillWorldChest(id, loc);
                    timeLeft = getInterval(id);
                }

                updateHologram(id, loc, timeLeft);
                timeLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        activeTasks.put(id, task);
    }

    private void refillWorldChest(int id, Location loc) {
        Block block = loc.getBlock();
        if (block.getType() != Material.CHEST) {
            block.setType(Material.CHEST);
        }

        if (block.getState() instanceof Chest chest) {
            Inventory inv = chest.getBlockInventory();
            inv.clear();

            LootEntry[] entries = getLootEntries(id);
            List<ItemStack> rolledItems = new ArrayList<>();

            for (LootEntry entry : entries) {
                if (entry != null && entry.item != null) {
                    int roll = ThreadLocalRandom.current().nextInt(1, 101);
                    if (roll <= entry.chance) {
                        rolledItems.add(entry.item.clone());
                    }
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
        Location holoLoc = blockLoc.clone().add(0.5, 1.25, 0.5);
        TextDisplay display = getOrCreateHologram(id, holoLoc);
        if (display == null) return;

        int mins = secondsLeft / 60;
        int secs = secondsLeft % 60;
        String formattedTime = String.format("%d:%02d", mins, secs);

        Component text = Component.text()
                .append(Component.text("Сундук #" + id + "\n", NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(Component.text(formattedTime, NamedTextColor.GREEN, TextDecoration.BOLD))
                .build();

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

        for (Entity nearby : holoLoc.getWorld().getNearbyEntities(holoLoc, 1.5, 2.0, 1.5)) {
            if (nearby instanceof TextDisplay && nearby.getScoreboardTags().contains("randomchest_holo_" + id)) {
                nearby.remove();
            }
        }

        TextDisplay display = (TextDisplay) holoLoc.getWorld().spawnEntity(holoLoc, EntityType.TEXT_DISPLAY);
        display.setBillboard(Display.Billboard.CENTER);
        display.setBackgroundColor(Color.fromARGB(140, 0, 0, 0));
        display.setShadowed(true);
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

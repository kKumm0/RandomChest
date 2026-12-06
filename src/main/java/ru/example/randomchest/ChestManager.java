package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class ChestManager {

    public static class LootEntry {
        public ItemStack item;
        public int chance; // 1 - 100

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

        // Ставим блок сундука и запускаем таймер с голограммой
        startChestCycle(id);
    }

    public boolean exists(int id) {
        return plugin.getConfig().contains("chests." + id);
    }

    public List<String> getAllChestIds() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("chests");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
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
        LootEntry[] entries = new LootEntry[53];
        ConfigurationSection itemsSec = plugin.getConfig().getConfigurationSection("chests." + id + ".items");
        if (itemsSec == null) return entries;

        for (String slotKey : itemsSec.getKeys(false)) {
            try {
                int slot = Integer.parseInt(slotKey);
                if (slot >= 0 && slot < 53) {
                    ItemStack item = itemsSec.getItemStack(slotKey + ".item");
                    int chance = itemsSec.getInt(slotKey + ".chance", 100);
                    if (item != null && !item.getType().isAir()) {
                        entries[slot] = new LootEntry(item, chance);
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
        return entries;
    }

    public void saveAllData(int id, LootEntry[] entries, int intervalSeconds) {
        String path = "chests." + id;
        plugin.getConfig().set(path + ".interval", intervalSeconds);
        plugin.getConfig().set(path + ".items", null);

        if (entries != null) {
            for (int i = 0; i < Math.min(entries.length, 53); i++) {
                if (entries[i] != null && entries[i].item != null && !entries[i].item.getType().isAir()) {
                    plugin.getConfig().set(path + ".items." + i + ".item", entries[i].item);
                    plugin.getConfig().set(path + ".items." + i + ".chance", entries[i].chance);
                }
            }
        }
        plugin.saveConfig();

        // Сразу заполняем сундук новыми вещами и запускаем отсчёт заново
        startChestCycle(id);
    }

    public void startChestCycle(int id) {
        BukkitTask oldTask = activeTasks.remove(id);
        if (oldTask != null) oldTask.cancel();

        Location loc = getLocation(id);
        if (loc == null) return;

        // Сразу спавним сундук с вещами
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
            int maxSlots = inv.getSize(); // 27 слотов обычного сундука

            for (int i = 0; i < Math.min(entries.length, maxSlots); i++) {
                LootEntry entry = entries[i];
                if (entry != null && entry.item != null) {
                    int roll = ThreadLocalRandom.current().nextInt(1, 101); // 1..100
                    if (roll <= entry.chance) {
                        inv.setItem(i, entry.item.clone());
                    }
                }
            }
        }
    }

    private void updateHologram(int id, Location blockLoc, int secondsLeft) {
        Location holoLoc = blockLoc.clone().add(0.5, 1.35, 0.5);
        TextDisplay display = getOrCreateHologram(id, holoLoc);
        if (display == null) return;

        int mins = secondsLeft / 60;
        int secs = secondsLeft % 60;
        String formattedTime = String.format("%d:%02d", mins, secs);

        Component text = Component.text()
                .append(Component.text("Сундук #" + id + "\n", NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(Component.text("Обновление через: ", NamedTextColor.GRAY))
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

        // Удаляем старые голограммы в радиусе 1 блока на случай перезагрузки сервера
        for (Entity nearby : holoLoc.getWorld().getNearbyEntities(holoLoc, 1.0, 1.0, 1.0)) {
            if (nearby instanceof TextDisplay && nearby.getScoreboardTags().contains("randomchest_holo_" + id)) {
                nearby.remove();
            }
        }

        TextDisplay display = (TextDisplay) holoLoc.getWorld().spawnEntity(holoLoc, EntityType.TEXT_DISPLAY);
        display.setBillboard(Display.Billboard.CENTER);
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

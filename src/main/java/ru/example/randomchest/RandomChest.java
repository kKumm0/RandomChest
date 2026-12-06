package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class RandomChest extends JavaPlugin implements Listener {

    private ChestManager chestManager;
    private ChestMenuListener menuListener;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        this.chestManager = new ChestManager(this);
        this.menuListener = new ChestMenuListener(this, chestManager);

        Bukkit.getPluginManager().registerEvents(menuListener, this);
        Bukkit.getPluginManager().registerEvents(this, this);

        ChestCommands commands = new ChestCommands(chestManager, menuListener);
        PluginCommand spawnCmd = getCommand("chestspawn");
        if (spawnCmd != null) {
            spawnCmd.setExecutor(commands);
            spawnCmd.setTabCompleter(commands);
        }

        PluginCommand chestCmd = getCommand("chest");
        if (chestCmd != null) {
            chestCmd.setExecutor(commands);
            chestCmd.setTabCompleter(commands);
        }

        this.chestManager.loadAndStartAll();
        getLogger().info("Плагин RandomChest (v" + getPluginMeta().getVersion() + ") успешно включен!");
    }

    @Override
    public void onDisable() {
        if (chestManager != null) {
            chestManager.shutdownAll();
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Location blockLoc = event.getBlock().getLocation();
        Integer chestId = getChestIdAt(blockLoc);
        if (chestId != null) {
            event.setCancelled(true);
            chestManager.startChestCycle(chestId);
            event.getPlayer().sendMessage(Component.text("Сундук #" + chestId + " был сломан и сразу появился заново с новым лутом!", NamedTextColor.YELLOW));
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf((Block block) -> chestManager.isProtectedChest(block.getLocation()));
    }

    private Integer getChestIdAt(Location blockLoc) {
        for (String idStr : chestManager.getAllChestIds()) {
            try {
                int id = Integer.parseInt(idStr);
                Location chestLoc = chestManager.getLocation(id);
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
}

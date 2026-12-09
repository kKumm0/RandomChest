package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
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

    // Разрешаем открывать наши сундуки в любом регионе (даже если WorldGuard запретил)
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChestInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null) return;

        if (chestManager.isProtectedChest(block.getLocation())) {
            event.setUseInteractedBlock(Event.Result.ALLOW);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (chestManager.isProtectedChest(event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("Этот сундук нельзя сломать! Удалить его можно только через /chest delete ID", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf((Block block) -> chestManager.isProtectedChest(block.getLocation()));
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf((Block block) -> chestManager.isProtectedChest(block.getLocation()));
    }
}

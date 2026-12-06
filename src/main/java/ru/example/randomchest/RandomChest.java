package ru.example.randomchest;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public class RandomChest extends JavaPlugin {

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

        // Запускаем все сохранённые сундуки и голограммы при старте сервера
        this.chestManager.loadAndStartAll();

        getLogger().info("Плагин RandomChest (v" + getPluginMeta().getVersion() + ") успешно включен!");
    }

    @Override
    public void onDisable() {
        if (chestManager != null) {
            chestManager.shutdownAll();
        }
    }
}

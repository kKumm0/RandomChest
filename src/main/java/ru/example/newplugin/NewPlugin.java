package ru.example.newplugin;

import org.bukkit.plugin.java.JavaPlugin;

public class NewPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        getLogger().info("Плагин NewPlugin (v" + getPluginMeta().getVersion() + ") успешно включен!");
    }

    @Override
    public void onDisable() {
        getLogger().info("Плагин NewPlugin выключен.");
    }
}

package ru.example.randomchest;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

public class WorldGuardHook {

    private final boolean enabled;

    public WorldGuardHook() {
        Plugin wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
        this.enabled = (wg != null && wg.isEnabled());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public void createChestRegion(int id, Location loc) {
        if (!enabled || loc == null || loc.getWorld() == null) return;

        try {
            Object regionManager = getRegionManager(loc.getWorld());
            if (regionManager == null) return;

            String regionId = "randomchest_" + id;

            // Удаляем старый регион, если он уже существовал
            Method removeMethod = regionManager.getClass().getMethod("removeRegion", String.class);
            removeMethod.invoke(regionManager, regionId);

            // Точка 1x1x1 прямо на блоке сундука
            Class<?> bv3Class = Class.forName("com.sk89q.worldedit.math.BlockVector3");
            Method atMethod = bv3Class.getMethod("at", int.class, int.class, int.class);
            Object point = atMethod.invoke(null, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());

            // Создаём ProtectedCuboidRegion
            Class<?> cuboidClass = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion");
            Object region = cuboidClass.getConstructor(String.class, bv3Class, bv3Class)
                    .newInstance(regionId, point, point);

            // Приоритет 10000 (перекрывает любые родительские регионы)
            Method setPriority = region.getClass().getMethod("setPriority", int.class);
            setPriority.invoke(region, 10000);

            Class<?> flagsClass = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
            Class<?> flagClass = Class.forName("com.sk89q.worldguard.protection.flags.Flag");
            Class<?> stateClass = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag$State");

            Object allowState = Enum.valueOf((Class<Enum>) stateClass, "ALLOW");
            Object denyState = Enum.valueOf((Class<Enum>) stateClass, "DENY");

            Method setFlag = region.getClass().getMethod("setFlag", flagClass, Object.class);

            // Разрешаем открывать сундук
            setFlag.invoke(region, flagsClass.getField("CHEST_ACCESS").get(null), allowState);
            setFlag.invoke(region, flagsClass.getField("USE").get(null), allowState);

            // Запрещаем ломать и строить на месте сундука
            setFlag.invoke(region, flagsClass.getField("BLOCK_BREAK").get(null), denyState);
            setFlag.invoke(region, flagsClass.getField("BUILD").get(null), denyState);

            // Сохраняем регион в WorldGuard
            Class<?> protectedRegionClass = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion");
            Method addRegion = regionManager.getClass().getMethod("addRegion", protectedRegionClass);
            addRegion.invoke(regionManager, region);

        } catch (Exception e) {
            Bukkit.getLogger().warning("[RandomChest] Ошибка настройки региона WorldGuard для сундука #" + id + ": " + e.getMessage());
        }
    }

    public void removeChestRegion(int id, World world) {
        if (!enabled || world == null) return;

        try {
            Object regionManager = getRegionManager(world);
            if (regionManager == null) return;

            Method removeMethod = regionManager.getClass().getMethod("removeRegion", String.class);
            removeMethod.invoke(regionManager, "randomchest_" + id);
        } catch (Exception ignored) {}
    }

    private Object getRegionManager(World bukkitWorld) throws Exception {
        Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
        Object wgInstance = wgClass.getMethod("getInstance").invoke(null);
        Object platform = wgInstance.getClass().getMethod("getPlatform").invoke(wgInstance);
        Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);

        Class<?> adapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
        Object weWorld = adapterClass.getMethod("adapt", World.class).invoke(null, bukkitWorld);

        Class<?> weWorldClass = Class.forName("com.sk89q.worldedit.world.World");
        return container.getClass().getMethod("get", weWorldClass).invoke(container, weWorld);
    }
}

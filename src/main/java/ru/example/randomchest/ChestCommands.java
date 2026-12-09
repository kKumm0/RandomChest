package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ru.example.randomchest.ChestManager.LootEntry;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ChestCommands implements CommandExecutor, TabCompleter {

    private final ChestManager chestManager;
    private final ChestMenuListener menuListener;
    private final Map<UUID, Integer> copiedChests = new HashMap<>();

    public ChestCommands(ChestManager chestManager, ChestMenuListener menuListener) {
        this.chestManager = chestManager;
        this.menuListener = menuListener;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String... rawArgs) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Команда доступна только игрокам!", NamedTextColor.RED));
            return true;
        }

        List<String> args = Arrays.asList(rawArgs);

        if (command.getName().equalsIgnoreCase("chestspawn")) {
            if (args.size() != 4) {
                player.sendMessage(Component.text("Использование: /chestspawn x y z ID", NamedTextColor.RED));
                return true;
            }

            try {
                Location pLoc = player.getLocation();
                double x = parseCoord(args.get(0), pLoc.getX());
                double y = parseCoord(args.get(1), pLoc.getY());
                double z = parseCoord(args.get(2), pLoc.getZ());
                int id = Integer.parseInt(args.get(3));

                if (chestManager.exists(id)) {
                    List<String> freeIds = chestManager.getNextFreeIds(2);
                    player.sendMessage(Component.text(
                            "Сундук с ID #" + id + " уже существует! Используйте свободный ID: " + String.join(" или ", freeIds),
                            NamedTextColor.RED
                    ));
                    return true;
                }

                Location chestLoc = new Location(player.getWorld(), x, y, z);
                BlockFace chestFacing = player.getFacing().getOppositeFace();
                chestManager.createChestSpawn(id, chestLoc, chestFacing);

                player.sendMessage(Component.text(
                        String.format("Сундук ID #%d создан на X=%d, Y=%d, Z=%d! Настройте его: /chest edit %d",
                                id, chestLoc.getBlockX(), chestLoc.getBlockY(), chestLoc.getBlockZ(), id),
                        NamedTextColor.GREEN
                ));
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("Ошибка! Координаты и ID должны быть числами (поддерживается ~).", NamedTextColor.RED));
            }
            return true;
        }

        if (command.getName().equalsIgnoreCase("chest")) {
            if (args.isEmpty()) {
                sendChestHelp(player);
                return true;
            }

            String sub = args.get(0).toLowerCase();

            if (sub.equals("info")) {
                Integer targetId = null;
                if (args.size() == 2) {
                    targetId = parseId(player, args.get(1));
                    if (targetId == null) return true;
                    if (!chestManager.exists(targetId)) {
                        player.sendMessage(Component.text("Сундук с ID #" + targetId + " не найден!", NamedTextColor.RED));
                        return true;
                    }
                } else if (args.size() == 1) {
                    Block targetBlock = player.getTargetBlockExact(6);
                    if (targetBlock != null) {
                        targetId = chestManager.getChestIdAt(targetBlock.getLocation());
                    }
                    if (targetId == null) {
                        player.sendMessage(Component.text("Посмотрите на сундук или укажите ID: /chest info ID", NamedTextColor.RED));
                        return true;
                    }
                } else {
                    player.sendMessage(Component.text("Использование: /chest info [ID]", NamedTextColor.RED));
                    return true;
                }

                sendChestInfo(player, targetId);
                return true;
            }

            if (sub.equals("edit") && args.size() == 2) {
                Integer id = parseId(player, args.get(1));
                if (id == null) return true;
                if (!chestManager.exists(id)) {
                    player.sendMessage(Component.text("Сундук с ID #" + id + " не найден!", NamedTextColor.RED));
                    return true;
                }
                menuListener.openMainEditor(player, id);
                return true;
            }

            if (sub.equals("delete") && args.size() == 2) {
                Integer id = parseId(player, args.get(1));
                if (id == null) return true;
                if (chestManager.deleteChest(id)) {
                    menuListener.clearSessionsForChest(id);
                    player.sendMessage(Component.text("Сундук #" + id + " и его голограмма успешно удалены!", NamedTextColor.GREEN));
                } else {
                    player.sendMessage(Component.text("Сундук с ID #" + id + " не найден!", NamedTextColor.RED));
                }
                return true;
            }

            if (sub.equals("onetime") && args.size() == 3 && args.get(1).equalsIgnoreCase("all")) {
                Integer sourceId = parseId(player, args.get(2));
                if (sourceId == null) return true;
                if (!chestManager.exists(sourceId)) {
                    player.sendMessage(Component.text("Сундук-образец с ID #" + sourceId + " не найден!", NamedTextColor.RED));
                    return true;
                }

                int syncedCount = chestManager.syncAllChestsTime(sourceId);
                int rem = chestManager.getRemainingTime(sourceId);
                player.sendMessage(Component.text(
                        String.format("Все сундуки (%d шт.) синхронизированы с сундуком #%d (%d:%02d)!",
                                syncedCount, sourceId, rem / 60, rem % 60),
                        NamedTextColor.GREEN
                ));
                return true;
            }

            if (sub.equals("onetime") && args.size() == 2) {
                Integer sourceId = parseId(player, args.get(1));
                if (sourceId == null) return true;
                if (!chestManager.exists(sourceId)) {
                    player.sendMessage(Component.text("Сундук-образец с ID #" + sourceId + " не найден!", NamedTextColor.RED));
                    return true;
                }

                Block targetBlock = player.getTargetBlockExact(6);
                if (targetBlock == null) {
                    player.sendMessage(Component.text("Посмотрите на сундук в радиусе 6 блоков!", NamedTextColor.RED));
                    return true;
                }

                Integer targetId = chestManager.getChestIdAt(targetBlock.getLocation());
                if (targetId == null) {
                    player.sendMessage(Component.text("Блок, на который вы смотрите, не является спавн-сундуком!", NamedTextColor.RED));
                    return true;
                }

                chestManager.syncChestTime(targetId, sourceId);
                player.sendMessage(Component.text(
                        "Время сундука #" + targetId + " синхронизировано с сундуком #" + sourceId + "!",
                        NamedTextColor.GREEN
                ));
                return true;
            }

            if (sub.equals("copy")) {
                Integer sourceId = null;

                if (args.size() == 2) {
                    sourceId = parseId(player, args.get(1));
                    if (sourceId == null) return true;
                    if (!chestManager.exists(sourceId)) {
                        player.sendMessage(Component.text("Сундук с ID #" + sourceId + " не найден!", NamedTextColor.RED));
                        return true;
                    }
                } else if (args.size() == 1) {
                    Block targetBlock = player.getTargetBlockExact(6);
                    if (targetBlock != null) {
                        sourceId = chestManager.getChestIdAt(targetBlock.getLocation());
                    }
                    if (sourceId == null) {
                        player.sendMessage(Component.text("Посмотрите на сундук или укажите его ID: /chest copy ID", NamedTextColor.RED));
                        return true;
                    }
                } else {
                    player.sendMessage(Component.text("Использование: /chest copy ID", NamedTextColor.RED));
                    return true;
                }

                copiedChests.put(player.getUniqueId(), sourceId);
                player.sendMessage(Component.text(
                        "Настройки сундука #" + sourceId + " скопированы! Введите /chest paste в нужном месте.",
                        NamedTextColor.GREEN
                ));
                return true;
            }

            if (sub.equals("paste") && args.size() == 1) {
                Integer sourceId = copiedChests.get(player.getUniqueId());
                if (sourceId == null || !chestManager.exists(sourceId)) {
                    player.sendMessage(Component.text("У вас нет скопированного сундука. Используйте /chest copy", NamedTextColor.RED));
                    return true;
                }

                Location pasteLoc = player.getLocation();

                if (chestManager.isProtectedChest(pasteLoc)) {
                    player.sendMessage(Component.text("На этом месте уже стоит спавн-сундук!", NamedTextColor.RED));
                    return true;
                }

                BlockFace facing = player.getFacing().getOppositeFace();
                int newId = chestManager.pasteChestFrom(sourceId, pasteLoc, facing);

                player.sendMessage(Component.text(
                        String.format("Скопированный сундук вставлен как #%d на X=%d, Y=%d, Z=%d!",
                                newId, pasteLoc.getBlockX(), pasteLoc.getBlockY(), pasteLoc.getBlockZ()),
                        NamedTextColor.GREEN
                ));
                return true;
            }

            sendChestHelp(player);
            return true;
        }

        return false;
    }

    private void sendChestInfo(Player player, int id) {
        Location loc = chestManager.getLocation(id);
        int interval = chestManager.getInterval(id);
        int remaining = chestManager.getRemainingTime(id);
        int minItems = chestManager.getMinItems(id);
        int maxItems = chestManager.getMaxItems(id);
        LootEntry[] entries = chestManager.getLootEntries(id);

        int configuredItems = 0;
        for (LootEntry entry : entries) {
            if (entry != null && entry.item != null) configuredItems++;
        }

        player.sendMessage(Component.text("=== Информация о сундуке #" + id + " ===", NamedTextColor.GOLD));
        if (loc != null) {
            player.sendMessage(Component.text(
                    String.format("• Координаты: %s (X=%d, Y=%d, Z=%d)",
                            loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()),
                    NamedTextColor.YELLOW
            ));
        }
        player.sendMessage(Component.text("• Интервал спавна: " + interval + " сек.", NamedTextColor.AQUA));
        player.sendMessage(Component.text(
                String.format("• До обновления: %d:%02d", remaining / 60, remaining % 60),
                NamedTextColor.GREEN
        ));
        player.sendMessage(Component.text("• Лимит предметов: от " + minItems + " до " + maxItems + " шт.", NamedTextColor.LIGHT_PURPLE));
        player.sendMessage(Component.text("• Настроено слотов лута: " + configuredItems, NamedTextColor.GRAY));
    }

    private Integer parseId(Player player, String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            player.sendMessage(Component.text("ID сундука должен быть числом!", NamedTextColor.RED));
            return null;
        }
    }

    private void sendChestHelp(Player player) {
        player.sendMessage(Component.text("Команды сундуков:", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("• /chest info [ID] — информация о сундуке", NamedTextColor.GRAY));
        player.sendMessage(Component.text("• /chest edit ID — настроить лут и время", NamedTextColor.GRAY));
        player.sendMessage(Component.text("• /chest delete ID — удалить сундук", NamedTextColor.GRAY));
        player.sendMessage(Component.text("• /chest onetime ID — синхронизировать время сундука под прицелом", NamedTextColor.GRAY));
        player.sendMessage(Component.text("• /chest copy [ID] — скопировать сундук (по ID или взгляду)", NamedTextColor.GRAY));
        player.sendMessage(Component.text("• /chest paste — вставить скопированный сундук", NamedTextColor.GRAY));
    }

    private double parseCoord(String input, double current) {
        if (input.equals("~")) return current;
        if (input.startsWith("~")) return current + Double.parseDouble(input.substring(1));
        return Double.parseDouble(input);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String... rawArgs) {
        List<String> args = Arrays.asList(rawArgs);

        if (command.getName().equalsIgnoreCase("chestspawn")) {
            if (args.size() >= 1 && args.size() <= 3) return List.of("~");
            if (args.size() == 4) return chestManager.getNextFreeIds(2);
        }

        if (command.getName().equalsIgnoreCase("chest")) {
            if (args.size() == 1) {
                return List.of("info", "edit", "delete", "onetime", "copy", "paste").stream()
                        .filter(s -> s.startsWith(args.get(0).toLowerCase()))
                        .toList();
            }
            if (args.size() == 2) {
                String sub = args.get(0).toLowerCase();
                if (sub.equals("onetime")) {
                    java.util.List<String> list = new java.util.ArrayList<>();
                    if ("all".startsWith(args.get(1).toLowerCase())) list.add("all");
                    chestManager.getAllChestIds().stream()
                            .filter(id -> id.startsWith(args.get(1)))
                            .forEach(list::add);
                    return list;
                }
                if (sub.equals("info") || sub.equals("edit") || sub.equals("delete") || sub.equals("copy")) {
                    return chestManager.getAllChestIds().stream()
                            .filter(id -> id.startsWith(args.get(1)))
                            .toList();
                }
            }
            if (args.size() == 3 && args.get(0).equalsIgnoreCase("onetime") && args.get(1).equalsIgnoreCase("all")) {
                return chestManager.getAllChestIds().stream()
                        .filter(id -> id.startsWith(args.get(2)))
                        .toList();
            }
        }
        return List.of();
    }
}

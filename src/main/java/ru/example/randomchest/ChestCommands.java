package ru.example.randomchest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

public class ChestCommands implements CommandExecutor, TabCompleter {

    private final ChestManager chestManager;
    private final ChestMenuListener menuListener;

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
                chestManager.createChestSpawn(id, chestLoc);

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
            if (args.size() != 2) {
                player.sendMessage(Component.text("Использование: /chest edit ID или /chest delete ID", NamedTextColor.RED));
                return true;
            }

            int id;
            try {
                id = Integer.parseInt(args.get(1));
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("ID сундука должен быть числом!", NamedTextColor.RED));
                return true;
            }

            if (args.get(0).equalsIgnoreCase("edit")) {
                if (!chestManager.exists(id)) {
                    player.sendMessage(Component.text("Сундук с ID #" + id + " не найден!", NamedTextColor.RED));
                    return true;
                }
                menuListener.openMainEditor(player, id);
                return true;
            }

            if (args.get(0).equalsIgnoreCase("delete")) {
                if (chestManager.deleteChest(id)) {
                    menuListener.clearSessionsForChest(id);
                    player.sendMessage(Component.text("Сундук #" + id + " и его голограмма успешно удалены!", NamedTextColor.GREEN));
                } else {
                    player.sendMessage(Component.text("Сундук с ID #" + id + " не найден!", NamedTextColor.RED));
                }
                return true;
            }

            player.sendMessage(Component.text("Использование: /chest edit ID или /chest delete ID", NamedTextColor.RED));
            return true;
        }

        return false;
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
            if (args.size() == 4) {
                return chestManager.getNextFreeIds(2);
            }
        }

        if (command.getName().equalsIgnoreCase("chest")) {
            if (args.size() == 1) return List.of("edit", "delete");
            if (args.size() == 2 && (args.get(0).equalsIgnoreCase("edit") || args.get(0).equalsIgnoreCase("delete"))) {
                return chestManager.getAllChestIds().stream()
                        .filter(id -> id.startsWith(args.get(1)))
                        .toList();
            }
        }
        return List.of();
    }
}

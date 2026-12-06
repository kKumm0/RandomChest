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

import java.util.List;

public class ChestCommands implements CommandExecutor, TabCompleter {

    private final ChestManager chestManager;
    private final ChestMenuListener menuListener;

    public ChestCommands(ChestManager chestManager, ChestMenuListener menuListener) {
        this.chestManager = chestManager;
        this.menuListener = menuListener;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Команда доступна только игрокам!", NamedTextColor.RED));
            return true;
        }

        if (command.getName().equalsIgnoreCase("chestspawn")) {
            if (args.length != 4) {
                player.sendMessage(Component.text("Использование: /chestspawn [x] [y] [z] [ID]", NamedTextColor.RED));
                return true;
            }

            try {
                Location pLoc = player.getLocation();
                double x = parseCoord(args[0], pLoc.getX());
                double y = parseCoord(args[1], pLoc.getY());
                double z = parseCoord(args[2], pLoc.getZ());
                int id = Integer.parseInt(args[3]);

                Location chestLoc = new Location(player.getWorld(), x, y, z);
                chestManager.createChestSpawn(id, chestLoc);

                player.sendMessage(Component.text(
                        String.format("Сундук ID #%d заспавнен на X=%d, Y=%d, Z=%d! Настройте его через /chest edit %d",
                                id, chestLoc.getBlockX(), chestLoc.getBlockY(), chestLoc.getBlockZ(), id),
                        NamedTextColor.GREEN
                ));
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("Ошибка! Координаты и ID должны быть числами (поддерживается ~).", NamedTextColor.RED));
            }
            return true;
        }

        if (command.getName().equalsIgnoreCase("chest")) {
            if (args.length != 2 || !args[0].equalsIgnoreCase("edit")) {
                player.sendMessage(Component.text("Использование: /chest edit [ID]", NamedTextColor.RED));
                return true;
            }

            try {
                int id = Integer.parseInt(args[1]);
                if (!chestManager.exists(id)) {
                    player.sendMessage(Component.text("Сундук с ID #" + id + " не найден! Сначала создайте его через /chestspawn", NamedTextColor.RED));
                    return true;
                }

                menuListener.openMainEditor(player, id);
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("ID сундука должен быть числом!", NamedTextColor.RED));
            }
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
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (command.getName().equalsIgnoreCase("chestspawn")) {
            if (args.length >= 1 && args.length <= 3) return List.of("~");
            if (args.length == 4) return List.of("[ID]", "1", "2");
        }

        if (command.getName().equalsIgnoreCase("chest")) {
            if (args.length == 1) return List.of("edit");
            if (args.length == 2) {
                return chestManager.getAllChestIds().stream()
                        .filter(id -> id.startsWith(args[1]))
                        .toList();
            }
        }
        return List.of();
    }
}

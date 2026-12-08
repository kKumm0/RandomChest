package ru.example.randomchest;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import ru.example.randomchest.ChestManager.LootEntry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ChestMenuListener implements Listener {

    private final RandomChest plugin;
    private final ChestManager chestManager;
    private final NamespacedKey chanceKey;

    private static class EditSession {
        final int chestId;
        List<LootEntry> tempEntries;
        int tempIntervalSeconds;
        int tempMinItems;
        int tempMaxItems;

        EditSession(int chestId, LootEntry... initialArray) {
            this.chestId = chestId;
            this.tempEntries = new ArrayList<>(Arrays.asList(initialArray));
            while (this.tempEntries.size() < 53) {
                this.tempEntries.add(null);
            }
        }
    }

    private enum InputType {
        TIME, MIN_ITEMS, MAX_ITEMS
    }

    private record NumberInputState(int chestId, InputType type) {}
    private record ChanceInputState(int chestId, int slot) {}

    private final Map<UUID, EditSession> sessions = new HashMap<>();
    private final Map<UUID, NumberInputState> waitingChatNumber = new HashMap<>();
    private final Map<UUID, ChanceInputState> waitingChatChance = new HashMap<>();

    private record MainMenuHolder(int chestId) implements InventoryHolder {
        @Override public @NotNull Inventory getInventory() { return null; }
    }

    private record ItemsMenuHolder(int chestId) implements InventoryHolder {
        @Override public @NotNull Inventory getInventory() { return null; }
    }

    public ChestMenuListener(RandomChest plugin, ChestManager chestManager) {
        this.plugin = plugin;
        this.chestManager = chestManager;
        this.chanceKey = new NamespacedKey(plugin, "loot_chance");
    }

    public void clearSessionsForChest(int chestId) {
        sessions.entrySet().removeIf(e -> e.getValue().chestId == chestId);
        waitingChatNumber.entrySet().removeIf(e -> e.getValue().chestId() == chestId);
        waitingChatChance.entrySet().removeIf(e -> e.getValue().chestId() == chestId);
    }

    public void openMainEditor(Player player, int chestId) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null || session.chestId != chestId) {
            session = new EditSession(chestId, chestManager.getLootEntries(chestId));
            session.tempIntervalSeconds = chestManager.getInterval(chestId);
            session.tempMinItems = chestManager.getMinItems(chestId);
            session.tempMaxItems = chestManager.getMaxItems(chestId);
            sessions.put(player.getUniqueId(), session);
        }

        Inventory inv = Bukkit.createInventory(new MainMenuHolder(chestId), 27,
                Component.text("Редактор сундука #" + chestId, NamedTextColor.DARK_GRAY));

        ItemStack chestBtn = createButton(Material.CHEST,
                Component.text("Настроить вещи и шансы", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false),
                List.of(
                        Component.text("ЛКМ — положить или убрать вещь", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                        Component.text("ПКМ по вещи — задать шанс (1-100%)", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
                ));

        ItemStack clockBtn = createButton(Material.CLOCK,
                Component.text("Настроить время спавна", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                List.of(
                        Component.text("Текущее время: " + session.tempIntervalSeconds + " сек.", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                        Component.text("Нажмите, чтобы ввести время в чат", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                ));

        ItemStack minBtn = createButton(Material.HOPPER,
                Component.text("Мин. вещей в сундуке", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false),
                List.of(
                        Component.text("Сейчас: " + session.tempMinItems + " шт.", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                        Component.text("Нажмите, чтобы ввести число в чат", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                ));

        ItemStack maxBtn = createButton(Material.COMPARATOR,
                Component.text("Макс. вещей в сундуке", NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false),
                List.of(
                        Component.text("Сейчас: " + session.tempMaxItems + " шт.", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                        Component.text("Нажмите, чтобы ввести число в чат", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                ));

        ItemStack saveBlockBtn = createButton(Material.EMERALD_BLOCK,
                Component.text("СОХРАНИТЬ ВСЁ", NamedTextColor.GREEN, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false),
                List.of(
                        Component.text("Сохраняет вещи, шансы, время и лимиты", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                        Component.text("Лимит: от " + session.tempMinItems + " до " + session.tempMaxItems + " вещей", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)
                ));

        inv.setItem(11, chestBtn);
        inv.setItem(15, clockBtn);
        inv.setItem(20, minBtn);
        inv.setItem(24, maxBtn);
        inv.setItem(26, saveBlockBtn);

        player.openInventory(inv);
    }

    private void openItemsEditor(Player player, int chestId) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) return;

        Inventory inv = Bukkit.createInventory(new ItemsMenuHolder(chestId), 54,
                Component.text("Вещи сундука #" + chestId + " (ПКМ - шанс)", NamedTextColor.DARK_GRAY));

        for (int i = 0; i < 53; i++) {
            LootEntry entry = session.tempEntries.get(i);
            if (entry != null && entry.item != null) {
                inv.setItem(i, attachChanceDisplay(entry.item, entry.chance));
            }
        }

        ItemStack saveItemsBtn = createButton(Material.EMERALD,
                Component.text("Сохранить вещи и вернуться", NamedTextColor.GREEN, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false),
                List.of(Component.text("Запоминает вещи и шансы для сундука #" + chestId, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));

        inv.setItem(53, saveItemsBtn);
        player.openInventory(inv);
    }

    private ItemStack attachChanceDisplay(ItemStack original, int chance) {
        ItemStack display = stripChanceDisplay(original);
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(chanceKey, PersistentDataType.INTEGER, chance);
            List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(Component.text("Шанс: " + chance + "%", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("ПКМ — изменить шанс", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack stripChanceDisplay(ItemStack stack) {
        ItemStack clean = stack.clone();
        ItemMeta meta = clean.getItemMeta();
        if (meta != null && meta.getPersistentDataContainer().has(chanceKey, PersistentDataType.INTEGER)) {
            meta.getPersistentDataContainer().remove(chanceKey);
            if (meta.hasLore() && meta.lore() != null) {
                List<Component> lore = new ArrayList<>(meta.lore());
                if (lore.size() >= 3) {
                    lore.subList(lore.size() - 3, lore.size()).clear();
                }
                meta.lore(lore.isEmpty() ? null : lore);
            }
            clean.setItemMeta(meta);
        }
        return clean;
    }

    private LootEntry extractLootEntry(ItemStack menuStack) {
        if (menuStack == null || menuStack.getType().isAir()) return null;
        int chance = 100;
        ItemMeta meta = menuStack.getItemMeta();
        if (meta != null) {
            Integer stored = meta.getPersistentDataContainer().get(chanceKey, PersistentDataType.INTEGER);
            if (stored != null) chance = stored;
        }
        return new LootEntry(stripChanceDisplay(menuStack), chance);
    }

    private void syncAndRefreshLabels(Inventory inv, EditSession session) {
        for (int i = 0; i < 53; i++) {
            ItemStack current = inv.getItem(i);
            LootEntry entry = extractLootEntry(current);
            session.tempEntries.set(i, entry);
            if (entry != null) {
                inv.setItem(i, attachChanceDisplay(entry.item, entry.chance));
            }
        }
    }

    private ItemStack createButton(Material mat, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory topInv = event.getView().getTopInventory();

        if (topInv.getHolder() instanceof ItemsMenuHolder) {
            EditSession session = sessions.get(player.getUniqueId());
            if (session != null) {
                Bukkit.getScheduler().runTask(plugin, () -> syncAndRefreshLabels(topInv, session));
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory topInv = event.getView().getTopInventory();

        if (topInv.getHolder() instanceof MainMenuHolder(int chestId)) {
            event.setCancelled(true);
            if (event.getClickedInventory() != topInv) return;

            int slot = event.getSlot();
            if (slot == 11) {
                openItemsEditor(player, chestId);
            } else if (slot == 15) {
                player.closeInventory();
                waitingChatNumber.put(player.getUniqueId(), new NumberInputState(chestId, InputType.TIME));
                player.sendMessage(Component.text("Напишите в чат время (секунды, например 60, или минуты, например 2m):", NamedTextColor.YELLOW));
            } else if (slot == 20) {
                player.closeInventory();
                waitingChatNumber.put(player.getUniqueId(), new NumberInputState(chestId, InputType.MIN_ITEMS));
                player.sendMessage(Component.text("Напишите в чат МИНИМАЛЬНОЕ количество вещей (от 1 до 27):", NamedTextColor.YELLOW));
            } else if (slot == 24) {
                player.closeInventory();
                waitingChatNumber.put(player.getUniqueId(), new NumberInputState(chestId, InputType.MAX_ITEMS));
                player.sendMessage(Component.text("Напишите в чат МАКСИМАЛЬНОЕ количество вещей (от 1 до 27):", NamedTextColor.YELLOW));
            } else if (slot == 26) {
                EditSession session = sessions.remove(player.getUniqueId());
                if (session != null) {
                    LootEntry[] arrayToSave = session.tempEntries.toArray(LootEntry[]::new);
                    chestManager.saveAllData(chestId, arrayToSave, session.tempIntervalSeconds, session.tempMinItems, session.tempMaxItems);
                    player.closeInventory();
                    player.sendMessage(Component.text(
                            String.format("Сундук #%d сохранён! Интервал: %d сек., вещей: от %d до %d.",
                                    chestId, session.tempIntervalSeconds, session.tempMinItems, session.tempMaxItems),
                            NamedTextColor.GREEN
                    ));
                }
            }
            return;
        }

        if (topInv.getHolder() instanceof ItemsMenuHolder(int chestId)) {
            EditSession session = sessions.get(player.getUniqueId());
            if (session == null) return;

            if (event.getClickedInventory() == topInv) {
                int slot = event.getSlot();

                if (slot == 53) {
                    event.setCancelled(true);
                    syncAndRefreshLabels(topInv, session);
                    player.sendMessage(Component.text("Вещи запомнены! Нажмите на изумрудный блок для окончательного сохранения.", NamedTextColor.AQUA));
                    openMainEditor(player, chestId);
                    return;
                }

                if (event.getClick() == ClickType.RIGHT) {
                    ItemStack clicked = topInv.getItem(slot);
                    if (clicked != null && !clicked.getType().isAir()) {
                        event.setCancelled(true);
                        syncAndRefreshLabels(topInv, session);
                        waitingChatChance.put(player.getUniqueId(), new ChanceInputState(chestId, slot));
                        player.closeInventory();
                        player.sendMessage(Component.text("Напишите в чат шанс выпадения этого предмета от 1 до 100 (например: 20):", NamedTextColor.YELLOW));
                        return;
                    }
                }
            }

            if (event.getCurrentItem() != null && !event.getCurrentItem().getType().isAir()) {
                event.setCurrentItem(stripChanceDisplay(event.getCurrentItem()));
            }

            Bukkit.getScheduler().runTask(plugin, () -> syncAndRefreshLabels(topInv, session));
        }
    }

    @EventHandler
    public void onPlayerChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message()).trim().toLowerCase();

        if (waitingChatNumber.containsKey(uuid)) {
            event.setCancelled(true);
            NumberInputState state = waitingChatNumber.get(uuid);

            try {
                int value;
                if (state.type() == InputType.TIME) {
                    if (msg.endsWith("m") || msg.endsWith("м")) {
                        value = Integer.parseInt(msg.substring(0, msg.length() - 1).trim()) * 60;
                    } else if (msg.endsWith("s") || msg.endsWith("с")) {
                        value = Integer.parseInt(msg.substring(0, msg.length() - 1).trim());
                    } else {
                        value = Integer.parseInt(msg);
                    }
                    if (value < 1) throw new NumberFormatException();
                } else {
                    value = Integer.parseInt(msg);
                    if (value < 1 || value > 27) throw new NumberFormatException();
                }

                waitingChatNumber.remove(uuid);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    EditSession session = sessions.get(uuid);
                    if (session != null) {
                        if (state.type() == InputType.TIME) {
                            session.tempIntervalSeconds = value;
                            player.sendMessage(Component.text("Установлено время: " + value + " сек.", NamedTextColor.GREEN));
                        } else if (state.type() == InputType.MIN_ITEMS) {
                            session.tempMinItems = value;
                            if (session.tempMaxItems < value) session.tempMaxItems = value;
                            player.sendMessage(Component.text("Установлено мин. вещей: " + value + " шт.", NamedTextColor.GREEN));
                        } else if (state.type() == InputType.MAX_ITEMS) {
                            session.tempMaxItems = value;
                            if (session.tempMinItems > value) session.tempMinItems = value;
                            player.sendMessage(Component.text("Установлено макс. вещей: " + value + " шт.", NamedTextColor.GREEN));
                        }
                    }
                    openMainEditor(player, state.chestId());
                });
            } catch (NumberFormatException e) {
                if (state.type() == InputType.TIME) {
                    player.sendMessage(Component.text("Ошибка! Введите целое число секунд (например: 60):", NamedTextColor.RED));
                } else {
                    player.sendMessage(Component.text("Ошибка! Введите число от 1 до 27:", NamedTextColor.RED));
                }
            }
            return;
        }

        if (waitingChatChance.containsKey(uuid)) {
            event.setCancelled(true);
            ChanceInputState state = waitingChatChance.get(uuid);

            try {
                String cleanNum = msg.replace("%", "").trim();
                int chance = Integer.parseInt(cleanNum);
                if (chance < 1 || chance > 100) throw new NumberFormatException();

                waitingChatChance.remove(uuid);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    EditSession session = sessions.get(uuid);
                    if (session != null && session.tempEntries.get(state.slot()) != null) {
                        session.tempEntries.get(state.slot()).chance = chance;
                    }
                    player.sendMessage(Component.text("Шанс предмета установлен на " + chance + "%!", NamedTextColor.GREEN));
                    openItemsEditor(player, state.chestId());
                });
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("Ошибка! Введите число от 1 до 100 (например: 20):", NamedTextColor.RED));
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        waitingChatNumber.remove(uuid);
        waitingChatChance.remove(uuid);
        sessions.remove(uuid);
    }
}

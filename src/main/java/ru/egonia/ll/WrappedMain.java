package ru.egonia.ll;

import com.legendaryweapons.ability.BrainManager;
import com.legendaryweapons.ability.BubbleManager;
import com.legendaryweapons.ability.CalamityManager;
import com.legendaryweapons.command.LegendaryCommand;
import com.legendaryweapons.item.LegendaryItems;
import com.legendaryweapons.item.LegendaryType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class WrappedMain extends Main implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private LegendaryItems legendaryItems;
    private BubbleManager bubbleManager;
    private CalamityManager calamityManager;
    private BrainManager brainManager;
    private NewLegends newLegends;

    private static final class LegendsMenuHolder implements InventoryHolder {
        private final Map<Integer, String> slotIds = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public void onEnable() {
        super.onEnable();

        this.legendaryItems = new LegendaryItems(this);
        this.bubbleManager = new BubbleManager(this, this.legendaryItems);
        this.calamityManager = new CalamityManager(this, this.legendaryItems);
        this.brainManager = new BrainManager(this, this.legendaryItems);

        getServer().getPluginManager().registerEvents(this.bubbleManager, this);
        getServer().getPluginManager().registerEvents(this.brainManager, this);
        getServer().getPluginManager().registerEvents(this, this);

        this.bubbleManager.start();
        this.calamityManager.start();
        this.brainManager.start();

        PluginCommand lnew = getCommand("lnewweapon");
        if (lnew != null) {
            LegendaryCommand executor = new LegendaryCommand(this.legendaryItems);
            lnew.setExecutor(executor);
            lnew.setTabCompleter(executor);
        }

        this.newLegends = new NewLegends(this);
        this.newLegends.start();

        getLogger().info("llEgonia 1.3.0 успешно загружен (Paper 1.21.11)!");
    }

    @Override
    public void onDisable() {
        if (this.newLegends != null) {
            this.newLegends.shutdown();
        }
        if (this.bubbleManager != null) {
            this.bubbleManager.shutdown();
        }
        if (this.calamityManager != null) {
            this.calamityManager.shutdown();
        }
        if (this.brainManager != null) {
            this.brainManager.shutdown();
        }
        super.onDisable();
    }

    private void openLegendsMenu(Player player) {
        LegendsMenuHolder holder = new LegendsMenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 27,
                MM.deserialize("<dark_red><bold>★ Легендарки llEgonia ★</bold>").decoration(TextDecoration.ITALIC, false));
        holder.inventory = inv;

        // Тёмная рамка
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(Component.empty());
        pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, pane);
        }

        // Оригинальные легендарки
        placeButton(inv, holder, 10, "rage", Material.RED_DYE, "<dark_red><bold>Ярость</bold>",
                "<gray>Нажми, чтобы получить");
        placeButton(inv, holder, 11, "water", Material.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, "<dark_aqua><bold>Повелитель воды</bold>",
                "<gray>Нажми, чтобы получить");
        placeItem(inv, holder, 12, "bubble", this.legendaryItems.create(LegendaryType.BUBBLE));
        placeItem(inv, holder, 13, "calamity", this.legendaryItems.create(LegendaryType.CALAMITY));
        placeItem(inv, holder, 14, "brain", this.legendaryItems.create(LegendaryType.BRAIN));

        // Новые легендарки
        placeItem(inv, holder, 15, "monochrome", this.newLegends.createLegend("monochrome"));
        placeItem(inv, holder, 16, "thunder", this.newLegends.createLegend("thunder"));
        placeItem(inv, holder, 22, "pvepick", this.newLegends.createLegend("pvepick"));

        player.openInventory(inv);
    }

    private void placeButton(Inventory inv, LegendsMenuHolder holder, int slot, String id,
                             Material material, String name, String loreLine) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MM.deserialize(name).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(MM.deserialize(loreLine).decoration(TextDecoration.ITALIC, false)));
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        inv.setItem(slot, item);
        holder.slotIds.put(slot, id);
    }

    private void placeItem(Inventory inv, LegendsMenuHolder holder, int slot, String id, ItemStack item) {
        if (item == null) return;
        inv.setItem(slot, item);
        holder.slotIds.put(slot, id);
    }

    @EventHandler
    public void onLegendsMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LegendsMenuHolder holder)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission("egolegends.admin")) return;
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(holder.inventory)) return;

        String id = holder.slotIds.get(event.getSlot());
        if (id == null) return;

        Command llCmd = getCommand("ll");
        switch (id) {
            case "rage", "water" -> {
                if (llCmd != null) {
                    super.onCommand(player, llCmd, "ll", new String[]{"give", id});
                }
            }
            case "bubble" -> giveStack(player, this.legendaryItems.create(LegendaryType.BUBBLE), "Тянучий пузырь");
            case "calamity" -> giveStack(player, this.legendaryItems.create(LegendaryType.CALAMITY), "Бедствие");
            case "brain" -> giveStack(player, this.legendaryItems.create(LegendaryType.BRAIN), "Мозг");
            case "monochrome", "thunder", "pvepick" -> {
                ItemStack stack = this.newLegends.createLegend(id);
                if (stack != null) {
                    giveStack(player, stack, id);
                }
            }
        }
    }

    private void giveStack(Player player, ItemStack item, String name) {
        HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        overflow.values().forEach(it -> player.getWorld().dropItemNaturally(player.getLocation(), it));
        player.sendMessage(Component.text("Выдано: " + name, NamedTextColor.GREEN));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("ll")) {
            if ((args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("menu")))
                    && sender instanceof Player player) {
                if (!player.hasPermission("egolegends.admin")) {
                    player.sendMessage(Component.text("Нет прав.", NamedTextColor.RED));
                    return true;
                }
                openLegendsMenu(player);
                return true;
            }
            if (args.length >= 1) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("give") && args.length >= 2) {
                    String legId = args[1].toLowerCase(Locale.ROOT);
                    if (legId.equals("monochrome") || legId.equals("thunder") || legId.equals("pvepick")) {
                        return this.newLegends.handleLlSubcommand(sender, command, label, args);
                    }
                } else if (sub.equals("list")) {
                    boolean ok = super.onCommand(sender, command, label, args);
                    sender.sendMessage(Component.text("monochrome — Монохром (Белый краситель)", NamedTextColor.YELLOW));
                    sender.sendMessage(Component.text("thunder — Гром (Медный меч)", NamedTextColor.YELLOW));
                    sender.sendMessage(Component.text("pvepick — Пве кирка (Медная кирка)", NamedTextColor.YELLOW));
                    return ok;
                } else if (sub.equals("reload")) {
                    boolean ok = super.onCommand(sender, command, label, args);
                    if (this.newLegends != null) {
                        this.newLegends.handleLlSubcommand(sender, command, label, new String[]{"reload"});
                    }
                    return ok;
                }
            }
        }
        return super.onCommand(sender, command, label, args);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> base = super.onTabComplete(sender, command, alias, args);
        if (!command.getName().equalsIgnoreCase("ll") || !sender.hasPermission("egolegends.admin")) {
            return base;
        }
        if (args.length == 1) {
            List<String> out = new ArrayList<>(base == null ? List.of() : base);
            if ("menu".startsWith(args[0].toLowerCase(Locale.ROOT)) && !out.contains("menu")) {
                out.add("menu");
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            List<String> out = new ArrayList<>(base == null ? List.of() : base);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (String id : List.of("monochrome", "thunder", "pvepick")) {
                if (id.startsWith(prefix) && !out.contains(id)) {
                    out.add(id);
                }
            }
            return out;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            String legId = args[1].toLowerCase(Locale.ROOT);
            if (legId.equals("monochrome") || legId.equals("thunder") || legId.equals("pvepick")) {
                List<String> names = new ArrayList<>();
                String prefix = args[2].toLowerCase(Locale.ROOT);
                for (Player p : getServer().getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        names.add(p.getName());
                    }
                }
                return names;
            }
        }
        return base;
    }
}

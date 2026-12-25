package ru.egonia.ll;

import com.legendaryweapons.ability.BrainManager;
import com.legendaryweapons.ability.BubbleManager;
import com.legendaryweapons.ability.CalamityManager;
import com.legendaryweapons.command.LegendaryCommand;
import com.legendaryweapons.item.LegendaryItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class WrappedMain extends Main {

    private BubbleManager bubbleManager;
    private CalamityManager calamityManager;
    private BrainManager brainManager;
    private NewLegends newLegends;

    @Override
    public void onEnable() {
        // 1. Оригинальные легендарки ru.egonia.ll (rage, water)
        super.onEnable();

        // 2. Оригинальные легендарки com.legendaryweapons (bubble, calamity, brain)
        LegendaryItems items = new LegendaryItems(this);
        this.bubbleManager = new BubbleManager(this, items);
        this.calamityManager = new CalamityManager(this, items);
        this.brainManager = new BrainManager(this, items);

        getServer().getPluginManager().registerEvents(this.bubbleManager, this);
        getServer().getPluginManager().registerEvents(this.calamityManager, this);
        getServer().getPluginManager().registerEvents(this.brainManager, this);

        this.bubbleManager.start();
        this.calamityManager.start();
        this.brainManager.start();

        PluginCommand lnew = getCommand("lnewweapon");
        if (lnew != null) {
            LegendaryCommand executor = new LegendaryCommand(items);
            lnew.setExecutor(executor);
            lnew.setTabCompleter(executor);
        }

        // 3. Новые легендарки (monochrome, thunder, pvepick)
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("ll") && args.length >= 1) {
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
        return super.onCommand(sender, command, label, args);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> base = super.onTabComplete(sender, command, alias, args);
        if (!command.getName().equalsIgnoreCase("ll") || !sender.hasPermission("egolegends.admin")) {
            return base;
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

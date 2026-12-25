package ru.egonia.ll;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class NewLegends implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private NamespacedKey legendKey;

    // Cooldowns in epoch millis: key = uuid + ":" + abilityId
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    // Active Monochrome Shift+RMB heart states per owner UUID
    private final Map<UUID, HeartState> activeHearts = new ConcurrentHashMap<>();

    // Active PvE Pickaxe auto-smelt expiration per player UUID
    private final Map<UUID, Long> autoSmeltUntil = new ConcurrentHashMap<>();

    // Active screen shake expiration per player UUID
    private final Map<UUID, Long> shakeUntil = new ConcurrentHashMap<>();

    // Active grayscale expiration per player UUID
    private final Map<UUID, Long> grayscaleUntil = new ConcurrentHashMap<>();

    // Cached FurnaceRecipe results by input Material
    private final Map<Material, ItemStack> smeltCache = new EnumMap<>(Material.class);

    private final JavaPlugin plugin;
    private BukkitTask tickTask;
    private final Random random = new Random();

    public NewLegends(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class HeartState {
        final UUID ownerId;
        Location heartLocation;
        double beatPhase = 0.0;

        HeartState(UUID ownerId, Location heartLocation) {
            this.ownerId = ownerId;
            this.heartLocation = heartLocation;
        }
    }

    public void start() {
        legendKey = new NamespacedKey(plugin, "new_legend");
        buildSmeltCache();

        plugin.getServer().getPluginManager().registerEvents(this, plugin);


        // Main visual/effect loop (runs every 2 ticks)
        tickTask = new BukkitRunnable() {
            @Override
            public void run() {
                tickEffects();
            }
        }.runTaskTimer(plugin, 2L, 2L);

        plugin.getLogger().info("Модуль новых легендарок (Монохром, Гром, Пве кирка) загружен!");
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        // Clear infinite buffs from active hearts on disable
        for (UUID ownerId : new ArrayList<>(activeHearts.keySet())) {
            endHeartState(ownerId, false);
        }
        activeHearts.clear();
        autoSmeltUntil.clear();
        shakeUntil.clear();
        grayscaleUntil.clear();
    }

    private void buildSmeltCache() {
        smeltCache.clear();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe recipe = it.next();
            if (recipe instanceof FurnaceRecipe fr) {
                Material input = fr.getInputChoice().getItemStack().getType();
                if (input != Material.AIR) {
                    smeltCache.putIfAbsent(input, fr.getResult().clone());
                }
            }
        }
    }

    // ==================== ITEMS ====================

    public ItemStack createLegend(String id) {
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "monochrome" -> createMonochrome();
            case "thunder" -> createThunder();
            case "pvepick" -> createPvePick();
            default -> null;
        };
    }

    private ItemStack createMonochrome() {
        Material mat = resolveMaterial(plugin.getConfig().getString("monochrome.material", "WHITE_DYE"), Material.WHITE_DYE);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text("<white><bold>Монохром</bold>"));
        meta.lore(List.of(
                text("<dark_gray>★ Легендарный артефакт"),
                text("<gray>Выжигает цвет из мира и"),
                text("<gray>питается биением сердца."),
                text("<white>ПКМ <dark_gray>» <gray>Ч/Б экран (35с) + Слабость II (20с) <dark_gray>[КД 50с]"),
                text("<white>Shift + ПКМ <dark_gray>» <gray>Тряска (5с), Ч/Б (10с), Сердце и баффы"),
                text("<dark_red>Стрела в сердце <dark_gray>» <gray>Снимает баффы <dark_gray>[КД 60с]")
        ));
        meta.setEnchantmentGlintOverride(true);
        applyItemModel(meta, plugin.getConfig().getString("monochrome.item-model", ""));
        meta.getPersistentDataContainer().set(legendKey, PersistentDataType.STRING, "monochrome");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createThunder() {
        Material mat = resolveMaterial(plugin.getConfig().getString("thunder.material", "COPPER_SWORD"), Material.COPPER_SWORD);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text("<gold><bold>Гром</bold>"));
        meta.lore(List.of(
                text("<dark_gray>★ Легендарное оружие"),
                text("<gray>Медный клинок, притягивающий"),
                text("<gray>небесную бурю."),
                text("<yellow>ПКМ <dark_gray>» <gray>Молния в ближайшего (15 бл., 5.5 HP) <dark_gray>[КД 20с]"),
                text("<yellow>Shift + ПКМ <dark_gray>» <gray>Спешка IV (15с) <dark_gray>[КД 35с]")
        ));
        meta.setEnchantmentGlintOverride(true);
        applyItemModel(meta, plugin.getConfig().getString("thunder.item-model", ""));
        meta.getPersistentDataContainer().set(legendKey, PersistentDataType.STRING, "thunder");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPvePick() {
        Material mat = resolveMaterial(plugin.getConfig().getString("pvepick.material", "COPPER_PICKAXE"), Material.COPPER_PICKAXE);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text("<aqua><bold>Пве кирка</bold>"));
        meta.lore(List.of(
                text("<dark_gray>★ Легендарный инструмент"),
                text("<gray>Неразрушимая медная кирка"),
                text("<gray>для быстрой добычи руд."),
                text("<aqua>ПКМ <dark_gray>» <gray>Автопереплавка (2 мин) <dark_gray>[КД 20с]"),
                text("<aqua>Shift + ПКМ <dark_gray>» <gray>Спешка III и Реген II (2 мин) <dark_gray>[КД 2м 45с]")
        ));
        meta.setUnbreakable(plugin.getConfig().getBoolean("pvepick.unbreakable", true));
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        int eff = plugin.getConfig().getInt("pvepick.efficiency-level", 6);
        int fort = plugin.getConfig().getInt("pvepick.fortune-level", 3);
        meta.addEnchant(Enchantment.EFFICIENCY, eff, true);
        meta.addEnchant(Enchantment.FORTUNE, fort, true);
        applyItemModel(meta, plugin.getConfig().getString("pvepick.item-model", ""));
        meta.getPersistentDataContainer().set(legendKey, PersistentDataType.STRING, "pvepick");
        item.setItemMeta(meta);
        return item;
    }

    private String getLegendId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(legendKey, PersistentDataType.STRING);
    }

    private Material resolveMaterial(String name, Material fallback) {
        Material m = Material.matchMaterial(name);
        return (m != null && m.isItem()) ? m : fallback;
    }

    private void applyItemModel(ItemMeta meta, String model) {
        if (model != null && !model.isBlank()) {
            NamespacedKey key = NamespacedKey.fromString(model);
            if (key != null) {
                meta.setItemModel(key);
            }
        }
    }

    private Component text(String mini) {
        return MM.deserialize(mini).decoration(TextDecoration.ITALIC, false);
    }

    // ==================== INTERACTIONS ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        String id = getLegendId(player.getInventory().getItemInMainHand());
        if (id == null) return;

        boolean sneak = player.isSneaking();
        switch (id) {
            case "monochrome" -> {
                event.setCancelled(true);
                if (sneak) handleMonochromeShiftRmb(player);
                else handleMonochromeRmb(player);
            }
            case "thunder" -> {
                event.setCancelled(true);
                if (sneak) handleThunderShiftRmb(player);
                else handleThunderRmb(player);
            }
            case "pvepick" -> {
                // Allow normal mining; only trigger ability on right click
                event.setCancelled(true);
                if (sneak) handlePvePickShiftRmb(player);
                else handlePvePickRmb(player);
            }
        }
    }

    // --- MONOCHROME ---

    private void handleMonochromeRmb(Player user) {
        if (!checkCooldown(user, "mono_rmb")) return;

        int graySec = plugin.getConfig().getInt("monochrome.rmb.grayscale-seconds", 35);
        int weakLvl = plugin.getConfig().getInt("monochrome.rmb.weakness-level", 2);
        int weakSec = plugin.getConfig().getInt("monochrome.rmb.weakness-seconds", 20);
        int cdSec = plugin.getConfig().getInt("monochrome.rmb.cooldown-seconds", 50);

        long grayEnd = System.currentTimeMillis() + graySec * 1000L;
        String soundKey = plugin.getConfig().getString("monochrome.rmb.sound", "monochrome:tears_before_bedtime");
        float vol = (float) plugin.getConfig().getDouble("monochrome.rmb.sound-volume", 1.5);
        float pitch = (float) plugin.getConfig().getDouble("monochrome.rmb.sound-pitch", 1.0);
        String fallbackSound = plugin.getConfig().getString("monochrome.rmb.fallback-sound", "");
        boolean useDarkness = plugin.getConfig().getBoolean("monochrome.visual.use-darkness-fallback", true);

        for (Player target : Bukkit.getOnlinePlayers()) {
            grayscaleUntil.put(target.getUniqueId(), Math.max(grayscaleUntil.getOrDefault(target.getUniqueId(), 0L), grayEnd));
            target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, weakSec * 20, Math.max(0, weakLvl - 1), false, true, true));
            if (useDarkness) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, graySec * 20, 0, false, false, false));
            }
            if (soundKey != null && !soundKey.isBlank()) {
                target.playSound(target.getLocation(), soundKey, SoundCategory.MASTER, vol, pitch);
            }
            if (fallbackSound != null && !fallbackSound.isBlank()) {
                target.playSound(target.getLocation(), fallbackSound, SoundCategory.MASTER, vol, pitch);
            }
        }

        setCooldown(user, "mono_rmb", cdSec);
        user.sendActionBar(text("<white>Монохром активирован <gray>(Ч/Б " + graySec + "с, Слабость II " + weakSec + "с)"));
    }

    private void handleMonochromeShiftRmb(Player user) {
        if (activeHearts.containsKey(user.getUniqueId())) {
            user.sendActionBar(text("<red>Способность уже активна!"));
            return;
        }
        if (!checkCooldown(user, "mono_shift")) return;

        int shakeSec = plugin.getConfig().getInt("monochrome.shift-rmb.shake-seconds", 5);
        int graySec = plugin.getConfig().getInt("monochrome.shift-rmb.grayscale-seconds", 10);
        int strLvl = plugin.getConfig().getInt("monochrome.shift-rmb.strength-level", 2);
        int spdLvl = plugin.getConfig().getInt("monochrome.shift-rmb.speed-level", 2);
        int resLvl = plugin.getConfig().getInt("monochrome.shift-rmb.resistance-level", 3);
        boolean useDarkness = plugin.getConfig().getBoolean("monochrome.visual.use-darkness-fallback", true);

        long shakeEnd = System.currentTimeMillis() + shakeSec * 1000L;
        long grayEnd = System.currentTimeMillis() + graySec * 1000L;

        for (Player target : Bukkit.getOnlinePlayers()) {
            shakeUntil.put(target.getUniqueId(), Math.max(shakeUntil.getOrDefault(target.getUniqueId(), 0L), shakeEnd));
            grayscaleUntil.put(target.getUniqueId(), Math.max(grayscaleUntil.getOrDefault(target.getUniqueId(), 0L), grayEnd));
            if (useDarkness) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, graySec * 20, 0, false, false, false));
            }
        }

        // Infinite buffs while the heart lives
        user.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PotionEffect.INFINITE_DURATION, Math.max(0, strLvl - 1), false, true, true));
        user.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, Math.max(0, spdLvl - 1), false, true, true));
        user.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, Math.max(0, resLvl - 1), false, true, true));

        Location heartLoc = computeHeartLocation(user);
        activeHearts.put(user.getUniqueId(), new HeartState(user.getUniqueId(), heartLoc));
        user.sendActionBar(text("<dark_red>Сердце призвано! <gray>Защитите его от стрел."));
    }

    private Location computeHeartLocation(Player owner) {
        Vector dir = owner.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(1, 0, 0);
        dir.normalize();
        Vector right = dir.crossProduct(new Vector(0, 1, 0)).normalize();
        return owner.getLocation().clone().add(0, 1.9, 0).add(right.multiply(1.35));
    }

    private void endHeartState(UUID ownerId, boolean brokenByArrow) {
        HeartState removed = activeHearts.remove(ownerId);
        if (removed == null) return;

        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            owner.removePotionEffect(PotionEffectType.STRENGTH);
            owner.removePotionEffect(PotionEffectType.SPEED);
            owner.removePotionEffect(PotionEffectType.RESISTANCE);

            if (brokenByArrow) {
                int cd = plugin.getConfig().getInt("monochrome.shift-rmb.heart-break-cooldown-seconds", 60);
                setCooldown(owner, "mono_shift", cd);
                owner.sendActionBar(text("<red>Ваше сердце пронзили стрелой! <gray>КД: " + cd + "с"));
                owner.getWorld().playSound(removed.heartLocation, Sound.ENTITY_WITHER_BREAK_BLOCK, 1.5f, 0.7f);
                owner.getWorld().spawnParticle(Particle.EXPLOSION, removed.heartLocation, 3, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;
        if (activeHearts.isEmpty()) return;

        double hitRadius = plugin.getConfig().getDouble("monochrome.shift-rmb.heart-hit-radius", 1.1);
        Location arrowLoc = arrow.getLocation();

        for (HeartState state : new ArrayList<>(activeHearts.values())) {
            if (!state.heartLocation.getWorld().equals(arrowLoc.getWorld())) continue;
            if (state.heartLocation.distance(arrowLoc) <= hitRadius) {
                // Shooter can break the heart (avoid immediate self-accident if desired; here any arrow breaks it)
                endHeartState(state.ownerId, true);
                arrow.remove();
                break;
            }
        }
    }

    // --- THUNDER ---

    private void handleThunderRmb(Player user) {
        if (!checkCooldown(user, "thunder_rmb")) return;

        double radius = plugin.getConfig().getDouble("thunder.rmb.radius", 15.0);
        double damage = plugin.getConfig().getDouble("thunder.rmb.damage", 5.5);
        int cdSec = plugin.getConfig().getInt("thunder.rmb.cooldown-seconds", 20);

        Player nearest = null;
        double bestDistSq = radius * radius;
        for (Player candidate : user.getWorld().getPlayers()) {
            if (candidate.getUniqueId().equals(user.getUniqueId())) continue;
            if (candidate.getGameMode() == GameMode.SPECTATOR || candidate.getGameMode() == GameMode.CREATIVE) continue;
            double dSq = candidate.getLocation().distanceSquared(user.getLocation());
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                nearest = candidate;
            }
        }

        if (nearest == null) {
            user.sendActionBar(text("<yellow>В радиусе " + (int) radius + " блоков нет игроков."));
            return;
        }

        user.getWorld().strikeLightningEffect(nearest.getLocation());
        nearest.damage(damage, user);
        setCooldown(user, "thunder_rmb", cdSec);
        user.sendActionBar(text("<gold>Молния поразила <white>" + nearest.getName() + " <gray>(" + damage + " HP)"));
    }

    private void handleThunderShiftRmb(Player user) {
        if (!checkCooldown(user, "thunder_shift")) return;

        int hasteLvl = plugin.getConfig().getInt("thunder.shift-rmb.haste-level", 4);
        int hasteSec = plugin.getConfig().getInt("thunder.shift-rmb.haste-seconds", 15);
        int cdSec = plugin.getConfig().getInt("thunder.shift-rmb.cooldown-seconds", 35);

        user.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, hasteSec * 20, Math.max(0, hasteLvl - 1), false, true, true));
        user.getWorld().playSound(user.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.6f);
        user.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, user.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.15);

        setCooldown(user, "thunder_shift", cdSec);
        user.sendActionBar(text("<yellow>Спешка IV <gray>на " + hasteSec + "с"));
    }

    // --- PVE PICKAXE ---

    private void handlePvePickRmb(Player user) {
        if (!checkCooldown(user, "pve_rmb")) return;

        int smeltSec = plugin.getConfig().getInt("pvepick.rmb.autosmelt-seconds", 120);
        int cdSec = plugin.getConfig().getInt("pvepick.rmb.cooldown-seconds", 20);

        autoSmeltUntil.put(user.getUniqueId(), System.currentTimeMillis() + smeltSec * 1000L);
        user.getWorld().playSound(user.getLocation(), Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 1.2f, 1.1f);
        user.getWorld().spawnParticle(Particle.FLAME, user.getLocation().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.05);

        setCooldown(user, "pve_rmb", cdSec);
        user.sendActionBar(text("<aqua>Автопереплавка <gray>активна на " + smeltSec + "с"));
    }

    private void handlePvePickShiftRmb(Player user) {
        if (!checkCooldown(user, "pve_shift")) return;

        int hasteLvl = plugin.getConfig().getInt("pvepick.shift-rmb.haste-level", 3);
        int hasteSec = plugin.getConfig().getInt("pvepick.shift-rmb.haste-seconds", 120);
        int regenLvl = plugin.getConfig().getInt("pvepick.shift-rmb.regeneration-level", 2);
        int regenSec = plugin.getConfig().getInt("pvepick.shift-rmb.regeneration-seconds", 120);
        int cdSec = plugin.getConfig().getInt("pvepick.shift-rmb.cooldown-seconds", 165);

        user.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, hasteSec * 20, Math.max(0, hasteLvl - 1), false, true, true));
        user.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, regenSec * 20, Math.max(0, regenLvl - 1), false, true, true));
        user.getWorld().playSound(user.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.3f);

        setCooldown(user, "pve_shift", cdSec);
        user.sendActionBar(text("<aqua>Спешка III + Регенерация II <gray>на 2 мин"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        long until = autoSmeltUntil.getOrDefault(player.getUniqueId(), 0L);
        if (until <= System.currentTimeMillis()) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        if (!"pvepick".equals(getLegendId(tool))) return;

        Collection<ItemStack> drops = event.getBlock().getDrops(tool, player);
        if (drops.isEmpty()) return;

        boolean smeltedAny = false;
        List<ItemStack> finalDrops = new ArrayList<>();
        for (ItemStack drop : drops) {
            ItemStack smelted = smeltCache.get(drop.getType());
            if (smelted != null) {
                ItemStack copy = smelted.clone();
                copy.setAmount(drop.getAmount());
                finalDrops.add(copy);
                smeltedAny = true;
            } else {
                finalDrops.add(drop);
            }
        }

        if (smeltedAny) {
            event.setDropItems(false);
            Location dropLoc = event.getBlock().getLocation().add(0.5, 0.5, 0.5);
            for (ItemStack out : finalDrops) {
                event.getBlock().getWorld().dropItemNaturally(dropLoc, out);
            }
            event.getBlock().getWorld().spawnParticle(Particle.FLAME, dropLoc, 6, 0.2, 0.2, 0.2, 0.02);
        }
    }

    // ==================== TICK LOOP ====================

    private void tickEffects() {
        long now = System.currentTimeMillis();

        // 1. Monochrome hearts & owner aura particles
        Particle.DustOptions redDust = new Particle.DustOptions(Color.fromRGB(220, 20, 40), 1.15f);
        Particle.DustOptions whiteDust = new Particle.DustOptions(Color.fromRGB(245, 245, 245), 1.0f);
        Particle.DustOptions darkDust = new Particle.DustOptions(Color.fromRGB(25, 25, 25), 1.1f);

        for (HeartState state : new ArrayList<>(activeHearts.values())) {
            Player owner = Bukkit.getPlayer(state.ownerId);
            if (owner == null || !owner.isOnline() || owner.isDead()) {
                endHeartState(state.ownerId, false);
                continue;
            }

            // Follow owner smoothly beside them
            state.heartLocation = computeHeartLocation(owner);
            state.beatPhase += 0.35;
            double scale = 0.042 * (1.0 + 0.16 * Math.sin(state.beatPhase));

            // Draw parametric 2D human-style heart oriented toward viewer
            World world = owner.getWorld();
            Vector dir = owner.getLocation().getDirection().setY(0);
            if (dir.lengthSquared() < 1e-4) dir = new Vector(1, 0, 0);
            dir.normalize();
            Vector right = dir.clone().crossProduct(new Vector(0, 1, 0)).normalize();

            for (double t = 0; t < Math.PI * 2; t += 0.35) {
                double hx = 16.0 * Math.pow(Math.sin(t), 3) * scale;
                double hy = (13.0 * Math.cos(t) - 5.0 * Math.cos(2 * t) - 2.0 * Math.cos(3 * t) - Math.cos(4 * t)) * scale;
                Location pt = state.heartLocation.clone().add(right.clone().multiply(hx)).add(0, hy, 0);
                world.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, redDust);
            }

            // Dense monochrome particles around owner
            Location center = owner.getLocation().add(0, 1.0, 0);
            world.spawnParticle(Particle.DUST, center, 10, 0.7, 0.9, 0.7, 0, whiteDust);
            world.spawnParticle(Particle.DUST, center, 10, 0.7, 0.9, 0.7, 0, darkDust);
            world.spawnParticle(Particle.ASH, center, 8, 1.1, 1.1, 1.1, 0.01);
        }

        // 2. Screen shake via subtle camera jitter
        for (UUID uuid : new ArrayList<>(shakeUntil.keySet())) {
            if (shakeUntil.get(uuid) <= now) {
                shakeUntil.remove(uuid);
                continue;
            }
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                Location loc = p.getLocation();
                float yawJitter = (random.nextFloat() - 0.5f) * 8.0f;
                float pitchJitter = (random.nextFloat() - 0.5f) * 6.0f;
                loc.setYaw(loc.getYaw() + yawJitter);
                loc.setPitch(Math.max(-90f, Math.min(90f, loc.getPitch() + pitchJitter)));
                p.teleport(loc);
            }
        }

        // 3. Grayscale visual indicator cleanup / optional resource-pack title char
        String titleChar = plugin.getConfig().getString("monochrome.visual.grayscale-title-char", "");
        for (UUID uuid : new ArrayList<>(grayscaleUntil.keySet())) {
            if (grayscaleUntil.get(uuid) <= now) {
                grayscaleUntil.remove(uuid);
                continue;
            }
            if (titleChar != null && !titleChar.isEmpty()) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    p.sendActionBar(Component.text(titleChar));
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        endHeartState(id, false);
        shakeUntil.remove(id);
        grayscaleUntil.remove(id);
        autoSmeltUntil.remove(id);
    }

    // ==================== COOLDOWNS ====================

    private boolean checkCooldown(Player player, String key) {
        String full = player.getUniqueId() + ":" + key;
        long expire = cooldowns.getOrDefault(full, 0L);
        long now = System.currentTimeMillis();
        if (expire > now) {
            long left = (expire - now + 999L) / 1000L;
            player.sendActionBar(text("<red>Перезарядка: <white>" + left + "с"));
            return false;
        }
        return true;
    }

    private void setCooldown(Player player, String key, int seconds) {
        cooldowns.put(player.getUniqueId() + ":" + key, System.currentTimeMillis() + seconds * 1000L);
    }

    // ==================== COMMAND ====================

    public boolean handleLlSubcommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("egolegends.admin")) {
            sender.sendMessage(text("<red>Нет прав."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(text("<yellow>monochrome <gray>— Монохром (Белый краситель)"));
            sender.sendMessage(text("<yellow>thunder <gray>— Гром (Медный меч)"));
            sender.sendMessage(text("<yellow>pvepick <gray>— Пве кирка (Медная кирка)"));
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            buildSmeltCache();
            sender.sendMessage(text("<green>Конфиг перезагружен."));
            return true;
        }
        if (args[0].equalsIgnoreCase("give") && args.length >= 2) {
            String legId = args[1].toLowerCase(Locale.ROOT);
            ItemStack item = createLegend(legId);
            if (item == null) {
                sender.sendMessage(text("<red>Неизвестная легендарка: " + legId));
                return true;
            }
            Player target;
            if (args.length >= 3) {
                target = Bukkit.getPlayerExact(args[2]);
                if (target == null) {
                    sender.sendMessage(text("<red>Игрок не найден."));
                    return true;
                }
            } else if (sender instanceof Player p) {
                target = p;
            } else {
                sender.sendMessage(text("<red>Укажите ник игрока."));
                return true;
            }
            HashMap<Integer, ItemStack> overflow = target.getInventory().addItem(item);
            overflow.values().forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
            sender.sendMessage(text("<green>Выдано: <white>" + legId + " <gray>→ " + target.getName()));
            return true;
        }
        sender.sendMessage(text("<gray>Использование: /ll <give <monochrome|thunder|pvepick> [игрок] | list | reload>"));
        return true;
    }

    public List<String> getIds() {
        return List.of("monochrome", "thunder", "pvepick");
    }

    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("egolegends.admin")) return List.of();
        if (args.length == 1) {
            return filter(List.of("give", "list", "reload"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            return filter(List.of("monochrome", "thunder", "pvepick"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
            return filter(names, args[2]);
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : options) {
            if (s.toLowerCase(Locale.ROOT).startsWith(low)) out.add(s);
        }
        return out;
    }
}

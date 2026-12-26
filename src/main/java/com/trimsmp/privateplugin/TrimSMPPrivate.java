package com.trimsmp.privateplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class TrimSMPPrivate extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, String> selectedUltimate = new ConcurrentHashMap<>();
    private final Map<UUID, Map<PotionEffectType, Integer>> managedEffects = new ConcurrentHashMap<>();
    private final Set<String> trimIds = new LinkedHashSet<>(List.of(
        "sentry","dune","coast","wild","ward","eye","vex","tide","snout",
        "rib","spire","wayfinder","shaper","raiser","host","silence","bolt","flow"
    ));
    private BukkitTask refreshTask;
    private NamespacedKey guiKey;

    @Override public void onEnable() {
        saveDefaultConfig();
        guiKey = new NamespacedKey(this, "trim_gui_item");
        for (String command : List.of("trim","trimlock","trimunlock","trimunlockrandom")) {
            PluginCommand c = getCommand(command);
            if (c != null) { c.setExecutor(this); c.setTabCompleter(this); }
        }
        getServer().getPluginManager().registerEvents(this, this);
        refreshTask = Bukkit.getScheduler().runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(this::refreshPassives), 1L, 10L);
        getLogger().info("Trim S&P Private enabled. Registered all 18 vanilla trim patterns.");
    }

    @Override public void onDisable() {
        if (refreshTask != null) refreshTask.cancel();
        Bukkit.getOnlinePlayers().forEach(this::clearPluginEffects);
    }

    private Component mm(String text) { return MM.deserialize(text); }
    private void tell(CommandSender sender, String text) { sender.sendMessage(mm(text)); }
    private String pretty(String id) { return Arrays.stream(id.split("_")).map(s -> Character.toUpperCase(s.charAt(0))+s.substring(1)).reduce((a,b)->a+" "+b).orElse(id); }

    private String getTrim(ItemStack item) {
        if (item == null || item.getType().isAir() || !(item.getItemMeta() instanceof ArmorMeta meta)) return null;
        ArmorTrim trim = meta.getTrim();
        if (trim == null) return null;
        String id = trim.getPattern().getKey().getKey().toLowerCase(Locale.ROOT);
        return trimIds.contains(id) ? id : null;
    }

    private Map<String,Integer> equipped(Player player) {
        Map<String,Integer> result = new HashMap<>();
        for (ItemStack item : player.getInventory().getArmorContents()) {
            String id = getTrim(item);
            if (id != null) result.merge(id, 1, Integer::sum);
        }
        return result;
    }

    private boolean locked(String id) {
        return getConfig().getStringList("locked-trims").stream().anyMatch(s -> s.equalsIgnoreCase(id));
    }

    private int tier(Player p, String id) { return equipped(p).getOrDefault(id, 0); }

    private void clearPluginEffects(Player p) {
        Map<PotionEffectType, Integer> previous = managedEffects.remove(p.getUniqueId());
        if (previous == null) return;
        previous.forEach((type, amplifier) -> {
            PotionEffect current = p.getPotionEffect(type);
            // Only remove the short-lived effect instance that this plugin managed.
            if (current != null && current.getAmplifier() == amplifier && current.getDuration() <= 60) {
                p.removePotionEffect(type);
            }
        });
    }

    private static final List<PotionEffectType> ALL_MANAGED_EFFECTS = List.of(
        PotionEffectType.DOLPHINS_GRACE, PotionEffectType.WATER_BREATHING, PotionEffectType.SPEED,
        PotionEffectType.FIRE_RESISTANCE, PotionEffectType.NIGHT_VISION, PotionEffectType.HASTE,
        PotionEffectType.JUMP_BOOST, PotionEffectType.SLOW_FALLING, PotionEffectType.REGENERATION,
        PotionEffectType.RESISTANCE, PotionEffectType.ABSORPTION, PotionEffectType.LUCK,
        PotionEffectType.INVISIBILITY, PotionEffectType.CONDUIT_POWER, PotionEffectType.STRENGTH,
        PotionEffectType.GLOWING
    );

    private void effect(Player p, PotionEffectType type, int amplifier) {
        int amp = Math.max(0, amplifier);
        PotionEffect current = p.getPotionEffect(type);
        if (current != null && current.getAmplifier() > amp && current.getDuration() > 60) return;
        p.addPotionEffect(new PotionEffect(type, 60, amp, true, false, true));
        managedEffects.computeIfAbsent(p.getUniqueId(), k -> new ConcurrentHashMap<>()).put(type, amp);
    }

    private void refreshPassives(Player p) {
        clearPluginEffects(p);
        for (var entry : equipped(p).entrySet()) {
            String id = entry.getKey();
            int tier = entry.getValue();
            if (locked(id)) continue;
            applyPassive(p, id, tier);
        }
    }

    // Each trim has one themed passive progression. Tier upgrades are cumulative.
    private void applyPassive(Player p, String id, int tier) {
        switch (id) {
            case "coast" -> { effect(p, PotionEffectType.DOLPHINS_GRACE, 0); if(tier>=2) effect(p,PotionEffectType.SPEED,0); if(tier>=3) effect(p,PotionEffectType.WATER_BREATHING,0); if(tier>=4) effect(p,PotionEffectType.DOLPHINS_GRACE,1); }
            case "rib" -> { effect(p,PotionEffectType.FIRE_RESISTANCE,0); if(tier>=2) effect(p,PotionEffectType.NIGHT_VISION,0); if(tier>=3) effect(p,PotionEffectType.RESISTANCE,0); if(tier>=4) effect(p,PotionEffectType.FIRE_RESISTANCE,1); }
            case "sentry" -> { effect(p,PotionEffectType.HASTE,0); if(tier>=2) effect(p,PotionEffectType.SPEED,0); if(tier>=3) effect(p,PotionEffectType.STRENGTH,0); if(tier>=4) effect(p,PotionEffectType.HASTE,1); }
            case "dune" -> { effect(p,PotionEffectType.JUMP_BOOST,0); if(tier>=2) effect(p,PotionEffectType.SLOW_FALLING,0); if(tier>=3) effect(p,PotionEffectType.SPEED,0); if(tier>=4) effect(p,PotionEffectType.JUMP_BOOST,1); }
            case "wild" -> { effect(p,PotionEffectType.SPEED,0); if(tier>=2) effect(p,PotionEffectType.JUMP_BOOST,0); if(tier>=3) effect(p,PotionEffectType.REGENERATION,0); if(tier>=4) effect(p,PotionEffectType.SPEED,1); }
            case "ward" -> { effect(p,PotionEffectType.RESISTANCE,0); if(tier>=2) effect(p,PotionEffectType.ABSORPTION,0); if(tier>=3) effect(p,PotionEffectType.REGENERATION,0); if(tier>=4) effect(p,PotionEffectType.RESISTANCE,1); }
            case "eye" -> { effect(p,PotionEffectType.NIGHT_VISION,0); if(tier>=2) effect(p,PotionEffectType.LUCK,0); if(tier>=3) effect(p,PotionEffectType.SLOW_FALLING,0); if(tier>=4) effect(p,PotionEffectType.LUCK,1); }
            case "vex" -> { effect(p,PotionEffectType.SPEED,0); if(tier>=2) effect(p,PotionEffectType.INVISIBILITY,0); if(tier>=3) effect(p,PotionEffectType.SLOW_FALLING,0); if(tier>=4) effect(p,PotionEffectType.SPEED,1); }
            case "tide" -> { effect(p,PotionEffectType.WATER_BREATHING,0); if(tier>=2) effect(p,PotionEffectType.DOLPHINS_GRACE,0); if(tier>=3) effect(p,PotionEffectType.CONDUIT_POWER,0); if(tier>=4) effect(p,PotionEffectType.DOLPHINS_GRACE,1); }
            case "snout" -> { effect(p,PotionEffectType.FIRE_RESISTANCE,0); if(tier>=2) effect(p,PotionEffectType.STRENGTH,0); if(tier>=3) effect(p,PotionEffectType.HASTE,0); if(tier>=4) effect(p,PotionEffectType.STRENGTH,1); }
            case "spire" -> { effect(p,PotionEffectType.SLOW_FALLING,0); if(tier>=2) effect(p,PotionEffectType.JUMP_BOOST,0); if(tier>=3) effect(p,PotionEffectType.SPEED,0); if(tier>=4) effect(p,PotionEffectType.JUMP_BOOST,1); }
            case "wayfinder" -> { effect(p,PotionEffectType.SPEED,0); if(tier>=2) effect(p,PotionEffectType.NIGHT_VISION,0); if(tier>=3) effect(p,PotionEffectType.LUCK,0); if(tier>=4) effect(p,PotionEffectType.SPEED,1); }
            case "shaper" -> { effect(p,PotionEffectType.HASTE,0); if(tier>=2) effect(p,PotionEffectType.RESISTANCE,0); if(tier>=3) effect(p,PotionEffectType.REGENERATION,0); if(tier>=4) effect(p,PotionEffectType.HASTE,1); }
            case "raiser" -> { effect(p,PotionEffectType.JUMP_BOOST,0); if(tier>=2) effect(p,PotionEffectType.STRENGTH,0); if(tier>=3) effect(p,PotionEffectType.SPEED,0); if(tier>=4) effect(p,PotionEffectType.JUMP_BOOST,1); }
            case "host" -> { effect(p,PotionEffectType.REGENERATION,0); if(tier>=2) effect(p,PotionEffectType.ABSORPTION,0); if(tier>=3) effect(p,PotionEffectType.RESISTANCE,0); if(tier>=4) effect(p,PotionEffectType.REGENERATION,1); }
            case "silence" -> { effect(p,PotionEffectType.INVISIBILITY,0); if(tier>=2) effect(p,PotionEffectType.RESISTANCE,0); if(tier>=3) effect(p,PotionEffectType.NIGHT_VISION,0); if(tier>=4) effect(p,PotionEffectType.INVISIBILITY,1); }
            case "bolt" -> { effect(p,PotionEffectType.SPEED,0); if(tier>=2) effect(p,PotionEffectType.HASTE,0); if(tier>=3) effect(p,PotionEffectType.STRENGTH,0); if(tier>=4) effect(p,PotionEffectType.SPEED,1); }
            case "flow" -> { effect(p,PotionEffectType.DOLPHINS_GRACE,0); if(tier>=2) effect(p,PotionEffectType.SPEED,0); if(tier>=3) effect(p,PotionEffectType.JUMP_BOOST,0); if(tier>=4) effect(p,PotionEffectType.DOLPHINS_GRACE,1); }
        }
    }

    private String description(String id) {
        return switch(id) {
            case "coast" -> "Permanent Dolphin's Grace; improves swimming at higher tiers.";
            case "rib" -> "Permanent Fire Resistance; gains lava-related protection.";
            case "sentry" -> "Mining speed and combat readiness improve with each tier.";
            case "dune" -> "A mobility passive built around jumping and safe falling.";
            case "wild" -> "Nature-inspired speed, agility and recovery.";
            case "ward" -> "Defensive protection that strengthens with each tier.";
            case "eye" -> "Enhanced vision, fortune and safe movement.";
            case "vex" -> "Ethereal agility and stealth.";
            case "tide" -> "Underwater breathing and ocean mobility.";
            case "snout" -> "Fire-hardened strength and mining power.";
            case "spire" -> "Vertical mobility and controlled falling.";
            case "wayfinder" -> "Exploration, navigation and movement.";
            case "shaper" -> "Crafting strength, endurance and recovery.";
            case "raiser" -> "Powerful leaps and physical strength.";
            case "host" -> "Protection and regeneration for the wearer.";
            case "silence" -> "Stealth, protection and dark vision.";
            case "bolt" -> "Fast movement and powerful strikes.";
            case "flow" -> "Fluid movement on land and underwater.";
            default -> "Unique passive progression.";
        };
    }

    private String ultimateName(String id) { return switch(id) {
        case "coast" -> "Tidal Surge"; case "rib" -> "Inferno Heart"; case "sentry" -> "Siege Focus";
        case "dune" -> "Desert Wind"; case "wild" -> "Wild Instinct"; case "ward" -> "Warden's Guard";
        case "eye" -> "Far Sight"; case "vex" -> "Phantom Step"; case "tide" -> "Ocean's Favor";
        case "snout" -> "Hoglin Fury"; case "spire" -> "Skyfall"; case "wayfinder" -> "Pathfinder";
        case "shaper" -> "Master Crafter"; case "raiser" -> "High Riser"; case "host" -> "Guardian's Welcome";
        case "silence" -> "Silent Passage"; case "bolt" -> "Lightning Rush"; default -> "Flow State";
    }; }

    private void castUltimate(Player p, String id) {
        if (tier(p,id) < 4 || locked(id)) { tell(p,"<red>You need four unlocked matching "+pretty(id)+" armor pieces (Tier 4)."); return; }
        long now = System.currentTimeMillis();
        long cd = getConfig().getLong("ultimate-cooldown-seconds",90)*1000L;
        long ready = cooldowns.getOrDefault(p.getUniqueId(),Map.of()).getOrDefault(id,0L);
        if (now < ready) { tell(p,"<red>Ultimate cooldown: "+((ready-now+999)/1000)+"s."); return; }
        cooldowns.computeIfAbsent(p.getUniqueId(),k->new ConcurrentHashMap<>()).put(id,now+cd);
        // Each trim has a distinct ultimate effect; all are command-only.
        switch(id) {
            case "coast" -> { burst(p,PotionEffectType.DOLPHINS_GRACE,2,14); burst(p,PotionEffectType.WATER_BREATHING,0,14); p.setVelocity(p.getLocation().getDirection().multiply(1.35).setY(0.35)); }
            case "rib" -> { burst(p,PotionEffectType.FIRE_RESISTANCE,0,18); burst(p,PotionEffectType.RESISTANCE,1,10); p.getWorld().spawnParticle(Particle.FLAME,p.getLocation().add(0,1,0),70,1.2,0.8,1.2,0.03); }
            case "sentry" -> { burst(p,PotionEffectType.HASTE,3,16); burst(p,PotionEffectType.STRENGTH,1,10); burst(p,PotionEffectType.RESISTANCE,0,10); }
            case "dune" -> { burst(p,PotionEffectType.JUMP_BOOST,4,8); burst(p,PotionEffectType.SLOW_FALLING,0,14); p.setVelocity(p.getVelocity().setY(1.15)); }
            case "wild" -> { burst(p,PotionEffectType.SPEED,2,14); burst(p,PotionEffectType.REGENERATION,1,8); burst(p,PotionEffectType.JUMP_BOOST,1,10); }
            case "ward" -> { burst(p,PotionEffectType.RESISTANCE,2,12); burst(p,PotionEffectType.ABSORPTION,2,12); }
            case "eye" -> { burst(p,PotionEffectType.NIGHT_VISION,0,30); burst(p,PotionEffectType.GLOWING,0,12); burst(p,PotionEffectType.LUCK,2,20); }
            case "vex" -> { burst(p,PotionEffectType.INVISIBILITY,0,12); burst(p,PotionEffectType.SPEED,2,12); burst(p,PotionEffectType.SLOW_FALLING,0,12); }
            case "tide" -> { burst(p,PotionEffectType.CONDUIT_POWER,1,18); burst(p,PotionEffectType.DOLPHINS_GRACE,2,18); burst(p,PotionEffectType.WATER_BREATHING,0,18); }
            case "snout" -> { burst(p,PotionEffectType.STRENGTH,2,10); burst(p,PotionEffectType.FIRE_RESISTANCE,0,14); burst(p,PotionEffectType.HASTE,1,10); }
            case "spire" -> { burst(p,PotionEffectType.SLOW_FALLING,0,20); burst(p,PotionEffectType.JUMP_BOOST,3,12); p.setVelocity(p.getVelocity().setY(1.0)); }
            case "wayfinder" -> { burst(p,PotionEffectType.SPEED,2,18); burst(p,PotionEffectType.NIGHT_VISION,0,18); burst(p,PotionEffectType.LUCK,1,18); }
            case "shaper" -> { burst(p,PotionEffectType.HASTE,3,14); burst(p,PotionEffectType.RESISTANCE,1,12); burst(p,PotionEffectType.REGENERATION,0,12); }
            case "raiser" -> { burst(p,PotionEffectType.JUMP_BOOST,4,10); burst(p,PotionEffectType.STRENGTH,1,10); burst(p,PotionEffectType.SLOW_FALLING,0,12); }
            case "host" -> { burst(p,PotionEffectType.REGENERATION,2,12); burst(p,PotionEffectType.ABSORPTION,2,14); burst(p,PotionEffectType.RESISTANCE,1,10); }
            case "silence" -> { burst(p,PotionEffectType.INVISIBILITY,0,14); burst(p,PotionEffectType.NIGHT_VISION,0,14); p.getWorld().spawnParticle(Particle.SCULK_SOUL,p.getLocation().add(0,1,0),55,0.8,0.8,0.8,0.02); }
            case "bolt" -> { burst(p,PotionEffectType.SPEED,3,8); burst(p,PotionEffectType.STRENGTH,1,8); p.setVelocity(p.getLocation().getDirection().multiply(1.7).setY(0.25)); }
            case "flow" -> { burst(p,PotionEffectType.DOLPHINS_GRACE,2,12); burst(p,PotionEffectType.SPEED,2,12); burst(p,PotionEffectType.JUMP_BOOST,2,12); }
        }
        p.getWorld().spawnParticle(Particle.PORTAL,p.getLocation().add(0,1,0),45,0.7,0.8,0.7,0.1);
        p.getWorld().playSound(p.getLocation(),Sound.ENTITY_EVOKER_CAST_SPELL,1f,1.1f);
        tell(p,"<light_purple><bold>"+ultimateName(id)+"</bold> <gray>activated!");
    }

    private void burst(Player p, PotionEffectType type, int amp, int seconds) {
        p.addPotionEffect(new PotionEffect(type,seconds*20,amp,true,true,true));
    }

    private void openGui(Player p) {
        Inventory inv = Bukkit.createInventory(null,54,mm(getConfig().getString("gui-title", "<dark_purple><bold>Trim S&P Private") + " <gray>• <aqua>18 Trims"));
        int[] slots = {10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31};
        int i=0;
        for (String id : trimIds) {
            int t=tier(p,id);
            boolean isLocked=locked(id);
            // Use the real vanilla Smithing Template item for this trim.
            // Bukkit/Paper names these materials <TRIM>_ARMOR_TRIM_SMITHING_TEMPLATE.
            Material icon = Material.matchMaterial(id.toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
            if (icon == null) {
                getLogger().warning("Missing Smithing Template material for trim: " + id);
                icon = Material.BARRIER; // visible fallback rather than a misleading unrelated item
            }
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(mm("<aqua><bold>"+pretty(id)+" Armor Trim"));
            List<Component> lore=new ArrayList<>();
            lore.add(mm("<gray>Vanilla Smithing Template"));
            lore.add(mm("<gray>Applies to: <blue>Armor"));
            lore.add(mm("<gray>Ingredients: <blue>Ingots & Crystals"));
            lore.add(mm("<gold><bold>"+rarity(id)+"</bold>"));
            lore.add(mm("<gray>"+description(id)));
            lore.add(mm("<gold><bold>Evolution Progression:"));
            lore.add(mm("<aqua>Tier 1: <gray>"+tierLine(id,1)));
            lore.add(mm("<aqua>Tier 2: <gray>"+tierLine(id,2)));
            lore.add(mm("<aqua>Tier 3: <gray>"+tierLine(id,3)));
            lore.add(mm("<aqua>Tier 4: <gray>"+tierLine(id,4)));
            lore.add(mm("<light_purple>» Ultimate: <white>"+ultimateName(id)));
            lore.add(mm("<gray>"+ultimateDescription(id)));
            int pieces = equipped(p).getOrDefault(id, 0);
            lore.add(mm("<gray>Currently equipped: <aqua>"+pieces+"/4 matching pieces"));
            lore.add(mm("<gray>Current tier: "+tierColor(t)+"Tier "+t+"/4"));
            lore.add(mm(isLocked?"<red>Locked":"<green>Unlocked"));
            lore.add(mm("<gray>Ultimate cooldown: <white>"+getConfig().getLong("ultimate-cooldown-seconds",90)+" seconds"));
            lore.add(mm(t>=4&&!isLocked?"<green>Ultimate available: /trim ultimate "+id:"<dark_gray>Ultimate locked until Tier 4"));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(guiKey,PersistentDataType.STRING,id);
            item.setItemMeta(meta);
            inv.setItem(slots[i++],item);
        }
        ItemStack filler=new ItemStack(Material.PURPLE_STAINED_GLASS_PANE);
        ItemMeta fm=filler.getItemMeta(); fm.displayName(Component.text(" ")); filler.setItemMeta(fm);
        for(int s=0;s<54;s++) if(inv.getItem(s)==null) inv.setItem(s,filler);
        p.openInventory(inv);
    }

    private String tierColor(int tier) {
        return switch (tier) { case 1 -> "<green>"; case 2 -> "<aqua>"; case 3 -> "<light_purple>"; case 4 -> "<gold>"; default -> "<dark_gray>"; };
    }

    private String rarity(String id) {
        return switch(id) {
            case "sentry","dune","coast","wild" -> "COMMON";
            case "ward","eye","vex","tide" -> "UNCOMMON";
            case "snout","rib","spire","wayfinder","shaper","raiser" -> "RARE";
            default -> "EPIC";
        };
    }

    private String tierLine(String id,int t) {
        Map<String, String[]> lines = Map.ofEntries(
            Map.entry("coast", new String[]{"Permanent Dolphin's Grace I", "Dolphin's Grace + Speed I", "Previous upgrades + Water Breathing", "Maximum aquatic passive; ultimate unlocked"}),
            Map.entry("rib", new String[]{"Permanent Fire Resistance", "Fire Resistance + Night Vision", "Previous upgrades + Resistance I", "Maximum fire protection; ultimate unlocked"}),
            Map.entry("sentry", new String[]{"Haste I", "Haste I + Speed I", "Previous upgrades + Strength I", "Haste II + all upgrades; ultimate unlocked"}),
            Map.entry("dune", new String[]{"Jump Boost I", "Jump Boost + Slow Falling", "Previous upgrades + Speed I", "Jump Boost II + all upgrades; ultimate unlocked"}),
            Map.entry("wild", new String[]{"Speed I", "Speed I + Jump Boost I", "Previous upgrades + Regeneration I", "Speed II + all upgrades; ultimate unlocked"}),
            Map.entry("ward", new String[]{"Resistance I", "Resistance + Absorption I", "Previous upgrades + Regeneration I", "Resistance II + all upgrades; ultimate unlocked"}),
            Map.entry("eye", new String[]{"Night Vision", "Night Vision + Luck I", "Previous upgrades + Slow Falling", "Luck II + all upgrades; ultimate unlocked"}),
            Map.entry("vex", new String[]{"Speed I", "Speed I + Invisibility", "Previous upgrades + Slow Falling", "Speed II + all upgrades; ultimate unlocked"}),
            Map.entry("tide", new String[]{"Water Breathing", "Water Breathing + Dolphin's Grace I", "Previous upgrades + Conduit Power", "Dolphin's Grace II + all upgrades; ultimate unlocked"}),
            Map.entry("snout", new String[]{"Fire Resistance", "Fire Resistance + Strength I", "Previous upgrades + Haste I", "Strength II + all upgrades; ultimate unlocked"}),
            Map.entry("spire", new String[]{"Slow Falling", "Slow Falling + Jump Boost I", "Previous upgrades + Speed I", "Jump Boost II + all upgrades; ultimate unlocked"}),
            Map.entry("wayfinder", new String[]{"Speed I", "Speed I + Night Vision", "Previous upgrades + Luck I", "Speed II + all upgrades; ultimate unlocked"}),
            Map.entry("shaper", new String[]{"Haste I", "Haste I + Resistance I", "Previous upgrades + Regeneration I", "Haste II + all upgrades; ultimate unlocked"}),
            Map.entry("raiser", new String[]{"Jump Boost I", "Jump Boost + Strength I", "Previous upgrades + Speed I", "Jump Boost II + all upgrades; ultimate unlocked"}),
            Map.entry("host", new String[]{"Regeneration I", "Regeneration + Absorption I", "Previous upgrades + Resistance I", "Regeneration II + all upgrades; ultimate unlocked"}),
            Map.entry("silence", new String[]{"Invisibility", "Invisibility + Resistance I", "Previous upgrades + Night Vision", "Invisibility II + all upgrades; ultimate unlocked"}),
            Map.entry("bolt", new String[]{"Speed I", "Speed I + Haste I", "Previous upgrades + Strength I", "Speed II + all upgrades; ultimate unlocked"}),
            Map.entry("flow", new String[]{"Dolphin's Grace I", "Dolphin's Grace + Speed I", "Previous upgrades + Jump Boost I", "Dolphin's Grace II + all upgrades; ultimate unlocked"})
        );
        String[] progression = lines.get(id);
        return progression == null ? "Not configured" : progression[Math.max(0, Math.min(3, t - 1))];
    }

    private String ultimateDescription(String id) {
        return switch(id) {
            case "coast" -> "Tidal Surge: launches you forward with powerful aquatic mobility (14s).";
            case "rib" -> "Inferno Heart: grants a burst of fire immunity and protection (18s).";
            case "sentry" -> "Siege Focus: greatly boosts mining speed, strength and defense (16s).";
            case "dune" -> "Desert Wind: launches you upward and lets you drift safely (14s).";
            case "wild" -> "Wild Instinct: boosts speed, agility and regeneration (14s).";
            case "ward" -> "Warden's Guard: surrounds you with powerful resistance and absorption (12s).";
            case "eye" -> "Far Sight: grants enhanced vision, glowing sight and luck (30s).";
            case "vex" -> "Phantom Step: grants stealth, speed and a safe descent (12s).";
            case "tide" -> "Ocean's Favor: empowers underwater movement and conduit vision (18s).";
            case "snout" -> "Hoglin Fury: grants strength, fire immunity and haste (14s).";
            case "spire" -> "Skyfall: propels you upward with controlled falling (20s).";
            case "wayfinder" -> "Pathfinder: grants swift travel, night vision and luck (18s).";
            case "shaper" -> "Master Crafter: grants extreme haste, resistance and recovery (14s).";
            case "raiser" -> "High Riser: empowers leaps, strength and safe falling (12s).";
            case "host" -> "Guardian's Welcome: grants strong recovery, absorption and defense (14s).";
            case "silence" -> "Silent Passage: hides you in shadow with enhanced night vision (14s).";
            case "bolt" -> "Lightning Rush: surges you forward with speed and strength (8s).";
            default -> "Flow State: combines aquatic grace, speed and jumping (12s).";
        };
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { Bukkit.getScheduler().runTask(this,()->refreshPassives(e.getPlayer())); }
    @EventHandler public void onChanged(PlayerItemHeldEvent e) { Bukkit.getScheduler().runTask(this,()->refreshPassives(e.getPlayer())); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { Bukkit.getScheduler().runTask(this,()->refreshPassives(e.getPlayer())); }
    @EventHandler public void onInteract(PlayerInteractEvent e) { Bukkit.getScheduler().runTask(this,()->refreshPassives(e.getPlayer())); }
    @EventHandler public void onInventory(InventoryClickEvent e) {
        if (e.getView().getTitle().contains("Trim S&P Private")) { e.setCancelled(true); return; }
        if (e.getWhoClicked() instanceof Player p) Bukkit.getScheduler().runTask(this,()->refreshPassives(p));
    }
    @EventHandler public void onDrag(InventoryDragEvent e) {
        if(e.getView().getTitle().contains("Trim S&P Private")) { e.setCancelled(true); return; }
        if (e.getWhoClicked() instanceof Player p) Bukkit.getScheduler().runTask(this, () -> refreshPassives(p));
    }
    @EventHandler public void onClose(InventoryCloseEvent e) { if(e.getPlayer() instanceof Player p) Bukkit.getScheduler().runTask(this,()->refreshPassives(p)); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { Bukkit.getScheduler().runTaskLater(this,()->refreshPassives(e.getPlayer()),2L); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { cooldowns.remove(e.getPlayer().getUniqueId()); selectedUltimate.remove(e.getPlayer().getUniqueId()); }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        if(cmd.equals("trimlock")||cmd.equals("trimunlock")) {
            if(!sender.hasPermission("trimsmp.admin")) { tell(sender,"<red>No permission."); return true; }
            if(args.length!=1||!trimIds.contains(args[0].toLowerCase())) { tell(sender,"<red>Usage: /"+cmd+" <trim>"); return true; }
            List<String> locked=new ArrayList<>(getConfig().getStringList("locked-trims"));
            if(cmd.equals("trimlock")) { if(!locked.contains(args[0].toLowerCase())) locked.add(args[0].toLowerCase()); }
            else locked.removeIf(s->s.equalsIgnoreCase(args[0]));
            getConfig().set("locked-trims",locked); saveConfig();
            tell(sender,"<green>"+pretty(args[0].toLowerCase())+" updated."); return true;
        }
        if(cmd.equals("trimunlockrandom")) {
            if(!sender.hasPermission("trimsmp.admin")) { tell(sender,"<red>No permission."); return true; }
            int amount=1;
            if (args.length > 0) { try { amount = Math.max(0, Integer.parseInt(args[0])); } catch (NumberFormatException ex) { tell(sender,"<red>Amount must be a number."); return true; } }
            List<String> locked=new ArrayList<>(getConfig().getStringList("locked-trims"));
            Collections.shuffle(locked); int count=Math.min(amount,locked.size());
            for(int i=0;i<count;i++) locked.remove(0);
            getConfig().set("locked-trims",locked); saveConfig();
            tell(sender,"<green>Unlocked "+count+" random trims."); return true;
        }
        if(!(sender instanceof Player p)) { tell(sender,"<red>Players only."); return true; }
        if (!p.hasPermission("trimsmp.use")) { tell(p,"<red>You do not have permission."); return true; }
        if(args.length==0) { openGui(p); return true; }
        switch(args[0].toLowerCase()) {
            case "list" -> { tell(p,"<aqua>All trims: <white>"+String.join(", ",trimIds)); }
            case "active" -> { equipped(p).forEach((id,n)->tell(p,"<aqua>"+pretty(id)+": <white>Tier "+n)); if(equipped(p).isEmpty()) tell(p,"<gray>No trimmed armor equipped."); }
            case "ultimate" -> {
                if(args.length>=2) { String id=args[1].toLowerCase(); if(!trimIds.contains(id)) { tell(p,"<red>Unknown trim."); return true; } castUltimate(p,id); }
                else {
                    List<String> ready=equipped(p).entrySet().stream().filter(e->e.getValue()>=4&&!locked(e.getKey())).map(Map.Entry::getKey).toList();
                    if(ready.isEmpty()) tell(p,"<red>No Tier 4 trim equipped. Use /trim ultimate <trim>.");
                    else if(ready.size()==1) castUltimate(p,ready.get(0));
                    else tell(p,"<yellow>Choose an ultimate: "+String.join(", ",ready)+". Use /trim ultimate <trim>.");
                }
            }
            case "reload" -> { if(!p.hasPermission("trimsmp.admin")) tell(p,"<red>No permission."); else { reloadConfig(); tell(p,"<green>Configuration reloaded."); } }
            default -> openGui(p);
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        if(cmd.equals("trimlock")||cmd.equals("trimunlock")) return args.length==1?trimIds.stream().filter(s->s.startsWith(args[0].toLowerCase())).toList():List.of();
        if(cmd.equals("trimunlockrandom")) return List.of("1","2","3","5");
        if(args.length==1) return List.of("list","active","ultimate","reload").stream().filter(s->s.startsWith(args[0].toLowerCase())).toList();
        if(args.length==2&&args[0].equalsIgnoreCase("ultimate")) return trimIds.stream().filter(s->s.startsWith(args[1].toLowerCase())).toList();
        return List.of();
    }
}
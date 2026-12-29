package com.adcsmp.lunarsword;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.Registry;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public final class LunarSwordPlugin extends JavaPlugin implements Listener {
    private NamespacedKey swordKey;
    private NamespacedKey recipeKey;
    private boolean swordActive;
    private UUID lastKnownHolder;
    private int missingScans;

    private static final String SWORD_NAME = "✦ Lunar Sword ✦";

    @Override
    public void onEnable() {
        swordKey = new NamespacedKey(this, "lunar_sword");
        recipeKey = new NamespacedKey(this, "lunar_sword_recipe");
        saveDefaultConfig();
        swordActive = getConfig().getBoolean("sword-active", false);
        String holder = getConfig().getString("last-holder", "");
        if (!holder.isBlank()) {
            try { lastKnownHolder = UUID.fromString(holder); } catch (IllegalArgumentException ignored) {}
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        registerRecipe();
        Objects.requireNonNull(getCommand("lunarsword")).setExecutor((sender, command, label, args) -> {
            if (!sender.hasPermission("lunarsword.admin")) {
                sender.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
                return true;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("That player is not online.", NamedTextColor.RED));
                    return true;
                }
                if (swordActive) {
                    sender.sendMessage(Component.text("A Lunar Sword already exists. It must be lost or destroyed first.", NamedTextColor.RED));
                    return true;
                }
                target.getInventory().addItem(createSword());
                swordActive = true;
                lastKnownHolder = target.getUniqueId();
                saveSwordState();
                sender.sendMessage(Component.text("Given the Lunar Sword to " + target.getName() + ".", NamedTextColor.GREEN));
                return true;
            }
            sender.sendMessage(Component.text("Usage: /lunarsword give <player>", NamedTextColor.YELLOW));
            return true;
        });

        new BukkitRunnable() {
            @Override public void run() {
                applyPassive();
                checkForLostSword();
            }
        }.runTaskTimer(this, 20L, 20L);
        getLogger().info("LunarSword enabled.");
    }

    @Override
    public void onDisable() {
        saveSwordState();
    }

    private ItemStack createSword() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(SWORD_NAME, NamedTextColor.AQUA));
        meta.lore(List.of(
                Component.text("Forged beneath the New Year's moon.", NamedTextColor.GRAY),
                Component.text("SHIFT + RIGHT CLICK: Midnight Eruption", NamedTextColor.DARK_AQUA),
                Component.text("RIGHT CLICK: New Year's Countdown", NamedTextColor.LIGHT_PURPLE),
                Component.text("Passive: Lunar Blessing", NamedTextColor.BLUE),
                Component.text("A one-of-a-kind artifact.", NamedTextColor.GOLD)
        ));
        meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
        meta.setUnbreakable(false);
        item.setItemMeta(meta);
        for (Enchantment enchantment : Registry.ENCHANTMENT) {
            if (enchantment == Enchantment.FIRE_ASPECT) continue;
            int level = enchantment.getMaxLevel();
            if (level > 0 && item.getType().getMaxDurability() > 0 && enchantment.canEnchantItem(item)) {
                item.addUnsafeEnchantment(enchantment, level);
            }
        }
        return item;
    }

    private boolean isLunarSword(ItemStack item) {
        return item != null && item.getType() == Material.NETHERITE_SWORD
                && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    private void registerRecipe() {
        Bukkit.removeRecipe(recipeKey);
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createSword());
        recipe.shape("CAC", "CDC", "AES");
        recipe.setIngredient('C', Material.COPPER_INGOT);
        recipe.setIngredient('A', Material.AMETHYST_SHARD);
        recipe.setIngredient('S', Material.ECHO_SHARD);
        recipe.setIngredient('D', Material.DIAMOND);
        recipe.setIngredient('E', Material.NETHER_STAR);
        Bukkit.addRecipe(recipe);
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        if (isLunarSword(event.getInventory().getResult()) && swordActive) {
            event.getInventory().setResult(null);
        }
    }

    @EventHandler
    public void onCraftTake(InventoryClickEvent event) {
        if (event.getSlotType() == InventoryType.SlotType.RESULT && isLunarSword(event.getCurrentItem())) {
            if (swordActive) {
                event.setCancelled(true);
                return;
            }
            swordActive = true;
            if (event.getWhoClicked() instanceof Player player) lastKnownHolder = player.getUniqueId();
            saveSwordState();
        }
        if (isLunarSword(event.getCurrentItem()) || isLunarSword(event.getCursor())) {
            if (event.isShiftClick()) { event.setCancelled(true); return; }
            Inventory clicked = event.getClickedInventory();
            if (clicked != null && clicked != event.getWhoClicked().getInventory()
                    && clicked.getType() != InventoryType.CRAFTING) {
                event.setCancelled(true);
            }
            if (event.getClick() == ClickType.NUMBER_KEY || event.getClick() == ClickType.SWAP_OFFHAND) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!isLunarSword(event.getOldCursor())) return;
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING
                && event.getView().getTopInventory().getType() != InventoryType.PLAYER) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (isLunarSword(event.getItem())) event.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        ItemStack hand = event.getItem();
        if (!isLunarSword(hand)) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.isSneaking()) midnightEruption(player);
        else newYearsCountdown(player);
    }

    private void midnightEruption(Player player) {
        if (!ready(player, "eruption", 35)) return;
        World world = player.getWorld();
        Location center = player.getLocation();
        world.spawnParticle(Particle.EXPLOSION, center, 3, 1.2, 0.4, 1.2, 0);
        world.spawnParticle(Particle.END_ROD, center, 150, 5, 1.5, 5, 0.12);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center, 100, 4, 1, 4, 0.08);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.7f);
        world.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2.0f, 0.5f);
        for (Entity entity : world.getNearbyEntities(center, 6, 4, 6)) {
            if (!(entity instanceof Player target) || target.equals(player) || target.isDead()) continue;
            target.damage(16.0, player);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
            Vector knockback = target.getLocation().toVector().subtract(center.toVector()).normalize().multiply(1.8);
            knockback.setY(0.8);
            target.setVelocity(knockback);
        }
        player.sendActionBar(Component.text("MIDNIGHT ERUPTION", NamedTextColor.AQUA));
    }

    private void newYearsCountdown(Player player) {
        if (!ready(player, "countdown", 75)) return;
        UUID caster = player.getUniqueId();
        Location origin = player.getLocation().clone();
        new BukkitRunnable() {
            int seconds = 5;
            @Override public void run() {
                Player current = Bukkit.getPlayer(caster);
                if (current == null || !current.isOnline() || current.isDead()) {
                    cancel();
                    return;
                }
                current.showTitle(net.kyori.adventure.title.Title.title(
                        Component.text(seconds, NamedTextColor.LIGHT_PURPLE),
                        Component.text("THE NEW YEAR IS COMING", NamedTextColor.AQUA)));
                current.getWorld().playSound(current.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.0f + (5 - seconds) * 0.2f);
                if (seconds-- <= 0) {
                    Location blast = current.getLocation();
                    World world = current.getWorld();
                    world.spawnParticle(Particle.EXPLOSION_EMITTER, blast, 1);
                    world.spawnParticle(Particle.FIREWORK, blast, 180, 5, 2, 5, 0.2);
                    world.spawnParticle(Particle.END_ROD, blast, 220, 6, 2, 6, 0.15);
                    world.playSound(blast, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 3.0f, 0.8f);
                    for (Entity entity : world.getNearbyEntities(blast, 8, 5, 8)) {
                        if (!(entity instanceof Player target) || target.equals(current) || target.isDead()) continue;
                        target.damage(20.0, current);
                        Vector push = target.getLocation().toVector().subtract(blast.toVector()).normalize().multiply(2.2);
                        push.setY(1.0);
                        target.setVelocity(push);
                    }
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 20L);
        player.sendMessage(Component.text("The Lunar Sword begins its countdown...", NamedTextColor.LIGHT_PURPLE));
    }

    private boolean ready(Player player, String ability, int seconds) {
        String path = "cooldowns." + player.getUniqueId() + "." + ability;
        long now = System.currentTimeMillis();
        long next = getConfig().getLong(path, 0);
        if (now < next) {
            player.sendActionBar(Component.text("Cooldown: " + ((next - now + 999) / 1000) + "s", NamedTextColor.RED));
            return false;
        }
        getConfig().set(path, now + seconds * 1000L);
        saveConfig();
        return true;
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !isLunarSword(player.getInventory().getItemInMainHand())) return;
        if (Math.random() < 0.20) {
            event.setDamage(event.getDamage() + 6.0);
            player.getWorld().spawnParticle(Particle.END_ROD, event.getEntity().getLocation().add(0, 1, 0), 18, 0.35, 0.5, 0.35, 0.03);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.8f);
        }
    }

    private void applyPassive() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isLunarSword(player.getInventory().getItemInMainHand())
                    || isLunarSword(player.getInventory().getItemInOffHand())) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, 1, true, false, true));
                player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 0, true, false, true));
                player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1.1, 0), 2, 0.25, 0.35, 0.25, 0.01);
            }
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (!isLunarSword(event.getItemDrop().getItemStack())) return;
        event.getItemDrop().setGlowing(true);
        event.getItemDrop().customName(Component.text("LUNAR SWORD HAS BEEN DROPPED!", NamedTextColor.AQUA));
        event.getItemDrop().setCustomNameVisible(true);
        Bukkit.broadcast(Component.text(event.getPlayer().getName() + " has dropped the Lunar Sword!", NamedTextColor.LIGHT_PURPLE));
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isLunarSword(event.getItem().getItemStack())) {
            lastKnownHolder = player.getUniqueId();
            saveSwordState();
        }
    }

    @EventHandler
    public void onDespawn(ItemDespawnEvent event) {
        if (isLunarSword(event.getEntity().getItemStack())) {
            Bukkit.getScheduler().runTaskLater(this, this::checkForLostSword, 2L);
        }
    }

    private void checkForLostSword() {
        if (!swordActive) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (ItemStack item : player.getInventory().getContents()) if (isLunarSword(item)) { missingScans = 0; return; }
            if (isLunarSword(player.getInventory().getItemInOffHand())) { missingScans = 0; return; }
        }
        for (World world : Bukkit.getWorlds()) {
            for (Item entity : world.getEntitiesByClass(Item.class)) {
                if (isLunarSword(entity.getItemStack())) { missingScans = 0; return; }
            }
        }
        if (lastKnownHolder != null) {
            Player holder = Bukkit.getPlayer(lastKnownHolder);
            if (holder == null || !holder.isOnline()) return;
        }
        if (++missingScans >= 3) {
            swordActive = false;
            lastKnownHolder = null;
            missingScans = 0;
            saveSwordState();
            Bukkit.broadcast(Component.text("The Lunar Sword has vanished. Its recipe has awakened again.", NamedTextColor.AQUA));
        }
    }

    private void saveSwordState() {
        getConfig().set("sword-active", swordActive);
        getConfig().set("last-holder", lastKnownHolder == null ? "" : lastKnownHolder.toString());
        saveConfig();
    }
}

package com.blackbone.uhccore.mechanic;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.i18n.LocaleManager;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** PDC-identified, craftable and consumable Golden Heads. */
public final class GoldenHeadManager implements Listener {
    private final Plugin plugin;
    private final Settings settings;
    private final LocaleManager locales;
    private final UhcFreezeManager freeze;
    private final NamespacedKey key;
    private final NamespacedKey recipeKey;
    private final Set<UUID> onGround = new HashSet<>();
    private final Set<UUID> consuming = new HashSet<>();

    public GoldenHeadManager(Plugin plugin, Settings settings, LocaleManager locales, UhcFreezeManager freeze) {
        this.plugin = plugin;
        this.settings = settings;
        this.locales = locales;
        this.freeze = freeze;
        key = new NamespacedKey(plugin, "golden_head");
        recipeKey = new NamespacedKey(plugin, "golden_head_crafting");
        registerRecipe();
    }

    private void registerRecipe() {
        Bukkit.removeRecipe(recipeKey); // Safe across a plugin reload.
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, makeHead(null, null));
        recipe.shape("GGG", "GHG", "GGG");
        recipe.setIngredient('G', Material.GOLD_INGOT);
        recipe.setIngredient('H', Material.PLAYER_HEAD);
        if (!Bukkit.addRecipe(recipe)) plugin.getLogger().warning("Could not register Golden Head recipe");
    }

    public ItemStack create(Player victim) {
        return makeHead(victim, null);
    }

    private ItemStack makeHead(Player victim, Player crafter) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (victim != null) {
            meta.setPlayerProfile(victim.getPlayerProfile());
            meta.displayName(locales.text(victim, "mechanic.golden-head", "player", victim.getName()));
        } else if (crafter != null) {
            meta.displayName(locales.text(crafter, "mechanic.golden-head-crafted"));
        } else {
            meta.displayName(Component.text("Golden Head"));
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        head.setItemMeta(meta);
        head.setData(DataComponentTypes.ITEM_MODEL, Key.key("uhccore", "golden_head"));
        head.setData(DataComponentTypes.CUSTOM_MODEL_DATA, CustomModelData.customModelData().addString("golden_head"));
        return head;
    }

    public boolean isGolden(ItemStack item) {
        return item != null && item.getType() == Material.PLAYER_HEAD && item.hasItemMeta()
            && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void prepareCraft(PrepareItemCraftEvent event) {
        if (event.getRecipe() == null || !isGolden(event.getRecipe().getResult())) return;
        if (!settings.bool("mecanicas.golden-heads")) {
            event.getInventory().setResult(null);
            return;
        }
        if (event.getView().getPlayer() instanceof Player crafter) {
            event.getInventory().setResult(makeHead(null, crafter));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void craft(CraftItemEvent event) {
        if (event.getRecipe() != null && isGolden(event.getRecipe().getResult())
            && !settings.bool("mecanicas.golden-heads")) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void consume(PlayerInteractEvent event) {
        if (!settings.bool("mecanicas.golden-heads") || freeze.isFrozen(event.getPlayer().getUniqueId())
            || event.getItem() == null || !isGolden(event.getItem()) || !event.getAction().isRightClick()) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (hand == null || !consuming.add(player.getUniqueId())) return;
        Bukkit.getScheduler().runTask(plugin, () -> consuming.remove(player.getUniqueId()));

        ItemStack item = hand == EquipmentSlot.OFF_HAND ? player.getInventory().getItemInOffHand()
            : player.getInventory().getItemInMainHand();
        if (!isGolden(item)) return;
        if (item.getAmount() <= 1) {
            if (hand == EquipmentSlot.OFF_HAND) player.getInventory().setItemInOffHand(null);
            else player.getInventory().setItemInMainHand(null);
        } else item.setAmount(item.getAmount() - 1);
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 1));
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 1, 1);
    }

    @EventHandler public void ground(ItemSpawnEvent event) {
        if (isGolden(event.getEntity().getItemStack())) onGround.add(event.getEntity().getUniqueId());
    }

    @EventHandler public void picked(EntityPickupItemEvent event) { onGround.remove(event.getItem().getUniqueId()); }
    @EventHandler public void despawn(ItemDespawnEvent event) { onGround.remove(event.getEntity().getUniqueId()); }

    public void alertNearby() {
        onGround.removeIf(id -> Bukkit.getEntity(id) == null);
        for (UUID id : onGround) {
            if (!(Bukkit.getEntity(id) instanceof Item item)) continue;
            for (Player player : item.getWorld().getPlayers()) {
                if (player.getLocation().distanceSquared(item.getLocation()) < 144) {
                    player.sendActionBar(locales.text(player, "mechanic.head-nearby"));
                }
            }
        }
    }

    public void shutdown() {
        Bukkit.removeRecipe(recipeKey);
        onGround.clear();
        consuming.clear();
    }
}

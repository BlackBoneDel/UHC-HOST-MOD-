package com.blackbone.uhccore.mechanic;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.domain.NoCleanProtection;
import com.blackbone.uhccore.domain.OreVeinRules;
import com.blackbone.uhccore.game.UhcGameManager;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.world.WorldManager;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Implements match scenarios at the Bukkit event boundary; changes are confined to the UHC world. */
public final class ScenarioManager implements Listener {
    public record Scenario(String id, String name, String description, String category) { }

    private static final List<Scenario> SCENARIOS = List.of(
        new Scenario("cutclean", "CutClean", "Minerales y comida animal caen ya fundidos o cocinados.", "mineria"),
        new Scenario("hastey-boys", "Hastey Boys", "Las herramientas fabricadas reciben Eficiencia III e Irrompibilidad III.", "mineria"),
        new Scenario("timber", "Timber", "Rompe un tronco con un hacha para talar el árbol conectado.", "mineria"),
        new Scenario("double-ores", "Double Ores", "Los minerales entregan el doble de objetos.", "mineria"),
        new Scenario("triple-ores", "Triple Ores", "Los minerales entregan el triple de objetos.", "mineria"),
        new Scenario("double-or-nothing", "Double Or Nothing", "Cada mineral tiene un 50 % de dar el doble o no dar objetos.", "mineria"),
        new Scenario("barebones", "Barebones", "Restringe recursos y equipo; los minerales valiosos se convierten en hierro.", "restricciones"),
        new Scenario("diamondless", "Diamondless", "El mineral de diamante no suelta diamantes; cada eliminación da uno al asesino.", "restricciones"),
        new Scenario("goldless", "Goldless", "El mineral de oro no suelta oro; cada eliminación da ocho lingotes al asesino.", "restricciones"),
        new Scenario("blood-diamonds", "Blood Diamonds", "Picar mineral de diamante inflige medio corazón de daño.", "mineria"),
        new Scenario("timebomb", "TimeBomb", "El botín de quien muere queda en una tumba que explota al terminar el contador.", "combate"),
        new Scenario("no-clean", "NoClean", "Una eliminación protege al asesino durante 30 segundos; atacar cancela la protección.", "combate"),
        new Scenario("golden-heads", "Golden Heads", "Algunas eliminaciones generan una cabeza consumible que cura y da absorción.", "combate"),
        new Scenario("fireless", "Fireless", "Los participantes no reciben daño de fuego, lava ni suelo ardiente.", "restricciones"),
        new Scenario("cold-weapons", "Cold Weapons", "Se impiden Filo Ígneo y Llama, y los impactos no prenden fuego.", "restricciones"),
        new Scenario("no-fall", "NoFall", "Los participantes no reciben daño por caída.", "restricciones"),
        new Scenario("bowless", "Bowless", "Los participantes no pueden usar ni fabricar arcos o ballestas.", "restricciones"),
        new Scenario("horseless", "Horseless", "Los participantes no pueden montar caballos ni équidos similares.", "restricciones"),
        new Scenario("maceless", "Maceless", "Se prohíbe fabricar mazas durante la partida.", "restricciones"),
        new Scenario("spearless", "SpearLess", "Se prohíbe fabricar lanzas durante la partida cuando la versión las incluya.", "restricciones"),
        new Scenario("switcheroo", "Switcheroo", "Al golpear a otro participante con un proyectil, ambos intercambian posición.", "combate"),
        new Scenario("bleeding-sweets", "Bleeding Sweets", "Cada eliminación añade diamante, oro, libro, cuerda y flechas al botín.", "combate"),
        new Scenario("flower-power", "Flower Power", "Romper flores produce un objeto aleatorio de una lista segura.", "mineria"),
        new Scenario("infinite-enchanter", "Infinite Enchanter", "Cada participante recibe mesa, lapislázuli, libros y experiencia para encantar.", "utilidad"),
        new Scenario("vanilla-plus", "Vanilla+", "Aumenta moderadamente las probabilidades de manzanas y pedernal.", "mineria")
    );

    private static final List<Material> FLOWER_LOOT = List.of(Material.DIAMOND, Material.IRON_INGOT,
        Material.GOLD_INGOT, Material.EMERALD, Material.GOLDEN_APPLE, Material.COOKED_BEEF,
        Material.EXPERIENCE_BOTTLE, Material.ENCHANTED_BOOK, Material.BOW, Material.ARROW,
        Material.IRON_SWORD, Material.OAK_LOG, Material.OBSIDIAN, Material.ENDER_PEARL);

    private final Plugin plugin;
    private final Settings settings;
    private final LocaleManager locales;
    private final WorldManager worlds;
    private final Set<UUID> timberBreaking = new HashSet<>();
    private final Set<UUID> switchedProjectiles = new HashSet<>();
    private final NoCleanProtection noCleanProtection = new NoCleanProtection();
    private UhcGameManager game;

    public ScenarioManager(Plugin plugin, Settings settings, LocaleManager locales, WorldManager worlds) {
        this.plugin = plugin;
        this.settings = settings;
        this.locales = locales;
        this.worlds = worlds;
    }

    public void setGame(UhcGameManager game) { this.game = game; }
    public List<Scenario> scenarios() { return SCENARIOS; }
    public boolean enabled(String id) { return settings.scenarioEnabled(id); }
    public void tick() {
        noCleanProtection.expire(System.nanoTime());
    }

    public List<String> enabledDescriptions(String language) {
        return SCENARIOS.stream().filter(scenario -> enabled(scenario.id()))
            .map(scenario -> scenario.name() + " — " + description(scenario.id(), language.equals("en")))
            .toList();
    }

    public String description(String id, boolean english) {
        if (id.equals("no-clean")) return english
            ? "A kill protects its killer for " + settings.noCleanSeconds() + " seconds; attacking cancels it."
            : "Una eliminación protege al asesino durante " + settings.noCleanSeconds() + " segundos; atacar cancela la protección.";
        return english ? englishDescription(id) : SCENARIOS.stream().filter(scenario -> scenario.id().equals(id))
            .map(Scenario::description).findFirst().orElse(id);
    }

    private String englishDescription(String id) {
        return switch (id) {
            case "cutclean" -> "Ores and animal food drop smelted or cooked.";
            case "hastey-boys" -> "Crafted tools receive Efficiency III and Unbreaking III.";
            case "timber" -> "Break a log with an axe to fell its connected tree.";
            case "double-ores" -> "Ores drop twice as many items.";
            case "triple-ores" -> "Ores drop three times as many items.";
            case "double-or-nothing" -> "Each ore has a 50% chance to drop double or nothing.";
            case "barebones" -> "Restricts resources and gear; valuable ores become iron.";
            case "diamondless" -> "Diamond ore drops no diamonds; each elimination rewards one.";
            case "goldless" -> "Gold ore drops no gold; each elimination rewards eight ingots.";
            case "blood-diamonds" -> "Mining diamond ore deals half a heart of damage.";
            case "timebomb" -> "A dead player's loot stays in a tomb until its timer explodes.";
            case "no-clean" -> "A kill protects its killer for 30 seconds; attacking cancels it.";
            case "golden-heads" -> "Some eliminations create a consumable healing and absorption head.";
            case "fireless" -> "Participants take no fire, lava, or hot-floor damage.";
            case "cold-weapons" -> "Fire Aspect and Flame are blocked; hits cannot ignite players.";
            case "no-fall" -> "Participants take no fall damage.";
            case "bowless" -> "Participants cannot use or craft bows or crossbows.";
            case "horseless" -> "Participants cannot ride horses or similar mounts.";
            case "maceless" -> "Maces cannot be crafted during the match.";
            case "spearless" -> "Spears cannot be crafted during the match where available.";
            case "switcheroo" -> "Hitting another participant with a projectile swaps their positions.";
            case "bleeding-sweets" -> "Eliminations add a diamond, gold, book, string, and arrows to the loot.";
            case "flower-power" -> "Breaking flowers yields a random item from a safe pool.";
            case "infinite-enchanter" -> "Players receive an enchanting table, lapis, books, and XP.";
            case "vanilla-plus" -> "Moderately increases apple and flint drop chances.";
            default -> id;
        };
    }

    private boolean arena(org.bukkit.World world) { return worlds.world() != null && world == worlds.world(); }
    private boolean matchWorld(org.bukkit.World world) { return game != null && game.running() && arena(world); }
    private boolean active(Player player) { return game != null && game.running() && arena(player.getWorld()) && game.isAlive(player.getUniqueId()); }
    private boolean matchParticipant(Player player) {
        return game != null && game.state() != com.blackbone.uhccore.domain.MatchClock.State.IDLE
            && game.state() != com.blackbone.uhccore.domain.MatchClock.State.FINISHED
            && arena(player.getWorld()) && game.isAlive(player.getUniqueId());
    }

    public void giveStartKit(Player player) {
        if (!enabled("infinite-enchanter")) return;
        player.getInventory().addItem(new ItemStack(Material.ENCHANTING_TABLE), new ItemStack(Material.ANVIL),
            new ItemStack(Material.BOOKSHELF, 15), new ItemStack(Material.LAPIS_LAZULI, 64),
            new ItemStack(Material.EXPERIENCE_BOTTLE, 64));
    }

    public List<ItemStack> extraDeathLoot(Player victim) {
        List<ItemStack> loot = new ArrayList<>();
        if (enabled("bleeding-sweets")) {
            loot.add(new ItemStack(Material.DIAMOND));
            loot.add(new ItemStack(Material.GOLD_INGOT, 5));
            loot.add(new ItemStack(Material.BOOK));
            loot.add(new ItemStack(Material.STRING, 2));
            loot.add(new ItemStack(Material.ARROW, 16));
        }
        if (enabled("barebones")) {
            loot.add(new ItemStack(Material.DIAMOND));
            loot.add(new ItemStack(Material.GOLDEN_APPLE));
            loot.add(new ItemStack(Material.ARROW, 32));
            loot.add(new ItemStack(Material.STRING, 2));
        }
        return loot;
    }

    public void onKill(UUID killerId) {
        if (killerId == null) return;
        Player killer = Bukkit.getPlayer(killerId);
        if (killer == null || !killer.isOnline()) return;
        List<ItemStack> rewards = new ArrayList<>();
        if (enabled("diamondless")) rewards.add(new ItemStack(Material.DIAMOND));
        if (enabled("goldless")) rewards.add(new ItemStack(Material.GOLD_INGOT, 8));
        for (ItemStack remainder : killer.getInventory().addItem(rewards.toArray(ItemStack[]::new)).values()) {
            killer.getWorld().dropItemNaturally(killer.getLocation(), remainder);
        }
        if (enabled("no-clean")) {
            noCleanProtection.protect(killerId, settings.noCleanSeconds(), System.nanoTime());
            killer.sendMessage(locales.text(killer, "scenario.no-clean-protected", "seconds",
                String.valueOf(settings.noCleanSeconds())));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void blockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!active(player)) return;
        if (enabled("blood-diamonds") && isDiamondOre(event.getBlock().getType())) {
            player.damage(1.0);
        }
        if (!enabled("timber") || !player.isOnline() || player.isSneaking() || !isAxe(player.getInventory().getItemInMainHand())
            || timberBreaking.contains(player.getUniqueId()) || !isLog(event.getBlock().getType())) return;
        List<Block> tree = collectTree(event.getBlock());
        if (tree.size() <= 1) return;
        UUID playerId = player.getUniqueId();
        if (!timberBreaking.add(playerId)) return;
        ItemStack tool = player.getInventory().getItemInMainHand().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                timberBreaking.remove(playerId);
                return;
            }
            try {
                for (Block log : tree) {
                    if (!log.getType().isAir()) log.breakNaturally(tool);
                }
            } finally {
                timberBreaking.remove(playerId);
            }
        });
    }

    private List<Block> collectTree(Block origin) {
        List<Block> found = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        queue.add(origin);
        while (!queue.isEmpty() && found.size() < 128) {
            Block block = queue.removeFirst();
            String key = block.getX() + ":" + block.getY() + ":" + block.getZ();
            if (!visited.add(key) || !isLog(block.getType())) continue;
            found.add(block);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                if (Math.abs(block.getX() + dx - origin.getX()) > 6 || Math.abs(block.getZ() + dz - origin.getZ()) > 6
                    || Math.abs(block.getY() + dy - origin.getY()) > 24) continue;
                Block neighbor = block.getRelative(dx, dy, dz);
                if (isLog(neighbor.getType())) queue.addLast(neighbor);
            }
        }
        found.remove(origin);
        return found;
    }

    private boolean isLog(Material material) {
        String name = material.name();
        return name.endsWith("_LOG") || name.endsWith("_WOOD") || name.equals("CRIMSON_STEM") || name.equals("WARPED_STEM");
    }

    private boolean isAxe(ItemStack item) { return item != null && item.getType().name().endsWith("_AXE"); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drops(BlockDropItemEvent event) {
        if (!active(event.getPlayer())) return;
        String block = event.getBlockState().getType().name();
        List<Item> drops = event.getItems();
        if (isFlower(block) && enabled("flower-power")) {
            replaceDrops(event, new ItemStack(FLOWER_LOOT.get(ThreadLocalRandom.current().nextInt(FLOWER_LOOT.size()))));
            return;
        }
        if (block.equals("GRAVEL") && enabled("vanilla-plus")) {
            for (Item item : drops) if (item.getItemStack().getType() == Material.GRAVEL
                && ThreadLocalRandom.current().nextDouble() < settings.decimal("escenarios.probabilidad-pedernal-vanilla-plus")) {
                item.setItemStack(new ItemStack(Material.FLINT, item.getItemStack().getAmount()));
            }
        }
        if (isOre(block)) {
            if (enabled("barebones")) {
                if (!block.equals("COAL_ORE") && !block.equals("DEEPSLATE_COAL_ORE")) replaceDrops(event, new ItemStack(Material.IRON_INGOT));
                return;
            }
            if ((enabled("diamondless") && isDiamondOreName(block)) || (enabled("goldless") && isGoldOreName(block))) {
                replaceDrops(event, null); return;
            }
            double scenarioMultiplier = 1.0;
            if (enabled("double-or-nothing")) {
                if (ThreadLocalRandom.current().nextBoolean()) scenarioMultiplier = 2.0;
                else { replaceDrops(event, null); return; }
            } else if (enabled("triple-ores")) scenarioMultiplier = 3.0;
            else if (enabled("double-ores")) scenarioMultiplier = 2.0;
            if (enabled("cutclean")) for (Item item : drops) {
                ItemStack stack = item.getItemStack();
                Material cooked = smelted(stack.getType());
                if (cooked != null) item.setItemStack(new ItemStack(cooked, stack.getAmount()));
            }
            double veinBonus = settings.oreVeinDropMultiplier();
            if (scenarioMultiplier > 1.0 || veinBonus > 1.0) multiplyDrops(event, scenarioMultiplier, veinBonus);
        }
        if (block.endsWith("_LEAVES") && enabled("vanilla-plus")
            && drops.stream().noneMatch(item -> item.getItemStack().getType() == Material.APPLE)
            && ThreadLocalRandom.current().nextDouble() < settings.decimal("escenarios.probabilidad-manzana-vanilla-plus")) {
            drops.add(event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(Material.APPLE)));
        }
    }

    private void replaceDrops(BlockDropItemEvent event, ItemStack item) {
        for (Item drop : new ArrayList<>(event.getItems())) drop.remove();
        event.getItems().clear();
        if (item != null) event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), item);
    }

    private void multiplyDrops(BlockDropItemEvent event, double scenarioMultiplier, double veinBonusMultiplier) {
        Player player = event.getPlayer();
        boolean silkTouch = player.getInventory().getItemInMainHand().getEnchantments().keySet().stream()
            .anyMatch(enchantment -> enchantment.getKey().getKey().equals("silk_touch"));
        if (silkTouch || (scenarioMultiplier <= 1.0 && veinBonusMultiplier <= 1.0)) return;
        List<Item> originalItems = new ArrayList<>(event.getItems());
        for (Item item : originalItems) {
            ItemStack original = item.getItemStack();
            int total = OreVeinRules.dropAmount(original.getAmount(), scenarioMultiplier, veinBonusMultiplier);
            List<Integer> amounts = OreVeinRules.stackAmounts(total, original.getMaxStackSize());
            if (amounts.isEmpty()) {
                item.remove();
                event.getItems().remove(item);
                continue;
            }
            ItemStack first = original.clone();
            first.setAmount(amounts.getFirst());
            item.setItemStack(first);
            for (int index = 1; index < amounts.size(); index++) {
                ItemStack extra = original.clone();
                extra.setAmount(amounts.get(index));
                event.getItems().add(event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), extra));
            }
        }
    }

    private Material smelted(Material material) {
        return switch (material.name()) {
            case "RAW_IRON" -> Material.IRON_INGOT;
            case "RAW_GOLD" -> Material.GOLD_INGOT;
            case "RAW_COPPER" -> Material.COPPER_INGOT;
            case "BEEF" -> Material.COOKED_BEEF;
            case "PORKCHOP" -> Material.COOKED_PORKCHOP;
            case "CHICKEN" -> Material.COOKED_CHICKEN;
            case "MUTTON" -> Material.COOKED_MUTTON;
            case "RABBIT" -> Material.COOKED_RABBIT;
            case "COD" -> Material.COOKED_COD;
            case "SALMON" -> Material.COOKED_SALMON;
            case "POTATO" -> Material.BAKED_POTATO;
            default -> null;
        };
    }

    private boolean isOre(String block) { return block.endsWith("_ORE") || block.equals("ANCIENT_DEBRIS"); }
    private boolean isDiamondOre(Material material) { return isDiamondOreName(material.name()); }
    private boolean isDiamondOreName(String name) { return name.equals("DIAMOND_ORE") || name.equals("DEEPSLATE_DIAMOND_ORE"); }
    private boolean isGoldOreName(String name) { return name.equals("GOLD_ORE") || name.equals("DEEPSLATE_GOLD_ORE") || name.equals("NETHER_GOLD_ORE"); }

    private boolean isFlower(String material) {
        return material.endsWith("_FLOWER") || material.endsWith("_TULIP") || material.endsWith("_ORCHID")
            || material.endsWith("_BLOSSOM") || material.equals("DANDELION") || material.equals("POPPY")
            || material.equals("SUNFLOWER") || material.equals("LILAC") || material.equals("ROSE_BUSH")
            || material.equals("PEONY") || material.equals("PITCHER_PLANT") || material.equals("TORCHFLOWER");
    }

    private boolean isTool(Material material) {
        String name = material.name();
        return name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE");
    }

    private void applyHastey(ItemStack item) {
        if (!enabled("hastey-boys") || item == null || !isTool(item.getType())) return;
        Enchantment efficiency = Enchantment.getByKey(NamespacedKey.minecraft("efficiency"));
        Enchantment unbreaking = Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));
        if (efficiency != null) item.addUnsafeEnchantment(efficiency, 3);
        if (unbreaking != null) item.addUnsafeEnchantment(unbreaking, 3);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void prepareCraft(PrepareItemCraftEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player) || !matchParticipant(player)) return;
        ItemStack result = event.getInventory().getResult();
        if (result == null) return;
        Material type = result.getType();
        if ((enabled("maceless") || enabled("spearless")) && forbiddenWeapon(type)
            || enabled("bowless") && (type == Material.BOW || type == Material.CROSSBOW)) {
            event.getInventory().setResult(null);
            return;
        }
        if (!enabled("hastey-boys") || !isTool(type)) return;
        ItemStack upgraded = result.clone();
        applyHastey(upgraded);
        event.getInventory().setResult(upgraded);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void craft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !matchParticipant(player)) return;
        ItemStack result = event.getCurrentItem();
        if (result == null) return;
        Material type = result.getType();
        if (enabled("barebones") && (type == Material.ENCHANTING_TABLE || type.name().contains("ANVIL")
            || type == Material.GOLDEN_APPLE)) event.setCancelled(true);
        if ((enabled("bowless") && (type == Material.BOW || type == Material.CROSSBOW))
            || forbiddenWeapon(type)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void animalDrops(EntityDeathEvent event) {
        if (!enabled("cutclean") || !matchWorld(event.getEntity().getWorld())) return;
        for (int index = 0; index < event.getDrops().size(); index++) {
            ItemStack stack = event.getDrops().get(index);
            Material cooked = smelted(stack.getType());
            if (cooked != null) event.getDrops().set(index, new ItemStack(cooked, stack.getAmount()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void projectileLaunch(ProjectileLaunchEvent event) {
        if (!enabled("bowless") || !(event.getEntity().getShooter() instanceof Player player) || !active(player)) return;
        if ((event.getEntity() instanceof org.bukkit.entity.Arrow
            || event.getEntity() instanceof org.bukkit.entity.Firework) && holdsBow(player)) event.setCancelled(true);
    }

    private boolean holdsBow(Player player) {
        return player.getInventory().getItemInMainHand().getType() == Material.BOW
            || player.getInventory().getItemInOffHand().getType() == Material.BOW
            || player.getInventory().getItemInMainHand().getType() == Material.CROSSBOW
            || player.getInventory().getItemInOffHand().getType() == Material.CROSSBOW;
    }

    private boolean forbiddenWeapon(Material material) {
        String name = material.name();
        return (enabled("maceless") && name.equals("MACE")) || (enabled("spearless") && name.contains("SPEAR"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void interact(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!active(player)) return;
        ItemStack held = event.getItem();
        boolean bowItem = held != null && (held.getType() == Material.BOW || held.getType() == Material.CROSSBOW);
        if (held != null && enabled("bowless") && bowItem) {
            event.setCancelled(true);
        }
        if (enabled("barebones") && event.getClickedBlock() != null
            && event.getClickedBlock().getType() == Material.ENCHANTING_TABLE) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void mount(EntityMountEvent event) {
        if (!enabled("horseless") || !(event.getEntity() instanceof Player player) || !active(player) || !arena(event.getMount().getWorld())) return;
        String type = event.getMount().getType().name();
        if (type.contains("HORSE") || type.equals("DONKEY") || type.equals("MULE") || type.equals("CAMEL")) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !active(player)) return;
        if (enabled("no-fall") && event.getCause() == EntityDamageEvent.DamageCause.FALL) event.setCancelled(true);
        if (enabled("fireless") && switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> true;
            default -> false;
        }) {
            event.setCancelled(true);
            player.setFireTicks(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void portal(PlayerPortalEvent event) {
        if (enabled("barebones") && active(event.getPlayer())
            && event.getTo() != null && event.getTo().getWorld() != null
            && event.getTo().getWorld().getEnvironment() == org.bukkit.World.Environment.NETHER) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void inventory(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !enabled("barebones") || !active(player)) return;
        if (event.getInventory().getType() == org.bukkit.event.inventory.InventoryType.ANVIL) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void enchant(EnchantItemEvent event) {
        if (!enabled("cold-weapons") || !active(event.getEnchanter())) return;
        event.getEnchantsToAdd().keySet().removeIf(this::isFireEnchantment);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void anvil(PrepareAnvilEvent event) {
        if (!enabled("cold-weapons") || !(event.getView().getPlayer() instanceof Player player) || !active(player)) return;
        ItemStack result = event.getResult();
        if (result == null || !result.hasItemMeta()) return;
        ItemStack changed = result.clone();
        ItemMeta meta = changed.getItemMeta();
        boolean removed = meta.getEnchants().keySet().removeIf(this::isFireEnchantment);
        if (removed) { changed.setItemMeta(meta); event.setResult(changed); }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void combust(EntityCombustByEntityEvent event) {
        if (!enabled("cold-weapons")) return;
        Player attacker = projectileOwner(event.getCombuster());
        if (attacker == null || !active(attacker)) return;
        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        ItemStack offhand = attacker.getInventory().getItemInOffHand();
        if (containsFireEnchantment(weapon) || containsFireEnchantment(offhand)) event.setCancelled(true);
    }

    private boolean containsFireEnchantment(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getEnchantments().keySet().stream().anyMatch(this::isFireEnchantment);
    }

    private boolean isFireEnchantment(Enchantment enchantment) {
        String key = enchantment.getKey().getKey();
        return key.equals("fire_aspect") || key.equals("flame");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void pvp(EntityDamageByEntityEvent event) {
        if (game == null || !game.running() || !(event.getEntity() instanceof Player victim)
            || !arena(victim.getWorld()) || !game.isAlive(victim.getUniqueId())) return;
        if (!enabled("no-clean")) return;
        Player attacker = projectileOwner(event.getDamager());
        if (attacker == null || !game.isAlive(attacker.getUniqueId())) return;
        long now = System.nanoTime();
        if (noCleanProtection.endOnAttack(attacker.getUniqueId(), now)) {
            locales.send(attacker, "scenario.no-clean-protection-ended");
        }
        if (noCleanProtection.blocksIncoming(victim.getUniqueId(), now)) {
            event.setCancelled(true);
            locales.send(victim, "scenario.no-clean-hit");
        }
    }

    private Player projectileOwner(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void switcheroo(ProjectileHitEvent event) {
        if (!enabled("switcheroo") || !(event.getEntity().getShooter() instanceof Player shooter)
            || !(event.getHitEntity() instanceof Player target) || shooter.equals(target)
            || !active(shooter) || !active(target) || !switchedProjectiles.add(event.getEntity().getUniqueId())) return;
        Location shooterLocation = shooter.getLocation().clone();
        Location targetLocation = target.getLocation().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!shooter.isOnline() || !target.isOnline() || !game.isAlive(shooter.getUniqueId()) || !game.isAlive(target.getUniqueId())) return;
            shooter.teleportAsync(targetLocation);
            target.teleportAsync(shooterLocation);
        });
    }

    public void shutdown() {
        noCleanProtection.clear();
        timberBreaking.clear();
        switchedProjectiles.clear();
    }
}

package com.blackbone.uhccore.mechanic;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.domain.MatchClock;
import com.blackbone.uhccore.game.UhcGameManager;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.world.WorldManager;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class ScenarioManagerTest {
    @TempDir Path folder;
    private ServerMock server;
    private Settings settings;
    private ScenarioManager scenarios;
    private WorldManager worlds;
    private Plugin plugin;

    @BeforeEach void setUp() throws Exception {
        server = MockBukkit.mock();
        Path config = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), config);
        settings = new Settings(config.toFile(), Logger.getLogger("scenario-test"));
        plugin = MockBukkit.createMockPlugin();
        worlds = new WorldManager(settings);
        scenarios = new ScenarioManager(plugin, settings,
            new LocaleManager(new File("src/main/resources/lang")), worlds);
    }

    @AfterEach void tearDown() { MockBukkit.unmock(); }

    @Test void infiniteEnchanterStartKitIsActuallyGranted() {
        settings.setScenarioEnabled("infinite-enchanter", true);
        var player = server.addPlayer("Enchanter");
        scenarios.giveStartKit(player);
        assertTrue(player.getInventory().contains(Material.ENCHANTING_TABLE));
        assertTrue(player.getInventory().contains(Material.ANVIL));
        assertTrue(player.getInventory().containsAtLeast(new ItemStack(Material.BOOKSHELF), 15));
        assertTrue(player.getInventory().containsAtLeast(new ItemStack(Material.LAPIS_LAZULI), 64));
        assertTrue(player.getInventory().containsAtLeast(new ItemStack(Material.EXPERIENCE_BOTTLE), 64));
    }

    @Test void eliminationRewardsAndLootScenariosProduceTheirConfiguredItems() {
        settings.setScenarioEnabled("diamondless", true);
        settings.setScenarioEnabled("goldless", true);
        settings.setScenarioEnabled("bleeding-sweets", true);
        var killer = server.addPlayer("Killer");
        scenarios.onKill(killer.getUniqueId());
        assertEquals(1, amount(killer.getInventory(), Material.DIAMOND));
        assertEquals(8, amount(killer.getInventory(), Material.GOLD_INGOT));

        List<ItemStack> loot = scenarios.extraDeathLoot(killer);
        assertTrue(loot.stream().anyMatch(item -> item.getType() == Material.BOOK));
        assertTrue(loot.stream().anyMatch(item -> item.getType() == Material.STRING));
        assertTrue(loot.stream().anyMatch(item -> item.getType() == Material.ARROW && item.getAmount() == 16));
    }

    @Test void noCleanDescriptionUsesPersistedDurationInEnglishAndSpanish() {
        settings.setScenarioEnabled("no-clean", true);
        settings.set("escenarios.no-clean-segundos", 45);
        assertTrue(scenarios.enabledDescriptions("en").stream()
            .anyMatch(line -> line.contains("45 seconds")));
        assertTrue(scenarios.enabledDescriptions("es").stream()
            .anyMatch(line -> line.contains("45 segundos")));
    }

    @Test void noCleanBlocksIncomingDamageUntilTheProtectedKillerAttacks() throws Exception {
        settings.setScenarioEnabled("no-clean", true);
        World world = worlds.ensureWorld();
        var protectedKiller = server.addPlayer("ProtectedKiller");
        var attacker = server.addPlayer("Attacker");
        protectedKiller.teleport(world.getSpawnLocation());
        attacker.teleport(world.getSpawnLocation());

        UhcGameManager game = new UhcGameManager(plugin, settings, worlds, null,
            null, null, null, null, null, null, null, null);
        var clockField = UhcGameManager.class.getDeclaredField("clock");
        clockField.setAccessible(true);
        MatchClock clock = (MatchClock) clockField.get(game);
        assertTrue(clock.begin(0, 0));
        clock.start(0);
        var aliveField = UhcGameManager.class.getDeclaredField("alive");
        aliveField.setAccessible(true);
        @SuppressWarnings("unchecked") var alive = (java.util.Set<java.util.UUID>) aliveField.get(game);
        alive.add(protectedKiller.getUniqueId());
        alive.add(attacker.getUniqueId());
        scenarios.setGame(game);

        scenarios.onKill(protectedKiller.getUniqueId());
        scenarios.onKill(attacker.getUniqueId());
        var incoming = new EntityDamageByEntityEvent(attacker, protectedKiller,
            EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1.0);
        scenarios.pvp(incoming);
        assertTrue(incoming.isCancelled(), "NoClean protects the killer from incoming damage");

        var outgoing = new EntityDamageByEntityEvent(protectedKiller, attacker,
            EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1.0);
        scenarios.pvp(outgoing);
        assertFalse(outgoing.isCancelled(), "Attacking ends protection but must not cancel that first hit");

        var nextIncoming = new EntityDamageByEntityEvent(attacker, protectedKiller,
            EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1.0);
        scenarios.pvp(nextIncoming);
        assertFalse(nextIncoming.isCancelled(), "After the protected player attacks, incoming damage is allowed");
    }

    private static int amount(org.bukkit.inventory.Inventory inventory, Material material) {
        return inventory.all(material).values().stream().mapToInt(ItemStack::getAmount).sum();
    }
}

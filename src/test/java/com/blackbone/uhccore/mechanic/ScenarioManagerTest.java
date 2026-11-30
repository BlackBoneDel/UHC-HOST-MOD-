package com.blackbone.uhccore.mechanic;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.world.WorldManager;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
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

    @BeforeEach void setUp() throws Exception {
        server = MockBukkit.mock();
        Path config = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), config);
        settings = new Settings(config.toFile(), Logger.getLogger("scenario-test"));
        scenarios = new ScenarioManager(MockBukkit.createMockPlugin(), settings,
            new LocaleManager(new File("src/main/resources/lang")), new WorldManager(settings));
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

    private static int amount(org.bukkit.inventory.Inventory inventory, Material material) {
        return inventory.all(material).values().stream().mapToInt(ItemStack::getAmount).sum();
    }
}

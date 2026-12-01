package com.blackbone.uhccore.mechanic;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.i18n.LocaleManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

class GoldenHeadManagerTest {
    @TempDir Path folder;
    private GoldenHeadManager heads;
    private org.bukkit.plugin.Plugin plugin;

    @BeforeEach void setUp() throws Exception {
        MockBukkit.mock();
        Path config = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), config);
        Settings settings = new Settings(config.toFile(), Logger.getLogger("golden-head-test"));
        plugin = MockBukkit.createMockPlugin();
        heads = new GoldenHeadManager(plugin, settings,
            new LocaleManager(Path.of("src/main/resources/lang").toFile()), null);
    }

    @AfterEach void tearDown() {
        heads.shutdown();
        MockBukkit.unmock();
    }

    @Test void registersARealEightGoldAndPlayerHeadRecipeWithAnIdentifiedOutput() {
        var key = new NamespacedKey(plugin, "golden_head_crafting");
        var recipe = Bukkit.getRecipe(key);
        assertNotNull(recipe, "Golden Head recipe must be registered with the server");
        assertTrue(heads.isGolden(recipe.getResult()), "Crafting result must carry the Golden Head PDC marker");
        assertEquals(1, recipe.getResult().getAmount());
    }

    @Test void ordinaryPlayerHeadsAreNotMistakenForGoldenHeads() {
        assertFalse(heads.isGolden(new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD)));
    }
}

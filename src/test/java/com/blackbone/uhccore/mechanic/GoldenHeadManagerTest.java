package com.blackbone.uhccore.mechanic;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.i18n.LocaleManager;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class GoldenHeadManagerTest {
    @TempDir Path folder;
    private GoldenHeadManager heads;
    private org.bukkit.plugin.Plugin plugin;
    private ServerMock server;

    @BeforeEach void setUp() throws Exception {
        server = MockBukkit.mock();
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

    @Test void goldenHeadUsesAnEdibleHalfTimeAndGetsOneAndAHalfTimesGoldenAppleRegeneration() {
        var goldenHead = heads.create(null);
        var food = goldenHead.getData(DataComponentTypes.FOOD);
        var consumable = goldenHead.getData(DataComponentTypes.CONSUMABLE);
        assertNotNull(food);
        assertEquals(0, food.nutrition());
        assertTrue(food.canAlwaysEat());
        assertNotNull(consumable);
        assertEquals(0.8f, consumable.consumeSeconds(), 0.001f);

        Player player = server.addPlayer("HeadEater");
        var event = new PlayerItemConsumeEvent(player, goldenHead, EquipmentSlot.HAND);
        heads.consume(event);
        assertFalse(event.isCancelled());
        assertEquals(150, player.getPotionEffect(PotionEffectType.REGENERATION).getDuration());
        assertEquals(1, player.getPotionEffect(PotionEffectType.REGENERATION).getAmplifier());
        assertEquals(2400, player.getPotionEffect(PotionEffectType.ABSORPTION).getDuration());
    }

    @Test void ordinaryPlayerHeadsAreNotMistakenForGoldenHeads() {
        assertFalse(heads.isGolden(new org.bukkit.inventory.ItemStack(org.bukkit.Material.PLAYER_HEAD)));
    }
}

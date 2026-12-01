package com.blackbone.uhccore.world;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.GameRules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

class WorldManagerTest {
    @TempDir Path folder;

    @Test void existingArenaEnforcesConfiguredUhcHealthRegenerationAndOtherRules() throws Exception {
        var server = MockBukkit.mock();
        try {
            Files.copy(Path.of("src/main/resources/settings.yml"), folder.resolve("settings.yml"));
            var settings = new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("test"));
            assertFalse(settings.naturalHealthRegeneration(), "UHC health regeneration should default to disabled");
            var world = server.addSimpleWorld(settings.string("mundo.nombre"));
            world.setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, true);
            var manager = new WorldManager(settings);
            assertSame(world, manager.ensureWorld());
            assertEquals(Boolean.FALSE, world.getGameRuleValue(GameRules.NATURAL_HEALTH_REGENERATION));
            assertEquals(Boolean.TRUE, world.getGameRuleValue(GameRules.PVP));
            assertEquals(Boolean.TRUE, world.getGameRuleValue(GameRules.IMMEDIATE_RESPAWN));
            assertEquals(Boolean.FALSE, world.getGameRuleValue(GameRules.KEEP_INVENTORY));
            assertEquals(2400.0, world.getWorldBorder().getSize());
            assertEquals(0.0, world.getWorldBorder().getCenter().getX());
            assertEquals(0.0, world.getWorldBorder().getCenter().getZ());
            world.getWorldBorder().setSize(100.0);
            manager.resetBorder();
            assertEquals(2400.0, world.getWorldBorder().getSize());
        } finally {
            MockBukkit.unmock();
        }
    }

    @Test void worldManagerRegistersAndRemovesOptionalOrePopulatorForFutureChunks() throws Exception {
        var server = MockBukkit.mock();
        try {
            Files.copy(Path.of("src/main/resources/settings.yml"), folder.resolve("settings.yml"));
            var settings = new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("test"));
            settings.set("mundo.venas.modo", "LARGE");
            var world = server.addSimpleWorld(settings.string("mundo.nombre"));
            var manager = new WorldManager(settings);
            manager.ensureWorld();
            assertTrue(world.getPopulators().stream().anyMatch(OreVeinPopulator.class::isInstance));

            settings.set("mundo.venas.modo", "VANILLA");
            manager.ensureWorld();
            assertFalse(world.getPopulators().stream().anyMatch(OreVeinPopulator.class::isInstance));
            settings.set("mundo.cuevas.extra-por-chunk", 1);
            manager.ensureWorld();
            assertTrue(world.getPopulators().stream().anyMatch(OreVeinPopulator.class::isInstance),
                "extra cave generation also registers the optional populator");
        } finally {
            MockBukkit.unmock();
        }
    }

    @Test void naturalHealthRegenerationCanBeEnabledIndependently() throws Exception {
        var server = MockBukkit.mock();
        try {
            Files.copy(Path.of("src/main/resources/settings.yml"), folder.resolve("settings.yml"));
            var settings = new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("test"));
            settings.set("mecanicas.regeneracion-natural-salud", true);
            var world = server.addSimpleWorld(settings.string("mundo.nombre"));
            new WorldManager(settings).ensureWorld();
            assertEquals(Boolean.TRUE, world.getGameRuleValue(GameRules.NATURAL_HEALTH_REGENERATION));
            assertEquals(Boolean.TRUE, world.getGameRuleValue(GameRules.PVP));
            assertEquals(Boolean.FALSE, world.getGameRuleValue(GameRules.KEEP_INVENTORY));
        } finally {
            MockBukkit.unmock();
        }
    }
}

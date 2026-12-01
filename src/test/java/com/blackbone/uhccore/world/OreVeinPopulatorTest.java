package com.blackbone.uhccore.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.blackbone.uhccore.config.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.logging.Logger;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class OreVeinPopulatorTest {
    @TempDir Path folder;
    private ServerMock server;
    private Settings settings;
    private World world;
    private Chunk chunk;

    @BeforeEach void setUp() throws Exception {
        server = MockBukkit.mock();
        Path config = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), config);
        settings = new Settings(config.toFile(), Logger.getLogger("ore-populator-test"));
        world = server.addSimpleWorld(settings.string("mundo.nombre"));
        chunk = world.getChunkAt(0, 0);
        for (int y = 16; y <= 24; y++) for (int z = 2; z <= 12; z++) for (int x = 2; x <= 12; x++) {
            chunk.getBlock(x, y, z).setType(Material.STONE, false);
        }
    }

    @AfterEach void tearDown() { MockBukkit.unmock(); }

    @Test void largeModeExpandsAnExistingNaturalOreCluster() {
        settings.set("mundo.venas.modo", "LARGE");
        settings.set("mundo.venas.multiplicador-tamano", 2.0);
        chunk.getBlock(6, 20, 6).setType(Material.DIAMOND_ORE, false);
        chunk.getBlock(7, 20, 6).setType(Material.DIAMOND_ORE, false);

        new OreVeinPopulator(settings).populateChunk(world, new Random(7), chunk);

        assertEquals(4, count(Material.DIAMOND_ORE), "A two-block vanilla vein should target four blocks at 2x size");
    }

    @Test void configuredExtraCavesCarveOnlyUndergroundStoneBlocks() {
        settings.set("mundo.venas.modo", "VANILLA");
        settings.set("mundo.cuevas.extra-por-chunk", 1);
        for (int y = -48; y <= 48; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            chunk.getBlock(x, y, z).setType(Material.STONE, false);
        }

        new OreVeinPopulator(settings).populateChunk(world, new Random(21), chunk);

        int caveAir = 0;
        for (int y = -48; y <= 48; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (chunk.getBlock(x, y, z).getType() == Material.CAVE_AIR) caveAir++;
        }
        assertTrue(caveAir > 0, "extra cave setting should carve natural-looking underground air pockets");
        assertEquals(Material.STONE, chunk.getBlock(8, 48, 8).getType(), "cave carving stops well below the surface");
    }

    @Test void smallBonusModeShrinksExistingClusterAndKeepsItConnected() {
        settings.set("mundo.venas.modo", "SMALL_BONUS");
        settings.set("mundo.venas.multiplicador-tamano", 2.0);
        for (int x = 5; x <= 8; x++) chunk.getBlock(x, 20, 6).setType(Material.DEEPSLATE_DIAMOND_ORE, false);

        new OreVeinPopulator(settings).populateChunk(world, new Random(11), chunk);

        assertEquals(2, count(Material.DEEPSLATE_DIAMOND_ORE), "A four-block vein should be reduced to half");
        assertTrue(chunk.getBlock(5, 20, 6).getType() == Material.DEEPSLATE
            || chunk.getBlock(8, 20, 6).getType() == Material.DEEPSLATE,
            "Removed ore cells should become host stone, not air or dropped items");
    }

    private int count(Material material) {
        int count = 0;
        for (int y = 16; y <= 24; y++) for (int z = 2; z <= 12; z++) for (int x = 2; x <= 12; x++) {
            if (chunk.getBlock(x, y, z).getType() == material) count++;
        }
        return count;
    }
}

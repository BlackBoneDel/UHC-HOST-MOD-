package com.blackbone.uhccore.config;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.domain.ProtocolPolicy;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {
    @TempDir Path folder;

    private Settings settings() throws Exception {
        File file = folder.resolve("settings.yml").toFile();
        Files.copy(Path.of("src/main/resources/settings.yml"), file.toPath());
        return new Settings(file, Logger.getLogger("test"));
    }

    @Test void persistsAtomicRuleAndBorderEdits() throws Exception {
        Settings settings = settings();
        settings.validate();
        assertEquals(Settings.Topology.STANDALONE, settings.topology());
        assertEquals("LOBBY", settings.proxyRole());
        assertFalse(settings.naturalHealthRegeneration());
        assertEquals(com.blackbone.uhccore.domain.OreVeinRules.Mode.VANILLA, settings.oreVeinMode());
        assertEquals(0, settings.extraCavesPerChunk());
        assertEquals(3, settings.borderSchedule().phases().size());
        settings.set("topologia", "PROXY");
        settings.setPhases(settings.borderSchedule().withoutPhase(2));
        Settings reloaded = new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("test"));
        assertEquals(Settings.Topology.PROXY, reloaded.topology());
        assertEquals(2, reloaded.borderSchedule().phases().size());
    }

    @Test void rejectsDangerousWorldOrRatingLimitsBeforeEnabling() throws Exception {
        Settings config = settings();
        config.set("mundo.nombre", "../other-world");
        assertThrows(IllegalArgumentException.class, config::validate);
        config.set("mundo.nombre", "uhc_world");
        config.set("mundo.radio", 20001);
        assertThrows(IllegalArgumentException.class, config::validate);
        config.set("mundo.radio", 1200);
        config.set("mecanicas.random-killer-recompensa-elo", -1);
        assertThrows(IllegalArgumentException.class, config::validate);
    }

    @Test void exactInitialBorderRadiusPersistsOnlyWhenScatterAndPhasesRemainSafe() throws Exception {
        Settings config = settings();
        config.setWorldRadius(1371);
        assertEquals(1371, new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("reload"))
            .integer("mundo.radio"));
        assertThrows(IllegalArgumentException.class, () -> config.setWorldRadius(500));
        assertThrows(IllegalArgumentException.class, () -> config.setWorldRadius(100));
        assertEquals(1371, config.integer("mundo.radio"), "Rejected radii must not mutate persisted settings");
    }

    @Test void oreVeinModesAndMultipliersAreConfigurableAndValidated() throws Exception {
        Settings config = settings();
        config.validate();
        config.set("mundo.venas.modo", "LARGE");
        config.set("mundo.venas.multiplicador-tamano", 3.0);
        assertDoesNotThrow(config::validate);
        assertEquals(com.blackbone.uhccore.domain.OreVeinRules.Mode.LARGE, config.oreVeinMode());
        config.set("mundo.venas.modo", "SMALL_BONUS");
        config.set("mundo.venas.multiplicador-drop", 4.0);
        assertDoesNotThrow(config::validate);
        assertEquals(4.0, config.oreVeinDropMultiplier());
        config.set("mundo.cuevas.extra-por-chunk", 2);
        assertEquals(2, config.extraCavesPerChunk());
        config.set("mundo.venas.multiplicador-tamano", 5.0);
        assertThrows(IllegalArgumentException.class, config::validate);
        config.set("mundo.venas.multiplicador-tamano", 2.0);
        config.set("mundo.venas.modo", "INVALID");
        assertThrows(IllegalArgumentException.class, config::validate);
        config.set("mundo.venas.modo", "VANILLA");
        config.set("mundo.cuevas.extra-por-chunk", 5);
        assertThrows(IllegalArgumentException.class, config::validate);
    }

    @Test void proxyBackendRolesAndServerNamesAreValidated() throws Exception {
        Settings config = settings();
        config.validate();
        config.set("topologia", "PROXY");
        config.set("proxy-role", "UHC");
        config.set("proxy-uhc", "uhc_match");
        assertDoesNotThrow(config::validate);
        config.set("proxy-role", "MATCH");
        assertThrows(IllegalArgumentException.class, config::validate);
        config.set("proxy-role", "UHC");
        config.set("proxy-lobby", "bad server name");
        assertThrows(IllegalArgumentException.class, config::validate);
    }

    @Test void clampedProtocolFloorAndStrictRangePersist() throws Exception {
        Settings config = settings();
        config.set("compatibilidad.protocolo-minimo", 10);
        config.validate();
        assertEquals(755, config.integer("compatibilidad.protocolo-minimo"));
        config.setProtocolPolicy(ProtocolPolicy.resolve(ProtocolPolicy.Mode.ESTRICTO, 755, 777, true, true));
        assertEquals(777, new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("test"))
            .integer("compatibilidad.protocolo-minimo"));
    }
}

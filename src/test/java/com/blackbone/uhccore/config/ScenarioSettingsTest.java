package com.blackbone.uhccore.config;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScenarioSettingsTest {
    @TempDir Path folder;

    private Settings settings() throws Exception {
        Path file = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), file);
        return new Settings(file.toFile(), Logger.getLogger("scenario-test"));
    }

    @Test void scenarioTogglesPersistAndOreModesAreMutuallyExclusive() throws Exception {
        Settings settings = settings();
        settings.setScenarioEnabled("double-ores", true);
        assertTrue(settings.scenarioEnabled("double-ores"));
        settings.setScenarioEnabled("triple-ores", true);
        assertFalse(settings.scenarioEnabled("double-ores"));
        assertTrue(settings.scenarioEnabled("triple-ores"));
        assertTrue(new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("reload"))
            .scenarioEnabled("triple-ores"));
    }

    @Test void presetReplacesScenarioSetAndMapsLegacyMechanicSettings() throws Exception {
        Settings settings = settings();
        settings.setScenarioEnabled("blood-diamonds", true);
        settings.applyScenarioPreset("UHC_RUN", Set.of("cutclean", "hastey-boys", "timber", "timebomb", "no-clean"));
        assertEquals("UHC_RUN", settings.preset());
        assertTrue(settings.scenarioEnabled("cutclean"));
        assertTrue(settings.scenarioEnabled("timebomb"));
        assertFalse(settings.scenarioEnabled("golden-heads"));
        assertFalse(settings.scenarioEnabled("blood-diamonds"));
    }

    @Test void unknownScenarioAndPresetIdsAreRejectedBeforeMutation() throws Exception {
        Settings settings = settings();
        assertThrows(IllegalArgumentException.class, () -> settings.scenarioEnabled("not-a-scenario"));
        assertThrows(IllegalArgumentException.class, () -> settings.setScenarioEnabled("not-a-scenario", true));
        assertThrows(IllegalArgumentException.class, () -> settings.applyScenarioPreset("CUSTOM", Set.of("cutclean")));
        assertThrows(IllegalArgumentException.class, () -> settings.applyScenarioPreset("UHC_RUN", Set.of("not-a-scenario")));
        assertEquals("PERSONALIZADO", settings.preset());
        assertFalse(settings.scenarioEnabled("cutclean"));
    }

    @Test void presetCannotEnableConflictingOreDropModes() throws Exception {
        Settings settings = settings();
        assertThrows(IllegalArgumentException.class, () -> settings.applyScenarioPreset("CAOS",
            Set.of("double-ores", "triple-ores")));
        assertEquals("PERSONALIZADO", settings.preset());
        assertFalse(settings.scenarioEnabled("double-ores"));
    }

    @Test void startupCountdownSaturationAndScatterInsetAreConfigurableAndValidated() throws Exception {
        Settings settings = settings();
        assertEquals(10, settings.integer("pre-game-seconds"));
        assertEquals(480, settings.initialSaturationSeconds());
        assertEquals(64, settings.scatterBorderInset());
        settings.set("mecanicas.saturacion-inicial-segundos", 0);
        assertDoesNotThrow(settings::validate);
        settings.set("mecanicas.saturacion-inicial-segundos", 7201);
        assertThrows(IllegalArgumentException.class, settings::validate);
        settings.set("mecanicas.saturacion-inicial-segundos", 480);
        settings.set("mundo.margen-seguridad-borde", 1200);
        assertThrows(IllegalArgumentException.class, settings::validate);
    }

    @Test void scenarioRangesRejectNonFiniteDropChances() throws Exception {
        Settings settings = settings();
        settings.set("escenarios.probabilidad-manzana-vanilla-plus", Double.NaN);
        assertThrows(IllegalArgumentException.class, settings::validate);
        settings.set("escenarios.probabilidad-manzana-vanilla-plus", 0.08);
        settings.set("escenarios.probabilidad-pedernal-vanilla-plus", Double.POSITIVE_INFINITY);
        assertThrows(IllegalArgumentException.class, settings::validate);
        settings.set("escenarios.probabilidad-pedernal-vanilla-plus", 0.15);
        settings.set("mecanicas.golden-heads-probabilidad", Double.NaN);
        assertThrows(IllegalArgumentException.class, settings::validate);
    }

    @Test void scenarioDropChancesAndNoCleanDurationEnforceInclusiveBounds() throws Exception {
        Settings settings = settings();
        settings.set("escenarios.no-clean-segundos", 0);
        assertThrows(IllegalArgumentException.class, settings::validate);
        settings.set("escenarios.no-clean-segundos", 121);
        assertThrows(IllegalArgumentException.class, settings::validate);
        settings.set("escenarios.no-clean-segundos", 120);
        settings.set("escenarios.probabilidad-manzana-vanilla-plus", 0.0);
        settings.set("escenarios.probabilidad-pedernal-vanilla-plus", 1.0);
        assertDoesNotThrow(settings::validate);
        settings.set("escenarios.probabilidad-manzana-vanilla-plus", 1.01);
        assertThrows(IllegalArgumentException.class, settings::validate);
    }
}

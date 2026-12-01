package com.blackbone.uhccore.gui;

import static org.junit.jupiter.api.Assertions.*;
import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.game.UhcGameManager;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.mechanic.ScenarioManager;
import com.blackbone.uhccore.world.PregenerationManager;
import com.blackbone.uhccore.world.WorldManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

class DialogMenusTest {
    @TempDir Path folder;
    private ServerMock server;
    private Settings settings;
    private DialogMenus dialogs;
    private org.bukkit.plugin.Plugin plugin;

    @BeforeEach void setUp() throws Exception {
        server = MockBukkit.mock();
        Path config = folder.resolve("settings.yml");
        Files.copy(Path.of("src/main/resources/settings.yml"), config);
        settings = new Settings(config.toFile(), Logger.getLogger("dialog-test"));
        plugin = MockBukkit.createMockPlugin();
        var locales = new LocaleManager(Path.of("src/main/resources/lang").toFile());
        var worlds = new WorldManager(settings);
        var game = new UhcGameManager(plugin, settings, worlds, null,
            null, null, locales, null, null, null, null, null);
        var scenarios = new ScenarioManager(plugin, settings, locales, worlds);
        var generation = new PregenerationManager(plugin, null, worlds);
        var restored = PregenerationManager.class.getDeclaredField("restored");
        restored.setAccessible(true);
        restored.setBoolean(generation, true);
        dialogs = new DialogMenus(plugin, settings, game, worlds, generation, scenarios, locales);
    }

    @AfterEach void tearDown() { MockBukkit.unmock(); }

    @Test void configEntryPointFallsBackToUsableAdminCommandsIfDialogConstructionFails() {
        var admin = server.addPlayer("ConfigAdmin");
        admin.addAttachment(plugin, "uhccore.admin", true);

        assertDoesNotThrow(() -> dialogs.openAdmin(admin));

        StringBuilder messages = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            Component message = admin.nextComponentMessage();
            assertNotNull(message, "Config fallback should send all seven guidance messages");
            messages.append(PlainTextComponentSerializer.plainText().serialize(message)).append('\n');
        }
        assertTrue(messages.toString().contains("/uhc info"), messages.toString());
        assertTrue(messages.toString().contains("/uhc dialog scenario:cutclean"), messages.toString());
        assertTrue(messages.toString().contains("/uhc border set"), messages.toString());
    }

    @Test void commandDispatchFromDialogActuallyPersistsScenarioToggle() throws Exception {
        var admin = server.addPlayer("DialogAdmin");
        admin.addAttachment(plugin, "uhccore.admin", true);

        dialogs.dispatch(admin, "scenario:cutclean");

        assertTrue(settings.scenarioEnabled("cutclean"));
        assertTrue(new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("reload"))
            .scenarioEnabled("cutclean"));
    }

    @Test void borderAdjustmentPersistsTheExactConfiguredRadius() throws Exception {
        var admin = server.addPlayer("BorderAdmin");
        admin.addAttachment(plugin, "uhccore.admin", true);

        dialogs.dispatch(admin, "world:radius-up");

        assertEquals(1300, settings.integer("mundo.radio"));
        assertEquals(1300, new Settings(folder.resolve("settings.yml").toFile(), Logger.getLogger("reload"))
            .integer("mundo.radio"));
    }
}

package com.blackbone.uhccore.gui;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.domain.MatchClock;
import com.blackbone.uhccore.game.UhcGameManager;
import com.blackbone.uhccore.i18n.LocaleManager;
import com.blackbone.uhccore.mechanic.ScenarioManager;
import com.blackbone.uhccore.permission.RankManager;
import com.blackbone.uhccore.stats.StatsManager;
import com.blackbone.uhccore.world.PregenerationManager;
import com.blackbone.uhccore.world.WorldManager;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Dialog API front-end. Every button dispatches a server-side action and then refreshes its view. */
public final class DialogMenus {
    private final Plugin plugin;
    private final Settings settings;
    private final UhcGameManager game;
    private final WorldManager worlds;
    private final PregenerationManager generation;
    private final ScenarioManager scenarios;
    private final LocaleManager locales;
    private final StatsManager stats;
    private final RankManager ranks;

    public DialogMenus(Plugin plugin, Settings settings, UhcGameManager game, WorldManager worlds,
                       PregenerationManager generation, ScenarioManager scenarios, LocaleManager locales) {
        this(plugin, settings, game, worlds, generation, scenarios, locales, null, null);
    }

    public DialogMenus(Plugin plugin, Settings settings, UhcGameManager game, WorldManager worlds,
                       PregenerationManager generation, ScenarioManager scenarios, LocaleManager locales,
                       StatsManager stats, RankManager ranks) {
        this.plugin = plugin;
        this.settings = settings;
        this.game = game;
        this.worlds = worlds;
        this.generation = generation;
        this.scenarios = scenarios;
        this.locales = locales;
        this.stats = stats;
        this.ranks = ranks;
    }

    public void openInfo(Player player) { showInfo(player); }

    public void openLeaderboard(Player player) {
        if (stats == null) {
            locales.send(player, "command.persistence-error");
            return;
        }
        stats.leaderboardEntries(10).whenComplete((entries, error) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (error != null) {
                    locales.send(player, "command.persistence-error");
                    return;
                }
                showLeaderboard(player, entries);
            });
        });
    }

    private void showLeaderboard(Player player, List<StatsManager.LeaderboardEntry> entries) {
        boolean en = english(player);
        List<Component> body = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            StatsManager.LeaderboardEntry entry = entries.get(i);
            var row = entry.stats();
            String prefix = ranks == null ? "" : ranks.prefixForRank(entry.rank());
            Component line = Component.text("#" + (i + 1) + " ")
                .append(locales.prefix(prefix)).append(Component.space()).append(Component.text(row.name()))
                .append(Component.text(" · Elo " + row.elo() + " · K " + row.kills() + " D " + row.deaths()
                    + " A " + row.assists() + " W " + row.wins() + " M " + row.played()));
            body.add(line);
        }
        if (body.isEmpty()) body.add(Component.text(en ? "No ranked players yet." : "Todavía no hay jugadores clasificados."));
        try {
            List<ActionButton> buttons = List.of(
                button(player, "leaderboard:refresh", en ? "Refresh" : "Actualizar", en ? "Reload the latest committed stats." : "Cargar las estadísticas confirmadas más recientes."),
                button(player, "leaderboard:close", en ? "Close" : "Cerrar", en ? "Close this leaderboard." : "Cerrar esta clasificación."));
            showComponents(player, text(player, "Clasificación UHC", "UHC leaderboard"), body, buttons);
        } catch (DialogUnavailableException exception) {
            locales.send(player, "dialog.unavailable");
            body.forEach(player::sendMessage);
        }
    }

    /** Opens native Dialogs when available and invokes the inventory fallback otherwise. */
    public void openAdmin(Player player, Runnable classicFallback) {
        if (!player.hasPermission("uhccore.admin")) {
            locales.send(player, "error.permission");
            return;
        }
        try {
            showMain(player);
        } catch (DialogUnavailableException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                "Dialog API unavailable while opening administration for " + player.getName()
                    + "; opening the classic configuration inventory", exception.getCause());
            classicFallback.run();
            locales.send(player, "dialog.classic-fallback");
            player.sendMessage(Component.text(text(player,
                "Escenarios: /uhc dialog scenario:cutclean (cambia el ID por otro escenario).",
                "Scenarios: /uhc dialog scenario:cutclean (replace the ID with another scenario).")));
        }
    }

    private boolean english(Player player) { return locales.language(player).equals("en"); }
    private String text(Player player, String es, String en) { return english(player) ? en : es; }

    private void showMain(Player player) {
        boolean en = english(player);
        String[][] pages = {
            {"page:mining", en ? "Mining scenarios" : "Escenarios de minería", en ? "Ore and resource changes" : "Minerales y recursos"},
            {"page:combat", en ? "Combat scenarios" : "Escenarios de combate", en ? "Kills, loot and PvP" : "Eliminaciones, botín y PvP"},
            {"page:restrictions", en ? "Restrictions" : "Restricciones", en ? "Equipment and damage rules" : "Equipo y daño"},
            {"page:utility", en ? "Utility scenarios" : "Escenarios de utilidad", en ? "Enchanting and other effects" : "Encantamiento y efectos"},
            {"page:core", en ? "Core match settings" : "Ajustes base de partida", en ? "Random Killer and server rules" : "Random Killer y reglas del servidor"},
            {"page:more", en ? "More administration" : "Más administración", en ? "Presets, world, and match info" : "Preajustes, mundo e información"}
        };
        List<ActionButton> buttons = new ArrayList<>();
        for (String[] page : pages) buttons.add(button(player, page[0], page[1], page[2]));
        show(player, text(player, "UhcCore · Panel de administración", "UhcCore · Administration"),
            List.of(text(player, "Los cambios de configuración se guardan automáticamente.",
                "Configuration changes are saved automatically.")), buttons);
    }

    private void showMore(Player player) {
        boolean en = english(player);
        List<ActionButton> buttons = List.of(
            button(player, "page:presets", en ? "Presets" : "Preajustes", en ? "Apply a complete scenario set." : "Aplicar un conjunto completo de escenarios."),
            button(player, "page:world", en ? "World and generation" : "Mundo y generación", en ? "Adjust world settings and pregeneration." : "Ajustar el mundo y la pre-generación."),
            button(player, "info", en ? "Current UHC info" : "Información del UHC", en ? "Read current modes and settings." : "Ver los modos y ajustes actuales."),
            button(player, "leaderboard:refresh", en ? "Leaderboard" : "Clasificación", en ? "View ranked player stats." : "Ver rangos y estadísticas de jugadores."),
            button(player, "start", en ? "Start UHC" : "Iniciar UHC", en ? "Starts countdown if two queued players are eligible." : "Inicia la cuenta atrás si hay dos jugadores en cola."),
            button(player, "main", en ? "Back" : "Volver", en ? "Return to the admin panel." : "Volver al panel."));
        show(player, text(player, "Más administración", "More administration"),
            List.of(text(player, "Acciones del servidor y estado de la partida.", "Server actions and match status.")), buttons);
    }

    private void showScenarioPage(Player player, String category, int offset) {
        boolean en = english(player);
        List<ScenarioManager.Scenario> categoryScenarios = scenarios.scenarios().stream()
            .filter(scenario -> scenario.category().equals(category)).toList();
        int start = Math.clamp(offset, 0, Math.max(0, categoryScenarios.size() - 1));
        start = (start / 3) * 3;
        List<ActionButton> buttons = new ArrayList<>();
        for (ScenarioManager.Scenario scenario : categoryScenarios.subList(start, Math.min(start + 3, categoryScenarios.size()))) {
            boolean on = scenarios.enabled(scenario.id());
            String description = scenarios.description(scenario.id(), en);
            buttons.add(button(player, "scenario:" + scenario.id(),
                (on ? "[ON] " : "[OFF] ") + scenario.name(), description));
        }
        if (start > 0) buttons.add(button(player, "scenario-page:" + category + ":" + Math.max(0, start - 3),
            en ? "Previous" : "Anterior", en ? "Previous scenario page." : "Página anterior de escenarios."));
        if (start + 3 < categoryScenarios.size()) buttons.add(button(player, "scenario-page:" + category + ":" + (start + 3),
            en ? "Next" : "Siguiente", en ? "Next scenario page." : "Página siguiente de escenarios."));
        buttons.add(button(player, "main", en ? "Back" : "Volver", en ? "Return to the admin panel." : "Volver al panel."));
        String title = switch (category) {
            case "mineria" -> text(player, "Escenarios de minería", "Mining scenarios");
            case "combate" -> text(player, "Escenarios de combate", "Combat scenarios");
            case "restricciones" -> text(player, "Escenarios de restricciones", "Restriction scenarios");
            default -> text(player, "Escenarios de utilidad", "Utility scenarios");
        };
        show(player, title, List.of(text(player, "Pulsa un escenario para activarlo o desactivarlo. El estado cambia al instante.",
            "Click a scenario to toggle it. Changes apply immediately.")), buttons);
    }

    private void showCore(Player player) {
        boolean en = english(player);
        List<ActionButton> buttons = List.of(
            button(player, "core:random-killer", (settings.bool("mecanicas.random-killer") ? "[ON] " : "[OFF] ") + "Random Killer",
                en ? "Periodically selects a hunter and applies the configured Elo bounty." : "Elige un cazador por periodo y aplica la recompensa Elo configurada."),
            button(player, "core:health-regen", text(player, "Regeneración natural de salud: ", "Natural health regeneration: ")
                + (settings.naturalHealthRegeneration() ? "ON" : "OFF"),
                en ? "Toggle the natural health regeneration gamerule. Default is off." : "Alterna la regla de regeneración natural de salud. Por defecto está desactivada."),
            button(player, "core:topology", text(player, "Topología: ", "Topology: ") + settings.topology(),
                en ? "Toggle standalone or proxy topology." : "Alterna entre topología independiente o proxy."),
            button(player, "core:combat-expiry", text(player, "Combat logger: ", "Combat logger: ")
                + settings.string("mecanicas.combat-logger-expiracion"),
                en ? "Choose whether an expired combat logger is credited as a death or forfeits." : "Define si un combat logger expirado cuenta como muerte o abandono."),
            button(player, "core:noclean-duration", "NoClean: " + settings.noCleanSeconds() + "s",
                en ? "Cycle the PvP protection duration from 15 to 60 seconds." : "Alterna la protección PvP entre 15 y 60 segundos."),
            button(player, "main", en ? "Back" : "Volver", en ? "Return to the admin panel." : "Volver al panel."));
        show(player, text(player, "Ajustes base de partida", "Core match settings"),
            List.of(text(player, "Estos controles también se guardan en settings.yml.",
                "These controls are persisted to settings.yml.")), buttons);
    }

    private void showPresets(Player player) {
        boolean en = english(player);
        List<ActionButton> buttons = List.of(
            button(player, "preset:uhc-run", en ? "UHC Run / Fast" : "UHC Run / Rápido", "CutClean + Hastey Boys + Timber + TimeBomb + NoClean"),
            button(player, "preset:meetup", "PvP puro / Meetup", "CutClean + Fireless + NoFall + ColdWeapons + Golden Heads"),
            button(player, "preset:chaos", en ? "Chaos / Fun" : "Caos / Diversión", "Flower Power + Double Ores + Infinite Enchanter + Switcheroo"),
            button(player, "preset:vanilla-plus", "Hardcore Clásico Vanilla+", en
                ? "Vanilla UHC with modestly increased apple and flint drops." : "UHC vanilla con más manzanas y pedernal, sin otras mecánicas."),
            button(player, "main", en ? "Back" : "Volver", en ? "Return to the admin panel." : "Volver al panel."));
        show(player, text(player, "Preajustes UHC", "UHC presets"),
            List.of(text(player, "Un preajuste reemplaza el conjunto de escenarios activo.",
                "A preset replaces the active scenario set.")), buttons);
    }

    private void showWorld(Player player) {
        boolean en = english(player);
        PregenerationManager.Progress progress = generation.progress();
        String status = progress == null ? "IDLE" : progress.state() + " · " + progress.generated() + "/" + progress.total()
            + (progress.failed() ? " · ERROR DE ESCRITURA" : progress.confirmed() ? " · confirmado" : " · guardando")
            + (progress.etaSeconds() < 0 ? " · ETA -" : " · ETA " + progress.etaSeconds() + "s");
        List<ActionButton> buttons = List.of(
            button(player, "world:pregame-down", en ? "Pregame −15s" : "Pre-game −15s", en ? "Lower the countdown." : "Reducir la cuenta atrás."),
            button(player, "world:pregame-up", en ? "Pregame +15s" : "Pre-game +15s", en ? "Extend the countdown." : "Ampliar la cuenta atrás."),
            button(player, "world:radius-down", en ? "World radius −100" : "Radio del mundo −100", en ? "Also resets the live border while the match is idle." : "Actualiza también el borde si la partida está inactiva."),
            button(player, "world:radius-up", en ? "World radius +100" : "Radio del mundo +100", en ? "Also resets the live border while the match is idle." : "Actualiza también el borde si la partida está inactiva."),
            button(player, "page:generation", en ? "Pregeneration and seed" : "Pre-generación y semilla", status),
            button(player, "page:more", en ? "Back" : "Volver", en ? "Return to administration." : "Volver a administración."));
        String borderStatus;
        if (worlds.world() == null) {
            borderStatus = text(player, "Mundo aún no cargado; borde se aplicará al cargar: radio ",
                "World not loaded yet; border will apply on load: radius ") + settings.integer("mundo.radio");
        } else {
            var border = worlds.world().getWorldBorder();
            var center = border.getCenter();
            borderStatus = text(player, "Borde REAL actual: ", "LIVE border now: ")
                + Math.round(border.getSize() / 2.0) + text(player, " radio, centro ", " radius, center ")
                + Math.round(center.getX()) + ", " + Math.round(center.getZ());
        }
        showComponents(player, text(player, "Mundo, borde y generación", "World, border and generation"),
            List.of(Component.text("Mundo: " + settings.string("mundo.nombre") + " · Radio configurado: " + settings.integer("mundo.radio")
                    + " · Semilla configurada: " + settings.seed()),
                Component.text(borderStatus), Component.text("Pre-generación: " + status)), buttons);
    }

    private void showGeneration(Player player) {
        boolean en = english(player);
        PregenerationManager.Progress progress = generation.progress();
        String status = progress == null ? "IDLE" : progress.state() + " · " + progress.generated() + "/" + progress.total()
            + (progress.failed() ? " · ERROR DE ESCRITURA" : progress.confirmed() ? " · confirmado" : " · guardando")
            + (progress.etaSeconds() < 0 ? " · ETA -" : " · ETA " + progress.etaSeconds() + "s");
        List<ActionButton> buttons = List.of(
            button(player, "world:seed", en ? "Randomize seed" : "Cambiar semilla", en ? "Applies when a new world is created." : "Se aplica al crear un mundo nuevo."),
            button(player, "generation:start", en ? "Start pregeneration" : "Iniciar pre-generación", en ? "Generate and checkpoint chunks inside the configured radius." : "Generar y guardar chunks dentro del radio configurado."),
            button(player, "generation:pause", en ? "Pause" : "Pausar", status),
            button(player, "generation:resume", en ? "Resume" : "Reanudar", status),
            button(player, "generation:cancel", en ? "Cancel" : "Cancelar", status),
            button(player, "page:world", en ? "Back" : "Volver", en ? "Return to world settings." : "Volver a los ajustes del mundo."));
        showComponents(player, text(player, "Pre-generación", "Pregeneration"),
            List.of(Component.text("Mundo: " + settings.string("mundo.nombre") + " · Radio: " + settings.integer("mundo.radio")
                + " · Semilla: " + settings.seed()), Component.text("Estado: " + status)), buttons);
    }

    private void showInfo(Player player) {
        boolean en = english(player);
        List<String> lines = new ArrayList<>();
        String matchProgress = game.running()
            ? text(player, " · tiempo transcurrido: ", " · elapsed: ") + game.elapsed() + "s"
            : game.state() == MatchClock.State.PREGAME
                ? text(player, " · cuenta atrás restante: ", " · countdown remaining: ") + game.secondsRemaining() + "s" : "";
        lines.add(text(player, "Partida: ", "Match: ") + game.state().name() + matchProgress + " · "
            + text(player, "participantes registrados: ", "registered participants: ") + game.alive().size());
        lines.add(text(player, "Preajuste guardado: ", "Saved preset: ") + settings.preset());
        lines.add(text(player, "Cuenta atrás: ", "Countdown: ") + settings.integer("pre-game-seconds") + "s"
            + " · " + text(player, "saturación inicial: ", "initial saturation: ")
            + settings.initialSaturationSeconds() + "s");
        lines.add(text(player, "Random Killer: ", "Random Killer: ")
            + text(player, settings.bool("mecanicas.random-killer") ? "ACTIVO" : "INACTIVO",
                settings.bool("mecanicas.random-killer") ? "ON" : "OFF")
            + " · " + text(player, "TimeBomb: ", "TimeBomb: ")
            + text(player, settings.bool("mecanicas.timebomb") ? "ACTIVO" : "INACTIVO",
                settings.bool("mecanicas.timebomb") ? "ON" : "OFF")
            + " (" + settings.integer("mecanicas.timebomb-segundos") + "s)");
        lines.add(text(player, "Golden Heads: ", "Golden Heads: ")
            + text(player, settings.bool("mecanicas.golden-heads") ? "ACTIVO" : "INACTIVO",
                settings.bool("mecanicas.golden-heads") ? "ON" : "OFF")
            + " · " + text(player, "probabilidad ", "drop chance ")
            + String.format(java.util.Locale.ROOT, "%.0f%%", settings.decimal("mecanicas.golden-heads-probabilidad") * 100)
            + " · NoClean " + text(player, scenarios.enabled("no-clean") ? "ACTIVO" : "INACTIVO",
                scenarios.enabled("no-clean") ? "ON" : "OFF") + " (" + settings.noCleanSeconds() + "s)");
        lines.add(text(player, "Scatter seguro: ", "Safe scatter: ")
            + text(player, settings.bool("mecanicas.scatter-seguro") ? "ACTIVO" : "INACTIVO",
                settings.bool("mecanicas.scatter-seguro") ? "ON" : "OFF")
            + " · " + text(player, "margen de borde ", "border inset ") + settings.scatterBorderInset());
        lines.add(text(player, "Topología: ", "Topology: ") + settings.topology()
            + " · " + text(player, "expiración de logger: ", "logger expiry: ")
            + settings.string("mecanicas.combat-logger-expiracion"));
        lines.add(text(player, "Regeneración natural de salud: ", "Natural health regeneration: ")
            + text(player, settings.naturalHealthRegeneration() ? "ACTIVA" : "DESACTIVADA",
                settings.naturalHealthRegeneration() ? "ON" : "OFF"));
        lines.add(text(player, "Compatibilidad: ", "Compatibility: ") + settings.string("compatibilidad.modo")
            + " · " + settings.integer("compatibilidad.protocolo-minimo") + "–" + settings.integer("compatibilidad.protocolo-maximo"));

        if (worlds.world() == null) {
            lines.add(text(player, "Mundo no cargado; radio inicial configurado: ",
                "World not loaded; configured initial radius: ") + settings.integer("mundo.radio")
                + " · " + text(player, "semilla ", "seed ") + settings.seed());
        } else {
            var border = worlds.world().getWorldBorder();
            var center = border.getCenter();
            double radius = border.getSize() / 2.0;
            lines.add(text(player, "Borde REAL en ", "LIVE border in ") + worlds.world().getName()
                + " · " + text(player, "radio ", "radius ") + Math.round(radius)
                + " · centro " + Math.round(center.getX()) + ", " + Math.round(center.getZ())
                + " · X=" + Math.round(center.getX() - radius) + "…" + Math.round(center.getX() + radius)
                + " Z=" + Math.round(center.getZ() - radius) + "…" + Math.round(center.getZ() + radius));
        }

        PregenerationManager.Progress progress = generation.progress();
        String process = progress == null ? "IDLE" : progress.state().name() + " · "
            + progress.generated() + "/" + progress.total()
            + (progress.failed() ? " · FAILED" : progress.confirmed() ? " · CHECKPOINT OK" : " · SAVING CHECKPOINT");
        lines.add(text(player, "Proceso de pre-generación: ", "Pregeneration process: ") + process);
        lines.add(text(player, "Escenarios habilitados (se ejecutan en partida UHC):",
            "Enabled scenarios (run in UHC matches):"));
        List<String> active = scenarios.enabledDescriptions(locales.language(player));
        if (active.isEmpty()) lines.add(text(player, "  Ninguno (UHC base)", "  None (vanilla UHC)"));
        else {
            String activation = game.running()
                ? text(player, " · ACTIVO en esta partida", " · RUNNING in this match")
                : text(player, " · listo para la próxima partida", " · enabled for the next match");
            for (String scenario : active) lines.add("  • " + scenario + activation);
        }
        lines.add(text(player, "Estado guardado en settings.yml; cambios de reglas bloqueados durante la partida.",
            "Settings are saved to settings.yml; rule edits lock while a match is running."));
        showComponents(player, text(player, "UHC · Estado y configuración real", "UHC · Live status and configuration"),
            lines.stream().map(line -> (Component) Component.text(line)).toList(), List.of());
    }

    private ActionButton button(Player player, String action, String label, String tooltip) {
        try {
            return ActionButton.builder(Component.text(label))
                .tooltip(Component.text(tooltip))
                .width(220)
                // Route buttons through the normal command dispatcher. This keeps the
                // action on the server's authenticated command path, rather than relying
                // on one-shot custom-click callbacks in the Dialog API.
                .action(DialogAction.commandTemplate("/uhc dialog " + action))
                .build();
        } catch (RuntimeException exception) {
            throw new DialogUnavailableException(exception);
        }
    }

    private void show(Player player, String title, List<String> body, List<ActionButton> buttons) {
        showComponents(player, title, body.stream().map(line -> (Component) Component.text(line)).toList(), buttons);
    }

    private void showComponents(Player player, String title, List<Component> body, List<ActionButton> buttons) {
        try {
            List<DialogBody> dialogBody = new ArrayList<>();
            for (Component line : body) dialogBody.add(DialogBody.plainMessage(line));
            Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(title)).body(dialogBody).build())
                .type(buttons.isEmpty() ? DialogType.notice() : DialogType.multiAction(buttons).build()));
            player.showDialog(dialog);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                "Dialog API could not display a view to " + player.getName(), exception);
            locales.send(player, "dialog.unavailable");
            for (Component line : body) player.sendMessage(line);
        }
    }

    private static final class DialogUnavailableException extends RuntimeException {
        private DialogUnavailableException(Throwable cause) { super(cause); }
    }

    /** Entry point for Dialog API command-template buttons and /uhc dialog. */
    public void dispatch(Player player, String action) {
        boolean publicAction = action.equals("leaderboard:close") || action.equals("leaderboard:refresh");
        if (!publicAction && !player.hasPermission("uhccore.admin")) {
            locales.send(player, "error.permission");
            return;
        }
        boolean locked = (action.startsWith("world:") || action.startsWith("generation:")
            || action.startsWith("core:") || action.startsWith("scenario:")
            || action.startsWith("preset:")) && !game.editable();
        try {
            handle(player, action);
            if (!locked && (action.startsWith("core:") || action.startsWith("scenario:")
                || action.startsWith("preset:") || action.startsWith("world:")
                || action.startsWith("generation:"))) {
                locales.send(player, "dialog.action-confirmed");
            }
        } catch (DialogUnavailableException exception) {
            plugin.getLogger().log(java.util.logging.Level.FINE,
                "Dialog API unavailable while building a view for " + player.getName(), exception.getCause());
            locales.send(player, "dialog.unavailable");
        } catch (IllegalArgumentException | IllegalStateException exception) {
            locales.send(player, "command.invalid", "reason",
                exception.getMessage() == null ? "-" : exception.getMessage());
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,
                "Dialog action failed for " + player.getName() + ": " + action, exception);
            locales.send(player, "command.invalid", "reason",
                exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage());
        }
    }

    private void handle(Player player, String action) {
        try {
            if ((action.startsWith("world:") || action.startsWith("generation:") || action.startsWith("core:")
                    || action.startsWith("scenario:") || action.startsWith("preset:")) && !game.editable()) {
                locales.send(player, "config.locked");
                showMain(player);
                return;
            }
            if (action.equals("main")) { showMain(player); return; }
            if (action.equals("info")) { showInfo(player); return; }
            if (action.equals("leaderboard:refresh")) { openLeaderboard(player); return; }
            if (action.equals("leaderboard:close")) return;
            if (action.equals("start")) { startMatch(player); return; }
            if (action.startsWith("page:")) {
                String page = action.substring(5);
                switch (page) {
                    case "core" -> showCore(player);
                    case "more" -> showMore(player);
                    case "presets" -> showPresets(player);
                    case "world" -> showWorld(player);
                    case "generation" -> showGeneration(player);
                    default -> showScenarioPage(player, page, 0);
                }
                return;
            }
            if (action.startsWith("scenario-page:")) {
                String[] parts = action.split(":", 3);
                showScenarioPage(player, parts[1], Integer.parseInt(parts[2]));
                return;
            }
            if (action.startsWith("scenario:")) {
                String id = action.substring("scenario:".length());
                settings.setScenarioEnabled(id, !scenarios.enabled(id));
                String group = category(id);
                List<ScenarioManager.Scenario> groupScenarios = scenarios.scenarios().stream()
                    .filter(scenario -> scenario.category().equals(group)).toList();
                int index = groupScenarios.stream().map(ScenarioManager.Scenario::id).toList().indexOf(id);
                showScenarioPage(player, group, Math.max(0, index / 3 * 3));
                return;
            }
            if (action.startsWith("preset:")) { applyPreset(player, action.substring(7)); return; }
            if (action.equals("core:random-killer")) {
                settings.set("mecanicas.random-killer", !settings.bool("mecanicas.random-killer"));
                showCore(player); return;
            }
            if (action.equals("core:health-regen")) {
                boolean enabled = !settings.naturalHealthRegeneration();
                settings.set("mecanicas.regeneracion-natural-salud", enabled);
                if (worlds.world() != null) worlds.world().setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, enabled);
                showCore(player); return;
            }
            if (action.equals("core:topology")) {
                settings.set("topologia", settings.topology() == Settings.Topology.STANDALONE ? "PROXY" : "STANDALONE");
                showCore(player); return;
            }
            if (action.equals("core:combat-expiry")) {
                settings.set("mecanicas.combat-logger-expiracion",
                    settings.string("mecanicas.combat-logger-expiracion").equals("AUTO_DEATH") ? "FORFEIT" : "AUTO_DEATH");
                showCore(player); return;
            }
            if (action.equals("core:noclean-duration")) {
                int next = switch (settings.noCleanSeconds()) { case 15 -> 30; case 30 -> 45; case 45 -> 60; default -> 15; };
                settings.set("escenarios.no-clean-segundos", next);
                showCore(player); return;
            }
            if (action.equals("world:pregame-down")) settings.set("pre-game-seconds", Math.max(0, settings.integer("pre-game-seconds") - 15));
            else if (action.equals("world:pregame-up")) settings.set("pre-game-seconds", Math.min(600, settings.integer("pre-game-seconds") + 15));
            else if (action.equals("world:radius-down")) changeRadius(-100);
            else if (action.equals("world:radius-up")) changeRadius(100);
            else if (action.equals("world:seed")) settings.set("mundo.semilla", java.util.concurrent.ThreadLocalRandom.current().nextLong());
            else if (action.equals("generation:start")) generation.start(settings.integer("mundo.radio"));
            else if (action.equals("generation:pause")) generation.pause();
            else if (action.equals("generation:resume")) generation.resume();
            else if (action.equals("generation:cancel")) generation.cancel();
            if (action.startsWith("generation:")) showGeneration(player); else showWorld(player);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            throw exception;
        }
    }

    private void changeRadius(int delta) {
        if (!generation.ready()) throw new IllegalStateException("Wait for generation state to restore before changing the radius");
        PregenerationManager.Progress progress = generation.progress();
        if (progress != null && (progress.state() == PregenerationManager.State.RUNNING
            || progress.state() == PregenerationManager.State.PAUSED)) {
            throw new IllegalStateException("Cancel or complete pregeneration before changing the radius");
        }
        int separation = settings.integer("mundo.min-distancia-scatter");
        var phases = settings.borderSchedule().phases();
        int minimum = Math.max(128, settings.scatterBorderInset() + (separation + 1) / 2);
        if (!phases.isEmpty()) minimum = Math.max(minimum,
            phases.stream().mapToInt(com.blackbone.uhccore.domain.BorderPhase::targetRadius).max().orElse(0) + 1);
        int radius = Math.clamp(settings.integer("mundo.radio") + delta, minimum, 20000);
        settings.setWorldRadius(radius);
        if (worlds.world() != null && game.editable()) worlds.resetBorder();
    }

    private void startMatch(Player admin) {
        if (!generation.ready()) { locales.send(admin, "match.restoring"); return; }
        PregenerationManager.Progress progress = generation.progress();
        if (progress != null && (progress.state() == PregenerationManager.State.RUNNING
            || progress.state() == PregenerationManager.State.PAUSED)) {
            locales.send(admin, "match.generating"); return;
        }
        if (game.queuedCount() < 2) { locales.send(admin, "match.queue-insufficient"); return; }
        if (!game.begin()) locales.send(admin, "match.already-active");
        else locales.send(admin, "match.start-accepted");
    }

    private void applyPreset(Player player, String preset) {
        Set<String> enabled = new LinkedHashSet<>();
        switch (preset) {
            case "uhc-run" -> enabled.addAll(Set.of("cutclean", "hastey-boys", "timber", "timebomb", "no-clean"));
            case "meetup" -> enabled.addAll(Set.of("cutclean", "fireless", "no-fall", "cold-weapons", "golden-heads"));
            case "chaos" -> enabled.addAll(Set.of("flower-power", "double-ores", "infinite-enchanter", "switcheroo"));
            case "vanilla-plus" -> enabled.add("vanilla-plus");
            default -> throw new IllegalArgumentException("Unknown UHC preset");
        }
        String label = switch (preset) {
            case "uhc-run" -> "UHC_RUN";
            case "meetup" -> "MEETUP";
            case "chaos" -> "CAOS";
            default -> "VANILLA_PLUS";
        };
        settings.applyScenarioPreset(label, enabled);
        locales.send(player, "scenario.preset-applied", "preset", label);
        showInfo(player);
    }

    private String category(String id) {
        return scenarios.scenarios().stream().filter(scenario -> scenario.id().equals(id))
            .map(ScenarioManager.Scenario::category).findFirst().orElse("mineria");
    }

}

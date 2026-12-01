package com.blackbone.uhccore.config;

import com.blackbone.uhccore.domain.BorderPhase;
import com.blackbone.uhccore.domain.BorderSchedule;
import com.blackbone.uhccore.domain.OreVeinRules;
import com.blackbone.uhccore.domain.ProtocolPolicy;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/** All mutating methods run on Paper's main thread. Writes are atomic to survive restarts. */
public final class Settings {
    public enum Topology { STANDALONE, PROXY }
    private final File file;
    private final Logger logger;
    private final YamlConfiguration yaml;

    public Settings(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    public String string(String key) { return yaml.getString(key, ""); }
    public int integer(String key) { return yaml.getInt(key); }
    public boolean bool(String key) { return yaml.getBoolean(key); }
    public double decimal(String key) {
        return switch (key) {
            case "escenarios.probabilidad-manzana-vanilla-plus" -> yaml.getDouble(key, 0.08);
            case "escenarios.probabilidad-pedernal-vanilla-plus" -> yaml.getDouble(key, 0.15);
            default -> yaml.getDouble(key);
        };
    }
    public int noCleanSeconds() { return yaml.getInt("escenarios.no-clean-segundos", 30); }
    public int initialSaturationSeconds() { return yaml.getInt("mecanicas.saturacion-inicial-segundos", 480); }
    public int scatterBorderInset() { return yaml.getInt("mundo.margen-seguridad-borde", 64); }
    public long seed() { return yaml.getLong("mundo.semilla"); }
    public boolean naturalHealthRegeneration() { return yaml.getBoolean("mecanicas.regeneracion-natural-salud", false); }
    public OreVeinRules.Mode oreVeinMode() {
        return OreVeinRules.Mode.valueOf(yaml.getString("mundo.venas.modo", "VANILLA").toUpperCase(java.util.Locale.ROOT));
    }
    public double oreVeinSizeMultiplier() { return yaml.getDouble("mundo.venas.multiplicador-tamano", 2.0); }
    public int extraCavesPerChunk() { return yaml.getInt("mundo.cuevas.extra-por-chunk", 0); }
    public double oreVeinDropMultiplier() { return oreVeinMode() == OreVeinRules.Mode.SMALL_BONUS
        ? yaml.getDouble("mundo.venas.multiplicador-drop", 2.0) : 1.0; }
    public String proxyRole() { return yaml.getString("proxy-role", "LOBBY").toUpperCase(java.util.Locale.ROOT); }
    public String proxyUhcServer() { return yaml.getString("proxy-uhc", "uhc").trim(); }
    public String proxyLobbyServer() { return yaml.getString("proxy-lobby", "lobby").trim(); }
    public boolean proxyAutoQueue() { return yaml.getBoolean("proxy-auto-queue", true); }
    public Topology topology() { return Topology.valueOf(string("topologia").toUpperCase(java.util.Locale.ROOT)); }
    public String preset() { return yaml.getString("escenarios.preajuste", "PERSONALIZADO"); }

    public boolean scenarioEnabled(String id) {
        requireKnownScenario(id);
        return switch (id) {
            case "timebomb" -> bool("mecanicas.timebomb");
            case "golden-heads" -> bool("mecanicas.golden-heads");
            default -> yaml.getBoolean("escenarios.activos." + id, false);
        };
    }

    public void setScenarioEnabled(String id, boolean enabled) {
        requireKnownScenario(id);
        if (enabled && java.util.Set.of("double-ores", "triple-ores", "double-or-nothing").contains(id)) {
            for (String alternative : java.util.List.of("double-ores", "triple-ores", "double-or-nothing")) {
                if (!alternative.equals(id)) yaml.set("escenarios.activos." + alternative, false);
            }
        }
        switch (id) {
            case "timebomb" -> yaml.set("mecanicas.timebomb", enabled);
            case "golden-heads" -> yaml.set("mecanicas.golden-heads", enabled);
            default -> yaml.set("escenarios.activos." + id, enabled);
        }
        yaml.set("escenarios.preajuste", "PERSONALIZADO");
        save();
    }

    public void applyScenarioPreset(String preset, java.util.Set<String> enabled) {
        if (preset == null || !java.util.Set.of("PERSONALIZADO", "UHC_RUN", "MEETUP", "CAOS", "VANILLA_PLUS").contains(preset)) {
            throw new IllegalArgumentException("Unknown scenario preset: " + preset);
        }
        if (enabled == null || !ScenarioIds.ALL.containsAll(enabled)) {
            throw new IllegalArgumentException("Preset contains an unknown scenario ID");
        }
        if (java.util.stream.Stream.of("double-ores", "triple-ores", "double-or-nothing")
            .filter(enabled::contains).count() > 1) {
            throw new IllegalArgumentException("Ore drop modes are mutually exclusive");
        }
        for (String id : ScenarioIds.ALL) {
            switch (id) {
                case "timebomb" -> yaml.set("mecanicas.timebomb", enabled.contains(id));
                case "golden-heads" -> yaml.set("mecanicas.golden-heads", enabled.contains(id));
                default -> yaml.set("escenarios.activos." + id, enabled.contains(id));
            }
        }
        yaml.set("escenarios.preajuste", preset);
        save();
    }

    private static void requireKnownScenario(String id) {
        if (id == null || !ScenarioIds.ALL.contains(id)) throw new IllegalArgumentException("Unknown scenario ID: " + id);
    }

    /** Stable list shared by settings migration, presets and the in-game scenario browser. */
    public static final class ScenarioIds {
        private ScenarioIds() { }
        public static final java.util.List<String> ALL = java.util.List.of(
            "cutclean", "hastey-boys", "timber", "double-ores", "triple-ores", "double-or-nothing",
            "barebones", "diamondless", "goldless", "blood-diamonds", "timebomb", "no-clean",
            "golden-heads", "fireless", "cold-weapons", "no-fall", "bowless", "horseless",
            "maceless", "spearless", "switcheroo", "bleeding-sweets", "flower-power",
            "infinite-enchanter", "vanilla-plus");
    }

    public BorderSchedule borderSchedule() {
        List<BorderPhase> phases = new ArrayList<>();
        for (var map : yaml.getMapList("borde.fases")) {
            phases.add(new BorderPhase(number(map.get("inicio")), number(map.get("duracion")), number(map.get("radio"))));
        }
        return new BorderSchedule(integer("mundo.radio"), phases);
    }

    private static int number(Object value) {
        if (value instanceof Number number) return number.intValue();
        throw new IllegalArgumentException("Border phase must contain numeric fields");
    }

    public void setPhases(BorderSchedule schedule) {
        if (schedule.initialRadius() != integer("mundo.radio")) throw new IllegalArgumentException("World radius changed");
        List<java.util.Map<String, Object>> list = new ArrayList<>();
        for (BorderPhase phase : schedule.phases()) {
            list.add(java.util.Map.of("inicio", phase.startSeconds(), "duracion", phase.durationSeconds(), "radio", phase.targetRadius()));
        }
        set("borde.fases", list);
    }

    /** Validates scatter safety and shrink phases before persisting an exact initial border radius. */
    public void setWorldRadius(int radius) {
        int inset = scatterBorderInset();
        int separation = integer("mundo.min-distancia-scatter");
        if (radius < 128 || radius > 20000 || inset < 16 || inset > radius - 32
            || separation < 16 || separation > 2 * (radius - inset)) {
            throw new IllegalArgumentException("World radius is incompatible with the configured scatter safety margin");
        }
        new BorderSchedule(radius, borderSchedule().phases());
        set("mundo.radio", radius);
    }

    public void set(String key, Object value) {
        yaml.set(key, value);
        save();
    }

    public void setProtocolPolicy(ProtocolPolicy policy) {
        yaml.set("compatibilidad.modo", policy.mode().name());
        yaml.set("compatibilidad.protocolo-minimo", policy.minimum());
        yaml.set("compatibilidad.protocolo-maximo", policy.maximum());
        save();
    }

    public void validate() {
        int radius = integer("mundo.radio");
        int separation = integer("mundo.min-distancia-scatter");
        int scatterInset = scatterBorderInset();
        if (radius < 128 || radius > 20000 || integer("pre-game-seconds") < 0
            || integer("pre-game-seconds") > 600 || separation < 16
            || scatterInset < 16 || scatterInset > radius - 32
            || separation > 2 * (radius - scatterInset)) {
            throw new IllegalArgumentException("World radius, safe scatter inset, separation or pregame duration is invalid");
        }
        if (initialSaturationSeconds() < 0 || initialSaturationSeconds() > 7200) {
            throw new IllegalArgumentException("Initial saturation duration must be between 0 and 7200 seconds");
        }
        String worldName = string("mundo.nombre");
        if (worldName.isBlank() || worldName.contains("/") || worldName.contains("\\")
            || worldName.equals("..") || worldName.equals(".")) {
            throw new IllegalArgumentException("Unsafe UHC world name");
        }
        if (integer("mecanicas.random-killer-recompensa-elo") < 0) {
            throw new IllegalArgumentException("Random killer Elo reward cannot be negative");
        }
        oreVeinMode();
        double veinSize = yaml.getDouble("mundo.venas.multiplicador-tamano", 2.0);
        double veinDrops = yaml.getDouble("mundo.venas.multiplicador-drop", 2.0);
        if (!Double.isFinite(veinSize) || veinSize < 1.0 || veinSize > 4.0
            || !Double.isFinite(veinDrops) || veinDrops < 1.0 || veinDrops > 8.0
            || extraCavesPerChunk() < 0 || extraCavesPerChunk() > 4) {
            throw new IllegalArgumentException("Ore vein size must be in [1,4], drop multiplier in [1,8], and extra caves in [0,4]");
        }
        double goldenHeadChance = decimal("mecanicas.golden-heads-probabilidad");
        if (!Double.isFinite(goldenHeadChance) || goldenHeadChance < 0 || goldenHeadChance > 1) {
            throw new IllegalArgumentException("Golden head chance must be in [0,1]");
        }
        if (integer("mecanicas.timebomb-segundos") < 1 || integer("mecanicas.random-killer-periodo-segundos") < 1) {
            throw new IllegalArgumentException("Mechanic timers must be positive");
        }
        double appleChance = decimal("escenarios.probabilidad-manzana-vanilla-plus");
        double flintChance = decimal("escenarios.probabilidad-pedernal-vanilla-plus");
        if (noCleanSeconds() < 1 || noCleanSeconds() > 120
            || !Double.isFinite(appleChance) || appleChance < 0 || appleChance > 1
            || !Double.isFinite(flintChance) || flintChance < 0 || flintChance > 1) {
            throw new IllegalArgumentException("Scenario duration and drop probabilities are out of range");
        }
        topology();
        if (!proxyRole().equals("LOBBY") && !proxyRole().equals("UHC")) {
            throw new IllegalArgumentException("proxy-role must be LOBBY or UHC");
        }
        for (String server : List.of(proxyLobbyServer(), proxyUhcServer())) {
            if (!server.matches("[A-Za-z0-9_-]{1,32}")) {
                throw new IllegalArgumentException("Proxy server names must use 1-32 letters, digits, underscores or hyphens");
            }
        }
        borderSchedule();
        ProtocolPolicy.Mode.valueOf(string("compatibilidad.modo").toUpperCase(java.util.Locale.ROOT));
        String expiry = string("mecanicas.combat-logger-expiracion");
        if (!expiry.equals("AUTO_DEATH") && !expiry.equals("FORFEIT")) throw new IllegalArgumentException("Unknown combat logger expiry rule");
        int floor = integer("compatibilidad.protocolo-minimo");
        if (floor < ProtocolPolicy.OLDEST_SUPPORTED) {
            logger.warning("Configured protocol floor below 1.17 (755): clamped to 755");
            set("compatibilidad.protocolo-minimo", ProtocolPolicy.OLDEST_SUPPORTED);
        }
    }

    public void save() {
        try {
            File temp = new File(file.getParentFile(), file.getName() + ".tmp");
            yaml.save(temp);
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to save " + file, ex);
        }
    }
}

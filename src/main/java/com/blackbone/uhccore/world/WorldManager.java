package com.blackbone.uhccore.world;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.domain.OreVeinRules;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldInitEvent;

/** The core never creates more than one UHC world. Seed changes apply only to a new world. */
public final class WorldManager implements Listener {
    private final Settings settings;
    private World world;
    private String populatorSignature = "";

    public WorldManager(Settings settings) { this.settings = settings; }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onWorldInit(WorldInitEvent event) {
        if (event.getWorld().getName().equals(settings.string("mundo.nombre"))) {
            configureVeinPopulator(event.getWorld());
        }
    }

    public World ensureWorld() {
        if (world != null) {
            configureVeinPopulator(world);
            return world;
        }
        String name = settings.string("mundo.nombre");
        if (name.isBlank() || name.contains("/") || name.contains("\\") || name.equals("..") || name.equals(".")) {
            throw new IllegalArgumentException("Unsafe UHC world name");
        }
        world = Bukkit.getWorld(name);
        if (world == null) {
            WorldCreator creator = new WorldCreator(name).environment(World.Environment.NORMAL);
            if (settings.seed() != 0) creator.seed(settings.seed());
            world = creator.createWorld();
        }
        if (world == null) throw new IllegalStateException("Paper could not create UHC world");
        configureVeinPopulator(world);
        // Apply the independently configurable health rule even when a world already exists.
        world.setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, settings.naturalHealthRegeneration());
        world.setGameRule(GameRules.PVP, true);
        world.setGameRule(GameRules.IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRules.KEEP_INVENTORY, false);
        configureBorder(world);
        return world;
    }

    public World world() { return world; }
    public int radiusBlocks() { return settings.integer("mundo.radio"); }

    private void configureVeinPopulator(World target) {
        OreVeinRules.Mode mode = settings.oreVeinMode();
        int extraCaves = settings.extraCavesPerChunk();
        String signature = mode + ":" + settings.oreVeinSizeMultiplier() + ":"
            + settings.oreVeinDropMultiplier() + ":" + extraCaves;
        if (signature.equals(populatorSignature)) return;
        String className = OreVeinPopulator.class.getName();
        target.getPopulators().removeIf(populator -> populator.getClass().getName().equals(className));
        if (mode != OreVeinRules.Mode.VANILLA || extraCaves > 0) {
            target.getPopulators().add(new OreVeinPopulator(settings));
        }
        populatorSignature = signature;
    }

    private void configureBorder(World target) {
        target.getWorldBorder().setCenter(0, 0);
        target.getWorldBorder().setSize(settings.integer("mundo.radio") * 2.0);
    }

    public void resetBorder() {
        configureBorder(ensureWorld());
    }
}

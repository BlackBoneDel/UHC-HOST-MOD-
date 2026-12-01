package com.blackbone.uhccore.world;

import com.blackbone.uhccore.config.Settings;
import com.blackbone.uhccore.domain.OreVeinRules;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

/**
 * Optional post-generation worldgen pass for naturally generated ore clusters and short caves,
 * limited to the central new chunk. Paper's LimitedRegion API keeps concurrent generation safe.
 */
public final class OreVeinPopulator extends BlockPopulator {
    private record Cell(int x, int y, int z) { }
    private interface BlockAccess {
        Material type(int x, int y, int z);
        void setType(int x, int y, int z, Material material);
    }
    private static final int[][] DIRECTIONS = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private final OreVeinRules.Mode mode;
    private final double sizeMultiplier;
    private final int extraCavesPerChunk;

    public OreVeinPopulator(Settings settings) {
        this(settings.oreVeinMode(), settings.oreVeinSizeMultiplier(), settings.extraCavesPerChunk());
    }

    public OreVeinPopulator(OreVeinRules.Mode mode, double sizeMultiplier) {
        this(mode, sizeMultiplier, 0);
    }

    public OreVeinPopulator(OreVeinRules.Mode mode, double sizeMultiplier, int extraCavesPerChunk) {
        this.mode = java.util.Objects.requireNonNull(mode);
        if (!Double.isFinite(sizeMultiplier) || sizeMultiplier < 1.0 || sizeMultiplier > 4.0
            || extraCavesPerChunk < 0 || extraCavesPerChunk > 4) {
            throw new IllegalArgumentException("Ore vein size must be in [1,4] and extra caves in [0,4]");
        }
        this.sizeMultiplier = sizeMultiplier;
        this.extraCavesPerChunk = extraCavesPerChunk;
    }

    @Override
    public void populate(WorldInfo worldInfo, Random random, int chunkX, int chunkZ, LimitedRegion region) {
        if ((mode == OreVeinRules.Mode.VANILLA && extraCavesPerChunk == 0)
            || worldInfo.getEnvironment() != World.Environment.NORMAL) return;
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;
        populateArea(random, worldInfo.getMinHeight(), worldInfo.getMaxHeight(), new BlockAccess() {
            @Override public Material type(int x, int y, int z) { return region.getType(baseX + x, y, baseZ + z); }
            @Override public void setType(int x, int y, int z, Material material) {
                int absoluteX = baseX + x;
                int absoluteZ = baseZ + z;
                BlockState state = region.getBlockState(absoluteX, y, absoluteZ);
                state.setType(material);
                region.setBlockState(absoluteX, y, absoluteZ, state);
            }
        });
    }

    /** Test adapter for MockBukkit; production generation uses the LimitedRegion overload above. */
    void populateChunk(World world, Random random, Chunk chunk) {
        if ((mode == OreVeinRules.Mode.VANILLA && extraCavesPerChunk == 0)
            || world.getEnvironment() != World.Environment.NORMAL) return;
        populateArea(random, world.getMinHeight(), world.getMaxHeight(), new BlockAccess() {
            @Override public Material type(int x, int y, int z) { return chunk.getBlock(x, y, z).getType(); }
            @Override public void setType(int x, int y, int z, Material material) {
                chunk.getBlock(x, y, z).setType(material, false);
            }
        });
    }

    private void populateArea(Random random, int minY, int maxY, BlockAccess blocks) {
        if (mode != OreVeinRules.Mode.VANILLA) {
            Set<Integer> visited = new HashSet<>();
            for (int y = minY; y < maxY; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int index = index(x, y, z, minY);
                        if (visited.contains(index)) continue;
                        Material ore = blocks.type(x, y, z);
                        if (!isOre(ore)) continue;
                        List<Cell> vein = collectVein(blocks, x, y, z, minY, maxY, ore, visited);
                        if (vein.isEmpty()) continue;
                        if (mode == OreVeinRules.Mode.LARGE) {
                            enlarge(blocks, random, vein, ore, minY, maxY, visited);
                        } else {
                            shrink(blocks, random, vein, ore, minY, maxY);
                        }
                    }
                }
            }
        }
        if (extraCavesPerChunk > 0) carveExtraCaves(random, minY, maxY, blocks);
    }

    private void carveExtraCaves(Random random, int minY, int maxY, BlockAccess blocks) {
        int lowest = Math.max(minY + 12, -48);
        int highest = Math.min(maxY - 16, 40);
        if (highest <= lowest) return;
        for (int cave = 0; cave < extraCavesPerChunk; cave++) {
            double x = 1.5 + random.nextDouble() * 13.0;
            double z = 1.5 + random.nextDouble() * 13.0;
            double y = lowest + random.nextInt(highest - lowest + 1);
            double yaw = random.nextDouble() * Math.PI * 2.0;
            double pitch = (random.nextDouble() - 0.5) * 0.35;
            int length = 10 + random.nextInt(15);
            for (int step = 0; step < length; step++) {
                double radius = 1.1 + random.nextDouble() * 0.7;
                int extent = (int) Math.ceil(radius);
                int centerX = (int) Math.floor(x);
                int centerY = (int) Math.floor(y);
                int centerZ = (int) Math.floor(z);
                for (int dy = -extent; dy <= extent; dy++) {
                    for (int dz = -extent; dz <= extent; dz++) {
                        for (int dx = -extent; dx <= extent; dx++) {
                            if ((dx * dx + dy * dy + dz * dz) / (radius * radius) > 1.0) continue;
                            int bx = centerX + dx;
                            int by = centerY + dy;
                            int bz = centerZ + dz;
                            if (bx < 0 || bx > 15 || bz < 0 || bz > 15 || by <= minY + 1 || by >= maxY - 1) continue;
                            Material type = blocks.type(bx, by, bz);
                            if ((type == Material.STONE || type == Material.DEEPSLATE)
                                && safeFromFluid(blocks, bx, by, bz, minY, maxY)) {
                                blocks.setType(bx, by, bz, Material.CAVE_AIR);
                            }
                        }
                    }
                }
                x += Math.cos(yaw) * 0.9;
                z += Math.sin(yaw) * 0.9;
                y += Math.sin(pitch) * 0.45;
                yaw += (random.nextDouble() - 0.5) * 0.25;
                pitch = Math.clamp(pitch + (random.nextDouble() - 0.5) * 0.08, -0.3, 0.3);
                y = Math.clamp(y, lowest, highest);
            }
        }
    }

    private boolean safeFromFluid(BlockAccess blocks, int x, int y, int z, int minY, int maxY) {
        for (int[] direction : DIRECTIONS) {
            int nx = x + direction[0];
            int ny = y + direction[1];
            int nz = z + direction[2];
            if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < minY || ny >= maxY) continue;
            Material neighbor = blocks.type(nx, ny, nz);
            if (neighbor == Material.WATER || neighbor == Material.LAVA) return false;
        }
        return true;
    }

    private List<Cell> collectVein(BlockAccess blocks, int x, int y, int z, int minY, int maxY,
                                   Material ore, Set<Integer> visited) {
        List<Cell> cells = new ArrayList<>();
        ArrayDeque<Cell> pending = new ArrayDeque<>();
        pending.add(new Cell(x, y, z));
        visited.add(index(x, y, z, minY));
        while (!pending.isEmpty()) {
            Cell cell = pending.removeFirst();
            if (blocks.type(cell.x(), cell.y(), cell.z()) != ore) continue;
            cells.add(cell);
            for (int[] direction : DIRECTIONS) {
                int nx = cell.x() + direction[0];
                int ny = cell.y() + direction[1];
                int nz = cell.z() + direction[2];
                if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < minY || ny >= maxY) continue;
                int nextIndex = index(nx, ny, nz, minY);
                if (!visited.contains(nextIndex) && blocks.type(nx, ny, nz) == ore) {
                    visited.add(nextIndex);
                    pending.addLast(new Cell(nx, ny, nz));
                }
            }
        }
        return cells;
    }

    private void enlarge(BlockAccess blocks, Random random, List<Cell> vein, Material ore, int minY, int maxY,
                         Set<Integer> visited) {
        int target = OreVeinRules.targetSize(vein.size(), OreVeinRules.Mode.LARGE,
            sizeMultiplier);
        int additions = target - vein.size();
        if (additions <= 0) return;
        List<Cell> frontier = new ArrayList<>(vein);
        int attempts = Math.max(12, additions * 16);
        int made = 0;
        Material host = hostStone(ore);
        for (int attempt = 0; attempt < attempts && made < additions; attempt++) {
            Cell anchor = frontier.get(random.nextInt(frontier.size()));
            int[] direction = DIRECTIONS[random.nextInt(DIRECTIONS.length)];
            int x = anchor.x() + direction[0];
            int y = anchor.y() + direction[1];
            int z = anchor.z() + direction[2];
            if (x < 0 || x > 15 || z < 0 || z > 15 || y < minY || y >= maxY) continue;
            if (blocks.type(x, y, z) != host) continue;
            blocks.setType(x, y, z, ore);
            Cell added = new Cell(x, y, z);
            frontier.add(added);
            visited.add(index(x, y, z, minY));
            made++;
        }
    }

    private void shrink(BlockAccess blocks, Random random, List<Cell> vein, Material ore, int minY, int maxY) {
        int target = OreVeinRules.targetSize(vein.size(), OreVeinRules.Mode.SMALL_BONUS,
            sizeMultiplier);
        if (target >= vein.size()) return;
        Set<Integer> original = new HashSet<>();
        for (Cell cell : vein) original.add(index(cell.x(), cell.y(), cell.z(), minY));

        // Keep a connected, randomized subset so small-vein mode does not leave scattered single ores.
        List<Cell> kept = new ArrayList<>();
        Set<Integer> keepIndices = new HashSet<>();
        ArrayDeque<Cell> frontier = new ArrayDeque<>();
        Cell first = vein.get(random.nextInt(vein.size()));
        kept.add(first);
        keepIndices.add(index(first.x(), first.y(), first.z(), minY));
        frontier.add(first);
        while (kept.size() < target && !frontier.isEmpty()) {
            Cell cell = frontier.removeFirst();
            List<Cell> neighbors = new ArrayList<>(6);
            for (int[] direction : DIRECTIONS) {
                int x = cell.x() + direction[0];
                int y = cell.y() + direction[1];
                int z = cell.z() + direction[2];
                if (x < 0 || x > 15 || z < 0 || z > 15 || y < minY || y >= maxY) continue;
                int key = index(x, y, z, minY);
                if (original.contains(key) && !keepIndices.contains(key)) neighbors.add(new Cell(x, y, z));
            }
            while (!neighbors.isEmpty() && kept.size() < target) {
                Cell next = neighbors.remove(random.nextInt(neighbors.size()));
                int key = index(next.x(), next.y(), next.z(), minY);
                if (keepIndices.add(key)) {
                    kept.add(next);
                    frontier.addLast(next);
                }
            }
        }
        Material host = hostStone(ore);
        for (Cell cell : vein) {
            if (!keepIndices.contains(index(cell.x(), cell.y(), cell.z(), minY))) {
                blocks.setType(cell.x(), cell.y(), cell.z(), host);
            }
        }
    }

    private static boolean isOre(Material material) {
        String name = material.name();
        return name.endsWith("_ORE") && !name.equals("NETHER_GOLD_ORE");
    }

    private static Material hostStone(Material ore) {
        return ore.name().startsWith("DEEPSLATE_") ? Material.DEEPSLATE : Material.STONE;
    }

    private static int index(int x, int y, int z, int minY) {
        return ((y - minY) << 8) | (z << 4) | x;
    }
}

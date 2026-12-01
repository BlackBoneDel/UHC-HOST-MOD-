package com.blackbone.uhccore.domain;

import java.util.ArrayList;
import java.util.List;

/** Pure size/drop rules shared by the chunk populator, ore drops, and unit tests. */
public final class OreVeinRules {
    public enum Mode { VANILLA, LARGE, SMALL_BONUS }

    private OreVeinRules() { }

    public static int targetSize(int vanillaSize, Mode mode, double sizeMultiplier) {
        if (vanillaSize < 1 || mode == null || !Double.isFinite(sizeMultiplier)
            || sizeMultiplier < 1.0 || sizeMultiplier > 4.0) {
            throw new IllegalArgumentException("Invalid ore vein size configuration");
        }
        return switch (mode) {
            case VANILLA -> vanillaSize;
            case LARGE -> Math.max(vanillaSize, (int) Math.ceil(vanillaSize * sizeMultiplier));
            case SMALL_BONUS -> Math.max(1, (int) Math.ceil(vanillaSize / sizeMultiplier));
        };
    }

    /** Returns the desired total before splitting it into legal item stacks. */
    public static int dropAmount(int vanillaAmount, double scenarioMultiplier, double veinBonusMultiplier) {
        if (vanillaAmount < 0 || !Double.isFinite(scenarioMultiplier) || scenarioMultiplier < 1.0
            || scenarioMultiplier > 3.0 || !Double.isFinite(veinBonusMultiplier)
            || veinBonusMultiplier < 1.0 || veinBonusMultiplier > 8.0) {
            throw new IllegalArgumentException("Invalid ore drop configuration");
        }
        long result = Math.round(vanillaAmount * scenarioMultiplier * veinBonusMultiplier);
        return (int) Math.min(Integer.MAX_VALUE, result);
    }

    public static List<Integer> stackAmounts(int total, int maximumStackSize) {
        if (total < 0 || maximumStackSize < 1) throw new IllegalArgumentException("Invalid item stack split");
        List<Integer> amounts = new ArrayList<>();
        int remaining = total;
        while (remaining > 0) {
            int amount = Math.min(remaining, maximumStackSize);
            amounts.add(amount);
            remaining -= amount;
        }
        return List.copyOf(amounts);
    }
}

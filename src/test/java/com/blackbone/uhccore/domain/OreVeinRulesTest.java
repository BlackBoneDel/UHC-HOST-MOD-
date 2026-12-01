package com.blackbone.uhccore.domain;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class OreVeinRulesTest {
    @Test void largeModeIncreasesTheActualConnectedVeinTarget() {
        assertEquals(12, OreVeinRules.targetSize(6, OreVeinRules.Mode.LARGE, 2.0));
        assertEquals(6, OreVeinRules.targetSize(6, OreVeinRules.Mode.VANILLA, 2.0));
    }

    @Test void smallBonusModeReducesVeinSizeWithoutRemovingTheFinalOre() {
        assertEquals(3, OreVeinRules.targetSize(6, OreVeinRules.Mode.SMALL_BONUS, 2.0));
        assertEquals(1, OreVeinRules.targetSize(1, OreVeinRules.Mode.SMALL_BONUS, 4.0));
    }

    @Test void bonusDropsStackWithDoubleAndTripleOreScenarioMultipliers() {
        assertEquals(4, OreVeinRules.dropAmount(1, 1.0, 4.0));
        assertEquals(12, OreVeinRules.dropAmount(2, 3.0, 2.0));
        assertEquals(5, OreVeinRules.dropAmount(5, 1.0, 1.0));
    }

    @Test void boostedDropsAreSplitIntoValidStacksWithoutLosingTheTotal() {
        assertEquals(java.util.List.of(64, 64, 2), OreVeinRules.stackAmounts(130, 64));
        assertEquals(java.util.List.of(1), OreVeinRules.stackAmounts(1, 64));
        assertEquals(java.util.List.of(), OreVeinRules.stackAmounts(0, 64));
        assertThrows(IllegalArgumentException.class, () -> OreVeinRules.stackAmounts(1, 0));
    }

    @Test void invalidSizesAndMultipliersAreRejected() {
        assertThrows(IllegalArgumentException.class,
            () -> OreVeinRules.targetSize(0, OreVeinRules.Mode.LARGE, 2.0));
        assertThrows(IllegalArgumentException.class,
            () -> OreVeinRules.targetSize(4, OreVeinRules.Mode.SMALL_BONUS, 0.5));
        assertThrows(IllegalArgumentException.class,
            () -> OreVeinRules.dropAmount(1, 4.0, 1.0));
        assertThrows(IllegalArgumentException.class,
            () -> OreVeinRules.dropAmount(-1, 1.0, 2.0));
    }
}

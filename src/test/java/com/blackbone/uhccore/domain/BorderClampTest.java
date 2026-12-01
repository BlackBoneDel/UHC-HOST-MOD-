package com.blackbone.uhccore.domain;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class BorderClampTest {
    @Test void leavesPlayersInsideTheNewBorderExactlyWhereTheyAre() {
        assertEquals(new BorderClamp.Point(120, -340),
            BorderClamp.nearestInside(120, -340, 0, 0, 500));
        assertEquals(new BorderClamp.Point(0, 500),
            BorderClamp.nearestInside(0, 500, 0, 0, 500));
    }

    @Test void clampsOnlyOutOfBoundsAxesToNearestEdgeOrCorner() {
        assertEquals(new BorderClamp.Point(500, 320),
            BorderClamp.nearestInside(760, 320, 0, 0, 500));
        assertEquals(new BorderClamp.Point(-500, 500),
            BorderClamp.nearestInside(-810, 740, 0, 0, 500));
        assertEquals(new BorderClamp.Point(40.01, -20.01),
            BorderClamp.nearestInside(900, -900, 40, -20, 0.01));
    }

    @Test void rejectsInvalidBorderGeometry() {
        assertThrows(IllegalArgumentException.class,
            () -> BorderClamp.nearestInside(0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> BorderClamp.nearestInside(Double.NaN, 0, 0, 0, 10));
    }
}

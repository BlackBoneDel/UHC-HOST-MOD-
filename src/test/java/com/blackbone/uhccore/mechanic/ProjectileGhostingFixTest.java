package com.blackbone.uhccore.mechanic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

class ProjectileGhostingFixTest {
    @Test void sweptBoxesFindAThinTargetBetweenTheDiscreteEndpoints() {
        var arrowStart = new ProjectileGhostingFix.Box(0, 0, 0, 0.1, 0.1, 0.1);
        var arrowEnd = arrowStart.move(10, 0, 0);
        var player = new ProjectileGhostingFix.Box(4.95, -0.5, -0.5, 5.55, 1.3, 0.5);

        assertFalse(arrowStart.intersects(player));
        assertFalse(arrowEnd.intersects(player));
        assertTrue(ProjectileGhostingFix.sweptOverlap(arrowStart, arrowEnd, player, player, 24));
    }

    @Test void sweptBoxesRejectSeparatedPaths() {
        var arrowStart = new ProjectileGhostingFix.Box(0, 0, 0, 0.1, 0.1, 0.1);
        var arrowEnd = arrowStart.move(10, 0, 0);
        var playerStart = new ProjectileGhostingFix.Box(4.95, 3, 0, 5.55, 4.8, 0.5);
        var playerEnd = playerStart.move(0, 0, 0);

        assertFalse(ProjectileGhostingFix.sweptOverlap(arrowStart, arrowEnd, playerStart, playerEnd, 24));
    }

    @Test void movingPlayerAndProjectileAreInterpolatedTogether() {
        var projectile = new ProjectileGhostingFix.Box(0, 0, 0, 0.1, 0.1, 0.1);
        var stationaryProjectile = projectile.move(5, 0, 0);
        var playerStart = new ProjectileGhostingFix.Box(4, 0, 0, 4.6, 1.8, 0.6);
        var playerEnd = playerStart.move(2, 0, 0);

        assertTrue(ProjectileGhostingFix.sweptOverlap(
                stationaryProjectile, stationaryProjectile, playerStart, playerEnd, 6));
    }

    @Test void subdivisionCountIsBoundedForExtremeVelocity() {
        assertEquals(6, ProjectileGhostingFix.cutsFor(new Vector(0.2, 0, 0)));
        assertEquals(48, ProjectileGhostingFix.cutsFor(new Vector(1000, 0, 0)));
    }
}

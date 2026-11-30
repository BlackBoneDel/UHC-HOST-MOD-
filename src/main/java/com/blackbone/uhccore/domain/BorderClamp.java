package com.blackbone.uhccore.domain;

/** Geometry helpers for the square border used by Minecraft's WorldBorder. */
public final class BorderClamp {
    public record Point(double x, double z) { }

    private BorderClamp() { }

    /** Returns the nearest point inside the border square, leaving in-bounds coordinates untouched. */
    public static Point nearestInside(double x, double z, double centerX, double centerZ, double radius) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(centerX)
            || !Double.isFinite(centerZ) || !Double.isFinite(radius) || radius <= 0) {
            throw new IllegalArgumentException("Border coordinates and radius must be finite; radius must be positive");
        }
        return new Point(Math.clamp(x, centerX - radius, centerX + radius),
            Math.clamp(z, centerZ - radius, centerZ + radius));
    }
}

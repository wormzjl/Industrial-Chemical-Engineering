package com.wormzjl.icheme.client.model;

/**
 * The equipment gloss law's game side (batch 2026-11-18-equipment-reflections, REFLECTION_PASS_REVIEW.md sections 2 and
 * 13): the constants and the celestial light the renderer passes to {@code equipment_reflection.fsh} as uniforms. The
 * per-fragment law is the shader's; its Java twin, which the tests and {@code tools/reflection-render} use, is
 * {@code ReflectionLawMirror} in the test sources. No Minecraft class.
 */
public final class ReflectionLaw {
    /** The moon's highlight against the sun's. */
    public static final double MOON = .08;
    /** The sky light (0 to 1) over which the highlight comes in: none in shade under a roof. */
    public static final double HIGHLIGHT_SKY_FROM = 10 / 15.0, HIGHLIGHT_SKY_TO = 14 / 15.0;
    /** The share of the range over which the pass fades to nothing at its far edge. */
    public static final double FADE = .25;

    private ReflectionLaw() {
    }

    /** GLSL's smoothstep. */
    public static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0, Math.min(1, (x - edge0) / (edge1 - edge0)));
        return t * t * (3 - 2 * t);
    }

    /**
     * The light the highlight comes from: the sun at {@code sunAngle} (radians, {@code Level.getSunAngle}; vanilla's sun
     * at {@code (-sin a, cos a, 0)}, up at noon, east at dawn), or the moon opposite it while the sun is down; and its
     * strength, the sun's 1 and the moon's {@link #MOON}, eased in over the first 0.15 of height above the horizon and
     * taken away by rain ({@code rain} 0 to 1). Returns x, y, z, strength.
     */
    public static double[] celestial(double sunAngle, double rain) {
        double x = -Math.sin(sunAngle), y = Math.cos(sunAngle);
        double scale = y >= 0 ? 1 : MOON;
        if (y < 0) {
            x = -x;
            y = -y;
        }
        return new double[]{x, y, 0, scale * smoothstep(-.05, .15, y) * (1 - Math.max(0, Math.min(1, rain)))};
    }
}

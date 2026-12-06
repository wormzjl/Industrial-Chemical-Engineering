package com.wormzjl.icheme.client.model;

/**
 * The equipment gloss law (batch 2026-11-18-equipment-reflections, REFLECTION_PASS_REVIEW.md sections 2 and 13), in Java:
 * {@code equipment_reflection.fsh} computes the same expressions with these constants, which the renderer passes as
 * uniforms, and {@code tools/reflection-render} draws the sheets with these methods. No Minecraft class.
 *
 * <p>The finish blends a bounded share of neutral light over the painted or bare surface. The reflected direction
 * samples a sky, horizon and ground in world space at the material's blur. Fog brightness sets their level for
 * the time and weather. A separate sun or moon highlight follows the celestial direction.
 */
public final class ReflectionLaw {
    /** The preview's horizon colour; in the game the fog colour takes its place. */
    public static final double[] HORIZON = {.93, .95, .97};
    /** The moon's highlight against the sun's. */
    public static final double MOON = .08;
    /** The sky light (0 to 1) over which the highlight comes in: none in shade under a roof. */
    public static final double HIGHLIGHT_SKY_FROM = 10 / 15.0, HIGHLIGHT_SKY_TO = 14 / 15.0;
    /** The share of the range over which the pass fades to nothing at its far edge. */
    public static final double FADE = .25;
    /** Rec. 709 luma weights: the sheen's brightness from the horizon's colour. */
    public static final double LUMA_R = .2126, LUMA_G = .7152, LUMA_B = .0722;

    private ReflectionLaw() {
    }

    /** Share of neutral light at this angle. The material limits how much tint is lost at the silhouette. */
    private static double sheen(ReflectionClass type, double cos) {
        double m = 1 - Math.max(0, Math.min(1, cos));
        return type.sheen + type.grazingGain * m * m * m;
    }

    /** GLSL's smoothstep. */
    public static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0, Math.min(1, (x - edge0) / (edge1 - edge0)));
        return t * t * (3 - 2 * t);
    }

    /** Broad neutral lighting bands, sampled by the world-space reflection direction. */
    private static double surround(double[] r, double[] horizon, double blur) {
        double spread = .19 + .56 * blur;
        double sky = smoothstep(-spread, spread, r[1]);
        double band = 1 - smoothstep(0, spread + .23, Math.abs(r[1] - .16));
        double side = .45 * r[0] + .89 * r[2];
        double sideBand = smoothstep(.15 + .40 * blur, 1, side * side);
        double luma = LUMA_R * horizon[0] + LUMA_G * horizon[1] + LUMA_B * horizon[2];
        return Math.max(0, Math.min(1, luma * (.39 + .42 * sky + .34 * band + (.34 - .18 * blur) * sideBand)));
    }

    /** The highlight: {@code max(R.L, 0)^n s}. */
    public static double highlight(double[] r, double[] light, double exponent, double strength) {
        double d = r[0] * light[0] + r[1] * light[1] + r[2] * light[2];
        return d <= 0 ? 0 : Math.pow(d, exponent) * strength;
    }

    /** The mirror direction of the view direction {@code v} (surface to eye, unit) about the unit normal {@code n}: {@code reflect(-v, n)}. */
    public static double[] reflect(double[] v, double[] n) {
        double d = v[0] * n[0] + v[1] * n[1] + v[2] * n[2];
        return new double[]{2 * d * n[0] - v[0], 2 * d * n[1] - v[1], 2 * d * n[2] - v[2]};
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

    /** The pass's strength by the fragment's distance {@code d} and the range: 1 inside, falling to 0 over the last {@link #FADE} of it. */
    public static double fade(double d, double range) {
        return 1 - smoothstep(range * (1 - FADE), range, d);
    }

    /**
     * Premultiplied reflection at one fragment from the unit normal {@code n}, the unit direction to the eye {@code v},
     * the finish, horizon colour, {@link #celestial} light, and sky light. {@code strength} includes the contact shading
     * used by the caller. The same neutral light is added to every colour channel.
     */
    public static Blend sample(double[] n, double[] v, ReflectionClass type, double[] horizon, double[] light,
                               double skyLight, double strength, double fade) {
        double cos = n[0] * v[0] + n[1] * v[1] + n[2] * v[2];
        double[] r = reflect(v, n);
        double highlight = highlight(r, light, type.exponent, type.strength) * light[3]
                * smoothstep(HIGHLIGHT_SKY_FROM, HIGHLIGHT_SKY_TO, skyLight);
        double scale = skyLight * strength * fade;
        double reflected = Math.min(sheen(type, cos) * scale, 1);
        double direct = (1 - reflected) * highlight * Math.min(scale, 1);
        return new Blend(surround(r, horizon, type.environmentBlur() / 255.0) * reflected + direct,
                1 - (reflected + direct));
    }

    /** Added reflection and the share of the original surface colour the blend keeps. */
    public record Blend(double added, double kept) {}
}

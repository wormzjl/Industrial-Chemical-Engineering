package com.wormzjl.icheme.client.model;

/**
 * The equipment gloss law's Java twin (batch 2026-11-18-equipment-reflections, REFLECTION_PASS_REVIEW.md sections 2 and
 * 13): {@code equipment_reflection.fsh} computes the same expressions with the constants of {@link ReflectionLaw}, which
 * the renderer passes as uniforms, and {@link ReflectionClass}'s finishes, which the vertices carry. {@code ReflectionLawTest}
 * checks the law against hand numbers and {@code tools/reflection-render} draws the sheets with it, so the tests, the
 * tool and the shader share one law. Test side only: the game draws the pass in the shader. No Minecraft class.
 *
 * <p>The finish blends a bounded share of neutral light over the painted or bare surface. The reflected direction
 * samples a sky, horizon and ground in world space at the material's blur. Fog brightness sets their level for
 * the time and weather. A separate sun or moon highlight follows the celestial direction.
 */
public final class ReflectionLawMirror {
    /** The preview's horizon colour; in the game the fog colour takes its place. */
    public static final double[] HORIZON = {.93, .95, .97};
    /** Rec. 709 luma weights: the sheen's brightness from the horizon's colour, as the shader's {@code dot}. */
    public static final double LUMA_R = .2126, LUMA_G = .7152, LUMA_B = .0722;

    private ReflectionLawMirror() {
    }

    /** Share of neutral light at this angle. The material limits how much tint is lost at the silhouette. */
    private static double sheen(ReflectionClass type, double cos) {
        double m = 1 - Math.max(0, Math.min(1, cos));
        return type.sheen + type.grazingGain * m * m * m;
    }

    /** Broad neutral lighting bands, sampled by the world-space reflection direction. */
    private static double surround(double[] r, double[] horizon, double blur) {
        double spread = .19 + .56 * blur;
        double sky = ReflectionLaw.smoothstep(-spread, spread, r[1]);
        double band = 1 - ReflectionLaw.smoothstep(0, spread + .23, Math.abs(r[1] - .16));
        double side = .45 * r[0] + .89 * r[2];
        double sideBand = ReflectionLaw.smoothstep(.15 + .40 * blur, 1, side * side);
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
     * The pass's strength by the fragment's distance {@code d} and the range: 1 inside, falling to 0 over the last
     * {@link ReflectionLaw#FADE} of it (the shader's {@code Fade} uniform).
     */
    public static double fade(double d, double range) {
        return 1 - ReflectionLaw.smoothstep(range * (1 - ReflectionLaw.FADE), range, d);
    }

    /**
     * Premultiplied reflection at one fragment from the unit normal {@code n}, the unit direction to the eye {@code v},
     * the finish, horizon colour, {@link ReflectionLaw#celestial} light, and sky light. {@code strength} includes the
     * contact shading used by the caller. The same neutral light is added to every colour channel.
     */
    public static Blend sample(double[] n, double[] v, ReflectionClass type, double[] horizon, double[] light,
                               double skyLight, double strength, double fade) {
        double cos = n[0] * v[0] + n[1] * v[1] + n[2] * v[2];
        double[] r = reflect(v, n);
        double highlight = highlight(r, light, type.exponent, type.strength) * light[3]
                * ReflectionLaw.smoothstep(ReflectionLaw.HIGHLIGHT_SKY_FROM, ReflectionLaw.HIGHLIGHT_SKY_TO, skyLight);
        double scale = skyLight * strength * fade;
        double reflected = Math.min(sheen(type, cos) * scale, 1);
        double direct = (1 - reflected) * highlight * Math.min(scale, 1);
        return new Blend(surround(r, horizon, type.environmentBlur() / 255.0) * reflected + direct,
                1 - (reflected + direct));
    }

    /** Added reflection and the share of the original surface colour the blend keeps. */
    public record Blend(double added, double kept) {}
}

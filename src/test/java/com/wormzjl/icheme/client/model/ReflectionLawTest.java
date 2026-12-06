package com.wormzjl.icheme.client.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The neutral satin lighting and its weather, view and distance response: the game's constants and celestial light, and the shader's Java twin. */
class ReflectionLawTest {
    private static final double E = 1e-4;
    private static final double[] NOON = ReflectionLaw.celestial(0, 0);

    @Test
    void theHighlightFollowsTheMirrorDirection() {
        double[] up = {0, 1, 0};
        var paint = ReflectionClass.PAINT;
        var steel = ReflectionClass.STEEL;
        assertEquals(.24, ReflectionLawMirror.highlight(up, up, paint.exponent, paint.strength), E);
        double a = Math.toRadians(10);
        double[] offAxis = {Math.sin(a), Math.cos(a), 0};
        assertEquals(0.13831, ReflectionLawMirror.highlight(offAxis, up, paint.exponent, paint.strength), E);
        assertEquals(0.22081, ReflectionLawMirror.highlight(offAxis, up, steel.exponent, steel.strength), E);
        assertEquals(0, ReflectionLawMirror.highlight(new double[]{0, -1, 0}, up, steel.exponent, steel.strength));
        assertArrayEquals(new double[]{0, 1, 0}, ReflectionLawMirror.reflect(new double[]{0, 1, 0}, up), E);
        double s = Math.sqrt(.5);
        assertArrayEquals(new double[]{-s, s, 0}, ReflectionLawMirror.reflect(new double[]{s, s, 0}, up), E, "a view from 45 degrees mirrors to the other side");
    }

    @Test
    void theSunAndTheMoon() {
        assertArrayEquals(new double[]{0, 1, 0, 1}, ReflectionLaw.celestial(0, 0), E, "noon: overhead, full");
        assertArrayEquals(new double[]{0, 1, 0, ReflectionLaw.MOON}, ReflectionLaw.celestial(Math.PI, 0), E, "midnight: the moon overhead, weak");
        assertEquals(0, ReflectionLaw.celestial(0, 1)[3], E, "rain takes the highlight away");
        // sunset: the sun on the horizon in the west (-x), smoothstep(-0.05, 0.15, 0) = 0.15625
        double[] dusk = ReflectionLaw.celestial(Math.PI / 2, 0);
        assertEquals(-1, dusk[0], E);
        assertEquals(.15625, dusk[3], E);
    }

    @Test
    void theRangeFadesOverItsLastQuarter() {
        assertEquals(1, ReflectionLawMirror.fade(0, 96), E);
        assertEquals(1, ReflectionLawMirror.fade(72, 96), E);
        assertEquals(.5, ReflectionLawMirror.fade(84, 96), E);
        assertEquals(0, ReflectionLawMirror.fade(96, 96), E);
    }

    @Test
    void paintRetainsItsTintAtTheSilhouette() {
        double[] face = {0, 0, 1}, tangent = {1, 0, 0};
        assertEquals(.89, sample(face, face, ReflectionClass.PAINT).kept(), E);
        assertEquals(.65, sample(face, tangent, ReflectionClass.PAINT).kept(), E);
        double[] halfway = {Math.sqrt(.75), 0, .5};
        assertEquals(.86, sample(face, halfway, ReflectionClass.PAINT).kept(), E);
        assertTrue(sample(face, tangent, ReflectionClass.GALVANISED).kept() > .8);
    }

    @Test
    void jacketHasADirectionalBandFromAboveAndBelow() {
        double a = Math.toRadians(40), base = 196 / 255.0 * .8;
        double[] wall = {0, 0, 1};
        double[] above = {0, Math.sin(a), Math.cos(a)}, below = {0, -Math.sin(a), Math.cos(a)};
        var upperView = sample(wall, above, ReflectionClass.CLADDING);
        var lowerView = sample(wall, below, ReflectionClass.CLADDING);
        // Seen from above the wall reflects the darker ground, from below the bright sky: a band, not a uniform tint.
        double upper = base * upperView.kept() + upperView.added(), lower = base * lowerView.kept() + lowerView.added();
        assertTrue(upper < base && base < lower, "upper " + upper + ", plain " + base + ", lower " + lower);
    }

    @Test
    void horizonBrightnessAndStrengthScaleTheNeutralLight() {
        double[] n = {0, 0, 1};
        var paint = ReflectionClass.PAINT;
        double one = sample(n, n, paint).added();
        assertTrue(one > 0);
        assertEquals(2 * one, ReflectionLawMirror.sample(n, n, paint, ReflectionLawMirror.HORIZON, NOON, 1, 2, 1).added(), E);
        assertEquals(0, ReflectionLawMirror.sample(n, n, paint, new double[3], NOON, 1, 1, 1).added(), E);
        var clear = new ReflectionLawMirror.Blend(0, 1);
        assertEquals(clear, ReflectionLawMirror.sample(n, n, paint, ReflectionLawMirror.HORIZON, NOON, 0, 1, 1));
        assertEquals(clear, ReflectionLawMirror.sample(n, n, paint, ReflectionLawMirror.HORIZON, NOON, 1, 1, 0));
    }

    @Test
    void aSunHighlightOverWhiteStaysWithinTheFramebufferRange() {
        double[] up = {0, 1, 0}, white = {1, 1, 1};
        for (var finish : ReflectionClass.values()) {
            var sun = ReflectionLawMirror.sample(up, up, finish, white, NOON, 1, 1, 1);
            var shade = ReflectionLawMirror.sample(up, up, finish, white, NOON, .6, 1, 1);
            assertTrue(sun.added() > shade.added(), finish.name());
            assertTrue(sun.added() + sun.kept() <= 1 + E, finish.name());
        }
    }

    private static ReflectionLawMirror.Blend sample(double[] normal, double[] view, ReflectionClass finish) {
        return ReflectionLawMirror.sample(normal, view, finish, ReflectionLawMirror.HORIZON, NOON, 1, 1, 1);
    }
}

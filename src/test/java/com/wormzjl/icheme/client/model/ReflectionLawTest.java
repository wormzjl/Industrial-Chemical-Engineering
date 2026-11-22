package com.wormzjl.icheme.client.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The neutral satin lighting and its weather, view and distance response. */
class ReflectionLawTest {
    private static final double E = 1e-4;

    @Test
    void theHighlightFollowsTheMirrorDirection() {
        double[] up = {0, 1, 0};
        var paint = ReflectionClass.PAINT;
        var steel = ReflectionClass.STEEL;
        assertEquals(.24, ReflectionLaw.highlight(up, up, paint.exponent, paint.strength), E);
        double a = Math.toRadians(10);
        double[] offAxis = {Math.sin(a), Math.cos(a), 0};
        assertEquals(0.13831, ReflectionLaw.highlight(offAxis, up, paint.exponent, paint.strength), E);
        assertEquals(0.22850, ReflectionLaw.highlight(offAxis, up, steel.exponent, steel.strength), E);
        assertEquals(0, ReflectionLaw.highlight(new double[]{0, -1, 0}, up, steel.exponent, steel.strength));
        assertArrayEquals(new double[]{0, 1, 0}, ReflectionLaw.reflect(new double[]{0, 1, 0}, up), E);
        double s = Math.sqrt(.5);
        assertArrayEquals(new double[]{-s, s, 0}, ReflectionLaw.reflect(new double[]{s, s, 0}, up), E, "a view from 45 degrees mirrors to the other side");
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
        assertEquals(1, ReflectionLaw.fade(0, 96), E);
        assertEquals(1, ReflectionLaw.fade(72, 96), E);
        assertEquals(.5, ReflectionLaw.fade(84, 96), E);
        assertEquals(0, ReflectionLaw.fade(96, 96), E);
    }

    @Test
    void paintRetainsItsTintAtTheSilhouette() {
        double[] face = {0, 0, 1}, tangent = {1, 0, 0};
        assertEquals(.89, ReflectionLaw.kept(face, face, ReflectionClass.PAINT, 1, 1, 1), E);
        assertEquals(.65, ReflectionLaw.kept(face, tangent, ReflectionClass.PAINT, 1, 1, 1), E);
        double[] halfway = {Math.sqrt(.75), 0, .5};
        assertEquals(.86, ReflectionLaw.kept(face, halfway, ReflectionClass.PAINT, 1, 1, 1), E);
        assertTrue(ReflectionLaw.kept(face, tangent, ReflectionClass.GALVANISED, 1, 1, 1) > .8);
    }

    @Test
    void jacketHasADirectionalBandFromAboveAndBelow() {
        double a = Math.toRadians(40), base = 196 / 255.0 * .8;
        double[] wall = {0, 0, 1}, noon = ReflectionLaw.celestial(0, 0);
        double[] above = {0, Math.sin(a), Math.cos(a)}, below = {0, -Math.sin(a), Math.cos(a)};
        var jacket = ReflectionClass.CLADDING;
        double up = base * ReflectionLaw.kept(wall, above, jacket, 1, 1, 1)
                + ReflectionLaw.added(wall, above, jacket, ReflectionLaw.HORIZON, noon, 1, 1, 1);
        double down = base * ReflectionLaw.kept(wall, below, jacket, 1, 1, 1)
                + ReflectionLaw.added(wall, below, jacket, ReflectionLaw.HORIZON, noon, 1, 1, 1);
        assertEquals(.49485, up, E);
        assertEquals(.69144, down, E);
    }

    @Test
    void horizonBrightnessAndStrengthScaleTheNeutralLight() {
        double[] n = {0, 0, 1}, noon = ReflectionLaw.celestial(0, 0);
        var paint = ReflectionClass.PAINT;
        double one = ReflectionLaw.added(n, n, paint, ReflectionLaw.HORIZON, noon, 1, 1, 1);
        assertEquals(.08270, one, E);
        assertEquals(2 * one, ReflectionLaw.added(n, n, paint, ReflectionLaw.HORIZON, noon, 1, 2, 1), E);
        assertEquals(0, ReflectionLaw.added(n, n, paint, new double[3], noon, 1, 1, 1), E);
        assertEquals(0, ReflectionLaw.added(n, n, paint, ReflectionLaw.HORIZON, noon, 0, 1, 1), E);
        assertEquals(1, ReflectionLaw.kept(n, n, paint, 0, 1, 1), E);
        assertEquals(0, ReflectionLaw.added(n, n, paint, ReflectionLaw.HORIZON, noon, 1, 1, 0), E);
        assertEquals(1, ReflectionLaw.kept(n, n, paint, 1, 1, 0), E);
    }
}

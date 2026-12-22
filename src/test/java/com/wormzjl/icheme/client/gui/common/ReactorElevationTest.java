package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactor's strip (batch 2026-12-11-catalyst-trickle-bed, S2.3): its layout by height and its hit tests, on the screens
 * plan's sample (2.4 m across, zones of 2, 6 and 8 m, a quench under zone 2, six thermowells) and on a short pilot vessel.
 */
class ReactorElevationTest {
    private static final ReactorElevation.Spec SAMPLE = new ReactorElevation.Spec(2.4, new double[]{2, 6, 8}, new boolean[]{false, true}, new double[]{1, 3, 6, 8.5, 12, 15.5});
    private static final ReactorElevation.Spec PILOT = new ReactorElevation.Spec(1, new double[]{3}, new boolean[0], new double[0]);

    /** The glass heights the door takes: the 320 by 240 window's, the design size's and the simulator's tallest door's. */
    private static final int[] HEIGHTS = {102, 132, 402};

    @Test void theBedStandsToScaleInsideTheStrip() {
        for (var spec : new ReactorElevation.Spec[]{SAMPLE, PILOT})
            for (int h : HEIGHTS) {
                var strip = new Rect(100, 50, ReactorElevation.STRIP, h);
                var l = ReactorElevation.of(spec, strip);
                String what = spec.zones().length + " zones at " + h + " px";
                assertTrue(l.top() >= strip.y(), what + ": the top head inside the strip");
                assertTrue(l.bottom() <= strip.bottom(), what + ": the bottom head inside the strip");
                assertTrue(l.left() >= strip.x() && l.right() <= strip.right(), what + ": the shell inside the strip");
                int width = l.right() - l.left();
                assertTrue(width >= ReactorElevation.NARROWEST && width <= ReactorElevation.WIDEST, what + ": the shell's width held, " + width);
                assertEquals(spec.zones().length + 1, l.bounds().length, what + ": a bound a zone and the bed's bottom");
                assertEquals(l.bedTop(), l.bounds()[0], what + ": the first zone at the bed's top");
                assertEquals(l.bedBottom(), l.bounds()[spec.zones().length], what + ": the last zone at the bed's bottom");
                for (int z = 0; z < spec.zones().length; z++) {
                    int px = l.bounds()[z + 1] - l.bounds()[z];
                    assertEquals(spec.zones()[z] * l.scale(), px, 1, what + ": zone " + (z + 1) + " to scale");
                }
                assertTrue(l.inert() >= 3, what + ": the inert packing drawn above and under the bed");
                for (int j = 0; j < spec.wells().length; j++) assertEquals(l.y(spec.wells()[j]), l.wells()[j], what + ": thermowell " + (j + 1) + " at its depth");
            }
    }

    @Test void aClickInsideAZoneFindsItAndOneBesideTheShellFindsNone() {
        var l = ReactorElevation.of(SAMPLE, new Rect(0, 0, ReactorElevation.STRIP, 132));
        for (int z = 0; z < 3; z++) {
            double y = (l.bounds()[z] + l.bounds()[z + 1]) / 2.0;
            assertEquals(z, ReactorElevation.zoneAt(l, l.cx(), y), "the middle of zone " + (z + 1));
            assertEquals(z, ReactorElevation.zoneAt(l, l.left() - 1, l.bounds()[z]), "zone " + (z + 1) + "'s top edge, a px outside the shell");
        }
        assertEquals(-1, ReactorElevation.zoneAt(l, l.right() + 10, (l.bedTop() + l.bedBottom()) / 2.0), "beside the shell");
        assertEquals(-1, ReactorElevation.zoneAt(l, l.cx(), l.bedTop() - 1), "the inert packing above the bed");
        assertEquals(-1, ReactorElevation.zoneAt(l, l.cx(), l.bedBottom()), "the inert packing under the bed");
    }

    @Test void aClickOnATicksRowFindsItsThermowell() {
        var l = ReactorElevation.of(SAMPLE, new Rect(0, 0, ReactorElevation.STRIP, 402));
        for (int j = 0; j < SAMPLE.wells().length; j++) {
            assertEquals(j, ReactorElevation.wellAt(l, l.left() - 3, l.wells()[j]), "the tick of TI-" + (j + 1));
            assertEquals(j, ReactorElevation.wellAt(l, 2, l.wells()[j] + 2), "the tag of TI-" + (j + 1));
        }
        assertEquals(-1, ReactorElevation.wellAt(l, l.cx(), l.wells()[0]), "inside the shell is a zone, not a thermowell");
        assertEquals(-1, ReactorElevation.wellAt(l, 2, l.bedTop() - 20), "above every tick");
        var none = ReactorElevation.of(PILOT, new Rect(0, 0, ReactorElevation.STRIP, 132));
        assertEquals(-1, ReactorElevation.wellAt(none, 2, (none.bedTop() + none.bedBottom()) / 2.0), "a vessel with no thermowell");
    }

    @Test void theTagsStandALineApart() {
        for (int h : HEIGHTS) {
            var l = ReactorElevation.of(SAMPLE, new Rect(0, 0, ReactorElevation.STRIP, h));
            int[] at = ReactorElevation.tagTops(l, -1);
            for (int j = 1; j < at.length; j++) assertTrue(at[j] - at[j - 1] >= 9, "at " + h + " px: TI-" + j + " and TI-" + (j + 1) + " apart, " + at[j - 1] + " and " + at[j]);
            for (int j = 0; j < at.length; j++) assertTrue(at[j] <= l.wells()[j] - 4, "a tag never under its tick's row");
        }
    }

    /** Twelve thermowells on a strip of a few lines: the tags that stand are a line apart and inside the strip, the selected one among them. */
    @Test void aShortStripTagsTheThermowellsItHasRoomFor() {
        double[] wells = new double[12];
        for (int j = 0; j < wells.length; j++) wells[j] = .5 + 1.25 * j;
        var spec = new ReactorElevation.Spec(SAMPLE.diameter(), SAMPLE.zones(), SAMPLE.quench(), wells);
        for (int h : new int[]{60, 88, 107, 108, 200})
            for (int selected = -1; selected < wells.length; selected++) {
                var l = ReactorElevation.of(spec, new Rect(0, 0, ReactorElevation.STRIP, h));
                int[] at = ReactorElevation.tagTops(l, selected);
                int shown = 0, last = -9;
                for (int top : at) {
                    if (top == ReactorElevation.UNTAGGED) continue;
                    assertTrue(top >= last + 9 && top >= 0 && top + 9 <= h, h + " px, TI-" + (selected + 1) + " selected: a tag at " + top + " after " + last);
                    last = top;
                    shown++;
                }
                assertTrue(selected < 0 || at[selected] != ReactorElevation.UNTAGGED, h + " px: the selected thermowell keeps its tag");
                assertTrue(h < 108 ? shown >= 4 : shown == 12, h + " px: " + shown + " tags");
            }
    }

    /** FR-28: two values an ulp apart are one value; the ticks are counted, so they end, and stand a visible step apart. */
    @Test void aRangeOfAnUlpIsOneValueAndItsTicksEnd() {
        double low = 376.85;
        for (double[] range : new double[][]{{low, Math.nextUp(low)}, {low, low}, {60, 60 + 1e-12}, {0, 0}, {-5, 3}, {340, 380}, {60, 60.05}}) {
            var nice = ReactorElevation.nice(range);
            var ticks = ReactorElevation.ticks(nice);
            assertTrue(nice[0] <= range[0] && nice[1] >= range[1], "the range holds its values");
            assertTrue(ticks.length >= 2 && ticks.length <= 8, ticks.length + " ticks");
            for (int i = 1; i < ticks.length; i++) assertTrue(ticks[i] > ticks[i - 1]);
            assertEquals(nice[1], ticks[ticks.length - 1], 1e-6 * nice[2], "the last tick is the range's end");
        }
    }

    @Test void aProfileLandsOnItsDepthsAndBreaksAtAMissingValue() {
        var l = ReactorElevation.of(SAMPLE, new Rect(0, 0, ReactorElevation.STRIP, 132));
        var p = new ReactorElevation.Profile(new double[]{0, 8, 8, 16}, new double[]{340, 360, Double.NaN, 370});
        var points = ReactorElevation.points(l, p, 340, 370, 100, 160);
        assertArrayEquals(new int[]{100, l.bedTop()}, points.get(0), "the inlet at the low end, at the bed's top");
        assertEquals(l.y(8), points.get(1)[1], "a point at its depth");
        assertNull(points.get(2), "a missing value breaks the line");
        assertArrayEquals(new int[]{160, l.bedBottom()}, points.get(3), "the outlet at the high end, at the bed's bottom");
        assertArrayEquals(new double[]{340, 370}, p.range(), "the range skips the missing value");
    }
}

package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import com.wormzjl.icheme.science.adsorption.CycleChart.Phase;
import org.junit.jupiter.api.Test;

/** An adsorber set's step chart (batch 2026-12-25-pressure-swing-adsorption, W3): the steps fill the strip in order, the line follows the place in the cycle, the pressures close, the names stand whole. */
class AdsorberChartTest {
    private static final Measure M = Measure.fixed(6);
    private static final HeatControlColumnTest.Recording T = new HeatControlColumnTest.Recording();

    private static AdsorberChart.Layout chart(Rect glass, int beds, int equalizations, double phase) {
        return AdsorberChart.layout(glass, new AdsorberChart.Input(beds, equalizations, 150, phase, "29.0 bar", "1.5 bar"), T, M);
    }

    /** The box inside a glass, as {@code PanelSkin.well} gives it. */
    private static Rect well(Rect r) {
        return new Rect(r.x() + 6, r.y() + 6, r.w() - 12, r.h() - 13);
    }

    @Test void theStepsFillTheStripInOrder() {
        for (int beds = 2; beds <= 4; beds++)
            for (int n = 0; n <= CycleChart.mostEqualizations(beds); n++) {
                var l = chart(new Rect(10, 20, 280, 120), beds, n, 0);
                var steps = CycleChart.steps(beds, n, 150);
                assertEquals(steps, l.segments().stream().map(AdsorberChart.Segment::step).toList());
                int x = l.strip().x();
                for (var s : l.segments()) {
                    assertEquals(x, s.x0(), beds + " beds: no gap");
                    assertTrue(s.x1() > s.x0(), beds + " beds: every step shows");
                    x = s.x1();
                }
                assertEquals(l.strip().right(), x);
            }
    }

    @Test void theLineFollowsThePlaceInTheCycle() {
        for (int beds = 2; beds <= 4; beds++) {
            var steps = CycleChart.steps(beds, 1, 150);
            double all = steps.getLast().start() + steps.getLast().seconds();
            int last = -1;
            for (var step : steps) {
                var l = chart(new Rect(0, 0, 400, 120), beds, 1, (step.start() + step.seconds() / 2) / all);
                assertEquals(step, l.now());
                assertTrue(l.marker() > last);
                last = l.marker();
            }
            var end = chart(new Rect(0, 0, 400, 120), beds, 1, 1);
            assertEquals(steps.getLast(), end.now());
            assertTrue(end.marker() < end.strip().right());
        }
    }

    /** The pressure ends the cycle where it starts it; a bed is filled by an equalization to where the one that gives ends. */
    @Test void thePressuresClose() {
        for (int beds = 2; beds <= 4; beds++)
            for (int n = 0; n <= CycleChart.mostEqualizations(beds); n++) {
                var steps = CycleChart.steps(beds, n, 150);
                var line = AdsorberChart.pressures(steps);
                assertEquals(line.getFirst()[1], line.getLast()[1], 1e-12, beds + " beds, " + n);
                assertEquals(0, line.stream().mapToDouble(p -> p[1]).min().orElseThrow(), 1e-12, "the purge is at the tail's pressure");
                assertEquals(1, line.stream().mapToDouble(p -> p[1]).max().orElseThrow());
                for (int i = 1; i < line.size(); i++) assertTrue(line.get(i)[0] >= line.get(i - 1)[0]);
                double gave = 0, all = steps.getLast().start() + steps.getLast().seconds();
                for (var s : steps) {
                    double end = line.stream().filter(p -> Math.abs(p[0] - (s.start() + s.seconds()) / all) < 1e-12).findFirst().orElseThrow()[1];
                    if (s.phase() == Phase.EQUALIZATION_GIVEN && s.index() == 0) gave = end;
                    if (s.phase() == Phase.EQUALIZATION_RECEIVED && s.index() == 0) assertEquals(gave, end, 1e-12);
                }
            }
    }

    @Test void everyNameStandsWholeOnEveryGlass() {
        for (int width = 304; width <= 790; width += 7)
            for (int height : new int[]{224, 254, 400})
                for (int beds = 2; beds <= 4; beds++) {
                    var glass = well(ReactorColumn.pages(width, height).glass());
                    var l = chart(glass, beds, CycleChart.mostEqualizations(beds), .4);
                    String at = beds + " beds at " + width + " by " + height;
                    assertTrue(l.plot().h() >= AdsorberChart.LEAST_PLOT && l.plot().y() >= glass.y(), at + ": the plot has " + l.plot());
                    for (var e : l.legend()) {
                        assertTrue(AdsorberChart.MARK + 3 + M.width(e.name()) + 4 + M.width(e.seconds()) <= e.box().w(), at + ": " + e);
                        assertTrue(e.box().bottom() <= glass.bottom() && e.box().right() <= glass.right() && e.box().y() >= l.strip().bottom(), at + ": " + e);
                        assertEquals(2, l.tip(e.box().x() + 1, e.box().y() + 1, T).size());
                    }
                    for (var s : l.segments()) assertFalse(l.tip(s.x0(), l.strip().y(), T).isEmpty());
                }
        assertTrue(T.missing.isEmpty(), T.missing.toString());
    }
}

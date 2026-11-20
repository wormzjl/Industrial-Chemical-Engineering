package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.VesselFigure.Band;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Contents;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Flow;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Input;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Layout;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Marker;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Part;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Position;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Side;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Target;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Texts;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.*;
import static org.junit.jupiter.api.Assertions.*;

class VesselFigureTest {
    private static final Measure FONT = Measure.fixed(6);
    private static final Texts WORDS = new Texts("Inventory", "Vapor", "Organic", "Aqueous", "Dense fluid",
            "Unsettled liquids", "Empty", "Awaiting publication", "Fill level 1.40 m", "Interface 0.72 m", "From body bottom");
    private static final Rect MINIMUM = new Rect(12, 23, 111, 90);
    private static final Rect STANDARD = new Rect(12, 23, 120, 144);

    @Test
    void clusteredPortsAndMountedAccessoriesRetainTheirOwnTargetsAtEitherWidth() {
        var top = new Position(.61, 1);
        var markers = List.of(
                new Marker("side-1", Part.NOZZLE, top, Side.TOP, Flow.IDLE, "1", List.of("Side nozzle 1")),
                new Marker("side-2", Part.NOZZLE, top, Side.TOP, Flow.IN, "2", List.of("Side nozzle 2")),
                new Marker("side-3", Part.NOZZLE, top, Side.TOP, Flow.BOTH, "3", List.of("Side nozzle 3")),
                new Marker("blanket", Part.ACCESSORY, top, Side.TOP, Flow.IDLE, "GB", List.of("Blanketing valve")),
                new Marker("PT", Part.INSTRUMENT, top, Side.TOP, Flow.IDLE, "PT", List.of("1.5 bar")));
        var drum = VesselGeometry.round(HORIZONTAL_DRUM, 2.4, 7, .84, .58);
        var contents = new Contents(true, true, false, drum.volumeAt(1.3), 0, 0, List.of(), Double.NaN);
        for (var area : List.of(MINIMUM, STANDARD)) {
            var layout = VesselFigure.layout(area, new Input(drum, contents, markers, WORDS, drum.height(), .7), FONT);
            var targets = targets(layout);
            for (var marker : markers) {
                var target = new Target(marker.part(), marker.key());
                assertTrue(targets.contains(target), marker::key);
                assertEquals(marker.tooltip(), layout.tip(target));
            }
        }
    }

    @Test
    void cappedDrawingAndNozzleMoveToTheMiddleAsThePaneGrows() {
        var shorter = new Rect(12, 23, 160, 220);
        var taller = new Rect(shorter.x(), shorter.y(), shorter.w(), 420);
        var nozzle = new Marker("vent", Part.NOZZLE, new Position(.5, 1), Side.TOP, Flow.OUT,
                "Vapor out", List.of("Vapor outlet"));
        for (var geometry : List.of(VesselGeometry.round(VERTICAL_DRUM, 2.4, 4.8, 0, 0),
                VesselGeometry.round(HORIZONTAL_DRUM, 2.4, 7, .84, .58),
                VesselGeometry.round(CYLINDER, 10, 6, 0, 0), VesselGeometry.round(SPHERE, 6, 0, 0, 0))) {
            var contents = new Contents(true, true, false, geometry.capacity() * .25, geometry.capacity() * .1,
                    0, List.of(), Double.NaN);
            var input = new Input(geometry, contents, List.of(nozzle), WORDS, geometry.height(), .5);
            var first = VesselFigure.layout(shorter, input, FONT);
            var second = VesselFigure.layout(taller, input, FONT);
            int center = taller.x() + taller.w() / 2;
            int[] shell = hitRows(second, center, false);
            int move = (taller.h() - shorter.h()) / 2;
            assertTrue(shell.length > 0, geometry.form().name());
            assertArrayEquals(IntStream.of(hitRows(first, center, false)).map(y -> y + move).toArray(), shell);
            assertArrayEquals(IntStream.of(hitRows(first, center, true)).map(y -> y + move).toArray(), hitRows(second, center, true));
            double plottingMidpoint = taller.y() + (taller.h() - 2 - 3 * Measure.LINE) / 2.0;
            assertEquals(plottingMidpoint, (shell[0] + shell[shell.length - 1]) / 2.0, 1.0, geometry.form().name());
            assertEquals(List.of("Inventory", "Fill level 1.40 m", "Interface 0.72 m", "From body bottom"),
                    second.tip(new Target(Part.INVENTORY, "")));
        }
    }

    private static int[] hitRows(Layout layout, int x, boolean nozzle) {
        return IntStream.range(layout.area().y(), layout.area().bottom()).filter(y -> {
            var target = layout.hit(x, y);
            return target != null && (target.part() == Part.NOZZLE) == nozzle;
        }).toArray();
    }

    @Test
    void acceptedBootWaterOnlyAppearsBelowTheBody() {
        var drum = VesselGeometry.round(HORIZONTAL_DRUM, 2.4, 7, 1.0, .9);
        double water = drum.volumeAt(-.18);
        double oil = drum.volumeAt(.92) - water;
        var contents = new Contents(true, true, false, oil, water, 0, List.of(), Double.NaN);
        var layout = VesselFigure.layout(STANDARD, new Input(drum, contents, List.of(), WORDS, drum.height(), .7), FONT);
        var parts = targets(layout);
        assertTrue(parts.contains(new Target(Part.AQUEOUS, "")));
        assertTrue(parts.contains(new Target(Part.ORGANIC, "")));
        assertTrue(parts.contains(new Target(Part.VAPOUR, "")));
        int centre = STANDARD.x() + STANDARD.w() / 2;
        for (int y = STANDARD.y(); y < STANDARD.bottom(); y++)
            assertNotEquals(new Target(Part.AQUEOUS, ""), layout.hit(centre, y), "Water remains out of the main shell");
    }

    @Test
    void missingAndEmptyInventoryHaveDistinctReadoutsAndDenseHasNoPhaseBoundary() {
        var inventory = new Target(Part.INVENTORY, "");
        var dense = new Target(Part.DENSE, "");
        for (var g : List.of(VesselGeometry.round(VERTICAL_DRUM, 2.4, 4.8, 0, 0),
                VesselGeometry.round(CYLINDER, 10, 6, 0, 0), VesselGeometry.round(SPHERE, 6, 0, 0, 0))) {
            var unknown = VesselFigure.layout(MINIMUM, new Input(g,
                    new Contents(false, false, false, 0, 0, 0, List.of(), Double.NaN), List.of(), WORDS), FONT);
            var empty = VesselFigure.layout(MINIMUM, new Input(g,
                    new Contents(true, false, false, 0, 0, 0, List.of(), Double.NaN), List.of(), WORDS), FONT);
            var denseState = VesselFigure.layout(MINIMUM, new Input(g,
                    new Contents(true, false, true, 0, 0, g.capacity(), List.of(), Double.NaN), List.of(), WORDS), FONT);
            assertEquals(Set.of(inventory), targets(unknown));
            assertEquals(Set.of(inventory), targets(empty));
            assertEquals(List.of("Inventory", "Awaiting publication"), unknown.tip(inventory));
            assertEquals(List.of("Inventory", "Empty"), empty.tip(inventory));
            assertEquals(Set.of(inventory, dense), targets(denseState));
        }
    }

    @Test
    void subpixelSettlingBandRemainsInspectableWhenPublished() {
        var drum = VesselGeometry.round(VERTICAL_DRUM, 2.4, 4.8, 0, 0);
        var band = new Band("mixed", 1, .0001, .0001, List.of("Unsettled liquids", "0.0002 m³"));
        var marker = new Target(Part.UNSETTLED, "mixed");
        var present = VesselFigure.layout(MINIMUM, new Input(drum,
                new Contents(true, true, false, 3, 1.0001, 0, List.of(band), Double.NaN), List.of(), WORDS), FONT);
        var missing = VesselFigure.layout(MINIMUM, new Input(drum,
                new Contents(true, true, false, 3, 1.0001, 0, List.of(), Double.NaN), List.of(), WORDS), FONT);
        assertTrue(targets(present).contains(marker));
        assertEquals(band.tooltip(), present.tip(marker));
        assertFalse(targets(missing).contains(marker));
    }

    private static Set<Target> targets(Layout layout) {
        var found = new HashSet<Target>();
        var box = layout.area();
        for (int y = box.y(); y < box.bottom(); y++) {
            for (int x = box.x(); x < box.right(); x++) {
                var target = layout.hit(x, y);
                if (target != null) found.add(target);
            }
        }
        return found;
    }
}

package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DcsPipeRouteTest {
    private static final Measure MEASURE = Measure.fixed(6);

    @Test
    void opposingNozzlesKeepTheirLeadsAndRouteOutsideBothSymbols() {
        var sheet = sheet(280, 40, List.of());
        var dcs = SheetLayout.forPlant(sheet, MEASURE);
        var from = dcs.place("source", "oil");
        var to = dcs.place("sink", "in");
        assertEquals(SheetLayout.Side.RIGHT, from.side());
        assertEquals(SheetLayout.Side.LEFT, to.side());
        var pipe = dcs.line("pipe");
        assertNull(pipe.start());
        assertNull(pipe.end());
        assertArrayEquals(new int[]{from.x(), from.y()}, pipe.at(true));
        assertArrayEquals(new int[]{to.x(), to.y()}, pipe.at(false));
        int[] points = pipe.points();
        assertTrue(points[2] > from.x());
        assertEquals(from.y(), points[3]);
        assertTrue(points[points.length - 4] < to.x());
        assertEquals(to.y(), points[points.length - 3]);

        var sourceBox = dcs.box("source").rect();
        var sinkBox = dcs.box("sink").rect();
        assertTrue(crosses(SheetLayout.of(sheet, MEASURE).line("pipe").points(), sourceBox),
                "The simulator must keep its original automatic line");
        assertFalse(crosses(points, sourceBox));
        assertFalse(crosses(points, sinkBox));
    }

    @Test
    void aPipeRoutesPastUnrelatedEquipmentWithoutLookingConnectedToIt() {
        var original = sheet(40, 280, List.of());
        var units = new ArrayList<>(original.units());
        units.add(new Flowsheet.Unit("middle", "drum", "Unconnected", 160, 100, Params.none()));
        var sheet = new Flowsheet(original.basis(), units, original.streams(), original.settings());
        var simulator = SheetLayout.of(sheet, MEASURE);
        var dcs = SheetLayout.forPlant(sheet, MEASURE);
        var obstruction = dcs.box("middle").rect();
        assertTrue(crosses(simulator.line("pipe").points(), obstruction));
        assertFalse(crosses(dcs.line("pipe").points(), obstruction));
        assertArrayEquals(simulator.line("pipe").at(true), dcs.line("pipe").at(true));
        assertArrayEquals(simulator.line("pipe").at(false), dcs.line("pipe").at(false));
    }

    @Test
    void theOpaqueColumnFrameDoesNotHideASeparatePipeline() {
        var original = sheet(40, 920, List.of());
        var units = new ArrayList<>(original.units());
        units.add(new Flowsheet.Unit("column", "column", "T-101", 300, 40, SheetFixture.column()));
        var sheet = new Flowsheet(original.basis(), units, original.streams(), original.settings());
        var simulator = SheetLayout.of(sheet, MEASURE);
        var dcs = SheetLayout.forPlant(sheet, MEASURE);
        var frame = dcs.box("column").rect();

        assertTrue(crosses(simulator.line("pipe").points(), frame));
        assertFalse(crosses(dcs.line("pipe").points(), frame));
        assertArrayEquals(simulator.line("pipe").at(true), dcs.line("pipe").at(true));
        assertArrayEquals(simulator.line("pipe").at(false), dcs.line("pipe").at(false));
    }

    @Test
    void externalPumparoundCrossoversReturnToTheSameColumnOnTheirNamedPorts() {
        var unit = new Flowsheet.Unit("column", "column", "T-101", 300, 40, SheetFixture.column());
        var from = new Flowsheet.End(unit.id(), "pa/1/b");
        var to = new Flowsheet.End(unit.id(), "pa/2/a");
        var pipe = new Flowsheet.Stream("crossover", "", from, to, null);
        var dcs = SheetLayout.forPlant(new Flowsheet(SheetFixture.basis(), List.of(unit), List.of(pipe), FlowsheetSolver.Settings.DEFAULT), MEASURE);
        var line = dcs.line(pipe.id());
        var outlet = dcs.place(from.unit(), from.port());
        var inlet = dcs.place(to.unit(), to.port());
        int[] points = line.points();

        assertNotEquals(outlet.y(), inlet.y());
        assertArrayEquals(new int[]{outlet.x(), outlet.y()}, line.at(true));
        assertArrayEquals(new int[]{inlet.x(), inlet.y()}, line.at(false));
        assertTrue(points[2] < outlet.x() && points[3] == outlet.y());
        assertTrue(points[points.length - 4] < inlet.x() && points[points.length - 3] == inlet.y());
        assertFalse(crosses(points, dcs.box(unit.id()).rect()));
    }

    @Test
    void anOpenBoundaryLineAlsoRoutesPastEquipment() {
        var original = sheet(40, 280, List.of());
        var source = original.units().getFirst();
        var originalLayout = SheetLayout.of(original, MEASURE);
        for (boolean fromBoundary : List.of(false, true)) {
            String portId = fromBoundary ? "in" : "oil";
            int nozzleX = originalLayout.place(source.id(), portId).x();
            int obstructionX = nozzleX + (fromBoundary ? -Symbol.FLARE.w - 1 : 1);
            var obstruction = new Flowsheet.Unit("flare", "flare", "Flare", obstructionX, 115, Params.none());
            var port = new Flowsheet.End(source.id(), portId);
            var pipe = new Flowsheet.Stream("boundary", "Boundary", fromBoundary ? null : port, fromBoundary ? port : null, null);
            var sheet = new Flowsheet(original.basis(), List.of(source, obstruction), List.of(pipe), original.settings());
            var simulator = SheetLayout.of(sheet, MEASURE);
            var dcs = SheetLayout.forPlant(sheet, MEASURE);
            var line = dcs.line(pipe.id());
            var box = dcs.box(obstruction.id()).rect();

            assertTrue(crosses(simulator.line(pipe.id()).points(), box));
            assertFalse(crosses(line.points(), box));
            assertArrayEquals(simulator.line(pipe.id()).at(true), line.at(true));
            assertArrayEquals(simulator.line(pipe.id()).at(false), line.at(false));
        }
    }

    @Test
    void anInsetFurnaceNozzleLeavesItsSymbolBeforeTheExternalCrossoverTurns() {
        var params = new JsonObject();
        params.addProperty("coils", "apart");
        var unit = new Flowsheet.Unit("heater", "fired_heater", "H-101", 300, 40, new Params(params));
        var from = new Flowsheet.End(unit.id(), "convection_b");
        var to = new Flowsheet.End(unit.id(), "radiant_a");
        var stream = new Flowsheet.Stream("crossover", "", from, to, null);
        var dcs = SheetLayout.forPlant(new Flowsheet(SheetFixture.basis(), List.of(unit), List.of(stream), FlowsheetSolver.Settings.DEFAULT), MEASURE);
        var line = dcs.line(stream.id());
        var outlet = dcs.place(from.unit(), from.port());
        var inlet = dcs.place(to.unit(), to.port());
        var heater = dcs.box(unit.id()).rect();
        int[] points = line.points();

        assertTrue(outlet.x() < heater.right(), "The convection outlet is inset into the drawing's rectangular bounds");
        assertArrayEquals(new int[]{outlet.x(), outlet.y()}, line.at(true));
        assertArrayEquals(new int[]{inlet.x(), inlet.y()}, line.at(false));
        assertTrue(points[2] >= heater.right() && points[3] == outlet.y());
        assertTrue(points[points.length - 4] < heater.x() && points[points.length - 3] == inlet.y());
        assertFalse(crosses(Arrays.copyOfRange(points, 2, points.length - 2), heater));
    }

    @Test
    void clearAutomaticLinesAndAuthoredCornersKeepTheirLayout() {
        var clear = sheet(40, 280, List.of());
        assertArrayEquals(SheetLayout.of(clear, MEASURE).line("pipe").points(),
                SheetLayout.forPlant(clear, MEASURE).line("pipe").points());
        var authored = sheet(280, 40, List.of(new Flowsheet.Point(160, 112)));
        assertArrayEquals(SheetLayout.of(authored, MEASURE).line("pipe").points(),
                SheetLayout.forPlant(authored, MEASURE).line("pipe").points());
    }

    private static Flowsheet sheet(int sourceX, int sinkX, List<Flowsheet.Point> route) {
        var units = List.of(new Flowsheet.Unit("source", "drum", "Source", sourceX, 100, Params.none()),
                new Flowsheet.Unit("sink", "drum", "Sink", sinkX, 100, Params.none()));
        var pipe = new Flowsheet.Stream("pipe", "Pipe", new Flowsheet.End("source", "oil"),
                new Flowsheet.End("sink", "in"), null, route, new JsonObject());
        return new Flowsheet(new Flowsheet.Basis("plant", "", List.of()), units, List.of(pipe), FlowsheetSolver.Settings.DEFAULT);
    }

    /** Every segment must be orthogonal and must not contain a point in the equipment's interior. */
    private static boolean crosses(int[] points, Rect box) {
        boolean crosses = false;
        for (int i = 2; i < points.length; i += 2) {
            int ax = points[i - 2], ay = points[i - 1], bx = points[i], by = points[i + 1];
            assertTrue(ax == bx || ay == by);
            for (int step = 1, count = Math.abs(bx - ax) + Math.abs(by - ay); step < count; step++) {
                int x = ax + step * Integer.signum(bx - ax);
                int y = ay + step * Integer.signum(by - ay);
                if (x > box.x() && x < box.right() && y > box.y() && y < box.bottom()) crosses = true;
            }
        }
        return crosses;
    }
}

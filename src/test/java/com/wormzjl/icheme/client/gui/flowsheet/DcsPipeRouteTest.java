package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantKinds;
import com.wormzjl.icheme.runtime.control.PlantSheet;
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
            // At its nozzle, and on any side of the open end's name.
            assertArrayEquals(simulator.line(pipe.id()).at(!fromBoundary), line.at(!fromBoundary));
            int[] open = line.at(fromBoundary);
            var name = (fromBoundary ? line.start() : line.end()).rect();
            assertTrue((open[0] == name.x() || open[0] == name.right()) && open[1] > name.y() && open[1] < name.bottom()
                    || (open[1] == name.y() || open[1] == name.bottom()) && open[0] > name.x() && open[0] < name.right(), Arrays.toString(open) + " " + name);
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

    /** A tee of the pipes is a dot, not a symbol with nozzles: its lines meet there, and the one that runs through it runs straight. */
    @Test
    void aTeeIsThePointItsLinesMeetIn() {
        var from = new Flowsheet.Unit("source", "drum", "Source", 40, 100, Params.none());
        var through = new Flowsheet.Unit("through", "drum", "Through", 400, 100, Params.none());
        var under = new Flowsheet.Unit("under", "drum", "Under", 400, 300, Params.none());
        int line = SheetLayout.of(new Flowsheet(SheetFixture.basis(), List.of(from), List.of(), FlowsheetSolver.Settings.DEFAULT), MEASURE).place("source", "oil").y();
        var tee = new Flowsheet.Unit(PlantSheet.TEE + "1", "splitter", "", 250, line - Symbol.SPLITTER.h / 2, PlantKinds.tee("splitter", 3));
        var streams = List.of(stream("a", from.id(), "oil", tee.id(), "in"), stream("b", tee.id(), "out/1", through.id(), "in"), stream("c", tee.id(), "out/2", under.id(), "in"));
        var dcs = SheetLayout.forPlant(new Flowsheet(SheetFixture.basis(), List.of(from, through, under, tee), streams, FlowsheetSolver.Settings.DEFAULT), MEASURE);
        var box = dcs.box(tee.id());
        assertTrue(box.junction());
        assertEquals(4, dcs.line("a").points().length, "straight in");
        assertEquals(4, dcs.line("b").points().length, "and straight out");
        for (var at : List.of(dcs.line("a").at(false), dcs.line("b").at(true), dcs.line("c").at(true))) {
            var r = box.rect();
            assertTrue(at[0] >= r.x() && at[0] <= r.right() && at[1] >= r.y() && at[1] <= r.bottom(), Arrays.toString(at));
        }
        assertFalse(SheetLayout.of(new Flowsheet(SheetFixture.basis(), List.of(tee), List.of(), FlowsheetSolver.Settings.DEFAULT), MEASURE).box(tee.id()).junction(), "the simulator keeps its symbol");
    }

    /** Lines whose plain paths would share a run, so that they read as one, are laid apart. */
    @Test
    void linesThatWouldLieOnEachOtherAreLaidApart() {
        var units = List.of(new Flowsheet.Unit("a", "drum", "A", 40, 100, Params.none()), new Flowsheet.Unit("b", "drum", "B", 40, 200, Params.none()),
                new Flowsheet.Unit("c", "drum", "C", 400, 300, Params.none()), new Flowsheet.Unit("d", "drum", "D", 400, 400, Params.none()));
        var sheet = new Flowsheet(SheetFixture.basis(), units, List.of(stream("ac", "a", "oil", "c", "in"), stream("bd", "b", "oil", "d", "in")), FlowsheetSolver.Settings.DEFAULT);
        assertTrue(together(SheetLayout.of(sheet, MEASURE)) > 0, "the plain paths share a run");
        assertEquals(0, together(SheetLayout.forPlant(sheet, MEASURE)));
    }

    /** The px over which the first two lines of {@code layout} lie within {@link DcsPipeRoute#APART} of each other, side by side. */
    private static int together(SheetLayout layout) {
        int[] p = layout.lines().getFirst().points(), q = layout.lines().getLast().points();
        int together = 0;
        for (int i = 0; i + 3 < p.length; i += 2) for (int k = 0; k + 3 < q.length; k += 2) {
            int along = p[i + 1] == p[i + 3] ? 0 : 1;
            if (along != (q[k + 1] == q[k + 3] ? 0 : 1) || Math.abs(p[i + 1 - along] - q[k + 1 - along]) >= DcsPipeRoute.APART) continue;
            together += Math.max(0, Math.min(Math.max(p[i + along], p[i + 2 + along]), Math.max(q[k + along], q[k + 2 + along])) - Math.max(Math.min(p[i + along], p[i + 2 + along]), Math.min(q[k + along], q[k + 2 + along])));
        }
        return together;
    }

    private static Flowsheet.Stream stream(String id, String from, String out, String to, String in) {
        return new Flowsheet.Stream(id, "", new Flowsheet.End(from, out), new Flowsheet.End(to, in), null);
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

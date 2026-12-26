package com.wormzjl.icheme.science.flowsheet;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.AbsorberTestCase;
import com.wormzjl.icheme.science.plant.column.SolventService;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The sheet's column without a condenser (batch 2026-12-25-amine-absorption, A2.6) beside the running one ({@code ColumnSolveAbsorberTest}). */
final class FlowsheetAbsorberTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final List<String> AXIS = AbsorberTestCase.AXIS;
    private static final int H2S = AXIS.indexOf(AbsorberTestCase.H2S);

    private static Map<String, Double> amounts(double[] moles) {
        var out = new LinkedHashMap<String, Double>();
        for (int i = 0; i < moles.length; i++) if (moles[i] > 0) out.put(AXIS.get(i), moles[i]);
        return out;
    }

    private static Flowsheet sheet(AbsorberTestCase c, double gas, double solvent, java.util.function.Consumer<JsonObject> change, Flowsheet.Crude contents) {
        var settings = ColumnDoor.from(c.design(), ColumnComponents.Condenser.EXCHANGER).json().deepCopy();
        change.accept(settings);
        double top = c.design().topPressurePascal();
        var streams = List.of(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("T", "feed"), new Flowsheet.Feed(c.gasKelvin(), top + 1e5, amounts(times(c.gas(), gas)), List.of(), new JsonObject(), null)),
                new Flowsheet.Stream("solvent", "solvent", null, new Flowsheet.End("T", "solvent"), new Flowsheet.Feed(c.solventKelvin(), top + 1e5, amounts(times(c.solvent(), solvent)), List.of(), new JsonObject(), contents)),
                new Flowsheet.Stream("overhead", "overhead", new Flowsheet.End("T", "overhead"), null, null), new Flowsheet.Stream("bottoms", "bottoms", new Flowsheet.End("T", "bottoms"), null, null));
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(new Flowsheet.Unit("T", "column", "T", 0, 0, new Params(settings))), streams, FlowsheetSolver.Settings.DEFAULT);
    }

    private static Flowsheet sheet(AbsorberTestCase c) {
        return sheet(c, 1, 1, door -> {}, null);
    }

    private static double[] times(double[] a, double by) {
        return Arrays.stream(a).map(n -> n * by).toArray();
    }

    private static FlowsheetRun run(Flowsheet sheet, FlowsheetRun last) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {}, last);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static double ppm(FlowStream s, int component) {
        return 1e6 * s.amounts()[component] / s.total();
    }

    private static void closes(FlowsheetRun run, String amine) {
        double[] in = new double[AXIS.size()], out = new double[AXIS.size()];
        for (String id : List.of("feed", "solvent")) for (int i = 0; i < in.length; i++) in[i] += run.streams().get(id).amounts()[i];
        for (String id : List.of("overhead", "bottoms")) for (int i = 0; i < in.length; i++) out[i] += run.streams().get(id).amounts()[i];
        if (amine != null) {
            in = new SolventService(amine, AXIS).apparent(in);
            out = new SolventService(amine, AXIS).apparent(out);
        }
        for (int i = 0; i < in.length; i++) assertEquals(in[i], out[i], 1e-9 * Math.max(1, in[i]), AXIS.get(i));
        assertEquals(run.massIn(), run.massOut(), 1e-9 * run.massIn(), "mass");
        assertEquals(run.heatIn(), run.heatOut(), 1e-7 * Math.abs(run.heatIn()), "energy");
        assertEquals(0, run.duties(), 0, "an absorber has no duty");
    }

    @Test
    void theSheetsAbsorberIsTheRunningOne() {
        var c = AbsorberTestCase.treater();
        var run = run(sheet(c), null);
        closes(run, c.amine());
        var report = run.reports().get("T");
        System.out.printf("ABSORBER sheet: %.3f ppm, %s, notes %s%n", ppm(run.streams().get("overhead"), H2S), report.readings(), report.notes());
        assertEquals(3.64, ppm(run.streams().get("overhead"), H2S), .05 * 3.64, "within 5 % of the running absorber");
        assertEquals(.3046, report.readings().get("loading"), .001);
        assertEquals(318.15, report.readings().get("feed_temperature"), .1);
        assertTrue(report.notes().isEmpty(), report.notes()::toString);
        // The next run sets out from where this one ended.
        assertTrue(report.warm().current(CATALOG));
        var again = run(sheet(c), run);
        assertSame(Report.Start.LAST, again.reports().get("T").start());
        assertEquals(ppm(run.streams().get("overhead"), H2S), ppm(again.streams().get("overhead"), H2S), .01 * 3.64);
    }

    /** What its door shows is what was asked, without the tray efficiencies the solve found: so the sheet goes to its block and back, and the reopened one treats its gas the same. */
    @Test
    void itsSheetGoesToItsBlockAndBack() {
        var c = AbsorberTestCase.treater();
        var sheet = sheet(c);
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var run = run(sheet, null);
        var display = run.reports().get("T").display();
        assertNull(display.inspection().orElseThrow().input().trayEfficiencies());
        assertNotNull(run.reports().get("T").warm().absorber().efficiencies(), "the solve did find some, and its next one takes them");

        var sent = new java.util.ArrayList<byte[]>();
        var tokens = RevisionNotice.tokens(CATALOG);
        var host = new com.wormzjl.icheme.client.gui.screens.inventory.SimulatorBlockHost(() -> CATALOG, false, null, false, tokens, sent::add);
        host.runner().restore(new com.wormzjl.icheme.client.gui.flowsheet.SimulatorHost.Finished(sheet, run, 1, null, RevisionNotice.tokens(sheet, CATALOG)));
        host.store(sheet);
        assertEquals(1, sent.size());

        var opened = new com.wormzjl.icheme.client.gui.screens.inventory.SimulatorBlockHost(() -> CATALOG, false, null, true, tokens, bytes -> {});
        var again = opened.replayed(sent.getFirst(), model);
        assertNotNull(again);
        var back = opened.last().run();
        assertEquals(display, back.reports().get("T").display());
        assertEquals(run.reports().get("T").readings(), back.reports().get("T").readings());
        assertArrayEquals(run.streams().get("overhead").amounts(), back.streams().get("overhead").amounts());
        assertArrayEquals(run.streams().get("overhead").amounts(), run(again, back).streams().get("overhead").amounts(), "a reopened sheet starts cold, as the first run did");
    }

    @Test
    void aLeanOilTakesPropaneOnASheet() {
        var c = AbsorberTestCase.oil();
        var run = run(sheet(c), null);
        closes(run, null);
        int propane = AXIS.indexOf("Propane");
        assertEquals(.231, run.streams().get("overhead").amounts()[propane] / 10, .02, "the running absorber's");
    }

    /** One stream alone passes, as in a plant, and the sheet says what is missing. */
    @Test
    void oneStreamAlonePasses() {
        var c = AbsorberTestCase.treater();
        var dry = run(sheet(c, 1, 0, door -> {}, null), null);
        closes(dry, c.amine());
        assertEquals(ppm(dry.streams().get("feed"), H2S), ppm(dry.streams().get("overhead"), H2S), 1e-9);
        assertTrue(dry.reports().get("T").notes().toString().contains("column.no_solvent"));
        var idle = run(sheet(c, 0, 1, door -> {}, null), null);
        closes(idle, c.amine());
        assertTrue(idle.reports().get("T").notes().toString().contains("column.no_gas"));
    }

    /** What is dissolved in the solvent leaves with it, and foams it. */
    @Test
    void saltsStayInTheSolventAndFoamIt() {
        var c = AbsorberTestCase.treater();
        var crude = new Flowsheet.Crude("salted", Map.of(), new JsonObject(), Map.of(), Map.of("degraded_amine", Map.of("Water", .02), "acid_chloride", Map.of("Water", .02)));
        var run = run(sheet(c, 1, 1, door -> {}, crude), null);
        closes(run, c.amine());
        var fed = run.streams().get("solvent").tags();
        for (int q = 0; q < fed.kg().length; q++) assertEquals(fed.total(q), run.streams().get("bottoms").tags().total(q), 1e-12 * Math.max(1, fed.total(q)));
        var clean = run(sheet(c), null);
        double dirty = run.reports().get("T").display().trayHydraulics().orElseThrow().maximumFloodFraction(), first = clean.reports().get("T").display().trayHydraulics().orElseThrow().maximumFloodFraction();
        System.out.printf("ABSORBER sheet: flood %.4f clean, %.4f with salts%n", first, dirty);
        assertTrue(dirty > 1.1 * first);
    }

    /** The design the sheet saves is the one its run solved: it holds as an operating point, lays out its trays and reads back. */
    @Test
    void theDesignIsAnAbsorbers() {
        for (var c : List.of(AbsorberTestCase.treater(), AbsorberTestCase.oil())) {
            var door = ColumnDoor.of(ColumnDoor.from(c.design(), ColumnComponents.Condenser.AIR_COOLER));
            assertTrue(door.absorber());
            assertEquals(c.design().stageCount(), door.stages());
            V3ColumnInput input = door.absorber(NETWORK, AXIS, c.gas(), c.gasKelvin(), c.solvent(), c.solventKelvin());
            var trays = ColumnDesign.layout(input, door.choices());
            assertEquals(input, ColumnOperatingPoint.of(input).input(trays, input.columnDiameterMetres()));
            assertEquals(ColumnComponents.Condenser.NONE, trays.components().condenser());
            var drawn = ColumnDoor.of(ColumnDoor.drawn(trays));
            assertTrue(drawn.absorber());
            assertEquals(door.stages(), drawn.stages());
            assertEquals(door.service(), drawn.service());
        }
    }

    /** F1b and section 7: sized on the factor of a solvent that has aged, 0.80, whatever the clean one's 0.90 gives; no member but the shell. */
    @Test
    void itIsSizedOnAnAgedSolvent() {
        var c = AbsorberTestCase.treater();
        for (double times : new double[] {1, 5}) {
            var sheet = sheet(c, times, times, door -> {}, null);
            var run = run(sheet, null);
            var sized = SheetSizing.pass(sheet, run, new FlowThermo(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {}), SheetSizing.Entries.DEFAULT);
            var column = sized.units().get("T");
            assertEquals(java.util.Set.of("T"), sized.units().keySet(), "no overhead train");
            var size = assertInstanceOf(ColumnSizing.Size.class, column.size());
            double flood = column.rating().readings().stream().filter(r -> r.limit() == Limit.COLUMN_FLOOD).findFirst().orElseThrow().value();
            System.out.printf("ABSORBER sized: %.1f times the gas, %.1f m, flood %.1f %%, %s%n", times, size.diameter(), flood, column.rating().readings());
            if (times == 5) assertEquals(1.5, size.diameter(), 0, "at 1 m it floods");
            else {
                assertEquals(1, size.diameter(), 0);
                double solved = run.reports().get("T").display().trayHydraulics().orElseThrow().maximumFloodFraction();
                assertEquals(100 * solved * DesignBasis.DEFAULT.designFlow() * FoamingLaw.ABSORBER / FoamingLaw.ABSORBER_DESIGN, flood, .1);
            }
        }
    }
}

package com.wormzjl.icheme.science.flowsheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.plant.column.SolventService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The sheet's column in amine service (batch 2026-12-25-amine-absorption, C6b b3): the plan's check M5 (30 kg/s of 30 wt% MEA at a
 * loading of 0.45, 16 trays, 2 bar) with its feed's gas bound, as a stream carries it. Its lean loadings are the running
 * column's ({@code ColumnSolveAmineTest}).
 */
final class FlowsheetAmineColumnTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final SolventService MEA = new SolventService("Monoethanolamine", AXIS);

    private static V3ColumnInput design(double watts, double condenser) {
        return design(V3AmineTestInputs.MEA, 0.45, 0, 2e5, watts, condenser);
    }

    private static V3ColumnInput design(V3AmineTestInputs.Solvent solvent, double carbon, double sulfur, double top, double watts, double condenser) {
        var d = V3AmineTestInputs.regenerator(solvent, 30, carbon, sulfur, 373.15, 16, 3, top, watts);
        return new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(),
                d.stageCount(), d.feedStageNumber(), d.topPressurePascal(), d.stagePressureDropPascal(),
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenser), new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(watts)),
                List.of()).withChemistry(d.chemistry());
    }

    private static Flowsheet sheet(V3ColumnInput design, Flowsheet.Crude crude) {
        return sheet(design, crude, door -> {
        }, Map.of());
    }

    /** The same with the door's settings changed by {@code change} and {@code more} mol/s of other compounds in the feed. */
    private static Flowsheet sheet(V3ColumnInput design, Flowsheet.Crude crude, java.util.function.Consumer<JsonObject> change, Map<String, Double> more) {
        var solvent = new SolventService(design.chemistry().amineId(), AXIS);
        double[] apparent = new double[AXIS.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) apparent[AXIS.indexOf(design.componentBasis().componentId(c))] = flows[c];
        double[] moles = solvent.network(apparent, design.feedTemperatureKelvin(), 0);
        Map<String, Double> amounts = new LinkedHashMap<>(more);
        var settings = ColumnDoor.from(design, ColumnComponents.Condenser.EXCHANGER).json().deepCopy();
        change.accept(settings);
        for (int c = 0; c < moles.length; c++) if (moles[c] > 0) amounts.put(AXIS.get(c), moles[c]);
        var unit = new Flowsheet.Unit("T", "column", "T", 0, 0, new Params(settings));
        var streams = List.of(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("T", "feed"), new Flowsheet.Feed(design.feedTemperatureKelvin(), 2.5e5, amounts, List.of(), new JsonObject(), crude)),
                new Flowsheet.Stream("overhead", "overhead", new Flowsheet.End("T", "overhead"), null, null),
                new Flowsheet.Stream("bottoms", "bottoms", new Flowsheet.End("T", "bottoms"), null, null));
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(unit), streams, FlowsheetSolver.Settings.DEFAULT);
    }

    private static FlowsheetRun run(Flowsheet sheet, FlowsheetRun last) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        }, last);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    /** Mol of carbon dioxide per mol of amine, bound or not. */
    private static double loading(FlowStream stream) {
        double[] apparent = MEA.apparent(stream.amounts());
        return apparent[AXIS.indexOf("CarbonDioxide")] / apparent[AXIS.indexOf("Monoethanolamine")];
    }

    /** What enters leaves, compound by compound and in energy, and nothing leaves by a third product. */
    private static void closes(FlowsheetRun run) {
        closes(run, MEA);
    }

    private static void closes(FlowsheetRun run, SolventService solvent) {
        double[] in = solvent.apparent(run.streams().get("feed").amounts()), gas = solvent.apparent(run.streams().get("overhead").amounts()), lean = solvent.apparent(run.streams().get("bottoms").amounts());
        for (int c = 0; c < in.length; c++) assertEquals(in[c], gas[c] + lean[c], 1e-9 * Math.max(1, in[c]), AXIS.get(c));
        assertEquals(run.massIn(), run.massOut(), 1e-9 * run.massIn(), "mass");
        assertEquals(run.heatIn(), run.heatOut(), 1e-6 * run.duties(), "energy");
    }

    /** What a running column of {@code design} solves on {@code feed} as the stream holds it: its lean loading and its condenser's duty, W. */
    private static double[] running(V3ColumnInput design, FlowStream feed, double watts) {
        double rate = java.util.Arrays.stream(feed.amounts()).sum();
        var set = new Setpoints(rate, rate, 323.15, 1, watts / rate, new double[0], new double[0], new double[0]);
        var job = new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed.amounts(), feed.enthalpy() / rate, List.of(), 0), null, ColumnComponents.Condenser.EXCHANGER);
        var outcome = ColumnSolve.run(job, MODEL.on(List.of("Monoethanolamine", "MonoethanolamineCarbonDioxide")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
        });
        var table = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString).table();
        var world = new SolventService("Monoethanolamine", table.axis());
        double[] lean = world.apparent(table.split(feed.amounts())[table.product(com.wormzjl.icheme.science.plant.column.Port.BOTTOMS, 0)]);
        return new double[]{lean[table.axis().indexOf("CarbonDioxide")] / lean[table.axis().indexOf("Monoethanolamine")], -table.condenserPerFeed() * rate};
    }

    @Test
    void theSheetsRegeneratorIsTheRunningOne() {
        double[] megawatts = {6, 7.5, 9};
        FlowsheetRun last = null;
        for (int n = 0; n < megawatts.length; n++) {
            var run = run(sheet(design(megawatts[n] * 1e6, 323.15), null), null);
            closes(run);
            double[] running = running(design(megawatts[n] * 1e6, 323.15), run.streams().get("feed"), megawatts[n] * 1e6);
            assertEquals(running[0], loading(run.streams().get("bottoms")), 1e-5, megawatts[n] + " MW");
            assertEquals(running[1], run.reports().get("T").readings().get("condenser"), 1e-4 * running[1], megawatts[n] + " MW, condenser");
            assertEquals(323.15, run.streams().get("overhead").temperature(), 1e-6, "the gas leaves the receiver");
            var report = run.reports().get("T");
            assertEquals(megawatts[n] * 1e6, report.readings().get("reboiler"), 1);
            last = n == 1 ? run : last;
        }
        // The same column again sets out from its own last state.
        var warm = last.reports().get("T").warm();
        assertNotNull(warm);
        assertTrue(warm.current(CATALOG));
        var again = run(sheet(design(7.5e6, 323.15), null), last);
        assertSame(Report.Start.LAST, again.reports().get("T").start());
        assertEquals(loading(last.streams().get("bottoms")), loading(again.streams().get("bottoms")), 1e-6);
    }

    /** A receiver over the overhead's dew point condenses nothing: the column runs without reflux and its condenser takes no duty. */
    @Test
    void aCondenserThatCondensesNothingTakesNoDuty() {
        var run = run(sheet(design(7.5e6, 393.15), null), null);
        closes(run);
        assertEquals(0, run.reports().get("T").readings().get("condenser"), 1);
    }

    /** A strong acid is the amine's salt: it leaves with the lean solvent, which binds less gas for it. */
    @Test
    void aStrongAcidStaysInTheSolventAndLeansIt() {
        var plan = THERMO.tagModel().speciation();
        assertNotNull(plan);
        var salt = java.util.Arrays.stream(plan.entries().toArray(com.wormzjl.icheme.science.solute.SpeciationPlan.Entry[]::new)).filter(e -> e.law().strong()).findFirst().orElseThrow();
        String id = THERMO.tagModel().tags().get(salt.tag()).id();
        var design = design(7.5e6, 323.15);
        double amine = design.feedComponentMolarFlowsMolPerSecond()[1], water = design.feedComponentMolarFlowsMolPerSecond()[0] * 18.0153e-3;
        double kilograms = 0.03 * amine * salt.molarMass();
        var run = run(sheet(design, new Flowsheet.Crude("salted", Map.of(), new JsonObject(), Map.of(), Map.of(id, Map.of("Water", kilograms / water)))), null);
        closes(run);
        double fed = run.streams().get("feed").tags().total(salt.tag());
        assertTrue(fed > 0.9 * kilograms, id + " fed: " + fed);
        assertEquals(fed, run.streams().get("bottoms").tags().total(salt.tag()), 1e-12 * fed, id + " in the bottoms");
        assertEquals(0, run.streams().get("overhead").tags().total(salt.tag()), 0, "none in the gas");
        double lean = loading(run.streams().get("bottoms")), without = loading(run(sheet(design, null), null).streams().get("bottoms"));
        assertTrue(lean < without - 0.001, "leaner than without the acid: " + lean + " against " + without);
    }

    /** What a run of {@code sheet} says where the column refuses it. */
    private static String refused(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        }, null);
        org.junit.jupiter.api.Assertions.assertNotEquals(FlowsheetRun.Status.STEADY, run.status());
        return String.valueOf(run);
    }

    /** After a change of the amine the column's last state fits it no more: the next run learns its start (review F1), on both gases. */
    @Test
    void anotherAmineStartsAgain() {
        var first = run(sheet(design(7.5e6, 323.15), null), null);
        var other = design(V3AmineTestInputs.MDEA, 0.2, 0.3, 2e5, 7.5e6, 323.15);
        var second = run(sheet(other, null), first);
        assertSame(Report.Start.LEARNED, second.reports().get("T").start());
        closes(second, new SolventService("Methyldiethanolamine", AXIS));
        // Nor does a sheet without any amine hold it.
        var warm = first.reports().get("T").warm();
        assertNotNull(warm);
        org.junit.jupiter.api.Assertions.assertFalse(warm.current(CATALOG.restrict(NETWORK, List.of("Methane", "Propane"))));
    }

    /** Under vacuum the column keeps what enters it on either vacuum pump; a steam ejector's condensed steam has no outlet, so it is refused (S33). */
    @Test
    void underVacuumItTakesAVacuumPump() {
        var design = design(V3AmineTestInputs.MEA, 0.45, 0, 0.5e5, 7.5e6, 313.15);
        for (var vacuum : ColumnComponents.Vacuum.values()) {
            var sheet = sheet(design, null, door -> door.addProperty(ColumnDoor.VACUUM, vacuum.name()), Map.of());
            if (vacuum.pump()) closes(run(sheet, null));
            else assertTrue(refused(sheet).contains(SolventService.NO_EJECTOR), () -> refused(sheet));
        }
    }

    /** A sheet's run refuses what the service does not take, as the design does. */
    @Test
    void aDrawAndStrippingSteamAreRefused() {
        var draw = sheet(design(7.5e6, 323.15), null, door -> door.add("draws", com.google.gson.JsonParser.parseString("[{\"id\":\"1\",\"tray\":8,\"flow\":20}]")), Map.of());
        assertTrue(refused(draw).contains(SolventService.NO_DRAWS), () -> refused(draw));
        var steam = sheet(design(7.5e6, 323.15), null, door -> door.add("steam", com.google.gson.JsonParser.parseString("[{\"id\":\"1\",\"stage\":17,\"flow\":20,\"temperature\":450}]")), Map.of());
        assertTrue(refused(steam).contains(SolventService.NO_STEAM), () -> refused(steam));
    }

    /** Oil in the solvent and a pumparound's duty leave the balances closed. */
    @Test
    void oilAndAPumparoundCloseToo() {
        closes(run(sheet(design(7.5e6, 323.15), null, door -> {
        }, Map.of("Propane", .5, "crude_pc08", .2)), null));
        closes(run(sheet(design(7.5e6, 323.15), null, door -> door.add("pumparounds",
                com.google.gson.JsonParser.parseString("[{\"id\":\"1\",\"return_tray\":2,\"draw_tray\":4,\"duty\":-3e5,\"split\":\"RETURN_TRAY\"}]")), Map.of()), null));
    }

    /** A run's results, stored and read again, hold the column's request with its chemistry; the format before it is dropped whole. */
    @Test
    void itsStoredResultsHoldItsRequest() {
        var sheet = sheet(design(7.5e6, 323.15), null);
        var run = run(sheet, null);
        byte[] stored = com.wormzjl.icheme.network.SimulatorResults.fitted(new com.wormzjl.icheme.client.gui.flowsheet.SimulatorHost.Finished(sheet, run, 1), sheet,
                com.wormzjl.icheme.science.flowsheet.FlowsheetFile.write(sheet));
        var back = com.wormzjl.icheme.network.SimulatorResults.read(stored, sheet, MODEL);
        assertNotNull(back);
        var asked = back.run().reports().get("T").display().inspection().orElseThrow().input();
        assertNotNull(asked.chemistry());
        assertEquals(run.reports().get("T").display().inspection().orElseThrow().input(), asked);
        stored[0] = (byte) (com.wormzjl.icheme.network.SimulatorResults.FORMAT - 1);
        org.junit.jupiter.api.Assertions.assertNull(com.wormzjl.icheme.network.SimulatorResults.read(stored, sheet, MODEL));
    }

    /** The service reads in any case, and the sheet's compounds follow it; a name that is no service adds none. */
    @Test
    void theServiceReadsInAnyCase() {
        var as = new java.util.ArrayList<List<String>>();
        for (String name : List.of("AMINE", "amine", "BRINE")) as.add(SheetCompounds.of(sheet(design(7.5e6, 323.15), null, door -> door.addProperty(ColumnDoor.SERVICE, name), Map.of()), CATALOG));
        assertEquals(as.get(0), as.get(1));
        assertTrue(as.get(1).contains("MonoethanolamineHydrogenSulfide"), "what the amine binds");
        org.junit.jupiter.api.Assertions.assertFalse(as.get(2).contains("MonoethanolamineHydrogenSulfide"));
    }

    /** What a regenerator's flood moved by with F1b (review N1): a clean solvent keeps 95 % of a non-foaming one's capacity, so the trays read 1/0.95 of the flood they read before. */
    @Test
    void aCleanSolventsFloodStandsOnItsSystemFactor() {
        var sheet = sheet(design(7.5e6, 323.15).withColumnDiameter(1.8), null);
        var ran = run(sheet, null).reports().get("T").display().inspection().orElseThrow().input();
        assertNotNull(ran.foaming());
        double[] flood = new double[2];
        for (int k = 0; k < 2; k++) {
            var outcome = ColumnSolve.calculate(k == 0 ? ran.withFoaming(null) : ran, null, CATALOG, com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.SCREEN, ColumnSolve.ColdStart.LEARNED, () -> {
            });
            flood[k] = assertInstanceOf(com.wormzjl.icheme.science.column.v3.V3ColumnOutcome.Success.class, outcome).result().trayHydraulics().orElseThrow().maximumFloodFraction();
        }
        System.out.printf(java.util.Locale.ROOT, "REGENERATOR 1.8 m: flood %.4f before, %.4f now%n", flood[0], flood[1]);
        assertEquals(1 / .95, flood[1] / flood[0], .005);
    }

    /** Size all gives the column a diameter and trays its loads fit, and reads the solvent as the column solves it. */
    @Test
    void sizeAllSizesTheRegenerator() {
        var sheet = sheet(design(7.5e6, 323.15).withColumnDiameter(2), null);
        var all = FlowsheetRuns.sizeAll(sheet, run(sheet, null), THERMO);
        var unit = all.sized().units().get("T");
        var size = (ColumnSizing.Size) unit.size();
        assertEquals(16, size.layout().trays());
        // About 30 kg/s of solvent against some 3 kg/s of steam at 2 bar: the sump's hold-up sets the tower, 3 m.
        assertEquals(3, size.diameter(), 1e-9);
        assertEquals(com.wormzjl.icheme.science.flowsheet.sizing.Lamp.GREEN, unit.rating().lamp(), () -> unit.rating().toString());
    }
}

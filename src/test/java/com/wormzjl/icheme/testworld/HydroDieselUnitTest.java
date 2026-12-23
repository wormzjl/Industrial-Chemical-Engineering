package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.RevisionNotice;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-300 on its sheet, without a world (batch 2026-12-23-test-world-hydroprocessing, P2a): the settled sheet closes its balances and
 * makes its product at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class HydroDieselUnitTest {
    /** The sulfur a diesel may hold, and the most a bed may rise, K. */
    private static final double SPECIFICATION = 10e-6, RISE = 55;
    /** The streams that cross the unit's edge outward. */
    private static final List<String> OUT = List.of(HydroUnit.PRODUCT, HydroUnit.NAPHTHA, HydroUnit.OFF_GAS, HydroUnit.FLASH_GAS, HydroUnit.PURGE, HydroUnit.SOUR_WATER, HydroUnit.STRIPPER_WATER);

    private static HydroSizing.Case fresh;

    @BeforeAll
    static void run() {
        fresh = HydroSizing.rated(built(0));
    }

    private static Flowsheet built(double hours) {
        return HydroSizing.holding(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, hours), HydroUnit.STRIPPER, HydroUnit.SIZED);
    }

    @Test
    void theCatalystsAreInTheirRangesAndOnTheirRecords() {
        assertEquals(List.of(HydroCatalysts.GUARD, HydroCatalysts.ACTIVE_HDM, HydroCatalysts.COMO, HydroCatalysts.NIMO, HydroCatalysts.NIW_Y), List.copyOf(HydroCatalysts.DESIGNS.keySet()));
        HydroCatalysts.DESIGNS.values().forEach(CatalystDesign::checked);
        HydroCatalysts.check(HydroSizing.CATALOG.catalysts());
        assertEquals(1, HydroCatalysts.LOADED.sulfided());
    }

    @Test
    void theFeedIsTheCrudeUnitsDiesel() {
        assertEquals(22.7135, fresh.stream(HydroUnit.FEED).mass(), 1e-3);
        assertEquals(3683.08e-6, fresh.tag(HydroUnit.FEED, "sulfur") / fresh.stream(HydroUnit.FEED).mass(), 1e-7);
        assertEquals(62.735e-6, fresh.tag(HydroUnit.FEED, "nitrogen") / fresh.stream(HydroUnit.FEED).mass(), 1e-8);
    }

    @Test
    void theSheetClosesItsBalances() {
        closes(fresh);
        assertEquals(Set.of(HydroUnit.WASH_MIXER + " mixer.pressures", HydroUnit.REACTOR + " trickle_bed.quench_round"), warnings(fresh.run()));
    }

    /** What the unit makes, against section 1 of HYDROPROCESSING_PLAN.md within 10 %. */
    @Test
    void theSheetMakesThePlansProducts() {
        double reacted = reacted(fresh), purge = fresh.moles(HydroUnit.PURGE, "Hydrogen");
        assertEquals(17, reacted, 1.7, "hydrogen reacted");
        assertEquals(7, purge, .7, "hydrogen purged");
        assertEquals(6, HydroUnit.MAKEUP_FLOW - reacted - purge, .6, "hydrogen dissolved");
        assertEquals(290, fresh.stream(HydroUnit.TREAT_GAS).total(), 1, "gas to the reactor");
        assertEquals(HydroUnit.RECYCLE_FLOW, fresh.stream(HydroUnit.RECYCLE).total(), 1e-6, "the recycle is not short");
        assertEquals(.013, fresh.moles(HydroUnit.RECYCLE, "HydrogenSulfide") / HydroUnit.RECYCLE_FLOW, .0013, "hydrogen sulfide in the recycle");
        assertEquals(21.3, fresh.stream(HydroUnit.PRODUCT).mass(), 2.13);
        assertEquals(1.4, fresh.stream(HydroUnit.NAPHTHA).mass(), .14);
        assertEquals(8.4, fresh.reading(HydroUnit.REACTOR, TrickleBedUnit.zone(0, TrickleBedUnit.RISE)), .84, "the first bed's rise");
        inSpecification(fresh);
        assertProducts(HydroUnit.SIZED.fresh(), HydroSizing.products(fresh));
    }

    /** The condenser is the smallest shell there is; the stripper's feed line is laid as one line of its three runs' area. */
    @Test
    void everySizeIsGreenOrNamed() {
        assertEquals(Set.of(HydroUnit.CONDENSER, HydroUnit.STRIPPER_FEED), fresh.offGreen().keySet(), () -> fresh.offGreen().toString());
        for (String tag : HydroUnit.SIZED.units().keySet())
            if (!tag.equals(HydroUnit.LETDOWN)) assertNotNull(HydroUnit.SIZED.shape(tag), tag);
        assertEquals(EquipmentShape.Kind.TRICKLE_BED_REACTOR, HydroUnit.SIZED.shape(HydroUnit.REACTOR).kind());
        assertEquals(.15, HydroUnit.SIZED.bore(HydroUnit.STRIPPER_FEED));
    }

    @Test
    void theReactorIsTheSheets() {
        var library = Map.of(HydroCatalysts.COMO, HydroCatalysts.design(HydroCatalysts.COMO));
        var unit = fresh.sheet().units().stream().filter(u -> u.id().equals(HydroUnit.REACTOR)).findFirst().orElseThrow();
        assertEquals(TrickleBedUnit.design(unit.params(), library::get), HydroUnit.reactor());
        assertEquals(new ReactorSizing.Size(HydroUnit.reactor()), fresh.sized().units().get(HydroUnit.REACTOR).size());
        var filled = TrickleBedUnit.filled(HydroUnit.reactor(), HydroSizing.CATALOG.catalysts());
        double volume = 0;
        for (var zone : filled.zones()) {
            assertTrue(zone.catalystKilograms() > 0);
            volume += zone.heightMetres() * Math.PI / 4 * HydroUnit.REACTOR_DIAMETER * HydroUnit.REACTOR_DIAMETER;
        }
        // 2.0 volumes of oil at 15 °C an hour over the beds: 22.7 kg/s at about 830 kg/m³.
        assertEquals(2.0, fresh.stream(HydroUnit.FEED).mass() / 830 * 3600 / volume, .2);
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        var sheet = fresh.sheet();
        if (HydroUnit.class.getResource(HydroUnit.CASE) == null) throw stale("resource is missing", sheet);
        var body = SheetBody.unpack(HydroUnit.simulatorCase());
        if (!java.util.Arrays.equals(FlowsheetFile.write(sheet), body.sheet())) throw stale("sheet is not HydroUnitSheets.diesel's at HydroUnit.SIZED", sheet);
        var stored = SimulatorResults.read(body.results(), sheet, HydroSizing.MODEL);
        if (stored == null) throw stale("results do not read", sheet);
        assertEquals(RevisionNotice.tokens(sheet, HydroSizing.CATALOG), stored.ranOn());
        assertEquals(FlowsheetRun.Status.STEADY, stored.run().status());
        for (var stream : fresh.run().streams().entrySet()) {
            double was = stored.run().streams().get(stream.getKey()).mass(), is = stream.getValue().mass();
            if (Math.abs(was - is) > 2e-3 * is) throw stale("stream " + stream.getKey() + " was " + was + " kg/s and is " + is, sheet);
        }
    }

    /** The case as it would be stored now goes to the build folder, to copy over the resource once its change is understood. */
    private static AssertionError stale(String why, Flowsheet sheet) throws IOException {
        var at = Path.of("build", "hydro-cases", Path.of(HydroUnit.CASE).getFileName().toString());
        Files.createDirectories(at.getParent());
        Files.write(at, HydroSizing.on(() -> CrudeUnitPlant.simulatorCase(sheet, fresh.run(), HydroSizing.thermo())));
        return new AssertionError("The stored case's " + why + ". Made again: " + at.toAbsolutePath());
    }

    /** The stripper's rig: every unit on its plot, and its design solves at the sheet's feed, which is under the most it takes. */
    @Test
    void theStripperIsDesignedOverItsFeed() {
        var options = HydroUnit.options(HydroSizing.CATALOG, HydroUnit.SIZED);
        assertEquals(1, options.layout().condenser().size());
        assertEquals(Set.of("offgas", "distillate", "water", CrudeUnitPlant.BOTTOMS), options.productBores().keySet());
        var input = options.design().apply(HydroSizing.CATALOG);
        var set = Setpoints.of(ColumnOperatingPoint.of(input));
        double feed = HydroUnit.SIZED.column().feed().values().stream().mapToDouble(n -> n).sum();
        assertEquals(HydroUnit.DESIGN_MARGIN * feed, set.designFeedRate(), 1e-9 * feed);
        assertEquals(feed, set.withFeedRate(feed).feedRate());

        var solved = assertInstanceOf(ColumnSolve.Solved.class, solve(input, feed / set.designFeedRate(), set));
        assertEquals("", solved.note());
        assertArrayEquals(new double[0], solved.table().reference().pumparounds());
    }

    private static ColumnSolve.Outcome solve(com.wormzjl.icheme.science.column.v3.V3ColumnInput design, double share, Setpoints set) {
        var basis = design.componentBasis();
        var ids = basis.componentIds().stream().filter(id -> !id.equals("Water")).toList();
        var model = HydroSizing.MODEL.on(ids, true);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        double total = 0;
        for (int c = 0; c < basis.componentCount(); c++) {
            double n = share * design.feedComponentMolarFlowsMolPerSecond()[c];
            if (n > 0) feed[axis.indexOf(basis.componentId(c))] = n;
            total += n;
        }
        double pressure = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
        double enthalpy = model.whole().flashTP(design.feedTemperatureKelvin(), pressure, feed.clone(), () -> {
        }).enthalpy() / total;
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(share * s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.ENTHALPY, design, set, new ColumnSolve.Taken(feed, enthalpy, steam), null, ColumnComponents.Condenser.EXCHANGER,
                set.pumparoundsPerFeed(), pressure, ColumnSolve.Job.steamPressures(design), List.of()), model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
        });
    }

    /**
     * Size all on the unsized sheet, on fresh and on 1,000 h old catalyst, gives the constants; and the unit at these sizes stays in
     * specification with the old catalyst. The hydrogen's exchanger is then yellow: the effluent comes within 7.7 K of the hydrogen's
     * set, which no surface changes.
     */
    @Test
    void theUnitIsSizedAgainAndHoldsCokedCatalyst() {
        double hours = 1000;
        var young = CompletableFuture.supplyAsync(() -> HydroSizing.sizedAll(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, 0)));
        var old = HydroSizing.sizedAll(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, hours));
        var again = HydroSizing.on(() -> HydroSizing.diesel(young.join(), old));
        var held = HydroUnit.SIZED;
        assertEquals(held.units(), again.units());
        assertEquals(held.lines(), again.lines());
        assertEquals(held.pumps().keySet(), again.pumps().keySet());
        held.pumps().forEach((tag, pump) -> {
            assertEquals(pump.flow(), again.pumps().get(tag).flow(), .01 * pump.flow(), tag);
            assertEquals(pump.head(), again.pumps().get(tag).head(), .01 * pump.head(), tag);
        });
        held.fires().forEach((tag, fire) -> {
            assertEquals(fire.duty(), again.fires().get(tag).duty(), .01 * fire.duty(), tag);
            assertEquals(fire.fuelBore(), again.fires().get(tag).fuelBore(), tag);
        });
        assertEquals(held.column().diameter(), again.column().diameter());
        assertEquals(held.column().condenserWater(), again.column().condenserWater());
        assertEquals(held.column().feedTemperature(), again.column().feedTemperature(), .5);
        assertEquals(held.column().feed().keySet(), again.column().feed().keySet());
        held.column().feed().forEach((id, n) -> assertEquals(n, again.column().feed().get(id), .01 * n + 1e-4, id));
        assertProducts(held.coked(), again.coked());

        var coked = HydroSizing.rated(built(hours));
        closes(coked);
        inSpecification(coked);
        assertEquals(4.1e-6, coked.tag(HydroUnit.PRODUCT, "sulfur") / coked.stream(HydroUnit.PRODUCT).mass(), .41e-6);
        assertEquals(Set.of(HydroUnit.CONDENSER, HydroUnit.STRIPPER_FEED, HydroUnit.HYDROGEN_EXCHANGER), coked.offGreen().keySet(), () -> coked.offGreen().toString());
    }

    private static double reacted(HydroSizing.Case at) {
        return at.reading(HydroUnit.REACTOR, TrickleBedUnit.HYDROGEN_CONSUMED) / HydroSizing.MODEL.molecularWeights()[HydroSizing.MODEL.components().indexOf("Hydrogen")];
    }

    /** Mass, heat, hydrogen, sulfur and nitrogen in are out, to what the recycle's tolerance (1e-4 of its flow) leaves. */
    private static void closes(HydroSizing.Case at) {
        var run = at.run();
        assertEquals(FlowsheetRun.Status.STEADY, run.status());
        assertEquals(0, run.massGap(), 1e-5 * run.massIn(), "mass");
        assertEquals(0, run.heatGap(), 1e-4 * run.duties(), "heat");
        assertEquals(HydroUnit.MAKEUP_FLOW, reacted(at) + out(at, "Hydrogen"), 1e-3 * HydroUnit.MAKEUP_FLOW, "hydrogen");
        double sulfur = at.tag(HydroUnit.FEED, "sulfur") / .032065, nitrogen = at.tag(HydroUnit.FEED, "nitrogen") / .014007;
        assertEquals(sulfur, out(at, "HydrogenSulfide") + OUT.stream().mapToDouble(s -> at.tag(s, "sulfur") / .032065).sum(), 1e-3 * sulfur, "sulfur");
        // The stripper's water holds its ammonia as ammonium, counted as nitrogen. Each unit closes nitrogen exactly; the recycle's tear
        // leaves 1.6e-4 mol/s of ammonia, a trace of the flow the tolerance is on.
        assertEquals(nitrogen, out(at, "Ammonia") + OUT.stream().mapToDouble(s -> (at.tag(s, "nitrogen") + at.tag(s, "ammonium")) / .014007).sum(), 3e-3 * nitrogen, "nitrogen");
    }

    private static double out(HydroSizing.Case at, String component) {
        return OUT.stream().mapToDouble(s -> at.moles(s, component)).sum();
    }

    private static void inSpecification(HydroSizing.Case at) {
        double sulfur = at.tag(HydroUnit.PRODUCT, "sulfur") / at.stream(HydroUnit.PRODUCT).mass();
        assertTrue(sulfur <= SPECIFICATION, () -> "the diesel holds " + sulfur * 1e6 + " ppm sulfur");
        for (int bed = 0; bed < HydroUnit.BEDS.size(); bed++) {
            double rise = at.reading(HydroUnit.REACTOR, TrickleBedUnit.zone(bed, TrickleBedUnit.RISE));
            assertTrue(rise > 0 && rise <= RISE, "bed " + (bed + 1) + " rises " + rise + " K");
        }
    }

    private static Set<String> warnings(FlowsheetRun run) {
        var out = new TreeSet<String>();
        run.reports().values().forEach(report -> report.notes().stream().filter(n -> n.severity() != Note.Severity.INFO).forEach(n -> out.add(n.subject() + " " + n.key())));
        run.log().forEach(n -> out.add(n.subject() + " " + n.key()));
        return out;
    }

    private static void assertProducts(Map<String, HydroUnit.Product> held, Map<String, HydroUnit.Product> now) {
        assertEquals(held.keySet(), now.keySet());
        held.forEach((name, product) -> {
            var is = now.get(name);
            assertEquals(product.mass(), is.mass(), .01 * product.mass(), name);
            assertEquals(product.temperature(), is.temperature(), .5, name);
            assertEquals(product.pressure(), is.pressure(), .01 * product.pressure(), name);
            assertEquals(product.sulfur(), is.sulfur(), .02 * product.sulfur() + 1e-9, name);
        });
    }
}

package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The test world's vacuum unit without a world (batch 2026-12-22-test-world-vacuum-unit): the simulator sizes it on the crude
 * unit's residue, and its rig's plot holds every unit. {@link VacuumUnitPlant#sized} itself fails where the sheet's run or Size
 * all's is not steady, or a member has no size.
 */
final class VacuumUnitPlantTest {
    /** The crude unit's residue as its sized run sent it, mol/s, 2026-12-22 ({@link CrudeUnitPlant.SizedPlant#residue}). */
    private static final String[] COMPOUNDS = {"crude_pc03", "crude_pc04", "crude_pc05", "crude_pc06", "crude_pc07", "crude_pc08", "crude_pc09", "crude_pc10", "crude_pc11", "crude_pc12"};
    private static final double[] MOLES = {.0027, .0575, 1.318, 42.616, 56.344, 50.997, 39.589, 20.963, 10.203, 5.73};

    private static VacuumUnitPlant.Sized sized;

    @BeforeAll
    static void size() {
        sized = sized(ColumnComponents.Vacuum.EJECTOR);
    }

    private static VacuumUnitPlant.Sized sized(ColumnComponents.Vacuum vacuum) {
        return VacuumUnitPlant.sized(MaterialCatalog.bundled(), new CrudeUnitPlant.Residue(amounts(), Map.of(), 473.15), vacuum);
    }

    private static Map<String, Double> amounts() {
        var amounts = new LinkedHashMap<String, Double>();
        for (int i = 0; i < COMPOUNDS.length; i++) amounts.put(COMPOUNDS[i], MOLES[i]);
        return amounts;
    }

    /**
     * The residue's contents reach the vacuum unit's products (batch 2026-12-23, fault 6): the sheet's gas oils carry the sulfur and nitrogen
     * of the cuts they hold, as the world's do, and no size, line or duty of the unit moves for it.
     */
    @Test
    void theProductsCarryTheResiduesContentsAndNoSizeMoves() throws Exception {
        var catalog = MaterialCatalog.bundled();
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
        var thermo = new FlowThermo(model, catalog, FluidMaterialCatalog.networkPackage(catalog), () -> {
        });
        double[] moles = new double[model.componentCount()];
        amounts().forEach((id, n) -> moles[model.components().indexOf(id)] = n);
        // the cuts' own contents by the network's crude, with 20 mg/kg of chloride the desalter left
        var stream = thermo.atTemperature(473.15, 5e5, moles, SolidInventory.EMPTY).withTags(SheetTags.crude(thermo, new Flowsheet.Crude("residue", Map.of(), new JsonObject(), Map.of("salt", 2e-5)), moles));
        var residue = CrudeUnitPlant.residue(stream, thermo);
        assertEquals(model.tagModel().tagCount(), residue.contents().size(), "every tag is stated, so none is taken from the default crude");

        var tagged = VacuumUnitPlant.sized(catalog, residue);
        for (var member : VacuumUnitPlant.Sized.class.getRecordComponents())
            if (!member.getName().equals("simulatorCase") && !member.getName().equals("input")) assertEquals(digits(member.getAccessor().invoke(sized)), digits(member.getAccessor().invoke(tagged)), member.getName());
        assertEquals(sized.input().columnDiameterMetres(), tagged.input().columnDiameterMetres());
        assertEquals(sized.input().feedTemperatureKelvin(), tagged.input().feedTemperatureKelvin(), 1e-9);

        // the sheet the world's simulator gets at spawn, run as a player runs it (stored results carry no contents)
        var run = FlowsheetEngine.run(FlowsheetFile.read(SheetBody.unpack(tagged.simulatorCase()).sheet()), catalog, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        double mass = 0, sulfur = 0, nitrogen = 0;
        for (var name : List.of("LVGO", "HVGO")) {
            var product = run.streams().get(name);
            mass += product.mass();
            sulfur += product.tags().total(model.tagModel().indexOf("sulfur"));
            nitrogen += product.tags().total(model.tagModel().indexOf("nitrogen"));
        }
        System.out.printf(java.util.Locale.ROOT, "VACUUM_TAGS gas oil %.2f kg/s, %.4f %% S, %.1f ppm N%n", mass, 100 * sulfur / mass, 1e6 * nitrogen / mass);
        assertEquals(1.38, 100 * sulfur / mass, .02, "the two gas oils' sulfur, %");
        assertEquals(753, 1e6 * nitrogen / mass, 10, "and nitrogen, ppm");
    }

    /** {@code value} with its numbers at twelve digits: the crude's acids and bases lengthen the compound list, and at zero they still move a sum's last digits. */
    private static String digits(Object value) {
        return Pattern.compile("\\d+\\.\\d+(E-?\\d+)?").matcher(String.valueOf(value)).replaceAll(number -> String.format(Locale.ROOT, "%.12g", Double.parseDouble(number.group())));
    }

    @Test
    void theUnitIsSizedOnTheResidue() {
        // The feed flashes on its way into the vacuum, so it enters colder than it left the heater, and partly vapour.
        double feed = sized.input().feedTemperatureKelvin();
        assertTrue(feed < VacuumUnitPlant.COIL_OUTLET - 10 && feed > VacuumUnitPlant.COIL_OUTLET - 80, "The feed enters at " + feed + " K");
        // Every liquid that leaves the vacuum has a pump of its own; the slop oil leaves on the reflux pump, and behind an ejector
        // the sour water on the ejector's discharge. The plot holds every unit, none on another (options throws).
        for (var kind : ColumnComponents.Vacuum.values()) {
            var unit = kind == ColumnComponents.Vacuum.EJECTOR ? sized : sized(kind);
            assertEquals(kind.pump() ? Set.of("water", "draw1", "draw2", CrudeUnitPlant.BOTTOMS) : Set.of("draw1", "draw2", CrudeUnitPlant.BOTTOMS), unit.productPumps().keySet());
            var vacuum = VacuumUnitPlant.options(unit).vacuum();
            assertEquals(kind, vacuum.kind());
            assertEquals(EquipmentShape.minimumSkirt(unit.input().columnDiameterMetres()), vacuum.skirt());
            assertEquals(unit.heater(), vacuum.heaters().getFirst().shape());
        }
        // The least ejector passes more than the unit asks at 10 kPa.
        assertEquals(.05, VacuumUnitPlant.options(sized).vacuum().holder().shape().diameter(), 1e-9);
    }

    /**
     * The column's start while its heater warms the feed: at 600 K its solve cuts the pumparounds to half of their duty, and
     * from there each solve asks for the last one's. Half solves no feed from 608 K, the set duties none under 645 K: the column
     * runs on a share between them, and at its set duties at the design's feed.
     */
    @Test
    void theColumnRunsOnEveryFeedItsHeaterWarmsThrough() {
        double[] set = Setpoints.of(ColumnOperatingPoint.of(sized.input())).pumparoundsPerFeed();
        for (double rate : new double[]{.6, 1}) {
            double[] asked = set;
            V3NeuralSeed seed = null;
            for (double t = 600; t <= 660; t += 10) {
                var solved = assertInstanceOf(ColumnSolve.Solved.class, solve(t, rate, asked, seed), "fed at " + t + " K and " + rate + " of its rate");
                asked = solved.table().reference().pumparounds();
                seed = solved.seed();
            }
            assertArrayEquals(set, asked, "at the set duties");
        }
    }

    /**
     * A duty cut to half at 600 K, asked again at 650.4 K and 80 % of the rate, where the reloaded unit stood passing its feed:
     * no share under that half solves, and the solve goes back to the set duties, which do.
     */
    @Test
    void aDutyCutForAColdFeedComesBackToItsSetPointAsTheFeedWarms() {
        double[] set = Setpoints.of(ColumnOperatingPoint.of(sized.input())).pumparoundsPerFeed();
        var cold = assertInstanceOf(ColumnSolve.Solved.class, solve(600, 1, set, null));
        double[] cut = cold.table().reference().pumparounds();
        for (int j = 0; j < set.length; j++) assertEquals(.5 * set[j], cut[j], 1e-9 * Math.abs(set[j]), "the cold feed's duty of pumparound " + (j + 1));

        var warm = assertInstanceOf(ColumnSolve.Solved.class, solve(650.4, .8, cut, cold.seed()));
        assertArrayEquals(set, warm.table().reference().pumparounds(), "at the set duties");
        assertEquals("", warm.note());
    }

    /**
     * The last step of a cut duty's climb, asked at the set point with the half-way step and the duties of the table in force
     * behind it: at 650 K the set point solves; at 642 K it does not and the step does; at 640 K neither does, and the solve
     * comes back to the table's duties, where it fell to 65 % before and climbed again for good.
     */
    @Test
    void aClimbingDutyEndsAtTheLastTheColumnSolves() {
        double[] set = Setpoints.of(ColumnOperatingPoint.of(sized.input())).pumparoundsPerFeed();
        double[][] cases = {{650, .9125, 1}, {642, .901, .9505}, {640, .943, .943}};
        java.util.stream.IntStream.range(0, cases.length).parallel().forEach(i -> {
            double at = cases[i][1], ends = cases[i][2];
            String where = cases[i][0] + " K from " + at;
            var table = assertInstanceOf(ColumnSolve.Solved.class, solve(cases[i][0], 1, times(set, at), null), where + ", the table in force");
            double[] standing = table.table().reference().pumparounds();
            assertArrayEquals(times(set, at), standing, where);
            var solved = assertInstanceOf(ColumnSolve.Solved.class, solve(cases[i][0], 1, set, table.seed(), List.of(times(set, (1 + at) / 2), set, standing)), where);
            assertArrayEquals(ends == 1 ? set : ends == at ? standing : times(set, (1 + at) / 2), solved.table().reference().pumparounds(), where);
            assertEquals(ends == 1 ? "" : String.format(java.util.Locale.ROOT, "pumparounds at %.0f %% of their duty: the column's heat", 100 * ends), solved.note(), where);
        });
    }

    private static double[] times(double[] duties, double share) {
        return java.util.Arrays.stream(duties).map(q -> q * share).toArray();
    }

    private static ColumnSolve.Outcome solve(double temperature, double share, double[] pumparounds, V3NeuralSeed seed) {
        return solve(temperature, share, pumparounds, seed, List.of());
    }

    private static ColumnSolve.Outcome solve(double temperature, double share, double[] pumparounds, V3NeuralSeed seed, List<double[]> fallbacks) {
        var design = sized.input();
        var catalog = MaterialCatalog.bundled();
        var basis = design.componentBasis();
        var ids = new ArrayList<String>();
        for (int c = 0; c < basis.componentCount(); c++) if (!basis.componentId(c).equals("Water")) ids.add(basis.componentId(c));
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog)).on(ids, true);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        double total = 0;
        for (int c = 0; c < basis.componentCount(); c++) {
            double n = share * design.feedComponentMolarFlowsMolPerSecond()[c];
            if (n > 0) feed[axis.indexOf(basis.componentId(c))] = n;
            total += n;
        }
        double enthalpy = model.whole().flashTP(temperature, ColumnSolve.Job.stagePressure(design, design.feedStageNumber()), feed.clone(), () -> {}).enthalpy() / total;
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(share * s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.ENTHALPY, design, Setpoints.of(ColumnOperatingPoint.of(design)), new ColumnSolve.Taken(feed, enthalpy, steam), seed,
                ColumnComponents.Condenser.EXCHANGER, pumparounds, ColumnSolve.Job.stagePressure(design, design.feedStageNumber()), ColumnSolve.Job.steamPressures(design), fallbacks), model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
    }
}

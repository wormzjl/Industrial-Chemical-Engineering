package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The running column's solve on a sour water: the reference stripper of the column model ({@code V3SourWaterStripperTest}: 10 kg/s with
 * 0.30 mol/kg of ammonia and 0.20 of hydrogen sulfide at 95 °C, ten trays, 1.6 bar) as the network feeds it and takes its products.
 */
class ColumnSolveSourWaterTest {
    private static final double SECONDS = 5;
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final int WATER = AXIS.size() - 1, AMMONIA = AXIS.indexOf("Ammonia"), SULFIDE = AXIS.indexOf("HydrogenSulfide");

    /** The feed of {@code design} on the world list, mol/s: every gas whole. */
    static double[] feed(V3ColumnInput design) {
        double[] out = new double[AXIS.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) out[AXIS.indexOf(design.componentBasis().componentId(c))] = flows[c];
        return out;
    }

    /**
     * A stripper with a pumparound on its upper trays: the world's ladder of duties solves on the rate law's trays, as its sheet does. The two agree
     * within what separates the strict closure from the running column's, where equilibrium trays leave a fifth less ammonia. The sheet's block states the
     * same foaming, which sets the drop a tray stands at.
     */
    @Test
    void aPumparoundsColumnIsOnTheSheetsTrays() {
        var d = V3SourWaterTestInputs.reference(3);
        double[] left = new double[3];
        for (double diameter : new double[] {V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 1.2}) {
            var design = new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(), d.feedStageNumber(),
                    d.topPressurePascal(), d.stagePressureDropPascal(), d.specifications(), List.of(), List.of(), List.of(new com.wormzjl.icheme.science.column.v3.V3PumparoundSpec(3, 5, -2e5,
                    com.wormzjl.icheme.science.column.v3.V3PumparoundSpec.Split.RETURN_TRAY)), diameter).withChemistry(d.chemistry());
            boolean rated = diameter == 1.2;
            var world = solved(design, 0, 0);
            left[rated ? 1 : 0] = milligrams(world, feed(design), AMMONIA);
            if (!rated) continue;
            var sheet = assertInstanceOf(com.wormzjl.icheme.science.column.v3.V3ColumnOutcome.Success.class, ColumnSolve.calculate(design.withFoaming(world.seed().input().foaming()), null, MaterialCatalog.bundled(),
                    V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, ColumnSolve.ColdStart.LEARNED, () -> {})).result().warmSeed().orElseThrow();
            double[] sump = sheet.liquid()[sheet.liquid().length - 1];
            left[2] = 1e6 * sump[design.componentBasis().componentIds().indexOf("Ammonia")] * WORLD.molecularWeight(AMMONIA) / (sump[design.componentBasis().componentIds().indexOf("Water")] * WORLD.molecularWeight(WATER));
        }
        System.out.printf(Locale.ROOT, "SOUR_WATER_PUMPAROUND ammonia %.2f mg/kg on equilibrium trays, %.2f in the world, %.2f on the sheet%n", left[0], left[1], left[2]);
        assertEquals(left[2], left[1], .002 * left[2]);
        assertTrue(left[1] > 1.1 * left[0], "the rate law's trays");
    }

    private static ColumnSolve.Outcome solve(V3ColumnInput design, double[] feed, double anion, double cation) {
        final double rate = Arrays.stream(feed).sum();
        double watts = 0, receiver = 0;
        for (var s : design.specifications()) {
            if (s instanceof V3ColumnSpecification.ReboilerDuty d) watts = d.watts();
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature c) receiver = c.kelvin();
        }
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double[] perFeed = steam.stream().mapToDouble(s -> s.rate() / rate).toArray();
        var set = new Setpoints(rate, rate, receiver, 0, watts / rate, perFeed, new double[0], design.pumparounds().stream().mapToDouble(p -> p.dutyWatts() / rate).toArray());
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed, Double.NaN, steam, anion, cation, SolventFoaming.Dirt.NONE, null), null,
                ColumnComponents.Condenser.EXCHANGER), WORLD.on(List.of("Ammonia", "HydrogenSulfide")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
    }

    private static ColumnSolve.Solved solved(V3ColumnInput design, double anion, double cation) {
        var outcome = solve(design, feed(design), anion, cation);
        return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    /** What the bottoms hold of compound {@code c} in all its forms, mg per kg of their water. */
    private static double milligrams(ColumnSolve.Solved solved, double[] feed, int c) {
        double[] bottoms = solved.table().split(feed)[solved.table().product(Port.BOTTOMS, 0)];
        return 1e6 * bottoms[c] * WORLD.molecularWeight(c) / (bottoms[WATER] * WORLD.molecularWeight(WATER));
    }

    /** The column model's bottoms at three duties, an off gas and bottoms alone, and a cycle whose moles and energy close. */
    @Test
    void theStripperOfTheNetworksSourWaterIsTheModels() {
        double[] megawatts = {2.5, 3, 3.5}, ammonia = {512, 135, 40.9}, sulfide = {43.3, 7.90, 1.13};
        for (int n = 0; n < megawatts.length; n++) {
            var design = V3SourWaterTestInputs.reference(megawatts[n]);
            double[] feed = feed(design);
            var solved = solved(design, 0, 0);
            var table = solved.table();
            assertEquals(List.of(Port.OFF_GAS, Port.BOTTOMS), table.products().stream().map(SplitTable.Product::port).sorted().toList());
            System.out.printf(Locale.ROOT, "SOUR_WATER_SOLVE %.1f MW: ammonia %.1f mg/kg, hydrogen sulfide %.2f, bottoms %.1f °C, condenser %.0f kW, ionised %.4f of the ammonia and %.4f of the sulfide%n", megawatts[n],
                    milligrams(solved, feed, AMMONIA), milligrams(solved, feed, SULFIDE), table.bottomsTemperature() - 273.15, table.condenserPerFeed() * Arrays.stream(feed).sum() / 1e3,
                    table.solvent().ionised(table.product(Port.BOTTOMS, 0), AMMONIA), table.solvent().ionised(table.product(Port.BOTTOMS, 0), SULFIDE));
            assertEquals(ammonia[n], milligrams(solved, feed, AMMONIA), .03 * ammonia[n]);
            assertEquals(sulfide[n], milligrams(solved, feed, SULFIDE), .05 * sulfide[n]);
            double[] taken = Arrays.stream(feed).map(v -> v * SECONDS).toArray(), room = {Double.MAX_VALUE, Double.MAX_VALUE};
            double[][] h = solved.enthalpy();
            var step = ColumnCycle.step(table, table.reference().setpoints(), SECONDS, new Account(taken, table.reference().feedEnthalpy() * Arrays.stream(taken).sum()), List.of(), room, (k, v) -> dot(h[k], v), false);
            assertFalse(step.passing() || step.tripped(), () -> "it strips: " + step.conditions());
            double[] out = new double[AXIS.size()];
            double given = 0;
            for (var p : step.products()) {
                for (int c = 0; c < out.length; c++) out[c] += p.moles()[c];
                given += p.energy();
            }
            for (int c = 0; c < out.length; c++) assertEquals(step.feed().moles()[c], out[c], 1e-12 * Math.max(1, out[c]), AXIS.get(c));
            assertEquals(step.feed().energy() + step.reboiler() + step.condenser(), given, 1e-9 * Math.abs(given));
        }
    }

    /** The reference with {@code moles} mol/s of live steam into its sump. */
    static V3ColumnInput steamed(double megawatts, double moles) {
        var d = V3SourWaterTestInputs.reference(megawatts);
        return new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(), d.feedStageNumber(),
                d.topPressurePascal(), d.stagePressureDropPascal(), d.specifications(), List.of(), List.of(new V3SteamFeedSpec(d.stageCount() + 1, moles, 406.7)), List.of(), d.columnDiameterMetres()).withChemistry(d.chemistry());
    }

    /** What the steam rows of {@code design} bring in a cycle. */
    private static List<Account> steam(V3ColumnInput design) {
        double[] pascal = ColumnSolve.Job.steamPressures(design);
        var out = new java.util.ArrayList<Account>();
        for (int j = 0; j < pascal.length; j++) {
            double[] n = new double[AXIS.size()];
            n[WATER] = design.steamFeeds().get(j).molarFlowMolPerSecond() * SECONDS;
            out.add(new Account(n, WORLD.flashTP(design.steamFeeds().get(j).temperatureKelvin(), pascal[j], n.clone(), () -> {}).enthalpy()));
        }
        return out;
    }

    /** 77 mol/s of steam into the sump, 3 MW of latent heat, and no reboiler: the column model's 85 mg/kg of ammonia, and the steam's water leaves with the bottoms. */
    @Test
    void liveSteamStripsInPlaceOfTheReboiler() {
        var design = steamed(0, 77);
        double[] feed = feed(design), taken = Arrays.stream(feed).map(v -> v * SECONDS).toArray();
        var solved = solved(design, 0, 0);
        var table = solved.table();
        var brought = steam(design);
        double[][] h = solved.enthalpy();
        var step = ColumnCycle.step(table, table.reference().setpoints(), SECONDS, new Account(taken, table.reference().feedEnthalpy() * Arrays.stream(taken).sum()), brought, new double[] {Double.MAX_VALUE, Double.MAX_VALUE}, (k, v) -> dot(h[k], v), false);
        assertFalse(step.passing() || step.tripped(), () -> "it strips: " + step.conditions());
        var bottoms = step.products().get(table.product(Port.BOTTOMS, 0)).moles();
        assertEquals(84.8, 1e6 * bottoms[AMMONIA] * WORLD.molecularWeight(AMMONIA) / (bottoms[WATER] * WORLD.molecularWeight(WATER)), 4);
        assertTrue(bottoms[WATER] > taken[WATER] + 60 * SECONDS, "the steam's water in the bottoms");
        assertEquals(0, step.reboiler(), 0);
        double given = 0;
        double[] out = new double[AXIS.size()];
        for (var p : step.products()) {
            given += p.energy();
            for (int c = 0; c < out.length; c++) out[c] += p.moles()[c];
        }
        for (int c = 0; c < out.length; c++) assertEquals(taken[c] + brought.getFirst().moles()[c], out[c], 1e-12 * Math.max(1, out[c]), AXIS.get(c));
        assertEquals(step.feed().energy() + brought.getFirst().energy() + step.condenser(), given, 1e-9 * Math.abs(given));
    }

    /** The buffers' size: what the bottoms take per mole of feed counts the live steam, as the cycle's own bottoms do. */
    @Test
    void theBottomsPerFeedCountTheLiveSteam() {
        var design = steamed(0, 77);
        double[] pooled = feed(design);
        double rate = Arrays.stream(pooled).sum();
        var table = solved(design, 0, 0).table();
        pooled[WATER] += 77;
        for (int k = 0; k < 2; k++) assertEquals(Arrays.stream(table.split(pooled)[k]).sum() / rate, table.perFeed(k), 1e-12);
        assertEquals(1 + 77 / rate, table.perFeed(0) + table.perFeed(1), 1e-12);
        assertTrue(table.perFeed(table.product(Port.BOTTOMS, 0)) > 1.1, "630 mol/s of 560");
    }

    /** A condenser at 30 °C is under the point of the salt, about 40 °C for its drier gas at 1.6 bar: the solve warns with both temperatures. */
    @Test
    void anOffGasThatSaltsIsAWarningOfTheSolve() {
        var cold = solved(V3SourWaterTestInputs.condensedAt(303.15), 0, 0);
        assertTrue(cold.advisories().getFirst().startsWith("Warning: the off gas leaves at 30.0 °C; under about 40 °C"), () -> cold.advisories().toString());
        assertTrue(solved(V3SourWaterTestInputs.reference(3), 0, 0).advisories().stream().noneMatch(line -> line.contains("off gas leaves")));
    }

    /** Live steam thins the chloride: 0.1 mol per kg of the feed's water stands as 0.088 in the bottoms, and holds that much ammonia and no more. */
    @Test
    void liveSteamThinsTheChloride() {
        var design = steamed(0, 77);
        double[] pooled = feed(design);
        var solved = solved(design, 1, 0);
        pooled[WATER] += 77;
        double molality = milligrams(solved, pooled, AMMONIA) / 17_030.5, chloride = 1 / (pooled[WATER] * WORLD.molecularWeight(WATER));
        System.out.printf(Locale.ROOT, "SOUR_WATER_SOLVE steam alone with chloride: ammonia %.4f mol/kg over %.4f of chloride%n", molality, chloride);
        assertTrue(molality > chloride && molality < chloride + .008, molality + " over " + chloride);
        assertEquals(.1, solved.table().solvent().strong().strongAnion(), 1e-9);
    }

    /** 5 mol/s of steam does not boil the water: it condenses in the sump whole and leaves with the water it warmed. At 77 mol/s the same table takes no more than brings the sump to its boiling point. */
    @Test
    void steamThatDoesNotBoilTheWaterWarmsIt() {
        var design = steamed(0, 5);
        double[] feed = feed(design), taken = Arrays.stream(feed).map(v -> v * SECONDS).toArray();
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed, 0, 0));
        var table = failed.unboiled();
        assertNotNull(table, failed.reason());
        var fed = new Account(taken, table.reference().feedEnthalpy() * Arrays.stream(taken).sum());
        var brought = steam(design);
        var step = ColumnCycle.step(table, table.reference().setpoints(), SECONDS, fed, brought, new double[] {Double.MAX_VALUE, Double.MAX_VALUE}, (k, v) -> 0, false);
        assertTrue(step.passing());
        assertFalse(ColumnCycle.boils(table, fed, brought, fed.total()));
        assertEquals(5 * SECONDS, step.steam().getFirst().total(), 1e-9);
        assertEquals(fed.energy() + brought.getFirst().energy(), step.products().getFirst().energy(), 1e-9 * Math.abs(fed.energy()));
        assertEquals(fed.total() + 5 * SECONDS, step.products().getFirst().total(), 1e-9 * fed.total());
        assertTrue(table.bottomsTemperature() > table.reference().feedTemperature() + 3);
        var plenty = steam(steamed(0, 77));
        var set = table.reference().setpoints();
        var more = ColumnCycle.step(table, new Setpoints(set.designFeedRate(), set.feedRate(), set.condenserTemperature(), 0, 0, new double[] {77 / set.feedRate()}, new double[0], new double[0]), SECONDS, fed, plenty, new double[] {Double.MAX_VALUE, Double.MAX_VALUE}, (k, v) -> 0, false);
        assertTrue(ColumnCycle.boils(table, fed, plenty, fed.total()));
        assertTrue(more.steam().getFirst().total() < 77 * SECONDS);
        assertEquals(table.solvent().boiling(), more.products().getFirst().energy() / more.products().getFirst().total(), 1e-9 * Math.abs(table.solvent().boiling()));
    }

    /** 0.01 mol/kg of chloride keeps as much ammonia, 170 mg/kg, whatever the duty; as much caustic sets it free. The table says which part is ions. */
    @Test
    void chlorideFixesAmmoniaAndCausticFreesIt() {
        var design = V3SourWaterTestInputs.reference(3);
        double[] feed = feed(design);
        var clean = solved(design, 0, 0);
        var fixed = solved(design, .1, 0);
        var freed = solved(design, .1, .1);
        assertTrue(milligrams(fixed, feed, AMMONIA) > 170 && milligrams(fixed, feed, AMMONIA) < milligrams(clean, feed, AMMONIA) + 170, () -> "ammonia " + milligrams(fixed, feed, AMMONIA));
        assertEquals(milligrams(clean, feed, AMMONIA), milligrams(freed, feed, AMMONIA), 10);
        var ions = fixed.table().solvent();
        int sump = fixed.table().product(Port.BOTTOMS, 0);
        double[] bottoms = fixed.table().split(feed)[fixed.table().product(Port.BOTTOMS, 0)];
        assertTrue(ions.ionised(sump, AMMONIA) * bottoms[AMMONIA] >= .099, "the chloride's ammonium, 0.1 mol/s: " + ions.ionised(sump, AMMONIA) * bottoms[AMMONIA]);
        assertEquals(.01, fixed.table().solvent().strong().strongAnion(), 1e-9);
        assertEquals(.01, freed.table().solvent().strong().strongCation(), 1e-9);
        assertNotEquals(0, ions.arriving(AMMONIA));
    }

    /** Too little duty to boil the water: the column passes it, heated, as a regenerator does. */
    @Test
    void aReboilerThatDoesNotBoilTheWaterPassesIt() {
        var design = V3SourWaterTestInputs.reference(.2);
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed(design), 0, 0));
        assertNotNull(failed.unboiled(), failed.reason());
        assertTrue(failed.unboiled().unboiled() && failed.unboiled().solvent() != null);
    }

    /** Water without a gas has nothing to strip: all of it is the bottoms', brought to its boiling point there and no further, whatever the reboiler could give. */
    @Test
    void waterWithoutAGasGoesThrough() {
        var design = V3SourWaterTestInputs.reference(3);
        double[] feed = feed(design);
        feed[AMMONIA] = 0;
        feed[SULFIDE] = 0;
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed, 0, 0));
        assertEquals(WaterTrays.NO_GAS, failed.reason());
        assertTrue(failed.gasless());
        var table = failed.unboiled();
        double kelvin = table.products().get(table.product(Port.BOTTOMS, 0)).temperature();
        System.out.printf(java.util.Locale.ROOT, "CLEAN_WATER bottoms at %.2f °C, boiling at %.1f J/mol%n", kelvin - 273.15, table.solvent().boiling());
        // The sump stands at 1.68 bar, where water boils at 115 °C.
        assertEquals(115, kelvin - 273.15, 1);
    }

    private static double dot(double[] a, double[] b) {
        double t = 0;
        for (int i = 0; i < a.length; i++) t += a[i] * b[i];
        return t;
    }

    /** Caustic alone beside a trace of amine: it stands in the water, whether the trace is on the column's list or under it, and through the least amine of a solvent the bottoms move without a jump. */
    @Test
    void causticBesideATraceOfAmineIsTheWaters() {
        var design = V3SourWaterTestInputs.reference(3);
        double[] clean = feed(design);
        double alone = milligrams(solved(design, 0, .5), clean, SULFIDE), none = milligrams(solved(design, 0, 0), clean, SULFIDE);
        assertTrue(alone > 20 * none, "caustic holds hydrogen sulfide: " + alone + " beside " + none);
        double last = alone;
        for (double share : new double[] {1e-7, 9e-7, 1.1e-6, 1e-5, 1e-4, 5e-4, 9.9e-4, 1.01e-3}) {
            double[] feed = clean.clone();
            feed[AXIS.indexOf("Methyldiethanolamine")] = share * clean[WATER];
            var outcome = assertInstanceOf(ColumnSolve.Solved.class, solve(design, feed, 0, .5));
            double held = milligrams(outcome, feed, SULFIDE);
            System.out.printf(Locale.ROOT, "SOUR_WATER_CAUSTIC %.1e of amine: hydrogen sulfide %.1f mg/kg%n", share, held);
            assertEquals(last, held, (share < 2e-5 ? .003 : .06) * last, "amine " + share);
            last = held;
        }
    }
}

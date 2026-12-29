package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A running oil column whose condenser is set above the dew point of its overhead (batch 2026-12-25-amine-absorption): it
 * runs without reflux, its overhead leaves as gas, its condenser takes no duty, and what the two property packages differ by goes to the bottoms.
 */
class ColumnWithoutRefluxTest {
    private static final String LIBRARY = "icheme:refinery", LIGHT = "Propane 5 N-butane 20 N-pentane 40 crude_pc03 35",
            CRUDE = "Methane 1 Propane 2 N-butane 4 N-pentane 5 crude_pc01 8 crude_pc02 10 crude_pc03 10 crude_pc04 10 crude_pc05 12 crude_pc06 12 crude_pc07 12 crude_pc08 14";

    @Test void itRunsWithoutRefluxAndGetsItBackWhereItsCondenserIsSetColder() {
        var hot = solve(LIGHT, 370, null);
        idles(hot);
        assertTrue(hot.advisories().stream().anyMatch(a -> a.contains("no reflux")), () -> "" + hot.advisories());
        cycle(hot, LIGHT, 370);
        var cold = solve(LIGHT, 340, hot.seed());
        assertFalse(cold.table().idle());
        assertTrue(cold.table().condenserPerFeed() < 0 && cold.table().product(Port.DISTILLATE, 0) >= 0);
        cycle(cold, LIGHT, 340);
    }

    /** Side draws over the feed stand on trays that are dry without reflux: they are set to nothing, as where a tray runs dry. */
    @Test void sideDrawsOnItsDryTraysGiveNothing() {
        var solved = solve(CRUDE, 620, null);
        idles(solved);
        assertEquals(-1, solved.table().product(Port.DRAW, 0));
        cycle(solved, CRUDE, 620);
    }

    private static void idles(ColumnSolve.Solved solved) {
        var table = solved.table();
        assertTrue(table.idle());
        assertEquals(0, table.condenserPerFeed(), 0);
        assertEquals(-1, table.product(Port.DISTILLATE, 0));
        assertTrue(table.product(Port.OFF_GAS, 0) >= 0 && table.product(Port.BOTTOMS, 0) >= 0);
    }

    /** 5 s of the feed and the steam the table was solved for: every mole and joule leaves. */
    private static void cycle(ColumnSolve.Solved solved, String feed, double condenser) {
        var table = solved.table();
        var design = in(feed, () -> design(feed, condenser));
        var model = model(feed);
        double[] rates = rates(model, design);
        var fed = new Account(Arrays.stream(rates).map(r -> 5 * r).toArray(), table.reference().feedEnthalpy() * Arrays.stream(rates).sum() * 5);
        var steam = new ArrayList<Account>();
        for (var s : design.steamFeeds()) {
            double[] n = new double[rates.length];
            n[table.axis().indexOf(SplitTable.WATER)] = s.molarFlowMolPerSecond();
            double h = model.whole().flashTP(s.temperatureKelvin(), ColumnSolve.Job.stagePressure(design, s.stageNumber()), n.clone(), () -> {}).enthalpy();
            steam.add(new Account(Arrays.stream(n).map(r -> 5 * r).toArray(), 5 * h));
        }
        double[] room = new double[table.products().size()];
        Arrays.fill(room, Double.MAX_VALUE);
        double[][] h = solved.enthalpy();
        var step = ColumnCycle.step(table, Setpoints.of(ColumnOperatingPoint.of(design)), 5, fed, steam, room, (k, n) -> {
            double e = 0;
            for (int i = 0; i < n.length; i++) e += h[k][i] * n[i];
            return e;
        }, false);
        assertFalse(step.tripped(), () -> "" + step.conditions());
        if (table.idle()) assertEquals(0, step.condenser(), 0);
        for (int i = 0; i < rates.length; i++) {
            int c = i;
            double in = fed.moles()[c] + steam.stream().mapToDouble(s -> s.moles()[c]).sum();
            assertEquals(in, step.products().stream().mapToDouble(p -> p.moles()[c]).sum(), 1e-11 * Math.max(1, in), table.axis().get(c));
        }
        double energy = fed.energy() + steam.stream().mapToDouble(Account::energy).sum() + step.reboiler() + step.condenser();
        assertEquals(energy, step.products().stream().mapToDouble(Account::energy).sum(), 1e-9 * Math.abs(fed.energy()));
    }

    private static ColumnSolve.Solved solve(String feed, double condenser, V3NeuralSeed seed) {
        return in(feed, () -> {
            var design = design(feed, condenser);
            var model = model(feed);
            var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
            var outcome = ColumnSolve.run(new ColumnSolve.Job(seed == null ? DriftBands.Trigger.START : DriftBands.Trigger.COMPOSITION, design,
                    Setpoints.of(ColumnOperatingPoint.of(design)), new ColumnSolve.Taken(rates(model, design), Double.NaN, steam), seed), model,
                    V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        });
    }

    private static double[] rates(FluidThermodynamics model, V3ColumnInput design) {
        var axis = model.whole().components();
        double[] out = new double[axis.size()];
        for (int c = 0; c < design.componentBasis().componentCount(); c++) {
            int i = axis.indexOf(design.componentBasis().componentId(c));
            if (i >= 0) out[i] += design.feedComponentMolarFlowsMolPerSecond()[c];
        }
        return out;
    }

    private static FluidThermodynamics model(String feed) {
        var catalog = MaterialCatalog.bundled();
        return FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog)).on(ids(feed), true);
    }

    private static V3ColumnInput design(String feed, double condenser) {
        var rates = new LinkedHashMap<String, Double>();
        String[] words = feed.split(" ");
        for (int i = 0; i < words.length; i += 2) rates.put(words[i], Double.parseDouble(words[i + 1]));
        var basis = V3PengRobinsonThermo.fromRegisteredPackage(LIBRARY).componentBasis();
        double[] flows = basis.componentIds().stream().mapToDouble(rates::get).toArray();
        boolean light = feed.equals(LIGHT);
        List<V3ColumnSpecification> specifications = List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenser), new V3ColumnSpecification.OrganicRefluxRatio(2),
                new V3ColumnSpecification.ReboilerDuty(light ? 2.5e6 : 0));
        return light ? new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, LIBRARY, LIBRARY, basis, flows, 350, 12, 6, 4e5, 700, specifications, List.of(), List.of(), List.of(), 2)
                : new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, LIBRARY, LIBRARY, basis, flows, 620, 24, 20, 1.6e5, 700, specifications,
                List.of(new V3SideDrawSpec(8, 8), new V3SideDrawSpec(14, 8)), List.of(new V3SteamFeedSpec(25, 20, 600)), List.of(), 2.5);
    }

    private static List<String> ids(String feed) {
        var ids = new ArrayList<String>();
        String[] words = feed.split(" ");
        for (int i = 0; i < words.length; i += 2) ids.add(words[i]);
        return ids;
    }

    private static <T> T in(String feed, java.util.function.Supplier<T> body) {
        return MaterialRuntime.with(MaterialCatalog.bundled().restrict(LIBRARY, ids(feed)), LIBRARY, body);
    }
}

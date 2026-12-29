package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnPresets;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A running column's solve on V3 (batch 2026-10-28-column-operation, C5, plan sections 5, 6 and 11): the network's default
 * column design solves at its start, the table it gives closes a cycle at its reference exactly on the network's basis,
 * and a feed 2 K warmer re-solves: cold where tray 1 carries its free water over, warm from a dry seed (E33 of batch
 * 2026-11-04-open-thermo-data).
 */
class ColumnSolveTest {
    private static final double SECONDS = 5;

    @Test void aStartSolvesTheDesignAndItsTableClosesACycleOnTheNetworksBasis() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        var axis = model.whole().components();
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model,screen, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        var table = solved.table();
        assertEquals(axis, table.axis());
        assertTrue(table.product(Port.BOTTOMS, 0) >= 0 && table.product(Port.DISTILLATE, 0) >= 0, "products " + table.products());
        assertNotNull(solved.seed(), "a seed for the warm route");

        // A cycle at the reference: 5 s of the feed and steam taken, no outlet full.
        int water = axis.indexOf(SplitTable.WATER);
        double rate = Arrays.stream(feed).sum();
        var feedAccount = new Account(scale(feed, SECONDS), table.reference().feedEnthalpy() * rate * SECONDS);
        var steamAccounts = new ArrayList<Account>();
        for (int j = 0; j < steam.size(); j++) {
            double[] n = new double[axis.size()];
            n[water] = steam.get(j).rate();
            double p = ColumnSolve.Job.stagePressure(design, design.steamFeeds().get(j).stageNumber());
            steamAccounts.add(new Account(scale(n, SECONDS), model.whole().flashTP(steam.get(j).temperature(), p, n.clone(), () -> {}).enthalpy() * SECONDS));
        }
        double[] room = new double[table.products().size()];
        Arrays.fill(room, Double.MAX_VALUE);
        double[][] h = solved.enthalpy();
        var step = ColumnCycle.step(table, setpoints, SECONDS, feedAccount, steamAccounts, room, (k, n) -> dot(h[k], n), false);
        assertFalse(step.tripped());
        assertEquals(1, step.alpha(), 1e-12);
        assertEquals(0, step.departure(), 1e-9, "the table's condenser duty is the network's closure at its reference");
        double v3 = solved.solvedCondenser(), network = table.condenserPerFeed() * rate;
        assertTrue(network < 0 && Math.abs(network - v3) < .1 * Math.abs(v3), "the network's closure " + network + " W beside V3's " + v3 + " W");
        assertEquals(table.condenserPerFeed(), table.condenserWaterPerFeed(), "a water-cooled condenser's water takes the whole duty");
        assertEquals(SplitTable.WATER_ALWAYS, table.waterBelow(), "and every booking difference");
        assertTrue(DriftBands.check(table, step, setpoints.designFeedRate() * SECONDS).isEmpty(), "the reference is inside its own bands");

        // C2 of the 2026-11-13 simplifications: one flash per product; each compound is priced at the product's enthalpy
        // per mass times its molar mass. Beside the solved composition the price is out by the compounds' differences in
        // enthalpy per mass: at the composition band's edge (an L1 move of DriftBands.COMPOSITION, taken from the product's
        // largest compound to its lightest and to its heaviest) the departure is printed and bounded. Pricing per mole
        // instead (one value per product) is out by 966 J/mol here: a heavy cut carries many times a gas's heat per mole.
        double[] pooled = feed.clone();
        for (var st : steam) pooled[water] += st.rate();
        double[][] split = table.split(pooled);
        double worst = 0;
        for (int k = 0; k < h.length; k++) {
            double n = Arrays.stream(split[k]).sum();
            if (!(n > 0)) continue;
            var product = table.products().get(k);
            double whole = model.whole().flashTP(product.temperature(), product.pressure(), split[k].clone(), () -> {}).enthalpy();
            assertEquals(whole, dot(h[k], split[k]), 1e-9 * Math.abs(whole), product.port() + " holds its solved enthalpy at its prices");
            int most = 0, light = -1, heavy = -1;
            for (int c = 0; c < split[k].length; c++) {
                if (split[k][c] > split[k][most]) most = c;
                if (split[k][c] > 0 && light < 0) light = c;
                if (split[k][c] > 0) heavy = c;
            }
            for (int to : new int[]{light, heavy}) {
                if (to == most) continue;
                double[] moved = split[k].clone();
                double shift = .5 * DriftBands.COMPOSITION * n;
                moved[most] -= shift;
                moved[to] += shift;
                double actual = model.whole().flashTP(product.temperature(), product.pressure(), moved, () -> {}).enthalpy();
                worst = Math.max(worst, Math.abs(actual - dot(h[k], moved)) / n);
            }
        }
        System.out.println("C2_PRICE_DEPARTURE worstJoulePerMole=" + worst);
        assertTrue(worst < 250, "a product priced by mass is out by " + worst + " J/mol at the composition band's edge");

        // The feed 2 K warmer: a band crossed. Tray 1 carries its free water over to the drum (E31 of batch
        // 2026-11-04-open-thermo-data), so the seed is wet and the column re-solves cold (E33). A warm restart from the 8 m
        // tray-hydraulics state does not close tray 1's water balance on the nominal profile, and in a flowsheet it chose
        // between two steady states (WARM_CARRYOVER_REVIEW.md). A dry seed's warm route is the next test's.
        assertTrue(solved.seed().wetTrays()[1] && solved.seed().freeWater()[1] > 0, "tray 1 carries its water over");
        double warmer = table.reference().feedEnthalpy() + 2 * table.reference().enthalpySlope();
        var again = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.ENTHALPY, design, setpoints, new ColumnSolve.Taken(feed, warmer, steam), solved.seed()),
                model,screen, () -> {});
        var resolved = assertInstanceOf(ColumnSolve.Solved.class, again, again::toString);
        assertFalse(resolved.route().contains("warm"), "a carry-over seed re-solves cold: " + resolved.route());
        assertEquals(warmer, resolved.table().reference().feedEnthalpy(), 0);
    }

    /**
     * The same column with its top pumparound's cooler halved (12.84 to 6.42 MW): tray 1 then sits above the water dew point
     * of its steam-laden overhead, as in {@code V3LiteraturePresetTest}'s halved case, so its seed is dry and a feed 2 K
     * warmer solves warm from it (C5; E33 of batch 2026-11-04-open-thermo-data keeps the warm route to dry seeds).
     */
    /**
     * WP7d: the solve gives its table a sump, the normal level over the design's cross-section and the bottoms' molar volume
     * from its own flash of that product: the medium crude preset's residence time at its design rate.
     */
    @Test void theSolvesTableHoldsItsSumpAndThePresetsBottomsStandInItForMinutes() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("medium_crude"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        var table = solved.table();
        int b = table.product(Port.BOTTOMS, 0);
        double[] pooled = feed.clone();
        int water = table.axis().indexOf(SplitTable.WATER);
        for (var st : steam) pooled[water] += st.rate();
        double bottoms = Arrays.stream(table.split(pooled)[b]).sum();
        var sump = table.sump();
        double tau = sump.residence(bottoms, 1);
        System.out.printf(java.util.Locale.ROOT, "WP7D_PRESET diameter %.2f m, sump %.3f m3, bottoms %.4f mol/s at %.2f K, %.4e m3/mol (%.5f m3/s): residence %.1f s%n",
                design.columnDiameterMetres(), sump.volume(), bottoms, table.products().get(b).temperature(), sump.molarVolume(), bottoms * sump.molarVolume(), tau);
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnTrays.sumpVolume(design.columnDiameterMetres()), sump.volume(), 0, "the normal level over the cross-section");
        assertTrue(tau > 60 && tau < 3600, "minutes of bottoms: " + tau + " s");
        // WP7e: the preset's top and condenser as the parts read them, its 15.17 mg of hydrolysable Cl per kg of crude all
        // reaching the sour water as acid (the sump hydrolyses it whole), the reflux the solve's top liquid.
        // The table's axis is the network's list (the column model's with water last): its molar masses by id.
        var axis = table.axis();
        var mw = new double[axis.size()];
        for (int c = 0; c < mw.length; c++) { int i = model.components().indexOf(axis.get(c)); mw[c] = i >= 0 ? model.molecularWeight(i) : .018015268; }
        var standard = com.wormzjl.icheme.science.integrity.CorrosionStandards.of(catalog, com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog),
                axis, mw).apply(axis);
        double crude = 0;
        for (int c = 0; c < feed.length; c++) if (c != water) crude += feed[c] * mw[c];
        double acid = 15.17e-6 * crude / .035453;
        int sour = table.product(Port.SOUR_WATER, 0);
        var split = table.split(pooled);
        var products = new ArrayList<com.wormzjl.icheme.science.integrity.ColumnParts.Product>();
        for (int k = 0; k < table.products().size(); k++) {
            var p = table.products().get(k);
            products.add(new com.wormzjl.icheme.science.integrity.ColumnParts.Product(com.wormzjl.icheme.science.integrity.ColumnParts.Stream.valueOf(p.port().name()), p.index(), split[k], p.temperature(), p.pressure(), null, null, com.wormzjl.icheme.science.aqueous.Waters.ions(k == sour ? acid : 0, 0, 0, 0)));
        }
        var inspection = solved.inspection();
        var topNode = inspection.nodes().get(1);
        double reflux = inspection.nodes().getFirst().liquidMolPerSecond();
        var parts = com.wormzjl.icheme.science.integrity.ColumnParts.read(standard, products, mw, new com.wormzjl.icheme.science.integrity.ColumnParts.Top(topNode.temperatureKelvin(), topNode.pressurePascal(), reflux),
                Double.NaN, com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties::saturationTemperatureKelvin);
        double overhead = 0, overheadWater = 0, distillateOil = 0;
        for (var p : products) if (p.port() == com.wormzjl.icheme.science.integrity.ColumnParts.Stream.OFF_GAS || p.port() == com.wormzjl.icheme.science.integrity.ColumnParts.Stream.DISTILLATE || p.port() == com.wormzjl.icheme.science.integrity.ColumnParts.Stream.SOUR_WATER) for (int c = 0; c < p.moles().length; c++) { overhead += p.moles()[c]; if (c == water) overheadWater += p.moles()[c]; }
        double yw = overheadWater / (overhead + reflux), dew = com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties.saturationTemperatureKelvin(yw * topNode.pressurePascal());
        for (var read : parts) {
            var in = com.wormzjl.icheme.science.integrity.CorrosionLaw.inside(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, read.digest());
            System.out.printf(java.util.Locale.ROOT, "WP7E_PRESET %s at %.2f K: wet %s, pH %.4f, carbon steel %.4f mm/y (%s)%n", read.part().label(), read.digest().temperature(), read.digest().wet(), read.digest().ph(), in.rate(), in.mechanism());
        }
        System.out.printf(java.util.Locale.ROOT, "WP7E_PRESET top %.2f K at %.0f Pa; y_w %.4f (water %.3f of %.3f mol/s with %.3f of reflux); dew %.2f K, dew + 15 %.2f K; acid %.5f mol/s on %.4f kg/s of sour water%n",
                topNode.temperatureKelvin(), topNode.pressurePascal(), yw, overheadWater, overhead, reflux, dew, dew + 15, acid, sour < 0 ? 0 : split[sour][water] * mw[water]);
        assertTrue(parts.stream().anyMatch(p -> p.part().kind() == com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP), "the preset's top");
    }

    @Test void aDryColumnsFeedTwoKelvinWarmerSolvesWarmFromItsSeed() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput preset = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var pumparounds = new ArrayList<>(preset.pumparounds());
        var top = pumparounds.getFirst();
        pumparounds.set(0, new V3PumparoundSpec(top.returnTray(), top.drawTray(), top.dutyWatts() / 2, top.split()));
        V3ColumnInput design = new V3ColumnInput(preset.schemaVersion(), preset.packageId(), preset.assayId(), preset.componentBasis(),
                preset.feedComponentMolarFlowsMolPerSecond(), preset.feedTemperatureKelvin(), preset.stageCount(), preset.feedStageNumber(),
                preset.topPressurePascal(), preset.stagePressureDropPascal(), preset.specifications(), preset.sideDraws(), preset.steamFeeds(),
                pumparounds, preset.columnDiameterMetres());
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        var start = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model, screen, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, start, start::toString);
        for (boolean wet : solved.seed().wetTrays()) assertFalse(wet, "a dry seed");
        double warmer = solved.table().reference().feedEnthalpy() + 2 * solved.table().reference().enthalpySlope();
        var again = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.ENTHALPY, design, setpoints, new ColumnSolve.Taken(feed, warmer, steam), solved.seed()),
                model, screen, () -> {});
        var resolved = assertInstanceOf(ColumnSolve.Solved.class, again, again::toString);
        assertTrue(resolved.route().contains("warm"), "the warm route: " + resolved.route());
        assertEquals(warmer, resolved.table().reference().feedEnthalpy(), 0);
    }

    /**
     * L4 of batch 2026-11-17-column-cold-feed: a solve at half the pumparound duties (a relaxed solve, the coolers short):
     * the draw trays stand hotter, the condenser takes more per mole of feed, the table's reference carries the duties it
     * was solved at beside the set points it ran on (so no setpoint solve follows), and a cycle booking those duties closes
     * on the table's condenser exactly.
     */
    @Test void aTableSolvedAtHalfThePumparoundDutiesHasHotterDrawsAndALargerCondenser() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        var start = assertInstanceOf(ColumnSolve.Solved.class, ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints,
                new ColumnSolve.Taken(feed, Double.NaN, steam), null), model, screen, () -> {}));
        assertArrayEquals(setpoints.pumparoundsPerFeed(), start.table().reference().pumparounds(), 0, "a start solves at the set points");
        double[] half = setpoints.pumparoundsPerFeed();
        assertTrue(half.length > 0, "the design has pumparounds");
        for (int j = 0; j < half.length; j++) half[j] *= .5;
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.PUMPAROUND, design, setpoints, new ColumnSolve.Taken(feed, start.table().reference().feedEnthalpy(), steam),
                start.seed(), ColumnComponents.Condenser.EXCHANGER, half), model, screen, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        var a = start.table();var b = solved.table();
        System.out.println("L4_HALF draws=" + Arrays.toString(a.pumparoundDraw()) + " -> " + Arrays.toString(b.pumparoundDraw()) + " condenserPerFeed=" + a.condenserPerFeed() + " -> " + b.condenserPerFeed());
        for (int j = 0; j < half.length; j++) {
            assertEquals(half[j], b.pumparoundPerFeed()[j], 1e-9 * Math.abs(half[j]), "pumparound " + j + " at half its duty");
            assertTrue(b.pumparoundDraw()[j] > a.pumparoundDraw()[j], "draw tray " + j + " hotter: " + a.pumparoundDraw()[j] + " -> " + b.pumparoundDraw()[j] + " K");
        }
        assertTrue(b.condenserPerFeed() < a.condenserPerFeed(), "the condenser takes what the pumparounds leave: " + a.condenserPerFeed() + " -> " + b.condenserPerFeed());
        assertArrayEquals(half, b.reference().pumparounds(), 0, "the reference carries the duties it was solved at");
        assertFalse(b.reference().setpoints().intensivelyDiffers(setpoints), "and the set points it ran on: no setpoint solve");
        // L5: each pumparound's draw liquid, sampled with the solve, is an oil liquid's (about 2 to 3 kJ/kgK) up to its tray.
        assertEquals(half.length, solved.drawCurves().size(), "a draw curve per pumparound");
        for (int j = 0; j < half.length; j++) {
            var curve = solved.drawCurves().get(j);double td = b.pumparoundDraw()[j];
            assertNotNull(curve, "pumparound " + j + "'s draw curve");
            assertEquals(Math.min(ColumnSolve.DRAW_CURVE_LOW, td - 10), curve.temperature(0), 1e-9, "from the curve's low end");
            double cp = (curve.enthalpyAt(td) - curve.enthalpyAt(td - 60)) / 60;
            System.out.printf(java.util.Locale.ROOT, "L5_CURVE %d draw=%.1f K cp=%.0f J/kgK%n", j, td, cp);
            assertTrue(cp > 1500 && cp < 3500, "an oil liquid's heat capacity: " + cp + " J/kgK");
        }
        // A cycle at the reference whose pumparounds book the table's duties (their coolers take half): the closure is the table's.
        var axis = model.whole().components();
        int water = axis.indexOf(SplitTable.WATER);
        double rate = Arrays.stream(feed).sum();
        var feedAccount = new Account(scale(feed, SECONDS), b.reference().feedEnthalpy() * rate * SECONDS);
        var steamAccounts = new ArrayList<Account>();
        for (int j = 0; j < steam.size(); j++) {
            double[] n = new double[axis.size()];
            n[water] = steam.get(j).rate();
            double p = ColumnSolve.Job.stagePressure(design, design.steamFeeds().get(j).stageNumber());
            steamAccounts.add(new Account(scale(n, SECONDS), model.whole().flashTP(steam.get(j).temperature(), p, n.clone(), () -> {}).enthalpy() * SECONDS));
        }
        double[] room = new double[b.products().size()];
        Arrays.fill(room, Double.MAX_VALUE);
        double[] cooler = new double[half.length];
        for (int j = 0; j < half.length; j++) cooler[j] = -b.pumparoundPerFeed()[j] * rate * SECONDS;
        double[][] h = solved.enthalpy();
        var step = ColumnCycle.step(b, setpoints, SECONDS, feedAccount, steamAccounts, room, ColumnCycle.Rooms.NONE.withPumparounds(cooler), (k, n) -> dot(h[k], n), false);
        assertFalse(step.tripped(), step.conditions().toString());
        assertEquals(0, step.departure(), 1e-9, "the closure is the table's");
        assertTrue(DriftBands.check(b, step, setpoints.designFeedRate() * SECONDS).isEmpty(), "inside its own bands");
    }

    /**
     * Package 6 of batch 2026-11-17-column-cold-feed: a 510 K feed on the design does not converge at the set-point
     * pumparounds (a draw tray's liquid; the probe of 2026-11-18: 470 to 530 K the same, each solved at half) and solves at
     * the first share of {@link ColumnSolve#PUMPAROUND_SHARES}, half; the table carries the duties it was solved at and the
     * note says so.
     */
    @Test void aColdFeedSolvesAtAShareOfThePumparounds() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double rate = Arrays.stream(feed).sum(), p = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
        double cold = model.whole().flashTP(510, p, feed.clone(), () -> {}).enthalpy() / rate;
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, cold, steam), null),
                model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        double[] set = setpoints.pumparoundsPerFeed(), at = solved.table().reference().pumparounds();
        double share = at[0] / set[0];
        assertEquals(ColumnSolve.PUMPAROUND_SHARES[0], share, 1e-12, "half, the first share");
        for (int j = 0; j < set.length; j++) assertEquals(set[j] * share, at[j], 1e-9 * Math.abs(set[j]), "pumparound " + j + " at the share");
        assertTrue(solved.note().contains("pumparounds at"), solved.note());
        assertEquals(510, solved.table().reference().feedTemperature(), .5, "the cold feed's own table");
    }

    /**
     * WP8 of batch 2026-11-27-port-lines-and-desalter-unit: the solve turns the feed's taken enthalpy into a temperature at
     * the pressure the job names. By default that is the design's stage pressure on V3's rule, {@code top + (j - 1) * drop}
     * (tray 37 of 40 at an authored drop of 547.4 Pa, the default column's start interval of step A: 269.71 kPa; the rule
     * before, {@code top + j * drop}, gave 270.25 kPa, about 0.02 K off on this feed); a job that names its feed pressure (a
     * taken state's, at its port's registration) at that pressure, 300 kPa here (about 1.1 K from the default). Each
     * feed is taken at the design's temperature at the pressure it should be solved at, so the table's reference stands at
     * that temperature, and its enthalpy is the one taken.
     */
    @Test void theFeedsTakenEnthalpyIsATemperatureAtTheJobsFeedPressure() {
        final double DROP = 21_349.3 / 39;
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput preset = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        V3ColumnInput design = new V3ColumnInput(preset.schemaVersion(), preset.packageId(), preset.assayId(), preset.componentBasis(), preset.feedComponentMolarFlowsMolPerSecond(),
                preset.feedTemperatureKelvin(), preset.stageCount(), preset.feedStageNumber(), preset.topPressurePascal(), DROP, preset.specifications(), preset.sideDraws(),
                preset.steamFeeds(), preset.pumparounds(), preset.columnDiameterMetres());
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double rate = Arrays.stream(feed).sum(), t0 = design.feedTemperatureKelvin();
        double stage = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
        assertEquals(250_000 + 36 * DROP, stage, 0, "tray 37 on V3's rule");
        double[] steamPressures = ColumnSolve.Job.steamPressures(design);
        assertEquals(250_000 + 39 * DROP, steamPressures[0], 0, "steam into the sump at the bottom tray's pressure");

        double h = model.whole().flashTP(t0, stage, feed.clone(), () -> {}).enthalpy() / rate;
        var byDefault = new ColumnSolve.Job(DriftBands.Trigger.THROUGHPUT, design, setpoints, new ColumnSolve.Taken(feed, h, steam), null);
        assertEquals(stage, byDefault.feedPressure(), 0);
        var first = ColumnSolve.run(byDefault, model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, first, first::toString);
        System.out.printf(java.util.Locale.ROOT, "FEED_PRESSURE default %.1f Pa: %.6f K (taken at %.2f K)%n", stage, solved.table().reference().feedTemperature(), t0);
        assertEquals(t0, solved.table().reference().feedTemperature(), .005, "at the stage pressure, the temperature it was taken at");
        assertEquals(h, solved.table().reference().feedEnthalpy(), 0, "the enthalpy taken");

        double named = 300_000, hn = model.whole().flashTP(t0, named, feed.clone(), () -> {}).enthalpy() / rate;
        var job = new ColumnSolve.Job(DriftBands.Trigger.THROUGHPUT, design, setpoints, new ColumnSolve.Taken(feed, hn, steam), null, ColumnComponents.Condenser.EXCHANGER,
                setpoints.pumparoundsPerFeed(), named, steamPressures);
        var second = ColumnSolve.run(job, model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var atNamed = assertInstanceOf(ColumnSolve.Solved.class, second, second::toString);
        System.out.printf(java.util.Locale.ROOT, "FEED_PRESSURE named %.1f Pa: %.6f K%n", named, atNamed.table().reference().feedTemperature());
        assertEquals(t0, atNamed.table().reference().feedTemperature(), .005, "at the named pressure, the temperature it was taken at");
        assertThrows(IllegalArgumentException.class, () -> new ColumnSolve.Job(DriftBands.Trigger.THROUGHPUT, design, setpoints, new ColumnSolve.Taken(feed, hn, steam), null,
                ColumnComponents.Condenser.EXCHANGER, setpoints.pumparoundsPerFeed(), named, new double[0]), "one pressure per design steam");
        assertThrows(IllegalArgumentException.class, () -> new ColumnSolve.Job(DriftBands.Trigger.THROUGHPUT, design, setpoints, new ColumnSolve.Taken(feed, hn, steam), null,
                ColumnComponents.Condenser.EXCHANGER, setpoints.pumparoundsPerFeed(), Double.NaN, steamPressures), "a feed pressure");
    }

    /** The design's feed on the network's compound list. */
    /**
     * W3b: the model a column of {@code design} solves on in a world: the network package's view of the design's compounds with
     * water (its feed island's list; the steam is water in the cubic, which the design's own package, a tjl20 one, holds none of).
     */
    /**
     * Feed water enters as a steam feed at the feed tray where V3 would admit it as steam there (C4 of batch
     * 2026-11-13-codebase-review): at least 5 K above saturation at the injection pressure, on V3's curve, and above the
     * critical temperature always. Before C4 the comparison stood reversed: a hot wet feed's water followed the distillate
     * and a cold one's was handed to V3 as steam, which V3 refused.
     */
    @Test void feedWaterIsASteamFeedExactlyWhereV3AdmitsItAsSteam() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput preset = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var water = catalog.requirePackage(preset.packageId()).water();
        V3ColumnInput vacuum = at(preset, 20_000.0), pressured = at(preset, 200_000.0);
        assertTrue(ColumnSolve.steamAtFeedTray(water, vacuum, 680), "above the critical temperature: steam");
        assertTrue(ColumnSolve.steamAtFeedTray(water, vacuum, 600), "530 K above saturation at 20 kPa: steam");
        assertFalse(ColumnSolve.steamAtFeedTray(water, pressured, 300), "liquid at 300 K and 200 kPa");
        assertFalse(ColumnSolve.steamAtFeedTray(water, vacuum, 950), "past the water data V3 admits no steam");
        // The border, against V3's own admission of the same steam feed.
        com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, preset.packageId(), () -> {
            double saturation = com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties.saturationTemperatureKelvin(preset.topPressurePascal());
            assertFalse(ColumnSolve.steamAtFeedTray(water, preset, saturation + 4), "4 K above saturation is below steam");
            assertTrue(ColumnSolve.steamAtFeedTray(water, preset, saturation + 6), "6 K above saturation is a steam feed");
            com.wormzjl.icheme.science.column.v3.V3ColumnProblemResolver.validateInput(preset);
            com.wormzjl.icheme.science.column.v3.V3ColumnProblemResolver.validateInput(withFeedSteam(preset, saturation + 6));
            assertThrows(IllegalArgumentException.class,
                    () -> com.wormzjl.icheme.science.column.v3.V3ColumnProblemResolver.validateInput(withFeedSteam(preset, saturation + 4)),
                    "V3 refuses as steam what the column routes to the distillate");
            return null;
        });
    }

    /** A wet feed of the default column at its own 638 K: its water enters as a steam feed at the feed tray, no note (C4). */
    @Test void aHotWetFeedsWaterEntersAsASteamFeedAtTheFeedTray() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        int water = model.whole().components().indexOf(SplitTable.WATER);
        feed[water] = 20;
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        assertEquals("", solved.note());
        var feeds = solved.seed().input().steamFeeds();
        assertEquals(design.steamFeeds().size() + 1, feeds.size(), feeds::toString);
        // The input holds its steam rows by stage: the feed tray's is found by its stage.
        var entered = feeds.stream().filter(f -> f.stageNumber() == design.feedStageNumber()).findFirst().orElseThrow(() -> new AssertionError(feeds.toString()));
        assertEquals(20, entered.molarFlowMolPerSecond(), 0);
    }

    /** A feed so wet that its water, a steam feed at the feed tray, and the sump's steam are together more than its oil solves as any other (T-501, batch 2026-12-25-amine-absorption). */
    @Test void aFeedWithMoreWaterThanOilSolves() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        double oil = java.util.Arrays.stream(feed).sum(), sump = design.steamFeeds().stream().mapToDouble(s -> s.molarFlowMolPerSecond()).sum();
        int water = model.whole().components().indexOf(SplitTable.WATER);
        feed[water] = 1.05 * oil - sump;
        // The set points are per mole of feed, its water counted: the same draws, heat and steam as the design's.
        double dry = oil / (oil + feed[water]);
        var s0 = Setpoints.of(ColumnOperatingPoint.of(design));
        java.util.function.UnaryOperator<double[]> perWetFeed = a -> java.util.Arrays.stream(a).map(x -> x * dry).toArray();
        var set = new Setpoints(s0.designFeedRate(), s0.feedRate(), s0.condenserTemperature(), s0.refluxRatio(), s0.reboilerPerFeed() * dry,
                perWetFeed.apply(s0.steamPerFeed()), perWetFeed.apply(s0.drawsPerFeed()), perWetFeed.apply(s0.pumparoundsPerFeed()), s0.solventFlow());
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, set, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        var input = solved.seed().input();
        assertTrue(input.steamFeeds().stream().mapToDouble(s -> s.molarFlowMolPerSecond()).sum() > java.util.Arrays.stream(input.feedComponentMolarFlowsMolPerSecond()).sum(), "more steam than feed");
    }

    private static V3ColumnInput at(V3ColumnInput d, double topPressure) {
        return new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(),
                d.stageCount(), d.feedStageNumber(), topPressure, d.stagePressureDropPascal(), d.specifications(), d.sideDraws(), d.steamFeeds(), d.pumparounds(),
                d.columnDiameterMetres());
    }

    private static V3ColumnInput withFeedSteam(V3ColumnInput d, double temperature) {
        var steam = new ArrayList<>(d.steamFeeds());
        steam.add(new com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec(d.feedStageNumber(), 20, temperature));
        return new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(),
                d.stageCount(), d.feedStageNumber(), d.topPressurePascal(), d.stagePressureDropPascal(), d.specifications(), d.sideDraws(), steam, d.pumparounds(),
                d.columnDiameterMetres());
    }

    /**
     * F of batch 2026-11-27-port-lines-and-desalter-unit: a START solves the design's feed on its feed island's list, so a
     * START whose island lacks compounds of the design's feed that have a rate is refused, naming them (their count, the
     * first three in world-list order, ", ..." past three), not solved on the cut feed. Two islands: one without four of
     * the feed's compounds, so its rate stays above 0, and a nitrogen line that carries none of them (before F, an empty
     * feed). The refusal is of a START only (a later solve takes the island's own feed). The same job on the full list
     * solves: {@link #aStartSolvesTheDesignAndItsTableClosesACycleOnTheNetworksBasis}.
     */
    @Test void aStartWhoseFeedIslandLacksADesignCompoundIsRefusedNamingIt() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var full = column(catalog, design);
        var world = full.whole().components();
        double[] feed = feedOnTheNetwork(full, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        var fed = new ArrayList<String>();
        for (int i = 0; i < world.size(); i++) if (feed[i] > 0 && !world.get(i).equals(SplitTable.WATER)) fed.add(world.get(i));
        assertTrue(fed.size() > 5, "the design feeds more than five compounds: " + fed);
        var removed = List.copyOf(fed.subList(1, 5));
        var kept = new ArrayList<>(full.compounds());
        kept.removeAll(removed);
        var nitrogen = com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NITROGEN;
        var partial = full.whole().on(kept, true);
        for (var island : List.of(partial, full.whole().on(List.of(nitrogen), true))) {
            var axis = island.components();
            var lacking = new ArrayList<String>();
            for (int i = 0; i < world.size(); i++) if (feed[i] > 0 && !axis.contains(world.get(i))) lacking.add(world.get(i));
            if (island == partial) assertEquals(removed, lacking, "the island without four lacks exactly those four");
            else assertTrue(lacking.containsAll(fed.stream().filter(id -> !id.equals(nitrogen)).toList()), "the nitrogen line lacks the whole feed: " + lacking);
            var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                    island, screen, () -> {});
            var failed = assertInstanceOf(ColumnSolve.Failed.class, outcome, outcome::toString);
            assertEquals(ColumnSolve.lacking(lacking), failed.reason());
            assertFalse(failed.transientFailure(), "a refusal, not a deadline");
            assertTrue(failed.reason().contains(lacking.size() + " of the design's compounds"), failed.reason());
            assertTrue(failed.reason().contains(String.join(", ", lacking.subList(0, 3)) + ", ..."), "the first three, then more: " + failed.reason());
            if (island == partial) assertTrue(failed.reason().startsWith("the feed line does not carry 4 of the design's compounds yet ("), failed.reason());
            System.out.printf(java.util.Locale.ROOT, "lacking start gate: island %d compounds, %s%n", axis.size(), failed.reason());
        }
    }

    private static FluidThermodynamics column(MaterialCatalog catalog, V3ColumnInput design) {
        var network = FluidThermodynamics.forNetwork(catalog, com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog));
        var ids = new ArrayList<String>();
        for (int c = 0; c < design.componentBasis().componentCount(); c++) {
            String id = design.componentBasis().componentId(c);
            if (!id.equals("Water")) ids.add(id);
        }
        return network.on(ids, true);
    }

    private static double[] feedOnTheNetwork(FluidThermodynamics model, V3ColumnInput design) {
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        for (int c = 0; c < design.componentBasis().componentCount(); c++) {
            int i = axis.indexOf(design.componentBasis().componentId(c));
            if (i >= 0) feed[i] += design.feedComponentMolarFlowsMolPerSecond()[c];
        }
        return feed;
    }

    /**
     * The column's public basis is its feed island's list (batch 2026-11-04-refinery-compounds, V4): a network package of more
     * than 64 compounds (the bundled one extended by clones of the crude fractions' records under new ids) runs the default column
     * on an island that carries the feed's 20, and the table, on the wide world list, equals the bundled package's on each of its
     * compounds bit for bit; each clone, which the feed does not hold, takes a solved compound's row.
     */
    @Test void aNetworkPackageAbove64CompoundsSolvesOnItsFeedIslandsList() {
        var bundled = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(bundled.presets().column("tia_juana_nitrogen"), bundled);
        // Three clone sets since the rare gases (batch 2026-11-15-fluid-interfaces, W1): four would pass the 100-entry axis.
        var wide = MaterialCatalog.parse(widened(3));
        var narrow = column(bundled, design);
        var whole = FluidThermodynamics.forNetwork(wide, com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(wide));
        assertTrue(whole.compounds().size() > com.wormzjl.icheme.science.column.v3.V3ComponentBasis.MAX_COMPONENTS, "a wide network package: " + whole.compounds().size());
        // Its thermodynamic revision fits the fluid checkpoint's NBT string (batch 2026-11-15-supercritical-fluids, S3 fix).
        int revisionBytes = whole.thermodynamicRevision().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        assertTrue(revisionBytes <= FluidThermodynamics.MAX_THERMODYNAMIC_REVISION_BYTES, "the wide model's thermodynamic revision: " + revisionBytes + " bytes");
        var island = whole.on(narrow.compounds());
        assertEquals(narrow.components(), island.components(), "the island carries the feed's compounds and water");
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        java.util.function.BiFunction<FluidThermodynamics, List<String>, ColumnSolve.Solved> solve = (model, world) -> {
            double[] feed = new double[world.size()];
            for (int c = 0; c < design.componentBasis().componentCount(); c++) feed[world.indexOf(design.componentBasis().componentId(c))] += design.feedComponentMolarFlowsMolPerSecond()[c];
            var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null), model, screen, () -> {});
            return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        };
        var reference = solve.apply(narrow, narrow.whole().components());
        var solved = solve.apply(island, whole.components());
        var a = reference.table();
        var b = solved.table();
        assertEquals(whole.components(), b.axis(), "the table is on the world list");
        // W5 D3 (batch 2026-11-11-aqueous-solvents): a crude names no homomorph, so its water is off the axis and V3's basis is
        // the list without water (W3b ended it in Water at zero flow); the column's water stays its own code's.
        var basis = new ArrayList<>(narrow.compounds());
        assertEquals(basis, solved.seed().input().componentBasis().componentIds(), "V3's public basis is the island's list");
        assertEquals(a.condenserPerFeed(), b.condenserPerFeed(), 0);
        assertEquals(a.reboilerPerFeed(), b.reboilerPerFeed(), 0);
        assertEquals(a.products().size(), b.products().size());
        double[][] ha = reference.enthalpy(), hb = solved.enthalpy();
        for (int k = 0; k < a.products().size(); k++) {
            var p = a.products().get(k);
            var q = b.products().get(k);
            assertEquals(p.port(), q.port());
            assertEquals(p.temperature(), q.temperature(), 0, p.port() + " temperature");
            for (int i = 0; i < a.axis().size(); i++) {
                int j = b.axis().indexOf(a.axis().get(i));
                assertEquals(p.recovery()[i], q.recovery()[j], 0, p.port() + " " + a.axis().get(i));
                assertEquals(ha[k][i], hb[k][j], 0, p.port() + " enthalpy of " + a.axis().get(i));
            }
        }
        // A clone takes the row of its own fraction, the solved compound nearest in boiling point.
        int clone = b.axis().indexOf("crude_pc05_x1"), original = b.axis().indexOf("crude_pc05");
        assertFalse(b.held()[clone]);
        for (var q : b.products()) assertEquals(q.recovery()[original], q.recovery()[clone], 0);
    }

    /**
     * The bundled resources with {@code copies} clones of each crude fraction's component and property records under new ids
     * ({@code crude_pc05_x1}, ...) and the network on {@code test:wide}, the bundled network package extended by the clones
     * (the column presets stay on their own packages, which the calculator keeps at 64).
     */
    private static java.util.Map<String, String> widened(int copies) {
        String root = "data/icheme/materials/";
        var resources = new java.util.HashMap<>(MaterialCatalog.bundled().resources());
        var network = com.google.gson.JsonParser.parseString(resources.get(root + "networks/default.json")).getAsJsonObject();
        var pack = new com.google.gson.JsonObject();
        pack.addProperty("schema_version", 1);
        pack.addProperty("id", "test:wide");
        pack.addProperty("revision", "r1");
        pack.addProperty("method", "icheme:crude_pr78");
        pack.addProperty("extends", network.get("package").getAsString());
        pack.add("components", new com.google.gson.JsonArray());
        network.addProperty("package", "test:wide");
        resources.put(root + "networks/default.json", network.toString());
        String path = root + "packages/test_wide.json";
        for (int k = 1; k <= copies; k++)
            for (int f = 1; f <= 12; f++) {
                String id = String.format(java.util.Locale.ROOT, "crude_pc%02d", f), copy = id + "_x" + k;
                var component = com.google.gson.JsonParser.parseString(resources.get(root + "components/" + id + ".json")).getAsJsonObject();
                component.addProperty("id", copy);
                component.addProperty("properties", "icheme:" + copy);
                resources.put(root + "components/" + copy + ".json", component.toString());
                var property = com.google.gson.JsonParser.parseString(resources.get(root + "properties/" + id + ".json")).getAsJsonObject();
                property.addProperty("id", "icheme:" + copy);
                property.addProperty("component", copy);
                resources.put(root + "properties/" + copy + ".json", property.toString());
                pack.get("components").getAsJsonArray().add(copy);
            }
        resources.put(path, pack.toString());
        return resources;
    }

    /**
     * Fact 1 (C1 review, section 1): at a prescribed tray drop the column's equations are homogeneous in its extensive inputs,
     * so half the feed, with the steam, draws and duties held per feed, solves to the table of the full feed: a cycle scales
     * the table instead of solving.
     */
    @Test void atAPrescribedDropHalfTheFeedSolvesToTheSameTable() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        var d = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var design = new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(),
                d.stageCount(), d.feedStageNumber(), d.topPressurePascal(), 700.0, d.specifications(), d.sideDraws(), d.steamFeeds(), d.pumparounds(), 0.0);
        var model = column(catalog, design);
        var axis = model.whole().components();
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
        var full = (ColumnSolve.Solved) ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN,
                design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList()), null), model,screen, () -> {});
        var half = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.THROUGHPUT, design, setpoints, new ColumnSolve.Taken(scale(feed, .5), full.table().reference().feedEnthalpy(),
                design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond() * .5, s.temperatureKelvin(), Double.NaN)).toList()), full.seed()), model,screen, () -> {});
        var scaled = assertInstanceOf(ColumnSolve.Solved.class, half, half::toString).table();
        var table = full.table();
        assertEquals(table.products().size(), scaled.products().size());
        for (int k = 0; k < table.products().size(); k++) {
            var a = table.products().get(k);
            var b = scaled.products().get(scaled.product(a.port(), a.index()));
            for (int i = 0; i < axis.size(); i++) assertEquals(a.recovery()[i], b.recovery()[i], 1e-6, a.port() + " " + axis.get(i));
            assertEquals(a.temperature(), b.temperature(), 1e-4, a.port() + " temperature");
        }
        assertEquals(table.condenserPerFeed(), scaled.condenserPerFeed(), 1e-4 * Math.abs(table.condenserPerFeed()), "the condenser duty per feed");
        assertEquals(.5, scaled.reference().alpha(), 1e-12);
    }

    /**
     * A column built on a crude package that is gone (batch 2026-11-02-process-simulator, W5): the package and assay a saved
     * point names are plain names, so the point starts, and the solve stands on the network's own package.
     */
    @Test void aSavedPointOnARemovedPackageStarts() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        assertNull(catalog.packages().get("icheme:retired_crude_tjl20"), "the package this point names is gone");
        var built = ColumnDesign.of(design, ColumnComponents.Choices.DEFAULT.fit(design.pumparounds().size()));
        var p = ColumnOperatingPoint.of(design);
        var saved = new ColumnOperatingPoint("icheme:retired_crude_tjl20", "icheme:retired_crude", p.components(), p.feed(), p.feedTemperature(), p.topPressure(), p.stageDrop(),
                p.condenserTemperature(), p.refluxRatio(), p.reboilerDuty(), p.steam(), p.draws(), p.pumparounds());
        var trays = built.trays().withOperating(saved);
        var start = trays.operating().input(trays, built.diameter());
        assertEquals("icheme:retired_crude_tjl20", start.packageId());
        var model = column(catalog, design);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        for (int c = 0; c < start.componentBasis().componentCount(); c++) {
            int i = axis.indexOf(start.componentBasis().componentId(c));
            if (i >= 0) feed[i] += start.feedComponentMolarFlowsMolPerSecond()[c];
        }
        var steam = start.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, start, Setpoints.of(saved), new ColumnSolve.Taken(feed, Double.NaN, steam), null),
                model,V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    /**
     * The water share of an air-then-water condenser (COOLER_MODEL_PLAN.md section 6), the rule alone: none for a receiver at
     * or above the 40 °C split, the whole duty for a top vapour at or below it, and between them the overhead's enthalpy from
     * the split to the receiver, never beyond the whole.
     */
    @Test void theTrimTakesNoneAboveTheSplitTheWholeBelowItAndTheOverheadBetween() {
        double split = com.wormzjl.icheme.science.equipment.HeatSides.AIR_SPLIT_TEMPERATURE, whole = -5e6;
        java.util.function.DoubleUnaryOperator linear = t -> 1e5 * t;
        assertEquals(313.15, split, 1e-12, "40 °C: the air plus 15 K");
        assertEquals(0, ColumnSolve.trim(390, split, whole, linear), "a receiver at the split: no trim duty");
        assertEquals(0, ColumnSolve.trim(390, 318.15, whole, linear), "a receiver above it");
        assertEquals(whole, ColumnSolve.trim(split, 300, whole, linear), "a top vapour at the split: the whole duty");
        assertEquals(whole, ColumnSolve.trim(310, 300, whole, linear), "a top vapour below it");
        assertEquals(-1e5 * (split - 303.15), ColumnSolve.trim(390, 303.15, whole, linear), 1e-6, "between: the overhead from the split to the receiver");
        assertEquals(whole, ColumnSolve.trim(390, 303.15, whole, t -> 1e7 * t), "never beyond the whole");
        assertEquals(0, ColumnSolve.trim(390, 303.15, 0, linear), "no duty, no share");
    }

    /**
     * The crude column on the network's basis (Tia Juana light) with an air-then-water condenser, at receivers of 45, 38 and 30 °C: the table keeps the whole
     * duty and gives its water the trim's share (none at 45 °C, more as the receiver falls); a water-cooled condenser's water
     * takes the whole duty and an air cooler's none. Prints the split and the air's and the water's MW for the batch.
     */
    @Test void anAirThenWaterCondensersWaterTakesTheTrimsShare() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        for (int c = 0; c < design.componentBasis().componentCount(); c++) {
            int i = axis.indexOf(design.componentBasis().componentId(c));
            if (i >= 0) feed[i] += design.feedComponentMolarFlowsMolPerSecond()[c];
        }
        double rate = Arrays.stream(feed).sum();
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var s = Setpoints.of(ColumnOperatingPoint.of(design));
        double before = 0;
        for (double celsius : new double[] {45, 38, 30}) {
            var setpoints = new Setpoints(s.designFeedRate(), s.feedRate(), 273.15 + celsius, s.refluxRatio(), s.reboilerPerFeed(), s.steamPerFeed(), s.drawsPerFeed(),
                    s.pumparoundsPerFeed());
            var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null,
                    ColumnComponents.Condenser.AIR_THEN_WATER), model,V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
            var table = solved.table();
            double whole = table.condenserPerFeed() * rate, water = table.condenserWaterPerFeed() * rate;
            // The seed's node 1 is the top tray.
            double top = solved.seed().temperatures()[1];
            System.out.printf(java.util.Locale.ROOT, "C1_AIR_THEN_WATER receiver=%.0f C top=%.1f C split=%.1f C condenser=%.3f MW air=%.3f MW water=%.3f MW share=%.3f%n",
                    celsius, top - 273.15, com.wormzjl.icheme.science.equipment.HeatSides.airSplit(top, 273.15 + celsius) - 273.15,
                    -whole / 1e6, -(whole - water) / 1e6, -water / 1e6, table.waterShare());
            assertTrue(whole < 0, "the condenser removes heat");
            assertEquals(com.wormzjl.icheme.science.equipment.HeatSides.AIR_SPLIT_TEMPERATURE, table.waterBelow(), "the trim takes the booking differences below the split");
            if (celsius >= 40) assertEquals(0, water, "a receiver at or above the split leaves the trim no duty");
            else {
                assertTrue(water < 0 && water > whole, "the trim takes part: " + water + " of " + whole + " W");
                assertTrue(water < before, "a colder receiver gives the trim more: " + water + " after " + before + " W");
            }
            before = water;
        }
    }

    /**
     * U2's numbers on the crude column on the network's basis (Tia Juana light, its design's receiver): an exchanger's water valve
     * with water at 25, 30 and 40 °C, its flow Q / (h(T_out) - h(T_in)) and its outlet, 10 K up but 5 K under the receiver; an air
     * cooler's fans on Auto's banks (the fewest banks, then the least face, that hold the need at full fans with the 20 % spare),
     * their speed and power; and air then water at a 30 °C receiver, its air's fans and its trim's water. Prints them for the batch.
     */
    @Test void theCondensersUtilitiesOnTheDefaultColumn() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        for (int c = 0; c < design.componentBasis().componentCount(); c++) {
            int i = axis.indexOf(design.componentBasis().componentId(c));
            if (i >= 0) feed[i] += design.feedComponentMolarFlowsMolPerSecond()[c];
        }
        double rate = Arrays.stream(feed).sum();
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var s = Setpoints.of(ColumnOperatingPoint.of(design));
        java.util.function.BiFunction<ColumnComponents.Condenser, Double, SplitTable> solve = (condenser, receiver) -> {
            var setpoints = new Setpoints(s.designFeedRate(), s.feedRate(), receiver, s.refluxRatio(), s.reboilerPerFeed(), s.steamPerFeed(), s.drawsPerFeed(), s.pumparoundsPerFeed());
            var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(feed, Double.NaN, steam), null, condenser),
                    model,V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString).table();
        };
        double receiver = s.condenserTemperature();
        // The exchanger: its water valve at three water temperatures.
        var exchanger = solve.apply(ColumnComponents.Condenser.EXCHANGER, receiver);
        assertEquals(0, exchanger.airArea().length, "a water-cooled condenser has no air");
        double q = -exchanger.condenserWaterPerFeed() * rate, before = 0;
        for (double celsius : new double[] {25, 30, 40}) {
            double in = 273.15 + celsius, out = HeatSides.coolingWaterOutlet(in, receiver), rise = water(model, out) - water(model, in);
            double flow = rise > 0 ? q / rise : Double.NaN;
            System.out.printf(java.util.Locale.ROOT, "U2_EXCHANGER receiver=%.1f C water=%.0f C out=%.1f C duty=%.3f MW flow=%.1f kg/s%n", receiver - 273.15, celsius, out - 273.15, q / 1e6, flow);
            if (rise > 0) {
                assertTrue(flow > before, "hotter water takes more: " + flow + " after " + before);
                before = flow;
            } else assertTrue(in >= receiver - HeatSides.WATER_APPROACH, "only water at or over the ceiling takes nothing");
        }
        // The air cooler: Auto's banks, then their fans at the set feed.
        var air = solve.apply(ColumnComponents.Condenser.AIR_COOLER, receiver);
        fans("U2_AIR_COOLER receiver=" + String.format(java.util.Locale.ROOT, "%.1f C", receiver - 273.15), air, rate, -air.condenserPerFeed() * rate);
        // Air then water at a 30 °C receiver: the air's fans, and the trim's water on 25 °C tower water.
        var trimmed = solve.apply(ColumnComponents.Condenser.AIR_THEN_WATER, 303.15);
        fans("U2_AIR_THEN_WATER receiver=30.0 C", trimmed, rate, -(trimmed.condenserPerFeed() - trimmed.condenserWaterPerFeed()) * rate);
        double trim = -trimmed.condenserWaterPerFeed() * rate;
        for (double celsius : new double[] {25, 20}) {
            double in = 273.15 + celsius, out = HeatSides.coolingWaterOutlet(in, 303.15), rise = water(model, out) - water(model, in);
            System.out.printf(java.util.Locale.ROOT, "U2_TRIM receiver=30.0 C water=%.0f C out=%.1f C duty=%.3f MW flow=%s%n", celsius, out - 273.15, trim / 1e6,
                    rise > 0 ? String.format(java.util.Locale.ROOT, "%.1f kg/s", trim / rise) : "none: the water stands at the ceiling");
        }
    }

    /**
     * T4 (batch 2026-11-10-column-failure-modes, W3.1): the cycle's flood rule is linear in the feed taken at one table. The
     * default crude column solved at 60, 80 and 100 % of its design feed: the worst tray's flood fraction per mol/s of feed
     * agrees within {@link #FLOOD_LINEAR_BAND} across each step of 0.2 (the THROUGHPUT band), the error the tray pressure
     * drop's effect on vapour density leaves. Prints the numbers.
     */
    @Test void theFloodPerFeedIsLinearInTheThroughputBand() {
        var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
        V3ColumnInput design = V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog);
        var model = column(catalog, design);
        double[] feed = feedOnTheNetwork(model, design);
        var setpoints = Setpoints.of(ColumnOperatingPoint.of(design));
        double[] shares = {.6, .8, 1}, perFeed = new double[shares.length];
        for (int n = 0; n < shares.length; n++) {
            double share = shares[n];
            var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(share * s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
            var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.START, design, setpoints, new ColumnSolve.Taken(scale(feed, share), Double.NaN, steam), null),
                    model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            var table = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString).table();
            var flood = table.flood();
            assertTrue(flood.known(), "the 8 m column has hydraulics");
            perFeed[n] = flood.perFeed();
            double rate = share * Arrays.stream(feed).sum();
            System.out.printf(java.util.Locale.ROOT, "T4_FLOOD share=%.1f rate=%.2f mol/s flood=%.4f tray=%d vapour=%s perFeed=%.6e dry=%.0f Pa liquid=%.0f Pa%n",
                    share, rate, flood.fraction(rate), flood.tray(), flood.vapourLimited(), flood.perFeed(), flood.dryPascal(), flood.liquidPascal());
        }
        for (int n = 1; n < shares.length; n++) {
            double error = Math.abs(perFeed[n] - perFeed[n - 1]) / perFeed[n];
            System.out.printf(java.util.Locale.ROOT, "T4_FLOOD_BAND from=%.1f to=%.1f error=%.4f%n", shares[n - 1], shares[n], error);
            assertTrue(error <= FLOOD_LINEAR_BAND, "the linear rule within its band: " + error);
        }
    }

    /** T4's band: the linear flood rule's error across a THROUGHPUT band step on the default column (measured 2026-11-10: 0.41 % from 0.6 to 0.8, 0.52 % from 0.8 to 1; the plan's line for interpolation was 5 %). */
    static final double FLOOD_LINEAR_BAND = .01;

    /** Auto's air cooler for {@code table}'s air at {@code rate} mol/s of feed and its fans there; printed after {@code label}. */
    private static void fans(String label, SplitTable table, double rate, double duty) {
        double[] area = table.airArea();
        assertEquals(SplitTable.FAN_STEPS + 1, area.length);
        for (int k = 1; k < area.length; k++) assertTrue(area[k] <= area[k - 1], "faster fans need less surface: " + Arrays.toString(area));
        double need = area[SplitTable.FAN_STEPS] * rate, held = need * 1.2;
        double[] best = null;
        for (int banks = 1; banks <= ColumnComponents.MAX_UNITS && best == null; banks++) {
            double[] found = null;
            for (var bay : ProcessUnit.bays())
                for (int parallel = 1; parallel <= ProcessUnit.Bank.MAX_PARALLEL; parallel++)
                    for (int series = 1; series <= ProcessUnit.Bank.MAX_SERIES; series++) {
                        var bank = new ProcessUnit.Bank(parallel, series);
                        double surface = banks * HeatSides.airCoolerSurface(bay[0], (int) bay[1], bank), face = bank.bays() * UnitRatings.bundleFace(bay[0], (int) bay[1]);
                        if (surface >= held && (found == null || face < found[1] || face == found[1] && bank.bays() < found[2]))
                            found = new double[] {banks, face, bank.bays(), surface, bay[0], bay[1], parallel, series};
                    }
            best = found;
        }
        assertNotNull(best, "Auto holds the need: " + need + " m²");
        double surface = best[3], speed = table.fans(surface, rate), power = HeatSides.fanPower(surface, speed);
        System.out.printf(java.util.Locale.ROOT, "%s air=%.3f MW need=%.0f m² at full fans (%.0f at natural draught); Auto %d bank(s) of %d x %d bays of %.2f x %.0f m, %.0f m²; fans %.1f %%, %.1f kW (%.1f kW at full); full fans hold %.2f of the set feed%n",
                label, duty / 1e6, need, area[0] * rate, (int) best[0], (int) best[6], (int) best[7], best[4], best[5], surface, 100 * speed, power / 1e3, HeatSides.fanPower(surface, 1) / 1e3,
                table.airFeed(surface) / rate);
        assertTrue(speed < 1, "Auto's spare leaves the fans under full speed: " + speed);
        assertEquals(HeatSides.fanPower(surface, 1) * speed * speed * speed, power, 1e-9 * power, "the power by the cube of the speed");
    }

    /** Water's specific enthalpy at {@code t} K and 3 bar on {@code model}, J/kg. */
    private static double water(FluidThermodynamics model, double t) {
        var n = new double[model.componentCount()];
        n[model.components().indexOf(SplitTable.WATER)] = 1;
        var state = model.flashTP(t, 300_000, n, () -> {});
        return state.enthalpy() / state.mass();
    }

    private static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    private static double[] scale(double[] v, double s) {
        double[] out = v.clone();
        for (int i = 0; i < out.length; i++) out[i] *= s;
        return out;
    }

    /**
     * The frozen finding (owner D6 of batch 2026-11-16-fouling-corrosion): a product of water at 260 K holds ice at its
     * enthalpy and pressure, so water solidifies there; at 300 K it holds none. The crystal equilibrium decides, not the
     * temperature against the ice point.
     */
    @Test void aProductBelowTheIcePointHoldsIceAndOneAboveItNone() {
        var catalog = MaterialCatalog.bundled();
        String network = catalog.presets().network().packageId();
        var model = com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, network, () -> FluidThermodynamics.forNetwork(catalog, network));
        int m = model.componentCount();
        double[] water = new double[m];
        water[m - 1] = 10;
        Runnable none = () -> {
        };
        double cold = model.flashTP(260, 101325, water.clone(), none).enthalpy();
        assertEquals(new ColumnSolve.Solid(model.components().get(m - 1), "icheme:crystal_ice_ih"), ColumnSolve.frozen(model, 260, 101325, water, cold, none));
        double warm = model.flashTP(300, 101325, water.clone(), none).enthalpy();
        assertNull(ColumnSolve.frozen(model, 300, 101325, water, warm, none));
    }

    /**
     * The rise in pressure is a last resort of the whole request (fault 47 of batch 2026-12-23-test-world-hydroprocessing): none
     * where a later rung of the duties solves, one where all fail, at the first duties the column's heat does not bound.
     */
    @Test void theDutiesRiseInPressureOnceAndOnlyAfterAllOfThemFailed() {
        double[] asked = {-100}, half = {-50}, tenth = {-10};
        var ladder = List.of(asked, half, tenth);
        var rises = new ArrayList<double[]>();
        java.util.function.BiPredicate<double[], V3ColumnOutcome.Failure> mayRise = (duties, failure) -> !failure.coolingBound();
        java.util.function.Function<double[], V3ColumnOutcome> noRise = duties -> {
            rises.add(duties);
            return null;
        };
        var unsolved = failure("cold/stages");
        var bound = failure(V3ColumnOutcome.CONDENSER_BOUND_PATH + "1");
        // A later share solves: no rise. The solve is a test's stand-in, told by its duties alone.
        var solves = new ArrayList<double[]>();
        var success = solved();
        var at = ColumnSolve.descend(asked, ladder, duties -> {
            solves.add(duties);
            return duties == tenth ? success : unsolved;
        }, mayRise, noRise);
        assertSame(success, at.outcome());
        assertSame(tenth, at.duties());
        assertEquals(List.of(asked, half, tenth), solves, "each duty once");
        assertTrue(rises.isEmpty(), "no rise before the ladder's end");
        // All fail: one rise, at the asked duties, and the first failure where it fails too.
        at = ColumnSolve.descend(asked, ladder, duties -> unsolved, mayRise, noRise);
        assertSame(unsolved, at.outcome());
        assertSame(asked, at.duties());
        assertEquals(List.of(asked), rises);
        assertSame(success, ColumnSolve.descend(asked, ladder, duties -> unsolved, mayRise, duties -> success).outcome());
        // The column's heat bounds the asked duties: the rise is at the first below them that it does not.
        rises.clear();
        at = ColumnSolve.descend(asked, ladder, duties -> duties == asked ? bound : unsolved, mayRise, noRise);
        assertSame(bound, at.outcome());
        assertEquals(List.of(half), rises);
        // Bounded at every duty: none.
        rises.clear();
        ColumnSolve.descend(asked, ladder, duties -> bound, mayRise, noRise);
        assertTrue(rises.isEmpty());
    }

    /**
     * The side draws are lowered last, and only for a failure they stood in (batch 2026-12-23-test-world-hydroprocessing, start
     * review issue 5): a solve accepted without that is asked exactly as before.
     */
    @Test void theDrawsAreLoweredLastAndOnlyWhereTheyStoodInTheFailure() {
        double[] asked = {-100}, half = {-50}, tenth = {-10};
        var success = solved();
        var early = failure("cold/stages");
        var drawn = new V3ColumnOutcome.Failure(early.code(), early.summary(), early.diagnostics(), .8);
        assertTrue(drawn.drawBound() && !early.drawBound());
        assertTrue(failure(V3ColumnOutcome.LIQUID_SUPPLY_PATH + "2").drawBound(), "the admission's own bound");
        var solves = new ArrayList<String>();
        ColumnSolve.DrawSolve draws = (duties, share) -> {
            solves.add((int) duties[0] + "@" + share);
            return share <= .5 ? success : share < 1 || duties != asked ? drawn : early;
        };
        // The ladder at the set draws: fails before the draws stand at the asked duties, with them at half. The shares at the last duties that failed so.
        var at = ColumnSolve.lowered(asked, List.of(), 1, false, () -> ColumnSolve.descend(asked, List.of(half), q -> draws.at(q, 1), (q, f) -> false, q -> null), draws, (solved, share) -> 1.2);
        assertSame(success, at.outcome());
        assertEquals(List.of("-100@1.0", "-50@1.0", "-50@0.0", "-50@0.75", "-50@0.5"), solves);
        assertEquals(.5, at.draws());
        assertSame(half, at.duties());
        // Accepted, or failed before the draws stood: nothing more is asked.
        solves.clear();
        assertEquals(1, ColumnSolve.lowered(asked, List.of(), 1, false, () -> new ColumnSolve.AtDuties(success, tenth, asked), draws, (solved, share) -> 1).draws());
        assertSame(early, ColumnSolve.lowered(asked, List.of(), 1, false, () -> new ColumnSolve.AtDuties(early, asked, null), draws, (solved, share) -> 1).outcome());
        assertTrue(solves.isEmpty());
        // On a table at lowered draws: the set ones once, then its own.
        at = ColumnSolve.lowered(asked, List.of(tenth), .5, false, () -> fail("not the whole ladder again"), draws, (solved, share) -> 1);
        assertEquals(List.of("-100@1.0", "-100@0.5"), solves);
        assertEquals(.5, at.draws());
        // Its own fails too: the shares below it.
        solves.clear();
        at = ColumnSolve.lowered(asked, List.of(tenth), .6, false, () -> fail("not the whole ladder again"), draws, (solved, share) -> 1);
        assertEquals(List.of("-100@1.0", "-100@0.6", "-10@0.6", "-10@0.0", "-10@0.5"), solves);
        assertSame(success, at.outcome());
    }

    /** The column without its draws says which shares are worth a solve, and is the answer where its draw trays are dry. */
    @Test void theDrawLadderEndsAtNoDraws() {
        double[] asked = {};
        var success = solved();
        var drawn = new V3ColumnOutcome.Failure(failure("cold/stages").code(), "a test's failure", failure("cold/stages").diagnostics(), .8);
        // The supply; whether the column solves without draws; the largest share that solves; the share answered; the solves in order.
        record Case(double supply, boolean undrawn, double most, double answer, List<Double> solves) {}
        for (var c : List.of(new Case(.08, true, 0, 0, List.of(0.)), new Case(.4, true, .25, .25, List.of(0., .25)), new Case(.8, true, 0, 0, List.of(0., .5, .25, .1)),
                new Case(.8, true, .25, .25, List.of(0., .5, .25)), new Case(.8, false, .25, .25, List.of(0., .1, .5, .25)), new Case(.2, false, .1, .1, List.of(0., .1)),
                new Case(.8, false, 0, 1, List.of(0., .1)))) {
            var solves = new ArrayList<Double>();
            ColumnSolve.DrawSolve draws = (duties, share) -> {
                solves.add(share);
                return share == 0 ? c.undrawn ? success : drawn : share <= c.most ? success : drawn;
            };
            var at = ColumnSolve.lowered(asked, List.of(), 1, false, () -> new ColumnSolve.AtDuties(drawn, asked, asked), draws, (solved, share) -> c.supply);
            assertEquals(c.answer, at.draws(), c.toString());
            assertSame(c.answer < 1 ? success : drawn, at.outcome(), c.toString());
            assertEquals(c.solves, solves, c.toString());
            // A cold solve asks the column without draws first, once, and the set draws where they are under what its trays hold.
            solves.clear();
            var whole = new int[1];
            at = ColumnSolve.lowered(asked, List.of(), 1, true, () -> { whole[0]++; return new ColumnSolve.AtDuties(drawn, asked, asked); }, draws, (solved, share) -> c.supply);
            assertEquals(c.answer, at.draws(), c.toString());
            assertEquals(c.solves, solves, c.toString());
            assertEquals(c.undrawn ? 0 : 1, whole[0], c.toString());
        }
        ColumnSolve.DrawSolve draws = (duties, share) -> success;
        var full = solved();
        assertSame(full, ColumnSolve.lowered(asked, List.of(), 1, true, () -> new ColumnSolve.AtDuties(full, asked, null), draws, (solved, share) -> 1.6).outcome());
    }

    private static V3ColumnOutcome.Failure failure(String path) {
        var d = solved().diagnostics();
        return new V3ColumnOutcome.Failure(com.wormzjl.icheme.science.column.v3.V3SolverFailureCode.NONCONVERGENCE, "a test's failure",
                new com.wormzjl.icheme.science.column.v3.V3SolverDiagnostics(d.initializerIterations(), d.newtonIterations(), d.residualEvaluations(), d.linearSolves(),
                        d.maximumScaledResidual(), d.finalStepNorm(), path, d.events(), d.acceptanceAudit(), d.convergenceEvidence(), d.closureTolerance()));
    }

    private static V3ColumnOutcome.Success solved;

    /** Any accepted solve: the preset's. */
    private static V3ColumnOutcome.Success solved() {
        if (solved == null) {
            var catalog = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.catalog();
            solved = (V3ColumnOutcome.Success) ColumnSolve.calculate(V3ColumnPresets.input(catalog.presets().column("tia_juana_nitrogen"), catalog), null, catalog,
                    com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, ColumnSolve.ColdStart.CLASSICAL, () -> {});
        }
        return solved;
    }
}

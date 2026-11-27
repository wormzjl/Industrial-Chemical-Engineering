package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.Desalting;
import com.wormzjl.icheme.science.solute.SpeciationPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The electric desalter on a sheet (batch 2026-11-16-solute-reaction-system, WP6 P5a): the sample (medium) crude with 5 % wash
 * water by mass and 0.07 mol/s of hydrogen chloride at 120 °C and 10 bar through the default 3.5 by 16 m desalter. With its
 * field it draws the law's power at its own temperature, which enters the liquid; its oil leaves without water and the
 * chloride, ions on the water, leaves with the brine; mass, each compound and energy close. With its field off it draws
 * nothing and its oil carries the fine drops' water. Its design facts cross a file.
 */
final class DesalterUnitTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final TagModel TAGS = MODEL.tagModel();
    private static final SpeciationPlan PLAN = TAGS.speciation();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    private static final double CLOSE = 1e-12, HOT = 393.15, PRESSURE = 10e5;
    private static final List<String> OUT = List.of("oil", "brine");
    /** The medium crude's assay as the crude's targets (SampleReactionsTest): 91 mg/kg of chloride, 0.1667 of it hydrolysable, kg of Cl per kg of oil. */
    private static final Map<String, Double> ASSAY = Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667);

    private static Flowsheet.Feed crude(double washShare, double chloride) {
        var ids = BASE.componentBasis().componentIds();
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond();
        double oil = 0;
        for (int i = 0; i < flows.length; i++)
            if (flows[i] > 0) {
                amounts.put(ids.get(i), flows[i]);
                oil += flows[i] * THERMO.molarMass(AXIS.indexOf(ids.get(i)));
            }
        amounts.merge("Water", washShare * oil / THERMO.waterMass(), Double::sum);
        if (chloride > 0) amounts.merge("HydrogenChloride", chloride, Double::sum);
        return new Flowsheet.Feed(HOT, PRESSURE, amounts, List.of(), new com.google.gson.JsonObject(), new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), ASSAY));
    }

    private static FlowsheetRun run(String settings, Flowsheet.Feed feed) {
        var units = List.of(new Flowsheet.Unit("V", "desalter", "V-101", 0, 0, new Params(JsonParser.parseString(settings).getAsJsonObject())));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("V", "in"), feed));
        for (var port : OUT) streams.add(new Flowsheet.Stream(port, port, new Flowsheet.End("V", port), null, null));
        var run = FlowsheetRuns.run(new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT), CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static int tag(String id) {
        for (int t = 0; t < TAGS.tagCount(); t++) if (TAGS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError("no tag " + id);
    }

    /** The unit's mass and energy over its feed and outlets, with what it books (its ions and its field's power). */
    private static void balances(FlowsheetRun run, String where) {
        var r = run.reports().get("V");
        double massIn = r.massIn() + run.streams().get("feed").mass(), massOut = r.massOut(), heatIn = r.enthalpyIn() + r.duty() + run.streams().get("feed").enthalpy(),
                heatOut = r.enthalpyOut(), scale = Math.abs(run.streams().get("feed").enthalpy());
        for (var id : OUT) {
            massOut += run.streams().get(id).mass();
            heatOut += run.streams().get(id).enthalpy();
            scale += Math.abs(run.streams().get(id).enthalpy());
        }
        assertEquals(massIn, massOut, CLOSE * massIn, where + ": mass");
        assertEquals(heatIn, heatOut, 1e-9 * scale, where + ": energy");
        // Each compound but those the speciation turns to ions, whose entries close as compound plus tag.
        var ionised = new java.util.HashSet<Integer>();
        for (var e : PLAN.entries()) ionised.add(e.compound());
        var fed = run.streams().get("feed").amountsView();
        for (int c = 0; c < AXIS.size(); c++) {
            if (ionised.contains(c)) continue;
            double out = 0;
            for (var id : OUT) out += run.streams().get(id).empty() ? 0 : run.streams().get(id).amountsView()[c];
            assertEquals(fed[c], out, CLOSE * Math.max(fed[c], 1e-30), where + ": " + AXIS.get(c));
        }
    }

    /**
     * Batch 2026-11-24-test-world-desalter (owner "S1 two ports"): the wash water through its own inlet gives what the same
     * water premixed into the crude gives, the two joined at the vessel's pressure; a wash water below it is noted.
     */
    @Test void theWashWaterThroughItsOwnInletIsThePremixedFeed() {
        var mixed = crude(.05, .07);
        var premixed = run("{}", mixed);
        var dry = crude(0, .07);
        // The wash water: the premixed feed's water less the dry crude's own.
        double water = mixed.amounts().get("Water") - dry.amounts().getOrDefault("Water", 0.);
        for (double pressure : new double[]{PRESSURE, .5 * PRESSURE}) {
            var units = List.of(new Flowsheet.Unit("V", "desalter", "V-101", 0, 0, new Params(new com.google.gson.JsonObject())));
            var streams = new ArrayList<Flowsheet.Stream>();
            streams.add(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("V", com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit.IN), dry));
            streams.add(new Flowsheet.Stream("wash", "wash", null, new Flowsheet.End("V", com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit.WASH),
                    new Flowsheet.Feed(HOT, pressure, Map.of("Water", water), List.of())));
            for (var port : OUT) streams.add(new Flowsheet.Stream(port, port, new Flowsheet.End("V", port), null, null));
            var run = FlowsheetRuns.run(new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT), CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
            double total = 0, totalPremixed = 0;
            for (var port : OUT) {
                var a = premixed.streams().get(port);
                var b = run.streams().get(port);
                total += b.mass();
                totalPremixed += a.mass();
                // The temperatures differ by what the premixed feed's flash at its feed temperature already holds of the
                // water's mixing with the oil (measured 0.13 K; the cause a candidate): the two inlets enter as dry crude and
                // pure water, each at it. The split follows the temperature (measured: 3e-5 of the brine's mass).
                assertEquals(a.mass(), b.mass(), 1e-4 * a.mass(), port + ": the same mass within the temperature's");
                assertEquals(a.temperature(), b.temperature(), .3, port + ": the same temperature within the mixing's");
            }
            assertEquals(totalPremixed, total, 1e-9 * total, "the same mass in all");
            assertEquals(premixed.reports().get("V").readings().get("wash"), run.reports().get("V").readings().get("wash"), 1e-4, "the same wash ratio");
            boolean noted = run.reports().get("V").notes().stream().anyMatch(n -> n.key().equals("desalter.wash"));
            assertEquals(pressure < PRESSURE, noted, "a wash water below the vessel's pressure is noted");
        }
    }

    @Test void aPoweredDesalterHeatsItsLiquidAndItsOilLeavesWithoutWater() {
        var run = run("{}", crude(.05, .07));
        var readings = run.reports().get("V").readings();
        var oil = run.streams().get("oil");
        var brine = run.streams().get("brine");
        double power = readings.get("power"), area = 3.5 * 16;
        System.out.printf(Locale.ROOT, "WP6 P5a desalter: %.4f K, %.1f W (law at the outlet %.1f W), wash %.2f %%, N water %.3f, N oil %.3f, water in oil %.4g, oil in water %.4g; oil %.4f kg/s, brine %.4f kg/s%n",
                oil.temperature(), power, DesalterField.power(area, oil.temperature()), readings.get("wash"), readings.get("settling_water"), readings.get("settling_oil"),
                readings.get("water_in_oil"), readings.get("oil_in_water"), oil.mass(), brine.mass());
        assertEquals(DesalterField.power(area, readings.get("temperature")), power, 1e-6 * power, "the law at the vessel's temperature");
        // The duty is the flash's enthalpy gain: the power within the flash's rounding of the feed's enthalpy.
        assertEquals(power, run.reports().get("V").duty(), 1e-9 * Math.abs(run.streams().get("feed").enthalpy()), "the power is the duty");
        assertTrue(oil.temperature() > HOT, "the heat enters the liquid");
        assertEquals(5, readings.get("wash"), .5, "5 % wash water");
        assertTrue(readings.get("settling_water") > 1, "the field settles the water");
        assertEquals(0, readings.get("water_in_oil"));
        // The world's vessel law on the held state is the reading's own (DesalterField.numbers); the survey's v_s D L / Q, stated beside it.
        int acid = tag("acid_chloride"), w = TAGS.water();
        assertEquals(0, oil.tags() == null ? 0 : oil.tags().total(acid), "no chloride ion on the oil");
        assertTrue(brine.tags().get(acid, w) > 0, "the ions on the brine's water");
        balances(run, "powered");
    }

    @Test void withItsFieldOffTheOilCarriesTheFineDropsWater() {
        var off = run("{\"field\":\"off\"}", crude(.05, 0));
        var readings = off.reports().get("V").readings();
        System.out.printf(Locale.ROOT, "WP6 P5a desalter, field off: N water %.4f, water in oil %.4g%n", readings.get("settling_water"), readings.get("water_in_oil"));
        assertEquals(0, readings.get("power"));
        assertEquals(0, off.reports().get("V").duty());
        assertTrue(readings.get("settling_water") < 1);
        assertEquals(Separation.carried(readings.get("settling_water"), 1, 1) > 0, readings.get("water_in_oil") > 0);
        assertTrue(readings.get("water_in_oil") > .005, "the fine drops' water in the oil");
        assertTrue(off.streams().get("oil").amountsView()[THERMO.water()] > 0);
        balances(off, "field off");
    }

    /**
     * The sizing at the design basis's flow (its factor times the run's): the default 3.5 by 16 m desalter's settling number falls by
     * that share against the run's and stays over 15; the vessel at 120 °C and 5 % wash water meets its Should rows; the
     * field's power stands under the transformer's rating. Auto takes the least plan area that settles 15.
     */
    @Test void itsSizingReadsTheSettlingNumberAtDesignFlow() {
        var feed = crude(.05, 0);
        var units = List.of(new Flowsheet.Unit("V", "desalter", "V-101", 0, 0, Params.none()));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("V", "in"), feed));
        for (var port : OUT) streams.add(new Flowsheet.Stream(port, port, new Flowsheet.End("V", port), null, null));
        var sheet = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT);
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
        var fixed = new com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size(3.5, 16);
        var sized = com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.pass(sheet, run, THERMO, new com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.Entries(
                com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis.DEFAULT, Map.of(), Map.of("V", new com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.UnitEntry(fixed, null, null, false)))).units().get("V");
        var rating = sized.rating();
        double n = rating.reading(com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_SETTLE).value(), design = com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis.DEFAULT.designFlow();
        double atRun = run.reports().get("V").readings().get("settling_water");
        var auto = com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.pass(sheet, run, THERMO, com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.Entries.DEFAULT).units().get("V");
        System.out.printf(Locale.ROOT, "WP6 P5a sizing: N %.3f at design flow (x%.2f) against %.3f at the run's; lamp %s; Auto %s, lamp %s%n", n, design, atRun, rating.lamp(), auto.size(), auto.rating().lamp());
        assertEquals(atRun / design, n, 1e-6 * n, "the settling number at design flow");
        assertTrue(n >= 15);
        for (var limit : List.of(com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_COLD, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_HOT,
                com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_WASH_LOW, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_WASH_HIGH, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_POWER))
            assertNotNull(rating.reading(limit), limit.name());
        var size = (com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size) auto.size();
        assertNotNull(size);
        assertTrue(auto.rating().reading(com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_SETTLE).value() >= 15);
        assertTrue(size.area() <= fixed.area(), "Auto's plan area is no larger than the default's, which settles 15");
        // D0 (batch 2026-11-24-test-world-desalter): either rating carries the run's pressure at the desalter (its inlet's,
        // no drop), a result of the run beside the size, and the shape it builds holds it: the pressure control's default.
        double at = run.streams().get("feed").pressure();
        assertEquals(at, PRESSURE, 1e-6);
        for (var u : List.of(sized, auto)) {
            assertEquals(at, u.rating().values().get(com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.PRESSURE), 0);
            var s = (com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size) u.size();
            assertEquals(at, com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.built(s, u.rating()).operatingPressure(), 0);
            assertEquals(0, s.shape().operatingPressure(), "the size alone has no operating point");
        }
        // A pressure outside the shape's range builds a desalter with none.
        assertEquals(0, com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.built(fixed, sized.rating().with(com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.PRESSURE, 1e5)).operatingPressure());
    }

    /** Chlorine (kg/s) of {@code salt} and {@code hydrolysable_chloride} on a stream's oil carriers (every carrier but the water), and on all. */
    private static double[] chlorine(FlowStream s) {
        if (s.empty() || s.tags() == null) return new double[]{0, 0};
        double oil = 0, all = 0;
        for (int t : new int[]{tag("salt"), tag("hydrolysable_chloride")})
            for (int c = 0; c < TAGS.carrierCount(); c++) {
                all += s.tags().get(t, c);
                if (c != TAGS.water()) oil += s.tags().get(t, c);
            }
        return new double[]{oil, all};
    }

    /**
     * {@code chlorine} kg/s over {@code s}'s oil (kg/s, the water left out), in mg of sodium chloride per kg of oil, as
     * StockContents counts it.
     */
    private static double salt(FlowStream s, double chlorine) {
        double kg = 0;
        for (int c = 0; c < TAGS.water(); c++) kg += Math.max(0, s.amountsView()[c] * THERMO.molarMass(c));
        return com.wormzjl.icheme.science.solute.TagUnits.salt(chlorine, kg);
    }

    private static double oilShare(FlowStream s, String id) {
        if (s.empty() || s.tags() == null) return 0;
        double v = 0;
        for (int c = 0; c < TAGS.water(); c++) v += s.tags().get(tag(id), c);
        return v;
    }

    /** The law's shares at the unit's own N and W against what left the oil, and chlorine over the unit. */
    private static Desalting.Removal salted(FlowsheetRun run, String where) {
        var readings = run.reports().get("V").readings();
        var feed = run.streams().get("feed");
        var oil = run.streams().get("oil");
        var brine = run.streams().get("brine");
        var law = Desalting.removal(readings.get("settling_water"), readings.get("wash") / 100);
        double saltIn = oilShare(feed, "salt"), hydIn = oilShare(feed, "hydrolysable_chloride");
        double[] in = chlorine(feed), out = chlorine(oil), gone = chlorine(brine);
        System.out.printf(Locale.ROOT, "WP6 P5b %s: N %.3f, W %.4f, E %.4f, X salt %.4f, X hyd %.4f; Cl on the oil in %.6g kg/s, out %.6g, removed %.6g (reading %.6g of %.6g); Cl on the brine %.6g%n",
                where, law.number(), law.wash(), law.meeting(), law.salt(), law.hydrolysable(), in[0], out[0], in[0] - out[0], readings.get("chloride_removed"), readings.get("chloride_in"), gone[1]);
        System.out.printf(Locale.ROOT, "WP6 P5b %s: chlorine on the brine's cuts %.3g kg/s, %.3g of what entered on the oil%n", where, gone[0], in[0] > 0 ? gone[0] / in[0] : 0);
        System.out.printf(Locale.ROOT, "WP6 P5b %s, mg NaCl per kg of oil: salt in %.2f (salt tag %.2f), out %.2f (salt tag %.2f), removed %.1f %% (reading %.1f %%)%n", where,
                salt(feed, in[0]), salt(feed, saltIn), salt(oil, out[0]), salt(oil, oilShare(oil, "salt")), 100 * (1 - out[0] / in[0]), 100 * readings.getOrDefault("salt_removed", Double.NaN));
        // Chlorine closes over the unit: what the feed carried on every carrier, on the two outlets.
        assertEquals(in[1], out[1] + gone[1], CLOSE * in[1] + Double.MIN_NORMAL, where + ": chlorine over the unit");
        assertEquals(in[0], readings.get("chloride_in"), CLOSE * in[0] + Double.MIN_NORMAL, where + ": the reading of what entered");
        // With nothing carried, the oil's shares are the law's (within 1 %).
        if (readings.get("water_in_oil") == 0 && saltIn > 0) {
            assertEquals(law.salt(), 1 - oilShare(oil, "salt") / saltIn, .01 * law.salt() + 1e-12, where + ": X salt");
            assertEquals(law.hydrolysable(), 1 - oilShare(oil, "hydrolysable_chloride") / hydIn, .01 * law.hydrolysable() + 1e-12, where + ": X hydrolysable");
            // What stays on the oil carriers is on both outlets: a cut the brine dissolved carries its share there.
            assertEquals(1 - (out[0] + gone[0]) / in[0], readings.get("salt_removed"), 1e-9, where + ": the door's Removed");
        }
        return law;
    }

    @Test void thePoweredDesalterTakesTheLawsShareOfTheSaltToTheBrine() {
        var law = salted(run("{}", crude(.05, 0)), "powered");
        // E N / (1 + N) at N 17.6 and W 5 %: 0.98 x 0.95.
        assertTrue(law.salt() > .9, "most of the salt leaves at N 17.6 and 5 % wash");
        assertTrue(law.hydrolysable() < law.salt(), "the hydrolysable chloride settles at a fifth of the number");
    }

    @Test void withItsFieldOffTheFineBrineDropTakesLittle() {
        var off = run("{\"field\":\"off\"}", crude(.05, 0));
        var readings = off.reports().get("V").readings();
        var feed = off.streams().get("feed");
        var law = Desalting.removal(readings.get("settling_water"), readings.get("wash") / 100);
        double[] in = chlorine(feed), out = chlorine(off.streams().get("oil")), gone = chlorine(off.streams().get("brine"));
        System.out.printf(Locale.ROOT, "WP6 P5b field off: N %.4f, X salt %.4f; Cl on the oil in %.6g, out %.6g (the carried water returns %.4g of the brine)%n", law.number(), law.salt(), in[0], out[1], readings.get("water_in_oil"));
        assertEquals(in[1], out[1] + gone[1], CLOSE * in[1], "chlorine over the unit");
        assertEquals(Separation.NO_FIELD.brine(), Separation.NO_FIELD.water(), "the fine brine drop is the water drop");
        assertTrue(law.salt() < .15, "NO_FIELD's 0.1 mm drop removes little");
        assertEquals(law.salt() * oilShare(feed, "salt") + law.hydrolysable() * oilShare(feed, "hydrolysable_chloride"), readings.get("chloride_removed"), 1e-9 * in[0]);
    }

    @Test void aDryFeedLosesNoSalt() {
        var dry = run("{}", crude(0, 0));
        var readings = dry.reports().get("V").readings();
        double[] in = chlorine(dry.streams().get("feed")), out = chlorine(dry.streams().get("oil"));
        assertEquals(0, readings.get("chloride_removed"));
        assertEquals(in[1], out[1], CLOSE * in[1], "all the salt stays on the oil");
    }

    /** A fired heater on the oil makes less hydrogen chloride behind the desalter than on the same wet crude without it. */
    @Test void theHeaterBehindTheDesalterMakesLessHydrogenChloride() {
        var feed = crude(.05, 0);
        var heater = new Params(JsonParser.parseString("{\"temperature\":643.15}").getAsJsonObject());
        var with = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(new Flowsheet.Unit("V", "desalter", "V-101", 0, 0, Params.none()), new Flowsheet.Unit("H", "fired_heater", "H-101", 100, 0, heater)),
                List.of(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("V", "in"), feed), new Flowsheet.Stream("oil", "oil", new Flowsheet.End("V", "oil"), new Flowsheet.End("H", "a"), null),
                        new Flowsheet.Stream("brine", "brine", new Flowsheet.End("V", "brine"), null, null), new Flowsheet.Stream("hot", "hot", new Flowsheet.End("H", "b"), null, null)), FlowsheetSolver.Settings.DEFAULT);
        var without = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(new Flowsheet.Unit("H", "fired_heater", "H-101", 100, 0, heater)),
                List.of(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("H", "a"), feed), new Flowsheet.Stream("hot", "hot", new Flowsheet.End("H", "b"), null, null)), FlowsheetSolver.Settings.DEFAULT);
        double[] made = new double[2];
        int k = 0;
        for (var sheet : List.of(with, without)) {
            var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
            var in = sheet == with ? run.streams().get("oil") : run.streams().get("feed");
            var hot = run.streams().get("hot");
            int h = tag("hydrolysable_chloride");
            made[k++] = in.tags().total(h) - hot.tags().total(h);
        }
        System.out.printf(Locale.ROOT, "WP6 P5b heater at 370 C: chlorine hydrolysed to HCl %.6g kg/s behind the desalter, %.6g kg/s without%n", made[0], made[1]);
        assertTrue(made[1] > 0, "the heater hydrolyses the chloride");
        assertTrue(made[0] < made[1], "less behind the desalter");
    }

    @Test void theDesignFactsCrossAFile() {
        var params = new Params(JsonParser.parseString("{\"diameter\":4.5,\"length\":24,\"field\":\"off\",\"pressure_mode\":\"set\",\"pressure\":1.2e6}").getAsJsonObject());
        var sheet = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(new Flowsheet.Unit("V", "desalter", "V-101", 10, 20, params)), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var back = FlowsheetFile.read(FlowsheetFile.write(sheet)).units().getFirst().params();
        assertEquals(4.5, back.number("diameter"));
        assertEquals(24, back.number("length"));
        assertFalse(DesalterUnit.field(back));
        assertEquals(4.5 * 24, DesalterUnit.shape(back).gridArea());
        // Absent facts are the defaults: the constructor's 3.5 by 16 m with its field on.
        assertEquals(56, DesalterUnit.shape(Params.none()).gridArea());
        assertTrue(DesalterUnit.field(Params.none()));
        assertThrows(FlowsheetFailure.class, () -> DesalterUnit.shape(new Params(JsonParser.parseString("{\"diameter\":9}").getAsJsonObject())));
    }
}

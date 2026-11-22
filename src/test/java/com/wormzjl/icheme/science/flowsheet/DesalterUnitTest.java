package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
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
        return new Flowsheet.Feed(HOT, PRESSURE, amounts, List.of(), new com.google.gson.JsonObject(), new Flowsheet.Crude("medium_crude", Map.of()));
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
     * that share against the run's and stays over 9; the vessel at 120 °C and 5 % wash water meets its Should rows; the
     * field's power stands under the transformer's rating. Auto takes the least plan area that settles 9.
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
        assertTrue(n >= 9);
        for (var limit : List.of(com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_COLD, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_HOT,
                com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_WASH_LOW, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_WASH_HIGH, com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_POWER))
            assertNotNull(rating.reading(limit), limit.name());
        var size = (com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size) auto.size();
        assertNotNull(size);
        assertTrue(auto.rating().reading(com.wormzjl.icheme.science.flowsheet.sizing.Limit.DESALTER_SETTLE).value() >= 9);
        assertTrue(size.area() <= fixed.area(), "Auto's plan area is no larger than the default's, which settles 9");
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

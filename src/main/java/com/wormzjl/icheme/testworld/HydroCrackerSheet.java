package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.wormzjl.icheme.testworld.HydroCrackerUnit.*;

/**
 * U-500's flowsheet, on one hydrogen loop.
 *
 * <p>Both reactors' effluents meet ahead of one wash, one air cooler and one cold separator, whose gas goes through one absorber and one compressor back to both; the make-up enters at
 * that compressor's suction, behind the purge. The separator's oil goes through the low-pressure drum to T-501. T-501's bottoms are the second stage's feed: P-502 takes a set flow of
 * them through H-502 to R-502, and what R-502 does not turn leaves as the bleed.
 *
 * <p>The recycle is the flow that is set, not the bleed: with the bleed set and the side draws fixed, a stage that turns a little too little sends more oil round, which turns less of
 * each pass, and the recycle ran away to five times the feed. H-502 fires the oil, and the gas is warmed by the effluent alone: with no oil R-502 stands under its own temperature.
 */
final class HydroCrackerSheet {
    private HydroCrackerSheet() {}

    /** A treated oil's contents against the crude unit's product: R-502 turns nothing on oil that still holds its sulfur and nitrogen. */
    private static final Map<String, Double> TREATED_OIL = HydroUnitSheets.inOrder(Map.entry("sulfur", .005), Map.entry("nitrogen", .01), Map.entry("hindered_sulfur", 0.0), Map.entry("refractory_sulfur", 0.0));
    /**
     * The hydrogen a treated cut has taken up, kg/kg. An estimate without it takes that hydrogen from the loop's gas in the first pass, some 180 mol/s; the purge's 20 mol/s a pass then fill the loop
     * again, in steps so alike that the solver may read them as a gain without end.
     */
    private static final Map<String, Double> TAKEN = HydroUnitSheets.inOrder(Map.entry("crude_pc01", .0104), Map.entry("crude_pc02", .0104), Map.entry("crude_pc03", .0104), Map.entry("crude_pc04", .0104),
            Map.entry("crude_pc05", .0103), Map.entry("crude_pc06", .0067), Map.entry("crude_pc07", .0073), Map.entry("crude_pc08", .0095), Map.entry("crude_pc09", .0107));

    /**
     * The loops' first estimates, mol/s: the streams of the fresh sheet at its rest (2026-12-29). From poorer ones an early trial step of the solver leaves T-502 without a solution, and the loop then
     * comes to rest by plain passes, twice as many.
     */
    private static final Map<String, Double> SOUR_GAS = HydroUnitSheets.inOrder(Map.entry("Methane", 10.22), Map.entry("Ethane", 1.25), Map.entry("Propane", 2.087),
            Map.entry("Isobutane", 3.162), Map.entry("N-butane", 0.8842), Map.entry("N-pentane", 0.3661), Map.entry("crude_pc01", 0.9929), Map.entry("crude_pc02", 0.3048),
            Map.entry("crude_pc03", 0.06486), Map.entry("Nitrogen", 0.1031), Map.entry("Hydrogen", 2597.0), Map.entry("HydrogenSulfide", 7.497),
            Map.entry("CarbonMonoxide", 3.203), Map.entry("Ammonia", 0.04454), Map.entry("Water", 3.133));
    private static final Map<String, Double> TREATED_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 3.97), Map.entry("Ethane", 0.521),
            Map.entry("Propane", 0.8195), Map.entry("Isobutane", 1.196), Map.entry("N-butane", 0.351), Map.entry("N-pentane", 0.1937), Map.entry("crude_pc01", 0.4305),
            Map.entry("crude_pc02", 0.1843), Map.entry("crude_pc03", 0.08693), Map.entry("crude_pc04", 0.0645), Map.entry("crude_pc05", 0.1778),
            Map.entry("crude_pc06", 20.61), Map.entry("crude_pc07", 37.03), Map.entry("crude_pc08", 29.27), Map.entry("crude_pc09", 0.1731),
            Map.entry("Nitrogen", 0.04011), Map.entry("Hydrogen", 995.8), Map.entry("HydrogenSulfide", 11.38), Map.entry("CarbonMonoxide", 1.251),
            Map.entry("Ammonia", 1.392), Map.entry("Water", 1.841));
    private static final Map<String, Double> CRACKED_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 6.713), Map.entry("Ethane", 0.988),
            Map.entry("Propane", 2.564), Map.entry("Isobutane", 6.0), Map.entry("N-butane", 2.035), Map.entry("N-pentane", 1.798), Map.entry("crude_pc01", 8.811),
            Map.entry("crude_pc02", 12.08), Map.entry("crude_pc03", 12.46), Map.entry("crude_pc04", 11.99), Map.entry("crude_pc05", 10.71), Map.entry("crude_pc06", 11.28),
            Map.entry("crude_pc07", 33.05), Map.entry("crude_pc08", 55.45), Map.entry("crude_pc09", 0.1756), Map.entry("Nitrogen", 0.06475), Map.entry("Hydrogen", 1639.0),
            Map.entry("CarbonMonoxide", 2.019), Map.entry("Ammonia", 0.02457), Map.entry("Water", 2.166));
    private static final Map<String, Double> EFFLUENT_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 10.68), Map.entry("Ethane", 1.509),
            Map.entry("Propane", 3.383), Map.entry("Isobutane", 7.196), Map.entry("N-butane", 2.386), Map.entry("N-pentane", 1.991), Map.entry("crude_pc01", 9.242),
            Map.entry("crude_pc02", 12.26), Map.entry("crude_pc03", 12.54), Map.entry("crude_pc04", 12.05), Map.entry("crude_pc05", 10.89), Map.entry("crude_pc06", 31.89),
            Map.entry("crude_pc07", 70.08), Map.entry("crude_pc08", 84.72), Map.entry("crude_pc09", 0.3486), Map.entry("Nitrogen", 0.1048), Map.entry("Hydrogen", 2635.0),
            Map.entry("HydrogenSulfide", 11.4), Map.entry("CarbonMonoxide", 3.27), Map.entry("Ammonia", 1.417), Map.entry("Water", 164.0));
    private static final Map<String, Double> RECYCLE_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("crude_pc04", 0.001648), Map.entry("crude_pc05", 0.06278),
            Map.entry("crude_pc06", 3.854), Map.entry("crude_pc07", 35.91), Map.entry("crude_pc08", 79.83), Map.entry("crude_pc09", 0.3421));

    /** U-500 on {@code oil}, both catalysts {@code hours} process hours old, with {@code makeup} mol/s of make-up hydrogen. */
    static Flowsheet sheet(MaterialCatalog catalog, HydroUnitSheets.Oil oil, double hours, double makeup) {
        var s = new HydroUnitSheets.Sheet();
        boolean aged = hours > 0;
        double inlet = aged ? COKED_INLET : TREATER_INLET;
        var gas = SOUR_GAS;
        var treated = estimate(TREATED_NEAR_REST, aged ? 645 : 636.5, REACTOR_PRESSURE);
        var cracked = estimate(CRACKED_NEAR_REST, aged ? 676 : 655.6, REACTOR_PRESSURE);
        var both = estimate(EFFLUENT_NEAR_REST, 421.8, 133e5);

        // The treating stage.
        charge(s, oil, inlet);
        s.unit(FEED_EXCHANGER, "exchanger", 140, 70, HydroUnitSheets.exchanger(inlet - FEED_BELOW_INLET, 1e5, 2e5));
        s.unit(TREATER, TrickleBedUnit.TYPE, 400, 40, HydroUnitSheets.reactor(TREATER_DIAMETER, REACTOR_PRESSURE, TREATER_BEDS, TREATER_QUENCH_FLOWS, QUENCH_CAPACITY, hours));
        s.unit(TREAT_GAS_EXCHANGER, "exchanger", 240, 190, HydroUnitSheets.exchanger(TREATER_GAS_INLET, .5e5, .5e5));
        s.stream("feed 1", CHARGE_PUMP, "out", FEED_EXCHANGER, "tube_a");
        s.stream("feed 2", FEED_EXCHANGER, "tube_b", HEATER, "a");
        s.stream(CHARGE, HEATER, "b", TREATER, TrickleBedUnit.FEED);
        s.guess(TREATED, TREATER, TrickleBedUnit.EFFLUENT, FEED_EXCHANGER, "shell_a", treated);
        s.guess("treated 4", FEED_EXCHANGER, "shell_b", TREAT_GAS_EXCHANGER, "shell_a", treated);
        s.guess("treated 5", TREAT_GAS_EXCHANGER, "shell_b", EFFLUENT_MIXER, "in/1", treated);

        // The cracking stage, on T-501's bottoms.
        s.unit(OIL_PUMP, "pump", 1180, 700, HydroUnitSheets.outlet(CHARGE_PRESSURE));
        s.unit(GAS_HEATER, "fired_heater", 900, 440, HydroUnitSheets.heater(aged ? COKED_CRACKER_INLET : CRACKER_INLET, 2e5, 1e5));
        s.unit(CRACKER, TrickleBedUnit.TYPE, 700, 440, HydroUnitSheets.reactor(CRACKER_DIAMETER, REACTOR_PRESSURE, CRACKER_BEDS, CRACKER_QUENCH_FLOWS, QUENCH_CAPACITY, hours));
        s.unit(CRACKER_GAS_EXCHANGER, "exchanger", 660, 590, HydroUnitSheets.exchanger(aged ? COKED_CRACKER_GAS_INLET : CRACKER_GAS_INLET, .5e5, .5e5));
        s.unit(PRODUCT_EXCHANGER, "exchanger", 760, 620, HydroUnitSheets.exchanger(PRODUCT_PREHEAT, .5e5, .5e5));
        s.guess(RECYCLE_OIL, BOTTOMS_SPLIT, "out/recycle", OIL_PUMP, "in", estimate(RECYCLE_NEAR_REST, 587.5, 1.74e5));
        s.stream("recycle oil 2", OIL_PUMP, "out", GAS_HEATER, "a");
        s.stream(RECYCLE_CHARGE, GAS_HEATER, "b", CRACKER, TrickleBedUnit.FEED);
        s.guess(CRACKED, CRACKER, TrickleBedUnit.EFFLUENT, CRACKER_GAS_EXCHANGER, "shell_a", cracked);
        s.guess("cracked 2", CRACKER_GAS_EXCHANGER, "shell_b", PRODUCT_EXCHANGER, "shell_a", cracked);
        s.guess("cracked 3", PRODUCT_EXCHANGER, "shell_b", EFFLUENT_MIXER, "in/2", cracked);

        // Both effluents' way to the separator, and its gas's back.
        s.unit(EFFLUENT_MIXER, "mixer", 450, 190, "{\"inlets\":3}");
        s.unit(WASH_PUMP, "pump", 450, 110, HydroUnitSheets.outlet(WASH_PRESSURE));
        s.feed(WASH_WATER, WASH_PUMP, "in", new Flowsheet.Feed(SUPPLY_TEMPERATURE, SourWaterUnit.WASH_HEADER, Map.of("Water", WASH_FLOW), List.of()));
        s.stream(WASHED, WASH_PUMP, "out", EFFLUENT_MIXER, "in/3");
        s.unit(TREATER_COOLER, "cooler", 510, 180, HydroUnitSheets.cooler(SEPARATOR_TEMPERATURE, .5e5));
        s.unit(TREATER_SEPARATOR, "drum", 600, 180, HydroUnitSheets.drum(SEPARATOR_PRESSURE));
        s.guess(EFFLUENT, EFFLUENT_MIXER, "out", TREATER_COOLER, "a", both);
        s.guess("effluent 2", TREATER_COOLER, "b", TREATER_SEPARATOR, "in", both);
        s.stream(SOUR_WATER, TREATER_SEPARATOR, "water", null, null);
        ABSORBER.on(s, catalog, TREATER_SEPARATOR, SEPARATOR_TEMPERATURE, SEPARATOR_PRESSURE, PURGE_SPLIT, RECYCLE_FLOW, gas, 740, -190);
        s.unit(SUCTION_MIXER, "mixer", 800, 100, "{\"inlets\":2}");
        s.unit(TREATER_COMPRESSOR, "compressor", 740, 30, HydroUnitSheets.outlet(LOOP_PRESSURE));
        s.unit(GAS_SPLIT, "splitter", 560, 60, "{\"mode\":\"flows\",\"outlets\":[{\"id\":\"quench1\",\"flow\":" + TREATER_QUENCH_GAS + "},{\"id\":\"quench2\",\"flow\":" + CRACKER_QUENCH_GAS
                + "},{\"id\":\"top1\",\"flow\":" + TREATER_GAS + "},{\"id\":\"top2\"}]}");
        s.stream(RECYCLE, PURGE_SPLIT, "out/recycle", SUCTION_MIXER, "in/1");
        s.train(TRAIN, HydrogenUnit.makeup(makeup), SUCTION_MIXER, "in/2", 700, 330);
        s.stream(SUCTION_GAS, SUCTION_MIXER, "out", TREATER_COMPRESSOR, "in");
        s.stream(TREAT_GAS, TREATER_COMPRESSOR, "out", GAS_SPLIT, "in");
        s.stream(TREATER_QUENCH, GAS_SPLIT, "out/quench1", TREATER, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 1", GAS_SPLIT, "out/top1", TREAT_GAS_EXCHANGER, "tube_a");
        s.stream(TREATER_HYDROGEN, TREAT_GAS_EXCHANGER, "tube_b", TREATER, TrickleBedUnit.HYDROGEN);
        s.stream(CRACKER_QUENCH, GAS_SPLIT, "out/quench2", CRACKER, TrickleBedUnit.QUENCH);
        s.unit(CRACKER_GAS_VALVE, "valve", 610, 520, HydroUnitSheets.outlet(CRACKER_GAS_PRESSURE));
        s.stream("hydrogen 3", GAS_SPLIT, "out/top2", CRACKER_GAS_VALVE, "a");
        s.stream("hydrogen 5", CRACKER_GAS_VALVE, "b", CRACKER_GAS_EXCHANGER, "tube_a");
        s.stream(CRACKER_HYDROGEN, CRACKER_GAS_EXCHANGER, "tube_b", CRACKER, TrickleBedUnit.HYDROGEN);

        // The oil to T-501, and its bottoms' two ways.
        s.unit(TREATER_LETDOWN, "valve", 1000, 700, HydroUnitSheets.outlet(FLASH_PRESSURE));
        s.unit(FLASH_DRUM, "drum", 1070, 690, "{}");
        s.unit(COLUMN_HEATER, "fired_heater", 1160, 620, HydroUnitSheets.heater(COLUMN_INLET, 1.5e5, 1e5));
        s.unit(COLUMN, "column", 1290, 420, column(1));
        s.unit(BOTTOMS_SPLIT, "splitter", 1300, 620, HydroUnitSheets.flows("recycle", RECYCLE_OIL_FLOW, "bleed"));
        s.stream("separator oil 1", TREATER_SEPARATOR, "oil", TREATER_LETDOWN, "a");
        s.stream("flashing oil 1", TREATER_LETDOWN, "b", FLASH_DRUM, "in");
        s.stream(FLASH_GAS, FLASH_DRUM, "gas", null, null);
        s.stream(FLASH_WATER, FLASH_DRUM, "water", null, null);
        s.stream("product oil 1", FLASH_DRUM, "oil", PRODUCT_EXCHANGER, "tube_a");
        s.stream("product oil 2", PRODUCT_EXCHANGER, "tube_b", COLUMN_HEATER, "a");
        s.stream(COLUMN_FEED, COLUMN_HEATER, "b", COLUMN, ColumnUnit.FEED);
        s.stream(OFF_GAS, COLUMN, ColumnUnit.OVERHEAD, null, null);
        s.stream(NAPHTHA, COLUMN, ColumnUnit.DISTILLATE, null, null);
        s.stream(COLUMN_WATER, COLUMN, ColumnUnit.WATER, null, null);
        s.stream(JET, COLUMN, "draw/1", null, null);
        s.stream(DIESEL, COLUMN, "draw/2", null, null);
        s.stream(BOTTOMS, COLUMN, ColumnUnit.BOTTOMS, BOTTOMS_SPLIT, "in");
        s.stream(UNCONVERTED, BOTTOMS_SPLIT, "out/bleed", null, null);
        return s.build(catalog, HydroUnitSheets.library(catalog, TREATER_BEDS, CRACKER_BEDS), HydroUnitSheets.SLOW_LOOP, LoopAbsorber.kept(SIZED));
    }

    /** P-501 and H-501 alone on {@code oil}: what the heater fires while no hot effluent warms the feed. */
    static Flowsheet charge(MaterialCatalog catalog, HydroUnitSheets.Oil oil) {
        var s = new HydroUnitSheets.Sheet();
        charge(s, oil, TREATER_INLET);
        s.stream("feed 1", CHARGE_PUMP, "out", HEATER, "a");
        s.stream(CHARGE, HEATER, "b", null, null);
        return s.build(catalog, List.of());
    }

    private static void charge(HydroUnitSheets.Sheet s, HydroUnitSheets.Oil oil, double inlet) {
        s.feed(FEED, CHARGE_PUMP, "in", HydroUnitSheets.oil(oil, FEED_PRESSURE));
        s.unit(CHARGE_PUMP, "pump", 40, 70, HydroUnitSheets.outlet(CHARGE_PRESSURE));
        s.unit(HEATER, "fired_heater", 290, 40, HydroUnitSheets.heater(inlet, 2e5, 1e5));
    }

    /** T-501's settings at {@code share} of the sheet's side draws, its diameter still to size. */
    static String column(double share) {
        return "{\"assay\":\"\",\"stages\":" + TRAYS + ",\"feed_stage\":" + FEED_TRAY + ",\"top_pressure\":" + COLUMN_PRESSURE + ",\"stage_drop\":" + TRAY_DROP
                + ",\"diameter\":3.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":" + CONDENSER_TEMPERATURE + ",\"reflux\":" + REFLUX + ",\"reboiler_duty\":0,\"draws\":[{\"id\":\"1\",\"tray\":" + JET_TRAY
                + ",\"flow\":" + share * JET_FLOW + "},{\"id\":\"2\",\"tray\":" + DIESEL_TRAY + ",\"flow\":" + share * DIESEL_FLOW + "}],\"steam\":[{\"id\":\"1\",\"stage\":" + (TRAYS + 1) + ",\"flow\":"
                + STEAM_FLOW + ",\"temperature\":" + STEAM_TEMPERATURE + "}],\"pumparounds\":[]}";
    }

    /** A line's first estimate: {@code amounts}, mol/s, at K and Pa, its oil nearly clean. */
    private static Flowsheet.Feed estimate(Map<String, Double> amounts, double temperature, double pressure) {
        var taken = new LinkedHashMap<>(TAKEN);
        taken.keySet().retainAll(amounts.keySet());
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of(), new JsonObject(),
                new Flowsheet.Crude("treated oil", TREATED_OIL, new JsonObject(), Map.of(), Map.of("hydrogen_taken", taken)));
    }
}

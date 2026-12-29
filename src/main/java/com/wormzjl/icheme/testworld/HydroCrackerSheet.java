package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.List;
import java.util.Map;

import static com.wormzjl.icheme.testworld.HydroCrackerUnit.*;

/**
 * U-500 on one hydrogen loop, as {@code HYDROPROCESSING_REALISM_PLAN.md} 6.5 has it: what {@link HydroUnitSheets#cracker} becomes once it is sized. Nothing uses it yet;
 * its set points move to {@link HydroCrackerUnit} with its sizes, and the second loop's tags, streams and set points go.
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

    /** The joints: the effluents' and the wash water's, the make-up's, the gas's four ways, T-501's bottoms' two. */
    static final String EFFLUENT_MIXER = "M-501", SUCTION_MIXER = "M-502", GAS_SPLIT = "S-502", BOTTOMS_SPLIT = "S-503";
    /** The streams this form has and the two loops had not. */
    static final String EFFLUENT = "effluent 1", BOTTOMS = "bottoms 1", RECYCLE_OIL = "recycle oil 1", RECYCLE_CHARGE = "recycle oil 3";

    /** The loop, Pa: the separator, the absorber's top, which is the compressor's suction, its discharge; both reactors' outlets. */
    static final double SEPARATOR_PRESSURE = TREATER_SEPARATOR_PRESSURE, SUCTION_PRESSURE = ABSORBER.pressure(), LOOP_PRESSURE = 142e5, REACTOR_PRESSURE = 135e5;
    /** The make-up's compression, into the compressor's suction. */
    static final MakeupTrain TRAIN = MakeupTrain.of("K-503", "A-503", SUCTION_PRESSURE);
    /** What the compressor takes of the treated gas, and the gas's ways, mol/s: R-501's quench line and top, R-502's quench line; R-502's top takes the rest. */
    static final double RECYCLE_FLOW = 2600, TREATER_QUENCH_GAS = 250, TREATER_GAS = 850, CRACKER_QUENCH_GAS = 272;

    /** R-501's oil out of its heater, K, on fresh catalyst and at 1,000 h; its gas out of E-504. */
    static final double TREATER_INLET = 618.15, AGED_TREATER_INLET = 628.15, TREATER_GAS_INLET = 563.15;
    /** R-501's beds: the ordinary catalyst where the most sulfur is, the active one below, which takes the nitrogen R-502's zeolite cannot stand. Its quench valves' flows, kg/s. */
    static final double TREATER_DIAMETER = 3.5;
    static final List<HydroUnitSheets.Bed> TREATER_BEDS = List.of(new HydroUnitSheets.Bed(1.8, TrickleBedUnit.REFERENCE_CATALYST), new HydroUnitSheets.Bed(2, TrickleBedUnit.REFERENCE_CATALYST),
            new HydroUnitSheets.Bed(2, HydroCatalysts.NIMO), new HydroUnitSheets.Bed(6, HydroCatalysts.NIMO));
    static final List<Double> TREATER_QUENCH_FLOWS = List.of(.2, .15, .2);

    /**
     * The tops of the beds under each quench valve and the bottoms of the beds over them, K, on fresh catalyst, as the scratch run of realism plan 6.5 has them; R-502's on the smaller beds of that
     * run. To be read again from the thermowells of the sized unit.
     */
    static final List<Double> TREATER_INLETS = List.of(595.15, 597.15, 617.15), TREATER_OUTLETS = List.of(605.15, 608.15, 629.15), CRACKER_INLETS = List.of(656.15, 654.15, 656.15),
            CRACKER_OUTLETS = List.of(662.15, 661.15, 660.15);

    /** T-501's bottoms round R-502, mol/s: one and a half times the feed by mass. */
    static final double RECYCLE_OIL_FLOW = 120;
    /** The recycle oil out of H-502, K, on fresh catalyst and at 1,000 h; R-502's gas out of E-502, which the hotter effluent of old catalyst warms further. Together they come to the bed at 354 and 391 °C. */
    static final double CRACKER_INLET = 636.15, AGED_CRACKER_INLET = 688.15, CRACKER_GAS_INLET = 623.15, AGED_CRACKER_GAS_INLET = 648.15;
    /**
     * R-502's beds and quench. The catalyst is sized at 1,000 h: at a bed inlet of 398 °C it would turn what the draws take with a sixth of it gone, so it carries a fifth to spare
     * and runs at 391 °C.
     */
    static final double CRACKER_DIAMETER = 4;
    static final List<HydroUnitSheets.Bed> CRACKER_BEDS = List.of(new HydroUnitSheets.Bed(4, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(4.5, HydroCatalysts.NIW_Y),
            new HydroUnitSheets.Bed(5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(5, HydroCatalysts.NIW_Y));
    static final List<Double> CRACKER_QUENCH_FLOWS = List.of(.2, .2, .2);

    /** The wash water, mol/s: both effluents'. The product oil out of E-506 and T-501's feed out of H-503, K. */
    static final double WASH_WATER_FLOW = WASH_FLOW + WASH_FLOW_2, PRODUCT_PREHEAT = 533.15, COLUMN_INLET = 633.15;
    /** T-501's reflux ratio, side draws and stripping steam, mol/s: the draws take what both stages make, so the bleed is what is left. */
    static final double REFLUX = 4, JET_FLOW = 38, DIESEL_FLOW = 41.3, STEAM_FLOW = 100;

    /** The catalyst's contents of a treated oil against the crude unit's product: an estimate that starts R-502 on clean oil, for one that still holds its sulfur and nitrogen turns nothing. */
    private static final Flowsheet.Crude TREATED_OIL = new Flowsheet.Crude("treated oil", Map.of("sulfur", .005, "nitrogen", .01));

    /**
     * The loops' first estimates, mol/s: the streams of the fresh sheet at its rest (2026-12-29). From poorer ones an early trial step of the solver leaves T-502 without a solution, and the loop then
     * comes to rest by plain passes, twice as many.
     */
    private static final Map<String, Double> SOUR_GAS = HydroUnitSheets.inOrder(Map.entry("Methane", 7.512), Map.entry("Ethane", 0.953), Map.entry("Propane", 2.064),
            Map.entry("Isobutane", 3.236), Map.entry("N-butane", 0.8903), Map.entry("N-pentane", 0.3562), Map.entry("crude_pc01", 1.003), Map.entry("crude_pc02", 0.3081),
            Map.entry("crude_pc03", 0.06558), Map.entry("Nitrogen", 0.201), Map.entry("Hydrogen", 2600.0), Map.entry("HydrogenSulfide", 7.494), Map.entry("CarbonMonoxide", 5.77),
            Map.entry("Ammonia", 0.04442), Map.entry("Water", 3.128));
    private static final Map<String, Double> TREATED_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 2.942), Map.entry("Ethane", 0.4102), Map.entry("Propane", 0.8107),
            Map.entry("Isobutane", 1.221), Map.entry("N-butane", 0.3533), Map.entry("N-pentane", 0.1921), Map.entry("crude_pc01", 0.4361), Map.entry("crude_pc02", 0.1885),
            Map.entry("crude_pc03", 0.09001), Map.entry("crude_pc04", 0.06724), Map.entry("crude_pc05", 0.1804), Map.entry("crude_pc06", 20.61), Map.entry("crude_pc07", 37.03),
            Map.entry("crude_pc08", 29.27), Map.entry("crude_pc09", 0.173), Map.entry("Nitrogen", 0.07809), Map.entry("Hydrogen", 996.9), Map.entry("HydrogenSulfide", 11.39),
            Map.entry("CarbonMonoxide", 2.251), Map.entry("Ammonia", 1.393), Map.entry("Water", 1.836));
    private static final Map<String, Double> CRACKED_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 4.924), Map.entry("Ethane", 0.7409), Map.entry("Propane", 2.54),
            Map.entry("Isobutane", 6.155), Map.entry("N-butane", 2.054), Map.entry("N-pentane", 1.75), Map.entry("crude_pc01", 8.933), Map.entry("crude_pc02", 12.26),
            Map.entry("crude_pc03", 12.66), Map.entry("crude_pc04", 12.17), Map.entry("crude_pc05", 10.85), Map.entry("crude_pc06", 11.31), Map.entry("crude_pc07", 32.5),
            Map.entry("crude_pc08", 55.69), Map.entry("crude_pc09", 0.1793), Map.entry("Nitrogen", 0.1264), Map.entry("Hydrogen", 1642.0), Map.entry("CarbonMonoxide", 3.644),
            Map.entry("Ammonia", 0.02206), Map.entry("Water", 2.164));
    private static final Map<String, Double> EFFLUENT_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("Methane", 7.866), Map.entry("Ethane", 1.151), Map.entry("Propane", 3.351),
            Map.entry("Isobutane", 7.377), Map.entry("N-butane", 2.408), Map.entry("N-pentane", 1.942), Map.entry("crude_pc01", 9.369), Map.entry("crude_pc02", 12.45),
            Map.entry("crude_pc03", 12.75), Map.entry("crude_pc04", 12.23), Map.entry("crude_pc05", 11.03), Map.entry("crude_pc06", 31.92), Map.entry("crude_pc07", 69.53),
            Map.entry("crude_pc08", 84.95), Map.entry("crude_pc09", 0.3523), Map.entry("Nitrogen", 0.2045), Map.entry("Hydrogen", 2639.0), Map.entry("HydrogenSulfide", 11.4),
            Map.entry("CarbonMonoxide", 5.895), Map.entry("Ammonia", 1.415), Map.entry("Water", 164.0));
    private static final Map<String, Double> RECYCLE_NEAR_REST = HydroUnitSheets.inOrder(Map.entry("crude_pc04", 0.001769), Map.entry("crude_pc05", 0.06469),
            Map.entry("crude_pc06", 3.824), Map.entry("crude_pc07", 35.44), Map.entry("crude_pc08", 80.33), Map.entry("crude_pc09", 0.3461));

    /** U-500 on {@code oil}, both catalysts {@code hours} process hours old, with {@code makeup} mol/s of make-up hydrogen. */
    static Flowsheet sheet(MaterialCatalog catalog, HydroUnitSheets.Oil oil, double hours, double makeup) {
        var s = new HydroUnitSheets.Sheet();
        boolean aged = hours > 0;
        double inlet = aged ? AGED_TREATER_INLET : TREATER_INLET;
        var gas = SOUR_GAS;
        var treated = estimate(TREATED_NEAR_REST, aged ? 645 : 636.5, REACTOR_PRESSURE);
        var cracked = estimate(CRACKED_NEAR_REST, aged ? 672 : 645.5, REACTOR_PRESSURE);
        var both = estimate(EFFLUENT_NEAR_REST, 416.5, 133e5);

        // The treating stage.
        s.feed(FEED, CHARGE_PUMP, "in", HydroUnitSheets.oil(oil, FEED_PRESSURE));
        s.unit(CHARGE_PUMP, "pump", 40, 70, HydroUnitSheets.outlet(CHARGE_PRESSURE));
        s.unit(FEED_EXCHANGER, "exchanger", 140, 70, HydroUnitSheets.exchanger(inlet - 20, 1e5, 2e5));
        s.unit(HEATER, "fired_heater", 290, 40, HydroUnitSheets.heater(inlet, 2e5, 1e5));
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
        s.unit(GAS_HEATER, "fired_heater", 900, 440, HydroUnitSheets.heater(aged ? AGED_CRACKER_INLET : CRACKER_INLET, 2e5, 1e5));
        s.unit(CRACKER, TrickleBedUnit.TYPE, 700, 440, HydroUnitSheets.reactor(CRACKER_DIAMETER, REACTOR_PRESSURE, CRACKER_BEDS, CRACKER_QUENCH_FLOWS, QUENCH_CAPACITY, hours));
        s.unit(CRACKER_GAS_EXCHANGER, "exchanger", 660, 590, HydroUnitSheets.exchanger(aged ? AGED_CRACKER_GAS_INLET : CRACKER_GAS_INLET, .5e5, .5e5));
        s.unit(PRODUCT_EXCHANGER, "exchanger", 760, 620, HydroUnitSheets.exchanger(PRODUCT_PREHEAT, .5e5, .5e5));
        s.guess(RECYCLE_OIL, BOTTOMS_SPLIT, "out/recycle", OIL_PUMP, "in", estimate(RECYCLE_NEAR_REST, 589.5, 1.8e5));
        s.stream("recycle oil 2", OIL_PUMP, "out", GAS_HEATER, "a");
        s.stream(RECYCLE_CHARGE, GAS_HEATER, "b", CRACKER, TrickleBedUnit.FEED);
        s.guess(CRACKED, CRACKER, TrickleBedUnit.EFFLUENT, CRACKER_GAS_EXCHANGER, "shell_a", cracked);
        s.guess("cracked 2", CRACKER_GAS_EXCHANGER, "shell_b", PRODUCT_EXCHANGER, "shell_a", cracked);
        s.guess("cracked 3", PRODUCT_EXCHANGER, "shell_b", EFFLUENT_MIXER, "in/2", cracked);

        // Both effluents' way to the separator, and its gas's back.
        s.unit(EFFLUENT_MIXER, "mixer", 450, 190, "{\"inlets\":3}");
        s.unit(WASH_PUMP, "pump", 450, 110, HydroUnitSheets.outlet(WASH_PRESSURE));
        s.feed(WASH_WATER, WASH_PUMP, "in", new Flowsheet.Feed(SUPPLY_TEMPERATURE, SourWaterUnit.WASH_HEADER, Map.of("Water", WASH_WATER_FLOW), List.of()));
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
        s.stream("suction gas", SUCTION_MIXER, "out", TREATER_COMPRESSOR, "in");
        s.stream(TREAT_GAS, TREATER_COMPRESSOR, "out", GAS_SPLIT, "in");
        s.stream(TREATER_QUENCH, GAS_SPLIT, "out/quench1", TREATER, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 1", GAS_SPLIT, "out/top1", TREAT_GAS_EXCHANGER, "tube_a");
        s.stream(TREATER_HYDROGEN, TREAT_GAS_EXCHANGER, "tube_b", TREATER, TrickleBedUnit.HYDROGEN);
        s.stream(CRACKER_QUENCH, GAS_SPLIT, "out/quench2", CRACKER, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 3", GAS_SPLIT, "out/top2", CRACKER_GAS_EXCHANGER, "tube_a");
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
        return s.build(catalog, HydroUnitSheets.library(catalog, TREATER_BEDS, CRACKER_BEDS), HydroUnitSheets.SLOW_LOOP, SizingFacts.NONE);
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
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of(), new JsonObject(), TREATED_OIL);
    }
}

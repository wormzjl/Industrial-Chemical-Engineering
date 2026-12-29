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
    static final double RECYCLE_FLOW = 2600, TREATER_QUENCH_GAS = 442, TREATER_GAS = 850, CRACKER_QUENCH_GAS = 306;

    /** R-501's oil out of its heater, K, on fresh catalyst and at 1,000 h; its gas out of E-504. */
    static final double TREATER_INLET = 591.15, AGED_TREATER_INLET = 608.15, TREATER_GAS_INLET = 563.15;
    /** R-501's beds: the ordinary catalyst where the most sulfur is, the active one below, which takes the nitrogen R-502's zeolite cannot stand. Its quench valves' flows, kg/s. */
    static final double TREATER_DIAMETER = 3.5;
    static final List<HydroUnitSheets.Bed> TREATER_BEDS = List.of(new HydroUnitSheets.Bed(1.8, TrickleBedUnit.REFERENCE_CATALYST), new HydroUnitSheets.Bed(2, TrickleBedUnit.REFERENCE_CATALYST),
            new HydroUnitSheets.Bed(2, HydroCatalysts.NIMO), new HydroUnitSheets.Bed(6, HydroCatalysts.NIMO));
    static final List<Double> TREATER_QUENCH_FLOWS = List.of(.3, .35, .65);

    /**
     * The tops of the beds under each quench valve and the bottoms of the beds over them, K, on fresh catalyst, as the scratch run of realism plan 6.5 has them; R-502's on the smaller beds of that
     * run. To be read again from the thermowells of the sized unit.
     */
    static final List<Double> TREATER_INLETS = List.of(595.15, 597.15, 617.15), TREATER_OUTLETS = List.of(605.15, 608.15, 629.15), CRACKER_INLETS = List.of(656.15, 654.15, 656.15),
            CRACKER_OUTLETS = List.of(662.15, 661.15, 660.15);

    /** T-501's bottoms round R-502, mol/s: one and a half times the feed by mass. */
    static final double RECYCLE_OIL_FLOW = 120;
    /** The recycle oil out of H-502, K, on fresh catalyst and at 1,000 h; R-502's gas out of E-502. Together they come to the bed at some 386 and 396 °C. */
    static final double CRACKER_INLET = 669.15, AGED_CRACKER_INLET = 681.15, CRACKER_GAS_INLET = 633.15;
    /**
     * R-502's beds and quench. The catalyst is a hand estimate for the aged state: at 398 °C and 1,000 h 130 m³ turned 19 % a pass where 36 are asked, which a first-order rate reaches on 2.2 times
     * that, and a fifth to spare: 350 m³. The simulator's run on it is still to come.
     */
    static final double CRACKER_DIAMETER = 4.5;
    static final List<HydroUnitSheets.Bed> CRACKER_BEDS = List.of(new HydroUnitSheets.Bed(5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(5.5, HydroCatalysts.NIW_Y),
            new HydroUnitSheets.Bed(5.5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(6, HydroCatalysts.NIW_Y));
    static final List<Double> CRACKER_QUENCH_FLOWS = List.of(.25, .3, .35);

    /** The wash water, mol/s: both effluents'. The product oil out of E-506 and T-501's feed out of H-503, K. */
    static final double WASH_WATER_FLOW = WASH_FLOW + WASH_FLOW_2, PRODUCT_PREHEAT = 533.15, COLUMN_INLET = 633.15;
    /** T-501's reflux ratio, side draws and stripping steam, mol/s: the draws take what both stages make, so the bleed is what is left. */
    static final double REFLUX = 4, JET_FLOW = 38, DIESEL_FLOW = 42, STEAM_FLOW = 100;

    /** The catalyst's contents of a treated oil against the crude unit's product: an estimate that starts R-502 on clean oil, for one that still holds its sulfur and nitrogen turns nothing. */
    private static final Flowsheet.Crude TREATED_OIL = new Flowsheet.Crude("treated oil", Map.of("sulfur", .005, "nitrogen", .01));

    /** U-500 on {@code oil}, both catalysts {@code hours} process hours old, with {@code makeup} mol/s of make-up hydrogen. */
    static Flowsheet sheet(MaterialCatalog catalog, HydroUnitSheets.Oil oil, double hours, double makeup) {
        var s = new HydroUnitSheets.Sheet();
        boolean aged = hours > 0;
        double inlet = aged ? AGED_TREATER_INLET : TREATER_INLET;
        // The loop's gas and the oil round R-502, as they stand near their rest.
        var gas = scaled(LOOP_GAS, 3);
        var recycle = oil.times(1.5);
        var made = products(1.5 * .36 * 26.4);
        var cracked = estimate(oil.times(1.5 * .64), 650, REACTOR_PRESSURE, scaled(gas, .6), made, 0);
        var treated = estimate(oil, 655, REACTOR_PRESSURE, scaled(gas, .4), Map.of(), 0);
        var both = estimate(oil.times(1 + 1.5 * .64), 480, 133e5, gas, made, WASH_WATER_FLOW);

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
        s.unit(CRACKER_GAS_EXCHANGER, "exchanger", 660, 590, HydroUnitSheets.exchanger(CRACKER_GAS_INLET, .5e5, .5e5));
        s.unit(PRODUCT_EXCHANGER, "exchanger", 760, 620, HydroUnitSheets.exchanger(PRODUCT_PREHEAT, .5e5, .5e5));
        s.guess(RECYCLE_OIL, BOTTOMS_SPLIT, "out/recycle", OIL_PUMP, "in", new Flowsheet.Feed(589.15, 1.8e5, recycle.amounts(), List.of(), new JsonObject(), TREATED_OIL));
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

    private static Map<String, Double> scaled(Map<String, Double> amounts, double by) {
        var out = new LinkedHashMap<String, Double>();
        amounts.forEach((id, n) -> out.put(id, by * n));
        return out;
    }

    /** What {@code kilograms} per second of cracked oil are near their rest, mol/s: a first estimate, by mass shares over the cuts' molar masses in kg/mol. */
    private static Map<String, Double> products(double kilograms) {
        var out = new LinkedHashMap<String, Double>();
        out.put("Isobutane", .05 * kilograms / .0581);
        out.put("N-butane", .03 * kilograms / .0581);
        out.put("N-pentane", .06 * kilograms / .0721);
        out.put("crude_pc01", .13 * kilograms / .0811);
        out.put("crude_pc02", .15 * kilograms / .1055);
        out.put("crude_pc03", .18 * kilograms / .1316);
        out.put("crude_pc04", .2 * kilograms / .1617);
        out.put("crude_pc05", .2 * kilograms / .1971);
        return out;
    }

    /** An effluent's first estimate: {@code oil}, the loop's {@code gas}, the light oils {@code made} and {@code water}. */
    private static Flowsheet.Feed estimate(HydroUnitSheets.Oil oil, double temperature, double pressure, Map<String, Double> gas, Map<String, Double> made, double water) {
        var out = new LinkedHashMap<>(oil.amounts());
        gas.forEach((id, n) -> out.merge(id, n, Double::sum));
        made.forEach((id, n) -> out.merge(id, n, Double::sum));
        if (water > 0) out.merge("Water", water, Double::sum);
        return new Flowsheet.Feed(temperature, pressure, out, List.of(), new JsonObject(), TREATED_OIL);
    }
}

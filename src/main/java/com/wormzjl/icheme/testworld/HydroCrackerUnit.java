package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * U-500, the reaction test world's two-stage hydrocracker (batch 2026-12-23-test-world-hydroprocessing, P2b): its tags, streams, set
 * points and sizes, and its fractionator's rig options. 26.4 kg/s of vacuum gas oil loses its sulfur and nitrogen in R-501, whose
 * ammonia and hydrogen sulfide leave in D-502; the clean oil is cracked in R-502, on a gas loop of its own because ammonia slows
 * the cracking catalyst; T-501 parts naphtha, jet, diesel and unconverted oil. The flowsheet is {@link HydroUnitSheets#cracker}.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase}
 * the settled sheet. {@code HydroCrackerUnitTest} makes both again.
 */
public final class HydroCrackerUnit {
    private HydroCrackerUnit() {}

    /** The treating stage's tags. */
    public static final String CHARGE_PUMP = "P-501", FEED_EXCHANGER = "E-501", HEATER = "H-501", TREATER = "R-501", TREAT_GAS_EXCHANGER = "E-504", LETDOWN_EXCHANGER = "E-505",
            TREATER_COOLER = "A-501", TREATER_SEPARATOR = "D-501", PURIFIER = "X-501", TREATER_COMPRESSOR = "K-501", TREATER_LETDOWN = "V-501", GAS_DRUM = "D-502";
    /** The cracking stage's. */
    public static final String OIL_PUMP = "P-502", OIL_EXCHANGER = "E-503", CRACKER = "R-502", CRACKER_GAS_EXCHANGER = "E-502", PRODUCT_EXCHANGER = "E-506", CRACKER_COOLER = "A-502",
            CRACKER_SEPARATOR = "D-503", BLEED_VALVE = "V-503", CRACKER_COMPRESSOR = "K-502", GAS_HEATER = "H-502", CRACKER_LETDOWN = "V-502", FLASH_DRUM = "D-504", COLUMN_HEATER = "H-503",
            COLUMN = "T-501";
    /** The sheet's joints, which the plant pipes as tees; each bypassed exchanger's bypass leaves at one and comes back at another. */
    static final String WASH_MIXER = "M-501", SUCTION_MIXER = "M-502", FEED_BYPASS_MIXER = "M-503", WASH_MIXER_2 = "M-504", LETDOWN_BYPASS_MIXER = "M-505", OIL_BYPASS_MIXER = "M-506",
            MAKEUP_MIXER = "M-507", PURGE_SPLIT = "S-501", QUENCH_SPLIT = "S-502", FEED_BYPASS_SPLIT = "S-503", BLEED_SPLIT = "S-504", LETDOWN_BYPASS_SPLIT = "S-505", OIL_BYPASS_SPLIT = "S-506",
            QUENCH_SPLIT_2 = "S-507";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "GAS OIL FEED", WASH_WATER = "WASH WATER 1", WASH_WATER_2 = "WASH WATER 2", MAKEUP = "MAKE-UP HYDROGEN", PURGE = "PURGE GAS", PURIFIER_OFF_GAS = "PURIFIER OFF GAS", SOUR_WATER = "SOUR WATER 1",
            SOUR_WATER_2 = "SOUR WATER 2", DRUM_GAS = "SOUR FLASH GAS", FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS", NAPHTHA = "NAPHTHA", COLUMN_WATER = "COLUMN WATER", JET = "JET FUEL",
            DIESEL = "DIESEL", UNCONVERTED = "UNCONVERTED OIL";
    /** The water outlets that stay dry at the set points. */
    static final String DRUM_WATER = "GAS DRUM WATER", FLASH_WATER = "FLASH WATER";
    /** R-501's nozzles. */
    public static final String CHARGE = "charge", TREATER_HYDROGEN = "hydrogen 2", TREATER_QUENCH = "quench 1", TREATED = "treated 1";
    /** R-502's. */
    public static final String CLEAN_CHARGE = "clean oil 3", CRACKER_HYDROGEN = "hydrogen 5", CRACKER_QUENCH = "quench 2", CRACKED = "cracked 1";
    /** D-501's gas at the purifier and the purified gas out of it, K-502's suction, each stage's whole gas, the cracking loop's bleed, D-502's feed, the oil out of it, the column's feed. */
    public static final String PURIFIER_FEED = "purifier feed", RECYCLE = "recycle 1", RECYCLE_2 = "recycle 2", TREAT_GAS = "treat gas 1", TREAT_GAS_2 = "treat gas 2", BLEED = "bleed 1", DRUM_FEED = "flashing oil 2", CLEAN_OIL = "clean oil 1",
            COLUMN_FEED = "column feed";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The feed at the unit's edge; the charge pump's discharge, over the exchanger, the heater's coils and R-501. */
    public static final double FEED_PRESSURE = 1.5e5, CHARGE_PRESSURE = 145e5;
    /** The oil out of the feed-effluent exchanger, which its bypass holds: the heater always has 20 K to add. */
    public static final double FEED_PREHEAT = 563.15;
    /** The catalyst hours the aged case runs at, both reactors' temperatures raised: at those temperatures a year asks E-502, E-503 and E-506 one shell larger. */
    public static final double COKED_HOURS = 7000;
    /** The oil out of the heater: on fresh catalyst, and after {@link #COKED_HOURS}. */
    public static final double TREATER_INLET = 583.15, COKED_INLET = 614.15;
    /** R-501: its diameter, its beds from the top, its outlet's pressure; the quench under each bed but the last; its valves' capacity; the share of the treat gas its line takes. */
    public static final double TREATER_DIAMETER = 3.5, TREATER_PRESSURE = 135e5;
    public static final List<HydroUnitSheets.Bed> TREATER_BEDS = List.of(new HydroUnitSheets.Bed(1, HydroCatalysts.NIMO), new HydroUnitSheets.Bed(2, HydroCatalysts.NIMO),
            new HydroUnitSheets.Bed(4, HydroCatalysts.NIMO), new HydroUnitSheets.Bed(7, HydroCatalysts.NIMO));
    public static final List<Double> TREATER_QUENCH_FLOWS = List.of(.22, .36, .36);
    public static final double QUENCH_CAPACITY = 3, TREATER_QUENCH_SHARE = .55;
    /** R-501's hydrogen out of its exchanger. */
    public static final double TREATER_HYDROGEN_PREHEAT = 573.15;
    /** The cold separators' temperature; D-501, which the purge valve holds; the wash water ahead of its cooler. */
    public static final double SEPARATOR_TEMPERATURE = 318.15, TREATER_SEPARATOR_PRESSURE = 131e5, WASH_PRESSURE = 133e5, WASH_FLOW = 100;
    /** The purifier: its product's set pressure, over its drop and its feed line's under D-501, where the cracking loop's bleed joins; the gas that gives {@link #RECYCLE_FLOW}. */
    public static final double PURIFIER_PRESSURE = 130e5, PURIFIER_FLOW = 1020;
    /** The treating loop: the compressor's discharge, and what it takes of the purifier's product. */
    public static final double TREATER_LOOP_PRESSURE = 142e5, RECYCLE_FLOW = 1000;
    /** D-502's pressure and its feed's temperature, which the letdown exchanger's bypass holds: ammonia and hydrogen sulfide leave the oil here. */
    public static final double GAS_DRUM_PRESSURE = 2e5, GAS_DRUM_TEMPERATURE = 523.15;
    /** The valve ahead of the letdown exchanger, over its tubes and D-502. */
    public static final double LETDOWN_PRESSURE = 2.2e5;
    /** The clean oil to R-502: its pump's discharge, and its temperature, which the exchanger's bypass holds. */
    public static final double OIL_PRESSURE = 155e5, OIL_INLET = 613.15;
    /** R-502, as R-501's. */
    public static final double CRACKER_DIAMETER = 3, CRACKER_PRESSURE = 145e5;
    public static final List<HydroUnitSheets.Bed> CRACKER_BEDS = List.of(new HydroUnitSheets.Bed(2.5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(2.5, HydroCatalysts.NIW_Y),
            new HydroUnitSheets.Bed(2.5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(2.5, HydroCatalysts.NIW_Y));
    public static final List<Double> CRACKER_QUENCH_FLOWS = List.of(.15, .15, .15);
    public static final double CRACKER_QUENCH_SHARE = .12;
    /** R-502's hydrogen out of its exchanger, and out of its heater on fresh and on aged catalyst: the bed takes its temperature from
     * both streams. With no oil it takes the gas's, so H-502's fuel must shut when the oil stops. */
    public static final double CRACKER_HYDROGEN_PREHEAT = 573.15, CRACKER_HYDROGEN_INLET = 733.15, COKED_HYDROGEN_INLET = 753.15;
    /** D-503, which the bleed to the treating loop holds; the wash water ahead of its cooler. */
    public static final double CRACKER_SEPARATOR_PRESSURE = 142e5, WASH_PRESSURE_2 = 143.5e5, WASH_FLOW_2 = 60;
    /** The cracking loop: the compressor's discharge and set flow, the make-up on fresh and on aged catalyst; the water's and the make-up's temperature. */
    public static final double CRACKER_LOOP_PRESSURE = 152e5, RECYCLE_FLOW_2 = 1550, MAKEUP_FLOW = 334.89, COKED_MAKEUP_FLOW = 281.56, SUPPLY_TEMPERATURE = 313.15;
    /** The low-pressure drum; the column's feed out of the product exchanger and out of the heater. */
    public static final double FLASH_PRESSURE = 8e5, PRODUCT_PREHEAT = 473.15, COLUMN_INLET = 621.15;
    /** The column: its trays, its feed's from the top, its top's pressure, a tray's drop; its condenser, organic reflux ratio, side draws and stripping steam under the last tray. */
    public static final int TRAYS = 30, FEED_TRAY = 26, JET_TRAY = 10, DIESEL_TRAY = 18;
    public static final double COLUMN_PRESSURE = 1.6e5, TRAY_DROP = 700, CONDENSER_TEMPERATURE = 313.15, REFLUX = 3, JET_FLOW = 22, DIESEL_FLOW = 22, STEAM_FLOW = 50, STEAM_TEMPERATURE = 573.15;
    /** The share of the effluent the sheet sends round each bypassed exchanger. */
    public static final double FEED_BYPASS_SHARE = .6, LETDOWN_BYPASS_SHARE = .3, OIL_BYPASS_SHARE = .3;

    // -- sizes, as Size all gives them --
    /**
     * U-500's sizes: what the simulator's Size all gave on 2026-12-24 (main 0.44.9), each item the larger of the fresh and the 7,000 h case.
     * H-501 and H-502 fire most on the old catalyst, H-503 on fresh catalyst; the cold start asks less of H-501.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), new HydroUnit.Column(3.5, 596.4, columnFeed(), 0.4), fresh(), coked());

    /** What the bypass valves of E-501, E-505 and E-503 pass to hold the feed, D-502 and the oil to R-502 at their temperatures. */
    public static final Map<String, HydroUnit.Bypass> BYPASSES = Collections.unmodifiableMap(bypasses());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.15));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 4.0, 8));
        out.put(TREATER, new ReactorSizing.Size(treater()));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 3));
        out.put(TREAT_GAS_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 6));
        out.put(LETDOWN_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 5));
        out.put(TREATER_COOLER, new AirCoolerSizing.Size(3.0, 6, new ProcessUnit.Bank(5, 2), 1));
        out.put(TREATER_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(PURIFIER, new AdsorberSizing.Size(1.8, 2));
        out.put(TREATER_COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.25, 2));
        out.put(TREATER_LETDOWN, new ValveSizing.Size(0.15));
        out.put(GAS_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, false));
        out.put(OIL_PUMP, new PumpSizing.Size(0.125));
        out.put(CRACKER, new ReactorSizing.Size(cracker()));
        out.put(OIL_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 7, ExchangerType.CROSSFLOW));
        out.put(CRACKER_GAS_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.5, 10));
        out.put(PRODUCT_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 7, ExchangerType.CROSSFLOW));
        out.put(CRACKER_COOLER, new AirCoolerSizing.Size(2.5, 5, new ProcessUnit.Bank(6, 3), 1));
        out.put(CRACKER_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, true));
        out.put(BLEED_VALVE, new ValveSizing.Size(0.1));
        out.put(CRACKER_COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.15, 6));
        out.put(GAS_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 5.5, 11));
        out.put(CRACKER_LETDOWN, new ValveSizing.Size(0.15));
        out.put(FLASH_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, false));
        out.put(COLUMN_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 6.5, 13));
        out.put(SheetSizing.member(COLUMN, "condenser"), new ExchangerSizing.Size(false, 1, 1.25, 4, ExchangerType.CROSSFLOW));
        out.put(SheetSizing.member(COLUMN, "receiver"), new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, true));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new PumpSizing.Size(0.125));
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(134.359, 1880.96));
        out.put(OIL_PUMP, new HydroUnit.Pump(132.432, 1998.69));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new HydroUnit.Pump(106.179, 38.3967));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(3784980.0, 0.075));
        out.put(GAS_HEATER, new HydroUnit.Fire(8763040.0, 0.1));
        out.put(COLUMN_HEATER, new HydroUnit.Fire(1.22888e7, 0.1));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, new LineSizing.Size(0.2, 1));
        out.put("feed 1", new LineSizing.Size(0.15, 1));
        out.put("feed 2", new LineSizing.Size(0.15, 1));
        out.put(CHARGE, new LineSizing.Size(0.15, 1));
        out.put(TREATED, new LineSizing.Size(0.25, 1));
        out.put("treated bypass 1", new LineSizing.Size(0.2, 1));
        out.put("treated 2", new LineSizing.Size(0.15, 1));
        out.put("treated 3", new LineSizing.Size(0.15, 1));
        out.put("treated 4", new LineSizing.Size(0.25, 1));
        out.put("treated 5", new LineSizing.Size(0.25, 1));
        out.put("treated bypass 2", new LineSizing.Size(0.15, 1));
        out.put("treated 6", new LineSizing.Size(0.2, 1));
        out.put("treated 7", new LineSizing.Size(0.2, 1));
        out.put("treated 8", new LineSizing.Size(0.25, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.05, 1));
        out.put("treated 9", new LineSizing.Size(0.25, 1));
        out.put("treated 10", new LineSizing.Size(0.2, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put("separator gas 1", new LineSizing.Size(0.15, 1));
        out.put(PURGE, new LineSizing.Size(0.05, 1));
        out.put(PURIFIER_FEED, new LineSizing.Size(0.15, 1));
        out.put(PURIFIER_OFF_GAS, new LineSizing.Size(0.1, 1));
        out.put(RECYCLE, new LineSizing.Size(0.15, 1));
        out.put("suction gas", new LineSizing.Size(0.2, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.2, 1));
        out.put(TREATER_QUENCH, new LineSizing.Size(0.15, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(TREATER_HYDROGEN, new LineSizing.Size(0.15, 1));
        out.put("separator oil 1", new LineSizing.Size(0.15, 1));
        out.put("flashing oil 1", new LineSizing.Size(0.2, 1));
        out.put(DRUM_FEED, new LineSizing.Size(0.25, 1));
        out.put(DRUM_GAS, new LineSizing.Size(0.15, 1));
        out.put(CLEAN_OIL, new LineSizing.Size(0.25, 1));
        out.put("clean oil 2", new LineSizing.Size(0.15, 1));
        out.put(CLEAN_CHARGE, new LineSizing.Size(0.15, 1));
        out.put(CRACKED, new LineSizing.Size(0.3, 1));
        out.put("cracked bypass", new LineSizing.Size(0.15, 1));
        out.put("cracked 2", new LineSizing.Size(0.25, 1));
        out.put("cracked 3", new LineSizing.Size(0.25, 1));
        out.put("cracked 4", new LineSizing.Size(0.3, 1));
        out.put("cracked 5", new LineSizing.Size(0.25, 1));
        out.put("cracked 6", new LineSizing.Size(0.25, 1));
        out.put(WASH_WATER_2, new LineSizing.Size(0.05, 1));
        out.put("cracked 7", new LineSizing.Size(0.25, 1));
        out.put("cracked 8", new LineSizing.Size(0.25, 1));
        out.put(SOUR_WATER_2, new LineSizing.Size(0.05, 1));
        out.put("separator gas 2", new LineSizing.Size(0.2, 1));
        out.put(RECYCLE_2, new LineSizing.Size(0.2, 1));
        out.put(BLEED, new LineSizing.Size(0.1, 1));
        out.put("bleed 2", new LineSizing.Size(0.1, 1));
        out.put("recycle 3", new LineSizing.Size(0.2, 1));
        out.put(MAKEUP, new LineSizing.Size(0.1, 1));
        out.put(TREAT_GAS_2, new LineSizing.Size(0.2, 1));
        out.put(CRACKER_QUENCH, new LineSizing.Size(0.1, 1));
        out.put("hydrogen 3", new LineSizing.Size(0.2, 1));
        out.put("hydrogen 4", new LineSizing.Size(0.2, 1));
        out.put(CRACKER_HYDROGEN, new LineSizing.Size(0.25, 1));
        out.put("separator oil 2", new LineSizing.Size(0.15, 1));
        out.put("flashing oil 3", new LineSizing.Size(0.2, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.075, 1));
        out.put("product oil 1", new LineSizing.Size(0.15, 1));
        out.put("product oil 2", new LineSizing.Size(0.1, 2));
        out.put(COLUMN_FEED, new LineSizing.Size(0.25, 1));
        out.put(OFF_GAS, new LineSizing.Size(0.075, 1));
        out.put(NAPHTHA, new LineSizing.Size(0.075, 1));
        out.put(COLUMN_WATER, new LineSizing.Size(0.05, 1));
        out.put(JET, new LineSizing.Size(0.15, 1));
        out.put(DIESEL, new LineSizing.Size(0.15, 1));
        out.put(UNCONVERTED, new LineSizing.Size(0.2, 1));
        out.put(SheetSizing.member(COLUMN, "overhead"), new LineSizing.Size(0.45, 1));
        out.put(SheetSizing.member(COLUMN, "receiver out"), new LineSizing.Size(0.2, 1));
        out.put(SheetSizing.member(COLUMN, "pump out"), new LineSizing.Size(0.15, 1));
        out.put(SheetSizing.member(COLUMN, "reflux"), new LineSizing.Size(0.15, 1));
        return out;
    }

    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Propane", 7.42609e-14);
        out.put("Isobutane", 5.60236e-13);
        out.put("N-butane", 7.24464);
        out.put("Isopentane", 2.68655e-11);
        out.put("N-pentane", 1.45956);
        out.put("crude_pc01", 8.94835);
        out.put("crude_pc02", 13.2629);
        out.put("crude_pc03", 13.8105);
        out.put("crude_pc04", 13.0976);
        out.put("crude_pc05", 10.7979);
        out.put("crude_pc06", 22.8788);
        out.put("crude_pc07", 26.9272);
        out.put("crude_pc08", 11.8803);
        out.put("crude_pc09", 0.0228797);
        out.put("crude_pc10", 3.60699e-8);
        out.put("Hydrogen", 1.11933);
        out.put("HydrogenSulfide", 0.0799244);
        out.put("Ammonia", 0.000600718);
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.81051, 318.225, 1.31e7, 2.30693e-17));
        out.put(PURGE, new HydroUnit.Product(0.0235318, 318.225, 1.31e7, 5.13074e-13));
        out.put(PURIFIER_OFF_GAS, new HydroUnit.Product(0.35401, 318.927, 500000.0, 3.43426e-12));
        out.put(DRUM_GAS, new HydroUnit.Product(0.427891, 523.098, 200000.0, 1.38851e-9));
        out.put(SOUR_WATER_2, new HydroUnit.Product(1.0711, 318.202, 1.42e7, 5.94387e-15));
        out.put(FLASH_GAS, new HydroUnit.Product(0.109031, 325.43, 800000.0, 6.57983e-10));
        out.put(OFF_GAS, new HydroUnit.Product(0.0637384, 313.15, 160000.0, 9.35121e-10));
        out.put(NAPHTHA, new HydroUnit.Product(4.9137, 313.15, 160000.0, 3.38597e-9));
        out.put(COLUMN_WATER, new HydroUnit.Product(0.901692, 313.15, 160000.0, 0));
        out.put(JET, new HydroUnit.Product(4.10606, 504.542, 164903.0, 2.69893e-9));
        out.put(DIESEL, new HydroUnit.Product(5.27396, 564.261, 168783.1, 8.8375e-10));
        out.put(UNCONVERTED, new HydroUnit.Product(11.7982, 551.681, 173986.2, 7.71586e-10));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.81032, 318.225, 1.31e7, 8.15189e-17));
        out.put(PURGE, new HydroUnit.Product(0.0202613, 318.225, 1.31e7, 1.81911e-12));
        out.put(PURIFIER_OFF_GAS, new HydroUnit.Product(0.346587, 318.94, 500000.0, 1.23992e-11));
        out.put(DRUM_GAS, new HydroUnit.Product(0.406737, 523.1, 200000.0, 5.20403e-9));
        out.put(SOUR_WATER_2, new HydroUnit.Product(1.07168, 318.2, 1.42e7, 2.34746e-14));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0719513, 325.513, 800000.0, 3.32437e-9));
        out.put(OFF_GAS, new HydroUnit.Product(0.043002, 313.15, 160000.0, 5.91934e-9));
        out.put(NAPHTHA, new HydroUnit.Product(3.19795, 313.15, 160000.0, 2.24778e-8));
        out.put(COLUMN_WATER, new HydroUnit.Product(0.902036, 313.15, 160000.0, 0));
        out.put(JET, new HydroUnit.Product(4.94449, 543.683, 164558.0, 9.19963e-9));
        out.put(DIESEL, new HydroUnit.Product(5.99299, 585.979, 168138.0, 4.34869e-9));
        out.put(UNCONVERTED, new HydroUnit.Product(11.9379, 559.755, 172784.1, 1.42973e-8));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(FEED_PREHEAT, 0.833, 0.823, 0.853, 0.848));
        out.put(LETDOWN_EXCHANGER, new HydroUnit.Bypass(GAS_DRUM_TEMPERATURE, 0.52, 0.427, 0.554, 0.493));
        out.put(OIL_EXCHANGER, new HydroUnit.Bypass(OIL_INLET, 0.624, 0.522, 0.602, 0.483));
        return out;
    }

    /** The settled sheet with its sizes and results, fresh catalyst: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u500.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }

    /** T-501's design on {@code s}: the sheet's column at {@link HydroUnit#DESIGN_MARGIN} times its feed, side draws and stripping steam, at the sized diameter. */
    public static V3ColumnInput column(MaterialCatalog catalog, HydroUnit.Sized s) {
        return HydroUnit.design(catalog, s, HydroUnitSheets.column(HydroUnit.DESIGN_MARGIN), new V3SteamFeedSpec(TRAYS + 1, HydroUnit.DESIGN_MARGIN * STEAM_FLOW, STEAM_TEMPERATURE));
    }

    /** T-501's rig on {@code s}, laid as {@link HydroUnit#options(MaterialCatalog, HydroUnit.Sized)} lays T-301's, its feed from H-503. */
    public static CrudeUnitPlant.Options options(MaterialCatalog catalog, HydroUnit.Sized s) {
        return HydroUnit.options(new HydroUnit.Tower(COLUMN, column(catalog, s), COLUMN_FEED, Map.of("offgas", OFF_GAS, "distillate", NAPHTHA, "water", COLUMN_WATER, "draw1", JET, "draw2", DIESEL,
                CrudeUnitPlant.BOTTOMS, UNCONVERTED)), s);
    }

    /** R-501 as it is ordered, its catalyst not loaded. */
    public static ReactorDesign treater() {
        return HydroUnitSheets.reactor(TREATER_DIAMETER, TREATER_PRESSURE, TREATER_BEDS, TREATER_QUENCH_FLOWS, QUENCH_CAPACITY, HydroCatalysts::design);
    }

    /** R-502 as it is ordered, its catalyst not loaded. */
    public static ReactorDesign cracker() {
        return HydroUnitSheets.reactor(CRACKER_DIAMETER, CRACKER_PRESSURE, CRACKER_BEDS, CRACKER_QUENCH_FLOWS, QUENCH_CAPACITY, HydroCatalysts::design);
    }
}

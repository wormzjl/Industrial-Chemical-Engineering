package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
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
            TREATER_COOLER = "A-501", TREATER_SEPARATOR = "D-501", TREATER_COMPRESSOR = "K-501", TREATER_LETDOWN = "V-501", GAS_DRUM = "D-502", WASH_PUMP = "P-503";
    /** The cracking stage's. */
    public static final String OIL_PUMP = "P-502", OIL_EXCHANGER = "E-503", CRACKER = "R-502", CRACKER_GAS_EXCHANGER = "E-502", PRODUCT_EXCHANGER = "E-506", CRACKER_COOLER = "A-502",
            CRACKER_SEPARATOR = "D-503", BLEED_VALVE = "V-503", CRACKER_COMPRESSOR = "K-502", GAS_HEATER = "H-502", CRACKER_LETDOWN = "V-502", FLASH_DRUM = "D-504", COLUMN_HEATER = "H-503",
            COLUMN = "T-501", WASH_PUMP_2 = "P-504";
    /** The sheet's joints, which the plant pipes as tees; each bypassed exchanger's bypass leaves at one and comes back at another. */
    static final String WASH_MIXER = "M-501", SUCTION_MIXER = "M-502", FEED_BYPASS_MIXER = "M-503", WASH_MIXER_2 = "M-504", LETDOWN_BYPASS_MIXER = "M-505", OIL_BYPASS_MIXER = "M-506",
            MAKEUP_MIXER = "M-507", PURGE_SPLIT = "S-501", QUENCH_SPLIT = "S-502", FEED_BYPASS_SPLIT = "S-503", BLEED_SPLIT = "S-504", LETDOWN_BYPASS_SPLIT = "S-505", OIL_BYPASS_SPLIT = "S-506",
            QUENCH_SPLIT_2 = "S-507";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "GAS OIL FEED", WASH_WATER = "WASH WATER 1", WASH_WATER_2 = "WASH WATER 2", MAKEUP = "MAKE-UP HYDROGEN", SOUR_WATER = "SOUR WATER 1",
            SOUR_WATER_2 = "SOUR WATER 2", DRUM_GAS = "SOUR FLASH GAS", FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS", NAPHTHA = "NAPHTHA", COLUMN_WATER = "COLUMN WATER", JET = "JET FUEL",
            DIESEL = "DIESEL", UNCONVERTED = "UNCONVERTED OIL";
    /** The water outlets that stay dry at the set points. */
    static final String DRUM_WATER = "GAS DRUM WATER", FLASH_WATER = "FLASH WATER";
    /** The two wash waters behind their pumps. */
    static final String WASHED = "wash 1", WASHED_2 = "wash 2";
    /** R-501's nozzles. */
    public static final String CHARGE = "charge", TREATER_HYDROGEN = "hydrogen 2", TREATER_QUENCH = "quench 1", TREATED = "treated 1";
    /** R-502's. */
    public static final String CLEAN_CHARGE = "clean oil 3", CRACKER_HYDROGEN = "hydrogen 5", CRACKER_QUENCH = "quench 2", CRACKED = "cracked 1";
    /** The treated gas at K-501, K-502's suction, each stage's whole gas, the cracking loop's bleed, D-502's feed, the oil out of it, the column's feed. */
    public static final String RECYCLE = "recycle 1", RECYCLE_2 = "recycle 2", TREAT_GAS = "treat gas 1", TREAT_GAS_2 = "treat gas 2", BLEED = "bleed 1", DRUM_FEED = "flashing oil 2", CLEAN_OIL = "clean oil 1",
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
    /**
     * The absorber behind D-501, under it by its trays: it sets the pressure of the treating loop's gas in the plant, 130.5 bar. In the plant the cracking loop's bleed joins
     * ahead of it and passes it; on the sheet the bleed goes to the compressor.
     */
    public static final LoopAbsorber ABSORBER = new LoopAbsorber("T-502", "U-500", 1.5, 130.4e5, 15);
    /** The treating loop: the compressor's discharge, and what it takes of the treated gas. */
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
    public static final double CRACKER_HYDROGEN_PREHEAT = 573.15, CRACKER_HYDROGEN_INLET = 678.15, COKED_HYDROGEN_INLET = 703.15;
    /** D-503, which the bleed to the treating loop holds; the wash water ahead of its cooler. */
    public static final double CRACKER_SEPARATOR_PRESSURE = 142e5, WASH_PRESSURE_2 = 143.5e5, WASH_FLOW_2 = 60;
    /** The cracking loop: the compressor's discharge and set flow, the make-up on fresh and on aged catalyst; the water's and the make-up's temperature. */
    public static final double CRACKER_LOOP_PRESSURE = 152e5, RECYCLE_FLOW_2 = 1550, MAKEUP_FLOW = 333.4, COKED_MAKEUP_FLOW = 279.5, SUPPLY_TEMPERATURE = 313.15;
    /** The make-up's compression from U-800's header, into the recycle compressor's discharge. */
    public static final MakeupTrain TRAIN = MakeupTrain.of("K-503", "A-503", CRACKER_LOOP_PRESSURE);
    /** The two separators' gas near its rest, mol/s: the sheet's first estimates. */
    static final Map<String, Double> LOOP_GAS = HydroUnitSheets.inOrder(Map.entry("Hydrogen", 981.0), Map.entry("HydrogenSulfide", 7.5), Map.entry("Methane", 17.7), Map.entry("Ethane", 2.3), Map.entry("Propane", 1.0),
            Map.entry("Isobutane", .5), Map.entry("CarbonMonoxide", 5.93), Map.entry("Nitrogen", .205)),
            LOOP_GAS_2 = HydroUnitSheets.inOrder(Map.entry("Hydrogen", 1744.6), Map.entry("HydrogenSulfide", .37), Map.entry("Methane", .62), Map.entry("Ethane", .2), Map.entry("Propane", 2.8), Map.entry("Isobutane", 5.2), Map.entry("N-butane", 1.4),
                    Map.entry("CarbonMonoxide", 1.61));
    /** The low-pressure drum; the column's feed out of the product exchanger and out of the heater. */
    public static final double FLASH_PRESSURE = 8e5, PRODUCT_PREHEAT = 473.15, COLUMN_INLET = 619.15;
    /** The column: its trays, its feed's from the top, its top's pressure, a tray's drop; its condenser, organic reflux ratio, side draws and stripping steam under the last tray. */
    public static final int TRAYS = 30, FEED_TRAY = 26, JET_TRAY = 10, DIESEL_TRAY = 18;
    public static final double COLUMN_PRESSURE = 1.6e5, TRAY_DROP = 700, CONDENSER_TEMPERATURE = 313.15, REFLUX = 3, JET_FLOW = 22, DIESEL_FLOW = 22, STEAM_FLOW = 50, STEAM_TEMPERATURE = 573.15;
    /** The share of the effluent the sheet sends round each bypassed exchanger. */
    public static final double FEED_BYPASS_SHARE = .6, LETDOWN_BYPASS_SHARE = .3, OIL_BYPASS_SHARE = .3;

    // -- sizes, as Size all gives them --
    /**
     * U-500's sizes: what the simulator's Size all gave on 2026-12-26 (with hydrogen sulfide's ionisation), each item the larger of the fresh and the 7,000 h case.
     * H-501 and H-502 fire most on the old catalyst, H-503 on fresh catalyst; the cold start asks less of H-501.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), new HydroUnit.Column(4.0, 594.51, columnFeed(), 0.4), fresh(), coked());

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
        out.put(TREATER_COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.25, 2));
        out.put(TREATER_LETDOWN, new ValveSizing.Size(0.15));
        out.put(GAS_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, false));
        out.put(OIL_PUMP, new PumpSizing.Size(0.125));
        out.put(CRACKER, new ReactorSizing.Size(cracker()));
        out.put(OIL_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 5));
        out.put(CRACKER_GAS_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.75, 9));
        out.put(PRODUCT_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 5));
        out.put(CRACKER_COOLER, new AirCoolerSizing.Size(3.5, 7, new ProcessUnit.Bank(2, 4), 1));
        out.put(CRACKER_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, true));
        out.put(BLEED_VALVE, new ValveSizing.Size(0.1));
        out.put(CRACKER_COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.15, 6));
        out.put(GAS_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 5.0, 10));
        out.put(CRACKER_LETDOWN, new ValveSizing.Size(0.15));
        out.put(FLASH_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, false));
        out.put(COLUMN_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 6.5, 13));
        out.put(SheetSizing.member(COLUMN, "condenser"), new ExchangerSizing.Size(false, 1, 1.25, 4, ExchangerType.CROSSFLOW));
        out.put(SheetSizing.member(COLUMN, "receiver"), new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, true));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new PumpSizing.Size(0.125));
        out.put(WASH_PUMP, new PumpSizing.Plunger(2));
        out.put(WASH_PUMP_2, new PumpSizing.Plunger(2));
        out.put("K-503", new CompressorSizing.Size(UnitType.PISTON, 0.3, 2));
        out.put("A-503", new AirCoolerSizing.Size(6.0, 12, new ProcessUnit.Bank(1, 1), 1));
        out.put("K-504", new CompressorSizing.Size(UnitType.PISTON, 0.25, 2));
        out.put("A-504", new AirCoolerSizing.Size(3.0, 6, new ProcessUnit.Bank(5, 1), 1));
        out.put("K-505", new CompressorSizing.Size(UnitType.PISTON, 0.2, 2));
        out.put("A-505", new AirCoolerSizing.Size(3.0, 6, new ProcessUnit.Bank(5, 1), 1));
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(134.359, 1880.96));
        out.put(OIL_PUMP, new HydroUnit.Pump(131.358, 2010.28));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new HydroUnit.Pump(108.712, 33.7369));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(3784980.0, 0.075));
        out.put(GAS_HEATER, new HydroUnit.Fire(6343580.0, 0.075));
        out.put(COLUMN_HEATER, new HydroUnit.Fire(1.21608E7, 0.1));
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
        out.put(WASH_WATER, new LineSizing.Size(0.075, 1));
        out.put(WASHED, new LineSizing.Size(0.05, 1));
        out.put("treated 9", new LineSizing.Size(0.25, 1));
        out.put("treated 10", new LineSizing.Size(0.2, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.PURGE, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.2, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.075, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.125, 1));
        out.put(RECYCLE, new LineSizing.Size(0.2, 1));
        out.put("suction gas", new LineSizing.Size(0.2, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.2, 1));
        out.put(TREATER_QUENCH, new LineSizing.Size(0.15, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(TREATER_HYDROGEN, new LineSizing.Size(0.15, 1));
        out.put("separator oil 1", new LineSizing.Size(0.15, 1));
        out.put("flashing oil 1", new LineSizing.Size(0.2, 1));
        out.put(DRUM_FEED, new LineSizing.Size(0.25, 1));
        out.put(DRUM_GAS, new LineSizing.Size(0.2, 1));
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
        out.put(WASHED_2, new LineSizing.Size(0.05, 1));
        out.put("cracked 7", new LineSizing.Size(0.25, 1));
        out.put("cracked 8", new LineSizing.Size(0.25, 1));
        out.put(SOUR_WATER_2, new LineSizing.Size(0.05, 1));
        out.put("separator gas 2", new LineSizing.Size(0.2, 1));
        out.put(RECYCLE_2, new LineSizing.Size(0.2, 1));
        out.put(BLEED, new LineSizing.Size(0.1, 1));
        out.put("bleed 2", new LineSizing.Size(0.1, 1));
        out.put("recycle 3", new LineSizing.Size(0.2, 1));
        out.put(MAKEUP, new LineSizing.Size(0.2, 1));
        out.put(TREAT_GAS_2, new LineSizing.Size(0.2, 1));
        out.put(CRACKER_QUENCH, new LineSizing.Size(0.1, 1));
        out.put("hydrogen 3", new LineSizing.Size(0.2, 1));
        out.put("hydrogen 4", new LineSizing.Size(0.2, 1));
        out.put(CRACKER_HYDROGEN, new LineSizing.Size(0.25, 1));
        out.put("separator oil 2", new LineSizing.Size(0.15, 1));
        out.put("flashing oil 3", new LineSizing.Size(0.2, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.075, 1));
        out.put("product oil 1", new LineSizing.Size(0.15, 1));
        out.put("product oil 2", new LineSizing.Size(0.15, 1));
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
        out.put(LoopAbsorber.TREATED, new LineSizing.Size(0.2, 1));
        out.put("make-up 1", new LineSizing.Size(0.15, 1));
        out.put("make-up 2", new LineSizing.Size(0.15, 1));
        out.put("make-up 3", new LineSizing.Size(0.15, 1));
        out.put("make-up 4", new LineSizing.Size(0.15, 1));
        out.put("make-up 5", new LineSizing.Size(0.1, 1));
        out.put("make-up 6", new LineSizing.Size(0.1, 1));
        return out;
    }

    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Methane", 0.00395511);
        out.put("Ethane", 0.0167512);
        out.put("Propane", 1.06553);
        out.put("Isobutane", 4.67349);
        out.put("N-butane", 1.75166);
        out.put("Isopentane", 2.93623e-11);
        out.put("N-pentane", 1.6481);
        out.put("crude_pc01", 9.46545);
        out.put("crude_pc02", 14.081);
        out.put("crude_pc03", 14.695);
        out.put("crude_pc04", 13.9388);
        out.put("crude_pc05", 11.4175);
        out.put("crude_pc06", 22.3579);
        out.put("crude_pc07", 25.4297);
        out.put("crude_pc08", 11.1178);
        out.put("crude_pc09", 0.0243101);
        out.put("crude_pc10", 5.18027e-8);
        out.put("Hydrogen", 1.1023);
        out.put("HydrogenSulfide", 0.0594289);
        out.put("Ammonia", 2.23683e-7);
        out.put("Nitrogen", 0.0000501563);
        out.put("CarbonMonoxide", 0.00232005);
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82067, 318.219, 1.31E7, 3.84224e-16));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0253803, 325.622, 1.304E7, 9.24563e-12));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(6.89333, 322.023, 1.3048E7, 1.4801e-14));
        out.put(DRUM_GAS, new HydroUnit.Product(0.738431, 523.067, 200000.0, 8.65115e-10));
        out.put(SOUR_WATER_2, new HydroUnit.Product(1.07117, 318.197, 14200000.0, 2.26268e-15));
        out.put(FLASH_GAS, new HydroUnit.Product(0.13356, 325.29, 800000.0, 2.12886e-10));
        out.put(OFF_GAS, new HydroUnit.Product(0.1024, 313.15, 160000.0, 2.9415e-10));
        out.put(NAPHTHA, new HydroUnit.Product(5.0404, 313.15, 160000.0, 1.25304E-9));
        out.put(COLUMN_WATER, new HydroUnit.Product(0.901038, 313.150, 160000.0, 0));
        out.put(JET, new HydroUnit.Product(3.98265, 499.967, 164164.0, 1.12639e-9));
        out.put(DIESEL, new HydroUnit.Product(5.19105, 560.956, 167558, 4.12944e-10));
        out.put(UNCONVERTED, new HydroUnit.Product(11.5302, 549.631, 172367, 4.6549e-10));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82044, 318.216, 1.31E7, 5.39028e-15));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0277124, 325.591, 1.304E7, 1.21231e-10));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(6.8934, 321.934, 1.3048E7, 2.09031e-13));
        out.put(DRUM_GAS, new HydroUnit.Product(0.972879, 523.038, 200000.0, 8.32789e-9));
        out.put(SOUR_WATER_2, new HydroUnit.Product(1.07174, 318.202, 14200000.0, 1.50726e-14));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0851377, 325.448, 800000.0, 1.84815e-9));
        out.put(OFF_GAS, new HydroUnit.Product(0.0616664, 313.15, 160000.0, 3.09161e-9));
        out.put(NAPHTHA, new HydroUnit.Product(3.33922, 313.15, 160000.0, 1.30483e-8));
        out.put(COLUMN_WATER, new HydroUnit.Product(0.901675, 313.150, 160000.0, 0));
        out.put(JET, new HydroUnit.Product(4.75992, 532.153, 164650.0, 6.46616e-9));
        out.put(DIESEL, new HydroUnit.Product(5.86912, 580.893, 168276, 2.48863e-9));
        out.put(UNCONVERTED, new HydroUnit.Product(11.5178, 556.911, 173123, 1.03499e-8));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(FEED_PREHEAT, 0.832, 0.822, 0.851, 0.846));
        out.put(LETDOWN_EXCHANGER, new HydroUnit.Bypass(GAS_DRUM_TEMPERATURE, 0.523, 0.436, 0.555, 0.499));
        out.put(OIL_EXCHANGER, new HydroUnit.Bypass(OIL_INLET, 0.619, 0.514, 0.606, 0.494));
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

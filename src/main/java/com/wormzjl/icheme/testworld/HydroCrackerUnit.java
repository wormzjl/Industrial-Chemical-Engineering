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
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * U-500, the reaction test world's two-stage hydrocracker with recycle (batch 2026-12-25-amine-absorption, {@code HYDROPROCESSING_REALISM_PLAN.md} 6.5 and 6.13): its tags, streams, set points and
 * sizes, and its fractionator's rig options. 26.4 kg/s of vacuum gas oil loses its sulfur and nitrogen in R-501; R-502 cracks the bottoms of T-501, which go round until they are light enough; T-501
 * parts naphtha, jet, diesel and a small bleed. One hydrogen loop serves both reactors. The flowsheet is {@link HydroCrackerSheet}.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase}
 * the settled sheet. {@code HydroCrackerUnitTest} makes both again.
 */
public final class HydroCrackerUnit {
    private HydroCrackerUnit() {}

    /** The treating stage's tags, and what both stages share: the cooler, the separator, the compressor. */
    public static final String CHARGE_PUMP = "P-501", FEED_EXCHANGER = "E-501", HEATER = "H-501", TREATER = "R-501", TREAT_GAS_EXCHANGER = "E-504", TREATER_COOLER = "A-501",
            TREATER_SEPARATOR = "D-501", TREATER_COMPRESSOR = "K-501", TREATER_LETDOWN = "V-501", WASH_PUMP = "P-503";
    /** The cracking stage's and the fractionation's. H-502 fires the recycle oil. V-502 holds K-501's header for R-501 and lets R-502 take the rest of its gas. */
    public static final String CRACKER_GAS_VALVE = "V-502", OIL_PUMP = "P-502", GAS_HEATER = "H-502", CRACKER = "R-502", CRACKER_GAS_EXCHANGER = "E-502", PRODUCT_EXCHANGER = "E-506", FLASH_DRUM = "D-504",
            COLUMN_HEATER = "H-503", COLUMN = "T-501";
    /** The sheet's joints, which the plant pipes as tees: the effluents' and the wash water's, the make-up's, the purge's, the gas's four ways, T-501's bottoms' two. */
    static final String EFFLUENT_MIXER = "M-501", SUCTION_MIXER = "M-502", PURGE_SPLIT = "S-501", GAS_SPLIT = "S-502", BOTTOMS_SPLIT = "S-503";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "GAS OIL FEED", WASH_WATER = "WASH WATER", MAKEUP = "MAKE-UP HYDROGEN", SOUR_WATER = "SOUR WATER", FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS",
            NAPHTHA = "NAPHTHA", COLUMN_WATER = "COLUMN WATER", JET = "JET FUEL", DIESEL = "DIESEL", UNCONVERTED = "UNCONVERTED OIL";
    /** The water outlet that stays dry at the set points; the wash water behind its pump. */
    static final String FLASH_WATER = "FLASH WATER", WASHED = "wash";
    /** R-501's nozzles. */
    public static final String CHARGE = "charge", TREATER_HYDROGEN = "hydrogen 2", TREATER_QUENCH = "quench 1", TREATED = "treated 1";
    /** R-502's. */
    public static final String RECYCLE_CHARGE = "recycle oil 3", CRACKER_HYDROGEN = "hydrogen 4", CRACKER_QUENCH = "quench 2", CRACKED = "cracked 1";
    /** Both effluents together; the treated gas at K-501, its suction's whole gas, its discharge; T-501's feed, its bottoms, what P-502 takes of them. */
    public static final String EFFLUENT = "effluent 1", RECYCLE = "recycle 1", SUCTION_GAS = "suction gas", TREAT_GAS = "treat gas", COLUMN_FEED = "column feed", BOTTOMS = "bottoms 1",
            RECYCLE_OIL = "recycle oil 1";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The feed at the unit's edge; the discharge of both oil pumps, over the exchanger, the heaters' coils and the reactors. */
    public static final double FEED_PRESSURE = 1.5e5, CHARGE_PRESSURE = 145e5;
    /** The catalyst hours the aged case runs at. */
    public static final double COKED_HOURS = 1000;
    /** The absorber behind D-501, under it by its trays: it sets the pressure of the loop's gas in the plant. */
    public static final LoopAbsorber ABSORBER = new LoopAbsorber("T-502", "U-500", 1.5, 130.4e5, 15);
    /** D-501's temperature; the loop, Pa: D-501, the compressor's suction, which is the absorber's top, and its discharge; both reactors' outlets. */
    public static final double SEPARATOR_TEMPERATURE = 318.15, SEPARATOR_PRESSURE = 131e5, SUCTION_PRESSURE = ABSORBER.pressure(), LOOP_PRESSURE = 142e5, REACTOR_PRESSURE = 135e5, CRACKER_GAS_PRESSURE = 138e5;
    /** The make-up's compression from U-800's header, into the compressor's suction. */
    public static final MakeupTrain TRAIN = MakeupTrain.of("K-503", "A-503", SUCTION_PRESSURE);
    /** What the compressor takes of the treated gas, and the gas's ways, mol/s: R-501's quench line and top, R-502's quench line; R-502's top takes the rest. */
    public static final double RECYCLE_FLOW = 2600, TREATER_QUENCH_GAS = 250, TREATER_GAS = 850, CRACKER_QUENCH_GAS = 272;
    /** The make-up on fresh and on old catalyst: what reacts and dissolves, and 1 % of the recycle for the purge; the water's and the make-up's temperature. */
    public static final double MAKEUP_FLOW = 275, COKED_MAKEUP_FLOW = 269, SUPPLY_TEMPERATURE = 313.15;
    /** The quench valves' capacity. */
    public static final double QUENCH_CAPACITY = 3;

    /** The feed out of E-501 under H-501's outlet, K. */
    public static final double FEED_BELOW_INLET = 20;
    /** R-501's oil out of its heater, K, on fresh catalyst and at 1,000 h; its gas out of E-504. */
    public static final double TREATER_INLET = 618.15, COKED_INLET = 628.15, TREATER_GAS_INLET = 563.15;
    /** R-501's beds: the ordinary catalyst where the most sulfur is, the active one below, which takes the nitrogen R-502's zeolite cannot stand. Its quench valves' flows, kg/s. */
    public static final double TREATER_DIAMETER = 3.5;
    public static final List<HydroUnitSheets.Bed> TREATER_BEDS = List.of(new HydroUnitSheets.Bed(1.8, TrickleBedUnit.REFERENCE_CATALYST), new HydroUnitSheets.Bed(2, TrickleBedUnit.REFERENCE_CATALYST),
            new HydroUnitSheets.Bed(2, HydroCatalysts.NIMO), new HydroUnitSheets.Bed(6, HydroCatalysts.NIMO));
    public static final List<Double> TREATER_QUENCH_FLOWS = List.of(.21, .155, .205);

    /** The tops of the beds under each quench valve and the bottoms of the beds over them, K, on fresh catalyst, as the sheet at rest has them (2026-12-29). To be read again from the thermowells. */
    public static final List<Double> TREATER_INLETS = List.of(617.55, 620.55, 627.25), TREATER_OUTLETS = List.of(625.15, 626.15, 634.55), CRACKER_INLETS = List.of(640.55, 642.75, 646.05),
            CRACKER_OUTLETS = List.of(645.55, 647.45, 650.95);

    /** The same at 1,000 h. */
    public static final List<Double> COKED_TREATER_INLETS = List.of(624.45, 627.05, 632.95), COKED_TREATER_OUTLETS = List.of(631.75, 632.45, 640.05),
            COKED_CRACKER_INLETS = List.of(662.95, 664.85, 667.55), COKED_CRACKER_OUTLETS = List.of(667.95, 669.55, 672.45);

    /** T-501's bottoms round R-502, mol/s: one and a half times the feed by mass. */
    public static final double RECYCLE_OIL_FLOW = 120;
    /** The recycle oil out of H-502, K, on fresh catalyst and at 1,000 h; R-502's gas out of E-502, which the hotter effluent of old catalyst warms further. Together they come to the bed at 367 and 389 °C. */
    public static final double CRACKER_INLET = 655.15, COKED_CRACKER_INLET = 680.15, CRACKER_GAS_INLET = 623.15, COKED_CRACKER_GAS_INLET = 648.15;
    /**
     * R-502's beds, 170 m³, and quench. The catalyst is sized at 1,000 h: with a sixth of it gone it turns at a bed inlet of 398 °C what the draws take, 32 % a pass, so it carries a fifth to spare
     * and runs at 389 °C.
     */
    public static final double CRACKER_DIAMETER = 4;
    public static final List<HydroUnitSheets.Bed> CRACKER_BEDS = List.of(new HydroUnitSheets.Bed(3, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(3.3, HydroCatalysts.NIW_Y),
            new HydroUnitSheets.Bed(3.5, HydroCatalysts.NIW_Y), new HydroUnitSheets.Bed(3.7, HydroCatalysts.NIW_Y));
    public static final List<Double> CRACKER_QUENCH_FLOWS = List.of(.21, .2, .21);

    /** The wash water ahead of the cooler, mol/s, for both effluents; behind its pump, Pa. */
    public static final double WASH_FLOW = 160, WASH_PRESSURE = 133e5;
    /** D-504; the product oil out of E-506 and T-501's feed out of H-503, K. */
    public static final double FLASH_PRESSURE = 8e5, PRODUCT_PREHEAT = 533.15, COLUMN_INLET = 633.15;
    /** The column: its trays, its feed's from the top, its draws'; its top's pressure, a tray's drop, its condenser. */
    public static final int TRAYS = 30, FEED_TRAY = 26, JET_TRAY = 10, DIESEL_TRAY = 18;
    public static final double COLUMN_PRESSURE = 1.6e5, TRAY_DROP = 700, CONDENSER_TEMPERATURE = 313.15;
    /** Its reflux ratio, side draws and stripping steam under the last tray, mol/s: the draws take what both stages make, so the bleed is what is left. */
    public static final double REFLUX = 4, JET_FLOW = 38, DIESEL_FLOW = 41.3, STEAM_FLOW = 100, STEAM_TEMPERATURE = 573.15;

    // -- sizes, as Size all gives them --
    /**
     * U-500's sizes: what the simulator's Size all gave on 2026-12-29, each item the larger of the fresh and the 1,000 h case. H-502 fires most at 1,000 h, the others on fresh catalyst; the cold
     * start asks less of H-501.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), new HydroUnit.Column(4.5, 619.189, columnFeed(), 0.5), fresh(), coked());

    /** What E-501's bypass passes to hold the feed {@link #FEED_BELOW_INLET} under H-501's outlet, which is 10 K higher at 1,000 h. */
    public static final Map<String, HydroUnit.Bypass> BYPASSES = Collections.unmodifiableMap(bypasses());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.15));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 3.5, 7));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 4));
        out.put(TREATER, new ReactorSizing.Size(treater()));
        out.put(TREAT_GAS_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.25, 8));
        out.put(OIL_PUMP, new PumpSizing.Size(0.15));
        out.put(GAS_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 6.0, 12));
        out.put(CRACKER, new ReactorSizing.Size(cracker()));
        out.put(CRACKER_GAS_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.5, 12));
        out.put(PRODUCT_EXCHANGER, new ExchangerSizing.Size(false, 1, 2.0, 6));
        out.put(WASH_PUMP, new PumpSizing.Plunger(2));
        out.put(TREATER_COOLER, new AirCoolerSizing.Size(3.5, 7, new ProcessUnit.Bank(4, 4), 1));
        out.put(TREATER_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(TREATER_COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.2, 8));
        out.put("K-503", new CompressorSizing.Size(UnitType.PISTON, 0.2, 4));
        out.put("A-503", new AirCoolerSizing.Size(5.5, 11, new ProcessUnit.Bank(1, 1), 1));
        out.put("K-504", new CompressorSizing.Size(UnitType.PISTON, 0.15, 4));
        out.put("A-504", new AirCoolerSizing.Size(5.5, 11, new ProcessUnit.Bank(1, 1), 1));
        out.put("K-505", new CompressorSizing.Size(UnitType.PISTON, 0.15, 2));
        out.put("A-505", new AirCoolerSizing.Size(5.5, 11, new ProcessUnit.Bank(1, 1), 1));
        out.put(TREATER_LETDOWN, new ValveSizing.Size(0.2));
        out.put(CRACKER_GAS_VALVE, new ValveSizing.Size(0.2));
        out.put(FLASH_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.5, 10, false));
        out.put(COLUMN_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 8.0, 16));
        out.put(SheetSizing.member(COLUMN, "condenser"), new ExchangerSizing.Size(false, 1, 1.5, 5, ExchangerType.CROSSFLOW));
        out.put(SheetSizing.member(COLUMN, "receiver"), new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new PumpSizing.Size(0.15));
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(134.359, 1880.96));
        out.put(OIL_PUMP, new HydroUnit.Pump(209.815, 1935.78));
        out.put(SheetSizing.member(COLUMN, "reflux pump"), new HydroUnit.Pump(139.78, 32.2168));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(3055540.0, 0.075));
        out.put(GAS_HEATER, new HydroUnit.Fire(1.02862E7, 0.1));
        out.put(COLUMN_HEATER, new HydroUnit.Fire(1.94484E7, 0.15));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, new LineSizing.Size(0.2, 1));
        out.put("feed 1", new LineSizing.Size(0.15, 1));
        out.put("feed 2", new LineSizing.Size(0.15, 1));
        out.put(CHARGE, new LineSizing.Size(0.15, 1));
        out.put(TREATED, new LineSizing.Size(0.25, 1));
        out.put("treated 4", new LineSizing.Size(0.25, 1));
        out.put("treated 5", new LineSizing.Size(0.25, 1));
        out.put(RECYCLE_OIL, new LineSizing.Size(0.25, 1));
        out.put("recycle oil 2", new LineSizing.Size(0.2, 1));
        out.put(RECYCLE_CHARGE, new LineSizing.Size(0.2, 1));
        out.put(CRACKED, new LineSizing.Size(0.3, 1));
        out.put("cracked 2", new LineSizing.Size(0.3, 1));
        out.put("cracked 3", new LineSizing.Size(0.3, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.075, 1));
        out.put(WASHED, new LineSizing.Size(0.075, 1));
        out.put(EFFLUENT, new LineSizing.Size(0.35, 1));
        out.put("effluent 2", new LineSizing.Size(0.35, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.075, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.25, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.075, 1));
        out.put(LoopAbsorber.TREATED, new LineSizing.Size(0.25, 1));
        out.put(LoopAbsorber.PURGE, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.15, 1));
        out.put(RECYCLE, new LineSizing.Size(0.25, 1));
        out.put(MAKEUP, new LineSizing.Size(0.2, 1));
        out.put("make-up 1", new LineSizing.Size(0.15, 1));
        out.put("make-up 2", new LineSizing.Size(0.15, 1));
        out.put("make-up 3", new LineSizing.Size(0.15, 1));
        out.put("make-up 4", new LineSizing.Size(0.1, 1));
        out.put("make-up 5", new LineSizing.Size(0.1, 1));
        out.put("make-up 6", new LineSizing.Size(0.1, 1));
        out.put(SUCTION_GAS, new LineSizing.Size(0.25, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.25, 1));
        out.put(TREATER_QUENCH, new LineSizing.Size(0.1, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(TREATER_HYDROGEN, new LineSizing.Size(0.2, 1));
        out.put(CRACKER_QUENCH, new LineSizing.Size(0.1, 1));
        out.put("hydrogen 3", new LineSizing.Size(0.2, 1));
        out.put("hydrogen 5", new LineSizing.Size(0.2, 1));
        out.put(CRACKER_HYDROGEN, new LineSizing.Size(0.25, 1));
        out.put("separator oil 1", new LineSizing.Size(0.2, 1));
        out.put("flashing oil 1", new LineSizing.Size(0.25, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.1, 1));
        out.put("product oil 1", new LineSizing.Size(0.2, 1));
        out.put("product oil 2", new LineSizing.Size(0.2, 1));
        out.put(COLUMN_FEED, new LineSizing.Size(0.3, 1));
        out.put(OFF_GAS, new LineSizing.Size(0.1, 1));
        out.put(NAPHTHA, new LineSizing.Size(0.075, 1));
        out.put(COLUMN_WATER, new LineSizing.Size(0.05, 1));
        out.put(JET, new LineSizing.Size(0.15, 1));
        out.put(DIESEL, new LineSizing.Size(0.2, 1));
        out.put(BOTTOMS, new LineSizing.Size(0.3, 1));
        out.put(UNCONVERTED, new LineSizing.Size(0.05, 1));
        out.put(SheetSizing.member(COLUMN, "overhead"), new LineSizing.Size(0.6, 1));
        out.put(SheetSizing.member(COLUMN, "receiver out"), new LineSizing.Size(0.25, 1));
        out.put(SheetSizing.member(COLUMN, "pump out"), new LineSizing.Size(0.15, 1));
        out.put(SheetSizing.member(COLUMN, "reflux"), new LineSizing.Size(0.15, 1));
        return out;
    }

    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Methane", 0.0771326);
        out.put("Ethane", 0.128817);
        out.put("Propane", 0.985401);
        out.put("Isobutane", 3.51051);
        out.put("N-butane", 1.34804);
        out.put("Isopentane", 1.89485E-10);
        out.put("N-pentane", 1.55029);
        out.put("crude_pc01", 7.99823);
        out.put("crude_pc02", 11.7599);
        out.put("crude_pc03", 12.3085);
        out.put("crude_pc04", 11.8854);
        out.put("crude_pc05", 10.7575);
        out.put("crude_pc06", 31.7793);
        out.put("crude_pc07", 70.0354);
        out.put("crude_pc08", 85.148);
        out.put("crude_pc09", 0.352806);
        out.put("crude_pc10", 3.14942E-6);
        out.put("Nitrogen", 2.328E-4);
        out.put("Hydrogen", 2.19487);
        out.put("HydrogenSulfide", 1.63613);
        out.put("CarbonMonoxide", 0.00995439);
        out.put("Ammonia", 0.0133053);
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(2.88929, 318.221, 1.31E7, 3.02581E-13));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.058247, 322.029, 1.304E7, 7.95239E-9));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(6.89066, 318.826, 1.30478E7, 1.24224E-11));
        out.put(FLASH_GAS, new HydroUnit.Product(0.191175, 324.782, 800000.0, 3.37401E-8));
        out.put(OFF_GAS, new HydroUnit.Product(0.211404, 313.15, 160000.0, 7.90943E-8));
        out.put(NAPHTHA, new HydroUnit.Product(5.26474, 313.15, 160000.0, 2.87994E-7));
        out.put(COLUMN_WATER, new HydroUnit.Product(1.80322, 313.15, 160000.0, 0.0));
        out.put(JET, new HydroUnit.Product(8.55493, 543.966, 164650.0, 1.34309E-7));
        out.put(DIESEL, new HydroUnit.Product(11.5828, 598.223, 168330.0, 1.67607E-6));
        out.put(UNCONVERTED, new HydroUnit.Product(0.766044, 587.449, 173647.0, 1.15865E-5));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(2.88933, 318.219, 1.31E7, 4.39626E-13));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0529476, 322.009, 1.304E7, 1.09617E-8));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(6.89066, 318.821, 1.30479E7, 1.8011E-11));
        out.put(FLASH_GAS, new HydroUnit.Product(0.22112, 324.708, 800000.0, 4.40073E-8));
        out.put(OFF_GAS, new HydroUnit.Product(0.24356, 313.15, 160000.0, 1.08003E-7));
        out.put(NAPHTHA, new HydroUnit.Product(5.43606, 313.15, 160000.0, 3.79908E-7));
        out.put(COLUMN_WATER, new HydroUnit.Product(1.80259, 313.15, 160000.0, 0.0));
        out.put(JET, new HydroUnit.Product(8.41568, 540.136, 164752.0, 1.83954E-7));
        out.put(DIESEL, new HydroUnit.Product(11.4485, 596.813, 168511.0, 1.0641E-6));
        out.put(UNCONVERTED, new HydroUnit.Product(0.79938, 586.832, 173912.0, 1.29039E-5));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(TREATER_INLET - FEED_BELOW_INLET, 0.588, 0.507, 0.538, 0.384));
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
        return HydroUnit.design(catalog, s.column(COLUMN), HydroCrackerSheet.column(HydroUnit.DESIGN_MARGIN), new V3SteamFeedSpec(TRAYS + 1, HydroUnit.DESIGN_MARGIN * STEAM_FLOW, STEAM_TEMPERATURE));
    }

    /** T-501's rig on {@code s}, laid as {@link HydroUnit#options(MaterialCatalog, HydroUnit.Sized)} lays T-301's, its feed from H-503. */
    public static CrudeUnitPlant.Options options(MaterialCatalog catalog, HydroUnit.Sized s) {
        return HydroUnit.options(new HydroUnit.Tower(COLUMN, column(catalog, s), COLUMN_FEED, Map.of("offgas", OFF_GAS, "distillate", NAPHTHA, "water", COLUMN_WATER, "draw1", JET, "draw2", DIESEL,
                CrudeUnitPlant.BOTTOMS, BOTTOMS)), s);
    }

    /** R-501 as it is ordered, its catalyst not loaded. */
    public static ReactorDesign treater() {
        return HydroUnitSheets.reactor(TREATER_DIAMETER, REACTOR_PRESSURE, TREATER_BEDS, TREATER_QUENCH_FLOWS, QUENCH_CAPACITY, name -> HydroUnitSheets.design(MaterialCatalog.bundled(), name));
    }

    /** R-502 as it is ordered, its catalyst not loaded. */
    public static ReactorDesign cracker() {
        return HydroUnitSheets.reactor(CRACKER_DIAMETER, REACTOR_PRESSURE, CRACKER_BEDS, CRACKER_QUENCH_FLOWS, QUENCH_CAPACITY, HydroCatalysts::design);
    }
}

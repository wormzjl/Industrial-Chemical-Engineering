package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * U-400, the reaction test world's residue hydrotreater (batch 2026-12-23-test-world-hydroprocessing, P2b): its tags, streams, set
 * points and sizes. 32 kg/s of atmospheric residue meets 1,270 mol/s of purified hydrogen at 150 bar over a demetallation guard, an
 * active demetallation grade and two beds of desulfurisation catalyst. What leaves is separated hot and cold at pressure; its oil is
 * stripped of its gas and naphtha in T-402, then parted in T-403 into a distillate and low-sulfur fuel oil. The flowsheet is {@link HydroUnitSheets#residue}.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase}
 * the settled sheet. {@code HydroResidueUnitTest} makes both again.
 */
public final class HydroResidueUnit {
    private HydroResidueUnit() {}

    /** The unit's tags. */
    public static final String CHARGE_PUMP = "P-401", FEED_EXCHANGER = "E-401", HEATER = "H-401", REACTOR = "R-401", SECOND_REACTOR = "R-402", HYDROGEN_EXCHANGER = "E-402", HOT_SEPARATOR = "D-401",
            GAS_COOLER = "A-401", COLD_SEPARATOR = "D-402", COMPRESSOR = "K-401", HOT_LETDOWN = "V-401", HOT_FLASH = "D-403", COLD_LETDOWN = "V-402", COLD_FLASH = "D-404",
            HOT_OIL_VALVE = "V-403", FLASH_GAS_VALVE = "V-404", COLD_OIL_VALVE = "V-405", STRIPPER = "T-402", SURGE_DRUM = "D-405", OIL_PUMP = "P-402", COLUMN_HEATER = "H-402", FRACTIONATOR = "T-403", WASH_PUMP = "P-404";
    /** The sheet's joints, which the plant pipes as tees; the feed exchanger's bypass leaves at one and comes back at the other. */
    static final String WASH_MIXER = "M-401", MAKEUP_MIXER = "M-402", BYPASS_MIXER = "M-403", FEED_MIXER = "M-404", PURGE_SPLIT = "S-401", QUENCH_SPLIT = "S-402",
            BYPASS_SPLIT = "S-403";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "RESIDUE FEED", WASH_WATER = "WASH WATER", MAKEUP = "MAKE-UP HYDROGEN", SOUR_WATER = "SOUR WATER",
            FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS", NAPHTHA = "NAPHTHA", OVERHEAD_WATER = "OVERHEAD WATER", DISTILLATE = "DISTILLATE", FRACTIONATOR_WATER = "COLUMN WATER", FUEL_OIL = "FUEL OIL";
    /** The outlets that stay dry at the set points: three drums' water, and the gas of T-403's receiver, whose naphtha holds nothing light. */
    static final String HOT_WATER = "HOT SEPARATOR WATER", HOT_FLASH_WATER = "HOT FLASH WATER", COLD_FLASH_WATER = "COLD FLASH WATER", FRACTIONATOR_GAS = "COLUMN GAS", SURGE_GAS = "SURGE DRUM GAS", SURGE_WATER = "SURGE DRUM WATER";
    /** The streams at the reactor's four nozzles, the effluent round the feed exchanger, the treated gas at the compressor, the whole gas after the make-up. */
    public static final String CHARGE = "charge", HYDROGEN = "hydrogen 2", QUENCH = "quench 1", EFFLUENT = "effluent 1", BYPASS = "effluent bypass", RECYCLE = "recycle 1", TREAT_GAS = "treat gas";
    /** R-401's effluent, which is R-402's feed; the cold gas between the two; R-402's quench. */
    public static final String BETWEEN = "reactor effluent 1", INTERSTAGE = "hydrogen 3", QUENCH_2 = "quench 2";
    /** The wash water behind its pump; T-402's feed, its bottoms, and T-403's feed out of the heater. */
    static final String WASHED = "wash", STRIPPER_FEED = "stripper feed", STRIPPED = "stripped oil 1", FRACTIONATOR_FEED = "fractionator feed";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The share of the crude unit's residue this unit takes: what the vacuum unit leaves. */
    public static final double FEED_SHARE = 1 / 3.0;
    /** The feed at the unit's edge; the charge pump's discharge, over the exchanger, the heater's coils and the reactor. */
    public static final double FEED_PRESSURE = 1.5e5, CHARGE_PRESSURE = 163.5e5;
    /** The oil out of the feed-effluent exchanger, which its bypass holds: the heater always has 50 K to add. */
    public static final double FEED_PREHEAT = 586.15;
    /** The catalyst hours the aged case runs at. */
    public static final double COKED_HOURS = 1000;
    /** The oil out of the heater: on fresh catalyst, and after {@link #COKED_HOURS}. With the hydrogen it comes to the first bed at 356 and 377 °C. */
    public static final double REACTOR_INLET = 636.15, COKED_INLET = 664.15;
    /** The two reactors: their diameter, their outlets' pressures. */
    public static final double REACTOR_DIAMETER = 4.5, REACTOR_PRESSURE = 151.5e5, SECOND_PRESSURE = 150e5;
    /**
     * Their beds from the top, 374 m³ in all, 0.32 volumes of oil an hour. R-401 takes the metals on grades of little active metal and rises 12 to 15 K a bed; R-402 takes the sulfur, its
     * first bed short, where the most is left.
     */
    public static final List<HydroUnitSheets.Bed> BEDS = List.of(new HydroUnitSheets.Bed(4, HydroCatalysts.GUARD), new HydroUnitSheets.Bed(3.2, HydroCatalysts.ACTIVE_HDM),
            new HydroUnitSheets.Bed(4.3, HydroCatalysts.ACTIVE_HDM)), SECOND_BEDS = List.of(new HydroUnitSheets.Bed(2, HydroCatalysts.RESIDUE), new HydroUnitSheets.Bed(3, HydroCatalysts.RESIDUE),
            new HydroUnitSheets.Bed(7, HydroCatalysts.RESIDUE));
    /** The quench under each bed but a reactor's last, and the cold gas between the reactors, kg/s: the valves' sets at rest, which the plant's follow as shares of the loop's gas; a valve's capacity. */
    public static final List<Double> QUENCH_FLOWS = List.of(.23, .34), SECOND_QUENCH_FLOWS = List.of(.57, .57);
    public static final double INTERSTAGE_FLOW = .45, QUENCH_CAPACITY = 5;
    /** The gas each of these takes on the sheet, mol/s; R-401's top takes the rest. */
    static final double QUENCH_GAS = 125, INTERSTAGE_GAS = 98, SECOND_QUENCH_GAS = 250;
    /** The hydrogen out of its exchanger. */
    public static final double HYDROGEN_PREHEAT = 623.15;
    /** The wash water ahead of the air cooler, which dissolves the ammonium salts; the water's and the make-up hydrogen's temperature. */
    public static final double WASH_FLOW = 100, SUPPLY_TEMPERATURE = 313.15;
    /** The absorber behind the cold separator. A column takes no gas from a line that stands under its own pressure, so the drums ahead of it can give their gas down to there. */
    public static final LoopAbsorber ABSORBER = new LoopAbsorber("T-401", "U-400", 2, 138e5, 15);
    /** The cold high-pressure separator, which the absorber holds at the pressure it takes gas at; and the hot one before it. */
    public static final double COLD_TEMPERATURE = 318.15, COLD_PRESSURE = ABSORBER.takesFrom(), HOT_PRESSURE = 140.6e5;
    /** The gas loop: the compressor's discharge, what the plant's own takes its gas to, and its set flow; the make-up: what reacts and dissolves, and 1 % of the recycle for the purge; and after {@link #COKED_HOURS}, when it takes less. */
    public static final double LOOP_PRESSURE = 154e5, RECYCLE_FLOW = 1060, MAKEUP_FLOW = 193, COKED_MAKEUP_FLOW = 171;
    /** The make-up's compression from U-800's header, into the recycle compressor's discharge. */
    public static final MakeupTrain TRAIN = MakeupTrain.of("K-402", "A-403", LOOP_PRESSURE);
    /** The cold separator's gas near its rest, mol/s: the sheet's first estimate. The beds make methane, and the purge takes 1 % of it a round. */
    static final Map<String, Double> LOOP_GAS = HydroUnitSheets.inOrder(Map.entry("Hydrogen", 915.0), Map.entry("HydrogenSulfide", 16.3), Map.entry("Methane", 105.6), Map.entry("Ethane", 27.4), Map.entry("Propane", 10.3),
            Map.entry("N-butane", 3.1), Map.entry("N-pentane", 2.5), Map.entry("CarbonMonoxide", 1.92), Map.entry("Nitrogen", .06));
    /** The two low-pressure drums; the stripper's feed behind their valves; the stripped oil out of D-405 behind P-402, over the heater's coils and T-403's own valve. */
    public static final double FLASH_PRESSURE = 6e5, STRIPPER_FEED_PRESSURE = 3.3e5, OIL_PRESSURE = 6e5;
    /**
     * T-402, which steam strips of its hydrogen sulfide and naphtha: at 3 bar its sour water runs to U-700 by itself. And T-403 at 1.6 bar on oil fired to 360 °C: distillate over fuel oil.
     * Both condensers at 45 °C. HEAVY_END_COLUMNS_PLAN.md, sections 8 to 10.
     */
    public static final int STRIPPER_TRAYS = 8, STRIPPER_FEED_TRAY = 3, FRACTIONATOR_TRAYS = 24, FRACTIONATOR_FEED_TRAY = 20;
    public static final double STRIPPER_PRESSURE = 3e5, STRIPPER_REFLUX = 1, STRIPPER_STEAM = 60, FRACTIONATOR_PRESSURE = 1.6e5, FRACTIONATOR_REFLUX = 2, FRACTIONATOR_STEAM = 70, FRACTIONATOR_INLET = 633.15,
            CONDENSER_TEMPERATURE = 318.15, STEAM_TEMPERATURE = 623.15;
    /** The share of the effluent the sheet sends round the feed exchanger. */
    public static final double BYPASS_SHARE = .4;

    // -- sizes, as Size all gives them --
    /**
     * U-400's sizes: what the simulator's Size all gave on 2026-12-29, each item the larger of the fresh and the 1,000 h case.
     * H-401 fires most at 1,000 h, not on the cold start. The reactor's catalysts are the bundled catalog's.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), columns(), fresh(), coked());

    /** What E-401's bypass valve passes to hold {@link #FEED_PREHEAT}. */
    public static final Map<String, HydroUnit.Bypass> BYPASSES = Collections.unmodifiableMap(bypasses());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.15));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 5.0, 10));
        out.put(REACTOR, new ReactorSizing.Size(reactor()));
        out.put(SECOND_REACTOR, new ReactorSizing.Size(secondReactor()));
        out.put(HYDROGEN_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.25, 7));
        out.put(HOT_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 8, false));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.25, 8));
        out.put(GAS_COOLER, new AirCoolerSizing.Size(2.0, 4, new ProcessUnit.Bank(6, 3), 1));
        out.put(COLD_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(WASH_PUMP, new PumpSizing.Plunger(2));
        out.put(COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.25, 2));
        out.put("K-402", new CompressorSizing.Size(UnitType.PISTON, 0.25, 2));
        out.put("A-403", new AirCoolerSizing.Size(1.5, 3, new ProcessUnit.Bank(6, 3), 1));
        out.put("K-403", new CompressorSizing.Size(UnitType.PISTON, 0.2, 2));
        out.put("A-404", new AirCoolerSizing.Size(1.5, 3, new ProcessUnit.Bank(6, 3), 1));
        out.put("K-404", new CompressorSizing.Size(UnitType.PISTON, 0.15, 2));
        out.put("A-405", new AirCoolerSizing.Size(1.5, 3, new ProcessUnit.Bank(6, 3), 1));
        out.put(HOT_LETDOWN, new ValveSizing.Size(0.15));
        out.put(HOT_FLASH, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, false));
        out.put(HOT_OIL_VALVE, new ValveSizing.Size(0.15));
        out.put(COLD_LETDOWN, new ValveSizing.Size(0.05));
        out.put(COLD_FLASH, new DrumSizing.Size(UnitType.STANDING_DRUM, 1.0, 2, false));
        out.put(COLD_OIL_VALVE, new ValveSizing.Size(0.05));
        out.put(FLASH_GAS_VALVE, new ValveSizing.Size(0.15));
        out.put(SheetSizing.member(STRIPPER, "condenser"), new ExchangerSizing.Size(false, 1, .75, 3));
        out.put(SheetSizing.member(STRIPPER, "receiver"), new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, true));
        out.put(SheetSizing.member(STRIPPER, "reflux pump"), new PumpSizing.Size(0.05));
        out.put(SURGE_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, false));
        out.put(OIL_PUMP, new PumpSizing.Size(0.15));
        out.put(COLUMN_HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 5.5, 11));
        out.put(SheetSizing.member(FRACTIONATOR, "condenser"), new ExchangerSizing.Size(false, 1, 1.0, 3));
        out.put(SheetSizing.member(FRACTIONATOR, "receiver"), new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, true));
        out.put(SheetSizing.member(FRACTIONATOR, "reflux pump"), new PumpSizing.Size(0.08));
        return out;
    }

    private static Map<String, HydroUnit.Column> columns() {
        var out = new LinkedHashMap<String, HydroUnit.Column>();
        out.put(STRIPPER, new HydroUnit.Column(3.0, 542.984, stripperFeed(), 0.25));
        out.put(FRACTIONATOR, new HydroUnit.Column(3.0, 633.207, fractionatorFeed(), 0.35));
        return out;
    }

    private static Map<String, Double> stripperFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Methane", 3.23172);
        out.put("Ethane", 1.61797);
        out.put("Propane", 1.17612);
        out.put("Isobutane", 4.96235E-9);
        out.put("N-butane", 0.740839);
        out.put("Isopentane", 6.07681E-8);
        out.put("N-pentane", 1.31094);
        out.put("crude_pc01", 1.34455);
        out.put("crude_pc02", 1.74589);
        out.put("crude_pc03", 1.58663);
        out.put("crude_pc04", 1.51931);
        out.put("crude_pc05", 1.87985);
        out.put("crude_pc06", 15.1618);
        out.put("crude_pc07", 19.2735);
        out.put("crude_pc08", 16.9643);
        out.put("crude_pc09", 12.3984);
        out.put("crude_pc10", 5.94181);
        out.put("crude_pc11", 2.71665);
        out.put("crude_pc12", 1.50173);
        out.put("Nitrogen", 0.00112537);
        out.put("Hydrogen", 19.5464);
        out.put("HydrogenSulfide", 1.60848);
        out.put("CarbonMonoxide", 0.0405852);
        out.put("Ammonia", 0.313755);
        return out;
    }

    private static Map<String, Double> fractionatorFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Propane", 1.57705E-10);
        out.put("Isobutane", 5.98152E-18);
        out.put("N-butane", 1.99695E-9);
        out.put("Isopentane", 1.57102E-15);
        out.put("N-pentane", 5.62072E-8);
        out.put("crude_pc01", 4.98818E-7);
        out.put("crude_pc02", 6.16789E-5);
        out.put("crude_pc03", 0.00465738);
        out.put("crude_pc04", 0.181737);
        out.put("crude_pc05", 1.08187);
        out.put("crude_pc06", 13.9885);
        out.put("crude_pc07", 19.2109);
        out.put("crude_pc08", 16.964);
        out.put("crude_pc09", 12.3984);
        out.put("crude_pc10", 5.94181);
        out.put("crude_pc11", 2.71665);
        out.put("crude_pc12", 1.50173);
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(144.765, 1889.22));
        out.put(SheetSizing.member(STRIPPER, "reflux pump"), new HydroUnit.Pump(13.7615, 21.6059));
        out.put(OIL_PUMP, new HydroUnit.Pump(141.869, 36.4099));
        out.put(SheetSizing.member(FRACTIONATOR, "reflux pump"), new HydroUnit.Pump(39.0532, 31.7159));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(7263470.0, 0.1));
        out.put(COLUMN_HEATER, new HydroUnit.Fire(7852440.0, 0.1));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, new LineSizing.Size(0.2, 1));
        out.put("feed 1", new LineSizing.Size(0.15, 1));
        out.put("feed 2", new LineSizing.Size(0.15, 1));
        out.put(CHARGE, new LineSizing.Size(0.15, 1));
        out.put(BETWEEN, new LineSizing.Size(0.25, 1));
        out.put(EFFLUENT, new LineSizing.Size(0.25, 1));
        out.put("effluent 2", new LineSizing.Size(0.25, 1));
        out.put(BYPASS, new LineSizing.Size(0.2, 1));
        out.put("effluent 3", new LineSizing.Size(0.2, 1));
        out.put("effluent 4", new LineSizing.Size(0.2, 1));
        out.put("effluent 5", new LineSizing.Size(0.25, 1));
        out.put("hot gas 1", new LineSizing.Size(0.25, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.075, 1));
        out.put(WASHED, new LineSizing.Size(0.05, 1));
        out.put("hot gas 2", new LineSizing.Size(0.2, 1));
        out.put("hot gas 3", new LineSizing.Size(0.15, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.2, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.1, 1));
        out.put(LoopAbsorber.TREATED, new LineSizing.Size(0.2, 1));
        out.put(LoopAbsorber.PURGE, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.15, 1));
        out.put(RECYCLE, new LineSizing.Size(0.2, 1));
        out.put("recycle 2", new LineSizing.Size(0.2, 1));
        out.put(MAKEUP, new LineSizing.Size(0.15, 1));
        out.put("make-up 1", new LineSizing.Size(0.15, 1));
        out.put("make-up 2", new LineSizing.Size(0.1, 1));
        out.put("make-up 3", new LineSizing.Size(0.1, 1));
        out.put("make-up 4", new LineSizing.Size(0.1, 1));
        out.put("make-up 5", new LineSizing.Size(0.1, 1));
        out.put("make-up 6", new LineSizing.Size(0.075, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.2, 1));
        out.put(QUENCH, new LineSizing.Size(0.1, 1));
        out.put(INTERSTAGE, new LineSizing.Size(0.075, 1));
        out.put(QUENCH_2, new LineSizing.Size(0.1, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(HYDROGEN, new LineSizing.Size(0.2, 1));
        out.put("hot oil 1", new LineSizing.Size(0.15, 1));
        out.put("hot oil 2", new LineSizing.Size(0.2, 1));
        out.put("hot oil 3", new LineSizing.Size(0.15, 1));
        out.put("hot oil 4", new LineSizing.Size(0.1, 2));
        out.put("cold oil 1", new LineSizing.Size(0.05, 1));
        out.put("cold oil 2", new LineSizing.Size(0.075, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.05, 1));
        out.put("cold oil 3", new LineSizing.Size(0.05, 1));
        out.put("cold oil 4", new LineSizing.Size(0.025, 2));
        out.put("hot flash gas 1", new LineSizing.Size(0.15, 1));
        out.put("hot flash gas 2", new LineSizing.Size(0.15, 1));
        out.put(STRIPPER_FEED, new LineSizing.Size(0.25, 1));
        out.put(OFF_GAS, new LineSizing.Size(0.15, 1));
        out.put(NAPHTHA, new LineSizing.Size(0.05, 1));
        out.put(OVERHEAD_WATER, new LineSizing.Size(0.05, 1));
        out.put(STRIPPED, new LineSizing.Size(0.25, 1));
        out.put("stripped oil 2", new LineSizing.Size(0.2, 1));
        out.put("stripped oil 3", new LineSizing.Size(0.15, 1));
        out.put(FRACTIONATOR_FEED, new LineSizing.Size(0.15, 1));
        out.put(DISTILLATE, new LineSizing.Size(0.075, 1));
        out.put(FRACTIONATOR_WATER, new LineSizing.Size(0.05, 1));
        out.put(FUEL_OIL, new LineSizing.Size(0.25, 1));
        out.put(SheetSizing.member(STRIPPER, "overhead"), new LineSizing.Size(0.3, 1));
        out.put(SheetSizing.member(STRIPPER, "receiver out"), new LineSizing.Size(0.075, 1));
        out.put(SheetSizing.member(STRIPPER, "pump out"), new LineSizing.Size(0.075, 1));
        out.put(SheetSizing.member(STRIPPER, "reflux"), new LineSizing.Size(0.05, 1));
        out.put(SheetSizing.member(FRACTIONATOR, "overhead"), new LineSizing.Size(0.35, 1));
        out.put(SheetSizing.member(FRACTIONATOR, "receiver out"), new LineSizing.Size(0.15, 1));
        out.put(SheetSizing.member(FRACTIONATOR, "pump out"), new LineSizing.Size(0.1, 1));
        out.put(SheetSizing.member(FRACTIONATOR, "reflux"), new LineSizing.Size(0.075, 1));
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82406, 318.118, 1.38105E7, 3.22117E-10));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0533994, 323.573, 1.38E7, 5.14242E-6));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6834, 328.495, 1.38098E7, 1.10424E-8));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0549757, 319.583, 600000.0, 1.1486E-5));
        out.put(OFF_GAS, new HydroUnit.Product(0.429986, 318.15, 300000.0, 2.99732E-5));
        out.put(NAPHTHA, new HydroUnit.Product(1.13815, 318.15, 300000.0, 7.26883E-5));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.06485, 318.15, 300000.0, 0.0));
        out.put(DISTILLATE, new HydroUnit.Product(2.79431, 318.15, 160000.0, 9.84488E-6));
        out.put(FRACTIONATOR_WATER, new HydroUnit.Product(1.26107, 318.15, 160000.0, 0.0));
        out.put(FUEL_OIL, new HydroUnit.Product(27.0509, 584.349, 171569.0, 1.15039E-4));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82241, 318.111, 1.38105E7, 2.52952E-9));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0575878, 323.623, 1.38E7, 4.03109E-5));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6901, 328.417, 1.38098E7, 8.83416E-8));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0776074, 318.781, 600000.0, 8.73139E-5));
        out.put(OFF_GAS, new HydroUnit.Product(0.477663, 318.15, 300000.0, 2.38188E-4));
        out.put(NAPHTHA, new HydroUnit.Product(1.35819, 318.15, 300000.0, 7.81675E-4));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.0644, 318.15, 300000.0, 0.0));
        out.put(DISTILLATE, new HydroUnit.Product(2.81127, 318.15, 160000.0, 1.48302E-4));
        out.put(FRACTIONATOR_WATER, new HydroUnit.Product(1.26107, 318.15, 160000.0, 0.0));
        out.put(FUEL_OIL, new HydroUnit.Product(26.746, 583.416, 171602.0, 0.00109486));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(FEED_PREHEAT, 0.489, 0.453, 0.521, 0.498));
        return out;
    }

    /** The settled sheet with its sizes and results, fresh catalyst: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u400.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }

    /** T-402's rig on {@code s} ({@link HydroUnit#options(HydroUnit.Tower, HydroUnit.Sized)}): its feed from the two oils' drums, its bottoms to D-405. */
    public static CrudeUnitPlant.Options stripper(MaterialCatalog catalog, HydroUnit.Sized s) {
        var steam = new V3SteamFeedSpec(STRIPPER_TRAYS + 1, HydroUnit.DESIGN_MARGIN * STRIPPER_STEAM, STEAM_TEMPERATURE);
        return HydroUnit.options(new HydroUnit.Tower(STRIPPER, HydroUnit.design(catalog, s.column(STRIPPER), HydroUnitSheets.residueStripper(), steam), STRIPPER_FEED,
                Map.of("offgas", OFF_GAS, "distillate", NAPHTHA, "water", OVERHEAD_WATER, CrudeUnitPlant.BOTTOMS, STRIPPED)), s);
    }

    /** T-403's, its feed from H-402. No gas leaves its receiver at the set points: that outlet has the distillate's bore. */
    public static CrudeUnitPlant.Options fractionator(MaterialCatalog catalog, HydroUnit.Sized s) {
        var steam = new V3SteamFeedSpec(FRACTIONATOR_TRAYS + 1, HydroUnit.DESIGN_MARGIN * FRACTIONATOR_STEAM, STEAM_TEMPERATURE);
        return HydroUnit.options(new HydroUnit.Tower(FRACTIONATOR, HydroUnit.design(catalog, s.column(FRACTIONATOR), HydroUnitSheets.residueFractionator(), steam), FRACTIONATOR_FEED,
                Map.of("offgas", DISTILLATE, "distillate", DISTILLATE, "water", FRACTIONATOR_WATER, CrudeUnitPlant.BOTTOMS, FUEL_OIL)), s);
    }

    /** R-401 as it is ordered, its catalysts not loaded. */
    public static ReactorDesign reactor() {
        return HydroUnitSheets.reactor(REACTOR_DIAMETER, REACTOR_PRESSURE, BEDS, QUENCH_FLOWS, QUENCH_CAPACITY, HydroCatalysts::design);
    }

    /** R-402, as {@link #reactor}. */
    public static ReactorDesign secondReactor() {
        return HydroUnitSheets.reactor(REACTOR_DIAMETER, SECOND_PRESSURE, SECOND_BEDS, SECOND_QUENCH_FLOWS, QUENCH_CAPACITY, HydroCatalysts::design);
    }
}

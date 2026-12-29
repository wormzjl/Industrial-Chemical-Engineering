package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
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
 * U-400, the reaction test world's residue hydrotreater (batch 2026-12-23-test-world-hydroprocessing, P2b): its tags, streams, set
 * points and sizes. 32 kg/s of atmospheric residue meets 1,270 mol/s of purified hydrogen at 150 bar over a demetallation guard, an
 * active demetallation grade and two beds of desulfurisation catalyst. What leaves is separated hot and cold at pressure and
 * flashed with steam: low-sulfur fuel oil and a distillate. The flowsheet is {@link HydroUnitSheets#residue}.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase}
 * the settled sheet. {@code HydroResidueUnitTest} makes both again.
 */
public final class HydroResidueUnit {
    private HydroResidueUnit() {}

    /** The unit's tags. */
    public static final String CHARGE_PUMP = "P-401", FEED_EXCHANGER = "E-401", HEATER = "H-401", REACTOR = "R-401", SECOND_REACTOR = "R-402", HYDROGEN_EXCHANGER = "E-402", HOT_SEPARATOR = "D-401",
            GAS_COOLER = "A-401", COLD_SEPARATOR = "D-402", COMPRESSOR = "K-401", HOT_LETDOWN = "V-401", HOT_FLASH = "D-403", COLD_LETDOWN = "V-402", COLD_FLASH = "D-404",
            HOT_OIL_VALVE = "V-403", FLASH_GAS_VALVE = "V-404", COLD_OIL_VALVE = "V-405", STEAM_FLASH = "D-405", OVERHEAD_COOLER = "A-402", OVERHEAD_DRUM = "D-406", DISTILLATE_PUMP = "P-402", WATER_PUMP = "P-403", WASH_PUMP = "P-404";
    /** The sheet's joints, which the plant pipes as tees; the feed exchanger's bypass leaves at one and comes back at the other. */
    static final String WASH_MIXER = "M-401", MAKEUP_MIXER = "M-402", BYPASS_MIXER = "M-403", STEAM_MIXER = "M-404", OVERHEAD_MIXER = "M-405", PURGE_SPLIT = "S-401", QUENCH_SPLIT = "S-402",
            BYPASS_SPLIT = "S-403";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "RESIDUE FEED", WASH_WATER = "WASH WATER", MAKEUP = "MAKE-UP HYDROGEN", STEAM = "FLASH STEAM", SOUR_WATER = "SOUR WATER",
            FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS", OVERHEAD_WATER = "OVERHEAD WATER", DISTILLATE = "DISTILLATE", FUEL_OIL = "FUEL OIL";
    /** The water outlets that stay dry at the set points. */
    static final String HOT_WATER = "HOT SEPARATOR WATER", HOT_FLASH_WATER = "HOT FLASH WATER", COLD_FLASH_WATER = "COLD FLASH WATER", STEAM_FLASH_WATER = "STEAM FLASH WATER";
    /** The streams at the reactor's four nozzles, the effluent round the feed exchanger, the treated gas at the compressor, the whole gas after the make-up. */
    public static final String CHARGE = "charge", HYDROGEN = "hydrogen 2", QUENCH = "quench 1", EFFLUENT = "effluent 1", BYPASS = "effluent bypass", RECYCLE = "recycle 1", TREAT_GAS = "treat gas";
    /** R-401's effluent, which is R-402's feed; the cold gas between the two; R-402's quench. */
    public static final String BETWEEN = "reactor effluent 1", INTERSTAGE = "hydrogen 3", QUENCH_2 = "quench 2";
    /** The wash water behind its pump; the overhead drum's water ahead of its own. */
    static final String WASHED = "wash", WATER_SUCTION = "overhead water 1";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The share of the crude unit's residue this unit takes: what the vacuum unit leaves. */
    public static final double FEED_SHARE = 1 / 3.0;
    /** The feed at the unit's edge; the charge pump's discharge, over the exchanger, the heater's coils and the reactor. */
    public static final double FEED_PRESSURE = 1.5e5, CHARGE_PRESSURE = 163.5e5;
    /** The oil out of the feed-effluent exchanger, which its bypass holds: the heater always has 50 K to add. */
    public static final double FEED_PREHEAT = 586.15;
    /** The catalyst hours the aged case runs at. */
    public static final double COKED_HOURS = 1000;
    /** The oil out of the heater: on fresh catalyst, and after {@link #COKED_HOURS}. With the hydrogen it comes to the first bed at 356 and 376 °C. */
    public static final double REACTOR_INLET = 636.15, COKED_INLET = 658.15;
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
    public static final List<Double> QUENCH_FLOWS = List.of(.2, .3), SECOND_QUENCH_FLOWS = List.of(.5, .5);
    public static final double INTERSTAGE_FLOW = .4, QUENCH_CAPACITY = 5;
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
    /** The gas loop: the compressor's discharge, what the plant's own takes its gas to, and its set flow; the make-up: what reacts and dissolves, and 1 % of the recycle for the purge; and on 500 h old catalyst, which takes less. */
    public static final double LOOP_PRESSURE = 154e5, RECYCLE_FLOW = 1060, MAKEUP_FLOW = 195, COKED_MAKEUP_FLOW = 170;
    /** The make-up's compression from U-800's header, into the recycle compressor's discharge. */
    public static final MakeupTrain TRAIN = MakeupTrain.of("K-402", "A-403", LOOP_PRESSURE);
    /** The cold separator's gas near its rest, mol/s: the sheet's first estimate. The beds make methane, and the purge takes 1 % of it a round. */
    static final Map<String, Double> LOOP_GAS = HydroUnitSheets.inOrder(Map.entry("Hydrogen", 862.0), Map.entry("HydrogenSulfide", 16.2), Map.entry("Methane", 55.7), Map.entry("Ethane", 14.4), Map.entry("Propane", 5.3),
            Map.entry("N-butane", 1.5), Map.entry("N-pentane", 1.1), Map.entry("CarbonMonoxide", 5.1), Map.entry("Nitrogen", .16));
    /**
     * The two low-pressure drums, the steam flash, the overhead drum, the distillate at the unit's edge. The overhead is cooled to 55 °C: colder, Size all
     * gives A-402 one path through its bays, which loses more than the 0.2 bar between the flash and the drum.
     */
    public static final double FLASH_PRESSURE = 6e5, STEAM_FLASH_PRESSURE = 1.6e5, OVERHEAD_TEMPERATURE = 328.15, OVERHEAD_PRESSURE = 1.4e5, DISTILLATE_PRESSURE = 5e5;
    /** The overhead drum's water behind its pump: the drum stands under the sour water's line to U-700. */
    public static final double OVERHEAD_WATER_PRESSURE = 2.8e5;
    /** The steam the flash strips the fuel oil's hydrogen sulfide with. */
    public static final double STEAM_FLOW = 60, STEAM_TEMPERATURE = 623.15;
    /** The share of the effluent the sheet sends round the feed exchanger. */
    public static final double BYPASS_SHARE = .4;

    // -- sizes, as Size all gives them --
    /**
     * U-400's sizes: what the simulator's Size all gave on 2026-12-26 (with hydrogen sulfide's ionisation; {@link #kept} names what it gives otherwise now), each item the larger of the fresh and the 500 h case.
     * H-401 fires most at 500 h, not on the cold start. The reactor's catalysts are the bundled catalog's.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), null, fresh(), coked());

    /** What E-401's bypass valve passes to hold {@link #FEED_PREHEAT}. */
    public static final Map<String, HydroUnit.Bypass> BYPASSES = Collections.unmodifiableMap(bypasses());

    /**
     * The sheet's facts: K-401 and the rich solvent's line stay as the plant has them. Size all gives the frame another size since the separator stands at the absorber's pressure (2026-12-27).
     */
    static SizingFacts kept() {
        var facts = SizingFacts.NONE.with(COMPRESSOR, new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, UnitType.PISTON, SIZED.size(COMPRESSOR), null, new JsonObject(), new JsonObject()));
        return LoopAbsorber.kept(facts, SIZED, List.of(LoopAbsorber.RICH));
    }

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.15));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 4.5, 9));
        out.put(REACTOR, new ReactorSizing.Size(reactor()));
        out.put(SECOND_REACTOR, new ReactorSizing.Size(secondReactor()));
        out.put(HYDROGEN_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 5));
        out.put(HOT_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 8, false));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 4));
        out.put(GAS_COOLER, new AirCoolerSizing.Size(2.5, 5, new ProcessUnit.Bank(3, 4), 1));
        out.put(COLD_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.2, 2));
        out.put(HOT_LETDOWN, new ValveSizing.Size(0.15));
        out.put(HOT_FLASH, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 7, false));
        out.put(HOT_OIL_VALVE, new ValveSizing.Size(0.15));
        out.put(COLD_LETDOWN, new ValveSizing.Size(0.075));
        out.put(COLD_FLASH, new DrumSizing.Size(UnitType.STANDING_DRUM, 1.0, 3, false));
        out.put(COLD_OIL_VALVE, new ValveSizing.Size(0.075));
        out.put(STEAM_FLASH, new DrumSizing.Size(UnitType.STANDING_DRUM, 2.0, 7, false));
        out.put(FLASH_GAS_VALVE, new ValveSizing.Size(0.15));
        out.put(OVERHEAD_COOLER, new AirCoolerSizing.Size(2.5, 5, new ProcessUnit.Bank(2, 3), 1));
        out.put(OVERHEAD_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, true));
        out.put(DISTILLATE_PUMP, new PumpSizing.Size(0.05));
        out.put(WATER_PUMP, new PumpSizing.Size(0.05));
        out.put(WASH_PUMP, new PumpSizing.Plunger(2));
        out.put("K-402", new CompressorSizing.Size(UnitType.PISTON, 0.3, 2));
        out.put("A-403", new AirCoolerSizing.Size(6.0, 12, new ProcessUnit.Bank(1, 1), 1));
        out.put("K-403", new CompressorSizing.Size(UnitType.PISTON, 0.15, 4));
        out.put("A-404", new AirCoolerSizing.Size(6.0, 12, new ProcessUnit.Bank(1, 1), 1));
        out.put("K-404", new CompressorSizing.Size(UnitType.PISTON, 0.15, 2));
        out.put("A-405", new AirCoolerSizing.Size(6.0, 12, new ProcessUnit.Bank(1, 1), 1));
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(144.765, 1871.73));
        out.put(DISTILLATE_PUMP, new HydroUnit.Pump(21.6297, 43.0385));
        out.put(WATER_PUMP, new HydroUnit.Pump(4.07225, 14.4847));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(5046540.0, 0.075));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, new LineSizing.Size(0.2, 1));
        out.put("feed 1", new LineSizing.Size(0.15, 1));
        out.put("feed 2", new LineSizing.Size(0.15, 1));
        out.put(CHARGE, new LineSizing.Size(0.15, 1));
        out.put(EFFLUENT, new LineSizing.Size(0.25, 1));
        out.put(BYPASS, new LineSizing.Size(0.15, 1));
        out.put("effluent 2", new LineSizing.Size(0.2, 1));
        out.put("effluent 3", new LineSizing.Size(0.2, 1));
        out.put("effluent 4", new LineSizing.Size(0.25, 1));
        out.put("effluent 5", new LineSizing.Size(0.25, 1));
        out.put("hot gas 1", new LineSizing.Size(0.25, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.075, 1));
        out.put(WASHED, new LineSizing.Size(0.05, 1));
        out.put("hot gas 2", new LineSizing.Size(0.2, 1));
        out.put("hot gas 3", new LineSizing.Size(0.15, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.PURGE, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.2, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.1, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.15, 1));
        out.put(RECYCLE, new LineSizing.Size(0.2, 1));
        out.put("recycle 2", new LineSizing.Size(0.2, 1));
        out.put(MAKEUP, new LineSizing.Size(0.2, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.2, 1));
        out.put(QUENCH, new LineSizing.Size(0.15, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(HYDROGEN, new LineSizing.Size(0.15, 1));
        out.put("hot oil 1", new LineSizing.Size(0.15, 1));
        out.put("hot oil 2", new LineSizing.Size(0.25, 1));
        out.put("hot oil 3", new LineSizing.Size(0.15, 1));
        out.put("hot oil 4", new LineSizing.Size(0.15, 1));
        out.put("cold oil 1", new LineSizing.Size(0.075, 1));
        out.put("cold oil 2", new LineSizing.Size(0.075, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.05, 1));
        out.put("cold oil 3", new LineSizing.Size(0.075, 1));
        out.put("cold oil 4", new LineSizing.Size(0.05, 1));
        out.put(STEAM, new LineSizing.Size(0.25, 1));
        out.put("flash feed", new LineSizing.Size(0.35, 1));
        out.put(FUEL_OIL, new LineSizing.Size(0.15, 1));
        out.put("hot flash gas 1", new LineSizing.Size(0.15, 1));
        out.put("hot flash gas 2", new LineSizing.Size(0.2, 1));
        out.put("steam flash vapour", new LineSizing.Size(0.3, 1));
        out.put("overhead 1", new LineSizing.Size(0.35, 1));
        out.put("overhead 2", new LineSizing.Size(0.2, 1));
        out.put(OFF_GAS, new LineSizing.Size(0.15, 1));
        out.put(WATER_SUCTION, new LineSizing.Size(0.05, 1));
        out.put(OVERHEAD_WATER, new LineSizing.Size(0.05, 1));
        out.put("distillate 1", new LineSizing.Size(0.1, 1));
        out.put(DISTILLATE, new LineSizing.Size(0.075, 1));
        out.put(LoopAbsorber.TREATED, new LineSizing.Size(0.2, 1));
        out.put("make-up 1", new LineSizing.Size(0.15, 1));
        out.put("make-up 2", new LineSizing.Size(0.15, 1));
        out.put("make-up 3", new LineSizing.Size(0.15, 1));
        out.put("make-up 4", new LineSizing.Size(0.15, 1));
        out.put("make-up 5", new LineSizing.Size(0.1, 1));
        out.put("make-up 6", new LineSizing.Size(0.1, 1));
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82148, 318.143, 1.38105E7, 2.21884e-10));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.0368296, 323.352, 1.38E7, 0.00000426998));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6657, 329.194, 1.38098E7, 7.72004e-9));
        out.put(FLASH_GAS, new HydroUnit.Product(0.044669, 322.445, 600000.0, 0.0000104982));
        out.put(FUEL_OIL, new HydroUnit.Product(27.0587, 579.894, 160000.0, 0.000322843));
        out.put(OFF_GAS, new HydroUnit.Product(0.354332, 327.638, 140000.0, 0.0000325401));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.0121, 327.638, OVERHEAD_WATER_PRESSURE, 1.59102e-10));
        out.put(DISTILLATE, new HydroUnit.Product(4.35382, 327.888, 500000.0, 0.0000600602));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.82077, 318.152, 1.38105E7, 6.35732e-10));
        out.put(LoopAbsorber.PURGE, new HydroUnit.Product(0.034103, 323.382, 1.38E7, 0.0000115869));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6674, 329.084, 1.38098E7, 2.22787e-8));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0603618, 321.828, 600000.0, 0.0000279657));
        out.put(FUEL_OIL, new HydroUnit.Product(26.6564, 580.363, 160000.0, 7.68133E-4));
        out.put(OFF_GAS, new HydroUnit.Product(0.405312, 327.679, 140000.0, 0.0000909118));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.00986, 327.679, OVERHEAD_WATER_PRESSURE, 4.91761e-10));
        out.put(DISTILLATE, new HydroUnit.Product(4.65887, 327.922, 500000.0, 0.000162282));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(FEED_PREHEAT, 0.758, 0.715, 0.765, 0.726));
        return out;
    }

    /** The settled sheet with its sizes and results, fresh catalyst: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u400.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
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

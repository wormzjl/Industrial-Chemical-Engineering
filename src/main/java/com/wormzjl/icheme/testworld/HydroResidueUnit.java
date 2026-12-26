package com.wormzjl.icheme.testworld;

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
    public static final String CHARGE_PUMP = "P-401", FEED_EXCHANGER = "E-401", HEATER = "H-401", REACTOR = "R-401", HYDROGEN_EXCHANGER = "E-402", HOT_SEPARATOR = "D-401",
            GAS_COOLER = "A-401", COLD_SEPARATOR = "D-402", PURIFIER = "X-401", COMPRESSOR = "K-401", HOT_LETDOWN = "V-401", HOT_FLASH = "D-403", COLD_LETDOWN = "V-402", COLD_FLASH = "D-404",
            HOT_OIL_VALVE = "V-403", FLASH_GAS_VALVE = "V-404", COLD_OIL_VALVE = "V-405", STEAM_FLASH = "D-405", OVERHEAD_COOLER = "A-402", OVERHEAD_DRUM = "D-406", DISTILLATE_PUMP = "P-402";
    /** The sheet's joints, which the plant pipes as tees; the feed exchanger's bypass leaves at one and comes back at the other. */
    static final String WASH_MIXER = "M-401", MAKEUP_MIXER = "M-402", BYPASS_MIXER = "M-403", STEAM_MIXER = "M-404", OVERHEAD_MIXER = "M-405", PURGE_SPLIT = "S-401", QUENCH_SPLIT = "S-402",
            BYPASS_SPLIT = "S-403";

    /** The streams across the unit's edge that carry a flow at the set points. */
    public static final String FEED = "RESIDUE FEED", WASH_WATER = "WASH WATER", MAKEUP = "MAKE-UP HYDROGEN", STEAM = "FLASH STEAM", PURGE = "PURGE GAS", PURIFIER_OFF_GAS = "PURIFIER OFF GAS", SOUR_WATER = "SOUR WATER",
            FLASH_GAS = "FLASH GAS", OFF_GAS = "OFF GAS", OVERHEAD_WATER = "OVERHEAD WATER", DISTILLATE = "DISTILLATE", FUEL_OIL = "FUEL OIL";
    /** The water outlets that stay dry at the set points. */
    static final String HOT_WATER = "HOT SEPARATOR WATER", HOT_FLASH_WATER = "HOT FLASH WATER", COLD_FLASH_WATER = "COLD FLASH WATER", STEAM_FLASH_WATER = "STEAM FLASH WATER";
    /** The streams at the reactor's four nozzles, the effluent round the feed exchanger, the separator's gas at the purifier, the purified recycle at the compressor, the whole gas after the make-up. */
    public static final String CHARGE = "charge", HYDROGEN = "hydrogen 2", QUENCH = "quench", EFFLUENT = "effluent 1", BYPASS = "effluent bypass", PURIFIER_FEED = "purifier feed", RECYCLE = "recycle 1", TREAT_GAS = "treat gas";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The share of the crude unit's residue this unit takes: what the vacuum unit leaves. */
    public static final double FEED_SHARE = 1 / 3.0;
    /** The feed at the unit's edge; the charge pump's discharge, over the exchanger, the heater's coils and the reactor. */
    public static final double FEED_PRESSURE = 1.5e5, CHARGE_PRESSURE = 162e5;
    /** The oil out of the feed-effluent exchanger, which its bypass holds: the heater always has 30 K to add. */
    public static final double FEED_PREHEAT = 547.15;
    /** The catalyst hours the aged case runs at: a residue's coke and metals wear a bed much faster than a gas oil's. On older catalyst the oil would have to be hotter, and the hot separator would pass its 340 °C as the unit starts. */
    public static final double COKED_HOURS = 500;
    /** The oil out of the heater: on fresh catalyst, and after {@link #COKED_HOURS}. Fresh catalyst at the second runs away: the beds pass 500 °C and take more hydrogen than the make-up brings. */
    public static final double REACTOR_INLET = 577.15, COKED_INLET = 601.15;
    /** The reactor: its diameter, its beds from the top with their catalysts, its outlet's pressure. */
    public static final double REACTOR_DIAMETER = 4, REACTOR_PRESSURE = 150e5;
    /** The mod's own residue desulfurisation catalyst, from the catalog. */
    public static final String DESULFURISATION = "residue_desulfurisation";
    public static final List<HydroUnitSheets.Bed> BEDS = List.of(new HydroUnitSheets.Bed(7, HydroCatalysts.GUARD), new HydroUnitSheets.Bed(4, HydroCatalysts.ACTIVE_HDM),
            new HydroUnitSheets.Bed(3, DESULFURISATION), new HydroUnitSheets.Bed(7, DESULFURISATION));
    /** The quench under each bed but the last, from the top: its valves' sets and capacity; the share of the treat gas its line takes on the sheet. */
    public static final List<Double> QUENCH_FLOWS = List.of(.135, .54, .855);
    public static final double QUENCH_CAPACITY = 5, QUENCH_SHARE = .65;
    /** The hydrogen out of its exchanger. */
    public static final double HYDROGEN_PREHEAT = 573.15;
    /** The hot high-pressure separator, and the cold one, which the purge valve holds. */
    public static final double HOT_PRESSURE = 147.5e5, COLD_TEMPERATURE = 318.15, COLD_PRESSURE = 145e5;
    /** The wash water ahead of the air cooler, which dissolves the ammonium salts; the water's and the make-up hydrogen's temperature. */
    public static final double WASH_FLOW = 100, SUPPLY_TEMPERATURE = 313.15;
    /** The absorber ahead of the purifier. */
    public static final LoopAbsorber ABSORBER = new LoopAbsorber("T-401", "U-400", 2, 144.6e5);
    /** The purifier: its product's set pressure, over its drop and its feed line's under the absorber; the gas that gives the compressor its set flow. */
    public static final double PURIFIER_PRESSURE = 144e5, PURIFIER_FLOW = 973.4;
    /** The gas loop: the compressor's discharge and set flow, the make-up: what reacts, dissolves and leaves with the off gas, and 3 % of itself for the purge; and on 500 h old catalyst, which takes less. */
    public static final double LOOP_PRESSURE = 160e5, RECYCLE_FLOW = 938, MAKEUP_FLOW = 335.1, COKED_MAKEUP_FLOW = 313.8;
    /**
     * The two low-pressure drums, the steam flash, the overhead drum, the distillate at the unit's edge. The overhead is cooled to 55 °C: colder, Size all
     * gives A-402 one path through its bays, which loses more than the 0.2 bar between the flash and the drum.
     */
    public static final double FLASH_PRESSURE = 6e5, STEAM_FLASH_PRESSURE = 1.6e5, OVERHEAD_TEMPERATURE = 328.15, OVERHEAD_PRESSURE = 1.4e5, DISTILLATE_PRESSURE = 5e5;
    /** The steam the flash strips the fuel oil's hydrogen sulfide with. */
    public static final double STEAM_FLOW = 60, STEAM_TEMPERATURE = 623.15;
    /** The share of the effluent the sheet sends round the feed exchanger. */
    public static final double BYPASS_SHARE = .4;

    // -- sizes, as Size all gives them --
    /**
     * U-400's sizes: what the simulator's Size all gave on 2026-12-26 (with hydrogen sulfide's ionisation), each item the larger of the fresh and the 500 h case.
     * H-401 fires most at 500 h, not on the cold start. The reactor's catalysts are the bundled catalog's.
     */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), pumps(), lines(), fires(), null, fresh(), coked());

    /** What E-401's bypass valve passes to hold {@link #FEED_PREHEAT}. */
    public static final Map<String, HydroUnit.Bypass> BYPASSES = Collections.unmodifiableMap(bypasses());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.15));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 4.5, 9));
        out.put(REACTOR, new ReactorSizing.Size(reactor()));
        out.put(HYDROGEN_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 8, ExchangerType.CROSSFLOW));
        out.put(HOT_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 8, false));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 3));
        out.put(GAS_COOLER, new AirCoolerSizing.Size(4.5, 9, new ProcessUnit.Bank(1, 3), 1));
        out.put(COLD_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 3.0, 8, true));
        out.put(PURIFIER, new AdsorberSizing.Size(1.8, 2));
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
        return out;
    }

    private static Map<String, HydroUnit.Pump> pumps() {
        var out = new LinkedHashMap<String, HydroUnit.Pump>();
        out.put(CHARGE_PUMP, new HydroUnit.Pump(144.765, 1871.73));
        out.put(DISTILLATE_PUMP, new HydroUnit.Pump(24.9864, 42.9428));
        return out;
    }

    private static Map<String, HydroUnit.Fire> fires() {
        var out = new LinkedHashMap<String, HydroUnit.Fire>();
        out.put(HEATER, new HydroUnit.Fire(4772910.0, 0.075));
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
        out.put("hot gas 1", new LineSizing.Size(0.2, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.05, 1));
        out.put("hot gas 2", new LineSizing.Size(0.15, 1));
        out.put("hot gas 3", new LineSizing.Size(0.15, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put("separator gas", new LineSizing.Size(0.15, 1));
        out.put(PURGE, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.15, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.1, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.15, 1));
        out.put(PURIFIER_FEED, new LineSizing.Size(0.15, 1));
        out.put(PURIFIER_OFF_GAS, new LineSizing.Size(0.15, 1));
        out.put(RECYCLE, new LineSizing.Size(0.15, 1));
        out.put("recycle 2", new LineSizing.Size(0.15, 1));
        out.put(MAKEUP, new LineSizing.Size(0.1, 1));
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
        out.put(OVERHEAD_WATER, new LineSizing.Size(0.05, 1));
        out.put("distillate 1", new LineSizing.Size(0.15, 1));
        out.put(DISTILLATE, new LineSizing.Size(0.075, 1));
        return out;
    }

    private static Map<String, HydroUnit.Product> fresh() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.80266, 318.190, 14500000.0, 1.60994e-10));
        out.put(PURGE, new HydroUnit.Product(0.0252644, 318.190, 14500000.0, 3.45166e-6));
        out.put(PURIFIER_OFF_GAS, new HydroUnit.Product(0.359326, 323.729, 500000.0, 2.66088e-5));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6511, 329.418, 14469800.0, 5.44835e-9));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0252268, 324.551, 600000.0, 1.14853e-5));
        out.put(FUEL_OIL, new HydroUnit.Product(26.2100, 584.329, 160000.0, 0.000147808));
        out.put(OFF_GAS, new HydroUnit.Product(0.263919, 327.732, 140000.0, 2.89717e-5));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.01028, 327.732, 140000.0, 1.07094e-10));
        out.put(DISTILLATE, new HydroUnit.Product(5.04089, 327.966, 500000.0, 3.56370e-5));
        return out;
    }

    private static Map<String, HydroUnit.Product> coked() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(SOUR_WATER, new HydroUnit.Product(1.80175, 318.191, 14500000.0, 5.18650e-10));
        out.put(PURGE, new HydroUnit.Product(0.0221266, 318.191, 14500000.0, 1.11151e-5));
        out.put(PURIFIER_OFF_GAS, new HydroUnit.Product(0.367401, 323.700, 500000.0, 8.40693e-5));
        out.put(LoopAbsorber.RICH, new HydroUnit.Product(14.6525, 329.438, 14469800.0, 1.75525e-8));
        out.put(FLASH_GAS, new HydroUnit.Product(0.0280828, 324.539, 600000.0, 3.68829e-5));
        out.put(FUEL_OIL, new HydroUnit.Product(25.8169, 587.230, 160000.0, 0.000468685));
        out.put(OFF_GAS, new HydroUnit.Product(0.269323, 327.779, 140000.0, 9.53962e-5));
        out.put(OVERHEAD_WATER, new HydroUnit.Product(1.00936, 327.779, 140000.0, 3.57305e-10));
        out.put(DISTILLATE, new HydroUnit.Product(5.39633, 328.006, 500000.0, 0.000113758));
        return out;
    }

    private static Map<String, HydroUnit.Bypass> bypasses() {
        var out = new LinkedHashMap<String, HydroUnit.Bypass>();
        out.put(FEED_EXCHANGER, new HydroUnit.Bypass(FEED_PREHEAT, 0.757, 0.669, 0.767, 0.692));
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
        return HydroUnitSheets.reactor(REACTOR_DIAMETER, REACTOR_PRESSURE, BEDS, QUENCH_FLOWS, QUENCH_CAPACITY, name -> HydroUnitSheets.design(MaterialCatalog.bundled(), name));
    }
}

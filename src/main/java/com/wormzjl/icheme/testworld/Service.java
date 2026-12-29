package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.LinePaint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The test worlds' colour code (owner, 2026-12-25: "Equipment & lines in the test world needs to be colored base on their
 * function"). A line is painted by what it carries, an equipment's body by what it does ({@link #equipment}), so a stream can be
 * followed across a unit and a machine told apart from afar. Every colour but the vessels' silver is one of the paint page's
 * swatches ({@link Paint#PALETTE}), so a player matches a new line to the plant's. Water green, oil brown, gas yellow and
 * steam white follow the usual pipe codes (BS 1710, GB 7231), hydrogen red its cylinders'.
 *
 * <p>Each unit names its lines; {@link #crude}, {@link #vacuum}, {@link #diesel}, {@link #residue}, {@link #cracker} and {@link #treating} say what
 * a unit's line of that name carries, null for a name none of them knows. Flanges stay bare steel.
 */
enum Service {
    /** Crude oil, and the oil a unit is there to treat, up to its reactor or column: oxide red. */
    FEED_OIL("3009"),
    /** Residue and fuel oil: anthracite grey. */
    HEAVY_OIL("7016"),
    /** Distilled or treated oil, its vapour on the way to a condenser, and a column's own circuits: light ivory. */
    OIL("1015"),
    /** What leaves a hydroprocessing reactor, oil and gas together, to its separator: pure orange. */
    EFFLUENT("2004"),
    /** Hydrogen and the gas loop round a reactor: flame red. */
    HYDROGEN("3000"),
    /** Fuel gas, and every gas that leaves a unit for the fuel gas main: traffic yellow. */
    FUEL_GAS("1023"),
    /** Steam: pure white. */
    STEAM("9010"),
    /** Clean water: cooling, boiler feed, makeup and wash water: reseda green. */
    WATER("6011"),
    /** Used water: sour water, brine, blowdown: moss green. */
    WASTE_WATER("6005"),
    /** Nitrogen: sky blue. */
    NITROGEN("5015"),
    /** An amine solution, lean or rich: gentian blue. */
    SOLVENT("5010");

    /** Neutral gray support steel, under every body colour. */
    private static final int STRUCTURE = 0xA6ADAE;
    /** Light silver, the common finish of plant vessels (owner, 2026-12-11: "a bit more metallic"). */
    private static final int SILVER = 0xC9CBCA;

    private final LinePaint paint;

    Service(String ral) {
        paint = new LinePaint(ral(ral), Paint.BARE);
    }

    /** The line's finish: the service's colour on the pipe, bare flanges. */
    LinePaint paint() {
        return paint;
    }

    private static int ral(String number) {
        for (var swatch : Paint.PALETTE) if (swatch.ral().equals(number)) return swatch.rgb();
        throw new IllegalArgumentException("No swatch RAL " + number);
    }

    /**
     * The paint of a {@code kind} by what it does: what moves a fluid sky blue, what fires grey aluminium, as heat-resistant
     * paint is (owner, 2026-12-25, on oxide red: "looks a bit off"), what exchanges heat reseda green, what reacts or purifies
     * pure orange, what stores pure white, what makes or carries power gentian blue, and what separates, the columns and the
     * drums, light silver.
     */
    static Paint equipment(EquipmentShape.Kind kind) {
        return new Paint(switch (kind) {
            case PUMP, PLUNGER_PUMP, COMPRESSOR, CENTRIFUGAL_COMPRESSOR, LIQUID_RING_PUMP, DRY_SCREW_PUMP, EJECTOR, MOTOR, GEARBOX -> ral("5015");
            case VERTICAL_HEATER, CABIN_HEATER, SHELL_BOILER, FLUIDIZED_BED_BOILER, GRATE_BOILER, FLARE_STACK, STEEL_STACK, BRICK_CHIMNEY -> ral("9007");
            case EXCHANGER, KETTLE, AIR_COOLER, INDUCED_DRAFT_COOLING_TOWER, NATURAL_DRAFT_COOLING_TOWER -> ral("6011");
            case STIRRED_REACTOR, TRICKLE_BED_REACTOR, EBULLATED_BED_REACTOR, ADSORBER, FCC_CONVERTER, DELAYED_COKER, FLUIDIZED_BED_GASIFIER,
                    FIXED_BED_GASIFIER -> ral("2004");
            case TANK, SPHERE, FLUID_CONVERTER, GAS_CONVERTER -> ral("9010");
            case STEAM_TURBINE, COMBUSTION_ENGINE, GAS_TURBINE, GENERATOR, SUBSTATION -> ral("5010");
            case COLUMN, DRUM, CYCLONE, DESALTER, BATCH_STILL -> SILVER;
        }, STRUCTURE);
    }

    private static final Map<String, Service> CRUDE = Map.ofEntries(
            Map.entry(CrudeUnitPlant.CRUDE, FEED_OIL), Map.entry("feed", FEED_OIL), Map.entry(CrudeUnitPlant.CHARGE, FEED_OIL),
            Map.entry(CrudeUnitPlant.DESALTER_FEED, FEED_OIL), Map.entry(CrudeUnitPlant.DESALTED, FEED_OIL),
            Map.entry(CrudeUnitPlant.BOTTOMS, HEAVY_OIL), Map.entry(CrudeUnitPlant.RESIDUE, HEAVY_OIL),
            Map.entry(CrudeUnitPlant.WASH_WATER, WATER), Map.entry(CrudeUnitPlant.WASH, WATER), Map.entry(CrudeUnitPlant.BRINE, WASTE_WATER));

    /** What the crude unit's line {@code name} carries. */
    static @Nullable Service crude(String name) {
        return name.matches("crude \\d+") ? FEED_OIL : CRUDE.containsKey(name) ? CRUDE.get(name) : column(name);
    }

    /** What the vacuum unit's line {@code name} carries. */
    static @Nullable Service vacuum(String name) {
        return switch (name) {
            case VacuumUnitPlant.FEED, VacuumUnitPlant.PUMPED, "feed", CrudeUnitPlant.CHARGE, CrudeUnitPlant.BOTTOMS, CrudeUnitPlant.BOTTOMS + " suction" -> HEAVY_OIL;
            default -> column(name.endsWith(" suction") ? name.substring(0, name.length() - " suction".length()) : name);
        };
    }

    /** What a column's own line {@code name} carries on any unit ({@link CrudeUnitPlant.Rig}), its feed and bottoms the unit's to say. */
    private static @Nullable Service column(String name) {
        return switch (name) {
            case "overhead", "receiver out", "reflux", "distillate" -> OIL;
            case "offgas" -> FUEL_GAS;
            case "motive", CrudeUnitPlant.STEAM_HEADER -> STEAM;
            case CrudeUnitPlant.CONDENSER_WATER, "makeup", "heating" -> WATER;
            case "water" -> WASTE_WATER;
            default -> {
                if (name.matches("draw\\d+|pa\\d+ (draw|return)")) yield OIL;
                if (name.matches("steam\\d+")) yield STEAM;
                if (name.matches("fuel.*|boiler\\d+ fuel")) yield FUEL_GAS;
                if (name.matches("pa\\d+ water|boiler\\d+ feedwater")) yield WATER;
                yield name.endsWith("blowdown") ? WASTE_WATER : null;
            }
        };
    }

    /** What U-300's line {@code name} carries. */
    static @Nullable Service diesel(String name) {
        return switch (name) {
            case HydroUnit.FEED, "feed 1", "feed 2", "crossover", HydroUnit.CHARGE -> FEED_OIL;
            case HydroUnit.EFFLUENT, "effluent 2", "effluent 3", "effluent 4", "effluent 6" -> EFFLUENT;
            case LoopAbsorber.LEAN, LoopAbsorber.RICH -> SOLVENT;
            case HydroUnit.MAKEUP, "make-up 1", "make-up 2", "make-up 3", "make-up 4", "make-up 5", "make-up 6", HydroUnitRig.SPILLBACK, LoopAbsorber.GAS, LoopAbsorber.PURGE, HydroUnit.RECYCLE, HydroUnit.TREAT_GAS, HydroUnit.HYDROGEN, HydroUnit.QUENCH -> HYDROGEN;
            case HydroDieselRig.FUEL, HydroUnitRig.RELIEF, HydroUnit.FLASH_GAS -> FUEL_GAS;
            case "separator oil", "flashed oil", HydroUnit.STRIPPER_FEED, "feed", CrudeUnitPlant.BOTTOMS -> OIL;
            case HydroUnit.WASH_WATER, HydroUnit.WASHED -> WATER;
            case HydroUnit.SOUR_WATER -> WASTE_WATER;
            default -> column(name);
        };
    }

    /** What U-400's line {@code name} carries. */
    static @Nullable Service residue(String name) {
        return switch (name) {
            case HydroResidueUnit.FEED, "feed 1", "feed 2", "crossover", HydroResidueUnit.CHARGE, "hot oil 2", "hot oil 3", HydroResidueUnit.STRIPPED, "stripped oil 2", "stripped oil 3", "crossover 2", HydroResidueUnit.FRACTIONATOR_FEED,
                    HydroResidueUnit.FUEL_OIL -> HEAVY_OIL;
            case HydroResidueUnit.BETWEEN, HydroResidueUnit.EFFLUENT, HydroResidueUnit.BYPASS, "effluent 2", "effluent 5", "hot gas 1", "hot gas 3" -> EFFLUENT;
            case LoopAbsorber.LEAN, LoopAbsorber.RICH -> SOLVENT;
            case HydroResidueUnit.MAKEUP, "make-up 1", "make-up 2", "make-up 3", "make-up 4", "make-up 5", "make-up 6", HydroUnitRig.SPILLBACK, LoopAbsorber.GAS, LoopAbsorber.PURGE, HydroResidueUnit.RECYCLE, HydroResidueUnit.TREAT_GAS, HydroResidueUnit.HYDROGEN,
                    HydroResidueUnit.QUENCH, HydroResidueUnit.QUENCH_2, HydroResidueUnit.INTERSTAGE -> HYDROGEN;
            case HydroResidueRig.FUEL, HydroResidueRig.COLUMN_FUEL, HydroUnitRig.RELIEF, HydroResidueUnit.FLASH_GAS, HydroResidueUnit.OFF_GAS, HydroResidueUnit.SURGE_GAS -> FUEL_GAS;
            case "cold oil 2", "cold oil 3", "hot flash gas 2" -> OIL;
            case HydroResidueUnit.WASH_WATER, HydroResidueUnit.WASHED -> WATER;
            case HydroResidueUnit.SOUR_WATER, HydroResidueUnit.OVERHEAD_WATER -> WASTE_WATER;
            default -> null;
        };
    }

    /** What the line {@code name} of U-400's T-402 or T-403 carries, by the names a column's rig lays it under. */
    static @Nullable Service residueColumn(String name) {
        return switch (name) {
            case "feed", CrudeUnitPlant.BOTTOMS -> HEAVY_OIL;
            case "offgas" -> FUEL_GAS;
            case "water" -> WASTE_WATER;
            default -> column(name);
        };
    }

    /** What U-500's line {@code name} carries. */
    static @Nullable Service cracker(String name) {
        return switch (name) {
            case HydroCrackerUnit.FEED, "feed 1", "feed 2", "crossover 1", HydroCrackerUnit.CHARGE -> FEED_OIL;
            case HydroCrackerUnit.TREATED, "treated 4", HydroCrackerRig.FEED_BYPASS, HydroCrackerUnit.CRACKED, "cracked 2", "cracked 3", HydroCrackerUnit.EFFLUENT, "effluent 2" -> EFFLUENT;
            case LoopAbsorber.LEAN, LoopAbsorber.RICH -> SOLVENT;
            case HydroCrackerUnit.MAKEUP, "make-up 1", "make-up 2", "make-up 3", "make-up 4", "make-up 5", "make-up 6", HydroUnitRig.SPILLBACK, LoopAbsorber.GAS, LoopAbsorber.PURGE, HydroCrackerUnit.RECYCLE, HydroCrackerUnit.TREAT_GAS,
                    "hydrogen 1", HydroCrackerUnit.TREATER_HYDROGEN, HydroCrackerUnit.TREATER_QUENCH, HydroCrackerUnit.CRACKER_HYDROGEN, HydroCrackerUnit.CRACKER_QUENCH -> HYDROGEN;
            case HydroCrackerRig.FUEL, HydroCrackerRig.OIL_FUEL, HydroCrackerRig.COLUMN_FUEL, HydroUnitRig.RELIEF, HydroCrackerUnit.FLASH_GAS, HydroCrackerUnit.OFF_GAS -> FUEL_GAS;
            case "flashing oil 1", "product oil 1", "product oil 2", "crossover 3", HydroCrackerUnit.COLUMN_FEED, "feed", CrudeUnitPlant.BOTTOMS, HydroCrackerUnit.BOTTOMS, "recycle oil 2", "crossover 2",
                    HydroCrackerUnit.RECYCLE_CHARGE, HydroCrackerUnit.JET, HydroCrackerUnit.DIESEL, HydroCrackerUnit.UNCONVERTED -> OIL;
            case HydroCrackerUnit.WASH_WATER, HydroCrackerUnit.WASHED -> WATER;
            case HydroCrackerUnit.SOUR_WATER -> WASTE_WATER;
            default -> column(name);
        };
    }

    /** What U-800's line {@code name} carries, and the hydrogen's lines between it and the loops. */
    static @Nullable Service hydrogen(String name) {
        return name.equals(HydrogenUnit.TAIL) || name.equals(HydrogenRig.PURGE_RELIEF) ? FUEL_GAS : HYDROGEN;
    }

    /** What U-600's line {@code name} carries, and the solvent's lines between it and the absorbers. Its column's reflux is sour water. */
    static @Nullable Service treating(String name) {
        for (var pump : TreatingUnit.LEAN_PUMPS) if (name.equals(pump.suction()) || name.equals(pump.lean()) || name.equals(pump.rich()) || name.equals(pump.spillback())) return SOLVENT;
        return switch (name) {
            case TreatingUnit.RICH, "rich 1", TreatingUnit.COLUMN_FEED, "feed", CrudeUnitPlant.BOTTOMS, "lean 1", "lean 2", "lean 3", "lean 4", TreatingUnit.LEAN, TreatingUnit.SOLUTION_MAKEUP -> SOLVENT;
            case TreatingUnit.FLASH_GAS, TreatingUnit.ACID_GAS, "overhead" -> FUEL_GAS;
            case TreatingUnit.SKIMMED_OIL -> OIL;
            case TreatingUnit.STEAM -> STEAM;
            case TreatingUnit.CONDENSATE, TreatingUnit.WATER_MAKEUP -> WATER;
            case "receiver out", "reflux" -> WASTE_WATER;
            case TreatingUnit.NITROGEN, TreatingUnit.VENT, TreatingUnit.FLASH_NITROGEN -> NITROGEN;
            default -> column(name);
        };
    }

    /** What U-700's line {@code name} carries, and the water's lines between it and the three units: sour water until the stripper, water behind it. Its column's reflux is sour water. */
    static @Nullable Service sourWater(String name) {
        if (SourWaterUnit.WATERS.stream().anyMatch(w -> w.line().equals(name))) return WASTE_WATER;
        if (SourWaterUnit.WASHES.stream().anyMatch(w -> w.line().equals(name))) return WATER;
        return switch (name) {
            case SourWaterUnit.FEED, SourWaterUnit.STORED, "sour 1", "sour 2", SourWaterUnit.COLUMN_FEED, "feed", "receiver out", "reflux" -> WASTE_WATER;
            case CrudeUnitPlant.BOTTOMS, "stripped 1", "stripped 2", "stripped 3", SourWaterUnit.STRIPPED, "wash 1", SourWaterUnit.WASH, SourWaterUnit.WASH_SPILLBACK, SourWaterUnit.SOFT_WATER,
                    SourWaterUnit.CONDENSATE -> WATER;
            case SourWaterUnit.DRUM_GAS, SourWaterUnit.SOUR_GAS, "overhead" -> FUEL_GAS;
            case SourWaterUnit.STEAM -> STEAM;
            case SourWaterUnit.NITROGEN, SourWaterUnit.WASH_NITROGEN, SourWaterUnit.VENT -> NITROGEN;
            default -> column(name);
        };
    }
}

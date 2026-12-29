package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.testworld.RefineryPlot.Lot;
import com.wormzjl.icheme.testworld.RefineryPlot.Side;
import com.wormzjl.icheme.testworld.UnitPlan.Carried;
import com.wormzjl.icheme.testworld.UnitPlan.Foot;
import com.wormzjl.icheme.testworld.UnitPlan.Kind;
import com.wormzjl.icheme.testworld.UnitPlan.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The six units of the reaction test world, each as the order its equipment stands in beside its rack (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, section 8, which says why each stands
 * where it does). The places follow from the sizes ({@link UnitPlan}). The high-pressure loop is told from the reactors' end in the order of the flow, so here, from the limit outwards, it reads backwards.
 */
final class UnitPlans {
    private UnitPlans() {}

    /**
     * The ground each column's rig takes from the column's origin, with its condenser, receiver, reflux pump and kettle, and four blocks round them for the runs out to its supplies and its products
     * ({@link HydroUnit#options}): written down, as the sizes ask the materials for the column's design; {@code ReactionLayoutTest} asks the rigs. And the least of U-400's for the two product columns to come.
     */
    static final Foot DIESEL_STRIPPER = new Foot(-20, 10, -19, 10), CRACKER_COLUMN = new Foot(-22, 12, -18, 12), REGENERATOR = new Foot(-20, 21, -18, 12), WATER_STRIPPER = new Foot(-20, 17, -18, 11),
            PRODUCT_COLUMNS = Foot.plot(30, 32);
    /** That place's name. */
    static final String PRODUCT_PLACE = "U-400 product columns";
    /** Bays of the rack past the last item of a row: to the reactors; or, where none stand, for the unit's own supplies and products at the far end. */
    private static final int TO_REACTORS = 2, TO_FAR_END = 8;

    /** The world's units in their places beside a main rack {@code main} bays wide: each side from north to south. */
    static List<Lot> lots(int main) {
        return List.of(new Lot("U-500", Side.WEST, cracker(feet(HydroCrackerUnit.SIZED), main)), new Lot("U-400", Side.WEST, residue(feet(HydroResidueUnit.SIZED), main)),
                new Lot("U-300", Side.WEST, diesel(feet(HydroUnit.SIZED), main)), new Lot("U-800", Side.EAST, hydrogen(feet(HydrogenUnit.SIZED), main)),
                new Lot("U-600", Side.EAST, treating(feet(TreatingUnit.SIZED), main)), new Lot("U-700", Side.EAST, sourWater(feet(SourWaterUnit.SIZED), main)));
    }

    /** The sizes of the hydroprocessing unit {@code unit}. */
    static HydroUnit.Sized sized(String unit) {
        return switch (unit) {
            case "U-300" -> HydroUnit.SIZED;
            case "U-400" -> HydroResidueUnit.SIZED;
            case "U-500" -> HydroCrackerUnit.SIZED;
            default -> throw new IllegalArgumentException("No gas loop in " + unit);
        };
    }

    /** What a unit's pieces take of the ground, by their tags and the row each stands in. */
    interface Feet {
        Foot of(String tag, Row row);
    }

    /** What {@code sized} takes of the ground. */
    static Feet feet(HydroUnit.Sized sized) {
        return (tag, row) -> Foot.of(sized.shape(tag).withFront(front(sized.shape(tag), row)));
    }

    /**
     * The way {@code shape}'s front looks in {@code row}: to the rack, where a pump's suction, a cooler's inlet, a drum's liquid outlet and the adsorbers' headers then are, a pump's motor on the far side. An
     * exchanger's channel looks away from it, so its bundle is drawn over free ground. A heater, a reactor and a compressor's frame stand as the constructor turns them to the north.
     */
    static Heading front(EquipmentShape shape, Row row) {
        return switch (shape.kind()) {
            case EXCHANGER, KETTLE -> row == Row.NORTH ? Heading.NORTH : Heading.SOUTH;
            case DRUM, ADSORBER, PUMP, PLUNGER_PUMP, AIR_COOLER -> row == Row.NORTH ? Heading.SOUTH : Heading.NORTH;
            default -> Heading.NORTH;
        };
    }

    /** A loop absorber's: its shell and a block round it, about its middle. */
    static Foot tower(LoopAbsorber absorber) {
        int n = (int) Math.ceil(absorber.diameter()) + 2;
        return new Foot(-(n - 1) / 2, n / 2, -(n - 1) / 2, n / 2);
    }

    static UnitPlan diesel(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.WEST, main), dieselLines(), width -> diesel(feet, new UnitPlan(width)));
    }

    private static UnitPlan diesel(Feet feet, UnitPlan plan) {
        plan.next(Row.NORTH, HydroUnit.STRIPPER, Kind.COLUMN, DIESEL_STRIPPER, 0);
        row(plan, feet, Row.NORTH, HydroUnit.LP_SEPARATOR);
        plan.next(Row.NORTH, HydroUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroUnit.ABSORBER), after(plan, HydroUnit.LP_SEPARATOR));
        row(plan, feet, Row.NORTH, HydroUnit.HP_SEPARATOR, HydroUnit.EFFLUENT_COOLER, HydroUnit.WASH_PUMP, HydroUnit.STRIPPER_EXCHANGER, HydroUnit.HYDROGEN_EXCHANGER, HydroUnit.FEED_EXCHANGER, HydroUnit.CHARGE_PUMP);
        compressors(plan, feet, HydroUnit.COMPRESSOR, HydroUnit.ABSORBER.tag(), HydroUnit.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroUnit.REACTOR, feet.of(HydroUnit.REACTOR, Row.NORTH), null, null).corner(HydroUnit.HEATER, feet.of(HydroUnit.HEATER, Row.NORTH), HydroUnit.REACTOR);
    }

    static UnitPlan residue(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.WEST, main), residueLines(), width -> residue(feet, new UnitPlan(width)));
    }

    private static UnitPlan residue(Feet feet, UnitPlan plan) {
        var products = residueProducts(feet, new UnitPlan(plan.width));
        plan.next(Row.NORTH, PRODUCT_PLACE, Kind.COLUMN, products.plot(PRODUCT_COLUMNS), 0).inside(PRODUCT_PLACE, products);
        row(plan, feet, Row.NORTH, HydroResidueUnit.COLD_FLASH, HydroResidueUnit.HOT_FLASH);
        plan.next(Row.NORTH, HydroResidueUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroResidueUnit.ABSORBER), after(plan, HydroResidueUnit.HOT_FLASH));
        row(plan, feet, Row.NORTH, HydroResidueUnit.COLD_SEPARATOR, HydroResidueUnit.GAS_COOLER, HydroResidueUnit.WASH_PUMP, HydroResidueUnit.HOT_SEPARATOR, HydroResidueUnit.FEED_EXCHANGER,
                HydroResidueUnit.HYDROGEN_EXCHANGER, HydroResidueUnit.CHARGE_PUMP);
        compressors(plan, feet, HydroResidueUnit.COMPRESSOR, HydroResidueUnit.ABSORBER.tag(), HydroResidueUnit.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroResidueUnit.REACTOR, feet.of(HydroResidueUnit.REACTOR, Row.NORTH), HydroResidueUnit.SECOND_REACTOR, feet.of(HydroResidueUnit.SECOND_REACTOR, Row.SOUTH))
                .corner(HydroResidueUnit.HEATER, feet.of(HydroResidueUnit.HEATER, Row.NORTH), HydroResidueUnit.REACTOR);
    }

    /** What makes U-400's products until its two columns come, on their ground: the pumps nearest to the limit, the overhead's drum, its condenser over and behind it, the steam flash by the oils' drums. */
    private static UnitPlan residueProducts(Feet feet, UnitPlan plan) {
        // On the edge of that ground, not nearer to the rack.
        int back = UnitPlan.OFF_RACK - UnitPlan.PUMP_OFF_RACK;
        plan.next(Row.NORTH, HydroResidueUnit.WATER_PUMP, Kind.PUMP, feet.of(HydroResidueUnit.WATER_PUMP, Row.NORTH), 0, back, null);
        plan.next(Row.NORTH, HydroResidueUnit.DISTILLATE_PUMP, Kind.PUMP, feet.of(HydroResidueUnit.DISTILLATE_PUMP, Row.NORTH), after(plan, HydroResidueUnit.WATER_PUMP), back, null);
        plan.next(Row.NORTH, HydroResidueUnit.OVERHEAD_DRUM, Kind.VESSEL, feet.of(HydroResidueUnit.OVERHEAD_DRUM, Row.NORTH), after(plan, HydroResidueUnit.DISTILLATE_PUMP));
        // The two oils join the steam ahead of the flash.
        plan.next(Row.NORTH, HydroResidueUnit.STEAM_FLASH, Kind.VESSEL, feet.of(HydroResidueUnit.STEAM_FLASH, Row.NORTH), after(plan, HydroResidueUnit.OVERHEAD_DRUM) + UnitPlan.TEES);
        var drum = plan.item(HydroResidueUnit.OVERHEAD_DRUM);
        return plan.next(Row.NORTH, HydroResidueUnit.OVERHEAD_COOLER, Kind.COOLER, feet.of(HydroResidueUnit.OVERHEAD_COOLER, Row.NORTH), drum.d0(), drum.foot().across() + UnitPlan.VESSEL, null);
    }

    static UnitPlan cracker(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.WEST, main), crackerLines(), width -> cracker(feet, new UnitPlan(width)));
    }

    private static UnitPlan cracker(Feet feet, UnitPlan plan) {
        plan.next(Row.NORTH, HydroCrackerUnit.COLUMN, Kind.COLUMN, CRACKER_COLUMN, 0);
        plan.next(Row.NORTH, HydroCrackerUnit.COLUMN_HEATER, Kind.HEATER, feet.of(HydroCrackerUnit.COLUMN_HEATER, Row.NORTH), after(plan, HydroCrackerUnit.COLUMN), UnitPlan.HEATER - UnitPlan.OFF_RACK, HydroCrackerUnit.COLUMN);
        plan.next(Row.NORTH, HydroCrackerUnit.FLASH_DRUM, Kind.VESSEL, feet.of(HydroCrackerUnit.FLASH_DRUM, Row.NORTH), after(plan, HydroCrackerUnit.COLUMN_HEATER));
        plan.next(Row.NORTH, HydroCrackerUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroCrackerUnit.ABSORBER), after(plan, HydroCrackerUnit.FLASH_DRUM));
        row(plan, feet, Row.NORTH, HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.TREATER_COOLER, HydroCrackerUnit.WASH_PUMP, HydroCrackerUnit.PRODUCT_EXCHANGER, HydroCrackerUnit.CRACKER_GAS_EXCHANGER,
                HydroCrackerUnit.TREAT_GAS_EXCHANGER, HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.CHARGE_PUMP);
        plan.next(Row.SOUTH, HydroCrackerUnit.OIL_PUMP, Kind.PUMP, feet.of(HydroCrackerUnit.OIL_PUMP, Row.SOUTH), after(plan, HydroCrackerUnit.COLUMN));
        compressors(plan, feet, HydroCrackerUnit.TREATER_COMPRESSOR, HydroCrackerUnit.ABSORBER.tag(), HydroCrackerSheet.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroCrackerUnit.TREATER, feet.of(HydroCrackerUnit.TREATER, Row.NORTH), HydroCrackerUnit.CRACKER, feet.of(HydroCrackerUnit.CRACKER, Row.SOUTH))
                .corner(HydroCrackerUnit.HEATER, feet.of(HydroCrackerUnit.HEATER, Row.NORTH), HydroCrackerUnit.TREATER)
                .corner(HydroCrackerUnit.GAS_HEATER, feet.of(HydroCrackerUnit.GAS_HEATER, Row.SOUTH), HydroCrackerUnit.CRACKER);
    }

    static UnitPlan treating(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.EAST, main), treatingLines(), width -> treating(feet, new UnitPlan(width)));
    }

    private static UnitPlan treating(Feet feet, UnitPlan plan) {
        row(plan, feet, Row.NORTH, TreatingUnit.FLASH_DRUM, TreatingUnit.EXCHANGER);
        plan.next(Row.NORTH, TreatingUnit.REGENERATOR, Kind.COLUMN, REGENERATOR, after(plan, TreatingUnit.EXCHANGER));
        // The largest pump nearest the main rack, as its line is the longest.
        for (var pump : TreatingUnit.LEAN_PUMPS.reversed()) row(plan, feet, Row.SOUTH, pump.tag());
        row(plan, feet, Row.SOUTH, TreatingUnit.SURGE_DRUM);
        // The make-ups and the pumps' spillbacks join the line between the two.
        plan.next(Row.SOUTH, TreatingUnit.LEAN_COOLER, Kind.COOLER, feet.of(TreatingUnit.LEAN_COOLER, Row.SOUTH), after(plan, TreatingUnit.SURGE_DRUM) + UnitPlan.TEES);
        return plan.rack(TO_FAR_END);
    }

    static UnitPlan sourWater(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.EAST, main), sourWaterLines(), width -> sourWater(feet, new UnitPlan(width)));
    }

    private static UnitPlan sourWater(Feet feet, UnitPlan plan) {
        row(plan, feet, Row.NORTH, SourWaterUnit.FEED_PUMP, SourWaterUnit.DRUM, SourWaterUnit.EXCHANGER);
        plan.next(Row.NORTH, SourWaterUnit.STRIPPER, Kind.COLUMN, WATER_STRIPPER, after(plan, SourWaterUnit.EXCHANGER));
        row(plan, feet, Row.SOUTH, SourWaterUnit.WASH_PUMP);
        // What is left over of the stripped water leaves the line between the two.
        plan.next(Row.SOUTH, SourWaterUnit.WASH_DRUM, kind(SourWaterUnit.WASH_DRUM), feet.of(SourWaterUnit.WASH_DRUM, Row.SOUTH), after(plan, SourWaterUnit.WASH_PUMP) + UnitPlan.TEES);
        // The soft water and the pump's spillback join the line between the two.
        plan.next(Row.SOUTH, SourWaterUnit.WASH_COOLER, Kind.COOLER, feet.of(SourWaterUnit.WASH_COOLER, Row.SOUTH), after(plan, SourWaterUnit.WASH_DRUM) + UnitPlan.TEES);
        return plan.rack(TO_FAR_END);
    }

    static UnitPlan hydrogen(Feet feet, int main) {
        return UnitPlan.piled(RefineryPlot.first(Side.EAST, main), hydrogenLines(), width -> hydrogen(feet, new UnitPlan(width)));
    }

    private static UnitPlan hydrogen(Feet feet, UnitPlan plan) {
        row(plan, feet, Row.NORTH, HydrogenUnit.ADSORBERS);
        return plan.rack(TO_FAR_END);
    }

    /** {@code tags} in {@code row}, each after the last that stands there. */
    private static void row(UnitPlan plan, Feet feet, Row row, String... tags) {
        for (var tag : tags) {
            int from = plan.items().stream().filter(i -> row == Row.NORTH ? i.z1() < 0 : i.z0() >= 0).mapToInt(i -> i.d1() + 1).max().orElse(0);
            plan.next(row, tag, kind(tag), feet.of(tag, row), from);
        }
    }

    /** The recycle compressor {@code recycle} across the rack from the absorber {@code absorber}, whose gas it takes, and the make-up's frames farther out, the last stage beside it: it gives into its discharge. */
    private static void compressors(UnitPlan plan, Feet feet, String recycle, String absorber, MakeupTrain train) {
        plan.next(Row.SOUTH, recycle, Kind.COMPRESSOR, feet.of(recycle, Row.SOUTH), plan.item(absorber).d0());
        int from = after(plan, recycle);
        for (int k = train.frames().size() - 1; k >= 0; k--) {
            String frame = train.frames().get(k), cooler = train.coolers().get(k);
            plan.stage(frame, feet.of(frame, Row.SOUTH), cooler, feet.of(cooler, Row.SOUTH), from);
            from = after(plan, frame);
        }
    }

    private static int after(UnitPlan plan, String tag) {
        return plan.item(tag).d1() + 1;
    }

    /** What a tag's letter says it is. */
    static Kind kind(String tag) {
        return switch (tag.charAt(0)) {
            case 'H' -> Kind.HEATER;
            case 'R' -> Kind.REACTOR;
            case 'K' -> Kind.COMPRESSOR;
            case 'P' -> Kind.PUMP;
            case 'A' -> Kind.COOLER;
            default -> Kind.VESSEL;
        };
    }

    // ---- the lines on the racks ----------------------------------------------------------------------------------------------

    private static final int LIQUIDS = RackTiers.LIQUIDS, GASES = RackTiers.GASES;
    private static final String LIMIT = UnitPlan.LIMIT_END, FAR = UnitPlan.FAR_END;

    private static Carried liquid(String line, double bore, String from, String to) {
        return new Carried(line, LIQUIDS, bore, from, to);
    }

    private static Carried gas(String line, double bore, String from, String to) {
        return new Carried(line, GASES, bore, from, to);
    }

    /** What rides the corridor's end of the rack of the hydroprocessing unit {@code unit}: the lines between the units ({@link RackLines}), a header at its full bore where it may go through. */
    private static List<Carried> between(String unit) {
        var out = new ArrayList<Carried>();
        for (var pump : TreatingUnit.LEAN_PUMPS) if (pump.unit().equals(unit)) out.add(liquid(pump.lean(), TreatingUnit.SIZED.bore(pump.lean()), UnitPlan.CORRIDOR, LIMIT));
        for (var header : RackLines.Header.values()) out.add(new Carried(header.stream, header.kind, RackLines.trunk(header), LIMIT, UnitPlan.CORRIDOR));
        return out;
    }

    /** The make-up's lines of {@code train} from the limit onto the discharge of {@code recycle}, and what goes back. */
    private static List<Carried> makeup(HydroUnit.Sized sized, MakeupTrain train, String recycle) {
        var out = new ArrayList<Carried>();
        int n = train.frames().size();
        for (int k = 0; k < n; k++) out.add(gas(MakeupTrain.into(k), sized.bore(MakeupTrain.into(k)), k == 0 ? LIMIT : train.coolers().get(k - 1), train.frames().get(k)));
        out.add(gas(train.last(), sized.bore(train.last()), train.coolers().getLast(), recycle));
        out.add(gas(HydroUnitRig.SPILLBACK, sized.bore(MakeupTrain.into(0)), train.coolers().getLast(), train.frames().getFirst()));
        return out;
    }

    private static double fuel(HydroUnit.Sized sized, String heater) {
        return Objects.requireNonNull(sized.fires().get(heater), heater).fuelBore();
    }

    /** U-300's, as {@link HydroDieselRig} lays them. */
    static List<Carried> dieselLines() {
        var s = HydroUnit.SIZED;
        String absorber = HydroUnit.ABSORBER.tag();
        var out = new ArrayList<>(List.of(liquid(HydroUnit.FEED, s.bore(HydroUnit.FEED), LIMIT, HydroUnit.CHARGE_PUMP), gas(HydroDieselRig.FUEL, fuel(s, HydroUnit.HEATER), LIMIT, HydroUnit.HEATER),
                liquid(LoopAbsorber.LEAN, s.bore(LoopAbsorber.LEAN), LIMIT, absorber), liquid(LoopAbsorber.RICH, s.bore(LoopAbsorber.RICH), absorber, LIMIT),
                gas(LoopAbsorber.PURGE, s.bore(LoopAbsorber.PURGE), absorber, LIMIT), gas(HydroUnit.TREAT_GAS, s.bore(HydroUnit.TREAT_GAS), HydroUnit.COMPRESSOR, HydroUnit.HYDROGEN_EXCHANGER),
                gas(HydroUnitRig.RELIEF, HydroDieselRig.RELIEF_BORE, absorber, LIMIT)));
        out.addAll(makeup(s, HydroUnit.TRAIN, HydroUnit.COMPRESSOR));
        out.addAll(List.of(gas(HydroUnit.QUENCH, s.bore(HydroUnit.QUENCH), HydroUnit.HYDROGEN_EXCHANGER, HydroUnit.REACTOR),
                liquid("separator oil", s.bore("separator oil"), HydroUnit.HP_SEPARATOR, HydroUnit.LP_SEPARATOR), liquid("flashed oil", s.bore("flashed oil"), HydroUnit.LP_SEPARATOR, HydroUnit.STRIPPER_EXCHANGER),
                liquid(HydroUnit.STRIPPER_FEED, s.bore(HydroUnit.STRIPPER_FEED), HydroUnit.STRIPPER_EXCHANGER, HydroUnit.STRIPPER), liquid(HydroUnit.SOUR_WATER, s.bore(HydroUnit.SOUR_WATER), HydroUnit.HP_SEPARATOR, LIMIT),
                gas(HydroUnit.FLASH_GAS, s.bore(HydroUnit.FLASH_GAS), HydroUnit.LP_SEPARATOR, LIMIT), gas(HydroDieselRig.OFF_GAS, s.bore(HydroUnit.OFF_GAS), HydroUnit.STRIPPER, LIMIT),
                liquid(HydroDieselRig.PRODUCT, s.bore(HydroUnit.PRODUCT), HydroUnit.STRIPPER, LIMIT), liquid(HydroUnit.WASH_WATER, SourWaterUnit.branch(HydroDieselRig.WASH_KILOGRAMS), LIMIT, HydroUnit.WASH_PUMP)));
        out.addAll(between("U-300"));
        return out;
    }

    /** U-400's, as {@link HydroResidueRig} lays them; two of the cold gas lines have the first quench line's bore until the unit is sized again, and its product columns will change what makes the products. */
    static List<Carried> residueLines() {
        var s = HydroResidueUnit.SIZED;
        String absorber = HydroResidueUnit.ABSORBER.tag(), exchanger = HydroResidueUnit.HYDROGEN_EXCHANGER;
        var out = new ArrayList<>(List.of(liquid(HydroResidueUnit.FEED, s.bore(HydroResidueUnit.FEED), LIMIT, HydroResidueUnit.CHARGE_PUMP), gas(HydroResidueRig.FUEL, fuel(s, HydroResidueUnit.HEATER), LIMIT, HydroResidueUnit.HEATER),
                liquid(LoopAbsorber.LEAN, s.bore(LoopAbsorber.LEAN), LIMIT, absorber), liquid(LoopAbsorber.RICH, s.bore(LoopAbsorber.RICH), absorber, LIMIT),
                gas(LoopAbsorber.PURGE, s.bore(LoopAbsorber.PURGE), absorber, LIMIT), gas(HydroResidueUnit.TREAT_GAS, s.bore(HydroResidueUnit.TREAT_GAS), HydroResidueUnit.COMPRESSOR, exchanger),
                gas(HydroUnitRig.RELIEF, HydroResidueRig.RELIEF_BORE, absorber, LIMIT)));
        out.addAll(makeup(s, HydroResidueUnit.TRAIN, HydroResidueUnit.COMPRESSOR));
        out.addAll(List.of(gas(HydroResidueUnit.QUENCH, s.bore(HydroResidueUnit.QUENCH), exchanger, HydroResidueUnit.REACTOR), gas(HydroResidueUnit.QUENCH_2, s.bore(HydroResidueUnit.QUENCH), exchanger, HydroResidueUnit.SECOND_REACTOR),
                gas(HydroResidueUnit.INTERSTAGE, s.bore(HydroResidueUnit.QUENCH), exchanger, HydroResidueUnit.SECOND_REACTOR), liquid(HydroResidueUnit.SOUR_WATER, s.bore(HydroResidueUnit.SOUR_WATER), HydroResidueUnit.COLD_SEPARATOR, LIMIT),
                liquid("hot oil 2", s.bore("hot oil 2"), HydroResidueUnit.HOT_SEPARATOR, HydroResidueUnit.HOT_FLASH), liquid("cold oil 2", s.bore("cold oil 2"), HydroResidueUnit.COLD_SEPARATOR, HydroResidueUnit.COLD_FLASH),
                liquid("hot oil 3", s.bore("hot oil 3"), HydroResidueUnit.HOT_FLASH, HydroResidueUnit.STEAM_FLASH), liquid("cold oil 3", s.bore("cold oil 3"), HydroResidueUnit.COLD_FLASH, HydroResidueUnit.STEAM_FLASH), gas("hot flash gas 2", s.bore("hot flash gas 2"), HydroResidueUnit.HOT_FLASH, HydroResidueUnit.STEAM_FLASH)));
        out.addAll(List.of(gas(HydroResidueUnit.STEAM, s.bore("flash feed"), LIMIT, HydroResidueUnit.STEAM_FLASH), gas(HydroResidueUnit.FLASH_GAS, s.bore(HydroResidueUnit.FLASH_GAS), HydroResidueUnit.COLD_FLASH, LIMIT),
                gas(HydroResidueUnit.OFF_GAS, s.bore(HydroResidueUnit.OFF_GAS), HydroResidueUnit.OVERHEAD_DRUM, LIMIT), liquid(HydroResidueUnit.FUEL_OIL, s.bore(HydroResidueUnit.FUEL_OIL), HydroResidueUnit.STEAM_FLASH, LIMIT),
                liquid(HydroResidueUnit.DISTILLATE, s.bore(HydroResidueUnit.DISTILLATE), HydroResidueUnit.DISTILLATE_PUMP, LIMIT), liquid(HydroResidueUnit.OVERHEAD_WATER, s.bore(HydroResidueUnit.OVERHEAD_WATER), HydroResidueUnit.WATER_PUMP, LIMIT),
                liquid(HydroResidueUnit.WASH_WATER, SourWaterUnit.branch(HydroResidueRig.WASH_KILOGRAMS), LIMIT, HydroResidueUnit.WASH_PUMP)));
        out.addAll(between("U-400"));
        return out;
    }

    /** U-500's with its one gas loop, as {@link HydroCrackerLoopRig} lays them, at the bores of the two loops until the unit is sized again. */
    static List<Carried> crackerLines() {
        var s = HydroCrackerUnit.SIZED;
        String absorber = HydroCrackerUnit.ABSORBER.tag(), recycle = HydroCrackerUnit.TREATER_COMPRESSOR;
        var out = new ArrayList<>(List.of(liquid(HydroCrackerUnit.FEED, s.bore(HydroCrackerUnit.FEED), LIMIT, HydroCrackerUnit.CHARGE_PUMP), gas(HydroCrackerRig.FUEL, fuel(s, HydroCrackerUnit.HEATER), LIMIT, HydroCrackerUnit.HEATER),
                gas(HydroCrackerRig.GAS_HEATER_FUEL, fuel(s, HydroCrackerUnit.GAS_HEATER), LIMIT, HydroCrackerUnit.GAS_HEATER), gas(HydroCrackerRig.COLUMN_FUEL, fuel(s, HydroCrackerUnit.COLUMN_HEATER), LIMIT, HydroCrackerUnit.COLUMN_HEATER),
                liquid(LoopAbsorber.LEAN, s.bore(LoopAbsorber.LEAN), LIMIT, absorber), liquid(LoopAbsorber.RICH, s.bore(LoopAbsorber.RICH), absorber, LIMIT),
                gas(LoopAbsorber.PURGE, s.bore(LoopAbsorber.PURGE), absorber, LIMIT), gas(HydroUnitRig.RELIEF, HydroCrackerRig.RELIEF_BORE, absorber, LIMIT)));
        out.addAll(makeup(s, HydroCrackerSheet.TRAIN, recycle));
        out.addAll(List.of(gas(HydroCrackerUnit.TREAT_GAS, s.bore(HydroCrackerUnit.TREAT_GAS), recycle, HydroCrackerUnit.CRACKER_GAS_EXCHANGER), gas("hydrogen 1", s.bore("hydrogen 1"), recycle, HydroCrackerUnit.TREAT_GAS_EXCHANGER),
                gas(HydroCrackerUnit.TREATER_QUENCH, s.bore(HydroCrackerUnit.TREATER_QUENCH), recycle, HydroCrackerUnit.TREATER),
                gas(HydroCrackerUnit.CRACKER_QUENCH, s.bore(HydroCrackerUnit.CRACKER_QUENCH), HydroCrackerUnit.CRACKER_GAS_EXCHANGER, HydroCrackerUnit.CRACKER),
                liquid(HydroCrackerUnit.SOUR_WATER, s.bore(HydroCrackerUnit.SOUR_WATER), HydroCrackerUnit.TREATER_SEPARATOR, LIMIT), liquid("flashing oil 1", s.bore("flashing oil 1"), HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.FLASH_DRUM),
                gas(HydroCrackerUnit.FLASH_GAS, s.bore(HydroCrackerUnit.FLASH_GAS), HydroCrackerUnit.FLASH_DRUM, LIMIT), liquid("product oil 1", s.bore("product oil 1"), HydroCrackerUnit.FLASH_DRUM, HydroCrackerUnit.PRODUCT_EXCHANGER),
                liquid("product oil 2", s.bore("product oil 2"), HydroCrackerUnit.PRODUCT_EXCHANGER, HydroCrackerUnit.COLUMN_HEATER)));
        // The recycle oil has the charge's bore until the unit is sized again.
        out.addAll(List.of(liquid(HydroCrackerUnit.UNCONVERTED, s.bore(HydroCrackerUnit.UNCONVERTED), HydroCrackerUnit.OIL_PUMP, LIMIT), liquid("recycle oil 2", s.bore(HydroCrackerUnit.CHARGE), HydroCrackerUnit.OIL_PUMP, HydroCrackerUnit.GAS_HEATER),
                liquid(HydroCrackerUnit.DIESEL, s.bore(HydroCrackerUnit.DIESEL), HydroCrackerUnit.COLUMN, LIMIT), liquid(HydroCrackerUnit.JET, s.bore(HydroCrackerUnit.JET), HydroCrackerUnit.COLUMN, LIMIT),
                gas(HydroCrackerUnit.OFF_GAS, s.bore(HydroCrackerUnit.OFF_GAS), HydroCrackerUnit.COLUMN, LIMIT), liquid(HydroCrackerUnit.WASH_WATER, SourWaterUnit.branch(HydroCrackerLoopRig.washKilograms()), LIMIT, HydroCrackerUnit.WASH_PUMP)));
        out.addAll(between("U-500"));
        return out;
    }

    /** U-600's, as {@link TreatingRig} lays them. */
    static List<Carried> treatingLines() {
        var s = TreatingUnit.SIZED;
        String column = TreatingUnit.REGENERATOR, exchanger = TreatingUnit.EXCHANGER, drum = TreatingUnit.SURGE_DRUM;
        var out = new ArrayList<>(List.of(gas(TreatingUnit.STEAM, s.bore(TreatingUnit.STEAM), FAR, column), liquid(TreatingUnit.CONDENSATE, TreatingUnit.CONDENSATE_BORE, column, FAR),
                gas(TreatingUnit.ACID_GAS, s.bore(TreatingUnit.ACID_GAS), column, FAR), liquid(TreatingUnit.COLUMN_FEED, s.bore(TreatingUnit.COLUMN_FEED), exchanger, column), liquid("lean 1", s.bore("lean 1"), column, exchanger),
                liquid("lean 2", s.bore("lean 2"), exchanger, TreatingUnit.LEAN_COOLER), liquid(TreatingUnit.WATER_MAKEUP, s.bore(TreatingUnit.WATER_MAKEUP), FAR, drum), liquid(TreatingUnit.SOLUTION_MAKEUP, TreatingUnit.SOLUTION_BORE, FAR, drum),
                gas(TreatingUnit.VENT, TreatingUnit.NITROGEN_BORE, drum, FAR), gas(TreatingUnit.NITROGEN, TreatingUnit.NITROGEN_BORE, FAR, drum)));
        for (var pump : TreatingUnit.LEAN_PUMPS) out.addAll(List.of(liquid(pump.lean(), s.bore(pump.lean()), pump.tag(), LIMIT), liquid(pump.spillback(), s.bore(pump.lean()), pump.tag(), drum),
                liquid(pump.lean(), s.bore(pump.lean()), LIMIT, UnitPlan.CORRIDOR)));
        out.add(liquid(TreatingUnit.RICH, s.bore(TreatingUnit.RICH), UnitPlan.CORRIDOR, LIMIT));
        return out;
    }

    /** U-700's, as {@link SourWaterRig} lays them. */
    static List<Carried> sourWaterLines() {
        var s = SourWaterUnit.SIZED;
        String column = SourWaterUnit.STRIPPER, exchanger = SourWaterUnit.EXCHANGER, drum = SourWaterUnit.WASH_DRUM;
        return List.of(gas(SourWaterUnit.STEAM, s.bore(SourWaterUnit.STEAM), FAR, column), liquid(SourWaterUnit.CONDENSATE, SourWaterRig.CONDENSATE_BORE, column, FAR),
                gas(SourWaterUnit.SOUR_GAS, s.bore(SourWaterUnit.SOUR_GAS), column, FAR), liquid(SourWaterUnit.COLUMN_FEED, s.bore(SourWaterUnit.COLUMN_FEED), exchanger, column),
                liquid("stripped 1", s.bore("stripped 1"), column, exchanger), liquid("stripped 2", SourWaterUnit.STRIPPED_BORE, exchanger, SourWaterUnit.WASH_COOLER), liquid(SourWaterUnit.SOFT_WATER, SourWaterRig.SOFT_BORE, LIMIT, SourWaterUnit.WASH_COOLER),
                gas(SourWaterUnit.VENT, SourWaterRig.NITROGEN_BORE, drum, LIMIT), gas(SourWaterUnit.WASH_NITROGEN, SourWaterRig.NITROGEN_BORE, LIMIT, drum), liquid(SourWaterUnit.WASH, SourWaterUnit.TRUNK, SourWaterUnit.WASH_PUMP, LIMIT),
                liquid(SourWaterUnit.WASH_SPILLBACK, SourWaterRig.SPILLBACK_BORE, SourWaterUnit.WASH_PUMP, SourWaterUnit.WASH_COOLER), liquid(SourWaterUnit.FEED, SourWaterUnit.TRUNK, UnitPlan.CORRIDOR, LIMIT),
                liquid(SourWaterUnit.WASH, SourWaterUnit.TRUNK, LIMIT, UnitPlan.CORRIDOR));
    }

    /** U-800's, as {@link HydrogenRig} lays them. */
    static List<Carried> hydrogenLines() {
        return List.of(gas(HydrogenUnit.RAW, HydrogenUnit.SIZED.bore(HydrogenUnit.FEED), FAR, HydrogenUnit.ADSORBERS), gas(HydrogenUnit.HEADER, RackLines.trunk(RackLines.Header.HYDROGEN), LIMIT, UnitPlan.CORRIDOR),
                gas(HydrogenUnit.PURGES, RackLines.trunk(RackLines.Header.PURGES), UnitPlan.CORRIDOR, LIMIT));
    }
}

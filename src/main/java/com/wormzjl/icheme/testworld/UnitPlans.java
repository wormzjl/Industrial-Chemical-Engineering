package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.testworld.RefineryPlot.Lot;
import com.wormzjl.icheme.testworld.RefineryPlot.Side;
import com.wormzjl.icheme.testworld.UnitPlan.Foot;
import com.wormzjl.icheme.testworld.UnitPlan.Kind;
import com.wormzjl.icheme.testworld.UnitPlan.Row;

import java.util.List;
import java.util.function.Function;

/**
 * The six units of the reaction test world, each as the order its equipment stands in beside its rack (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, section 8, which says why each stands
 * where it does). The places follow from the sizes ({@link UnitPlan}). The high-pressure loop is told from the reactors' end in the order of the flow, so here, from the limit outwards, it reads backwards.
 */
final class UnitPlans {
    private UnitPlans() {}

    /** The ground a column's rig takes with its condenser, receiver, reflux pump and kettle, and U-400's for the two product columns to come. */
    static final Foot COLUMN = Foot.plot(28, 28), PRODUCT_COLUMNS = Foot.plot(30, 32);
    /** That place's name. */
    static final String PRODUCT_PLACE = "U-400 product columns";
    /** Bays of the rack past the last item of a row: to the reactors; or, where none stand, for the unit's own supplies and products at the far end. */
    private static final int TO_REACTORS = 2, TO_FAR_END = 8;

    /** The world's units in their places: each side from north to south. */
    static List<Lot> lots() {
        return List.of(new Lot("U-500", Side.WEST, cracker(feet(HydroCrackerUnit.SIZED))), new Lot("U-400", Side.WEST, residue(feet(HydroResidueUnit.SIZED))),
                new Lot("U-300", Side.WEST, diesel(feet(HydroUnit.SIZED))), new Lot("U-800", Side.EAST, hydrogen(feet(HydrogenUnit.SIZED))),
                new Lot("U-600", Side.EAST, treating(feet(TreatingUnit.SIZED))), new Lot("U-700", Side.EAST, sourWater(feet(SourWaterUnit.SIZED))));
    }

    /** What {@code sized} takes of the ground by its tags. */
    static Function<String, Foot> feet(HydroUnit.Sized sized) {
        return tag -> Foot.of(sized.shape(tag).withFront(front(sized.shape(tag))));
    }

    /** The way {@code shape}'s front looks, or the way against it: a lying drum, an exchanger and a set of adsorbers stand square to the rack, everything else as the constructor turns it to the north. */
    static Heading front(EquipmentShape shape) {
        boolean square = switch (shape.kind()) {
            case EXCHANGER, KETTLE, DRUM, ADSORBER -> true;
            default -> false;
        };
        var foot = Foot.of(shape.withFront(Heading.NORTH));
        return square && foot.along() > foot.across() ? Heading.EAST : Heading.NORTH;
    }

    /** A loop absorber's: its shell and a block round it, about its middle. */
    static Foot tower(LoopAbsorber absorber) {
        int n = (int) Math.ceil(absorber.diameter()) + 2;
        return new Foot(-(n - 1) / 2, n / 2, -(n - 1) / 2, n / 2);
    }

    static UnitPlan diesel(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        plan.next(Row.NORTH, HydroUnit.STRIPPER, Kind.COLUMN, COLUMN, 0);
        row(plan, feet, Row.NORTH, HydroUnit.LP_SEPARATOR);
        plan.next(Row.NORTH, HydroUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroUnit.ABSORBER), after(plan, HydroUnit.LP_SEPARATOR));
        row(plan, feet, Row.NORTH, HydroUnit.HP_SEPARATOR, HydroUnit.EFFLUENT_COOLER, HydroUnit.WASH_PUMP, HydroUnit.STRIPPER_EXCHANGER, HydroUnit.HYDROGEN_EXCHANGER, HydroUnit.FEED_EXCHANGER, HydroUnit.CHARGE_PUMP);
        compressors(plan, feet, HydroUnit.COMPRESSOR, HydroUnit.ABSORBER.tag(), HydroUnit.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroUnit.REACTOR, feet.apply(HydroUnit.REACTOR), null, null).corner(HydroUnit.HEATER, feet.apply(HydroUnit.HEATER), HydroUnit.REACTOR);
    }

    static UnitPlan residue(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        plan.next(Row.NORTH, PRODUCT_PLACE, Kind.COLUMN, PRODUCT_COLUMNS, 0);
        row(plan, feet, Row.NORTH, HydroResidueUnit.COLD_FLASH, HydroResidueUnit.HOT_FLASH);
        plan.next(Row.NORTH, HydroResidueUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroResidueUnit.ABSORBER), after(plan, HydroResidueUnit.HOT_FLASH));
        row(plan, feet, Row.NORTH, HydroResidueUnit.COLD_SEPARATOR, HydroResidueUnit.GAS_COOLER, HydroResidueUnit.WASH_PUMP, HydroResidueUnit.HOT_SEPARATOR, HydroResidueUnit.FEED_EXCHANGER,
                HydroResidueUnit.HYDROGEN_EXCHANGER, HydroResidueUnit.CHARGE_PUMP);
        compressors(plan, feet, HydroResidueUnit.COMPRESSOR, HydroResidueUnit.ABSORBER.tag(), HydroResidueUnit.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroResidueUnit.REACTOR, feet.apply(HydroResidueUnit.REACTOR), HydroResidueUnit.SECOND_REACTOR, feet.apply(HydroResidueUnit.SECOND_REACTOR))
                .corner(HydroResidueUnit.HEATER, feet.apply(HydroResidueUnit.HEATER), HydroResidueUnit.REACTOR);
    }

    static UnitPlan cracker(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        plan.next(Row.NORTH, HydroCrackerUnit.COLUMN, Kind.COLUMN, COLUMN, 0);
        plan.next(Row.NORTH, HydroCrackerUnit.COLUMN_HEATER, Kind.HEATER, feet.apply(HydroCrackerUnit.COLUMN_HEATER), after(plan, HydroCrackerUnit.COLUMN), UnitPlan.HEATER - UnitPlan.OFF_RACK, HydroCrackerUnit.COLUMN);
        plan.next(Row.NORTH, HydroCrackerUnit.FLASH_DRUM, Kind.VESSEL, feet.apply(HydroCrackerUnit.FLASH_DRUM), after(plan, HydroCrackerUnit.COLUMN_HEATER));
        plan.next(Row.NORTH, HydroCrackerUnit.ABSORBER.tag(), Kind.VESSEL, tower(HydroCrackerUnit.ABSORBER), after(plan, HydroCrackerUnit.FLASH_DRUM));
        row(plan, feet, Row.NORTH, HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.TREATER_COOLER, HydroCrackerUnit.WASH_PUMP, HydroCrackerUnit.PRODUCT_EXCHANGER, HydroCrackerUnit.CRACKER_GAS_EXCHANGER,
                HydroCrackerUnit.TREAT_GAS_EXCHANGER, HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.CHARGE_PUMP);
        plan.next(Row.SOUTH, HydroCrackerUnit.OIL_PUMP, Kind.PUMP, feet.apply(HydroCrackerUnit.OIL_PUMP), after(plan, HydroCrackerUnit.COLUMN));
        compressors(plan, feet, HydroCrackerUnit.TREATER_COMPRESSOR, HydroCrackerUnit.ABSORBER.tag(), HydroCrackerSheet.TRAIN);
        return plan.rack(TO_REACTORS).reactors(HydroCrackerUnit.TREATER, feet.apply(HydroCrackerUnit.TREATER), HydroCrackerUnit.CRACKER, feet.apply(HydroCrackerUnit.CRACKER))
                .corner(HydroCrackerUnit.HEATER, feet.apply(HydroCrackerUnit.HEATER), HydroCrackerUnit.TREATER)
                .corner(HydroCrackerUnit.GAS_HEATER, feet.apply(HydroCrackerUnit.GAS_HEATER), HydroCrackerUnit.CRACKER);
    }

    static UnitPlan treating(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        row(plan, feet, Row.NORTH, TreatingUnit.FLASH_DRUM, TreatingUnit.EXCHANGER);
        plan.next(Row.NORTH, TreatingUnit.REGENERATOR, Kind.COLUMN, COLUMN, after(plan, TreatingUnit.EXCHANGER));
        // The largest pump nearest the main rack, as its line is the longest.
        for (var pump : TreatingUnit.LEAN_PUMPS.reversed()) row(plan, feet, Row.SOUTH, pump.tag());
        row(plan, feet, Row.SOUTH, TreatingUnit.SURGE_DRUM, TreatingUnit.LEAN_COOLER);
        return plan.rack(TO_FAR_END);
    }

    static UnitPlan sourWater(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        row(plan, feet, Row.NORTH, SourWaterUnit.FEED_PUMP, SourWaterUnit.DRUM, SourWaterUnit.EXCHANGER);
        plan.next(Row.NORTH, SourWaterUnit.STRIPPER, Kind.COLUMN, COLUMN, after(plan, SourWaterUnit.EXCHANGER));
        row(plan, feet, Row.SOUTH, SourWaterUnit.WASH_PUMP, SourWaterUnit.WASH_DRUM, SourWaterUnit.WASH_COOLER);
        return plan.rack(TO_FAR_END);
    }

    static UnitPlan hydrogen(Function<String, Foot> feet) {
        var plan = new UnitPlan();
        row(plan, feet, Row.NORTH, HydrogenUnit.ADSORBERS);
        return plan.rack(TO_FAR_END);
    }

    /** {@code tags} in {@code row}, each after the last that stands there. */
    private static void row(UnitPlan plan, Function<String, Foot> feet, Row row, String... tags) {
        for (var tag : tags) {
            int from = plan.items().stream().filter(i -> row == Row.NORTH ? i.z1() < 0 : i.z0() >= 0).mapToInt(i -> i.d1() + 1).max().orElse(0);
            plan.next(row, tag, kind(tag), feet.apply(tag), from);
        }
    }

    /** The recycle compressor {@code recycle} across the rack from the absorber {@code absorber}, whose gas it takes, and the make-up's frames farther out, the last stage beside it: it gives into its discharge. */
    private static void compressors(UnitPlan plan, Function<String, Foot> feet, String recycle, String absorber, MakeupTrain train) {
        plan.next(Row.SOUTH, recycle, Kind.COMPRESSOR, feet.apply(recycle), plan.item(absorber).d0());
        int from = after(plan, recycle);
        for (int k = train.frames().size() - 1; k >= 0; k--) {
            String frame = train.frames().get(k), cooler = train.coolers().get(k);
            plan.stage(frame, feet.apply(frame), cooler, feet.apply(cooler), from);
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
}

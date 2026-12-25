package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;

import java.util.Map;

/**
 * An adsorber set as the placeholder gas purifier (batch 2026-12-23-test-world-hydroprocessing, PG): its beds' diameter and number. One
 * bed works while the others regenerate, so the whole feed at design flow goes through one open bed, at {@link Limit#ADSORBER_SPEED} at
 * most. The figure is this batch's choice for a placeholder. Auto takes two beds of the least diameter that holds it.
 *
 * <p>A pressure swing set (batch 2026-12-25-pressure-swing-adsorption, S1; {@link AdsorberUnit}) shares the size only: its product
 * depends on its beds, so its size is its door's, no sizing fact, and it is rated on what its run read ({@link #rateSet}).
 */
public final class AdsorberSizing {
    /** The beds Auto orders: one works, one regenerates. */
    public static final int BEDS = 2;

    private AdsorberSizing() {
    }

    /** @param diameter each bed's, m; {@code beds} how many stand in the set; {@code fact} false for the size of a swing set's door */
    public record Size(double diameter, int beds, boolean fact) implements UnitSize {
        public Size(double diameter, int beds) {
            this(diameter, beds, true);
        }

        public Size {
            if (!(diameter > 0) || !Double.isFinite(diameter) || beds < 1) throw new IllegalArgumentException("Invalid adsorber size");
        }

        @Override public EquipmentShape shape() {
            return UnitSize.unit(EquipmentShape.Kind.ADSORBER, diameter, beds, ProcessUnit.Bank.ONE);
        }
    }

    /** @param gas the feed at design flow, m³/s */
    public record Load(double gas) {
        public static Load of(FlowStream feed, DesignBasis basis) {
            return new Load(feed.empty() || feed.state() == null ? 0 : feed.state().volume() * basis.designFlow());
        }
    }

    /** Every limit of {@code load} read at {@code size}. */
    public static Rating rate(Load load, Size size) {
        if (!(load.gas() > 0)) return Rating.NONE;
        var readings = UnitSize.readings(UnitSize.built(size));
        readings.add(Limit.ADSORBER_SPEED.read(load.gas() / (Math.PI / 4 * size.diameter() * size.diameter())));
        return new Rating(readings);
    }

    /** A swing set of its door's {@code size} at its run's {@code readings}: the gas's speed over a bed on feed as a share of the one that lifts the pellets. */
    public static Rating rateSet(Map<String, Double> readings, Size size) {
        double gas = readings.getOrDefault(AdsorberUnit.GAS_SPEED, Double.NaN), lifting = readings.getOrDefault(AdsorberUnit.LIFTING_SPEED, Double.NaN);
        if (!(gas > 0) || !(lifting > 0)) return Rating.NONE;
        var read = UnitSize.readings(UnitSize.built(size));
        read.add(Limit.ADSORBER_LIFT.read(gas / lifting));
        return new Rating(read);
    }

    /** The least set of {@link #BEDS} beds that meets every limit. No load, no size. */
    public static Selection.Choice<Size> auto(Load load) {
        if (!(load.gas() > 0)) return Selection.Choice.none();
        return Selection.smallest(java.util.Arrays.stream(UnitSize.grid(EquipmentShape.Kind.ADSORBER)).mapToObj(d -> new Size(d, BEDS)).toList(), size -> rate(load, size));
    }
}

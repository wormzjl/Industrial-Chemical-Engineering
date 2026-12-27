package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;

import java.util.Map;

/**
 * An adsorber set (batch 2026-12-25-pressure-swing-adsorption, S1; {@link AdsorberUnit}): its beds' diameter and number. Its product depends on its beds, so its size is its door's, no sizing
 * fact, and it is rated on what its run read ({@link #rateSet}).
 */
public final class AdsorberSizing {
    private AdsorberSizing() {
    }

    /** @param diameter each bed's, m; {@code beds} how many stand in the set */
    public record Size(double diameter, int beds) implements UnitSize {
        public Size {
            if (!(diameter > 0) || !Double.isFinite(diameter) || beds < 1) throw new IllegalArgumentException("Invalid adsorber size");
        }

        /** The sheet never sizes a set. */
        @Override public boolean fact() {
            return false;
        }

        @Override public EquipmentShape shape() {
            return UnitSize.unit(EquipmentShape.Kind.ADSORBER, diameter, beds, ProcessUnit.Bank.ONE);
        }
    }

    /** A swing set of its door's {@code size} at its run's {@code readings}: the gas's speed over a bed on feed as a share of the one that lifts the pellets. */
    public static Rating rateSet(Map<String, Double> readings, Size size) {
        double gas = readings.getOrDefault(AdsorberUnit.GAS_SPEED, Double.NaN), lifting = readings.getOrDefault(AdsorberUnit.LIFTING_SPEED, Double.NaN);
        if (!(gas > 0) || !(lifting > 0)) return Rating.NONE;
        var read = UnitSize.readings(UnitSize.built(size));
        read.add(Limit.ADSORBER_LIFT.read(gas / lifting));
        return new Rating(read);
    }
}

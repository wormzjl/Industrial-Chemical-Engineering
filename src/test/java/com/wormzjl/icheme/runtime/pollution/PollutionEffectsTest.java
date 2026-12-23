package com.wormzjl.icheme.runtime.pollution;

import com.wormzjl.icheme.science.pollution.Channel;
import com.wormzjl.icheme.science.pollution.CubeKey;
import com.wormzjl.icheme.science.pollution.Exposure;
import com.wormzjl.icheme.science.pollution.PollutionField;
import com.wormzjl.icheme.science.pollution.PollutionSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The passes' first test of a cube, its index at no air share, never leaves out a cube that its own air share would let in. */
class PollutionEffectsTest {
    private static final PollutionSettings SETTINGS = PollutionSettings.DEFAULT;

    /** The amount that gives {@code index} in a cube of air share {@code share}. */
    private static double amount(double index, double share) {
        return index * Math.max(share, SETTINGS.closedAirShare()) * PollutionField.CUBE_AIR_MOLES;
    }

    @Test
    void aCubeWithAnEffectAtItsAirShareReaches() {
        double closed = SETTINGS.closedAirShare();
        for (double share : new double[] {0, closed / 2, closed, 0.3, 0.75, 1}) {
            for (double index : new double[] {0.05, 0.0999, 0.1, 0.1001, 0.5, 0.999, 1, 1.001, 4}) {
                for (var channel : Channel.values()) {
                    var amounts = new double[Channel.values().length];
                    amounts[channel.ordinal()] = amount(index, share);
                    var field = PollutionField.of(new long[] {CubeKey.of(1, 4, -2)}, amounts);
                    double at = PollutionField.index(field.amount(0, channel), share, SETTINGS);
                    double most = PollutionField.index(field.amount(0, channel), 0, SETTINGS);
                    if (Exposure.level(at) != Exposure.Level.NONE) {
                        assertTrue(PollutionEffects.reaches(field, 0, SETTINGS), channel + " " + index + " at " + share);
                    }
                    if (Ignition.ignites(at)) {
                        assertTrue(Ignition.ignites(most), index + " at " + share);
                    }
                    if (share <= closed) {
                        assertEquals(at, most, "a closed cube's index is the largest itself");
                    }
                }
            }
        }
    }

    @Test
    void aCubeBelowTheFirstEffectAtNoAirShareIsLeftOut() {
        var amounts = new double[Channel.values().length];
        java.util.Arrays.fill(amounts, amount(0.09, 0));
        assertFalse(PollutionEffects.reaches(PollutionField.of(new long[] {CubeKey.of(0, 0, 0)}, amounts), 0, SETTINGS));
    }
}

package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier;
import org.junit.jupiter.api.Test;

/** An adsorber set's product pressure on its page's edit form (batch 2026-12-25-pressure-swing-adsorption, W1). */
class PurifierSetTest {
    @Test
    void aProductPressureEditKeepsTheOtherSettings() {
        var held = new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, false);
        var spec = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withPurifier(held);
        assertEquals(new Purifier(60e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, false), FluidNetwork.purifierSet(spec, 60e5).purifier());
        var fresh = spec.withPurifier(Purifier.NONE);
        assertEquals(new Purifier(60e5), FluidNetwork.purifierSet(fresh, 60e5).purifier(), "a new set takes the defaults");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.purifierSet(spec, 0));
    }
}

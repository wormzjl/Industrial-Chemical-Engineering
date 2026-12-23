package com.wormzjl.icheme.world.level.block;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.Fitting;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.InlineMover;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.Shutoff;
import java.util.Arrays;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** A pipe block's one fitting property ({@link Fitting}): each valve, mover and window it draws reads back as itself. */
class FluidDeviceFittingTest {
    @Test
    void eachFittingReadsBackAsWhatWasFitted() {
        for (var mover : InlineMover.values()) assertEquals(mover, Fitting.of(mover).mover());
        for (var cutoff : PhysicalFluidTopology.Cutoff.values()) assertEquals(cutoff.name(), Fitting.of(cutoff).shutoff().name());
        for (var shutoff : Shutoff.values()) assertEquals(shutoff, Fitting.valueOf(shutoff.name()).shutoff());
        for (var axis : Direction.Axis.values()) assertEquals("sight_glass_" + axis.getName(), Fitting.sightGlass(axis).getSerializedName());
        assertEquals(3, Arrays.stream(Fitting.values()).filter(Fitting::sightGlass).count());
    }
}

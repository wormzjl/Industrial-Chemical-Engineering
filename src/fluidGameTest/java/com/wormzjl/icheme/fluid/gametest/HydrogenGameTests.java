package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydrogenRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * U-800, the reaction test world's hydrogen unit, alone at what the three loops take on fresh catalyst (batch 2026-12-25-amine-absorption, package T): it is built with its running sets and every control on and
 * comes up by itself within 5 minutes of play ({@link UnitRun}); then three reports in a row find its header at its pressure, its import shut, and its hydrogen's purity and recovery.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class HydrogenGameTests {
    private HydrogenGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40000, batch = "hydrogen-unit")
    public static void theUnitComesUpAndCarriesTheHeaderAlone(GameTestHelper helper) {
        UnitRun.runAndRemove(helper, () -> {
            var rig = rig(helper);
            rig.build();
            return new Making(rig);
        });
    }

    private static final class Making extends UnitRun<HydrogenRig> {
        Making(HydrogenRig rig) {
            super("U-800", rig, List.of());
        }

        @Override
        String status() {
            return rig.status();
        }

        @Override
        List<String> reactors() {
            return List.of();
        }

        @Override
        void limits() {
        }

        @Override
        void open() {
        }

        @Override
        List<String> misses(int report) {
            var out = rig.misses();
            var open = rig.unjoined();
            if (open != null) out.add(open);
            return out;
        }
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld} finds it. */
    private static HydrogenRig rig(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos below = HydrogenRig.BELOW, above = HydrogenRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return HydrogenRig.of(level, new BlockPos(at.getX(), ground, at.getZ()));
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}

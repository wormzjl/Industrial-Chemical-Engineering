package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.SourWaterRig;
import com.wormzjl.icheme.testworld.SourWaterUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/**
 * U-700, the reaction test world's sour water stripper, alone on the three units' sour waters as one stream (batch 2026-12-25-amine-absorption, T1.8c): it is built with its running sets and every
 * control on and comes up by itself within 5 minutes of play ({@link UnitRun}); then three reports in a row find its level, its stripped water and its balances at their sets.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class SourWaterGameTests {
    private SourWaterGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40000, batch = "sour-water")
    public static void theStripperComesUpAndCleansTheWater(GameTestHelper helper) {
        UnitRun.runAndRemove(helper, () -> {
            var rig = rig(helper);
            rig.build();
            return new Stripping(rig);
        });
    }

    /** The share of what crossed the unit in a report its books may miss by: the ions in the lines' buffers are not counted. */
    private static final double CLOSURE = .01;

    private static final class Stripping extends UnitRun<SourWaterRig> {
        private Map<String, Double> in, held;

        Stripping(SourWaterRig rig) {
            super("U-700", rig, List.of());
        }

        @Override
        String status() {
            return rig.status();
        }

        @Override
        List<String> reactors() {
            return List.of();
        }

        /** A drum over 1.4 bar takes no more of U-400's overhead water. */
        @Override
        void limits() {
            double drum = rig.pressure(SourWaterUnit.DRUM);
            if (drum >= 1.4e5) failure = "D-701 reached " + drum / 1e5 + " bar";
        }

        @Override
        void open() {
            in = rig.imbalance();
            held = rig.held();
        }

        @Override
        List<String> misses(int report) {
            var out = rig.misses();
            var open = rig.unjoined();
            if (open != null) out.add(open);
            // The column's wall, its condenser's spot with it: a green lamp on what the rig builds it of.
            var view = rig.plant.world.columnView(rig.plant.position(rig.plant.column.origin()));
            var wear = view == null ? null : view.wear();
            IChemE.LOGGER.info("sour_water wall {}", wear);
            if (wear == null || !(wear.rate() <= SheetMetallurgy.GREEN)) out.add("T-701's wall " + (wear == null ? "unread" : wear.rate() + " mm/y on " + wear.material()));
            double seconds = rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened);
            // What crosses the unit in a second, mol.
            var crossed = Map.of("ammonia", SourWaterUnit.sum(w -> w.ammonia() + w.salt()), "sulfide", SourWaterUnit.sum(w -> w.sulfide() + w.salt()), "water", SourWaterUnit.water());
            var now = rig.imbalance();
            var kept = rig.held();
            for (var what : crossed.keySet()) {
                double gap = (now.get(what) - in.get(what) - (kept.get(what) - held.get(what))) / (crossed.get(what) * seconds);
                IChemE.LOGGER.info("sour_water closure of {} {} of what crosses the unit; in less out {}, kept {}", what, gap, now.get(what) - in.get(what), kept.get(what) - held.get(what));
                if (!(Math.abs(gap) <= CLOSURE)) out.add(what + " closes to " + gap);
            }
            return out;
        }
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld} finds it. */
    private static SourWaterRig rig(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos below = SourWaterRig.BELOW, above = SourWaterRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return SourWaterRig.of(level, new BlockPos(at.getX(), ground, at.getZ()));
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}

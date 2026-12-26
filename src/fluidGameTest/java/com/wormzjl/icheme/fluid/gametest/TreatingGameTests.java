package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.TreatingRig;
import com.wormzjl.icheme.testworld.TreatingUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/**
 * U-600, the reaction test world's amine regeneration unit, alone on a rich solvent of its own (batch 2026-12-25-amine-absorption, T1.2): it is built
 * with its running sets and every control on and comes up by itself within 5 minutes of play ({@link UnitRun}); then three reports in a row find its levels, its
 * lean solvent and its balances at their sets. Then one absorber's solvent is set 15 % up, and later to a half: a lean pump
 * runs at one flow, and its spillback takes the rest.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class TreatingGameTests {
    private TreatingGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "treating")
    public static void theTreatingUnitComesUpAndRegenerates(GameTestHelper helper) {
        UnitRun.runAndRemove(helper, () -> {
            var rig = rig(helper);
            rig.build();
            return new Treating(rig);
        });
    }

    /** The share of what crossed the unit in a report its books may miss by: rounding. A line's buffer is no inventory: what it is minted with, on its first flow and after an edit of its valve, is booked nowhere, so those reports do not close. */
    private static final double CLOSURE = 1e-6;

    private static final class Treating extends UnitRun<TreatingRig> {
        private Map<String, Double> in, held;
        /** The reports since another solvent set went in. */
        private int changed;

        Treating(TreatingRig rig) {
            super("U-600", rig, List.of(solvent(rig, 1, 1.15), solvent(rig, 1, .5)));
        }

        /** The absorber behind lean pump {@code i} set to {@code share} of its design solvent for two reports, then back. */
        private static Outage solvent(TreatingRig rig, int i, double share) {
            var pump = TreatingUnit.LEAN_PUMPS.get(i);
            return new Outage(pump.lean() + " at " + share, 2 * REPORT + 50, null, () -> rig.solvent(pump, share), () -> rig.solvent(pump, 1));
        }

        @Override
        String status() {
            return rig.status();
        }

        @Override
        List<String> reactors() {
            return List.of();
        }

        /** The kettle and the drums stand under their pressures: a flash drum over 9 bar has lost its gas valve. */
        @Override
        void limits() {
            double drum = rig.pressure(TreatingUnit.FLASH_DRUM);
            if (drum >= 9e5) failure = "D-601 reached " + drum / 1e5 + " bar";
        }

        @Override
        void open() {
            in = rig.imbalance();
            held = rig.held();
        }

        @Override
        List<String> misses(int report) {
            var out = rig.misses();
            // Another solvent set: at the second report its flow is there, the other two are as they were, and every discharge holds.
            changed = phase % 2 == 1 ? changed + 1 : 0;
            if (changed == 2) for (var miss : rig.pumpMisses()) failure = "with another solvent set, " + miss;
            var open = rig.unjoined();
            if (open != null) out.add(open);
            double seconds = rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened);
            // What crosses the unit in a report: 22 kg/s of solvent, its 83 mol/s of amine, its 25 mol/s of sulfide.
            var crossed = Map.of("mass", TreatingUnit.SOLVENT_FLOW, "amine", TreatingUnit.SOLVENT_FLOW * TreatingUnit.AMINE_SHARE / .119163, "sulfide", TreatingUnit.SULFIDE_TAKEN);
            var now = rig.imbalance();
            var kept = rig.held();
            for (var what : crossed.keySet()) {
                double gap = (now.get(what) - in.get(what) - (kept.get(what) - held.get(what))) / (crossed.get(what) * seconds);
                IChemE.LOGGER.info("treating closure of {} {} of what crosses the unit; in less out {}, kept {}", what, gap, now.get(what) - in.get(what), kept.get(what) - held.get(what));
                if (!(Math.abs(gap) <= CLOSURE)) out.add(what + " closes to " + gap);
            }
            return out;
        }
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld} finds it. */
    private static TreatingRig rig(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos below = TreatingRig.BELOW, above = TreatingRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return TreatingRig.of(level, new BlockPos(at.getX(), ground, at.getZ()));
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}

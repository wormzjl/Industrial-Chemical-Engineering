package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The routes of the hydrogen's lines between the units of the reaction test world, from where the units stand (batch 2026-12-25-amine-absorption, package T), as {@link TreatingLinesTest}'s. */
final class HydrogenLinesTest {
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);

    /** Each unit's make-up and purge ends from its base, and the way out of the unit at each. */
    private record Ends(BlockPos makeup, Direction in, BlockPos purge, Direction out) {
    }

    private static final Map<String, Ends> ENDS = Map.of("U-300", new Ends(HydroDieselRig.MAKEUP_END, Direction.SOUTH, HydroDieselRig.PURGE_END, Direction.SOUTH),
            "U-400", new Ends(HydroResidueRig.MAKEUP_END, Direction.SOUTH, HydroResidueRig.PURGE_END, Direction.SOUTH),
            "U-500", new Ends(HydroCrackerRig.MAKEUP_END, Direction.SOUTH, HydroCrackerRig.PURGE_END, Direction.EAST));

    private final List<ReactionTestWorld.Unit<?>> units = ReactionTestWorld.UNITS;
    private final List<BlockPos> bases = ReactionTestWorld.bases(units, SPAWN);

    private int index(String unit) {
        return units.stream().map(ReactionTestWorld.Unit::name).toList().indexOf(unit);
    }

    private ControlYard.Box box(int i) {
        return ControlYard.Box.of(bases.get(i).offset(units.get(i).below()), bases.get(i).offset(units.get(i).above()));
    }

    private List<UnitLines.Run> runs(int raised) {
        var home = bases.get(index("U-800"));
        var joins = HydrogenUnit.LOOPS.stream().map(loop -> {
            var ends = ENDS.get(loop.unit());
            var base = bases.get(index(loop.unit()));
            return new HydrogenLines.Join(loop, new End(home.offset(HydrogenRig.HEADER_END), Direction.NORTH), new End(base.offset(ends.makeup()), ends.in()), new End(base.offset(ends.purge()), ends.out()),
                    new End(home.offset(HydrogenRig.PURGES_END), Direction.NORTH));
        }).toList();
        int east = java.util.stream.IntStream.range(0, units.size()).map(i -> box(i).high().getX()).max().orElseThrow();
        return HydrogenLines.runs(joins, box(index("U-800")).low(), east + 6, raised);
    }

    @Test
    void everyLineRunsPipeByPipeFromOneUnitsEndToTheOthers() {
        for (int raised : new int[] {0, UnitLines.RAISED}) {
            var runs = runs(raised);
            assertEquals(6, runs.stream().map(UnitLines.Run::name).distinct().count());
            var taken = new HashSet<BlockPos>();
            for (var run : runs) {
                assertEquals(1, run.before().distManhattan(run.cells().getFirst()), run.name());
                assertEquals(1, run.after().distManhattan(run.cells().getLast()), run.name());
                for (int i = 1; i < run.cells().size(); i++) assertEquals(1, run.cells().get(i - 1).distManhattan(run.cells().get(i)), run.name() + " at " + i);
                for (var at : run.cells()) assertTrue(taken.add(at), run.name() + " takes another line's cell " + at);
            }
        }
    }

    /** The largest unit's lines go through; the others branch off or end on them. */
    @Test
    void theHeaderBranchesAndThePurgesRunIntoOneLine() {
        var runs = runs(0);
        var home = bases.get(index("U-800"));
        for (boolean makeup : new boolean[] {true, false}) {
            var kind = runs.stream().filter(run -> run.name().startsWith("HYDROGEN TO ") == makeup).toList();
            var through = kind.getFirst();
            assertEquals("U-500", through.name().substring(through.name().length() - 5));
            assertEquals(home.offset(makeup ? HydrogenRig.HEADER_END : HydrogenRig.PURGES_END), makeup ? through.cells().getFirst() : through.cells().getLast(), "it goes through to U-800");
            for (var run : kind.subList(1, 3)) {
                var tee = makeup ? run.before() : run.after();
                assertTrue(through.cells().contains(tee) || kind.get(1).cells().contains(tee), run.name() + " ends on a line laid before it");
            }
        }
    }

    /** Over a player's head everywhere but at the ends, in no unit's box but the two a line joins, and on the ground the world clears. */
    @Test
    void theLinesKeepClearOfTheUnits() {
        var ground = ReactionTestWorld.ground(units, SPAWN);
        for (var run : runs(0)) {
            int own = index(run.name().substring(run.name().length() - 5)), home = index("U-800");
            for (var at : run.cells()) {
                assertTrue(ground.contains(at), run.name() + " leaves the ground at " + at);
                for (int i = 0; i < units.size(); i++) assertTrue(i == own || i == home || !box(i).contains(at), run.name() + " crosses " + units.get(i).name());
            }
            var low = run.cells().stream().filter(at -> at.getY() < SPAWN.getY() + HydrogenLines.MAKEUP_RACK).map(at -> new BlockPos(at.getX(), 0, at.getZ())).distinct().count();
            assertTrue(low <= 2, run.name() + " runs along the ground");
        }
    }
}

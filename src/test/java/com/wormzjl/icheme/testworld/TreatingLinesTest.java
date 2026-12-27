package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import com.wormzjl.icheme.testworld.TreatingLines.Join;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The routes of the solvent's lines between the units of the reaction test world, from where the units stand (batch 2026-12-25-amine-absorption, T1.7). */
final class TreatingLinesTest {
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);
    /** Each unit's lean and rich ends from its base, and the way out of the unit there. */
    private record Ends(BlockPos lean, BlockPos rich, Direction out) {
    }

    private static final Map<String, Ends> ENDS = Map.of("U-300", new Ends(HydroDieselRig.LEAN_END, HydroDieselRig.RICH_END, Direction.SOUTH),
            "U-400", new Ends(HydroResidueRig.LEAN_END, HydroResidueRig.RICH_END, Direction.SOUTH), "U-500", new Ends(HydroCrackerRig.LEAN_END, HydroCrackerRig.RICH_END, Direction.EAST));

    private final List<ReactionTestWorld.Unit<?>> units = ReactionTestWorld.UNITS;
    private final List<BlockPos> bases = ReactionTestWorld.bases(units, SPAWN);

    private ControlYard.Box box(int i) {
        return ControlYard.Box.of(bases.get(i).offset(units.get(i).below()), bases.get(i).offset(units.get(i).above()));
    }

    private List<UnitLines.Run> runs(int raised) {
        var home = bases.getLast();
        var joins = new java.util.ArrayList<Join>();
        for (int i = 0; i < TreatingUnit.LEAN_PUMPS.size(); i++) {
            var pump = TreatingUnit.LEAN_PUMPS.get(i);
            assertEquals(units.get(i).name(), pump.unit(), "the pumps stand in the order of the units");
            var ends = ENDS.get(pump.unit());
            joins.add(new Join(pump, new End(home.offset(TreatingRig.LEAN_END.east(TreatingRig.PUMPS_APART * i)), Direction.NORTH), new End(bases.get(i).offset(ends.lean()), ends.out()),
                    new End(bases.get(i).offset(ends.rich()), ends.out()), new End(home.offset(TreatingRig.RICH_END), Direction.NORTH)));
        }
        return TreatingLines.runs(joins, home().low(), home().high(), raised);
    }

    /** U-600's box: it stands last. */
    private ControlYard.Box home() {
        assertEquals("U-600", units.getLast().name());
        return box(units.size() - 1);
    }

    private static int apart(BlockPos a, BlockPos b) {
        return a.distManhattan(b);
    }

    @Test
    void everyLineRunsPipeByPipeFromOneUnitsEndToTheOthers() {
        for (int raised : new int[] {0, UnitLines.RAISED}) {
            var runs = runs(raised);
            assertEquals(6, runs.size());
            assertEquals(6, runs.stream().map(UnitLines.Run::name).distinct().count());
            var taken = new HashSet<BlockPos>();
            for (var run : runs) {
                assertEquals(1, apart(run.before(), run.cells().getFirst()), run.name());
                assertEquals(1, apart(run.after(), run.cells().getLast()), run.name());
                for (int i = 1; i < run.cells().size(); i++) assertEquals(1, apart(run.cells().get(i - 1), run.cells().get(i)), run.name() + " at " + i);
                for (var at : run.cells()) assertTrue(taken.add(at), run.name() + " takes another line's cell " + at);
            }
        }
    }

    @Test
    void theRichSolventsRunIntoOneLine() {
        var rich = runs(0).stream().filter(run -> run.name().startsWith(TreatingUnit.RICH)).toList();
        assertEquals(List.of("U-400", "U-500", "U-300"), rich.stream().map(run -> run.name().substring(run.name().length() - 5)).toList(), "the largest first");
        assertEquals(bases.getLast().offset(TreatingRig.RICH_END), rich.getFirst().cells().getLast(), "it goes through to U-600");
        for (var run : rich.subList(1, 3)) assertTrue(rich.getFirst().cells().contains(run.after()) || rich.get(1).cells().contains(run.after()), run.name() + " ends on a line laid before it");
    }

    /** Over a player's head everywhere but at the ends, in no unit's box but the two a line joins, and on the ground the world clears. */
    @Test
    void theLinesKeepClearOfTheUnits() {
        var ground = ReactionTestWorld.ground(units, SPAWN);
        for (var run : runs(0)) {
            int own = units.stream().map(ReactionTestWorld.Unit::name).toList().indexOf(run.name().substring(run.name().length() - 5));
            for (var at : run.cells()) {
                assertTrue(ground.contains(at), run.name() + " leaves the ground at " + at);
                for (int i = 0; i < units.size() - 1; i++) assertTrue(i == own || !box(i).contains(at), run.name() + " crosses " + units.get(i).name());
            }
            var low = run.cells().stream().filter(at -> at.getY() < SPAWN.getY() + TreatingLines.LEAN_RACK).map(at -> new BlockPos(at.getX(), 0, at.getZ())).distinct().count();
            assertTrue(low <= 2, run.name() + " runs along the ground");
        }
    }
}

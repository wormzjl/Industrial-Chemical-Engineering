package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** The water's lines between U-700 and the three units as the reaction test world lays them ({@link SourWaterLines}), on its own bases, without a world: as {@link HydrogenLinesTest}. */
final class SourWaterLinesTest {
    private static final BlockPos SPAWN = new BlockPos(13, -59, -7);
    /** Each unit's ends by their streams, from its base; U-500's treating row opens to the east. */
    private static final Map<String, Map<String, End>> ENDS = Map.of(
            "U-300", Map.of(HydroUnit.WASH_WATER, new End(HydroDieselRig.WASH_END, Direction.SOUTH), HydroUnit.SOUR_WATER, new End(HydroDieselRig.SOUR_END, Direction.SOUTH)),
            "U-400", Map.of(HydroResidueUnit.WASH_WATER, new End(HydroResidueRig.WASH_END, Direction.SOUTH), HydroResidueUnit.SOUR_WATER, new End(HydroResidueRig.SOUR_END, Direction.SOUTH),
                    HydroResidueUnit.OVERHEAD_WATER, new End(HydroResidueRig.OVERHEAD_WATER_END, Direction.SOUTH)),
            "U-500", Map.of(HydroCrackerUnit.WASH_WATER, new End(HydroCrackerRig.WASH_END, Direction.EAST), HydroCrackerUnit.SOUR_WATER, new End(HydroCrackerRig.SOUR_END, Direction.EAST),
                    HydroCrackerUnit.WASH_WATER_2, new End(HydroCrackerRig.WASH_END_2, Direction.SOUTH), HydroCrackerUnit.SOUR_WATER_2, new End(HydroCrackerRig.SOUR_END_2, Direction.SOUTH)));

    private final List<ReactionTestWorld.Unit<?>> units = ReactionTestWorld.UNITS;
    private final List<BlockPos> bases = ReactionTestWorld.bases(units, SPAWN);

    private int index(String unit) {
        return units.stream().map(ReactionTestWorld.Unit::name).toList().indexOf(unit);
    }

    private ControlYard.Box box(int i) {
        return ControlYard.Box.of(bases.get(i).offset(units.get(i).below()), bases.get(i).offset(units.get(i).above()));
    }

    private End end(String unit, String stream) {
        var end = ENDS.get(unit).get(stream);
        return new End(bases.get(index(unit)).offset(end.at()), end.out());
    }

    private List<UnitLines.Run> runs(int raised) {
        var home = bases.get(index("U-700"));
        var sours = SourWaterUnit.WATERS.stream().map(w -> new SourWaterLines.Join(w.line(), w.mass(), end(w.unit(), w.stream()), new End(home.offset(SourWaterRig.SOUR_END), Direction.NORTH))).toList();
        var washes = SourWaterUnit.WASHES.stream().map(w -> new SourWaterLines.Join(w.line(), w.mass(), end(w.unit(), w.stream()), new End(home.offset(SourWaterRig.WASH_END), Direction.NORTH))).toList();
        int east = IntStream.range(0, units.size()).map(i -> box(i).high().getX()).max().orElseThrow();
        return SourWaterLines.runs(sours, washes, box(index("U-700")).low(), east + 2, raised);
    }

    private static boolean sour(UnitLines.Run run) {
        return run.name().contains(" FROM ");
    }

    @Test
    void everyLineRunsPipeByPipeFromOneUnitsEndToTheOthers() {
        for (int raised : new int[]{0, UnitLines.RAISED}) {
            var runs = runs(raised);
            assertEquals(9, runs.stream().map(UnitLines.Run::name).distinct().count());
            var taken = new HashSet<BlockPos>();
            for (var run : runs) {
                assertFalse(run.cells().isEmpty(), run.name());
                assertEquals(1, run.before().distManhattan(run.cells().getFirst()), run.name());
                assertEquals(1, run.after().distManhattan(run.cells().getLast()), run.name());
                for (int i = 1; i < run.cells().size(); i++) assertEquals(1, run.cells().get(i - 1).distManhattan(run.cells().get(i)), run.name() + " at " + i);
                for (var at : run.cells()) assertTrue(taken.add(at), run.name() + " takes another line's cell " + at);
            }
        }
    }

    /** One line of each kind goes through; every other ends on one laid before it. */
    @Test
    void theSourWatersRunIntoOneLineAndTheWashBranchesOffAnother() {
        for (boolean sour : new boolean[]{true, false}) {
            var kind = runs(0).stream().filter(run -> sour(run) == sour).toList();
            var home = bases.get(index("U-700")).offset(sour ? SourWaterRig.SOUR_END : SourWaterRig.WASH_END);
            var through = kind.getFirst();
            assertEquals(home, sour ? through.cells().getLast() : through.cells().getFirst(), "it goes through to U-700");
            var laid = new HashSet<>(through.cells());
            for (var run : kind.subList(1, kind.size())) {
                assertTrue(laid.contains(sour ? run.after() : run.before()), run.name() + " ends on a line laid before it");
                laid.addAll(run.cells());
            }
        }
    }

    /** In no unit's box but the two a line joins, on the ground the world clears, and clear of the solvent's and the hydrogen's racks. */
    @Test
    void theLinesKeepClearOfTheUnits() {
        var ground = ReactionTestWorld.ground(units, SPAWN);
        for (var run : runs(0)) {
            int own = index(run.name().substring(run.name().length() - 5)), home = index("U-700"), rack = SPAWN.getY() + (sour(run) ? SourWaterLines.SOUR_RACK : SourWaterLines.WASH_RACK);
            for (var at : run.cells()) {
                assertTrue(ground.contains(at), run.name() + " leaves the ground at " + at);
                for (int i = 0; i < units.size(); i++) assertTrue(i == own || i == home || !box(i).contains(at), run.name() + " crosses " + units.get(i).name());
            }
            var off = run.cells().stream().filter(at -> at.getY() != rack).map(at -> new BlockPos(at.getX(), 0, at.getZ())).distinct().count();
            assertTrue(off <= 2, run.name() + " leaves its rack but at its ends");
        }
    }
}

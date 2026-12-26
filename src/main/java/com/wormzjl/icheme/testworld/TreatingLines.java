package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The solvent's lines between U-600 and the absorbers of the three hydroprocessing units (batch 2026-12-25-amine-absorption, T1.7): the first lines between units of a test world. Each begins
 * and ends at a pipe its unit left open at its edge ({@link HydroUnitRig#joins}).
 *
 * <pre>
 *  plan view, north up
 *   +-- U-300 --+   +-- U-400 --+   +-- U-500 --+==+
 *         ||              ||        |           |  ||
 *         ||              ||        +-----------+  ||
 *         ||              ||                       ||
 *         ++==============++=========================   the lanes, in the gap north of U-600
 *                                       | | | |
 *                                 +-------- U-600 --------+
 * </pre>
 * They run on racks a player walks under, the rich ones two blocks over the lean ones, so no two meet where they cross. Each unit has a lean line of its own from its pump. The rich ones run into one: the
 * largest unit's goes through to U-600, and the others end on it. A rich line is let down at its absorber, so it stands at the flash drum's pressure and carries the gas that comes out.
 */
public final class TreatingLines {
    /** The heights the lean and the rich lines run at, blocks over the ground, and the most both are raised by where something stands in their way. */
    static final int LEAN_RACK = 4, RICH_RACK = 6, RAISED = 8;

    /** One unit's four ends: where its lean solvent leaves U-600 and reaches the unit, and where its rich solvent leaves the unit and returns to U-600, the same for every unit. */
    record Join(TreatingUnit.LeanPump pump, End leaves, End reaches, End rich, End returns) {
    }

    /** A line between two units: its cells in its stream's order, and the pipe before the first and after the last. */
    record Run(String name, List<BlockPos> cells, BlockPos before, BlockPos after) {
        Run {
            cells = List.copyOf(cells);
        }
    }

    private final PlantBuilder plant;
    private final Map<String, List<BlockPos>> lines = new LinkedHashMap<>();
    private final Map<String, Double> bores = new LinkedHashMap<>();
    private final List<Run> runs;

    /**
     * The lines of {@code joins} to the unit whose box has the corners {@code low} and {@code high}, {@code raised} blocks over their racks: each up from its unit's edge, straight to its lane north of that box, along
     * it, and in from the north. A unit that opens to the east has the box's east edge in line with its own, and its lines run down beside both. The lean lanes lie in the order of {@code joins}, whose pumps
     * stand from west to east, the first nearest the box: so none crosses another.
     */
    static List<Run> runs(List<Join> joins, BlockPos low, BlockPos high, int raised) {
        var out = new ArrayList<Run>();
        for (int i = 0; i < joins.size(); i++) {
            var j = joins.get(i);
            var cells = cells(j.reaches(), j.leaves(), low.getZ() - 1 - 2 * i, high.getX() + 2, low.getY() + LEAN_RACK + raised);
            out.add(new Run(j.pump().lean(), cells.reversed(), j.leaves().pipe(), j.reaches().pipe()));
        }
        var rich = new LinkedHashMap<String, End>();
        joins.stream().sorted(Comparator.comparingDouble(join -> -join.pump().flow())).forEach(j -> rich.put(j.pump().rich(), j.rich()));
        if (!joins.isEmpty()) out.addAll(collected(rich, joins.getFirst().returns(), low.getZ() - 1 - 2 * joins.size(), high.getX() + 4, low.getY() + RICH_RACK + raised));
        return out;
    }

    /** The lines from the units' ends {@code from}, by their names, to the one end {@code to}: the first goes through, and each of the others ends on the first cell of a line before it ({@link #cells}). */
    static List<Run> collected(Map<String, End> from, End to, int lane, int east, int y) {
        var out = new ArrayList<Run>();
        var taken = new HashSet<BlockPos>();
        from.forEach((name, end) -> {
            var cells = cells(end, to, lane, east, y);
            int last = 0;
            while (last < cells.size() && !taken.contains(cells.get(last))) last++;
            out.add(new Run(name, cells.subList(0, last), end.pipe(), last < cells.size() ? cells.get(last) : to.pipe()));
            taken.addAll(cells.subList(0, last));
        });
        return out;
    }

    /** From a unit's end {@code from} at height {@code y} to the lane, by the column {@code east} where the end opens to the east, along the lane and down onto {@code to}. */
    private static List<BlockPos> cells(End from, End to, int lane, int east, int y) {
        BlockPos a = from.at(), b = to.at();
        var corners = new ArrayList<>(List.of(a, a.atY(y)));
        if (from.out() == Direction.EAST) corners.addAll(List.of(new BlockPos(east, y, a.getZ()), new BlockPos(east, y, lane)));
        else corners.add(new BlockPos(a.getX(), y, lane));
        corners.addAll(List.of(new BlockPos(b.getX(), y, lane), b.atY(y), b));
        var out = new ArrayList<>(List.of(a));
        for (int i = 1; i < corners.size(); i++) {
            var next = corners.get(i);
            while (!out.getLast().equals(next)) {
                var last = out.getLast();
                var way = Direction.fromDelta(Integer.signum(next.getX() - last.getX()), Integer.signum(next.getY() - last.getY()), Integer.signum(next.getZ() - last.getZ()));
                out.add(last.relative(Objects.requireNonNull(way, "a slanting line")));
            }
        }
        return out;
    }

    /**
     * Lays the lines between {@code treating} and {@code units}, each of which stands with its ends open. The chunks they cross are held with {@code treating}'s.
     *
     * @throws IllegalStateException where no height up to {@link #RAISED} over the racks is clear
     */
    static TreatingLines join(TreatingRig treating, List<HydroUnitRig> units) {
        var joins = new ArrayList<Join>();
        for (var pump : TreatingUnit.LEAN_PUMPS) for (var unit : units)
            if (unit.absorber != null && unit.absorber.pump().equals(pump)) joins.add(new Join(pump, treating.joins.get(pump.lean()), unit.joins.get(LoopAbsorber.LEAN), unit.joins.get(LoopAbsorber.RICH), treating.joins.get(TreatingUnit.RICH)));
        var held = new HashSet<BlockPos>();
        for (var unit : units) for (var cells : List.of(unit.plant.reserved, unit.plant.kept)) held.addAll(cells);
        for (var cells : List.of(treating.plant.reserved, treating.plant.kept)) held.addAll(cells);
        for (var j : joins) for (var end : List.of(j.leaves(), j.reaches(), j.rich(), j.returns())) held.remove(end.at());
        BlockPos blocked = null;
        for (int raised = 0; raised <= RAISED; raised++) {
            var runs = runs(joins, treating.plant.low, treating.plant.high, raised);
            ForcedChunks.claim(treating.plant.level, treating.plant, chunks(runs));
            blocked = blocked(treating.plant, runs, held);
            if (blocked == null) return new TreatingLines(treating, units, runs);
        }
        throw new IllegalStateException("The solvent's lines are blocked at " + blocked.toShortString());
    }

    private static @Nullable BlockPos blocked(PlantBuilder plant, List<Run> runs, Set<BlockPos> held) {
        for (var run : runs) for (var at : run.cells()) if (!plant.level.getBlockState(at).isAir() || held.contains(at)) return at;
        return null;
    }

    private TreatingLines(TreatingRig treating, List<HydroUnitRig> units, List<Run> runs) {
        this.runs = runs;
        plant = ColumnTestWorld.refineryBuilder(treating.plant.level, treating.plant.base, BlockPos.ZERO, BlockPos.ZERO);
        plant.services = Service::treating;
        for (var pump : TreatingUnit.LEAN_PUMPS) bores.put(pump.lean(), treating.bores.get(pump.lean()));
        for (var unit : units) if (unit.absorber != null) bores.put(unit.absorber.pump().rich(), unit.bores.get(LoopAbsorber.RICH));
        for (var run : runs) {
            plant.lay(run.name(), run.cells(), run.before(), run.after(), bores.get(run.name()));
            lines.put(run.name(), run.cells());
            IChemE.LOGGER.info("treating_lines line=\"{}\" bore={} pipes={} from {} to {}", run.name(), bores.get(run.name()), run.cells().size(), run.before().toShortString(), run.after().toShortString());
        }
    }

    /** The chunks the lines cross. */
    List<ChunkPos> chunks() {
        return chunks(runs);
    }

    private static List<ChunkPos> chunks(List<Run> runs) {
        return runs.stream().flatMap(run -> run.cells().stream()).map(ChunkPos::new).distinct().toList();
    }

    /** What is wrong with the lines as they stand, or null: each pipe at its bore and joined to the next, each end taken by the pipe it meets. */
    public @Nullable String unjoined() {
        var wrong = new ArrayList<String>();
        HydroUnitRig.unlaid(plant, lines, bores, wrong);
        for (var run : runs) {
            meets(run.name(), run.before(), run.cells().getFirst(), wrong);
            meets(run.name(), run.after(), run.cells().getLast(), wrong);
        }
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    private void meets(String name, BlockPos pipe, BlockPos end, List<String> wrong) {
        var r = plant.world.at(plant.position(pipe)).orElse(null);
        if (r == null || (r.device().joints() & 1 << PlantBuilder.toward(pipe, end).ordinal()) == 0) wrong.add(name + " does not meet the pipe at " + pipe.toShortString());
    }
}

package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.HydroUnitRig.End;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Lines between the units of a test world, on racks a player walks under (batch 2026-12-25-amine-absorption): the solvent's ({@link TreatingLines}), the hydrogen's ({@link HydrogenLines}) and the water's ({@link SourWaterLines}). Each begins and
 * ends at a pipe its unit left open at its edge ({@link HydroUnitRig#joins}), or on another line of its kind.
 */
public final class UnitLines {
    /** The most a set of lines is raised over its racks where something stands in their way, blocks. */
    static final int RAISED = 8;

    /** A line between two units: its cells in its stream's order, and the pipe before the first and after the last. */
    record Run(String name, List<BlockPos> cells, BlockPos before, BlockPos after) {
        Run {
            cells = List.copyOf(cells);
        }
    }

    private final PlantBuilder plant;
    private final Map<String, List<BlockPos>> lines = new LinkedHashMap<>();
    private final Map<String, Double> bores;
    private final List<Run> runs;
    /** The rigs whose ends the lines join. */
    private final List<HydroUnitRig> rigs;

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
    static List<BlockPos> cells(End from, End to, int lane, int east, int y) {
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
     * Lays the lines {@code runs} gives for a height over their racks, at {@code bores}, between {@code home}, whose chunks hold theirs, and {@code units}: they stand with {@code ends} open.
     *
     * @throws IllegalStateException where no height up to {@link #RAISED} over the racks is clear
     */
    static UnitLines lay(HydroUnitRig home, List<HydroUnitRig> units, List<End> ends, IntFunction<List<Run>> runs, Map<String, Double> bores, Function<String, Service> services) {
        var held = new HashSet<BlockPos>();
        for (var unit : units) for (var cells : List.of(unit.plant.reserved, unit.plant.kept)) held.addAll(cells);
        for (var cells : List.of(home.plant.reserved, home.plant.kept)) held.addAll(cells);
        for (var end : ends) held.remove(end.at());
        BlockPos blocked = null;
        for (int raised = 0; raised <= RAISED; raised++) {
            var laid = runs.apply(raised);
            ForcedChunks.claim(home.plant.level, home.plant, chunks(laid));
            blocked = blocked(home.plant, laid, held);
            if (blocked == null) {
                var rigs = new ArrayList<>(units);
                rigs.add(home);
                return new UnitLines(home, rigs, laid, bores, services);
            }
        }
        throw new IllegalStateException("The lines to " + home.getClass().getSimpleName() + " are blocked at " + blocked.toShortString());
    }

    private static @Nullable BlockPos blocked(PlantBuilder plant, List<Run> runs, Set<BlockPos> held) {
        for (var run : runs) for (var at : run.cells()) if (!plant.level.getBlockState(at).isAir() || held.contains(at)) return at;
        return null;
    }

    private UnitLines(HydroUnitRig home, List<HydroUnitRig> rigs, List<Run> runs, Map<String, Double> bores, Function<String, Service> services) {
        this.runs = runs;
        this.rigs = List.copyOf(rigs);
        this.bores = bores;
        plant = ColumnTestWorld.refineryBuilder(home.plant.level, home.plant.base, BlockPos.ZERO, BlockPos.ZERO);
        plant.services = services;
        for (var run : runs) {
            plant.lay(run.name(), run.cells(), run.before(), run.after(), bores.get(run.name()));
            lines.put(run.name(), run.cells());
            IChemE.LOGGER.info("unit_lines line=\"{}\" bore={} pipes={} from {} to {}", run.name(), bores.get(run.name()), run.cells().size(), run.before().toShortString(), run.after().toShortString());
        }
    }

    /** The chunks the lines cross. */
    List<ChunkPos> chunks() {
        return chunks(runs);
    }

    private static List<ChunkPos> chunks(List<Run> runs) {
        return runs.stream().flatMap(run -> run.cells().stream()).map(ChunkPos::new).distinct().toList();
    }

    /** What is wrong with the lines as they stand, or null: each pipe at its bore and joined to the next, each end taken by the pipe it meets, the unit's own line there running the same way. */
    public @Nullable String unjoined() {
        var wrong = new ArrayList<String>();
        HydroUnitRig.unlaid(plant, lines, bores, wrong);
        for (var run : runs) {
            meets(run.name(), run.before(), run.cells().getFirst(), wrong);
            meets(run.name(), run.after(), run.cells().getLast(), wrong);
            for (var rig : rigs) rig.lines.forEach((name, path) -> {
                if (path.getFirst().equals(run.before())) wrong.add(run.name() + " draws from " + name + " where that begins");
                if (path.getLast().equals(run.after())) wrong.add(run.name() + " gives to " + name + " where that ends");
            });
        }
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    private void meets(String name, BlockPos pipe, BlockPos end, List<String> wrong) {
        var r = plant.world.at(plant.position(pipe)).orElse(null);
        if (r == null || (r.device().joints() & 1 << PlantBuilder.toward(pipe, end).ordinal()) == 0) wrong.add(name + " does not meet the pipe at " + pipe.toShortString());
    }
}

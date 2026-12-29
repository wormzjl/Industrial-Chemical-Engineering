package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Built;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * The reaction test world's units on their refinery plot ({@link RefineryPlot}; batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, step L2): the roads, each unit beside its own rack, the main
 * rack with the lines between the units, and the control room with a station and a process simulator for each unit and three big screens. {@link ReactionTestWorld} builds the row until every unit has a rig that
 * stands by its rack ({@link Unit#byRack}); then it builds this, and the row goes.
 */
public final class RefineryWorld {
    /** The units that stand, in the order given. */
    public final List<Built<?>> units;
    private final @Nullable RackLines lines;

    private RefineryWorld(List<Built<?>> units, @Nullable RackLines lines) {
        this.units = List.copyOf(units);
        this.lines = lines;
    }

    /** The ground all of it takes with the spawn at {@code spawn}, which lies at its south edge: the player looks north, over the control room. */
    public static ControlYard.Box ground(BlockPos spawn) {
        return RefineryPlot.of(spawn).ground(HydroUnitRig.TALL);
    }

    /**
     * Those of {@code units} that have a rig by the rack, each in its place of the plot whose spawn is {@code spawn}, a clear cell on the ground. Each is tried by itself: a fault is logged and leaves the others. The
     * chunks of the units are held until their settings are in or their plants are released, those of the lines between them until {@link #release}.
     */
    public static RefineryWorld build(ServerLevel level, BlockPos spawn, List<Unit<?>> units) {
        var plot = RefineryPlot.of(spawn);
        plot.pave(level);
        var rigs = new LinkedHashMap<Unit<?>, HydroUnitRig>();
        for (var unit : units) try {
            var rig = rig(level, unit, plot.place(unit.name()));
            if (rig != null) rigs.put(unit, rig);
            else IChemE.LOGGER.warn("refinery_world unit={} has no rig beside its rack yet; its place stays empty", unit.name());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("refinery_world unit={} build failed", unit.name(), e);
        }
        RackLines lines = null;
        try {
            var named = new LinkedHashMap<String, HydroUnitRig>();
            rigs.forEach((unit, rig) -> named.put(unit.name(), rig));
            lines = RackLines.lay(level, plot, named);
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("refinery_world the lines between the units failed; the units stand", e);
        }
        var room = room(level, plot);
        for (var name : RefineryPlot.SCREENS) try {
            YardKit.wall(room, plot.screen(RefineryPlot.SCREENS.indexOf(name)), RefineryPlot.SCREEN_COLUMNS, RefineryPlot.SCREEN_ROWS, Direction.SOUTH);
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("refinery_world unit={} big screen failed", name, e);
        }
        var out = new ArrayList<Built<?>>();
        rigs.forEach((unit, rig) -> out.add(built(unit, rig, plot, room)));
        for (int i = 0; i < units.size(); i++) try {
            ColumnTestWorld.placeSimulator(level, plot.simulator(i), units.get(i).simulatorCase().get());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("refinery_world unit={} simulator failed", units.get(i).name(), e);
        }
        IChemE.LOGGER.info("refinery_world built spawn={} units={} main_rack={} wide tiers={} lines={}", spawn.toShortString(), out.stream().map(u -> u.unit.name()).toList(), plot.width, plot.mainRack().tiers(), lines != null);
        return new RefineryWorld(out, lines);
    }

    /** {@code unit} built at {@code place}; null where it has no rig by the rack. */
    private static <R extends HydroUnitRig> @Nullable R rig(ServerLevel level, Unit<R> unit, RefineryPlot.Place place) {
        if (unit.byRack() == null) return null;
        var rig = unit.byRack().apply(level, place.limit());
        rig.on(place);
        try {
            unit.build().accept(rig);
        } catch (RuntimeException failure) {
            rig.plant.release();
            throw failure;
        }
        IChemE.LOGGER.info("refinery_world unit={} built limit={} devices={} structures={} box={}..{}", unit.name(), place.limit().toShortString(), rig.plant.devices.size(), rig.plant.structures.size(),
                rig.plant.low.toShortString(), rig.plant.high.toShortString());
        return rig;
    }

    /** {@code unit} with its Control station in the control room {@code room}; without one where that fails (logged). */
    @SuppressWarnings("unchecked") // Its own rig, from rig(..) above.
    private static <R extends HydroUnitRig> Built<R> built(Unit<R> unit, HydroUnitRig rig, RefineryPlot plot, PlantBuilder room) {
        UnitStation station = null;
        try {
            var place = plot.place(unit.name());
            int screen = RefineryPlot.SCREENS.indexOf(unit.name());
            station = UnitStation.build(unit.name(), rig, unit.trends(), room, place.station(), place.trunk(), screen < 0 ? null : plot.screen(screen));
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("refinery_world unit={} station failed; the unit stands", unit.name(), e);
        }
        return new Built<>(unit, (R) rig, station);
    }

    /** The control room's box. No cable between the screens and the stations above the floor, where the operators look, nor where an operator or the spawn stands. */
    private static PlantBuilder room(ServerLevel level, RefineryPlot plot) {
        var box = plot.controlRoom();
        var room = new PlantBuilder(level, plot.spawn, box.low().subtract(plot.spawn), box.high().subtract(plot.spawn));
        for (var at : BlockPos.betweenClosed(new BlockPos(box.x0(), box.y0() + 1, plot.room + RefineryPlot.SCREEN_ROW + 1), new BlockPos(box.x1(), box.y1(), plot.room + RefineryPlot.STATION_ROW - 1)))
            room.reserved.add(at.immutable());
        for (var place : plot.places()) for (int dy = 0; dy < 3; dy++) room.reserved.add(place.station().at().south().above(dy));
        return room;
    }

    /** The chunks held for it while the units {@code left} wait for their settings; none where none does. */
    List<ChunkPos> chunks(Collection<Built<?>> left) {
        var out = new LinkedHashSet<ChunkPos>();
        if (left.isEmpty()) return List.of();
        for (var unit : left) out.addAll(unit.chunks());
        if (lines != null) out.addAll(lines.chunks());
        return List.copyOf(out);
    }

    /** Lets the chunks of the lines between the units go; each unit's go with its plant. */
    public void release() {
        if (lines != null) lines.release();
    }

    /** What does not stand or is not joined, by the unit's name or "between the units"; empty: nothing. */
    public Map<String, String> unjoined() {
        var out = new LinkedHashMap<String, String>();
        for (var unit : units) {
            var open = unit.rig.unjoined();
            if (open != null) out.put(unit.unit.name(), open);
        }
        var between = lines == null ? "no lines" : lines.unjoined();
        if (between != null) out.put("between the units", between);
        return out;
    }
}

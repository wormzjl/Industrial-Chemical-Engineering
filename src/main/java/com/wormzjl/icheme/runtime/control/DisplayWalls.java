package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.*;

/**
 * Display walls in the world (control system brief 20, section 4.1): the server side of {@link WallShapes}. A panel's
 * placement and removal apply the rules at once (structural, as a sensor's installation: no engine event); a wall's chunk
 * load checks it once its whole rectangle is loaded (registry first: a missing panel is never set back). Each record is
 * a console's {@link ControlFacts.Panel} with {@link WallFacts}; its one socket stands on one of its panels.
 */
final class DisplayWalls {
    private final ControlFacts facts;
    /** The service: a record's removal (its facts, socket, run state and publication) and a rack's cables read again. */
    private final ControlService service;

    DisplayWalls(ControlFacts facts, ControlService service) {
        this.facts = facts;
        this.service = service;
    }

    static WallShapes.Panel panel(BlockPos cell, Direction facing) {
        return new WallShapes.Panel(cell.getX(), cell.getY(), cell.getZ(), facing.get2DDataValue());
    }

    static BlockPos pos(WallShapes.Panel p) {
        return new BlockPos(p.x(), p.y(), p.z());
    }

    /** The panel at {@code cell} of {@code level}, or null where none stands or its chunk is not loaded. */
    private static WallShapes.Panel standing(Level level, BlockPos cell) {
        if (!level.isLoaded(cell)) return null;
        var state = level.getBlockState(cell);
        return state.getBlock() instanceof DisplayPanelBlock ? panel(cell, state.getValue(DisplayPanelBlock.FACING)) : null;
    }

    /** What a gather saw: the panels, and whether an unloaded cell cut it short (then nothing is decided). */
    private record Gathered(Set<WallShapes.Panel> cells, boolean complete) {}

    /**
     * The panels joined to {@code seeds} (each of its facing, in its plane), at most {@link WallShapes#FILL_LIMIT} a seed;
     * incomplete where a neighbour's chunk is not loaded.
     */
    private static Gathered gather(Level level, Collection<WallShapes.Panel> seeds) {
        var out = new LinkedHashSet<WallShapes.Panel>();
        boolean complete = true;
        for (var seed : seeds) {
            if (out.contains(seed)) continue;
            var queue = new ArrayDeque<WallShapes.Panel>();
            queue.add(seed);
            out.add(seed);
            int count = 0;
            while (!queue.isEmpty() && count++ < WallShapes.FILL_LIMIT) {
                var p = queue.poll();
                for (var n : List.of(p.step(1, 0), p.step(-1, 0), p.step(0, 1), p.step(0, -1))) {
                    if (out.contains(n)) continue;
                    var at = pos(n);
                    if (!level.isLoaded(at)) {
                        complete = false;
                        continue;
                    }
                    var s = standing(level, at);
                    if (s != null && s.equals(n)) {
                        out.add(n);
                        queue.add(n);
                    }
                }
            }
        }
        return new Gathered(out, complete);
    }

    /** The wall records of {@code dimension} and facing {@code facing}, by identity. */
    private List<ControlFacts.Panel> records(String dimension, int facing) {
        var out = new ArrayList<ControlFacts.Panel>();
        for (var p : facts.panels())
            if (p.isWall() && p.dimension().equals(dimension) && p.wall().facing().get2DDataValue() == facing) out.add(p);
        out.sort(Comparator.comparing(ControlFacts.Panel::id));
        return out;
    }

    /**
     * Rule 3: whether a panel facing {@code facing} placed at {@code cell} would join two walls that each hold a record. Read
     * only; no chunk is loaded.
     */
    boolean joinsTwo(Level level, BlockPos cell, Direction facing) {
        var added = panel(cell, facing);
        var seeds = new ArrayList<WallShapes.Panel>();
        for (var n : List.of(added.step(1, 0), added.step(-1, 0), added.step(0, 1), added.step(0, -1))) {
            var s = standing(level, pos(n));
            if (s != null && s.equals(n)) seeds.add(n);
        }
        if (seeds.size() < 2) return false;
        var dimension = level.dimension().location().toString();
        var around = settle(level, dimension, facing.get2DDataValue(), seeds, null);
        return around != null && WallShapes.joinsTwo(walls(around.records()), around.cells(), added);
    }

    /** Panels and records settled together: every record whose rectangle meets the panels, and the panels of those rectangles. */
    private record Around(Set<WallShapes.Panel> cells, List<ControlFacts.Panel> records) {}

    /**
     * Gathers from {@code seeds} and the panels of every record that meets what it found, until nothing new is added; the
     * records whose rectangle holds {@code also} join. Null where an unloaded chunk cut the gather.
     */
    private Around settle(Level level, String dimension, int facing, Collection<WallShapes.Panel> seeds, WallShapes.Panel also) {
        var all = records(dimension, facing);
        var seedSet = new LinkedHashSet<>(seeds);
        var chosen = new LinkedHashMap<UUID, ControlFacts.Panel>();
        for (int round = 0; round < 8; round++) {
            var g = gather(level, seedSet);
            if (!g.complete()) return null;
            boolean grew = false;
            for (var r : all) {
                if (chosen.containsKey(r.id())) continue;
                var rect = r.wall().rect(r.position());
                boolean meets = also != null && rect.contains(also);
                for (var p : g.cells()) meets |= rect.contains(p);
                if (!meets) continue;
                chosen.put(r.id(), r);
                grew = true;
                for (int c = 0; c < rect.cols(); c++)
                    for (int row = 0; row < rect.rows(); row++) {
                        var p = rect.cell(c, row);
                        var s = standing(level, pos(p));
                        if (!level.isLoaded(pos(p))) return null;
                        if (s != null && s.equals(p)) seedSet.add(p);
                    }
            }
            if (!grew) return new Around(g.cells(), List.copyOf(chosen.values()));
        }
        return null;
    }

    private static List<WallShapes.Wall> walls(List<ControlFacts.Panel> records) {
        var out = new ArrayList<WallShapes.Wall>();
        for (var r : records) out.add(new WallShapes.Wall(r.id(), r.wall().rect(r.position())));
        return out;
    }

    /** A panel placed at {@code cell} (rule 3 already passed): the rules applied around it at once. */
    void placed(ServerLevel level, BlockPos cell) {
        var s = standing(level, cell);
        if (s == null) return;
        resolve(level, List.of(s), null);
    }

    /** The panel facing {@code facing} at {@code cell} removed (its block already gone): the rules applied around it at once. */
    void removed(ServerLevel level, BlockPos cell, Direction facing) {
        var gone = panel(cell, facing);
        var seeds = new ArrayList<WallShapes.Panel>();
        for (var n : List.of(gone.step(1, 0), gone.step(-1, 0), gone.step(0, 1), gone.step(0, -1))) {
            var s = standing(level, pos(n));
            if (s != null && s.equals(n)) seeds.add(n);
        }
        resolve(level, seeds, gone);
    }

    /**
     * A wall record's check when a chunk of its rectangle loads (registry first): nothing until its whole rectangle is loaded;
     * then the rules on what stands, so a record whose panels are gone goes (rule 5) or follows the larger part (rule 4).
     */
    void check(ServerLevel level, UUID id) {
        var record = facts.panel(id);
        if (record == null || !record.isWall() || !record.dimension().equals(level.dimension().location().toString())) return;
        var rect = record.wall().rect(record.position());
        var seeds = new ArrayList<WallShapes.Panel>();
        for (int c = 0; c < rect.cols(); c++)
            for (int r = 0; r < rect.rows(); r++) {
                var p = rect.cell(c, r);
                if (!level.isLoaded(pos(p))) return;
                var s = standing(level, pos(p));
                if (s != null && s.equals(p)) seeds.add(p);
            }
        resolve(level, seeds, rect.origin());
    }

    private void resolve(ServerLevel level, List<WallShapes.Panel> seeds, WallShapes.Panel also) {
        int facing = seeds.isEmpty() ? also.facing() : seeds.getFirst().facing();
        var dimension = level.dimension().location().toString();
        var around = settle(level, dimension, facing, seeds, also);
        if (around == null) return;
        var outcome = WallShapes.resolve(walls(around.records()), around.cells());
        for (var id : outcome.removed()) service.removePanel(id);
        // A record moved inside a joined component (its origin panel broken at the seam): its position onto one of its panels.
        for (var e : outcome.joined().entrySet()) {
            var record = facts.panel(e.getKey());
            facts.panel(record.moved(pos(e.getValue().origin()), record.wall()));
        }
        var direction = Direction.from2DDataValue(facing);
        for (var resolved : outcome.components()) {
            UUID id = resolved.record();
            var next = resolved.next();
            var origin = pos(next.origin());
            if (resolved.created()) {
                id = UUID.randomUUID();
                facts.panel(ControlFacts.Panel.wall(id, dimension, origin, WallFacts.of(direction, next.cols(), next.rows())));
            } else if (id != null && outcome.moved().contains(id)) {
                var record = facts.panel(id);
                facts.panel(record.moved(origin, record.wall().shaped(next.cols(), next.rows())));
            }
            var port = id == null ? null : socket(level, id, resolved.component(), next);
            show(level, resolved, id, port);
        }
    }

    /**
     * Wall {@code id}'s socket: kept where it stands on a panel of {@code component} inside {@code rect}; else made again on
     * the origin panel (or, where none stands there, the first panel of the component inside the rectangle), its old cable
     * left unwired. Its face: the first of the panel's back, left, bottom, right and top whose neighbour cell is free.
     */
    private DataPort socket(ServerLevel level, UUID id, WallShapes.Component component, WallShapes.Rect rect) {
        var port = facts.port(id);
        var direction = Direction.from2DDataValue(rect.facing());
        if (port != null && component.cells().contains(panel(port.owner(), direction)) && rect.contains(panel(port.owner(), direction)))
            return port;
        WallShapes.Panel host = null;
        if (component.cells().contains(rect.origin())) host = rect.origin();
        else for (var p : component.cells()) if (rect.contains(p)) {
            host = p;
            break;
        }
        if (host == null) return port;
        if (port != null) unwire(level, id);
        var at = pos(host);
        var next = DataPorts.wall(level, at, direction, face(level, at, direction, component), id);
        facts.port(next);
        return next;
    }

    /** The face of panel {@code at} a socket takes: back, left, bottom, right, top, the first whose neighbour is free. */
    static Direction face(Level level, BlockPos at, Direction facing, WallShapes.Component component) {
        var back = facing.getOpposite();
        // The viewer's left is the screen's clockwise turn (its right the counter-clockwise one, WallShapes).
        var order = List.of(back, facing.getClockWise(), Direction.DOWN, facing.getCounterClockWise(), Direction.UP);
        for (var face : order) {
            var n = at.relative(face);
            var s = standing(level, n);
            if (s != null && component.cells().contains(s) || !level.isLoaded(n)) continue;
            if (level.getBlockState(n).canBeReplaced() || level.getBlockState(n).getBlock() instanceof com.wormzjl.icheme.world.level.block.ConduitBlock)
                return face;
        }
        return back;
    }

    /**
     * Drops every cable end bound to socket {@code port}: a socket made again elsewhere never links through the old cable. A
     * loaded cable block or rack takes the cable as the facts now hold it.
     */
    private void unwire(ServerLevel level, UUID port) {
        var dimension = level.dimension().location().toString();
        for (var cable : facts.cables()) {
            if (!cable.endpoints().containsValue(port)) continue;
            var ends = new EnumMap<Direction, UUID>(Direction.class);
            cable.endpoints().forEach((face, id) -> {
                if (!id.equals(port)) ends.put(face, id);
            });
            var next = new DataBus.Cable(cable.site(), cable.geometry(), cable.arms(), ends, cable.frame());
            facts.cable(next);
            var cell = cable.site().cell();
            if (!cable.site().dimension().equals(dimension) || !level.isLoaded(cell)) continue;
            var be = level.getBlockEntity(cell);
            if (cable.site().lane() == 0 && be instanceof com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity conduit)
                conduit.configure(next);
            else if (be instanceof com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity rack) service.loaded(rack);
        }
    }

    /** Sets what each panel of a resolved component shows: its record, its state, its place in the rectangle, its socket. */
    private static void show(ServerLevel level, WallShapes.Resolved resolved, UUID id, DataPort port) {
        var rect = resolved.next();
        var state = resolved.component().state();
        for (var p : resolved.component().cells()) {
            if (!(level.getBlockEntity(pos(p)) instanceof DisplayPanelBlockEntity be)) continue;
            int[] place = rect.place(p);
            boolean inside = rect.contains(p);
            be.show(id, state, inside ? place[0] : -1, inside ? place[1] : -1, rect.cols(), rect.rows(),
                    port != null && port.owner().equals(pos(p)) ? port : null);
        }
    }

    /** A panel's block entity loaded: it shows what its record says until the wall's check runs. */
    void loaded(DisplayPanelBlockEntity be) {
        var level = be.getLevel();
        if (level == null) return;
        var dimension = level.dimension().location().toString();
        var facing = be.getBlockState().getValue(DisplayPanelBlock.FACING);
        var me = panel(be.getBlockPos(), facing);
        for (var r : records(dimension, facing.get2DDataValue())) {
            var rect = r.wall().rect(r.position());
            if (!rect.contains(me)) continue;
            var port = facts.port(r.id());
            int[] place = rect.place(me);
            be.bound(r.id(), place[0], place[1], rect.cols(), rect.rows(), port != null && port.owner().equals(be.getBlockPos()) ? port : null);
            return;
        }
    }
}

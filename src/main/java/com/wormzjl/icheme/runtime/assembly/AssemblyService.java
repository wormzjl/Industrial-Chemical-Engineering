package com.wormzjl.icheme.runtime.assembly;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore.Entry;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore.Status;
import com.wormzjl.icheme.runtime.fluid.ColumnOperatorQueue;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.SavedEquipment;
import com.wormzjl.icheme.science.assembly.AssemblyMatcher;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.assembly.ExchangerBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.plant.column.ColumnPoint;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Validates assemblies and reverts their reports without polling (batch 2026-10-26-multi-machine-framework, plan
 * sections 6 and 7). A validation walks the pipes once and stores its report; nothing runs periodically. Three paths
 * change what a report relies on, each answered with one index lookup: a fluid edit (a pipe placed or removed, a fitting
 * installed or removed; a setting edit changes no code and reverts nothing), a structure placed, removed or rebuilt, and a
 * chunk load, whose blocks are compared with the stored codes (reads only). A complete report reverts on any structural
 * change it relied on, a new branch included; a checked one on a change at a block or part it found, but not on an
 * addition beside it: the player is building. Requests and chunk checks queue and run at the next server tick.
 */
public final class AssemblyService {
    /** A master to validate, found from one of its cells; {@code rebuild}: only if the store was dropped and holds no entry. */
    private record Request(ResourceKey<Level> dimension, BlockPos cell, boolean rebuild) {
    }

    private record LoadedChunk(ResourceKey<Level> dimension, long chunk) {
    }

    private record Master(ResourceKey<Level> dimension, long origin) {}

    private static final class Queue {
        final LinkedHashMap<BlockPos, Request> requests = new LinkedHashMap<>();
        final LinkedHashSet<LoadedChunk> chunks = new LinkedHashSet<>();
        final Set<Master> exchangerSignals = new LinkedHashSet<>();
        long busRevision = -1;
        long walks;
    }

    private static final Map<MinecraftServer, Queue> QUEUES = new IdentityHashMap<>();

    private AssemblyService() {
    }

    private static Queue queue(MinecraftServer server) {
        return QUEUES.computeIfAbsent(server, s -> new Queue());
    }

    /** Forgets a stopped server's queue. */
    public static void forget(MinecraftServer server) {
        QUEUES.remove(server);
    }

    /** How many validations walked on {@code server}: a counter the GameTests read. */
    public static long walks(MinecraftServer server) {
        var q = QUEUES.get(server);
        return q == null ? 0 : q.walks;
    }

    /** A column with a component design: one that has an assembly. */
    public static boolean designed(EquipmentShape shape) {
        return shape.kind() == EquipmentShape.Kind.COLUMN && shape.trays() != null && shape.trays().components() != null;
    }

    /** The entry of the column at {@code origin}, or null. */
    public static @Nullable Entry entry(ServerLevel level, BlockPos origin) {
        return AssemblyStore.of(level).entry(origin.asLong());
    }

    /**
     * What the GUI of the column holding {@code cell} shows: a read of its stored entry, which walks nothing. Null when no
     * column stands there.
     */
    public static @Nullable AssemblyView view(ServerLevel level, BlockPos cell) {
        var vessel = EquipmentStructure.find(level, cell);
        if (vessel == null || vessel.shape().kind() != EquipmentShape.Kind.COLUMN) return null;
        if (!designed(vessel.shape())) return AssemblyView.NO_DESIGN;
        var entry = entry(level, vessel.origin());
        return entry == null ? AssemblyView.NOT_VALIDATED : view(entry);
    }

    private static AssemblyView view(Entry entry) {
        var status = switch (entry.status()) {
            case NOT_VALIDATED -> AssemblyView.Status.NOT_VALIDATED;
            case CHECKED -> AssemblyView.Status.CHECKED;
            case COMPLETE -> AssemblyView.Status.COMPLETE;
        };
        return new AssemblyView(status, entry.report(), entry.changedAt());
    }

    /**
     * The stored views of the columns with a block, a nozzle or a unit within {@code range} of ({@code x}, {@code y},
     * {@code z}), by master (the laying tool's watch, {@link AssemblyWatch}): reads of the stored entries, which walk nothing.
     */
    public static Map<Long, AssemblyView> watched(ServerLevel level, double x, double y, double z, double range) {
        var out = new TreeMap<Long, AssemblyView>();
        for (var stored : AssemblyStore.of(level).entries().entrySet()) {
            long master = stored.getKey();
            boolean near = near(master, x, y, z, range);
            for (var it = stored.getValue().positions().iterator(); !near && it.hasNext(); ) near = near(it.next(), x, y, z, range);
            if (near) out.put(master, view(stored.getValue()));
        }
        return out;
    }

    private static boolean near(long packed, double x, double y, double z, double range) {
        double dx = BlockPos.getX(packed) + .5 - x, dy = BlockPos.getY(packed) + .5 - y, dz = BlockPos.getZ(packed) + .5 - z;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    /**
     * Whether a complete column holds the valve whose block is {@code at} (one of its valve slots) or the unit whose origin is
     * {@code at} (batch 2026-11-28-engine-equipment-tweaks): such a valve or drum has no data socket of its own, the column's
     * carries its readings and the column works it. Reads the stored reports only.
     */
    public static boolean columnHolds(ServerLevel level, BlockPos at) {
        long o = at.asLong();
        for (var stored : AssemblyStore.of(level).entries().entrySet()) {
            var entry = stored.getValue();
            if (stored.getKey() == o || entry.status() != Status.COMPLETE || !entry.column()) continue;
            if (entry.report().members().contains(o)) return true;
            for (var slot : entry.report().slots()) if (slot.member() == o && slot.slot().part().endsWith("_valve")) return true;
        }
        return false;
    }

    /**
     * Binds again the loaded valves and drums a column report held ({@code before}) or holds ({@code after}), so their data
     * sockets follow {@link #columnHolds}: a socket leaves when the column is complete and comes back when its report reverts.
     * Loads no chunk.
     */
    private static void rebindParts(ServerLevel level, @Nullable Entry before, @Nullable Entry after) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return;
        var parts = new java.util.LinkedHashSet<Long>();
        for (var entry : java.util.Arrays.asList(before, after)) {
            if (entry == null || entry.report() == null || !entry.column()) continue;
            var report = entry.report();
            for (var slot : report.slots()) if (slot.member() != AssemblyReport.NONE && slot.slot().part().endsWith("_valve")) parts.add(slot.member());
            for (long member : report.members()) if (member != report.members().getFirst()) parts.add(member);
        }
        for (long at : parts) {
            var pos = BlockPos.of(at);
            var host = level.isLoaded(pos) ? com.wormzjl.icheme.runtime.instrument.InstrumentHosts.at(level, pos) : null;
            if (host == null) {
                var shape = SavedEquipment.at(world, position(level, at));
                if (shape == null || shape.kind() != EquipmentShape.Kind.DRUM) continue;
                var cell = ShapeRasterizer.fluidCell(shape);
                if (cell == null) continue;
                var node = pos.offset(cell.x(), cell.y(), cell.z());
                if (level.isLoaded(node)) host = com.wormzjl.icheme.runtime.instrument.InstrumentHosts.at(level, node);
            }
            if (host != null) world.controls().bind(host);
        }
    }

    /** The column whose report holds the unit at {@code origin}, or null: a click on that unit opens the column's GUI. */
    public static @Nullable Long holder(ServerLevel level, BlockPos origin) {
        var store = AssemblyStore.of(level);
        long o = origin.asLong();
        // The least, should two reports hold it.
        return store.mastersAt(o).stream().filter(m -> m != o && store.entry(m) != null && store.entry(m).holds(o)).min(Long::compare).orElse(null);
    }

    /**
     * A loaded shell cell of the unit at {@code origin} that {@code master}'s report reached: one of its coded nozzles
     * (a unit's origin can be an air cell). Null when the report reached none.
     */
    public static @Nullable BlockPos cellOf(ServerLevel level, long master, long origin) {
        var entry = AssemblyStore.of(level).entry(master);
        if (entry == null) return null;
        for (var coded : entry.codes().entrySet()) {
            if (coded.getValue() >= 0) continue;
            var at = BlockPos.of(coded.getKey());
            if (!level.isLoaded(at)) continue;
            var vessel = EquipmentStructure.find(level, at);
            if (vessel != null && vessel.origin().asLong() == origin) return at;
        }
        return null;
    }

    /** Queues a validation of the structure holding {@code cell}. */
    public static void request(ServerLevel level, BlockPos cell) {
        queue(level.getServer()).requests.putIfAbsent(cell.immutable(), new Request(level.dimension(), cell.immutable(), false));
    }

    /**
     * Validates the column, or the exchanger with control lines (batch 2026-10-27-heat-exchanger-design, W8), holding
     * {@code cell} now: walks its pipes, matches its blueprint and stores the report; an exchanger's sides then take its
     * lines. Null for a structure with no assembly (an exchanger whose controls ask for no lines drops a stored report).
     */
    public static @Nullable Entry validate(ServerLevel level, BlockPos cell) {
        var vessel = EquipmentStructure.find(level, cell);
        if (vessel == null) return null;
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return null;
        var store = AssemblyStore.of(level);
        long master = vessel.origin().asLong();
        var origin = position(level, master);
        Blueprint blueprint;
        if (designed(vessel.shape())) blueprint = ColumnBlueprint.of(vessel.shape().trays());
        else {
            var design = ExchangerLines.design(world, origin);
            if (!design.any()) {
                if (store.entry(master) != null) store.forget(master);
                publishExchanger(level, world, master, null);
                return null;
            }
            blueprint = ExchangerBlueprint.of(design);
        }
        var walker = new AssemblyWalker(new LevelGround(level, world));
        var report = AssemblyMatcher.match(blueprint, walker, walker.unit(vessel.origin(), vessel.shape()), store.taken(master));
        var entry = Entry.of(report, designed(vessel.shape()) ? walker.columnCodes(report) : walker.codes());
        var before = store.entry(master);
        store.put(master, entry);
        rebindParts(level, before, entry);
        publishExchanger(level, world, master, entry);
        queue(level.getServer()).walks++;
        if (walker.exhausted())
            IChemE.LOGGER.warn("assembly status=WALK_LIMIT master={} visited={} detail=the walk stopped at {} blocks; lines beyond read as not checked",
                    vessel.origin().toShortString(), walker.visited(), AssemblyWalker.MAX_WALK);
        return entry;
    }

    /** Restores checked exchanger lines before the engine makes its first decision. */
    public static void restoreExchangerLines(MinecraftServer server, FluidWorldAuthority world) {
        for (var level : server.getAllLevels())
            AssemblyStore.of(level).entries().forEach((master, entry) ->
                    publishExchanger(level, world, master, entry));
    }

    /** Reconciles checked external-sensor valves when the saved data-bus topology changes. */
    public static void refreshExchangerSignals(MinecraftServer server, FluidWorldAuthority world, long busRevision) {
        var q = QUEUES.get(server);
        if (q == null || q.busRevision == busRevision) return;
        q.busRevision = busRevision;
        for (var master : List.copyOf(q.exchangerSignals)) {
            var level = server.getLevel(master.dimension());
            if (level != null)
                publishExchanger(level, world, master.origin(), AssemblyStore.of(level).entry(master.origin()));
        }
    }

    private static void publishExchanger(ServerLevel level, FluidWorldAuthority world, long master, @Nullable Entry entry) {
        var key = new Master(level.dimension(), master);
        if (ExchangerLines.publish(world, position(level, master), entry)) {
            queue(level.getServer()).exchangerSignals.add(key);
        } else {
            var q = QUEUES.get(level.getServer());
            if (q != null) q.exchangerSignals.remove(key);
        }
    }

    /** Runs the queued chunk checks and validations; nothing when none is queued. */
    public static void tick(MinecraftServer server) {
        var q = QUEUES.get(server);
        if (q == null || q.requests.isEmpty() && q.chunks.isEmpty()) return;
        var chunks = new ArrayList<>(q.chunks);
        q.chunks.clear();
        for (var c : chunks) {
            var level = server.getLevel(c.dimension());
            if (level != null) verify(level, c.chunk());
        }
        var requests = new ArrayList<>(q.requests.values());
        q.requests.clear();
        var done = new HashSet<Long>();
        for (var r : requests) {
            var level = server.getLevel(r.dimension());
            if (level == null || !level.isLoaded(r.cell())) continue;
            var vessel = EquipmentStructure.find(level, r.cell());
            // One validation per master per round.
            if (vessel == null || !done.add(vessel.origin().asLong())) continue;
            if (r.rebuild()) {
                var store = AssemblyStore.of(level);
                if (!store.rebuilding() || store.entry(vessel.origin().asLong()) != null) continue;
            }
            validate(level, r.cell());
        }
    }

    /**
     * A designed column's controller loaded: after a dropped store, a column with no entry is validated once, which
     * rebuilds its report and footprint.
     */
    public static void controllerLoaded(ServerLevel level, BlockPos cell, EquipmentShape shape) {
        if (!designed(shape) || !AssemblyStore.of(level).rebuilding()) return;
        queue(level.getServer()).requests.putIfAbsent(cell.immutable(), new Request(level.dimension(), cell.immutable(), true));
    }

    /**
     * A flowmeter installed on or removed from the pipe at {@code at} (W8): a report whose walk read that block reverts, as
     * for a fitting; the walk reads a metered pipe as a flowmeter.
     */
    public static void metered(ServerLevel level, BlockPos at) {
        var store = AssemblyStore.of(level);
        for (long master : coded(store, at.asLong())) revert(level, store, master, at, "flowmeter");
    }

    /** A chunk loaded: its blocks are compared with the codes of the reports that rely on them, at the next tick. */
    public static void chunkLoaded(ServerLevel level, ChunkPos chunk) {
        if (AssemblyStore.of(level).mastersInChunk(chunk.toLong()).isEmpty()) return;
        queue(level.getServer()).chunks.add(new LoadedChunk(level.dimension(), chunk.toLong()));
    }

    /**
     * A fluid edit: each device before and after it. A changed code at a position a report relies on reverts it; a block
     * placed beside a complete report's block is a new branch and reverts it too.
     */
    public static void edited(MinecraftServer server, List<FluidWorldAuthority.DeviceChange> changes) {
        for (var change : changes) {
            var p = change.position();
            var level = server.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(p.dimension())));
            if (level == null) continue;
            var store = AssemblyStore.of(level);
            var at = new BlockPos(p.x(), p.y(), p.z());
            // An exchanger side whose control now asks for other lines (W8): its exchanger's report was for another design.
            var was = change.before() == null ? null : change.before().heat();
            var now = change.after() == null ? null : change.after().heat();
            if (was != null && now == null) {
                FluidWorldAuthority.find(server).ifPresent(world -> world.lines(change.before().id(), null));
                redesigned(level, at);
            } else if (was != null && was.lines() != now.lines()
                    && !FluidWorldAuthority.find(server).map(world -> world.columnServed().contains(change.after().id())).orElse(false)) redesigned(level, at);
            Integer before = code(change.before()), after = code(change.after());
            if (Objects.equals(before, after)) {
                // A valve can gain or lose its selected signal without changing the checked fitting.
                if (change.before() != null && change.after() != null
                        && change.after().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve
                        && (!Objects.equals(change.before().control(), change.after().control())
                                || change.before().held() != change.after().held()))
                    for (long master : coded(store, at.asLong())) published(level, store, master);
                continue;
            }
            for (long master : coded(store, at.asLong())) {
                if (before == null || after == null || !store.entry(master).sameStructure(at.asLong(), before, after))
                    revert(level, store, master, at, "changed");
            }
            if (after != null) for (var d : Direction.values()) {
                long neighbor = at.relative(d).asLong();
                for (long master : coded(store, neighbor)) {
                    if (store.entry(master).newBranch(neighbor, d.getOpposite(), before, after))
                        revert(level, store, master, at, "branch");
                }
            }
        }
    }

    /**
     * A structure placed or rebuilt: a complete report whose blocks it stands beside reverts (its nozzles may join a walked
     * line). A placed designed column starts not validated.
     */
    public static void placed(ServerLevel level, Vessel vessel) {
        var store = AssemblyStore.of(level);
        structureChanged(level, store, vessel, true);
        if (designed(vessel.shape()) && store.entry(vessel.origin().asLong()) == null) store.put(vessel.origin().asLong(), Entry.NOT_VALIDATED);
    }

    /**
     * A structure removed, or about to be rebuilt elsewhere: a column's own entry leaves; a report that held it, or reached
     * one of its nozzles, reverts.
     */
    public static void removed(ServerLevel level, Vessel vessel) {
        var store = AssemblyStore.of(level);
        long origin = vessel.origin().asLong();
        stopColumn(level, origin);
        var before = store.entry(origin);
        store.forget(origin);
        rebindParts(level, before, null);
        published(level, store, origin);
        for (long master : store.mastersAt(origin))
            if (store.entry(master) != null && store.entry(master).holds(origin)) revert(level, store, master, vessel.origin(), "removed");
        structureChanged(level, store, vessel, false);
    }

    /**
     * A structure dismantled (batch 2026-10-28-column-operation, plan section 12): a column's unit leaves the world with it,
     * its accounts booked as destroyed. A rebuild elsewhere ({@link #removed} alone) keeps the unit: the column stops.
     */
    public static void dismantled(ServerLevel level, Vessel vessel) {
        FluidWorldAuthority.find(level.getServer()).ifPresent(world -> {
            var served = world.columnServed();
            world.columnRemoved(position(level, vessel.origin().asLong()));
            served(level, world, served);
        });
    }

    /**
     * The exchangers whose sides a column now serves or no longer serves (owner, 2026-12-01: "Automatic for columns"), against
     * {@code before}: each asks for other lines, so its report goes and its station is checked again at the next tick.
     */
    private static void served(ServerLevel level, FluidWorldAuthority world, java.util.Set<Long> before) {
        var after = world.columnServed();
        var changed = new java.util.HashSet<Long>(before);
        changed.addAll(after);
        changed.removeIf(id -> before.contains(id) == after.contains(id));
        for (long id : changed) {
            var r = world.registrations().get(id);
            if (r == null || r.device().heat() == null || !r.device().heat().takesColumn()) continue;
            var p = r.device().position();
            if (!p.dimension().equals(level.dimension().location().toString())) continue;
            var at = new BlockPos(p.x(), p.y(), p.z());
            world.lines(id, null);
            redesigned(level, at);
            request(level, at);
        }
    }

    /** A running column at {@code master} stops (plan 4.1): its structure or its assembly changed. */
    private static void stopColumn(ServerLevel level, long master) {
        FluidWorldAuthority.find(level.getServer()).ifPresent(world -> {
            var unit = world.column(position(level, master));
            if (unit != null && unit.running()) world.stopColumn(unit.id());
        });
    }

    /** The Start of the column at {@code origin} (C7): its request from its complete report ({@link ColumnStarts}); null, or why it did not start. */
    public static @Nullable String start(ServerLevel level, BlockPos origin) {
        return start(level, origin, volume -> null);
    }

    /** The same for a plant that is built charged: {@code charge} is what an absorber's gas space of so many m³ is first placed holding, null for nothing. No player's action names one. */
    public static @Nullable String start(ServerLevel level, BlockPos origin, java.util.function.DoubleFunction<com.wormzjl.icheme.runtime.fluid.StartingCharge> charge) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return "the fluid world is not running";
        var built = ColumnStarts.build(level, world, origin, charge);
        if (built.request() == null) return built.refusal();
        var served = world.columnServed();
        var refusal = world.startColumn(built.request());
        if (refusal == null) served(level, world, served);
        return refusal;
    }


    /** The Stop of the column at {@code origin} (C7): nothing where it does not run. */
    public static void stop(ServerLevel level, BlockPos origin) {
        stopColumn(level, origin.asLong());
    }

    /**
     * The set points {@code values} for the column at {@code origin} (C7; {@code AssemblyNetwork.OperationPayload}'s order):
     * the column's own set points with these values, the feed rate held to the design rate (owner Q8). Null, or why not.
     */
    public static @Nullable String setpoints(ServerLevel level, BlockPos origin, List<Double> values) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        var master = position(level, origin.asLong());
        if (world == null) return "the fluid world is not running";
        try {
            return world.editColumn(master, decodeSetpoints(editableSetpoints(world, master), values));
        } catch (IllegalArgumentException invalid) {
            return invalid.getMessage();
        }
    }

    private record SetpointEdit(FluidWorldAuthority world, PhysicalFluidTopology.Position master, Object operator,
                                List<Double> baseline, List<Double> values, Supplier<String> verify, Consumer<String> answer) {}
    private static final ColumnOperatorQueue.Batch<SetpointEdit> SETPOINT_EDITS =
            new ColumnOperatorQueue.Batch<>(SetpointEdit.class, AssemblyService::applySetpoints);

    /** Both operator screens project their edited setpoints together before the next column cycle. */
    public static boolean queueSetpoints(FluidWorldAuthority world, PhysicalFluidTopology.Position master, Object operator,
                                         List<Double> values, Supplier<String> verify, Consumer<String> answer) {
        try {
            var baseline = editableSetpoints(world, master);
            decodeSetpoints(baseline, values);
            return world.queueColumnSettings(master, SETPOINT_EDITS,
                    new SetpointEdit(world, master, operator, orderedValues(baseline), List.copyOf(values), verify, answer));
        } catch (IllegalArgumentException invalid) {
            answer.accept(invalid.getMessage());
            return true;
        }
    }

    private static void applySetpoints(List<SetpointEdit> requests, Runnable done) {
        var first = requests.getFirst();
        try {
            var original = editableSetpoints(first.world(), first.master());
            var projected = orderedValues(original);
            var next = original;
            var accepted = new ArrayList<SetpointEdit>();
            var preceding = new IdentityHashMap<Object, List<Double>>();
            for (var edit : requests) {
                String refusal = edit.verify().get();
                if (refusal == null) {
                    try {
                        var baseline = preceding.getOrDefault(edit.operator(), edit.baseline());
                        var values = mergeSetpoints(projected, baseline, edit.values());
                        var candidate = decodeSetpoints(original, values);
                        if (!first.world().columnSetpointsFit(first.master(), candidate))
                            throw new IllegalArgumentException("the set points do not fit the column's design");
                        next = candidate;
                        projected = orderedValues(next);
                        preceding.put(edit.operator(), edit.values());
                        accepted.add(edit);
                    } catch (IllegalArgumentException invalid) {
                        refusal = invalid.getMessage();
                    }
                }
                if (refusal != null) edit.answer().accept(refusal);
            }
            if (!accepted.isEmpty()) {
                String refusal = next.equals(original) ? null : first.world().editColumn(first.master(), next);
                for (var edit : accepted) edit.answer().accept(refusal);
            }
        } catch (IllegalArgumentException invalid) {
            for (var edit : requests) edit.answer().accept(invalid.getMessage());
        } finally {
            done.run();
        }
    }

    static List<Double> mergeSetpoints(List<Double> projected, List<Double> baseline, List<Double> values) {
        if (values.size() != projected.size() || baseline.size() != projected.size())
            throw new IllegalArgumentException("the set points do not fit the column's design");
        var merged = new ArrayList<>(projected);
        for (int i = 0; i < values.size(); i++)
            if (!values.get(i).equals(baseline.get(i))) merged.set(i, values.get(i));
        return merged;
    }

    /** The set points in the entries' order ({@code OperationColumn.fields}): an absorber's is its solvent's flow alone. */
    private static List<Double> orderedValues(Setpoints setpoints) {
        if (setpoints.absorber()) return List.of(setpoints.solventFlow());
        var values = new ArrayList<>(List.of(setpoints.feedRate(), setpoints.condenserTemperature(),
                setpoints.refluxRatio(), setpoints.reboilerPerFeed()));
        for (double[] group : List.of(setpoints.steamPerFeed(), setpoints.drawsPerFeed(), setpoints.pumparoundsPerFeed()))
            for (double value : group) values.add(value);
        return values;
    }

    private static Setpoints editableSetpoints(FluidWorldAuthority world, PhysicalFluidTopology.Position master) {
        var unit = world.column(master);
        // A column that never ran takes set points on its design's (W7).
        if (unit != null) return unit.setpoints();
        var point = ColumnPoint.of(SavedEquipment.at(world, master));
        if (point.refusal() != null) throw new IllegalArgumentException(point.refusal());
        return point.setpoints();
    }

    private static Setpoints decodeSetpoints(Setpoints s, List<Double> values) {
        if (s.absorber()) {
            if (values.size() != 1) throw new IllegalArgumentException("the set points do not fit the column's design");
            return s.withSolventFlow(values.getFirst());
        }
        int steam = s.steamPerFeed().length, draws = s.drawsPerFeed().length, pa = s.pumparoundsPerFeed().length;
        if (values.size() != 4 + steam + draws + pa) throw new IllegalArgumentException("the set points do not fit the column's design");
        double[] v = values.stream().mapToDouble(Double::doubleValue).toArray();
        return new Setpoints(s.designFeedRate(), Math.max(0, Math.min(s.designFeedRate(), v[0])), v[1], v[2], v[3],
                Arrays.copyOfRange(v, 4, 4 + steam), Arrays.copyOfRange(v, 4 + steam, 4 + steam + draws), Arrays.copyOfRange(v, 4 + steam + draws, v.length));
    }

    /**
     * The Operation tab's snapshot of the column at {@code origin} (C7): its unit's, a read of the engine's last cycle; where
     * it never ran, stopped on its design's set points, or not ready where its last Start was refused ({@code refusal}) or its
     * service cannot run on the design ({@link ColumnPoint}). Null where its design has no operating point.
     */
    public static @Nullable OperationView operation(ServerLevel level, BlockPos origin, @Nullable String refusal) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return null;
        var master = position(level, origin.asLong());
        var view = world.columnView(master);
        var shape = SavedEquipment.at(world, master);
        var trays = shape == null ? null : shape.trays();
        if (view != null && (view.running() || refusal == null)) return readouts(level, world, origin, trays, view);
        var point = trays == null ? null : trays.operating();
        var saved = view != null ? null : ColumnPoint.of(shape);
        var setpoints = view != null ? view.setpoints() : saved.setpoints();
        if (setpoints == null) return null;
        boolean editable = saved == null || saved.refusal() == null;
        if (!editable) refusal = saved.refusal();
        var phase = OperationView.Phase.STOPPED;
        String engine = "STOPPED";
        if (refusal != null) {
            phase = OperationView.Phase.NOT_READY;
            engine = refusal;
        }
        var hydraulics = view != null ? view.trays() : OperationView.Trays.design(point == null ? null : point.hydraulicsAt(shape.diameter()));
        var idle = new OperationView(phase, List.of(), 0, null, engine, false, editable, setpoints, null,
                List.of(), List.of(), null, hydraulics, view == null ? null : view.wear())
                .withCondensate(trays == null || trays.components() == null ? com.wormzjl.icheme.science.equipment.Condensate.PARTED : trays.components().condensate());
        return readouts(level, world, origin, trays, idle);
    }

    /** Adds installed utility readings from already booked intervals and the streams of a column yet to start. */
    private static OperationView readouts(ServerLevel level, FluidWorldAuthority world, BlockPos origin, @Nullable ColumnTrays trays,
                                          OperationView view) {
        var fluids = new ArrayList<>(view.compositions());
        if (!view.running()) {
            for (var port : Port.values()) {
                int count = switch (port) {
                    case STEAM -> view.setpoints().steamPerFeed().length;
                    case DRAW -> view.setpoints().drawsPerFeed().length;
                    // The ejector's own reading, below.
                    case MOTIVE -> 0;
                    case SOLVENT -> view.setpoints().absorber() ? 1 : 0;
                    case SOUR_WATER, DISTILLATE -> view.setpoints().absorber() ? 0 : 1;
                    default -> 1;
                };
                for (int i = 0; i < count; i++) fluids.add(new Composition(CompositionKind.of(port), i, List.of()));
            }
            for (int i = 0, count = view.setpoints().pumparoundsPerFeed().length; i < count; i++) {
                fluids.add(new Composition(CompositionKind.PUMPAROUND_DRAW, i, List.of()));
                fluids.add(new Composition(CompositionKind.PUMPAROUND_RETURN, i, List.of()));
            }
        }
        var air = view.airCondenser();
        // A running column holds its ejector and reads it from its own cycle.
        var ejector = view.ejector();
        var design = trays == null ? null : trays.components();
        if (design != null) {
            var entry = AssemblyStore.of(level).entry(origin.asLong());
            var report = entry == null ? null : entry.report();
            var cooled = ColumnBlueprint.waterCooled(design.condenser());
            if (air == null && !ColumnBlueprint.CONDENSER.equals(cooled)) air = OperationView.AirCondenser.UNKNOWN;
            var unit = view.running() ? world.column(position(level, origin.asLong())) : null;
            var water = unit == null || unit.condensers().isEmpty() ? installedWater(level, world, report, cooled) : unit.condensers();
            if (!water.isEmpty()) fluids.addAll(world.columnCondenserWater(water));
            if (design.ejector() && !design.vacuumPump() && !view.running()) {
                var installed = installedEjector(level, world, report);
                ejector = installed == null ? OperationView.Ejector.UNKNOWN : installed.reading();
                fluids.add(installed == null ? new Composition(CompositionKind.EJECTOR_MOTIVE, 0, List.of()) : installed.motive());
            }
        }
        return view.withReadings(fluids, air, ejector);
    }

    /** The tube sides of the exchangers in the checked condenser or trim slot, before the column owns them. */
    private static List<Long> installedWater(ServerLevel level, FluidWorldAuthority world, @Nullable AssemblyReport report,
                                             @Nullable Blueprint.Slot slot) {
        if (report == null || slot == null) return List.of();
        var sides = new ArrayList<Long>();
        for (var s : report.slots()) {
            if (!s.slot().equals(slot) || s.state() != AssemblyReport.State.OK) continue;
            for (long origin : s.units()) {
                var at = position(level, origin);
                var shape = SavedEquipment.at(world, at);
                if (shape == null || shape.kind() != EquipmentShape.Kind.EXCHANGER) continue;
                for (long side : EquipmentStructure.heatSides(world, at, shape))
                    if (world.registrations().get(side).device().heat().side() == HeatSides.Side.TUBE) sides.add(side);
            }
        }
        return sides;
    }

    private static @Nullable FluidWorldAuthority.ColumnEjector installedEjector(ServerLevel level, FluidWorldAuthority world,
                                                                               @Nullable AssemblyReport report) {
        if (report == null) return null;
        for (var s : report.slots()) {
            if (!s.slot().equals(ColumnBlueprint.EJECTOR) || s.state() != AssemblyReport.State.OK || s.member() == AssemblyReport.NONE) continue;
            var at = position(level, s.member());
            var shape = SavedEquipment.at(world, at);
            if (shape == null || shape.kind() != EquipmentShape.Kind.EJECTOR) continue;
            for (long id : EquipmentStructure.registrationsAtNodes(world, at, shape))
                if (id > 0) return world.columnEjector(id);
        }
        return null;
    }

    private static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position position(ServerLevel level, long at) {
        var p = BlockPos.of(at);
        return new com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position(level.dimension().location().toString(), p.getX(), p.getY(), p.getZ());
    }

    /** The masters whose reports coded the block at {@code position}. */
    private static List<Long> coded(AssemblyStore store, long position) {
        var out = new ArrayList<Long>();
        for (long master : store.mastersAt(position)) {
            var entry = store.entry(master);
            if (entry != null && entry.codes().containsKey(position)) out.add(master);
        }
        return out;
    }

    private static @Nullable Status status(AssemblyStore store, long master) {
        var entry = store.entry(master);
        return entry == null ? null : entry.status();
    }

    /**
     * The exchanger whose side registers at {@code at} changed the lines its controls ask for (W8): its stored report, for
     * the old design, leaves, and its sides' lines with it. A check validates the new design.
     */
    private static void redesigned(ServerLevel level, BlockPos at) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return;
        var vessel = SavedEquipment.ownedBy(world, level.dimension().location().toString(), at);
        if (vessel == null || !ExchangerLines.lined(vessel.shape())) return;
        var store = AssemblyStore.of(level);
        long master = vessel.origin().asLong();
        store.forget(master);
        publishExchanger(level, world, master, null);
        IChemE.LOGGER.info("assembly status=REDESIGNED master={} detail=an exchanger side's control asks for other lines", vessel.origin().toShortString());
    }

    /** Publishes the saved report through the same registry path used during startup. */
    private static void published(ServerLevel level, AssemblyStore store, long master) {
        FluidWorldAuthority.find(level.getServer()).ifPresent(world ->
                publishExchanger(level, world, master, store.entry(master)));
    }

    private static void revert(ServerLevel level, AssemblyStore store, long master, BlockPos at, String why) {
        var status = status(store, master);
        if (status == null || status == Status.NOT_VALIDATED) return;
        var before = store.entry(master);
        store.revert(master, at.asLong());
        rebindParts(level, before, null);
        stopColumn(level, master);
        published(level, store, master);
        IChemE.LOGGER.info("assembly status=REVERTED master={} was={} at={} reason={}", BlockPos.of(master).toShortString(), status, at.toShortString(), why);
    }

    /** The structural code of a registered device, or null for none or a vessel (which its shell's nozzles stand for). */
    private static @Nullable Integer code(@Nullable PhysicalFluidTopology.Device device) {
        if (device == null) return null;
        var piece = LevelGround.piece(device);
        return piece == null ? null : piece.code();
    }

    private static void structureChanged(ServerLevel level, AssemblyStore store, Vessel vessel, boolean placed) {
        var o = vessel.origin();
        // The origin may be an air cell. It identifies a member, but occupies no pipe by itself.
        for (long master : store.mastersAt(o.asLong())) {
            var entry = store.entry(master);
            if ((!placed || entry.status() == Status.COMPLETE) && (entry.holds(o.asLong()) || !entry.column()))
                revert(level, store, master, o, placed ? "structure" : "removed");
        }
        for (var cell : ShapeRasterizer.layout(vessel.shape()).shell())
            structureContact(level, store, o.offset(cell.x(), cell.y(), cell.z()), null, placed);
        for (var port : ShapeRasterizer.ports(vessel.shape())) {
            var cell = port.cell();
            var face = Direction.fromDelta(port.dx(), port.dy(), port.dz());
            structureContact(level, store, o.offset(cell.x(), cell.y(), cell.z()).relative(face), face.getOpposite(), placed);
        }
    }

    private static void structureContact(ServerLevel level, AssemblyStore store, BlockPos at, @Nullable Direction towardNozzle, boolean placed) {
        long position = at.asLong();
        for (long master : coded(store, position)) {
            var entry = store.entry(master);
            if ((!placed || entry.status() == Status.COMPLETE)
                    && (towardNozzle == null || entry.watchesJoin(position, towardNozzle, false)))
                revert(level, store, master, at, placed ? "structure" : "removed");
        }
    }

    /** Compares the coded blocks of a loaded chunk with what stands there; a difference reverts the report. */
    private static void verify(ServerLevel level, long chunk) {
        var world = FluidWorldAuthority.find(level.getServer()).orElse(null);
        if (world == null) return;
        var ground = new LevelGround(level, world);
        var store = AssemblyStore.of(level);
        var pos = new ChunkPos(chunk);
        if (level.getChunkSource().getChunkNow(pos.x, pos.z) == null) return;
        for (long master : store.mastersInChunk(chunk)) {
            var entry = store.entry(master);
            if (entry == null || entry.status() == Status.NOT_VALIDATED) continue;
            for (var coded : entry.codes().entrySet()) {
                var at = BlockPos.of(coded.getKey());
                if (at.getX() >> 4 != pos.x || at.getZ() >> 4 != pos.z) continue;
                if (!entry.sameStructure(coded.getKey(), coded.getValue(), actual(ground, at, coded.getValue()))) {
                    revert(level, store, master, at, "chunk_load");
                    break;
                }
            }
            published(level, store, master);
        }
    }

    /** What stands at {@code at} as a code: the piece's, or the nozzle code {@code expected} if a nozzle of that code is there. */
    private static int actual(AssemblyWalker.Ground ground, BlockPos at, int expected) {
        if (expected >= 0) {
            var piece = ground.piece(at);
            return piece == null ? Integer.MIN_VALUE : piece.code();
        }
        var shell = ground.shell(at);
        if (shell == null) return Integer.MIN_VALUE;
        var o = shell.origin();
        for (var port : ShapeRasterizer.ports(shell.shape()))
            if (o.getX() + port.cell().x() == at.getX() && o.getY() + port.cell().y() == at.getY() && o.getZ() + port.cell().z() == at.getZ()
                    && AssemblyWalker.nozzleCode(shell.shape().kind(), port.nozzle()) == expected) return expected;
        return Integer.MIN_VALUE;
    }
}

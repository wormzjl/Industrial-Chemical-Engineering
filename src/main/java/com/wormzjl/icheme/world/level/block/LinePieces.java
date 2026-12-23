package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.control.*;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.world.level.block.entity.*;

import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Derived socket-lead occupancy. World/index writes stay on the level thread; readers see immutable
 * cell buckets.
 */
public final class LinePieces {
    public record Piece(DataPort port, DataBus.Site parent) {
        public Piece {
            Objects.requireNonNull(port);
            Objects.requireNonNull(parent);
            if (!port.dimension().equals(parent.dimension()) || !port.cell().equals(parent.cell()))
                throw new IllegalArgumentException("Lead belongs to another entry");
        }

        public LinePlacement.Lead lead() {
            return ConduitLineBackend.socket(port).lead();
        }

        public Map<BlockPos, VoxelShape> cells() {
            return slices(lead());
        }

        public CompoundTag save() {
            var t = new CompoundTag();
            t.put("Port", port.save());
            t.putInt("Lane", parent.lane());
            return t;
        }

        public static Piece load(CompoundTag t) {
            var p = DataPort.load(t.getCompound("Port"));
            return new Piece(p, new DataBus.Site(p.dimension(), p.cell(), t.getInt("Lane")));
        }
    }

    public interface Copy {
        List<Piece> linePieces();

        void linePieces(List<Piece> pieces);
    }

    /** A cell's leads and their shape, replaced whole when they change; it keeps its last join with the cell's own shape. */
    private static final class Bucket {
        private record Joined(VoxelShape base, VoxelShape shape) {}

        final List<Piece> pieces;
        private final VoxelShape shape;
        private volatile Joined joined;

        Bucket(List<Piece> pieces, VoxelShape shape) {
            this.pieces = pieces;
            this.shape = shape;
        }

        VoxelShape with(VoxelShape base) {
            var kept = joined;
            if (kept == null || kept.base() != base) joined = kept = new Joined(base, Shapes.or(base, shape));
            return kept.shape();
        }
    }

    private static final class Index {
        // Main-thread ownership for sources/refcounts. Buckets alone are read by collision/model
        // workers.
        final Map<Object, List<Piece>> sources = new HashMap<>();
        final Map<Piece, Integer> refs = new HashMap<>();
        final Map<Piece, Map<BlockPos, VoxelShape>> geometry = new HashMap<>();
        final ConcurrentHashMap<BlockPos, Bucket> cells = new ConcurrentHashMap<>();
        List<Piece> visible = List.of();
        boolean visibleDirty;

        void set(Object source, List<Piece> next) {
            var old = sources.getOrDefault(source, List.of());
            if (old.equals(next)) return;
            var touched = new HashMap<BlockPos, Set<Piece>>();
            for (var p : old) {
                int n = refs.get(p) - 1;
                if (n > 0) {
                    refs.put(p, n);
                    continue;
                }
                refs.remove(p);
                for (var cell : geometry.get(p).keySet())
                    touched.computeIfAbsent(cell, k -> new HashSet<>(cells.get(k).pieces))
                            .remove(p);
            }
            if (next.isEmpty()) sources.remove(source);
            else sources.put(source, List.copyOf(next));
            for (var p : next) {
                int n = refs.merge(p, 1, Integer::sum);
                if (n > 1) continue;
                geometry.computeIfAbsent(p, k -> p.cells());
                for (var cell : geometry.get(p).keySet())
                    touched.computeIfAbsent(
                                    cell,
                                    k ->
                                            new HashSet<>(
                                                    cells.containsKey(k)
                                                            ? cells.get(k).pieces
                                                            : List.of()))
                            .add(p);
            }
            for (var entry : touched.entrySet()) {
                var cell = entry.getKey();
                var all = entry.getValue();
                if (all.isEmpty()) {
                    cells.remove(cell);
                    continue;
                }
                var shape = Shapes.empty();
                for (var p : all) shape = Shapes.or(shape, geometry.get(p).get(cell));
                cells.put(cell, new Bucket(List.copyOf(all), shape.optimize()));
            }
            for (var p : old) if (!refs.containsKey(p)) geometry.remove(p);
            visibleDirty = true;
        }
    }

    // Values contain no Level/Server references, so closed worlds are not retained.
    private static final Map<Level, Index> INDEX = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<MinecraftServer, Pending> DUE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class Pending {
        final Set<DataBus.Site> entries = new LinkedHashSet<>();
        final Set<DataBus.Site> proxies = new LinkedHashSet<>();
    }

    /** The index last asked for on a side, read without {@link #INDEX}'s lock: every block shape query asks. Weak, as the map is. */
    private record Last(WeakReference<Level> level, WeakReference<Index> index) {}

    private static volatile Last lastClient;
    private static volatile Last lastServer;

    private static Index index(Level level) {
        var last = level.isClientSide() ? lastClient : lastServer;
        if (last != null && last.level().refersTo(level)) {
            var index = last.index().get();
            if (index != null) return index;
        }
        Index index;
        synchronized (INDEX) {
            index = INDEX.computeIfAbsent(level, k -> new Index());
        }
        var next = new Last(new WeakReference<>(level), new WeakReference<>(index));
        if (level.isClientSide()) lastClient = next;
        else lastServer = next;
        return index;
    }

    private LinePieces() {}

    /**
     * Same conservative swept envelope is used for preflight, occupied cells and
     * collision/selection.
     */
    public static Map<BlockPos, VoxelShape> slices(LinePlacement.Lead lead) {
        var parts = new HashMap<BlockPos, VoxelShape>();
        // Minecraft's stream reuses one mutable cursor; materialise immutable positions before
        // retaining it.
        for (var box : LinePlacement.bounds(lead))
            for (var at :
                    BlockPos.betweenClosedStream(box.deflate(1e-7))
                            .map(BlockPos::immutable)
                            .toList()) {
                var cut = box.intersect(new AABB(at));
                if (cut.getXsize() <= 1e-7 || cut.getYsize() <= 1e-7 || cut.getZsize() <= 1e-7)
                    continue;
                parts.merge(
                        at.immutable(),
                        Shapes.create(cut.move(-at.getX(), -at.getY(), -at.getZ())),
                        Shapes::or);
            }
        return Map.copyOf(parts);
    }

    public static VoxelShape shape(BlockGetter getter, BlockPos cell, VoxelShape base) {
        if (!(getter instanceof Level level)) return base;
        var bucket = index(level).cells.get(cell);
        return bucket == null ? base : bucket.with(base);
    }

    public static List<Piece> at(Level level, BlockPos cell) {
        var bucket = index(level).cells.get(cell);
        return bucket == null ? List.of() : bucket.pieces;
    }

    public static List<Piece> visible(Level level) {
        var idx = index(level);
        if (idx.visibleDirty) {
            idx.visible = List.copyOf(idx.refs.keySet());
            idx.visibleDirty = false;
        }
        return idx.visible;
    }

    public static void clientCopy(
            net.minecraft.world.level.block.entity.BlockEntity entity, List<Piece> pieces) {
        if (entity.getLevel() != null && entity.getLevel().isClientSide())
            index(entity.getLevel()).set(entity.getBlockPos(), pieces);
    }

    public static void unloaded(net.minecraft.world.level.block.entity.BlockEntity entity) {
        clientCopy(entity, List.of());
    }

    public static void queue(MinecraftServer server, DataBus.Site site) {
        synchronized (DUE) {
            DUE.computeIfAbsent(server, k -> new Pending()).entries.add(site);
        }
    }

    /** A saved copy may be the only record of the occupied cell still present when its chunk loads. */
    public static void proxyLoaded(ServerLevel level, BlockPos pos, List<Piece> saved) {
        var dimension = level.dimension().location().toString();
        synchronized (DUE) {
            var due = DUE.computeIfAbsent(level.getServer(), k -> new Pending());
            due.proxies.add(new DataBus.Site(dimension, pos, 0));
            for (var piece : saved)
                if (piece.parent().dimension().equals(dimension)) due.entries.add(piece.parent());
        }
    }

    public static void watch(MinecraftServer server, ControlFacts facts) {
        facts.lineChanges(site -> queue(server, site));
    }

    /** Structural due work only, no solver, process updates, network scans or chunk loads. */
    public static void flush(MinecraftServer server) {
        var world = FluidWorldAuthority.find(server).orElse(null);
        if (world == null) return;
        Pending due;
        synchronized (DUE) {
            due = DUE.remove(server);
        }
        if (due == null) return;
        var facts = world.controls().facts();
        var entries = new HashMap<ServerLevel, Set<BlockPos>>();
        var occupied = new HashMap<ServerLevel, Set<BlockPos>>();
        for (var site : due.entries) {
            var level = level(server, site);
            if (level == null) continue;
            var idx = index(level);
            var previous = idx.sources.getOrDefault(site, List.of());
            var cable = facts.cable(site);
            var next = new ArrayList<Piece>();
            if (cable != null)
                for (var id : cable.endpoints().values()) {
                    var port = facts.port(id);
                    if (port != null && CableConnections.binds(cable, port))
                        next.add(new Piece(port, site));
                }
            idx.set(site, List.copyOf(next));
            entries.computeIfAbsent(level, key -> new HashSet<>()).add(site.cell());
            var touched = occupied.computeIfAbsent(level, key -> new HashSet<>());
            previous.forEach(p -> touched.addAll(p.cells().keySet()));
            next.forEach(p -> touched.addAll(p.cells().keySet()));
        }
        for (var site : due.proxies) {
            var level = level(server, site);
            if (level != null && level.hasChunkAt(site.cell())
                    && level.getBlockState(site.cell()).getBlock() instanceof LinePieceBlock)
                occupied.computeIfAbsent(level, key -> new HashSet<>()).add(site.cell());
        }
        // Rebuild every affected entry before publishing copies or removing an occupied cell shared by two leads.
        entries.forEach((level, cells) -> {
            var idx = index(level);
            var dimension = level.dimension().location().toString();
            for (var cell : cells)
                if (level.hasChunkAt(cell) && level.getBlockEntity(cell) instanceof Copy copy
                        && !(copy instanceof LinePieceBlockEntity)) {
                    var all = new ArrayList<Piece>();
                    for (int lane = 0; lane <= RackGeometry.OPTIONS; lane++)
                        all.addAll(idx.sources.getOrDefault(new DataBus.Site(dimension, cell, lane), List.of()));
                    copy.linePieces(List.copyOf(all));
                }
        });
        occupied.forEach((level, cells) -> {
            var idx = index(level);
            for (var cell : cells)
                if (level.hasChunkAt(cell)) reconcileProxy(level, cell, idx.cells.get(cell));
        });
    }

    private static ServerLevel level(MinecraftServer server, DataBus.Site site) {
        return server.getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(site.dimension())));
    }

    private static void reconcileProxy(ServerLevel level, BlockPos cell, Bucket bucket) {
        var state = level.getBlockState(cell);
        if (bucket == null) {
            if (state.getBlock() instanceof LinePieceBlock) level.removeBlock(cell, false);
            return;
        }
        if (state.isAir() || state.canBeReplaced())
            level.setBlock(cell, ModBlocks.LINE_PIECE.get().defaultBlockState(), 3);
        if (level.getBlockEntity(cell) instanceof LinePieceBlockEntity copy) copy.linePieces(bucket.pieces);
    }

    public static ListTag save(List<Piece> pieces) {
        var list = new ListTag();
        pieces.forEach(p -> list.add(p.save()));
        return list;
    }

    public static List<Piece> load(CompoundTag tag) {
        try {
            var list = tag.getList("LinePieces", 10);
            if (list.size() > 16) throw new IllegalArgumentException("Too many lead copies");
            var result = new ArrayList<Piece>();
            for (var t : list) result.add(Piece.load((CompoundTag) t));
            return List.copyOf(result);
        } catch (IllegalArgumentException damaged) {
            return List.of();
        }
    }

    public static LineTarget target(Level level, LineTarget target, LineProfile profile) {
        if (profile == LineProfile.FLUID) return PipeRackBlockEntity.target(level, target);
        if (!(level.getBlockState(target.clicked()).getBlock() instanceof LinePieceBlock))
            return target;
        var match =
                at(level, target.clicked()).stream()
                        .filter(p -> LineProfile.of(p.port().kind().medium()) == profile)
                        .min(
                                Comparator.comparingDouble(
                                        p ->
                                                p.port()
                                                        .centre()
                                                        .distanceToSqr(
                                                                target.clicked().getCenter())))
                        .orElse(null);
        if (match == null) return target;
        return new LineTarget(
                null,
                match.parent().cell(),
                target.face(),
                new Vec3(.5, .5, .5),
                match.parent().lane());
    }
}

package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.world.level.block.EquipmentStructure;

import com.wormzjl.icheme.world.level.block.LinePieces;
import com.wormzjl.icheme.world.level.block.LineTarget;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeRoute;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.PipeRackAnchors;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A pipe rack cell's lanes (batch 2026-10-26-pipe-laying-system, RACK_LAYERS_PLAN option A). Each lane is a laid pipe
 * registered in the fluid ledger at this block's position, lane number option + 1, with its face points (I1, I2). The
 * block entity keeps a copy of each lane's facts, its identity, option, width, arms, joints and bore: drawing, the shape
 * and picking read it, and it registers a lane again when the ledger has none (a facts reset), as a laid pipe's block
 * entity keeps its joints. A seam lane whose registration is missing is dropped from the copy instead: its flank may
 * have retired it while this cell was unloaded ({@link #removeSpanningLanes}). The drawn state is computed on the server
 * from the loaded neighbours and the ledger, sent in the update tag and never saved: which arms meet a line next door
 * ({@code joined}), the drawn steel ({@code frame}, the bits of {@link RackGeometry#steel} or
 * {@link RackGeometry#gridSteel}), the seam lanes spanning into a grid bay from its flank's owner ({@code spanning}) and
 * the faces of a reserved upper bay ({@code headroom}).
 *
 * <p>Saved format {@value #FORMAT} (AGENTS.md, saves): a list {@code Lanes} of compounds, read by name and validated; a
 * damaged lane, or one this cell's shape does not take, is dropped from the copy, and the ledger's registration, the
 * fact, puts it back at the next load where the shape takes it. A lane's paints are facts only the copy holds: an absent
 * paint reads bare, an absent secondary paint reads the paint (as a laid pipe's does), and a damaged one is repaired to
 * that, the lane kept. Format rack-3 added the secondary paint, saved only when it differs from the paint; a rack-1
 * copy reads as it did. Appended in rack-3: a grid bay's anchor ({@code GridAnchor}, {@link #writeAnchor}), the X and Z
 * origin its posts and girders are measured from ({@link PipeRackAnchors}), saved by value; a bay saved before it reads
 * its own position, and its anchor is then worked out from the loaded part of its rack, as before.</p>
 */
public final class PipeRackBlockEntity extends ModelledBlockEntity implements LinePieces.Copy {
    private List<LinePieces.Piece> pieces=List.of();
    public List<LinePieces.Piece> linePieces(){return pieces;}
    public void linePieces(List<LinePieces.Piece> value){if(pieces.equals(value))return;pieces=List.copyOf(value);setChanged();LinePieces.clientCopy(this,pieces);if(level!=null&&!level.isClientSide())level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);}
    public static final String FORMAT = "rack-3";

    /**
     * A lane's saved copy: its identity in the ledger, its option and width in the cell ({@link RackGeometry}), its arms
     * (the two faces its pipe runs to) and the joints among them, its bore, and its paints, each 0xRRGGBB or
     * {@link Paint#BARE}: the primary (its pipe) and the secondary (its flanges).
     */
    public record Lane(long identity, int option, int width, int arms, int joints, double bore, int paint, int secondary) {
        public Lane {
            boolean seam = RackGeometry.seamSide(option) >= 0;
            double maximum = seam ? PipeSizes.MAX_LINE_BORE : PipeSizes.MAX_BORE;
            if (!RackGeometry.takes(option, width) || Integer.bitCount(arms) != 2 || (arms & ~PhysicalFluidTopology.ALL_FACES) != 0
                    || (joints & ~arms) != 0 || !(bore > 0 && bore <= maximum) || !Paint.line(paint) || !Paint.line(secondary)
                    || seam && (width != RackGeometry.width(PipeSizes.drawn(bore)) || !RackGeometry.valid(SPANNING_RACK, option, width, arms)))
                throw new IllegalArgumentException("Invalid rack lane " + option + "+" + width);
        }

        /** A bare lane. */
        public Lane(long identity, int option, int width, int arms, int joints, double bore) {
            this(identity, option, width, arms, joints, bore, Paint.BARE, Paint.BARE);
        }

        public Lane painted(int rgb) {
            return painted(rgb, rgb);
        }

        public Lane painted(int primary, int secondary) {
            return new Lane(identity, option, width, arms, joints, bore, primary, secondary);
        }

        public double outside() {
            return PipeSizes.outsideOf(code());
        }

        int code() {
            return PipeSizes.code(PipeSizes.outside(bore));
        }

        /** As drawn, with the arms a line next door meets. */
        public RackGeometry.Lane drawn(int joined) {
            return new RackGeometry.Lane(option, width, arms, joined & arms, code());
        }

        /**
         * The facing its registration carries: an arm without a joint (where the lane ends open), else its lowest joint.
         * With its joints it gives back the arms ({@link #arms(int, int)}).
         */
        public int facing() {
            int open = arms & ~joints;
            return Integer.numberOfTrailingZeros(open != 0 ? open : joints);
        }

        /** A registration's arms from its joints and facing: its two joints; one and its open end; or straight through along its facing. */
        public static int arms(int joints, int facing) {
            return RackGeometry.arms(joints, facing);
        }
    }

    /**
     * What the model draws: the cell's frame and each lane with the arms it meets a line through, its paints (the pipe's
     * and the flanges'), and {@code spools}, a bit per lane that carries a flange pair between spools here
     * ({@link RackGeometry#spool}).
     */
    public record Drawn(RackGeometry.Rack rack, List<RackGeometry.Lane> lanes, List<Integer> paints, List<Integer> secondaries,
                        int spools, List<RackGeometry.Lane> occupied, List<DrawnSpan> spanning, int headroom,
                        List<RackGeometry.GridFlanges> gridFlanges) {
        public Drawn {
            lanes = List.copyOf(lanes);
            paints = List.copyOf(paints);
            secondaries = List.copyOf(secondaries);
            occupied = List.copyOf(occupied);
            spanning = List.copyOf(spanning);
            gridFlanges = List.copyOf(gridFlanges);
        }
    }

    /** The owner lane and its finish for the part of its mesh drawn in this rack. */
    public record DrawnSpan(RackGeometry.Lane lane, int paint, int secondary) {}

    public static final ModelProperty<Drawn> DRAWN = new ModelProperty<>();
    /** The cables this rack cell draws in its chunk model, in their lanes: absent where it carries none. */
    public static final ModelProperty<List<CableLook>> CABLES = new ModelProperty<>();

    /** A rack cable's look ({@link com.wormzjl.icheme.science.equipment.ConduitGeometry#lane}): the rack, its lane, its joints and medium, its marker. */
    public record CableLook(RackGeometry.Rack rack, RackGeometry.Lane lane, com.wormzjl.icheme.science.equipment.ConduitGeometry.Key geometry,
                            boolean marked) {}
    private static final ConcurrentHashMap<RackGeometry.Rack, VoxelShape> FRAMES = new ConcurrentHashMap<>();
    private static final RackGeometry.Rack SPANNING_RACK = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
    /** Client thread only; weak, so a level dropped without unloading its racks frees them. */
    private static final Set<PipeRackBlockEntity> CLIENT_RACKS = Collections.newSetFromMap(new WeakHashMap<>());

    private List<Lane> lanes = List.of();
    /** A neighboring registration's footprint in this cell, sent to clients and rebuilt from the ledger on load. */
    private volatile List<Lane> spanning = List.of();
    /** Shared wall faces of the two-bay-wide opening reserved by a pipe below this grid cell. */
    private int headroom;
    private List<com.wormzjl.icheme.runtime.control.DataBus.Cable> cables=List.of();
    public List<com.wormzjl.icheme.runtime.control.DataBus.Cable> cables(){return cables;}
    public void cables(List<com.wormzjl.icheme.runtime.control.DataBus.Cable> value){
        shape=null;if(cables.equals(value))return; // A cell that loads as its facts hold it is neither saved nor sent again.
        cables=List.copyOf(value);setChanged();
        if(level!=null&&!level.isClientSide())level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }
    private void writeCables(CompoundTag tag){var list=new ListTag();cables.forEach(c->list.add(c.save()));tag.put("DataCables",list);}
    public RackGeometry.Lane cableLane(com.wormzjl.icheme.runtime.control.DataBus.Cable cable){return new RackGeometry.Lane(cable.site().lane()-1,RackGeometry.width(cable.geometry().medium().outside()),cable.arms(),cable.geometry().joints(),PipeSizes.code(cable.geometry().medium().outside()));}
    private int[] joined = new int[0];
    /** The drawn steel bits ({@link RackGeometry#STEEL}). */
    private int frame;
    /** The X and Z origin of the connected bays' stations ({@link PipeRackAnchors}): saved, and sent for placement previews. */
    private volatile PipeRackAnchors.Anchor gridAnchor;
    private boolean gridAnchorChanged;
    private int gridAlignment;
    private @Nullable VoxelShape shape;

    public PipeRackBlockEntity(BlockPos position, BlockState state) {
        super(ModBlockEntities.PIPE_RACK.get(), position, state);
        frame = RackGeometry.bareSteel(PipeRackBlock.rack(state));
        gridAnchor = new PipeRackAnchors.Anchor(position.getX(), position.getZ());
    }

    public PipeRackAnchors.Anchor gridAnchor() {
        return gridAnchor;
    }

    /** Server thread, before any bay in this component publishes its rebuilt frame. A new anchor is saved. */
    public void cacheGridLayout(PipeRackAnchors.Anchor anchor, int alignment) {
        gridAlignment = alignment;
        if (gridAnchor.equals(anchor)) return;
        gridAnchor = anchor;
        gridAnchorChanged = true;
        setChanged();
    }

    public List<Lane> lanes() {
        return lanes;
    }

    /** The cell's lane geometry: its facing and corner. */
    public RackGeometry.Rack rack() {
        return PipeRackBlock.rack(getBlockState());
    }

    /** The cell's world coordinate along its run (its facing's axis, or up in a vertical rack): where its bents, guides and spools fall. */
    private int along() {
        return switch (RackGeometry.runAxis(rack())) {
            case 0 -> worldPosition.getX();
            case 1 -> worldPosition.getY();
            default -> worldPosition.getZ();
        };
    }

    /** The cell's frame as drawn: its lane geometry, the steel its neighbours give it, and its beams beneath its lanes. */
    public RackGeometry.Rack frame() {
        return RackGeometry.framed(rack(), frame, RackGeometry.beam(rack(), layingLanes()));
    }

    /** The faces the lanes have joints on, a bit per face. */
    private int faces() {
        int faces = 0;
        for (var lane : lanes) faces |= lane.joints;
        for(var cable:cables)faces|=cable.geometry().joints();
        return faces;
    }

    /** The lanes as drawn with no line met next door: what a new lane must fit beside, and what the route search reads. */
    private List<RackGeometry.Lane> unjoined() {
        var out = new ArrayList<RackGeometry.Lane>(lanes.size());
        for (var lane : lanes) out.add(lane.drawn(0));
        for(var cable:cables)out.add(cableLane(cable));
        return out;
    }

    /** All laid lines take the same rack slots, regardless of the medium carried. */
    public List<RackGeometry.Lane> layingLanes() {
        return layingLanes(drawnLanes());
    }

    private List<RackGeometry.Lane> layingLanes(List<RackGeometry.Lane> drawn) {
        var occupied = new ArrayList<>(drawn);
        for (var cable : cables) occupied.add(cableLane(cable));
        return List.copyOf(occupied);
    }

    /** The route search's view of this cell: its frame, its lanes, and the faces they have joints on. */
    public PipeRoute.Room room() {
        return PipeRoute.Room.rack(rack(), unjoined(), faces());
    }

    public List<RackGeometry.Lane> drawnLanes() {
        var out = new ArrayList<RackGeometry.Lane>();
        for (int i = 0; i < lanes.size(); i++) out.add(lanes.get(i).drawn(i < joined.length ? joined[i] : 0));
        return out;
    }

    /** The lane a click at cell-local point {@code (x, y, z)} hits, and its arm; {@link RackGeometry#NONE} for the frame. */
    public RackGeometry.Pick pick(double x, double y, double z) {
        return RackGeometry.pick(rack(), drawnLanes(), x, y, z);
    }

    /** This cell is the flank of a pipe registered on the rack beside it. */
    public boolean hasSpanningLane() {
        return !spanning.isEmpty();
    }

    /** Neighbor-owned lanes in the lower opening, expressed in their owner's coordinates. */
    public List<RackGeometry.Lane> spanningLanes() {
        return spanning.stream().map(lane -> lane.drawn(lane.joints)).toList();
    }

    /** The faces a wide line of the bay under this one holds open here, a bit per face; 0 once it is gone, whatever lines are left there. */
    public int wideHeadroom() {
        return headroom() & RackGeometry.HEADROOM_WALLS;
    }

    /** What this bay's steel keeps clear of: the faces of {@link #wideHeadroom} and the top of the lines in the bay under it ({@link RackGeometry#headroom}). */
    private int headroom() {
        // A freshly placed upper rack can be queried before its first redraw.
        if (rack().grid() && level instanceof ServerLevel server && server.getServer().isSameThread())
            return heldHeadroom(level, worldPosition);
        return headroom;
    }

    /** An upper clearance cell depends on the lower rack lanes, even if it contains air. */
    public static boolean seamHeadroomReserved(Level level, BlockPos position) {
        return (heldHeadroom(level, position) & RackGeometry.HEADROOM_WALLS) != 0;
    }

    private static int heldHeadroom(Level level, BlockPos position) {
        var below = position.below();
        if (!level.hasChunkAt(below) || !(level.getBlockEntity(below) instanceof PipeRackBlockEntity lower)
                || !lower.rack().grid()) return 0;
        var world = level instanceof ServerLevel server && server.getServer().isSameThread()
                ? FluidWorldAuthority.find(server.getServer()).orElse(null) : null;
        int walls = 0;
        if (world != null) {
            for (int option = 0; option < RackGeometry.OPTIONS; option++) {
                if (RackGeometry.seamSide(option) < 0) continue;
                var side = flank(option);
                if (holdsSeam(world, lower.position(option))) walls |= 1 << side.ordinal();
                var owner = below.relative(side.getOpposite());
                var guest = new PhysicalFluidTopology.Position(level.dimension().location().toString(),
                        owner.getX(), owner.getY(), owner.getZ(), option + 1);
                if (holdsSeam(world, guest)) walls |= 1 << side.getOpposite().ordinal();
            }
        } else {
            for (var lane : lower.lanes)
                if (RackGeometry.seamSide(lane.option) >= 0) walls |= 1 << flank(lane.option).ordinal();
            for (var lane : lower.spanning) walls |= 1 << flank(lane.option).getOpposite().ordinal();
        }
        // The bay's hung frame keeps clear of the lines laid in the bay under it.
        return RackGeometry.headroom(walls, lower.frame(), lower.layingLanes());
    }

    private static boolean holdsSeam(FluidWorldAuthority world, PhysicalFluidTopology.Position position) {
        var registration = world.at(position).orElse(null);
        return registration != null && !registration.device().held();
    }

    private static Direction flank(int option) {
        return Direction.values()[RackGeometry.seamSide(option)];
    }

    /** Use the same pipe envelope as collision when a click hits the part of the pipe across the seam. */
    public static LineTarget target(Level level, LineTarget target) {
        if (target.port() != null || target.lane() != 0 || !level.hasChunkAt(target.clicked())
                || !(level.getBlockEntity(target.clicked()) instanceof PipeRackBlockEntity rack) || !rack.hasSpanningLane())
            return target;
        var hit = target.local();
        if (rack.pick(hit.x, hit.y, hit.z).lane() >= 0) return target;
        for (var lane : rack.spanning) {
            var side = flank(lane.option);
            var fromOwner = hit.add(side.getStepX(), 0, side.getStepZ());
            for (var box : RackGeometry.drawnEnvelope(SPANNING_RACK, lane.drawn(lane.joints))) {
                double tolerance = RackGeometry.PICK_TOLERANCE;
                if (fromOwner.x < box[0] - tolerance || fromOwner.x > box[3] + tolerance
                        || fromOwner.y < box[1] - tolerance || fromOwner.y > box[4] + tolerance
                        || fromOwner.z < box[2] - tolerance || fromOwner.z > box[5] + tolerance) continue;
                var face = target.face();
                if ((lane.arms & 1 << face.ordinal()) == 0)
                    face = side == Direction.NORTH ? (hit.x < .5 ? Direction.WEST : Direction.EAST)
                            : (hit.z < .5 ? Direction.NORTH : Direction.SOUTH);
                var local = new Vec3(Math.clamp(fromOwner.x, 0, 1), fromOwner.y, Math.clamp(fromOwner.z, 0, 1));
                return new LineTarget(null, target.clicked().relative(side.getOpposite()), face, local, lane.option + 1);
            }
        }
        return target;
    }

    /** Where {@code lane} meets face {@code face} ({@link RackGeometry#point}), or -1 where it has no arm there. */
    public int point(Lane lane, int face) {
        return RackGeometry.point(rack(), lane.option, lane.width, lane.outside(), face);
    }

    /** The frame and the lanes' legs: collision, outline and picking all use it. */
    public VoxelShape shape() {
        var cached = shape;
        if (cached != null) return cached;
        var rack = frame();
        var drawn = drawnLanes();
        int clearance = headroom();
        var out = rack.grid() && (!drawn.isEmpty() || !cables.isEmpty() || !spanning.isEmpty() || clearance != 0)
                ? frameShape(RackGeometry.members(rack, layingLanes(drawn), spanningLanes(), clearance))
                : frame(rack);
        for (var lane : drawn)
            for (var box : RackGeometry.boxes(rack, lane)) out = Shapes.or(out, Shapes.box(box[0], box[1], box[2], box[3], box[4], box[5]));
        for(var cable:cables)for(var box:com.wormzjl.icheme.science.equipment.ConduitGeometry.laneBoxes(rack,cableLane(cable),cable.geometry()))
            out=Shapes.or(out,Shapes.box(box[0],box[1],box[2],box[3],box[4],box[5]));
        for (var lane : spanning) {
            var side = flank(lane.option);
            for (var box : RackGeometry.drawnEnvelope(SPANNING_RACK, lane.drawn(lane.joints))) {
                double x0 = Math.max(0, box[0] - side.getStepX()), z0 = Math.max(0, box[2] - side.getStepZ());
                double x1 = Math.min(1, box[3] - side.getStepX()), z1 = Math.min(1, box[5] - side.getStepZ());
                double y0 = Math.max(0, box[1]), y1 = Math.min(1, box[4]);
                if (x0 < x1 && y0 < y1 && z0 < z1) out = Shapes.or(out, Shapes.box(x0, y0, z0, x1, y1, z1));
            }
        }
        return shape = out.optimize();
    }

    public static VoxelShape frame(RackGeometry.Rack rack) {
        return FRAMES.computeIfAbsent(rack, r -> frameShape(RackGeometry.members(r)).optimize());
    }

    private static VoxelShape frameShape(List<double[]> members) {
        var shape = Shapes.empty();
        for (var box : members) shape = Shapes.or(shape, Shapes.box(box[0], box[1], box[2], box[3], box[4], box[5]));
        return shape;
    }

    /** The ledger position of the lane of {@code option}. */
    private PhysicalFluidTopology.Position position(int option) {
        return new PhysicalFluidTopology.Position(level.dimension().location().toString(), worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), option + 1);
    }

    /** A lane's face points in this cell, as its registration carries them. */
    public long points(Lane lane) {
        return RackGeometry.points(rack(), lane.drawn(0));
    }

    // ---- server ----

    /**
     * Server: a lane just laid here, bound to its registration; its joins are drawn by {@link #refresh} once its line is
     * placed. The clients get both in one update: a tick's block updates go out together at its end.
     */
    public void addLane(Lane lane) {
        var next = new ArrayList<>(lanes);
        var proposed = lane.drawn(0);
        if (!RackGeometry.fits(rack(), unjoined(), proposed) || !RackGeometry.clearsSpanning(rack(), proposed, spanningLanes()))
            throw new IllegalStateException("The rack has no room for the lane");
        next.add(lane);
        setLanes(next, null);
    }

    /** Server: removes a lane from the copy (its registration is removed by the caller). */
    public void removeLane(long identity) {
        var next = new ArrayList<>(lanes);
        next.removeIf(lane -> lane.identity == identity);
        setLanes(next, null);
    }

    /** Takes the selected lanes' registry finish, keeping every lane's dimensions and drawn joins. */
    public void applyLinePaint(Set<Long> identities, WorldTopologyLedger.LinePaint finish) {
        if (!(level instanceof ServerLevel)) return;
        var next = new ArrayList<>(lanes);
        boolean changed = false;
        for (int i = 0; i < lanes.size(); i++) {
            var lane = lanes.get(i);
            if (!identities.contains(lane.identity) || (lane.paint == finish.primary() && lane.secondary == finish.secondary())) continue;
            next.set(i, lane.painted(finish.primary(), finish.secondary()));
            changed = true;
        }
        if (changed) {
            lanes = List.copyOf(next);
            sync();
            if (lanes.stream().anyMatch(lane -> identities.contains(lane.identity) && RackGeometry.seamSide(lane.option) >= 0))
                redrawFlanks();
            EquipmentStructure.refreshNozzleFinishesBeside(level, worldPosition);
        }
    }

    private void setLanes(List<Lane> next, int @Nullable [] nextJoined) {
        var previous = lanes;
        var previousJoined = joined;
        next.sort(Comparator.comparingInt(Lane::option));
        lanes = List.copyOf(next);
        joined = new int[lanes.size()];
        // A lane keeps its drawn joins while it stays; a new one starts open until refreshed.
        for (int i = 0; i < lanes.size(); i++)
            if (nextJoined != null) joined[i] = nextJoined[i];
            else for (int j = 0; j < previous.size(); j++) if (previous.get(j).identity == lanes.get(i).identity) joined[i] = previousJoined[j];
        shape = null;
        // The server saves and sends the copy whenever it changes, as a client draws only what it is sent: a lane with no joint (a
        // one-block line, open at both faces) changes nothing that refresh draws.
        if (level instanceof ServerLevel && !lanes.equals(previous)) {
            sync();
            if (previous.stream().anyMatch(lane -> RackGeometry.seamSide(lane.option) >= 0)
                    || lanes.stream().anyMatch(lane -> RackGeometry.seamSide(lane.option) >= 0)) {
                redrawFlanks();
                redrawHeadroom();
            }
        }
    }

    /**
     * Server: matches the copy to the ledger, which holds the fluid facts. A lane with a registration takes its identity;
     * a lane without one registers again from the copy; a registration with no copy is adopted. A lane this cell's
     * shape does not take, or with no room beside the lanes before it, is dropped from the copy. Each lane takes its
     * paint from the registry (registry first, batch 2026-11-03-save-corruption); a painted lane the registry holds bare
     * teaches it its paint, as a pipe block does. Then every lane is drawn.
     */
    public void bind(FluidWorldAuthority world) {
        if (!(level instanceof ServerLevel)) return;
        var next = new ArrayList<Lane>();
        var taken = new ArrayList<RackGeometry.Lane>();
        for (var lane : lanes) {
            var record = world.at(position(lane.option)).orElse(null);
            // A shared pipe can have been removed from its flank while this chunk was unloaded.
            if (record == null && RackGeometry.seamSide(lane.option) < 0 && RackGeometry.valid(rack(), lane.option, lane.width, lane.arms))
                record = world.placeLane(position(lane.option), PhysicalFluidTopology.Direction.values()[lane.facing()], lane.joints, lane.width, points(lane), lane.bore);
            var copied = record == null ? null : copy(record.device());
            if (copied != null && RackGeometry.fits(rack(), taken, copied.drawn(0))) {
                if (world.linePaint(copied.identity) == null) world.paint(copied.identity, lane.paint, lane.secondary);
                next.add(painted(world, copied));
                taken.add(copied.drawn(0));
            }
        }
        for (int option = 0; option < RackGeometry.OPTIONS; option++) {
            if (!RackGeometry.isRackLane(option + 1)) continue;
            int o = option;
            if (next.stream().anyMatch(lane -> lane.option == o)) continue;
            var record = world.at(position(option)).orElse(null);
            var copied = record == null ? null : copy(record.device());
            if (copied != null && RackGeometry.fits(rack(), taken, copied.drawn(0))) {
                next.add(painted(world, copied));
                taken.add(copied.drawn(0));
            }
        }
        setLanes(next, null);
        // Registry first (schema 9): a lane whose frame the registry does not hold learns this cell's (a world saved before
        // frames, or a lane registered from the copy), unless another lane of the cell holds another frame: then this is
        // not the cell the registry knows, and the re-alignment sets it back (RegistryRealignment).
        var frame = PipeRackBlock.frame(getBlockState());
        boolean known = true;
        for (int option = 0; option < RackGeometry.OPTIONS && known; option++) {
            if (!RackGeometry.isRackLane(option + 1)) continue;
            var record = world.at(position(option)).orElse(null);
            var held = record == null ? null : world.rackFrame(record.device().id());
            known = held == null || held.equals(frame);
        }
        if (known) for (var lane : lanes) if (world.rackFrame(lane.identity) == null) world.rackFrame(lane.identity, frame);
        refresh(true);
    }

    /** Whether lane {@code identity} is in this cell's copy. */
    public boolean carries(long identity) {
        for (var lane : lanes) if (lane.identity == identity) return true;
        return false;
    }

    /**
     * The frames a rack cell may have for its registered {@code lanes}: those that take each lane at its registered face
     * points, straight cells first. Several where the points do not fix the frame (a straight cell and a tee's leg give
     * the same points); none where no frame takes them all. For lanes saved before the registry kept their frame.
     */
    public static List<RackGeometry.Rack> frames(List<PhysicalFluidTopology.Device> lanes) {
        var out = new ArrayList<RackGeometry.Rack>();
        for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.VERTICAL; corner++)
            for (int facing = 2; facing < 6; facing++) {
                var rack = new RackGeometry.Rack(facing, corner);
                boolean takes = !lanes.isEmpty();
                for (var d : lanes) {
                    try {
                        var lane = new Lane(d.id(), d.position().lane() - 1, d.slots(), Lane.arms(d.joints(), d.facing().ordinal()), d.joints(), d.geometry().diameter());
                        takes &= RackGeometry.valid(rack, lane.option, lane.width, lane.arms) && RackGeometry.points(rack, lane.drawn(0)) == d.points();
                    } catch (IllegalArgumentException invalid) {
                        takes = false;
                    }
                }
                if (takes) out.add(rack);
            }
        return out;
    }

    /** A lane's copy in the paint the registry holds for it, bare when it holds none. */
    private static Lane painted(FluidWorldAuthority world, Lane lane) {
        var held = world.linePaint(lane.identity);
        return held == null ? lane : lane.painted(held.primary(), held.secondary());
    }

    /** A registered lane as its copy, or null when the registration is no lane this cell can draw. */
    private @Nullable Lane copy(PhysicalFluidTopology.Device device) {
        if (device.kind() != TopologyCompiler.Kind.PIPE || device.slots() == 0) return null;
        try {
            var lane = new Lane(device.id(), device.position().lane() - 1, device.slots(), Lane.arms(device.joints(), device.facing().ordinal()), device.joints(), device.geometry().diameter());
            return RackGeometry.valid(rack(), lane.option, lane.width, lane.arms) ? lane : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Read only the two possible owners, without loading either owner's chunk. */
    private List<Lane> spanning(FluidWorldAuthority world) {
        if (!rack().grid()) return List.of();
        var spans = new ArrayList<Lane>();
        for (int option = 0; option < RackGeometry.OPTIONS; option++) {
            if (RackGeometry.seamSide(option) < 0) continue;
            var owner = worldPosition.relative(flank(option).getOpposite());
            var position = new PhysicalFluidTopology.Position(level.dimension().location().toString(),
                    owner.getX(), owner.getY(), owner.getZ(), option + 1);
            var registered = world.at(position).orElse(null);
            if (registered == null || registered.device().held()) continue;
            var lane = copy(registered.device());
            if (lane != null) {
                var finish = painted(world, lane);
                int met = Math.max(0, world.drawnFaces(position)) & lane.arms;
                spans.add(new Lane(lane.identity, lane.option, lane.width, lane.arms, met, lane.bore, finish.paint, finish.secondary));
            }
        }
        return List.copyOf(spans);
    }

    private void redrawFlanks() {
        for (var side : new Direction[]{Direction.NORTH, Direction.WEST}) {
            var at = worldPosition.relative(side);
            if (level.hasChunkAt(at) && level.getBlockEntity(at) instanceof PipeRackBlockEntity rack) rack.redraw();
        }
    }

    private void redrawHeadroom() {
        var upper = worldPosition.above();
        redrawAt(upper);
        redrawAt(upper.north());
        redrawAt(upper.west());
    }

    private void redrawAt(BlockPos position) {
        if (level.hasChunkAt(position) && level.getBlockEntity(position) instanceof PipeRackBlockEntity rack) rack.redraw();
    }

    /** Forced removal of a flank retires each affected registration once, even with its owner unloaded. */
    public void removeSpanningLanes() {
        if (!(level instanceof ServerLevel server)) return;
        FluidWorldAuthority.find(server.getServer()).ifPresent(world -> {
            for (var lane : spanning(world)) {
                world.remove(lane.identity);
                var at = worldPosition.relative(flank(lane.option).getOpposite());
                if (server.hasChunkAt(at) && server.getBlockEntity(at) instanceof PipeRackBlockEntity owner) {
                    owner.removeLane(lane.identity);
                    owner.refresh(true);
                }
            }
        });
        if (lanes.stream().anyMatch(lane -> RackGeometry.seamSide(lane.option) >= 0)) {
            redrawFlanks();
            redrawHeadroom();
        }
    }

    /**
     * Server: each lane takes its registered joints and bore (accepted input, as a laid pipe's joints do), and the arms it
     * meets a line through; with {@code neighbours}, the blocks next door redraw their side too.
     */
    public void refresh(boolean neighbours) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        var world = FluidWorldAuthority.find(serverLevel.getServer()).orElse(null);
        var next = new ArrayList<Lane>();
        for (var lane : lanes) {
            var record = world == null ? null : world.registrations().get(lane.identity);
            var copied = record == null ? null : copy(record.device());
            next.add(copied != null && copied.option == lane.option && copied.width == lane.width && copied.arms == lane.arms ? copied.painted(lane.paint, lane.secondary) : lane);
        }
        if (!next.equals(lanes)) setLanes(next, null);
        redraw();
        if (neighbours) for (var direction : Direction.values()) {
            var at = worldPosition.relative(direction);
            if (!level.isLoaded(at)) continue;
            var neighbour = level.getBlockEntity(at);
            if (neighbour instanceof FluidDeviceBlockEntity pipe) pipe.refreshGeometry(pipe.bore(), false);
            else if (neighbour instanceof PipeRackBlockEntity rack) rack.redraw();
            else if (neighbour instanceof EquipmentShellBlockEntity) EquipmentStructure.refreshNozzlesAt(level, at);
        }
    }

    /** Server: redraws the drawn state from the loaded neighbours ({@link #refreshDrawn}) and sends it to the clients when it changed. */
    public void redraw() {
        redraw(true);
    }

    /** A rack topology change can affect distant steel. Publish only the bays whose snapshot changed. */
    public void redrawGridComponent() {
        redraw(false);
    }

    private void redraw(boolean notifyFlangeCandidates) {
        var previousJoined = joined;
        if (!refreshDrawn()) {
            // A neighbor's changed clearance can affect a flange without changing the rack's steel or pipe joins.
            if (notifyFlangeCandidates && level instanceof ServerLevel && hasGridFlangeCandidate())
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            return;
        }
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        for (int i = 0; i < lanes.size(); i++)
            if (RackGeometry.seamSide(lanes.get(i).option) >= 0 && (i >= previousJoined.length || previousJoined[i] != joined[i])) {
                redrawFlanks();
                break;
            }
    }

    /**
     * Server: the drawn state. Which joints of each lane meet a line next door: the faces its registration joins as built
     * (batch 2026-11-09-drawn-connections, {@link FluidWorldAuthority#drawnFaces}), the network's own rule with the face
     * points the lanes saved, whether or not the neighbour's chunk is loaded; a lane with no registration meets nothing.
     * Before the world's authority opens, the lanes keep what they showed. And the steel from the loaded neighbours
     * ({@link RackGeometry#steel}, with grid stations relative to their connected bays). True when anything changed.
     */
    private boolean refreshDrawn() {
        if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) return false;
        var world = FluidWorldAuthority.find(server.getServer()).orElse(null);
        var spans = world == null ? spanning : spanning(world);
        var next = new int[lanes.size()];
        for (int i = 0; i < lanes.size(); i++)
            next[i] = world == null ? i < joined.length ? joined[i] : 0 : Math.max(world.drawnFaces(position(lanes.get(i).option)), 0);
        int drawn = steel();
        int clearance = rack().grid() ? heldHeadroom(level, worldPosition) : 0;
        if (!gridAnchorChanged && Arrays.equals(next, joined) && drawn == frame && spanning.equals(spans) && headroom == clearance)
            return false;
        gridAnchorChanged = false;
        joined = next;
        frame = drawn;
        spanning = spans;
        headroom = clearance;
        shape = null;
        return true;
    }

    /** The drawn steel bits from the loaded neighbours ({@link RackGeometry#steel}); a neighbour in an unloaded chunk keeps its bit. */
    private int steel() {
        var around = PipeRackBlock.neighbours(level, worldPosition);
        var rack = rack();
        return rack.grid() ? RackGeometry.gridSteel(around, PipeRackBlock.neighbours(level, worldPosition.above()),
                worldPosition.getX() - gridAnchor.x(), worldPosition.getZ() - gridAnchor.z(), frame, gridAlignment)
                : RackGeometry.steel(around, rack, along(), frame);
    }

    /**
     * The faces where lane {@code index} ends open: an arm without a joint, or a joint nothing meets any more (the next
     * lane or pipe was dismantled). A line laid from there extends the lane (D11).
     */
    public int openFaces(int index) {
        var lane = lanes.get(index);
        int met = index < joined.length ? joined[index] : 0;
        return lane.arms & ~lane.joints | lane.joints & ~met;
    }

    /** Server: the lane meeting {@code direction}'s neighbour through that face, if one has a joint there. */
    public @Nullable Lane laneTowards(Direction direction) {
        for (var lane : lanes) if ((lane.joints >> direction.ordinal() & 1) != 0) return lane;
        return null;
    }

    /** A centered rack lane whose drawn joint reaches the adjacent nozzle. */
    public @Nullable Lane joinedCentredLane(Direction direction) {
        int face = direction.ordinal();
        for (int i = 0; i < lanes.size() && i < joined.length; i++) {
            var lane = lanes.get(i);
            if ((joined[i] & 1 << face) != 0 && (points(lane) >>> (10 * face) & 0x3ff) == 0) return lane;
        }
        return null;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override
    public void onLoad() {
        super.onLoad();LinePieces.clientCopy(this,pieces);
        if (level != null && level.isClientSide()) CLIENT_RACKS.add(this);
        if (level instanceof ServerLevel serverLevel) FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(this::bind);
        if (level instanceof ServerLevel serverLevel) {
            if (rack().grid()) {
                // bind has drawn the bay with its saved anchor; the component's refresh redraws what the loaded bays change.
                PipeRackAnchors.changed(serverLevel, worldPosition);
                if (!spanning.isEmpty() || lanes.stream().anyMatch(lane -> RackGeometry.seamSide(lane.option) >= 0))
                    redrawHeadroom();
            }
            FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(w -> w.controls().loaded(this));
            // A saved lead copy can outlive the lane whose cable used to feed it.
            for (var piece : pieces)
                if (piece.parent().cell().equals(worldPosition)
                        && piece.parent().dimension().equals(level.dimension().location().toString()))
                    LinePieces.queue(serverLevel.getServer(), piece.parent());
        }
    }

    private boolean hasGridFlangeCandidate() {
        if (!rack().grid()) return false;
        for (int i = 0; i < lanes.size(); i++) {
            var lane = lanes.get(i).drawn(i < joined.length ? joined[i] : 0);
            if (lane.joined() != lane.arms()
                    || RackGeometry.gridSpoolStation(lane, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ())) return true;
        }
        return false;
    }

    @Override
    public void onChunkUnloaded() {
        LinePieces.unloaded(this);super.onChunkUnloaded();
        CLIENT_RACKS.remove(this);
    }

    @Override
    public void setRemoved() {
        LinePieces.unloaded(this);super.setRemoved();
        CLIENT_RACKS.remove(this);
    }

    /** Client: the racks in the client's level, whose open lane ends the pipe laying tool marks. */
    public static List<PipeRackBlockEntity> clientRacks() {
        return List.copyOf(CLIENT_RACKS);
    }

    @Override
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        shape = null;
    }

    // ---- saved format ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(lanes, tag);
        if (rack().grid()) writeAnchor(gridAnchor, tag);
        writeCables(tag);tag.put("LinePieces",LinePieces.save(pieces));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);pieces=LinePieces.load(tag);LinePieces.clientCopy(this,pieces);
        var wires=new ArrayList<com.wormzjl.icheme.runtime.control.DataBus.Cable>();
        try{
            var saved=tag.getList("DataCables",10);if(saved.size()>RackGeometry.OPTIONS)throw new IllegalArgumentException("Too many rack cables");var options=new java.util.HashSet<Integer>();
            for(var t:saved){var cable=com.wormzjl.icheme.runtime.control.DataBus.Cable.load((CompoundTag)t);if(cable.site().lane()==0||!cable.site().cell().equals(worldPosition)||!options.add(cable.site().lane()))throw new IllegalArgumentException("Invalid rack cable copy");wires.add(cable);}
        }catch(IllegalArgumentException invalid){wires.clear();}
        cables=List.copyOf(wires);
        var read = read(tag);
        spanning = tag.contains("Spanning", Tag.TAG_COMPOUND) ? read(tag.getCompound("Spanning")).stream()
                .filter(lane -> RackGeometry.seamSide(lane.option) >= 0).toList() : List.of();
        headroom = tag.getInt("Headroom") & RackGeometry.HEADROOM;
        int[] readJoined = null;
        if (tag.contains("Joined", Tag.TAG_INT_ARRAY) && tag.getIntArray("Joined").length == read.size()) readJoined = tag.getIntArray("Joined");
        if (tag.contains("Frame", Tag.TAG_INT)) frame = tag.getInt("Frame") & RackGeometry.STEEL;
        var anchor = readAnchor(tag);
        if (anchor != null) gridAnchor = anchor;
        setLanes(new ArrayList<>(read), readJoined);
    }

    /** Writes {@code lanes} as format {@value #FORMAT}: the copy a rack saves. */
    public static CompoundTag write(List<Lane> lanes, CompoundTag tag) {
        var list = new ListTag();
        for (var lane : lanes) {
            var entry = new CompoundTag();
            entry.putLong("Identity", lane.identity);
            entry.putInt("Option", lane.option);
            entry.putInt("Width", lane.width);
            entry.putInt("Arms", lane.arms);
            entry.putInt("Joints", lane.joints);
            entry.putDouble("Bore", lane.bore);
            list.add(FluidDeviceBlockEntity.writePaints(lane.paint, lane.secondary, entry));
        }
        tag.put("Lanes", list);
        return tag;
    }

    /** Writes a grid bay's anchor, its X and Z by value ({@code GridAnchor}, packed as a block position at y 0). */
    public static CompoundTag writeAnchor(PipeRackAnchors.Anchor anchor, CompoundTag tag) {
        tag.putLong("GridAnchor", BlockPos.asLong(anchor.x(), 0, anchor.z()));
        return tag;
    }

    /** A grid bay's saved anchor, or null where none is saved (a bay saved before it): the bay then starts from its own position. */
    public static @Nullable PipeRackAnchors.Anchor readAnchor(CompoundTag tag) {
        if (!tag.contains("GridAnchor", Tag.TAG_LONG)) return null;
        long anchor = tag.getLong("GridAnchor");
        return new PipeRackAnchors.Anchor(BlockPos.getX(anchor), BlockPos.getZ(anchor));
    }

    /**
     * Reads format {@value #FORMAT}: every lane whose fields are present and valid, in option order; a lane on an option
     * read before it, or damaged, is dropped and logged. Whether the cell's shape takes it, and its room beside the
     * others, is {@link #bind}'s to check. Absent: no lanes.
     */
    public static List<Lane> read(CompoundTag tag) {
        var out = new ArrayList<Lane>();
        int used = 0;
        for (var element : tag.getList("Lanes", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) element;
            Lane lane = null;
            if (entry.contains("Identity", Tag.TAG_LONG) && entry.contains("Option", Tag.TAG_INT) && entry.contains("Width", Tag.TAG_INT) && entry.contains("Arms", Tag.TAG_INT)
                    && entry.contains("Joints", Tag.TAG_INT) && entry.contains("Bore", Tag.TAG_DOUBLE))
                try {
                    int paint = FluidDeviceBlockEntity.readPaint(entry, "pipe_rack");
                    lane = new Lane(entry.getLong("Identity"), entry.getInt("Option"), entry.getInt("Width"), entry.getInt("Arms"), entry.getInt("Joints"), entry.getDouble("Bore"),
                            paint, FluidDeviceBlockEntity.readSecondary(entry, paint, "pipe_rack"));
                } catch (IllegalArgumentException ignored) {
                }
            if (lane == null || (used >> lane.option & 1) != 0) {
                IChemE.LOGGER.warn("pipe_rack status=DROPPED detail=Damaged or repeated lane copy {}; the ledger's registration restores it", entry);
                continue;
            }
            used |= 1 << lane.option;
            out.add(lane);
        }
        out.sort(Comparator.comparingInt(Lane::option));
        return List.copyOf(out);
    }

    // ---- client ----

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = write(lanes, new CompoundTag());
        writeCables(tag);tag.put("LinePieces",LinePieces.save(pieces));
        tag.putIntArray("Joined", joined.clone());
        tag.putInt("Frame", frame);
        if (rack().grid()) writeAnchor(gridAnchor, tag);
        if (!spanning.isEmpty()) tag.put("Spanning", write(spanning, new CompoundTag()));
        int clearance = headroom();
        if (clearance != 0) tag.putInt("Headroom", clearance);
        return tag;
    }

    @Override
    public ModelData getModelData() {
        var rack = frame();
        var drawn = drawnLanes();
        var occupied = layingLanes(drawn);
        int headroom = headroom();
        int along = along(), spools = 0;
        var fittings = new ArrayList<RackGeometry.GridFlanges>();
        if (rack.grid()) {
            for (var lane : drawn) fittings.add(gridFlanges(rack, lane, occupied, headroom));
        } else {
            for (int i = 0; i < drawn.size(); i++) if (RackGeometry.spool(rack, drawn.get(i), along)) spools |= 1 << i;
        }
        var spans = spanning.stream().map(lane -> new DrawnSpan(lane.drawn(lane.joints), lane.paint, lane.secondary)).toList();
        var data = ModelData.builder().with(DRAWN, new Drawn(rack, drawn, lanes.stream().map(Lane::paint).toList(),
                lanes.stream().map(Lane::secondary).toList(), spools, occupied, spans, headroom, fittings));
        if (!cables.isEmpty()) {
            boolean marked = com.wormzjl.icheme.science.equipment.ConduitGeometry.markedAt(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
            var looks = new ArrayList<CableLook>(cables.size());
            var bare = rack();
            for (var cable : cables) looks.add(new CableLook(bare, cableLane(cable), cable.geometry(), marked));
            data.with(CABLES, List.copyOf(looks));
        }
        if (!pieces.isEmpty()) data.with(ConduitBlockEntity.LEADS, ConduitBlockEntity.Lead.of(pieces, worldPosition));
        return data.build();
    }

    /** A grid lane's flange stations from the loaded blocks round this bay ({@link RackGeometry#gridFlanges(RackGeometry.FlangeBay, RackGeometry.Lane, int, int, int, RackGeometry.Surroundings)}). */
    private RackGeometry.GridFlanges gridFlanges(RackGeometry.Rack rack, RackGeometry.Lane lane,
                                               List<RackGeometry.Lane> occupied, int headroom) {
        if (level == null) return RackGeometry.GridFlanges.NONE;
        return RackGeometry.gridFlanges(new RackGeometry.FlangeBay(rack, occupied, spanningLanes(), headroom), lane,
                worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), new RackGeometry.Surroundings() {
                    @Override
                    public List<double[]> collisions(int dx, int dy, int dz) {
                        var at = worldPosition.offset(dx, dy, dz);
                        if (!level.isLoaded(at)) return List.of();
                        var out = new ArrayList<double[]>();
                        for (var box : level.getBlockState(at).getCollisionShape(level, at).toAabbs())
                            out.add(new double[]{box.minX + dx, box.minY + dy, box.minZ + dz, box.maxX + dx, box.maxY + dy, box.maxZ + dz});
                        return out;
                    }

                    @Override
                    public @Nullable RackGeometry.FlangeBay bay(int dx, int dz) {
                        var at = worldPosition.offset(dx, 0, dz);
                        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof PipeRackBlockEntity neighbour)) return null;
                        return new RackGeometry.FlangeBay(neighbour.frame(), neighbour.layingLanes(), neighbour.spanningLanes(), neighbour.headroom());
                    }
                });
    }
}

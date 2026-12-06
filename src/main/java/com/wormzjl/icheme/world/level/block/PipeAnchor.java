package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.PipeRoute;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Where a laid line may start or end (batch 2026-10-26-pipe-laying-system, plan sections 4.2 and 5.2), read from the
 * block the player clicked, the face they clicked and where on the block: the line's end cell, the face of that cell
 * joined to what it meets there, and the joints that block's pipe or lane takes on. Client and server resolve it from
 * their own world; the server never takes the client's word for it, only for where the click landed.
 *
 * @param cell     the line's end cell: a plain cell, or a rack cell where the line is a lane
 * @param joint    the face of {@code cell} joined to {@code host}, or null for an open end
 * @param host     the block the line meets, or null
 * @param hostLane the host's lane number in its rack (option + 1), or 0 when the host is the block itself
 * @param joints   a laid host pipe's or lane's joints once the line meets it, or -1 when the host needs no edit
 * @param kind     what the line meets
 * @param heading  the face the player clicked: a line starting here leaves along it
 * @param point    the point the line's lane must meet on {@code joint} in {@code cell} (a lane continued from the next
 *                 rack, {@link RackGeometry#point}), or -1
 * @param fit      the lines the anchor takes
 * @param aim      for a new lane in a rack: the slot aimed on its tier ({@link RackGeometry#aim}), its lane's option, the
 *                 face the line passes through to its route and the face it ends open at; null otherwise
 */
public record PipeAnchor(Kind kind, BlockPos cell, @Nullable Direction joint, @Nullable BlockPos host, int hostLane, int joints, Direction heading, int point, Fit fit,
                         @Nullable RackGeometry.Aim aim) {
    public enum Kind {FREE, PIPE, DEVICE, NOZZLE, RACK, LANE}

    /** Why a click is no anchor; each has a player message. */
    public enum Refusal {FITTING, JUNCTION, DEVICE_FACE, OCCUPIED, OUTSIDE, LANE_CLOSED, FACE_TAKEN, LANE_SIZE, TRANSITION, SLOT_TAKEN, NOZZLE_SIZE}

    /** An anchor, or why the click gives none. */
    public record Resolved(@Nullable PipeAnchor anchor, @Nullable Refusal refusal) {
    }

    /**
     * The lines an anchor takes (plan 6), from {@code minWidth} to {@code maxWidth} rack positions wide
     * ({@link RackGeometry#width}), at centre height {@code height} where it is not -1: a lane continued into the next
     * rack keeps its width and height (I9), a line out of a lane into a plain cell is no wider than it (it meets the
     * lane's off-centre point), a lane a pipe leads into is at least as wide as the pipe (which meets it there), and a
     * rack takes no line over four positions (RD10).
     */
    public record Fit(int minWidth, int maxWidth, int height) {
        public static final Fit ANY = new Fit(1, Integer.MAX_VALUE, -1), RACK = new Fit(1, RackGeometry.MAX_WIDTH, -1);

        /** Why a line of outside diameter {@code outside} does not fit, or null. */
        public @Nullable Refusal refuses(double outside) {
            double standard = PipeSizes.outsideOf(PipeSizes.code(outside));
            int width = RackGeometry.width(standard);
            if (width < minWidth || width > maxWidth) return Refusal.LANE_SIZE;
            return height >= 0 && RackGeometry.height(standard) != height ? Refusal.LANE_SIZE : null;
        }
    }

    /** A click: the block, its face, and where on the block it landed (block-local, 0 to 1), which picks a rack's lane. */
    public record Click(BlockPos clicked, Direction face, Vec3 local) {
        private static final StreamCodec<ByteBuf, Vec3> LOCAL = StreamCodec.composite(ByteBufCodecs.FLOAT, v -> (float) v.x, ByteBufCodecs.FLOAT, v -> (float) v.y,
                ByteBufCodecs.FLOAT, v -> (float) v.z, (x, y, z) -> new Vec3(x, y, z));
        public static final StreamCodec<ByteBuf, Click> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Click::clicked, Direction.STREAM_CODEC, Click::face, LOCAL, Click::local, Click::new);

        public Click {
            local = new Vec3(clamp(local.x), clamp(local.y), clamp(local.z));
        }

        /** A click on the middle of {@code face}. */
        public Click(BlockPos clicked, Direction face) {
            this(clicked, face, new Vec3(.5 + .5 * face.getStepX(), .5 + .5 * face.getStepY(), .5 + .5 * face.getStepZ()));
        }

        private static double clamp(double value) {
            return Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : .5;
        }
    }

    public PipeRoute.End end() {
        return aim == null ? new PipeRoute.End(cell(cell), joint == null ? -1 : joint.ordinal(), point)
                : new PipeRoute.End(cell(cell), -1, -1, aim.option(), aim.through(), aim.open(), aim.flexible());
    }

    public static PipeRoute.Cell cell(BlockPos position) {
        return new PipeRoute.Cell(position.getX(), position.getY(), position.getZ());
    }

    public static BlockPos block(PipeRoute.Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    /** The host's ledger position. */
    public PhysicalFluidTopology.Position hostPosition(String dimension) {
        return new PhysicalFluidTopology.Position(dimension, host.getX(), host.getY(), host.getZ(), hostLane);
    }

    /** Why a line of outside diameter {@code outside} cannot start or end here, or null. */
    public @Nullable Refusal refuses(double outside) {
        return fit.refuses(outside);
    }

    /** Why a line of outside diameter {@code outside} cannot run from {@code start} to {@code end}: the start's refusal, else the end's, or null. */
    public static @Nullable Refusal refuses(PipeAnchor start, PipeAnchor end, double outside) {
        var refusal = start.refuses(outside);
        return refusal != null ? refusal : end.refuses(outside);
    }
    /** A rack continues through the aimed open arm, otherwise its first open arm; never creates a rack junction. */
    public static int openArm(int open,int aimed){return open==0?-1:(open&1<<aimed)!=0?aimed:Integer.numberOfTrailingZeros(open);}

    /**
     * The face a line starting here leaves along: the clicked face; or for a slot aimed on a rack, the face opposite the
     * one its lane ends open at, so it enters through its open end and passes on through the aimed face.
     */
    public int leaving() {
        return aim != null ? aim.open() ^ 1 : heading.ordinal();
    }

    /**
     * The anchor a click gives:
     * <ul>
     * <li>a pipe: the next cell beyond that face. A hand-placed pipe (every face) needs no edit, unless an axial fitting
     * closes that face. A laid pipe takes a joint on that face (an open end extends, a pipe becomes a tee or a cross),
     * unless it has a fitting or four joints already. A rack next door takes the line as a lane there, at least as wide
     * as the pipe, which becomes a transition pipe (plan 6): a pipe that meets a lane, or will, keeps two joints at most
     * and no fitting or gauge;</li>
     * <li>another fluid device: the cell in front of a face it connects through;</li>
     * <li>an equipment cell with a nozzle on that face: the cell in front of the nozzle, refused for a line larger than
     * the nozzle takes ({@link EquipmentShellBlockEntity#largestBore});</li>
     * <li>a lane on a rack: the cell beyond its open end, the clicked one where it has two (D11): an arm without a joint,
     * which takes one, or a joint nothing meets any more. A lane with no open end is refused, as a rack carries no
     * junctions. Into the next rack the line continues the lane at its point, width and height; into a plain cell a line
     * no wider than the lane meets it there;</li>
     * <li>a rack anywhere else, or a free spot inside one: a new lane in that rack, in the slot aimed on its tier where
     * the click landed ({@link RackGeometry#aim}) for a line of {@code outside}, refused where that slot is taken;</li>
     * <li>anything else: a free end, in the clicked block if it is replaceable (grass), else beside the clicked face.</li>
     * </ul>
     * A plain end cell must be loaded, inside the world and replaceable. A lane meets a plain cell through a face no
     * other lane of its rack uses (plan 5.2); a nozzle and a device meet plain cells only.
     */
    public static Resolved resolve(Level level, Click click, double outside) {
        var resolved=LineAnchors.resolve(level,LineTarget.of(click),new LineProfile.Settings(LineProfile.FLUID,.05,outside,0,0));
        return new Resolved(resolved.anchor()==null?null:resolved.anchor().placement(),resolved.refusal());
    }
    /** Free surfaces and rack slots follow the same resolution for pipes, data and power. */
    public static Resolved open(Level level,Click click,double outside){
        var clicked=click.clicked();var face=click.face();var next=clicked.relative(face);var state=level.getBlockState(clicked);
        PipeAnchor anchor;
        boolean inside = state.canBeReplaced();
        var target = inside ? clicked : next;
        if (level.hasChunkAt(target) && level.getBlockEntity(target) instanceof PipeRackBlockEntity rack) {
            // A click on the block face against a rack aims at the rack's tier from that face's point.
            var local = inside ? click.local : click.local.subtract(face.getStepX(), face.getStepY(), face.getStepZ());
            var resolved = rack(target, rack, local, outside);
            if (resolved.anchor == null) return resolved;
            anchor = resolved.anchor;
        } else anchor = new PipeAnchor(Kind.FREE, target, null, null, 0, -1, face, -1, Fit.ANY, null);
        return validate(level,anchor);
    }
    /** A registered physical socket/nozzle enters a particular face point of its first line cell. */
    public static Resolved socket(Level level,BlockPos cell,Direction joint,BlockPos owner,int point){
        return validate(level,new PipeAnchor(Kind.NOZZLE,cell,joint,owner,0,-1,joint.getOpposite(),point,Fit.ANY,null));
    }
    static Resolved validate(Level level,PipeAnchor anchor){
        if (level.isOutsideBuildHeight(anchor.cell) || !level.getWorldBorder().isWithinBounds(anchor.cell) || !level.hasChunkAt(anchor.cell)) return new Resolved(null, Refusal.OUTSIDE);
        // A rack cell takes the line as a lane: whether it has room for it is the route's to say.
        var rack = level.getBlockEntity(anchor.cell) instanceof PipeRackBlockEntity present ? present : null;
        boolean rackCell = rack != null;
        if (rackCell ? PipeRackBlockEntity.seamHeadroomReserved(level, anchor.cell) : !free(level, anchor.cell))
            return new Resolved(null, Refusal.OCCUPIED);
        if (rackCell && (anchor.kind == Kind.DEVICE || anchor.kind == Kind.NOZZLE)) return new Resolved(null, Refusal.OCCUPIED);
        // A pipe into a rack, or a lane out to the next rack, makes the end cell a lane: no wider than a rack takes.
        int maxWidth = rackCell && rack.rack().grid() ? RackGeometry.GRID_MAX_WIDTH : RackGeometry.MAX_WIDTH;
        if (rackCell && anchor.fit.maxWidth > maxWidth)
            anchor = new PipeAnchor(anchor.kind, anchor.cell, anchor.joint, anchor.host, anchor.hostLane, anchor.joints, anchor.heading, anchor.point,
                    new Fit(anchor.fit.minWidth, maxWidth, anchor.fit.height), anchor.aim);
        return new Resolved(anchor, null);
    }

    /**
     * A new lane in {@code rack} in the slot aimed at cell-local {@code local} ({@link #aimed}); refused where the slot is
     * taken, or where the rack takes no lane of {@code outside}.
     */
    public static Resolved rack(BlockPos at, PipeRackBlockEntity rack, Vec3 local, double outside) {
        var aim = aimed(rack, local, outside);
        if (rack.rack().grid() && RackGeometry.width(PipeSizes.outsideOf(PipeSizes.code(outside))) > RackGeometry.MAX_WIDTH
                && (aim == null || !aim.fits()) && rack.getLevel() != null) {
            var level = rack.getLevel();
            // The player can aim at either block of a joined bay.
            for (var direction : new Direction[]{Direction.EAST, Direction.SOUTH}) {
                var owner = at.relative(direction);
                if (!level.hasChunkAt(owner) || !(level.getBlockEntity(owner) instanceof PipeRackBlockEntity other)
                        || !other.rack().grid()) continue;
                var offset = local.subtract(direction.getStepX(), 0, direction.getStepZ());
                var candidate = aimed(other, offset, outside);
                if (candidate == null || !candidate.fits()
                        || RackGeometry.seamSide(candidate.option()) != direction.getOpposite().ordinal()) continue;
                return new Resolved(gridAnchor(owner, candidate), null);
            }
        }
        if (aim == null) return new Resolved(null, Refusal.LANE_SIZE);
        if (!aim.fits()) return new Resolved(null, Refusal.SLOT_TAKEN);
        return new Resolved(rack.rack().grid() ? gridAnchor(at, aim)
                : new PipeAnchor(Kind.RACK, at, null, null, 0, -1, Direction.values()[aim.through()], -1, Fit.RACK, aim), null);
    }

    private static PipeAnchor gridAnchor(BlockPos at, RackGeometry.Aim aim) {
        return new PipeAnchor(Kind.RACK, at, null, null, 0, -1, Direction.values()[aim.through()], -1,
                new Fit(1, RackGeometry.GRID_MAX_WIDTH, -1), aim);
    }

    /** The slot on {@code rack}'s tier that a click at cell-local {@code local} aims at, for a line of {@code outside} ({@link RackGeometry#aim}). */
    public static @Nullable RackGeometry.Aim aimed(PipeRackBlockEntity rack, Vec3 local, double outside) {
        var level = rack.getLevel();
        if (level != null && PipeRackBlockEntity.seamHeadroomReserved(level, rack.getBlockPos()))
            return null;
        int seams = rack.rack().grid() && level != null ? availableSeams(level, rack.getBlockPos(), outside) : 0;
        return RackGeometry.aim(rack.rack(), rack.layingLanes(), outside, new double[]{local.x, local.y, local.z},
                seams, rack.spanningLanes());
    }

    private static int availableSeams(Level level, BlockPos at, double outside) {
        int mask = 0;
        boolean exact = RackGeometry.width(PipeSizes.outsideOf(PipeSizes.code(outside))) > RackGeometry.MAX_WIDTH;
        for (var direction : new Direction[]{Direction.NORTH, Direction.WEST}) {
            var side = at.relative(direction);
            if (level.hasChunkAt(side) && level.getWorldBorder().isWithinBounds(side)
                    && level.getBlockEntity(side) instanceof PipeRackBlockEntity neighbour
                    && neighbour.rack().grid() && !PipeRackBlockEntity.seamHeadroomReserved(level, side)
                    && LinePieces.at(level, side).isEmpty() && seamHeadroom(level, at, direction.ordinal())
                    && (!exact || RackGeometry.clearsCompanion(neighbour.rack(),
                            RackGeometry.seamLane(direction.ordinal(), outside), neighbour.layingLanes(), neighbour.spanningLanes()))) {
                mask |= 1 << direction.ordinal();
            }
        }
        return mask;
    }

    /** The two bays above a proposed wide seam must stay clear across the whole opening. */
    public static boolean seamHeadroom(Level level, BlockPos owner, int side) {
        var upper = owner.above();
        return clearHeadroom(level, upper) && clearHeadroom(level, upper.relative(Direction.values()[side]));
    }

    private static boolean clearHeadroom(Level level, BlockPos position) {
        if (level.isOutsideBuildHeight(position) || !level.hasChunkAt(position)
                || !level.getWorldBorder().isWithinBounds(position)
                || PipeRackBlockEntity.seamHeadroomReserved(level, position)
                || !LinePieces.at(level, position).isEmpty()) return false;
        if (level.getBlockState(position).canBeReplaced()) return true;
        return level.getBlockEntity(position) instanceof PipeRackBlockEntity rack
                && rack.rack().grid() && rack.layingLanes().isEmpty() && !rack.hasSpanningLane();
    }

    /** A cell a line may take: loaded, inside the world and replaceable (air, plants, fluids). */
    public static boolean free(Level level, BlockPos cell) {
        return level.hasChunkAt(cell) && !level.isOutsideBuildHeight(cell) && level.getWorldBorder().isWithinBounds(cell)
                && level.getBlockState(cell).canBeReplaced() && !PipeRackBlockEntity.seamHeadroomReserved(level, cell);
    }

    /**
     * The route search's view of {@code level}: free cells, rack cells with their lanes, and nothing else. Its racks are
     * the rack block entities of the loaded chunks over the search box.
     */
    public static PipeRoute.Space space(Level level) {
        var position = new BlockPos.MutableBlockPos();
        return new PipeRoute.Space() {
            @Override
            public PipeRoute.Room room(PipeRoute.Cell cell) {
                position.set(cell.x(), cell.y(), cell.z());
                if (level.hasChunkAt(position) && level.getBlockEntity(position) instanceof PipeRackBlockEntity rack) {
                    if (PipeRackBlockEntity.seamHeadroomReserved(level, position))
                        return PipeRoute.Room.BLOCKED;
                    var room = rack.room();
                    if (!rack.rack().grid()) return room;
                    int seams = availableSeams(level, position, 0);
                    return PipeRoute.Room.rack(room.rack(), room.lanes(), room.faces(), seams, rack.spanningLanes());
                }
                return free(level, position) ? PipeRoute.Room.FREE : PipeRoute.Room.BLOCKED;
            }

            @Override
            public Collection<PipeRoute.Cell> racks(PipeRoute.Cell low, PipeRoute.Cell high) {
                var out = new ArrayList<PipeRoute.Cell>();
                for (int cx = low.x() >> 4; cx <= high.x() >> 4; cx++)
                    for (int cz = low.z() >> 4; cz <= high.z() >> 4; cz++) {
                        var chunk = level.getChunkSource().getChunk(cx, cz, false);
                        if (chunk == null) continue;
                        for (var entity : chunk.getBlockEntities().values()) {
                            var at = entity.getBlockPos();
                            if (entity instanceof PipeRackBlockEntity && at.getX() >= low.x() && at.getX() <= high.x() && at.getY() >= low.y() && at.getY() <= high.y()
                                    && at.getZ() >= low.z() && at.getZ() <= high.z()) out.add(cell(at));
                        }
                    }
                return out;
            }
        };
    }
}

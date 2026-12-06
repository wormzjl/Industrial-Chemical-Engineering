package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.PipeRoute.Cell;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/**
 * A layered pipe rack cell (batch 2026-10-26-pipe-laying-system, RACK_LAYERS_PLAN option A with support P2): one tier of
 * four positions across the run, the lanes laid on it, a crossing level above it and one below, and the steel that
 * carries them.
 *
 * <p>Canonical cell coordinates: u across the run from the left side (as seen along the facing), y up, w along the run
 * from the back face; a {@link Rack} maps them to block coordinates. Every tier line rests on the beam, whose top lies at
 * {@link #BEAM_TOP}: a line's centre stands its radius above it, rounded up to the 1/32 m grid ({@link #height}); a line
 * too large to rest there within the block (a four-position line) sits at mid-height on a beam lowered beneath it, as
 * support P1 has it (owner, 2026-10-26). So every point where a lane meets a face lies on the transition pipes' grid
 * ({@link LineGeometry#OFFSET}). Lines turn and leave at mid-block, between the bents, which stand in the block's face
 * planes.</p>
 *
 * <p>A lane's option says where it lies: a tier lane by its first position p and the level l its side arm leaves at
 * (option p + 4 l), a crossing lane by its level (option 12 above the tier, 13 below). In a tee the level is the lane's
 * leg instead ({@link #RUN}, {@link #TURN_LEFT}, {@link #TURN_RIGHT}). Lanes meet across a face where their points on it
 * coincide, so the numbering is only a label.</p>
 *
 * <p>A cell's shape is decided once, when it is placed, from the racks whose runs point into it and the player's look
 * ({@link #placed}, RACK_JUNCTION_PLAN J1 and J2): straight, a corner, or a tee where a branch meets a run.</p>
 *
 * <p>A vertical cell (batch 2026-12-01-equipment-visual-refinements, VERTICAL_RACK_PLAN: L1, S2, J-a) is the tier
 * turned on end: its run is world up, the tier's normal its horizontal facing, and every line's centre stands at
 * mid-depth ({@link #tierHeight}), so a horizontal rack's mid-block risers and drops meet its lanes straight. Four legs
 * stand round the row, with a guide frame every third block face counted in world height ({@link #steel}). Everything
 * written canonically below serves both forms through {@link Rack#world} and {@link Rack#canonical}.</p>
 */
public final class RackGeometry {
    public static final int POSITIONS = 4, MAX_WIDTH = 4;
    /** The pitch of the positions, the first position's centre, and the clearance kept between lines. */
    public static final double PITCH = 3 / 16.0, FIRST = 7 / 32.0, CLEARANCE = 1 / 64.0;
    /** Heights in 1/32 m steps: the beam's top, the crossing levels above and below. */
    public static final int BEAM_TOP = 13, UPPER = 26, LOWER = 6;
    /** How a side arm leaves: at its tier (flat), over the tier at the upper level, or under it at the lower. */
    public static final int TIER = 0, ABOVE = 1, BELOW = 2;
    /** A tee's legs, as its options' levels: along the run through it, or from the branch turning left or right into the run. */
    public static final int RUN = TIER, TURN_LEFT = ABOVE, TURN_RIGHT = BELOW;
    private static final int GRID_CENTRE = 8;
    // Lane ID 15 belongs to vessel accessory ports in the physical registry.
    private static final int SEAM_Z = 15, SEAM_X = 16;
    public static final int OPTIONS = 17, GRID_MAX_WIDTH = 6;
    private static final double SEAM_CENTRE = 11 / 32.0;

    /** Rebuild the two arms of a registered lane from its joints and open-end facing. */
    public static int arms(int joints, int facing) {
        return switch (Integer.bitCount(joints)) {
            case 2 -> joints;
            case 1 -> joints | 1 << facing;
            default -> 3 << (facing & ~1);
        };
    }

    /** Lane IDs include the original rack slots and the two merged-rack seam slots. */
    public static boolean isRackLane(int lane) {
        return lane > 0 && lane <= OPTIONS && lane != 15;
    }

    /** Which adjoining rack is needed by a seam lane, in fixed world directions. */
    public static int seamSide(int option) {
        return option == SEAM_Z ? 4 : option == SEAM_X ? 2 : -1;
    }
    /**
     * Shapes: straight; a corner, by the end face (back, front) and the side (left, right) its lanes turn between; a tee,
     * whose run passes from its left face to its right, and whose branch leaves through its front.
     */
    public static final int STRAIGHT = 0, BACK_LEFT = 1, BACK_RIGHT = 2, FRONT_LEFT = 3, FRONT_RIGHT = 4, TEE = 5;
    /** A vertical cell: a straight run up, its row across its horizontal facing (appended after the horizontal shapes). */
    public static final int VERTICAL = 6;
    /** A direction-neutral support cell, stored in world coordinates regardless of the direction of its lines. */
    public static final int GRID = 7, GRID_FACING = 2;
    /** A look steeper than this many degrees above or below the horizon places a vertical cell (owner D4, VERTICAL_RACK_PLAN 3.4). */
    public static final double STEEP = 60;
    /**
     * The drawn steel bits ({@link #steel}): a bent in the back face's plane and in the front's; a rack stands on the cell
     * (its columns run on up); a rack beside it joins it on the left and on the right; it stands on the ground, not on a
     * rack (pedestals); the bent at the back and at the front is a run's end, or faces a junction (a whole bent, not half
     * of one shared with the next cell); and its side braces rise from the back (they alternate block by block). A
     * vertical cell reads them along its run: a guide frame in its bottom and top face planes, a tower beside it joins
     * it, a frame at the tower's bottom or top end is whole; {@link #TOWER}: a horizontal cell carries a tower (posts at
     * its four corners up to its top).
     */
    public static final int BENT_BACK = 1, BENT_FRONT = 2, STACKED = 4, LEFT_JOINED = 8, RIGHT_JOINED = 16, GROUNDED = 32, END_BACK = 64, END_FRONT = 128, RISING = 256,
            TOWER = 512;
    private static final int LEGACY_STEEL = 1023, GRID_JOIN_SHIFT = 10, GRID_JOINS = 63 << GRID_JOIN_SHIFT;
    private static final int GRID_BENT_SHIFT = 16, GRID_UPPER_SHIFT = 20;
    private static final int GRID_INTERIOR_POST = 1 << 24, GRID_ABOVE_SHIFT = 25;
    // The grid and directional frames have separate masks. The grid uses the low bits for its four corner joints.
    private static final int GRID_REENTRANT = 0xff, REENTRANT_POST = 1, REENTRANT_BEAM = 2;
    private static final int GRID_Z_ALIGNMENT_SHIFT = 8, GRID_X_ALIGNMENT_SHIFT = 29;
    private static final int BENT_ALONG_PERIMETER = 1, BENT_IN_NEIGHBOUR = 2;
    private static final int SOUTH = 3, EAST = 5;
    private static final int GRID_STEEL = GRID_JOINS | 15 << GRID_BENT_SHIFT | 15 << GRID_UPPER_SHIFT
            | GRID_INTERIOR_POST | 15 << GRID_ABOVE_SHIFT | GRID_REENTRANT
            | 3 << GRID_X_ALIGNMENT_SHIFT | 3 << GRID_Z_ALIGNMENT_SHIFT;
    public static final int STEEL = LEGACY_STEEL | GRID_STEEL;
    /** The canonical faces a block face is to a rack cell. */
    static final int FRONT = 0, BACK = 1, LEFT = 2, RIGHT = 3, TOP = 4, BOTTOM = 5;
    private static final double S = LineGeometry.OFFSET, EPS = 1e-9;
    /** A lane's bend radius at most: its bends start clear of the bents' planes, 2/32 m deep at each run face, so a riser never sweeps a beam. */
    static final double BEND = .5 - 2 * S;

    /**
     * A rack cell's frame: its facing (a horizontal face in {@link LineGeometry#STEPS} order), its shape ({@code corner}:
     * {@link #STRAIGHT} to {@link #TEE}), its drawn steel bits ({@link #STEEL}), and its beams' top in 1/32 m steps:
     * {@link #BEAM_TOP}, or lower beneath a line too large to rest there ({@link #beam}).
     */
    public record Rack(int facing, int corner, int steel, int beam) {
        public Rack {
            if (facing < 2 || facing > 5 || corner < STRAIGHT || corner > GRID || corner == GRID && facing != GRID_FACING
                    || (steel & ~(corner == GRID ? GRID_STEEL : LEGACY_STEEL)) != 0 || beam < 2 || beam > BEAM_TOP)
                throw new IllegalArgumentException("Invalid rack frame");
        }

        /** A cell's lane geometry alone: its facing and shape. */
        public Rack(int facing, int corner) {
            this(facing, corner, 0, BEAM_TOP);
        }

        /** The bents, a bit per face plane: 1 the back's, 2 the front's. */
        public int bents() {
            return steel & 3;
        }

        public boolean stacked() {
            return (steel & STACKED) != 0;
        }

        /** The sides a rack beside it joins, a bit each: 1 left, 2 right (no column or side member there, the beams run through). */
        public int sides() {
            return steel >> 3 & 3;
        }

        public boolean grounded() {
            return (steel & GROUNDED) != 0;
        }

        /** The bents that are whole, a bit per face plane as {@link #bents}: at a run's end, or against a junction. */
        public int ends() {
            return steel >> 6 & 3;
        }

        public boolean rising() {
            return (steel & RISING) != 0;
        }

        /** A horizontal cell a tower stands on ({@link #TOWER}). */
        public boolean tower() {
            return (steel & TOWER) != 0;
        }

        /** A vertical cell: its run is world up. */
        public boolean vertical() {
            return corner == VERTICAL;
        }

        public boolean grid() {
            return corner == GRID;
        }

        /** Whether this drawn grid frame continues through the given face. */
        public boolean gridJoined(int face) {
            return (steel & 1 << (GRID_JOIN_SHIFT + face)) != 0;
        }

        private boolean gridBent(int face) {
            return (steel & 1 << (GRID_BENT_SHIFT + face - 2)) != 0;
        }

        private int reentrant(boolean east, boolean north) {
            return steel >> cornerShift(east, north) & 3;
        }

        private int bentAlignment(int acrossAxis) {
            return steel >> (acrossAxis == 0 ? GRID_X_ALIGNMENT_SHIFT : GRID_Z_ALIGNMENT_SHIFT) & 3;
        }

        private boolean upperEdge(int face) {
            return (steel & 1 << (GRID_UPPER_SHIFT + face - 2)) != 0;
        }

        private boolean upperNeighbour(int face) {
            return (steel & 1 << (GRID_ABOVE_SHIFT + face - 2)) != 0;
        }

        /** The run's front face: the facing, or up in a vertical cell. */
        public int front() {
            return vertical() ? 1 : facing;
        }

        public int back() {
            return front() ^ 1;
        }

        /** The face over the tier, where a riser leaves: up, or the facing in a vertical cell. */
        public int top() {
            return vertical() ? facing : 1;
        }

        /** The face under the tier, where a drop leaves: down, or the face opposite the facing in a vertical cell. */
        public int bottom() {
            return top() ^ 1;
        }

        public int left() {
            return ccw(facing);
        }

        public int right() {
            return cw(facing);
        }

        public boolean cornered() {
            return corner >= BACK_LEFT && corner <= FRONT_RIGHT;
        }

        public boolean tee() {
            return corner == TEE;
        }

        /** A corner or a tee: lanes turn in it, and the straight racks next to it stand a whole bent against it. */
        public boolean junction() {
            return cornered() || tee();
        }

        /** A corner's end face, where its lanes run in from the run. */
        public int end() {
            return corner <= BACK_RIGHT ? back() : front();
        }

        /** A corner's side face, where its lanes turn out to the next run. */
        public int side() {
            return corner == BACK_LEFT || corner == FRONT_LEFT ? left() : right();
        }

        /** Canonical face {@link #FRONT} to {@link #BOTTOM} of block face {@code face}. */
        int canonical(int face) {
            if (face == top()) return TOP;
            if (face == bottom()) return BOTTOM;
            return face == front() ? FRONT : face == back() ? BACK : face == left() ? LEFT : RIGHT;
        }

        /**
         * The block coordinates of canonical point (u, y, w). A vertical cell lays the horizontal frame of its facing on
         * end: w (along the run) is world height, y (the tier's normal) runs along the facing.
         */
        public double[] world(double u, double y, double w) {
            if (vertical()) {
                var plan = plan(u, 0, y);
                return new double[]{plan[0], w, plan[2]};
            }
            return plan(u, y, w);
        }

        /** The canonical point (u, y, w) of block coordinates (x, y, z): {@link #world}'s inverse. */
        public double[] local(double x, double y, double z) {
            double u, w;
            switch (facing) {
                case 2 -> { u = x; w = 1 - z; }
                case 3 -> { u = 1 - x; w = z; }
                case 4 -> { u = 1 - z; w = 1 - x; }
                default -> { u = z; w = x; }
            }
            return vertical() ? new double[]{u, w, y} : new double[]{u, y, w};
        }

        /** The horizontal frame's block coordinates of canonical (u, y, w) for this facing. */
        private double[] plan(double u, double y, double w) {
            return switch (facing) {
                case 2 -> new double[]{u, y, 1 - w};
                case 3 -> new double[]{1 - u, y, w};
                case 4 -> new double[]{1 - w, y, 1 - u};
                default -> new double[]{w, y, u};
            };
        }
    }

    /**
     * A lane as drawn: its option, width in positions (1 for a crossing), its arms (the two faces its pipe runs to, a bit
     * per face), those a line next door meets (welded there, capped elsewhere), and its outside size code.
     */
    public record Lane(int option, int width, int arms, int joined, int outside) {
        public Lane {
            if (!takes(option, width) || Integer.bitCount(arms) != 2 || (arms & ~63) != 0 || (joined & ~arms) != 0)
                throw new IllegalArgumentException("Invalid rack lane " + option + "+" + width);
        }

        public double diameter() {
            return PipeSizes.outsideOf(outside);
        }
    }

    private RackGeometry() {
    }

    // ---- options and sizes -----------------------------------------------------------------------------------------

    public static int option(int position, int level) {
        return position + 4 * level;
    }

    public static int crossing(int level) {
        return 11 + level;
    }

    public static boolean tier(int option) {
        return option < 12;
    }

    /** A tier option's first position. */
    public static int position(int option) {
        return option % 4;
    }

    /** An option's level: a tier lane's side arm's, or a crossing's. */
    public static int level(int option) {
        return option < 12 ? option / 4 : option - 11;
    }

    /** The positions a line of outside diameter {@code outside} takes: (OD + 1/64) / (3/16), rounded up; over {@link #MAX_WIDTH} it is not laid on racks. */
    public static int width(double outside) {
        return (int) Math.ceil((outside + CLEARANCE) / PITCH - EPS);
    }

    /** The largest outside diameter a lane of {@code width} positions carries. */
    public static double largest(int width) {
        return width * PITCH - CLEARANCE;
    }

    /** A lane's centre across the run: the mean of its positions' centres. */
    public static double centre(int position, int width) {
        return FIRST + PITCH * (position + (width - 1) / 2.0);
    }

    /**
     * A tier line's centre height in 1/32 m steps: resting on the beam, its radius over the beam's top rounded up to the
     * grid (support P2); a line whose top would then come closer than the clearance to the block's top sits at mid-height
     * instead, on a beam lowered just beneath it (as support P1; owner, 2026-10-26).
     */
    public static int height(double outside) {
        int resting = (int) Math.ceil(BEAM_TOP + outside / 2 / S - EPS);
        return resting * S + outside / 2 + CLEARANCE <= 1 + EPS ? resting : 16;
    }

    /**
     * A tier line's centre in a cell, in 1/32 m steps from the tier's bottom face: resting on the beam ({@link #height})
     * on a horizontal rack; at mid-depth, 16, in a vertical cell, where a horizontal rack's mid-block riser meets it
     * whatever its size (L1).
     */
    public static int tierHeight(Rack rack, double outside) {
        return rack.vertical() ? 16 : height(outside);
    }

    /** The beams' top in {@code rack} with {@code lanes}: {@link #beam(List)} on a horizontal rack; a vertical cell has no beam. */
    public static int beam(Rack rack, List<Lane> lanes) {
        return rack.vertical() ? BEAM_TOP : beam(lanes);
    }

    /** The beams' top in a cell with {@code lanes}: {@link #BEAM_TOP}, or just beneath the lowest tier line where one sits lower. */
    public static int beam(List<Lane> lanes) {
        int top = BEAM_TOP;
        for (var lane : lanes) if (tier(lane.option)) top = Math.min(top, (int) Math.floor(bottom(lane.diameter()) / S + EPS));
        return Math.max(2, top);
    }

    /** The top of a tier line. */
    static double top(double outside) {
        return height(outside) * S + outside / 2;
    }

    /** The bottom of a tier line. */
    static double bottom(double outside) {
        return height(outside) * S - outside / 2;
    }

    /** Whether a tier line of outside {@code below} passes under a line of outside {@code above} at the upper level, with the clearance. */
    public static boolean clears(double below, double above) {
        return top(below) + CLEARANCE <= UPPER * S - above / 2 + EPS;
    }

    /** Whether a line of outside {@code below} at the lower level passes under a tier line of outside {@code above}, with the clearance. */
    public static boolean clearsUnder(double above, double below) {
        return bottom(above) + EPS >= LOWER * S + below / 2 + CLEARANCE;
    }

    static int cw(int face) {
        return switch (face) {
            case 2 -> 5;
            case 5 -> 3;
            case 3 -> 4;
            case 4 -> 2;
            default -> throw new IllegalArgumentException("Not a horizontal face " + face);
        };
    }

    static int ccw(int face) {
        return cw(cw(cw(face)));
    }

    // ---- groups ----------------------------------------------------------------------------------------------------

    /** A rack cell's neighbours, as its shape and its drawn steel see them. */
    public interface Neighbours {
        /** The rack beyond face {@code face} (its facing and corner), or null where none stands. */
        Rack rack(int face);

        /** The tile completing the square across two horizontal faces, if it exists. */
        default @Nullable Rack diagonal(int first, int second) {
            return null;
        }

        default boolean diagonalKnown(int first, int second) {
            return true;
        }

        /** Whether what stands beyond {@code face} is known: false in an unloaded chunk, where the steel keeps what it drew. */
        default boolean known(int face) {
            return true;
        }
    }

    /**
     * The shape a rack placed with the player looking {@code look} takes (RACK_JUNCTION_PLAN J2), decided once: it never
     * changes after (J1). It faces the look (owner 2026-10-26: "Placed rack direction should be strictly based on player
     * facing"); its shape comes from the racks whose runs point into the cell, its feeds (a rack whose lanes run through
     * its face towards the cell), and the look:
     * <ul>
     *   <li>no feed: straight, whatever stands beside it;</li>
     *   <li>one: straight where it lies in line with the look, else a corner from it towards the look;</li>
     *   <li>two in line: straight between them where the look runs along them, else a tee whose branch opens towards
     *   the look;</li>
     *   <li>two at a corner: the corner joining them;</li>
     *   <li>three: the tee joining them, which faces its branch, the feed with none across from it;</li>
     *   <li>four: straight, as runs cross at two heights, one stacked on the other (X1).</li>
     * </ul>
     * Sneaking places a plain straight rack. A rack beside a run, its side towards the cell, never feeds it, so racks side
     * by side make no junctions.
     */
    public static Rack placed(Neighbours around, int look, boolean sneaking) {
        return placed(around, look, false, sneaking);
    }

    /** Whether a look {@code pitch} degrees above or below the horizon places a vertical cell ({@link #STEEP}). */
    public static boolean steep(double pitch) {
        return Math.abs(pitch) > STEEP;
    }

    /**
     * The shape a rack placed with the player looking {@code look}, {@code steep}ly or not ({@link #steep}), takes
     * (VERTICAL_RACK_PLAN 3.4, owner D4: one item). A vertical cell where the look is steep, or, not sneaking, where a
     * vertical cell stands directly below or above (the tower goes on). It faces the tower below (else above) it; else
     * a straight horizontal rack below (else above), or that rack's opposite where the look is, so that its row meets
     * the rack's positions; else the look; sneaking, the look. Otherwise a horizontal cell, as {@link #placed(Neighbours, int, boolean)}
     * has it; one with no feed on or under a tower (sneaking too) runs along the tower's facing axis, so that its
     * risers meet the tower's row.
     */
    public static Rack placed(Neighbours around, int look, boolean steep, boolean sneaking) {
        var tower = vertical(around.rack(0)) ? around.rack(0) : vertical(around.rack(1)) ? around.rack(1) : null;
        if (steep || tower != null && !sneaking) {
            if (sneaking) return new Rack(look, VERTICAL);
            if (tower != null) return new Rack(tower.facing, VERTICAL);
            for (int face = 0; face < 2; face++) {
                var rack = around.rack(face);
                if (rack != null && rack.corner == STRAIGHT) return new Rack(aligned(rack.facing, look), VERTICAL);
            }
            return new Rack(look, VERTICAL);
        }
        int alone = tower == null ? look : aligned(tower.facing, look);
        if (sneaking) return new Rack(alone, STRAIGHT);
        int feeds = 0;
        for (int face = 2; face < 6; face++) {
            var neighbour = around.rack(face);
            if (neighbour != null && along(neighbour, face ^ 1)) feeds |= 1 << face;
        }
        int first = Integer.numberOfTrailingZeros(feeds), last = 31 - Integer.numberOfLeadingZeros(feeds);
        return switch (Integer.bitCount(feeds)) {
            case 0 -> new Rack(alone, STRAIGHT);
            case 1 -> LineGeometry.axis(first) == LineGeometry.axis(look) ? new Rack(look, STRAIGHT) : joining(look, look, first);
            case 2 -> last != (first ^ 1) ? joining(look, first, last) : LineGeometry.axis(look) != LineGeometry.axis(first) ? new Rack(look, TEE) : new Rack(look, STRAIGHT);
            case 3 -> {
                int branch = -1;
                for (int face = 2; face < 6; face++) if ((feeds >> face & 1) != 0 && (feeds >> (face ^ 1) & 1) == 0) branch = face;
                yield new Rack(branch, TEE);
            }
            default -> new Rack(look, STRAIGHT);
        };
    }

    private static boolean vertical(@Nullable Rack rack) {
        return rack != null && rack.vertical();
    }

    /** {@code facing}'s axis: the look where it lies on it, else {@code facing}. */
    private static int aligned(int facing, int look) {
        return LineGeometry.axis(look) == LineGeometry.axis(facing) ? look : facing;
    }

    /** The corner facing {@code facing} that joins faces {@code a} and {@code b}: one on its run's axis (its end), one across (its side). */
    private static Rack joining(int facing, int a, int b) {
        int end = LineGeometry.axis(a) == LineGeometry.axis(facing) ? a : b, side = end == a ? b : a;
        boolean right = side == cw(facing);
        return new Rack(facing, end == facing ? (right ? FRONT_RIGHT : FRONT_LEFT) : (right ? BACK_RIGHT : BACK_LEFT));
    }

    /**
     * The drawn steel bits ({@link #STEEL}) of {@code rack} at {@code along} (its coordinate along its run); a bit whose
     * neighbour is not known keeps its value in {@code previous}. A straight cell stands a bent every third block face
     * along its run, half in each cell's face plane there; a whole bent at each end where no straight rack continues its
     * run (nothing, a junction, or a rack across); its columns run on up under a rack; a side with a straight rack of its
     * run's axis beside it joins it. Every cell: pedestals where no rack stands under it; side braces alternating by block.
     */
    public static int steel(Neighbours around, Rack rack, int along, int previous) {
        if (rack.grid()) return gridSteel(around, along, 0, previous);
        if (rack.vertical()) return towerSteel(around, rack, along, previous);
        int out = bit(around, 1, STACKED, previous, r -> r != null) | bit(around, 0, GROUNDED, previous, r -> r == null);
        if (Math.floorMod(along, 2) == 0) out |= RISING;
        if (rack.junction()) return out;
        out |= bit(around, 1, TOWER, previous, RackGeometry::vertical);
        // The bent face is the low face of the block at along % 3 == 0, the high face of the block before it.
        boolean up = rack.facing == 3 || rack.facing == 5;
        if (Math.floorMod(along, 3) == 0) out |= up ? BENT_BACK : BENT_FRONT;
        if (Math.floorMod(along, 3) == 2) out |= up ? BENT_FRONT : BENT_BACK;
        Predicate<Rack> end = r -> r == null || r.corner != STRAIGHT || LineGeometry.axis(r.facing) != LineGeometry.axis(rack.facing);
        out |= bit(around, rack.back(), BENT_BACK | END_BACK, previous, end);
        out |= bit(around, rack.front(), BENT_FRONT | END_FRONT, previous, end);
        Predicate<Rack> beside = r -> r != null && r.corner == STRAIGHT && LineGeometry.axis(r.facing) == LineGeometry.axis(rack.facing);
        out |= bit(around, rack.left(), LEFT_JOINED, previous, beside);
        out |= bit(around, rack.right(), RIGHT_JOINED, previous, beside);
        return out;
    }

    /** Grid joins and bents. Coordinates are measured from the connected rack's origin, shared by its tiers. */
    public static int gridSteel(Neighbours around, int x, int z, int previous) {
        // This overload models matching lower and upper footprints when a second tier is present.
        return gridSteel(around, around.rack(1) == null ? face -> null : around, x, z, previous);
    }

    /** The exposed perimeter above tells the supporting tier where it needs transfer steel. */
    public static int gridSteel(Neighbours around, Neighbours above, int x, int z, int previous) {
        return gridSteel(around, above, x, z, previous, 0);
    }

    public static int gridSteel(Neighbours around, Neighbours above, int x, int z, int previous, int alignment) {
        int steel = 0;
        for (int face = 0; face < 6; face++)
            steel |= bit(around, face, 1 << (GRID_JOIN_SHIFT + face), previous,
                    face < 2 ? neighbour -> neighbour != null : neighbour -> neighbour != null && neighbour.grid());
        var upper = around.rack(1);
        boolean hasUpper = upper != null && upper.grid();
        for (int face = 2; face < 6; face++) {
            int joined = 1 << (GRID_ABOVE_SHIFT + face - 2);
            int edge = hasUpper ? 1 << (GRID_UPPER_SHIFT + face - 2) : 0;
            if (!above.known(face)) {
                steel |= previous & (joined | edge);
                continue;
            }
            var neighbour = above.rack(face);
            steel |= neighbour != null && neighbour.grid() ? joined : edge;
        }
        // At an even station from the rack's origin, both joined cells draw their half of the same bent.
        int xFace = (x & 1) == 0 ? 4 : 5;
        int zFace = (z & 1) == 0 ? 2 : 3;
        int bentX = 1 << (GRID_BENT_SHIFT + xFace - 2), bentZ = 1 << (GRID_BENT_SHIFT + zFace - 2);
        if ((steel & 1 << (GRID_JOIN_SHIFT + xFace)) != 0)
            steel |= bentX | (alignment & 3 << GRID_X_ALIGNMENT_SHIFT);
        if ((steel & 1 << (GRID_JOIN_SHIFT + zFace)) != 0)
            steel |= bentZ | (alignment & 3 << GRID_Z_ALIGNMENT_SHIFT);
        if ((steel & (bentX | bentZ)) == (bentX | bentZ)) {
            if (!around.diagonalKnown(xFace, zFace)) steel |= previous & GRID_INTERIOR_POST;
            else {
                var other = around.diagonal(xFace, zFace);
                if (other != null && other.grid()) steel |= GRID_INTERIOR_POST;
            }
        }
        for (int xSide = 4; xSide <= 5; xSide++) for (int zSide = 2; zSide <= 3; zSide++) {
            int shift = cornerShift(xSide == 5, zSide == 2);
            if (!around.known(xSide) || !around.known(zSide) || !around.diagonalKnown(xSide, zSide)) {
                steel |= previous & (3 << shift);
                continue;
            }
            boolean xJoined = (steel & 1 << (GRID_JOIN_SHIFT + xSide)) != 0;
            boolean zJoined = (steel & 1 << (GRID_JOIN_SHIFT + zSide)) != 0;
            var diagonal = around.diagonal(xSide, zSide);
            boolean diagonalJoined = diagonal != null && diagonal.grid();
            if (xJoined && zJoined && !diagonalJoined) steel |= REENTRANT_POST << shift;
            else if (xJoined != zJoined && diagonalJoined) steel |= REENTRANT_BEAM << shift;
        }
        return steel;
    }

    /** Pick one centreline for each continuous shared girder that meets a perimeter rail. */
    public static Map<Cell, Integer> gridAlignments(Set<Cell> bays, int originX, int originZ) {
        var alignments = new HashMap<Cell, Integer>();
        for (int across : new int[]{EAST, SOUTH}) {
            int along = across == EAST ? SOUTH : EAST;
            int shift = across == EAST ? GRID_X_ALIGNMENT_SHIFT : GRID_Z_ALIGNMENT_SHIFT;
            for (var start : bays) {
                int coordinate = across == EAST ? start.x() - originX : start.z() - originZ;
                if ((coordinate & 1) == 0 || !bays.contains(start.step(across))) continue;
                var before = start.step(along ^ 1);
                if (bays.contains(before) && bays.contains(before.step(across))) continue;

                var after = start.step(along);
                while (bays.contains(after) && bays.contains(after.step(across))) after = after.step(along);
                int perimeter = perimeterSide(bays, before, across) | perimeterSide(bays, after, across);
                if (perimeter == 0 || perimeter == 3) continue;

                int here = perimeter == 1 ? BENT_ALONG_PERIMETER : BENT_IN_NEIGHBOUR;
                int other = perimeter == 1 ? BENT_IN_NEIGHBOUR : BENT_ALONG_PERIMETER;
                for (var at = start; !at.equals(after); at = at.step(along)) {
                    alignments.merge(at, here << shift, (x, z) -> x | z);
                    alignments.merge(at.step(across), other << shift, (x, z) -> x | z);
                }
            }
        }
        return alignments;
    }

    private static int perimeterSide(Set<Cell> bays, Cell cell, int across) {
        boolean here = bays.contains(cell), other = bays.contains(cell.step(across));
        return here == other ? 0 : here ? 1 : 2;
    }

    private static int cornerShift(boolean east, boolean north) {
        return (east ? 2 : 0) + (north ? 4 : 0);
    }

    /**
     * A vertical cell's steel ({@code along} its world height): a guide frame at every third block face, half in each
     * cell's face plane (owner D3), and a whole one at the tower's bottom and top, where no vertical cell continues it;
     * pedestals where nothing stands under it; a tower beside it along its row joins it; its side braces alternate by
     * block.
     */
    private static int towerSteel(Neighbours around, Rack rack, int along, int previous) {
        int out = bit(around, 0, GROUNDED, previous, r -> r == null);
        if (Math.floorMod(along, 2) == 0) out |= RISING;
        if (Math.floorMod(along, 3) == 0) out |= BENT_BACK;
        if (Math.floorMod(along, 3) == 2) out |= BENT_FRONT;
        Predicate<Rack> end = r -> !vertical(r);
        out |= bit(around, 0, BENT_BACK | END_BACK, previous, end);
        out |= bit(around, 1, BENT_FRONT | END_FRONT, previous, end);
        Predicate<Rack> beside = r -> vertical(r) && LineGeometry.axis(r.facing) == LineGeometry.axis(rack.facing);
        out |= bit(around, rack.left(), LEFT_JOINED, previous, beside);
        out |= bit(around, rack.right(), RIGHT_JOINED, previous, beside);
        return out;
    }

    private static int bit(Neighbours around, int face, int mask, int previous, Predicate<Rack> test) {
        if (!around.known(face)) return previous & mask;
        return test.test(around.rack(face)) ? mask : 0;
    }

    /** A frame from its lane geometry and the steel bits of {@link #steel}, its beams at {@code beam}. */
    public static Rack framed(Rack rack, int steel, int beam) {
        return new Rack(rack.facing, rack.corner, steel & (rack.grid() ? GRID_STEEL : LEGACY_STEEL), beam);
    }

    // ---- lanes -----------------------------------------------------------------------------------------------------

    /**
     * Whether a lane of {@code option}, {@code width} and {@code arms} suits a cell ({@link #takes(Rack, int, int)}): a
     * crossing runs side to side across a straight cell; a corner's lane runs from its end face to its side; a tee's
     * along its leg ({@link #legFaces}); any other tier lane has an end arm and runs on to the other end, up, down, or out
     * of a side.
     */
    public static boolean valid(Rack rack, int option, int width, int arms) {
        if (!takes(rack, option, width) || Integer.bitCount(arms) != 2 || (arms & ~63) != 0) return false;
        if (rack.grid()) return seamSide(option) < 0 || arms == gridSeamArms(option);
        if (rack.tee()) return arms == legFaces(rack, option);
        if (rack.cornered()) return arms == (1 << rack.end() | 1 << rack.side());
        int a = rack.canonical(Integer.numberOfTrailingZeros(arms)), b = rack.canonical(31 - Integer.numberOfLeadingZeros(arms));
        if (!tier(option)) return side(a) && side(b);
        boolean endA = a == FRONT || a == BACK, endB = b == FRONT || b == BACK;
        if (!endA && !endB) return false;
        int other = endA ? b : a;
        return side(other) || level(option) == TIER;
    }

    /** Whether {@code option} takes a line {@code width} positions wide in some cell: a tier lane within the tier, a crossing one position wide. */
    public static boolean takes(int option, int width) {
        if (seamSide(option) >= 0) return width > MAX_WIDTH && width <= GRID_MAX_WIDTH;
        if (option < 0 || option >= 14 || width < 1 || width > MAX_WIDTH) return false;
        if (option == GRID_CENTRE) return true;
        if (option < GRID_CENTRE && position(option) + width <= POSITIONS) return true;
        return tier(option) ? position(option) + width <= POSITIONS : width == 1;
    }

    /**
     * Whether a cell of {@code rack}'s shape takes {@code option} for a line {@code width} positions wide: in a straight
     * cell a lane leaves above or below the tier only one position wide; a corner's lanes stay on the tier; a tee's lie on
     * its three legs, any width; a vertical cell's lanes stay on its tier too, any width (no crossings and nothing in
     * front of or behind its row: nothing needs them to rise).
     */
    static boolean takes(Rack rack, int option, int width) {
        if (rack.grid()) return takes(option, width) && (option <= GRID_CENTRE || seamSide(option) >= 0);
        if (option >= 14 || !takes(option, width) || tier(option) && position(option) + width > POSITIONS) return false;
        if (rack.tee()) return tier(option);
        if (rack.cornered() || rack.vertical()) return tier(option) && level(option) == TIER;
        return !tier(option) || level(option) == TIER || width == 1;
    }

    private static boolean side(int canonical) {
        return canonical == LEFT || canonical == RIGHT;
    }

    /** A lane's first arm: its end arm for a tier lane (the back of a straight one), the left one for a crossing; a tee's lane's on its leg. */
    static int first(Rack rack, Lane lane) {
        if (rack.tee()) {
            var leg = leg(rack, lane);
            return first(leg.rack, leg.lane);
        }
        int a = Integer.numberOfTrailingZeros(lane.arms), b = 31 - Integer.numberOfLeadingZeros(lane.arms);
        if (rack.grid()) return a;
        int ca = rack.canonical(a), cb = rack.canonical(b);
        if (!tier(lane.option)) return ca == LEFT ? a : b;
        if (ca == BACK || cb == BACK) return ca == BACK ? a : b;
        return ca == FRONT ? a : b;
    }

    static int second(Rack rack, Lane lane) {
        return Integer.numberOfTrailingZeros(lane.arms & ~(1 << first(rack, lane)));
    }

    /** The tier positions a lane takes, a bit each: its own, none for a crossing. */
    static int own(Lane lane) {
        return tier(lane.option) ? ((1 << lane.width) - 1) << position(lane.option) : 0;
    }

    /** Whether a lane leaves through a side face at its tier's height. */
    private static boolean flat(Rack rack, Lane lane) {
        if (!tier(lane.option) || rack.junction() || level(lane.option) != TIER) return false;
        for (int face = 2; face < 6; face++) if ((lane.arms >> face & 1) != 0 && side(rack.canonical(face))) return true;
        return false;
    }

    /** The tier positions a lane's flat side arm passes over: those between the lane and that side. */
    static int shadow(Rack rack, Lane lane) {
        if (!tier(lane.option) || rack.junction() || level(lane.option) != TIER) return 0;
        int out = 0, p = position(lane.option);
        for (int face = 0; face < 6; face++) {
            if ((lane.arms >> face & 1) == 0) continue;
            int c = rack.canonical(face);
            if (c == LEFT) out |= (1 << p) - 1;
            else if (c == RIGHT) out |= ((1 << POSITIONS) - 1) & ~((1 << (p + lane.width)) - 1);
        }
        return out;
    }

    /** The tier positions a cell's lanes take or pass over flat, a bit each: no new lane may take them; in a tee, the branch positions its turning lanes take. */
    public static int taken(Rack rack, List<Lane> lanes) {
        int out = 0;
        for (var lane : lanes) out |= rack.tee() ? level(lane.option) == RUN ? 0 : own(lane) : own(lane) | shadow(rack, lane);
        return out;
    }

    /** The levels a lane passes along over or under the tier, a bit each (1 upper, 2 lower): a side arm over or under the tier, a crossing. */
    static int levels(Rack rack, Lane lane) {
        int level = level(lane.option);
        return !tier(lane.option) || level != TIER ? level == ABOVE ? 1 : 2 : 0;
    }

    /**
     * The levels a tier lane turns into out of the tier at its own position, a bit each: a riser through the face over the
     * tier (1), a drop through the face under it (2). Risers share their level with other risers, and drops with drops,
     * as their positions are already their own, so up to four lines turn up out of one cell side by side (VERTICAL_RACK_PLAN
     * 3.2, owner D5); never with a lane passing along that level.
     */
    static int turns(Rack rack, Lane lane) {
        if (!tier(lane.option) || level(lane.option) != TIER) return 0;
        int out = 0;
        if ((lane.arms >> rack.top() & 1) != 0) out |= 1;
        if ((lane.arms >> rack.bottom() & 1) != 0) out |= 2;
        return out;
    }

    /** Whether a lane takes the upper level over the tier, where every tier line of its cell must pass under it. */
    private static boolean over(Lane lane) {
        return level(lane.option) == ABOVE;
    }

    /** Whether a lane takes the lower level under the tier, where every tier line of its cell must pass over it. */
    private static boolean under(Lane lane) {
        return level(lane.option) == BELOW;
    }

    /** Whether tier lane {@code tier} clears a lane at a crossing level beside it in one cell (true for any other pair). */
    private static boolean apart(Lane tier, Lane crossing) {
        if (!tier(tier.option) || tier == crossing) return true;
        return (!over(crossing) || clears(tier.diameter(), crossing.diameter())) && (!under(crossing) || clearsUnder(tier.diameter(), crossing.diameter()));
    }

    /**
     * Whether {@code lane} fits a cell beside {@code lanes}: it suits the cell; it takes no position another lane takes or
     * passes over flat, nor passes over one flat; it shares a level only with lanes turning the same way out of the tier
     * ({@link #turns}); and every tier line of the cell clears any line at a crossing level by the clearance: at the
     * upper level lines up to about 10" pass under, at the lower every line resting on the beam passes over (a line on a
     * lowered beam closes it). A tee's lanes keep to their legs ({@link #room}).
     */
    public static boolean fits(Rack rack, List<Lane> lanes, Lane lane) {
        if (!valid(rack, lane.option, lane.width, lane.arms)) return false;
        if (rack.grid()) {
            var proposed = envelope(rack, lane, CLEARANCE);
            for (var other : lanes) {
                if (other.option == lane.option) return false;
                for (var a : proposed)
                    for (var b : envelope(rack, other))
                        if (overlaps(a, b)) return false;
            }
            return true;
        }
        if (rack.tee()) return room(lanes, lane.option, lane.width);
        int own = own(lane), shadow = shadow(rack, lane), levels = levels(rack, lane), turns = turns(rack, lane);
        // A flat side arm passes over the stringer at the side: only a line resting on the beam clears it. A vertical cell
        // has no stringer: its side exits pass between its legs at mid-height.
        if (!rack.vertical() && flat(rack, lane) && bottom(lane.diameter()) < BEAM_TOP * S - EPS) return false;
        for (var other : lanes) {
            if ((own & (own(other) | shadow(rack, other))) != 0 || (shadow & own(other)) != 0) return false;
            if ((levels & (levels(rack, other) | turns(rack, other))) != 0 || (turns & levels(rack, other)) != 0) return false;
            if (!apart(other, lane) || !apart(lane, other)) return false;
        }
        return true;
    }

    /**
     * Whether a line of {@code outside} may take {@code option} beside {@code lanes} before its arms are known: its
     * positions free (a tier lane), or its level free and clear over the tier (a crossing).
     */
    public static boolean open(Rack rack, List<Lane> lanes, int option, int width, double outside) {
        if (!takes(rack, option, width)) return false;
        if (rack.grid()) return lanes.stream().noneMatch(lane -> lane.option == option);
        if (rack.tee()) return room(lanes, option, width);
        if (tier(option)) {
            int own = ((1 << width) - 1) << position(option);
            for (var other : lanes) {
                if ((own & (own(other) | shadow(rack, other))) != 0) return false;
                if (over(other) && !clears(outside, other.diameter()) || under(other) && !clearsUnder(outside, other.diameter())) return false;
            }
            return true;
        }
        int level = level(option) == ABOVE ? 1 : 2;
        for (var other : lanes) {
            if (((levels(rack, other) | turns(rack, other)) & level) != 0) return false;
            if (tier(other.option) && (level == 1 ? !clears(other.diameter(), outside) : !clearsUnder(other.diameter(), outside))) return false;
        }
        return true;
    }

    /** The faces a cell's lanes run through along its runs, a bit each: a straight cell's ends, a corner's end and side, a tee's run faces and its branch. */
    public static int runs(Rack rack) {
        if (rack.grid()) return 63;
        if (rack.tee()) return 1 << rack.front() | 1 << rack.left() | 1 << rack.right();
        if (rack.cornered()) return 1 << rack.end() | 1 << rack.side();
        return 1 << rack.front() | 1 << rack.back();
    }

    /** Whether a line in this cell may step through {@code face} along a run ({@link #runs}). */
    public static boolean along(Rack rack, int face) {
        return (runs(rack) >> face & 1) != 0;
    }

    /** The world axis (0 x, 1 y, 2 z) a straight cell's run lies along: its facing's, or y in a vertical cell. */
    public static int runAxis(Rack rack) {
        return LineGeometry.axis(rack.front());
    }

    // ---- aiming ----------------------------------------------------------------------------------------------------

    /**
     * A slot aimed on a rack's tier: the lane's option, the run face the line passes through to the rest of its route
     * (where it leaves the rack at a first click, or arrives at a second), the run face its lane ends open at, and whether
     * a line fits there beside the cell's lanes.
     */
    public record Aim(int option, int through, int open, boolean fits, boolean flexible) {
        public Aim(int option, int through, int open, boolean fits) {
            this(option, through, open, fits, false);
        }
    }

    /**
     * The slot a player aims at on a rack cell (owner 2026-10-26, "Aim on the tier"), {@code point} being where the
     * crosshair crosses the tier, cell-local. The run face nearest the point in plan (in a vertical cell, in its row's
     * plane: the lower or upper half) is where the line passes through to its route; of the tier lanes from that face to another run face (on along the run; a corner's bend; a tee's run or
     * turn), the free one whose centre line passes nearest the point in plan, for a line of {@code outside}; with none
     * free, the nearest that suits the cell, not fitting. Exits over, under or out of the side stay the route's. Null
     * where the cell takes no lane that wide.
     */
    public static @Nullable Aim aim(Rack rack, List<Lane> lanes, double outside, double[] point) {
        return aim(rack, lanes, outside, point, 0);
    }

    /** Grid bays can offer seam lanes only when their adjoining support is available. */
    public static @Nullable Aim aim(Rack rack, List<Lane> lanes, double outside, double[] point, int seams) {
        return aim(rack, lanes, outside, point, seams, List.of());
    }

    public static @Nullable Aim aim(Rack rack, List<Lane> lanes, double outside, double[] point, int seams, List<Lane> spanning) {
        int code = PipeSizes.code(outside), width = width(PipeSizes.outsideOf(code)), runs = runs(rack), through = -1;
        if (rack.grid()) return aimGrid(rack, lanes, code, width, point, seams, spanning);
        // In the run's plane (the plan of a horizontal cell, the row's plane of a vertical one), canonical u and w.
        var local = rack.local(point[0], point[1], point[2]);
        double most = -Double.MAX_VALUE;
        for (int face = 0; face < 6; face++) {
            if ((runs >> face & 1) == 0) continue;
            double toward = switch (rack.canonical(face)) {
                case FRONT -> local[2] - .5;
                case BACK -> .5 - local[2];
                case LEFT -> .5 - local[0];
                case RIGHT -> local[0] - .5;
                default -> -Double.MAX_VALUE;
            };
            if (toward > most + EPS) {
                most = toward;
                through = face;
            }
        }
        Aim best = null;
        double nearest = Double.MAX_VALUE;
        for (int option = 0; option < OPTIONS; option++) {
            if (!tier(option) || !rack.tee() && level(option) != TIER) continue;
            for (int open = 0; open < 6; open++) {
                int arms = 1 << through | 1 << open;
                if (open == through || (runs >> open & 1) == 0 || !valid(rack, option, width, arms)) continue;
                var lane = new Lane(option, width, arms, 0, code);
                boolean fits = open(rack, lanes, option, width, PipeSizes.outsideOf(code)) && fits(rack, lanes, lane);
                double distance = planDistance(rack, path(rack, lane), point);
                if (best == null || fits && !best.fits || fits == best.fits && distance < nearest - EPS) {
                    best = new Aim(option, through, open, fits);
                    nearest = distance;
                }
            }
        }
        return best;
    }

    /**
     * The distance in the run's plane from {@code point} to the centre line {@code path}: in plan (x and z) on a
     * horizontal rack, in the row's plane (across and up) in a vertical cell.
     */
    private static @Nullable Aim aimGrid(Rack rack, List<Lane> lanes, int code, int width, double[] point, int seams,
                                         List<Lane> spanning) {
        Aim best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int face = 2; face < 6; face++) {
            int axis = LineGeometry.axis(face);
            double fromFace = (face & 1) == 0 ? point[axis] : 1 - point[axis];
            for (int option = 0; option < OPTIONS; option++) {
                int seam = seamSide(option);
                if (seam >= 0 && (seams & 1 << seam) == 0) continue;
                if (seam < 0 && option != GRID_CENTRE && (option < POSITIONS ? axis != 2 : axis != 0)) continue;
                int arms = 3 << (face & ~1);
                if (!valid(rack, option, width, arms)) continue;
                var lane = new Lane(option, width, arms, 0, code);
                double distance = planDistance(rack, path(rack, lane), point) + fromFace;
                boolean fits = fits(rack, lanes, lane) && clearsSpanning(rack, lane, spanning);
                if (best == null || fits && !best.fits || fits == best.fits && distance < nearest) {
                    best = new Aim(option, face, face ^ 1, fits, true);
                    nearest = distance;
                }
            }
        }
        return best;
    }

    private static double planDistance(Rack rack, List<double[]> path, double[] point) {
        if (rack.vertical()) {
            var flat = new ArrayList<double[]>(path.size());
            for (var p : path) flat.add(inRow(rack, p));
            return planDistance(flat, inRow(rack, point));
        }
        return planDistance(path, point);
    }

    /** A vertical cell's point in its row's plane, as (across, 0, up), the plan {@link #planDistance(List, double[])} reads. */
    private static double[] inRow(Rack rack, double[] point) {
        var local = rack.local(point[0], point[1], point[2]);
        return new double[]{local[0], 0, local[2]};
    }

    /** The distance in plan (x and z) from {@code point} to the centre line {@code path}. */
    private static double planDistance(List<double[]> path, double[] point) {
        double best = Double.MAX_VALUE;
        for (int k = 0; k + 1 < path.size(); k++) {
            double[] a = path.get(k), b = path.get(k + 1);
            double dx = b[0] - a[0], dz = b[2] - a[2], length = dx * dx + dz * dz;
            double t = length < EPS ? 0 : Math.max(0, Math.min(1, ((point[0] - a[0]) * dx + (point[2] - a[2]) * dz) / length));
            double ex = a[0] + t * dx - point[0], ez = a[2] + t * dz - point[2];
            best = Math.min(best, Math.sqrt(ex * ex + ez * ez));
        }
        return best;
    }

    // ---- tees ------------------------------------------------------------------------------------------------------

    /** The faces a tee's lane of {@code option} runs between, a bit each: its run's two faces, or the branch and the side it turns to. */
    static int legFaces(Rack tee, int option) {
        return switch (level(option)) {
            case RUN -> 1 << tee.left() | 1 << tee.right();
            case TURN_LEFT -> 1 << tee.front() | 1 << tee.left();
            default -> 1 << tee.front() | 1 << tee.right();
        };
    }

    /**
     * The frame a tee's lane of {@code option} lies in, as a cell of its own (RACK_JUNCTION_PLAN J3: two corners back to
     * back, with the run behind them): the run, a straight cell facing the tee's left, its positions counted from the
     * tee's back; or the corner from the branch turning left or right, its positions those of the branch.
     */
    static Rack legRack(Rack tee, int option) {
        return switch (level(option)) {
            case RUN -> new Rack(tee.left(), STRAIGHT);
            case TURN_LEFT -> new Rack(tee.facing, FRONT_LEFT);
            default -> new Rack(tee.facing, FRONT_RIGHT);
        };
    }

    /** A lane and the frame it lies in: a tee's lane on its leg, at its position there; any other cell's as it is. */
    record Leg(Rack rack, Lane lane) {
    }

    static Leg leg(Rack rack, Lane lane) {
        if (!rack.tee()) return new Leg(rack, lane);
        return new Leg(legRack(rack, lane.option), new Lane(position(lane.option), lane.width, lane.arms, lane.joined, lane.outside));
    }

    /**
     * Whether a tee has room for a lane of {@code option}, {@code width} positions wide, beside {@code lanes}. A lane on
     * the run takes run positions; a turning lane takes branch positions and lands on the run positions nearest the
     * branch ({@link #landing}), where a left-turning and a right-turning lane may share a run position, one on each half.
     * No two lanes share a position; the left-turning lanes stay left of the right-turning ones, so their bends cannot
     * cross; and the run's lanes pass behind every turning lane's landing.
     */
    private static boolean room(List<Lane> lanes, int option, int width) {
        for (var other : lanes) if (!teeApart(option, width, other.option, other.width)) return false;
        return true;
    }

    private static boolean teeApart(int a, int wa, int b, int wb) {
        int la = level(a), lb = level(b), pa = position(a), pb = position(b);
        if ((la == RUN) != (lb == RUN)) return la == RUN ? pa + wa <= landing(b, wb) : pb + wb <= landing(a, wa);
        if (pa < pb + wb && pb < pa + wa) return false;
        if (la == lb) return true;
        return la == TURN_LEFT ? pa + wa <= pb : pb + wb <= pa;
    }

    /** The first run position a tee's turning lane lands on: a left-turning lane's positions mirror across the branch, a right-turning lane's keep their number. */
    static int landing(int option, int width) {
        return level(option) == TURN_LEFT ? POSITIONS - position(option) - width : position(option);
    }

    // ---- points ----------------------------------------------------------------------------------------------------

    /**
     * The canonical point (u, y, w) where a lane of {@code option} meets face {@code face} of a straight cell or a
     * corner, or null where the option has no arm there or the cell does not take it ({@link #takes(Rack, int, int)}).
     * {@code outside} sets a tier line's height.
     */
    private static double[] canonicalPoint(Rack rack, int option, int width, double outside, int face) {
        if (!takes(rack, option, width)) return null;
        int c = rack.canonical(face);
        double mid = .5;
        if (!tier(option)) return !side(c) ? null : new double[]{c == LEFT ? 0 : 1, (option == crossing(ABOVE) ? UPPER : LOWER) * S, mid};
        int level = level(option);
        double u = centre(position(option), width), h = tierHeight(rack, outside) * S;
        if (rack.cornered()) {
            if (face == rack.end()) return new double[]{u, h, c == BACK ? 0 : 1};
            if (face != rack.side()) return null;
            double d = c == RIGHT ? 1 - u : u;
            return new double[]{c == RIGHT ? 1 : 0, h, rack.canonical(rack.end()) == BACK ? d : 1 - d};
        }
        return switch (c) {
            case FRONT -> new double[]{u, h, 1};
            case BACK -> new double[]{u, h, 0};
            case TOP -> level == TIER ? new double[]{u, 1, mid} : null;
            case BOTTOM -> level == TIER ? new double[]{u, 0, mid} : null;
            default -> new double[]{c == LEFT ? 0 : 1, (level == TIER ? h : level == ABOVE ? UPPER * S : LOWER * S), mid};
        };
    }

    /**
     * Where a lane of {@code option} meets face {@code face}: its offsets from the face's centre in 1/32 m steps along
     * the face's in-plane axes, packed as ten bits as {@link LineGeometry.Key#offsets} packs them; -1 where it has no arm
     * there. Two lanes in cells side by side meet where their points on the shared face are equal.
     */
    public static int point(Rack rack, int option, int width, double outside, int face) {
        var world = worldPoint(rack, option, width, outside, face);
        if (world == null) return -1;
        int axis = LineGeometry.axis(face);
        int u = (int) Math.round((world[(axis + 1) % 3] - .5) / S), v = (int) Math.round((world[(axis + 2) % 3] - .5) / S);
        return (int) (LineGeometry.Key.offsets(0, u, v));
    }

    /** A straight lane on the selected shared side of the grid. */
    public static Lane seamLane(int side, double outside) {
        int option = switch (side) {
            case 2 -> SEAM_X;
            case 4 -> SEAM_Z;
            default -> throw new IllegalArgumentException("Invalid rack seam side " + side);
        };
        int code = PipeSizes.code(outside);
        return new Lane(option, width(PipeSizes.outsideOf(code)), gridSeamArms(option), 0, code);
    }

    /** A point's two offsets, unpacked: along the face's first and second in-plane axis. */
    public static int[] steps(int point) {
        int u = point & 31, v = point >> 5 & 31;
        return new int[]{u >= 16 ? u - 32 : u, v >= 16 ? v - 32 : v};
    }

    /** A lane's points on its arm faces, ten bits per face (as {@link LineGeometry.Key#offsets}): what its registration carries. */
    public static long points(Rack rack, Lane lane) {
        long out = 0;
        for (int face = 0; face < 6; face++)
            if ((lane.arms >> face & 1) != 0) out |= (long) point(rack, lane.option, lane.width, lane.diameter(), face) << 10 * face;
        return out;
    }

    /** A lane's point on face {@code face} in block coordinates. */
    public static double[] facePoint(Rack rack, Lane lane, int face) {
        return worldPoint(rack, lane.option, lane.width, lane.diameter(), face);
    }

    /** Where a lane of {@code option} meets face {@code face}, in block coordinates, or null where it has no arm there; a tee's lane meets it as its leg does. */
    private static double[] worldPoint(Rack rack, int option, int width, double outside, int face) {
        if (rack.grid()) return gridPoint(rack, option, width, outside, face);
        if (rack.tee())
            return takes(rack, option, width) && (legFaces(rack, option) >> face & 1) != 0 ? worldPoint(legRack(rack, option), position(option), width, outside, face) : null;
        var p = canonicalPoint(rack, option, width, outside, face);
        return p == null ? null : rack.world(p[0], p[1], p[2]);
    }

    private static int gridSeamArms(int option) {
        return option == SEAM_Z ? 3 << 2 : 3 << 4;
    }

    /** Keep a wide blind flange behind the end post and its footing, while joined ends still reach the face. */
    private static double gridEndInset(Lane lane, int face) {
        if (seamSide(lane.option) < 0 || (lane.joined & 1 << face) != 0) return 0;
        double postDepth = (Framing.COLUMN + Framing.GRID_FOOT_OVERHANG) * S;
        double flangeRadius = PipeSizes.lineFlange(lane.diameter()) / 2;
        return flangeRadius + CLEARANCE > 1 - SEAM_CENTRE - postDepth ? postDepth + CLEARANCE : 0;
    }

    private static double[] gridTip(Rack rack, Lane lane, int face) {
        var point = facePoint(rack, lane, face);
        point[LineGeometry.axis(face)] += (face & 1) == 0 ? gridEndInset(lane, face) : -gridEndInset(lane, face);
        return point;
    }

    private static @Nullable double[] gridPoint(Rack rack, int option, int width, double outside, int face) {
        if (!takes(rack, option, width)) return null;
        int seam = seamSide(option);
        int axis = LineGeometry.axis(face);
        double y = Math.min(16, Math.ceil(outside / (2 * S) - EPS) + 1) * S;
        double[] point = {.5, y, .5};
        if (seam >= 0) {
            if ((gridSeamArms(option) & 1 << face) == 0) return null;
            point[LineGeometry.axis(seam)] = SEAM_CENTRE;
            point[1] = .5;
        } else if (option != GRID_CENTRE) {
            int across = option < POSITIONS ? 0 : 2;
            if (axis != across) point[across] = centre(position(option), width);
        }
        point[axis] = face & 1;
        return point;
    }

    // ---- centre lines ----------------------------------------------------------------------------------------------

    /**
     * A lane's centre line in block coordinates, from its first arm's face point to its second's through its corners: a
     * straight line, a corner's two legs meeting at its corner point (it is drawn as a bend about the inner corner), a
     * turn at mid-block up, down or out flat, or a rise or drop to a crossing level at mid-block and out sideways; a
     * tee's lane as its leg lays it.
     */
    public static List<double[]> path(Rack rack, Lane lane) {
        if (rack.grid()) {
            int a = first(rack, lane), b = second(rack, lane);
            var start = facePoint(rack, lane, a);
            var end = facePoint(rack, lane, b);
            if ((a ^ 1) == b) return List.of(start, end);
            var elbow = start.clone();
            elbow[LineGeometry.axis(a)] = end[LineGeometry.axis(a)];
            return List.of(start, elbow, end);
        }
        if (rack.tee()) {
            var leg = leg(rack, lane);
            return path(leg.rack, leg.lane);
        }
        int a = first(rack, lane), b = second(rack, lane);
        var pa = canonicalPoint(rack, lane.option, lane.width, lane.diameter(), a);
        var pb = canonicalPoint(rack, lane.option, lane.width, lane.diameter(), b);
        var points = new ArrayList<double[]>();
        points.add(pa);
        int cb = rack.canonical(b);
        if (tier(lane.option) && rack.cornered()) points.add(new double[]{pa[0], pa[1], pb[2]});
        else if (tier(lane.option) && cb != FRONT && cb != BACK) {
            points.add(new double[]{pa[0], pa[1], .5});
            // A side arm over or under the tier rises or drops at mid-block first.
            if (side(cb) && level(lane.option) != TIER) points.add(new double[]{pa[0], pb[1], .5});
        }
        points.add(pb);
        var out = new ArrayList<double[]>(points.size());
        for (var p : points) out.add(rack.world(p[0], p[1], p[2]));
        return out;
    }

    /** One lane's polygons, cell-local, with no spool flanges: the laying tool's ghost draws a lane it would lay. */
    public static List<Polygon> lane(Rack rack, Lane lane) {
        return lane(rack, lane, false);
    }

    /** One lane's polygons, cell-local, its spool flanges where {@code spool} says ({@link #spool}): the rack draws each lane apart for its paints. */
    public static List<Polygon> lane(Rack rack, Lane lane, boolean spool) { return lane(rack,lane,spool,RenderDetail.NORMAL); }
    public static List<Polygon> lane(Rack rack, Lane lane, boolean spool,RenderDetail detail) {
        var m = new Mesh(detail);
        lane(m, rack, lane, spool);
        if (seamSide(lane.option) >= 0)
            return m.facets().stream().flatMap(facet -> Mesh.tiled(facet).stream()).toList();
        return m.cell(0, 0, 0);
    }

    /** The portion of an owner lane within a rack block, in that block's coordinates. */
    public static List<Polygon> laneSlice(Rack rack, Lane lane, boolean spool, RenderDetail detail, int offsetX, int offsetZ) {
        var mesh = new Mesh(detail);
        lane(mesh, rack, lane, spool);
        return mesh.cell(offsetX, 0, offsetZ);
    }

    /**
     * Whether {@code lane} carries a spool's flange pair in this cell, {@code along} blocks along its run in the world:
     * a lane joined straight through a straight cell, every {@link LineGeometry#SPOOL} blocks as a pipe is, staggered
     * three blocks a position (owner 2026-10-26: flanges "staggered, off steel"), so that lanes side by side never
     * flange in one block; where the pair finds no room clear of the cell's steel ({@link #spoolAt}), the line runs on
     * welded to the next. A tower's lines run welded through it: its guide stops stand where a spool's flanges would.
     */
    public static boolean spool(Rack rack, Lane lane, int along) {
        int arms = runs(rack);
        return !rack.junction() && !rack.vertical() && tier(lane.option) && level(lane.option) == TIER && lane.arms == arms && lane.joined == arms
                && Math.floorMod(along - 3 * position(lane.option), LineGeometry.SPOOL) == 0 && spoolAt(rack, lane) >= 0;
    }

    /** Visual flange stations in a grid lane. Spool position is measured from its first face. */
    public record GridFlanges(double spool, int blind) {
        public static final GridFlanges NONE = new GridFlanges(-1, 0);
    }

    public static boolean gridSpoolStation(Lane lane, int x, int y, int z) {
        if (lane.joined != lane.arms) return false;
        int along = switch (lane.arms) {
            case 3 << 4 -> x;
            case 3 << 2 -> z;
            case 3 -> y;
            default -> 1;
        };
        int stagger = lane.option < GRID_CENTRE ? 3 * position(lane.option) : 0;
        return Math.floorMod(along - stagger, LineGeometry.SPOOL) == 0;
    }

    /** The neighboring steel and lines a flange must clear, including diagonal braces. */
    public static List<double[]> flangeObstacles(Rack rack, List<Lane> lanes, List<Lane> spanning, int headroom,
                                                 @Nullable Lane own, @Nullable Lane span) {
        var result = new ArrayList<double[]>();
        for (var member : steelwork(rack, lanes, spanning, headroom).drawn) {
            // A brace's whole bounding box fills its triangular opening. Small swept boxes preserve that opening.
            int pieces = member.bar() ? 8 : 1;
            double pad = member.bar() ? member.width / Math.sqrt(2) : 0;
            for (int part = 0; part < pieces; part++) {
                var begin = lerp(member.a, member.b, (double) part / pieces);
                var end = lerp(member.a, member.b, (double) (part + 1) / pieces);
                result.add(new double[]{Math.min(begin[0], end[0]) - pad, Math.min(begin[1], end[1]) - pad,
                        Math.min(begin[2], end[2]) - pad, Math.max(begin[0], end[0]) + pad,
                        Math.max(begin[1], end[1]) + pad, Math.max(begin[2], end[2]) + pad});
            }
        }
        for (var lane : lanes) if (!lane.equals(own)) result.addAll(envelope(rack, lane));
        for (var lane : spanning) if (!lane.equals(span)) result.addAll(spanningEnvelope(rack, lane, 0));
        return result;
    }

    /** Find the usual spool station along the actual pipe axis, shifting within the bay to clear its support. */
    public static GridFlanges gridFlanges(Rack rack, Lane lane, int x, int y, int z, List<double[]> obstacles) {
        int a = first(rack, lane), b = second(rack, lane);
        var path = path(rack, lane);
        double od = lane.diameter(), radius = PipeSizes.lineFlange(od) / 2, reach = flangeReach(od);
        int blind = 0;
        for (int face : new int[]{a, b}) {
            if ((lane.joined & 1 << face) != 0) continue;
            var tip = gridTip(rack, lane, face);
            var inward = scale(LineGeometry.step(face), -reach);
            var centre = plus(tip, scale(inward, .5));
            if (flangeClears(centre, LineGeometry.axis(face), radius, reach / 2, obstacles)) blind |= 1 << face;
        }
        int axis = LineGeometry.axis(a);
        if (!gridSpoolStation(lane, x, y, z)) return new GridFlanges(-1, blind);

        double insetA = gridEndInset(lane, a), insetB = gridEndInset(lane, b);
        double min = insetA + reach, max = 1 - insetB - reach;
        if (insetA > 0 && (blind & 1 << a) != 0) min += reach + CLEARANCE;
        if (insetB > 0 && (blind & 1 << b) != 0) max -= reach + CLEARANCE;
        for (int step = 16; step >= 1 && step * S >= reach; step--) {
            double near = step * S, far = 1 - near;
            if (near >= min && near <= max && flangeClears(lerp(path.getFirst(), path.getLast(), near), axis, radius, reach, obstacles))
                return new GridFlanges(near, blind);
            if (near != far && far >= min && far <= max && flangeClears(lerp(path.getFirst(), path.getLast(), far), axis, radius, reach, obstacles))
                return new GridFlanges(far, blind);
        }
        return new GridFlanges(-1, blind);
    }

    private static boolean flangeClears(double[] centre, int axis, double radius, double reach, List<double[]> obstacles) {
        for (var obstacle : obstacles) {
            if (obstacle[axis] >= centre[axis] + reach - EPS || obstacle[axis + 3] <= centre[axis] - reach + EPS) continue;
            double distance = 0;
            for (int radial = 0; radial < 3; radial++) {
                if (radial == axis) continue;
                double gap = Math.max(0, Math.max(obstacle[radial] - centre[radial], centre[radial] - obstacle[radial + 3]));
                distance += gap * gap;
            }
            // A horizontal flange may sit flush on the supporting floor. Keep clearance to obstacles above it.
            boolean floor = axis != 1 && obstacle[1] < 0 && Math.abs(obstacle[4]) <= EPS;
            double required = floor ? radius : radius + CLEARANCE;
            if (distance + EPS < required * required) return false;
        }
        return true;
    }

    /** The normal paired and blind flanges, owned by the lane even when the disc extends past its lower bay. */
    public static List<Polygon> gridFlangePolygons(Rack rack, Lane lane, GridFlanges flanges, RenderDetail detail) {
        if (flanges.equals(GridFlanges.NONE)) return List.of();
        var mesh = new Mesh(detail);
        int a = first(rack, lane), b = second(rack, lane);
        var path = path(rack, lane);
        double od = lane.diameter();
        int sides = PipeSizes.sides(od);
        if (flanges.spool >= 0) {
            var middle = lerp(path.getFirst(), path.getLast(), flanges.spool);
            LineGeometry.spoolPair(mesh, new Frame(middle, LineGeometry.step(b), LineGeometry.ref(b)), od, sides);
        }
        for (int face : new int[]{a, b}) {
            if ((flanges.blind & 1 << face) == 0) continue;
            var tip = gridTip(rack, lane, face);
            // Keep the existing bare pipe's end disc beneath the flange face, including the slice drawn by the other bay.
            var origin = plus(tip, scale(LineGeometry.step(face), -.5 + 1e-4));
            LineGeometry.arm(mesh, origin, face, .5 - PipeSizes.flangeThickness(od), od,
                    LineGeometry.End.flanged(od, false), LineGeometry.ref(face), sides, false);
        }
        return LineGeometry.overhanging(mesh).stream().filter(polygon -> polygon.material() != Material.PIPE).toList();
    }

    /**
     * One lane: a straight pipe; a corner's bend about the inner corner, so the bends of a corner nest and keep their
     * order; or the bends of a turn at mid-block, as a transition pipe draws them. A tee's lane is drawn on its leg. A
     * lane is welded where a line next door continues it; where nothing does it ends in a blind flange, as a pipe does
     * (owner 2026-10-26: "Pipe on rack should have their flange rendered normally"), set in off the steel the cell draws
     * at that face ({@link #setback}); a corner's bend is capped there instead. A spool's flange pair stands where
     * {@link #spoolAt} finds it clear of the steel.
     */
    static void lane(Mesh m, Rack rack, Lane lane, boolean spool) {
        var leg = leg(rack, lane);
        var on = leg.rack;
        var drawn = leg.lane;
        double od = lane.diameter(), r = od / 2;
        int sides = PipeSizes.sides(od);
        int a = first(on, drawn), b = second(on, drawn);
        var path = new ArrayList<>(path(on, drawn));
        boolean openA = (drawn.joined >> a & 1) == 0, openB = (drawn.joined >> b & 1) == 0;
        if (rack.grid()) {
            var capA = new LineGeometry.End(od, false, 0, 0, !openA);
            var capB = new LineGeometry.End(od, false, 0, 0, !openB);
            if (path.size() == 2) {
                var centre = lerp(path.getFirst(), path.getLast(), .5);
                double insetA = gridEndInset(drawn, a), insetB = gridEndInset(drawn, b);
                LineGeometry.arm(m, plus(centre, scale(LineGeometry.step(a), -insetA)), a, insetA, od, capA, LineGeometry.ref(a), sides, false);
                LineGeometry.arm(m, plus(centre, scale(LineGeometry.step(b), -insetB)), b, insetB, od, capB, LineGeometry.ref(b), sides, false);
            } else {
                LineGeometry.line(m, LineGeometry.fitted(path, capA, capB, od, BEND), a, b, od, sides);
            }
            return;
        }
        double sa = openA ? setback(rack, od, a, path.getFirst()) : 0, sb = openB ? setback(rack, od, b, path.getLast()) : 0;
        var ea = end(openA, sa, od);
        var eb = end(openB, sb, od);
        sa = Math.max(0, sa);
        sb = Math.max(0, sb);
        double[] da = LineGeometry.step(a), db = LineGeometry.step(b);
        if (path.size() == 2) {
            // Each arm from where the pipe starts, measured from its face: the middle, or either side of the spool pair.
            double startA = .5, startB = .5;
            double at = spool ? spoolAt(rack, lane) : -1;
            if (at >= 0) {
                double fromA = a == (rack.rising() ? rack.back() : rack.front()) ? at : 1 - at;
                double reach = LineGeometry.spoolPair(m, new Frame(lerp(path.get(0), path.get(1), fromA), db, LineGeometry.ref(b)), od, sides);
                startA = fromA - reach;
                startB = 1 - fromA - reach;
            }
            LineGeometry.arm(m, plus(path.get(0), scale(da, -.5 - sa)), a, .5 + sa - startA, od, ea, LineGeometry.ref(a), sides, false);
            LineGeometry.arm(m, plus(path.get(1), scale(db, -.5 - sb)), b, .5 + sb - startB, od, eb, LineGeometry.ref(b), sides, false);
            return;
        }
        if (tier(drawn.option) && on.cornered()) {
            // Radius: the lane's distance from the inner corner, the same on both legs. Its bend meets both faces square,
            // so an open end cannot stand in off the junction's face beams: it is capped there. A flange set in would
            // tilt into the beam, and a tighter bend would close on the next lane out (6": 4.7/32 m apart, 6/32 m needed).
            var corner = path.get(1);
            double bend = Math.abs(dot(sub(path.get(0), corner), da));
            var origin = plus(corner, scale(plus(da, db), bend));
            var f = new Frame(origin, cross(db, da), neg(db));
            m.torus(f, bend, r, 0, Math.PI / 2, Math.max(3, (int) Math.ceil(Math.PI / 2 * bend / .08)), sides, Material.PIPE);
            if (openA) m.annulus(new Frame(corner, da, neg(db)), 0, r, bend, sides, 1, Material.PIPE);
            if (openB) m.annulus(new Frame(corner, db, neg(da)), 0, r, bend, sides, 1, Material.PIPE);
            return;
        }
        if (sa > 0) path.set(0, plus(path.getFirst(), scale(da, -sa)));
        if (sb > 0) path.set(path.size() - 1, plus(path.getLast(), scale(db, -sb)));
        LineGeometry.line(m, LineGeometry.fitted(path, ea, eb, od, BEND), a, b, od, sides);
    }

    /** A plate box at least this deep along a line runs beside it (a side channel), rather than across it. */
    private static final double ACROSS = 8 * S;
    /** Points a brace is checked at, along its length. */
    private static final int BAR_SAMPLES = 64;

    /** How far a flange's plate and the nuts behind it reach along its line from the plate's face, for a line of outside {@code od}. */
    private static double flangeReach(double od) {
        return PipeSizes.flangeThickness(od) + Math.max(1.2 * PipeSizes.boltDiameter(od), Mesh.MIN_NUT);
    }

    /**
     * How far in from face {@code face} an open end's blind flange stands, a line of outside {@code od} meeting the face
     * at {@code point}: its plate and the nuts behind it clear by {@link #CLEARANCE} of the steel the cell draws (a
     * bent's columns and beam, a light frame, a junction's beams) wherever its flange would meet it, stepping in past
     * each member it would reach (a column's outer flange, then its inner one); 0 where none is in the way. -1 where it
     * would stand past the middle of the cell, off its own half of the lane (a line of 21" or more in a stacked rack,
     * whose flange meets the side brace where it runs high): that end is capped at the face.
     */
    static double setback(Rack rack, double od, int face, double[] point) {
        double reach = flangeReach(od), x = clearOf(rack, face, point, PipeSizes.flange(od) / 2, 0, reach, 0);
        return x + reach <= .5 + EPS ? x : -1;
    }

    /** A lane's end: welded where a line next door goes on; else a blind flange where one stands clear ({@link #setback}), or a cap. */
    private static LineGeometry.End end(boolean open, double setback, double od) {
        return !open ? new LineGeometry.End(od, false, 0, 0, true) : setback >= 0 ? LineGeometry.End.flanged(od, false) : new LineGeometry.End(od, false, 0, 0, false);
    }

    /**
     * Where a spool's flange pair stands on a straight lane that carries one ({@link #spool}), as its distance in from
     * the face the cell's side braces leave low: the nearest place to that face where both plates and their nuts clear
     * the steel, as an open end's blind flange does; -1 where none does in the cell (a 26" or 28" line in a stacked
     * rack, whose flanges reach the side braces everywhere past a bent). Low there, the braces pass under the flanges.
     */
    static double spoolAt(Rack rack, Lane lane) {
        double od = lane.diameter(), reach = flangeReach(od);
        int low = rack.rising() ? rack.back() : rack.front();
        double[] point = low == first(rack, lane) ? path(rack, lane).getFirst() : path(rack, lane).getLast();
        double x = clearOf(rack, low, point, PipeSizes.flange(od) / 2, reach, reach, reach);
        return x + reach <= 1 + EPS ? x : -1;
    }

    /**
     * The least depth {@code x} in from face {@code face}, from {@code start} on, at which a disc of {@code radius} round
     * the line through {@code point} normal to the face, filling depths {@code [x - back, x + front]}, clears by
     * {@link #CLEARANCE} every member of the cell's steel that comes within {@code radius} of the line. Each member in
     * the way pushes the disc on past it.
     */
    private static double clearOf(Rack rack, int face, double[] point, double radius, double back, double front, double start) {
        int k = LineGeometry.axis(face);
        boolean high = (face & 1) != 0;
        var spans = new ArrayList<double[]>();
        for (var member : steelwork(rack, List.of()).drawn) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            if (member.bar()) {
                // A brace only over the stretch of it that comes that near; a square bar reaches its half diagonal.
                double grow = member.width / Math.sqrt(2), pad = Math.abs(member.b[k] - member.a[k]) / BAR_SAMPLES / 2;
                for (int n = 0; n <= BAR_SAMPLES; n++) {
                    double[] q = lerp(member.a, member.b, n / (double) BAR_SAMPLES);
                    if (inPlane(q, q, k, point) >= radius + grow) continue;
                    lo = Math.min(lo, q[k] - grow - pad);
                    hi = Math.max(hi, q[k] + grow + pad);
                }
            } else if (inPlane(member.a, member.b, k, point) < radius && Math.abs(member.b[k] - member.a[k]) <= ACROSS) {
                lo = Math.min(member.a[k], member.b[k]);
                hi = Math.max(member.a[k], member.b[k]);
            }
            if (lo <= hi) spans.add(high ? new double[]{1 - hi, 1 - lo} : new double[]{lo, hi});
        }
        double x = start;
        for (boolean moved = true; moved; ) {
            moved = false;
            for (var span : spans)
                if (span[0] < x + front + CLEARANCE - EPS && span[1] + CLEARANCE > x - back + EPS) {
                    x = span[1] + CLEARANCE + back;
                    moved = true;
                }
        }
        return x;
    }

    /** The distance from {@code point} to the box spanned by {@code a} and {@code b}, in the plane square to axis {@code k}. */
    private static double inPlane(double[] a, double[] b, int k, double[] point) {
        double gap = 0;
        for (int i = 0; i < 3; i++) {
            if (i == k) continue;
            double d = Math.max(0, Math.max(Math.min(a[i], b[i]) - point[i], point[i] - Math.max(a[i], b[i])));
            gap += d * d;
        }
        return Math.sqrt(gap);
    }

    /**
     * The boxes a lane fills, cell-local {lo x, lo y, lo z, hi x, hi y, hi z}, one per leg of its centre line (a corner's
     * legs meet at its corner point): its shape for collision and for picking the lane a player aims at.
     */
    public static List<double[]> boxes(Rack rack, Lane lane) {
        if (rack.grid()) {
            var clipped = new ArrayList<double[]>();
            for (var box : drawnEnvelope(rack, lane)) {
                for (int axis = 0; axis < 3; axis++) {
                    box[axis] = Math.max(0, box[axis]);
                    box[axis + 3] = Math.min(1, box[axis + 3]);
                }
                clipped.add(box);
            }
            return clipped;
        }
        double r = lane.diameter() / 2;
        var path = path(rack, lane);
        var out = new ArrayList<double[]>();
        for (int k = 0; k + 1 < path.size(); k++) {
            double[] p = path.get(k), q = path.get(k + 1), box = new double[6];
            for (int i = 0; i < 3; i++) {
                box[i] = Math.max(0, Math.min(p[i], q[i]) - r);
                box[i + 3] = Math.min(1, Math.max(p[i], q[i]) + r);
            }
            out.add(box);
        }
        return out;
    }

    /** Swept body bounds before slicing at the boundary of each supporting cell. */
    public static List<double[]> envelope(Rack rack, Lane lane) {
        return envelope(rack, lane, 0);
    }

    /** The sweep of a built lane, with its wide blind ends cut back to their visible caps. */
    public static List<double[]> drawnEnvelope(Rack rack, Lane lane) {
        return drawnEnvelope(rack, lane, 0);
    }

    private static List<double[]> drawnEnvelope(Rack rack, Lane lane, double clearance) {
        var boxes = envelope(rack, lane, clearance);
        if (!rack.grid() || seamSide(lane.option) < 0) return boxes;
        int face = first(rack, lane) & ~1;
        int axis = LineGeometry.axis(face);
        var box = boxes.getFirst();
        box[axis] += gridEndInset(lane, face);
        box[axis + 3] -= gridEndInset(lane, face ^ 1);
        return boxes;
    }

    /** A lower bay may carry another line beside the part of a seam pipe crossing into it. */
    public static boolean clearsSpanning(Rack rack, Lane lane, List<Lane> spanning) {
        if (spanning.isEmpty()) return true;
        var proposed = envelope(rack, lane, CLEARANCE);
        for (var other : spanning)
            if (intersects(proposed, spanningEnvelope(rack, other, 0))) return false;
        return true;
    }

    /** Clearance of a proposed seam against the companion bay's own pipes and existing shared pipes. */
    public static boolean clearsCompanion(Rack rack, Lane seam, List<Lane> own, List<Lane> spanning) {
        if (own.isEmpty() && spanning.isEmpty()) return true;
        var proposed = spanningEnvelope(rack, seam, CLEARANCE);
        for (var other : own)
            if (intersects(proposed, envelope(rack, other))) return false;
        for (var other : spanning)
            if (intersects(proposed, spanningEnvelope(rack, other, 0))) return false;
        return true;
    }

    private static boolean intersects(List<double[]> a, List<double[]> b) {
        for (var first : a)
            for (var second : b)
                if (overlaps(first, second)) return true;
        return false;
    }

    private static List<double[]> spanningEnvelope(Rack rack, Lane lane, double clearance) {
        var step = LineGeometry.STEPS[seamSide(lane.option)];
        var bounds = envelope(rack, lane, clearance);
        for (var box : bounds) {
            for (int axis = 0; axis < 3; axis++) {
                box[axis] -= step[axis];
                box[axis + 3] -= step[axis];
            }
        }
        return bounds;
    }

    private static List<double[]> envelope(Rack rack, Lane lane, double clearance) {
        var points = path(rack, lane);
        double radius = lane.diameter() / 2 + clearance;
        var boxes = new ArrayList<double[]>();
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            var box = new double[6];
            for (int axis = 0; axis < 3; axis++) {
                boolean longitudinal = Math.abs(a[axis] - b[axis]) > EPS;
                double padding = longitudinal && points.size() == 2 ? 0 : radius;
                box[axis] = Math.min(a[axis], b[axis]) - padding;
                box[axis + 3] = Math.max(a[axis], b[axis]) + padding;
                // The endpoint is always on one of this cell's faces.
                if (points.size() > 2) {
                    box[axis] = Math.max(0, box[axis]);
                    box[axis + 3] = Math.min(1, box[axis + 3]);
                }
            }
            boxes.add(box);
        }
        return boxes;
    }

    private static boolean overlaps(double[] a, double[] b) {
        for (int axis = 0; axis < 3; axis++)
            if (a[axis + 3] <= b[axis] + EPS || b[axis + 3] <= a[axis] + EPS) return false;
        return true;
    }

    /** The lane a click hits and the arm the leg it hits leads to, by index in a rack's lane list and face; {@link #NONE} off every lane. */
    public record Pick(int lane, int face) {
    }

    public static final Pick NONE = new Pick(-1, -1);
    /** How far outside a leg box a hit point may lie and still pick it: a hit lands on the box's surface, give or take rounding. */
    public static final double PICK_TOLERANCE = 1e-3;

    /**
     * The lane a click at cell-local point {@code (x, y, z)} hits: the one with a leg box nearest the point, within
     * {@link #PICK_TOLERANCE}. Its first leg leads to its first arm, every later leg to its second.
     */
    public static Pick pick(Rack rack, List<Lane> lanes, double x, double y, double z) {
        var best = NONE;
        double nearest = PICK_TOLERANCE;
        for (int i = 0; i < lanes.size(); i++) {
            var boxes = boxes(rack, lanes.get(i));
            for (int k = 0; k < boxes.size(); k++) {
                var b = boxes.get(k);
                double outside = Math.max(Math.max(Math.max(b[0] - x, x - b[3]), Math.max(b[1] - y, y - b[4])), Math.max(b[2] - z, z - b[5]));
                if (outside <= nearest) {
                    nearest = outside;
                    best = new Pick(i, k == 0 ? first(rack, lanes.get(i)) : second(rack, lanes.get(i)));
                }
            }
        }
        return best;
    }

    // ---- steel -----------------------------------------------------------------------------------------------------

    /** A drawn member, block-local: a box from its low corner {@code a} to its high corner {@code b}, or a square bar {@code width} wide between them. */
    record Member(double[] a, double[] b, double width, Material material) {
        boolean bar() {
            return width > 0;
        }
    }

    /** A cell's steel: the members drawn, and the boxes {lo x, lo y, lo z, hi x, hi y, hi z} a player collides with and aims at (braces are drawn only). */
    record Steelwork(List<Member> drawn, List<double[]> solid) {
    }

    private static final double[] UP_AXIS = {0, 1, 0};

    /** The frame's polygons, cell-local; {@code lanes} leave out the braces a lane passes through. */
    public static List<Polygon> polygons(Rack rack, List<Lane> lanes) {
        return polygons(rack, lanes, List.of());
    }

    /** A spanning lane is supplied in its owner's coordinates, so both frame pieces clear the same pipe. */
    public static List<Polygon> polygons(Rack rack, List<Lane> lanes, List<Lane> spanning) {
        return polygons(rack, lanes, spanning, 0);
    }

    /** Headroom bits point from each reserved upper bay to the other half of its opening. */
    public static List<Polygon> polygons(Rack rack, List<Lane> lanes, List<Lane> spanning, int headroom) {
        var m = new Mesh();
        for (var member : steelwork(rack, lanes, spanning, headroom).drawn)
            if (member.bar()) m.bar(member.a, member.b, member.width, UP_AXIS, member.material);
            else m.box(member.a, member.b, ALL_FACES, member.material);
        return m.cell(0, 0, 0);
    }

    /**
     * What a rack placement's preview draws, cell-local (VERTICAL_RACK_PLAN 3.4, owner D4): the frame the rack would stand
     * with, the bars of its row's positions 1 to 3, and the marks: position 0's bar and an arrow along its facing.
     */
    public record Preview(List<Polygon> frame, List<Polygon> row, List<Polygon> marks) {
    }

    /**
     * The preview of {@code rack} (its frame with its steel bits): its steel; a thin bar along the run at each position,
     * lying on the beam of a horizontal cell, on the row's plane of a vertical one; position 0's bar and an arrow along the
     * facing among the marks, so that the player sees the form, the row and the facing before the click.
     */
    public static Preview preview(Rack rack) {
        if (rack.grid()) return new Preview(polygons(rack, List.of()), List.of(), List.of());
        var row = new Mesh();
        var marks = new Mesh();
        double y0 = rack.vertical() ? 15.5 : BEAM_TOP, y1 = y0 + 1;
        for (int p = 0; p < POSITIONS; p++) {
            double u = centre(p, 1) / S;
            var b = box(rack, u - .5, u + .5, y0, y1, 1, 31);
            (p == 0 ? marks : row).box(new double[]{b[0], b[1], b[2]}, new double[]{b[3], b[4], b[5]}, ALL_FACES, Material.STEELWORK);
        }
        // The arrow: along the run over the tier of a horizontal cell, along the facing at mid-height in a vertical one.
        double[] tail, tip, barbLeft, barbRight;
        if (rack.vertical()) {
            tail = new double[]{16, 4, 16.5};
            tip = new double[]{16, 28, 16.5};
            barbLeft = new double[]{12, 22, 16.5};
            barbRight = new double[]{20, 22, 16.5};
        } else {
            tail = new double[]{16, BEAM_TOP + 3.5, 6};
            tip = new double[]{16, BEAM_TOP + 3.5, 28};
            barbLeft = new double[]{12, BEAM_TOP + 3.5, 22};
            barbRight = new double[]{20, BEAM_TOP + 3.5, 22};
        }
        for (var from : new double[][]{tail, barbLeft, barbRight})
            marks.bar(rack.world(from[0] * S, from[1] * S, from[2] * S), rack.world(tip[0] * S, tip[1] * S, tip[2] * S), S, UP_AXIS, Material.STEELWORK);
        return new Preview(polygons(rack, List.of()), row.cell(0, 0, 0), marks.cell(0, 0, 0));
    }

    /** The boxes of a cell's steel a player collides with and aims at, block-local {lo x, lo y, lo z, hi x, hi y, hi z}. */
    public static List<double[]> members(Rack rack) {
        return members(rack, List.of(), List.of());
    }

    public static List<double[]> members(Rack rack, List<Lane> lanes, List<Lane> spanning) {
        return members(rack, lanes, spanning, 0);
    }

    public static List<double[]> members(Rack rack, List<Lane> lanes, List<Lane> spanning, int headroom) {
        return steelwork(rack, lanes, spanning, headroom).solid;
    }

    /**
     * A cell's steel (RACK_FRAME_PLAN parts F-h to F-plan at the sturdy sizes of section 3a; owner 2026-10-26), in 1/32 m.
     * A straight cell: at a bent, H columns 3.75/32 across on its outer sides (and a middle one where a rack beside it
     * joins on the right), an I beam 4/32 deep under the lines, knee braces, and under each column on the ground a
     * concrete pedestal and a base plate; a bent shared by two cells is half in each, 2/32 deep, a whole one 4/32. At the
     * cell's low face, where it has no bent, a light frame: posts on the outer sides and an angle under the lines. Along
     * each outer side a channel at the beam; in each outer side panel a diagonal and under the tier a plan brace,
     * alternating by block, each left out where a lane passes through it. A junction: H columns at its outer corners only
     * (a corner's three, a tee's two at its back), so that none stands inside a bend, and the straight racks next to it
     * hold its inner corners with their bents; an I beam under the lines on every face; pedestals on the ground. Steel over
     * the beam's top keeps within 3.75/32 of the sides, clear of every tier line; columns run to the beam, or on up to the
     * top under a stacked rack.
     */
    static Steelwork steelwork(Rack rack, List<Lane> lanes) {
        return steelwork(rack, lanes, List.of(), 0);
    }

    private static Steelwork steelwork(Rack rack, List<Lane> lanes, List<Lane> spanning, int headroom) {
        var frame = new Framing(rack);
        if (rack.grid()) frame.grid(lanes, spanning, headroom);
        else if (rack.vertical()) frame.tower(lanes);
        else if (rack.junction()) frame.junction();
        else frame.straight(lanes);
        return new Steelwork(List.copyOf(frame.drawn), List.copyOf(frame.solid));
    }

    /** Builds a cell's steel in canonical 1/32 m. */
    private static final class Framing {
        /** A column across the run, a flange's thickness; a pedestal's width and height, and its base plate's thickness. */
        static final double COLUMN = 3.75, FLANGE = .9, FOOT = 5.5, PEDESTAL = 4, PLATE = .6;
        private final Rack rack;
        private final List<Member> drawn = new ArrayList<>();
        private final List<double[]> solid = new ArrayList<>();
        private record WideOpening(int axis, double[] box) {}
        private record WideFlange(int axis, double[] box, double[] centre, double radius) {}

        private final List<WideOpening> wideOpenings = new ArrayList<>();
        private final List<WideFlange> wideFlanges = new ArrayList<>();
        private final double beam, top, bottom, base;
        private final boolean feet;

        Framing(Rack rack) {
            this.rack = rack;
            beam = rack.beam;
            top = rack.stacked() ? 32 : beam;
            bottom = Math.max(0, beam - 4);
            // A lowered beam (under a 24" to 28" line) lies at the ground: its columns stand on the ground, without pedestals.
            feet = rack.grounded() && bottom >= PEDESTAL + PLATE;
            base = feet ? PEDESTAL + PLATE : 0;
        }

        private static final double GRID_FLANGE = 3.75, GRID_DEPTH = 5.5, GRID_TOP = 32, GRID_WEB_HALF = .48;
        private static final double GRID_FOOT_OVERHANG = .6;
        private static final double SLEEPER_HEIGHT = .25;
        private static final double GRID_GIRDER_BOTTOM = GRID_TOP - GRID_DEPTH;

        /** Posts, perimeter girders, and transverse bents leave the centre of the bay open. */
        void grid(List<Lane> lanes, List<Lane> spanning, int headroom) {
            var clearance = new ArrayList<double[]>();
            for (var lane : lanes) {
                if (seamSide(lane.option) >= 0) wideOpening(lane, false);
                else clearance.addAll(envelope(rack, lane, CLEARANCE));
            }
            for (var lane : spanning) wideOpening(lane, true);
            for (var opening : wideOpenings) clearance.add(opening.box());

            // The roof of the upper bay is the header of the opening. The tier line halfway up stays open.
            for (int remaining = headroom; remaining != 0; remaining &= remaining - 1)
                clearance.add(portalOpening(Integer.numberOfTrailingZeros(remaining), 0, GRID_GIRDER_BOTTOM * S));

            boolean front = !rack.gridJoined(rack.front()), back = !rack.gridJoined(rack.back());
            boolean left = !rack.gridJoined(rack.left()), right = !rack.gridJoined(rack.right());
            boolean westBent = rack.gridBent(rack.left()), eastBent = rack.gridBent(rack.right());
            boolean southBent = rack.gridBent(rack.back()), northBent = rack.gridBent(rack.front());
            double cap = rack.gridJoined(1) ? 32 : GRID_TOP;
            boolean grounded = !rack.gridJoined(0);

            int cornerPosts = 0;
            for (int corner = 0; corner < 4; corner++) {
                boolean east = (corner & 1) != 0, north = (corner & 2) != 0;
                if (rack.reentrant(east, north) != REENTRANT_POST) continue;
                double postU = east ? 32 - COLUMN / 2 : COLUMN / 2;
                double postW = north ? 32 - COLUMN / 2 : COLUMN / 2;
                if (gridPost(postU, postW, cap, grounded, clearance)) cornerPosts |= 1 << corner;
            }

            if (back) gridPanel(true, false, left, right, westBent, eastBent, cap, grounded, clearance);
            if (front) gridPanel(true, true, left, right, westBent, eastBent, cap, grounded, clearance);
            if (left) gridPanel(false, false, back, front, southBent, northBent, cap, grounded, clearance);
            if (right) gridPanel(false, true, back, front, southBent, northBent, cap, grounded, clearance);

            if (rack.gridJoined(1)) transferFrame(left, right, back, front, grounded, clearance);
            gridSleepers(lanes, spanning, clearance);

            double u = westBent ? 0 : 32, w = southBent ? 0 : 32;
            boolean interior = (rack.steel & GRID_INTERIOR_POST) != 0 && gridPost(u, w, cap, grounded, clearance);
            int xAlignment = rack.bentAlignment(0), zAlignment = rack.bentAlignment(2);
            if ((westBent || eastBent) && xAlignment != BENT_IN_NEIGHBOUR) {
                int side = eastBent ? 1 : 0;
                double start = back || (cornerPosts & 1 << side) != 0 ? GRID_FLANGE : interior && southBent ? COLUMN / 2 : 0;
                double end = front || (cornerPosts & 1 << (side + 2)) != 0 ? 32 - GRID_FLANGE : interior && northBent ? 32 - COLUMN / 2 : 32;
                double rail = xAlignment == BENT_ALONG_PERIMETER ? (westBent ? COLUMN / 2 : 32 - COLUMN / 2) : u;
                gridGirder(false, start, end, rail, clearance);
            }
            if ((southBent || northBent) && zAlignment != BENT_IN_NEIGHBOUR) {
                int side = northBent ? 2 : 0;
                double start = left || (cornerPosts & 1 << side) != 0 ? GRID_FLANGE : westBent ? GRID_FLANGE / 2 : 0;
                double end = right || (cornerPosts & 1 << (side + 1)) != 0 ? 32 - GRID_FLANGE : eastBent ? 32 - GRID_FLANGE / 2 : 32;
                double rail = zAlignment == BENT_ALONG_PERIMETER ? (southBent ? COLUMN / 2 : 32 - COLUMN / 2) : w;
                gridGirder(true, start, end, rail, clearance);
            }
        }

        /** Clear the wide pipe and its end flanges from both halves of the lower frame. */
        private void wideOpening(Lane lane, boolean companion) {
            int runAxis = LineGeometry.axis(Integer.numberOfTrailingZeros(lane.arms));
            int seam = seamSide(lane.option);
            int pairedSide = companion ? seam ^ 1 : seam;
            // A stacked opening is clear across both bays at the intermediate tier, including a partly built upper tier.
            if (rack.gridJoined(1) || rack.upperNeighbour(pairedSide))
                wideOpenings.add(new WideOpening(runAxis, portalOpening(pairedSide, .125, 1)));
            var shift = LineGeometry.step(seam);
            for (var box : drawnEnvelope(rack, lane, CLEARANCE)) {
                if (companion) for (int axis = 0; axis < 3; axis++) {
                    box[axis] -= shift[axis];
                    box[axis + 3] -= shift[axis];
                }
                wideOpenings.add(new WideOpening(runAxis, box));
            }
            double radius = PipeSizes.lineFlange(lane.diameter()) / 2;
            double length = flangeReach(lane.diameter()) + CLEARANCE;
            for (int ends = lane.arms & ~lane.joined; ends != 0; ends &= ends - 1) {
                int face = Integer.numberOfTrailingZeros(ends);
                int axial = LineGeometry.axis(face);
                var point = gridTip(rack, lane, face);
                var bounds = new double[6];
                for (int axis = 0; axis < 3; axis++) {
                    double at = point[axis] - (companion ? shift[axis] : 0);
                    bounds[axis] = axis != axial ? at - radius - CLEARANCE : at - ((face & 1) == 1 ? length : 0);
                    bounds[axis + 3] = axis != axial ? at + radius + CLEARANCE : at + ((face & 1) == 0 ? length : 0);
                    point[axis] = at;
                }
                wideOpenings.add(new WideOpening(runAxis, bounds));
                wideFlanges.add(new WideFlange(axial, bounds, point, radius));
            }
        }

        /** Leaves only the outside jamb strip beside the reserved space on this half of a two-wide opening. */
        private static double[] portalOpening(int towardCompanion, double y0, double y1) {
            var bounds = new double[]{0, y0, 0, 1, y1, 1};
            int axis = LineGeometry.axis(towardCompanion);
            double jamb = COLUMN * S;
            if ((towardCompanion & 1) == 0) bounds[axis + 3] = 1 - jamb;
            else bounds[axis] = jamb;
            return bounds;
        }

        private void transferFrame(boolean left, boolean right, boolean back, boolean front,
                                   boolean grounded, List<double[]> clearance) {
            boolean upperLeft = rack.upperEdge(rack.left()), upperRight = rack.upperEdge(rack.right());
            boolean upperFront = rack.upperEdge(rack.front()), upperBack = rack.upperEdge(rack.back());
            double near = COLUMN / 2, far = 32 - near;
            boolean westBent = rack.gridBent(rack.left()), eastBent = rack.gridBent(rack.right());
            boolean southBent = rack.gridBent(rack.back()), northBent = rack.gridBent(rack.front());
            if (upperLeft && upperBack && !(left && (back || southBent) || back && westBent))
                gridPost(near, near, 32, grounded, clearance);
            if (upperLeft && upperFront && !(left && (front || northBent) || front && westBent))
                gridPost(near, far, 32, grounded, clearance);
            if (upperRight && upperBack && !(right && (back || southBent) || back && eastBent))
                gridPost(far, near, 32, grounded, clearance);
            if (upperRight && upperFront && !(right && (front || northBent) || front && eastBent))
                gridPost(far, far, 32, grounded, clearance);
            if (upperBack && !back && !southBent) gridGirder(true, upperLeft ? COLUMN : 0, upperRight ? 32 - COLUMN : 32, near, clearance);
            if (upperFront && !front && !northBent) gridGirder(true, upperLeft ? COLUMN : 0, upperRight ? 32 - COLUMN : 32, far, clearance);
            if (upperLeft && !left && !westBent) gridGirder(false, upperBack ? COLUMN : 0, upperFront ? 32 - COLUMN : 32, near, clearance);
            if (upperRight && !right && !eastBent) gridGirder(false, upperBack ? COLUMN : 0, upperFront ? 32 - COLUMN : 32, far, clearance);
        }

        /** A low cross rail and pipe shoes under laid runs. The widest pipe clears the rail by 1/64 m. */
        private void gridSleepers(List<Lane> lanes, List<Lane> spanning, List<double[]> clearance) {
            int arms = 0;
            for (var lane : lanes) arms |= lane.arms;
            for (var lane : spanning) arms |= lane.arms;
            boolean across = (arms & (3 << 2)) != 0, lengthwise = (arms & (3 << 4)) != 0;
            boolean crossRail = across && sleeper(true, 0, 32, clearance);
            boolean runRail = false;
            if (lengthwise) {
                if (crossRail) {
                    boolean first = sleeper(false, 0, 14.5, clearance);
                    boolean second = sleeper(false, 17.5, 32, clearance);
                    runRail = first && second;
                } else {
                    runRail = sleeper(false, 0, 32, clearance);
                }
            }
            for (var lane : lanes) {
                int a = first(rack, lane), b = second(rack, lane);
                if (a < 2 || (a ^ 1) != b || (a < 4 ? !crossRail : !runRail)) continue;
                var point = facePoint(rack, lane, a);
                var local = rack.local(point[0], point[1], point[2]);
                boolean shoeAcross = a < 4;
                double centre = local[shoeAcross ? 0 : 2] / S;
                double underside = (point[1] - lane.diameter() / 2) / S;
                double belowPipe = underside - CLEARANCE / S;
                double half = Math.min(2.5, Math.max(1, lane.diameter() / (4 * S)));
                // Only the pipe shoe may touch the pipe. The rail and other steel have normal clearance.
                if (belowPipe + EPS >= SLEEPER_HEIGHT && clear(clearance, panelBox(shoeAcross, centre - half, centre + half,
                        SLEEPER_HEIGHT, belowPipe, 15, 17)))
                    panelMember(shoeAcross, centre - half, centre + half, SLEEPER_HEIGHT, underside, 15, 17);
            }
        }

        private boolean sleeper(boolean across, double begin, double end, List<double[]> clearance) {
            if (!clear(clearance, panelBox(across, begin, end, 0, SLEEPER_HEIGHT, 14.5, 17.5))) return false;
            panelMember(across, begin, end, 0, SLEEPER_HEIGHT, 14.5, 17.5);
            return true;
        }

        private void gridPanel(boolean across, boolean high, boolean first, boolean last,
                               boolean nearBent, boolean farBent, double cap, boolean grounded,
                               List<double[]> clearance) {
            double half = COLUMN / 2;
            double edge = high ? 32 - half : half;
            double near = first ? half : 0, far = last ? 32 - half : 32;
            boolean nearLinked = (across ? rack.reentrant(false, high) : rack.reentrant(high, false)) == REENTRANT_BEAM;
            boolean farLinked = (across ? rack.reentrant(true, high) : rack.reentrant(high, true)) == REENTRANT_BEAM;
            boolean nearPost = !nearLinked && panelPost(across, near, edge, first, nearBent, cap, grounded, clearance);
            boolean farPost = !farLinked && panelPost(across, far, edge, last, farBent, cap, grounded, clearance);
            // A pipe can occupy the scheduled post. The jambs can use the other block seams beside the opening.
            if ((!nearPost || !farPost) && !gridBeamClear(across, edge, panelBox(across, 0, 32, 0, cap, edge - half, edge + half), clearance)) {
                if (!nearLinked && !first && !nearBent) nearPost = panelPost(across, near, edge, false, true, cap, grounded, clearance);
                if (!farLinked && !last && !farBent) farPost = panelPost(across, far, edge, false, true, cap, grounded, clearance);
            }
            double begin = nearPost ? near + half : 0, end = farPost ? far - half : 32;
            gridGirder(across, begin, end, edge, clearance);
            if (nearPost) gridKnee(across, begin, begin + 11, edge, clearance);
            if (farPost) gridKnee(across, end, end - 11, edge, clearance);
        }

        private boolean gridBeamClear(boolean across, double centre, double[] bounds, List<double[]> clearance) {
            for (var obstacle : clearance)
                if (overlaps(bounds, obstacle) && !alongsideFlange(across, centre, obstacle)) return false;
            return true;
        }

        /** The outside longitudinal beam keeps its full run, with a cope in the flange-facing edge where required. */
        private boolean alongsideFlange(boolean across, double centre, double[] obstacle) {
            if (centre != COLUMN / 2 && centre != 32 - COLUMN / 2) return false;
            for (var flange : wideFlanges)
                if (flange.box() == obstacle && flange.axis() == (across ? 0 : 2)) return true;
            return false;
        }

        private void gridGirderLayer(boolean across, double centre, double begin, double end, double bottom, double top,
                                     double near, double far) {
            if (centre == COLUMN / 2 || centre == 32 - COLUMN / 2) for (var flange : wideFlanges) {
                if (flange.axis() != (across ? 0 : 2)
                        || !overlaps(panelBox(across, begin, end, bottom, top, near, far), flange.box())) continue;
                var local = rack.local(flange.centre()[0], flange.centre()[1], flange.centre()[2]);
                double height = local[1] / S;
                double dy = Math.max(0, Math.max(bottom - height, height - top));
                double radius = (flange.radius() + CLEARANCE) / S;
                if (dy >= radius) continue;

                // The closest height in this layer gives the maximum width of the circular clearance.
                double reach = Math.sqrt(radius * radius - dy * dy) + EPS / S;
                double acrossFlange = local[across ? 2 : 0] / S;
                if (centre > 16) near = Math.max(near, acrossFlange + reach);
                else far = Math.min(far, acrossFlange - reach);
                if (far - near <= EPS) return;
            }
            panelMember(across, begin, end, bottom, top, near, far);
        }

        private boolean panelPost(boolean across, double station, double edge, boolean corner, boolean bent,
                                  double cap, boolean grounded, List<double[]> clearance) {
            if (!corner && !bent) return false;
            double u = across ? station : edge, w = across ? edge : station;
            // The other panel at an exterior corner owns its post.
            double half = COLUMN / 2;
            if (!across && corner)
                return clear(clearance, RackGeometry.box(rack, u - half, u + half, grounded ? 2.75 : 0, cap, w - half, w + half));
            return gridPost(u, w, cap, grounded, clearance);
        }

        private boolean gridPost(double u, double w, double cap, boolean grounded, List<double[]> clearance) {
            double u0 = u - COLUMN / 2, u1 = u + COLUMN / 2;
            double w0 = w - COLUMN / 2, w1 = w + COLUMN / 2;
            double a = Math.max(0, u0), b = Math.min(32, u1);
            double c = Math.max(0, w0), d = Math.min(32, w1);
            double pad = grounded ? 2.75 : 0, start = pad + PLATE;
            if (!clear(clearance, RackGeometry.box(rack, a, b, start, cap, c, d))) return false;
            // Edge halves share one continuous collision box. Interior quarters retain the plate as a separate box.
            boolean quarter = (u == 0 || u == 32) && (w == 0 || w == 32);
            double shaftTop = cap - PLATE;
            gridPostPiece(u0, u0 + FLANGE, start, shaftTop, w0, w1);
            gridPostPiece(u1 - FLANGE, u1, start, shaftTop, w0, w1);
            gridPostPiece(u0 + FLANGE, u1 - FLANGE, start, shaftTop, w - .5, w + .5);
            solid(a, b, start, quarter ? shaftTop : cap, c, d);
            if (quarter) member(a, b, shaftTop, cap, c, d, Material.STEELWORK);
            else box(a, b, shaftTop, cap, c, d);
            double pu0 = Math.max(0, u0 - GRID_FOOT_OVERHANG), pu1 = Math.min(32, u1 + GRID_FOOT_OVERHANG);
            double pw0 = Math.max(0, w0 - GRID_FOOT_OVERHANG), pw1 = Math.min(32, w1 + GRID_FOOT_OVERHANG);
            if (grounded) {
                if (clear(clearance, RackGeometry.box(rack, pu0, pu1, 0, pad, pw0, pw1)))
                    member(pu0, pu1, 0, pad, pw0, pw1, Material.CONCRETE);
                else if (clear(clearance, RackGeometry.box(rack, a, b, 0, pad, c, d)))
                    member(a, b, 0, pad, c, d, Material.CONCRETE);
            }
            if (clear(clearance, RackGeometry.box(rack, pu0, pu1, pad, start, pw0, pw1))) {
                member(pu0, pu1, pad, start, pw0, pw1, Material.STEELWORK);
            } else if (clear(clearance, RackGeometry.box(rack, a, b, pad, start, c, d))) {
                member(a, b, pad, start, c, d, Material.STEELWORK);
            }
            return true;
        }

        private void gridPostPiece(double u0, double u1, double y0, double y1, double w0, double w1) {
            double a = Math.max(0, u0), b = Math.min(32, u1);
            double c = Math.max(0, w0), d = Math.min(32, w1);
            if (a < b && c < d) box(a, b, y0, y1, c, d);
        }

        /** Trims the full I-section at a crossing so that the web and both flanges end on the same plane. */
        private void gridGirder(boolean across, double begin, double end, double centre, List<double[]> clearance) {
            double near = Math.max(0, centre - GRID_FLANGE / 2), far = Math.min(32, centre + GRID_FLANGE / 2);
            var bounds = panelBox(across, begin, end, GRID_GIRDER_BOTTOM, GRID_TOP, near, far);
            var gaps = new ArrayList<double[]>();
            for (var line : clearance) {
                if (!overlaps(bounds, line) || alongsideFlange(across, centre, line)) continue;
                double low = across ? line[0] / S : 32 - line[5] / S;
                double high = across ? line[3] / S : 32 - line[2] / S;
                gaps.add(new double[]{Math.max(begin, low), Math.min(end, high)});
            }
            gaps.sort(java.util.Comparator.comparingDouble(gap -> gap[0]));
            boolean wideCut = false, acrossOpening = false;
            for (var opening : wideOpenings) {
                if (!overlaps(bounds, opening.box()) || alongsideFlange(across, centre, opening.box())) continue;
                wideCut = true;
                acrossOpening |= opening.axis() != (across ? 0 : 2);
            }
            double at = begin;
            for (var gap : gaps) {
                gridGirderSection(across, at, gap[0], centre, near, far,
                        wideCut && at > begin, wideCut, acrossOpening, clearance);
                at = Math.max(at, gap[1]);
            }
            gridGirderSection(across, at, end, centre, near, far, wideCut && at > begin, false, acrossOpening, clearance);
        }

        private void gridGirderSection(boolean across, double begin, double end, double centre, double near, double far,
                                       boolean supportStart, boolean supportEnd, boolean acrossOpening, List<double[]> clearance) {
            double length = end - begin;
            if (length < FLANGE || acrossOpening && length < COLUMN) return;
            // A short crossbeam can overhang its existing support by up to half the normal two-block span.
            if (acrossOpening && length <= 32) {
                boolean beginSupported = gridBearing(across, begin, near, far);
                boolean endSupported = gridBearing(across, end, near, far);
                supportStart &= !endSupported;
                supportEnd &= !beginSupported;
            }
            if (supportStart && length + EPS >= COLUMN && gridJamb(across, begin + COLUMN / 2, centre, clearance))
                begin += COLUMN;
            if (supportEnd && end - begin + EPS >= COLUMN && gridJamb(across, end - COLUMN / 2, centre, clearance))
                end -= COLUMN;
            if (end - begin < FLANGE) return;
            gridGirderLayer(across, centre, begin, end, GRID_GIRDER_BOTTOM, GRID_GIRDER_BOTTOM + FLANGE, near, far);
            gridGirderLayer(across, centre, begin, end, GRID_GIRDER_BOTTOM + FLANGE, GRID_TOP - FLANGE,
                    Math.max(0, centre - GRID_WEB_HALF), Math.min(32, centre + GRID_WEB_HALF));
            gridGirderLayer(across, centre, begin, end, GRID_TOP - FLANGE, GRID_TOP, near, far);
        }

        private boolean gridBearing(boolean across, double end, double near, double far) {
            var bearing = panelBox(across, end - EPS * 64, end + EPS * 64, GRID_GIRDER_BOTTOM, GRID_TOP, near, far);
            for (var box : solid)
                if (box[4] - box[1] > .7 && overlaps(box, bearing)) return true;
            return false;
        }

        private boolean gridJamb(boolean across, double station, double centre, List<double[]> clearance) {
            return gridPost(across ? station : centre, across ? centre : station, GRID_TOP, !rack.gridJoined(0), clearance);
        }

        private void gridKnee(boolean across, double post, double beamEnd, double edge, List<double[]> clearance) {
            double lo = Math.min(post, beamEnd) - 1, hi = Math.max(post, beamEnd) + 1;
            double heel = 12.5, head = GRID_GIRDER_BOTTOM + .2;
            if (!clear(clearance, panelBox(across, lo, hi, heel - 1, head + 1, edge - 1, edge + 1))) return;
            double[] from = across ? new double[]{post, heel, edge} : new double[]{edge, heel, post};
            double[] to = across ? new double[]{beamEnd, head, edge} : new double[]{edge, head, beamEnd};
            bar(from, to, 1.35);
            panelMember(across, post - .65, post + .65, heel - 1.1, heel + 1.2, edge - 1.15, edge + 1.15);
        }

        private double[] panelBox(boolean across, double a, double b, double y0, double y1, double c, double d) {
            return across ? RackGeometry.box(rack, a, b, y0, y1, c, d) : RackGeometry.box(rack, c, d, y0, y1, a, b);
        }

        private void panelMember(boolean across, double a, double b, double y0, double y1, double c, double d) {
            if (across) member(a, b, y0, y1, c, d, Material.STEELWORK);
            else member(c, d, y0, y1, a, b, Material.STEELWORK);
        }

        private static boolean clear(List<double[]> clearance, double[] part) {
            for (var line : clearance) if (overlaps(line, part)) return false;
            return true;
        }

        void straight(List<Lane> lanes) {
            boolean left = (rack.sides() & 1) == 0, right = (rack.sides() & 2) == 0;
            int low = rack.facing == 3 || rack.facing == 5 ? 0 : 1, used = 0;
            boolean plain = true;
            for (var lane : lanes) {
                used |= lane.arms;
                plain &= tier(lane.option) && level(lane.option) == TIER && (lane.arms & 3) == 0;
            }
            for (int plane = 0; plane < 2; plane++) {
                boolean end = (rack.ends() >> plane & 1) != 0;
                double w0 = plane == 0 ? 0 : 30;
                // A shared bent's half lies in this cell's face plane, the other half in the next cell's; an end's is whole.
                double c0 = plane == 0 ? 0 : end ? 28 : 30, c1 = plane == 0 ? (end ? 4 : 2) : 32;
                if ((rack.bents() >> plane & 1) != 0) {
                    for (int side = 0; side < 2; side++) {
                        boolean outer = side == 0 ? left : right, middle = side == 1 && !right;
                        if (!outer && !middle) continue;
                        double u = side == 0 ? 0 : 32 - COLUMN;
                        column(u, c0, c1, end ? -1 : plane);
                        if (feet) {
                            double p0 = plane == 0 ? 0 : 32 - (end ? FOOT : FOOT / 2), p1 = plane == 0 ? (end ? FOOT : FOOT / 2) : 32;
                            member(side == 0 ? 0 : 32 - FOOT, side == 0 ? FOOT : 32, 0, PEDESTAL, p0, p1, Material.CONCRETE);
                            member(side == 0 ? 0 : 27.5, side == 0 ? 4.5 : 32, PEDESTAL, PEDESTAL + PLATE, Math.max(0, c0 - .5), Math.min(32, c1 + .5), Material.STEELWORK);
                        }
                        if (outer && bottom - 7 > base + 1)
                            bar(new double[]{side == 0 ? COLUMN : 32 - COLUMN, bottom - 7, w0 + 1}, new double[]{side == 0 ? 11 : 21, bottom, w0 + 1}, 1.4);
                    }
                    girder(left ? COLUMN : 0, right ? 32 - COLUMN : 32, w0);
                } else if (plane == low) {
                    // The light frame: posts on the outer sides, an angle under the lines with its leg down on the face.
                    if (left) member(.5, 3.25, 0, top, w0, w0 + 2, Material.STEELWORK);
                    if (right) member(28.75, 31.5, 0, top, w0, w0 + 2, Material.STEELWORK);
                    double u0 = left ? .5 : 0, u1 = right ? 31.5 : 32;
                    box(u0, u1, beam - .8, beam, w0, w0 + 2);
                    box(u0, u1, beam - 2.5, beam - .8, plane == 0 ? 0 : 31.2, plane == 0 ? .8 : 32);
                    solid(u0, u1, beam - 2.5, beam, w0, w0 + 2);
                } else if (rack.tower()) {
                    // A tower stands on the cell: posts at this face's corners too, up to the top, under its legs.
                    if (left) member(.5, 3.25, 0, top, w0, w0 + 2, Material.STEELWORK);
                    if (right) member(28.75, 31.5, 0, top, w0, w0 + 2, Material.STEELWORK);
                }
            }
            // Channels along the outer sides at the beam, the web outside and the flanges in. The flanges stop 2.75/32
            // in, so a 6" line's flange at the outer slot clears them (0.30 m across, its centre 7/32 in).
            for (int side = 0; side < 2; side++) {
                if (!(side == 0 ? left : right)) continue;
                double web = side == 0 ? .25 : 31, flange = side == 0 ? 1 : 29.25;
                box(web, web + .75, beam - 3, beam, 0, 32);
                box(flange, flange + 1.75, beam - .7, beam, 0, 32);
                box(flange, flange + 1.75, beam - 3, beam - 2.3, 0, 32);
                solid(side == 0 ? .25 : 29.25, side == 0 ? 2.75 : 31.75, beam - 3, beam, 0, 32);
            }
            double rise = rack.stacked() ? 32 : beam - 3;
            boolean rising = rack.rising();
            for (int side = 0; side < 2 && rise > 6; side++) {
                if (!(side == 0 ? left : right) || (used >> (side == 0 ? rack.left() : rack.right()) & 1) != 0) continue;
                double u = side == 0 ? 1.9 : 30.1;
                bar(new double[]{u, rising ? 0 : rise, 1}, new double[]{u, rising ? rise : 0, 31}, 1.4);
            }
            if (plain && bottom >= 2)
                bar(new double[]{rising ? 4.5 : 27.5, bottom - .7, 2.5}, new double[]{rising ? 27.5 : 4.5, bottom - .7, 29.5}, 1.1);
        }

        /**
         * A vertical cell's steel (VERTICAL_RACK_PLAN 3.3, S2), canonical u across the row, y the depth along the facing, w
         * up: four H legs {@link #COLUMN} square at the corners, on base plates and pedestals where nothing stands under the
         * cell; a guide frame of four beams round the cell in each face plane its bits name (2 deep where it is half of one
         * shared with the next cell, 3.5 at the tower's ends); at a frame, a guide stop from the front and from the back beam
         * to each lane that runs straight through the cell and on through that face, 1/64 m off its pipe; at the tower's bottom a pair of support lugs on
         * each lane that rises straight up through it from below, resting on the frame (the lines' weight is taken there); a diagonal brace in
         * each side plane, its direction alternating by block, left out where a lane leaves through that side. A tower beside
         * it on the left stands the shared legs; the right side always has them. Stops, lugs and braces are drawn only.
         */
        void tower(List<Lane> lanes) {
            boolean left = (rack.sides() & 1) == 0;
            double foot = rack.grounded() ? PEDESTAL + PLATE : 0;
            int used = 0;
            for (var lane : lanes) used |= lane.arms;
            for (double u0 : new double[]{0, 32 - COLUMN})
                for (double y0 : new double[]{0, 32 - COLUMN}) {
                    if (u0 == 0 && !left) continue;
                    leg(u0, y0, foot);
                    if (rack.grounded()) {
                        double pu = u0 == 0 ? 0 : 32 - FOOT, py = y0 == 0 ? 0 : 32 - FOOT;
                        member(pu, pu + FOOT, py, py + FOOT, 0, PEDESTAL, Material.CONCRETE);
                        member(u0 - (u0 == 0 ? 0 : .4), u0 + COLUMN + (u0 == 0 ? .4 : 0), y0 - (y0 == 0 ? 0 : .4), y0 + COLUMN + (y0 == 0 ? .4 : 0), PEDESTAL, foot, Material.STEELWORK);
                    }
                }
            double u0 = left ? COLUMN : 0, u1 = 32 - COLUMN;
            for (int plane = 0; plane < 2; plane++) {
                if ((rack.bents() >> plane & 1) == 0) continue;
                boolean end = (rack.ends() >> plane & 1) != 0;
                // A whole frame 3.5 deep, so that the largest line (0.734 m) leaving at mid-height clears it by the clearance; at
                // the bottom it lies at grade between the pedestals.
                double depth = end ? 3.5 : 2, w0 = plane == 0 ? 0 : 32 - depth, w1 = w0 + depth;
                int face = plane == 0 ? rack.back() : rack.front();
                // Four beams round the cell between the legs: the front and back ones along the row, the side ones across it.
                towerMember(u0, u1, .25, 2.75, w0, w1);
                towerMember(u0, u1, 29.25, 31.75, w0, w1);
                if (left) towerMember(.25, 2.75, COLUMN, 32 - COLUMN, w0, w1);
                towerMember(29.25, 31.75, COLUMN, 32 - COLUMN, w0, w1);
                for (var lane : lanes) {
                    // Guides and lugs on a line that goes on straight through the cell: one turning out at mid-height bends
                    // across them (a 28" line's bend comes within 2.3/32 of its centre of curvature, at the frame's corner).
                    if ((lane.joined >> face & 1) == 0 || lane.arms != (1 << rack.front() | 1 << rack.back())) continue;
                    double c = centre(position(lane.option), lane.width) / S, r = lane.diameter() / 2 / S;
                    boolean base = plane == 0 && end;
                    // Guide stops within the frame; at the tower's base, taller support lugs on top of it.
                    double s0 = base ? w1 : w0, s1 = base ? w1 + 3 : w1, half = base ? .8 : .6;
                    if (16 - r - .5 > 2.75) box(c - half, c + half, 2.75, 16 - r - .5, s0, s1);
                    if (16 + r + .5 < 29.25) box(c - half, c + half, 16 + r + .5, 29.25, s0, s1);
                }
            }
            boolean rising = rack.rising();
            for (int side = 0; side < 2; side++) {
                if (side == 0 && !left || (used >> (side == 0 ? rack.left() : rack.right()) & 1) != 0) continue;
                double u = side == 0 ? 1.9 : 30.1, lo = foot + 4.5, hi = 27.5;
                bar(new double[]{u, COLUMN, rising ? lo : hi}, new double[]{u, 32 - COLUMN, rising ? hi : lo}, 1.4);
            }
        }

        /** A tower leg: an H column {@link #COLUMN} square at canonical corner (u0, y0), its flanges towards the sides, from {@code w0} up. */
        private void leg(double u0, double y0, double w0) {
            box(u0, u0 + FLANGE, y0, y0 + COLUMN, w0, 32);
            box(u0 + COLUMN - FLANGE, u0 + COLUMN, y0, y0 + COLUMN, w0, 32);
            box(u0 + FLANGE, u0 + COLUMN - FLANGE, y0 + COLUMN / 2 - .5, y0 + COLUMN / 2 + .5, w0, 32);
            solid(u0, u0 + COLUMN, y0, y0 + COLUMN, w0, 32);
        }

        /** A beam of a tower's guide frame, drawn and collided with. */
        private void towerMember(double u0, double u1, double y0, double y1, double w0, double w1) {
            member(u0, u1, y0, y1, w0, w1, Material.STEELWORK);
        }

        void junction() {
            // The inner corners, canonical (u, w), stand inside the bends: a corner's between its end and side, a tee's two at its branch.
            double innerU = rack.cornered() && rack.canonical(rack.side()) == RIGHT ? 32 : 0, innerW = rack.cornered() && rack.canonical(rack.end()) == BACK ? 0 : 32;
            for (double u : new double[]{0, 32 - COLUMN})
                for (double c0 : new double[]{0, 28}) {
                    double cu = u == 0 ? 0 : 32, cw = c0 == 0 ? 0 : 32;
                    if (rack.tee() ? cw == 32 : cu == innerU && cw == innerW) continue;
                    column(u, c0, c0 + 4, -1);
                    if (feet) {
                        member(u == 0 ? 0 : 32 - FOOT, u == 0 ? FOOT : 32, 0, PEDESTAL, c0 == 0 ? 0 : 32 - FOOT, c0 == 0 ? FOOT : 32, Material.CONCRETE);
                        member(u == 0 ? 0 : 27.5, u == 0 ? 4.5 : 32, PEDESTAL, PEDESTAL + PLATE, c0 == 0 ? 0 : 27.5, c0 == 0 ? 4.5 : 32, Material.STEELWORK);
                    }
                }
            for (double w0 : new double[]{0, 30}) girder(0, 32, w0);
            // On the two sides, I beams between the face beams, 2.5/32 wide so an outer lane's flange clears them.
            for (double u : new double[]{.25, 29.25}) {
                box(u, u + 2.5, beam - .8, beam, 2, 30);
                box(u + .875, u + 1.625, bottom + .8, beam - .8, 2, 30);
                box(u, u + 2.5, bottom, bottom + .8, 2, 30);
                solid(u, u + 2.5, bottom, beam, 2, 30);
            }
        }

        /**
         * An H column {@link #COLUMN} across from {@code u}, from w {@code c0} to {@code c1}, its flanges towards the
         * sides: its web on the block face where it is half of a shared bent ({@code plane} 0 or 1: the halves make one
         * web), at mid-depth where it is whole (-1). It stands on its base plate, or the ground, up to the frame's top.
         */
        private void column(double u, double c0, double c1, int plane) {
            box(u, u + FLANGE, base, top, c0, c1);
            box(u + COLUMN - FLANGE, u + COLUMN, base, top, c0, c1);
            double web0 = plane < 0 ? (c0 + c1) / 2 - .5 : plane == 0 ? c0 : c1 - .5;
            box(u + FLANGE, u + COLUMN - FLANGE, base, top, web0, web0 + (plane < 0 ? 1 : .5));
            solid(u, u + COLUMN, base, top, c0, c1);
        }

        /** An I beam 4/32 deep under the lines, from u {@code u0} to {@code u1}, in the face plane from w {@code w0}. */
        private void girder(double u0, double u1, double w0) {
            box(u0, u1, beam - .8, beam, w0, w0 + 2);
            box(u0, u1, bottom + .8, beam - .8, w0 + .6, w0 + 1.4);
            box(u0, u1, bottom, bottom + .8, w0, w0 + 2);
            solid(u0, u1, bottom, beam, w0, w0 + 2);
        }

        private void box(double u0, double u1, double y0, double y1, double w0, double w1) {
            box(u0, u1, y0, y1, w0, w1, Material.STEELWORK);
        }

        private void box(double u0, double u1, double y0, double y1, double w0, double w1, Material material) {
            var b = RackGeometry.box(rack, u0, u1, y0, y1, w0, w1);
            drawn.add(new Member(new double[]{b[0], b[1], b[2]}, new double[]{b[3], b[4], b[5]}, 0, material));
        }

        private void solid(double u0, double u1, double y0, double y1, double w0, double w1) {
            solid.add(RackGeometry.box(rack, u0, u1, y0, y1, w0, w1));
        }

        /** A member drawn and collided with. */
        private void member(double u0, double u1, double y0, double y1, double w0, double w1, Material material) {
            box(u0, u1, y0, y1, w0, w1, material);
            solid(u0, u1, y0, y1, w0, w1);
        }

        /** A square brace {@code width} wide between canonical points, drawn only. */
        private void bar(double[] a, double[] b, double width) {
            drawn.add(new Member(rack.world(a[0] * S, a[1] * S, a[2] * S), rack.world(b[0] * S, b[1] * S, b[2] * S), width * S, Material.STEELWORK));
        }
    }

    /** A canonical box, in 1/32 m steps, as block coordinates. */
    private static double[] box(Rack rack, double u0, double u1, double y0, double y1, double w0, double w1) {
        var a = rack.world(u0 * S, y0 * S, w0 * S);
        var b = rack.world(u1 * S, y1 * S, w1 * S);
        return new double[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
    }
}

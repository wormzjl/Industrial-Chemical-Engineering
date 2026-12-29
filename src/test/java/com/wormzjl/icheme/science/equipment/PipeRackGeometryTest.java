package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.PipeRoute.Cell;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The layered rack cell (batch 2026-10-26-pipe-laying-system, RACK_LAYERS_PLAN option A, support P2 with the lowered
 * support): every pair of lanes that fit one cell together, at every option, arm pair and test size, in every shape,
 * keeps 1/64 m between their surfaces; every lane stays in its block and clear of the steel; lanes of racks side by
 * side meet where their face points coincide, whatever their facings, and keep their order round a corner.
 *
 * <p>Aiming on a rack's tier (owner 2026-10-26, "Aim on the tier"): the run face nearest the aimed point is where the
 * line passes through to its route, the free slot nearest the point is its lane, and a cell with no free slot gives the
 * nearest one, not fitting.</p>
 *
 * <p>Directional racks, read from saved worlds: groups and turns and the steel they draw (RACK_JUNCTION_PLAN). Vertical
 * racks (batch 2026-12-01-equipment-visual-refinements, VERTICAL_RACK_PLAN: L1, S2, J-a): their lanes meet a horizontal
 * rack's risers and drops straight, at every position and width; up to four risers share a cell's level, never with a
 * lane passing along it; their steel, guides and lugs stay clear of every lane; aiming.</p>
 *
 * <p>Grid bays: their frame, seam lanes, openings and flanges, the steel a lone bay draws before its neighbours are
 * read, and the climb rule of their exposed faces.</p>
 */
class PipeRackGeometryTest {
    /** Test sizes as outside codes (1/64 m): 2", the largest of each width, and both sides of the lowered support. */
    private static final int[] CODES = {4, 11, 23, 35, 36, 37, 47};
    private static final int NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
    private static final double SMALL = PipeSizes.outsideOf(PipeSizes.code(.0625)), SIX = PipeSizes.outsideOf(PipeSizes.code(.17));
    private static final Cell O = new Cell(0, 0, 0);
    private static final RackGeometry.Rack GRID = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
    private static final double COLUMN = 3.75 / 32, HALF_COLUMN = COLUMN / 2;
    /**
     * A grid column is 7/32 m wide, one section from the ground to the top tier. At a bay's edge its inner face stands {@link #COLUMN} in
     * and the rest of it beside the bay; on the boundary of two bays each holds half of it. It stands on a pedestal on the ground.
     */
    private static final double STOUT = 7 / 32.0, HALF_STOUT = STOUT / 2, PEDESTAL = .25;
    /**
     * A grid bay's frame hangs under its floor, a shoe's height down and 5.5/32 m deep; its posts end under the frame of the bay they carry;
     * its footprint at the floor is flat.
     */
    private static final double SHOE = 2.5 / 32, FRAME_DEPTH = 8 / 32.0, POST_HEAD = 29.5 / 32, SILL = .5 / 32;

    @Test
    void gridSpoolsFollowEitherRunAndClearTheSleepers() {
        var rack = gridFrame(0, 1, 0);
        int code = PipeSizes.code(.30);
        int width = RackGeometry.width(PipeSizes.outsideOf(code));
        for (int face : new int[]{NORTH, WEST}) {
            int arms = 3 << face;
            var lane = new RackGeometry.Lane(8, width, arms, arms, code);
            var obstacles = RackGeometry.flangeObstacles(rack, List.of(lane), List.of(), 0, lane, null);
            var at = RackGeometry.gridFlanges(rack, lane, face == WEST ? 12 : 1, 1, face == NORTH ? -12 : 1, obstacles);
            assertTrue(at.spool() > 0 && Math.abs(at.spool() - .5) >= 1 / 32.0, "the spool clears the centre sleeper");
            assertTrue(RackGeometry.gridFlangePolygons(rack, lane, at, RenderDetail.NORMAL).stream()
                    .anyMatch(polygon -> polygon.material() == Mesh.Material.FLANGE));
            assertEquals(RackGeometry.GridFlanges.NONE, RackGeometry.gridFlanges(rack, lane, 1, 1, 1, obstacles));

            var nearGround = new ArrayList<>(obstacles);
            nearGround.add(new double[]{0, -1, 0, 1, 0, 1});
            assertEquals(RackGeometry.GridFlanges.NONE, RackGeometry.gridFlanges(rack, lane, 0, 1, 0, nearGround));
            var open = new RackGeometry.Lane(lane.option(), width, arms, 1 << face, code);
            assertEquals(1 << (face ^ 1), RackGeometry.gridFlanges(rack, open, 1, 1, 1, obstacles).blind());
        }
        var riser = new RackGeometry.Lane(8, width, 3, 3, code);
        var obstacles = RackGeometry.flangeObstacles(rack, List.of(riser), List.of(), 0, riser, null);
        assertTrue(RackGeometry.gridFlanges(rack, riser, 1, 12, 1, obstacles).spool() > 0);
        var neighbor = new RackGeometry.Lane(1, 1, 3 << NORTH, 3 << NORTH, PipeSizes.code(.10));
        assertFalse(RackGeometry.gridSpoolStation(neighbor, 1, 1, 12));
        assertTrue(RackGeometry.gridSpoolStation(neighbor, 1, 1, -9));
    }

    @Test
    void wideBlindFlangeCanTouchTheFloorAndTheNextBayEndPlane() {
        for (int seam : new int[]{WEST, NORTH}) {
            int face = seam == WEST ? SOUTH : EAST;
            var open = RackGeometry.seamLane(seam, .8);
            var lane = new RackGeometry.Lane(open.option(), open.width(), open.arms(), 1 << (face ^ 1), open.outside());
            double[] floor = {-1, -1, -1, 2, 0, 2};
            double[] nextBeam = face == EAST ? new double[]{1, .4, 0, 2, .8, 1} : new double[]{0, .4, 1, 1, .8, 2};
            assertEquals(1 << face, RackGeometry.gridFlanges(GRID, lane, 1, 1, 1, List.of(floor, nextBeam)).blind());

            nextBeam[LineGeometry.axis(face)] -= 1 / 32.0;
            assertEquals(0, RackGeometry.gridFlanges(GRID, lane, 1, 1, 1, List.of(floor, nextBeam)).blind(),
                    "A beam that actually enters the flange region still obstructs it");
        }
    }

    @Test
    void gridWideSpoolUsesTheCompleteNormalFlangeAcrossTheSeam() {
        var rack = gridFrame(3 << WEST | 3 << NORTH, 2, 0);
        var aim = RackGeometry.aim(rack, List.of(), .95, new double[]{.2, 0, .8}, 1 << WEST, List.of());
        assertNotNull(aim);
        int code = PipeSizes.code(.95);
        var lane = new RackGeometry.Lane(aim.option(), RackGeometry.width(PipeSizes.outsideOf(code)), 3 << NORTH, 3 << NORTH, code);
        var obstacles = RackGeometry.flangeObstacles(rack, List.of(lane), List.of(), 0, lane, null);
        var fittings = RackGeometry.gridFlanges(rack, lane, 2, 1, 12, obstacles);
        var flanges = RackGeometry.gridFlangePolygons(rack, lane, fittings, RenderDetail.NORMAL).stream()
                .filter(polygon -> polygon.material() == Mesh.Material.FLANGE).toList();
        assertTrue(flanges.stream().anyMatch(polygon -> bounds(polygon.positions())[0] < -.25), "the flange crosses into the other bay");
        assertTrue(flanges.stream().anyMatch(polygon -> bounds(polygon.positions())[4] > 1), "the flange keeps its diameter into the upper clearance");
    }

    @Test
    void aWideSeamPipeDrawsASliceInBothBays() {
        var lane = RackGeometry.seamLane(WEST, .95);
        assertFalse(RackGeometry.laneSlice(GRID, lane, false, RenderDetail.NORMAL, 0, 0).isEmpty(), "the owner's half");
        assertFalse(RackGeometry.laneSlice(GRID, lane, false, RenderDetail.NORMAL, -1, 0).isEmpty(), "the half over the bay to the west");
    }

    @Test
    void aGridBayOnTheGroundIsAFlatSillRoundItsLines() {
        // The frame the model draws before the block entity's model data arrives: a bay on the ground with nothing on it.
        var bare = RackGeometry.framed(GRID, RackGeometry.bareSteel(GRID), RackGeometry.BEAM_TOP);
        var members = RackGeometry.members(bare);
        assertFalse(members.isEmpty(), "it can be aimed at");
        for (var box : members) assertTrue(box[1] == 0 && box[4] <= SILL + 1e-9, "no steel stands in it: " + Arrays.toString(box));
        // The sill lies on the bay's edge: the bay holds the half of it that lies inside.
        for (int axis : new int[]{0, 2}) for (double edge : new double[]{0, 1 - HALF_COLUMN})
            assertTrue(members.stream().anyMatch(box -> box[axis] == edge && box[axis + 3] == edge + HALF_COLUMN
                    && box[axis ^ 2] < .5 && box[(axis ^ 2) + 3] > .5), "a sill along each open side");
        assertTrue(concrete(bare) > 0, "the sill is concrete");
    }

    /** Every line of a grid bay lies at its floor, so the frame hangs under the floor and no line passes through a girder (owner, 2026-12-29). */
    @Test
    void aRaisedBaysFrameHangsUnderItsFloorAndNoLineCutsIt() {
        var bay = footed(1 << NORTH | 1 << SOUTH, 0, false);
        var bare = RackGeometry.polygons(bay, List.of());
        assertEquals(-SHOE, bare.stream().mapToDouble(p -> bounds(p.positions())[4]).max().orElseThrow(), 1e-9, "its top lies a shoe under the floor");
        assertEquals(-SHOE - FRAME_DEPTH, bare.stream().mapToDouble(p -> bounds(p.positions())[1]).min().orElseThrow(), 1e-9, "it is one girder deep");
        for (int code : CODES) for (int face : new int[]{NORTH, WEST}) {
            int width = RackGeometry.width(PipeSizes.outsideOf(code));
            if (width > 1) continue;
            for (int position = 0; position < RackGeometry.POSITIONS; position++) {
                var lane = new RackGeometry.Lane((face == NORTH ? 0 : RackGeometry.POSITIONS) + position, width, 3 << face, 3 << face, code);
                // Under the frame's top lie its webs, its lower flanges and its sides: a cut would add or take some.
                var steel = RackGeometry.polygons(bay, List.of(lane)).stream().filter(p -> bounds(p.positions())[4] < -SHOE - 1e-9).toList();
                assertEquals(bare.stream().filter(p -> bounds(p.positions())[4] < -SHOE - 1e-9).count(), steel.size(), "the frame is whole under a line of code " + code + " at " + position + " through " + face);
            }
        }
    }

    /** A bay's hung frame keeps clear of the lines of the bay under it: over a tall line it is shallower, and no line reaches it. */
    @Test
    void aHungFrameKeepsClearOfTheLinesOfTheBayUnderIt() {
        var bay = footed(1 << NORTH | 1 << SOUTH, 0, false);
        double full = RackGeometry.polygons(bay, List.of()).stream().mapToDouble(p -> bounds(p.positions())[1]).min().orElseThrow();
        int shallower = 0;
        for (int code : CODES) {
            int width = RackGeometry.width(PipeSizes.outsideOf(code));
            if (width > RackGeometry.MAX_WIDTH) continue;
            var lane = new RackGeometry.Lane(0, width, 3 << NORTH, 3 << NORTH, code);
            double top = RackGeometry.envelope(GRID, lane).stream().mapToDouble(box -> box[4]).max().orElseThrow();
            int headroom = RackGeometry.headroom(0, GRID, List.of(lane));
            double bottom = RackGeometry.polygons(bay, List.of(), List.of(), headroom).stream()
                    .mapToDouble(p -> bounds(p.positions())[1]).min().orElseThrow();
            assertTrue(1 + bottom >= top - 1e-9, "the frame over a line of code " + code + " lies above it: " + (1 + bottom) + " over " + top);
            assertTrue(bottom >= full - 1e-9, "a frame is never deeper than its girders");
            if (bottom > full + 1e-9) shallower++;
        }
        assertTrue(shallower > 0, "over the tallest lines the frame is shallower");
    }

    /**
     * A leg is a bay with one on it and none beside it: one plain column on its outer side, centred on the bay's edge and under the
     * middle of its own block, wherever the rack begins.
     */
    @Test
    void aLegIsOnePlainColumnOnItsOuterSide() {
        var world = legged(3, 5, 2, 2);
        for (int x : new int[]{0, 2}) {
            double edge = x == 0 ? 0 : 1 - HALF_STOUT;
            var top = RackGeometry.members(gridFrame(world, new Cell(x, 1, 2)));
            assertEquals(1, top.size(), "one column, nothing else");
            var column = top.getFirst();
            // It is collided with inside its bay: the half of it that stands there.
            assertEquals(edge, column[0], 1e-9);
            assertEquals(edge + HALF_STOUT, column[3], 1e-9);
            assertEquals(.5 - HALF_STOUT, column[2], 1e-9, "under the middle of its block");
            assertEquals(.5 + HALF_STOUT, column[5], 1e-9);
            assertEquals(0, column[1], 1e-9);
            assertEquals(POST_HEAD, column[4], 1e-9, "it runs through the frame it carries, to its top");
            // One section from the ground up: each cell of the leg draws the same column, half of it beside the bay.
            for (int y = 0; y < 2; y++) {
                var drawn = RackGeometry.polygons(gridFrame(world, new Cell(x, y, 2)), List.of()).stream()
                        .filter(p -> bounds(p.positions())[1] > PEDESTAL).toList();
                double low = drawn.stream().mapToDouble(p -> bounds(p.positions())[0]).min().orElseThrow();
                double high = drawn.stream().mapToDouble(p -> bounds(p.positions())[3]).max().orElseThrow();
                assertEquals(x == 0 ? -HALF_STOUT : 1 - HALF_STOUT, low, 1e-9, "the column at level " + y);
                assertEquals(STOUT, high - low, 1e-9, "the column at level " + y);
            }
            var foot = RackGeometry.members(gridFrame(world, new Cell(x, 0, 2)));
            assertTrue(foot.stream().anyMatch(box -> box[0] == edge && box[3] == edge + HALF_STOUT && box[4] == 1), "it runs on into the leg above");
            assertTrue(concrete(gridFrame(world, new Cell(x, 0, 2))) > 0, "it stands on a pedestal");
            assertEquals(0, concrete(gridFrame(world, new Cell(x, 1, 2))));
        }
        // No post hangs in the span between the legs.
        for (int z : new int[]{0, 1, 3, 4}) for (int x = 0; x < 3; x++)
            assertFalse(RackGeometry.members(gridFrame(world, new Cell(x, 2, z))).stream().anyMatch(box -> box[4] > SILL + 1e-9),
                    "the tier bay at " + x + ", " + z + " is its frame alone");
    }

    /**
     * Along a line of three legs or more one bay in four is X-braced, from the second on; two legs alone stay open, and so does a rack
     * too low for its bays: an X is drawn only where it stands about half as tall as it is long.
     */
    @Test
    void oneBayOfALineOfLegsIsBracedWithAnX() {
        var world = legged(1, 7, 3, 3);
        // The line runs north from z = 6: its second bay lies between the legs at 3 and 0.
        // Each cell of a leg draws what lies at its own height: a leg's half is its three cells' together.
        var first = new ArrayList<Mesh.Polygon>();
        var second = new ArrayList<Mesh.Polygon>();
        for (int y = 0; y < 3; y++) {
            first.addAll(RackGeometry.polygons(gridFrame(world, new Cell(0, y, 3)), List.of()));
            second.addAll(RackGeometry.polygons(gridFrame(world, new Cell(0, y, 0)), List.of()));
        }
        var open = RackGeometry.polygons(gridFrame(world, new Cell(0, 0, 6)), List.of());
        double reach = first.stream().mapToDouble(p -> bounds(p.positions())[2]).min().orElseThrow();
        double back = second.stream().mapToDouble(p -> bounds(p.positions())[5]).max().orElseThrow();
        assertTrue(reach < -.4, "the leg at 3 draws its half toward the leg at 0: " + reach);
        assertTrue(back > 1.4, "the leg at 0 draws its half toward the leg at 3: " + back);
        assertEquals(3, back - reach, .2, "the two halves meet at the middle of the bay");
        assertTrue(open.stream().allMatch(p -> bounds(p.positions())[2] > -.2 && bounds(p.positions())[5] < 1.2), "the first bay is open");
        assertEquals(RackGeometry.members(gridFrame(world, new Cell(0, 0, 6))).size(), RackGeometry.members(gridFrame(world, new Cell(0, 0, 3))).size(),
                "the brace is drawn only");

        var portal = legged(1, 4, 3, 3);
        for (int z : new int[]{0, 3})
            assertTrue(RackGeometry.polygons(gridFrame(portal, new Cell(0, 0, z)), List.of()).stream()
                    .allMatch(p -> bounds(p.positions())[2] > -.2 && bounds(p.positions())[5] < 1.2), "two legs alone stay open");
        for (int height : new int[]{1, 2}) {
            var low = legged(1, 7, height, 3);
            for (int z : new int[]{0, 3, 6})
                assertTrue(RackGeometry.polygons(gridFrame(low, new Cell(0, 0, z)), List.of()).stream()
                        .allMatch(p -> bounds(p.positions())[2] > -.2 && bounds(p.positions())[5] < 1.2), "a rack " + height + " high has no X");
        }
    }

    /** Under a turn, a branch or a bay that stands alone, a leg is a tower: a column at each of its four corners, and no X brace. */
    @Test
    void aLegUnderATurnABranchOrALoneBayIsATowerOfFourColumns() {
        var turn = new HashMap<Cell, RackGeometry.Rack>();
        for (int z = 0; z <= 3; z++) turn.put(new Cell(0, 3, z), GRID);
        for (int x = 1; x <= 3; x++) turn.put(new Cell(x, 3, 3), GRID);
        var branch = new HashMap<Cell, RackGeometry.Rack>();
        for (int x = 0; x <= 6; x++) branch.put(new Cell(x, 3, 3), GRID);
        for (int z = 0; z < 3; z++) branch.put(new Cell(3, 3, z), GRID);
        var alone = new HashMap<Cell, RackGeometry.Rack>();
        alone.put(new Cell(0, 3, 3), GRID);
        var at = new Cell[]{new Cell(0, 0, 3), new Cell(3, 0, 3), new Cell(0, 0, 3)};
        int index = 0;
        for (var world : List.of(turn, branch, alone)) {
            var foot = at[index++];
            for (int y = 0; y < 3; y++) world.put(new Cell(foot.x(), y, foot.z()), GRID);
            for (int y = 0; y < 3; y++) {
                var columns = RackGeometry.members(gridFrame(world, new Cell(foot.x(), y, foot.z()))).stream()
                        .filter(box -> box[4] - box[1] > .5).toList();
                assertEquals(4, columns.size(), "a column at each corner at level " + y);
                for (var column : columns) {
                    assertTrue(column[0] == 0 || column[3] == 1, "at an edge across");
                    assertTrue(column[2] == 0 || column[5] == 1, "at an edge along");
                    assertEquals(HALF_STOUT, column[3] - column[0], 1e-9);
                    assertEquals(HALF_STOUT, column[5] - column[2], 1e-9);
                }
            }
        }
        // A straight run's legs keep one column on each outer side.
        var straight = legged(1, 7, 3, 3);
        assertEquals(2, RackGeometry.members(gridFrame(straight, new Cell(0, 1, 3))).size());
    }

    /**
     * Every side of a bay carries a girder (owner, 2026-12-29: a regular frame): the same in every bay of a row, wherever the rack
     * begins and however long it is.
     */
    @Test
    void everySideOfABayCarriesAGirderWhereverTheRackBegins() {
        for (int length = 3; length <= 6; length++) for (int origin = 0; origin < 2; origin++) {
            var world = new HashMap<Cell, RackGeometry.Rack>();
            for (int z = 0; z < length; z++) world.put(new Cell(0, 2, origin + z), GRID);
            int[] rungs = new int[length];
            for (int z = 0; z < length; z++) {
                var frame = RackGeometry.polygons(gridFrame(world, new Cell(0, 2, origin + z)), List.of());
                for (boolean north : new boolean[]{true, false}) {
                    double seam = north ? 0 : 1;
                    // A girder across the run on this side of the bay: it lies on the seam and spans the bay's middle.
                    boolean rung = frame.stream().map(p -> bounds(p.positions())).anyMatch(box -> box[0] < .4 && box[3] > .6
                            && box[2] > seam - .11 && box[5] < seam + .11);
                    assertTrue(rung, "the bay at " + z + " of " + length + " from " + origin + " has a girder on its " + (north ? "north" : "south") + " side");
                    if (rung) rungs[z]++;
                }
            }
            for (int count : rungs) assertEquals(2, count);
        }
    }

    /** A tier {@code width} by {@code length} at {@code height}, on legs under its two outer lines every {@code pitch} from z = 0. */
    private static Map<Cell, RackGeometry.Rack> legged(int width, int length, int height, int pitch) {
        var world = new HashMap<Cell, RackGeometry.Rack>();
        for (int x = 0; x < width; x++) for (int z = 0; z < length; z++) world.put(new Cell(x, height, z), GRID);
        for (int z = 0; z < length; z += pitch) for (int y = 0; y < height; y++) {
            world.put(new Cell(0, y, z), GRID);
            world.put(new Cell(width - 1, y, z), GRID);
        }
        return world;
    }

    @Test
    void anExposedGridFaceIsALadderOnlyWhileThePlayerPushesIntoIt() {
        double width = .6;
        for (double distance : new double[]{-RackGeometry.CLIMB_INSIDE, 0, width / 2}) {
            assertTrue(RackGeometry.climbs(.5, distance, width, true), "pushing into the face at " + distance);
            assertFalse(RackGeometry.climbs(.5, distance, width, false), "walking or sprinting past at " + distance);
        }
        assertFalse(RackGeometry.climbs(.5, width / 2 + RackGeometry.CLIMB_GAP + .01, width, true), "out of reach");
        assertFalse(RackGeometry.climbs(.5, -RackGeometry.CLIMB_INSIDE - .01, width, true), "deep inside the bay");
        assertFalse(RackGeometry.climbs(1, 0, width, true), "beside the face, not before it");
    }

    @Test
    void perimeterGirderContinuesStraightPastAOneBayBranch() {
        for (int face : new int[]{WEST, EAST, NORTH, SOUTH}) {
            int across = LineGeometry.axis(face), along = across ^ 2;
            boolean high = (face & 1) == 1;
            var main = new Cell(high ? 1 : 2, 0, high ? 1 : 2);
            var branch = main.step(face);
            int direction = across == 0 ? NORTH : WEST;
            var before = main.step(direction);
            var after = main.step(direction ^ 1);
            var world = Map.of(main, GRID, branch, GRID, before, GRID, after, GRID);
            // The girder lies on the bay's edge: each bay holds the half of it that lies inside.
            double edge = high ? 1 - HALF_COLUMN : 0;
            for (var cell : List.of(before, main, after)) {
                assertTrue(RackGeometry.members(gridFrame(world, cell)).stream().anyMatch(box ->
                                box[4] <= SILL + 1e-9 && box[along] < .5 && box[along + 3] > .5
                                        && box[across] == edge && box[across + 3] == edge + HALF_COLUMN),
                        "The three girder spans share the same footprint on the grid's line");
            }
            double other = high ? 0 : 1 - HALF_COLUMN;
            assertTrue(RackGeometry.members(gridFrame(world, branch)).stream().anyMatch(box ->
                            box[4] <= SILL + 1e-9 && box[along] < .5 && box[along + 3] > .5
                                    && box[across] == other && box[across + 3] == other + HALF_COLUMN),
                    "The branch holds the other half of the girder it shares");
        }
    }

    @Test
    void branchPerimeterContinuesThroughTheEntireSharedGirder() {
        for (int face : new int[]{EAST, SOUTH}) {
            int along = LineGeometry.axis(face), across = along ^ 2;
            int acrossFace = face == EAST ? SOUTH : EAST;
            var first = face == EAST ? new Cell(0, 0, 1) : new Cell(1, 0, 0);
            var second = first.step(face);
            var branch = second.step(face);
            var world = Map.of(first, GRID, second, GRID, branch, GRID,
                    first.step(acrossFace), GRID, second.step(acrossFace), GRID);
            for (var cell : List.of(first, second, branch)) {
                assertTrue(RackGeometry.members(gridFrame(world, cell)).stream().anyMatch(box ->
                                box[4] <= SILL + 1e-9 && box[along] < .5 && box[along + 3] > .5
                                        && box[across] == 1 - HALF_COLUMN && box[across + 3] == 1),
                        "The girder of the branch's edge continues through both bays on the common seam");
            }
        }
    }

    @Test
    void bothHalvesOfABentMeetOnTheIntegerSeamBelowTheNextTier() {
        for (int axis : new int[]{0, 2}) {
            int negative = axis == 0 ? WEST : NORTH;
            int joined = 1 << negative | 1 << (negative ^ 1) | 1 << 1;
            for (int seam : new int[]{-2, 2}) {
                var before = RackGeometry.members(gridRowFrame(joined, axis, seam - 1));
                var after = RackGeometry.members(gridRowFrame(joined, axis, seam));
                var beforePosts = facadePosts(before, axis);
                var afterPosts = facadePosts(after, axis);
                assertEquals(1, beforePosts.size(), "One half post before the station");
                assertEquals(1, afterPosts.size(), "One half post after the station");
                var first = beforePosts.getFirst();
                var second = afterPosts.getFirst();
                assertEquals(seam - HALF_STOUT, seam - 1 + first[axis], 1e-9);
                assertEquals(seam, seam - 1 + first[axis + 3], 1e-9);
                assertEquals(seam, seam + second[axis], 1e-9);
                assertEquals(seam + HALF_STOUT, seam + second[axis + 3], 1e-9);
                assertGridGirder(before, axis ^ 2, 1 - HALF_COLUMN, 1);
                assertGridGirder(after, axis ^ 2, 0, HALF_COLUMN);
            }
        }
    }

    @Test
    void theCentralColumnJoinsFourQuarterPostsUnderTheNextTier() {
        var world = twoTierGrid();
        double volume = 0, bottom = Double.NaN;
        for (var cell : world.keySet()) {
            var corner = stationQuarter(cell, 0, 1);
            var parts = RackGeometry.members(gridFrame(world, cell)).stream()
                    .filter(box -> box[0] == corner[0] && box[2] == corner[2] && box[3] == corner[3]
                            && box[5] == corner[5] && box[4] > SILL + 1e-9).toList();
            if (cell.y() == 1) {
                assertTrue(parts.isEmpty(), cell + " carries no bay: no column stands in it");
                continue;
            }
            assertFalse(parts.isEmpty(), cell + " holds its quarter of the column");
            double low = parts.stream().mapToDouble(box -> box[1]).min().orElseThrow();
            double high = parts.stream().mapToDouble(box -> box[4]).max().orElseThrow();
            if (Double.isNaN(bottom)) bottom = low;
            assertEquals(bottom, low, 1e-9, cell + " starts at the same height as its other quarters");
            assertTrue(low < PEDESTAL, "The shaft reaches its pedestal on the floor of its tier");
            assertEquals(POST_HEAD, high, 1e-9, "The column runs through the next tier's frame");
            for (var box : parts) volume += (box[3] - box[0]) * (box[4] - box[1]) * (box[5] - box[2]);
        }
        assertEquals(STOUT * STOUT * (POST_HEAD - bottom), volume, 1e-9, "The four quarters occupy one column");

        var northWest = new Cell(1, 0, 1);
        world.remove(northWest.step(EAST).step(SOUTH));
        world.remove(northWest.step(EAST).step(SOUTH).step(1));
        var corner = new double[]{1 - HALF_STOUT, PEDESTAL, 1 - HALF_STOUT, 1, 26.5 / 32, 1};
        var cornerPosts = RackGeometry.members(gridFrame(world, northWest)).stream()
                .filter(box -> box[1] < PEDESTAL && box[4] == POST_HEAD && overlaps(box, corner)).toList();
        assertEquals(1, cornerPosts.size(), "The reentrant corner carries one shaft, drawn whole by the inside bay");
        var post = cornerPosts.getFirst();
        assertEquals(HALF_STOUT, post[3] - post[0], 1e-9);
        assertEquals(HALF_STOUT, post[5] - post[2], 1e-9);
    }

    @Test
    void theTwoTierPortalClearsTheCentralColumnAtTheCrossing() {
        var world = twoTierGrid();
        int code = PipeSizes.code(.95);
        var aim = RackGeometry.aim(GRID, List.of(), .95, new double[]{.2, .5, .8}, 1 << WEST, List.of());
        assertNotNull(aim);
        var pipe = new RackGeometry.Lane(aim.option(), RackGeometry.width(PipeSizes.outsideOf(code)), 3 << NORTH, 0, code);
        for (var cell : world.keySet()) {
            var rack = gridFrame(world, cell);
            boolean owner = cell.x() == 2;
            if (cell.y() == 0) {
                var members = RackGeometry.members(rack, owner ? List.of(pipe) : List.of(), owner ? List.of() : List.of(pipe), 0);
                var opening = stationQuarter(cell, .125, 1);
                assertFalse(members.stream().anyMatch(box -> overlaps(box, opening)), cell + " has no column through the lower portal");
            } else {
                // The upper bay's frame hangs in the opening's height: it gives way with the column.
                var members = RackGeometry.members(rack, List.of(), List.of(), 1 << (owner ? WEST : EAST));
                var opening = stationQuarter(cell, 0, 1);
                assertFalse(members.stream().anyMatch(box -> overlaps(box, opening)), cell + " has no column or girder through the upper portal");
            }
        }
    }

    @Test
    void girdersHaveNoMoreThanTwoBlocksBetweenPostsAtEitherEndOrBetweenBents() {
        for (int axis : new int[]{0, 2}) {
            int negative = axis == 0 ? WEST : NORTH;
            int positive = negative ^ 1;
            for (int origin : new int[]{-3, -2, 0, 1}) {
                // A row of one bay under a bay is a leg: its column is held by aLegIsOnePlainColumnOnItsOuterSide.
                for (int length = 2; length <= 7; length++) {
                    var stations = new TreeSet<Double>();
                    for (int i = 0; i < length; i++) {
                        int neighbours = (i > 0 ? 1 << negative : 0) | (i + 1 < length ? 1 << positive : 0) | 1 << 1;
                        int position = origin + i;
                        var posts = facadePosts(RackGeometry.members(gridRowFrame(neighbours, axis, position - origin)), axis);
                        for (var post : posts) {
                            double low = post[axis], high = post[axis + 3];
                            // Every post is centred on a line of the grid: a seam, or the run's end.
                            if (low == 0 && high == HALF_STOUT) stations.add((double) position);
                            else if (low == 1 - HALF_STOUT && high == 1) stations.add(position + 1.0);
                            else fail("A post stands on a seam or at the run's end: " + low + " to " + high);
                        }
                    }
                    assertTrue(stations.size() >= 2);
                    assertEquals(origin, stations.first(), 1e-9);
                    assertEquals(origin + length, stations.last(), 1e-9);
                    double previous = stations.first();
                    for (double station : stations) {
                        assertTrue(station - previous <= 2 + 1e-9, "Unsupported span along " + axis + ": " + stations);
                        previous = station;
                    }
                }
            }
        }
    }

    @Test
    void gridSteelClearsBothSeamDirectionsAndAnOrdinaryPipeOrRiser() {
        for (int side : new int[]{WEST, NORTH}) {
            double[] point = side == WEST ? new double[]{.2, .5, .8} : new double[]{.8, .5, .2};
            var aim = RackGeometry.aim(GRID, List.of(), .95, point, 1 << side, List.of());
            assertNotNull(aim);
            assertEquals(side, RackGeometry.seamSide(aim.option()));
            var wide = laid(GRID, aim.option(), PipeSizes.drawn(.95), 1 << aim.open() | 1 << aim.through());
            assertGridOpening(gridFrame(1 << side | 1 << 1, 1, 1), List.of(wide), List.of(), "seam owner " + side);
            assertGridOpening(gridFrame(1 << (side ^ 1) | 1 << 1, 1, 1), List.of(), List.of(wide), "seam flank " + side);
        }
        var middle = gridFrame(63, 1, 1);
        assertGridOpening(middle, List.of(laid(GRID, 0, 46 / 64.0, 3 << NORTH)), List.of(), "horizontal tier");
        assertGridOpening(middle, List.of(laid(GRID, 0, 46 / 64.0, 3)), List.of(), "centre riser");
    }

    @Test
    void aSetbackPlacesTransferSteelBelowTheUpperPostsAndSleepsTheLine() {
        var complete = new RackGeometry.Neighbours() {
            @Override public RackGeometry.Rack rack(int face) { return GRID; }
            @Override public RackGeometry.Rack diagonal(int first, int second) { return GRID; }
        };
        // At an odd place the bay's own interior post stands at its other corner: the north-west one is the upper tier's alone.
        var interior = RackGeometry.framed(GRID, RackGeometry.gridSteel(complete, complete, 3, 3, 0, 0), RackGeometry.BEAM_TOP);
        var above = RackGeometry.gridSteel(complete, face -> face == WEST || face == NORTH ? null : GRID, 3, 3, 0, 0);
        var setback = RackGeometry.framed(GRID, above, RackGeometry.BEAM_TOP);
        assertFalse(RackGeometry.members(interior).stream()
                .anyMatch(box -> box[0] == 0 && box[2] == 0 && box[3] == HALF_STOUT && box[5] == HALF_STOUT && box[1] < .125 && box[4] == POST_HEAD));
        assertTrue(RackGeometry.members(setback).stream()
                .anyMatch(box -> box[0] == 0 && box[2] == 0 && box[3] == HALF_STOUT && box[5] == HALF_STOUT && box[1] < .125 && box[4] == POST_HEAD),
                "A lower interior bay carries the outside post of a narrower upper tier");

        var pipe = laid(GRID, 0, .25, 3 << NORTH);
        var bottom = RackGeometry.envelope(setback, pipe).getFirst()[1];
        var shoe = RackGeometry.members(setback, List.of(pipe), List.of(), 0).stream()
                .anyMatch(box -> box[1] == 0 && Math.abs(box[4] - bottom) < 1e-9);
        assertTrue(shoe, "A shoe on the girder holds the laid line");
    }

    @Test
    void stackedWideOpeningClearsBothHalvesAtTheIntermediateTier() {
        for (int seam : new int[]{WEST, NORTH}) {
            int across = LineGeometry.axis(seam);
            var owner = seam == WEST ? new Cell(2, 0, 1) : new Cell(1, 0, 2);
            var companion = owner.step(seam);
            var pipe = RackGeometry.seamLane(seam, .95);
            var world = twoTierGrid();
            for (int upperMask : new int[]{1, 2, 3}) {
                var occupied = new HashMap<>(world);
                if ((upperMask & 1) == 0) occupied.remove(owner.step(1));
                if ((upperMask & 2) == 0) occupied.remove(companion.step(1));
                var ownerRack = gridFrame(occupied, owner);
                var companionRack = gridFrame(occupied, companion);
                assertPortalClear(ownerRack, List.of(pipe), List.of(), across, false);
                assertPortalClear(companionRack, List.of(), List.of(pipe), across, true);
            }

            int arms = 1 << (seam ^ 1);
            var single = gridFrame(arms, companion.x(), companion.z());
            var singleSteel = RackGeometry.members(single, List.of(), List.of(pipe), 0);
            assertTrue(singleSteel.stream().anyMatch(box -> box[across] < .5 && box[across + 3] > .5 && box[4] <= SILL + 1e-9),
                    "An unstacked rack can keep a girder where its pipe leaves room");

            for (int side : new int[]{seam, seam ^ 1}) {
                var upper = gridFrame(1 << side | 1, 2, 2);
                var steel = RackGeometry.members(upper, List.of(), List.of(), 1 << side);
                // The bay over a wide line gives the opening its whole height: its frame hangs there.
                assertFalse(steel.stream().anyMatch(box -> box[across] < .5 && box[across + 3] > .5));
            }
        }
    }

    private static void assertPortalClear(RackGeometry.Rack rack, List<RackGeometry.Lane> own,
                                          List<RackGeometry.Lane> spanning, int across, boolean companion) {
        double[] aperture = {0, .125, 0, 1, 1, 1};
        if (companion) aperture[across] = COLUMN;
        else aperture[across + 3] = 1 - COLUMN;
        assertFalse(RackGeometry.members(rack, own, spanning, 0).stream().anyMatch(box -> overlaps(box, aperture)),
                "The intermediate aperture has no collision across either bay");
        assertFalse(RackGeometry.polygons(rack, own, spanning, 0).stream().anyMatch(polygon -> overlaps(bounds(polygon.positions()), aperture)),
                "The intermediate aperture has no drawn girder, brace or post");
    }

    @Test
    void wideBlindFlangeRecessesBehindAlignedUpperAndLowerPosts() {
        for (int side : new int[]{WEST, NORTH}) {
            int across = side == WEST ? 0 : 2;
            int along = across ^ 2;
            int forward = side == WEST ? SOUTH : EAST;
            var owner = side == WEST ? new Cell(2, 0, 1) : new Cell(1, 0, 2);
            var world = twoTierGrid();
            var rack = gridFrame(world, owner);
            var open = RackGeometry.seamLane(side, .95);
            var lane = new RackGeometry.Lane(open.option(), open.width(), open.arms(), 1 << forward, open.outside());
            var steel = RackGeometry.members(rack, List.of(lane), List.of(), 0);
            var roof = RackGeometry.members(gridFrame(world, owner.step(1)), List.of(), List.of(), 1 << side);
            assertTrue(steel.stream().anyMatch(box -> box[4] == POST_HEAD && box[1] < PEDESTAL && box[along] == 0
                            && box[along + 3] == HALF_STOUT && box[across] == 1 - HALF_STOUT && box[across + 3] == 1),
                    "The lower tier keeps its column at the corner");
            assertTrue(roof.stream().anyMatch(box -> box[4] <= SILL + 1e-9 && box[across] >= .75
                    && box[across + 3] <= 1 && box[along + 3] > .5), "The upper tier's outside girder is continuous beside the opening");
            assertEquals(0, RackGeometry.envelope(rack, lane).getFirst()[along]);
            var visible = RackGeometry.drawnEnvelope(rack, lane).getFirst();
            assertTrue(visible[along] > COLUMN);
            assertEquals(1, visible[along + 3]);
            assertEquals(visible[along], RackGeometry.boxes(rack, lane).getFirst()[along]);
            assertEquals(visible[along], RackGeometry.laneSlice(rack, lane, false, RenderDetail.NORMAL, 0, 0).stream()
                    .map(polygon -> bounds(polygon.positions())[along]).min(Double::compareTo).orElseThrow(), 1e-9);

            var obstacles = RackGeometry.flangeObstacles(rack, List.of(lane), List.of(), 0, lane, null);
            var flange = RackGeometry.gridFlanges(rack, lane, owner.x(), 1, owner.z(), obstacles);
            assertEquals(1 << (forward ^ 1), flange.blind(), "The blind flange fits behind the aligned column");
            assertEquals(visible[along], RackGeometry.gridFlangePolygons(rack, lane, flange, RenderDetail.NORMAL).stream()
                    .map(polygon -> bounds(polygon.positions())[along]).min(Double::compareTo).orElseThrow(), 1e-3);

            var joined = new RackGeometry.Lane(open.option(), open.width(), open.arms(), open.arms(), open.outside());
            assertArrayEquals(RackGeometry.envelope(rack, joined).getFirst(), RackGeometry.drawnEnvelope(rack, joined).getFirst());
        }
    }

    /** A bay on something solid lies on its concrete sill; a hanging bay, and one on a rack, hangs its steel frame under its floor. */
    @Test
    void aHangingBayHasNoConcrete() {
        for (int neighbours : new int[]{0, 1 << 4, 1 << 2 | 1 << 3 | 1 << 4 | 1 << 5}) for (int x = 0; x < 2; x++) {
            var standing = footed(neighbours, x, true);
            var hanging = footed(neighbours, x, false);
            assertFalse(standing.hung());
            assertTrue(hanging.hung());
            assertTrue(concrete(standing) > 0, "it lies on its sill");
            assertEquals(0, concrete(hanging), "it hangs");
            assertEquals(-SHOE, RackGeometry.polygons(hanging, List.of()).stream().mapToDouble(p -> bounds(p.positions())[4]).max().orElseThrow(), 1e-6, "its frame's top lies a shoe under its floor");
            assertEquals(-SHOE - FRAME_DEPTH, RackGeometry.polygons(hanging, List.of()).stream().mapToDouble(p -> bounds(p.positions())[1]).min().orElseThrow(), 1e-6, "its frame hangs under it");
            // Over another bay nothing is asked of what lies under that.
            assertFalse(footed(neighbours | 1, x, false).hung());
            assertEquals(0, concrete(footed(neighbours | 1, x, false)));
        }
        // What stands under the cell is kept from the last look where it is not known.
        RackGeometry.Neighbours unknown = new RackGeometry.Neighbours() {
            @Override
            public RackGeometry.Rack rack(int face) {
                return null;
            }

            @Override
            public boolean known(int face) {
                return face != 0;
            }
        };
        int hung = footed(0, 0, false).steel();
        assertTrue(RackGeometry.framed(GRID, RackGeometry.gridSteel(unknown, face -> null, 0, 0, hung, 0), RackGeometry.BEAM_TOP).hung());
        assertFalse(RackGeometry.framed(GRID, RackGeometry.gridSteel(unknown, face -> null, 0, 0, 0, 0), RackGeometry.BEAM_TOP).hung());
    }

    private static RackGeometry.Rack footed(int neighbours, int x, boolean footing) {
        var around = new RackGeometry.Neighbours() {
            @Override
            public RackGeometry.Rack rack(int face) {
                return (neighbours & 1 << face) != 0 ? GRID : null;
            }

            @Override
            public boolean footing() {
                return footing;
            }
        };
        return RackGeometry.framed(GRID, RackGeometry.gridSteel(around, face -> null, x, 0, 0, 0), RackGeometry.BEAM_TOP);
    }

    private static long concrete(RackGeometry.Rack rack) {
        return RackGeometry.polygons(rack, List.of()).stream().filter(p -> p.material() == Mesh.Material.CONCRETE).count();
    }

    /** A bay with grid bays beyond the faces in {@code neighbours}; a bay with one above sees the same footprint up there. */
    private static RackGeometry.Rack gridFrame(int neighbours, int x, int z) {
        RackGeometry.Neighbours around = face -> (neighbours & 1 << face) != 0 ? GRID : null;
        RackGeometry.Neighbours above = (neighbours & 1 << 1) != 0 ? around : face -> null;
        int steel = RackGeometry.gridSteel(around, above, x, z, 0, 0);
        return RackGeometry.framed(GRID, steel, RackGeometry.BEAM_TOP);
    }

    private static RackGeometry.Rack gridRowFrame(int neighbours, int axis, int position) {
        return gridFrame(neighbours, axis == 0 ? position : 0, axis == 2 ? position : 0);
    }

    private static Map<Cell, RackGeometry.Rack> twoTierGrid() {
        var world = new HashMap<Cell, RackGeometry.Rack>();
        for (int y = 0; y < 2; y++)
            for (int x = 1; x <= 2; x++)
                for (int z = 1; z <= 2; z++) world.put(new Cell(x, y, z), GRID);
        return world;
    }

    private static RackGeometry.Rack gridFrame(Map<Cell, RackGeometry.Rack> world, Cell cell) {
        int alignment = RackGeometry.gridAlignments(world.keySet(), 0, 0).getOrDefault(cell, 0);
        int steel = RackGeometry.gridSteel(around(world, cell), around(world, cell.step(1)), cell.x(), cell.z(), 0, alignment);
        return RackGeometry.framed(GRID, steel, RackGeometry.BEAM_TOP);
    }

    private static double[] stationQuarter(Cell cell, double lowY, double highY) {
        double lowX = (cell.x() & 1) == 0 ? 0 : 1 - HALF_STOUT;
        double lowZ = (cell.z() & 1) == 0 ? 0 : 1 - HALF_STOUT;
        return new double[]{lowX, lowY, lowZ, lowX + HALF_STOUT, highY, lowZ + HALF_STOUT};
    }

    private static boolean overlaps(double[] first, double[] second) {
        for (int axis = 0; axis < 3; axis++)
            if (first[axis + 3] <= second[axis] || second[axis + 3] <= first[axis]) return false;
        return true;
    }

    private static List<double[]> facadePosts(List<double[]> members, int axis) {
        return members.stream().filter(box -> box[1] < PEDESTAL && box[4] == POST_HEAD && box[axis ^ 2] == 0).toList();
    }

    /** A girder's half at a seam, by its footprint at the floor: from the seam to the edge of its section, between the outside girders. */
    private static void assertGridGirder(List<double[]> members, int along, double crossLow, double crossHigh) {
        int across = along ^ 2;
        var section = members.stream().filter(box -> box[along] == HALF_COLUMN && box[along + 3] == 1 - HALF_COLUMN
                && box[across] == crossLow && box[across + 3] == crossHigh && box[1] == 0 && box[4] <= SILL + 1e-9).toList();
        assertEquals(1, section.size(), "One half of the bent lies on each side of the seam");
    }

    private static void assertGridOpening(RackGeometry.Rack rack, List<RackGeometry.Lane> own,
                                          List<RackGeometry.Lane> spanning, String label) {
        var openings = new ArrayList<double[]>();
        for (var lane : own) openings.addAll(RackGeometry.envelope(rack, lane));
        for (var lane : spanning) {
            var step = LineGeometry.STEPS[RackGeometry.seamSide(lane.option())];
            for (var box : RackGeometry.envelope(rack, lane)) {
                for (int axis = 0; axis < 3; axis++) {
                    box[axis] -= step[axis];
                    box[axis + 3] -= step[axis];
                }
                openings.add(box);
            }
        }
        var solid = RackGeometry.members(rack, own, spanning, 0);
        var mesh = RackGeometry.polygons(rack, own, spanning, 0);
        assertFalse(solid.isEmpty(), label + " still has a solid frame");
        assertFalse(mesh.isEmpty(), label + " still draws a frame");
        for (var opening : openings) {
            for (var box : solid) assertGridClear(box, opening, label + " collision");
            for (var polygon : mesh) assertGridClear(bounds(polygon.positions()), opening, label + " mesh");
        }
    }

    private static void assertGridClear(double[] member, double[] opening, String label) {
        // The low shoe bears on the pipe without entering its body.
        if (member[4] <= opening[1] + 1e-9 && member[4] < 3 / 32.0) return;
        for (int axis = 0; axis < 3; axis++)
            if (member[axis + 3] <= opening[axis] - RackGeometry.CLEARANCE + 1e-9
                    || member[axis] >= opening[axis + 3] + RackGeometry.CLEARANCE - 1e-9) return;
        fail(label + ": " + Arrays.toString(member) + " intrudes into the opening around " + Arrays.toString(opening));
    }

    @Test
    void aLineTakesThePositionsItsSizeNeedsAndRestsOnTheBeam() {
        assertEquals(1, RackGeometry.width(.168), "6 inch");
        assertEquals(2, RackGeometry.width(.356), "14 inch");
        assertEquals(3, RackGeometry.width(.508), "20 inch");
        assertEquals(4, RackGeometry.width(.711), "28 inch");
        assertTrue(RackGeometry.width(PipeSizes.MAX_OUTSIDE) > RackGeometry.MAX_WIDTH, "32 inch is not laid on racks (RD10)");
        for (int width = 1; width <= RackGeometry.MAX_WIDTH; width++) assertEquals(width, RackGeometry.width(RackGeometry.largest(width)));
        assertEquals(14, RackGeometry.height(.0625), "2 inch: 14/32");
        assertEquals(16, RackGeometry.height(.168), "6 inch: 16/32");
        assertEquals(19, RackGeometry.height(.356), "14 inch: 19/32");
        assertEquals(22, RackGeometry.height(.508), "20 inch: 22/32");
        for (int code = 1; code <= 47; code++) {
            double od = PipeSizes.outsideOf(code), bottom = RackGeometry.height(od) / 32.0 - od / 2;
            if (RackGeometry.height(od) == 16 && code > 36) {
                // Too large to rest on the beam within the block: at mid-height on a lowered beam, as support P1.
                assertTrue(RackGeometry.top(od) <= 1, code + " fits its block");
                assertTrue(RackGeometry.beam(List.of(lane(RackGeometry.option(0, RackGeometry.TIER), 4, 1 << NORTH | 1 << SOUTH, code))) * 2 / 64.0 <= bottom + 1e-9, code + " on its beam");
            } else {
                assertTrue(bottom >= 13 / 32.0 - 1e-9 && bottom < 14 / 32.0, code + " rests on the beam: bottom " + bottom);
                assertTrue(RackGeometry.top(od) + RackGeometry.CLEARANCE <= 1 + 1e-9, code + " clears the block's top");
            }
        }
    }

    @Test
    void crossingLevelsClearTheLinesTheyPass() {
        assertTrue(RackGeometry.clears(.273, .168), "a 6 inch crossing passes over a 10 inch line");
        assertFalse(RackGeometry.clears(.3238, .168), "but not over a 12 inch one");
        for (int code = 1; code <= 36; code++) assertTrue(RackGeometry.clearsUnder(PipeSizes.outsideOf(code), RackGeometry.largest(1)), code + " rests over the lower level");
        assertFalse(RackGeometry.clearsUnder(PipeSizes.outsideOf(47), .0625), "a line on a lowered beam closes the lower level");
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        var wide = List.of(lane(RackGeometry.option(0, RackGeometry.TIER), 4, 1 << NORTH | 1 << SOUTH, 47));
        assertFalse(RackGeometry.open(rack, wide, RackGeometry.crossing(RackGeometry.ABOVE), 1, .0625));
        assertFalse(RackGeometry.open(rack, wide, RackGeometry.crossing(RackGeometry.BELOW), 1, .0625));
        var small = List.of(lane(RackGeometry.option(1, RackGeometry.TIER), 1, 1 << NORTH | 1 << SOUTH, 11));
        assertTrue(RackGeometry.open(rack, small, RackGeometry.crossing(RackGeometry.ABOVE), 1, .168));
        assertTrue(RackGeometry.open(rack, small, RackGeometry.crossing(RackGeometry.BELOW), 1, .168));
    }

    @Test
    void aFlatExitClosesThePositionsBetweenItAndItsSide() {
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        // Facing north, the right is east: a lane at position 1 entering from the back (south) leaving flat to the east.
        var flat = lane(RackGeometry.option(1, RackGeometry.TIER), 1, 1 << SOUTH | 1 << EAST, 11);
        assertEquals(0b1110, RackGeometry.taken(rack, List.of(flat)));
        assertTrue(RackGeometry.fits(rack, List.of(flat), lane(RackGeometry.option(0, RackGeometry.TIER), 1, 1 << NORTH | 1 << SOUTH, 11)));
        assertFalse(RackGeometry.fits(rack, List.of(flat), lane(RackGeometry.option(3, RackGeometry.TIER), 1, 1 << NORTH | 1 << SOUTH, 11)));
        assertFalse(RackGeometry.fits(rack, List.of(lane(RackGeometry.option(3, RackGeometry.TIER), 1, 1 << NORTH | 1 << SOUTH, 11)), flat), "nor passes over one");
        assertTrue(RackGeometry.fits(rack, List.of(lane(RackGeometry.option(3, RackGeometry.TIER), 1, 1 << NORTH | 1 << SOUTH, 11)),
                lane(RackGeometry.option(1, RackGeometry.ABOVE), 1, 1 << SOUTH | 1 << EAST, 11)), "over it instead");
        assertFalse(RackGeometry.fits(rack, List.of(), lane(RackGeometry.option(0, RackGeometry.TIER), 4, 1 << SOUTH | 1 << EAST, 47)), "a line on a lowered beam cannot leave flat over the stringer");
    }

    @Test
    void everyPairOfLanesInACellKeepsItsClearance() {
        double worst = Double.MAX_VALUE;
        for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.VERTICAL; corner++) {
            var rack = new RackGeometry.Rack(NORTH, corner);
            var lanes = lanes(rack);
            var shapes = new ArrayList<List<double[][]>>();
            for (var lane : lanes) shapes.add(segments(rack, lane));
            for (int i = 0; i < lanes.size(); i++)
                for (int j = i + 1; j < lanes.size(); j++) {
                    var a = lanes.get(i);
                    var b = lanes.get(j);
                    if (!RackGeometry.fits(rack, List.of(a), b)) continue;
                    double gap = distance(shapes.get(i), shapes.get(j)) - a.diameter() / 2 - b.diameter() / 2;
                    worst = Math.min(worst, gap);
                    // Each chord spans 1/32 of a quarter turn: it lies at most 1 mm inside the bend it stands for.
                    assertTrue(gap >= RackGeometry.CLEARANCE - 1e-3, "corner " + corner + ": " + a + " and " + b + " gap " + gap);
                }
        }
        assertEquals(RackGeometry.CLEARANCE, worst, 1e-3, "the narrowest gap is the clearance the positions are sized for");
    }

    /**
     * The steel each lane is checked against: every bent whole and stacked, on the ground, its braces both ways; and
     * every bent half of a shared one, a rack beside it on the right (the middle column), standing on a rack.
     */
    private static final int[] FRAMES = {
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.END_BACK | RackGeometry.END_FRONT | RackGeometry.STACKED | RackGeometry.GROUNDED | RackGeometry.RISING,
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.END_BACK | RackGeometry.END_FRONT | RackGeometry.STACKED | RackGeometry.GROUNDED,
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.RIGHT_JOINED | RackGeometry.RISING};
    /**
     * A tower cell's steel: whole frames at both ends on the ground, braces both ways; a shared frame at each face, a tower
     * beside it on the left; and a frame at its top end only.
     */
    private static final int[] TOWER_FRAMES = {
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.END_BACK | RackGeometry.END_FRONT | RackGeometry.GROUNDED | RackGeometry.RISING,
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.END_BACK | RackGeometry.END_FRONT | RackGeometry.GROUNDED,
            RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.LEFT_JOINED | RackGeometry.RISING,
            RackGeometry.BENT_FRONT | RackGeometry.END_FRONT};

    private static int[] frames(int corner) {
        return corner == RackGeometry.VERTICAL ? TOWER_FRAMES : FRAMES;
    }

    @Test
    void everyLaneStaysInItsBlockAndClearOfTheSteel() {
        for (int facing : new int[]{NORTH, SOUTH, WEST, EAST})
            for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.VERTICAL; corner++) {
                var geometry = new RackGeometry.Rack(facing, corner);
                for (var alone : lanes(geometry))
                    for (int joined : corner == RackGeometry.VERTICAL ? new int[]{0, alone.arms()} : new int[]{0})
                    for (int steel : frames(corner)) {
                        // A tower's guide stops and lugs stand on the lanes that go on through its faces: joined there.
                        var lane = new RackGeometry.Lane(alone.option(), alone.width(), alone.arms(), joined, alone.outside());
                        var rack = new RackGeometry.Rack(facing, corner, steel, RackGeometry.beam(geometry, List.of(lane)));
                        double r = lane.diameter() / 2;
                        // A resting line touches its beam; a chord lies at most 1 mm inside the bend it stands for. A brace
                        // is a square bar: clear of the line by its half diagonal.
                        for (var segment : segments(rack, lane))
                            for (var member : RackGeometry.steelwork(rack, List.of(lane)).drawn()) {
                                double gap = member.bar() ? segmentDistance(segment[0], segment[1], member.a(), member.b()) - member.width() / Math.sqrt(2)
                                        : boxDistance(segment, new double[]{member.a()[0], member.a()[1], member.a()[2], member.b()[0], member.b()[1], member.b()[2]});
                                assertTrue(gap >= r - 1e-3, "facing " + facing + " shape " + corner + " steel " + steel + ": " + lane + " runs into the steel at "
                                        + java.util.Arrays.toString(member.a()) + " " + java.util.Arrays.toString(member.b()));
                            }
                        for (var polygon : RackGeometry.lane(rack, lane)) {
                            var p = polygon.positions();
                            for (int v = 0; v < p.length; v++) assertTrue(p[v] >= -1e-9 && p[v] <= 1 + 1e-9, lane + " leaves its block");
                        }
                    }
            }
    }

    @Test
    void everyFlangeStandsClearOfTheSteel() {
        // Owner 2026-10-26, "Staggered, off steel": an open end's blind flange stands in off the steel at its face, a
        // spool's flange pair where no brace or bent comes near it. No flange or bolt reaches into a member, between
        // bents (no bent, a light frame) as well as at them.
        int[] frames = {FRAMES[0], FRAMES[1], FRAMES[2], 0, RackGeometry.LEFT_JOINED | RackGeometry.RIGHT_JOINED | RackGeometry.STACKED};
        int[] towers = {TOWER_FRAMES[0], TOWER_FRAMES[1], TOWER_FRAMES[2], TOWER_FRAMES[3], 0};
        int spools = 0;
        for (int facing : new int[]{NORTH, EAST})
            for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.VERTICAL; corner++)
                for (var alone : lanes(new RackGeometry.Rack(facing, corner)))
                    for (int joined : new int[]{0, alone.arms()})
                        for (int steel : corner == RackGeometry.VERTICAL ? towers : frames) {
                            var lane = new RackGeometry.Lane(alone.option(), alone.width(), alone.arms(), joined, alone.outside());
                            var rack = new RackGeometry.Rack(facing, corner, steel, RackGeometry.beam(new RackGeometry.Rack(facing, corner), List.of(lane)));
                            boolean spool = RackGeometry.spool(rack, lane, 3 * RackGeometry.position(lane.option()));
                            if (spool) spools++;
                            var members = RackGeometry.steelwork(rack, List.of(lane)).drawn();
                            for (var polygon : RackGeometry.lane(rack, lane, spool)) {
                                if (polygon.material() != Mesh.Material.FLANGE && polygon.material() != Mesh.Material.BOLT) continue;
                                var box = bounds(polygon.positions());
                                for (var member : members) {
                                    double grow = member.bar() ? member.width() : 0;
                                    double[] a = member.a(), b = member.b();
                                    if (Math.min(a[0], b[0]) - grow > box[3] || Math.max(a[0], b[0]) + grow < box[0] || Math.min(a[1], b[1]) - grow > box[4]
                                            || Math.max(a[1], b[1]) + grow < box[1] || Math.min(a[2], b[2]) - grow > box[5] || Math.max(a[2], b[2]) + grow < box[2]) continue;
                                    for (var p : samples(polygon)) {
                                        boolean inside = member.bar() ? segmentDistance(p, p, a, b) < member.width() / 2 - 1e-3
                                                : p[0] > a[0] + 1e-3 && p[0] < b[0] - 1e-3 && p[1] > a[1] + 1e-3 && p[1] < b[1] - 1e-3 && p[2] > a[2] + 1e-3 && p[2] < b[2] - 1e-3;
                                        assertFalse(inside, "facing " + facing + " shape " + corner + " steel " + steel + (spool ? " spool" : "") + ": " + lane + "'s "
                                                + polygon.material() + " at " + java.util.Arrays.toString(p) + " in the steel at " + java.util.Arrays.toString(a) + " " + java.util.Arrays.toString(b));
                                    }
                                }
                            }
                        }
        assertTrue(spools > 0, "spools drawn");
    }

    @Test
    void theSteelStaysInItsBlockAndClearOverTheTierOfTheLinesAtTheSides() {
        // Over the beam's top only the columns and braces of the sides stand, within 3.75/32 m of them: tier lines keep
        // from about 4.26/32 m (a 6" line on an outer position).
        for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.TEE; corner++)
            for (int steel : FRAMES) {
                var rack = new RackGeometry.Rack(NORTH, corner, steel, RackGeometry.BEAM_TOP);
                for (var member : RackGeometry.steelwork(rack, List.of()).drawn()) {
                    double[] a = member.a(), b = member.b();
                    for (var p : new double[][]{a, b})
                        for (double v : p) assertTrue(v >= -1e-9 && v <= 1 + 1e-9, "shape " + corner + ": steel leaves its block");
                    double grow = member.bar() ? member.width() : 0;
                    double lowX = Math.min(a[0], b[0]) - grow, highX = Math.max(a[0], b[0]) + grow, lowZ = Math.min(a[2], b[2]) - grow, highZ = Math.max(a[2], b[2]) + grow;
                    if (Math.max(a[1], b[1]) <= 13 / 32.0 + 1e-9) continue;
                    assertTrue(highX <= 3.75 / 32 + 1e-9 || lowX >= 28.25 / 32 - 1e-9, "shape " + corner + ": steel over the tier between the sides, x " + lowX + " to " + highX);
                    // A junction's lines leave through its sides too: its columns keep to its corners.
                    if (rack.junction()) assertTrue(highZ <= 4 / 32.0 + 1e-9 || lowZ >= 28 / 32.0 - 1e-9, "shape " + corner + ": a column over the tier off the corners, z " + lowZ + " to " + highZ);
                }
            }
    }

    @Test
    void lanesMeetWhereTheirPointsCoincideWhateverTheFacing() {
        // Two racks in line north-south, facing the same way and opposite ways: each tier lane meets exactly one lane of
        // the next rack, the same positions seen from the world.
        for (int other : new int[]{NORTH, SOUTH}) {
            var near = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
            var far = new RackGeometry.Rack(other, RackGeometry.STRAIGHT);
            for (int code : CODES) {
                int width = RackGeometry.width(PipeSizes.outsideOf(code));
                for (int p = 0; p + width <= RackGeometry.POSITIONS; p++) {
                    int point = RackGeometry.point(near, RackGeometry.option(p, RackGeometry.TIER), width, PipeSizes.outsideOf(code), NORTH);
                    int meets = 0, at = -1;
                    for (int q = 0; q + width <= RackGeometry.POSITIONS; q++)
                        if (RackGeometry.point(far, RackGeometry.option(q, RackGeometry.TIER), width, PipeSizes.outsideOf(code), SOUTH) == point) {
                            meets++;
                            at = q;
                        }
                    assertEquals(1, meets, "position " + p + " of " + width);
                    assertEquals(other == NORTH ? p : RackGeometry.POSITIONS - width - p, at, "the numbering is a label only");
                }
            }
        }
    }

    @Test
    void cornerLanesKeepTheirOrderAndMeetTheNextRun() {
        // A run facing north turning east: the corner faces north and turns from its back to its right, into a run facing east.
        var corner = new RackGeometry.Rack(NORTH, RackGeometry.BACK_RIGHT);
        var next = new RackGeometry.Rack(EAST, RackGeometry.STRAIGHT);
        double od = PipeSizes.outsideOf(11);
        for (int p = 0; p < RackGeometry.POSITIONS; p++) {
            int option = RackGeometry.option(p, RackGeometry.TIER);
            assertTrue(RackGeometry.valid(corner, option, 1, 1 << SOUTH | 1 << EAST));
            assertFalse(RackGeometry.valid(corner, option, 1, 1 << SOUTH | 1 << NORTH), "a corner carries corner lanes only");
            int out = RackGeometry.point(corner, option, 1, od, EAST);
            assertEquals(out, RackGeometry.point(next, option, 1, od, WEST), "position " + p + " stays position " + p + " round the corner");
        }
        assertFalse(RackGeometry.valid(corner, RackGeometry.crossing(RackGeometry.ABOVE), 1, 1 << WEST | 1 << EAST), "no crossing in a corner");
        var members = RackGeometry.members(new RackGeometry.Rack(NORTH, RackGeometry.BACK_RIGHT));
        for (var box : members) assertFalse(box[0] >= 28 / 32.0 - 1e-9 && box[2] >= 28 / 32.0 - 1e-9 && box[1] == 0, "no column at the inner (south-east) corner");
        assertEquals(7, members.size(), "three columns, and a beam under the lines on each face");
    }

    @Test
    void aTeeTurnsItsBranchIntoTheRunAndPassesTheRunBehind() {
        // A run north-south, its branch east: the tee faces east. Its run lanes count their positions from the tee's back
        // (west); its turning lanes those of the branch, from its left (north).
        var tee = new RackGeometry.Rack(EAST, RackGeometry.TEE);
        var branch = new RackGeometry.Rack(EAST, RackGeometry.STRAIGHT);
        var run = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        double od = PipeSizes.outsideOf(11);
        int ns = 1 << NORTH | 1 << SOUTH, left = 1 << EAST | 1 << NORTH, right = 1 << EAST | 1 << SOUTH;
        int through = RackGeometry.option(0, RackGeometry.RUN), turnLeft = RackGeometry.option(0, RackGeometry.TURN_LEFT), turnRight = RackGeometry.option(3, RackGeometry.TURN_RIGHT);
        assertTrue(RackGeometry.valid(tee, through, 1, ns) && RackGeometry.valid(tee, turnLeft, 1, left) && RackGeometry.valid(tee, turnRight, 1, right));
        assertFalse(RackGeometry.valid(tee, through, 1, left), "each leg its own faces");
        assertFalse(RackGeometry.valid(tee, RackGeometry.option(0, RackGeometry.TIER), 1, 1 << EAST | 1 << WEST), "nothing through the tee's back");
        assertTrue(RackGeometry.valid(tee, RackGeometry.option(1, RackGeometry.TURN_LEFT), 2, left), "a wide line turns too");
        // Points: the branch meets the next rack east as a straight cell does; the run lanes meet the run racks north and south.
        for (int p = 0; p < RackGeometry.POSITIONS; p++) {
            assertEquals(RackGeometry.point(branch, RackGeometry.option(p, RackGeometry.TIER), 1, od, EAST), RackGeometry.point(tee, RackGeometry.option(p, RackGeometry.TURN_LEFT), 1, od, EAST));
            assertEquals(RackGeometry.point(run, RackGeometry.option(p, RackGeometry.TIER), 1, od, NORTH), RackGeometry.point(tee, RackGeometry.option(p, RackGeometry.RUN), 1, od, NORTH), "run position " + p);
            // A left-turning lane lands mirrored across the branch on the north run, a right-turning one keeps its number on the south.
            assertEquals(RackGeometry.point(run, RackGeometry.option(RackGeometry.POSITIONS - 1 - p, RackGeometry.TIER), 1, od, NORTH), RackGeometry.point(tee, RackGeometry.option(p, RackGeometry.TURN_LEFT), 1, od, NORTH));
            assertEquals(RackGeometry.point(run, RackGeometry.option(p, RackGeometry.TIER), 1, od, SOUTH), RackGeometry.point(tee, RackGeometry.option(p, RackGeometry.TURN_RIGHT), 1, od, SOUTH));
        }
        // Room (J3): two run lanes on positions 0 and 1, two lanes turning left from branch 0 and 1, two right from 2 and 3.
        var lanes = new ArrayList<RackGeometry.Lane>();
        for (var lane : List.of(lane(RackGeometry.option(0, RackGeometry.RUN), 1, ns, 11), lane(RackGeometry.option(1, RackGeometry.RUN), 1, ns, 11),
                lane(RackGeometry.option(0, RackGeometry.TURN_LEFT), 1, left, 11), lane(RackGeometry.option(1, RackGeometry.TURN_LEFT), 1, left, 11),
                lane(RackGeometry.option(2, RackGeometry.TURN_RIGHT), 1, right, 11), lane(RackGeometry.option(3, RackGeometry.TURN_RIGHT), 1, right, 11))) {
            assertTrue(RackGeometry.fits(tee, lanes, lane), lane + " beside " + lanes);
            lanes.add(lane);
        }
        assertFalse(RackGeometry.fits(tee, List.of(lane(RackGeometry.option(2, RackGeometry.TURN_LEFT), 1, left, 11)), lane(RackGeometry.option(1, RackGeometry.TURN_RIGHT), 1, right, 11)),
                "a right-turning lane left of a left-turning one would cross its bend");
        assertFalse(RackGeometry.fits(tee, List.of(lane(RackGeometry.option(0, RackGeometry.TURN_RIGHT), 1, right, 11)), lane(RackGeometry.option(0, RackGeometry.RUN), 1, ns, 11)),
                "the run passes behind every turning lane's landing");
        assertFalse(RackGeometry.fits(tee, List.of(lane(RackGeometry.option(1, RackGeometry.TURN_LEFT), 2, left, 23)), lane(RackGeometry.option(2, RackGeometry.TURN_LEFT), 1, left, 11)), "no shared branch position");
        // Steel: columns stand from the ground (the beams from under the tier), at the tee's back only, so none stands in a bend.
        var columns = RackGeometry.members(tee).stream().filter(box -> box[1] == 0).toList();
        assertEquals(2, columns.size(), "two columns");
        for (var box : columns) assertTrue(box[3] <= 4 / 32.0 + 1e-9, "at the back (west): " + java.util.Arrays.toString(box));
    }

    // ---- aiming on the tier ----------------------------------------------------------------------------------------

    @Test
    void theFaceAndSlotNearestThePointAreAimed() {
        // Facing north, x is across from the left and the front (north) is at z 0.
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        assertEquals(new RackGeometry.Aim(RackGeometry.option(3, RackGeometry.TIER), NORTH, SOUTH, true), RackGeometry.aim(rack, List.of(), SMALL, new double[]{.8, .4, .1}));
        assertEquals(new RackGeometry.Aim(RackGeometry.option(0, RackGeometry.TIER), SOUTH, NORTH, true), RackGeometry.aim(rack, List.of(), SMALL, new double[]{.2, .4, .9}),
                "near the back: the line passes through the back and the lane ends open at the front");
        // A 14" line, two positions wide: the pair whose centre is nearest.
        var wide = RackGeometry.aim(rack, List.of(), PipeSizes.outsideOf(PipeSizes.code(.356)), new double[]{.5, .4, .1});
        assertEquals(2, RackGeometry.width(PipeSizes.outsideOf(PipeSizes.code(.356))));
        assertEquals(RackGeometry.option(1, RackGeometry.TIER), wide.option(), "positions 1 and 2, centred");
    }

    @Test
    void aTakenSlotGivesTheNearestFreeOneAndAFullCellTheNearestRefused() {
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        int along = 1 << NORTH | 1 << SOUTH;
        var lanes = new ArrayList<RackGeometry.Lane>(List.of(laid(rack, RackGeometry.option(3, RackGeometry.TIER), SIX, along)));
        assertEquals(new RackGeometry.Aim(RackGeometry.option(2, RackGeometry.TIER), NORTH, SOUTH, true), RackGeometry.aim(rack, lanes, SMALL, new double[]{.8, .4, .1}));
        for (int p = 0; p < 3; p++) lanes.add(laid(rack, RackGeometry.option(p, RackGeometry.TIER), SIX, along));
        assertEquals(new RackGeometry.Aim(RackGeometry.option(3, RackGeometry.TIER), NORTH, SOUTH, false), RackGeometry.aim(rack, lanes, SMALL, new double[]{.8, .4, .1}));
        assertNull(RackGeometry.aim(rack, List.of(), PipeSizes.MAX_OUTSIDE, new double[]{.5, .4, .1}), "a line too wide for racks");
    }

    @Test
    void aCornersArmFaceNearestThePointIsAimed() {
        // Facing east with its front-right corner: its lanes turn between the front (east) and the right (south).
        var corner = new RackGeometry.Rack(EAST, RackGeometry.FRONT_RIGHT);
        var nearSide = RackGeometry.aim(corner, List.of(), SMALL, new double[]{.4, .4, .95});
        assertTrue(nearSide.fits() && nearSide.through() == SOUTH && nearSide.open() == EAST && RackGeometry.level(nearSide.option()) == RackGeometry.TIER, "" + nearSide);
        var nearEnd = RackGeometry.aim(corner, List.of(), SMALL, new double[]{.95, .4, .4});
        assertTrue(nearEnd.fits() && nearEnd.through() == EAST && nearEnd.open() == SOUTH, "" + nearEnd);
    }

    @Test
    void aTeesBranchOrRunFaceIsAimedAndItsLaneSuitsTheLeg() {
        // Facing north: the run from the west to the east, the branch out of the north.
        var tee = new RackGeometry.Rack(NORTH, RackGeometry.TEE);
        var branch = RackGeometry.aim(tee, List.of(), SMALL, new double[]{.6, .4, .05});
        assertTrue(branch.fits() && branch.through() == NORTH && RackGeometry.level(branch.option()) != RackGeometry.RUN, "the branch: a turning lane " + branch);
        var run = RackGeometry.aim(tee, List.of(), SMALL, new double[]{.95, .4, .85});
        assertTrue(run.fits() && run.through() == EAST && run.open() == WEST && RackGeometry.level(run.option()) == RackGeometry.RUN, "the run, far from the branch: " + run);
        for (var aim : List.of(branch, run))
            assertTrue(RackGeometry.valid(tee, aim.option(), 1, 1 << aim.through() | 1 << aim.open()), "suits its leg: " + aim);
    }

    // ---- groups of directional racks (saved worlds) ------------------------------------------------------------------

    @Test
    void straightRacksSideBySideJoinAndStandBentsAtTheirRunsEnds() {
        // Two racks wide and three long, every block facing north.
        var world = new HashMap<Cell, RackGeometry.Rack>();
        run(world, new Cell(0, 0, 2), NORTH, 3);
        run(world, new Cell(1, 0, 2), NORTH, 3);
        for (var cell : world.keySet()) {
            int steel = steel(world, cell);
            assertEquals(cell.x() == 0 ? RackGeometry.RIGHT_JOINED : RackGeometry.LEFT_JOINED, steel & (RackGeometry.LEFT_JOINED | RackGeometry.RIGHT_JOINED), cell + " joins the rack beside it");
            assertEquals(cell.z() != 1, (steel & 3) != 0, cell + " has a bent at the run's ends only");
        }
    }

    @Test
    void aTwoWideTurnNestsItsCornersOnTheDiagonalAndItsRunsEndAgainstThem() {
        // Two runs side by side going north, x 0 and 1, turning east into two runs at z 0 and 1: each turns at its own
        // corner, (0, 0) for the outer and (1, 1) for the inner (rack-7).
        var world = new HashMap<Cell, RackGeometry.Rack>();
        run(world, new Cell(0, 0, 3), NORTH, 3);
        run(world, new Cell(1, 0, 3), NORTH, 2);
        run(world, new Cell(1, 0, 0), EAST, 3);
        run(world, new Cell(2, 0, 1), EAST, 2);
        for (var corner : List.of(O, new Cell(1, 0, 1))) {
            world.put(corner, new RackGeometry.Rack(EAST, RackGeometry.FRONT_RIGHT));
            assertEquals(faces(SOUTH, EAST), RackGeometry.runs(world.get(corner)), corner + " turns from the south to the east");
        }
        for (var cell : List.of(new Cell(0, 0, 1), new Cell(1, 0, 2)))
            assertTrue((steel(world, cell) & RackGeometry.END_FRONT) != 0, cell + " ends against its corner with a whole bent");
        for (var cell : List.of(new Cell(1, 0, 0), new Cell(2, 0, 1)))
            assertTrue((steel(world, cell) & RackGeometry.END_BACK) != 0, cell + " starts from its corner with a whole bent");
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    // ---- vertical racks (VERTICAL_RACK_PLAN) ---------------------------------------------------------------------------

    private static final int DOWN = 0, UP = 1;

    @Test
    void aTowersLanesMeetTheRisersAndDropsOfAHorizontalRackStraight() {
        // L1: a tower's row stands at mid-depth, where a horizontal rack's mid-block riser leaves its top face and a drop
        // enters its bottom: each riser or drop meets exactly one tower lane of its width, the tower facing either way
        // along the rack's run.
        for (int facing : new int[]{NORTH, SOUTH}) {
            var below = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
            var tower = new RackGeometry.Rack(facing, RackGeometry.VERTICAL);
            for (int code : CODES) {
                double od = PipeSizes.outsideOf(code);
                int width = RackGeometry.width(od);
                for (int p = 0; p + width <= RackGeometry.POSITIONS; p++) {
                    int option = RackGeometry.option(p, RackGeometry.TIER);
                    assertTrue(RackGeometry.valid(below, option, width, 1 << SOUTH | 1 << UP), "a riser of " + width);
                    int riser = RackGeometry.point(below, option, width, od, UP), drop = RackGeometry.point(below, option, width, od, DOWN);
                    int meets = 0, at = -1;
                    for (int q = 0; q + width <= RackGeometry.POSITIONS; q++) {
                        int lane = RackGeometry.option(q, RackGeometry.TIER);
                        assertTrue(RackGeometry.valid(tower, lane, width, 1 << DOWN | 1 << UP));
                        if (RackGeometry.point(tower, lane, width, od, DOWN) == riser) {
                            meets++;
                            at = q;
                            assertEquals(drop, RackGeometry.point(tower, lane, width, od, UP), "the same lane meets a drop above it");
                        }
                    }
                    assertEquals(1, meets, "position " + p + " of " + width + ", tower facing " + facing);
                    assertEquals(facing == NORTH ? p : RackGeometry.POSITIONS - width - p, at);
                }
            }
        }
    }

    @Test
    void aTowerTakesItsTierLanesAndTheirExitsOnly() {
        var tower = new RackGeometry.Rack(NORTH, RackGeometry.VERTICAL);
        int straight = RackGeometry.option(0, RackGeometry.TIER);
        assertTrue(RackGeometry.valid(tower, straight, 4, 1 << DOWN | 1 << UP), "up the tower, any width");
        assertTrue(RackGeometry.valid(tower, straight, 4, 1 << DOWN | 1 << NORTH), "out of the front at mid-height, any width");
        assertTrue(RackGeometry.valid(tower, straight, 1, 1 << UP | 1 << SOUTH), "out of the back");
        assertTrue(RackGeometry.valid(tower, straight, 1, 1 << UP | 1 << WEST), "flat out of a side");
        assertFalse(RackGeometry.valid(tower, straight, 1, 1 << NORTH | 1 << SOUTH), "no lane without an arm on the run");
        assertFalse(RackGeometry.valid(tower, RackGeometry.option(0, RackGeometry.ABOVE), 1, 1 << DOWN | 1 << WEST), "nothing in front of the row");
        assertFalse(RackGeometry.valid(tower, RackGeometry.crossing(RackGeometry.ABOVE), 1, 1 << WEST | 1 << EAST), "no crossing in a tower");
        // The tower's points: the row across x at mid-depth (z 1/2), the lane's centre across.
        var lane = lane(RackGeometry.option(1, RackGeometry.TIER), 1, 1 << DOWN | 1 << UP, 11);
        var path = RackGeometry.path(tower, lane);
        assertArrayEquals(new double[]{13 / 32.0, 0, .5}, path.getFirst(), 1e-12);
        assertArrayEquals(new double[]{13 / 32.0, 1, .5}, path.getLast(), 1e-12);
        var front = RackGeometry.facePoint(tower, lane(RackGeometry.option(1, RackGeometry.TIER), 1, 1 << DOWN | 1 << NORTH, 11), NORTH);
        assertArrayEquals(new double[]{13 / 32.0, .5, 0}, front, 1e-12, "out of the front at mid-height");
        // A side exit closes the positions between it and its side, as on the tier.
        var flat = lane(RackGeometry.option(2, RackGeometry.TIER), 1, 1 << UP | 1 << WEST, 11);
        assertFalse(RackGeometry.fits(tower, List.of(lane), flat), "position 2 cannot leave west past position 1");
        assertTrue(RackGeometry.fits(tower, List.of(lane), lane(RackGeometry.option(2, RackGeometry.TIER), 1, 1 << UP | 1 << EAST, 11)), "but east it can");
        assertEquals(1, RackGeometry.runAxis(tower), "its run is up");
        assertEquals(2, RackGeometry.runAxis(new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT)));
    }

    @Test
    void upToFourRisersShareACellButNeverWithALanePassingAlongTheirLevel() {
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        var risers = new ArrayList<RackGeometry.Lane>();
        var drops = new ArrayList<RackGeometry.Lane>();
        for (int p = 0; p < RackGeometry.POSITIONS; p++) {
            var riser = lane(RackGeometry.option(p, RackGeometry.TIER), 1, 1 << (p % 2 == 0 ? SOUTH : NORTH) | 1 << UP, 11);
            assertTrue(RackGeometry.fits(rack, risers, riser), "riser " + p + " beside " + risers);
            risers.add(riser);
            var drop = lane(RackGeometry.option(p, RackGeometry.TIER), 1, 1 << SOUTH | 1 << DOWN, 11);
            assertTrue(RackGeometry.fits(rack, drops, drop), "drop " + p);
            drops.add(drop);
        }
        var one = List.of(risers.get(3));
        assertFalse(RackGeometry.fits(rack, one, lane(RackGeometry.crossing(RackGeometry.ABOVE), 1, 1 << WEST | 1 << EAST, 11)), "a crossing over a riser");
        assertFalse(RackGeometry.open(rack, one, RackGeometry.crossing(RackGeometry.ABOVE), 1, SMALL));
        assertTrue(RackGeometry.open(rack, one, RackGeometry.crossing(RackGeometry.BELOW), 1, SMALL), "the level below stays free");
        assertFalse(RackGeometry.fits(rack, one, lane(RackGeometry.option(0, RackGeometry.ABOVE), 1, 1 << SOUTH | 1 << WEST, 11)), "an arm over the tier beside a riser");
        assertFalse(RackGeometry.fits(rack, List.of(lane(RackGeometry.option(0, RackGeometry.ABOVE), 1, 1 << SOUTH | 1 << WEST, 11)), risers.get(3)), "nor the other way");
        assertTrue(RackGeometry.fits(rack, one, drops.get(0)), "a riser and a drop at other positions, as before");
        assertFalse(RackGeometry.fits(rack, one, lane(RackGeometry.option(3, RackGeometry.TIER), 1, 1 << NORTH | 1 << UP, 11)), "two risers on one position");
    }

    /** A tower of vertical cells facing {@code facing} at x {@code x}, z 0, from y {@code from} to {@code to}. */
    private static void tower(Map<Cell, RackGeometry.Rack> world, int x, int from, int to, int facing) {
        for (int y = from; y <= to; y++) world.put(new Cell(x, y, 0), new RackGeometry.Rack(facing, RackGeometry.VERTICAL));
    }

    private static int towerSteel(Map<Cell, RackGeometry.Rack> world, Cell cell) {
        return RackGeometry.steel(around(world, cell), world.get(cell), cell.y(), 0);
    }

    @Test
    void aTowerStandsAGuideFrameEveryThirdBlockAndWholeOnesAtItsEnds() {
        var world = new HashMap<Cell, RackGeometry.Rack>();
        tower(world, 0, 0, 7, NORTH);
        int mask = RackGeometry.BENT_BACK | RackGeometry.BENT_FRONT | RackGeometry.END_BACK | RackGeometry.END_FRONT | RackGeometry.GROUNDED;
        assertEquals(RackGeometry.BENT_BACK | RackGeometry.END_BACK | RackGeometry.GROUNDED, towerSteel(world, new Cell(0, 0, 0)) & mask, "the base: whole, on the ground");
        assertEquals(0, towerSteel(world, new Cell(0, 1, 0)) & mask);
        assertEquals(RackGeometry.BENT_FRONT, towerSteel(world, new Cell(0, 2, 0)) & mask, "half of the frame at y 3");
        assertEquals(RackGeometry.BENT_BACK, towerSteel(world, new Cell(0, 3, 0)) & mask, "its other half");
        assertEquals(RackGeometry.BENT_FRONT | RackGeometry.END_FRONT, towerSteel(world, new Cell(0, 7, 0)) & mask, "the top: whole");
        // A horizontal rack under it carries it; a tower beside it along its row joins it; a tower across it does not.
        world.put(new Cell(0, -1, 0), new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT));
        assertEquals(RackGeometry.END_BACK | RackGeometry.BENT_BACK, towerSteel(world, new Cell(0, 0, 0)) & mask, "on a rack: no pedestals");
        int under = steel(world, new Cell(0, -1, 0));
        assertTrue((under & RackGeometry.TOWER) != 0 && (under & RackGeometry.STACKED) != 0, "the rack under it stands posts up to its top");
        tower(world, 1, 0, 7, SOUTH);
        assertEquals(RackGeometry.RIGHT_JOINED, towerSteel(world, new Cell(0, 4, 0)) & (RackGeometry.LEFT_JOINED | RackGeometry.RIGHT_JOINED), "facing north, east is its right");
        tower(world, -1, 0, 7, EAST);
        assertEquals(0, towerSteel(world, new Cell(0, 4, 0)) & RackGeometry.LEFT_JOINED, "a tower across its row does not join it");
        // A straight run that meets a tower's foot ends there with a whole bent: the tower does not continue it.
        var run = new HashMap<Cell, RackGeometry.Rack>();
        run(run, new Cell(0, 0, 1), SOUTH, 3);
        tower(run, 0, 0, 3, EAST);
        assertTrue((steel(run, new Cell(0, 0, 1)) & (RackGeometry.END_FRONT | RackGeometry.END_BACK)) != 0, "the run ends against the tower with a whole bent");
    }

    @Test
    void aTowersSteelStaysInItsBlockAndCarriesItsLines() {
        for (int steel : TOWER_FRAMES) {
            var rack = new RackGeometry.Rack(NORTH, RackGeometry.VERTICAL, steel, RackGeometry.BEAM_TOP);
            for (var member : RackGeometry.steelwork(rack, List.of()).drawn())
                for (var p : new double[][]{member.a(), member.b()})
                    for (double v : p) assertTrue(v >= -1e-9 && v <= 1 + 1e-9, "steel " + steel + " leaves its block");
            assertFalse(RackGeometry.members(rack).isEmpty(), "legs and frames are solid");
        }
        // The lugs at the base carry a line rising straight through; a guide stop reaches each line that goes on.
        var straight = new RackGeometry.Lane(RackGeometry.option(1, RackGeometry.TIER), 1, 1 << DOWN | 1 << UP, 1 << DOWN | 1 << UP, 11);
        var base = new RackGeometry.Rack(NORTH, RackGeometry.VERTICAL, TOWER_FRAMES[0], RackGeometry.BEAM_TOP);
        assertEquals(RackGeometry.steelwork(base, List.of()).drawn().size() + 4, RackGeometry.steelwork(base, List.of(straight)).drawn().size(), "two lugs at the base, two stops at the top");
        assertFalse(RackGeometry.spool(base, straight, 3), "a tower's lines run welded: no spool flanges among its stops");
    }

    @Test
    void aimingAtATowerStartsThroughTheNearerEndAtTheNearestPosition() {
        // Facing north, the row runs west to east across x at z 1/2; the lower half aims down, the upper half up.
        var tower = new RackGeometry.Rack(NORTH, RackGeometry.VERTICAL);
        assertEquals(new RackGeometry.Aim(RackGeometry.option(3, RackGeometry.TIER), DOWN, UP, true), RackGeometry.aim(tower, List.of(), SMALL, new double[]{.8, .2, .5}));
        assertEquals(new RackGeometry.Aim(RackGeometry.option(0, RackGeometry.TIER), UP, DOWN, true), RackGeometry.aim(tower, List.of(), SMALL, new double[]{.2, .9, .5}));
        var taken = List.of(lane(RackGeometry.option(3, RackGeometry.TIER), 1, 1 << DOWN | 1 << UP, 4));
        assertEquals(new RackGeometry.Aim(RackGeometry.option(2, RackGeometry.TIER), DOWN, UP, true), RackGeometry.aim(tower, taken, SMALL, new double[]{.8, .2, .5}), "the nearest free one");
    }

    private static RackGeometry.Lane lane(int option, int width, int arms, int code) {
        return new RackGeometry.Lane(option, width, arms, 0, code);
    }

    /** Every lane the cell takes alone, at every option and arm pair, for each test size. */
    private static List<RackGeometry.Lane> lanes(RackGeometry.Rack rack) {
        var out = new ArrayList<RackGeometry.Lane>();
        for (int code : CODES) {
            int width = RackGeometry.width(PipeSizes.outsideOf(code));
            for (int option = 0; option < RackGeometry.OPTIONS; option++) {
                int w = RackGeometry.tier(option) ? width : 1;
                if (!RackGeometry.tier(option) && width != 1) continue;
                for (int a = 0; a < 6; a++)
                    for (int b = a + 1; b < 6; b++) {
                        int arms = 1 << a | 1 << b;
                        if (!RackGeometry.valid(rack, option, w, arms)) continue;
                        var lane = new RackGeometry.Lane(option, w, arms, 0, code);
                        if (RackGeometry.fits(rack, List.of(), lane)) out.add(lane);
                    }
            }
        }
        return out;
    }

    /** A lane's centre line as segments: its straights, and its bends in chords of 1/32 of a quarter turn each; a tee's lane on its leg. */
    private static List<double[][]> segments(RackGeometry.Rack cell, RackGeometry.Lane laid) {
        var leg = RackGeometry.leg(cell, laid);
        var rack = leg.rack();
        var lane = leg.lane();
        var path = RackGeometry.path(rack, lane);
        var out = new ArrayList<double[][]>();
        double od = lane.diameter();
        if (path.size() == 2) {
            out.add(new double[][]{path.get(0), path.get(1)});
            return out;
        }
        if (RackGeometry.tier(lane.option()) && rack.cornered()) {
            double[] da = LineGeometry.step(RackGeometry.first(rack, lane)), db = LineGeometry.step(RackGeometry.second(rack, lane)), corner = path.get(1);
            double bend = Math.abs(Mesh.dot(Mesh.sub(path.get(0), corner), da));
            var origin = Mesh.plus(corner, Mesh.scale(Mesh.plus(da, db), bend));
            arc(out, origin, Mesh.sub(path.get(0), origin), Mesh.sub(path.get(2), origin), Math.PI / 2);
            return out;
        }
        var end = new LineGeometry.End(od, false, 0, 0, true);
        var fitted = LineGeometry.fitted(path, end, end, od, RackGeometry.BEND);
        var points = fitted.points();
        int legs = fitted.lengths().length;
        double bend = fitted.bend() < 1.05 * od / 2 ? 0 : fitted.bend();
        double[] from = points.getFirst();
        for (int k = 0; k < legs; k++) {
            var dir = fitted.dirs()[k];
            var to = k == legs - 1 ? points.getLast() : Mesh.sub(points.get(k + 1), Mesh.scale(dir, bend * fitted.tans()[k + 1]));
            out.add(new double[][]{from, to});
            if (k == legs - 1) break;
            var next = fitted.dirs()[k + 1];
            if (bend == 0) {
                from = to;
                continue;
            }
            var inward = Mesh.unit(Mesh.sub(next, Mesh.scale(dir, Mesh.dot(next, dir))));
            var centre = Mesh.plus(to, Mesh.scale(inward, bend));
            var c = Mesh.cross(dir, next);
            double turn = Math.atan2(Math.sqrt(Mesh.dot(c, c)), Mesh.dot(dir, next));
            arc(out, centre, Mesh.sub(to, centre), Mesh.scale(dir, bend), turn);
            from = Mesh.plus(points.get(k + 1), Mesh.scale(next, bend * fitted.tans()[k + 1]));
        }
        return out;
    }

    /** Chords of the arc about {@code centre} from {@code u} (a radius vector) towards {@code v} (square to it, of the same length), through {@code turn}. */
    private static void arc(List<double[][]> out, double[] centre, double[] u, double[] v, double turn) {
        int chords = Math.max(4, (int) Math.ceil(turn / (Math.PI / 64)));
        double[] last = Mesh.plus(centre, u);
        for (int k = 1; k <= chords; k++) {
            double t = turn * k / chords;
            var p = Mesh.plus(centre, Mesh.plus(Mesh.scale(u, Math.cos(t)), Mesh.scale(v, Math.sin(t))));
            out.add(new double[][]{last, p});
            last = p;
        }
    }

    private static double distance(List<double[][]> a, List<double[][]> b) {
        double best = Double.MAX_VALUE;
        for (var s : a) for (var t : b) best = Math.min(best, segmentDistance(s[0], s[1], t[0], t[1]));
        return best;
    }

    /** The distance between segments pq and rs (closest points, clamped). */
    static double segmentDistance(double[] p, double[] q, double[] r, double[] s) {
        double[] d1 = Mesh.sub(q, p), d2 = Mesh.sub(s, r), w = Mesh.sub(p, r);
        double a = Mesh.dot(d1, d1), e = Mesh.dot(d2, d2), f = Mesh.dot(d2, w);
        double sc, tc;
        if (a < 1e-15 && e < 1e-15) return Math.sqrt(Mesh.dot(w, w));
        if (a < 1e-15) {
            sc = 0;
            tc = clamp(f / e);
        } else {
            double c = Mesh.dot(d1, w);
            if (e < 1e-15) {
                tc = 0;
                sc = clamp(-c / a);
            } else {
                double b = Mesh.dot(d1, d2), denom = a * e - b * b;
                sc = denom > 1e-15 ? clamp((b * f - c * e) / denom) : 0;
                tc = (b * sc + f) / e;
                if (tc < 0) {
                    tc = 0;
                    sc = clamp(-c / a);
                } else if (tc > 1) {
                    tc = 1;
                    sc = clamp((b - c) / a);
                }
            }
        }
        var between = Mesh.sub(Mesh.plus(p, Mesh.scale(d1, sc)), Mesh.plus(r, Mesh.scale(d2, tc)));
        return Math.sqrt(Mesh.dot(between, between));
    }

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
    }

    /** The box {@code {x0, y0, z0, x1, y1, z1}} round the points {@code positions}. */
    private static double[] bounds(double[] positions) {
        double[] out = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int v = 0; v < positions.length; v++) {
            out[v % 3] = Math.min(out[v % 3], positions[v]);
            out[3 + v % 3] = Math.max(out[3 + v % 3], positions[v]);
        }
        return out;
    }

    /** Points over a convex polygon: a grid eight to an edge on each triangle of its fan. */
    private static List<double[]> samples(Mesh.Polygon polygon) {
        var out = new ArrayList<double[]>();
        double[] p = polygon.positions();
        int n = 8;
        for (int k = 1; k + 1 < polygon.size(); k++)
            for (int i = 0; i <= n; i++)
                for (int j = 0; i + j <= n; j++) {
                    double s = i / (double) n, t = j / (double) n, r = 1 - s - t;
                    out.add(new double[]{r * p[0] + s * p[3 * k] + t * p[3 * k + 3], r * p[1] + s * p[3 * k + 1] + t * p[3 * k + 4], r * p[2] + s * p[3 * k + 2] + t * p[3 * k + 5]});
                }
        return out;
    }

    /** A segment's least distance to a box, sampled finely (the boxes are thin, the segments short). */
    private static double boxDistance(double[][] segment, double[] box) {
        double best = Double.MAX_VALUE;
        for (int k = 0; k <= 256; k++) {
            var p = Mesh.plus(segment[0], Mesh.scale(Mesh.sub(segment[1], segment[0]), k / 256.0));
            double dx = Math.max(0, Math.max(box[0] - p[0], p[0] - box[3])), dy = Math.max(0, Math.max(box[1] - p[1], p[1] - box[4])), dz = Math.max(0, Math.max(box[2] - p[2], p[2] - box[5]));
            best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        return best;
    }

    private static RackGeometry.Lane laid(RackGeometry.Rack rack, int option, double outside, int arms) {
        return new RackGeometry.Lane(option, RackGeometry.width(outside), arms, arms, PipeSizes.code(outside));
    }

    private static RackGeometry.Neighbours around(Map<Cell, RackGeometry.Rack> world, Cell cell) {
        return new RackGeometry.Neighbours() {
            @Override
            public RackGeometry.Rack rack(int face) {
                return world.get(cell.step(face));
            }

            @Override
            public RackGeometry.Rack diagonal(int first, int second) {
                return world.get(cell.step(first).step(second));
            }
        };
    }

    /** A straight run of racks facing {@code facing} from {@code from}, {@code length} blocks along it. */
    private static void run(Map<Cell, RackGeometry.Rack> world, Cell from, int facing, int length) {
        var at = from;
        for (int i = 0; i < length; i++, at = at.step(facing)) world.put(at, new RackGeometry.Rack(facing, RackGeometry.STRAIGHT));
    }

    private static int faces(int... faces) {
        int out = 0;
        for (int face : faces) out |= 1 << face;
        return out;
    }

    private static int steel(Map<Cell, RackGeometry.Rack> world, Cell cell) {
        var rack = world.get(cell);
        return RackGeometry.steel(around(world, cell), rack, LineGeometry.axis(rack.facing()) == 2 ? cell.z() : cell.x(), 0);
    }
}

package com.wormzjl.icheme.science.control;

import com.wormzjl.icheme.science.control.WallShapes.Panel;
import com.wormzjl.icheme.science.control.WallShapes.Rect;
import com.wormzjl.icheme.science.control.WallShapes.State;
import com.wormzjl.icheme.science.control.WallShapes.Wall;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The display wall's shape rules (control system brief 20, section 4.1, rules 1 to 5 and the size limits). */
class WallShapesTest {
    private static final int SOUTH = 0, WEST = 1, NORTH = 2, EAST = 3;
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    /** The cols by rows panels of a wall facing {@code facing} with its origin at (x, y, z). */
    private static List<Panel> block(int facing, int x, int y, int z, int cols, int rows) {
        var r = new Rect(facing, x, y, z, cols, rows);
        var out = new ArrayList<Panel>();
        for (int c = 0; c < cols; c++) for (int row = 0; row < rows; row++) out.add(r.cell(c, row));
        return out;
    }

    private static List<Panel> without(List<Panel> cells, Panel... gone) {
        var out = new ArrayList<>(cells);
        out.removeAll(List.of(gone));
        return out;
    }

    @Test
    void theOriginIsTheLowerLeftPanelSeenFromTheFrontForEachFacing() {
        // A viewer of a south-facing screen looks north: +x is on the right, so the origin is the least x.
        assertEquals(new Panel(0, 64, 5, SOUTH), WallShapes.components(block(SOUTH, 0, 64, 5, 3, 2)).getFirst().origin());
        // North-facing: the viewer looks south, +x on the left: the origin is the largest x.
        var north = WallShapes.components(List.of(new Panel(0, 64, 5, NORTH), new Panel(1, 64, 5, NORTH))).getFirst();
        assertEquals(new Panel(1, 64, 5, NORTH), north.origin());
        // East-facing: the viewer looks west, the right is north (-z): the origin is the largest z.
        var east = WallShapes.components(List.of(new Panel(3, 64, 0, EAST), new Panel(3, 64, 1, EAST))).getFirst();
        assertEquals(new Panel(3, 64, 1, EAST), east.origin());
        // West-facing: the viewer looks east, the right is south (+z): the origin is the least z.
        var west = WallShapes.components(List.of(new Panel(3, 64, 0, WEST), new Panel(3, 64, 1, WEST))).getFirst();
        assertEquals(new Panel(3, 64, 0, WEST), west.origin());
        assertEquals(2, west.bounds().cols());
        assertEquals(1, west.bounds().rows());
    }

    @Test
    void sizesFromTwoByOneToEightByFive() {
        assertEquals(State.WALL, WallShapes.components(block(SOUTH, 0, 0, 0, 2, 1)).getFirst().state());
        assertEquals(State.WALL, WallShapes.components(block(SOUTH, 0, 0, 0, 8, 5)).getFirst().state());
        assertEquals(State.TOO_SMALL, WallShapes.components(block(SOUTH, 0, 0, 0, 1, 1)).getFirst().state());
        assertEquals(State.TOO_SMALL, WallShapes.components(block(SOUTH, 0, 0, 0, 1, 3)).getFirst().state());
        assertEquals(State.TOO_LARGE, WallShapes.components(block(SOUTH, 0, 0, 0, 9, 1)).getFirst().state());
        assertEquals(State.TOO_LARGE, WallShapes.components(block(SOUTH, 0, 0, 0, 2, 6)).getFirst().state());
        var l = without(block(SOUTH, 0, 0, 0, 3, 2), new Panel(2, 1, 0, SOUTH));
        assertEquals(State.NOT_A_RECTANGLE, WallShapes.components(l).getFirst().state());
    }

    @Test
    void twoFacingsInOnePlaneNeverJoin() {
        var cells = new ArrayList<>(block(SOUTH, 0, 0, 0, 2, 1));
        cells.addAll(block(NORTH, 3, 0, 0, 2, 1)); // x 3 and 2: touches the south pair at x 1 | 2
        var components = WallShapes.components(cells);
        assertEquals(2, components.size());
        assertTrue(components.stream().allMatch(c -> c.state() == State.WALL));
        // Two parallel planes one block apart stay apart too.
        var parallel = new ArrayList<>(block(SOUTH, 0, 0, 0, 2, 1));
        parallel.addAll(block(SOUTH, 0, 0, 1, 2, 1));
        assertEquals(2, WallShapes.components(parallel).size());
    }

    @Test
    void ruleOneAWallWithNoRecordGetsOne() {
        var out = WallShapes.resolve(List.of(), block(SOUTH, 0, 64, 0, 4, 2));
        assertEquals(1, out.components().size());
        var c = out.components().getFirst();
        assertTrue(c.created());
        assertNull(c.record());
        assertEquals(new Rect(SOUTH, 0, 64, 0, 4, 2), c.next());
        // An L makes none.
        var l = WallShapes.resolve(List.of(), without(block(SOUTH, 0, 64, 0, 3, 2), new Panel(2, 65, 0, SOUTH)));
        assertFalse(l.components().getFirst().created());
    }

    @Test
    void ruleTwoTheRecordFollowsItsWallAndStaysWhileItIsNone() {
        var rect = new Rect(SOUTH, 0, 64, 0, 2, 1);
        var grown = new ArrayList<>(block(SOUTH, 0, 64, 0, 2, 1));
        grown.add(new Panel(-1, 64, 0, SOUTH)); // to the left: the origin moves
        var out = WallShapes.resolve(List.of(new Wall(A, rect)), grown);
        assertEquals(A, out.components().getFirst().record());
        assertEquals(new Rect(SOUTH, -1, 64, 0, 3, 1), out.components().getFirst().next());
        assertEquals(Set.of(A), out.moved());
        // One panel on top: an L, the record stays as it was.
        var l = new ArrayList<>(block(SOUTH, 0, 64, 0, 2, 1));
        l.add(new Panel(0, 65, 0, SOUTH));
        var held = WallShapes.resolve(List.of(new Wall(A, rect)), l);
        assertEquals(State.NOT_A_RECTANGLE, held.components().getFirst().component().state());
        assertEquals(rect, held.components().getFirst().next());
        assertEquals(Set.of(), held.moved());
        assertEquals(Set.of(), held.removed());
        // Too large: the record stays.
        var large = WallShapes.resolve(List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 8, 1))), block(SOUTH, 0, 64, 0, 9, 1));
        assertEquals(State.TOO_LARGE, large.components().getFirst().component().state());
        assertEquals(new Rect(SOUTH, 0, 64, 0, 8, 1), large.components().getFirst().next());
    }

    @Test
    void ruleThreeAJoinOfTwoRecordedWallsIsRefused() {
        var left = block(SOUTH, 0, 64, 0, 2, 1);
        var right = block(SOUTH, 3, 64, 0, 2, 1);
        var cells = new ArrayList<>(left);
        cells.addAll(right);
        var walls = List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 2, 1)), new Wall(B, new Rect(SOUTH, 3, 64, 0, 2, 1)));
        assertTrue(WallShapes.joinsTwo(walls, cells, new Panel(2, 64, 0, SOUTH)));
        // Beside one recorded wall and one without a record: allowed.
        assertFalse(WallShapes.joinsTwo(walls.subList(0, 1), cells, new Panel(2, 64, 0, SOUTH)));
        // Beside one only: allowed.
        assertFalse(WallShapes.joinsTwo(walls, cells, new Panel(-1, 64, 0, SOUTH)));
        // A panel of another facing in the gap joins nothing.
        assertFalse(WallShapes.joinsTwo(walls, cells, new Panel(2, 64, 0, NORTH)));
    }

    @Test
    void ruleFourASplitKeepsTheRecordWithTheLargerPart() {
        var rect = new Rect(SOUTH, 0, 64, 0, 6, 1);
        // Remove x 1: parts {0} and {2..5}; the record goes with the four.
        var out = WallShapes.resolve(List.of(new Wall(A, rect)), without(block(SOUTH, 0, 64, 0, 6, 1), new Panel(1, 64, 0, SOUTH)));
        assertEquals(2, out.components().size());
        var single = out.components().get(0);
        var four = out.components().get(1);
        assertNull(single.record());
        assertFalse(single.created()); // one panel: no wall
        assertEquals(A, four.record());
        assertEquals(new Rect(SOUTH, 2, 64, 0, 4, 1), four.next());
        // Remove x 2 of five: a tie of two and two goes to the lower origin (x 0); the other part is a new wall.
        var tie = WallShapes.resolve(List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 5, 1))),
                without(block(SOUTH, 0, 64, 0, 5, 1), new Panel(2, 64, 0, SOUTH)));
        assertEquals(A, tie.components().get(0).record());
        assertEquals(new Rect(SOUTH, 0, 64, 0, 2, 1), tie.components().get(0).next());
        assertTrue(tie.components().get(1).created());
        assertEquals(new Rect(SOUTH, 3, 64, 0, 2, 1), tie.components().get(1).next());
    }

    @Test
    void ruleFiveTheLastPanelsRemovalRemovesTheRecord() {
        var out = WallShapes.resolve(List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 2, 1))), List.of());
        assertEquals(Set.of(A), out.removed());
        // One panel left of two: the record stays with it (rule 2), its wall too small.
        var one = WallShapes.resolve(List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 2, 1))), List.of(new Panel(1, 64, 0, SOUTH)));
        assertEquals(A, one.components().getFirst().record());
        assertEquals(State.TOO_SMALL, one.components().getFirst().component().state());
        assertEquals(Set.of(), one.removed());
    }

    @Test
    void twoRecordsInOneComponentAreBothKept() {
        // Never by play (rule 3 refuses the join); a store that holds it drops no record.
        var walls = List.of(new Wall(A, new Rect(SOUTH, 0, 64, 0, 2, 1)), new Wall(B, new Rect(SOUTH, 2, 64, 0, 2, 1)));
        var out = WallShapes.resolve(walls, block(SOUTH, 0, 64, 0, 4, 1));
        assertEquals(Set.of(), out.removed());
        assertEquals(A, out.components().getFirst().record());
        assertEquals(Set.of(A), out.moved());
    }

    @Test
    void aRectanglesCellsAndPlacesAgree() {
        var r = new Rect(EAST, 3, 64, 1, 3, 2);
        for (int c = 0; c < 3; c++)
            for (int row = 0; row < 2; row++) {
                var p = r.cell(c, row);
                assertTrue(r.contains(p));
                assertArrayEquals(new int[] {c, row}, r.place(p));
            }
        assertFalse(r.contains(new Panel(3, 64, 2, EAST)));
        assertFalse(r.contains(new Panel(3, 64, 1, WEST)));
        assertFalse(r.contains(new Panel(4, 64, 1, EAST)));
    }
}

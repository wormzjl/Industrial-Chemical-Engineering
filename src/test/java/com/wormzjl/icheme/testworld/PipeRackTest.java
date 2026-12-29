package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.PipeRoute;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The test world's racks without a world: where lines run on them, asked of the laying tool's own rules ({@link PipeRoute#blocked}). */
class PipeRackTest {
    private static final RackGeometry.Rack BAY = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
    private static final double[] BORES = {.05, .1, .15, .2, .25, .3, .35, .45};

    /** Two tiers at 5 and 7 over ground 0, eight bays wide, as a unit's rack is. */
    private static PipeRack rack(boolean alongX) {
        return new PipeRack(alongX, 0, 60, -4, 8, 0, List.of(), 5, 7);
    }

    /** What stands: the rack's bays with the lanes laid so far. */
    private static final class World implements PipeRoute.Space {
        final Map<BlockPos, List<RackGeometry.Lane>> bays = new HashMap<>();
        final HashSet<BlockPos> pipes = new HashSet<>();

        World(PipeRack rack) {
            rack.bays().forEach(at -> bays.put(at, new ArrayList<>()));
        }

        @Override
        public PipeRoute.Room room(PipeRoute.Cell cell) {
            var at = new BlockPos(cell.x(), cell.y(), cell.z());
            var lanes = bays.get(at);
            if (lanes == null) return PipeRoute.Room.FREE;
            int faces = 0;
            for (var lane : lanes) for (int face = 0; face < 6; face++) {
                var beside = cell.step(face);
                if ((lane.arms() >> face & 1) != 0 && !bays.containsKey(new BlockPos(beside.x(), beside.y(), beside.z()))) faces |= 1 << face;
            }
            return PipeRoute.Room.rack(BAY, lanes, faces);
        }

        @Override
        public java.util.Collection<PipeRoute.Cell> racks(PipeRoute.Cell low, PipeRoute.Cell high) {
            return List.of();
        }

        /** Lays {@code run} with a pipe before and after it, or says where the tool would refuse it. */
        void lay(PipeRack.Run run, double bore, String what) {
            var cells = new ArrayList<BlockPos>(List.of(run.before()));
            cells.addAll(run.cells());
            cells.add(run.after());
            var options = new ArrayList<Integer>(List.of(-1));
            options.addAll(run.options());
            options.add(-1);
            for (int i = 0; i < run.cells().size(); i++) if (run.options().get(i) != PipeRack.PLAIN) bays.computeIfAbsent(run.cells().get(i), k -> new ArrayList<>());
            else assertTrue(pipes.add(run.cells().get(i)), what + " crosses under the rack where another does");
            assertFalse(bays.containsKey(run.before()) || bays.containsKey(run.after()), what + " comes off a pipe");
            var way = cells.stream().map(at -> new PipeRoute.Cell(at.getX(), at.getY(), at.getZ())).toList();
            int in = way.get(0).faceTowards(way.get(1)) ^ 1, out = way.getLast().faceTowards(way.get(way.size() - 2)) ^ 1;
            var start = new PipeRoute.End(way.getFirst(), in);
            var end = new PipeRoute.End(way.getLast(), out);
            assertNull(PipeRoute.check(way, options, start, end, way.size()), what);
            int blocked = PipeRoute.blocked(way, options, start, in ^ 1, end, PipeSizes.outside(bore), this);
            assertEquals(-1, blocked, () -> what + " is blocked at " + cells.get(blocked).toShortString());
            var placed = PipeRoute.placement(way, start, in ^ 1, end);
            for (int i = 1; i < cells.size() - 1; i++) if (options.get(i) != PipeRack.PLAIN)
                bays.get(cells.get(i)).add(new RackGeometry.Lane(options.get(i), PipeRack.positions(bore), placed.arms()[i], placed.joints()[i], PipeSizes.code(PipeSizes.outside(bore))));
        }
    }

    /** Lines of every bore, onto both tiers and from both sides, through the ends and out of them: each run is one the laying tool would lay beside those before it. */
    @Test
    void everyRunIsOneTheLayingToolWouldLay() {
        for (boolean alongX : new boolean[]{true, false}) {
            var random = new Random(4);
            var rack = rack(alongX);
            var world = new World(rack);
            for (int i = 0; i < 22; i++) {
                double bore = BORES[random.nextInt(BORES.length)];
                int tier = rack.tiers().get(i % 2), a = 2 + random.nextInt(24), b = 34 + random.nextInt(24);
                boolean through = i % 5 == 4;
                var from = point(alongX, a, random.nextBoolean() ? -9 : 9, 2);
                var to = through ? point(alongX, 70, 0, tier) : point(alongX, b, random.nextBoolean() ? -9 : 9, 2);
                boolean back = random.nextBoolean();
                var run = back ? rack.ride(tier, bore, to, from) : rack.ride(tier, bore, from, to);
                world.lay(run, bore, "line " + i + " of " + bore + " m on " + tier);
            }
            for (int tier : rack.tiers()) {
                var lanes = rack.lanes(tier);
                for (int i = 0; i < lanes.size(); i++) for (int j = 0; j < i; j++) assertFalse(lanes.get(i).meets(lanes.get(j)), lanes.get(i) + " and " + lanes.get(j));
                assertTrue(rack.spare(tier) >= 0 && rack.spare(tier) < 1);
            }
        }
    }

    private static BlockPos point(boolean alongX, int station, int across, int y) {
        return alongX ? new BlockPos(station, y, across) : new BlockPos(across, y, station);
    }

    /** A line comes onto the lowest tier from under it and onto the upper one through the level between, never at a leg; past the rack's end it stays on its tier's height. */
    @Test
    void whereALineComesOnAndOff() {
        var rack = rack(true);
        var low = rack.ride(5, .1, new BlockPos(12, 2, -9), new BlockPos(40, 2, 9));
        assertEquals(4, low.before().getY());
        assertEquals(4, low.after().getY());
        assertTrue(low.cells().stream().allMatch(at -> at.getY() == 5 || at.getY() == 4 && (at.getX() == low.before().getX() || at.getX() == low.after().getX())), "straight across under the tier");
        for (int i = 0; i < low.cells().size(); i++) assertEquals(low.cells().get(i).getY() < 5, low.options().get(i) == PipeRack.PLAIN);
        assertEquals(List.of(-5, 4), List.of(low.before().getZ(), low.after().getZ()), "from the side it came from, to the side it goes to");
        assertFalse(rack.leg(low.before().getX()) || rack.leg(low.after().getX()), "12 is a leg's place");
        var high = rack.ride(7, .1, new BlockPos(20, 2, 9), new BlockPos(80, 7, 0));
        assertEquals(new BlockPos(20, 6, 4), high.before(), "it comes in at the rack's south side, between the tiers");
        assertEquals(new BlockPos(61, 7, -4), high.after(), "it leaves by the end");
        assertTrue(high.cells().stream().allMatch(at -> at.getY() == 6 && at.getX() == 20 || at.getY() == 7));
    }

    @Test
    void theRackStandsOnLegs() {
        var rack = rack(true);
        var bays = rack.bays();
        for (int x = 0; x <= 60; x++) {
            int at = x;
            assertEquals(x % PipeRack.LEGS == 0, bays.contains(new BlockPos(x, 0, -4)) && bays.contains(new BlockPos(x, 6, 3)), () -> "a leg at " + at);
            for (int z = -4; z < 4; z++) for (int y : rack.tiers()) assertTrue(bays.contains(new BlockPos(x, y, z)));
            for (int z = -3; z < 3; z++) for (int y = 0; y < 5; y++) assertFalse(bays.contains(new BlockPos(x, y, z)), "a way of six under the rack");
        }
        var over = new PipeRack(true, 0, 60, -4, 8, 0, List.of(new PipeRack.Span(15, 20)), 5, 7);
        assertTrue(over.leg(12) && !over.leg(18) && over.leg(24), "it spans the road");
        assertTrue(over.bays().contains(new BlockPos(18, 5, -4)), "its tiers go on over it");
        assertThrows(IllegalArgumentException.class, () -> new PipeRack(true, 0, 60, -4, 8, 0, List.of(), 5, 6), "no level between the tiers");
        assertThrows(IllegalArgumentException.class, () -> new PipeRack(true, 0, 60, -4, 8, 0, List.of(), 0));
    }

    /** Lines that pass the rack's end keep a block between them, so the pipes beyond do too: four on a tier of eight bays. A fifth comes off beside the end, at the station nearest to it, and never on the far side of a road. */
    @Test
    void linesPassTheEndApart() {
        var rack = rack(true);
        var columns = new ArrayList<Integer>();
        for (int i = 0; i < 4; i++) columns.add(rack.ride(5, .1, new BlockPos(4 + 3 * i, 2, -9), new BlockPos(80, 5, 0)).after().getZ());
        for (int i = 0; i < 4; i++) for (int j = 0; j < i; j++) assertTrue(Math.abs(columns.get(i) - columns.get(j)) >= 2, columns.toString());
        var beside = rack.ride(5, .1, new BlockPos(30, 2, -9), new BlockPos(80, 5, 0));
        assertEquals(59, beside.after().getX());
        assertEquals(4, beside.after().getY(), "under its tier");
        var over = new PipeRack(true, 0, 60, 0, 1, 0, List.of(new PipeRack.Span(50, 58)), 5, 7);
        over.ride(5, .1, new BlockPos(4, 2, -9), new BlockPos(80, 5, 0));
        assertEquals(59, over.ride(5, .1, new BlockPos(7, 2, -9), new BlockPos(80, 5, 0)).after().getX());
        assertThrows(IllegalStateException.class, () -> over.ride(5, .1, new BlockPos(10, 2, -9), new BlockPos(80, 5, 0)), "the next free station lies before the road");
    }

    /** A lane given back is free again, its stations and its place at the rack's end too. */
    @Test
    void aLaneGivenBackIsFree() {
        var rack = rack(true);
        var run = rack.ride(5, .1, new BlockPos(20, 0, 6), new BlockPos(64, 0, 0));
        rack.release(run);
        assertEquals(List.of(), rack.lanes(5));
        assertEquals(run, rack.ride(5, .1, new BlockPos(20, 0, 6), new BlockPos(64, 0, 0)));
    }

    /** What was laid since a mark is gone after going back to it, and a rack knows the tier it was told for each line. */
    @Test
    void aRackGoesBackToItsMark() {
        var rack = rack(true).carrying(Map.of("low", new RackTiers.Seat(0, List.of(new RackTiers.Slot(3, 2, 1, 30, 50, false, false))), "high", new RackTiers.Seat(1, List.of())), 0, 1);
        rack.ride(5, .1, new BlockPos(20, 0, 6), new BlockPos(64, 0, 0));
        var mark = rack.mark();
        var second = rack.ride(5, .1, new BlockPos(24, 0, 6), new BlockPos(64, 0, 0));
        rack.back(mark);
        assertEquals(1, rack.lanes(5).size());
        assertEquals(second, rack.ride(5, .1, new BlockPos(24, 0, 6), new BlockPos(64, 0, 0)));
        assertEquals(List.of(5, 7), List.of(rack.tier("low"), rack.tier("high")));
        assertThrows(IllegalArgumentException.class, () -> rack.tier("another"));
    }

    /** No line takes the place kept for another: that one finds it when the tier is full, whatever was laid before it, and has it again after it was given back. */
    @Test
    void aPlaceIsKeptForItsLine() {
        for (int way : new int[]{1, -1}) {
            var rack = new PipeRack(true, 0, 60, 0, 1, 0, List.of(), 5).carrying(Map.of("kept", new RackTiers.Seat(0, List.of(new RackTiers.Slot(0, 1, 1, 20, 40, false, false)))), way > 0 ? 0 : 60, way);
            for (int i = 0; i < 3; i++) assertNotEquals(1, rack.ride(5, .05, new BlockPos(1 + 2 * i, 2, -5), new BlockPos(59 - 2 * i, 2, -5)).lane().position());
            assertThrows(IllegalStateException.class, () -> rack.ride(5, .05, new BlockPos(7, 2, -5), new BlockPos(53, 2, -5)));
            var run = rack.ride("kept", .05, new BlockPos(22, 2, -5), new BlockPos(39, 2, -5));
            assertEquals(1, run.lane().position());
            rack.release(run);
            assertThrows(IllegalStateException.class, () -> rack.ride(5, .05, new BlockPos(7, 2, -5), new BlockPos(53, 2, -5)));
            assertEquals(run, rack.ride("kept", .05, new BlockPos(22, 2, -5), new BlockPos(39, 2, -5)));
        }
    }

    /** A full tier refuses a line; the other tier has its own lanes. */
    @Test
    void aFullTierRefuses() {
        var rack = new PipeRack(true, 0, 60, 0, 1, 0, List.of(), 5, 7);
        var taken = new HashSet<Integer>();
        for (int i = 0; i < 4; i++) taken.add(rack.ride(5, .05, new BlockPos(1 + 2 * i, 2, -5), new BlockPos(59 - 2 * i, 2, -5)).lane().position());
        assertEquals(4, taken.size());
        assertEquals(0, rack.spare(5));
        assertThrows(IllegalStateException.class, () -> rack.ride(5, .05, new BlockPos(20, 2, -5), new BlockPos(40, 2, -5)));
        assertEquals(1, rack.spare(7));
        rack.ride(7, .05, new BlockPos(20, 2, -5), new BlockPos(40, 2, -5));
    }
}

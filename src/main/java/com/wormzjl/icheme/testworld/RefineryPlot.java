package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.testworld.ControlYard.Box;
import com.wormzjl.icheme.testworld.PipeRack.Span;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * The plot of the reaction test world laid out as a refinery (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, section 1): the main rack from north to south with a road on each side, the
 * units on both sides of it with their own racks square to it, a road round them all, and at the south end of the corridor the plot of the central control room, with the spawn beside it. It holds places
 * only, worked out from the units' plans ({@link UnitPlan}).
 *
 * <p>Across the corridor, from the west units' ground to the east units': {@link #CLEAR}, a road, {@link #OFF_ROAD} or more, the main rack, {@link #OFF_ROAD} or more, a road, {@link #CLEAR}.
 */
final class RefineryPlot {
    /** Free blocks between a unit's ground and a road, a road's width, and between a road and the main rack. */
    static final int CLEAR = 4, ROAD = 6, OFF_ROAD = 3;
    /** The least and the most bays the main rack has across: one more only where its lines would need more than {@link RackTiers#MOST} tiers ({@link #piled}). */
    static final int NARROWEST = 3, WIDEST = 10;
    /** Clear height over a road and under every rack: what crosses it runs on the racks. */
    static final int ROOM = 5;
    /**
     * The main rack's first tier over the ground, a block over the unit racks' own: a line comes onto it from the level under it, which so lies over the clear room, and at which a unit's rack gives its lines over.
     */
    static final int FIRST_TIER = ROOM + 1;
    /** Blocks from one unit's ground to the other across the corridor, and between two units of a side: a road in the middle of them. The corridor is as wide whatever its rack is. */
    static final int CORRIDOR = 2 * (CLEAR + ROAD + OFF_ROAD) + WIDEST, BETWEEN = 20;
    /** From a unit's centre line, along the main rack, the ground kept free of roads for the tees beside it ({@link RackLines}). */
    static final int TEES = 15;
    /** Free blocks between the last unit and the control room's plot. */
    static final int SOUTH = 30;
    /** The big screens: one for each of {@link #SCREENS}, its panels across and up and the blocks under its lowest row, over which an operator sees it past the monitor ({@link ControlYard#WALL_BASE}); from one's middle to the next's. */
    static final int SCREEN_COLUMNS = 11, SCREEN_ROWS = 6, SCREEN_BASE = 5, SCREENS_APART = 12;
    /** The units with a big screen, west to east, and the one whose station stands beside each's. */
    static final List<String> SCREENS = List.of("U-300", "U-400", "U-500"), BESIDE = List.of("U-600", "U-700", "U-800");
    /** The room's rows from its north edge: the clear strip, the screens, the stations, the simulators; and its depth. */
    static final int STRIP = 3, SCREEN_ROW = STRIP, STATION_ROW = SCREEN_ROW + 8, SIMULATOR_ROW = STATION_ROW + 5, ROOM_DEPTH = SIMULATOR_ROW + 1 + STRIP;
    /** The most a unit's ground may be on a side: past it the insurers part a unit in two. */
    static final int LARGEST = 200;

    enum Side {WEST, EAST}

    /** A unit by its name, the side of the main rack it stands on and its plan. */
    record Lot(String name, Side side, UnitPlan plan) {
        int deep() {
            return plan.deep();
        }

        /** Blocks along the main rack. */
        int length() {
            return plan.south() - plan.north() + 1;
        }
    }

    /** A lot in its place: its rack's centre line {@code z}, and the first block of its ground by the corridor, {@code x}. */
    final class Place {
        final Lot lot;
        final int x, z;

        private Place(Lot lot, int x, int z) {
            this.lot = lot;
            this.x = x;
            this.z = z;
        }

        /** The block {@code d} out from the battery limit and {@code across} from the centre line, on the ground. */
        BlockPos at(int d, int across) {
            return limit().offset(UnitPlan.at(lot.side(), d, across));
        }

        /** Where {@code tag}'s origin stands: its blocks are then those of its place in the plan. */
        BlockPos origin(String tag) {
            return limit().offset(lot.plan().origin(lot.side(), tag));
        }

        /** The block at the battery limit on the centre line. */
        BlockPos limit() {
            return new BlockPos(x, spawn.getY(), z);
        }

        /** The unit's ground, one block high. */
        Box ground() {
            return Box.of(at(0, lot.plan().north()), at(lot.deep() - 1, lot.plan().south()));
        }

        /** The ground {@code item} takes, one block high. */
        Box ground(UnitPlan.Item item) {
            return Box.of(at(item.d0(), item.z0()), at(item.d1(), item.z1()));
        }

        /** The unit's own rack: from a block beside the main rack over the corridor's road to its far end. */
        PipeRack rack() {
            int near = at(-CLEAR - 1, 0).getX(), far = at(-CLEAR - ROAD, 0).getX();
            return lot.plan().rack(lot.side(), limit(), first(lot.side(), width), List.of(new Span(Math.min(near, far), Math.max(near, far))));
        }

        /** Its Control station in the control room, before its own big screen or beside another's, its panel to the operator south of it. */
        UnitStation.Stand station() {
            int screen = Math.max(SCREENS.indexOf(lot.name()), BESIDE.indexOf(lot.name()));
            if (screen < 0) throw new IllegalStateException("No station for " + lot.name());
            return new UnitStation.Stand(new BlockPos(spawn.getX() + (screen - 1) * SCREENS_APART + (SCREENS.contains(lot.name()) ? -1 : 4), spawn.getY(), room + STATION_ROW), Direction.SOUTH);
        }

        /**
         * The way of its signal cable from its ground to the control room: on top of its own rack, over to the main rack's top, along that and the bridge, and down at the room's north edge. A side's cables lie side
         * by side, the one from farthest north farthest in, so none crosses another; where the rack has no bay for each, the east units' lie on top of the west units' and come down two blocks farther on. Its first cell is where the unit's own cable begins, its last where the station's does.
         */
        List<BlockPos> trunk() {
            int turn = (int) places.stream().filter(p -> p.lot.side() == lot.side() && p.z < this.z).count();
            int side = (int) places.stream().filter(p -> p.lot.side() == lot.side()).count(), row = lot.side() == Side.EAST && width < places.size() ? 1 : 0;
            int lane = spawn.getX() - width / 2 + (lot.side() == Side.WEST ? side - 1 - turn : width - side + turn), down = room + 2 * row;
            int y = spawn.getY(), over = y + lot.plan().top() + 1, along = y + top() + 1 + row, south = lot.plan().rackSouth(), z = this.z + south;
            var first = at(1, south).atY(over);
            var step = at(first(lot.side(), width) - 1, south).getX();
            return between(first, new BlockPos(step, over, z), new BlockPos(step, along, z), new BlockPos(lane, along, z), new BlockPos(lane, along, down), new BlockPos(lane, y, down));
        }
    }

    final BlockPos spawn;
    /** The main rack's bays across. */
    final int width;
    private final List<Place> places = new ArrayList<>();
    private final int north, last;
    /** Each line's tier on the main rack, the lowest 0, by the line's name; null where they need more tiers than a rack has. */
    private final @Nullable Map<String, RackTiers.Seat> tiers;
    /** The first row of the control room's plot. */
    final int room;

    /** {@code lots}, each side's from north to south, the control room's plot {@link #SOUTH} blocks south of the last and the spawn at its south edge; the north edges of the two sides are in line. */
    RefineryPlot(List<Lot> lots, BlockPos spawn, int width) {
        this.spawn = spawn;
        this.width = width;
        int longest = 0;
        for (var side : Side.values()) longest = Math.max(longest, length(lots, side));
        room = spawn.getZ() - 1 - ROOM_DEPTH;
        last = room - SOUTH - 1;
        north = last - longest + 1;
        for (var side : Side.values()) {
            int z = north;
            for (var lot : lots) {
                if (lot.side() != side) continue;
                places.add(new Place(lot, side == Side.WEST ? spawn.getX() - CORRIDOR / 2 - 1 : spawn.getX() + CORRIDOR / 2, z - lot.plan().north()));
                z += lot.length() + BETWEEN;
            }
        }
        tiers = RackTiers.pile(mainRack(RackTiers.MOST), RackLines.loads(this));
    }

    /** The world's plot. */
    static RefineryPlot of(BlockPos spawn) {
        return piled(UnitPlans::lots, spawn);
    }

    /**
     * The plot whose main rack takes the lines between the units, piled tier on tier; {@code lots}: the units beside a main rack so many bays wide.
     *
     * @throws IllegalStateException where none up to {@link #WIDEST} does
     */
    static RefineryPlot piled(IntFunction<List<Lot>> lots, BlockPos spawn) {
        for (int width = NARROWEST; width <= WIDEST; width++) {
            var plot = new RefineryPlot(lots.apply(width), spawn, width);
            if (plot.tiers != null && RackLines.fits(plot)) return plot;
        }
        throw new IllegalStateException("No main rack up to " + WIDEST + " wide takes the lines between the units");
    }

    /** The first bay of the rack of a unit on {@code side}, out from its limit: a block short of a main rack {@code width} bays wide. */
    static int first(Side side, int width) {
        return side == Side.WEST ? width / 2 + 1 - CORRIDOR / 2 : width - width / 2 + 1 - CORRIDOR / 2;
    }

    private static int length(List<Lot> lots, Side side) {
        int sum = -BETWEEN;
        for (var lot : lots) if (lot.side() == side) sum += lot.length() + BETWEEN;
        return Math.max(sum, 0);
    }

    List<Place> places() {
        return List.copyOf(places);
    }

    Place place(String unit) {
        return places.stream().filter(p -> p.lot.name().equals(unit)).findFirst().orElseThrow(() -> new IllegalArgumentException("No unit " + unit));
    }

    /** The main rack: past the centre line of the unit farthest north and of the one farthest south. */
    PipeRack mainRack() {
        return mainRack(RackTiers.count(Objects.requireNonNull(tiers, "the lines between the units find no room on the main rack"))).carrying(tiers, 0, 1);
    }

    /** The height of the main rack's highest tier over the ground. */
    int top() {
        return FIRST_TIER + PipeRack.PITCH * (RackTiers.count(Objects.requireNonNull(tiers)) - 1);
    }

    /** Over the ground, the height of the box the lines between the units are laid in: over every rack and the signal cables on it. */
    int high() {
        return Math.max(top(), places.stream().mapToInt(p -> p.lot.plan().top()).max().orElseThrow()) + 4;
    }

    private PipeRack mainRack(int count) {
        int a = places.stream().mapToInt(p -> p.z).min().orElseThrow() - PipeRack.LEGS, b = places.stream().mapToInt(p -> p.z).max().orElseThrow() + PipeRack.LEGS;
        var over = crossings().stream().filter(road -> road.x0() < spawn.getX() && spawn.getX() < road.x1()).map(road -> new Span(road.z0(), road.z1())).toList();
        return new PipeRack(false, a, b, spawn.getX() - width / 2, width, spawn.getY(), over, PipeRack.piled(spawn.getY() + FIRST_TIER, count));
    }

    // ---- the control room --------------------------------------------------------------------------------------------------

    /** The ground kept for the central control room: as wide as the corridor, on its centre line. A building may stand on it one day; now its screens, stations and simulators do, and nothing else. */
    Box controlRoom() {
        return new Box(spawn.getX() - CORRIDOR / 2, spawn.getY(), room, spawn.getX() + CORRIDOR / 2 - 1, spawn.getY() + SCREEN_BASE + SCREEN_ROWS, room + ROOM_DEPTH - 1);
    }

    /** The big screen of {@link #SCREENS}' {@code index}: its lower left panel as the operators see it, its screen to the south. */
    BlockPos screen(int index) {
        return new BlockPos(spawn.getX() + (index - 1) * SCREENS_APART - SCREEN_COLUMNS / 2 - 1, spawn.getY() + SCREEN_BASE, room + SCREEN_ROW);
    }

    /** The process simulator of the unit {@code index}, in one row behind the operators, its screen to them. */
    BlockPos simulator(int index) {
        return new BlockPos(spawn.getX() - places.size() + 2 * index, spawn.getY(), room + SIMULATOR_ROW);
    }

    /** The rack that takes the signal cables on to the control room from a block past the main rack's end: as wide as that, one tier, at the height of its highest. */
    PipeRack cableBridge() {
        var main = mainRack();
        var south = new Span(last + CLEAR + 1, last + CLEAR + ROAD);
        return new PipeRack(false, main.last + 2, room - 1, main.side, width, spawn.getY(), List.of(south), main.tiers().getLast());
    }

    /** The cells from corner to corner, each beside the one before it. */
    private static List<BlockPos> between(BlockPos... corners) {
        var out = new ArrayList<>(List.of(corners[0]));
        for (int i = 1; i < corners.length; i++) {
            while (!out.getLast().equals(corners[i])) {
                var at = out.getLast();
                var way = Direction.fromDelta(Integer.signum(corners[i].getX() - at.getX()), Integer.signum(corners[i].getY() - at.getY()), Integer.signum(corners[i].getZ() - at.getZ()));
                if (way == null) throw new IllegalStateException("A slanting run from " + at.toShortString() + " to " + corners[i].toShortString());
                out.add(at.relative(way));
            }
        }
        return out;
    }

    // ---- the roads ---------------------------------------------------------------------------------------------------------

    /** The two roads of the corridor, down to the control room. */
    private List<Box> corridorRoads() {
        int south = room - 1, west = spawn.getX() - CORRIDOR / 2 + CLEAR, east = spawn.getX() + CORRIDOR / 2 - CLEAR - ROAD;
        return List.of(road(west, west + ROAD - 1, north - CLEAR - ROAD, south), road(east, east + ROAD - 1, north - CLEAR - ROAD, south));
    }

    /** Between each two units of a side, from the road outside under the main rack to the corridor's far road; or to its own side's road, where a unit's rack across the corridor comes in at the same place. */
    private List<Box> crossings() {
        var out = new ArrayList<Box>();
        for (var place : places) {
            int z = place.z + place.lot.plan().south() + 1 + (BETWEEN - ROAD) / 2;
            if (places.stream().noneMatch(p -> p.lot.side() == place.lot.side() && p.z > place.z)) continue;
            boolean met = places.stream().anyMatch(p -> p.lot.side() != place.lot.side() && p.z - TEES < z + ROAD && z <= p.z + TEES);
            // The corridor's roads from west to east: -14 to -9 and 8 to 13 from the rack's middle.
            int inner = CORRIDOR / 2 - CLEAR - ROAD, outer = inner + ROAD, far = spawn.getX() + (place.lot.side() == Side.WEST ? met ? -inner - 1 : outer - 1 : met ? inner : -outer);
            int edge = place.lot.side() == Side.WEST ? west() - CLEAR - ROAD : east() + CLEAR + ROAD;
            out.add(road(Math.min(edge, far), Math.max(edge, far), z, z + ROAD - 1));
        }
        return out;
    }

    /** All the roads, each one block high on the ground: round the plot, the corridor's two, one between each two units of a side. */
    List<Box> roads() {
        int x0 = west() - CLEAR - ROAD, x1 = east() + CLEAR + ROAD, z0 = north - CLEAR - ROAD, z1 = last + CLEAR + ROAD;
        var out = new ArrayList<>(List.of(road(x0, x1, z0, z0 + ROAD - 1), road(x0, x1, z1 - ROAD + 1, z1), road(x0, x0 + ROAD - 1, z0, z1), road(x1 - ROAD + 1, x1, z0, z1)));
        out.addAll(corridorRoads());
        out.addAll(crossings());
        return out;
    }

    /** Lays the roads: the ground's top block under them. */
    void pave(ServerLevel level) {
        for (var road : roads()) for (var at : BlockPos.betweenClosed(road.low().below(), road.high().below())) level.setBlock(at, Blocks.GRAY_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private Box road(int x0, int x1, int z0, int z1) {
        return new Box(x0, spawn.getY(), z0, x1, spawn.getY(), z1);
    }

    /** The first and the last x of the units' ground. */
    private int west() {
        return places.stream().mapToInt(p -> p.ground().x0()).min().orElseThrow();
    }

    private int east() {
        return places.stream().mapToInt(p -> p.ground().x1()).max().orElseThrow();
    }

    /**
     * The box the main rack, the lines between the units and the signal cables are laid in: the corridor with the control room, and the strip of each unit's ground where its battery limit lies. Its chunks are held while those lines are laid, with the
     * units' own; no unit's box covers it.
     */
    Box corridor(int height) {
        var rack = mainRack();
        return new Box(spawn.getX() - CORRIDOR / 2 - UnitPlan.LIMIT, spawn.getY(), Math.min(rack.first - 1, north), spawn.getX() + CORRIDOR / 2 - 1 + UnitPlan.LIMIT, spawn.getY() + height, room + ROOM_DEPTH - 1);
    }

    /** All the ground the world takes, {@code height} blocks high: the units, the roads, the control room and the spawn. */
    Box ground(int height) {
        return new Box(west() - CLEAR - ROAD, spawn.getY(), north - CLEAR - ROAD, east() + CLEAR + ROAD, spawn.getY() + height, spawn.getZ());
    }
}

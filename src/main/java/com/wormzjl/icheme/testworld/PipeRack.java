package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A straight rack of Pipe Rack blocks on legs, and the lanes its lines take (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}). It holds places only: {@link PlantBuilder#rack}
 * sets its blocks and {@link PlantBuilder#ride} brings a line onto it.
 *
 * <p>A tier is one bay high. A bay carries four positions side by side ({@link RackGeometry}); a line takes as many of them as it is wide and keeps them for its whole run, and a lane has two ends and
 * no tee. A line comes onto the lowest tier from the cell under its bay, out of a pipe there. It comes onto a tier above through the level under that tier: in at the rack's side, across to its lane's bay and up,
 * so it crosses no lane. It may also pass through the rack's end, on its tier's height; where the end has no free bay for it, it comes on or off at the station nearest to that end instead. A rack that turns off another stands one block higher or lower, and a line changes over between the two.
 *
 * <p>A station is a place along the rack: x on a rack that runs from west to east, z on one from north to south. Over a road the rack stands free: no leg is set there.
 */
final class PipeRack {
    /** Blocks from one pair of legs to the next: an even number, as the steel's own bents stand at every second block. */
    static final int LEGS = 6;
    /** Blocks between two stations where lines come on or off one tier: two pipes side by side there would leave no room for either's bend. */
    static final int APART = 2;
    /** Blocks from one tier to the next: the level between two is where a line crosses from the rack's side to its lane's bay. On its own tier's level a line further out would shut it in. */
    static final int PITCH = 2;

    /** Whether the rack runs along x. */
    final boolean alongX;
    /** The first and the last station; the low side's column across; how many bays wide; the ground the legs stand on. */
    final int first, last, side, width, ground;
    /** The stretches along the rack that a road crosses under it. */
    private final List<Span> roads;
    /** The tiers' heights, rising, each two or more over the one below. */
    private final List<Integer> tiers;
    private final Map<Integer, List<Lane>> lanes = new LinkedHashMap<>();
    /** By tier, the stations where a line comes on or off. */
    private final Map<Integer, Set<Integer>> turns = new LinkedHashMap<>();
    /** The bays whose end face a line passes: such a face takes one lane from a pipe. */
    private final Set<BlockPos> ends = new HashSet<>();
    /** Each line's tier and lanes by the line's name ({@link RackTiers}). */
    private Map<String, RackTiers.Seat> lines = Map.of();

    /** The stations {@code from} to {@code to}, both in it. */
    record Span(int from, int to) {
        boolean holds(int station) {
            return from <= station && station <= to;
        }
    }

    /**
     * A line's place on the rack: the tier's height, the column across, the first of its positions in the bay and how many it takes, and the stations it runs between, {@code from} not over {@code to}.
     */
    record Lane(int tier, int column, int position, int width, int from, int to) {
        /** Whether both would lie in one place somewhere, one free block at least between two that follow each other. */
        boolean meets(Lane other) {
            return tier == other.tier && column == other.column && position < other.position + other.width && other.position < position + width && from <= other.to + 1 && other.from <= to + 1;
        }
    }

    /**
     * A line's run on the rack in its stream's order: the bays, the lane option each holds, the pipe cell before the first bay and the one after the last.
     */
    record Run(Lane lane, List<BlockPos> cells, List<Integer> options, BlockPos before, BlockPos after) {
        Run {
            cells = List.copyOf(cells);
            options = List.copyOf(options);
        }
    }

    PipeRack(boolean alongX, int first, int last, int side, int width, int ground, List<Span> roads, int... tiers) {
        if (last - first < LEGS || width < 1 || tiers.length == 0) throw new IllegalArgumentException("No rack from " + first + " to " + last + ", " + width + " wide");
        this.alongX = alongX;
        this.first = first;
        this.last = last;
        this.side = side;
        this.width = width;
        this.ground = ground;
        this.roads = List.copyOf(roads);
        this.tiers = java.util.Arrays.stream(tiers).boxed().toList();
        for (int i = 0; i < tiers.length; i++) {
            if (tiers[i] <= (i == 0 ? ground : tiers[i - 1] + 1)) throw new IllegalArgumentException("Tiers " + this.tiers + " over the ground at " + ground);
            lanes.put(tiers[i], new ArrayList<>());
            turns.put(tiers[i], new LinkedHashSet<>());
        }
    }

    List<Integer> tiers() {
        return tiers;
    }

    /** The heights of {@code count} tiers piled up from {@code first}. */
    static int[] piled(int first, int count) {
        return java.util.stream.IntStream.range(0, count).map(k -> first + PITCH * k).toArray();
    }

    /** This rack, with {@code lines} on the tiers and lanes they were given ({@link RackTiers#pile}). */
    PipeRack carrying(Map<String, RackTiers.Seat> lines) {
        this.lines = Map.copyOf(lines);
        return this;
    }

    /** The height of the tier that {@code line} takes. */
    int tier(String line) {
        return tiers.get(seat(line).tier());
    }

    private RackTiers.Seat seat(String line) {
        var seat = lines.get(line);
        if (seat == null) throw new IllegalArgumentException(line + " rides the rack and is not among the lines its tiers were worked out from: " + lines.keySet());
        return seat;
    }

    /** What lies on the rack, to come {@link #back} to. */
    record Mark(Map<Integer, List<Lane>> lanes, Map<Integer, Set<Integer>> turns, Set<BlockPos> ends) {
    }

    Mark mark() {
        var l = new LinkedHashMap<Integer, List<Lane>>();
        var t = new LinkedHashMap<Integer, Set<Integer>>();
        for (int tier : tiers) {
            l.put(tier, List.copyOf(lanes.get(tier)));
            t.put(tier, Set.copyOf(turns.get(tier)));
        }
        return new Mark(l, t, Set.copyOf(ends));
    }

    void back(Mark mark) {
        for (int tier : tiers) {
            lanes.put(tier, new ArrayList<>(mark.lanes().get(tier)));
            turns.put(tier, new LinkedHashSet<>(mark.turns().get(tier)));
        }
        ends.clear();
        ends.addAll(mark.ends());
    }

    /** The clear room under the rack: every cell between its legs from the ground to two under the first tier. On the level between a line comes onto that tier or crosses the rack. */
    List<BlockPos> under() {
        var out = new ArrayList<BlockPos>();
        for (int s = first; s <= last; s++) for (int c = 0; c < width; c++) {
            if (leg(s) && (c == 0 || c == width - 1)) continue;
            for (int y = ground; y < tiers.getFirst() - 1; y++) out.add(at(s, c, y));
        }
        return out;
    }

    List<Lane> lanes(int tier) {
        return List.copyOf(lanes.get(tier));
    }

    /** The bay at {@code station}, {@code column} bays from the low side, at the height {@code y}. */
    BlockPos at(int station, int column, int y) {
        return alongX ? new BlockPos(station, y, side + column) : new BlockPos(side + column, y, station);
    }

    /** {@code at}'s place along the rack, which may lie past its ends. */
    int station(BlockPos at) {
        return alongX ? at.getX() : at.getZ();
    }

    /** {@code at}'s place across the rack, 0 its first column. */
    int column(BlockPos at) {
        return (alongX ? at.getZ() : at.getX()) - side;
    }

    /** Whether a pair of legs stands at {@code station}: every {@link #LEGS} blocks from the first, and at the last, but on no road. */
    boolean leg(int station) {
        return (station == last || station >= first && station <= last && (station - first) % LEGS == 0) && roads.stream().noneMatch(road -> road.holds(station));
    }

    /** The bays that stand before a line is laid: each tier, and the legs under the two outer columns. The bays a line crosses in come with it ({@link Run#cells}). */
    Set<BlockPos> bays() {
        var out = new LinkedHashSet<BlockPos>();
        for (int s = first; s <= last; s++) {
            for (int tier : tiers) for (int c = 0; c < width; c++) out.add(at(s, c, tier));
            if (leg(s)) for (int y = ground; y < tiers.getLast(); y++) for (int c : new int[]{0, width - 1}) out.add(at(s, c, y));
        }
        return out;
    }

    /** How much of {@code tier}'s width, 0 to 1, no lane takes at its fullest station. */
    double spare(int tier) {
        return 1 - (double) taken(tier) / (width * RackGeometry.POSITIONS);
    }

    /** How many of {@code tier}'s positions its lanes take at its fullest station. */
    int taken(int tier) {
        int most = 0;
        for (int s = first; s <= last; s++) {
            int taken = 0;
            for (var lane : lanes.get(tier)) if (lane.from() <= s && s <= lane.to()) taken += lane.width();
            most = Math.max(most, taken);
        }
        return most;
    }

    /** How many of a bay's positions a line of bore {@code bore}, m, takes. */
    static int positions(double bore) {
        int n = RackGeometry.width(PipeSizes.outsideOf(PipeSizes.code(PipeSizes.outside(bore))));
        if (n > RackGeometry.MAX_WIDTH) throw new IllegalArgumentException("A line of " + bore + " m is too wide for a lane");
        return n;
    }

    /**
     * The run of a line of bore {@code bore}, m, on the tier at the height {@code tier}, that comes from {@code a} and goes on to {@code b}, its lane kept from now on. It comes on at the station nearest to {@code a} and off at the one nearest
     * to {@code b}; a point past an end of the rack is met through that end, or beside it at the nearest station where the end is taken.
     *
     * @throws IllegalStateException where the tier has no free lane or no free station
     */
    Run ride(int tier, double bore, BlockPos a, BlockPos b) {
        return ride(tier, List.of(), bore, a, b);
    }

    /** The same for the line {@code line} on its own tier, in the lane it was given, or in another free one where something lies there: its ends stand a few blocks off where they were worked out. */
    Run ride(String line, double bore, BlockPos a, BlockPos b) {
        return ride(tier(line), seat(line).slots(), bore, a, b);
    }

    private Run ride(int tier, List<RackTiers.Slot> slots, double bore, BlockPos a, BlockPos b) {
        if (!tiers.contains(tier)) throw new IllegalArgumentException("No tier at " + tier + ": " + tiers);
        Gate in = Gate.of(this, a), out = Gate.of(this, b);
        IllegalStateException none = null;
        // Through both ends first, then beside the one, the other, both.
        for (int k = 0; k < 4; k++) {
            boolean besideOut = (k & 1) != 0, besideIn = (k & 2) != 0;
            if (besideOut && !out.end() || besideIn && !in.end()) continue;
            try {
                return ride(tier, slots, positions(bore), besideIn ? in.beside() : in, besideOut ? out.beside() : out, a, b);
            } catch (IllegalStateException refused) {
                if (none == null) none = refused;
            }
        }
        throw none;
    }

    private Run ride(int tier, List<RackTiers.Slot> slots, int wide, Gate in, Gate out, BlockPos a, BlockPos b) {
        int on = in.end() ? in.station() : station(tier, in.station(), out.end() ? out.station() : null), off = out.end() ? out.station() : station(tier, out.station(), on);
        if (Math.abs(on - off) < APART) throw new IllegalStateException("No run on the rack between " + a.toShortString() + " and " + b.toShortString());
        var tried = new ArrayList<Lane>();
        slots.stream().sorted(java.util.Comparator.comparingInt(slot -> Math.abs(slot.middle() - (on + off) / 2)))
                .forEach(slot -> tried.add(new Lane(tier, slot.column(), slot.position(), wide, Math.min(on, off), Math.max(on, off))));
        for (int c = 0; c < width; c++) for (int p = 0; p + wide <= RackGeometry.POSITIONS; p++) tried.add(new Lane(tier, c, p, wide, Math.min(on, off), Math.max(on, off)));
        Lane lane = null;
        for (var next : tried) if (lanes.get(tier).stream().noneMatch(next::meets) && !(in.end() && crowded(on, next.column(), tier)) && !(out.end() && crowded(off, next.column(), tier))) {
            lane = next;
            break;
        }
        if (lane == null) throw new IllegalStateException("The tier at " + tier + " is full between " + on + " and " + off);
        lanes.get(tier).add(lane);
        if (in.end()) ends.add(at(on, lane.column(), tier));
        else turns.get(tier).add(on);
        if (out.end()) ends.add(at(off, lane.column(), tier));
        else turns.get(tier).add(off);
        return run(lane, on, off, in, out);
    }

    /** Gives the lane of {@code run} back, for a line that found no way beside the rack. */
    void release(Run run) {
        var lane = run.lane();
        lanes.get(lane.tier()).remove(lane);
        for (int s : new int[]{lane.from(), lane.to()}) {
            turns.get(lane.tier()).remove((Integer) s);
            ends.remove(at(s, lane.column(), lane.tier()));
        }
    }

    /** Whether a line passes the rack's end at {@code station} by the bay in {@code column} or by one beside it: the pipes past the end keep a block between them. */
    private boolean crowded(int station, int column, int tier) {
        for (int c = column - 1; c <= column + 1; c++) if (ends.contains(at(station, c, tier))) return true;
        return false;
    }

    /** Where a line meets the rack: through its end, or at the station nearest to it; {@code high}: on the side of the last column. */
    private record Gate(int station, boolean end, boolean high) {
        static Gate of(PipeRack rack, BlockPos at) {
            int s = rack.station(at);
            return new Gate(Math.clamp(s, rack.first, rack.last), s < rack.first || s > rack.last, 2 * rack.column(at) >= rack.width);
        }

        /** The same place, met from beside the rack. */
        Gate beside() {
            return new Gate(station, false, high);
        }
    }

    /** The free station of {@code tier} nearest to {@code wanted}: no leg, no road under it nor between the two, {@link #APART} from the others and from {@code other}. */
    private int station(int tier, int wanted, @Nullable Integer other) {
        for (int k = 0; k <= last - first; k++) for (int s : new int[]{wanted + k, wanted - k}) {
            if (s <= first || s >= last || leg(s) || roads.stream().anyMatch(road -> road.holds(s) || !road.holds(wanted) && road.from() <= Math.max(s, wanted) && road.to() >= Math.min(s, wanted)) || other != null && Math.abs(s - other) < APART) continue;
            int at = s;
            if (turns.get(tier).stream().noneMatch(t -> Math.abs(t - at) < APART)) return s;
        }
        throw new IllegalStateException("No free station on the tier at " + tier + " near " + wanted);
    }

    private Run run(Lane lane, int on, int off, Gate in, Gate out) {
        var cells = new ArrayList<BlockPos>();
        int way = Integer.signum(off - on);
        var before = in.end() ? at(on - way, lane.column(), lane.tier()) : gate(lane, on, in.high(), cells);
        for (int s = on; s != off + way; s += way) cells.add(at(s, lane.column(), lane.tier()));
        var back = new ArrayList<BlockPos>();
        var after = out.end() ? at(off + way, lane.column(), lane.tier()) : gate(lane, off, out.high(), back);
        cells.addAll(back.reversed());
        // The option names the lane's place across the rack; in the bays it crosses, where its riser comes up to it.
        int option = (alongX ? RackGeometry.POSITIONS : 0) + lane.position();
        if (new HashSet<>(cells).size() != cells.size()) throw new IllegalStateException("The lane " + lane + " crosses itself");
        return new Run(lane, cells, java.util.Collections.nCopies(cells.size(), option), before, after);
    }

    /** The bays at {@code station} between the outside and {@code lane}'s own, from outside, into {@code cells}; the pipe cell ahead of them. */
    private BlockPos gate(Lane lane, int station, boolean high, List<BlockPos> cells) {
        int y = lane.tier() - 1;
        if (lane.tier() == tiers.getFirst()) return at(station, lane.column(), y);
        int edge = high ? width - 1 : 0, step = high ? -1 : 1;
        for (int c = edge; c != lane.column() + step; c += step) cells.add(at(station, c, y));
        return at(station, edge - step, y);
    }

    /** Where a line that comes from {@code at} makes for on its way to this rack: the point of the rack's centre line nearest to it, on the ground. */
    BlockPos nearest(BlockPos at) {
        return at(Math.clamp(station(at), first, last), width / 2, ground);
    }
}

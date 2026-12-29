package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.RackGeometry;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which tier of a narrow rack each of its lines takes (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, section 13): the lines pile up tier on tier. From the bottom: liquids, the largest bores
 * lowest, then gases, each line on the lowest tier of its kind that has a lane for it and keeps {@link #SPARE} of its positions free. Where a kind needs more than one tier its lines spread over them as evenly as
 * that order lets them. Each line keeps the lane it was given here, so a tier has room for its lines in whatever order they are laid.
 */
final class RackTiers {
    private RackTiers() {}

    /** What a line carries: liquids lie under gases. */
    static final int LIQUIDS = 0, GASES = 1;
    /** The part of a tier's positions, at its fullest place, that stays empty; and the most tiers a rack has: one that needs more gets a bay more across. */
    static final double SPARE = .2;
    static final int MOST = 6;

    /** One way along the rack, from beside {@code from} to beside {@code to}. */
    record Leg(BlockPos from, BlockPos to) {
    }

    /** A line on the rack by its name, what it carries, its bore, m, and its ways along the rack: a header comes down at each tee and goes up again. */
    record Load(String line, int kind, double bore, List<Leg> legs) {
    }

    /** A lane's place across a tier, and the station at the middle of its length on the rack the tiers were worked out on: which of a line's lanes it is, where it has several. */
    record Slot(int column, int position, int middle) {
    }

    /** A line's tier, the lowest 0, and its lanes there, one for each of its ways. */
    record Seat(int tier, List<Slot> slots) {
    }

    /** Each line's seat on {@code probe}, a rack with no line on it and {@link #MOST} tiers, which is empty again afterwards; null where the lines need more. */
    static @Nullable Map<String, Seat> pile(PipeRack probe, List<Load> loads) {
        var sorted = loads.stream().sorted(Comparator.comparingInt(Load::kind).thenComparingInt(load -> -PipeRack.positions(load.bore())).thenComparingDouble(load -> -load.bore())).toList();
        int[] most = new int[2];
        most[LIQUIDS] = most[GASES] = (int) Math.floor((1 - SPARE) * probe.width * RackGeometry.POSITIONS + 1e-9);
        var best = pile(probe, sorted, most);
        if (best == null) return null;
        for (int kind = LIQUIDS; kind <= GASES; kind++) {
            int k = kind;
            if (sorted.stream().filter(load -> load.kind() == k).map(load -> load.line()).map(best::get).map(Seat::tier).distinct().count() < 2) continue;
            for (int fewer = most[kind] - 1; fewer > 0; fewer--) {
                var tried = most.clone();
                tried[kind] = fewer;
                var spread = pile(probe, sorted, tried);
                if (spread == null || count(spread) != count(best)) continue;
                best = spread;
                most = tried;
            }
        }
        return best;
    }

    /** How many tiers {@code lines} take. */
    static int count(Map<String, Seat> lines) {
        return lines.values().stream().mapToInt(seat -> seat.tier() + 1).max().orElse(1);
    }

    private static @Nullable Map<String, Seat> pile(PipeRack rack, List<Load> sorted, int[] most) {
        var empty = rack.mark();
        try {
            var out = new LinkedHashMap<String, Seat>();
            var kinds = new ArrayList<Integer>();
            for (var load : sorted) {
                Seat seat = null;
                for (int tier = 0; tier < kinds.size() && seat == null; tier++) if (kinds.get(tier) == load.kind()) seat = put(rack, tier, load, most[load.kind()]);
                if (seat == null) {
                    if (kinds.size() == MOST || (seat = put(rack, kinds.size(), load, most[load.kind()])) == null) return null;
                    kinds.add(load.kind());
                }
                if (out.put(load.line(), seat) != null) throw new IllegalArgumentException(load.line() + " twice on a rack");
            }
            return out;
        } finally {
            rack.back(empty);
        }
    }

    /** Lays {@code load} on the tier {@code tier} of {@code rack}; null, and nothing laid, where one of its ways finds no lane or the tier then carries more than {@code most} positions somewhere. */
    private static @Nullable Seat put(PipeRack rack, int tier, Load load, int most) {
        int height = rack.tiers().get(tier);
        var before = rack.mark();
        try {
            var slots = new ArrayList<Slot>();
            for (var leg : load.legs()) {
                var lane = rack.ride(height, load.bore(), leg.from(), leg.to()).lane();
                slots.add(new Slot(lane.column(), lane.position(), (lane.from() + lane.to()) / 2));
            }
            if (rack.taken(height) <= most) return new Seat(tier, List.copyOf(slots));
        } catch (IllegalStateException full) {
            // Nothing: the next tier.
        }
        rack.back(before);
        return null;
    }
}

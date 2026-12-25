package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * What every reactor of a world shares, so that many reactors cost little memory: one {@link BedTable.Axis} per
 * component and tag set, and one {@link BedTable.CrackRows} per catalyst kernel or cracking law and package cuts, each kept once by content in a
 * bounded map ({@link #ENTRIES} entries, the least recently used out). A table holds its references, so an entry evicted while
 * in use stays alive with its holders. Safe on the engine's worker threads.
 */
final class BedShared {
    /** The entries each map keeps. */
    static final int ENTRIES = 64;

    private BedShared() {
    }

    private static <K, V> Map<K, V> lru() {
        return new LinkedHashMap<>(16, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > ENTRIES;
            }
        };
    }

    private static final Map<AxisKey, BedTable.Axis> AXES = lru();
    private static final Map<RowsKey, BedTable.CrackRows> ROWS = lru();
    private static final Map<LawsKey, BedCycle.Laws> LAWS = lru();

    /** The shared axis equal in content to {@code axis} (it, the first time). */
    static BedTable.Axis axis(BedTable.Axis axis) {
        var key = new AxisKey(axis);
        synchronized (AXES) {
            return AXES.computeIfAbsent(key, k -> axis);
        }
    }

    /**
     * The shared rows of a kernel ({@code b}, {@code c}, its light end) on {@code axis} (by identity) and {@code cuts} with the
     * components' hydrogen shares; {@code make} builds them the first time.
     */
    static BedTable.CrackRows kernel(BedTable.Axis axis, List<StangelandKernel.Cut> cuts, double b, double c, List<Reaction.Cracking.Gas> lightEnd, double[] hydrogen,
                                     Supplier<BedTable.CrackRows> make) {
        return rows(new RowsKey(axis, List.of(List.copyOf(cuts), b, c, lightEnd), hydrogen.clone()), make);
    }

    /** The shared rows of thermal cracking by {@code law} on {@code axis} and its {@code species}; {@code make} builds them the first time. */
    static BedTable.CrackRows thermal(BedTable.Axis axis, Reaction.Cracking law, List<Cracking.Species> species, Supplier<BedTable.CrackRows> make) {
        return rows(new RowsKey(axis, List.of(law, List.copyOf(species)), new double[0]), make);
    }

    private static BedTable.CrackRows rows(RowsKey key, Supplier<BedTable.CrackRows> make) {
        synchronized (ROWS) {
            var rows = ROWS.get(key);
            if (rows == null) {
                rows = make.get();
                ROWS.put(key, rows);
            }
            return rows;
        }
    }

    /**
     * The shared laws of {@code axis} (by identity: a table's axis is the shared one, {@link #axis}) and {@code records} (by
     * content); {@code make} builds them the first time.
     */
    static BedCycle.Laws laws(BedTable.Axis axis, List<com.wormzjl.icheme.science.reaction.Reaction> records, Supplier<BedCycle.Laws> make) {
        var key = new LawsKey(axis, List.copyOf(records));
        synchronized (LAWS) {
            var laws = LAWS.get(key);
            if (laws == null) {
                laws = make.get();
                LAWS.put(key, laws);
            }
            return laws;
        }
    }

    private record AxisKey(BedTable.Axis a) {
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof AxisKey(BedTable.Axis b))) return false;
            return a.components().equals(b.components()) && Arrays.equals(a.molarMass(), b.molarMass()) && Arrays.equals(a.cut(), b.cut())
                    && a.tags().equals(b.tags()) && Arrays.equals(a.tagMolarMass(), b.tagMolarMass()) && Arrays.equals(a.partOf(), b.partOf())
                    && Arrays.equals(a.bound(), b.bound()) && a.hydrogen() == b.hydrogen() && a.hydrogenSulfide() == b.hydrogenSulfide() && a.ammonia() == b.ammonia();
        }

        @Override
        public int hashCode() {
            return Objects.hash(a.components(), Arrays.hashCode(a.molarMass()), a.tags(), Arrays.hashCode(a.tagMolarMass()));
        }
    }

    private record LawsKey(BedTable.Axis axis, List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        @Override
        public boolean equals(Object o) {
            return o instanceof LawsKey k && axis == k.axis && records.equals(k.records);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(axis) * 31 + records.hashCode();
        }
    }

    private record RowsKey(BedTable.Axis axis, List<Object> law, double[] hydrogen) {
        @Override
        public boolean equals(Object o) {
            return o instanceof RowsKey k && axis == k.axis && law.equals(k.law) && Arrays.equals(hydrogen, k.hydrogen);
        }

        @Override
        public int hashCode() {
            return Objects.hash(System.identityHashCode(axis), law, Arrays.hashCode(hydrogen));
        }
    }
}

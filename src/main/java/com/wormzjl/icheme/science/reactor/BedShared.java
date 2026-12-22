package com.wormzjl.icheme.science.reactor;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * What every reactor of a world shares (the owner's word of 2026-12-12 on the reactor's memory): one {@link BedTable.Axis} per
 * component and tag set, and one {@link BedTable.KernelRows} per catalyst kernel and package cuts, each kept once by content in a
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
    private static final Map<KernelKey, BedTable.KernelRows> KERNELS = lru();
    private static final Map<LawsKey, BedCycle.Laws> LAWS = lru();

    /** The shared axis equal in content to {@code axis} (it, the first time). */
    static BedTable.Axis axis(BedTable.Axis axis) {
        var key = new AxisKey(axis);
        synchronized (AXES) {
            return AXES.computeIfAbsent(key, k -> axis);
        }
    }

    /** The shared rows of a kernel ({@code b}, {@code c}) on {@code cuts} with the cuts' hydrogen shares; {@code make} builds them the first time. */
    static BedTable.KernelRows kernel(List<StangelandKernel.Cut> cuts, double b, double c, double[] cutHydrogen, double butanes, double pentanes,
                                      Supplier<BedTable.KernelRows> make) {
        var key = new KernelKey(List.copyOf(cuts), b, c, cutHydrogen.clone(), butanes, pentanes);
        synchronized (KERNELS) {
            var rows = KERNELS.get(key);
            if (rows == null) {
                rows = make.get();
                KERNELS.put(key, rows);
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

    /** The maps' sizes (tests). */
    static int[] sizes() {
        synchronized (AXES) {
            synchronized (KERNELS) {
                return new int[]{AXES.size(), KERNELS.size()};
            }
        }
    }

    private record AxisKey(BedTable.Axis a) {
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof AxisKey(BedTable.Axis b))) return false;
            return a.components().equals(b.components()) && Arrays.equals(a.molarMass(), b.molarMass()) && Arrays.equals(a.cut(), b.cut())
                    && a.tags().equals(b.tags()) && Arrays.equals(a.tagMolarMass(), b.tagMolarMass()) && Arrays.equals(a.partOf(), b.partOf())
                    && a.hydrogen() == b.hydrogen() && a.hydrogenSulfide() == b.hydrogenSulfide() && a.ammonia() == b.ammonia()
                    && a.butanes() == b.butanes() && a.pentanes() == b.pentanes();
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

    private record KernelKey(List<StangelandKernel.Cut> cuts, double b, double c, double[] hydrogen, double butanes, double pentanes) {
        @Override
        public boolean equals(Object o) {
            return o instanceof KernelKey k && cuts.equals(k.cuts) && Double.compare(b, k.b) == 0 && Double.compare(c, k.c) == 0
                    && Arrays.equals(hydrogen, k.hydrogen) && Double.compare(butanes, k.butanes) == 0 && Double.compare(pentanes, k.pentanes) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(cuts, b, c, Arrays.hashCode(hydrogen), butanes, pentanes);
        }
    }
}

package com.wormzjl.icheme.science.pollution;

import java.util.Arrays;
import java.util.Objects;

/**
 * The ground as its readers see it (batch 2026-11-18-ground-pollution, plan G2): per column one index byte
 * ({@link MapColumns#quantise}, the map's scale: 50 per index unit, 255 at 5.1), published once per installed pass. The
 * map, the meter and the world effects read this on the server thread and never touch the worker's arrays. Immutable.
 */
public final class GroundSnapshot {
    public static final GroundSnapshot EMPTY = new GroundSnapshot(new long[0], new int[0], new double[0]);

    private final long[] columns;
    private final int[] values;
    /** Each column's soil water pH ({@link SoilWater#ph(GroundField, long)}); NaN where it holds no entry the pH reads. */
    private final double[] ph;

    private GroundSnapshot(long[] columns, int[] values, double[] ph) {
        this.columns = columns;
        this.values = values;
        this.ph = ph;
    }

    /**
     * The snapshot of {@code field}: every column whose byte is above 0, with its soil water pH (batch
     * 2026-12-04-steam-generation, WP12: solved here, once per installed pass, only for a published column that holds a tag
     * the pH reads). The index stays the amount's (Q8 A).
     */
    public static GroundSnapshot of(GroundField field, GroundSettings settings) {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(settings, "settings");
        long[] columns = new long[field.size()];
        int[] values = new int[field.size()];
        double[] ph = new double[field.size()];
        int n = 0;
        for (int i = 0; i < field.size(); i++) {
            long column = field.column(i);
            int v = MapColumns.quantise(field.index(column, settings));
            if (v == 0) continue;
            columns[n] = column;
            values[n] = v;
            ph[n] = SoilWater.ph(field, column);
            n++;
        }
        return new GroundSnapshot(Arrays.copyOf(columns, n), Arrays.copyOf(values, n), Arrays.copyOf(ph, n));
    }

    public int size() {
        return columns.length;
    }

    public long column(int i) {
        return columns[i];
    }

    /** The {@code i}-th column's byte (0 to 255). */
    public int value(int i) {
        return values[i];
    }

    /** A column's byte; 0 when absent. */
    public int value(long column) {
        int i = Arrays.binarySearch(columns, column);
        return i < 0 ? 0 : values[i];
    }

    /** A column's index, to the byte's resolution; 0 when absent. */
    public double index(long column) {
        return MapColumns.dequantise(value(column));
    }

    /** A column's soil water pH; NaN when the column is absent or holds no entry the pH reads. */
    public double ph(long column) {
        int i = Arrays.binarySearch(columns, column);
        return i < 0 ? Double.NaN : ph[i];
    }
}

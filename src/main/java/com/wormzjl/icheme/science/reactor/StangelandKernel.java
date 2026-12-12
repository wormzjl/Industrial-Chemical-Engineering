package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Hydrocracking's product kernel (K3.6; Stangeland 1974, eqs. 4 to 8, read; the law check's {@code products}, {@code rateS},
 * {@code rateM}): what a cracked cut becomes, as shares over the butanes, the pentanes and every lighter cut, integrated over
 * each product's boiling range, and the rate curve over the boiling point. The papers' forms are in Celsius and Fahrenheit:
 * every temperature comes in as kelvin and is converted once, at {@link #CELSIUS}.
 *
 * <p>Each row sums to 1 to the bit in {@link Row#total}'s order: its largest entry is 1 less the others. A cut too light to
 * have a product range has no row: it does not crack. The parameters {@code B} and {@code C} come from the catalyst's acid
 * support; {@code B} outside -2 to 1 would give a negative share and is refused.
 */
public final class StangelandKernel {
    private StangelandKernel() {
    }

    /** Kelvin to Celsius. */
    static final double CELSIUS = 273.15;
    /** The lower edge of a cut open below, K: n-pentane's normal boiling point, the assays' first edge (the law check's). */
    public static final double OPEN_LOWER_KELVIN = 309.22;
    /** The butanes' decay with the boiling point, per degree Fahrenheit (Stangeland eq. 5). */
    static final double BUTANE_DECAY = .00693;

    /**
     * A printed form of the kernel: the butanes' share {@code C exp(-0.00693 (1.8 t_b - offset))} (t_b in °C), and the products
     * spread from {@code start} (°C) to the cut's boiling point less {@code gap} (K). Stangeland's own (F: from 50 F to TBP less
     * 100 F) and Mohanty, Saraf and Kunzru 1991's (eqs. 4 and 5: from 2.5 °C to t_b less 50 °C).
     */
    public record Form(double offset, double start, double gap) {
        public static final Form STANGELAND = new Form(218, 10, 100 / 1.8), MOHANTY = new Form(229.5, 2.5, 50);
    }

    /** A cut's normal boiling point and its range's edges, K. */
    public record Cut(double boilingKelvin, double lowerKelvin, double upperKelvin) {
    }

    /**
     * The cuts' ranges from their records: a cut open below starts at {@link #OPEN_LOWER_KELVIN}; a cut open above ends as far
     * above its boiling point as its lower edge is below it ({@code 2 t_b - lower}). {@code lower} and {@code upper} hold null
     * where the record has no edge.
     */
    public static List<Cut> cuts(double[] boilingKelvin, Double[] lowerKelvin, Double[] upperKelvin) {
        var out = new ArrayList<Cut>(boilingKelvin.length);
        for (int i = 0; i < boilingKelvin.length; i++) {
            double lo = lowerKelvin[i] != null ? lowerKelvin[i] : OPEN_LOWER_KELVIN;
            double hi = upperKelvin[i] != null ? upperKelvin[i] : 2 * boilingKelvin[i] - lo;
            out.add(new Cut(boilingKelvin[i], lo, hi));
        }
        return List.copyOf(out);
    }

    /**
     * A cracked cut's products as shares of its mass: butanes, pentanes, each cut ({@code cuts[j]} of the cracked cut itself is
     * 0) and {@code kept}, the share that lands back in the cut's own range (no reaction). {@code largest} is the index of the
     * entry written as 1 less the others, in {@link #total}'s order: 0 butanes, 1 pentanes, 2 + i cut {@code i}, 2 + n kept.
     */
    public record Row(double butanes, double pentanes, double[] cuts, double kept, int largest) {
        /** The entry at index {@code k} of {@link #total}'s order. */
        public double entry(int k) {
            return k == 0 ? butanes : k == 1 ? pentanes : k - 2 < cuts.length ? cuts[k - 2] : kept;
        }

        /** The entries' count: butanes, pentanes, the cuts and kept. */
        public int entries() {
            return cuts.length + 3;
        }

        /** The row's sum: every entry but the largest in index order, then the largest. Exactly 1. */
        public double total() {
            double s = 0;
            for (int k = 0; k < entries(); k++) if (k != largest) s += entry(k);
            return s + entry(largest);
        }
    }

    /**
     * Cut {@code j}'s row over {@code cuts} (lightest first) with the kernel's {@code b} and {@code c}, or empty where the cut is too
     * light to have a product range. Stangeland eqs. 5 to 8: {@code P(t) = (y² + B (y³ - y²)) (1 - c4)}, {@code y} the product's
     * boiling point between {@code start} and the cut's boiling point less {@code gap}; a product range's share is {@code P}'s rise
     * over it.
     */
    public static Optional<Row> row(List<Cut> cuts, int j, double b, double c, Form form) {
        if (!(b >= -2 && b <= 1)) throw new IllegalArgumentException("kernel B: in -2 to 1, got " + b);
        if (!(c >= 0) || Double.isInfinite(c)) throw new IllegalArgumentException("kernel C: not negative and finite, got " + c);
        double tb = cuts.get(j).boilingKelvin - CELSIUS, top = tb - form.gap;
        if (top <= form.start) return Optional.empty();
        double c4 = Math.min(1, c * DeterministicMath.exp(-BUTANE_DECAY * (1.8 * tb - form.offset)));
        int n = cuts.size();
        double c5 = share(cuts.get(0).lowerKelvin - CELSIUS, top, b, c4, form);
        var out = new double[n];
        double kept = 0;
        for (int i = 0; i <= j; i++) {
            double x = share(Math.min(cuts.get(i).upperKelvin - CELSIUS, top), top, b, c4, form) - share(Math.min(cuts.get(i).lowerKelvin - CELSIUS, top), top, b, c4, form);
            if (i == j) kept = x;
            else out[i] = x;
        }
        var raw = new Row(c4, c5, out, kept, 0);
        int largest = 0;
        for (int k = 1; k < raw.entries(); k++) if (raw.entry(k) > raw.entry(largest)) largest = k;
        double others = 0;
        for (int k = 0; k < raw.entries(); k++) if (k != largest) others += raw.entry(k);
        double closing = 1 - others;
        return Optional.of(new Row(largest == 0 ? closing : c4, largest == 1 ? closing : c5, closed(out, largest, closing), largest == n + 2 ? closing : kept, largest));
    }

    private static double[] closed(double[] cuts, int largest, double closing) {
        if (largest >= 2 && largest - 2 < cuts.length) cuts[largest - 2] = closing;
        return cuts;
    }

    /** {@code P(t)}: the share of the products boiling below {@code t} °C. */
    private static double share(double t, double top, double b, double c4, Form form) {
        double y = Math.min(1, Math.max(0, (t - form.start) / (top - form.start)));
        return (y * y + b * (y * y * y - y * y)) * (1 - c4);
    }

    /**
     * Stangeland's rate (eq. 4) of a cut boiling at {@code boilingKelvin}, relative: {@code k = T + A (T³ - T)} with {@code T} the
     * boiling point in thousands of degrees Fahrenheit; 0 at or below 0.25, and 33 % and 78 % of it below 0.325 and 0.375.
     */
    public static double stangelandRate(double a, double boilingKelvin) {
        double t = ((boilingKelvin - CELSIUS) * 1.8 + 32) / 1000;
        if (t <= .25) return 0;
        return (t + a * (t * t * t - t)) * (t < .325 ? .33 : t < .375 ? .78 : 1);
    }

    /** Mohanty, Saraf and Kunzru 1991's rate (eq. 9) of a cut boiling at {@code boilingKelvin}, relative: 1.00 at the 638 K cut; 0 below 127 °C. */
    public static double mohantyRate(double boilingKelvin) {
        double t = boilingKelvin - CELSIUS;
        if (t < 127) return 0;
        return .494 + .52e-2 * t - 2.185e-5 * t * t + .312e-7 * t * t * t;
    }

    /**
     * The hydrogen a kilogram of the cracked cut takes, kg: the products' formula hydrogen less the feed's, with the carbon
     * conserved (the law check's {@code crack}: the products of a kilogram cracked weigh {@code 1 + g}, their shares over
     * {@code 1 - kept}). Hydrogen shares are mass shares of each formula: {@code feed} the cracked cut's, {@code cuts} each cut's,
     * {@code butanes} and {@code pentanes} the light products'.
     */
    public static double hydrogenPerKilogram(Row row, double feed, double[] cuts, double butanes, double pentanes) {
        double cracked = 1 - row.kept(), h = row.butanes() * butanes + row.pentanes() * pentanes;
        for (int i = 0; i < cuts.length; i++) h += row.cuts()[i] * cuts[i];
        double products = h / cracked;
        return (1 - feed) / (1 - products) - 1;
    }
}

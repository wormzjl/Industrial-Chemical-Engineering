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
 * <p>Each row's light entries are the butanes and the pentanes ({@link CrackRow}). A cut too light to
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
    /** The compound the kernel's pentanes are booked as. */
    public static final String PENTANES = "N-pentane";
    /** The butanes' decay with the boiling point, per degree Fahrenheit (Stangeland eq. 5). */
    static final double BUTANE_DECAY = .00693;

    /**
     * A printed form of the kernel: the butanes' share {@code C exp(-0.00693 (1.8 t_b - offset))} (t_b in °C), and the products
     * spread from {@code start} (°C) to the cut's boiling point less {@code gap} (K). Production cracks with Stangeland's own (F:
     * from 50 F to TBP less 100 F); the tests hold Mohanty, Saraf and Kunzru 1991's (eqs. 4 and 5) beside it.
     */
    public record Form(double offset, double start, double gap) {
        public static final Form STANGELAND = new Form(218, 10, 100 / 1.8);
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
     * Cut {@code j}'s row over {@code cuts} (lightest first) with the kernel's {@code b} and {@code c}, or empty where the cut is too
     * light to have a product range. Stangeland eqs. 5 to 8: {@code P(t) = (y² + B (y³ - y²)) (1 - c4)}, {@code y} the product's
     * boiling point between {@code start} and the cut's boiling point less {@code gap}; a product range's share is {@code P}'s rise
     * over it.
     */
    public static Optional<CrackRow> row(List<Cut> cuts, int j, double b, double c, Form form) {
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
        return Optional.of(CrackRow.closed(new double[]{c4, c5}, out, kept));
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
}

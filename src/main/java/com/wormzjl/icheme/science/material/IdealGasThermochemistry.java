package com.wormzjl.icheme.science.material;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.List;
import java.util.Objects;

/**
 * A record's ideal-gas thermochemistry block (batch 2026-11-16-solute-reaction-system, CK-0: {@code
 * ideal_gas_thermochemistry}, or {@code carbon_thermochemistry} on a solid), NASA Glenn nine-coefficient form: its ranges
 * ascending and touching, the first starting at or below {@link #LATEST_START_KELVIN}, and the standard entropy at 298.15 K
 * and 1 bar by the first range's polynomial, which it was written with. A refusal names the field.
 */
public record IdealGasThermochemistry(double standardEntropy, List<Range> ranges, String source, String revision) {
    /** The latest start of the first range, K: its polynomial gives the reference point at 298.15 K ({@link IdealGasThermo}). */
    public static final double LATEST_START_KELVIN = 300;
    /** The reference temperature, K. */
    static final double REFERENCE_KELVIN = 298.15;

    /** One range: {@code [from, to]} K and its nine coefficients {@code a1..a7, b1, b2}. */
    public record Range(double from, double to, double[] coefficients) {
        public Range {
            Objects.requireNonNull(coefficients);
            if (coefficients.length != 9) throw new IllegalArgumentException("coefficients: nine, a1 to a7, b1 and b2, got " + coefficients.length);
            coefficients = coefficients.clone();
            for (double c : coefficients) if (!Double.isFinite(c)) throw new IllegalArgumentException("coefficients: a non-finite number");
            if (!(from > 0) || !Double.isFinite(to) || !(to > from)) throw new IllegalArgumentException("from_kelvin/to_kelvin: 0 < from < to, got " + from + " and " + to);
        }
        @Override public double[] coefficients() { return coefficients.clone(); }
        double cpOverR(double t) { var a = coefficients; return a[0] / (t * t) + a[1] / t + a[2] + t * (a[3] + t * (a[4] + t * (a[5] + t * a[6]))); }
        double hOverR(double t) { var a = coefficients; return -a[0] / t + a[1] * DeterministicMath.log(t) + t * (a[2] + t * (a[3] / 2 + t * (a[4] / 3 + t * (a[5] / 4 + t * a[6] / 5)))) + a[7]; }
        double sOverR(double t) { var a = coefficients; return -a[0] / (2 * t * t) - a[1] / t + a[2] * DeterministicMath.log(t) + t * (a[3] + t * (a[4] / 2 + t * (a[5] / 3 + t * a[6] / 4))) + a[8]; }
    }

    public IdealGasThermochemistry {
        Objects.requireNonNull(source); Objects.requireNonNull(revision);
        ranges = List.copyOf(ranges);
        if (ranges.isEmpty()) throw new IllegalArgumentException("ranges: at least one");
        for (int k = 1; k < ranges.size(); k++) {
            double end = ranges.get(k - 1).to(), start = ranges.get(k).from();
            if (start > end) throw new IllegalArgumentException("ranges[" + k + "].from_kelvin: a gap after " + end + " K, got " + start);
            if (start < end) throw new IllegalArgumentException("ranges[" + k + "].from_kelvin: an overlap before " + end + " K, got " + start);
        }
        if (ranges.getFirst().from() > LATEST_START_KELVIN) throw new IllegalArgumentException("ranges[0].from_kelvin: the first range must start at or below " + LATEST_START_KELVIN + " K, got " + ranges.getFirst().from());
        if (!(ranges.getLast().to() > REFERENCE_KELVIN)) throw new IllegalArgumentException("ranges: the ranges must hold 298.15 K");
        if (!Double.isFinite(standardEntropy)) throw new IllegalArgumentException("standard_entropy_j_per_mol_kelvin: a finite number");
    }
}

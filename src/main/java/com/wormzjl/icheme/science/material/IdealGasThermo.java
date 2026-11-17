package com.wormzjl.icheme.science.material;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A species' ideal-gas thermochemistry to flame temperatures (batch 2026-11-16-solute-reaction-system, CK-0): the record's
 * formation enthalpy and its NASA Glenn nine-coefficient block ({@link IdealGasThermochemistry}: NASA/TP-2002-211556). Pure.
 *
 * <p>Per range, {@code cp/R = a1 T^-2 + a2 T^-1 + a3 + a4 T + a5 T^2 + a6 T^3 + a7 T^4},
 * {@code H/(RT) = -a1 T^-2 + a2 ln(T)/T + a3 + a4 T/2 + a5 T^2/3 + a6 T^3/4 + a7 T^4/5 + b1/T},
 * {@code S/R = -a1 T^-2/2 - a2/T + a3 ln T + a4 T + a5 T^2/2 + a6 T^3/3 + a7 T^4/4 + b2}. The block gives only the shape:
 * {@link #enthalpy} is the record's formation enthalpy plus the source's {@code H(T) - H(298.15)}, so the heats of formation
 * (and the heating values that rest on them) stay the records'. {@link #entropy} is at 1 bar; {@link #gibbs} is
 * {@code H - T S}. A solid (graphite) takes the same form.</p>
 *
 * <p>The reference point is the first range's own polynomial at 298.15 K, also for a first range that starts at 300 K
 * (sulfur dioxide, hydrogen chloride, graphite: 1.85 K outside the fit, where the source defines its formation enthalpy):
 * {@code H(298.15)}, which {@link #enthalpy} subtracts, and the block's stored standard entropy are that polynomial's.</p>
 *
 * <p>A property request outside the ranges (below the first range's start, above the last range's end) holds the heat
 * capacity at the end's value, so {@code H} and {@code S} continue with their value and slope from that end. The caller
 * says so through the island's data-range notices ({@code DataRangeNotices.check(what, T, minimumKelvin(), maximumKelvin(),
 * "K", node)}); nothing here holds.</p>
 */
public final class IdealGasThermo {
    /** The gas constant of the source's form, J/mol K. */
    public static final double R = 8.31446261815324;
    /** The reference temperature of the formation enthalpy, K. */
    public static final double REFERENCE_KELVIN = 298.15;
    /** The standard pressure of {@link #entropy}, Pa. */
    public static final double STANDARD_PASCAL = 1e5;

    private final double formationEnthalpy;
    private final IdealGasThermochemistry block;
    /** The source's {@code H(298.15)}, J/mol, on its own datum, by the first range's polynomial: what {@link #enthalpy} subtracts. */
    private final double sourceReference;

    private IdealGasThermo(double formationEnthalpy, IdealGasThermochemistry block) {
        if (!Double.isFinite(formationEnthalpy)) throw new IllegalArgumentException("formation enthalpy: a finite number");
        this.formationEnthalpy = formationEnthalpy; this.block = Objects.requireNonNull(block);
        this.sourceReference = IdealGasThermo.R * block.ranges().getFirst().hOverR(REFERENCE_KELVIN);
    }

    /** A species of formation enthalpy {@code formationEnthalpy} (J/mol at 298.15 K, the record's) and block {@code block}. */
    public static IdealGasThermo of(double formationEnthalpy, IdealGasThermochemistry block) { return new IdealGasThermo(formationEnthalpy, block); }

    public IdealGasThermochemistry block() { return block; }
    public double formationEnthalpy() { return formationEnthalpy; }
    /** The data range's lower end, K: below it the heat capacity is held. */
    public double minimumKelvin() { return block.ranges().getFirst().from(); }
    /** The data range's upper end, K: above it the heat capacity is held. */
    public double maximumKelvin() { return block.ranges().getLast().to(); }
    /** Whether {@code kelvin} lies outside the data range (the caller's notice). */
    public boolean outside(double kelvin) { return kelvin < minimumKelvin() || kelvin > maximumKelvin(); }

    /** The heat capacity at {@code kelvin}, J/mol K. */
    public double cp(double kelvin) { check(kelvin); return R * range(clamp(kelvin)).cpOverR(clamp(kelvin)); }
    /** The standard entropy at 298.15 K and 1 bar by the first range's polynomial, J/mol K: what the block stores. */
    public double referenceEntropy() { return R * block.ranges().getFirst().sOverR(REFERENCE_KELVIN); }
    /** The source's {@code H(298.15)} by the first range's polynomial, J/mol, on the source's datum. */
    public double referenceEnthalpy() { return sourceReference; }
    /** The enthalpy at {@code kelvin}, J/mol: the record's formation enthalpy plus the source's {@code H(T) - H(298.15)}. */
    public double enthalpy(double kelvin) { check(kelvin); return formationEnthalpy + sourceEnthalpy(kelvin) - sourceReference; }
    /** The source's {@code H(T) - H(298.15)}, J/mol. */
    public double sensibleEnthalpy(double kelvin) { check(kelvin); return sourceEnthalpy(kelvin) - sourceReference; }
    /** The entropy at {@code kelvin} and 1 bar, J/mol K. */
    public double entropy(double kelvin) {
        check(kelvin);
        double t = clamp(kelvin); var r = range(t);
        double s = R * r.sOverR(t);
        return t == kelvin ? s : s + R * r.cpOverR(t) * DeterministicMath.log(kelvin / t);
    }
    /** The Gibbs energy {@code H - T S} at {@code kelvin} and 1 bar, J/mol. */
    public double gibbs(double kelvin) { return enthalpy(kelvin) - kelvin * entropy(kelvin); }

    private double sourceEnthalpy(double kelvin) {
        double t = clamp(kelvin); var r = range(t);
        double h = R * r.hOverR(t);
        return t == kelvin ? h : h + R * r.cpOverR(t) * (kelvin - t);
    }
    private double clamp(double kelvin) { return Math.min(Math.max(kelvin, minimumKelvin()), maximumKelvin()); }
    /** The range holding {@code t} (inside the data range); at a joint, the upper one. */
    private IdealGasThermochemistry.Range range(double t) {
        var ranges = block.ranges();
        for (int k = ranges.size() - 1; k > 0; k--) if (t >= ranges.get(k).from()) return ranges.get(k);
        return ranges.getFirst();
    }
    private static void check(double kelvin) { if (!(kelvin > 0) || Double.isInfinite(kelvin)) throw new IllegalArgumentException("temperature: above 0 K and finite, got " + kelvin); }

    /** The joints of the block: per joint {@code [T, cp below, cp above, H below, H above, S below, S above]} on the source's datum. */
    public List<double[]> joints() {
        var out = new ArrayList<double[]>();
        var ranges = block.ranges();
        for (int k = 1; k < ranges.size(); k++) {
            var lo = ranges.get(k - 1); var hi = ranges.get(k); double t = hi.from();
            out.add(new double[]{t, R * lo.cpOverR(t), R * hi.cpOverR(t), R * lo.hOverR(t), R * hi.hOverR(t), R * lo.sOverR(t), R * hi.sOverR(t)});
        }
        return out;
    }
}

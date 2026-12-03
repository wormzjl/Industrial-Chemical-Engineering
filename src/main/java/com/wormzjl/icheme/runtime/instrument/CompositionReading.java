package com.wormzjl.icheme.runtime.instrument;

import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;

import java.util.List;
import java.util.function.IntFunction;

/**
 * A composition sensor's channel read off committed contents (batch 2026-12-01-control-system, brief 6): a read, no flash,
 * probe or solve. The contents are three rows by label, 0 the oil liquid, 1 the aqueous liquid, 2 the gas, each a row of
 * moles on the view's axis and a volume at the contents' temperature and pressure; solids are counted in no share.
 *
 * <table>
 * <caption>The laws: n the moles, M the molar masses, V a row's volume, v a compound's volume in a row</caption>
 * <tr><th>Channel</th><th>MOLE</th><th>MASS</th><th>VOLUME</th></tr>
 * <tr><td>PHASE r</td><td>sum_c n[r][c] / sum n</td><td>the same with n M</td><td>V[r] / sum V</td></tr>
 * <tr><td>WATER_CUT</td><td>rows [1] / ([0] + [1])</td><td>the same with n M</td><td>V[1] / (V[0] + V[1])</td></tr>
 * <tr><td>COMPOUND c in R</td><td>sum_R n[r][c] / sum_R sum_j n[r][j]</td><td>the same with n M</td><td>sum_R v[r][c] / sum_R V[r]</td></tr>
 * </table>
 *
 * <p>A compound's volume in a row, rule B (owner, 2026-12-01), from the row's kernel partial molar volumes {@code vbar}: every
 * compound but water {@code n vbar}; water the rest of the row's volume, which also holds the model's water volume
 * correction. A row with no water shares its volume in proportion to {@code n vbar}; where water's rest would be below 0,
 * water is 0 and the others are shared so. A row whose partial volumes are unavailable makes a volume channel on it
 * unavailable.</p>
 */
public final class CompositionReading {
    private CompositionReading() {}

    /** The rows of {@code phase}: OIL {0}, AQUEOUS {1}, GAS {2}, LIQUIDS {0, 1}, OVERALL {0, 1, 2}. */
    static int[] rows(Sensor.Phase phase) {
        return switch (phase) {
            case OIL -> new int[] {0};
            case AQUEOUS -> new int[] {1};
            case GAS -> new int[] {2};
            case LIQUIDS -> new int[] {0, 1};
            case OVERALL -> new int[] {0, 1, 2};
        };
    }

    /**
     * Channel {@code channel} of the contents {@code moles} (three rows on {@code axis}) and {@code volumes} (three, m3), with
     * molar masses {@code weights} (kg/mol, on the axis): a fraction from 0 to 1, or NaN where it is unavailable (an empty
     * phase or contents, a compound the axis does not hold, a row whose partial volumes {@code vbar} gives as null).
     * {@code vbar} is asked at most once a row, and only by a volume channel on a compound, for a row that holds contents.
     */
    public static double value(Sensor.Channel channel, double[][] moles, double[] volumes, double[] weights, List<String> axis,
                               IntFunction<double[]> vbar) {
        if (moles.length != 3 || volumes.length != 3) throw new IllegalArgumentException("Composition needs three rows");
        double top, bottom;
        switch (channel.subject()) {
            case PHASE, WATER_CUT -> {
                int[] over = channel.subject() == Sensor.Subject.PHASE ? new int[] {0, 1, 2} : new int[] {0, 1};
                int[] of = channel.subject() == Sensor.Subject.PHASE ? rows(channel.phase()) : new int[] {1};
                top = 0;
                bottom = 0;
                for (int r : over) {
                    double amount = channel.basis() == Sensor.Basis.VOLUME ? volumes[r] : amount(moles[r], weights, channel.basis() == Sensor.Basis.MASS, -1);
                    bottom += amount;
                    if (r == of[0]) top += amount;
                }
            }
            case COMPOUND -> {
                int c = axis.indexOf(channel.compound());
                if (c < 0) return Double.NaN;
                top = 0;
                bottom = 0;
                int water = water(axis);
                for (int r : rows(channel.phase())) {
                    if (channel.basis() != Sensor.Basis.VOLUME) {
                        boolean mass = channel.basis() == Sensor.Basis.MASS;
                        top += amount(moles[r], weights, mass, c);
                        bottom += amount(moles[r], weights, mass, -1);
                        continue;
                    }
                    bottom += volumes[r];
                    if (!holds(moles[r])) continue;
                    double[] v = rowVolumes(moles[r], volumes[r], vbar.apply(r), water);
                    if (v == null) return Double.NaN;
                    top += v[c];
                }
            }
            default -> throw new IllegalStateException();
        }
        if (!(bottom > 0) || !Double.isFinite(top) || !Double.isFinite(bottom)) return Double.NaN;
        return Math.min(1, Math.max(0, top / bottom));
    }

    /**
     * Each compound's volume in one row, rule B: {@code n vbar} for every compound but {@code water}, water the rest of
     * {@code volume}; null where {@code vbar} is null or the row's {@code n vbar} cannot share its volume.
     */
    static double[] rowVolumes(double[] n, double volume, double[] vbar, int water) {
        if (vbar == null || vbar.length != n.length) return null;
        double[] v = new double[n.length];
        double others = 0;
        for (int j = 0; j < n.length; j++) if (j != water) others += n[j] * vbar[j];
        if (water >= 0 && n[water] > 0) {
            double rest = volume - others;
            if (rest >= 0) {
                for (int j = 0; j < n.length; j++) v[j] = j == water ? rest : n[j] * vbar[j];
                return v;
            }
            // Water's rest below 0: water is 0 and the others take the row's volume.
        }
        if (!(others > 0) || !Double.isFinite(others)) return null;
        for (int j = 0; j < n.length; j++) v[j] = j == water ? 0 : volume * n[j] * vbar[j] / others;
        return v;
    }

    /** The water's index on {@code axis}: the last compound, where the list has it; else -1. */
    static int water(List<String> axis) {
        return !axis.isEmpty() && axis.getLast().equals(CubicPhaseEvaluator.WATER) ? axis.size() - 1 : -1;
    }

    private static boolean holds(double[] row) {
        for (double n : row) if (n > 0) return true;
        return false;
    }

    /** The row's moles (or mass), of compound {@code only}, or of every compound where it is -1. */
    private static double amount(double[] row, double[] weights, boolean mass, int only) {
        double sum = 0;
        for (int j = 0; j < row.length; j++) if (only < 0 || j == only) sum += mass ? row[j] * weights[j] : row[j];
        return sum;
    }
}

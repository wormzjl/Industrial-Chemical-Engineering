package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.HoldupTable;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;

/**
 * A holdup's table in force on the world list (batch 2026-12-25-amine-absorption, out of {@link DesalterOperation}): per phase (gas, oil, aqueous) and
 * component the share of the component in the phase, its price (J/mol) and its volume per mole (m³/mol); each phase's density; the moles it was asked
 * on. What a cycle's arithmetic reads on the server thread, for the desalter and the storage tank alike.
 */
record HoldupPrices(double[][] share, double[][] enthalpy, double[][] volume, double[] density, double[] asked) {
    static final int GAS = FluidThermodynamics.GAS, OIL = FluidThermodynamics.OIL, AQ = FluidThermodynamics.AQUEOUS;

    /**
     * {@code t}, the phases of {@code moles} on {@code model}'s list, on the world list {@code axis} by compound id. A compound off its list (it first
     * arrived after the job) takes each held phase's per-kg values. A component the table held none of (off its list, or water where the job held none)
     * is wholly in its home phase, the aqueous for water and the oil else, or in the first phase the table holds (oil, aqueous, gas).
     */
    static HoldupPrices of(List<String> axis, double[] weights, int water, FluidThermodynamics model, double[] moles, HoldupTable.Phases t) {
        int n = axis.size();
        var list = model.components();
        double[][] share = new double[3][n], h = new double[3][n], v = new double[3][n];
        boolean[] on = new boolean[n];
        double[] asked = new double[n];
        for (int k = 0; k < list.size(); k++) {
            int w = axis.indexOf(list.get(k));
            if (w < 0) continue;
            on[w] = true;
            asked[w] = moles[k];
            for (int q = 0; q < 3; q++) {
                share[q][w] = t.share()[q][k];
                h[q][w] = t.enthalpy()[q][k];
                v[q][w] = t.volume()[q][k];
            }
        }
        double[] mw = model.molecularWeights();
        for (int q = 0; q < 3; q++) {
            if (!(t.density()[q] > 0)) continue;
            double hk = Double.NaN, vk = Double.NaN;
            for (int k = 0; k < list.size(); k++)
                if (mw[k] > 0) {
                    hk = t.enthalpy()[q][k] / mw[k];
                    vk = t.volume()[q][k] / mw[k];
                    break;
                }
            if (Double.isNaN(vk)) continue;
            for (int w = 0; w < n; w++)
                if (!on[w]) {
                    h[q][w] = hk * weights[w];
                    v[q][w] = vk * weights[w];
                }
        }
        for (int w = 0; w < n; w++) {
            if (share[GAS][w] + share[OIL][w] + share[AQ][w] > 0) continue;
            int home = w == water ? AQ : OIL;
            if (!(t.density()[home] > 0)) home = t.density()[OIL] > 0 ? OIL : t.density()[AQ] > 0 ? AQ : GAS;
            share[home][w] = 1;
        }
        return new HoldupPrices(share, h, v, t.density().clone(), asked);
    }

    /** The shares of {@code moles} in each phase by this table ({@link HoldupTable#split}). */
    double[][] split(double[] moles) {
        return HoldupTable.split(share, asked, moles);
    }

    boolean holds(int phase) {
        return density[phase] > 0;
    }

    /** The volume of phase {@code q} of {@code moles} at the shares {@code split} ({@link #split}), m³. */
    double phaseVolume(double[][] split, double[] moles, int q) {
        double v = 0;
        for (int w = 0; w < moles.length; w++) if (moles[w] > 0) v += moles[w] * split[q][w] * volume[q][w];
        return v;
    }

    /**
     * The tags that go with a draw of {@code moles} from {@code standing}, whose tags are {@code held}: by each carrier's share of what stands, except the
     * water's ions where it holds free water ({@code free}): a dissolved or an acid-gas tag on the water rides the aqueous phase's water alone (the tag
     * pass's scope FREE), so the draw takes {@code aqueous}, its share of the aqueous phase standing, never any with the water dissolved in the oil.
     */
    static TagSet drawn(TagModel tags, TagSet held, double[] standing, double[] moles, int water, boolean free, double aqueous) {
        var kg = held.kg();
        for (int q = 0; q < kg.length; q++) {
            var row = kg[q];
            boolean ion = free && tags.tags().get(q).tagClass() != TagKind.TagClass.BOUND;
            for (int w = 0; w < row.length; w++) row[w] = ion && w == water ? row[w] * aqueous : standing[w] > 0 ? row[w] * Math.min(1, moles[w] / standing[w]) : 0;
        }
        return tags.adopt(kg);
    }
}

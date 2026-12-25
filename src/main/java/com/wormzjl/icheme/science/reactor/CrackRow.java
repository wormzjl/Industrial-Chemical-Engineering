package com.wormzjl.icheme.science.reactor;

/**
 * What a cracked cut becomes, as shares of its mass: the light compounds ({@code light}, in the order of the law that made the
 * row: {@link BedTable.CrackRows#light}), each cut ({@code cuts}, the cracked cut's own 0) and {@code kept}, the share that lands
 * back in the cut's own range (no reaction). {@code largest} is the index of the entry written as 1 less the others, in
 * {@link #total}'s order: the light compounds, the cuts, kept; so a row sums to 1 to the bit.
 */
public record CrackRow(double[] light, double[] cuts, double kept, int largest) {
    public CrackRow {
        light = light.clone();
        cuts = cuts.clone();
    }

    /** The row of the given shares, its largest entry (the first of equals) written as 1 less the others. */
    public static CrackRow closed(double[] light, double[] cuts, double kept) {
        var raw = new CrackRow(light, cuts, kept, 0);
        int largest = 0;
        for (int k = 1; k < raw.entries(); k++) if (raw.entry(k) > raw.entry(largest)) largest = k;
        double others = 0;
        for (int k = 0; k < raw.entries(); k++) if (k != largest) others += raw.entry(k);
        double closing = 1 - others;
        double[] a = light.clone(), b = cuts.clone();
        if (largest < a.length) a[largest] = closing;
        else if (largest < a.length + b.length) b[largest - a.length] = closing;
        return new CrackRow(a, b, largest == a.length + b.length ? closing : kept, largest);
    }

    /** The light compounds' shares: a copy (a row is shared by every reactor with its law; {@link #entry} reads by index). */
    @Override
    public double[] light() {
        return light.clone();
    }

    /** The cuts' shares: a copy. */
    @Override
    public double[] cuts() {
        return cuts.clone();
    }

    /** The light compounds' count: the entry of cut {@code i} is {@code lights() + i}. */
    public int lights() {
        return light.length;
    }

    /** The entry at index {@code k} of {@link #total}'s order. */
    public double entry(int k) {
        return k < light.length ? light[k] : k - light.length < cuts.length ? cuts[k - light.length] : kept;
    }

    /** The entries' count: the light compounds, the cuts and kept. */
    public int entries() {
        return light.length + cuts.length + 1;
    }

    /** The row's sum: every entry but the largest in index order, then the largest. Exactly 1. */
    public double total() {
        double s = 0;
        for (int k = 0; k < entries(); k++) if (k != largest) s += entry(k);
        return s + entry(largest);
    }

    /** This row with its first light entry spread over {@code shares} (they sum to 1), in their order, before the other light entries. */
    public CrackRow spread(double[] shares) {
        double[] out = new double[shares.length + light.length - 1];
        for (int k = 0; k < shares.length; k++) out[k] = light[0] * shares[k];
        System.arraycopy(light, 1, out, shares.length, light.length - 1);
        return closed(out, cuts, kept);
    }

    /**
     * The hydrogen a kilogram of the cracked cut takes, kg: the products' formula hydrogen less the feed's, with the carbon
     * conserved (the law check's {@code crack}: the products of a kilogram cracked weigh {@code 1 + g}, their shares over
     * {@code 1 - kept}). Hydrogen shares are mass shares of each formula: {@code feed} the cracked cut's, {@code light} the light
     * compounds', {@code cuts} each cut's.
     */
    public double hydrogenPerKilogram(double feed, double[] light, double[] cuts) {
        return (1 - feed) / (1 - productsHydrogen(light, cuts)) - 1;
    }

    /** The products' formula hydrogen, mass share, from the light compounds' and the cuts' own. */
    public double productsHydrogen(double[] light, double[] cuts) {
        double cracked = 1 - kept, h = 0;
        for (int i = 0; i < this.light.length; i++) h += this.light[i] * light[i];
        for (int i = 0; i < cuts.length; i++) h += this.cuts[i] * cuts[i];
        return h / cracked;
    }
}

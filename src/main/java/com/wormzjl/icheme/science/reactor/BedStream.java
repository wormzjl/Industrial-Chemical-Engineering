package com.wormzjl.icheme.science.reactor;

/**
 * An amount of the bed's fluid (K3.9): moles by component on the table's axis, each tag's kilograms on each carrier
 * ({@code tags[tag][component]}) and the enthalpy (J, the property model's datum). The arrays belong to the record.
 */
public record BedStream(double[] moles, double[][] tags, double enthalpy) {
    /** Nothing, on an axis of {@code components} and {@code tags}. */
    public static BedStream empty(int components, int tags) {
        return new BedStream(new double[components], new double[tags][components], 0);
    }

    /** Its mass, kg, with {@code molarMass} kg/mol on its axis, summed in index order. */
    public double mass(double[] molarMass) {
        double m = 0;
        for (int i = 0; i < moles.length; i++) m += moles[i] * molarMass[i];
        return m;
    }

    /** Tag {@code t} on every carrier, kg, summed in index order. */
    public double tag(int t) {
        double s = 0;
        for (double v : tags[t]) s += v;
        return s;
    }

    /** This stream times {@code factor}: moles, tags and enthalpy alike. */
    public BedStream times(double factor) {
        var m = new double[moles.length];
        for (int i = 0; i < m.length; i++) m[i] = moles[i] * factor;
        var t = new double[tags.length][];
        for (int k = 0; k < t.length; k++) {
            t[k] = new double[tags[k].length];
            for (int i = 0; i < t[k].length; i++) t[k][i] = tags[k][i] * factor;
        }
        return new BedStream(m, t, enthalpy * factor);
    }

    /** This stream and {@code other} together. */
    public BedStream plus(BedStream other) {
        var m = new double[moles.length];
        for (int i = 0; i < m.length; i++) m[i] = moles[i] + other.moles[i];
        var t = new double[tags.length][];
        for (int k = 0; k < t.length; k++) {
            t[k] = new double[tags[k].length];
            for (int i = 0; i < t[k].length; i++) t[k][i] = tags[k][i] + other.tags[k][i];
        }
        return new BedStream(m, t, enthalpy + other.enthalpy);
    }

    /** A copy whose arrays the caller may change. */
    public BedStream copy() {
        return times(1);
    }
}

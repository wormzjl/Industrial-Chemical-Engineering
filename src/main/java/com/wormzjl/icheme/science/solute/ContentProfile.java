package com.wormzjl.icheme.science.solute;

/**
 * A crude's solute contents as a pure function of its numbers (batch 2026-11-16-solute-reaction-system, plan 5.1, 5.6,
 * decisions D2 and D13): {@code content[tag][compound] = min(cap[tag], factor[tag] * profile[tag][compound])}, kg of tag per
 * kg of the carrier. A crude is its mass shares on the conserved axis and one factor per tag; no grade is named. The
 * functions take plain arrays (no catalog type), use plain arithmetic, and run every sum in a stated order, so every JDK gives
 * the same bits.
 *
 * <p>Mass shares {@code w} cover the whole conserved axis (every compound, summing to 1); a compound that is no cut has
 * profile 0 and carries nothing. Two crudes mixed at a mass ratio carry, per compound, the sum of their amounts: the blend's
 * whole value is the mass-weighted mean of theirs (D2), which is why contents ride as amounts per (tag, carrier).</p>
 */
public final class ContentProfile {
    private ContentProfile() {}

    /**
     * {@code content[t][c] = min(caps[t], factors[t] * profile[t][c])}. Refuses NaN, a negative profile value or factor, a cap
     * not above 0, and arrays of unequal length.
     */
    public static double[][] contents(double[][] profile, double[] factors, double[] caps) {
        if (profile.length != factors.length || profile.length != caps.length) throw new IllegalArgumentException("profile, factors and caps differ in length");
        var out = new double[profile.length][];
        for (int t = 0; t < profile.length; t++) {
            double factor = factors[t], cap = caps[t];
            if (!(factor >= 0) || Double.isInfinite(factor)) throw new IllegalArgumentException("factor: must be finite and not negative");
            requireCap(cap);
            var row = profile[t]; out[t] = new double[row.length];
            for (int c = 0; c < row.length; c++) { requireProfile(row[c]); out[t][c] = Math.min(cap, factor * row[c]); }
        }
        return out;
    }

    /** The whole crude's value of one tag, kg per kg of crude: the sum over c of {@code massShares[c] * row[c]}, in index order. */
    public static double whole(double[] row, double[] massShares) {
        if (row.length != massShares.length) throw new IllegalArgumentException("row and mass shares differ in length");
        double sum = 0;
        for (int c = 0; c < row.length; c++) sum += massShares[c] * row[c];
        return sum;
    }

    /**
     * A fitted factor: {@code factor}, the whole-crude value it reaches ({@code reached}, kg per kg of crude), and whether the
     * cap cut the target off ({@code capped}: then {@code reached} is below the target).
     */
    public record Fit(double factor, double reached, boolean capped) {}

    /**
     * The factor f with {@code whole(min(cap, f * profileRow), massShares) == target}. {@code g(f)} is piecewise linear and
     * never falls; its largest value is {@code gmax = cap * (sum of w[c] over p[c] > 0)}. A target at or below 0 gives factor 0;
     * a target at or above {@code gmax} gives the largest break point {@code cap / p[c]}, reached {@code gmax}, capped (an
     * all-zero profile: factor 0, reached 0, capped when the target is above 0). Otherwise the cuts with {@code p[c] > 0} are
     * sorted by their break point {@code cap / p[c]} (ties by index) and the segments walked: with the first k capped,
     * {@code f = (target - cap * W_capped) / S_open}, the first f at or below the next break point is the answer. Both sums run
     * in that sorted order. Refuses NaN, a negative share or profile value and a cap not above 0.
     */
    public static Fit fit(double[] profileRow, double[] massShares, double target, double cap) {
        if (profileRow.length != massShares.length) throw new IllegalArgumentException("profile row and mass shares differ in length");
        if (Double.isNaN(target)) throw new IllegalArgumentException("target: NaN");
        requireCap(cap);
        int n = 0;
        for (int c = 0; c < profileRow.length; c++) { requireProfile(profileRow[c]); requireShare(massShares[c]); if (profileRow[c] > 0) n++; }
        if (target <= 0) return new Fit(0, 0, false);
        // The cuts that carry the tag, sorted by break point, ties by index.
        var order = new Integer[n];
        for (int c = 0, i = 0; c < profileRow.length; c++) if (profileRow[c] > 0) order[i++] = c;
        java.util.Arrays.sort(order, (a, b) -> { int r = Double.compare(cap / profileRow[a], cap / profileRow[b]); return r != 0 ? r : Integer.compare(a, b); });
        double held = 0;
        for (int i = 0; i < n; i++) held += massShares[order[i]];
        double gmax = cap * held;
        if (n == 0) return new Fit(0, 0, true);
        double last = cap / profileRow[order[n - 1]];
        if (target >= gmax) return new Fit(last, gmax, true);
        double capped = 0;
        for (int k = 0; k < n; k++) {
            double open = 0;
            for (int i = k; i < n; i++) open += massShares[order[i]] * profileRow[order[i]];
            double next = cap / profileRow[order[k]];
            if (open > 0) {
                double f = (target - cap * capped) / open;
                if (f <= next) return new Fit(f, reached(profileRow, massShares, f, cap), false);
            }
            capped += massShares[order[k]];
        }
        return new Fit(last, gmax, true);
    }

    /** {@code whole(min(cap, f * p), w)}, in index order. */
    private static double reached(double[] p, double[] w, double f, double cap) {
        double sum = 0;
        for (int c = 0; c < p.length; c++) sum += w[c] * Math.min(cap, f * p[c]);
        return sum;
    }

    /**
     * A {@link #holdup} row: kg of the tag per kg of each carrier, and whether the cap cut the target off on some carrier
     * (then the whole is below the target, or 0 where no carrier holds a share).
     */
    public record Spread(double[] row, boolean capped) {}

    /**
     * The row of a {@link TagKind.Distribution#HOLDUP} tag (salt, hydrolysable chloride: dispersed brine and crystals, which
     * belong to the oil as a whole, not to a boiling range): every carrier {@code c} with {@code carries[c]} and a share above
     * 0 holds {@code min(cap, target * h[c] / H)} kg per kg, every other carrier 0, {@code H} the sum of
     * {@code share[c] * h[c]} over those carriers in index order and {@code h} the carriers' holdup weights (the cuts' content
     * blocks, {@code holdup_weight}; 1 where none is stated). With every weight 1 it is the same content on every cut, to the
     * bit. So the whole ({@link #whole}) is the target where the cap does not cut it. A target at or below 0 gives all zeros,
     * not capped; a target above 0 with {@code H = 0} gives all zeros, capped. Refuses NaN, a negative share, a weight not
     * finite and above 0 on a carrier that holds a share, arrays of unequal length and a cap not above 0.
     */
    public static Spread holdup(double[] massShares, boolean[] carries, double[] holdup, double target, double cap) {
        if (massShares.length != carries.length || holdup.length != carries.length) throw new IllegalArgumentException("mass shares, carriers and weights differ in length");
        if (Double.isNaN(target)) throw new IllegalArgumentException("target: NaN");
        requireCap(cap);
        double held = 0;
        for (int c = 0; c < massShares.length; c++) {
            requireShare(massShares[c]);
            if (!(carries[c] && massShares[c] > 0)) continue;
            if (!(holdup[c] > 0) || Double.isInfinite(holdup[c])) throw new IllegalArgumentException("holdup weight: must be finite and above 0");
            held += massShares[c] * holdup[c];
        }
        var row = new double[massShares.length];
        if (target <= 0) return new Spread(row, false);
        if (!(held > 0)) return new Spread(row, true);
        boolean capped = false;
        for (int c = 0; c < row.length; c++) {
            if (!(carries[c] && massShares[c] > 0)) continue;
            double asked = target * holdup[c] / held;
            if (asked > cap) capped = true;
            row[c] = Math.min(cap, asked);
        }
        return new Spread(row, capped);
    }

    /** Contents bounded by their sum groups ({@link #bounded}), and per tag whether the bound cut it. */
    public record Bounded(double[][] contents, boolean[] cut) {}

    /**
     * {@code contents} with each sum group's bound (WP3b): on each carrier where the members of a group (the tags whose
     * {@code groups[t]} is that group's id; null for none) sum to {@code s} above the group's maximum {@code m}
     * ({@code maxima[t]}, the same on every member), every member is scaled by {@code m / s}, so their ratio is kept. The sums
     * run in tag order. A new array; {@code contents} is not changed, and a carrier under its bounds keeps every bit. Refuses
     * arrays of unequal length, members of one group with different maxima and a maximum outside (0, 1].
     */
    public static Bounded bounded(double[][] contents, String[] groups, double[] maxima) {
        int n = contents.length;
        if (groups.length != n || maxima.length != n) throw new IllegalArgumentException("contents, groups and maxima differ in length");
        var out = new double[n][];
        for (int t = 0; t < n; t++) out[t] = contents[t].clone();
        var cut = new boolean[n];
        var done = new java.util.HashSet<String>();
        for (int t = 0; t < n; t++) {
            String group = groups[t];
            if (group == null || !done.add(group)) continue;
            double maximum = maxima[t];
            if (!(maximum > 0 && maximum <= 1)) throw new IllegalArgumentException("sum maximum: must lie in (0, 1]");
            var members = new java.util.ArrayList<Integer>();
            for (int u = t; u < n; u++) if (group.equals(groups[u])) {
                if (maxima[u] != maximum) throw new IllegalArgumentException("sum group " + group + ": its members have different maxima");
                if (out[u].length != out[t].length) throw new IllegalArgumentException("sum group " + group + ": rows differ in length");
                members.add(u);
            }
            for (int c = 0; c < out[t].length; c++) {
                double sum = 0;
                for (int u : members) sum += out[u][c];
                if (!(sum > maximum)) continue;
                double scale = maximum / sum;
                for (int u : members) if (out[u][c] > 0) { out[u][c] *= scale; cut[u] = true; }
            }
        }
        return new Bounded(out, cut);
    }

    /**
     * The part tags' contents (K1 of batch 2026-12-12-catalyst-records): a new array equal to {@code contents}, except that each
     * part {@code t} ({@code parents[t] >= 0}) holds {@code shares[t][c] * contents[parents[t]][c]} kg per kg on each carrier,
     * so a part scales with its parent's factor, target, cap and sum group. A parent is no part. Refuses arrays of unequal
     * length, a share outside [0, 1], and a carrier whose parts of one parent sum above 1 (summed in tag order).
     */
    public static double[][] parts(double[][] contents, int[] parents, double[][] shares) {
        int n = contents.length;
        if (parents.length != n || shares.length != n) throw new IllegalArgumentException("contents, parents and shares differ in length");
        var out = new double[n][];
        for (int t = 0; t < n; t++) out[t] = contents[t].clone();
        for (int t = 0; t < n; t++) {
            int p = parents[t];
            if (p < 0) continue;
            if (p >= n || parents[p] >= 0) throw new IllegalArgumentException("parts: tag " + t + "'s parent " + p + " is no whole tag");
            if (shares[t].length != contents[p].length) throw new IllegalArgumentException("parts: rows differ in length");
            for (int c = 0; c < shares[t].length; c++) {
                double share = shares[t][c];
                if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("parts: a share must lie in [0, 1], got " + share);
                out[t][c] = share * contents[p][c];
            }
        }
        for (int p = 0; p < n; p++) {
            if (parents[p] >= 0) continue;
            for (int c = 0; c < contents[p].length; c++) {
                double sum = 0;
                for (int t = 0; t < n; t++) if (parents[t] == p) sum += shares[t][c];
                if (sum > 1) throw new IllegalArgumentException("parts: the parts of tag " + p + " sum to " + sum + " of it on carrier " + c + ", above 1");
            }
        }
        return out;
    }

    private static void requireCap(double cap) { if (!(cap > 0) || Double.isInfinite(cap)) throw new IllegalArgumentException("cap: must be finite and above 0"); }
    private static void requireProfile(double value) { if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException("profile: must be finite and not negative"); }
    private static void requireShare(double value) { if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException("mass share: must be finite and not negative"); }
}

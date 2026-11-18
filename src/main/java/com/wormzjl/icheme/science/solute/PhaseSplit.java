package com.wormzjl.icheme.science.solute;

/**
 * A vessel's tags into its phase outlets (batch 2026-11-16-solute-reaction-system, WP8a; plan 5.4): the network's own rule per
 * carrier, by the tag's class, as {@code TagTransport} scopes its systems (its {@code Pass.system} and {@code strand}). Pure and
 * Minecraft-free. This is the rule's one home: {@code TagTransport} keeps its own arithmetic for now and may call this later.
 *
 * <ul>
 * <li>{@code BOUND}: with the carrier's moles in every phase.</li>
 * <li>{@code DISSOLVED}: with the carrier's liquid moles, each liquid outlet in its share. A carrier with no liquid strands
 * the tag as the network does: {@code HEAVIEST_CUT} moves it to the heaviest cut that carries the tag and holds liquid,
 * {@code WATER} to the water where it carries the tag and holds liquid, and the moved amount splits by its new carrier's liquid.
 * A {@code STAY} tag, or one with no target, has no stock to stay in on a sheet: it leaves with its carrier's moles (the
 * vapour), so every tag closes.</li>
 * <li>{@code ACID_GAS}: with the carrier's liquids where the carrier has liquid, else with its gas.</li>
 * </ul>
 * On the water carrier a dissolved tag and a liquid acid gas are ions (WP6 P3a): where an outlet flagged aqueous holds water,
 * they go with the aqueous outlets' water alone (the oil's dissolved water carries none); else with the liquid water as above.
 * Each share's last outlet takes the remainder, so each (tag, carrier) closes to the bit. A debt (an account's negative
 * amount) splits as any amount. An amount on a carrier no outlet holds is returned in {@link Result#kept}.
 */
public final class PhaseSplit {
    private PhaseSplit() {}

    /** Per outlet its tags, kg {@code [outlet][tag][carrier]}, and what no outlet takes, kg {@code [tag][carrier]}. */
    public record Result(double[][][] outlets, double[][] kept) {}

    /**
     * {@code tags} (kg, {@code [tag][carrier]}) into outlets of {@code moles} ({@code [outlet][carrier]}); {@code liquid[k]}
     * whether outlet {@code k} is a liquid. The outlets' moles are what the vessel holds, phase by phase.
     */
    public static Result split(TagModel model, double[][] tags, double[][] moles, boolean[] liquid) {
        return split(model, tags, moles, liquid, new boolean[liquid.length]);
    }

    /**
     * The same, {@code aqueous[k]} whether outlet {@code k} is the free water (an aqueous liquid; WP6 P3a): the water
     * carrier's ions go with the aqueous outlets that hold water, where one does.
     */
    public static Result split(TagModel model, double[][] tags, double[][] moles, boolean[] liquid, boolean[] aqueous) {
        int n = moles.length, tagCount = tags.length, carriers = tags.length == 0 ? 0 : tags[0].length;
        if (liquid.length != n || aqueous.length != n) throw new IllegalArgumentException("liquid or aqueous flags and outlets differ in count");
        int water = model.water();
        boolean[] free = new boolean[n];
        boolean freeWater = false;
        for (int k = 0; k < n; k++) if (aqueous[k] && liquid[k] && water >= 0 && water < carriers && moles[k][water] > 0) { free[k] = true; freeWater = true; }
        var liquidMoles = new double[carriers];
        for (int k = 0; k < n; k++) if (liquid[k]) for (int c = 0; c < carriers; c++) liquidMoles[c] += moles[k][c];
        var out = new double[n][tagCount][carriers];
        var kept = new double[tagCount][carriers];
        boolean[] all = new boolean[n], liquids = liquid.clone(), gas = new boolean[n];
        java.util.Arrays.fill(all, true);
        for (int k = 0; k < n; k++) gas[k] = !liquid[k];
        for (int t = 0; t < tagCount; t++) {
            var kind = model.tags().get(t);
            int stranded = -1;
            if (kind.tagClass() == TagKind.TagClass.DISSOLVED && kind.stranded() != TagKind.Stranded.STAY)
                stranded = kind.stranded() == TagKind.Stranded.WATER ? (model.carriesAt(t, model.water()) && liquidMoles[model.water()] > 0 ? model.water() : -1)
                        : model.heaviestCut(t, liquidMoles);
            for (int c = 0; c < carriers; c++) {
                double a = tags[t][c];
                if (a == 0) continue;
                int carrier = c;
                boolean[] scope;
                boolean ions = c == water && freeWater;
                switch (kind.tagClass()) {
                    case BOUND -> scope = all;
                    case ACID_GAS -> scope = liquidMoles[c] > 0 ? ions ? free : liquids : gas;
                    default -> {
                        if (ions) scope = free;
                        else if (liquidMoles[c] > 0) scope = liquids;
                        else if (stranded >= 0) { carrier = stranded; scope = stranded == water && freeWater ? free : liquids; }
                        else scope = all;
                    }
                }
                if (!give(out, t, carrier, a, moles, scope, model.accountAt(t))) kept[t][c] += a;
            }
        }
        return new Result(out, kept);
    }

    /** {@code a} of tag {@code t} on {@code carrier} into the outlets of {@code scope} by their moles of it; false where they hold none. */
    private static boolean give(double[][][] out, int t, int carrier, double a, double[][] moles, boolean[] scope, boolean account) {
        double total = 0;
        int last = -1;
        for (int k = 0; k < moles.length; k++) if (scope[k] && moles[k][carrier] > 0) { total += moles[k][carrier]; last = k; }
        if (last < 0) return false;
        double rest = a;
        for (int k = 0; k < moles.length; k++) {
            if (!scope[k] || !(moles[k][carrier] > 0)) continue;
            if (k == last) { out[k][t][carrier] += account ? rest : Math.max(0, rest); break; }
            double share = a * (moles[k][carrier] / total);
            out[k][t][carrier] += share;
            rest -= share;
        }
        return true;
    }
}

package com.wormzjl.icheme.science.reaction;

import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;

/**
 * Records acting on one site's tags for one residence time (batch 2026-11-16-solute-reaction-system, WP8c; plan 7.2, 8.2,
 * 8.5): the arithmetic a column's bottom ({@code BottomSite}) and a sheet's heat side both call. Pure and Minecraft-free.
 *
 * <p>In the catalog's order: the at-once records settle first on the starting amounts (caustic takes its chloride before
 * any of it hydrolyses, WP7e); then the first-order records act on what is left by the passage form {@code X = 1 - exp(-k
 * τ)} (records that use the same tag share {@code X} of their summed {@code k} by their {@code k}, as {@code
 * TagTransport.react} does in a vessel); then the at-once records settle again on the result. A record that acts in both
 * passes sums its {@code converted} and its {@code share}. Which records act, and each first-order record's {@code k}, are
 * the caller's: a sump's one temperature, a passage's Simpson mean of its ends.</p>
 *
 * <p>A made tag that the tag model turns into a solid ({@link TagModel#solids}: the coke) leaves the amounts as deposit in
 * the share {@code depositShare} (a column's trays: 0.4, plan 8.5; a heat side: 0, its solids form downstream); the rest
 * stays on its carrier. The record's heat per kg made counts the deposit's kilograms. Tags only: no mole changes and no
 * energy here; the caller books the result.</p>
 */
public final class SiteReaction {
    private SiteReaction() {}

    /**
     * What the records did. {@code delta}: the change of each amount, kg {@code [tag][carrier]}. {@code deposit}: kg of
     * deposit, per tag. {@code heat}: J the records took (positive: taken from the site). {@code converted}: per record the
     * kg of its first used tag it used. {@code share}: per record its passage share {@code X} (a first-order record), its used
     * share of the site's first used tag (an at-once record), 0 where it did not act.
     */
    public record Outcome(double[][] delta, double[] deposit, double heat, double[] converted, double[] share) {}

    /**
     * @param model        the tag axis
     * @param records      the records, in the catalog's order
     * @param used         per record its used tags' indices; {@code made} its made tags'
     * @param acts         per record whether it acts at this site (its window met, its law first-order or at once)
     * @param amounts      the site's tags, kg {@code [tag][carrier]}; not changed
     * @param carrierMoles the moles that place a made tag (the water where they hold water, else the lightest cut), per carrier
     * @param k            per first-order record that acts its rate constant, 1/s
     * @param tau          the residence time, s
     * @param depositShare the share of a solid-forming made tag that leaves as deposit
     */
    public static Outcome react(TagModel model, List<Reaction> records, int[][] used, int[][] made, boolean[] acts, double[][] amounts, double[] carrierMoles,
                                double[] k, double tau, double depositShare) {
        int tags = amounts.length, carriers = carrierMoles.length, n = records.size();
        var delta = new double[tags][carriers];
        var deposit = new double[tags];
        var converted = new double[n];
        var share = new double[n];
        double heat = 0;
        heat = settle(model, records, used, made, acts, amounts, delta, carrierMoles, deposit, converted, share, heat, depositShare);
        var sumK = new double[tags];
        for (int r = 0; r < n; r++) if (k[r] > 0) sumK[used[r][0]] += k[r];
        for (int r = 0; r < n; r++) {
            if (!(k[r] > 0)) continue;
            int u = used[r][0];
            double x = Reaction.passage(sumK[u], tau), part = k[r] / sumK[u];
            share[r] = x * part;
            for (int c = 0; c < carriers; c++) {
                double a = amounts[u][c] + delta[u][c];
                if (!(a > 0)) continue;
                double taken = a * x * part;
                delta[u][c] -= taken; converted[r] += taken;
                heat += make(model, records.get(r), made[r], taken, c, carrierMoles, delta, deposit, depositShare);
            }
        }
        heat = settle(model, records, used, made, acts, amounts, delta, carrierMoles, deposit, converted, share, heat, depositShare);
        return new Outcome(delta, deposit, heat, converted, share);
    }

    /**
     * One pass of the at-once records that act, in order, on the amounts plus {@code delta}: each changes {@code delta} and
     * adds to its {@code converted} and {@code share}; {@code heat} plus the heat they took, J.
     */
    private static double settle(TagModel model, List<Reaction> records, int[][] used, int[][] made, boolean[] acts, double[][] amounts, double[][] delta,
                                 double[] carrierMoles, double[] deposit, double[] converted, double[] share, double heat, double depositShare) {
        int carriers = carrierMoles.length, n = records.size();
        for (int r = 0; r < n; r++) {
            if (!acts[r] || !(records.get(r).law() instanceof Reaction.Transfer transfer)) continue;
            var record = records.get(r);
            if (transfer.limit().isPresent()) {
                int u = used[r][0], lim = index(model, transfer.limit().get().tag());
                if (lim < 0) continue;
                double held = 0, limit = 0;
                for (int c = 0; c < carriers; c++) { held += amounts[u][c] + delta[u][c]; limit += amounts[lim][c] + delta[lim][c]; }
                double e = Reaction.excess(held, limit, transfer.limit().get().factor());
                if (!(e > 0) || !(held > 0)) continue;
                double f = Math.min(1, e / held);
                share[r] += f;
                for (int c = 0; c < carriers; c++) {
                    double here = amounts[u][c] + delta[u][c];
                    if (here == 0) continue;
                    double taken = f == 1 ? here : here * f;
                    delta[u][c] -= taken; converted[r] += taken;
                    heat += make(model, record, made[r], taken, c, carrierMoles, delta, deposit, depositShare);
                }
                continue;
            }
            int u1 = used[r][0], u2 = used[r][1];
            double ratio = record.uses().get(1).ratio(), a = 0, b = 0, p1 = 0, p2 = 0;
            for (int c = 0; c < carriers; c++) {
                double x1 = amounts[u1][c] + delta[u1][c], x2 = amounts[u2][c] + delta[u2][c];
                a += x1; b += x2; p1 += Math.max(0, x1); p2 += Math.max(0, x2);
            }
            if (!(a > 0) || !(b > 0)) continue;
            // x kg of the first used tag with x * ratio of the second, each from its carriers above 0 in proportion (a debt is
            // carried, never used: TagTransport's settleNet; with no debt the same shares as its settleAtOnce).
            double x = Math.min(a, b / ratio), y = x * ratio;
            share[r] += x / a;
            for (int c = 0; c < carriers; c++) {
                double x1 = amounts[u1][c] + delta[u1][c], x2 = amounts[u2][c] + delta[u2][c];
                double used1 = x1 > 0 ? x1 * (x / p1) : 0, used2 = x2 > 0 ? x2 * (y / p2) : 0;
                delta[u1][c] -= used1; delta[u2][c] -= used2; converted[r] += used1;
                heat += make(model, record, made[r], used1, c, carrierMoles, delta, deposit, depositShare);
            }
        }
        return heat;
    }

    /** What {@code record} makes of {@code amount} kg of its first used tag that sat on carrier {@code c}; its heat, J. */
    private static double make(TagModel model, Reaction record, int[] made, double amount, int c, double[] carrierMoles, double[][] delta, double[] deposit, double depositShare) {
        double kg = 0;
        for (int m = 0; m < made.length; m++) {
            var make = record.makes().get(m); int t = made[m];
            double value = amount * make.ratio();
            kg += value;
            int at = place(model, t, make.placement(), c, carrierMoles);
            if (solid(model, t)) {
                double settles = value * depositShare;
                delta[t][at] += value - settles; deposit[t] += settles;
            } else delta[t][at] += value;
        }
        return record.enthalpyJoulePerKg() * kg;
    }

    /** The carrier a made tag lands on: {@code same} the used tag's; else the water where the site holds water, else the lightest cut it holds that carries the tag, else {@code c}. */
    private static int place(TagModel model, int t, Reaction.Placement placement, int c, double[] carrierMoles) {
        if (placement == Reaction.Placement.SAME) return c;
        int water = model.water();
        if (model.carriesAt(t, water) && carrierMoles[water] > 0) return water;
        int target = -1;
        for (int cc = 0; cc < carrierMoles.length; cc++) {
            double lower = model.cutLowerKelvinAt(cc);
            if (!model.carriesAt(t, cc) || !(carrierMoles[cc] > 0) || Double.isNaN(lower)) continue;
            if (target < 0 || lower < model.cutLowerKelvinAt(target)) target = cc;
        }
        return target >= 0 ? target : c;
    }

    private static boolean solid(TagModel model, int t) {
        var plan = model.solids();
        if (plan == null) return false;
        for (var e : plan.entries()) if (e.tag() == t) return true;
        return false;
    }

    /**
     * What the thermal cracking law did at a site (T3 stage 3). {@code moles}: the change of the site's moles per carrier,
     * signed (a ready cut loses what cracked, its products gain it by the law's yields, hydrogen sulfide its sulfur's share).
     * {@code delta}: the change of each tag, kg {@code [tag][carrier]}. {@code heat}: J the cracking took (at or above 0).
     * {@code share}: per carrier its share {@code X_c}, 0 where it does not crack. {@code crackedKg}: the mass cracked, and
     * {@code reactingKg} the reacting mass it is a share of.
     */
    public record Cracked(double[] moles, double[][] delta, double heat, double[] share, double crackedKg, double reactingKg) {}

    /**
     * The thermal cracking law at a site of one temperature for one residence time (T3 stage 3, the column's bottom; a
     * sheet's site calls it once the sheet lifts its hold): per carrier that cracks, {@code X_c = 1 - exp(-k_c(T) tau)} of
     * its reacting mass {@code m_c - S_c - C_c} ({@code m_c} its mass, {@code S_c} its spent tags, {@code C_c} its
     * {@code cracked}; the spent list holds {@code cracked_paid}); no tag is a reactant. A ready carrier's mass cracked turns
     * into its products at once ({@link CrackingPlan#apply}, the vessel's one expression, the heat taken in full); a carrier
     * whose products the list lacks keeps it as {@code cracked} on itself, for a vessel downstream. The site's own
     * {@code cracked} and {@code cracked_paid} are not converted here. {@code amounts} and {@code moles} are not changed.
     *
     * @param plan      the list's cracking plan
     * @param model     the tag axis
     * @param moles     the site's moles, per carrier
     * @param amounts   the site's tags, kg {@code [tag][carrier]}
     * @param molarMass kg/mol per carrier
     */
    public static Cracked crack(CrackingPlan plan, TagModel model, double[] moles, double[][] amounts, double[] molarMass, double kelvin, double tau) {
        int carriers = moles.length, tags = amounts.length, cracked = plan.cracked(), paid = plan.paid();
        var share = new double[carriers];
        var staged = new double[carriers];
        var delta = new double[tags][carriers];
        var spent = plan.spent();
        double crackedKg = 0, reactingKg = 0;
        boolean ready = false;
        for (int c = 0; c < carriers && c < plan.carriers(); c++) {
            if (plan.reactant(c) < 0 || !(moles[c] > 0)) continue;
            double m = moles[c] * molarMass[c], s = Math.max(0, amounts[cracked][c]);
            for (int t : spent) s += Math.max(0, amounts[t][c]);
            double reacting = m - s;
            if (!(reacting > 0)) continue;
            double x = Reaction.passage(plan.rate(c, kelvin), tau);
            double kg = x * reacting;
            if (!(kg > 0)) continue;
            share[c] = x; crackedKg += kg; reactingKg += reacting;
            if (plan.ready(c)) { staged[c] = kg; ready = true; }
            else delta[cracked][c] += kg;
        }
        var change = new double[carriers];
        double heat = 0;
        if (ready) {
            // The exchange's expression on the staged mass alone: cracked holds only what cracks here, cracked_paid none.
            var kg = new double[tags][];
            for (int t = 0; t < tags; t++) kg[t] = amounts[t].clone();
            kg[cracked] = staged;
            if (paid >= 0) kg[paid] = new double[carriers];
            var applied = plan.apply(moles, kg, molarMass, model);
            for (int c = 0; c < carriers; c++) change[c] = applied.moles()[c] - moles[c];
            for (int t = 0; t < tags; t++) {
                if (t == cracked || t == paid) continue;
                for (int c = 0; c < carriers; c++) delta[t][c] += applied.kg()[t][c] - amounts[t][c];
            }
            heat = applied.heat();
        }
        return new Cracked(change, delta, heat, share, crackedKg, reactingKg);
    }

    /** Each id's tag index; null where the model lacks one. */
    public static int[] indices(TagModel model, List<String> ids) {
        var out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) { out[i] = index(model, ids.get(i)); if (out[i] < 0) return null; }
        return out;
    }

    /** The tag {@code id}'s index, -1 where the model lacks it. */
    public static int index(TagModel model, String id) {
        for (int t = 0; t < model.tagCount(); t++) if (model.tags().get(t).id().equals(id)) return t;
        return -1;
    }
}

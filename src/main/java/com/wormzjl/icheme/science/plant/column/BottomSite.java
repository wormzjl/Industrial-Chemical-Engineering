package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;

/**
 * A running column's bottom as a reaction site (batch 2026-11-16-solute-reaction-system, WP7d; plan 7.2, 8.2, 8.5). Pure and
 * Minecraft-free, on the world list's tag axis, beside {@link TagSplit} and {@link TopSplit}.
 *
 * <p>What the cycle sends to the bottoms stands in the sump for {@code τ} (its normal level's volume over the bottoms'
 * volume flow) at the bottoms' temperature. Of each (tag, carrier) of what the cycle took, the part bound for the bottoms is
 * in the sump: the whole row of a dissolved tag that is no account (as {@link TagSplit} sends it), the share {@code bottoms
 * moles / pooled moles} of its carrier otherwise. Each record whose sites hold {@code COLUMN_BOTTOM} and whose window the
 * sump meets acts there, in the catalog's order: the at-once records settle first on the sump's starting amounts (caustic
 * takes its chloride before any of it hydrolyses, WP7e); then the first-order records act on what is left by the passage
 * form {@code X = 1 - exp(-k τ)} (records that use the same tag share {@code X} of their summed {@code k} by their {@code k},
 * as {@code TagTransport.react} does in a vessel); then the at-once records settle again on the result (the cores made in the
 * sump coke there). A record that acts in both passes sums its {@code converted} and its {@code share}. The window: the temperature at or above its minimum; oil is there when the bottoms hold a cut; there is no
 * free water and no gas in a column's sump (a record that requires either does not act, one that forbids free water may).</p>
 *
 * <p>A made tag that the tag model turns into a solid ({@link TagModel#solids}: the coke) is split at the column: 60 % stays
 * in the oil on its carrier, 40 % is the tray deposit (plan 8.5's game rule, {@link #DEPOSIT_SHARE}). The record's heat per
 * kg made counts the deposit's kilograms. Tags only: no mole changes and no energy here; the cycle books the result.</p>
 */
public final class BottomSite {
    private BottomSite() {}

    /** The share of a solid-forming made tag that settles on a column's trays (plan 8.5): the rest stays in the oil. */
    public static final double DEPOSIT_SHARE = .4;

    /**
     * The site's result. {@code pooled}: the cycle's tags after the site, kg {@code [tag][carrier]} (the input's rows bit for
     * bit where nothing acted on them). {@code consumed}: per tag the net kg used less made, signed: the difference of the two
     * pooled sums, which the ledger books as destroyed (a deposit never joins the pooled tags, so it leaves the tag world
     * here). {@code deposit}: kg of the tray deposit, per tag. {@code heat}: J the records
     * took (positive: taken from the bottoms). {@code converted}: per record the kg of its first used tag it used.
     * {@code share}: per record its passage share {@code X} (a first-order record), its used share of the sump's first used
     * tag (an at-once record), 0 where it did not act.
     */
    public record Result(double[][] pooled, double[] consumed, double[] deposit, double heat, double[] converted, double[] share) {
        /** The deposit over every tag, kg. */
        public double depositKg() { double s = 0; for (double d : deposit) s += d; return s; }
    }

    /**
     * @param model       the world tag axis
     * @param records     the catalog's records whose sites hold {@code COLUMN_BOTTOM}, in the catalog's order
     * @param pooled      what the cycle took, kg {@code [tag][carrier]}; not changed
     * @param pooledMoles the moles the cycle took, per carrier
     * @param bottoms     the bottoms product's moles of the cycle, per carrier
     * @param kelvin      the bottoms' temperature
     * @param tau         the sump's residence time, s
     */
    public static Result apply(TagModel model, List<Reaction> records, double[][] pooled, double[] pooledMoles, double[] bottoms, double kelvin, double tau) {
        int tags = pooled.length, carriers = pooledMoles.length, n = records.size();
        var delta = new double[tags][carriers];
        var deposit = new double[tags];
        var converted = new double[n];
        var share = new double[n];
        double heat = 0;
        boolean oil = false;
        for (int c = 0; c < carriers; c++) if (bottoms[c] > 0 && !Double.isNaN(model.cutLowerKelvinAt(c))) { oil = true; break; }
        // What is in the sump: the bottoms-bound part of each (tag, carrier).
        var sump = new double[tags][carriers];
        for (int t = 0; t < tags; t++) {
            boolean dissolved = model.tags().get(t).tagClass() == TagKind.TagClass.DISSOLVED && !model.accountAt(t);
            for (int c = 0; c < carriers; c++) {
                double a = pooled[t][c];
                if (a == 0) continue;
                sump[t][c] = dissolved ? a : pooledMoles[c] > 0 ? a * (bottoms[c] / pooledMoles[c]) : 0;
            }
        }
        if (!(tau > 0) || !oil) return new Result(copy(pooled), new double[tags], deposit, 0, converted, share);
        var used = new int[n][]; var made = new int[n][]; var acts = new boolean[n];
        for (int r = 0; r < n; r++) {
            var record = records.get(r);
            used[r] = indices(model, record.uses().stream().map(Reaction.Use::tag).toList());
            made[r] = indices(model, record.makes().stream().map(Reaction.Make::tag).toList());
            var w = record.window();
            acts[r] = used[r] != null && made[r] != null && kelvin >= w.minimumKelvin() && (!w.oil() || oil) && !w.freeWater() && !w.gas()
                    && (record.law() instanceof Reaction.FirstOrder || record.law() instanceof Reaction.Transfer);
        }
        // WP7e: the at-once records on the starting amounts first, in order.
        heat = settle(model, records, used, made, acts, sump, delta, pooledMoles, deposit, converted, share, heat);
        // The first-order records on what is left: X of the summed k of the records on one used tag, split by k.
        var sumK = new double[tags];
        var k = new double[n];
        for (int r = 0; r < n; r++) if (acts[r] && records.get(r).law() instanceof Reaction.FirstOrder first) { k[r] = first.k(kelvin); sumK[used[r][0]] += k[r]; }
        for (int r = 0; r < n; r++) {
            if (!(k[r] > 0)) continue;
            int u = used[r][0];
            double x = Reaction.passage(sumK[u], tau), part = k[r] / sumK[u];
            share[r] = x * part;
            for (int c = 0; c < carriers; c++) {
                double a = sump[u][c] + delta[u][c];
                if (!(a > 0)) continue;
                double taken = a * x * part;
                delta[u][c] -= taken; converted[r] += taken;
                heat += make(model, records.get(r), made[r], taken, c, pooledMoles, delta, deposit);
            }
        }
        // The at-once records again on the sump after them, in order.
        heat = settle(model, records, used, made, acts, sump, delta, pooledMoles, deposit, converted, share, heat);
        var out = new double[tags][];
        var consumed = new double[tags];
        for (int t = 0; t < tags; t++) {
            boolean moved = false;
            for (int c = 0; c < carriers; c++) if (delta[t][c] != 0) { moved = true; break; }
            if (!moved) { out[t] = pooled[t].clone(); continue; }
            out[t] = new double[carriers];
            double before = 0, after = 0;
            for (int c = 0; c < carriers; c++) { out[t][c] = pooled[t][c] + delta[t][c]; before += pooled[t][c]; after += out[t][c]; }
            consumed[t] = before - after;
        }
        return new Result(out, consumed, deposit, heat, converted, share);
    }

    /**
     * One pass of the at-once records whose window the sump meets, in order, on the sump's amounts plus {@code delta}: each
     * changes {@code delta} and adds to its {@code converted} and {@code share}; {@code heat} plus the heat they took, J.
     */
    private static double settle(TagModel model, List<Reaction> records, int[][] used, int[][] made, boolean[] acts, double[][] sump, double[][] delta,
                                 double[] pooledMoles, double[] deposit, double[] converted, double[] share, double heat) {
        int carriers = pooledMoles.length, n = records.size();
        for (int r = 0; r < n; r++) {
            if (!acts[r] || !(records.get(r).law() instanceof Reaction.Transfer transfer)) continue;
            var record = records.get(r);
            if (transfer.limit().isPresent()) {
                int u = used[r][0], lim = limit(model, transfer.limit().get().tag());
                if (lim < 0) continue;
                double held = 0, limit = 0;
                for (int c = 0; c < carriers; c++) { held += sump[u][c] + delta[u][c]; limit += sump[lim][c] + delta[lim][c]; }
                double e = Reaction.excess(held, limit, transfer.limit().get().factor());
                if (!(e > 0) || !(held > 0)) continue;
                double f = Math.min(1, e / held);
                share[r] += f;
                for (int c = 0; c < carriers; c++) {
                    double here = sump[u][c] + delta[u][c];
                    if (here == 0) continue;
                    double taken = f == 1 ? here : here * f;
                    delta[u][c] -= taken; converted[r] += taken;
                    heat += make(model, record, made[r], taken, c, pooledMoles, delta, deposit);
                }
                continue;
            }
            int u1 = used[r][0], u2 = used[r][1];
            double ratio = record.uses().get(1).ratio(), a = 0, b = 0, p1 = 0, p2 = 0;
            for (int c = 0; c < carriers; c++) {
                double x1 = sump[u1][c] + delta[u1][c], x2 = sump[u2][c] + delta[u2][c];
                a += x1; b += x2; p1 += Math.max(0, x1); p2 += Math.max(0, x2);
            }
            if (!(a > 0) || !(b > 0)) continue;
            // x kg of the first used tag with x * ratio of the second, each from its carriers above 0 in proportion (a debt is
            // carried, never used: TagTransport's settleNet; with no debt the same shares as its settleAtOnce).
            double x = Math.min(a, b / ratio), y = x * ratio;
            share[r] += x / a;
            for (int c = 0; c < carriers; c++) {
                double x1 = sump[u1][c] + delta[u1][c], x2 = sump[u2][c] + delta[u2][c];
                double used1 = x1 > 0 ? x1 * (x / p1) : 0, used2 = x2 > 0 ? x2 * (y / p2) : 0;
                delta[u1][c] -= used1; delta[u2][c] -= used2; converted[r] += used1;
                heat += make(model, record, made[r], used1, c, pooledMoles, delta, deposit);
            }
        }
        return heat;
    }

    /** What {@code record} makes of {@code amount} kg of its first used tag that sat on carrier {@code c}; its heat, J. */
    private static double make(TagModel model, Reaction record, int[] made, double amount, int c, double[] pooledMoles, double[][] delta, double[] deposit) {
        double kg = 0;
        for (int m = 0; m < made.length; m++) {
            var make = record.makes().get(m); int t = made[m];
            double value = amount * make.ratio();
            kg += value;
            int at = place(model, t, make.placement(), c, pooledMoles);
            if (solid(model, t)) {
                double settles = value * DEPOSIT_SHARE;
                delta[t][at] += value - settles; deposit[t] += settles;
            } else delta[t][at] += value;
        }
        return record.enthalpyJoulePerKg() * kg;
    }

    /** The carrier a made tag lands on: {@code same} the used tag's; else the water where the cycle took water, else the lightest cut it took that carries the tag, else {@code c}. */
    private static int place(TagModel model, int t, Reaction.Placement placement, int c, double[] pooledMoles) {
        if (placement == Reaction.Placement.SAME) return c;
        int water = model.water();
        if (model.carriesAt(t, water) && pooledMoles[water] > 0) return water;
        int target = -1;
        for (int cc = 0; cc < pooledMoles.length; cc++) {
            double lower = model.cutLowerKelvinAt(cc);
            if (!model.carriesAt(t, cc) || !(pooledMoles[cc] > 0) || Double.isNaN(lower)) continue;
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

    private static int[] indices(TagModel model, List<String> ids) {
        var out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) { out[i] = limit(model, ids.get(i)); if (out[i] < 0) return null; }
        return out;
    }

    private static int limit(TagModel model, String id) {
        for (int t = 0; t < model.tagCount(); t++) if (model.tags().get(t).id().equals(id)) return t;
        return -1;
    }

    private static double[][] copy(double[][] a) {
        var out = new double[a.length][];
        for (int i = 0; i < a.length; i++) out[i] = a[i].clone();
        return out;
    }
}

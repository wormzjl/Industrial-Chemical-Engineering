package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;

/**
 * A running column's tags through one cycle's split (batch 2026-11-16-solute-reaction-system, WP7a; plan 5.4): what the
 * cycle took from its inlets, per (tag, carrier), into its products. Pure and Minecraft-free, on the world list's tag axis.
 *
 * <ul>
 * <li><b>Rule A</b>, by carrier: product {@code k} takes {@code tag[t][c] * productMoles[k][c] / pooledMoles[c]}, and the last
 * product that holds moles of {@code c} takes the remainder, so each (tag, carrier) closes to the bit as
 * {@link SplitTable#split} closes the moles. A sign is kept (an account's debt). {@code BOUND} and {@code ACID_GAS} tags and
 * every account follow it: they are in the molecules of their carrier, or in its vapour. A column's speciation entries (an
 * acid or base gas and its ion tag, WP7c) do not reach this split: {@link TopSplit} gives them to the top and the sour water
 * first, so {@code ACID_GAS} by rule A stays for a tag with no ionisation record.</li>
 * <li>A {@code DISSOLVED} tag does not distil: it goes to the bottoms. An amount on a cut that holds moles in the bottoms
 * stays on that cut; one on the water, on a compound that is no cut, or on a cut absent from the bottoms moves to the
 * bottoms' heaviest cut that carries the tag and holds moles ({@link TagModel#heaviestCut}); a holdup tag takes the
 * re-spread below instead. This holds for {@code STAY} tags too: a product account is not a vessel that
 * waits for its carrier. With no such target (no bottoms, or no cut of the bottoms carries the tag: the ammonium, carried by
 * the water alone) rule A.</li>
 * <li><b>The re-spread</b>: a {@code DISSOLVED} tag spread {@link TagKind.Distribution#HOLDUP} (salt, hydrolysable
 * chloride) is pooled whole, over every carrier (the cuts, the water, a compound that is no cut), and placed on the bottoms'
 * cuts that carry it by their mass times their holdup weight ({@link TagModel#cutWeights}, {@link TagModel#spread}): each
 * cut's kg per kg in the ratio of the weights. Such a tag is dispersed brine and crystals, carried by the oil phase as a
 * whole (the convention the crude's entry spreads it by, {@code ContentProfile.holdup}), not by a molecule; kept on its own
 * cut, a cut the bottoms hold a trace of would keep
 * a share sized to the feed's moles of it and read thousands of kg per kg. A debt (an amount below 0) never enters the pool.
 * With no cut of the bottoms that carries it, rule A as above.</li>
 * <li>An amount on a carrier the cycle took no moles of (rule A has no share to give) goes to the bottoms' heaviest cut where
 * that cut carries the tag, else it stays where it was ({@link Result#kept}): a fixed donor supplies a tag in proportion to
 * its carrier's moles, so an amount on a carrier with none would never leave a product's account.</li>
 * </ul>
 */
public final class TagSplit {
    private TagSplit() {}

    /** Per product its tags, kg {@code [product][tag][carrier]}, and what stays at the inlets, kg {@code [tag][carrier]}. */
    public record Result(double[][][] products, double[][] kept) {}

    /**
     * {@code pooled} (kg, {@code [tag][carrier]}) taken with {@code pooledMoles} into products of {@code productMoles}
     * ({@code [product][carrier]}, the cycle's actual products, which sum to {@code pooledMoles} per carrier); {@code liquid}
     * the index of the liquid product a dissolved tag goes to (a column's {@code BOTTOMS, 0}, a still's distillate, WP7b), or -1.
     */
    public static Result split(TagModel model, double[][] pooled, double[] pooledMoles, double[][] productMoles, int liquid) {
        int tags = pooled.length, carriers = pooledMoles.length, products = productMoles.length;
        var out = new double[products][tags][carriers];
        var kept = new double[tags][carriers];
        double[] bottom = liquid >= 0 ? productMoles[liquid] : null;
        double[] weight = null;
        for (int t = 0; t < tags; t++) {
            var kind = model.tags().get(t);
            boolean dissolved = kind.tagClass() == TagKind.TagClass.DISSOLVED && !model.accountAt(t);
            int heaviest = bottom == null ? -1 : model.heaviestCut(t, bottom);
            if (dissolved && heaviest >= 0 && kind.distribution() == TagKind.Distribution.HOLDUP) {
                // The re-spread: the whole amount, the water's and every cut's, on the bottoms' cuts by mass times holdup weight.
                double pool = 0;
                for (int c = 0; c < carriers; c++) if (pooled[t][c] > 0) pool += pooled[t][c];
                if (weight == null) weight = new double[carriers];
                model.cutWeights(t, bottom, weight);
                if (pool > 0) TagModel.spread(pool, weight, out[liquid][t]);
                // A debt never enters the pool: it stays by the dissolved rule below.
                for (int c = 0; c < carriers; c++) {
                    double a = pooled[t][c];
                    if (!(a < 0)) continue;
                    boolean stays = !Double.isNaN(model.cutLowerKelvinAt(c)) && bottom[c] > 0;
                    out[liquid][t][stays ? c : heaviest] += a;
                }
                continue;
            }
            for (int c = 0; c < carriers; c++) {
                double a = pooled[t][c];
                if (a == 0) continue;
                if (dissolved && heaviest >= 0) {
                    boolean stays = !Double.isNaN(model.cutLowerKelvinAt(c)) && bottom[c] > 0;
                    out[liquid][t][stays ? c : heaviest] += a;
                    continue;
                }
                int last = -1;
                for (int k = 0; k < products; k++) if (productMoles[k][c] > 0) last = k;
                if (!(pooledMoles[c] > 0) || last < 0) {
                    if (heaviest >= 0) out[liquid][t][heaviest] += a;
                    else kept[t][c] += a;
                    continue;
                }
                double rest = a;
                for (int k = 0; k < products; k++) {
                    if (!(productMoles[k][c] > 0)) continue;
                    // The last takes the remainder; a rounding below 0 on a row that is no account is 0, as SplitTable's moles.
                    if (k == last) { out[k][t][c] += model.accountAt(t) ? rest : Math.max(0, rest); break; }
                    double share = a * (productMoles[k][c] / pooledMoles[c]);
                    out[k][t][c] += share;
                    rest -= share;
                }
            }
        }
        return new Result(out, kept);
    }
}

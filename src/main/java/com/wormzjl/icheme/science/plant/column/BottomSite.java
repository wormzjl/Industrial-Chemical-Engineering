package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.SiteReaction;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;
import org.jetbrains.annotations.Nullable;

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
 * kg made counts the deposit's kilograms. No energy here; the cycle books the result.</p>
 *
 * <p>T3 stage 3: the thermal cracking record, where it is among {@code records} and the sump lies in its window (613 K, oil),
 * cracks the sump after the other records ({@link SiteReaction#crack}): {@code X_c = 1 - exp(-k_c(T) tau)} of each cut's
 * bottoms-bound reacting mass (its bottoms moles' mass less the sump's spent tags and {@code cracked} on it), its products
 * by the law's yields where the list holds them all, else its {@code cracked}. The bottoms' moles change
 * ({@link Result#moles}) and the heat it took joins {@code heat}. A sheet passes no cracking record (it holds it back).</p>
 *
 * <p>An aqueous amine solvent (batch 2026-12-25-amine-absorption, L1, {@link Solvent}) loses amine by its {@code degradation}
 * record: free amine leaves the bottoms' moles and becomes the record's tag on the water, kg for kg. How long a record acts is its
 * law's answer to the {@link Reaction.Hold} ({@link Reaction.Law#seconds}).</p>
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
     * tag (an at-once record), the cracked mass's share of the reacting mass (the cracking record), 0 where it did not act.
     * {@code moles}: the change of the bottoms' moles per carrier by the cracking (T3 stage 3), and an amine's loss,
     * signed; all 0 without them.
     */
    public record Result(double[][] pooled, double[] consumed, double[] deposit, double heat, double[] converted, double[] share, double[] moles) {
        /** The deposit over every tag, kg. */
        public double depositKg() { double s = 0; for (double d : deposit) s += d; return s; }
    }

    /** The bottoms as an amine solvent: the amine, its carrier, its moles free and bound, mol of carbon dioxide per mol of it (bound and dissolved) and its mol per litre. */
    public record Solvent(String amine, int carrier, double moles, double loading, double molPerLitre) {}

    /** The same for a bottom that is no amine solvent, {@code tau} s in the sump alone. */
    public static Result apply(TagModel model, List<Reaction> records, double[][] pooled, double[] pooledMoles, double[] bottoms, double kelvin, double tau) {
        return apply(model, records, pooled, pooledMoles, bottoms, kelvin, new Reaction.Hold(Math.max(0, tau), 0, 1), null);
    }

    /**
     * @param model       the world tag axis
     * @param records     the catalog's records whose sites hold {@code COLUMN_BOTTOM}, in the catalog's order
     * @param pooled      what the cycle took, kg {@code [tag][carrier]}; not changed
     * @param pooledMoles the moles the cycle took, per carrier
     * @param bottoms     the bottoms product's moles of the cycle, per carrier
     * @param kelvin      the bottoms' temperature
     * @param hold        how long the bottoms wait hot
     * @param solvent     the bottoms as an amine solvent whose degradation record is among {@code records}, or null
     */
    public static Result apply(TagModel model, List<Reaction> records, double[][] pooled, double[] pooledMoles, double[] bottoms, double kelvin,
                               Reaction.Hold hold, @Nullable Solvent solvent) {
        double tau = hold.sump();
        int tags = pooled.length, carriers = pooledMoles.length, n = records.size();
        var deposit = new double[tags];
        var converted = new double[n];
        var share = new double[n];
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
        if (!(tau > 0) || !oil && solvent == null) return new Result(copy(pooled), new double[tags], deposit, 0, converted, share, new double[carriers]);
        var used = new int[n][]; var made = new int[n][]; var acts = new boolean[n];
        for (int r = 0; r < n; r++) {
            var record = records.get(r);
            used[r] = SiteReaction.indices(model, record.uses().stream().map(Reaction.Use::tag).toList());
            made[r] = SiteReaction.indices(model, record.makes().stream().map(Reaction.Make::tag).toList());
            var w = record.window();
            acts[r] = used[r] != null && made[r] != null && kelvin >= w.minimumKelvin() && (!w.oil() || oil) && !w.freeWater() && !w.gas()
                    && (record.law() instanceof Reaction.FirstOrder || record.law() instanceof Reaction.Transfer);
        }
        // The site's records (SiteReaction, shared with a sheet's heat side, WP8c): at once, first order at the sump's one
        // temperature, at once again.
        var k = new double[n];
        for (int r = 0; r < n; r++) if (acts[r] && records.get(r).law() instanceof Reaction.FirstOrder first) k[r] = first.k(kelvin);
        var outcome = SiteReaction.react(model, records, used, made, acts, sump, pooledMoles, k, tau, DEPOSIT_SHARE);
        var delta = outcome.delta();
        deposit = outcome.deposit(); converted = outcome.converted(); share = outcome.share();
        double heat = outcome.heat();
        // T3 stage 3: the cracking, on the sump as the other records left it and the bottoms' moles.
        var moles = new double[carriers];
        var plan = model.cracking();
        for (int r = 0; r < n && plan != null; r++) {
            var record = records.get(r);
            if (!(record.law() instanceof Reaction.Cracking) || !(kelvin >= record.window().minimumKelvin()) || record.window().freeWater() || record.window().gas()) continue;
            var now = new double[tags][carriers];
            for (int t = 0; t < tags; t++) for (int c = 0; c < carriers; c++) now[t][c] = sump[t][c] + delta[t][c];
            var cracked = SiteReaction.crack(plan, model, bottoms, now, model.molarMass(), kelvin, tau);
            for (int t = 0; t < tags; t++) for (int c = 0; c < carriers; c++) delta[t][c] += cracked.delta()[t][c];
            moles = cracked.moles(); heat += cracked.heat();
            converted[r] = cracked.crackedKg(); share[r] = cracked.reactingKg() > 0 ? cracked.crackedKg() / cracked.reactingKg() : 0;
            break;
        }
        for (int r = 0; r < n && solvent != null; r++) {
            if (!(records.get(r).law() instanceof Reaction.Degradation law) || !law.amine().equals(solvent.amine()) || made[r] == null || !(kelvin >= records.get(r).window().minimumKelvin())) continue;
            // The amine that holds no gas goes, never more than there is of it; the share is of all the amine.
            double lost = Math.min(bottoms[solvent.carrier()], law.lost(kelvin, solvent.loading(), solvent.molPerLitre(), law.seconds(hold)) * solvent.moles());
            share[r] = lost / solvent.moles();
            converted[r] = lost * model.molarMass()[solvent.carrier()];
            moles[solvent.carrier()] -= lost;
            delta[made[r][0]][model.water()] += converted[r];
        }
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
        return new Result(out, consumed, deposit, heat, converted, share, moles);
    }

    private static double[][] copy(double[][] a) {
        var out = new double[a.length][];
        for (int i = 0; i < a.length; i++) out[i] = a[i].clone();
        return out;
    }
}

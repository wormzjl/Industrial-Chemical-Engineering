package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.aqueous.WaterReader;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import org.jetbrains.annotations.Nullable;


/**
 * A state and its tags to a corrosion digest (batch 2026-11-16-solute-reaction-system, WP8d; WP3a, WP5): the one function the
 * world's walls ({@code Integrity}) and a sheet's Materials tab ({@code SheetMetallurgy}) both call. Pure and Minecraft-free.
 *
 * <p>The state's phases ({@link Phases}, read from a fluid state by the caller: this layer is below the fluid's) give the
 * moles, the oil and the aqueous liquid. Without tags, the standard's static contents
 * ({@link CorrosionStandard#digest}). With tags: the sulfur and acid tags per kg of each compound
 * ({@link TagModel#perKg} on the holdup's moles), and the ions and the water's hardness in mol, scaled by the state's moles over the
 * holdup's, for the water's reading ({@link WaterReader}).</p>
 */
public final class StockDigest {
    private StockDigest() {}

    /** Where the digest reads a tag axis: the sulfur and the acid number, -1 where it lacks one, and the water's ions. */
    public record Indices(int sulfur, int acid, WaterReader.Tags water) {
        public static Indices of(TagModel tags, WaterReader chemistry) {
            return new Indices(tags.indexOf("sulfur"), tags.indexOf("acid"), chemistry.tags(tags));
        }
    }

    /** A state's phase amounts, mol by component (views, not copied), its temperature, K, and pressure, Pa. */
    public record Phases(double[] vapour, double[] liquid, double[] aqueous, double kelvin, double pascal) {}

    /**
     * {@code state}'s digest on {@code standard}: with {@code held} null, the static contents; else its tags on the holdup's
     * {@code heldMoles} (the moles they are per), read at {@code indices} of {@code tags}. {@code ph}: its water's, read where the
     * state was made (NaN for none); nothing is solved here.
     */
    public static CorrosionDigest of(CorrosionStandard standard, Phases state, @Nullable TagModel tags, @Nullable TagSet held,
                                     @Nullable double[] heldMoles, @Nullable Indices indices, double ph) {
        var v = state.vapour();
        var l = state.liquid();
        var a = state.aqueous();
        var total = new double[v.length];
        double sum = 0;
        for (int c = 0; c < total.length; c++) { total[c] = v[c] + l[c] + a[c]; sum += total[c]; }
        if (held == null || tags == null || indices == null || heldMoles == null)
            return standard.digest(total, state.kelvin(), state.pascal(), l, a, null, null, WaterReader.Ions.NONE, ph);
        double held0 = 0;
        for (double m : heldMoles) held0 += m;
        double basis = held0 > 0 && sum > 0 ? sum / held0 : 0;
        if (!Double.isFinite(basis)) basis = 0;
        return standard.digest(total, state.kelvin(), state.pascal(), l, a, tags.perKg(held, indices.sulfur(), heldMoles), tags.perKg(held, indices.acid(), heldMoles),
                indices.water().ions(held, basis), ph);
    }

    /**
     * {@code state}'s hardness, kg per kg of its free water (batch 2026-12-04-steam-generation, plan 3.7): tag {@code hardness} of
     * {@code tags} in {@code held}, on the holdup's {@code heldMoles}, scaled onto the state's basis by the state's moles over
     * the holdup's (a junction's relaxation state, as {@link #of} reads the tags), over the kg of water in the state's aqueous
     * liquid (the free water the digest's {@code wet} reads). 0 with no tags, no such tag, no free water or a ratio that is not
     * finite.
     */
    public static double hardness(Phases state, @Nullable TagModel tags, @Nullable TagSet held, @Nullable double[] heldMoles, int hardness) {
        if (tags == null || held == null || heldMoles == null || hardness < 0) return 0;
        var v = state.vapour(); var l = state.liquid(); var a = state.aqueous();
        int water = tags.water();
        if (water < 0 || water >= a.length) return 0;
        double sum = 0, held0 = 0;
        for (int c = 0; c < v.length; c++) sum += v[c] + l[c] + a[c];
        for (double m : heldMoles) held0 += m;
        double free = a[water] * tags.molarMassAt(water);
        if (!(held0 > 0) || !(sum > 0) || !(free > 0)) return 0;
        double perKg = held.total(hardness) * (sum / held0) / free;
        return perKg > 0 && Double.isFinite(perKg) ? perKg : 0;
    }
}

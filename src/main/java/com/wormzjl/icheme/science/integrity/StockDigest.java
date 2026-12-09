package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A state and its tags to a corrosion digest (batch 2026-11-16-solute-reaction-system, WP8d; WP3a, WP5): the one function the
 * world's walls ({@code Integrity}) and a sheet's Materials tab ({@code SheetMetallurgy}) both call. Pure and Minecraft-free.
 *
 * <p>The state's phases ({@link Phases}, read from a fluid state by the caller: this layer is below the fluid's) give the
 * moles, the oil and the aqueous liquid. Without tags, the standard's static contents
 * ({@link CorrosionStandard#digest}, {@code kw} as given). With tags: the sulfur and acid tags per kg of each compound
 * ({@link TagModel#perKg} on the holdup's moles), the strong acid's and the base's ion tags and the caustic in mol
 * ({@link TagModel#mol}), scaled by the state's moles over the holdup's, with water's product {@code kw} for the pH; the
 * water's hardness likewise, its bicarbonate alkalinity in the pH (batch 2026-12-04-steam-generation, plan 3.1a).</p>
 */
public final class StockDigest {
    private StockDigest() {}

    /** The tag axis' indices the digest reads, -1 where the axis lacks one; {@code hardness} the water's (batch 2026-12-04-steam-generation, plan 3.1a). */
    public record Indices(int sulfur, int acid, int acidIon, int baseIon, int caustic, int hardness) {
        /** Indices without the hardness. */
        public Indices(int sulfur, int acid, int acidIon, int baseIon, int caustic) { this(sulfur, acid, acidIon, baseIon, caustic, -1); }
        /** {@code tags}' indices of {@code sulfur}, {@code acid}, {@code caustic}, {@code hardness} and the ions {@code acidIon} and {@code baseIon} (null: none). */
        public static Indices of(TagModel tags, @Nullable String acidIon, @Nullable String baseIon) {
            int sulfur = -1, acid = -1, ai = -1, bi = -1, caustic = -1, hardness = -1;
            for (int t = 0; t < tags.tagCount(); t++) {
                var id = tags.tags().get(t).id();
                if (id.equals("sulfur")) sulfur = t;
                else if (id.equals("acid")) acid = t;
                else if (id.equals("caustic")) caustic = t;
                else if (id.equals("hardness")) hardness = t;
                if (id.equals(acidIon)) ai = t;
                if (id.equals(baseIon)) bi = t;
            }
            return new Indices(sulfur, acid, ai, bi, caustic, hardness);
        }
    }

    /** The ionisation records a wet stock's pH reads (WP5): the first strong acid's ion, the first base's, water's own product; nulls for none. */
    public record Ions(@Nullable String acidIon, @Nullable String baseIon, Reaction.@Nullable Ionisation water) {
        public static Ions of(List<Reaction> records) {
            String acidIon = null, baseIon = null;
            Reaction.Ionisation water = null;
            for (var r : records) {
                if (!(r.law() instanceof Reaction.Ionisation law)) continue;
                switch (law.kind()) {
                    case ACID -> { if (law.strong() && acidIon == null) acidIon = law.ion(); }
                    case BASE -> { if (baseIon == null) baseIon = law.ion(); }
                    case WATER -> { if (water == null) water = law; }
                }
            }
            return new Ions(acidIon, baseIon, water);
        }

        /** Water's product at {@code kelvin}, NaN without its record. */
        public double kw(double kelvin) {
            return water == null ? Double.NaN : water.constant(kelvin);
        }
    }

    /** A state's phase amounts, mol by component (views, not copied), its temperature, K, and pressure, Pa. */
    public record Phases(double[] vapour, double[] liquid, double[] aqueous, double kelvin, double pascal) {}

    /**
     * {@code state}'s digest on {@code standard}: with {@code held} null, the static contents; else its tags on the holdup's
     * {@code heldMoles} (the moles they are per), read at {@code indices} of {@code tags}. {@code kw}: water's product at the
     * state's temperature, NaN for no pH.
     */
    public static CorrosionDigest of(CorrosionStandard standard, Phases state, @Nullable TagModel tags, @Nullable TagSet held,
                                     @Nullable double[] heldMoles, @Nullable Indices indices, double kw) {
        var v = state.vapour();
        var l = state.liquid();
        var a = state.aqueous();
        var total = new double[v.length];
        double sum = 0;
        for (int c = 0; c < total.length; c++) { total[c] = v[c] + l[c] + a[c]; sum += total[c]; }
        if (held == null || tags == null || indices == null || heldMoles == null)
            return standard.digest(total, state.kelvin(), state.pascal(), l, a, null, null, kw, 0, 0, 0);
        double held0 = 0;
        for (double m : heldMoles) held0 += m;
        double basis = held0 > 0 && sum > 0 ? sum / held0 : 0;
        if (!Double.isFinite(basis)) basis = 0;
        return standard.digest(total, state.kelvin(), state.pascal(), l, a, tags.perKg(held, indices.sulfur(), heldMoles), tags.perKg(held, indices.acid(), heldMoles),
                kw, basis * tags.mol(held, indices.acidIon()), basis * tags.mol(held, indices.baseIon()), basis * tags.mol(held, indices.caustic()),
                basis * tags.mol(held, indices.hardness()));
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

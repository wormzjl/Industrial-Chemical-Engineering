package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.aqueous.WaterReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleUnaryOperator;

/**
 * The spots of a column's wall one rating reads, and the fluid each one sees (batch 2026-11-16-solute-reaction-system, WP7e;
 * WP7g, the owner's decision of 2026-11-18: a column is one wall, "Feed counts, no parts"). The column is built of one
 * material and fails where it fails first: its rate is its worst spot's ({@link #rating}). Pure and Minecraft-free;
 * {@link CorrosionStandard#digest} (its eleven-argument form) does the arithmetic of each spot.
 * <ul>
 * <li>{@link Kind#FEED} {@code j}: feed {@code j} as it enters, at its temperature and pressure; its water aqueous only at or
 * below water's saturation temperature at its pressure, else the spot is dry (a hot crude feed is rated by its oil alone, a
 * cold water feed by its water). A steam inlet is no feed spot.</li>
 * <li>{@link Kind#BOTTOM}: the bottoms product, hot oil; its water is its aqueous part.</li>
 * <li>{@link Kind#DRAW} {@code j}: side draw {@code j}, as the bottom.</li>
 * <li>{@link Kind#TOP}: the vapour leaving the top tray, the off gas, distillate and sour water products with the reflux (the
 * distillate's oil), at the solve's top temperature and pressure. Wet where the top is less than {@link #DEW_MARGIN} above
 * the water dew point, the saturation temperature of pure water at {@code y_w P_top} ({@code y_w} the water's share of the
 * top's moles); then {@link #FIRST_CONDENSATE} of the overhead's water is liquid and holds all the acid. Where the trays hold
 * water, it is the top tray's liquid under its vapour. Without the top's readings, no part.</li>
 * <li>{@link Kind#CONDENSER}: the same three products at the condenser's outlet, the sour water product's temperature and
 * pressure (else the distillate's). Wet where the cycle makes sour water: all of it is the aqueous liquid. A condensate that
 * goes back whole is no product: the caller names the receiver's liquid as the distillate.</li>
 * </ul>
 * The oil is the distillate's and the reflux's at the top and condenser, the off gas a vapour. The pH is the acid side of
 * the digest: the hydrogen chloride of the part (the compound plus the acid ions of its products) against its ammonia
 * (compound plus base ions) on its liquid water. The contents of a part of several products are their mass-weighted
 * contents per compound.
 */
public final class ColumnParts {
    private ColumnParts() {}

    /** The top is wet below this margin over the water dew point of its vapour, K (WP7e). */
    public static final double DEW_MARGIN = 15;
    /** The share of the overhead's water liquid on a wet top (the first condensate), which holds all the acid (WP7e). */
    public static final double FIRST_CONDENSATE = .1;

    /** A spot's kind, in the order a rating reads them (the first on a tie). */
    public enum Kind { FEED, BOTTOM, DRAW, TOP, CONDENSER }

    /**
     * The product streams a column's parts read, by the names of the column's outlet ports (this package stays below the
     * column's: the caller maps its ports by name).
     */
    public enum Stream { FEED, OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS }

    /** A part of the wall: its kind and, for a draw, which (0 otherwise). */
    public record Part(Kind kind, int index) {
        public static final Part BOTTOM = new Part(Kind.BOTTOM, 0);
        public Part { Objects.requireNonNull(kind); if (index < 0) throw new IllegalArgumentException("part index " + index); }

        /** The spot's name in a log line: "the feed", "the bottom", "side draw 2", "the top", "the condenser". */
        public String label() {
            return switch (kind) {
                case FEED -> index == 0 ? "the feed" : "feed " + (index + 1);
                case BOTTOM -> "the bottom";
                case DRAW -> "side draw " + (index + 1);
                case TOP -> "the top";
                case CONDENSER -> "the condenser";
            };
        }
    }

    /**
     * A cycle's product as the parts read it: its stream (its port) and index, moles per compound, temperature (K) and pressure (Pa);
     * {@code sulfur} and {@code acid} kg per kg of each compound from its tags (null: the standard's static values), and its water's
     * {@code ions}, signed (a debt below 0). A feed ({@link Stream#FEED}, WP7g) also carries its flash at
     * its temperature and pressure: {@code oil} its liquid oil's moles and {@code aqueous} its free water's (null: none, a
     * feed all vapour); every other product leaves both null.
     */
    public record Product(Stream port, int index, double[] moles, double kelvin, double pascal, double[] sulfur, double[] acid,
                          WaterReader.Ions ions, double[] oil, double[] aqueous) {
        public Product { Objects.requireNonNull(port); Objects.requireNonNull(moles); Objects.requireNonNull(ions); }
        /** A product with its tags and no flash. */
        public Product(Stream port, int index, double[] moles, double kelvin, double pascal, double[] sulfur, double[] acid, WaterReader.Ions ions) {
            this(port, index, moles, kelvin, pascal, sulfur, acid, ions, null, null);
        }
        /** A product without tags: the standard's static contents, no accounts. */
        public Product(Stream port, int index, double[] moles, double kelvin, double pascal) { this(port, index, moles, kelvin, pascal, null, null, WaterReader.Ions.NONE); }
    }

    /**
     * The top's readings: its temperature (K), pressure (Pa) and the reflux's moles over the cycle. Where the top tray holds water, its {@code vapour} and
     * its {@code tray}'s liquid, moles over the cycle with every gas whole; else null.
     */
    public record Top(double kelvin, double pascal, double refluxMoles, double[] vapour, double[] tray) {
        /** An oil's top. */
        public Top(double kelvin, double pascal, double refluxMoles) { this(kelvin, pascal, refluxMoles, null, null); }
    }

    /** A part and its digest. */
    public record Read(Part part, CorrosionDigest digest) {}

    /**
     * The spots of a column of {@code products} and their digests, in the order feeds, bottom, draws, top, condenser.
     *
     * @param standard    the corrosion standard of the list
     * @param products    the cycle's feeds as they enter ({@link Stream#FEED}) and its products after the top's split
     * @param weights     the molar masses of the list, kg/mol
     * @param top         the top's readings, or null: no {@link Kind#TOP} part
     * @param bottomPascal the bottom's pressure, Pa; NaN: the bottoms product's
     * @param dew         the saturation temperature of water at a pressure, Pa to K
     */
    public static List<Read> read(CorrosionStandard standard, List<Product> products, double[] weights, Top top, double bottomPascal, DoubleUnaryOperator dew) {
        int n = standard.size(), water = standard.water();
        var out = new ArrayList<Read>();
        Product gas = null, distillate = null, sour = null;
        for (var p : products) {
            if (p.moles().length != n) throw new IllegalArgumentException("column parts: a product on another list");
            switch (p.port()) {
                case OFF_GAS -> { if (p.index() == 0) gas = p; }
                case DISTILLATE -> { if (p.index() == 0) distillate = p; }
                case SOUR_WATER -> { if (p.index() == 0) sour = p; }
                default -> {}
            }
        }
        products.stream().filter(p -> p.port() == Stream.FEED).sorted((a, b) -> Integer.compare(a.index(), b.index()))
                .forEach(p -> out.add(new Read(new Part(Kind.FEED, p.index()), feed(standard, p))));
        for (var p : products) if (p.port() == Stream.BOTTOMS && p.index() == 0)
            out.add(new Read(Part.BOTTOM, liquid(standard, p, Double.isNaN(bottomPascal) ? p.pascal() : bottomPascal)));
        products.stream().filter(p -> p.port() == Stream.DRAW).sorted((a, b) -> Integer.compare(a.index(), b.index()))
                .forEach(p -> out.add(new Read(new Part(Kind.DRAW, p.index()), liquid(standard, p, p.pascal()))));
        boolean tray = top != null && top.tray() != null && Double.isFinite(top.kelvin()) && top.kelvin() > 0 && Double.isFinite(top.pascal()) && top.pascal() > 0;
        if (gas == null && distillate == null && sour == null && !tray) return out;
        var overhead = new Product[]{gas, distillate, sour};
        // The distillate's oil: what its water does not hold, the reflux's composition. A distillate that is a water refluxes none.
        var oil = new double[n];
        double oilMoles = 0;
        boolean wetReflux = distillate != null && standard.chemistry().waters(distillate.moles());
        var drum = distillate == null ? null : aqueous(standard, distillate.moles());
        if (distillate != null) for (int c = 0; c < n; c++) { double x = distillate.moles()[c] - drum[c]; if (x > 0) { oil[c] = x; oilMoles += x; } }
        if (tray) {
            // On water trays the water at the top is the tray's, under the vapour that leaves it: no first condensate has to be taken for it.
            var held = top.tray().clone();
            var aqueous = aqueous(standard, held);
            var moles = top.vapour().clone();
            for (int c = 0; c < n; c++) { moles[c] += held[c]; held[c] -= aqueous[c]; }
            out.add(new Read(new Part(Kind.TOP, 0), standard.digest(moles, top.kelvin(), top.pascal(), held, aqueous, null, null, WaterReader.Ions.NONE)));
        } else if (top != null && Double.isFinite(top.kelvin()) && top.kelvin() > 0 && Double.isFinite(top.pascal()) && top.pascal() > 0) {
            double reflux = !wetReflux && top.refluxMoles() > 0 && Double.isFinite(top.refluxMoles()) && oilMoles > 0 ? top.refluxMoles() / oilMoles : 0;
            var moles = sum(overhead, n);
            var liquidOil = oil.clone();
            for (int c = 0; c < n; c++) { double r = oil[c] * reflux; moles[c] += r; liquidOil[c] += r; }
            double total = 0;
            for (double m : moles) total += m > 0 ? m : 0;
            double waterMoles = water >= 0 && moles[water] > 0 ? moles[water] : 0, y = total > 0 ? waterMoles / total : 0;
            double dewPoint = y > 0 ? dew.applyAsDouble(y * top.pascal()) : Double.NaN;
            boolean wet = waterMoles > 0 && top.kelvin() < dewPoint + DEW_MARGIN;
            double[] aqueous = null;
            if (wet) { aqueous = new double[n]; aqueous[water] = FIRST_CONDENSATE * waterMoles; }
            out.add(new Read(new Part(Kind.TOP, 0), digest(standard, overhead, weights, moles, top.kelvin(), top.pascal(), liquidOil, aqueous, reflux, distillate)));
        }
        var at = sour != null ? sour : distillate;
        if (at != null) {
            var moles = sum(overhead, n);
            var aqueous = sour != null ? sour.moles().clone() : wetReflux ? drum : null;
            out.add(new Read(new Part(Kind.CONDENSER, 0), digest(standard, overhead, weights, moles, at.kelvin(), at.pascal(), oil, aqueous, 0, distillate)));
        }
        return out;
    }

    /**
     * A feed's digest as it enters (WP7g, B: the wall is wetted by its liquid): its flash's liquid oil the oil, its free water
     * the aqueous liquid; a feed all vapour is dry with no oil (rate 0). Its tags are the caller's, on its liquid's carriers.
     */
    private static CorrosionDigest feed(CorrosionStandard standard, Product p) {
        int n = p.moles().length;
        var oil = p.oil() == null ? new double[n] : p.oil();
        var aqueous = p.aqueous() == null ? new double[n] : p.aqueous();
        return standard.digest(p.moles(), p.kelvin(), p.pascal(), oil, aqueous, p.sulfur(), p.acid(), p.ions());
    }

    /**
     * A column's rating on {@code material} (WP7g): the spot with the largest rate, the first in the order on a tie; its rate,
     * mm/y, what governs it, whether it is wet and its pH (NaN for none). {@code part} null, rate 0 and no mechanism where none
     * attacks.
     */
    public record Rating(Part part, double rate, Mechanism mechanism, boolean wet, double ph) {
        public static final Rating NONE = new Rating(null, 0, null, false, Double.NaN);
    }

    /** {@code spots}' rating on {@code material}: the largest {@link CorrosionLaw#inside} rate. */
    public static Rating rating(List<Read> spots, Metallurgy material) {
        return rating(spots, material, true, part -> 0);
    }

    /**
     * {@code spots}' rating on {@code material}: each spot's {@link CorrosionLaw#inside} rate where {@code corrosion} is on,
     * plus {@code erosion} of its part (the world: the solids' at the bottom alone), the largest of them; erosion governs a
     * spot where it is the larger share.
     */
    public static Rating rating(List<Read> spots, Metallurgy material, boolean corrosion, java.util.function.ToDoubleFunction<Part> erosion) {
        var best = Rating.NONE;
        for (var s : spots) {
            var inside = corrosion ? CorrosionLaw.inside(material, s.digest()) : CorrosionLaw.Inside.NONE;
            double attack = Double.isFinite(inside.rate()) && inside.rate() > 0 ? inside.rate() : 0;
            double worn = erosion.applyAsDouble(s.part());
            if (!(worn > 0) || !Double.isFinite(worn)) worn = 0;
            double rate = attack + worn;
            if (rate > best.rate())
                best = new Rating(s.part(), rate, worn > attack ? Mechanism.EROSION : inside.mechanism(), s.digest().wet(), s.digest().ph());
        }
        return best;
    }

    /** A liquid product's digest: its water with what it holds the aqueous part, the rest its oil. */
    private static CorrosionDigest liquid(CorrosionStandard standard, Product p, double pascal) {
        var oil = p.moles().clone();
        var aqueous = aqueous(standard, oil);
        for (int c = 0; c < oil.length; c++) oil[c] -= aqueous[c];
        return standard.digest(p.moles(), p.kelvin(), pascal, oil, aqueous, p.sulfur(), p.acid(), p.ions());
    }

    /** The aqueous part of a liquid of {@code moles} no flash has parted ({@link WaterReader#part}); its water alone without the chemistry. */
    private static double[] aqueous(CorrosionStandard standard, double[] moles) {
        var part = standard.chemistry().part(moles);
        int water = standard.water();
        if (water >= 0) part[water] = moles[water];
        return part;
    }

    /**
     * The digest of the overhead's {@code moles} at {@code kelvin} and {@code pascal}: the products' contents weighted by mass
     * per compound (the reflux, {@code reflux} times the distillate's oil, carries the distillate's), their accounts summed.
     */
    private static CorrosionDigest digest(CorrosionStandard standard, Product[] products, double[] weights, double[] moles, double kelvin, double pascal,
                                          double[] oil, double[] aqueous, double reflux, Product distillate) {
        int n = moles.length;
        var ions = WaterReader.Ions.NONE;
        boolean contents = false;
        for (var p : products) if (p != null) { ions = ions.plus(p.ions()); contents |= p.sulfur() != null || p.acid() != null; }
        double[] sulfur = null, acid = null;
        if (contents) {
            sulfur = new double[n]; acid = new double[n];
            var mass = new double[n];
            for (var p : products) {
                if (p == null) continue;
                double scale = p == distillate ? 1 + reflux : 1;
                for (int c = 0; c < n; c++) {
                    double m = p.moles()[c] > 0 ? p.moles()[c] * scale * weights[c] : 0;
                    if (!(m > 0)) continue;
                    mass[c] += m;
                    sulfur[c] += m * (p.sulfur() == null ? standard.sulfur(c) / 100 : p.sulfur()[c]);
                    acid[c] += m * (p.acid() == null ? standard.acidNumber(c) / 1000 : p.acid()[c]);
                }
            }
            for (int c = 0; c < n; c++) if (mass[c] > 0) { sulfur[c] /= mass[c]; acid[c] /= mass[c]; }
        }
        return standard.digest(moles, kelvin, pascal, oil, aqueous, sulfur, acid, ions);
    }


    private static double[] sum(Product[] products, int n) {
        var out = new double[n];
        for (var p : products) if (p != null) for (int c = 0; c < n; c++) out[c] += p.moles()[c];
        return out;
    }
}

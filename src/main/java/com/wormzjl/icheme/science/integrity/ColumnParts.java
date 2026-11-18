package com.wormzjl.icheme.science.integrity;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleUnaryOperator;

/**
 * The parts of a running column's wall and the fluid each one sees (batch 2026-11-16-solute-reaction-system, WP7e): a
 * column is not one wall on its bottoms. Pure and Minecraft-free; {@link CorrosionStandard#digest} (its eleven-argument
 * form) does the arithmetic of each part.
 * <ul>
 * <li>{@link Kind#BOTTOM}: the bottoms product, hot oil; its water is its aqueous part.</li>
 * <li>{@link Kind#DRAW} {@code j}: side draw {@code j}, as the bottom.</li>
 * <li>{@link Kind#TOP}: the vapour leaving the top tray, the off gas, distillate and sour water products with the reflux (the
 * distillate's oil), at the solve's top temperature and pressure. Wet where the top is less than {@link #DEW_MARGIN} above
 * the water dew point, the saturation temperature of pure water at {@code y_w P_top} ({@code y_w} the water's share of the
 * top's moles); then {@link #FIRST_CONDENSATE} of the overhead's water is liquid and holds all the acid. Without the top's
 * readings, no part.</li>
 * <li>{@link Kind#CONDENSER}: the same three products at the condenser's outlet, the sour water product's temperature and
 * pressure (else the distillate's). Wet where the cycle makes sour water: all of it is the aqueous liquid.</li>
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

    /** A part's kind; saved by name: append-only. */
    public enum Kind { BOTTOM, DRAW, TOP, CONDENSER }

    /**
     * The product streams a column's parts read, by the names of the column's outlet ports (this package stays below the
     * column's: the caller maps its ports by name).
     */
    public enum Stream { OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS }

    /** A part of the wall: its kind and, for a draw, which (0 otherwise). */
    public record Part(Kind kind, int index) {
        public static final Part BOTTOM = new Part(Kind.BOTTOM, 0);
        public Part { Objects.requireNonNull(kind); if (index < 0) throw new IllegalArgumentException("part index " + index); }

        /** The part's name in a notice: "the bottom", "side draw 2", "the top", "the condenser". */
        public String label() {
            return switch (kind) {
                case BOTTOM -> "the bottom";
                case DRAW -> "side draw " + (index + 1);
                case TOP -> "the top";
                case CONDENSER -> "the condenser";
            };
        }
    }

    /**
     * A cycle's product as the parts read it: its stream (its port) and index, moles per compound, temperature (K) and pressure (Pa);
     * {@code sulfur} and {@code acid} kg per kg of each compound from its tags (null: the standard's static values), and its
     * ion accounts and caustic, mol, signed (a debt below 0).
     */
    public record Product(Stream port, int index, double[] moles, double kelvin, double pascal, double[] sulfur, double[] acid,
                          double acidIon, double baseIon, double caustic) {
        public Product { Objects.requireNonNull(port); Objects.requireNonNull(moles); }
        /** A product without tags: the standard's static contents, no accounts. */
        public Product(Stream port, int index, double[] moles, double kelvin, double pascal) { this(port, index, moles, kelvin, pascal, null, null, 0, 0, 0); }
    }

    /** The top's readings: its temperature (K), pressure (Pa) and the reflux's moles over the cycle. */
    public record Top(double kelvin, double pascal, double refluxMoles) {}

    /** A part and its digest. */
    public record Read(Part part, CorrosionDigest digest) {}

    /**
     * The parts of a column of {@code products} and their digests, in the order bottom, draws, top, condenser.
     *
     * @param standard    the corrosion standard of the list
     * @param products    the cycle's products after the top's split
     * @param weights     the molar masses of the list, kg/mol
     * @param top         the top's readings, or null: no {@link Kind#TOP} part
     * @param bottomPascal the bottom's pressure, Pa; NaN: the bottoms product's
     * @param kw          water's product as a function of temperature, or null: no pH
     * @param dew         the saturation temperature of water at a pressure, Pa to K
     */
    public static List<Read> read(CorrosionStandard standard, List<Product> products, double[] weights, Top top, double bottomPascal,
                                  DoubleUnaryOperator kw, DoubleUnaryOperator dew) {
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
        for (var p : products) if (p.port() == Stream.BOTTOMS && p.index() == 0)
            out.add(new Read(Part.BOTTOM, liquid(standard, p, Double.isNaN(bottomPascal) ? p.pascal() : bottomPascal, kw)));
        products.stream().filter(p -> p.port() == Stream.DRAW).sorted((a, b) -> Integer.compare(a.index(), b.index()))
                .forEach(p -> out.add(new Read(new Part(Kind.DRAW, p.index()), liquid(standard, p, p.pascal(), kw))));
        if (gas == null && distillate == null && sour == null) return out;
        var overhead = new Product[]{gas, distillate, sour};
        // The distillate's oil: its compounds less water, the reflux's composition.
        var oil = new double[n];
        double oilMoles = 0;
        if (distillate != null) for (int c = 0; c < n; c++) if (c != water && distillate.moles()[c] > 0) { oil[c] = distillate.moles()[c]; oilMoles += oil[c]; }
        if (top != null && Double.isFinite(top.kelvin()) && top.kelvin() > 0 && Double.isFinite(top.pascal()) && top.pascal() > 0) {
            double reflux = top.refluxMoles() > 0 && Double.isFinite(top.refluxMoles()) && oilMoles > 0 ? top.refluxMoles() / oilMoles : 0;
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
            out.add(new Read(new Part(Kind.TOP, 0), digest(standard, overhead, weights, moles, top.kelvin(), top.pascal(), liquidOil, aqueous, kw, reflux, distillate)));
        }
        var at = sour != null ? sour : distillate;
        if (at != null) {
            var moles = sum(overhead, n);
            var aqueous = sour == null ? null : sour.moles().clone();
            out.add(new Read(new Part(Kind.CONDENSER, 0), digest(standard, overhead, weights, moles, at.kelvin(), at.pascal(), oil, aqueous, kw, 0, distillate)));
        }
        return out;
    }

    /** A liquid product's digest: its water the aqueous part, the rest its oil. */
    private static CorrosionDigest liquid(CorrosionStandard standard, Product p, double pascal, DoubleUnaryOperator kw) {
        int water = standard.water();
        var oil = p.moles().clone();
        var aqueous = new double[oil.length];
        if (water >= 0) { aqueous[water] = oil[water]; oil[water] = 0; }
        return standard.digest(p.moles(), p.kelvin(), pascal, oil, aqueous, p.sulfur(), p.acid(), constant(kw, p.kelvin()),
                p.acidIon(), p.baseIon(), p.caustic());
    }

    /**
     * The digest of the overhead's {@code moles} at {@code kelvin} and {@code pascal}: the products' contents weighted by mass
     * per compound (the reflux, {@code reflux} times the distillate's oil, carries the distillate's), their accounts summed.
     */
    private static CorrosionDigest digest(CorrosionStandard standard, Product[] products, double[] weights, double[] moles, double kelvin, double pascal,
                                          double[] oil, double[] aqueous, DoubleUnaryOperator kw, double reflux, Product distillate) {
        int n = moles.length;
        double acidIon = 0, baseIon = 0, caustic = 0;
        boolean contents = false;
        for (var p : products) if (p != null) { acidIon += p.acidIon(); baseIon += p.baseIon(); caustic += p.caustic(); contents |= p.sulfur() != null || p.acid() != null; }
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
        return standard.digest(moles, kelvin, pascal, oil, aqueous, sulfur, acid, constant(kw, kelvin), acidIon, baseIon, caustic);
    }

    private static double constant(DoubleUnaryOperator kw, double kelvin) {
        return kw == null ? Double.NaN : kw.applyAsDouble(kelvin);
    }

    private static double[] sum(Product[] products, int n) {
        var out = new double[n];
        for (var p : products) if (p != null) for (int c = 0; c < n; c++) out[c] += p.moles()[c];
        return out;
    }
}

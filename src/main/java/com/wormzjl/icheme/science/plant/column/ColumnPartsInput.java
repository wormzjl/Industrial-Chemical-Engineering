package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.aqueous.WaterReader;
import com.wormzjl.icheme.science.column.v3.V3ColumnInspection;
import com.wormzjl.icheme.science.integrity.ColumnParts;
import com.wormzjl.icheme.science.solute.TagModel;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * What a column's parts read ({@link ColumnParts#read}), built from a V3 inspection and a cycle's tagged products (batch
 * 2026-11-16-solute-reaction-system, WP8d; WP7e): the one builder the world's running column ({@code ColumnOperation}) and a
 * sheet's column unit ({@code SheetMetallurgy}) both call. Pure and Minecraft-free.
 */
public final class ColumnPartsInput {
    private ColumnPartsInput() {}

    /**
     * An accepted solve's readings: the top tray's (node 1) pressure and temperature, the bottom's (the last node), the
     * reflux's (node 0), and the reflux liquid's and the top vapour's mass flows, kg/s.
     */
    public record Inspected(double topPressure, double topTemperature, double bottomPressure, double bottomTemperature, double refluxPressure,
                            double refluxTemperature, double refluxMass, double vapourMass) {}

    /**
     * {@code inspection}'s readings on {@code axis} with {@code weights} (kg/mol), the water on {@code water} of the axis; null
     * where a compound of the solve is not on the axis. The top vapour counts its water.
     */
    public static @Nullable Inspected inspected(V3ColumnInspection inspection, List<String> axis, double[] weights, String water) {
        var top = inspection.nodes().get(1);
        var bottom = inspection.nodes().getLast();
        var reflux = inspection.nodes().getFirst();
        double refluxMass = 0, vapourMass = 0;
        for (int c = 0; c < inspection.input().componentBasis().componentCount(); c++) {
            int k = axis.indexOf(inspection.input().componentBasis().componentId(c));
            if (k < 0) return null;
            refluxMass += reflux.liquidMolPerSecond() * reflux.liquidFractions().get(c) * weights[k];
            vapourMass += top.vaporMolPerSecond() * top.vaporFractions().get(c) * weights[k];
        }
        int w = axis.indexOf(water);
        if (w >= 0) vapourMass += top.waterVaporMolPerSecond() * weights[w];
        return new Inspected(top.pressurePascal(), top.temperatureKelvin(), bottom.pressurePascal(), bottom.temperatureKelvin(), reflux.pressurePascal(),
                reflux.temperatureKelvin(), refluxMass, vapourMass);
    }

    /** Where the parts read the tag axis: the sulfur and acid tags, -1 for none, and the water's ions. */
    public record Tags(int sulfur, int acid, WaterReader.Tags water) {
        /** The places on {@code tags}, by the reader of the standard the parts are read on. */
        public static Tags of(TagModel tags, com.wormzjl.icheme.science.integrity.CorrosionStandard standard) {
            return new Tags(tags.indexOf("sulfur"), tags.indexOf("acid"), standard.chemistry().tags(tags));
        }
    }

    /** A product as the parts read it: its moles {@code n}, temperature and pressure, its tags {@code kg} ({@code [tag][carrier]}; null: static, no accounts). */
    public static ColumnParts.Product product(TagModel tags, Tags at, ColumnParts.Stream port, int index, double[] n, double kelvin, double pascal, double @Nullable [][] kg) {
        return new ColumnParts.Product(port, index, n, kelvin, pascal, tags.perKg(kg, at.sulfur(), n), tags.perKg(kg, at.acid(), n), at.water().ions(kg));
    }

    /**
     * A feed as it enters (WP7g): its moles {@code n} at {@code kelvin} and {@code pascal}, its flash there ({@code oil} the
     * liquid oil's moles, {@code aqueous} the free water's, null for none), and its tags {@code kg} on the liquid's carriers
     * alone: each carrier's kg times its liquid share, so a tag on a carrier wholly vapour is not on the wall.
     */
    public static ColumnParts.Product feed(TagModel tags, Tags at, int index, double[] n, double kelvin, double pascal, double @Nullable [] oil,
                                           double @Nullable [] aqueous, double @Nullable [][] kg) {
        var liquid = new double[n.length];
        for (int c = 0; c < n.length; c++) liquid[c] = (oil == null ? 0 : Math.max(0, oil[c])) + (aqueous == null ? 0 : Math.max(0, aqueous[c]));
        double[][] wetted = null;
        if (kg != null) {
            wetted = new double[kg.length][];
            for (int t = 0; t < kg.length; t++) {
                wetted[t] = new double[kg[t].length];
                for (int c = 0; c < kg[t].length; c++) wetted[t][c] = n[c] > 0 ? kg[t][c] * Math.min(1, liquid[c] / n[c]) : 0;
            }
        }
        return new ColumnParts.Product(ColumnParts.Stream.FEED, index, n, kelvin, pascal, tags.perKg(wetted, at.sulfur(), liquid), tags.perKg(wetted, at.acid(), liquid),
                at.water().ions(wetted), oil, aqueous);
    }

    /**
     * The top's readings with the reflux in moles: {@code refluxMass} (kg over the same span as {@code distillate}'s moles) over
     * the molar mass of the distillate's oil (its compounds less {@code water}); 0 without a distillate oil.
     */
    public static ColumnParts.Top top(double kelvin, double pascal, double refluxMass, double @Nullable [] distillate, int water, double[] weights) {
        double mass = 0, moles = 0;
        if (distillate != null) for (int c = 0; c < distillate.length; c++) if (c != water && distillate[c] > 0) { mass += distillate[c] * weights[c]; moles += distillate[c]; }
        double reflux = mass > 0 ? refluxMass / (mass / moles) : 0;
        return new ColumnParts.Top(kelvin, pascal, reflux);
    }

    /**
     * The top of a column whose trays hold water: the reflux as the receiver has it, the vapour that leaves the top tray, and the
     * liquid on it, moles over the span of the products with every gas whole.
     */
    public record Overhead(ColumnParts.Product receiver, double[] vapour, double[] tray) {}

    /**
     * The top of water trays, from what a column keeps of its solve. A condensate that goes back is in no product; but the receiver is an
     * equilibrium stage, so its water is the one under the off gas ({@link WaterReader#under}), as much as the reflux. That and the products are
     * the vapour of the top tray, and the tray's water the one under that vapour. Where the condensate is parted, the receiver's is the distillate, whose
     * ionised gases count, as every gas here is whole. Null without a reflux or an off gas.
     *
     * @param topKelvin the top tray's, with its pressure; {@code kelvin} and {@code pascal} the receiver's
     * @param reflux    kg over the products' span
     */
    public static @Nullable Overhead overhead(WaterReader reader, List<ColumnParts.Product> products, double topKelvin, double topPascal, double kelvin, double pascal, double reflux, double[] weights) {
        double[] gas = whole(reader, products, ColumnParts.Stream.OFF_GAS), distillate = whole(reader, products, ColumnParts.Stream.DISTILLATE);
        if (!(reflux > 0) || gas == null && distillate == null) return null;
        double[] back = holding(distillate != null ? distillate : reader.under(gas, kelvin, pascal), reflux, weights), vapour = back.clone();
        for (int c = 0; c < vapour.length; c++) vapour[c] += (gas == null ? 0 : gas[c]) + (distillate == null ? 0 : distillate[c]);
        return new Overhead(new ColumnParts.Product(ColumnParts.Stream.DISTILLATE, 0, back, kelvin, pascal), vapour, holding(reader.under(vapour, topKelvin, topPascal), reflux, weights));
    }

    private static ColumnParts.@Nullable Product first(List<ColumnParts.Product> products, ColumnParts.Stream port) {
        for (var p : products) if (p.port() == port && p.index() == 0 && java.util.Arrays.stream(p.moles()).sum() > 0) return p;
        return null;
    }

    /** The moles of a product with what its water holds as ions, which its tags count. */
    private static double @Nullable [] whole(WaterReader reader, List<ColumnParts.Product> products, ColumnParts.Stream port) {
        var p = first(products, port);
        return p == null ? null : java.util.stream.IntStream.range(0, p.moles().length).mapToDouble(c -> reader.whole(p.moles(), p.ions(), c)).toArray();
    }

    /** {@code kilograms} of a liquid of {@code moles}. */
    private static double[] holding(double[] moles, double kilograms, double[] weights) {
        double mass = 0;
        for (int c = 0; c < moles.length; c++) mass += moles[c] * weights[c];
        double scale = kilograms / mass;
        return java.util.Arrays.stream(moles).map(n -> n * scale).toArray();
    }

    /** {@code top} with {@code overhead}'s water on its tray; and into {@code products}, for a column without a distillate, what its receiver holds. */
    public static ColumnParts.Top wet(ColumnParts.Top top, @Nullable Overhead overhead, List<ColumnParts.Product> products) {
        if (overhead == null) return top;
        if (first(products, ColumnParts.Stream.DISTILLATE) == null) products.add(overhead.receiver());
        return new ColumnParts.Top(top.kelvin(), top.pascal(), top.refluxMoles(), overhead.vapour(), overhead.tray());
    }

    /** Water's saturation temperature at a pressure (Pa to K), NaN outside the table. */
    public static DoubleUnaryOperator dew() {
        return pa -> {
            try {
                return com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties.saturationTemperatureKelvin(pa);
            } catch (RuntimeException outside) {
                return Double.NaN;
            }
        };
    }
}

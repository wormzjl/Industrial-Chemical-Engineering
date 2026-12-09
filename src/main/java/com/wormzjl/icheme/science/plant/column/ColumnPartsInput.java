package com.wormzjl.icheme.science.plant.column;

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

    /**
     * The tag axis' indices the parts read: the sulfur and acid tags, the speciation plan's strong acid's and base's ions, the
     * caustic and the water's hardness (batch 2026-12-04-steam-generation, plan 3.1a); -1 for none.
     */
    public record Tags(int sulfur, int acid, int acidIon, int baseIon, int caustic, int hardness) {
        public static Tags of(TagModel tags) {
            var plan = tags.speciation();
            int acidIon = -1, baseIon = -1, caustic = -1;
            if (plan != null) {
                for (var e : plan.entries()) {
                    var kind = e.law().kind();
                    if (kind == com.wormzjl.icheme.science.reaction.Reaction.Ionisation.Kind.ACID && e.law().strong() && acidIon < 0) acidIon = e.tag();
                    else if (kind == com.wormzjl.icheme.science.reaction.Reaction.Ionisation.Kind.BASE && baseIon < 0) baseIon = e.tag();
                }
                caustic = plan.caustic();
            }
            return new Tags(index(tags, "sulfur"), index(tags, "acid"), acidIon, baseIon, caustic, index(tags, "hardness"));
        }
    }

    /** A product as the parts read it: its moles {@code n}, temperature and pressure, its tags {@code kg} ({@code [tag][carrier]}; null: static, no accounts). */
    public static ColumnParts.Product product(TagModel tags, Tags at, ColumnParts.Stream port, int index, double[] n, double kelvin, double pascal, double @Nullable [][] kg) {
        return new ColumnParts.Product(port, index, n, kelvin, pascal, tags.perKg(kg, at.sulfur(), n), tags.perKg(kg, at.acid(), n), tags.mol(kg, at.acidIon()),
                tags.mol(kg, at.baseIon()), tags.mol(kg, at.caustic()), null, null, tags.mol(kg, at.hardness()));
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
                tags.mol(wetted, at.acidIon()), tags.mol(wetted, at.baseIon()), tags.mol(wetted, at.caustic()), oil, aqueous, tags.mol(wetted, at.hardness()));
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

    /** Water's product by temperature from {@code tags}' speciation plan, null without one. */
    public static @Nullable DoubleUnaryOperator kw(TagModel tags) {
        var plan = tags.speciation();
        return plan == null ? null : plan.water()::constant;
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

    private static int index(TagModel tags, String id) {
        for (int q = 0; q < tags.tagCount(); q++) if (tags.tags().get(q).id().equals(id)) return q;
        return -1;
    }
}

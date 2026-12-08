package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A steam generator's drum rows (batch 2026-12-04-steam-generation WP9, plan sections 3.3, 3.6 and 3.11): a shell boiler's
 * rating, and the drum rows a kettle in steam service adds to its exchanger rows. The capacity is the world's,
 * {@link BoilerLaws#capacity} {@code S_cap = rating/(h_g − h_f(105 °C))} on the model at the drum's set; the design excess rule
 * rates the boiler at {@code S_cap/1.2}.
 * <ul>
 * <li>{@link Limit#BOILER_CAPACITY} (Must): the design steam within {@code S_cap}: above it the drum falls to its floor.</li>
 * <li>{@link Limit#BOILER_RATED} (Should): the design steam within the rated load, {@code S_cap/1.2}.</li>
 * <li>{@link Limit#BOILER_BLOWDOWN} (Must): the blowdown the law asks at design steam within its most, {@code 0.1 S_cap}:
 * past it the drum's salts climb (HIGH_TDS).</li>
 * <li>{@link Limit#BOILER_SCALE_LIFE} (Should, where the heated area is known): the process hours until the scale's
 * resistance reaches {@link FoulingLaw#FOULED}, at least a corrosion year: no descale in this batch (Q5).</li>
 * </ul>
 * A kettle in steam service rates its surface with its drum's scale at {@link #KETTLE_SCALE}: it holds its duty until its wall
 * reads FOULED. The world's drum never stops scaling (the cap is 0.002 m²K/W, ten times the boiling film's resistance), and a
 * design at the cap would be ten times the surface.
 */
public final class SteamGeneratorSizing {
    private SteamGeneratorSizing() {
    }

    /** The design excess rule's factor: the rated load is {@code S_cap} over it ({@link Limit#AUTO_SPARE}'s 20 %). */
    public static final double EXCESS = 1 + Limit.AUTO_SPARE.value() / 100;

    /** The design deposit of a kettle's drum in steam service, m²K/W: the FOULED status's. */
    public static final double KETTLE_SCALE = FoulingLaw.FOULED;
    /** The film a kettle's tubes see in steam service, W/m²K: the boiling film in series with {@link #KETTLE_SCALE}, {@code 1/(1/h_boil + R)} (plan 3.4). */
    public static final double KETTLE_FILM = 1 / (1 / BoilerLaws.BOILING_FILM + KETTLE_SCALE);

    /**
     * The shell boiler's ratings, MW: the plan's 0.5 to 20 t/h at about 0.7 MW per t/h (plan 3.6). Provisional: the shell boiler's
     * kind (WP4) gives its own list, and these follow it once it lands.
     */
    static final double[] RATINGS = {.35, .7, 1.05, 1.4, 2.1, 2.8, 3.5, 4.2, 5.6, 7, 8.4, 10.5, 14};

    /**
     * A shell boiler: its rating, W (the heat into the water at full firing).
     */
    public record Size(double rating) implements UnitSize {
        public Size {
            if (!(rating > 0) || !Double.isFinite(rating)) throw new IllegalArgumentException("Invalid boiler rating");
        }

        /** None yet: the constructor has no shell boiler until WP4. */
        @Override public @Nullable EquipmentShape shape() {
            return null;
        }
    }

    /**
     * A drum at design flow.
     *
     * @param steam    the design steam, kg/s
     * @param blowdown the design blowdown, kg/s
     * @param enthalpy {@code h_g − h_f(105 °C)} at the drum's set, J/kg
     * @param scale    the scale's growth at design flow, kg/s
     */
    public record Load(double steam, double blowdown, double enthalpy, double scale) {
        /** The drum a run's readings describe ({@code SteamDrum.read}), at the design basis's flow; null with no steam. */
        public static @Nullable Load of(Map<String, Double> readings, double enthalpy, DesignBasis basis) {
            double steam = readings.getOrDefault("steam", 0.), blowdown = readings.getOrDefault("blowdown", 0.), scale = readings.getOrDefault("scale", 0.);
            if (!(steam > 0) || !(enthalpy > 0)) return null;
            double flow = basis.designFlow();
            return new Load(steam * flow, blowdown * flow, enthalpy, scale * flow);
        }

        /** {@code S_cap} of a rating, kg/s. */
        double capacity(double rating) {
            return BoilerLaws.capacity(rating, 1, enthalpy, 0);
        }
    }

    /** The drum rows of {@code load} on a rating of {@code rating} W and a heated area of {@code area} m² (0: unknown). */
    public static List<Reading> rows(Load load, double rating, double area) {
        var readings = new ArrayList<Reading>();
        double capacity = load.capacity(rating), tonnes = 3.6;
        readings.add(Limit.BOILER_CAPACITY.against(load.steam() * tonnes, capacity * tonnes));
        readings.add(Limit.BOILER_RATED.against(load.steam() * tonnes, capacity / EXCESS * tonnes));
        readings.add(Limit.BOILER_BLOWDOWN.against(load.blowdown() * tonnes, BoilerLaws.BLOWDOWN_BOUND * capacity * tonnes));
        if (area > 0) readings.add(Limit.BOILER_SCALE_LIFE.read(scaleHours(load.scale(), area)));
        return readings;
    }

    /**
     * The process hours until a drum's scale growing at {@code scale} kg/s over {@code area} m² reaches {@link FoulingLaw#FOULED}:
     * {@code FOULED ρ_s k_s A / ṁ} (the resistance {@code load/(ρ_s k_s)}, {@link BoilerLaws#resistance}); infinite with no scale.
     */
    public static double scaleHours(double scale, double area) {
        if (!(scale > 0)) return Double.POSITIVE_INFINITY;
        return FoulingLaw.FOULED * BoilerLaws.SCALE_DENSITY * BoilerLaws.SCALE_CONDUCTIVITY * area / scale / 3600;
    }

    /** A kettle's rating in steam service, W: its tube surface times {@link BoilerLaws#KETTLE_FLUX}, as the world registers it. */
    public static double kettleRating(ExchangerSizing.Size size) {
        return size.surface() * BoilerLaws.KETTLE_FLUX;
    }

    /** Every limit of {@code load} at {@code size}. */
    public static Rating rate(@Nullable Load load, Size size) {
        if (load == null) return Rating.NONE;
        return new Rating(rows(load, size.rating(), 0));
    }

    /** Every rating, smallest first. */
    static List<Size> sizes() {
        var out = new ArrayList<Size>();
        for (double mw : RATINGS) out.add(new Size(mw * 1e6));
        return out;
    }

    /** The least rating that meets every limit, those whose rated load holds the design steam first. No load, no size. */
    public static Selection.Choice<Size> auto(@Nullable Load load) {
        if (load == null) return Selection.Choice.none();
        return Selection.smallest(Selection.spareFirst(sizes(), size -> load.capacity(size.rating()) / EXCESS, load.steam()), size -> rate(load, size));
    }
}

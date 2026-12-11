package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShellBoilerDesign;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A steam generator's drum rows (batch 2026-12-04-steam-generation WP9, plan sections 3.3, 3.6 and 3.11): a shell boiler's
 * rating, and the drum rows a kettle in steam service adds to its exchanger rows. The capacity is the world's,
 * {@link BoilerLaws#capacity} {@code S_cap = rating/(h_g − h_f(105 °C))} on the model at the world's release floor (a fired drum's
 * outlet, its set less the outlet's loss: batch 2026-12-10-test-world-utilities D9, batch 2026-12-11-boiler-one-pressure); the
 * design excess rule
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
     * The shell boiler's drums Auto picks from (WP4): each diameter of its kind at its default length
     * ({@link ShellBoilerDesign#defaultLength}), 1.2 m by 3 m (0.44 MW) to 3.8 m by 9 m (13.3 MW), the plan's 0.5 to 20 t/h.
     */
    static List<EquipmentShape> drums() {
        var design = UnitDesign.of(EquipmentShape.Kind.SHELL_BOILER);
        var out = new ArrayList<EquipmentShape>();
        for (double d : design.sizes()) out.add(EquipmentShape.unit(EquipmentShape.Kind.SHELL_BOILER, d, design.defaultLength(d), EquipmentShape.Heading.NORTH, 0));
        return out;
    }

    /** A drum's rating, W ({@link ShellBoilerDesign#rating}). */
    static double rating(EquipmentShape drum) {
        return ShellBoilerDesign.rating(drum.diameter(), drum.tangentLength());
    }

    /**
     * A shell boiler: its rating, W (the heat into the water at full firing). Its shape is the least of {@link #drums} that
     * holds the rating (the largest past them), the solid grate's (the sheet names no heater).
     */
    public record Size(double rating) implements UnitSize {
        public Size {
            if (!(rating > 0) || !Double.isFinite(rating)) throw new IllegalArgumentException("Invalid boiler rating");
        }

        @Override public EquipmentShape shape() {
            var drums = drums();
            for (var drum : drums) if (SteamGeneratorSizing.rating(drum) >= rating * (1 - 1e-9)) return drum;
            return drums.getLast();
        }

        /** The heated area of a boiler of this rating, m² ({@link ShellBoilerDesign#area}'s flux). */
        public double area() {
            return rating / ShellBoilerDesign.RATED_FLUX;
        }
    }

    /**
     * A drum at design flow.
     *
     * @param steam    the design steam, kg/s
     * @param blowdown the design blowdown, kg/s
     * @param enthalpy the enthalpy the capacity is stated on, J/kg: a fired drum's {@code h_g(T_sat(outlet)) − h_f(105 °C)}, a
     *                 kettle's {@code h_g − h_f(set)}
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
            return BoilerLaws.capacity(rating, enthalpy, 0);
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

    /**
     * The drum rows of a kettle in steam service taking {@code duty} W at design flow, on a tube surface of {@code area} m². Its
     * capacity is the duty it takes, as the world's stream-heated drum counts it (the owner's choice C, 2026-12-09:
     * {@code S_cap = Q/(h_g − h_f(set))}, the latent heat at its set: the owner's option 1, 2026-12-09); its tubes' surface, the
     * exchanger rows, holds its spare, so it has no rated-load row. {@link Limit#BOILER_CAPACITY} holds every feed below
     * saturation.
     */
    public static List<Reading> kettleRows(Load load, double duty, double area) {
        var readings = new ArrayList<Reading>();
        for (var reading : rows(load, duty, area)) if (reading.limit() != Limit.BOILER_RATED) readings.add(reading);
        return readings;
    }

    /** Every limit of {@code load} at {@code size}. */
    public static Rating rate(@Nullable Load load, Size size) {
        if (load == null) return Rating.NONE;
        return new Rating(rows(load, size.rating(), size.area()));
    }

    /** Every rating, smallest first. */
    static List<Size> sizes() {
        var out = new ArrayList<Size>();
        for (var drum : drums()) out.add(new Size(rating(drum)));
        return out;
    }

    /** The least rating that meets every limit, those whose rated load holds the design steam first. No load, no size. */
    public static Selection.Choice<Size> auto(@Nullable Load load) {
        if (load == null) return Selection.Choice.none();
        return Selection.smallest(Selection.spareFirst(sizes(), size -> load.capacity(size.rating()) / EXCESS, load.steam()), size -> rate(load, size));
    }
}

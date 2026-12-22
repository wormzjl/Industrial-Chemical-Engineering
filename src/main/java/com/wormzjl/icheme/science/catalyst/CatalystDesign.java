package com.wormzjl.icheme.science.catalyst;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A catalyst's design (batch 2026-12-12-catalyst-records, K1; CATALYST_REACTOR_PLAN.md 3.1, CATALYST_COMPOSITION_PLAN.md 5 and
 * 8): a value, compared by value, SI throughout. The form, its size (m) and length over size; the support's id (empty: none)
 * with the pore volume (m³/kg), mean pore diameter (m) and macropore share it is made with; the loaded phases as mass shares
 * of the finished catalyst (oxides, a noble metal as metal); the additives; the preparation; the zeolite block (only on a
 * zeolite support); the state at delivery; a name; whether the texture is the support's or the finished catalyst's (K2). {@link #checked} refuses a value outside the plan's ranges, naming the
 * field, and never repairs one; the catalog checks the ids against its records.
 */
public record CatalystDesign(String name, Form form, double sizeMetres, double lengthRatio, Optional<String> support, double poreVolume,
                             double poreDiameterMetres, double macroporeShare, List<Loading> loadings, Additives additives, Preparation preparation,
                             Optional<Zeolite> zeolite, Delivery delivery, Texture texture) {
    /** The smallest and largest size, m. */
    public static final double SMALLEST_SIZE = .8e-3, LARGEST_SIZE = 6e-3;
    /** The smallest and largest length over size. */
    public static final double SHORTEST = 1, LONGEST = 5;
    /** The smallest and largest pore volume, m³/kg (0.2 to 1.2 cm³/g). */
    public static final double LEAST_PORE_VOLUME = .2e-3, MOST_PORE_VOLUME = 1.2e-3;
    /** The smallest and largest mean pore diameter, m. */
    public static final double NARROWEST_PORE = 3e-9, WIDEST_PORE = 50e-9;
    /** The largest macropore share. */
    public static final double MOST_MACROPORES = .5;
    /** The largest mass share of the loaded phases and the phosphorus oxide together (composition plan 5). */
    public static final double MOST_OXIDES = .4;
    /** The most loaded phases. */
    public static final int MOST_PHASES = 8;
    /** The longest name. */
    public static final int LONGEST_NAME = 64;

    /** The pellet's form. Later forms are constants appended with their units. JSON its name in lower case. */
    public enum Form { SPHERE, CYLINDER, TRILOBE, QUADRILOBE, RING }
    /** Standard, or chelated (the type II sulfide phase). JSON its name in lower case. */
    public enum Preparation { STANDARD, CHELATED }
    /** The state at delivery: oxide, or presulfided. JSON its name in lower case. */
    public enum Delivery { OXIDE, PRESULFIDED }
    /**
     * What the pore volume, pore diameter and macropore share describe (K2): {@code SUPPORT}, the support the oxides are loaded
     * on (a shop design: the oxides take their volume, {@link Pellet#of}); {@code FINISHED}, the finished catalyst (a design
     * from a source that prints the finished surface and pore volume). JSON key {@code texture}, its name in lower case;
     * absent: {@code SUPPORT}.
     */
    public enum Texture { SUPPORT, FINISHED }

    /** A loaded phase (a {@code catalyst_phases} id) and its mass share of the finished catalyst. */
    public record Loading(String phase, double massShare) {
        public Loading {
            if (phase == null || phase.isEmpty()) throw new IllegalArgumentException("phase: a catalyst phase id");
            if (!(massShare > 0 && massShare <= 1)) throw new IllegalArgumentException("mass_share: above 0 and at most 1, got " + massShare);
        }
    }

    /** The additives as mass shares of the finished catalyst: phosphorus as its pentoxide, boron and fluorine as the elements. */
    public record Additives(double phosphorusPentoxide, double boron, double fluorine) {
        public static final Additives NONE = new Additives(0, 0, 0);
        public Additives {
            for (double v : new double[]{phosphorusPentoxide, boron, fluorine})
                if (!(v >= 0 && v < 1)) throw new IllegalArgumentException("additives: each mass share 0 to under 1");
        }
    }

    /** The zeolite: its mass share of the support and its framework silicon to aluminium ratio. */
    public record Zeolite(double share, double siliconAluminiumRatio) {
        public Zeolite {
            if (!(share > 0 && share <= 1)) throw new IllegalArgumentException("zeolite.share: above 0 and at most 1, got " + share);
            if (!(siliconAluminiumRatio > 0) || Double.isInfinite(siliconAluminiumRatio)) throw new IllegalArgumentException("zeolite.silicon_aluminium_ratio: above 0 and finite, got " + siliconAluminiumRatio);
        }
    }

    /** A design whose texture is the support's. */
    public CatalystDesign(String name, Form form, double sizeMetres, double lengthRatio, Optional<String> support, double poreVolume,
                          double poreDiameterMetres, double macroporeShare, List<Loading> loadings, Additives additives, Preparation preparation,
                          Optional<Zeolite> zeolite, Delivery delivery) {
        this(name, form, sizeMetres, lengthRatio, support, poreVolume, poreDiameterMetres, macroporeShare, loadings, additives, preparation, zeolite, delivery, Texture.SUPPORT);
    }

    public CatalystDesign {
        Objects.requireNonNull(texture);
        Objects.requireNonNull(form); Objects.requireNonNull(support); Objects.requireNonNull(additives); Objects.requireNonNull(preparation);
        Objects.requireNonNull(zeolite); Objects.requireNonNull(delivery); Objects.requireNonNull(name);
        loadings = List.copyOf(loadings);
    }

    /**
     * {@code design} if every value lies in its range (plan 3.1, composition plan 5), else a refusal naming the field: the size,
     * length ratio, pore volume, pore diameter and macropore share in their ranges; a name of 1 to {@link #LONGEST_NAME}
     * characters; at least one phase, each once; the phases and the phosphorus oxide at most {@link #MOST_OXIDES} of the
     * catalyst. Never repairs a value.
     */
    public static CatalystDesign checked(CatalystDesign design) {
        if (design.name.isBlank() || design.name.length() > LONGEST_NAME) throw new IllegalArgumentException("name: 1 to " + LONGEST_NAME + " characters");
        range("size_metres", design.sizeMetres, SMALLEST_SIZE, LARGEST_SIZE);
        range("length_ratio", design.lengthRatio, SHORTEST, LONGEST);
        range("pore_volume_m3_per_kg", design.poreVolume, LEAST_PORE_VOLUME, MOST_PORE_VOLUME);
        range("pore_diameter_metres", design.poreDiameterMetres, NARROWEST_PORE, WIDEST_PORE);
        range("macropore_share", design.macroporeShare, 0, MOST_MACROPORES);
        if (design.loadings.isEmpty()) throw new IllegalArgumentException("phases: at least one");
        if (design.loadings.size() > MOST_PHASES) throw new IllegalArgumentException("phases: at most " + MOST_PHASES + ", got " + design.loadings.size());
        var seen = new HashSet<String>(); double oxides = design.additives.phosphorusPentoxide();
        for (var loading : design.loadings) {
            if (!seen.add(loading.phase())) throw new IllegalArgumentException("phases: " + loading.phase() + " twice");
            oxides += loading.massShare();
        }
        if (oxides > MOST_OXIDES) throw new IllegalArgumentException("phases: the oxides are " + oxides + " of the catalyst, above " + MOST_OXIDES + " (the pores are full)");
        if (design.support.isPresent() && design.support.get().isEmpty()) throw new IllegalArgumentException("support: a support id, or absent for none");
        if (design.zeolite.isPresent() && design.support.isEmpty()) throw new IllegalArgumentException("zeolite: only on a zeolite support");
        return design;
    }

    private static void range(String field, double value, double low, double high) {
        if (!(value >= low && value <= high)) throw new IllegalArgumentException(field + ": in " + low + " to " + high + ", got " + value);
    }
}

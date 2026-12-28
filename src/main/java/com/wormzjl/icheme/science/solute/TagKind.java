package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A solute tag, a record of the material kind {@code solutes} (batch 2026-11-16-solute-reaction-system, plan sections 5.1
 * and 5.2, decisions D1 to D3): an amount (kg) carried by one carrier compound, a crude pseudocomponent or the water. It has
 * no mass, volume, heat capacity or pressure of its own, so no flash, step or identity reads it, and it is in no identity.
 *
 * <p>{@code carriers}: who may carry it. {@code tagClass}: its phase affinity (D3). {@code stranded}: where a
 * {@link TagClass#DISSOLVED} amount goes when its carrier's liquid is gone (present exactly for that class).
 * {@code molarMass}, kg/mol of the unit the amount counts (the tag's {@code source} names it). {@code particulate}: counts
 * as solid share in the erosion and tray fouling laws. {@code ion}: one charge per mole in the water chemistry's charge
 * balance ({@link Ion#NONE} for none). {@code distribution}: how a crude's amount is spread over the cuts.
 * {@code maximumPerKgCarrier}: the largest content a carrier holds, kg per kg. {@code hazard}: its channel and reference for
 * a release to the air. {@code solid}: the solid it becomes in a vessel (5.5). {@code sumGroup}: the group whose members'
 * contents on one carrier sum to at most {@code sumMaximum}, kg per kg (WP3b: the resins and asphaltenes of a cut), or null
 * with {@code sumMaximum} 0 for a tag in no group. {@code burnsTo} (WP9 P5): the compound burning makes of it, moles per
 * mole of the tag's unit (the sulfur tag's sulfur dioxide); empty for a tag that burns to nothing the air books.
 * {@code partOf} (K1 of batch 2026-12-12-catalyst-records): the parent tag a part tag is a part of; empty for a whole tag.
 * A part moves and mixes as any tag of its class; on a cut's content block its value is its share of its parent there.</p>
 *
 * <p>The catalog reads the records ({@code MaterialCatalog.readTag}) and refuses each invalid field by name; this record
 * checks the same invariants again so that no invalid tag can be built.</p>
 */
public record TagKind(String id, String revision, String source, Set<Carrier> carriers, TagClass tagClass,
        Stranded stranded, double molarMass, boolean particulate, Ion ion, Distribution distribution,
        double maximumPerKgCarrier, Optional<MaterialCatalog.Hazard> hazard, Optional<Solid> solid, String sumGroup, double sumMaximum, Optional<BurnsTo> burnsTo,
        Optional<String> partOf) {
    /** A tag id: lower case, digits and underscores, at most 64 characters. */
    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,63}";

    /**
     * Who may carry a tag. JSON {@code "pseudocomponents"} (the cuts), {@code "water"}, {@code "compounds"} (WPK-2b,
     * appended: every component that is neither a cut nor the water, as an account riding on whatever flows).
     */
    public enum Carrier { PSEUDOCOMPONENTS, WATER, COMPOUNDS }
    /** Phase affinity (D3). JSON {@code "bound"}, {@code "dissolved"}, {@code "acid_gas"}. */
    public enum TagClass { BOUND, DISSOLVED, ACID_GAS }
    /** Where a dissolved amount goes when its carrier's liquid is gone. JSON {@code "heaviest_cut"}, {@code "water"}, {@code "stay"}. */
    public enum Stranded { HEAVIEST_CUT, WATER, STAY }
    /** A tag's charge in the water chemistry. JSON {@code "cation"}, {@code "anion"}; absent: {@link #NONE}. */
    public enum Ion { NONE, CATION, ANION }
    /**
     * How a crude's amount is spread: {@link #PROFILE}, a factor on the cuts' default profile; {@link #HOLDUP}, over every
     * cut the crude holds by its mass times its holdup weight ({@link ContentProfile#holdup}, the cut's content block's
     * {@code holdup_weight}), with no profile. JSON {@code "profile"}, {@code "holdup"}; absent: {@link #PROFILE}.
     */
    public enum Distribution { PROFILE, HOLDUP }

    /**
     * The solid a particulate tag becomes in a vessel: a {@code solids} record of the same resource set, its particle size in
     * micrometres as the record's {@code size_micrometres} text, and the mass fraction of the carrier above which the vessel
     * flags it.
     *
     * <p>The size stays text so that the tag records stay below the fluid layer: the network makes the population's size
     * with {@code ParticleSize.micrometres(solid.sizeMicrometres())} where it uses one (WP4c). The constructor mirrors that
     * method's grammar without naming it: a decimal of at most 96 characters that {@link BigDecimal} reads, above 0, whose
     * value in metres (scaled by 1e-6) is a finite double above 0 with a scale, trailing zeros stripped, of at most 300.</p>
     */
    public record Solid(String material, String sizeMicrometres, double flagMassFraction) {
        public Solid {
            Objects.requireNonNull(material); Objects.requireNonNull(sizeMicrometres);
            if (sizeMicrometres.length() > 96) throw new IllegalArgumentException("solid.size_micrometres: at most 96 characters");
            BigDecimal size;
            try { size = new BigDecimal(sizeMicrometres); }
            catch (NumberFormatException invalid) { throw new IllegalArgumentException("solid.size_micrometres: not a decimal: " + sizeMicrometres, invalid); }
            var metres = size.scaleByPowerOfTen(-6).stripTrailingZeros();
            if (size.signum() <= 0 || !Double.isFinite(metres.doubleValue()) || metres.doubleValue() <= 0 || Math.abs(metres.scale()) > 300)
                throw new IllegalArgumentException("solid.size_micrometres: must be a positive finite diameter, got " + sizeMicrometres);
            if (!(flagMassFraction > 0 && flagMassFraction < 1)) throw new IllegalArgumentException("solid.flag_mass_fraction: must lie in (0, 1)");
        }
    }

    /**
     * What burning a tag makes (WP9 P5 of batch 2026-11-16-solute-reaction-system; JSON {@code burns_to}): {@code compound}, a
     * component id, {@code molesPerMole} moles of it per mole of the tag's unit ({@code molar_mass_kg_per_mol}). The sulfur
     * tag's: one sulfur dioxide per sulfur atom, 64.066 / 32.065 = 1.998 kg per kg.
     */
    public record BurnsTo(String compound, double molesPerMole) {
        public BurnsTo {
            Objects.requireNonNull(compound);
            if (compound.isBlank()) throw new IllegalArgumentException("burns_to.compound: a component id");
            if (!(molesPerMole > 0) || !Double.isFinite(molesPerMole)) throw new IllegalArgumentException("burns_to.moles_per_mole: must be finite and above 0");
        }
    }

    /** A whole tag, part of no other (before K1). */
    public TagKind(String id, String revision, String source, Set<Carrier> carriers, TagClass tagClass,
            Stranded stranded, double molarMass, boolean particulate, Ion ion, Distribution distribution,
            double maximumPerKgCarrier, Optional<MaterialCatalog.Hazard> hazard, Optional<Solid> solid, String sumGroup, double sumMaximum, Optional<BurnsTo> burnsTo) {
        this(id, revision, source, carriers, tagClass, stranded, molarMass, particulate, ion, distribution, maximumPerKgCarrier, hazard, solid, sumGroup, sumMaximum, burnsTo, Optional.empty());
    }

    /** A tag that burns to nothing the air books (before WP9 P5). */
    public TagKind(String id, String revision, String source, Set<Carrier> carriers, TagClass tagClass,
            Stranded stranded, double molarMass, boolean particulate, Ion ion, Distribution distribution,
            double maximumPerKgCarrier, Optional<MaterialCatalog.Hazard> hazard, Optional<Solid> solid, String sumGroup, double sumMaximum) {
        this(id, revision, source, carriers, tagClass, stranded, molarMass, particulate, ion, distribution, maximumPerKgCarrier, hazard, solid, sumGroup, sumMaximum, Optional.empty());
    }

    public TagKind {
        Objects.requireNonNull(burnsTo); Objects.requireNonNull(partOf);
        Objects.requireNonNull(id); Objects.requireNonNull(revision); Objects.requireNonNull(source);
        Objects.requireNonNull(tagClass); Objects.requireNonNull(ion); Objects.requireNonNull(distribution);
        Objects.requireNonNull(hazard); Objects.requireNonNull(solid);
        carriers = Set.copyOf(carriers);
        if (!id.matches(ID_PATTERN)) throw new IllegalArgumentException("id: expected " + ID_PATTERN + ", got " + id);
        if (carriers.isEmpty()) throw new IllegalArgumentException("carriers: at least one carrier required");
        if ((stranded != null) != (tagClass == TagClass.DISSOLVED))
            throw new IllegalArgumentException("stranded: required exactly for the class dissolved");
        if (!(molarMass > 0) || !Double.isFinite(molarMass)) throw new IllegalArgumentException("molar_mass_kg_per_mol: must be finite and above 0");
        if (!(maximumPerKgCarrier > 0 && maximumPerKgCarrier <= 1)) throw new IllegalArgumentException("maximum_per_kg_carrier: must lie in (0, 1]");
        if (ion != Ion.NONE && !carriers.contains(Carrier.WATER)) throw new IllegalArgumentException("ion: only a tag the water carries has an ion");
        if (solid.isPresent() && !particulate) throw new IllegalArgumentException("solid: only a particulate tag becomes a solid");
        if (sumGroup == null ? sumMaximum != 0 : !sumGroup.matches(ID_PATTERN) || !(sumMaximum > 0 && sumMaximum <= 1))
            throw new IllegalArgumentException("sum_group, maximum_sum_per_kg_carrier: both or neither, a group id " + ID_PATTERN + " and a maximum in (0, 1]");
        if (partOf.isPresent()) {
            if (!partOf.get().matches(ID_PATTERN) || partOf.get().equals(id)) throw new IllegalArgumentException("part_of: another tag's id " + ID_PATTERN + ", got " + partOf.get());
            if (sumGroup != null) throw new IllegalArgumentException("part_of: a part is in no sum group");
            if (burnsTo.isPresent()) throw new IllegalArgumentException("part_of: a part burns as its parent, it names no burns_to");
        }
    }

    /** A tag in no sum group. */
    public TagKind(String id, String revision, String source, Set<Carrier> carriers, TagClass tagClass,
            Stranded stranded, double molarMass, boolean particulate, Ion ion, Distribution distribution,
            double maximumPerKgCarrier, Optional<MaterialCatalog.Hazard> hazard, Optional<Solid> solid) {
        this(id, revision, source, carriers, tagClass, stranded, molarMass, particulate, ion, distribution, maximumPerKgCarrier, hazard, solid, null, 0);
    }

    /** Whether this tag is a part of another. */
    public boolean part() { return partOf.isPresent(); }

    /** The JSON name of an enum constant: its name in lower case. */
    public static String jsonName(Enum<?> constant) { return constant.name().toLowerCase(Locale.ROOT); }
    /** The constant of {@code type} whose JSON name is {@code name}; a refusal names the field and the allowed names. */
    public static <E extends Enum<E>> E parse(Class<E> type, String field, String name) {
        for (E constant : type.getEnumConstants()) if (jsonName(constant).equals(name)) return constant;
        var allowed = new StringBuilder();
        for (E constant : type.getEnumConstants()) allowed.append(allowed.isEmpty() ? "" : ", ").append(jsonName(constant));
        throw new IllegalArgumentException(field + ": expected one of " + allowed + ", got " + name);
    }
}

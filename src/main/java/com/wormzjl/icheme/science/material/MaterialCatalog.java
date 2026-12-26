package com.wormzjl.icheme.science.material;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.ContentProfile;
import com.wormzjl.icheme.science.solute.TagKind;
import java.util.*;
import static com.wormzjl.icheme.science.material.JsonFields.*;

/** Immutable validated SI database. Resource keys are distinct from plain component IDs. */
public final class MaterialCatalog {
    /**
     * A dataset's PR78 constants and, from {@code models.pr78.alpha}, its own alpha function ({@code null}: PR78's own
     * kappa(omega); batch 2026-11-11-aqueous-solvents, plan M5). Read and validated only: no kernel reads {@code alpha}
     * yet (W1/W2b wire it). A record without one serializes as before, so {@link #physicsContent} does not move for it.
     */
    public record Pr78(double criticalTemperature, double criticalPressure, double acentricFactor, MathiasCopeman alpha) {
        public Pr78(double criticalTemperature, double criticalPressure, double acentricFactor) {
            this(criticalTemperature, criticalPressure, acentricFactor, null);
        }
    }
    /**
     * The Mathias-Copeman alpha, {@code {"type": "mathias_copeman", "coefficients": [c1, c2, c3]}} (1 to 3 finite numbers):
     * {@code alpha = [1 + c1 u + c2 u^2 + c3 u^3]^2}, {@code u = 1 - sqrt(T/Tc)} (for T above Tc the usual form keeps c1 only).
     */
    public record MathiasCopeman(List<Double> coefficients) {
        public static final String TYPE = "mathias_copeman";
        public MathiasCopeman {
            coefficients = List.copyOf(coefficients);
            if (coefficients.isEmpty() || coefficients.size() > 3) throw new IllegalArgumentException("coefficients: expected 1 to 3 numbers, got " + coefficients.size());
            for (double c : coefficients) if (!Double.isFinite(c)) throw new IllegalArgumentException("coefficients: nonfinite");
        }
    }
    /**
     * A dataset's (or water model's) group counts for one group scheme, an entry of its optional {@code group_counts}
     * sub-record (batch 2026-11-11-aqueous-solvents, plan M3): {@code {"<scheme>": {"counts": {group: n}, "estimated",
     * "source", "revision"}}}, scheme {@value ModifiedUnifac#SCHEME} (names of the catalog's {@link ModifiedUnifac} table) or
     * {@value Eppr78Groups#SCHEME} (names of {@link Eppr78Groups}). Counts are positive integers. Data for the pairs derived
     * from group counts (W2b): like {@link Thermochemistry} it has its own revision and is in no identity
     * ({@link Package#scientificRevision}, {@link #fluidRevision}, {@link #spineRevision}, {@link #physicsContent}) until a
     * model reads it.
     */
    public record GroupCounts(String scheme, Map<String, Integer> counts, boolean estimated, String source, String revision) {
        public GroupCounts {
            Objects.requireNonNull(scheme); Objects.requireNonNull(source); Objects.requireNonNull(revision);
            counts = Collections.unmodifiableMap(new TreeMap<>(counts));
            if (counts.isEmpty()) throw new IllegalArgumentException("counts: at least one group required");
        }
    }
    /**
     * A polar compound's hydrocarbon homomorph, a dataset's optional {@code homomorph} sub-record (batch
     * 2026-11-11-aqueous-solvents, plan M4, W2b): {@code {"component", "source", "revision"}}, the bundled compound read
     * with each polar group as CH3 (ethanol: propane). A compound without modified UNIFAC groups takes, against the polar
     * compound, the E-PPR78 {@code k_ij(T)} it has with the homomorph's default dataset (its own Tc, Pc and acentric
     * factor and its E-PPR78 counts) ({@link DerivedPairs}). The component must be known and have a default dataset. Data
     * for the derived pairs: its own revision, in no package identity; {@link DerivedPairs.Result#identity()} names it.
     */
    public record Homomorph(String component, String source, String revision) {
        public Homomorph { Objects.requireNonNull(component); Objects.requireNonNull(source); Objects.requireNonNull(revision); }
    }
    public record NrtlPair(String first, String second, double a12, double b12, double a21,
            double b21, double alpha, double minimumTemperature, double maximumTemperature) {}
    /**
     * {@code idealGasMinimumTemperature} is the lower end of the {@code ideal_gas_cp} fit where it lies above the
     * component's own range (nitrogen's 273.16 K: below it the fluid network holds the fit's heat capacity, owner decision
     * D37, simplification S4); {@code null} for every other record.
     *
     * <p>{@code cp} is empty for a record without {@code ideal_gas_cp}, which only a package with a reference spine may
     * use (D6: its ideal gas comes from the spine; {@code referenceTemperature} is then 298.15). {@code volumeTranslation}
     * is the record's Tr = 0.8 saturated-liquid anchor ({@link VolumeTranslation}, P3), {@code null} when absent.
     * {@code criticalVolume} is the record's optional {@code critical_volume} sub-record, {@code null} when absent
     * ({@link #criticalMolarVolume()} then gives the cubic's own value). {@code enthalpyOffset} is the record's optional
     * {@code enthalpy_offset_j_per_mol}, J/mol, {@code null} when absent: a constant the network ({@link CoefficientIdealGas})
     * and the column add to the fit's enthalpy, and to nothing else. A compound that stands for others (an amine with its
     * bound gas) carries its heat of formation from them this way, so a conversion at constant enthalpy releases it.</p>
     */
    public record Property(String id, String component, double molecularWeight, double normalBoilingPoint,
            double density, double standardTemperature, double standardPressure, double minimumTemperature,
            double maximumTemperature, double referenceTemperature, List<Double> cp, Pr78 pr, boolean estimated,
            Double idealGasMinimumTemperature, VolumeTranslation volumeTranslation, CriticalVolume criticalVolume, Double enthalpyOffset) {
        public Property { cp = List.copyOf(cp); }
        /**
         * The critical molar volume, m3/mol: the {@code critical_volume} sub-record's value, else the untranslated PR78
         * cubic's own, {@link CriticalVolume#CUBIC_RATIO} times its co-volume {@code 0.07780 R Tc / Pc} (the value every
         * model used before the sub-record existed). {@code NaN} for a record without PR78 constants and without one.
         */
        public double criticalMolarVolume() {
            if (criticalVolume != null) return criticalVolume.volume();
            if (pr == null) return Double.NaN;
            return CriticalVolume.CUBIC_RATIO * 0.07780 * CriticalVolume.GAS_CONSTANT * pr.criticalTemperature() / pr.criticalPressure();
        }
    }
    /**
     * A dataset's critical molar volume, its optional {@code critical_volume} sub-record (batch
     * 2026-11-15-supercritical-fluids, S3, owner decision O10 A): {@code {"volume_m3_per_mol", "estimated", "source",
     * "revision"}}. The dense-fluid residual viscosity reduces the density by it. Its own revision, which joins the fluid
     * network's identity ({@link MaterialCatalog#fluidRevision}) and no other: the column does not read it, so it is in
     * neither {@link Package#scientificRevision} nor {@link MaterialCatalog#physicsContent}.
     */
    public record CriticalVolume(double volume, boolean estimated, String source, String revision) {
        /** The untranslated PR78 cubic's {@code v_c / b} ({@code PhaseIdentification.VAPOUR_BRANCH_VOLUME_RATIO}). */
        public static final double CUBIC_RATIO = 3.9513730355914;
        /** The kernel's gas constant ({@code PengRobinsonKernel.GAS_CONSTANT}), J/(mol K). */
        static final double GAS_CONSTANT = com.wormzjl.icheme.science.thermo.PengRobinsonKernel.GAS_CONSTANT;
        public CriticalVolume {
            Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(volume > 0) || !Double.isFinite(volume)) throw new IllegalArgumentException("volume_m3_per_mol: must be positive and finite");
        }
    }
    /**
     * The data range of a component (or, for a package, its envelope) as the fluid network reads it, with the evidence it
     * rests on: a component's is the data range of a coefficient record's ideal-gas fit on the network (a spine has its own),
     * a package's the envelope of its states and the input box of device settings. Leaving either never holds a state
     * (owner rule of 2026-10-16: the models continue and a notice reports it). Read from the {@code fluid_domain} object
     * of a property or package record. It is kept beside the records rather than in them: the records' own ranges are the
     * column's admission bounds. Like every other field, a change to it bumps the declared revision of the record that
     * holds it, the property's or the package's, which moves {@link Package#scientificRevision}.
     */
    public record Validity(double minimumTemperature, double maximumTemperature, double minimumPressure, double maximumPressure,
            String evidence) {
        public Validity {
            if (!(minimumTemperature > 0) || !(maximumTemperature > minimumTemperature) || !Double.isFinite(maximumTemperature)
                    || !(minimumPressure > 0) || !(maximumPressure > minimumPressure) || !Double.isFinite(maximumPressure))
                throw new IllegalArgumentException("fluid_domain: invalid temperature or pressure range");
            Objects.requireNonNull(evidence);
        }
        List<Double> numbers() { return List.of(minimumTemperature, maximumTemperature, minimumPressure, maximumPressure); }
    }
    /**
     * A dataset's freezing point, its optional {@code freezing} sub-record (batch 2026-11-04-refinery-compounds, plan
     * section 3.6): the normal melting point, optionally the triple point and the fusion enthalpy at the melting point,
     * whether the values are estimated, their source and the sub-record's own revision. {@code null} marks an optional
     * value the record does not give.
     *
     * <p>Data for later models only. It feeds no range, floor, seed window or hold: a freezing point is never a validity
     * bound (AGENTS.md, thermo validity). Like a viscosity it has its own revision, and it is in no identity
     * ({@link Package#scientificRevision}, {@link MaterialCatalog#fluidRevision}, {@link MaterialCatalog#physicsContent})
     * until a model reads it, so an edit moves no world, result or neural model. A compound with a crystal record agrees
     * with that record's anchor within {@link #CRYSTAL_ANCHOR_TOLERANCE} (checked at load).</p>
     */
    public record Freezing(double normalMeltingTemperature, Double triplePointTemperature, Double triplePointPressure,
            Double fusionEnthalpy, boolean estimated, String source, String revision) {
        /** The largest gap, K, between a freezing point and the anchor of a crystal record of the same compound. */
        public static final double CRYSTAL_ANCHOR_TOLERANCE = 0.005;
        public Freezing { Objects.requireNonNull(source); Objects.requireNonNull(revision); }
        /** The temperature a crystal anchor is compared with: the triple point when the record gives one, else the melting point. */
        public double anchorTemperature() { return triplePointTemperature != null ? triplePointTemperature : normalMeltingTemperature; }
    }
    /**
     * A dataset's thermochemistry, its optional {@code thermochemistry} sub-record (O9 of batch 2026-11-04-open-thermo-data,
     * owner decision E23, form S2): the standard formation enthalpy of the ideal gas at 298.15 K (J/mol; 0 for an element
     * in its reference state, O2 and N2) and the element formula (atoms of C, H, N, O and S per molecule; a cut's are
     * estimated and need not be whole), whether they are estimated, their source and the sub-record's own revision. The
     * water model may carry one too. Heats of reaction follow by Hess's law from these records alone: the net heat of
     * combustion, the water formed, the oxygen demand and the flue gas (fuel to CO2, H2O, SO2 and N2) are not stored, but
     * the net heat is prebuilt from it into the record's {@link Combustion} sub-record.
     *
     * <p>Data for later models only, as {@link Freezing}: no model reads it, so it has its own revision and is in no
     * identity ({@link Package#scientificRevision}, {@link MaterialCatalog#fluidRevision}, {@link MaterialCatalog#spineRevision},
     * {@link MaterialCatalog#physicsContent}), and an edit moves no world, result or neural model. It is apart from a
     * reference spine's {@code formation_enthalpy}, which is a spine package's ideal-gas source. The formula is not checked
     * against the record's molar mass at load, so an edit of the dataset is never refused for it; the import tools check
     * it, and a data gate checks the shipped records.</p>
     */
    public record Thermochemistry(double formationEnthalpy, Map<String, Double> elements, boolean estimated, String source, String revision) {
        /** The elements a formula may name. */
        public static final Set<String> ELEMENTS = Set.of("C", "H", "N", "O", "S", "Cl");
        public Thermochemistry {
            Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!Double.isFinite(formationEnthalpy)) throw new IllegalArgumentException("formation_enthalpy_j_per_mol: nonfinite");
            elements = Map.copyOf(elements);
            if (elements.isEmpty()) throw new IllegalArgumentException("elements: at least one element required");
            for (var e : elements.entrySet()) {
                if (!ELEMENTS.contains(e.getKey())) throw new IllegalArgumentException("elements: " + e.getKey() + " is not C, H, N, O, S or Cl");
                if (!(e.getValue() > 0) || !Double.isFinite(e.getValue())) throw new IllegalArgumentException("elements." + e.getKey() + ": must be positive and finite");
            }
        }
    }
    /**
     * A dataset's flammability limits in air, its optional {@code flammability} sub-record (O9, E23, form S2): the lower
     * and, where known, the upper limit (volume fractions, constant with temperature), whether they are estimated, their
     * source and the sub-record's own revision. A compound or cut that does not burn has none; a cut has no upper limit.
     * Kept apart from {@link Thermochemistry}: the limits come from other sources (NIOSH, Bureau of Mines Bulletin 627,
     * estimates) and are corrected on their own revision, which moves no thermochemistry. Data only, in no identity.
     */
    public record Flammability(double lowerLimit, Double upperLimit, boolean estimated, String source, String revision) {
        public Flammability {
            Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(lowerLimit > 0 && lowerLimit < 1)) throw new IllegalArgumentException("lfl_volume_fraction: must lie in (0, 1)");
            if (upperLimit != null && !(upperLimit > lowerLimit && upperLimit < 1)) throw new IllegalArgumentException("ufl_volume_fraction: must lie in (lfl_volume_fraction, 1)");
        }
    }
    /**
     * A dataset's health hazard in air, its optional {@code hazard} sub-record (batch 2026-11-15-pollution-system, plan
     * section 2): the channel ({@code toxic}, or {@code corrosive} for a GHS H314 compound) and the reference concentration,
     * ppm by volume (a health-based IDLH, AEGL-3 or another documented acute health reference), whether it is estimated,
     * its source and the sub-record's own revision. A compound with no health reference (a simple asphyxiant, an inert)
     * has none; its
     * flammability is {@link Flammability}'s. Read by the pollution field ({@link MaterialCatalog#toxicReferences}); in no
     * saved state, so like {@link Flammability} it is in no identity.
     */
    public record Hazard(Hazard.Channel channel, double referencePpm, boolean estimated, String source, String revision) {
        /** The hazard channels, read by lower-case name. */
        public enum Channel { TOXIC, CORROSIVE }
        public Hazard {
            Objects.requireNonNull(channel); Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(referencePpm > 0 && referencePpm <= 1e6)) throw new IllegalArgumentException("reference_ppm: must lie in (0, 1e6]");
        }
    }
    /**
     * A dataset's corrosion data, its optional {@code corrosion} sub-record (batch 2026-11-16-fouling-corrosion, plan section
     * 6.4): the sulfur of a compound whose formula carries none (a crude cut, CHx), wt% (0 to 10); its acid number, mg KOH/g
     * (0 to 20); its fouling number, m²K/W (0 to 0.002); whether estimated, its source and the sub-record's own revision.
     * Read by the integrity laws ({@link MaterialCatalog#sulfurShares}); in no saved state, so like {@link Hazard} it is in no
     * identity. A compound with sulfur in its formula needs no record.
     */
    public record Corrosion(double sulfurMassPercent, double acidNumber, double fouling, boolean estimated, String source, String revision) {
        public Corrosion {
            Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(sulfurMassPercent >= 0 && sulfurMassPercent <= 10)) throw new IllegalArgumentException("sulfur_mass_percent: must lie in [0, 10]");
            if (!(acidNumber >= 0 && acidNumber <= 20)) throw new IllegalArgumentException("acid_number: must lie in [0, 20]");
            if (!(fouling >= 0 && fouling <= .002)) throw new IllegalArgumentException("fouling: must lie in [0, 0.002]");
        }
    }
    /**
     * A dataset's default solute contents, its optional {@code content} sub-record (batch 2026-11-16-solute-reaction-system,
     * plan 5.1): kg of each tag per kg of the compound, by tag id (each a tag the pseudocomponents carry, with the
     * distribution {@code profile}, at most its {@code maximum_per_kg_carrier}); whether estimated, its source and the
     * sub-record's own revision; and {@code holdupWeight}, the compound's share of a {@code holdup} tag per kg relative to
     * the package's heaviest cut ({@code holdup_weight}, content-profile-r3, the holdup weight of CONTENTS_DISPLAY_REVIEW.md;
     * 1 where absent, so a record without it spreads by mass alone, as before the field). {@code saturableHydrogen} ({@code saturable_hydrogen}): kg of hydrogen per kg of the cut its aromatics can take
     * on a catalyst, 0 where absent. In no identity, like {@link Corrosion}. Read through {@link MaterialCatalog#contentProfile},
     * {@link MaterialCatalog#holdupWeights} and {@link MaterialCatalog#saturableHydrogen}.
     */
    public record Content(Map<String, Double> values, boolean estimated, String source, String revision, double holdupWeight, double saturableHydrogen) {
        public Content {
            values = Map.copyOf(values); Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(holdupWeight > 0) || Double.isInfinite(holdupWeight)) throw new IllegalArgumentException("holdup_weight: must be finite and above 0");
            if (!(saturableHydrogen >= 0 && saturableHydrogen <= 1)) throw new IllegalArgumentException("saturable_hydrogen: must lie in [0, 1] kg per kg");
        }
        /** A content with no saturable hydrogen. */
        public Content(Map<String, Double> values, boolean estimated, String source, String revision, double holdupWeight) { this(values, estimated, source, revision, holdupWeight, 0); }
        /** A content without a holdup weight: 1. */
        public Content(Map<String, Double> values, boolean estimated, String source, String revision) { this(values, estimated, source, revision, 1); }
    }
    /**
     * A dataset's or water model's lower heating value, its optional {@code combustion} sub-record (batch
     * 2026-11-09-furnace-fuel-power, owner decision F2): J/mol of the ideal gas at 298.15 K burnt to CO2, H2O (gas), SO2
     * and N2, prebuilt from the record's {@link Thermochemistry} by {@code tools/heating-values}; 0 for a record that gives
     * no heat. A fired heater's burners read it ({@link #heatingValues}). It enters no saved state (the burners' fired heat
     * is engine state, rebuilt at every commit), so like {@link Thermochemistry} it is in no identity: an edit changes the
     * next commit's firing, never a world's contents, a column result or a neural model. Its own revision.
     */
    public record Combustion(double lowerHeatingValue, boolean estimated, String source, String revision) {
        public Combustion {
            Objects.requireNonNull(source); Objects.requireNonNull(revision);
            if (!(lowerHeatingValue >= 0) || !Double.isFinite(lowerHeatingValue)) throw new IllegalArgumentException("lower_heating_value_j_per_mol: must be finite and not negative");
        }
    }
    /**
     * The free-water model of a package. {@code ice} is its ice below the melting line (WP4 of batch
     * 2026-09-24-coolprop-low-temperature), null for a record without one (a frozen fixture): the fluid network needs it.
     * {@code datumVaporizationEnthalpy} (J/mol) is the latent heat of saturated water at 298.15 K that places liquid water
     * below the steam (the water datum, {@code V3WaterProperties.liquidEnthalpyOffset}); NaN for a record that declares
     * none, which keeps the Watson latent heat there.
     */
    public record Water(String revision, double molarMass, double triplePoint, double criticalTemperature,
            double criticalPressure, double maximumTemperature, double boilingTemperature,
            double vaporizationEnthalpy, double watsonExponent, List<Double> saturation, List<Double> shomate, Ice ice,
            double datumVaporizationEnthalpy) {
        public Water { saturation = List.copyOf(saturation); shomate = List.copyOf(shomate); }
        /**
         * The water's ice: its crystal record (a usable {@link CrystalReference} of water anchored at the water's triple
         * point) and the coefficients and exponents of its sublimation pressure, IAPWS R14-08 equation 6
         * ({@code ln(p_sub/p_t) = (T_t/T) sum a_i (T/T_t)^b_i}, at the record's triple point).
         */
        public record Ice(String crystal, List<Double> coefficients, List<Double> exponents) {
            public Ice { Objects.requireNonNull(crystal); coefficients = List.copyOf(coefficients); exponents = List.copyOf(exponents); }
        }
    }
    public record Assay(String id, String basis, List<String> components, List<Double> amounts,
            double volumeScale, double amountTotal) {
        public Assay { components = List.copyOf(components); amounts = List.copyOf(amounts); }
    }
    /**
     * {@code spine} lists the reference-spine record of each component in component order, or is empty for a package
     * without one; {@code crystals} lists the crystal records the package admits.
     *
     * <p>{@code groupContributions} is {@code null} unless the package's interactions record carries a {@code rule}
     * (E-PPR78, P3): it then holds the temperature-dependent pairs resolved from the group matrix and the spines'
     * group counts ({@link GroupContributionInteractions}). For such a pair the constant {@code interactions} entry is
     * 0.0 and is not the pair's kij: a consumer takes kij(T) from {@code groupContributions} for every pair it lists
     * and the constant matrix for the others.</p>
     *
     * <p>Identity (owner decisions of 2026-10-26: nothing is hashed, and every record declares its own revision): data
     * are identified by declared revisions, never by a hash of their content. {@code revision} is the package record's
     * own, for its own fields (its method, its compounds and their datasets, crystals, evidence). A package is a property
     * method and a compound list (batch 2026-11-04-refinery-compounds): its column range is the intersection of its
     * datasets' ranges at the method's pressures, its fluid envelope the hull of their data ranges, its aliases the
     * catalog's for its compounds, its assays every assay whose non-zero compounds it holds. {@code scientificRevision}, the
     * column's identity, is composed at load from the declared revision of every record the package uses for its phase
     * physics, in a fixed order: its method by its physics fields (model, ideal-gas source, missing-pair policy, column
     * pressure range and the liquid-mixture correction's own revision; never the method record's revision, owner decision
     * D7 of 2026-11-04, so a pair library added to the method for other compounds moves nothing), each compound's dataset in the package's order, the pair libraries that give a
     * pair among its compounds (and the group matrix of a rule that resolves one), and the water model. The package record is
     * no part of it (option B of the varying-components review, 2026-11-04): it names the method and the compounds, which
     * the identity lists themselves, so a package record edit alone, or a compound added to the package, moves no identity of
     * a view that does not hold the new compound. An edit bumps the revision of the record it changes, and the identity of
     * every package that uses that record moves with it. What only the fluid network reads is identified apart: the
     * viscosities, each by its own revision, the water's ice and the fluid reference data in
     * {@link MaterialCatalog#fluidRevision}, and the spine and crystal records (the column refuses such packages) record by
     * record in {@link MaterialCatalog#spineRevision}. Assays are compositions, not physics: no identity carries them, and
     * neither do a dataset's freezing, thermochemistry, flammability and hazard sub-records ({@link Freezing}, {@link Thermochemistry},
     * {@link Flammability}, {@link Hazard}, {@link Corrosion}), which no phase model reads, nor its {@code group_counts} ({@link GroupCounts}) and
     * {@code henry_in_water} ({@link HenryConstant}), data for the derived pairs, nor the group tables until a package's rule
     * resolves a pair from one.</p>
     */
    public record Package(String id, String revision, String model, List<String> components,
            List<Property> properties, List<List<Double>> interactions, List<NrtlPair> nrtlPairs,
            Map<String, String> aliases, Map<String, Assay> assays, Water water,
            double minimumTemperature, double maximumTemperature, double minimumPressure,
            double maximumPressure, List<String> evidence, List<String> spine, List<String> crystals,
            GroupContributionInteractions groupContributions, String scientificRevision) {
        public Package {
            components = List.copyOf(components); properties = List.copyOf(properties);
            interactions = interactions.stream().map(List::copyOf).toList(); nrtlPairs = List.copyOf(nrtlPairs);
            aliases = Map.copyOf(aliases); assays = Map.copyOf(assays); evidence = List.copyOf(evidence);
            spine = List.copyOf(spine); crystals = List.copyOf(crystals); Objects.requireNonNull(scientificRevision);
        }
        public String canonicalId(String id) { return aliases.getOrDefault(id, id); }
    }
    /**
     * The longest identity, {@link Package#scientificRevision} or {@link #fluidRevision}: the column's result payloads, the
     * neural models and the fluid saves carry them. A catalog whose identity would be longer is refused at load.
     *
     * <p>The bound follows the fluid checkpoint's {@code PropertyRevision}, an NBT string of at most 65,535 UTF-8 bytes that
     * carries the network model's thermodynamic revision ({@code FluidThermodynamics.thermodynamicRevision}), about 3.0 times
     * the fluid identity: on {@code icheme:refinery} (46 compounds) a fluid identity of 10,086 characters gives a thermodynamic
     * revision of 30,244. 21,000 keeps that under the NBT limit and admits a network package of about 95 compounds at about
     * 220 characters each (16,384 before batch 2026-11-15-supercritical-fluids, S3, about 74 compounds once the critical
     * volumes joined the identity).</p>
     */
    public static final int MAX_IDENTITY = 21000;
    /** The records packages are built from, kept so a view is built by the loader's own code ({@link #build}). */
    private final Records records;
    /** How each package of this catalog was built; absent for a lens ({@link #inferenceView}), which no view restricts. */
    private final Map<String, Definition> definitions;
    /**
     * Whether package {@code packageId} is a lens of one inference ({@link #inferenceView}): its pairs are its own
     * matrix, the trained values, with no pair libraries for {@link DerivedPairs} to read.
     */
    public boolean lens(String packageId){requirePackage(packageId);return !definitions.containsKey(packageId);}
    private final SolidMaterialCatalog solids;
    public SolidMaterialCatalog solids(){return solids;}
    /**
     * The tag axis (kind {@code solutes}, batch 2026-11-16-solute-reaction-system): every {@link TagKind} sorted by id. A
     * tag's index is its position here. The order is state, never saved: saved data key a tag by its id, so a tag added
     * by a datapack moves the indices and nothing else. No identity names a tag.
     */
    private final List<TagKind> tags;
    private final Map<String, Integer> tagIndex;
    /** The tag axis: every tag record sorted by id ({@link #tags}). */
    public List<TagKind> tags(){return tags;}
    /** A tag's index on the tag axis, -1 when the catalog has no tag {@code id}. */
    public int tagIndex(String id){Integer t=tagIndex.get(id);return t==null?-1:t;}
    /** The tag record {@code id}, empty when the catalog has none. */
    public Optional<TagKind> tag(String id){int t=tagIndex(id);return t<0?Optional.empty():Optional.of(tags.get(t));}
    /**
     * The transformation records (kind {@code reactions}, batch 2026-11-16-solute-reaction-system, WP4a): every
     * {@link Reaction} sorted by id, each checked against the tag axis. In no identity.
     */
    private final List<Reaction> reactions;
    /** Every transformation record, sorted by id ({@link #reactions}). */
    public List<Reaction> reactions(){return reactions;}
    /** The records of a {@link Reaction.Catalytic} law, in {@link #reactions}' order. */
    public List<Reaction> catalyticReactions(){return reactions.stream().filter(r->r.law() instanceof Reaction.Catalytic).toList();}
    /** The reactions a catalyst bed runs, in {@link #reactions}' order: the {@link #catalyticReactions} and the oil's thermal cracking. */
    public List<Reaction> bedReactions(){return reactions.stream().filter(r->r.sites().contains(Reaction.Site.CATALYST_BED)).toList();}
    /** The speciation records ({@link Reaction.Ionisation}, WP4b-1), sorted by id. */
    public List<Reaction> ionisations(){return reactions.stream().filter(r->r.law() instanceof Reaction.Ionisation).toList();}
    /** The salts' equilibrium records ({@link Reaction.Equilibrium}, WP4d-1), sorted by id. */
    public List<Reaction> equilibria(){return reactions.stream().filter(r->r.law() instanceof Reaction.Equilibrium).toList();}
    /** The transformation record {@code id}, empty when the catalog has none. */
    public Optional<Reaction> reaction(String id){for(var r:reactions)if(r.id().equals(id))return Optional.of(r);return Optional.empty();}
    /** Solid fuel records (kind {@code fuels}, batch 2026-11-09-batch-distiller): a firebox item's heat. */
    private final SolidFuelCatalog fuels;
    public SolidFuelCatalog fuels(){return fuels;}
    /** Catalyst supports, phases and designs, read apart by their own catalog. */
    private final com.wormzjl.icheme.science.catalyst.CatalystCatalog catalysts;
    public com.wormzjl.icheme.science.catalyst.CatalystCatalog catalysts(){return catalysts;}
    /** Adsorbents and adsorption processes, read apart by their own catalog. */
    private final com.wormzjl.icheme.science.adsorption.AdsorbentCatalog adsorbents;
    public com.wormzjl.icheme.science.adsorption.AdsorbentCatalog adsorbents(){return adsorbents;}
    private final FluidData fluidData;
    private final Map<String, MaterialName> names;
    private final Map<String, Package> packages;
    private final Map<String, String> resources;
    private final Map<String, Map<ViscosityCorrelation.Phase, ViscosityCorrelation>> viscosities;
    private final Map<String, String> waterModels;
    private final Map<String, LiquidMixtureCorrection> liquidMixtures;
    private final MaterialPresets presets;
    private final Map<String, FluidAppearance> assayAppearances;
    private final Map<String, FluidAppearance> componentAppearances;
    /** Fluid-network validity by property record id and by package id; see {@link Validity}. */
    private final Map<String, Validity> propertyValidity, packageValidity;
    /** Reference-spine and crystal records by record id (kinds {@code spine} and {@code crystals}). */
    private final Map<String, ReferenceSpine> spines;
    private final Map<String, CrystalReference> crystals;
    /** Heating values by record ({@code properties/<id>}, {@code water/<id>}); see {@link Combustion}. */
    private final Map<String, Combustion> combustion;
    /** Each dataset's and water model's formula, from its {@code thermochemistry} sub-record (C, H, N, O, S atoms per molecule), by its record key. */
    private final Map<String, Map<String, Double>> formulas;
    /** Each record's formation enthalpy at 298.15 K, J/mol, from its {@code thermochemistry}, keyed as {@link #formulas} is. */
    private final Map<String, Double> formations;
    /** Each dataset's {@link Flammability} and {@link Hazard} by record key ({@code properties/<id>}): what a release puts in the air. */
    private final Map<String, Flammability> flammability;
    private final Map<String, Hazard> hazards;
    /** Each dataset's {@link Corrosion} by record key ({@code properties/<id>}). */
    private final Map<String, Corrosion> corrosion;
    /** Each dataset's {@link Content} by record key ({@code properties/<id>}). */
    private final Map<String, Content> contents;
    /**
     * Each species' ideal-gas thermochemistry to flame temperatures (CK-0 of batch 2026-11-16-solute-reaction-system) by
     * component id: a dataset's {@code ideal_gas_thermochemistry} under its component, the water model's under {@code Water},
     * graphite's ({@code carbon_thermochemistry} on {@code solids/coke.json}) under the solid's id; each with its record's
     * formation enthalpy (0 for graphite, the reference state of carbon).
     */
    private final Map<String, IdealGasThermo> idealGas;
    /** Species {@code id}'s ideal-gas thermochemistry (a component id, {@code Water}, or a solid's id), empty when no record carries one. */
    public Optional<IdealGasThermo> idealGasThermo(String id){return Optional.ofNullable(idealGas.get(id));}
    /** The formula (atoms per molecule, from its record's {@code thermochemistry}) of each gas with an {@link #idealGasThermo} (CK-1), by component id. */
    private final Map<String, Map<String, Double>> idealGasElements;
    /** Gas {@code id}'s formula, atoms per molecule; empty for a species without an ideal-gas thermochemistry or a solid. */
    public Optional<Map<String, Double>> idealGasElements(String id){return Optional.ofNullable(idealGasElements.get(id));}
    /** Each package's {@link AssayContent} by assay id, for the assays that carry a {@code content} block; built with the catalog. */
    private final Map<String, Map<String, AssayContent>> assayContents;
    /**
     * The group data of batch 2026-11-11-aqueous-solvents (data for the derived pairs, in no identity): each record's
     * {@code group_counts} by scheme and each gas's {@code henry_in_water}, by record key ({@code properties/<id>},
     * {@code water/<id>}), and the modified UNIFAC (Dortmund) tables by record id.
     */
    private final GroupData groupData;
    /** See {@link #groupData}. */
    private record GroupData(Map<String, Map<String, GroupCounts>> counts, Map<String, HenryConstant> henry, Map<String, ModifiedUnifac> tables,
            Map<String, Homomorph> homomorphs) {
        GroupData {
            var copy = new HashMap<String, Map<String, GroupCounts>>(); counts.forEach((k, v) -> copy.put(k, Map.copyOf(v)));
            counts = Map.copyOf(copy); henry = Map.copyOf(henry); tables = Map.copyOf(tables); homomorphs = Map.copyOf(homomorphs);
        }
    }
    /** The pairs derived for compound lists of this catalog ({@link DerivedPairs}), kept for its life and shared by its views. */
    private final DerivedPairs.Cache derivedPairs;
    private MaterialCatalog(Map<String, MaterialName> names, Map<String, Package> packages, Map<String, String> resources,
            Map<String, Map<ViscosityCorrelation.Phase, ViscosityCorrelation>> viscosities, Map<String, String> waterModels,
            Map<String, FluidAppearance> assayAppearances, Map<String, FluidAppearance> componentAppearances, Map<String, LiquidMixtureCorrection> liquidMixtures, MaterialPresets presets, FluidData fluidData,
            Map<String, Validity> propertyValidity, Map<String, Validity> packageValidity,
            Map<String, ReferenceSpine> spines, Map<String, CrystalReference> crystals, Map<String, Combustion> combustion, Map<String, Map<String, Double>> formulas,
            Map<String, Flammability> flammability, Map<String, Hazard> hazards, Map<String, Corrosion> corrosion, Map<String, Content> contents, SolidMaterialCatalog solids,
            List<TagKind> tags, List<Reaction> reactions, SolidFuelCatalog fuels, Records records, Map<String, Definition> definitions, GroupData groupData, DerivedPairs.Cache derivedPairs,
            Map<String, IdealGasThermo> idealGas, Map<String, Map<String, Double>> idealGasElements, com.wormzjl.icheme.science.catalyst.CatalystCatalog catalysts,
            com.wormzjl.icheme.science.adsorption.AdsorbentCatalog adsorbents, Map<String, Double> formations) {
        this.catalysts = Objects.requireNonNull(catalysts); this.adsorbents = Objects.requireNonNull(adsorbents);
        this.formations = Map.copyOf(formations);
        this.idealGas = Map.copyOf(idealGas); this.idealGasElements = Map.copyOf(idealGasElements);
        this.flammability = Map.copyOf(flammability); this.hazards = Map.copyOf(hazards); this.corrosion = Map.copyOf(corrosion); this.contents = Map.copyOf(contents);
        this.groupData = Objects.requireNonNull(groupData);
        this.derivedPairs = Objects.requireNonNull(derivedPairs);
        this.propertyValidity = Map.copyOf(propertyValidity); this.packageValidity = Map.copyOf(packageValidity);
        this.spines = Map.copyOf(spines); this.crystals = Map.copyOf(crystals); this.combustion = Map.copyOf(combustion); this.formulas = Map.copyOf(formulas);
        this.records=Objects.requireNonNull(records); this.definitions=Map.copyOf(definitions);
        this.solids=Objects.requireNonNull(solids);
        this.tags=List.copyOf(tags);this.reactions=List.copyOf(reactions);
        var tagIndex=new HashMap<String,Integer>();for(int t=0;t<this.tags.size();t++)tagIndex.put(this.tags.get(t).id(),t);this.tagIndex=Map.copyOf(tagIndex);
        this.fuels=Objects.requireNonNull(fuels);
        // A solid population names its record by id (owner decision D23: crystals are solids), a crystal or a custom solid:
        // the two kinds never share an id.
        for(String id:this.crystals.keySet())if(solids.materials().containsKey(id))throw new IllegalArgumentException("crystals: "+id+" is also a solid material record; a solid id names one record");
        this.fluidData=Objects.requireNonNull(fluidData);
        this.liquidMixtures = Map.copyOf(liquidMixtures);
        this.presets=Objects.requireNonNull(presets);
        this.names = Map.copyOf(names); this.packages = Map.copyOf(packages); this.resources = Map.copyOf(resources);
        this.viscosities = Map.copyOf(viscosities); this.waterModels = Map.copyOf(waterModels);
        this.assayAppearances = Map.copyOf(assayAppearances);
        this.componentAppearances = Map.copyOf(componentAppearances);
        this.assayContents = assayContents();
    }
    /** This catalog with its packages, liquid-mixture corrections and definitions replaced; a view, never published. */
    private MaterialCatalog derived(Map<String, Package> packages, Map<String, LiquidMixtureCorrection> liquidMixtures, Map<String, Definition> definitions) {
        return new MaterialCatalog(names,packages,resources,viscosities,waterModels,assayAppearances,componentAppearances,liquidMixtures,presets,
                fluidData,propertyValidity,packageValidity,spines,crystals,combustion,formulas,flammability,hazards,corrosion,contents,solids,tags,reactions,fuels,records,definitions,groupData,derivedPairs,idealGas,idealGasElements,catalysts,adsorbents,formations);
    }
    public Package requirePackage(String id) {
        Package p = packages.get(id);
        if (p == null) throw new IllegalArgumentException("Unknown material package: " + id);
        return p;
    }
    public MaterialName name(String id) { MaterialName n=names.get(id); return n==null?MaterialName.chemical(id):n; }
    public Map<String, Package> packages() { return packages; }
    /** Crystal records by id. */
    public Map<String, CrystalReference> crystals() { return crystals; }
    /** The reference spine of a component in a package that declares one. */
    public ReferenceSpine requireSpine(String packageId, String componentId) {
        var p=requirePackage(packageId);
        if(p.spine().isEmpty())throw new IllegalArgumentException("Package declares no reference spine: "+packageId);
        int i=p.components().indexOf(p.canonicalId(componentId));
        if(i<0)throw new IllegalArgumentException("Component outside package: "+componentId);
        return spines.get(p.spine().get(i));
    }
    public FluidData fluidData(){return fluidData;}
    /** A component's Tr = 0.8 volume anchor in a package: its property record's {@code volume_translation}, if any (P3). */
    public Optional<VolumeTranslation> volumeTranslation(String packageId,String componentId) {
        var p=requirePackage(packageId);int i=p.components().indexOf(p.canonicalId(componentId));
        if(i<0)throw new IllegalArgumentException("Component outside package: "+componentId);
        return Optional.ofNullable(p.properties().get(i).volumeTranslation());
    }
    /**
     * The fluid network's identity of a package's data: its {@link Package#scientificRevision}, then what only the fluid
     * network reads, each by its declared revision: the viscosities of the property records and of the water model
     * ({@code id/phase@revision}, in component order, then the water), the water's ice crystal record and the fluid
     * reference records that hold an entry for one of its compounds or the water (the liquid volume references and the
     * dissolved-solute viscosities), as the pair libraries enter the column's, and the critical-volume sub-records of
     * the property records ({@code id@revision}, in component order; the segment only where a record has one). The
     * column's identity leaves them out, so a viscosity-only edit keeps the column's results and neural models. Nothing is
     * hashed: a changed identity is a changed property basis (a world restates its contents once).
     */
    public String fluidRevision(String packageId) {
        return fluidIdentity(requirePackage(packageId),waterModels.get(packageId),viscosities,crystals,fluidData);
    }
    private static String fluidIdentity(Package p,String waterId,Map<String,Map<ViscosityCorrelation.Phase,ViscosityCorrelation>> viscosities,
            Map<String,CrystalReference> crystals,FluidData fluidData) {
        var transport=new ArrayList<String>();
        for(var property:p.properties())viscosityRevisions(transport,property.id(),viscosities.getOrDefault("properties/"+property.id(),Map.of()));
        viscosityRevisions(transport,waterId,viscosities.getOrDefault("water/"+waterId,Map.of()));
        var criticalVolumes=new ArrayList<String>();
        for(var property:p.properties())if(property.criticalVolume()!=null)criticalVolumes.add(property.id()+"@"+property.criticalVolume().revision());
        var ice=p.water().ice();
        var held=new HashSet<>(p.components());held.add("Water");
        return p.scientificRevision()+";viscosity="+String.join(",",transport)
                +(criticalVolumes.isEmpty()?"":";critical-volume="+String.join(",",criticalVolumes))
                +(ice==null?"":";ice="+ice.crystal()+"@"+crystals.get(ice.crystal()).revision())+";fluid-data="+fluidData.revision(held);
    }
    /** A record's viscosities, {@code id/liquid@revision} and {@code id/vapor@revision} for the phases it has. */
    private static void viscosityRevisions(List<String> parts,String id,Map<ViscosityCorrelation.Phase,ViscosityCorrelation> viscosities) {
        for(var phase:ViscosityCorrelation.Phase.values()) {
            var viscosity=viscosities.get(phase);
            if(viscosity!=null)parts.add(id+"/"+phase.name().toLowerCase(Locale.ROOT)+"@"+viscosity.revision());
        }
    }
    /**
     * The identity of a package's spine and crystal data: each record's id and declared revision, spines in component
     * order, then crystals; empty for a package without either (and for a projected inference view).
     */
    public String spineRevision(String packageId) {
        var p=requirePackage(packageId);
        if(p.spine().isEmpty()&&p.crystals().isEmpty())return "";
        var parts=new ArrayList<String>();
        for(String id:p.spine())parts.add(id+"@"+spines.get(id).revision());
        for(String id:p.crystals())parts.add(id+"@"+crystals.get(id).revision());
        return "spine:"+String.join(",",parts);
    }
    /** The fluid network's envelope for a package: its {@code fluid_domain}, absent for a package the network cannot be built on. */
    public Optional<Validity> fluidValidity(String packageId) {
        requirePackage(packageId);return Optional.ofNullable(packageValidity.get(packageId));
    }
    /** A component's own fluid-network data range in a package: its property record's {@code fluid_domain}, if it declares one. */
    public Optional<Validity> fluidValidity(String packageId,String componentId) {
        var p=requirePackage(packageId);int i=p.components().indexOf(p.canonicalId(componentId));
        if(i<0)throw new IllegalArgumentException("Component outside package: "+componentId);
        return Optional.ofNullable(propertyValidity.get(p.properties().get(i).id()));
    }
    public MaterialPresets presets(){return presets;}
    public LiquidMixtureCorrection liquidMixture(String packageId) { requirePackage(packageId); return liquidMixtures.get(packageId); }
    /**
     * The particle factor on package {@code packageId}'s oil liquids (its method's {@code liquid_particles}, batch
     * 2026-11-16-solute-reaction-system, WP5v), or null where its method has none or the package is a lens.
     */
    public LiquidParticles liquidParticles(String packageId) { requirePackage(packageId); var d=definitions.get(packageId); return d==null?null:d.method().particles(); }
    /** Immutable source strings for tooling and isolated override tests. */
    public Map<String, String> resources() { return resources; }

    /** Liquid visual settings for a component, including package aliases and the water model. */
    public FluidAppearance componentAppearance(String packageId, String componentId) {
        Package p = requirePackage(packageId);
        String id = p.canonicalId(Objects.requireNonNull(componentId, "componentId"));
        if (!p.components().contains(id) && !id.equals("Water"))
            throw new IllegalArgumentException("Component is outside package: " + componentId);
        return Objects.requireNonNull(componentAppearances.get(id), "No appearance for component " + id);
    }

    /** Whole-feed liquid visual settings; no component-color mixing rule is implied. */
    public FluidAppearance assayAppearance(String packageId, String assayId) {
        if (!requirePackage(packageId).assays().containsKey(assayId))
            throw new IllegalArgumentException("Assay is outside package: " + assayId);
        // An assay is one composition by compound, the same on every package that holds it, so its appearance is too.
        return Objects.requireNonNull(assayAppearances.get(assayId), "No appearance for assay " + assayId);
    }

    /** Selected pure-component viscosity data, absent when that phase has no dataset. No mixing rule is implied. */
    public Optional<ViscosityCorrelation> viscosity(String packageId, String componentId, ViscosityCorrelation.Phase phase) {
        Objects.requireNonNull(phase, "phase");
        Package p = requirePackage(packageId);
        String id = p.canonicalId(Objects.requireNonNull(componentId, "componentId"));
        int index = p.components().indexOf(id);
        String key;
        if (index >= 0) key = "properties/" + p.properties().get(index).id();
        else if (id.equals("Water")) key = "water/" + waterModels.get(packageId);
        else throw new IllegalArgumentException("Component is outside package: " + componentId);
        var found = viscosities.getOrDefault(key, Map.of()).get(phase);
        // W3b: Water in a package's cubic keeps its water model's viscosity where its cubic record carries none.
        if (found == null && index >= 0 && id.equals("Water")) found = viscosities.getOrDefault("water/" + waterModels.get(packageId), Map.of()).get(phase);
        return Optional.ofNullable(found);
    }

    private static JsonObject propertyScience(Property property) {
        // The critical volume is the fluid network's alone (its own revision in the fluid identity): the column's physics
        // content leaves it out, as it leaves out the record id.
        var json=new Gson().toJsonTree(property).getAsJsonObject();json.remove("id");json.remove("criticalVolume");return json;
    }
    /**
     * {@link #physicsContent(Package, List)} of package {@code packageId}: what tests compare packages by across catalogs.
     */
    String physicsContent(String packageId,List<String> axis) { return physicsContent(requirePackage(packageId),axis); }
    /**
     * The numbers package {@code p} holds on {@code axis}, as canonical JSON: the model, the axis's property constants,
     * interactions and NRTL pairs, the water model's numbers and any group-contribution pairs. Assays, names, transport,
     * record ids, declared revisions and the column's admission bounds are left out. Two packages have the same physics on
     * an axis when their contents are equal; the content is compared directly, never hashed (owner decision 2026-10-26).
     */
    static String physicsContent(Package p,List<String> axis) {
        new MaterialAxis(axis);
        var indices=axis.stream().map(id->{int i=p.components().indexOf(id);if(i<0)throw new IllegalArgumentException("Component outside package: "+id);return i;}).toList();
        var properties=indices.stream().map(i->propertyScience(p.properties().get(i))).toList();
        var matrix=indices.stream().map(i->indices.stream().map(j->p.interactions().get(i).get(j)).toList()).toList();
        var nrtl=p.nrtlPairs().stream().filter(pair->axis.contains(pair.first())&&axis.contains(pair.second()))
                .sorted(Comparator.comparing(NrtlPair::first).thenComparing(NrtlPair::second)).toList();
        // The ice is left out with the revision: the column never reaches the water's melting line.
        var water=new Gson().toJsonTree(p.water()).getAsJsonObject();water.remove("revision");water.remove("ice");
        var content=new ArrayList<Object>(List.of(p.model(),axis,properties,matrix,nrtl,water));
        if(p.groupContributions()!=null)content.add(p.groupContributions().science(p.components(),axis));
        return new Gson().toJson(content);
    }

    /**
     * This catalog with package {@code packageId} replaced by its view on the compounds {@code ids} (batch
     * 2026-11-04-refinery-compounds, V1): the package's compounds of {@code ids}, in the package's order, built from the
     * package's own records by the loader's code ({@link #build}). It has the same method, datasets, water model and
     * liquid-mixture correction; pairs among its compounds only; the spines and crystals of its compounds; the assays
     * whose non-zero compounds it holds. It keeps the package's column range and fluid envelope, so no state is judged
     * differently. Its identity names only its compounds' records and the pair libraries that give a pair among them.
     * Every mixing sum of the model runs over the compounds present, so a state that holds none of the other compounds has
     * the same numbers on the view as on the package. The view of every compound is the package itself.
     */
    public MaterialCatalog restrict(String packageId,List<String> ids) {
        var parent=requirePackage(packageId);var definition=definitions.get(packageId);
        if(definition==null)throw new IllegalArgumentException("Package "+packageId+" is a lens of one inference; it has no view");
        var subset=new HashSet<>(ids);
        if(subset.isEmpty()||subset.size()!=ids.size())throw new IllegalArgumentException("restrict: expected distinct compounds, got "+ids);
        for(String id:ids)if(!parent.components().contains(id))throw new IllegalArgumentException("restrict: "+id+" is outside package "+packageId);
        if(subset.size()==parent.components().size())return this;
        var view=new Definition(definition.id(),definition.revision(),definition.head(),definition.method(),
                definition.entries().stream().filter(e->subset.contains(e.component())).toList(),
                definition.crystals().stream().filter(c->subset.contains(records.crystals().get(c).component())).toList(),definition.evidence());
        var built=build(records,view,parent,records.assays());
        var packs=new HashMap<>(packages);packs.put(packageId,built.pack());
        var mixtures=new HashMap<>(liquidMixtures);mixtures.put(packageId,built.liquidMixture());
        var defs=new HashMap<>(definitions);defs.put(packageId,view);
        return derived(packs,mixtures,defs);
    }

    /** The cubic water record a network model adds to a package that does not name Water ({@link #withWater}). */
    public static final String CUBIC_WATER = "icheme:cubic_water";
    /**
     * This catalog with package {@code packageId} given water as a compound of its cubic, the way the fluid network's
     * phase model reads it (W3b of batch 2026-11-11-aqueous-solvents): the package's own compounds, then Water on
     * {@link #CUBIC_WATER}, and its water model's ice among its crystals, built by the loader's code ({@link #build}) as
     * if the package named them, with its column range. Water reaches every network model this way; no package record
     * names it, so the column, the presets and the package's own identity are unchanged. The package itself where it names
     * Water already, where it is a lens, where the record is absent, or where its method takes its ideal gas from
     * reference spines (one ideal-gas source per species, D6: no water spine exists, so such a package stays dry).
     */
    public MaterialCatalog withWater(String packageId) {
        var parent=requirePackage(packageId);var definition=definitions.get(packageId);
        if(parent.components().contains("Water")||definition==null||definition.method().spine()||!records.properties().containsKey(CUBIC_WATER))return this;
        var entries=new ArrayList<>(definition.entries());entries.add(new Entry("Water",CUBIC_WATER,null));
        var crystals=new ArrayList<>(definition.crystals());
        var ice=parent.water().ice();
        if(ice!=null&&!crystals.contains(ice.crystal()))crystals.add(ice.crystal());
        var wet=new Definition(definition.id(),definition.revision(),definition.head(),definition.method(),entries,crystals,definition.evidence());
        var built=build(records,wet,parent,records.assays());
        var packs=new HashMap<>(packages);packs.put(packageId,built.pack());
        var mixtures=new HashMap<>(liquidMixtures);mixtures.put(packageId,built.liquidMixture());
        var defs=new HashMap<>(definitions);defs.put(packageId,wet);
        return derived(packs,mixtures,defs);
    }

    /**
     * The lens a model trained on {@code reference} reads a request on package {@code packageId} through (plan section
     * 3.3 of batch 2026-11-04-refinery-compounds; by value since O7 of batch 2026-11-04-open-thermo-data, owner decision
     * E8): this catalog with {@code packageId} replaced by a PR78 package on the reference's compound list. The compounds of
     * {@code active} (the request's non-zero feed) take the request's records; each other compound the request package's
     * record when the package holds it, else the catalog's default record of the compound. A pair takes the request's value
     * when both its compounds are active, else the trained value. It keeps the request's column range, water, evidence and
     * identity: it is a lens for one inference, never published. Empty when the request's values on {@code active} differ
     * from the trained ones beyond the tolerances ({@link TrainedPhysics#matches}, on the request's view {@link #restrict}),
     * when that view resolves a pair by a group-contribution rule (the lens carries constant pairs only), or when a compound
     * of the model has no record with PR78 constants and an ideal-gas fit. No record id, revision or package id takes part.
     * A request whose view on {@code active} admits a crystal is refused (P6): it is never projected fluid-only.
     */
    public Optional<MaterialCatalog> inferenceView(String packageId,List<String> active,TrainedPhysics reference) {
        var source=requirePackage(packageId);var axis=reference.components();
        if(!axis.containsAll(active)||!source.components().containsAll(active))
            throw new IllegalArgumentException("Inference compounds outside the request package or the model: "+active);
        var request=restrict(packageId,active).requirePackage(packageId);
        if(!request.crystals().isEmpty())throw new CrystalPhasesUnavailable(packageId,request.crystals(),"a neural inference projection");
        // The lens carries constant pairs only.
        if(!request.model().equals(reference.model())||request.groupContributions()!=null&&!request.groupContributions().pairs().isEmpty())
            return Optional.empty();
        if(!reference.matches(request,active))return Optional.empty();
        var properties=new ArrayList<Property>();var interactions=new ArrayList<List<Double>>();
        for(int a=0;a<axis.size();a++) {
            int i=source.components().indexOf(axis.get(a));
            String fallback=i>=0?null:records.defaults().get(axis.get(a));
            var property=i>=0?source.properties().get(i):fallback==null?null:records.properties().get(fallback);
            if(property==null||property.pr()==null||property.cp().size()!=6)return Optional.empty();
            properties.add(property);
            boolean fed=active.contains(axis.get(a));
            var row=new ArrayList<Double>();
            for(int b=0;b<axis.size();b++)
                row.add(fed&&active.contains(axis.get(b))?source.interactions().get(i).get(source.components().indexOf(axis.get(b)))
                        :a==b?0.0:reference.kij(axis.get(a),axis.get(b)));
            interactions.add(row);
        }
        var lens=new Package(source.id(),source.revision(),source.model(),axis,properties,
                interactions,List.of(),Map.of(),Map.of(),source.water(),source.minimumTemperature(),
                source.maximumTemperature(),source.minimumPressure(),source.maximumPressure(),source.evidence(),List.of(),List.of(),null,
                source.scientificRevision());
        var packs=new HashMap<>(packages);packs.put(packageId,lens);
        var defs=new HashMap<>(definitions);defs.remove(packageId);
        return Optional.of(derived(packs,liquidMixtures,defs));
    }

    /** Parse a complete winning resource set; never publishes partially validated data. */
    public static MaterialCatalog parse(Map<String, String> resources) {
        var groups = new HashMap<String, Map<String, JsonObject>>();
        var origins = new IdentityHashMap<JsonObject, String>();
        for (var entry : new TreeMap<>(resources).entrySet()) {
            try {
                JsonObject o = JsonParser.parseString(entry.getValue()).getAsJsonObject();
                if (number(o,"schema_version") != 1) throw new IllegalArgumentException("schema_version must be 1");
                String path = entry.getKey(); int start = path.indexOf("materials/");
                if (start < 0) throw new IllegalArgumentException("Expected materials resource path");
                String kind = path.substring(start + 10).split("/")[0];
                if (!Set.of("components","properties","interactions","methods","packages","assays","water","transport","presets","networks","solids","fuels","spine","crystals","group_interactions","solutes","reactions","catalyst_supports","catalyst_phases","catalyst_designs","adsorbents","adsorption_processes").contains(kind))
                    throw new IllegalArgumentException("Unknown record kind: " + kind + (kind.equals("bases") ? " (a package names its compounds and may extend another package)" : ""));
                String id = text(o, "id");
                if (!kind.equals("components") && !id.matches("[a-z][a-z0-9_.:-]{0,127}"))
                    throw new IllegalArgumentException("id: expected lowercase stable identifier");
                if (!id.matches("[A-Za-z][A-Za-z0-9_.:-]{0,127}")) throw new IllegalArgumentException("Invalid id");
                if (groups.computeIfAbsent(kind, unused -> new LinkedHashMap<>()).putIfAbsent(id,o) != null)
                    throw new IllegalArgumentException("Duplicate " + kind + " id: " + id);
                origins.put(o,path);
            } catch (RuntimeException e) { throw error(entry.getKey(), e); }
        }
        var names = new HashMap<String, MaterialName>();
        // A compound's default dataset (the property record a package takes unless it names another) and the old ids that
        // resolve to it, catalog-wide.
        var defaults = new HashMap<String, String>();
        var aliases = new HashMap<String, String>();
        var properties = new HashMap<String, Property>();
        var waters = new HashMap<String, Water>();
        var packages = new HashMap<String, Package>();
        var viscosities = new HashMap<String, Map<ViscosityCorrelation.Phase, ViscosityCorrelation>>();
        var waterModels = new HashMap<String, String>();
        var liquidMixtures = new HashMap<String, LiquidMixtureCorrection>();
        var assayAppearances = new HashMap<String, FluidAppearance>();
        var componentAppearances = new HashMap<String, FluidAppearance>();
        var propertyValidity = new HashMap<String, Validity>();
        var packageValidity = new HashMap<String, Validity>();
        var spines = new HashMap<String, ReferenceSpine>();
        var crystals = new HashMap<String, CrystalReference>();
        var combustion = new HashMap<String, Combustion>();
        var formulas = new HashMap<String, Map<String, Double>>();
        var formations = new HashMap<String, Double>();
        var flammability = new HashMap<String, Flammability>();
        var hazards = new HashMap<String, Hazard>();
        var corrosion = new HashMap<String, Corrosion>();
        var contents = new HashMap<String, Content>();
        var propertyRevisions = new HashMap<String, String>();
        var idealGas = new HashMap<String, IdealGasThermo>();
        var gasElements = new HashMap<String, Map<String, Double>>();
        // The solids first, then the tags: a particulate tag names the solid it becomes (plan 5.5). The tag axis is sorted by id.
        var solids = SolidMaterialCatalog.parse(resources);
        // Graphite's thermochemistry (CK-0): carbon's reference state, formation enthalpy 0.
        for (var o : group(groups,"solids").values()) checked(origins,o,() -> {
            if (o.has("carbon_thermochemistry")) putIdealGas(idealGas,text(o,"id"),IdealGasThermo.of(0,readIdealGasThermochemistry(object(o,"carbon_thermochemistry"),"carbon_thermochemistry")));
        });
        var tagsById = new TreeMap<String, TagKind>();
        for (var o : group(groups,"solutes").values()) checked(origins,o,() -> { var tag=readTag(o,solids); tagsById.put(tag.id(),tag); });
        // Each part tag against its parent, once every tag is read; a refusal points at the part.
        for (var o : group(groups,"solutes").values()) checked(origins,o,() -> checkPart(tagsById.get(text(o,"id")),tagsById));
        // The members of one sum group share its maximum (WP3b).
        var groupMaxima=new TreeMap<String,TagKind>();
        for (var tag : tagsById.values()) if (tag.sumGroup()!=null) {
            var first=groupMaxima.putIfAbsent(tag.sumGroup(),tag);
            if (first!=null&&first.sumMaximum()!=tag.sumMaximum())
                throw new IllegalArgumentException("solutes: sum group "+tag.sumGroup()+" has the maximum "+first.sumMaximum()+" on "+first.id()+" and "+tag.sumMaximum()+" on "+tag.id());
        }
        var tags = List.copyOf(tagsById.values());
        // The transformation records after the tags (WP4a): each names tags of the axis; a cycle among them is refused.
        var reactionsById = new TreeMap<String, Reaction>();
        // At most one record states the heat of a tag becoming its solid (D-r11).
        var heats = new TreeMap<String, String>();
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> {
            var r=readReaction(o,tagsById,solids);
            if (r.enthalpyJoulePerKg()!=0) {
                String made=r.makes().getFirst().tag(), other=heats.putIfAbsent(made,r.id());
                if (other!=null) throw new IllegalArgumentException("enthalpy: "+other+" already states the heat of "+made+" becoming its solid");
            }
            reactionsById.put(r.id(),r);
        });
        var reactions = List.copyOf(reactionsById.values());
        Reaction.order(reactions,tags.stream().map(TagKind::id).toList());
        for (var o : group(groups,"components").values()) checked(origins,o,() -> {
            JsonObject cut = o.has("cut") ? object(o,"cut") : null;
            String id=text(o,"id"), kind=text(o,"kind");
            componentAppearances.put(id, readAppearance(o));
            if (kind.equals("petroleum_fraction")) {
                if (cut == null || !cut.has("lower_kelvin") && !cut.has("upper_kelvin")) throw new IllegalArgumentException("cut boundaries required");
                text(cut,"derivation"); text(cut,"series");
            }
            names.put(id,new MaterialName(id,text(o,"translation_key"),text(o,"fallback"),kind,
                    cut != null && cut.has("lower_kelvin") ? number(cut,"lower_kelvin") : null,
                    cut != null && cut.has("upper_kelvin") ? number(cut,"upper_kelvin") : null,
                    cut != null && bool(cut,"estimated")));
            if (o.has("properties")) defaults.put(id,text(o,"properties"));
            if (o.has("aliases")) for (String alias : strings(o,"aliases")) {
                if (!alias.matches("[A-Za-z][A-Za-z0-9_.:-]{0,63}")) throw new IllegalArgumentException("aliases: invalid id "+alias);
                if (aliases.putIfAbsent(alias,id) != null) throw new IllegalArgumentException("aliases: "+alias+" names two components");
            }
            // Identifiers (CAS number, a database's index, a formula) are provenance: read as text, in no identity.
            if (o.has("identifiers")) {
                var identifiers=object(o,"identifiers");
                try { for (String key : identifiers.keySet()) text(identifiers,key); }
                catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("identifiers."+invalid.getMessage(),invalid); }
            }
        });
        for (var alias : aliases.entrySet()) if (names.containsKey(alias.getKey()))
            throw error(origins.get(group(groups,"components").get(alias.getValue())), new IllegalArgumentException("aliases: "+alias.getKey()+" is itself a component id"));
        // The speciation records' volatiles, once the components are known (WP4b-1); a refusal points at the record.
        var ionised=new HashMap<String,String>();
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkIonisation(reactionsById.get(text(o,"id")),names.keySet(),ionised));
        // The salts' equilibria against the speciation records (WP4d-1); a refusal points at the record.
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkEquilibrium(reactionsById.get(text(o,"id")),reactions));
        // The compounds' accounts (WPK-2) against the components and the other accounts; a refusal points at the record.
        var accounted=new HashMap<String,String>();
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkAccount(reactionsById.get(text(o,"id")),names.keySet(),reactions,accounted));
        // The cracking law's compounds (T1) against the components; a refusal points at the record.
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkCracking(reactionsById.get(text(o,"id")),names.keySet()));
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkDegradation(reactionsById.get(text(o,"id")),names.keySet()));
        // The catalyst records, read by their own catalog; then the catalytic laws' compounds and reference catalysts.
        var catalysts=com.wormzjl.icheme.science.catalyst.CatalystCatalog.parse(resources);
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkCatalytic(reactionsById.get(text(o,"id")),names.keySet(),tagsById,catalysts.designs().keySet()));
        // The adsorbents and their processes, read by their own catalog; then their gases against the components.
        var adsorbents=com.wormzjl.icheme.science.adsorption.AdsorbentCatalog.parse(resources);
        adsorbents.checkComponents(names.keySet());
        for (var o : group(groups,"spine").values()) checked(origins,o,() -> {
            var spine=ReferenceSpine.read(o); require(names,spine.component(),"component"); spines.put(spine.id(),spine);
        });
        for (var o : group(groups,"crystals").values()) checked(origins,o,() -> {
            var crystal=CrystalReference.read(o); require(names,crystal.component(),"component"); crystals.put(crystal.id(),crystal);
        });
        var matrices = new HashMap<String, GroupInteractionMatrix>();
        // A group_interactions record is a kij(T) matrix (E-PPR78) or, by its scheme, an activity table (modified UNIFAC).
        var activityTables = new HashMap<String, ModifiedUnifac>();
        for (var o : group(groups,"group_interactions").values()) checked(origins,o,() -> {
            if (o.has("scheme") && ModifiedUnifac.SCHEME.equals(o.get("scheme").isJsonPrimitive() ? o.get("scheme").getAsString() : null)) {
                var table=ModifiedUnifac.read(o); activityTables.put(table.id(),table); return;
            }
            var matrix=GroupInteractionMatrix.read(o); matrices.put(matrix.id(),matrix);
        });
        var groupCounts = new HashMap<String, Map<String, GroupCounts>>();
        var henry = new HashMap<String, HenryConstant>();
        var homomorphs = new HashMap<String, Homomorph>();
        for (var o : group(groups,"properties").values()) checked(origins,o,() -> {
            String id=text(o,"id"), component=text(o,"component"); require(names,component,"component");
            viscosities.put("properties/" + id, readViscosities(o));
            if(o.has("liquid_mixture_descriptor"))throw new IllegalArgumentException("liquid_mixture_descriptor: the compounds of a liquid-mixture term are listed in its method's liquid_mixture.components");
            propertyRevisions.put(id,revision(o,"revision")); text(o,"source");
            // ideal_gas_cp is optional: a record without it is usable only in a package that declares a reference
            // spine (D6, one ideal-gas source per species; checked per package below). Its cp is then empty.
            JsonObject cp=o.has("ideal_gas_cp")?object(o,"ideal_gas_cp"):null;
            List<Double> coefficients=List.of(); double reference=298.15;
            if (cp!=null) {
                if (!text(cp,"type").equals("shifted_polynomial_5")) throw new IllegalArgumentException("Unsupported ideal_gas_cp.type");
                coefficients=counted(cp,"coefficients",6); reference=positive(cp,"reference_kelvin");
                if (reference != 298.15) throw new IllegalArgumentException("shifted_polynomial_5.reference_kelvin must be 298.15");
            }
            JsonObject models=object(o,"models"); Pr78 pr=null;
            for (String model : models.keySet()) if (!model.equals("pr78")) throw new IllegalArgumentException("Unsupported pure-component model: " + model);
            if (models.has("pr78")) {
                JsonObject p=object(models,"pr78");
                pr=new Pr78(positive(p,"critical_temperature_kelvin"),positive(p,"critical_pressure_pascal"),number(p,"acentric_factor"),
                        p.has("alpha")?readAlpha(object(p,"alpha")):null);
            }
            double min=positive(o,"temperature_min_kelvin"), max=positive(o,"temperature_max_kelvin"); range(min,max,"temperature");
            Double floor=null;
            if (cp!=null && cp.has("temperature_min_kelvin")) {
                floor=positive(cp,"temperature_min_kelvin");
                if (floor<=min || floor>reference) throw new IllegalArgumentException("ideal_gas_cp.temperature_min_kelvin must lie in (temperature_min_kelvin, 298.15]");
            }
            VolumeTranslation translation=o.has("volume_translation")?VolumeTranslation.read(o,pr):null;
            Double offset=null;
            if (o.has("enthalpy_offset_j_per_mol")) {
                if (cp==null) throw new IllegalArgumentException("enthalpy_offset_j_per_mol: needs ideal_gas_cp (a spine states its own datum)");
                offset=number(o,"enthalpy_offset_j_per_mol");
            }
            CriticalVolume criticalVolume=o.has("critical_volume")?readCriticalVolume(object(o,"critical_volume")):null;
            properties.put(id,new Property(id,component,positive(o,"molecular_weight_kg_per_mol"),positive(o,"normal_boiling_point_kelvin"),
                    positive(o,"standard_liquid_density_kg_per_m3"),positive(o,"standard_temperature_kelvin"),positive(o,"standard_pressure_pascal"),
                    min,max,reference,coefficients,pr,bool(o,"estimated_heavy_residue"),floor,translation,criticalVolume,offset));
            if (o.has("fluid_domain")) propertyValidity.put(id,validity(object(o,"fluid_domain")));
            if (o.has("freezing")) {
                var f=readFreezing(object(o,"freezing"));
                // The compound's crystal records are anchored at its triple point: the freezing data must agree with them.
                for (var crystal : new TreeMap<>(crystals).values()) if (crystal.component().equals(component)
                        && !(Math.abs(f.anchorTemperature()-crystal.anchor().temperature())<=Freezing.CRYSTAL_ANCHOR_TOLERANCE))
                    throw new IllegalArgumentException("freezing: "+id+" gives "+f.anchorTemperature()+" K and crystal record "+crystal.id()
                            +" is anchored at "+crystal.anchor().temperature()+" K; they must agree within "+Freezing.CRYSTAL_ANCHOR_TOLERANCE+" K");
            }
            // Data for later models: each sub-record is validated as it is read; the catalog keeps the formula (a flare's flame
            // temperature, batch 2026-11-09-flare-stack), the heating value (the burners) and the flammability and hazard (the
            // pollution field, batch 2026-11-15-pollution-system), nothing else.
            if (o.has("thermochemistry")) {
                var thermochemistry=readThermochemistry(object(o,"thermochemistry"));
                formulas.put("properties/"+id,Map.copyOf(thermochemistry.elements()));
                formations.put("properties/"+id,thermochemistry.formationEnthalpy());
            }
            if (o.has("ideal_gas_thermochemistry")) {
                putIdealGas(idealGas,component,IdealGasThermo.of(readThermochemistry(object(o,"thermochemistry")).formationEnthalpy(),
                        readIdealGasThermochemistry(object(o,"ideal_gas_thermochemistry"),"ideal_gas_thermochemistry")));
                gasElements.put(component,Map.copyOf(readThermochemistry(object(o,"thermochemistry")).elements()));
            }
            if (o.has("combustion")) combustion.put("properties/"+id,readCombustion(object(o,"combustion")));
            if (o.has("flammability")) flammability.put("properties/"+id,readFlammability(object(o,"flammability")));
            if (o.has("hazard")) hazards.put("properties/"+id,readHazard(object(o,"hazard")));
            if (o.has("corrosion")) corrosion.put("properties/"+id,readCorrosion(object(o,"corrosion")));
            if (o.has("content")) contents.put("properties/"+id,readContent(object(o,"content"),tagsById));
            // Data for the derived pairs (batch 2026-11-11-aqueous-solvents), kept apart from the Property: in no identity.
            if (o.has("group_counts")) groupCounts.put("properties/"+id,readGroupCounts(object(o,"group_counts"),activityTables));
            if (o.has("henry_in_water")) henry.put("properties/"+id,HenryConstant.read(object(o,"henry_in_water")));
            if (o.has("homomorph")) homomorphs.put("properties/"+id,readHomomorph(object(o,"homomorph"),component,names,defaults));
        });
        for (var o : group(groups,"water").values()) checked(origins,o,() -> {
            viscosities.put("water/" + text(o,"id"), readViscosities(o));
            if (!text(o,"type").equals("iapws_shomate_watson")) throw new IllegalArgumentException("Unsupported water.type");
            text(o,"source");
            Water.Ice ice=null;
            if(o.has("ice")) {
                // The water's ice (WP4): a usable crystal record of water anchored at the water's own triple point, and its
                // sublimation pressure, IAPWS R14-08 equation 6 at that point.
                JsonObject i=object(o,"ice"),sublimation=object(i,"sublimation_pressure");
                var crystal=require(crystals,text(i,"crystal"),"ice.crystal");
                if(!crystal.component().equals("Water"))throw new IllegalArgumentException("ice.crystal: "+crystal.id()+" is made of "+crystal.component()+", not Water");
                if(!crystal.usable())throw new IllegalArgumentException("ice.crystal: "+crystal.id()+" is not usable, missing "+crystal.missing());
                if(crystal.anchor().temperature()!=positive(o,"triple_point"))
                    throw new IllegalArgumentException("ice.crystal: "+crystal.id()+" is anchored at "+crystal.anchor().temperature()+" K, not the water's triple point");
                if(!text(sublimation,"type").equals("iapws_r14_08"))throw new IllegalArgumentException("Unsupported ice.sublimation_pressure.type");
                text(sublimation,"source");
                ice=new Water.Ice(crystal.id(),counted(sublimation,"coefficients",3),counted(sublimation,"exponents",3));
            }
            Water w=new Water(revision(o,"revision"),positive(o,"molar_mass"),positive(o,"triple_point"),positive(o,"critical_temperature"),
                    positive(o,"critical_pressure"),positive(o,"max_enthalpy_temperature"),positive(o,"reference_boiling_temperature"),
                    positive(o,"reference_vaporization_enthalpy"),positive(o,"watson_exponent"),counted(o,"saturation_coefficients",6),counted(o,"shomate_coefficients",7),ice,
                    o.has("datum_vaporization_enthalpy")?positive(o,"datum_vaporization_enthalpy"):Double.NaN);
            range(w.triplePoint(),w.boilingTemperature(),"water boiling"); range(w.boilingTemperature(),w.criticalTemperature(),"water critical");
            range(w.triplePoint(),w.maximumTemperature(),"water enthalpy"); require(names,"Water","component"); waters.put(text(o,"id"),w);
            if (o.has("thermochemistry")) {
                var thermochemistry=readThermochemistry(object(o,"thermochemistry"));
                formulas.put("water/"+text(o,"id"),Map.copyOf(thermochemistry.elements()));
                formations.put("water/"+text(o,"id"),thermochemistry.formationEnthalpy());
            }
            if (o.has("ideal_gas_thermochemistry")) {
                putIdealGas(idealGas,"Water",IdealGasThermo.of(readThermochemistry(object(o,"thermochemistry")).formationEnthalpy(),
                        readIdealGasThermochemistry(object(o,"ideal_gas_thermochemistry"),"ideal_gas_thermochemistry")));
                gasElements.put("Water",Map.copyOf(readThermochemistry(object(o,"thermochemistry")).elements()));
            }
            if (o.has("combustion")) combustion.put("water/"+text(o,"id"),readCombustion(object(o,"combustion")));
            if (o.has("group_counts")) groupCounts.put("water/"+text(o,"id"),readGroupCounts(object(o,"group_counts"),activityTables));
        });
        // The mechanism's steps (CK-1) against the components' thermochemistry; a refusal points at the record.
        for (var o : group(groups,"reactions").values()) checked(origins,o,() -> checkKinetic(reactionsById.get(text(o,"id")),idealGas,gasElements));
        for (var o : group(groups,"interactions").values()) checked(origins,o,() -> validateInteractions(o,names,matrices));
        // A compound's default dataset is one of its own property records.
        for (var entry : defaults.entrySet()) checked(origins,group(groups,"components").get(entry.getKey()),() -> {
            Property p=require(properties,entry.getValue(),"properties");
            if(!p.component().equals(entry.getKey()))throw new IllegalArgumentException("properties: "+p.id()+" is a dataset of "+p.component()+", not of "+entry.getKey());
        });
        var methods = new HashMap<String, Method>();
        for (var o : group(groups,"methods").values()) checked(origins,o,() -> {
            var method=Method.read(o,group(groups,"interactions"),waters); methods.put(method.id(),method);
            for(String component:method.mixture().components())require(names,component,"liquid_mixture.components");
            if(method.particles()!=null)for(String tag:method.particles().tags())require(tagsById,tag,"liquid_particles.tags");
        });
        // The fluid reference records come before the packages: each package's fluid identity is bounded at load.
        var fluidData=FluidData.read(group(groups,"transport"),origins,names.keySet());
        var assayRecords=AssayRecord.read(group(groups,"assays"),origins,names,assayAppearances,tagsById);
        var entries=Entries.resolve(group(groups,"packages"),origins,defaults);
        var spinesByComponent=new HashMap<String,List<String>>();
        for(var spine:spines.values())spinesByComponent.computeIfAbsent(spine.component(),unused->new ArrayList<>()).add(spine.id());
        var records=new Records(names,properties,propertyRevisions,waters,group(groups,"interactions"),matrices,spines,
                spinesByComponent,crystals,aliases,assayRecords,propertyValidity,viscosities,fluidData,defaults);
        var definitions=new HashMap<String,Definition>();
        for (var o : group(groups,"packages").values()) checked(origins,o,() -> {
            // A package is a property method and a list of compounds (batch 2026-11-04-refinery-compounds): every number comes
            // from the method, the compounds' datasets and the pair libraries.
            String id=text(o,"id");
            for(String moved:List.of("model","basis","properties","interactions","missing_interactions","water_model","liquid_particles","temperature_min_kelvin",
                    "temperature_max_kelvin","pressure_min_pascal","pressure_max_pascal","fluid_domain","liquid_mixture","aliases","spine"))
                if(o.has(moved))throw new IllegalArgumentException(moved+": a package names its method and its compounds; this field belongs to the method, a compound or its dataset");
            var method=require(methods,text(o,"method"),"method");
            var evidence=new ArrayList<>(method.evidence()); if(o.has("advisory_evidence"))evidence.addAll(strings(o,"advisory_evidence"));
            if(evidence.size()>32 || evidence.stream().anyMatch(e->e.length()>256))throw new IllegalArgumentException("advisory_evidence: exceeds reporting bounds");
            List<String> crystalIds=o.has("crystals")?strings(o,"crystals"):List.of();
            if(new HashSet<>(crystalIds).size()!=crystalIds.size())throw new IllegalArgumentException("crystals: duplicate crystal record");
            String revision=revision(o,"revision");
            var definition=new Definition(id,revision,List.of(method.identity()),method,entries.get(id),crystalIds,evidence);
            var built=build(records,definition,null,assayRecords);
            packages.put(id,built.pack()); definitions.put(id,definition);
            liquidMixtures.put(id,built.liquidMixture()); waterModels.put(id,method.water());
            if(built.envelope()!=null)packageValidity.put(id,built.envelope());
        });
        for(var record:assayRecords.values())if(packages.values().stream().noneMatch(p->p.assays().containsKey(record.id())))
            throw new IllegalArgumentException(record.origin()+": no package holds every compound of assay "+record.id());
        if(packages.isEmpty()) throw new IllegalArgumentException("Material catalog has no packages");
        var result=new MaterialCatalog(names,packages,resources,viscosities,waterModels,assayAppearances,componentAppearances,liquidMixtures,MaterialPresets.read(group(groups,"presets"),group(groups,"networks"),origins,packages,names.keySet()),fluidData,
                propertyValidity,packageValidity,spines,crystals,combustion,formulas,flammability,hazards,corrosion,contents,solids,tags,reactions,SolidFuelCatalog.parse(resources),records,definitions,
                new GroupData(groupCounts,henry,activityTables,homomorphs),new DerivedPairs.Cache(),idealGas,gasElements,catalysts,adsorbents,formations);
        // The column's check of each column preset runs above this layer, before a catalog is published
        // (V3ColumnPresets.validate, called by the reload listener; codebase review C2, F5).
        for(var row:group(groups,"networks").values())checked(origins,row,()->{
            var config=result.presets().network();var network=result.requirePackage(config.packageId());
            for(String id:config.fluidPresets()) {
                var preset=result.presets().fluid(id);
                if(!preset.component().isEmpty()) {
                    if(!preset.component().equals("Water")&&!network.components().contains(preset.component()))throw new IllegalArgumentException("fluid_presets: component outside network "+preset.component());
                } else if(!network.assays().containsKey(preset.assayId()))
                    throw new IllegalArgumentException("fluid_presets: assay "+preset.assayId()+" holds compounds outside the network package "+network.id());
            }
            for(var phase:ViscosityCorrelation.Phase.values())if(result.viscosity(network.id(),"Nitrogen",phase).isEmpty())throw new IllegalArgumentException("package: nitrogen transport is required");
            if(result.fluidValidity(network.id()).isEmpty())throw new IllegalArgumentException("package: every compound of the network package needs a dataset with a fluid_domain");
        });
        // The fluid network freezes free water below its melting line on every package (WP4), so the network package's
        // water model needs its ice: refused here, with the water record's file and the field, so a /reload of such data is
        // refused before publication (owner decision of 2026-10-19) rather than holding a running network at its model build.
        if(!group(groups,"networks").isEmpty()) {
            var network=result.requirePackage(result.presets().network().packageId());
            if(network.water().ice()==null)throw new IllegalArgumentException(origins.get(group(groups,"water").get(result.waterModels.get(network.id())))
                    +": ice: required, the fluid network's package "+network.id()+" freezes its free water as this record's ice");
        }
        return result;
    }

    /** Every component and assay record carries its appearance; there is no default tint. */
    private static FluidAppearance readAppearance(JsonObject record) {
        try {
            JsonObject o = object(record, "appearance");
            String color = text(o, "color");
            if (!color.matches("#[0-9a-fA-F]{6}"))
                throw new IllegalArgumentException("color must be #RRGGBB (alpha is specified by transparency)");
            return new FluidAppearance(Integer.parseInt(color.substring(1), 16), number(o, "transparency"), bool(o, "estimated"));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("appearance: " + invalid.getMessage(), invalid);
        }
    }

    private static Map<ViscosityCorrelation.Phase, ViscosityCorrelation> readViscosities(JsonObject record) {
        if (!record.has("viscosity")) return Map.of();
        var result = new EnumMap<ViscosityCorrelation.Phase, ViscosityCorrelation>(ViscosityCorrelation.Phase.class);
        for (var entry : object(record, "viscosity").entrySet()) {
            try {
                var phase = switch (entry.getKey()) {
                    case "liquid" -> ViscosityCorrelation.Phase.LIQUID;
                    case "vapor" -> ViscosityCorrelation.Phase.VAPOR;
                    default -> throw new IllegalArgumentException("unknown phase");
                };
                JsonObject o = entry.getValue().getAsJsonObject();
                var model = switch (text(o,"type")) {
                    case "andrade" -> ViscosityCorrelation.Model.ANDRADE;
                    case "sutherland" -> ViscosityCorrelation.Model.SUTHERLAND;
                    case "power_sum" -> ViscosityCorrelation.Model.POWER_SUM;
                    case "log_table" -> ViscosityCorrelation.Model.LOG_TABLE;
                    default -> throw new IllegalArgumentException("unsupported type");
                };
                if (model == ViscosityCorrelation.Model.ANDRADE && phase != ViscosityCorrelation.Phase.LIQUID
                        || model == ViscosityCorrelation.Model.SUTHERLAND && phase != ViscosityCorrelation.Phase.VAPOR)
                    throw new IllegalArgumentException("correlation type does not match phase");
                int count = model == ViscosityCorrelation.Model.POWER_SUM || model == ViscosityCorrelation.Model.LOG_TABLE
                        ? array(o,"coefficients").size() : 2;
                result.put(phase, new ViscosityCorrelation(model, positive(o,"temperature_min_kelvin"), positive(o,"temperature_max_kelvin"),
                        positive(o,"pressure_min_pascal"), positive(o,"pressure_max_pascal"), positive(o,"reference_temperature_kelvin"),
                        counted(o,"coefficients",count), o.has("exponents") ? counted(o,"exponents",count) : List.of(),
                        revision(o,"revision"), text(o,"source"), bool(o,"estimated"),
                        o.has("temperatures_kelvin") ? counted(o,"temperatures_kelvin",count) : List.of()));
            } catch (RuntimeException error) {
                throw new IllegalArgumentException("viscosity." + entry.getKey() + ": " + error.getMessage(), error);
            }
        }
        return Map.copyOf(result);
    }
    /** A dataset's {@code freezing} sub-record ({@link Freezing}); a refusal names the field. */
    /** A dataset's {@code critical_volume} sub-record ({@link CriticalVolume}); a refusal names the field. */
    static CriticalVolume readCriticalVolume(JsonObject o) {
        try {
            return new CriticalVolume(positive(o,"volume_m3_per_mol"),bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("critical_volume."+invalid.getMessage(),invalid); }
    }
    static Freezing readFreezing(JsonObject o) {
        try {
            return new Freezing(positive(o,"normal_melting_kelvin"),
                    o.has("triple_point_kelvin")?positive(o,"triple_point_kelvin"):null,
                    o.has("triple_point_pascal")?positive(o,"triple_point_pascal"):null,
                    o.has("fusion_enthalpy_j_per_mol")?positive(o,"fusion_enthalpy_j_per_mol"):null,
                    bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("freezing."+invalid.getMessage(),invalid); }
    }
    /** A dataset's or water model's {@code thermochemistry} sub-record ({@link Thermochemistry}); a refusal names the field. */
    static Thermochemistry readThermochemistry(JsonObject o) {
        try {
            JsonObject formula=object(o,"elements");var elements=new HashMap<String,Double>();
            for(String element:formula.keySet())elements.put(element,number(formula,element));
            return new Thermochemistry(number(o,"formation_enthalpy_j_per_mol"),elements,bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("thermochemistry."+invalid.getMessage(),invalid); }
    }
    /** The stored standard entropy agrees with the coefficients' to this fraction (the tool writes ten significant digits). */
    static final double STANDARD_ENTROPY_TOLERANCE=1e-8;
    /**
     * An {@code ideal_gas_thermochemistry} (or {@code carbon_thermochemistry}) sub-record ({@link IdealGasThermochemistry}):
     * its ranges, and the standard entropy, which must agree with the first range's polynomial at 298.15 K. A refusal names the
     * field, prefixed by {@code field}.
     */
    static IdealGasThermochemistry readIdealGasThermochemistry(JsonObject o,String field) {
        try {
            var ranges=new ArrayList<IdealGasThermochemistry.Range>();var list=array(o,"ranges");
            for(int k=0;k<list.size();k++) {
                String label="ranges["+k+"]";
                if(!list.get(k).isJsonObject())throw new IllegalArgumentException(label+": expected object");
                JsonObject r=list.get(k).getAsJsonObject();
                try {
                    var c=numbers(r,"coefficients");var a=new double[c.size()];for(int i=0;i<a.length;i++)a[i]=c.get(i);
                    ranges.add(new IdealGasThermochemistry.Range(number(r,"from_kelvin"),number(r,"to_kelvin"),a));
                } catch (RuntimeException invalid) { throw new IllegalArgumentException(label+"."+invalid.getMessage(),invalid); }
            }
            var block=new IdealGasThermochemistry(number(o,"standard_entropy_j_per_mol_kelvin"),ranges,text(o,"source"),revision(o,"revision"));
            double s=IdealGasThermo.of(0,block).referenceEntropy();
            if(Math.abs(s-block.standardEntropy())>STANDARD_ENTROPY_TOLERANCE*Math.abs(s))
                throw new IllegalArgumentException("standard_entropy_j_per_mol_kelvin: "+block.standardEntropy()+" J/mol K, the coefficients give "+s);
            return block;
        } catch (RuntimeException invalid) { throw new IllegalArgumentException(field+"."+invalid.getMessage(),invalid); }
    }
    private static void putIdealGas(Map<String,IdealGasThermo> map,String id,IdealGasThermo thermo) {
        if(map.putIfAbsent(id,thermo)!=null)throw new IllegalArgumentException("ideal_gas_thermochemistry: a second block for "+id);
    }
    /** A dataset's or water model's {@code combustion} sub-record ({@link Combustion}); a refusal names the field. */
    static Combustion readCombustion(JsonObject o) {
        try {
            return new Combustion(number(o,"lower_heating_value_j_per_mol"),bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("combustion."+invalid.getMessage(),invalid); }
    }
    /**
     * Package {@code packageId}'s lower heating values, J/mol, in the fluid network's conserved order (its components, then
     * the water; {@link Combustion}): 0 for a record without a {@code combustion} sub-record, which burns as an inert.
     */
    public double[] heatingValues(String packageId) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var out=new double[names.size()];
        for(int k=0;k<names.size()-1;k++){var c=combustion.get("properties/"+p.properties().get(p.components().indexOf(names.get(k))).id());out[k]=c==null?0:c.lowerHeatingValue();}
        var water=combustion.get("water/"+waterModels.get(packageId));out[out.length-1]=water==null?0:water.lowerHeatingValue();
        return out;
    }
    /**
     * A package's components in the fluid network's conserved order: those other than {@code Water} in package order, then
     * {@code Water} (W3b of batch 2026-11-11-aqueous-solvents: a package may carry water as a component of its cubic; one
     * that does not still has its water model in the last place).
     */
    public List<String> conservedComponents(String packageId) {
        var list=new ArrayList<>(requirePackage(packageId).components());list.remove("Water");list.add("Water");
        return List.copyOf(list);
    }
    /**
     * Package {@code packageId}'s formulas in the fluid network's conserved order (its components, then the water): atoms of
     * C, H, N, O, S and Cl per molecule ({@link #FORMULA_ELEMENTS}), from each record's {@code thermochemistry}; all 0 for a
     * record without one. A flare's flame temperature reads them (batch 2026-11-09-flare-stack).
     */
    public double[][] formulas(String packageId) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var out=new double[names.size()][];
        for(int k=0;k<names.size()-1;k++)out[k]=atoms(formulas.get("properties/"+p.properties().get(p.components().indexOf(names.get(k))).id()));
        out[out.length-1]=atoms(formulas.get("water/"+waterModels.get(packageId)));
        return out;
    }
    /**
     * Package {@code packageId}'s formation enthalpies at 298.15 K, J/mol, in {@link #formulas}' order, from each record's
     * {@code thermochemistry}; NaN for a record without one (a catalyst's sulfiding reads them for its heat).
     */
    public double[] formationEnthalpies(String packageId) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var out=new double[names.size()];
        for(int k=0;k<names.size()-1;k++)out[k]=formations.getOrDefault("properties/"+p.properties().get(p.components().indexOf(names.get(k))).id(),Double.NaN);
        out[out.length-1]=formations.getOrDefault("water/"+waterModels.get(packageId),Double.NaN);
        return out;
    }
    /** The elements {@link #formulas} counts, in its order; chlorine last (WP4b-1 of batch 2026-11-16-solute-reaction-system), so
     * the first five keep their columns. */
    public static final List<String> FORMULA_ELEMENTS=List.of("C","H","N","O","S","Cl");
    private static double[] atoms(Map<String,Double> formula) {
        var out=new double[FORMULA_ELEMENTS.size()];
        if(formula!=null)for(int e=0;e<out.length;e++)out[e]=formula.getOrDefault(FORMULA_ELEMENTS.get(e),0.);
        return out;
    }
    /** A dataset's {@code flammability} sub-record ({@link Flammability}); a refusal names the field. */
    static Flammability readFlammability(JsonObject o) {
        try {
            return new Flammability(number(o,"lfl_volume_fraction"),o.has("ufl_volume_fraction")?number(o,"ufl_volume_fraction"):null,
                    bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("flammability."+invalid.getMessage(),invalid); }
    }
    /** A dataset's {@code hazard} sub-record ({@link Hazard}); a refusal names the field. */
    static Hazard readHazard(JsonObject o) {
        try {
            String name=text(o,"channel");
            var channel=switch(name) {
                case "toxic" -> Hazard.Channel.TOXIC;
                case "corrosive" -> Hazard.Channel.CORROSIVE;
                default -> throw new IllegalArgumentException("channel: expected toxic or corrosive, got "+name);
            };
            return new Hazard(channel,number(o,"reference_ppm"),bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("hazard."+invalid.getMessage(),invalid); }
    }
    /**
     * A {@code solutes} record ({@link TagKind}); a refusal names the field. A {@code solid.material} must be a record of
     * {@code solids}, the same resource set's.
     */
    static TagKind readTag(JsonObject o,SolidMaterialCatalog solids) {
        String id=text(o,"id");
        if(!id.matches(TagKind.ID_PATTERN))throw new IllegalArgumentException("id: expected "+TagKind.ID_PATTERN+", got "+id);
        var carriers=EnumSet.noneOf(TagKind.Carrier.class);
        for(String name:strings(o,"carriers"))if(!carriers.add(TagKind.parse(TagKind.Carrier.class,"carriers",name)))
            throw new IllegalArgumentException("carriers: duplicate carrier "+name);
        if(carriers.isEmpty())throw new IllegalArgumentException("carriers: at least one carrier required");
        var tagClass=TagKind.parse(TagKind.TagClass.class,"class",text(o,"class"));
        boolean dissolved=tagClass==TagKind.TagClass.DISSOLVED;
        if(o.has("stranded")!=dissolved)throw new IllegalArgumentException("stranded: "+(dissolved?"required for the class dissolved":"allowed only for the class dissolved"));
        var stranded=dissolved?TagKind.parse(TagKind.Stranded.class,"stranded",text(o,"stranded")):null;
        double molarMass=positive(o,"molar_mass_kg_per_mol");
        boolean particulate=o.has("particulate")&&bool(o,"particulate");
        var ion=o.has("ion")?TagKind.parse(TagKind.Ion.class,"ion",text(o,"ion")):TagKind.Ion.NONE;
        if(ion==TagKind.Ion.NONE&&o.has("ion"))throw new IllegalArgumentException("ion: expected cation or anion, got none");
        if(ion!=TagKind.Ion.NONE&&!carriers.contains(TagKind.Carrier.WATER))throw new IllegalArgumentException("ion: only a tag the water carries has an ion");
        var distribution=o.has("distribution")?TagKind.parse(TagKind.Distribution.class,"distribution",text(o,"distribution")):TagKind.Distribution.PROFILE;
        if(distribution==TagKind.Distribution.HOLDUP&&!carriers.contains(TagKind.Carrier.PSEUDOCOMPONENTS))throw new IllegalArgumentException("distribution: holdup needs the carrier pseudocomponents");
        double maximum=positive(o,"maximum_per_kg_carrier");
        if(maximum>1)throw new IllegalArgumentException("maximum_per_kg_carrier: must be at most 1");
        var hazard=o.has("hazard")?Optional.of(readHazard(object(o,"hazard"))):Optional.<Hazard>empty();
        // A sum group (WP3b): its id and the maximum of its members' sum on one carrier, both or neither.
        if(o.has("sum_group")!=o.has("maximum_sum_per_kg_carrier"))throw new IllegalArgumentException(o.has("sum_group")?"maximum_sum_per_kg_carrier: required with sum_group":"sum_group: required with maximum_sum_per_kg_carrier");
        String sumGroup=null;double sumMaximum=0;
        if(o.has("sum_group")) {
            sumGroup=text(o,"sum_group");
            if(!sumGroup.matches(TagKind.ID_PATTERN))throw new IllegalArgumentException("sum_group: expected "+TagKind.ID_PATTERN+", got "+sumGroup);
            sumMaximum=number(o,"maximum_sum_per_kg_carrier");
            if(!(sumMaximum>0&&sumMaximum<=1))throw new IllegalArgumentException("maximum_sum_per_kg_carrier: must lie in (0, 1]");
        }
        Optional<TagKind.Solid> solid=Optional.empty();
        if(o.has("solid")) {
            if(!particulate)throw new IllegalArgumentException("solid: only a particulate tag becomes a solid");
            var s=object(o,"solid");
            try {
                String material=text(s,"material");
                if(!solids.materials().containsKey(material))throw new IllegalArgumentException("material: unresolved "+material+", not a solids record");
                double flag=number(s,"flag_mass_fraction");
                if(!(flag>0&&flag<1))throw new IllegalArgumentException("flag_mass_fraction: must lie in (0, 1)");
                solid=Optional.of(new TagKind.Solid(material,text(s,"size_micrometres"),flag));
            } catch (RuntimeException invalid) {
                String m=invalid.getMessage();
                throw new IllegalArgumentException(m!=null&&m.startsWith("solid.")?m:"solid."+m,invalid);
            }
        }
        // WP9 P5: what burning makes of it, a component id and its moles per mole of the tag's unit; absent: nothing booked.
        Optional<TagKind.BurnsTo> burnsTo=Optional.empty();
        if(o.has("burns_to")) {
            var b=object(o,"burns_to");
            try {
                burnsTo=Optional.of(new TagKind.BurnsTo(text(b,"compound"),positive(b,"moles_per_mole")));
            } catch (RuntimeException invalid) {
                String m=invalid.getMessage();
                throw new IllegalArgumentException(m!=null&&m.startsWith("burns_to.")?m:"burns_to."+m,invalid);
            }
        }
        // The parent of a part tag; its carriers, class and the rest are checked against the parent by checkParts.
        Optional<String> partOf=o.has("part_of")?Optional.of(text(o,"part_of")):Optional.empty();
        return new TagKind(id,revision(o,"revision"),text(o,"source"),carriers,tagClass,stranded,molarMass,particulate,ion,distribution,maximum,hazard,solid,sumGroup,sumMaximum,burnsTo,partOf);
    }
    /**
     * A part tag against its parent: the parent is a whole tag of {@code tags}, and the part has its carriers, class,
     * stranded rule, distribution ({@code profile}) and molar mass. A refusal names the field.
     */
    static void checkPart(TagKind tag,Map<String,TagKind> tags) {
        if(!tag.part())return;
        var parent=tags.get(tag.partOf().get());
        if(parent==null)throw new IllegalArgumentException("part_of: unknown tag "+tag.partOf().get());
        if(parent.part())throw new IllegalArgumentException("part_of: "+parent.id()+" is itself a part");
        if(!parent.carriers().equals(tag.carriers()))throw new IllegalArgumentException("carriers: a part has its parent's, "+parent.carriers());
        if(parent.tagClass()!=tag.tagClass())throw new IllegalArgumentException("class: a part has its parent's, "+TagKind.jsonName(parent.tagClass()));
        if(parent.stranded()!=tag.stranded())throw new IllegalArgumentException("stranded: a part has its parent's, "+(parent.stranded()==null?"none":TagKind.jsonName(parent.stranded())));
        if(parent.distribution()!=TagKind.Distribution.PROFILE||tag.distribution()!=TagKind.Distribution.PROFILE)throw new IllegalArgumentException("distribution: a part and its parent are spread by profile");
        if(parent.molarMass()!=tag.molarMass())throw new IllegalArgumentException("molar_mass_kg_per_mol: a part has its parent's, "+parent.molarMass());
    }
    /**
     * A {@code reactions} record ({@link Reaction}, WP4a); a refusal names the field. Every tag it names is a record of
     * {@code tags}; a {@code same} product's tag rides on every carrier of the first used tag, a {@code water_else_lightest_cut}
     * product's on the water and the pseudocomponents; {@code enthalpy} is {@code none} (decision D-r8), or an object
     * {@code {"joule_per_kg_made": q}}, a finite heat other than 0, only for a record whose first made tag has a {@code solid}
     * block (decision D-r11, WP4c: the heat where that tag becomes its solid).
     */
    static Reaction readReaction(JsonObject o,Map<String,TagKind> tags,SolidMaterialCatalog solids) {
        String id=text(o,"id");
        if(!id.matches(Reaction.ID_PATTERN))throw new IllegalArgumentException("id: expected "+Reaction.ID_PATTERN+", got "+id);
        // The speciation law (WP4b-1) uses and makes no tag: its compound and ion are named in its law block.
        boolean ionisation=o.has("law")&&o.get("law").isJsonObject()&&object(o,"law").has("type")&&text(object(o,"law"),"type").equals("ionisation");
        // A step of the combustion mechanism (CK-1) names its species in its law, and no tag either.
        boolean kinetic=o.has("law")&&o.get("law").isJsonObject()&&object(o,"law").has("type")&&text(object(o,"law"),"type").equals("kinetic");
        // The thermal cracking law (T1) names its compounds in its law, and no tag either.
        boolean cracking=o.has("law")&&o.get("law").isJsonObject()&&object(o,"law").has("type")&&text(object(o,"law"),"type").equals("cracking");
        // A catalytic law names its tags and compound in its law, and no tag of the tag pass.
        boolean catalytic=o.has("law")&&o.get("law").isJsonObject()&&object(o,"law").has("type")&&text(object(o,"law"),"type").equals("catalytic");
        // An amine's thermal loss (batch 2026-12-25-amine-absorption, L1) names its compound in its law and uses no tag.
        boolean degradation=o.has("law")&&o.get("law").isJsonObject()&&object(o,"law").has("type")&&text(object(o,"law"),"type").equals("degradation");
        var uses=new ArrayList<Reaction.Use>();
        var usesArray=array(o,"uses");
        if(degradation&&!usesArray.isEmpty())throw new IllegalArgumentException("uses: a degradation record uses no tags");
        if(ionisation&&!usesArray.isEmpty())throw new IllegalArgumentException("uses: an ionisation record uses no tags");
        if(ionisation&&!array(o,"makes").isEmpty())throw new IllegalArgumentException("makes: an ionisation record makes no tags");
        if(kinetic&&!usesArray.isEmpty())throw new IllegalArgumentException("uses: a kinetic record uses no tags");
        if(kinetic&&!array(o,"makes").isEmpty())throw new IllegalArgumentException("makes: a kinetic record makes no tags");
        if(cracking&&!usesArray.isEmpty())throw new IllegalArgumentException("uses: a cracking record uses no tags");
        if(cracking&&!array(o,"makes").isEmpty())throw new IllegalArgumentException("makes: a cracking record makes no tags");
        if(catalytic&&!usesArray.isEmpty())throw new IllegalArgumentException("uses: a catalytic record uses no tags");
        if(catalytic&&!array(o,"makes").isEmpty())throw new IllegalArgumentException("makes: a catalytic record makes no tags");
        for(int k=0;k<usesArray.size();k++) {
            try {
                var e=usesArray.get(k);if(!e.isJsonObject())throw new IllegalArgumentException("expected an object");
                var u=e.getAsJsonObject();
                uses.add(new Reaction.Use(reactionTag(tags,text(u,"tag")),number(u,"ratio")));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException("uses["+k+"]."+invalid.getMessage(),invalid); }
        }
        if(uses.isEmpty()&&!ionisation&&!kinetic&&!cracking&&!catalytic&&!degradation)throw new IllegalArgumentException("uses: at least one used tag");
        var makes=new ArrayList<Reaction.Make>();
        var makesArray=array(o,"makes");
        var first=uses.isEmpty()?null:tags.get(uses.getFirst().tag());
        for(int k=0;k<makesArray.size();k++) {
            try {
                var e=makesArray.get(k);if(!e.isJsonObject())throw new IllegalArgumentException("expected an object");
                var m=e.getAsJsonObject();
                String tag=reactionTag(tags,text(m,"tag"));
                String name=text(m,"placement");
                var placement=switch(name){
                    case "same"->Reaction.Placement.SAME;
                    case "water_else_lightest_cut"->Reaction.Placement.WATER_ELSE_LIGHTEST_CUT;
                    default->throw new IllegalArgumentException("placement: expected same or water_else_lightest_cut, got "+name);
                };
                var carriers=tags.get(tag).carriers();
                // Nothing used: the liquid the law's compound was in, an aqueous solvent.
                if(first==null&&!carriers.contains(TagKind.Carrier.WATER))throw new IllegalArgumentException("tag: "+tag+" does not ride on the water");
                if(placement==Reaction.Placement.SAME&&first!=null&&!carriers.containsAll(first.carriers()))
                    throw new IllegalArgumentException("placement: same puts "+tag+" on the carriers of "+first.id()+", "+first.carriers()+", and "+tag+" rides on "+carriers);
                // The water or a cut: both carriers (WPK-2b: a compound carrier is not asked for).
                if(placement==Reaction.Placement.WATER_ELSE_LIGHTEST_CUT&&!carriers.containsAll(EnumSet.of(TagKind.Carrier.WATER,TagKind.Carrier.PSEUDOCOMPONENTS)))
                    throw new IllegalArgumentException("placement: water_else_lightest_cut puts "+tag+" on the water or a cut, and "+tag+" rides on "+carriers);
                makes.add(new Reaction.Make(tag,number(m,"ratio"),placement));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException("makes["+k+"]."+invalid.getMessage(),invalid); }
        }
        Reaction.Law law;
        var l=object(o,"law");
        try {
            String type=text(l,"type");
            law=switch(type){
                case "first_order"->{
                    if(l.has("limit"))throw new IllegalArgumentException("limit: only an at-once transfer has a limit");
                    yield new Reaction.FirstOrder(number(l,"rate_per_second"),number(l,"reference_kelvin"),number(l,"activation_kelvin"));
                }
                case "transfer"->{
                    Optional<Reaction.Limit> limit=Optional.empty();
                    if(l.has("limit")) {
                        var lim=object(l,"limit");
                        try { limit=Optional.of(new Reaction.Limit(reactionTag(tags,text(lim,"tag")),number(lim,"factor"))); }
                        catch (RuntimeException invalid) { throw new IllegalArgumentException("limit."+invalid.getMessage(),invalid); }
                    }
                    yield new Reaction.Transfer(bool(l,"at_once"),limit);
                }
                case "threshold_deposit"->new Reaction.ThresholdDeposit(number(l,"deposition"),number(l,"reynolds_exponent"),number(l,"prandtl_exponent"),number(l,"activation_kelvin"),number(l,"removal_per_pascal"),
                        number(l,"reference_bore_metres"),number(l,"factor_reference"),number(l,"factor_minimum"),number(l,"factor_maximum"),number(l,"fitted_process_hours"));
                case "ionisation"->readIonisation(l,tags);
                case "equilibrium"->{
                    for(var key:l.keySet())if(!List.of("type","intercept","slope_kelvin","salt_molar_mass_kg_per_mol","salt_density_kg_per_m3","solubility_kg_per_kg_water","solid").contains(key))
                        throw new IllegalArgumentException(key+": unknown field");
                    // WP4d-4: the solid a vessel's salt is (optional: absent, no solid in a vessel).
                    String material=null,size=null;
                    if(l.has("solid")) {
                        var s=object(l,"solid");
                        try {
                            for(var key:s.keySet())if(!List.of("material","size_micrometres").contains(key))throw new IllegalArgumentException(key+": unknown field");
                            material=text(s,"material");
                            if(!solids.materials().containsKey(material))throw new IllegalArgumentException("material: unresolved "+material+", not a solids record");
                            size=text(s,"size_micrometres");
                            if(size.isEmpty())throw new IllegalArgumentException("size_micrometres: a size");
                        } catch (RuntimeException invalid) {
                            String m=invalid.getMessage();
                            throw new IllegalArgumentException(m!=null&&m.startsWith("solid.")?m:"solid."+m,invalid);
                        }
                    }
                    yield new Reaction.Equilibrium(number(l,"intercept"),number(l,"slope_kelvin"),number(l,"salt_molar_mass_kg_per_mol"),number(l,"salt_density_kg_per_m3"),number(l,"solubility_kg_per_kg_water"),material,size);
                }
                case "account"->{
                    for(var key:l.keySet())if(!List.of("type","compound").contains(key))throw new IllegalArgumentException(key+": unknown field");
                    // WPK-2: the compound is checked against the components once they are read (checkAccount).
                    yield new Reaction.Account(text(l,"compound"));
                }
                // CK-1: its compounds and solid are checked once the components and their thermochemistry are read (checkKinetic).
                case "kinetic"->readKinetic(l,solids);
                // T1: its compounds are checked once the components are read (checkCracking).
                case "cracking"->readCracking(l);
                // Its tags are checked here, its compound and reference catalyst once those are read (checkCatalytic).
                case "catalytic"->readCatalytic(l,tags);
                // Its compound is checked once the components are read (checkDegradation).
                case "degradation"->{
                    for(var key:l.keySet())if(!List.of("type","amine","rate_per_second","reference_kelvin","activation_kelvin","loading_cap","concentration_order").contains(key))
                        throw new IllegalArgumentException(key+": unknown field");
                    double order=l.has("concentration_order")?number(l,"concentration_order"):0;
                    if(order!=(int)order)throw new IllegalArgumentException("concentration_order: 0 or 1, got "+order);
                    yield new Reaction.Degradation(text(l,"amine"),number(l,"rate_per_second"),number(l,"reference_kelvin"),number(l,"activation_kelvin"),
                            l.has("loading_cap")?number(l,"loading_cap"):Double.POSITIVE_INFINITY,(int)order);
                }
                default->throw new IllegalArgumentException("type: expected first_order, transfer, threshold_deposit, ionisation, equilibrium, account, kinetic, cracking, catalytic or degradation, got "+type);
            };
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("law."+invalid.getMessage(),invalid); }
        // A salt's equilibrium (WP4d-1): two used tags, one mole of each per mole of salt, and no product tag; that both are
        // accounts, a base's ion and an acid's, is checked against the speciation records ({@link #checkEquilibrium}).
        if(law instanceof Reaction.Equilibrium) {
            if(uses.size()!=2||uses.get(0).tag().equals(uses.get(1).tag()))throw new IllegalArgumentException("uses: an equilibrium record uses two tags, its two gases' accounts");
            for(int k=0;k<2;k++)if(uses.get(k).ratio()!=1)throw new IllegalArgumentException("uses["+k+"].ratio: an equilibrium record uses one mole of each, ratio 1");
            if(!makes.isEmpty())throw new IllegalArgumentException("makes: an equilibrium record makes no tag (its salt is a wall's or a holdup's)");
        }
        Reaction.Window window;
        var w=object(o,"window");
        try {
            double minimum=w.has("minimum_kelvin")?number(w,"minimum_kelvin"):0;
            // free_water: required, forbidden (WP4d-1) or absent; the other phases required or absent.
            boolean forbidden=w.has("free_water")&&text(w,"free_water").equals("forbidden");
            window=new Reaction.Window(minimum,requiredPhase(w,"oil"),!forbidden&&requiredPhase(w,"free_water"),requiredPhase(w,"gas"),forbidden);
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("window."+invalid.getMessage(),invalid); }
        var sites=EnumSet.noneOf(Reaction.Site.class);
        for(String name:strings(o,"sites")) {
            var site=switch(name){
                case "vessel"->Reaction.Site.VESSEL;
                case "heat_side"->Reaction.Site.HEAT_SIDE;
                case "column_bottom"->Reaction.Site.COLUMN_BOTTOM;
                case "catalyst_bed"->Reaction.Site.CATALYST_BED;
                default->throw new IllegalArgumentException("sites: expected vessel, heat_side, column_bottom or catalyst_bed, got "+name);
            };
            if(!sites.add(site))throw new IllegalArgumentException("sites: duplicate site "+name);
        }
        return new Reaction(id,revision(o,"revision"),text(o,"source"),uses,makes,law,window,sites,enthalpy(o,makes,tags));
    }
    /** A record's {@code enthalpy} (decision D-r11): 0 for {@code none}, else its heat per kg of the first made tag, which must name a solid. */
    private static double enthalpy(JsonObject o,List<Reaction.Make> makes,Map<String,TagKind> tags) {
        if(!o.has("enthalpy"))throw new IllegalArgumentException("enthalpy: required");
        var e=o.get("enthalpy");
        if(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()) {
            String name=e.getAsString();
            if(!name.equals("none"))throw new IllegalArgumentException("enthalpy: expected none or an object with joule_per_kg_made, got "+name);
            return 0;
        }
        if(!e.isJsonObject())throw new IllegalArgumentException("enthalpy: expected none or an object with joule_per_kg_made");
        var h=e.getAsJsonObject();
        for(var key:h.keySet())if(!key.equals("joule_per_kg_made"))throw new IllegalArgumentException("enthalpy."+key+": unknown field");
        double heat=number(h,"joule_per_kg_made");
        if(!Double.isFinite(heat)||heat==0)throw new IllegalArgumentException("enthalpy.joule_per_kg_made: a finite heat other than 0, got "+heat);
        if(makes.isEmpty()||tags.get(makes.getFirst().tag()).solid().isEmpty())
            throw new IllegalArgumentException("enthalpy: a heat per kg made needs a first made tag with a solid block"+(makes.isEmpty()?"":", "+makes.getFirst().tag()+" has none"));
        return heat;
    }
    /**
     * An {@code ionisation} law block (WP4b-1): its kind, its volatile (checked against the components once they are read,
     * {@link #checkIonisation}) and its ion, a tag of the axis whose charge fits the kind (an anion for an acid, a cation
     * for a base), its constant, slope and reference, {@code strong}, and an acid's optional Bromley B.
     */
    private static Reaction.Ionisation readIonisation(JsonObject l,Map<String,TagKind> tags) {
        String name=text(l,"kind");
        var kind=switch(name){
            case "acid"->Reaction.Ionisation.Kind.ACID;
            case "base"->Reaction.Ionisation.Kind.BASE;
            case "water"->Reaction.Ionisation.Kind.WATER;
            default->throw new IllegalArgumentException("kind: expected acid, base or water, got "+name);
        };
        String volatileId=l.has("volatile")?text(l,"volatile"):null,ion=null;
        if(l.has("ion")) {
            ion=text(l,"ion");
            if(!tags.containsKey(ion))throw new IllegalArgumentException("ion: unknown tag "+ion+", not a solutes record");
            var charge=tags.get(ion).ion();
            if(kind==Reaction.Ionisation.Kind.ACID&&charge!=TagKind.Ion.ANION)throw new IllegalArgumentException("ion: an acid's ion is an anion, and "+ion+" is "+charge.name().toLowerCase(java.util.Locale.ROOT));
            if(kind==Reaction.Ionisation.Kind.BASE&&charge!=TagKind.Ion.CATION)throw new IllegalArgumentException("ion: a base's ion is a cation, and "+ion+" is "+charge.name().toLowerCase(java.util.Locale.ROOT));
        }
        var bromley=l.has("bromley")?java.util.OptionalDouble.of(number(l,"bromley")):java.util.OptionalDouble.empty();
        return new Reaction.Ionisation(kind,volatileId,ion,number(l,"constant_at_reference"),number(l,"reference_kelvin"),number(l,"slope_kelvin"),bool(l,"strong"),bromley);
    }
    /**
     * The speciation records against the components (WP4b-1): each acid's or base's volatile is a compound of the catalog, at
     * most one record names a volatile, and at most one is water's own product. A refusal names the record and the field.
     */
    static void checkIonisation(Reaction r,Set<String> components,Map<String,String> seen) {
        if(!(r.law() instanceof Reaction.Ionisation law))return;
        // Water's own product is keyed by a name no compound id can take (ids start with a letter).
        String key=law.kind()==Reaction.Ionisation.Kind.WATER?"#water":law.volatileId();
        if(law.kind()!=Reaction.Ionisation.Kind.WATER&&!components.contains(key))throw new IllegalArgumentException("law.volatile: unknown compound "+key);
        var before=seen.putIfAbsent(key,r.id());
        if(before!=null)throw new IllegalArgumentException(law.kind()==Reaction.Ionisation.Kind.WATER?"law.kind: a second water record, after "+before
                :"law.volatile: "+key+" already has the record "+before);
    }
    /**
     * An equilibrium record against the catalog's speciation records (WP4d-1): each used tag is an account, the ion of an
     * acid's or a base's {@code ionisation} record, and the two are one base's and one acid's. A refusal names the field.
     */
    /**
     * An account record against the components and the other records (WPK-2): its compound is a component, no other
     * account names it, and its tag is no acid's or base's ion (those are the ionising compounds' accounts) nor another
     * account record's. A refusal names the field.
     */
    static void checkAccount(Reaction r,Set<String> components,List<Reaction> reactions,Map<String,String> seen) {
        if(!(r.law() instanceof Reaction.Account law))return;
        if(!components.contains(law.compound()))throw new IllegalArgumentException("law.compound: unknown compound "+law.compound());
        var before=seen.putIfAbsent(law.compound(),r.id());
        if(before!=null)throw new IllegalArgumentException("law.compound: "+law.compound()+" already has the account "+before);
        String tag=r.uses().getFirst().tag();
        for(var other:reactions) {
            if(other.law() instanceof Reaction.Ionisation ion&&tag.equals(ion.ion()))throw new IllegalArgumentException("uses[0].tag: "+tag+" is the ion of "+other.id()+", an ionising compound's account");
            if(other!=r&&other.law() instanceof Reaction.Account&&tag.equals(other.uses().getFirst().tag()))throw new IllegalArgumentException("uses[0].tag: "+tag+" is already the account of "+other.id());
        }
    }
    /** A {@code cracking} law (T1, {@link Reaction.Cracking}); a refusal names the field. Its compounds are checked by {@link #checkCracking}. */
    static Reaction.Cracking readCracking(JsonObject l) {
        for(var key:l.keySet())if(!List.of("type","size_rate","reference_kelvin","activation_kelvin","scale","gas_share","size_exponent","gas","lightest_liquid","heat_joule_per_mole_made","heat_joule_per_mole_hydrogen").contains(key))
            throw new IllegalArgumentException(key+": unknown field");
        var size=object(l,"size_rate");double linear,offset;
        try {
            for(var key:size.keySet())if(!List.of("linear","offset").contains(key))throw new IllegalArgumentException(key+": unknown field");
            linear=number(size,"linear");offset=number(size,"offset");
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("size_rate."+invalid.getMessage(),invalid); }
        var gas=readGas(l,"gas",List.of("compound","share","saturated"));
        return new Reaction.Cracking(linear,offset,number(l,"reference_kelvin"),number(l,"activation_kelvin"),number(l,"scale"),number(l,"gas_share"),
                number(l,"size_exponent"),gas,text(l,"lightest_liquid"),number(l,"heat_joule_per_mole_made"),l.has("heat_joule_per_mole_hydrogen")?number(l,"heat_joule_per_mole_hydrogen"):0);
    }
    /** The list {@code name} of compounds with their shares by mass, each with at most the fields {@code keys}; a refusal names the entry and the field. */
    private static List<Reaction.Cracking.Gas> readGas(JsonObject l,String name,List<String> keys) {
        var gas=new ArrayList<Reaction.Cracking.Gas>();var list=array(l,name);
        for(int k=0;k<list.size();k++) {
            try {
                if(!list.get(k).isJsonObject())throw new IllegalArgumentException("expected an object");
                var e=list.get(k).getAsJsonObject();
                for(var key:e.keySet())if(!keys.contains(key))throw new IllegalArgumentException(key+": unknown field");
                String compound=text(e,"compound");
                gas.add(new Reaction.Cracking.Gas(compound,number(e,"share"),e.has("saturated")?text(e,"saturated"):compound));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(name+"["+k+"]."+invalid.getMessage(),invalid); }
        }
        return gas;
    }
    /** The keys of a {@code catalytic} law block; any other is refused. */
    private static final List<String> CATALYTIC_KEYS=List.of("type","family","consumes","part","makes","direct_share","constant","reference_kelvin","activation_joule_per_mole",
            "hydrogen_order","hydrogen_reference_concentration","ratio_power","hydrogen_sulfide_constant","hydrogen_sulfide_reference_kelvin","hydrogen_sulfide_heat",
            "nitrogen_constant","size","hydrogen_per_unit","hydrogen_direct","hydrogen_hydrogenation","heat_joule_per_mole_hydrogen","reference_catalyst",
            "bound","becomes","carried","saturation","kernel");
    /**
     * A {@code catalytic} law ({@link Reaction.Catalytic}); a refusal names the field. Every key is read by name and an
     * unknown one is refused. The tags it names ({@code consumes}, {@code part}, {@code becomes}, {@code carried}, the
     * bound's holders, saturation's {@code taken}) are tags of {@code tags}; its compound and reference catalyst are checked
     * by {@link #checkCatalytic}. Optional numbers read 0 where absent; {@code size} is {@code "own"} or
     * {@code {"diameter_metres": d}}.
     */
    static Reaction.Catalytic readCatalytic(JsonObject l,Map<String,TagKind> tags) {
        for(var key:l.keySet())if(!CATALYTIC_KEYS.contains(key))throw new IllegalArgumentException(key+": unknown field");
        var family=TagKind.parse(Reaction.Catalytic.Family.class,"family",text(l,"family"));
        java.util.function.Function<String,Optional<String>> tag=key->{
            if(!l.has(key))return Optional.empty();
            try { return Optional.of(reactionTag(tags,text(l,key))); }
            catch (RuntimeException invalid) { throw new IllegalArgumentException(key+"."+invalid.getMessage(),invalid); }
        };
        java.util.function.ToDoubleFunction<String> optional=key->l.has(key)?number(l,key):0;
        var consumes=tag.apply("consumes");var part=tag.apply("part");var becomes=tag.apply("becomes");
        Optional<String> makes=l.has("makes")?Optional.of(text(l,"makes")):Optional.empty();
        Reaction.Catalytic.Size size;
        var s=l.get("size");
        if(s==null)throw new IllegalArgumentException("size: required");
        if(s.isJsonPrimitive()&&s.getAsJsonPrimitive().isString()) {
            if(!s.getAsString().equals("own"))throw new IllegalArgumentException("size: expected own or an object with diameter_metres, got "+s.getAsString());
            size=Reaction.Catalytic.Size.own();
        } else if(s.isJsonObject()) {
            var d=s.getAsJsonObject();
            try {
                for(var key:d.keySet())if(!key.equals("diameter_metres"))throw new IllegalArgumentException(key+": unknown field");
                size=Reaction.Catalytic.Size.fixed(number(d,"diameter_metres"));
            } catch (RuntimeException invalid) { String m=invalid.getMessage();throw new IllegalArgumentException(m!=null&&m.startsWith("size")?m:"size."+m,invalid); }
        } else throw new IllegalArgumentException("size: expected own or an object with diameter_metres");
        Optional<Reaction.Catalytic.Bound> bound=Optional.empty();
        if(l.has("bound")) {
            var b=object(l,"bound");
            try {
                for(var key:b.keySet())if(!List.of("capacity","holders").contains(key))throw new IllegalArgumentException(key+": unknown field");
                var holders=strings(b,"holders");for(String h:holders)reactionTag(tags,h);
                bound=Optional.of(new Reaction.Catalytic.Bound(number(b,"capacity"),holders));
            } catch (RuntimeException invalid) { String m=invalid.getMessage();throw new IllegalArgumentException(m!=null&&m.startsWith("bound.")?m:"bound."+m,invalid); }
        }
        List<String> carried=new ArrayList<>();
        if(l.has("carried"))try { for(String c:strings(l,"carried"))carried.add(reactionTag(tags,c)); }
            catch (RuntimeException invalid) { String m=invalid.getMessage();throw new IllegalArgumentException(m!=null&&m.startsWith("carried")?m:"carried."+m,invalid); }
        Optional<Reaction.Catalytic.Saturation> saturation=Optional.empty();
        if(l.has("saturation")) {
            var t=object(l,"saturation");
            try {
                for(var key:t.keySet())if(!List.of("power","heat_joule_per_mole_hydrogen","half_kelvin","half_fugacity_pascal","reference_hydrogen_pascal","taken").contains(key))
                    throw new IllegalArgumentException(key+": unknown field");
                saturation=Optional.of(new Reaction.Catalytic.Saturation(number(t,"power"),number(t,"heat_joule_per_mole_hydrogen"),number(t,"half_kelvin"),
                        number(t,"half_fugacity_pascal"),number(t,"reference_hydrogen_pascal"),reactionTag(tags,text(t,"taken"))));
            } catch (RuntimeException invalid) { String m=invalid.getMessage();throw new IllegalArgumentException(m!=null&&m.startsWith("saturation.")?m:"saturation."+m,invalid); }
        }
        Optional<Reaction.Catalytic.Kernel> kernel=Optional.empty();
        if(l.has("kernel")) {
            var k=object(l,"kernel");
            try {
                for(var key:k.keySet())if(!List.of("reference_boiling_kelvin","ammonia_weight","light_end").contains(key))throw new IllegalArgumentException(key+": unknown field");
                kernel=Optional.of(new Reaction.Catalytic.Kernel(number(k,"reference_boiling_kelvin"),number(k,"ammonia_weight"),readGas(k,"light_end",List.of("compound","share"))));
            } catch (RuntimeException invalid) { String m=invalid.getMessage();throw new IllegalArgumentException(m!=null&&m.startsWith("kernel.")?m:"kernel."+m,invalid); }
        }
        return new Reaction.Catalytic(family,consumes,part,makes,number(l,"direct_share"),number(l,"constant"),number(l,"reference_kelvin"),number(l,"activation_joule_per_mole"),
                number(l,"hydrogen_order"),optional.applyAsDouble("hydrogen_reference_concentration"),optional.applyAsDouble("ratio_power"),
                optional.applyAsDouble("hydrogen_sulfide_constant"),optional.applyAsDouble("hydrogen_sulfide_reference_kelvin"),optional.applyAsDouble("hydrogen_sulfide_heat"),
                optional.applyAsDouble("nitrogen_constant"),size,optional.applyAsDouble("hydrogen_per_unit"),optional.applyAsDouble("hydrogen_direct"),
                optional.applyAsDouble("hydrogen_hydrogenation"),number(l,"heat_joule_per_mole_hydrogen"),text(l,"reference_catalyst"),bound,becomes,carried,saturation,kernel);
    }
    /**
     * A {@code catalytic} record against the components and the catalyst designs: its compound is a component and its
     * reference catalyst a design of {@code designs}. A refusal names the field.
     */
    static void checkCatalytic(Reaction r,Set<String> components,Map<String,TagKind> tags,Set<String> designs) {
        if(!(r.law() instanceof Reaction.Catalytic law))return;
        if(law.part().isPresent()&&!tags.get(law.part().get()).partOf().equals(law.consumes()))
            throw new IllegalArgumentException("law.part: "+law.part().get()+" is no part of "+law.consumes().orElse("nothing"));
        if(law.consumes().isPresent()&&tags.get(law.consumes().get()).part())throw new IllegalArgumentException("law.consumes: "+law.consumes().get()+" is a part; name its parent and the part");
        for(var c:law.carried())if(!tags.get(c).part())throw new IllegalArgumentException("law.carried: "+c+" is no part tag");
        if(law.makes().isPresent()&&!components.contains(law.makes().get()))throw new IllegalArgumentException("law.makes: unknown compound "+law.makes().get());
        if(law.kernel().isPresent())for(var g:law.kernel().get().lightEnd())if(!components.contains(g.compound()))throw new IllegalArgumentException("law.kernel.light_end: unknown compound "+g.compound());
        if(!designs.contains(law.referenceCatalyst()))throw new IllegalArgumentException("law.reference_catalyst: unknown catalyst design "+law.referenceCatalyst());
    }
    /** A {@code cracking} record (T1) against the components: each gas compound, what it is saturated to and the lightest liquid are components. */
    static void checkCracking(Reaction r,Set<String> components) {
        if(!(r.law() instanceof Reaction.Cracking law))return;
        for(int k=0;k<law.gas().size();k++)if(!components.contains(law.gas().get(k).compound()))
            throw new IllegalArgumentException("law.gas["+k+"].compound: unknown compound "+law.gas().get(k).compound());
        for(int k=0;k<law.gas().size();k++)if(!components.contains(law.gas().get(k).saturated()))
            throw new IllegalArgumentException("law.gas["+k+"].saturated: unknown compound "+law.gas().get(k).saturated());
        if(!components.contains(law.lightestLiquid()))throw new IllegalArgumentException("law.lightest_liquid: unknown compound "+law.lightestLiquid());
    }
    /** A {@code degradation} record against the components: its amine is one. */
    static void checkDegradation(Reaction r,Set<String> components) {
        if(r.law() instanceof Reaction.Degradation law&&!components.contains(law.amine()))throw new IllegalArgumentException("law.amine: unknown compound "+law.amine());
    }
    /** A {@code kinetic} law (CK-1, {@link Reaction.Kinetic}); a refusal names the field. Its compounds are checked by {@link #checkKinetic}. */
    static Reaction.Kinetic readKinetic(JsonObject l,SolidMaterialCatalog solids) {
        String phase=text(l,"phase");
        switch(phase) {
            case "gas"->{
                if(l.has("branches"))throw new IllegalArgumentException("branches: only a surface step has branches");
                for(var key:l.keySet())if(!List.of("type","mechanism","phase","species","pre_exponential","temperature_exponent","activation_kelvin","orders","reversible","fitted_from_kelvin").contains(key))
                    throw new IllegalArgumentException(key+": unknown field");
                var orders=new ArrayList<Reaction.Kinetic.Order>();var list=array(l,"orders");
                for(int k=0;k<list.size();k++) {
                    try {
                        if(!list.get(k).isJsonObject())throw new IllegalArgumentException("expected an object");
                        var e=list.get(k).getAsJsonObject();
                        for(var key:e.keySet())if(!List.of("compound","order").contains(key))throw new IllegalArgumentException(key+": unknown field");
                        orders.add(new Reaction.Kinetic.Order(text(e,"compound"),number(e,"order")));
                    } catch (RuntimeException invalid) { throw new IllegalArgumentException("orders["+k+"]."+invalid.getMessage(),invalid); }
                }
                return new Reaction.Kinetic(Reaction.Kinetic.Phase.GAS,null,List.of(kineticSpecies(l,"species")),number(l,"pre_exponential"),number(l,"temperature_exponent"),
                        number(l,"activation_kelvin"),orders,bool(l,"reversible"),number(l,"fitted_from_kelvin"),null,Double.NaN,Double.NaN,kineticMechanism(l));
            }
            case "surface"->{
                for(var key:l.keySet())if(!List.of("type","phase","solid","species","branches","branch_ratio","rate_mol_per_m2_second_bar","activation_kelvin","driving","reversible").contains(key))
                    throw new IllegalArgumentException(key+": unknown field");
                String solid=text(l,"solid");
                if(!solids.materials().containsKey(solid))throw new IllegalArgumentException("solid: unresolved "+solid+", not a solids record");
                boolean species=l.has("species"),branched=l.has("branches");
                if(species==branched)throw new IllegalArgumentException("species: a surface step has species or branches, one of them");
                var branches=new ArrayList<List<Reaction.Kinetic.Species>>();
                if(species)branches.add(kineticSpecies(l,"species"));
                else {
                    var list=array(l,"branches");
                    for(int k=0;k<list.size();k++) {
                        try {
                            if(!list.get(k).isJsonObject())throw new IllegalArgumentException("expected an object");
                            var b=list.get(k).getAsJsonObject();
                            for(var key:b.keySet())if(!key.equals("species"))throw new IllegalArgumentException(key+": unknown field");
                            branches.add(kineticSpecies(b,"species"));
                        } catch (RuntimeException invalid) { throw new IllegalArgumentException("branches["+k+"]."+invalid.getMessage(),invalid); }
                    }
                }
                double branchConstant=Double.NaN,branchKelvin=Double.NaN;
                if(l.has("branch_ratio")) {
                    if(!branched)throw new IllegalArgumentException("branch_ratio: only a step with branches");
                    var r=object(l,"branch_ratio");
                    try {
                        for(var key:r.keySet())if(!List.of("pre_exponential","activation_kelvin").contains(key))throw new IllegalArgumentException(key+": unknown field");
                        branchConstant=number(r,"pre_exponential");branchKelvin=number(r,"activation_kelvin");
                    } catch (RuntimeException invalid) { throw new IllegalArgumentException("branch_ratio."+invalid.getMessage(),invalid); }
                } else if(branched)throw new IllegalArgumentException("branch_ratio: required field");
                return new Reaction.Kinetic(Reaction.Kinetic.Phase.SURFACE,solid,branches,number(l,"rate_mol_per_m2_second_bar"),0,number(l,"activation_kelvin"),List.of(),
                        bool(l,"reversible"),Double.NaN,text(l,"driving"),branchConstant,branchKelvin);
            }
            default->throw new IllegalArgumentException("phase: expected gas or surface, got "+phase);
        }
    }
    /** A gas step's {@code mechanism} (T4): {@code combustion} (the default) or {@code cracking}. */
    private static Reaction.Kinetic.Mechanism kineticMechanism(JsonObject l) {
        if(!l.has("mechanism"))return Reaction.Kinetic.Mechanism.COMBUSTION;
        String name=text(l,"mechanism");
        return switch(name){case "combustion"->Reaction.Kinetic.Mechanism.COMBUSTION;case "cracking"->Reaction.Kinetic.Mechanism.CRACKING;
            default->throw new IllegalArgumentException("mechanism: expected combustion or cracking, got "+name);};
    }
    private static List<Reaction.Kinetic.Species> kineticSpecies(JsonObject o,String key) {
        var out=new ArrayList<Reaction.Kinetic.Species>();var list=array(o,key);
        for(int k=0;k<list.size();k++) {
            try {
                if(!list.get(k).isJsonObject())throw new IllegalArgumentException("expected an object");
                var e=list.get(k).getAsJsonObject();
                for(var name:e.keySet())if(!List.of("compound","coefficient").contains(name))throw new IllegalArgumentException(name+": unknown field");
                out.add(new Reaction.Kinetic.Species(text(e,"compound"),number(e,"coefficient")));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(key+"["+k+"]."+invalid.getMessage(),invalid); }
        }
        return out;
    }
    /** The elements of a step or a branch balance to this, atoms per mole of the step. */
    static final double KINETIC_BALANCE=1e-12;
    /**
     * A {@code kinetic} record (CK-1) against the components: each compound has an ideal-gas thermochemistry (CK-0) and a
     * formula, the solid has its thermochemistry under its id, and each step or branch balances its elements (the solid is
     * one carbon). A refusal names the field.
     */
    static void checkKinetic(Reaction r,Map<String,IdealGasThermo> idealGas,Map<String,Map<String,Double>> elements) {
        if(!(r.law() instanceof Reaction.Kinetic law))return;
        boolean surface=law.phase()==Reaction.Kinetic.Phase.SURFACE;
        if(surface&&!idealGas.containsKey(law.solid()))throw new IllegalArgumentException("law.solid: "+law.solid()+" has no carbon_thermochemistry");
        for(int b=0;b<law.branches().size();b++) {
            String label=law.branches().size()>1?"law.branches["+b+"].species":"law.species";
            var sum=new TreeMap<String,Double>();if(surface)sum.put("C",-1.0);
            var branch=law.branches().get(b);
            for(int k=0;k<branch.size();k++) {
                var s=branch.get(k);
                if(!idealGas.containsKey(s.compound())||!elements.containsKey(s.compound()))
                    throw new IllegalArgumentException(label+"["+k+"].compound: "+s.compound()+" is no component with an ideal-gas thermochemistry");
                for(var e:elements.get(s.compound()).entrySet())sum.merge(e.getKey(),s.coefficient()*e.getValue(),Double::sum);
            }
            for(var e:sum.entrySet())if(Math.abs(e.getValue())>KINETIC_BALANCE)
                throw new IllegalArgumentException(label+": the elements do not balance, "+e.getKey()+" "+e.getValue()+" per mole");
        }
    }
    static void checkEquilibrium(Reaction r,List<Reaction> reactions) {
        if(!(r.law() instanceof Reaction.Equilibrium))return;
        var kinds=new ArrayList<Reaction.Ionisation.Kind>();
        for(int k=0;k<r.uses().size();k++) {
            String tag=r.uses().get(k).tag();Reaction.Ionisation.Kind kind=null;
            for(var other:reactions)if(other.law() instanceof Reaction.Ionisation law&&law.kind()!=Reaction.Ionisation.Kind.WATER&&tag.equals(law.ion()))kind=law.kind();
            if(kind==null)throw new IllegalArgumentException("uses["+k+"].tag: "+tag+" is no account, the ion of no acid's or base's ionisation record");
            kinds.add(kind);
        }
        if(!kinds.contains(Reaction.Ionisation.Kind.ACID)||!kinds.contains(Reaction.Ionisation.Kind.BASE))
            throw new IllegalArgumentException("uses: an equilibrium record uses one base's ion and one acid's, got "+r.uses().get(0).tag()+" and "+r.uses().get(1).tag());
    }
    private static String reactionTag(Map<String,TagKind> tags,String tag) {
        if(!tags.containsKey(tag))throw new IllegalArgumentException("tag: unknown tag "+tag+", not a solutes record");
        return tag;
    }
    /** A window's phase: absent, or {@code required} ({@code free_water} may also be {@code forbidden}, read by the caller). */
    private static boolean requiredPhase(JsonObject w,String key) {
        if(!w.has(key))return false;
        String value=text(w,key);
        if(!value.equals("required"))throw new IllegalArgumentException(key+(key.equals("free_water")?": expected required, forbidden or absent, got ":": expected required or absent, got ")+value);
        return true;
    }
    /** A dataset's {@code corrosion} sub-record ({@link Corrosion}); a refusal names the field. */
    static Corrosion readCorrosion(JsonObject o) {
        try {
            return new Corrosion(number(o,"sulfur_mass_percent"),number(o,"acid_number"),number(o,"fouling"),bool(o,"estimated"),text(o,"source"),revision(o,"revision"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("corrosion."+invalid.getMessage(),invalid); }
    }
    /**
     * A dataset's {@code content} sub-record ({@link Content}); a refusal names the field, {@code content.<tag>} for a
     * tag's value. Every key but {@code estimated}, {@code source} and {@code revision} is a tag the pseudocomponents carry,
     * with the distribution {@code profile}; its value lies in [0, the tag's {@code maximum_per_kg_carrier}]. An optional
     * {@code holdup_weight} (no tag) is finite and above 0; absent it reads 1.
     */
    static Content readContent(JsonObject o,Map<String,TagKind> tags) {
        try {
            var values=new TreeMap<String,Double>();
            double holdup=1;
            if(o.has("holdup_weight")) {
                holdup=number(o,"holdup_weight");
                if(!(holdup>0)||Double.isInfinite(holdup))throw new IllegalArgumentException("holdup_weight: must be finite and above 0");
            }
            // The hydrogen the cut's aromatics can take, kg per kg (no tag).
            double saturable=0;
            if(o.has("saturable_hydrogen")) {
                saturable=number(o,"saturable_hydrogen");
                if(!(saturable>=0&&saturable<=1))throw new IllegalArgumentException("saturable_hydrogen: must lie in [0, 1] kg per kg");
            }
            for(String key:o.keySet()) {
                if(key.equals("estimated")||key.equals("source")||key.equals("revision")||key.equals("holdup_weight")||key.equals("saturable_hydrogen"))continue;
                var tag=tags.get(key);
                if(tag==null)throw new IllegalArgumentException(key+": unknown tag");
                if(!tag.carriers().contains(TagKind.Carrier.PSEUDOCOMPONENTS))throw new IllegalArgumentException(key+": the tag has no carrier pseudocomponents");
                if(tag.distribution()!=TagKind.Distribution.PROFILE)throw new IllegalArgumentException(key+": the tag's distribution is "+TagKind.jsonName(tag.distribution())+", it has no profile");
                double value=number(o,key);
                // A part's value is its share of its parent on this dataset.
                if(tag.part()) { if(!(value>=0&&value<=1))throw new IllegalArgumentException(key+": a part's share of "+tag.partOf().get()+" must lie in [0, 1]"); }
                else if(!(value>=0&&value<=tag.maximumPerKgCarrier()))throw new IllegalArgumentException(key+": must lie in [0, "+tag.maximumPerKgCarrier()+"] kg per kg");
                values.put(key,value);
            }
            // The parts of one parent sum to at most 1 of it on this dataset.
            var shares=new TreeMap<String,Double>();
            for(var entry:values.entrySet()){var tag=tags.get(entry.getKey());if(tag.part())shares.merge(tag.partOf().get(),entry.getValue(),Double::sum);}
            for(var entry:shares.entrySet())if(entry.getValue()>1)throw new IllegalArgumentException("parts of "+entry.getKey()+": their shares sum to "+entry.getValue()+", above 1");
            // A sum group's members (WP3b) sum to at most its maximum on this dataset.
            var sums=new TreeMap<String,Double>();
            for(var entry:values.entrySet()){var tag=tags.get(entry.getKey());if(tag.sumGroup()!=null)sums.merge(tag.sumGroup(),entry.getValue(),Double::sum);}
            for(var entry:sums.entrySet()) {
                double maximum=tags.values().stream().filter(t->entry.getKey().equals(t.sumGroup())).findFirst().orElseThrow().sumMaximum();
                if(entry.getValue()>maximum)throw new IllegalArgumentException("sum group "+entry.getKey()+": its tags sum to "+entry.getValue()+" kg per kg, above its maximum "+maximum);
            }
            return new Content(values,bool(o,"estimated"),text(o,"source"),revision(o,"revision"),holdup,saturable);
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("content."+invalid.getMessage(),invalid); }
    }
    /**
     * Package {@code packageId}'s default solute contents, kg of tag per kg of compound, {@code [tag index][conserved index]}
     * on the tag axis ({@link #tags}) and the fluid network's conserved order (its components, then the water): each
     * dataset's {@link Content}, 0 where it states none; the water's column is 0. Aliases: where a dataset has a
     * {@link Corrosion} and its {@code content} does not state the tag, {@code sulfur} is {@code sulfur_mass_percent / 100}
     * and {@code acid} is {@code acid_number * 1e-3} (mg KOH per g to kg per kg). A new array on every call.
     */
    public double[][] contentProfile(String packageId) {
        var raw=rawContentProfile(packageId);
        return com.wormzjl.icheme.science.solute.ContentProfile.parts(raw,partParents(),raw);
    }
    /** Each tag's parent index on the tag axis ({@link #tags}), -1 for a whole tag. */
    private int[] partParents() {
        var out=new int[tags.size()];
        for(int t=0;t<out.length;t++)out[t]=tags.get(t).part()?tagIndex(tags.get(t).partOf().get()):-1;
        return out;
    }
    /** {@link #contentProfile} with each part's row its share of its parent, as the datasets state it. */
    private double[][] rawContentProfile(String packageId) {
        var keys=datasetKeys(packageId);var out=new double[tags.size()][conservedComponents(packageId).size()];
        int sulfur=tagIndex("sulfur"),acid=tagIndex("acid");
        for(int k=0;k<keys.size();k++) {
            var content=contents.get(keys.get(k));var c=corrosion.get(keys.get(k));
            if(content!=null)for(var entry:content.values().entrySet())out[tagIndex(entry.getKey())][k]=entry.getValue();
            if(c!=null&&sulfur>=0&&(content==null||!content.values().containsKey("sulfur")))out[sulfur][k]=c.sulfurMassPercent()/100;
            if(c!=null&&acid>=0&&(content==null||!content.values().containsKey("acid")))out[acid][k]=c.acidNumber()*1e-3;
        }
        return out;
    }
    /**
     * Package {@code packageId}'s holdup weights on its conserved axis ({@link #conservedComponents}): each dataset's
     * {@link Content#holdupWeight}, 1 for a compound with no content record and for the water. What a
     * {@link TagKind.Distribution#HOLDUP} tag is spread by, beside the cuts' mass. A new array on every call.
     */
    public double[] holdupWeights(String packageId) {
        var keys=datasetKeys(packageId);var out=new double[conservedComponents(packageId).size()];
        Arrays.fill(out,1);
        for(int k=0;k<keys.size();k++){var content=contents.get(keys.get(k));if(content!=null)out[k]=content.holdupWeight();}
        return out;
    }
    /**
     * Package {@code packageId}'s saturable hydrogen on its conserved axis ({@link #conservedComponents}): each dataset's
     * {@link Content#saturableHydrogen}, kg per kg; 0 for a compound with no content record and for the water. A new array on
     * every call.
     */
    public double[] saturableHydrogen(String packageId) {
        var keys=datasetKeys(packageId);var out=new double[conservedComponents(packageId).size()];
        for(int k=0;k<keys.size();k++){var content=contents.get(keys.get(k));if(content!=null)out[k]=content.saturableHydrogen();}
        return out;
    }
    /**
     * The cracking species of package {@code packageId} (T1): its conserved list ({@link #conservedComponents}), each with the
     * carbon and hydrogen of its formula ({@link #formulas}, 0 where it has none), its molar mass in kg/mol and whether it is a
     * cut ({@code petroleum_fraction}, as the tag axis takes it). The water is last: not a cut.
     */
    public List<com.wormzjl.icheme.science.reaction.Cracking.Species> crackingSpecies(String packageId) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var atoms=formulas(packageId);
        int carbon=FORMULA_ELEMENTS.indexOf("C"),hydrogen=FORMULA_ELEMENTS.indexOf("H");
        var out=new ArrayList<com.wormzjl.icheme.science.reaction.Cracking.Species>();
        for(int k=0;k<names.size();k++) {
            boolean water=k==names.size()-1;
            double molarMass=water?p.water().molarMass():p.properties().get(p.components().indexOf(names.get(k))).molecularWeight();
            out.add(new com.wormzjl.icheme.science.reaction.Cracking.Species(names.get(k),atoms[k][carbon],atoms[k][hydrogen],molarMass,!water&&name(names.get(k)).kind().equals("petroleum_fraction")));
        }
        return List.copyOf(out);
    }
    /** The cracking table (T1) of the catalog's {@code cracking} record on package {@code packageId}'s species; none without a record. Nothing reads it yet outside tests (T2). */
    public Optional<com.wormzjl.icheme.science.reaction.Cracking.Table> crackingTable(String packageId) {
        for(var r:reactions)if(r.law() instanceof Reaction.Cracking law)return Optional.of(com.wormzjl.icheme.science.reaction.Cracking.of(law,crackingSpecies(packageId)));
        return Optional.empty();
    }
    /** A compound's {@link Corrosion} in a package: the {@code corrosion} of the dataset the package takes for it; none for the water. */
    public Optional<Corrosion> corrosion(String packageId,String componentId) {
        return Optional.ofNullable(corrosion.get(recordKey(packageId,componentId)));
    }
    /**
     * Package {@code packageId}'s {@link Corrosion} sulfur, wt% (mass percent, not a fraction), in the fluid network's
     * conserved order (its components, then the water): 0 where the record has no {@code corrosion} sub-record. A compound
     * with sulfur in its formula takes the formula's in the integrity laws' standard.
     */
    public double[] sulfurShares(String packageId) { return corrosionValues(packageId,0); }
    /** As {@link #sulfurShares}: the acid numbers, mg KOH/g. */
    public double[] acidNumbers(String packageId) { return corrosionValues(packageId,1); }
    /** As {@link #sulfurShares}: the fouling numbers, m²K/W. */
    public double[] foulingNumbers(String packageId) { return corrosionValues(packageId,2); }
    private double[] corrosionValues(String packageId,int value) {
        var out=new double[conservedComponents(packageId).size()];var keys=datasetKeys(packageId);
        for(int k=0;k<keys.size();k++){var c=corrosion.get(keys.get(k));out[k]=c==null?0:value==0?c.sulfurMassPercent():value==1?c.acidNumber():c.fouling();}
        return out;
    }
    /** A compound's {@link Hazard} in a package: the {@code hazard} of the dataset the package takes for it; none for the water. */
    public Optional<Hazard> hazard(String packageId,String componentId) {
        return Optional.ofNullable(hazards.get(recordKey(packageId,componentId)));
    }
    /** A compound's {@link Flammability} in a package: the {@code flammability} of the dataset the package takes for it; none for the water. */
    public Optional<Flammability> flammability(String packageId,String componentId) {
        return Optional.ofNullable(flammability.get(recordKey(packageId,componentId)));
    }
    /**
     * Package {@code packageId}'s toxic reference concentrations as mole fractions (the {@link Hazard} reference, ppm times
     * 1e-6) in the fluid network's conserved order (its components, then the water): 0 where the record has no
     * {@link Hazard.Channel#TOXIC} hazard. The pollution field's toxic index divides by them (plan section 2).
     */
    public double[] toxicReferences(String packageId) { return references(packageId,Hazard.Channel.TOXIC); }
    /** As {@link #toxicReferences}, for the {@link Hazard.Channel#CORROSIVE} channel. */
    public double[] corrosiveReferences(String packageId) { return references(packageId,Hazard.Channel.CORROSIVE); }
    private double[] references(String packageId,Hazard.Channel channel) {
        var out=new double[conservedComponents(packageId).size()];var keys=datasetKeys(packageId);
        for(int k=0;k<keys.size();k++){var h=hazards.get(keys.get(k));out[k]=h!=null&&h.channel()==channel?h.referencePpm()*1e-6:0;}
        return out;
    }
    /**
     * Package {@code packageId}'s lower flammability limits, volume fractions, in the fluid network's conserved order (its
     * components, then the water): 0 where the record has no {@link Flammability}. The combustible index divides by them
     * (Le Chatelier, plan section 2).
     */
    public double[] lowerFlammabilityLimits(String packageId) {
        var out=new double[conservedComponents(packageId).size()];var keys=datasetKeys(packageId);
        for(int k=0;k<keys.size();k++){var f=flammability.get(keys.get(k));out[k]=f==null?0:f.lowerLimit();}
        return out;
    }
    /**
     * Package {@code packageId}'s critical temperatures, K, in the fluid network's conserved order (its components, then the
     * water): each dataset's PR78 constant, NaN for a record without one; the water's from its water model. A spill's
     * volatile share reads them ({@code HazardStandard}).
     */
    public double[] criticalTemperatures(String packageId) { return critical(packageId,0); }
    /** As {@link #criticalTemperatures}: the critical pressures, Pa. */
    public double[] criticalPressures(String packageId) { return critical(packageId,1); }
    /**
     * As {@link #criticalTemperatures}: the acentric factors. The water model gives none, so the water's is its definition
     * on the model's own saturation line, {@code -log10(p_s(0.7 T_c)/p_c) - 1} (0.344).
     */
    public double[] acentricFactors(String packageId) { return critical(packageId,2); }
    private double[] critical(String packageId,int constant) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var out=new double[names.size()];
        for(int k=0;k<names.size()-1;k++) {
            var pr=p.properties().get(p.components().indexOf(names.get(k))).pr();
            out[k]=pr==null?Double.NaN:constant==0?pr.criticalTemperature():constant==1?pr.criticalPressure():pr.acentricFactor();
        }
        var w=p.water();
        out[out.length-1]=constant==0?w.criticalTemperature():constant==1?w.criticalPressure()
                :-com.wormzjl.icheme.science.math.DeterministicMath.log10(com.wormzjl.icheme.science.thermo.water.WagnerPruss.pressure(
                        WaterRecords.constants(w),0.7*w.criticalTemperature())/w.criticalPressure())-1;
        return out;
    }
    /** The record keys of a package's components other than the water, in the conserved order. */
    private List<String> datasetKeys(String packageId) {
        var p=requirePackage(packageId);var names=conservedComponents(packageId);var out=new ArrayList<String>(names.size()-1);
        for(int k=0;k<names.size()-1;k++)out.add("properties/"+p.properties().get(p.components().indexOf(names.get(k))).id());
        return out;
    }
    /** A dataset's {@code models.pr78.alpha} ({@link MathiasCopeman}); a refusal names the field. */
    static MathiasCopeman readAlpha(JsonObject o) {
        try {
            String type=text(o,"type");
            if(!type.equals(MathiasCopeman.TYPE))throw new IllegalArgumentException("type: expected "+MathiasCopeman.TYPE+", got "+type);
            return new MathiasCopeman(numbers(o,"coefficients"));
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("models.pr78.alpha."+invalid.getMessage(),invalid); }
    }
    /**
     * A record's {@code group_counts} sub-record ({@link GroupCounts}) by scheme; a refusal names the field. Names of scheme
     * {@value ModifiedUnifac#SCHEME} must be subgroups of every such table the catalog holds (and it must hold one), names of
     * {@value Eppr78Groups#SCHEME} groups of {@link Eppr78Groups}.
     */
    static Map<String,GroupCounts> readGroupCounts(JsonObject o,Map<String,ModifiedUnifac> tables) {
        try {
            if(o.isEmpty())throw new IllegalArgumentException("at least one scheme required");
            var result=new TreeMap<String,GroupCounts>();
            for(String scheme:o.keySet()) {
                try {
                    JsonObject entry=object(o,scheme),counts=object(entry,"counts");
                    var map=new TreeMap<String,Integer>();
                    for(String name:counts.keySet()) {
                        if(scheme.equals(Eppr78Groups.SCHEME))Eppr78Groups.require(name);
                        else if(scheme.equals(ModifiedUnifac.SCHEME)) {
                            if(tables.isEmpty())throw new IllegalArgumentException("counts: no group_interactions record of scheme "+ModifiedUnifac.SCHEME+" names the subgroups");
                            for(var table:new TreeMap<>(tables).values())if(table.subgroup(name).isEmpty())
                                throw new IllegalArgumentException("counts: unknown subgroup "+name+" (table "+table.id()+")");
                        } else throw new IllegalArgumentException("unknown group scheme (expected "+ModifiedUnifac.SCHEME+" or "+Eppr78Groups.SCHEME+")");
                        var value=counts.get(name);
                        if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("counts."+name+": expected a positive integer");
                        double count=value.getAsDouble();
                        if(count!=Math.rint(count)||count<1||count>1000)throw new IllegalArgumentException("counts."+name+": expected a positive integer");
                        map.put(name,(int)count);
                    }
                    result.put(scheme,new GroupCounts(scheme,map,bool(entry,"estimated"),text(entry,"source"),revision(entry,"revision")));
                } catch (RuntimeException invalid) { throw new IllegalArgumentException(scheme+"."+invalid.getMessage(),invalid); }
            }
            return result;
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("group_counts."+invalid.getMessage(),invalid); }
    }
    /**
     * A compound's group counts in a package by scheme: the {@code group_counts} of the dataset the package takes for it, or of
     * the package's water model for the water; empty where the record has none.
     */
    public Map<String,GroupCounts> groupCounts(String packageId,String componentId) {
        return groupData.counts().getOrDefault(recordKey(packageId,componentId),Map.of());
    }
    /** A gas's Henry constant in water in a package: the {@code henry_in_water} of the dataset the package takes for it. */
    public Optional<HenryConstant> henryInWater(String packageId,String componentId) {
        return Optional.ofNullable(groupData.henry().get(recordKey(packageId,componentId)));
    }
    /** The modified UNIFAC (Dortmund) tables by record id ({@code group_interactions} records of that scheme). */
    public Map<String,ModifiedUnifac> modifiedUnifacTables() { return groupData.tables(); }
    /** A polar compound's homomorph in a package: the {@code homomorph} of the dataset the package takes for it. */
    public Optional<Homomorph> homomorph(String packageId,String componentId) {
        return Optional.ofNullable(groupData.homomorphs().get(recordKey(packageId,componentId)));
    }
    /** A dataset's {@code homomorph} sub-record ({@link Homomorph}); a refusal names the field. */
    static Homomorph readHomomorph(JsonObject o,String owner,Map<String,MaterialName> names,Map<String,String> defaults) {
        try {
            var h=new Homomorph(text(o,"component"),text(o,"source"),revision(o,"revision"));
            require(names,h.component(),"component");
            if(h.component().equals(owner))throw new IllegalArgumentException("component: a compound is not its own homomorph");
            if(!defaults.containsKey(h.component()))throw new IllegalArgumentException("component: "+h.component()+" has no default dataset");
            return h;
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("homomorph."+invalid.getMessage(),invalid); }
    }
    /** The cache of {@link DerivedPairs} for this catalog and its views. */
    DerivedPairs.Cache derivedPairCache() { return derivedPairs; }
    /** The default dataset of a compound (the property record its component record names), empty when it names none. */
    Optional<Property> defaultProperty(String componentId) {
        String id=records.defaults().get(componentId);
        return Optional.ofNullable(id==null?null:records.properties().get(id));
    }
    /** The group counts of a dataset by scheme, by its record id; empty where it has none. */
    Map<String,GroupCounts> propertyGroupCounts(String propertyId) { return groupData.counts().getOrDefault("properties/"+propertyId,Map.of()); }
    /** The declared revision of a property record (dataset); public for the derived contract's water identity (W3a D6). */
    public String propertyRevision(String propertyId) {
        String revision=records.propertyRevisions().get(propertyId);
        if(revision==null)throw new IllegalArgumentException("Unknown property record: "+propertyId);
        return revision;
    }
    /** The group-contribution k_ij(T) matrices ({@code group_interactions} records other than activity tables) by record id. */
    Map<String,GroupInteractionMatrix> groupInteractionMatrices() { return records.matrices(); }
    /**
     * An authored pair of a package: the first of its method's pair libraries that names it, with that library's
     * {@code id@revision}, and its constant {@code kij}; or a pair the package's group-contribution rule resolves
     * ({@code rule} non-null, {@code kij} 0), whose token also names the rule's group matrix.
     */
    record AuthoredPair(double kij,GroupContributionInteractions.Pair rule,List<String> tokens) {
        AuthoredPair { tokens=List.copyOf(tokens); }
    }
    /**
     * The authored pairs among a package's compounds, keyed {@code i * n + j} ({@code i < j}, package order), as
     * {@link #build} resolves them: the method's pair libraries in order, the first that names a pair giving it, then the
     * pairs of a group-contribution rule. Refused for a lens of one inference, which has no definition.
     */
    Map<Integer,AuthoredPair> authoredPairs(String packageId) {
        var p=requirePackage(packageId);var definition=definitions.get(packageId);
        if(definition==null)throw new IllegalArgumentException("Package "+packageId+" is a lens of one inference; it has no pair libraries");
        var ids=p.components();int n=ids.size();var result=new TreeMap<Integer,AuthoredPair>();
        for(String library:definition.method().interactions()) {
            JsonObject interaction=records.libraries().get(library);String token=library+"@"+text(interaction,"revision");
            for(var value:array(interaction,"pairs")) {
                JsonObject pair=value.getAsJsonObject();int i=ids.indexOf(text(pair,"first")),j=ids.indexOf(text(pair,"second"));
                if(i<0||j<0||!definition.method().model().equals("pr78"))continue;
                result.putIfAbsent(Math.min(i,j)*n+Math.max(i,j),new AuthoredPair(number(pair,"kij"),null,List.of(token)));
            }
            if(interaction.has("rule")&&p.groupContributions()!=null) {
                var matrix=records.matrices().get(text(object(interaction,"rule"),"group_interactions"));
                for(var pair:p.groupContributions().pairs())result.putIfAbsent(pair.first()*n+pair.second(),
                        new AuthoredPair(0.0,pair,List.of(token,matrix.id()+"@"+matrix.revision())));
            }
        }
        return result;
    }
    /** The record key of a compound of a package: {@code properties/<dataset id>}, or {@code water/<id>} for the water. */
    private String recordKey(String packageId,String componentId) {
        var p=requirePackage(packageId);String id=p.canonicalId(Objects.requireNonNull(componentId,"componentId"));
        int index=p.components().indexOf(id);
        if(index>=0)return "properties/"+p.properties().get(index).id();
        if(id.equals("Water"))return "water/"+waterModels.get(packageId);
        throw new IllegalArgumentException("Component is outside package: "+componentId);
    }
    private static void validateInteractions(JsonObject o,Map<String,MaterialName> names,Map<String,GroupInteractionMatrix> matrices) {
        String model=text(o,"model"); text(o,"source"); revision(o,"revision");
        if(!Set.of("pr78","nrtl").contains(model)) throw new IllegalArgumentException("Unknown interaction model");
        if(o.has("rule")) {
            // A group-contribution rule resolves, per package, every pair without an explicit constant (P3 E-PPR78).
            if(!model.equals("pr78"))throw new IllegalArgumentException("rule: a group-contribution kij rule needs model pr78");
            JsonObject rule=object(o,"rule");String type=text(rule,"type");
            if(!type.equals(GroupContributionInteractions.RULE_EPPR78))throw new IllegalArgumentException("rule.type: expected "+GroupContributionInteractions.RULE_EPPR78+", got "+type);
            require(matrices,text(rule,"group_interactions"),"rule.group_interactions");
        }
        var seen=new HashSet<String>();
        for(var value:array(o,"pairs")) {
            JsonObject p=value.getAsJsonObject(); String a=text(p,"first"),b=text(p,"second"); require(names,a,"first"); require(names,b,"second");
            if(a.equals(b) || !seen.add(pairKey(a,b))) throw new IllegalArgumentException("Duplicate/self interaction pair");
            if(model.equals("pr78")) number(p,"kij"); else nrtl(p);
        }
    }
    private static Validity validity(JsonObject o) {
        try {
            String evidence=text(o,"evidence");
            double tmin=positive(o,"temperature_min_kelvin"),tmax=positive(o,"temperature_max_kelvin");range(tmin,tmax,"temperature");
            double pmin=positive(o,"pressure_min_pascal"),pmax=positive(o,"pressure_max_pascal");range(pmin,pmax,"pressure");
            return new Validity(tmin,tmax,pmin,pmax,evidence);
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("fluid_domain: "+invalid.getMessage(),invalid); }
    }
    private static NrtlPair nrtl(JsonObject p) {
        double min=positive(p,"temperature_min_kelvin"),max=positive(p,"temperature_max_kelvin"); range(min,max,"NRTL temperature");
        double alpha=number(p,"alpha"); if(alpha<0 || alpha>1) throw new IllegalArgumentException("NRTL alpha must be in [0,1]");
        return new NrtlPair(text(p,"first"),text(p,"second"),number(p,"a12"),number(p,"b12_kelvin"),number(p,"a21"),number(p,"b21_kelvin"),alpha,min,max);
    }
    private static String pairKey(String a,String b) { return a.compareTo(b)<0?a+"/"+b:b+"/"+a; }
    private static Map<String,JsonObject> group(Map<String,Map<String,JsonObject>> groups,String key) { return groups.getOrDefault(key,Map.of()); }
    private static <T> T require(Map<String,T> map,String id,String field) { T v=map.get(id); if(v==null)throw new IllegalArgumentException(field+": unresolved "+id);return v; }
    private static void range(double a,double b,String field) { if(a>=b)throw new IllegalArgumentException(field+": invalid range"); }
    /** An array of exactly {@code count} finite numbers. */
    private static List<Double> counted(JsonObject o,String key,int count) {
        var r=numbers(o,key);
        if(r.size()!=count)throw new IllegalArgumentException(key+": expected "+count+" coefficients/amounts");return r;
    }
    private static void checked(Map<JsonObject,String> origins,JsonObject o,Runnable action) { try{action.run();}catch(RuntimeException e){throw error(origins.get(o),e);} }
    private static IllegalArgumentException error(String path,RuntimeException e) { return new IllegalArgumentException(path+": "+e.getMessage(),e); }
    /** Classpath loader shared by standalone tools and regression tests. */
    public static MaterialCatalog bundled() { return Bundled.INSTANCE; }
    private static final class Bundled {
        static final MaterialCatalog INSTANCE=load();
        static MaterialCatalog load() {
            var resources=new LinkedHashMap<String,String>();
            for(var path:JsonParser.parseString(read("materials-index.json")).getAsJsonArray()) {
                String key=path.getAsString();
                if(!key.matches("data/[a-z0-9_.-]+/materials/[a-z0-9_./-]+\\.json")||key.contains("..")||resources.putIfAbsent(key,read(key))!=null)
                    throw new IllegalArgumentException("Invalid or duplicate material index entry: "+key);
            }
            return parse(resources);
        }
        static String read(String path) {
            try(InputStream in=MaterialCatalog.class.getClassLoader().getResourceAsStream(path)) {
                if(in==null)throw new IllegalArgumentException("Missing bundled material resource "+path);
                return new String(in.readAllBytes(),StandardCharsets.UTF_8);
            }catch(IOException e){throw new UncheckedIOException(path,e);}
        }
    }
    /**
     * A property method (kind {@code methods}): the model, the ideal-gas source ({@code fit}, the datasets'
     * {@code shifted_polynomial_5}, or {@code spine}, the reference spines), the pair libraries in priority order, the
     * policy for a pair none of them names, the water model, the column's pressure range, the liquid-mixture correction
     * and advisory evidence. Any package may combine it with any compounds.
     */
    private record Method(String id,String revision,String model,boolean spine,List<String> interactions,String missing,
            String water,double minimumPressure,double maximumPressure,List<String> evidence,LiquidMixtureCorrection.Rule mixture,LiquidParticles particles) {
        Method { interactions=List.copyOf(interactions); evidence=List.copyOf(evidence); }
        /**
         * The method's token in an identity: its physics fields, never its id or its record's revision (owner decision D7,
         * 2026-11-04), so adding a pair library for other compounds moves no package. The libraries that give a pair, the
         * datasets and the water model are tokens of their own.
         */
        String identity() {
            return "method=model:"+model+",ideal-gas:"+(spine?"spine":"fit")+",missing-interactions:"+missing
                    +",pressure-pascal:"+plain(minimumPressure)+".."+plain(maximumPressure)
                    +(mixture.revision()==null?"":",liquid-mixture:"+mixture.revision())
                    +(particles==null?"":",liquid-particles:"+particles.revision());
        }
        private static String plain(double value) { return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString(); }
        static Method read(JsonObject o,Map<String,JsonObject> libraries,Map<String,Water> waters) {
            String id=text(o,"id"), model=text(o,"model"), policy=text(o,"missing_interactions"), idealGas=text(o,"ideal_gas");
            if (!Set.of("pr78","nrtl").contains(model)) throw new IllegalArgumentException("Unsupported model: " + model);
            if (!Set.of("zero","error").contains(policy) || model.equals("nrtl") && !policy.equals("error"))
                throw new IllegalArgumentException("Invalid missing_interactions policy");
            if (!Set.of("fit","spine").contains(idealGas)) throw new IllegalArgumentException("ideal_gas: expected fit or spine, got "+idealGas);
            var ids=strings(o,"interactions");
            if (new HashSet<>(ids).size()!=ids.size()) throw new IllegalArgumentException("interactions: a pair library is named twice");
            int rules=0;
            for (String library : ids) {
                var record=require(libraries,library,"interactions");
                if (!model.equals(text(record,"model"))) throw new IllegalArgumentException("Interaction model mismatch: "+library);
                if (record.has("rule")) {
                    rules++;
                    if (!idealGas.equals("spine")) throw new IllegalArgumentException("interactions: "+library+" carries a group-contribution rule, which decomposes each compound by its reference spine's groups, and this method takes no spines");
                }
            }
            if (rules>1) throw new IllegalArgumentException("interactions: at most one pair library may carry a group-contribution rule");
            String water=text(o,"water_model"); require(waters,water,"water_model");
            double pmin=positive(o,"pressure_min_pascal"), pmax=positive(o,"pressure_max_pascal"); range(pmin,pmax,"pressure");
            var evidence=o.has("advisory_evidence")?strings(o,"advisory_evidence"):List.<String>of();
            // The record's own revision() accessor hides the statically imported reader; name it by its class. The
            // liquid-mixture term declares its own revision, which the identity names.
            return new Method(id,JsonFields.revision(o,"revision"),model,idealGas.equals("spine"),ids,policy,water,pmin,pmax,evidence,
                    LiquidMixtureCorrection.Rule.read(o),LiquidParticles.read(o));
        }
    }
    /** One compound of a package after {@code extends}: its dataset and, for a method with spines, the spine it names. */
    private record Entry(String component,String properties,String spine) {}
    /** Package compound lists: a package's own after its {@code extends} parent's, each with its dataset. */
    private static final class Entries {
        private Entries() {}
        static Map<String,List<Entry>> resolve(Map<String,JsonObject> packages,Map<JsonObject,String> origins,Map<String,String> defaults) {
            var resolved=new HashMap<String,List<Entry>>();
            for(String id:packages.keySet())resolve(id,packages,resolved,new LinkedHashSet<>(),origins,defaults);
            return resolved;
        }
        private static List<Entry> resolve(String id,Map<String,JsonObject> packages,Map<String,List<Entry>> resolved,
                Set<String> visiting,Map<JsonObject,String> origins,Map<String,String> defaults) {
            if(resolved.containsKey(id))return resolved.get(id);
            var row=packages.get(id); if(row==null)throw new IllegalArgumentException("extends: missing package "+id);
            if(!visiting.add(id))throw new IllegalArgumentException(origins.get(row)+": extends: cycle "+visiting+" -> "+id);
            try {
                var entries=new ArrayList<Entry>();
                if(row.has("extends"))entries.addAll(resolve(text(row,"extends"),packages,resolved,visiting,origins,defaults));
                for(var value:array(row,"components")) {
                    Entry entry;
                    if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString()) {
                        String component=value.getAsString(); entry=new Entry(component,defaults.get(component),null);
                    } else if(value.isJsonObject()) {
                        var o=value.getAsJsonObject(); String component=text(o,"id");
                        entry=new Entry(component,o.has("properties")?text(o,"properties"):defaults.get(component),o.has("spine")?text(o,"spine"):null);
                    } else throw new IllegalArgumentException("components: expected a compound id or an object with its id");
                    if(entry.properties()==null)throw new IllegalArgumentException("components: "+entry.component()+" has no default dataset; name its properties");
                    entries.add(entry);
                }
                var result=List.copyOf(entries); resolved.put(id,result); return result;
            } catch(RuntimeException invalid) { throw new IllegalArgumentException(origins.get(row)+": "+invalid.getMessage(),invalid); }
            finally { visiting.remove(id); }
        }
    }
    /** The records a package is built from, after validation: what {@link #build} reads. */
    private record Records(Map<String,MaterialName> names,Map<String,Property> properties,Map<String,String> propertyRevisions,
            Map<String,Water> waters,Map<String,JsonObject> libraries,
            Map<String,GroupInteractionMatrix> matrices,Map<String,ReferenceSpine> spines,Map<String,List<String>> spinesByComponent,
            Map<String,CrystalReference> crystals,Map<String,String> aliases,Map<String,AssayRecord> assays,
            Map<String,Validity> propertyValidity,Map<String,Map<ViscosityCorrelation.Phase,ViscosityCorrelation>> viscosities,
            FluidData fluidData,Map<String,String> defaults) {
        Records {
            defaults=Map.copyOf(defaults); names=Map.copyOf(names); properties=Map.copyOf(properties); propertyRevisions=Map.copyOf(propertyRevisions);
            waters=Map.copyOf(waters); libraries=Map.copyOf(libraries); matrices=Map.copyOf(matrices);
            spines=Map.copyOf(spines); crystals=Map.copyOf(crystals); aliases=Map.copyOf(aliases); assays=Map.copyOf(assays);
            propertyValidity=Map.copyOf(propertyValidity); viscosities=Map.copyOf(viscosities);
            var byComponent=new HashMap<String,List<String>>(); spinesByComponent.forEach((k,v)->byComponent.put(k,List.copyOf(v)));
            spinesByComponent=Map.copyOf(byComponent);
        }
    }
    /**
     * What a package is built from: its id and own revision, the leading token of its identity (its method's physics
     * fields; neither a package record's nor a method record's own revision is in any identity), its method, its compounds with their datasets, the crystals it admits and
     * its evidence. A restricted view
     * ({@link #restrict}) keeps the package's definition with fewer compounds.
     */
    private record Definition(String id,String revision,List<String> head,Method method,List<Entry> entries,List<String> crystals,List<String> evidence) {
        Definition { head=List.copyOf(head); entries=List.copyOf(entries); crystals=List.copyOf(crystals); evidence=List.copyOf(evidence); }
    }
    /** A built package with its liquid-mixture correction and its fluid envelope (null when a compound's dataset declares none). */
    private record Built(Package pack,LiquidMixtureCorrection liquidMixture,Validity envelope) {}
    /**
     * Builds the package of {@code d} from the records: the one place a package, its pairs and its identity are made, for
     * the loader and a restricted view. {@code parent}, when given, is the package {@code d} restricts:
     * the view keeps its column range (the fluid envelope stays the parent's by its id). {@code assays} are the assay
     * records to apply.
     */
    private static Built build(Records r,Definition d,Package parent,Map<String,AssayRecord> assays) {
        String id=d.id(); Method method=d.method(); var resolved=d.entries();
        List<String> ids=resolved.stream().map(Entry::component).toList(), refs=resolved.stream().map(Entry::properties).toList();
        // A package is at most the world list (the axis less water): an island of the network package carries at most 64 of them.
        if (ids.isEmpty() || ids.size()>MaterialAxis.MAX_CONSERVED_COMPONENTS-1 || new HashSet<>(ids).size()!=ids.size())
            throw new IllegalArgumentException("components: expected 1 to "+(MaterialAxis.MAX_CONSERVED_COMPONENTS-1)+" distinct compounds, got "+ids);
        var ps=new ArrayList<Property>();
        // The column's admission range: the temperatures every member dataset covers, at the method's pressures.
        double tmin=0,tmax=Double.POSITIVE_INFINITY;
        for(int i=0;i<ids.size();i++) {
            require(r.names(),ids.get(i),"component"); Property p=require(r.properties(),refs.get(i),"property");
            if(!p.component().equals(ids.get(i)) || method.model().equals("pr78") && p.pr()==null) throw new IllegalArgumentException("Property/model does not match component " + ids.get(i));
            // D6, one ideal-gas source per species: a method with a reference spine takes every compound's ideal gas from
            // it, a method without one from the dataset's shifted_polynomial_5 fit.
            if(p.cp().isEmpty() && !method.spine())
                throw new IllegalArgumentException("Property "+p.id()+" has no ideal_gas_cp: a method without a reference spine needs a shifted_polynomial_5 fit for "+ids.get(i));
            if(!p.cp().isEmpty() && method.spine())
                throw new IllegalArgumentException("Property "+p.id()+" carries ideal_gas_cp in a method with a reference spine: one ideal-gas source per species (D6), "+ids.get(i));
            tmin=Math.max(tmin,p.minimumTemperature()); tmax=Math.min(tmax,p.maximumTemperature());
            ps.add(p);
        }
        if(parent!=null) { tmin=parent.minimumTemperature(); tmax=parent.maximumTemperature(); }
        else if(!(tmax>tmin))throw new IllegalArgumentException("temperature: the member datasets share no temperature range");
        double pmin=parent==null?method.minimumPressure():parent.minimumPressure(),pmax=parent==null?method.maximumPressure():parent.maximumPressure();
        var spineIds=new ArrayList<String>(); var spineRecords=new ArrayList<ReferenceSpine>();
        for(int i=0;i<ids.size();i++) {
            String named=resolved.get(i).spine();
            if(!method.spine()) {
                if(named!=null)throw new IllegalArgumentException("spine: method "+method.id()+" takes the datasets' fits, not the reference spine "+named);
                continue;
            }
            String spineId=named;
            if(spineId==null) {
                var candidates=r.spinesByComponent().getOrDefault(ids.get(i),List.of());
                if(candidates.size()!=1)throw new IllegalArgumentException("spine: "+ids.get(i)+" has "+candidates.size()+" reference-spine records; name one");
                spineId=candidates.getFirst();
            }
            var spine=require(r.spines(),spineId,"spine");
            if(!spine.component().equals(ids.get(i)))throw new IllegalArgumentException("spine: "+spine.id()+" is for "+spine.component()+", not component "+ids.get(i));
            double difference=Math.abs(spine.molarMass()/ps.get(i).molecularWeight()-1);
            if(difference>1e-4)throw new IllegalArgumentException("spine: molar mass of "+spine.id()+" ("+spine.molarMass()+" kg/mol) differs from property "
                    +ps.get(i).id()+" ("+ps.get(i).molecularWeight()+" kg/mol) by "+difference+" relative, above 1e-4");
            spineIds.add(spine.id()); spineRecords.add(spine);
        }
        var liquidMixture=method.mixture().on(ids);
        // The method's pair libraries in order: the first that names a pair gives its value; pairs outside the package are
        // skipped. Only libraries that give a pair on this axis enter the identity, so a library for other compounds moves
        // nothing here.
        double[][] matrix=new double[ids.size()][ids.size()]; var nrtl=new ArrayList<NrtlPair>(); var seen=new HashSet<String>();
        boolean[][] constant=new boolean[ids.size()][ids.size()];
        var contributing=new ArrayList<String>(); JsonObject ruleLibrary=null;
        for(String library:method.interactions()) {
            JsonObject interaction=r.libraries().get(library); boolean contributed=false;
            for(var value:array(interaction,"pairs")) {
                JsonObject pair=value.getAsJsonObject(); String a=text(pair,"first"), b=text(pair,"second");
                int i=ids.indexOf(a),j=ids.indexOf(b); if(i<0 || j<0 || !seen.add(pairKey(a,b))) continue;
                constant[i][j]=constant[j][i]=true; contributed=true;
                if(method.model().equals("pr78")) matrix[i][j]=matrix[j][i]=number(pair,"kij");
                else {
                    NrtlPair n=nrtl(pair); if(tmin<n.minimumTemperature() || tmax>n.maximumTemperature()) throw new IllegalArgumentException("NRTL temperature validity: "+a+" / "+b+" in "+library); nrtl.add(n);
                }
            }
            if(interaction.has("rule"))ruleLibrary=interaction;
            if(contributed)contributing.add(library+"@"+text(interaction,"revision"));
        }
        GroupContributionInteractions groupContributions=null; String groupToken=null;
        if(ruleLibrary!=null) {
            // Every pair without an explicit constant is resolved by the group-contribution rule from the spines' group
            // counts; its constant matrix entry stays 0.0 and is not its kij (see Package).
            JsonObject rule=object(ruleLibrary,"rule"); var groupMatrix=require(r.matrices(),text(rule,"group_interactions"),"rule.group_interactions");
            groupContributions=GroupContributionInteractions.resolve(text(rule,"type"),groupMatrix,ids,spineRecords,constant);
            for(var pair:groupContributions.pairs())seen.add(pairKey(ids.get(pair.first()),ids.get(pair.second())));
            if(!groupContributions.pairs().isEmpty()) {
                String token=text(ruleLibrary,"id")+"@"+text(ruleLibrary,"revision"); if(!contributing.contains(token))contributing.add(token);
                groupToken=groupMatrix.id()+"@"+groupMatrix.revision();
            }
        }
        if(method.missing().equals("error")) for(int i=0;i<ids.size();i++) for(int j=i+1;j<ids.size();j++)
            if(!seen.contains(pairKey(ids.get(i),ids.get(j)))) throw new IllegalArgumentException("Missing interaction: " + ids.get(i)+" / "+ids.get(j));
        Map<String,String> packageAliases=new HashMap<>();
        for(var alias:r.aliases().entrySet())if(ids.contains(alias.getValue()))packageAliases.put(alias.getKey(),alias.getValue());
        Water water=require(r.waters(),method.water(),"water_model");
        // The package's envelope on the fluid network is the hull of its members' data ranges and the water model's triple
        // point, absent when a member declares none. Leaving it, or a component's range, never holds a state (owner rule
        // of 2026-10-16).
        var memberDomains=ps.stream().map(p->r.propertyValidity().get(p.id())).toList();
        Validity envelope=memberDomains.stream().allMatch(Objects::nonNull)?envelope(ids,memberDomains,water):null;
        var packageAssays=new HashMap<String,Assay>();
        for(var record:assays.values()) { var assay=record.on(ids,ps,id); if(assay!=null)packageAssays.put(record.id(),assay); }
        var rows=new ArrayList<List<Double>>(); for(double[] row:matrix) rows.add(Arrays.stream(row).boxed().toList());
        var crystalIds=d.crystals();
        // A crystal is anchored at its triple point to the package family's own liquid, on either ideal-gas source (E27).
        for(String crystalId:crystalIds) {
            var crystal=require(r.crystals(),crystalId,"crystals");
            if(!ids.contains(crystal.component()))throw new IllegalArgumentException("crystals: "+crystalId+" is for "+crystal.component()+", outside the package components");
        }
        // The column's identity: every record the package names for its phase physics, each by its declared revision,
        // checked as a token where the record was read (see Package).
        var identity=new ArrayList<>(d.head());
        identity.add("properties="+String.join(",",refs.stream().map(ref->ref+"@"+r.propertyRevisions().get(ref)).toList()));
        identity.add("interactions="+String.join(",",contributing));
        if(groupToken!=null)identity.add("group-interactions="+groupToken);
        identity.add("water="+method.water()+"@"+water.revision());
        var built=new Package(id,d.revision(),method.model(),ids,ps,rows,nrtl,packageAliases,packageAssays,water,tmin,tmax,pmin,pmax,d.evidence(),
                spineIds,crystalIds,groupContributions,String.join(";",identity));
        int longest=fluidIdentity(built,method.water(),r.viscosities(),r.crystals(),r.fluidData()).length();
        if(longest>MAX_IDENTITY)throw new IllegalArgumentException("the package's fluid identity is "+longest+" characters, above "+MAX_IDENTITY);
        return new Built(built,liquidMixture,envelope);
    }
    /**
     * An assay (kind {@code assays}): a composition by compound, independent of any package. It applies to every package
     * that holds its compounds with a non-zero amount; a compound it gives as zero may be absent.
     */
    private record AssayRecord(String id,String basis,Map<String,Double> amounts,double volumeScale,double amountTotal,
            double standardTemperature,double standardPressure,String origin,ContentSpec content) {
        AssayRecord { amounts=Map.copyOf(amounts); }
        static Map<String,AssayRecord> read(Map<String,JsonObject> records,Map<JsonObject,String> origins,Map<String,MaterialName> names,
                Map<String,FluidAppearance> appearances,Map<String,TagKind> tags) {
            var result=new HashMap<String,AssayRecord>();
            for(var a:records.values()) checked(origins,a,() -> {
                String id=text(a,"id");
                if(a.has("package"))throw new IllegalArgumentException("package: an assay is a composition by compound and applies to every package holding its compounds; remove the field");
                if(a.has("components")||a.has("amounts"))throw new IllegalArgumentException("components/amounts: give the composition as amounts_by_component");
                var sparse=object(a,"amounts_by_component"); var amounts=new LinkedHashMap<String,Double>(); double total=0;
                for(String component:sparse.keySet()) {
                    if(!names.containsKey(component))throw new IllegalArgumentException("amounts_by_component: unknown component "+component);
                    double amount=number(sparse,component); if(amount<0)throw new IllegalArgumentException("amounts_by_component: negative amount of "+component);
                    amounts.put(component,amount); total+=amount;
                }
                if(!(total>0)||!Double.isFinite(total))throw new IllegalArgumentException("Invalid assay components/amounts");
                String basis=text(a,"basis"); if(!Set.of("mole","mass","standard_liquid_volume").contains(basis)) throw new IllegalArgumentException("Unknown assay basis");
                boolean volume=basis.equals("standard_liquid_volume");
                appearances.put(id,readAppearance(a));
                var content=a.has("content")?ContentSpec.read(object(a,"content"),tags):null;
                result.put(id,new AssayRecord(id,basis,amounts,a.has("volume_scale")?positive(a,"volume_scale"):1,a.has("amount_total")?positive(a,"amount_total"):1,
                        volume?number(a,"standard_temperature_kelvin"):Double.NaN,volume?number(a,"standard_pressure_pascal"):Double.NaN,origins.get(a),content));
            });
            return result;
        }
        /** The assay on a package's axis, or null when the package lacks one of its non-zero compounds. */
        Assay on(List<String> axis,List<Property> properties,String packageId) {
            for(var amount:amounts.entrySet())if(amount.getValue()>0&&!axis.contains(amount.getKey()))return null;
            var ordered=new ArrayList<Double>();
            for(int i=0;i<axis.size();i++) {
                double amount=amounts.getOrDefault(axis.get(i),0.0); ordered.add(amount);
                var p=properties.get(i);
                if(amount>0&&basis.equals("standard_liquid_volume")&&(standardTemperature!=p.standardTemperature()||standardPressure!=p.standardPressure()))
                    throw new IllegalArgumentException(origin+": assay "+id+": density reference conditions differ from "+p.id()+" on package "+packageId);
            }
            return new Assay(id,basis,axis,ordered,volumeScale,amountTotal);
        }
    }
    /**
     * An assay's {@code content} block (plan 5.1): exactly one of {@code factors} (tag id to a factor on the default profile,
     * at least 0, only tags with the distribution {@code profile}; an absent tag has factor 1) or {@code targets} (whole-crude
     * values, here converted to kg per kg of crude by tag id; an absent key leaves its tag at factor 1, or at 0 for an
     * {@code holdup} tag, whose target stands on every cut by its holdup weight, {@link ContentProfile#holdup}). Exactly one map is
     * non-null.
     */
    private record ContentSpec(Map<String,Double> factors,Map<String,Double> targets) {
        /** A target key: its tag and its scale to kg per kg of crude. */
        private record Target(String tag,double scale) {}
        private static final Map<String,Target> TARGETS=Map.of(
                "sulfur_mass_percent",new Target("sulfur",.01),"nitrogen_mg_per_kg",new Target("nitrogen",1e-6),
                "nickel_mg_per_kg",new Target("nickel",1e-6),"vanadium_mg_per_kg",new Target("vanadium",1e-6),
                "asphaltenes_mass_percent",new Target("asphaltenes",.01),"resins_mass_percent",new Target("resins",.01),
                "acid_number",new Target("acid",1e-3));
        static ContentSpec read(JsonObject o,Map<String,TagKind> tags) {
            try {
                for(String key:o.keySet())if(!key.equals("factors")&&!key.equals("targets"))throw new IllegalArgumentException(key+": expected factors or targets");
                if(o.has("factors")==o.has("targets"))throw new IllegalArgumentException("factors/targets: exactly one of the two is required");
                if(o.has("factors")) {
                    var block=object(o,"factors");var factors=new TreeMap<String,Double>();
                    try {
                        for(String id:block.keySet()) {
                            var tag=tags.get(id);
                            if(tag==null)throw new IllegalArgumentException(id+": unknown tag");
                            if(tag.distribution()!=TagKind.Distribution.PROFILE)throw new IllegalArgumentException(id+": the tag's distribution is "+TagKind.jsonName(tag.distribution())+", it takes no factor");
                            if(tag.part())throw new IllegalArgumentException(id+": a part follows its parent "+tag.partOf().get()+", it takes no factor");
                            double factor=number(block,id);
                            if(factor<0)throw new IllegalArgumentException(id+": must not be negative");
                            factors.put(id,factor);
                        }
                    } catch (RuntimeException invalid) { throw new IllegalArgumentException("factors."+invalid.getMessage(),invalid); }
                    return new ContentSpec(Map.copyOf(factors),null);
                }
                var block=object(o,"targets");var targets=new TreeMap<String,Double>();
                try {
                    for(String key:block.keySet()) {
                        if(key.equals("chloride_mg_per_kg")||key.equals("hydrolysable_share"))continue;
                        var target=TARGETS.get(key);
                        if(target==null)throw new IllegalArgumentException(key+": unknown target");
                        targets.put(requireTag(tags,target.tag(),key),value(block,key)*target.scale());
                    }
                    if(block.has("hydrolysable_share")&&!block.has("chloride_mg_per_kg"))throw new IllegalArgumentException("hydrolysable_share: given without chloride_mg_per_kg");
                    if(block.has("chloride_mg_per_kg")) {
                        double chloride=value(block,"chloride_mg_per_kg")*1e-6,share=block.has("hydrolysable_share")?value(block,"hydrolysable_share"):0;
                        if(share>1)throw new IllegalArgumentException("hydrolysable_share: must lie in [0, 1]");
                        targets.put(requireTag(tags,"salt","chloride_mg_per_kg"),chloride*(1-share));
                        targets.put(requireTag(tags,"hydrolysable_chloride","chloride_mg_per_kg"),chloride*share);
                    }
                } catch (RuntimeException invalid) { throw new IllegalArgumentException("targets."+invalid.getMessage(),invalid); }
                return new ContentSpec(null,Map.copyOf(targets));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException("content."+invalid.getMessage(),invalid); }
        }
        private static String requireTag(Map<String,TagKind> tags,String tag,String key) {
            if(!tags.containsKey(tag))throw new IllegalArgumentException(key+": the catalog has no tag "+tag);
            return tag;
        }
        private static double value(JsonObject o,String key) {
            double v=number(o,key);
            if(v<0)throw new IllegalArgumentException(key+": must not be negative");
            return v;
        }
    }
    /**
     * An assay's contents on one package (plan 5.1, D13): {@code contents[tag][conserved]}, kg of tag per kg of the carrier,
     * on the tag axis and the package's conserved order; {@code reached}, per tag, the whole crude's value, kg per kg of
     * crude; {@code capped}, per tag, whether a carrier's cap cut the factor or the target off. The accessor gives a copy.
     */
    public record AssayContent(double[][] contents, double[] reached, boolean[] capped) {
        private AssayContent copy() {
            var rows=new double[contents.length][];for(int t=0;t<rows.length;t++)rows[t]=contents[t].clone();
            return new AssayContent(rows,reached.clone(),capped.clone());
        }
    }
    /**
     * The contents assay {@code assayId} gives on package {@code packageId} ({@link AssayContent}), from its {@code content}
     * block on the package's default profile ({@link #contentProfile}) and its own mass shares there; empty when the assay
     * states no content (its stocks then have the default contents, D8). Refuses an assay the package does not hold.
     */
    public Optional<AssayContent> assayContent(String packageId,String assayId) {
        var p=requirePackage(packageId);
        if(!p.assays().containsKey(assayId))throw new IllegalArgumentException("Unknown assay "+assayId+" for "+packageId);
        var content=assayContents.get(packageId).get(assayId);
        return content==null?Optional.empty():Optional.of(content.copy());
    }
    /** Every package's {@link AssayContent} of each assay it holds that carries a {@code content} block. */
    private Map<String,Map<String,AssayContent>> assayContents() {
        var out=new HashMap<String,Map<String,AssayContent>>();
        for(var p:packages.values()) {
            var byAssay=new HashMap<String,AssayContent>();
            for(String assayId:p.assays().keySet()) {
                var record=records.assays().get(assayId);
                if(record!=null&&record.content()!=null)byAssay.put(assayId,assayContent(p,assayId,record.content()));
            }
            out.put(p.id(),Map.copyOf(byAssay));
        }
        return Map.copyOf(out);
    }
    private AssayContent assayContent(Package p,String assayId,ContentSpec spec) {
        var axis=conservedComponents(p.id());int size=axis.size();
        // Mass shares on the conserved axis, by the presets' own route from the assay to mole fractions.
        var x=MaterialPresets.moleFractions(p,assayId);var w=new double[size];double total=0;
        for(int i=0;i<x.length;i++)total+=x[i]*p.properties().get(i).molecularWeight();
        for(int i=0;i<x.length;i++)w[axis.indexOf(p.components().get(i))]=x[i]*p.properties().get(i).molecularWeight()/total;
        // The cuts: the carriers of a holdup tag (a compound that is no cut and the water carry none).
        var cuts=new boolean[size];
        for(int k=0;k<size-1;k++){var name=names.get(axis.get(k));cuts[k]=name!=null&&name.kind().equals("petroleum_fraction");}
        var profile=rawContentProfile(p.id());var holdup=holdupWeights(p.id());int n=tags.size();var parents=partParents();
        var factors=new double[n];var caps=new double[n];var reached=new double[n];var capped=new boolean[n];
        for(int t=0;t<n;t++) {
            var tag=tags.get(t);caps[t]=tag.maximumPerKgCarrier();
            if(tag.distribution()!=TagKind.Distribution.PROFILE)continue;
            // A part follows its parent (below); its row here is its share, cut by nothing.
            if(tag.part()){factors[t]=1;caps[t]=1;continue;}
            if(spec.targets()!=null&&spec.targets().containsKey(tag.id())) {
                var fit=ContentProfile.fit(profile[t],w,spec.targets().get(tag.id()),caps[t]);
                factors[t]=fit.factor();reached[t]=fit.reached();capped[t]=fit.capped();
            } else {
                factors[t]=spec.factors()!=null?spec.factors().getOrDefault(tag.id(),1.):1;
                for(double value:profile[t])if(factors[t]*value>caps[t])capped[t]=true;
            }
        }
        var unbounded=ContentProfile.contents(profile,factors,caps);
        for(int t=0;t<n;t++) {
            var tag=tags.get(t);
            if(tag.distribution()==TagKind.Distribution.HOLDUP) {
                var spread=ContentProfile.holdup(w,cuts,holdup,spec.targets()==null?0:spec.targets().getOrDefault(tag.id(),0.),caps[t]);
                unbounded[t]=spread.row();capped[t]=spread.capped();
                reached[t]=ContentProfile.whole(unbounded[t],w);
            } else if(spec.targets()==null||!spec.targets().containsKey(tag.id())) reached[t]=ContentProfile.whole(unbounded[t],w);
        }
        // The sum groups' bound on each carrier (WP3b): a tag it cuts is capped and reaches what is left. No second fit.
        var groups=new String[n];var maxima=new double[n];
        for(int t=0;t<n;t++){groups[t]=tags.get(t).sumGroup();maxima[t]=tags.get(t).sumMaximum();}
        var bounded=ContentProfile.bounded(unbounded,groups,maxima);var contents=bounded.contents();
        for(int t=0;t<n;t++)if(bounded.cut()[t]){capped[t]=true;reached[t]=ContentProfile.whole(contents[t],w);}
        // Each part is its share times its parent as the assay left it, so the parent's factor, target, cap and group scale it.
        contents=ContentProfile.parts(contents,parents,unbounded);
        for(int t=0;t<n;t++)if(parents[t]>=0){reached[t]=ContentProfile.whole(contents[t],w);capped[t]=capped[parents[t]];}
        return new AssayContent(contents,reached,capped);
    }
    /**
     * A package's envelope on the fluid network: the hull of its members' data ranges, its lowest temperature no higher than
     * the water model's triple point, with evidence naming where each end comes from.
     */
    private static Validity envelope(List<String> ids,List<Validity> members,Water water) {
        double tmin=water.triplePoint(),tmax=0,pmin=Double.POSITIVE_INFINITY,pmax=0; String low="the water model's triple point",high="";
        for(int i=0;i<members.size();i++) {
            var v=members.get(i);
            if(v.minimumTemperature()<tmin){tmin=v.minimumTemperature();low=ids.get(i);}
            if(v.maximumTemperature()>tmax){tmax=v.maximumTemperature();high=ids.get(i);}
            pmin=Math.min(pmin,v.minimumPressure()); pmax=Math.max(pmax,v.maximumPressure());
        }
        return new Validity(tmin,tmax,pmin,pmax,"The hull of the member data ranges: from "+tmin+" K ("+low+") to "+tmax+" K ("+high
                +"), "+pmin+" Pa to "+pmax+" Pa; derived at load, never authored");
    }
    /** Validated, immutable reference data used by fluid EOS volume translation and dissolved-solute transport. */
    public static final class FluidData {
        public record VolumeReference(double temperatureKelvin,double pressurePascal,double molarVolumeCubicMetres) {}
        private final Map<String,VolumeReference> volumes;
        private final Map<String,ViscosityCorrelation> conditional;
        /** Each record's {@code type@revision} and the compounds it holds an entry for. */
        private final Map<String,Set<String>> revisions;
        private FluidData(Map<String,VolumeReference> volumes,Map<String,ViscosityCorrelation> conditional,Map<String,Set<String>> revisions) {
            this.volumes=Map.copyOf(volumes);this.conditional=Map.copyOf(conditional);
            var held=new TreeMap<String,Set<String>>();revisions.forEach((token,ids)->held.put(token,Set.copyOf(ids)));this.revisions=Collections.unmodifiableMap(held);
        }
        public Map<String,VolumeReference> volumeReferences(){return volumes;}
        public Map<String,ViscosityCorrelation> conditionalLiquidViscosities(){return conditional;}
        /**
         * The declared revisions of the fluid reference records that hold an entry for one of {@code compounds},
         * {@code type@revision} in sorted order: a record for other compounds moves nothing on them.
         */
        public String revision(Collection<String> compounds){
            return String.join(",",revisions.entrySet().stream().filter(e->e.getValue().stream().anyMatch(compounds::contains)).map(Map.Entry::getKey).toList());
        }
        static FluidData read(Map<String,JsonObject> records,Map<JsonObject,String> origins,Set<String> components) {
            var volumes=new HashMap<String,VolumeReference>();var curves=new HashMap<String,ViscosityCorrelation>();var revisions=new HashMap<String,Set<String>>();
            for(var row:records.values())try {
                String type=text(row,"type"),revision=text(row,"revision"),source=text(row,"source");
                var held=revisions.computeIfAbsent(type+"@"+token(revision,"revision"),unused->new HashSet<>());
                if(type.equals("liquid_volume_reference_points")) {
                    for(var entry:array(row,"points")) {
                        var point=entry.getAsJsonObject();String id=component(point,components);held.add(id);
                        text(point,"source");
                        var value=new VolumeReference(positive(point,"temperatureKelvin"),positive(point,"pressurePascal"),positive(point,"molarVolumeCubicMetres"));
                        if(volumes.putIfAbsent(id,value)!=null)throw new IllegalArgumentException("points: duplicate component "+id);
                    }
                } else if(type.equals("conditional_solute_log_tables")) {
                    double pressure=positive(row,"reference_pressure_pascal");
                    for(var entry:array(row,"curves")) {
                        var curve=entry.getAsJsonObject();String id=component(curve,components);held.add(id);
                        var t=numbers(curve,"temperatures_kelvin");var mu=numbers(curve,"viscosities_pascal_seconds");
                        if(t.size()<2||t.size()!=mu.size())throw new IllegalArgumentException("curves: temperature/value count mismatch");
                        var value=new ViscosityCorrelation(ViscosityCorrelation.Model.LOG_TABLE,t.getFirst(),t.getLast(),pressure,pressure,t.getFirst(),mu,List.of(),revision,source,true,t);
                        if(curves.putIfAbsent(id,value)!=null)throw new IllegalArgumentException("curves: duplicate component "+id);
                        if(curve.has("checks"))for(var check:array(curve,"checks")) {
                            var sample=check.getAsJsonObject();double temperature=positive(sample,"temperature_kelvin");positive(sample,"viscosity_pascal_seconds");
                            if(temperature<t.getFirst()||temperature>t.getLast())throw new IllegalArgumentException("checks: temperature outside sampled domain");
                        }
                    }
                } else throw new IllegalArgumentException("type: unsupported fluid reference record "+type);
            } catch(RuntimeException invalid) {throw new IllegalArgumentException(origins.get(row)+": "+invalid.getMessage(),invalid);}
            return new FluidData(volumes,curves,revisions);
        }
        private static String component(JsonObject row,Set<String> components){String id=text(row,"component");if(!components.contains(id))throw new IllegalArgumentException("component: unknown "+id);return id;}
    }
    /** Liquid render tint, independent of thermodynamic and optical properties. */
    public record FluidAppearance(int rgb, double transparency, boolean estimated) {
        public FluidAppearance {
            if (rgb < 0 || rgb > 0xFFFFFF) throw new IllegalArgumentException("appearance.color must be 24-bit RGB");
            if (!Double.isFinite(transparency) || transparency < 0 || transparency > 1)
                throw new IllegalArgumentException("appearance.transparency must be finite and between 0 and 1");
        }

        /** Packed AARRGGBB tint. Transparency 0 is opaque; 1 is invisible. */
        public int argb() { return ((int) Math.round((1 - transparency) * 255) << 24) | rgb; }

    }
}

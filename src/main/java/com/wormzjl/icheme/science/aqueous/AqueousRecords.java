package com.wormzjl.icheme.science.aqueous;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.JsonFields;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.TagKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;

/**
 * The records of the water chemistry (the kind {@code aqueous} of the material catalog, {@code data/icheme/materials/aqueous/}; batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_MODEL_PLAN.md
 * section 2.1): what an acid, a base and their ions are in water, for every column and vessel. {@link AqueousPlan} picks from
 * them what a system's compounds need and {@link AqueousLaw} solves it; neither knows a compound's name, so a new chemistry is
 * new records.
 *
 * <p>Seven types. A {@link Master} is a neutral compound with a total in the water. A {@link Species} is an ion written in masters:
 * {@code sum nu M + w H2O = ion + p H+}. A {@link Constant} is a constant over temperature. A {@link PairTerm} is one interaction
 * of the activity coefficients. A {@link StrongIon} is a charge that does not react. A
 * {@link Solid} is what a cold gas of its masters drops and an {@link Attack} how steel meets an amine; no solve reads either. {@link #parse} refuses an unknown field, an
 * id that names nothing, a charge that is not {@code -p}, and a constant that is not finite at 25 °C, by file and field.</p>
 */
public record AqueousRecords(Map<String, Master> masters, Map<String, Species> species, Map<String, Constant> constants,
                             Map<String, PairSet> pairs, Map<String, StrongIon> strongIons, Map<String, Solid> solids, Map<String, Attack> attacks, Hardness hardness) {
    /** The records' folder: their kind in the catalog. */
    public static final String FOLDER = "aqueous";

    /**
     * {@code ln K = a/T + b ln T + c + d T + e T^2}, with the printed row's scale in {@code c}: on mol, kg of water, K and Pa.
     *
     * @param sourceMinimumKelvin the range its source prints, to {@code sourceMaximumKelvin}; without end where it prints none. A
     *        fact of the source, which no solve reads: a model's range is its {@link PairSet}'s, whose terms were fitted with the
     *        constants as they stand
     */
    public record Constant(String id, String revision, String source, double a, double b, double c, double d, double e,
                           double sourceMinimumKelvin, double sourceMaximumKelvin) {
        public Constant {
            named(id, revision, source);
            if (!(sourceMinimumKelvin < sourceMaximumKelvin)) throw new IllegalArgumentException("source_minimum_kelvin: must be below source_maximum_kelvin");
            double at = a / 298.15 + b * DeterministicMath.log(298.15) + c + d * 298.15 + e * 298.15 * 298.15;
            if (!Double.isFinite(at)) throw new IllegalArgumentException("coefficients: not finite at 298.15 K");
        }

        double logarithm(double kelvin, double logKelvin) {
            return a / kelvin + b * logKelvin + c + d * kelvin + e * kelvin * kelvin;
        }

        public double at(double kelvin) { return DeterministicMath.exp(logarithm(kelvin, DeterministicMath.log(kelvin))); }
    }

    /**
     * A neutral compound with a total in water.
     *
     * @param henry the {@link Constant} of its Henry constant, Pa kg/mol; null for one that stays in the water
     * @param dissolves whether its molecule stands in the water. A strong acid's does not: its activity is its fugacity, atm
     * @param ionTag the solute tag its ions are counted by; null for none
     * @param bound the compound that holds one of it with one of an amine, by the amine's compound; empty for none
     * @param pairCap the total, mol/kg, up to which its pair terms are used as printed; above it they read the molalities of a
     *        water at the cap with the same ratios. Infinite for none
     * @param rate how fast it reacts with a gas on a tray, for a base that has one; else null
     * @param absorption how a tray's water takes it up, for a gas that reacts there; null for one that meets the gas film alone
     */
    public record Master(String id, String revision, String source, String compound, String henry, boolean dissolves, String ionTag,
                         Map<String, String> bound, double pairCap, Rate rate, Absorption absorption) {
        public Master {
            named(id, revision, source);
            Objects.requireNonNull(compound);
            bound = Map.copyOf(bound);
            if (!(pairCap > 0)) throw new IllegalArgumentException("pair_cap_mol_per_kg: must be above 0");
            if (!dissolves && henry != null) throw new IllegalArgumentException("henry: a master without a molecule in the water has none");
            if (absorption != null && (henry == null || rate != null)) throw new IllegalArgumentException("absorption: expected a gas with a Henry constant and no rate of its own");
        }
    }

    /**
     * How a gas reacts in the liquid film of a tray, read by its rate law: at the bases' {@link Rate}s, or at once and in both directions.
     *
     * @param diffusivity {@code d0, d1} of {@code D = d0 exp(d1 / T)} in water, m2/s
     * @param henry {@code h0, h1} of {@code h0 exp(h1 / T)}, Pa m3/mol, that the rates were fitted with; null for a gas at once, which takes the plan's
     */
    public record Absorption(String source, boolean atOnce, List<Double> diffusivity, List<Double> henry) {
        public Absorption {
            Objects.requireNonNull(source);
            diffusivity = List.copyOf(diffusivity);
            if (diffusivity.size() != 2 || !(diffusivity.get(0) > 0)) throw new IllegalArgumentException("absorption: diffusivity_m2_per_s: expected 2 numbers, the first above 0");
            if (atOnce != (henry == null)) throw new IllegalArgumentException("absorption: henry_pa_m3_per_mol: belongs to a gas at a rate, and to no other");
            if (henry != null) {
                henry = List.copyOf(henry);
                if (henry.size() != 2 || !(henry.get(0) > 0)) throw new IllegalArgumentException("absorption: henry_pa_m3_per_mol: expected 2 numbers, the first above 0");
            }
        }

        public double diffusivity(double kelvin) { return diffusivity.get(0) * DeterministicMath.exp(diffusivity.get(1) / kelvin); }
        public double henry(double kelvin) { return henry.get(0) * DeterministicMath.exp(henry.get(1) / kelvin); }
    }

    /**
     * A base's reaction with dissolved carbon dioxide and its solution's transport, read by the rate law of a tray. The rate constant,
     * m3/(mol s), is {@code constant exp(-activation / T)} on the free base or, where {@code zwitterion} is above 0, the
     * zwitterion form {@code 1 / (1/zwitterion + 1/(byBase [base] + byWater [water]))} at 298.15 K times
     * {@code exp(-activation (1/T - 1/298.15))}.
     *
     * @param kilogramsPerMole the base's molar mass in its source's fits
     * @param perMole the moles of the base one mole of carbon dioxide takes
     * @param diffusivity {@code d0, d1, d2} of {@code ln D = d0 + d1/T + d2 C}, m2/s, {@code C} in mol/m3
     * @param viscosity {@code a} to {@code g} of the solution's viscosity over water's (Weiland 1998, equation 5)
     */
    public record Rate(String source, double kilogramsPerMole, double constant, double activation, double zwitterion, double byBase, double byWater,
                       double perMole, List<Double> diffusivity, List<Double> viscosity) {
        public Rate {
            Objects.requireNonNull(source);
            diffusivity = List.copyOf(diffusivity); viscosity = List.copyOf(viscosity);
            if (!(kilogramsPerMole > 0)) throw new IllegalArgumentException("rate: kilograms_per_mole: must be above 0");
            if (!(perMole > 0)) throw new IllegalArgumentException("rate: per_mole_of_gas: must be above 0");
            if (constant > 0 == zwitterion > 0) throw new IllegalArgumentException("rate: expected constant or zwitterion, one of the two");
            if (diffusivity.size() != 3) throw new IllegalArgumentException("rate: diffusivity: expected 3 numbers");
            if (viscosity.size() != 7) throw new IllegalArgumentException("rate: viscosity: expected 7 numbers");
        }

        private static final double ZWITTERION_KELVIN = 298.15;

        /** Its rate constant at {@code kelvin}, with {@code free} mol of the base and {@code water} mol of water per m3. */
        public double at(double kelvin, double free, double water) {
            return zwitterion > 0
                    ? DeterministicMath.exp(-activation * (1 / kelvin - 1 / ZWITTERION_KELVIN)) / (1 / zwitterion + 1 / (byBase * free + byWater * water))
                    : constant * DeterministicMath.exp(-activation / kelvin);
        }

        /** Its diffusivity, m2/s, in a solution of {@code total} mol of bases per m3. */
        public double diffusivity(double kelvin, double total) {
            return DeterministicMath.exp(diffusivity.get(0) + diffusivity.get(1) / kelvin + diffusivity.get(2) * total);
        }

        /** The logarithm of a solution's viscosity over water's; {@code percent} the bases' mass percent without gas, {@code loading} mol/mol. */
        public double viscosity(double kelvin, double percent, double loading) {
            double a = viscosity.get(0), b = viscosity.get(1), c = viscosity.get(2), d = viscosity.get(3), e = viscosity.get(4), f = viscosity.get(5), g = viscosity.get(6);
            return ((a * percent + b) * kelvin + c * percent + d) * (loading * (e * percent + f * kelvin + g) + 1) * percent / (kelvin * kelvin);
        }
    }

    /**
     * An ion: the count of each master, the protons {@code p} it gave off (below 0: took up) and the waters {@code w} it took
     * up, its charge, its size in ångström and its constant as a product of {@link Constant}s to whole powers:
     * {@code a_ion = K a_w^w prod(a_M^nu) / a_H^p}. The hydrogen ion and hydroxide are species without a master.
     *
     * @param pairRange the ion's molality, mol/kg, up to which its pair terms hold; above it they extrapolate, and a solve says
     *        so. Infinite where the record states none
     */
    public record Species(String id, String revision, String source, Map<String, Integer> masters, int protons, int water, int charge,
                          double size, Map<String, Integer> constants, double pairRange) {
        public Species {
            named(id, revision, source);
            masters = Map.copyOf(masters); constants = Map.copyOf(constants);
            masters.forEach((m, count) -> { if (count < 1) throw new IllegalArgumentException("masters: " + m + " needs a count of 1 or more"); });
            constants.forEach((k, power) -> { if (power == 0) throw new IllegalArgumentException("constants: " + k + " to the power 0"); });
            if (charge != -protons) throw new IllegalArgumentException("charge: masters and water are neutral, so it is " + -protons + ", got " + charge);
            if (charge == 0) throw new IllegalArgumentException("charge: a species is an ion");
            if (water < 0) throw new IllegalArgumentException("water: must not be below 0");
            if (!(size >= 0) || Double.isInfinite(size)) throw new IllegalArgumentException("ion_size_angstrom: must be finite and not negative");
            if (!(pairRange > 0)) throw new IllegalArgumentException("pair_range_mol_per_kg: must be above 0");
        }
    }

    /** One symmetric interaction of two masters or species, kg/mol; a pair without one has 0. */
    public record PairTerm(String first, String second, double beta) {}

    /**
     * The pair terms of one source under one revision, none where its model has none.
     *
     * @param masters the masters whose model this is: a water that holds them all is read by it, and says so outside its range
     * @param minimumKelvin the model's range, to {@code maximumKelvin}; without end where the record states none
     */
    public record PairSet(String id, String revision, String source, List<String> masters, List<PairTerm> terms, double minimumKelvin, double maximumKelvin) {
        public PairSet {
            named(id, revision, source);
            masters = List.copyOf(masters); terms = List.copyOf(terms);
            if (!(minimumKelvin < maximumKelvin)) throw new IllegalArgumentException("minimum_kelvin: must be below maximum_kelvin");
            if (masters.isEmpty() && (minimumKelvin > 0 || maximumKelvin < Double.POSITIVE_INFINITY)) throw new IllegalArgumentException("masters: a range needs them");
        }
    }

    /** An ion of one charge a mole that does not react; {@code tag} the solute tag that counts it, null where its caller gives it. */
    public record StrongIon(String id, String revision, String source, int charge, String tag) {
        public StrongIon {
            named(id, revision, source);
            if (charge != 1 && charge != -1) throw new IllegalArgumentException("charge: expected 1 or -1, got " + charge);
        }
    }

    /** A solid over the gases it falls apart into: {@code log10 prod(p^count) = intercept - slope / T}, each partial pressure in atm. */
    public record Solid(String id, String revision, String source, Map<String, Integer> masters, double intercept, double slope) {
        private static final double ATMOSPHERE = 101_325;

        public Solid {
            named(id, revision, source);
            masters = java.util.Collections.unmodifiableMap(new TreeMap<>(masters));
            if (masters.isEmpty()) throw new IllegalArgumentException("masters: a solid needs the gases it is made of");
            masters.forEach((m, count) -> { if (count < 1) throw new IllegalArgumentException("masters: " + m + " needs a count of 1 or more"); });
            if (!Double.isFinite(intercept)) throw new IllegalArgumentException("log10_intercept: must be finite");
            if (!(slope > 0)) throw new IllegalArgumentException("slope_kelvin: must be above 0");
        }

        /** The temperature, K, under which a gas at {@code pascal}, a master's partial pressure, drops it; 0 where one of its gases is not there. */
        public double point(java.util.function.ToDoubleFunction<String> pascal) {
            double product = 1;
            for (var part : masters.entrySet()) for (int k = 0; k < part.getValue(); k++) product *= pascal.applyAsDouble(part.getKey()) / ATMOSPHERE;
            return product > 0 ? slope / (intercept - DeterministicMath.log10(product)) : 0;
        }
    }

    /**
     * How carbon steel meets an amine that holds acid gas ({@code CorrosionLaw}, M14; {@code LOSS_CORROSION_SOURCES.md}, law 4).
     *
     * @param master the amine
     * @param primary its place between the two measured laws, 1 a primary amine's and 0 a tertiary one's: the rate is the first to this
     *        power times the second to the rest
     * @param loadingLimit mol of gas per mol of amine up to which a sulfide film holds
     */
    public record Attack(String id, String revision, String source, String master, double primary, double loadingLimit) {
        public Attack {
            named(id, revision, source);
            Objects.requireNonNull(master);
            if (!(primary >= 0 && primary <= 1)) throw new IllegalArgumentException("primary: must be 0 to 1");
            if (!(loadingLimit > 0) || Double.isInfinite(loadingLimit)) throw new IllegalArgumentException("loading_limit: must be above 0");
        }
    }

    /**
     * What a hard water's hardness is to its pH ({@link WaterReader}): {@link WaterReader#ALKALINITY_PER_HARDNESS} of the ion of {@code master} a mole, as calcium
     * carbonate; {@code tag} the solute tag that counts it.
     */
    public record Hardness(String id, String revision, String source, String tag, String master) {
        public Hardness {
            named(id, revision, source);
            Objects.requireNonNull(tag);
            Objects.requireNonNull(master);
        }
    }
    /** The solute tag a hard water's rows and its pH read, which needs a record of its master. */
    private static final String HARDNESS = "hardness";

    /** The species every water holds: {@link AqueousLaw} balances the charge over the hydrogen ion's molality. */
    static final String HYDROGEN_ION = "hydrogen_ion";

    public AqueousRecords {
        masters = sorted(masters); species = sorted(species); constants = sorted(constants); strongIons = sorted(strongIons);
        pairs = sorted(pairs); solids = sorted(solids); attacks = sorted(attacks);
        if (!masters.isEmpty()) {
            var proton = species.get(HYDROGEN_ION);
            if (proton == null || !proton.masters().isEmpty() || !proton.constants().isEmpty() || proton.protons() != -1 || proton.water() != 0)
                throw new IllegalArgumentException("a chemistry needs the species " + HYDROGEN_ION + ", without master, water or constant");
        }
        var compounds = new HashSet<String>();
        for (var m : masters.values()) {
            if (species.containsKey(m.id())) throw new IllegalArgumentException("id: " + m.id() + " is a master and a species");
            if (!compounds.add(m.compound())) throw new IllegalArgumentException("compound: " + m.compound() + " has two masters");
            if (m.henry() != null) known(constants, m.henry(), m.id() + ": henry");
        }
        for (var m : masters.values()) for (String amine : m.bound().keySet())
            if (!compounds.contains(amine)) throw new IllegalArgumentException(m.id() + ": bound: " + amine + " is no master's compound");
        for (var s : species.values()) {
            for (String m : s.masters().keySet()) known(masters, m, s.id() + ": masters");
            for (String k : s.constants().keySet()) known(constants, k, s.id() + ": constants");
        }
        for (var set : pairs.values()) for (String m : set.masters()) known(masters, m, set.id() + ": masters");
        for (var s : solids.values()) for (String m : s.masters().keySet()) known(masters, m, s.id() + ": masters");
        for (var a : attacks.entrySet()) {
            known(masters, a.getKey(), a.getValue().id() + ": master");
            String amine = masters.get(a.getKey()).compound();
            if (masters.values().stream().noneMatch(m -> m.bound().containsKey(amine)))
                throw new IllegalArgumentException(a.getValue().id() + ": master: " + a.getKey() + " is no amine: no gas has a compound with it");
        }
        if (hardness != null) known(masters, hardness.master(), hardness.id() + ": master");
        Set<List<String>> stated = new HashSet<>();
        for (var set : pairs.values()) for (var p : set.terms()) {
            for (String id : List.of(p.first(), p.second()))
                if (!masters.containsKey(id) && !species.containsKey(id)) throw new IllegalArgumentException("pairs_kg_per_kmol: unknown master or species " + id);
            if (!Double.isFinite(p.beta())) throw new IllegalArgumentException("pairs_kg_per_kmol: must be finite");
            if (!stated.add(p.first().compareTo(p.second()) <= 0 ? List.of(p.first(), p.second()) : List.of(p.second(), p.first())))
                throw new IllegalArgumentException("pairs_kg_per_kmol: " + p.first() + " with " + p.second() + " is stated twice");
        }
    }

    /** No chemistry: no list of compounds has a plan. */
    public static final AqueousRecords NONE = new AqueousRecords(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), null);

    /** The records among {@code resources} (path to JSON text) under {@code /aqueous/}; a refusal names the file and the field. */
    public static AqueousRecords parse(Map<String, String> resources) {
        var masters = new TreeMap<String, Master>();
        var species = new TreeMap<String, Species>();
        var constants = new TreeMap<String, Constant>();
        var strongIons = new TreeMap<String, StrongIon>();
        var pairs = new TreeMap<String, PairSet>();
        var solids = new TreeMap<String, Solid>();
        var attacks = new TreeMap<String, Attack>();
        Hardness hardness = null;
        var ids = new HashSet<String>();
        for (var entry : new TreeMap<>(resources).entrySet()) {
            if (!entry.getKey().contains("/" + FOLDER + "/")) continue;
            try {
                var o = JsonParser.parseString(entry.getValue()).getAsJsonObject();
                if (JsonFields.number(o, "schema_version") != 1) throw new IllegalArgumentException("schema_version: must be 1");
                String id = JsonFields.text(o, "id");
                if (!id.matches("[a-z][a-z0-9_]{0,63}")) throw new IllegalArgumentException("id: expected lower case, digits and underscores, got " + id);
                if (!ids.add(id)) throw new IllegalArgumentException("id: duplicate " + id);
                switch (JsonFields.text(o, "type")) {
                    case "constant" -> constants.put(id, constant(o, id));
                    case "master" -> {
                        if (masters.size() == AqueousPlan.MOST_MASTERS) throw new IllegalArgumentException("type: a chemistry has at most " + AqueousPlan.MOST_MASTERS + " masters");
                        masters.put(id, master(o, id));
                    }
                    case "species" -> species.put(id, species(o, id));
                    case "pair_terms" -> pairs.put(id, pairs(o, id));
                    case "strong_ion" -> {
                        only(o, "charge", "tag");
                        strongIons.put(id, new StrongIon(id, revision(o), source(o), JsonFields.integer(o, "charge"), optional(o, "tag")));
                    }
                    case "solid" -> {
                        only(o, "masters", "log10_intercept", "slope_kelvin");
                        solids.put(id, new Solid(id, revision(o), source(o), each(JsonFields.object(o, "masters"), JsonFields::integer),
                                JsonFields.number(o, "log10_intercept"), JsonFields.number(o, "slope_kelvin")));
                    }
                    case "attack" -> {
                        only(o, "master", "primary", "loading_limit");
                        var attack = new Attack(id, revision(o), source(o), JsonFields.text(o, "master"), JsonFields.number(o, "primary"), JsonFields.number(o, "loading_limit"));
                        if (attacks.put(attack.master(), attack) != null) throw new IllegalArgumentException("master: " + attack.master() + " has two records");
                    }
                    case "hardness" -> {
                        only(o, "tag", "master");
                        if (hardness != null) throw new IllegalArgumentException("type: " + hardness.id() + " is the hardness already");
                        hardness = new Hardness(id, revision(o), source(o), JsonFields.text(o, "tag"), JsonFields.text(o, "master"));
                    }
                    default -> throw new IllegalArgumentException("type: expected constant, master, species, pair_terms, strong_ion, solid, attack or hardness");
                }
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(entry.getKey() + ": " + invalid.getMessage(), invalid); }
        }
        try { return new AqueousRecords(masters, species, constants, pairs, strongIons, solids, attacks, hardness); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException(FOLDER + ": " + invalid.getMessage(), invalid); }
    }

    /** The master whose ions the solute tag {@code tag} counts, or null. */
    public Master ofTag(String tag) {
        for (var m : masters.values()) if (tag.equals(m.ionTag())) return m;
        return null;
    }

    /** The amines: the compounds that some gas has a bound compound with, in the order of their ids. */
    public List<String> amines() {
        return masters.values().stream().flatMap(m -> m.bound().keySet().stream()).distinct().sorted().toList();
    }

    /** The compounds that hold a gas with {@code amine}, in the order of the gases' records. */
    public List<String> bound(String amine) {
        return masters.values().stream().map(m -> m.bound().get(amine)).filter(Objects::nonNull).toList();
    }

    /** Whether a master is a base: alone it takes up a proton. Any other is an acid. */
    public boolean base(Master master) {
        return species.values().stream().anyMatch(s -> s.protons() < 0 && s.masters().keySet().equals(Set.of(master.id())));
    }

    /**
     * The constant of {@code master}'s first ion in pure water at 298.15 K, mol/kg: an acid's with one proton given off, a base's with one taken from the water
     * (hydroxide's product, the ion without a master that gave one off); 0 where no species is it.
     */
    public double firstIon(Master master) {
        double hydroxide = species.values().stream().filter(s -> s.masters().isEmpty() && s.protons() == 1).mapToDouble(this::product).max().orElse(0), most = 0;
        for (var s : species.values()) {
            if (Math.abs(s.protons()) != 1 || !s.masters().equals(Map.of(master.id(), 1))) continue;
            most = Math.max(most, product(s) * (s.protons() < 0 ? hydroxide : 1));
        }
        return most;
    }

    /** Whether a master alone in water is solved for its ions: one without a molecule there, or one whose own constant is above {@link AqueousPlan#IONISES_ALONE}. */
    public boolean ionisesAlone(Master master) { return !master.dissolves() || firstIon(master) > AqueousPlan.IONISES_ALONE; }

    private double product(Species s) {
        double logarithm = 0;
        for (var e : s.constants().entrySet()) logarithm += e.getValue() * constants.get(e.getKey()).logarithm(298.15, DeterministicMath.log(298.15));
        return DeterministicMath.exp(logarithm);
    }

    /**
     * Adds to {@code set}, a system's compounds, what the masters' bound compounds need: one brings the two it is made of, and
     * the two with water bring it; each where {@code listed} lists it.
     */
    public void close(Set<String> set, java.util.Collection<String> listed) {
        for (var gas : masters.values()) gas.bound().forEach((amine, held) -> {
            if (set.contains(held)) for (String part : List.of(amine, gas.compound())) if (listed.contains(part)) set.add(part);
        });
        if (!set.contains(AqueousPlan.WATER)) return;
        for (var gas : masters.values()) if (set.contains(gas.compound())) gas.bound().forEach((amine, held) -> { if (set.contains(amine) && listed.contains(held)) set.add(held); });
    }

    /**
     * Refuses a compound the records name that is none of {@code compounds}, and a tag that is none of {@code tags}, by id, or
     * whose ion has not the charge of its master's.
     */
    public void check(Set<String> compounds, Map<String, TagKind> tags) {
        checkComponents(compounds);
        for (var m : masters.values()) if (m.ionTag() != null) {
            var tag = tags.get(m.ionTag());
            if (tag == null) throw new IllegalArgumentException(FOLDER + ": " + m.id() + ": ion_tag: unknown tag " + m.ionTag());
            var ion = base(m) ? TagKind.Ion.CATION : TagKind.Ion.ANION;
            if (tag.ion() != ion) throw new IllegalArgumentException(FOLDER + ": " + m.id() + ": ion_tag: " + m.ionTag() + " counts no " + ion.name().toLowerCase(java.util.Locale.ROOT));
        }
        for (String amine : amines()) for (var m : masters.values()) if (m.compound().equals(amine) && !attacks.containsKey(m.id()))
            throw new IllegalArgumentException(FOLDER + ": " + m.id() + ": an amine needs a record of type attack");
        for (var s : strongIons.values()) if (s.tag() != null && !tags.containsKey(s.tag())) throw new IllegalArgumentException(FOLDER + ": " + s.id() + ": tag: unknown tag " + s.tag());
        if (hardness == null ? !masters.isEmpty() && tags.containsKey(HARDNESS) : !tags.containsKey(hardness.tag()))
            throw new IllegalArgumentException(FOLDER + ": " + (hardness == null ? "the tag " + HARDNESS + " needs a record of type hardness" : hardness.id() + ": tag: unknown tag " + hardness.tag()));
    }

    /** Refuses a compound the records name that is none of {@code compounds}. */
    void checkComponents(Set<String> compounds) {
        for (var m : masters.values()) {
            var named = new ArrayList<>(m.bound().values());
            named.add(m.compound());
            for (String id : named) if (!compounds.contains(id)) throw new IllegalArgumentException(FOLDER + ": " + m.id() + ": unknown compound " + id);
        }
    }

    /** A constant in one of the two forms a source prints: the coefficients with a {@code scale}, or a value and its slope over 1/T. */
    private static Constant constant(JsonObject o, String id) {
        if (o.has("value_at_reference")) {
            only(o, "value_at_reference", "reference_kelvin", "slope_kelvin", "source_minimum_kelvin", "source_maximum_kelvin");
            double slope = JsonFields.number(o, "slope_kelvin");
            return new Constant(id, revision(o), source(o), slope, 0,
                    DeterministicMath.log(JsonFields.positive(o, "value_at_reference")) - slope / JsonFields.positive(o, "reference_kelvin"), 0, 0,
                    limit(o, "source_minimum_kelvin", 0), limit(o, "source_maximum_kelvin", Double.POSITIVE_INFINITY));
        }
        only(o, "a", "b", "c", "d", "e", "scale", "source_minimum_kelvin", "source_maximum_kelvin");
        return new Constant(id, revision(o), source(o), coefficient(o, "a"), coefficient(o, "b"),
                coefficient(o, "c") + DeterministicMath.log(JsonFields.positive(o, "scale")), coefficient(o, "d"), coefficient(o, "e"),
                limit(o, "source_minimum_kelvin", 0), limit(o, "source_maximum_kelvin", Double.POSITIVE_INFINITY));
    }

    private static Master master(JsonObject o, String id) {
        only(o, "compound", "henry", "molecule", "ion_tag", "bound", "pair_cap_mol_per_kg", "rate", "absorption");
        String molecule = optional(o, "molecule");
        if (molecule != null && !molecule.equals("none")) throw new IllegalArgumentException("molecule: expected none, or no field");
        return new Master(id, revision(o), source(o), JsonFields.text(o, "compound"), optional(o, "henry"), molecule == null, optional(o, "ion_tag"),
                o.has("bound") ? each(JsonFields.object(o, "bound"), JsonFields::text) : Map.of(),
                limit(o, "pair_cap_mol_per_kg", Double.POSITIVE_INFINITY), o.has("rate") ? rate(JsonFields.object(o, "rate")) : null,
                o.has("absorption") ? absorption(JsonFields.object(o, "absorption")) : null);
    }

    private static Absorption absorption(JsonObject o) {
        for (String key : o.keySet()) if (!List.of("source", "reaction", "diffusivity_m2_per_s", "henry_pa_m3_per_mol").contains(key)) throw new IllegalArgumentException("absorption: " + key + ": unknown field");
        String reaction = JsonFields.text(o, "reaction");
        if (!reaction.equals("at_once") && !reaction.equals("at_a_rate")) throw new IllegalArgumentException("absorption: reaction: expected at_once or at_a_rate");
        return new Absorption(source(o), reaction.equals("at_once"), numbers(o, "diffusivity_m2_per_s"), o.has("henry_pa_m3_per_mol") ? numbers(o, "henry_pa_m3_per_mol") : null);
    }

    private static Rate rate(JsonObject o) {
        var known = List.of("source", "kilograms_per_mole", "constant_m3_per_mol_s", "zwitterion_m3_per_mol_s", "activation_kelvin", "per_mole_of_gas", "diffusivity", "viscosity");
        for (String key : o.keySet()) if (!known.contains(key)) throw new IllegalArgumentException("rate: " + key + ": unknown field");
        var zwitterion = o.has("zwitterion_m3_per_mol_s") ? numbers(o, "zwitterion_m3_per_mol_s") : List.of(0.0, 0.0, 0.0);
        if (zwitterion.size() != 3) throw new IllegalArgumentException("rate: zwitterion_m3_per_mol_s: expected 3 numbers");
        return new Rate(source(o), JsonFields.positive(o, "kilograms_per_mole"), o.has("constant_m3_per_mol_s") ? JsonFields.positive(o, "constant_m3_per_mol_s") : 0,
                JsonFields.positive(o, "activation_kelvin"), zwitterion.get(0), zwitterion.get(1), zwitterion.get(2), JsonFields.positive(o, "per_mole_of_gas"),
                numbers(o, "diffusivity"), numbers(o, "viscosity"));
    }

    private static List<Double> numbers(JsonObject o, String key) {
        var out = new ArrayList<Double>();
        for (var e : JsonFields.array(o, key)) {
            if (!Double.isFinite(e.getAsDouble())) throw new IllegalArgumentException(key + ": must be finite");
            out.add(e.getAsDouble());
        }
        return out;
    }

    private static Species species(JsonObject o, String id) {
        only(o, "masters", "protons", "water", "charge", "ion_size_angstrom", "constants", "pair_range_mol_per_kg");
        return new Species(id, revision(o), source(o), each(JsonFields.object(o, "masters"), JsonFields::integer), JsonFields.integer(o, "protons"),
                JsonFields.integer(o, "water"), JsonFields.integer(o, "charge"), JsonFields.number(o, "ion_size_angstrom"),
                each(JsonFields.object(o, "constants"), JsonFields::integer), limit(o, "pair_range_mol_per_kg", Double.POSITIVE_INFINITY));
    }

    private static PairSet pairs(JsonObject o, String id) {
        only(o, "masters", "minimum_kelvin", "maximum_kelvin", "pairs_kg_per_kmol");
        var masters = new ArrayList<String>();
        if (o.has("masters")) for (var e : JsonFields.array(o, "masters")) masters.add(e.getAsString());
        var terms = new ArrayList<PairTerm>();
        for (var e : JsonFields.array(o, "pairs_kg_per_kmol")) {
            JsonArray row = e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
            if (row.size() != 3) throw new IllegalArgumentException("pairs_kg_per_kmol: expected two ids and a number");
            terms.add(new PairTerm(row.get(0).getAsString(), row.get(1).getAsString(), row.get(2).getAsDouble() * 1e-3));
        }
        return new PairSet(id, revision(o), source(o), masters, terms, limit(o, "minimum_kelvin", 0), limit(o, "maximum_kelvin", Double.POSITIVE_INFINITY));
    }

    private static void only(JsonObject o, String... fields) {
        var known = new HashSet<>(List.of("schema_version", "id", "revision", "type", "source"));
        known.addAll(List.of(fields));
        for (String key : o.keySet()) if (!known.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
    }

    private static <T> Map<String, T> each(JsonObject o, BiFunction<JsonObject, String, T> read) {
        var result = new TreeMap<String, T>();
        for (String key : o.keySet()) result.put(key, read.apply(o, key));
        return result;
    }

    private static String revision(JsonObject o) { return JsonFields.revision(o, "revision"); }
    private static String source(JsonObject o) { return JsonFields.text(o, "source"); }
    private static String optional(JsonObject o, String key) { return o.has(key) ? JsonFields.text(o, key) : null; }
    private static double limit(JsonObject o, String key, double none) { return o.has(key) ? JsonFields.positive(o, key) : none; }
    private static double coefficient(JsonObject o, String key) { return o.has(key) ? JsonFields.number(o, key) : 0; }
    private static void named(String id, String revision, String source) {
        Objects.requireNonNull(id); Objects.requireNonNull(revision); Objects.requireNonNull(source);
    }
    private static void known(Map<String, ?> map, String id, String field) {
        if (!map.containsKey(id)) throw new IllegalArgumentException(field + ": unknown " + id);
    }
    private static <T> Map<String, T> sorted(Map<String, T> map) { return java.util.Collections.unmodifiableMap(new TreeMap<>(map)); }
}

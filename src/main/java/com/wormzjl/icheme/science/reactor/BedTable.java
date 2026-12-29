package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One bed solve's result: what {@link BedCycle} applies by arithmetic until the bands ask a new
 * solve. Per zone: each record's extent {@code k τ} on each carrier at the solved state with its temperature and activation
 * energy, the hydrogen a unit converted takes; each cracked cut's extent and kernel row; the temperature
 * profile (inlet, half-way, outlet, the mean) and at the thermowells; the pressure drop; the wetting; the metals laid per kg of feed. Also the
 * notices and the inputs it was solved at ({@link Reference}, {@link BedBands}' reference), and the laws its cycle reads
 * ({@link BedCycle.Laws}: shared by every table on the same axis and records). SI.
 */
public record BedTable(Axis axis, List<Reaction> records, Reference reference, List<Zone> zones, Set<Notice> notices, BedCycle.Laws laws) {
    public BedTable {
        Objects.requireNonNull(axis);
        Objects.requireNonNull(laws);
        if (laws.axis() != axis || !laws.records().equals(records)) throw new IllegalArgumentException("a table's laws are its own axis's and records'");
        records = laws.records();
        Objects.requireNonNull(reference);
        zones = List.copyOf(zones);
        notices = enums(notices, Notice.class);
    }

    /** {@code set} as an unmodifiable copy in its enum's order ({@code Set.copyOf}'s order is salted per JVM). */
    public static <E extends Enum<E>> Set<E> enums(Set<E> set, Class<E> type) {
        return java.util.Collections.unmodifiableSet(set.isEmpty() ? java.util.EnumSet.noneOf(type) : java.util.EnumSet.copyOf(set));
    }

    /** A table on {@code axis} and {@code records}, with their shared laws ({@link BedCycle.Laws#of}). */
    public BedTable(Axis axis, List<Reaction> records, Reference reference, List<Zone> zones, Set<Notice> notices) {
        this(axis, records, reference, zones, notices, BedCycle.Laws.of(axis, records));
    }

    /**
     * What a table notes: a solubility outside its measured range, a zone wetted under 0.8, a zone above its catalyst's limit, a
     * pressure drop above the weakest zone's limit, a catalyst zone with no liquid (its rates are 0: the bed has no law for
     * vapour-phase hydrotreating).
     */
    public enum Notice { SOLUBILITY_EXTRAPOLATED, LOW_WETTING, EXCURSION, PRESSURE_DROP_HIGH, DRY_ZONE }

    /**
     * The compounds a bed takes and makes besides the cuts: the hydrogen, its products (water from the oil's acids) and the
     * two crackings' light ends. A bed's model is always one that holds water: a dry list would refuse the first acid's.
     */
    public static final List<String> COMPOUNDS = List.of("Hydrogen", "HydrogenSulfide", "Ammonia", "Methane", "Ethane", "Propane", "Isobutane", "N-butane", "N-pentane", "Water");

    /** The pressure drop, Pa, of the zones under zone {@code zone} (from 0 at the top; -1: every zone). */
    public double dropBelow(int zone) {
        double drop = 0;
        for (int z = zone + 1; z < zones.size(); z++) drop += zones.get(z).pressureDrop();
        return drop;
    }

    /** What a bed takes, kg/s: its feed, its hydrogen, and the quench by distributor from the top (short or empty: none). */
    public record Intake(double feed, double hydrogen, double[] quench) {
        /** The gas fed to the zones down to zone {@code zone}, kg/s: the hydrogen and the quench of the distributors over it. */
        double gas(int zone) {
            double kg = hydrogen;
            for (int k = 0; k < Math.min(zone, quench.length); k++) kg += quench[k];
            return kg;
        }
    }

    /**
     * {@link #dropBelow(int)} of the bed as it takes {@code now}, the table having been solved on {@code solved}: each zone's own law
     * at the present flows ({@link Friction}), Pa. The table's own on {@code solved}, and 0 for a bed that takes nothing.
     */
    public double dropBelow(int zone, Intake solved, Intake now) {
        double drop = 0, oil = solved.feed() > 0 ? now.feed() / solved.feed() : 0;
        for (int z = zone + 1; z < zones.size(); z++) {
            var friction = zones.get(z).friction();
            if (friction != null) drop += Friction.of(friction).drop(oil, solved.gas(z), now.gas(z));
        }
        return drop;
    }

    /**
     * What a zone's pressure drop is computed from ({@link BedHydraulics#of}): its liquid and gas flux at its inlet as solved, kg/(m² s), and
     * what does not follow the flow: the two phases' densities (kg/m³) and viscosities (Pa s), the pellet's equivalent diameter (m) and bed
     * void, the filled height (m) and the bed's area (m²).
     */
    public record Friction(double liquid, double gas, double liquidDensity, double liquidViscosity, double gasDensity, double gasViscosity,
                           double equivalentDiameter, double bedVoid, double metres, double area) {
        /** Its numbers in the order of its components, as a table keeps them ({@link Zone#friction}). */
        double[] kept() {
            return new double[] {liquid, gas, liquidDensity, liquidViscosity, gasDensity, gasViscosity, equivalentDiameter, bedVoid, metres, area};
        }

        static Friction of(double[] k) {
            return new Friction(k[0], k[1], k[2], k[3], k[4], k[5], k[6], k[7], k[8], k[9]);
        }

        /** The zone's flow as solved. */
        BedHydraulics.Flow solved() {
            return at(liquid, gas);
        }

        /**
         * The drop, Pa, with {@code oil} times the oil it was solved on and {@code now} kg/s of gas fed to it for {@code was}: the oil parts
         * into liquid and vapour as it did, and the vapour goes with the gas.
         */
        double drop(double oil, double was, double now) {
            return at(oil * liquid, Math.max(0, oil * (gas - was / area) + now / area)).pressureGradient() * metres;
        }

        private BedHydraulics.Flow at(double liquid, double gas) {
            return BedHydraulics.of(liquid, gas, liquidDensity, liquidViscosity, gasDensity, gasViscosity, BedHydraulics.SURFACE_TENSION, equivalentDiameter, bedVoid);
        }
    }

    /** The four metal classes a deposit is kept by: free vanadium, free nickel, vanadium in asphaltenes, nickel in asphaltenes (the law check's order). */
    public static final int METAL_CLASSES = 4;

    /**
     * The bed's axis: its components with their molar masses (kg/mol), which are cuts, its tags, and the indices of hydrogen,
     * hydrogen sulfide and ammonia (-1 where the axis has none); each tag's molar mass (kg/mol: the atom's, for an element tag),
     * the index of the tag it is a part of (-1: none) and whether it is bound in the oil's molecules, so that it follows a
     * thermal crack's products (the others stay with the heavy oil, as in a vessel).
     *
     * <p>Every reactor and thread shares one axis ({@link BedShared}): it keeps its own copies of the arrays it is given, an
     * array accessor returns a copy, and the hot paths read by index ({@link #molarMass(int)}) or through {@link BedCycle.Laws}.
     */
    public record Axis(List<String> components, double[] molarMass, boolean[] cut, List<String> tags, double[] tagMolarMass, int[] partOf, boolean[] bound,
                       int hydrogen, int hydrogenSulfide, int ammonia) {
        public Axis {
            components = List.copyOf(components);
            tags = List.copyOf(tags);
            if (molarMass.length != components.size() || cut.length != components.size()) throw new IllegalArgumentException("axis: one molar mass and one cut flag per component");
            if (tagMolarMass.length != tags.size() || partOf.length != tags.size() || bound.length != tags.size())
                throw new IllegalArgumentException("axis: one molar mass, one parent and one bound flag per tag");
            molarMass = molarMass.clone();
            cut = cut.clone();
            tagMolarMass = tagMolarMass.clone();
            partOf = partOf.clone();
            bound = bound.clone();
        }

        /** The molar masses, kg/mol: a copy. */
        @Override
        public double[] molarMass() {
            return molarMass.clone();
        }

        /** Which components are cuts: a copy. */
        @Override
        public boolean[] cut() {
            return cut.clone();
        }

        /** The tags' molar masses, kg/mol: a copy. */
        @Override
        public double[] tagMolarMass() {
            return tagMolarMass.clone();
        }

        /** Each tag's parent tag (-1: none): a copy. */
        @Override
        public int[] partOf() {
            return partOf.clone();
        }

        /** Which tags are bound in the oil's molecules: a copy. */
        @Override
        public boolean[] bound() {
            return bound.clone();
        }

        /** Component {@code i}'s molar mass, kg/mol. */
        public double molarMass(int i) {
            return molarMass[i];
        }

        /** Whether component {@code i} is a cut. */
        public boolean cut(int i) {
            return cut[i];
        }

        /** Tag {@code t}'s molar mass, kg/mol. */
        public double tagMolarMass(int t) {
            return tagMolarMass[t];
        }

        /**
         * The axis of {@code components} (molar masses kg/mol, cut flags) and the catalog's {@code tags}: each tag's molar mass
         * parent and class from its record; hydrogen, hydrogen sulfide and ammonia found by their ids.
         */
        public static Axis of(List<String> components, double[] molarMass, boolean[] cut, List<com.wormzjl.icheme.science.solute.TagKind> tags) {
            var names = tags.stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList();
            var tagMass = new double[tags.size()];
            var parent = new int[tags.size()];
            var bound = new boolean[tags.size()];
            for (int t = 0; t < tags.size(); t++) {
                tagMass[t] = tags.get(t).molarMass();
                parent[t] = tags.get(t).partOf().map(names::indexOf).orElse(-1);
                bound[t] = tags.get(t).tagClass() == com.wormzjl.icheme.science.solute.TagKind.TagClass.BOUND;
            }
            return BedShared.axis(new Axis(components, molarMass, cut, names, tagMass, parent, bound, components.indexOf("Hydrogen"),
                    components.indexOf("HydrogenSulfide"), components.indexOf("Ammonia")));
        }

        /** The index of tag {@code name}, -1 where the axis has none. */
        public int tag(String name) {
            return tags.indexOf(name);
        }

        /** The cut components in the axis's order: a crack row's cut {@code i} is the component {@code cutIndices()[i]}. */
        public int[] cutIndices() {
            int n = 0;
            for (boolean c : cut) if (c) n++;
            int[] out = new int[n];
            for (int i = 0, k = 0; i < cut.length; i++) if (cut[i]) out[k++] = i;
            return out;
        }

        /** The kernel's index of component {@code component}, a cut; -1 for a compound. */
        public int kernelIndex(int component) {
            if (!cut[component]) return -1;
            int k = 0;
            for (int i = 0; i < component; i++) if (cut[i]) k++;
            return k;
        }
    }

    /**
     * The inputs the table was solved at: the oil's mass flow (kg/s, {@link BedCycle#oil}), the hydrogen the feed and the
     * hydrogen stream bring (mol/s), the mixed inlet's temperature (K), the hydrogen's partial pressure at the inlet (Pa), the
     * feed's mass shares, each quench flow taken (kg/s), each zone's site activity, and the components present: a mask over
     * {@code names} (the axis's own list, shared), bit {@code i} for component {@code i}.
     */
    public record Reference(double feedKilogramsPerSecond, double hydrogenMolesPerSecond, double inletKelvin, double hydrogenPascal, double[] feedShares,
                            double[] quenchKilogramsPerSecond, double[] zoneActivity, List<String> names, long[] present) {
        /** Whether component {@code name} was present. */
        public boolean holds(String name) {
            int i = names.indexOf(name);
            return i >= 0 && bit(present, 0, i);
        }
    }

    /**
     * A zone's conversions and cracks in columns, so that many reactors cost little memory: {@code mask} a bit per
     * record and carrier ({@code records × words} longs, {@code words} = components / 64 rounded up) where the record acts on
     * the carrier, and {@code values} in the cycle's order:
     * <ol>
     * <li>each desulfurisation, denitrogenation and deoxygenation record (in record order) on each carrier of its bits (rising): its extent
     * {@code k τ} and the moles of hydrogen one mole of the atom or acid group takes;</li>
     * <li>each saturation record on each carrier of its bits: the target (kg of hydrogen per kg of the cut; the extent is 1);</li>
     * <li>the extents of vanadium's, nickel's and the asphaltenes' records ({@link #metalRecords}), one each for every carrier
     * of its bits (the solve writes one extent over the whole oil);</li>
     * <li>each hydrocracking and thermal cracking record (in record order) on each cut of its bits: its extent; its row and the
     * hydrogen a kg cracked takes in {@code kernel} for hydrocracking and {@code thermal} for thermal cracking (each shared, one
     * per catalyst kernel or law and package; null with none).</li>
     * </ol>
     * Every entry was solved at {@code kelvin}; each record's activation energy is its own. No object per entry.
     */
    public record Entries(long[] mask, double[] values, double kelvin, CrackRows kernel, CrackRows thermal) {
        /** No entry, on {@code records} records and {@code components} components. */
        public static Entries none(int records, int components) {
            return new Entries(new long[records * words(components)], new double[0], 0, null, null);
        }
    }

    /** The longs a record's carrier bits take. */
    public static int words(int components) {
        return (components + 63) >>> 6;
    }

    /** Bit {@code carrier} of record {@code record}'s carriers in {@code mask}. */
    public static boolean bit(long[] mask, int record, int words, int carrier) {
        return (mask[record * words + (carrier >>> 6)] & (1L << carrier)) != 0;
    }

    private static boolean bit(long[] mask, int from, int i) {
        return (mask[from + (i >>> 6)] & (1L << i)) != 0;
    }

    /** Sets bit {@code carrier} of record {@code record}. */
    public static void set(long[] mask, int record, int words, int carrier) {
        mask[record * words + (carrier >>> 6)] |= 1L << carrier;
    }

    /**
     * The records of vanadium's and nickel's demetallation and of the asphaltenes' conversion, in that order (-1 where none;
     * the last of a kind in {@code records} counts, as the solve reads them).
     */
    public static int[] metalRecords(List<Reaction> records) {
        int[] out = {-1, -1, -1};
        for (int r = 0; r < records.size(); r++) {
            if (!(records.get(r).law() instanceof Reaction.Catalytic law)) continue;
            if (law.family() == Reaction.Catalytic.Family.DEMETALLATION) {
                String metal = law.consumes().orElseThrow();
                if (metal.equals("vanadium")) out[0] = r; else if (metal.equals("nickel")) out[1] = r;
            } else if (law.family() == Reaction.Catalytic.Family.ASPHALTENE_CONVERSION) out[2] = r;
        }
        return out;
    }

    /**
     * A crack's rows on a package's cuts (shared by every zone and reactor with that kernel or law and those cuts): by the
     * cut's index among the cuts, the row (null where it does not crack), the hydrogen a kg cracked takes (kg) and what its
     * products' formulas hold beyond it and the cut's own ({@code given}, kg: the tag {@code hydrogen_given}, as a drum books it; 0
     * where the hydrogen taken is by those formulas); and the components of the axis the rows' light entries are.
     */
    public static final class CrackRows {
        private final CrackRow[] rows;
        private final double[] hydrogen, given;
        private final int[] light;

        CrackRows(CrackRow[] rows, double[] hydrogen, double[] given, int[] light) {
            this.rows = rows;
            this.hydrogen = hydrogen;
            this.given = given;
            this.light = light;
        }

        /** The row of cut {@code k}; null where none. */
        public CrackRow row(int k) {
            return rows[k];
        }

        /** The component light entry {@code i} is. */
        public int light(int i) {
            return light[i];
        }

        /** The hydrogen a kg of cut {@code k} cracked takes, kg. */
        public double hydrogenPerKilogram(int k) {
            return hydrogen[k];
        }

        /** The hydrogen a kg of cut {@code k} cracked gives its products beyond what it takes, kg. */
        public double givenPerKilogram(int k) {
            return given[k];
        }
    }

    /**
     * A zone's row: its conversions and cracks ({@link Entries}); its inlet, half-way and outlet temperature (K, the
     * flashes); its mean temperature over the catalyst and the thermowells inside it (K: the march's own, each half scaled so
     * its ends meet the flashes); its heat per kg of oil (J/kg); its pressure drop (Pa); its wetting; and its inlet as the cycle compares it, each per kg of
     * the bed's oil ({@link BedCycle#oil}): the stream reaching it (the zone above's outlet with the distributor's quench) by its enthalpy (J/kg) and
     * its hydrogen (mol/kg), pure hydrogen's molar enthalpy at the zone's inlet temperature and the bed's pressure (J/mol; NaN
     * where the thermo refused it), and its heat capacity (J/(K kg): the zone's own rise over its heat; 0 where unknown, and the
     * cycle then shifts the zone by none); and what its pressure drop follows the flows by ({@link Friction#kept}; null without catalyst). A zone's catalyst is one bulk with one state. The
     * metals a zone lays are the cycle's ({@link BedCycle.CycleResult#deposits}), so a zone keeps no deposit.
     */
    public record Zone(Entries entries, double inletKelvin, double halfKelvin, double outletKelvin,
                       double meanKelvin, double heatPerKilogram, double[] wellKelvin, double pressureDrop, double wetting,
                       double inletEnthalpyPerFeed, double inletHydrogenPerFeed, double hydrogenMolarEnthalpy, double inletCapacityPerFeed, double @org.jetbrains.annotations.Nullable [] friction) {
        public Zone {
            Objects.requireNonNull(entries);
        }
    }
}

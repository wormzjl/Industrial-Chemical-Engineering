package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * One bed solve's result (K3.8; plan 5.2 step 5): what {@link BedCycle} applies by arithmetic until the bands ask a new
 * solve. Per zone: each record's extent {@code k τ} on each carrier at the solved state with its temperature and activation
 * energy, the hydrogen a unit converted takes; each cracked cut's extent and kernel row; the quench's price; the temperature
 * profile (inlet, half-way, outlet) and at the thermowells; the pressure drop; the wetting; the metals laid per kg of feed. Also the
 * notices and the inputs it was solved at ({@link Reference}, {@link BedBands}' reference). SI.
 */
public record BedTable(Axis axis, List<Reaction> records, Reference reference, List<Zone> zones, Set<Notice> notices) {
    public BedTable {
        Objects.requireNonNull(axis);
        records = List.copyOf(records);
        Objects.requireNonNull(reference);
        zones = List.copyOf(zones);
        notices = Set.copyOf(notices);
    }

    /**
     * What a table notes: a solubility outside its measured range, a zone wetted under 0.8, a zone above its catalyst's limit, a
     * pressure drop above the weakest zone's limit, a catalyst zone with no liquid (its rates are 0: the bed has no law for
     * vapour-phase hydrotreating).
     */
    public enum Notice { SOLUBILITY_EXTRAPOLATED, LOW_WETTING, EXCURSION, PRESSURE_DROP_HIGH, DRY_ZONE }

    /** The four metal classes a deposit is kept by: free vanadium, free nickel, vanadium in asphaltenes, nickel in asphaltenes (the law check's order). */
    public static final int METAL_CLASSES = 4;

    /**
     * The bed's axis: its components with their molar masses (kg/mol), which are cuts, its tags, and the indices of hydrogen,
     * hydrogen sulfide, ammonia, the butanes and the pentanes the kernel makes (-1 where the axis has none); each tag's molar
     * mass (kg/mol: the atom's, for an element tag) and the index of the tag it is a part of (-1: none).
     */
    public record Axis(List<String> components, double[] molarMass, boolean[] cut, List<String> tags, double[] tagMolarMass, int[] partOf,
                       int hydrogen, int hydrogenSulfide, int ammonia, int butanes, int pentanes) {
        public Axis {
            components = List.copyOf(components);
            tags = List.copyOf(tags);
            if (molarMass.length != components.size() || cut.length != components.size()) throw new IllegalArgumentException("axis: one molar mass and one cut flag per component");
            if (tagMolarMass.length != tags.size() || partOf.length != tags.size()) throw new IllegalArgumentException("axis: one molar mass and one parent per tag");
        }

        /**
         * The axis of {@code components} (molar masses kg/mol, cut flags) and the catalog's {@code tags}: each tag's molar mass
         * and parent from its record; hydrogen, hydrogen sulfide, ammonia, n-butane and n-pentane found by their ids.
         */
        public static Axis of(List<String> components, double[] molarMass, boolean[] cut, List<com.wormzjl.icheme.science.solute.TagKind> tags) {
            var names = tags.stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList();
            var tagMass = new double[tags.size()];
            var parent = new int[tags.size()];
            for (int t = 0; t < tags.size(); t++) {
                tagMass[t] = tags.get(t).molarMass();
                parent[t] = tags.get(t).partOf().map(names::indexOf).orElse(-1);
            }
            return new Axis(components, molarMass, cut, names, tagMass, parent, components.indexOf("Hydrogen"), components.indexOf("HydrogenSulfide"),
                    components.indexOf("Ammonia"), components.indexOf("N-butane"), components.indexOf("N-pentane"));
        }

        /** The index of tag {@code name}, -1 where the axis has none. */
        public int tag(String name) {
            return tags.indexOf(name);
        }

        /** The cut components in the axis's order: the kernel's cuts, its entry {@code 2 + i} the component {@code cutIndices()[i]}. */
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
     * The inputs the table was solved at: the feed's mass flow (kg/s), the hydrogen stream's (mol/s), the mixed inlet's
     * temperature (K), enthalpy (J/kg) and heat capacity (J/(kg K)) for the cycle's inlet shift, the hydrogen's partial
     * pressure at the inlet (Pa), the feed's mole shares, each quench flow taken (kg/s), each zone's site activity, and
     * the components present.
     */
    public record Reference(double feedKilogramsPerSecond, double hydrogenMolesPerSecond, double inletKelvin, double inletEnthalpyPerKilogram,
                            double inletHeatCapacity, double hydrogenPascal, double[] feedShares, List<Double> quenchKilogramsPerSecond,
                            double[] zoneActivity, Set<String> components) {
        public Reference {
            quenchKilogramsPerSecond = List.copyOf(quenchKilogramsPerSecond);
            components = Set.copyOf(components);
        }
    }

    /**
     * A record's first-order conversion on one carrier: {@code record} its index in {@link #records}, {@code carrier} the cut it
     * rides, {@code extent} its {@code k τ} at the solved state, {@code kelvin} the temperature it was solved at (the zone's
     * mean), {@code activation} its energy (J/mol), {@code hydrogen} the moles of hydrogen one mole of the atom (or one kg of a
     * tag without atoms) takes, {@code target} saturation's equilibrium (kg of hydrogen per kg of the cut; 0 otherwise).
     */
    public record Conversion(int record, int carrier, double extent, double kelvin, double activation, double hydrogen, double target) {
    }

    /** A cut's cracking: its extent (mass share cracked per unit, {@code k (1 - kept) τ}), temperature, energy and kernel row, and the hydrogen a kg cracked takes (kg). */
    public record Crack(int record, int cut, double extent, double kelvin, double activation, StangelandKernel.Row row, double hydrogenPerKilogram) {
    }

    /** A distributor's quench as the table priced it: the enthalpy of a mole of each component at the header's state, J/mol. */
    public record Quench(double[] price) {
    }

    /**
     * A zone's row: its conversions and cracks; the quench of the distributor above it (none for the first zone or a closed
     * valve); its inlet, half-way and outlet temperature (K: the march's three states); its heat per kg of feed (J/kg); the
     * thermowells inside it (K, read by straight lines between the three); its pressure drop (Pa); its wetting; and the metals
     * the zone lays per kg of feed, by class (kg/kg). A zone's catalyst is one bulk with one state (the owner, 2026-12-12).
     */
    public record Zone(List<Conversion> conversions, List<Crack> cracks, Optional<Quench> quench, double inletKelvin, double halfKelvin, double outletKelvin,
                       double heatPerKilogram, double[] wellKelvin, double pressureDrop, double wetting, double[] depositPerKilogram) {
        public Zone {
            conversions = List.copyOf(conversions);
            cracks = List.copyOf(cracks);
            Objects.requireNonNull(quench);
        }

        /** The zone's mean temperature (K): Simpson's rule on its three states, {@code (inlet + 4 half + outlet) / 6}. */
        public double meanKelvin() {
            return (inletKelvin + 4 * halfKelvin + outletKelvin) / 6;
        }
    }
}

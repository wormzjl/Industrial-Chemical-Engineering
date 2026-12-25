package com.wormzjl.icheme.science.solute;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A model's bound-gas plan (batch 2026-12-25-amine-absorption, N1): per amine the model lists, its law and the places on the
 * conserved axis (the water last) of the amine, of the two acid gases and of the compounds that hold a gas bound to the amine
 * (one mole of each per mole), -1 for one the model does not list; and the tag that counts the strong acid's anion on the
 * water ({@code acid_chloride}), -1 where the axis has none. Pure. Null for a model without an amine.
 */
public record BoundGasPlan(List<Entry> entries, int chloride, double chlorideMolarMass) {
    public static final String CARBON_DIOXIDE = "CarbonDioxide", HYDROGEN_SULFIDE = "HydrogenSulfide";
    private static final String CHLORIDE = "acid_chloride", WATER = "Water";
    private static final List<String> GASES = List.of(CARBON_DIOXIDE, HYDROGEN_SULFIDE);

    /** An amine the package may hold, by its compound id. */
    private record Known(String id, AmineLaw.Amine law) {}
    private static final List<Known> AMINES = List.of(new Known("Monoethanolamine", AmineLaw.MEA),
            new Known("Diethanolamine", AmineLaw.DEA), new Known("Methyldiethanolamine", AmineLaw.MDEA));

    /** One amine: {@code gas[g]} and {@code bound[g]} for carbon dioxide (0) and hydrogen sulfide (1). */
    public record Entry(AmineLaw.Amine law, int amine, int[] gas, int[] bound) {
        public Entry { Objects.requireNonNull(law); gas = gas.clone(); bound = bound.clone(); }
        @Override public int[] gas() { return gas.clone(); }
        @Override public int[] bound() { return bound.clone(); }
        /** Gas {@code g}'s place on the axis, read without a copy. */
        public int gasAt(int g) { return gas[g]; }
        /** The place of the compound that holds gas {@code g}, read without a copy. */
        public int boundAt(int g) { return bound[g]; }
        /** Whether the model lists all that binding gas {@code g} moves. */
        public boolean binds(int g) { return gas[g] >= 0 && bound[g] >= 0; }
    }

    public BoundGasPlan {
        entries = List.copyOf(entries);
        if (entries.isEmpty()) throw new IllegalArgumentException("a bound-gas plan holds at least one amine");
    }

    /** The plan of a model listing {@code components} (its compounds, then the water) on the axis {@code tags}. */
    public static BoundGasPlan of(List<String> components, List<TagKind> tags) {
        var compounds = components.subList(0, components.size() - 1);
        var entries = new ArrayList<Entry>();
        for (var known : AMINES) {
            int amine = compounds.indexOf(known.id());
            if (amine < 0) continue;
            int[] gas = new int[2], bound = new int[2];
            for (int g = 0; g < 2; g++) { gas[g] = compounds.indexOf(GASES.get(g)); bound[g] = compounds.indexOf(known.id() + GASES.get(g)); }
            entries.add(new Entry(known.law(), amine, gas, bound));
        }
        if (entries.isEmpty()) return null;
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(CHLORIDE)) return new BoundGasPlan(entries, t, tags.get(t).molarMass());
        return new BoundGasPlan(entries, -1, Double.NaN);
    }

    /** Whether {@code moles}, a transfer on the axis, moves a bound compound. */
    public boolean moves(double[] moles) {
        for (var entry : entries) for (int k : entry.bound) if (k >= 0 && moles[k] != 0) return true;
        return false;
    }

    /**
     * Closes an island's compound {@code set} under binding: a bound compound brings its amine and its gas; an amine and a gas
     * with water bring the bound compound; each where {@code listed} lists it. A set without an amine or a bound compound is
     * unchanged.
     */
    public static void close(Set<String> set, List<String> listed) {
        for (var known : AMINES) for (String gas : GASES) if (set.contains(known.id() + gas)) for (String part : List.of(known.id(), gas)) if (listed.contains(part)) set.add(part);
        if (!set.contains(WATER)) return;
        for (var known : AMINES) if (set.contains(known.id())) for (String gas : GASES) if (set.contains(gas) && listed.contains(known.id() + gas)) set.add(known.id() + gas);
    }
}

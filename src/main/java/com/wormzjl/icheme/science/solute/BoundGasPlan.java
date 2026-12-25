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

    /** The amines a package may hold, those {@link BoundGas#amine} knows. */
    private static final List<String> AMINES = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine");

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
        for (String id : AMINES) {
            int amine = compounds.indexOf(id);
            if (amine < 0) continue;
            int[] gas = new int[2], bound = new int[2];
            for (int g = 0; g < 2; g++) { gas[g] = compounds.indexOf(GASES.get(g)); bound[g] = compounds.indexOf(id + GASES.get(g)); }
            entries.add(new Entry(BoundGas.amine(id), amine, gas, bound));
        }
        if (entries.isEmpty()) return null;
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(CHLORIDE)) return new BoundGasPlan(entries, t, tags.get(t).molarMass());
        return new BoundGasPlan(entries, -1, Double.NaN);
    }

    /**
     * The entry that takes part in a liquid: of the amines that can bind an acid gas {@code moles} holds, the one with the most
     * moles, its free amine in {@code liquid} and all that is bound; the law knows one amine. Null where there is none.
     */
    public Entry takingPart(double[] liquid, double[] moles) {
        Entry entry = null; double most = 0;
        for (var e : entries) {
            boolean gas = false;
            for (int g = 0; g < 2; g++) gas |= e.binds(g) && moles[e.gas[g]] + moles[e.bound[g]] > 0;
            double amine = gas ? amine(e, liquid, moles) : 0;
            if (amine > most) { most = amine; entry = e; }
        }
        return entry;
    }
    /** The moles of {@code entry}'s amine: free in {@code liquid}, and all that is bound in {@code moles}. */
    public static double amine(Entry entry, double[] liquid, double[] moles) {
        double amine = liquid[entry.amine];
        for (int k : entry.bound) if (k >= 0) amine += moles[k];
        return amine;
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
        for (String id : AMINES) for (String gas : GASES) if (set.contains(id + gas)) for (String part : List.of(id, gas)) if (listed.contains(part)) set.add(part);
        if (!set.contains(WATER)) return;
        for (String id : AMINES) if (set.contains(id)) for (String gas : GASES) if (set.contains(gas) && listed.contains(id + gas)) set.add(id + gas);
    }
}

package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A fluid model's speciation plan (batch 2026-11-16-solute-reaction-system, plan 7.4, WP4b-2 step 1): for each acid and
 * base record of the catalog whose volatile the model lists and whose ion tag its tag axis holds, the volatile's index on
 * the model's conserved axis, the ion's tag index and its molar mass; water's own product; the {@code caustic} tag's index
 * ({@code -1} for none) and its molar mass; the water's conserved index. Built once per model ({@link TagModel#speciation}),
 * so an island that lists no acid or base (every island of a crude unit today) costs one null test per interval. A record
 * whose volatile the model does not list takes no part: its ions stay a tag until the island grows the compound
 * ({@code Reactions}, WP4b-2 step 4).
 */
public record SpeciationPlan(List<Entry> entries, Reaction.Ionisation water, int caustic, double causticMolarMass, int waterComponent) {
    /** The {@code caustic} tag's id: the excess cation of the charge balance. */
    public static final String CAUSTIC = "caustic";

    /** One acid or base: its {@code law}, its volatile's conserved index, its ion tag's index and molar mass, kg/mol. */
    public record Entry(Reaction.Ionisation law, int compound, int tag, double molarMass) {
        public Entry {
            Objects.requireNonNull(law);
            if (compound < 0 || tag < 0) throw new IllegalArgumentException("an entry names a compound of the model and a tag of the axis");
        }

        /**
         * Whether the compound is a weak acid: hydrogen sulfide, a main gas of a column that dissolves in its liquids, where the
         * strong acid and the base are traces that leave at the top (batch 2026-12-25-amine-absorption, W1).
         */
        public boolean weakAcid() {
            return law.kind() == Reaction.Ionisation.Kind.ACID && !law.strong();
        }
    }

    public SpeciationPlan {
        entries = List.copyOf(entries); Objects.requireNonNull(water);
        if (entries.isEmpty()) throw new IllegalArgumentException("a plan holds at least one acid or base");
    }

    /** The entry whose ion is tag {@code tag}, or null. */
    public Entry ofTag(int tag) {
        for (var e : entries) if (e.tag() == tag) return e;
        return null;
    }

    /**
     * The plan of a model whose conserved axis is {@code components} (water last) and tag axis {@code tags}, from the
     * catalog's ionisation records {@code ionisations} ({@code MaterialCatalog.ionisations}): null where the catalog has no
     * water record, or no acid or base record whose volatile the model lists and whose ion tag the axis holds.
     */
    public static SpeciationPlan of(List<Reaction> ionisations, List<String> components, List<TagKind> tags) {
        Reaction.Ionisation water = null; var entries = new ArrayList<Entry>();
        for (var record : ionisations) {
            if (!(record.law() instanceof Reaction.Ionisation law)) continue;
            if (law.kind() == Reaction.Ionisation.Kind.WATER) { if (water == null) water = law; continue; }
            int tag = index(tags, law.ion());
            if (tag < 0) continue;
            int compound = components.subList(0, components.size() - 1).indexOf(law.volatileId());
            if (compound < 0) continue;
            entries.add(new Entry(law, compound, tag, tags.get(tag).molarMass()));
        }
        if (water == null || entries.isEmpty()) return null;
        int caustic = index(tags, CAUSTIC);
        return new SpeciationPlan(entries, water, caustic, caustic < 0 ? Double.NaN : tags.get(caustic).molarMass(), components.size() - 1);
    }

    private static int index(List<TagKind> tags, String id) {
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) return t;
        return -1;
    }
}

package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;

/**
 * A model's account plan (batch 2026-11-16-solute-reaction-system, WPK-2): per {@code account} record of the catalog
 * ({@link Reaction.Account}), its tag on the axis, the tag's molar mass (kg/mol: the compound's, the record's convention) and
 * the index of its compound on the model's conserved axis (the water last), -1 where the model does not list it: such a
 * record does nothing in that island and its account stays. Pure. Null where the catalog holds no account record.
 */
public record AccountPlan(List<Entry> entries) {
    /** One compound's account. */
    public record Entry(int record, int tag, double molarMass, int compound) {
        public Entry {
            if (record < 0 || tag < 0 || compound < -1) throw new IllegalArgumentException("account plan: indices of the catalog and the axis, a compound or -1");
            if (!(molarMass > 0) || Double.isInfinite(molarMass)) throw new IllegalArgumentException("account plan: a molar mass above 0");
        }
    }

    public AccountPlan {
        entries = List.copyOf(entries);
        if (entries.isEmpty()) throw new IllegalArgumentException("an account plan holds at least one record");
    }

    /**
     * The plan of a model listing {@code components} (its compounds, then the water) on the axis {@code tags}, under the
     * catalog's {@code reactions}: null where none is an account record. The water's account names the last index.
     */
    public static AccountPlan of(List<Reaction> reactions, List<String> components, List<TagKind> tags) {
        var entries = new ArrayList<Entry>();
        int water = components.size() - 1;
        for (int r = 0; r < reactions.size(); r++) {
            var record = reactions.get(r);
            if (!(record.law() instanceof Reaction.Account law)) continue;
            String id = record.uses().getFirst().tag();
            int tag = -1;
            for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) { tag = t; break; }
            if (tag < 0) throw new IllegalArgumentException("account plan: " + record.id() + " uses " + id + ", which is not on the axis");
            int compound = law.compound().equals(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER) ? water
                    : components.subList(0, water).indexOf(law.compound());
            entries.add(new Entry(r, tag, tags.get(tag).molarMass(), compound));
        }
        return entries.isEmpty() ? null : new AccountPlan(entries);
    }
}

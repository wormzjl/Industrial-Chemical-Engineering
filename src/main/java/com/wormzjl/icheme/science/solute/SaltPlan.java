package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A model's salt plan (batch 2026-11-16-solute-reaction-system, WP4d-4, owner 2026-11-17 "Solid in vessel"): each
 * equilibrium record whose law names a solid ({@link Reaction.Equilibrium#solidMaterial}), its law, its two accounts' tags
 * and molar masses (the base's, then the acid's, the record's {@code uses} order), the indices of their compounds on the
 * model (each account's compound found by the water chemistry's master that names it as its ion tag), the solid's material
 * and size. A record whose two compounds the model does not both list does nothing in that island and is left out. Pure: the
 * network resolves the material and the size ({@code SoluteExchange}). Null where no record is left.
 */
public record SaltPlan(List<Entry> entries) {
    /** One salt that is a solid in a vessel. */
    public record Entry(int record, Reaction.Equilibrium law, int baseTag, int acidTag, double baseMolarMass, double acidMolarMass,
                        int baseCompound, int acidCompound, String material, String sizeMicrometres) {
        public Entry {
            Objects.requireNonNull(law); Objects.requireNonNull(material); Objects.requireNonNull(sizeMicrometres);
            if (record < 0 || baseTag < 0 || acidTag < 0 || baseCompound < 0 || acidCompound < 0 || baseCompound == acidCompound)
                throw new IllegalArgumentException("salt plan: indices of the catalog, the axis and the model, two compounds");
            if (!(baseMolarMass > 0) || !(acidMolarMass > 0)) throw new IllegalArgumentException("salt plan: molar masses above 0");
        }
    }

    public SaltPlan {
        entries = List.copyOf(entries);
        if (entries.isEmpty()) throw new IllegalArgumentException("a salt plan holds at least one record");
    }

    /** The entry whose solid is {@code material}, or null. */
    public Entry ofMaterial(String material) {
        for (var e : entries) if (e.material().equals(material)) return e;
        return null;
    }

    /**
     * The plan of a model listing {@code components} (its compounds, then the water) on the axis {@code tags}, under the
     * catalog's {@code reactions}: null where no equilibrium record names a solid whose two accounts' compounds the model lists.
     */
    public static SaltPlan of(List<Reaction> reactions, AqueousRecords aqueous, List<String> components, List<TagKind> tags) {
        var entries = new ArrayList<Entry>();
        for (int r = 0; r < reactions.size(); r++) {
            var record = reactions.get(r);
            if (!(record.law() instanceof Reaction.Equilibrium law) || law.solidMaterial() == null || record.uses().size() != 2) continue;
            String base = record.uses().get(0).tag(), acid = record.uses().get(1).tag();
            int baseTag = index(tags, base), acidTag = index(tags, acid);
            if (baseTag < 0 || acidTag < 0) continue;
            int baseCompound = compound(aqueous, base, components), acidCompound = compound(aqueous, acid, components);
            if (baseCompound < 0 || acidCompound < 0) continue;
            entries.add(new Entry(r, law, baseTag, acidTag, tags.get(baseTag).molarMass(), tags.get(acidTag).molarMass(),
                    baseCompound, acidCompound, law.solidMaterial(), law.solidSizeMicrometres()));
        }
        return entries.isEmpty() ? null : new SaltPlan(entries);
    }

    /** The model index of the compound whose ions the tag {@code ion} counts, -1 where none or the model lists it not. */
    private static int compound(AqueousRecords aqueous, String ion, List<String> components) {
        var master = aqueous.ofTag(ion);
        int k = master == null ? -1 : components.indexOf(master.compound());
        return k < components.size() - 1 ? k : -1;
    }

    private static int index(List<TagKind> tags, String id) {
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) return t;
        return -1;
    }
}

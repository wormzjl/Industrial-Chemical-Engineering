package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A tag axis's solid plan (batch 2026-11-16-solute-reaction-system, plan 5.5, WP4c): each tag with a {@code solid} block
 * ({@link TagKind.Solid}), its index, its solid's material id and size text, the share of a vessel's liquid mass above which
 * its amount becomes that solid, and the heat the record that makes it states ({@link Reaction#enthalpyJoulePerKg}, 0 for
 * none). Pure: the network resolves the material and the size ({@code SoluteExchange}). Null on an axis with no such tag.
 */
public record SolidPlan(List<Entry> entries) {
    /** One tag that becomes a solid in a vessel. */
    public record Entry(int tag, String material, String sizeMicrometres, double flagMassFraction, double heatJoulePerKg) {
        public Entry {
            Objects.requireNonNull(material); Objects.requireNonNull(sizeMicrometres);
            if (tag < 0) throw new IllegalArgumentException("tag: an index of the axis");
            if (!(flagMassFraction >= 0) || !Double.isFinite(heatJoulePerKg)) throw new IllegalArgumentException("flag and heat: finite, the flag not negative");
        }
    }

    public SolidPlan {
        entries = List.copyOf(entries);
        if (entries.isEmpty()) throw new IllegalArgumentException("a plan holds at least one tag");
    }

    /** The entry whose solid is {@code material}, or null. */
    public Entry ofMaterial(String material) {
        for (var e : entries) if (e.material().equals(material)) return e;
        return null;
    }

    /** The plan of the axis {@code tags} under the catalog's {@code reactions}: null where no tag has a {@code solid} block. */
    public static SolidPlan of(List<TagKind> tags, List<Reaction> reactions) {
        var entries = new ArrayList<Entry>();
        for (int t = 0; t < tags.size(); t++) {
            var tag = tags.get(t); var solid = tag.solid();
            if (solid.isEmpty()) continue;
            double heat = 0;
            for (var r : reactions) if (r.enthalpyJoulePerKg() != 0 && !r.makes().isEmpty() && r.makes().getFirst().tag().equals(tag.id())) heat = r.enthalpyJoulePerKg();
            entries.add(new Entry(t, solid.get().material(), solid.get().sizeMicrometres(), solid.get().flagMassFraction(), heat));
        }
        return entries.isEmpty() ? null : new SolidPlan(entries);
    }
}

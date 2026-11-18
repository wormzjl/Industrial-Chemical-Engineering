package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.plant.column.TagSplit;
import com.wormzjl.icheme.science.solute.ContentProfile;
import com.wormzjl.icheme.science.solute.PhaseSplit;
import com.wormzjl.icheme.science.solute.TagSet;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A sheet's tags through its units (batch 2026-11-16-solute-reaction-system, WP8a, plan 5.4 rule A): what the streams carry
 * of each tag, kg/s on the sheet's axis ({@link FlowStream#tags}). A unit whose inlets all state no contents gives outlets
 * that state none, so a sheet whose feeds state no crude is the sheet it was before tags. Minecraft-free.
 */
public final class SheetTags {
    private SheetTags() {
    }

    /**
     * A feed's tags from its crude (D13), kg/s on the sheet's axis: {@link ContentProfile#contents} of the tag model's default
     * profile with the crude's factors (absent: 1) and each tag's cap, times each carrier's mass flow of {@code moles} (mol/s).
     * A factor for a tag the data has no record of refuses the feed with the tag's name.
     */
    public static TagSet crude(FlowThermo thermo, Flowsheet.Crude crude, double[] moles) {
        var model = thermo.tagModel();
        int tags = model.tagCount(), carriers = model.carrierCount();
        if (moles.length != carriers) throw new IllegalArgumentException("A feed of " + moles.length + " compounds on " + carriers + " tag carriers");
        var factors = new double[tags];
        Arrays.fill(factors, 1);
        var caps = new double[tags];
        for (int t = 0; t < tags; t++) caps[t] = model.tags().get(t).maximumPerKgCarrier();
        for (var entry : crude.factors().entrySet()) {
            int t = -1;
            for (int i = 0; i < tags && t < 0; i++) if (model.tags().get(i).id().equals(entry.getKey())) t = i;
            if (t < 0) throw new FlowsheetFailure("crude.tag", entry.getKey());
            factors[t] = entry.getValue();
        }
        var contents = ContentProfile.contents(model.profile(), factors, caps);
        var kg = new double[tags][carriers];
        for (int t = 0; t < tags; t++) for (int c = 0; c < carriers; c++) kg[t][c] = contents[t][c] * moles[c] * model.molarMassAt(c);
        return model.set(kg);
    }

    /**
     * What {@code inlets} bring together, kg/s: their sum. Null where none states contents. A stream that states none beside
     * one that does counts as the default contents of its moles ({@link FlowThermo#tagsOrDefault}): this is the one place a
     * sheet computes a default set, since a mixture of a stated crude and an unstated stream must still hold the second's share.
     */
    public static @Nullable TagSet mix(FlowThermo thermo, List<FlowStream> inlets) {
        boolean any = false;
        for (var in : inlets) any |= in.tags() != null && !in.empty();
        if (!any) return null;
        TagSet sum = null;
        for (var in : inlets) {
            var tags = thermo.tagsOrDefault(in);
            if (tags == null) continue;
            sum = sum == null ? tags : sum.plus(tags);
        }
        return sum;
    }

    /** {@code tags} times {@code share} (a splitter's outlet); null stays null. A debt scales as any amount. */
    public static @Nullable TagSet share(FlowThermo thermo, @Nullable TagSet tags, double share) {
        if (tags == null) return null;
        var kg = tags.kg();
        for (var row : kg) for (int c = 0; c < row.length; c++) row[c] *= share;
        return thermo.tagModel().set(kg);
    }

    /**
     * A vessel's phase outlets carrying {@code held}'s tags by the network's rule per carrier ({@link PhaseSplit}): a bound tag
     * with its carrier's moles in every phase, a dissolved one with its carrier's liquid, an acid gas with the liquids where its
     * carrier has liquid; {@code liquid[k]} whether outlet {@code k} is a liquid. What no outlet holds goes to the first with
     * flow, on its carrier. With no tags on {@code held} the outlets are returned as they are.
     */
    public static List<FlowStream> phases(FlowThermo thermo, FlowStream held, List<FlowStream> outlets, boolean[] liquid) {
        var tags = held.tags();
        if (tags == null) return outlets;
        int n = outlets.size();
        var moles = new double[n][];
        for (int k = 0; k < n; k++) moles[k] = outlets.get(k).amountsView();
        var result = PhaseSplit.split(thermo.tagModel(), tags.kg(), moles, liquid);
        return tagged(thermo, outlets, result.outlets(), result.kept(), -1);
    }

    /** {@code outlets} with {@code products}' tags, {@code kept} on {@code rest} (else the first with flow); an empty outlet stays as it is. */
    private static List<FlowStream> tagged(FlowThermo thermo, List<FlowStream> outlets, double[][][] products, double[][] kept, int liquid) {
        int n = outlets.size();
        int rest = liquid >= 0 && !outlets.get(liquid).empty() ? liquid : -1;
        for (int k = 0; k < n && rest < 0; k++) if (!outlets.get(k).empty()) rest = k;
        for (int t = 0; t < kept.length; t++)
            for (int c = 0; c < kept[t].length; c++) if (kept[t][c] != 0 && rest >= 0) products[rest][t][c] += kept[t][c];
        var out = new ArrayList<FlowStream>(n);
        for (int k = 0; k < n; k++) out.add(outlets.get(k).empty() ? outlets.get(k) : outlets.get(k).withTags(thermo.tagModel().set(products[k])));
        return out;
    }

    /**
     * {@code outlets} carrying what {@code pooled} brought, by the column's rule ({@link TagSplit#split}): each carrier's tag in
     * the share of that carrier's moles in each outlet, a dissolved tag to the outlet {@code liquid} (-1: none). What the split
     * keeps (a tag on a carrier no outlet holds) goes to {@code liquid}, else to the first outlet with flow, on its carrier, so
     * every tag closes over the unit to the bit. With {@code pooled} null the outlets are returned as they are.
     */
    public static List<FlowStream> split(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> outlets, int liquid) {
        if (pooled == null) return outlets;
        int carriers = pooled.carriers(), n = outlets.size();
        var moles = new double[n][];
        var pooledMoles = new double[carriers];
        for (int k = 0; k < n; k++) {
            moles[k] = outlets.get(k).amountsView();
            for (int c = 0; c < carriers; c++) pooledMoles[c] += moles[k][c];
        }
        var result = TagSplit.split(thermo.tagModel(), pooled.kg(), pooledMoles, moles, liquid);
        return tagged(thermo, outlets, result.products(), result.kept(), liquid);
    }
}

package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.AqueousExchange;
import com.wormzjl.icheme.science.fluid.network.SoluteExchange;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.TagSplit;
import com.wormzjl.icheme.science.plant.column.TopSplit;
import com.wormzjl.icheme.science.solute.ContentProfile;
import com.wormzjl.icheme.science.solute.PhaseSplit;
import com.wormzjl.icheme.science.solute.TagKind;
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
     * A holdup tag ({@code HOLDUP}: salt, hydrolysable chloride) has no profile and takes no factor: its target (kg per
     * kg of the feed's oil, the water left out; WP8b) stands on every cut the feed holds by the cut's holdup weight
     * ({@link ContentProfile#holdup} on the oil's own mass shares), {@code min(cap, target * h / H)} per kg of each, {@code H}
     * the cuts' summed share of the oil times their weights, as an assay's target does ({@code MaterialCatalog.assayContent}); nothing where the feed holds no
     * cut. A factor or a target for a tag the data has no record of, or a target for a tag with a profile, refuses the feed with
     * the tag's name. A tag the crude states per carrier ({@link Flowsheet.Crude#carriers}, a pasted stream's own) stands
     * exactly at its stated kg per kg on each carrier the feed holds, and on no other; a carrier the feed does not hold adds
     * nothing. Such a tag with a factor or a target too refuses the feed with the tag's name; a stated content on a compound
     * that does not carry the tag refuses it with the tag's and the compound's.
     */
    public static TagSet crude(FlowThermo thermo, Flowsheet.Crude crude, double[] moles) {
        return crude(thermo.tagModel(), thermo.axis(), crude, moles);
    }

    /**
     * {@link #crude(FlowThermo, Flowsheet.Crude, double[])} on tag model {@code model} (a feed's door converts with it, WP8e),
     * whose carriers are {@code components} by id.
     */
    public static TagSet crude(com.wormzjl.icheme.science.solute.TagModel model, List<String> components, Flowsheet.Crude crude, double[] moles) {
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
        int water = model.water();
        double oil = 0;
        for (int c = 0; c < carriers; c++) if (c != water) oil += moles[c] * model.molarMassAt(c);
        var shares = new double[carriers];
        if (oil > 0) for (int c = 0; c < carriers; c++) if (c != water) shares[c] = moles[c] * model.molarMassAt(c) / oil;
        for (int t = 0; t < tags; t++) if (model.tags().get(t).distribution() == TagKind.Distribution.HOLDUP) Arrays.fill(contents[t], 0);
        var holdup = model.holdup();
        for (var entry : crude.targets().entrySet()) {
            int t = -1;
            for (int i = 0; i < tags && t < 0; i++) if (model.tags().get(i).id().equals(entry.getKey())) t = i;
            if (t < 0 || model.tags().get(t).distribution() != TagKind.Distribution.HOLDUP) throw new FlowsheetFailure("crude.tag", entry.getKey());
            var cuts = new boolean[carriers];
            for (int c = 0; c < carriers; c++) cuts[c] = model.carriesAt(t, c) && !Double.isNaN(model.cutLowerKelvinAt(c));
            contents[t] = ContentProfile.holdup(shares, cuts, holdup, entry.getValue(), caps[t]).row();
        }
        for (var entry : crude.carriers().entrySet()) {
            int t = model.indexOf(entry.getKey());
            if (t < 0) throw new FlowsheetFailure("crude.tag", entry.getKey());
            if (crude.factors().containsKey(entry.getKey()) || crude.targets().containsKey(entry.getKey())) throw new FlowsheetFailure("crude.twice", entry.getKey());
            contents[t] = new double[carriers];
            for (var on : entry.getValue().entrySet()) {
                int c = components.indexOf(on.getKey());
                if (c < 0 || c >= carriers || !(on.getValue() > 0)) continue;
                // A hand-edited file may state a tag on a compound that does not carry it. No cap: the cap bounds the profile's
                // placement, not a copied stream's own tags, which are what the engine gave it (CONTENTS_DISPLAY_REVIEW.md,
                // paste A and the even re-spread).
                if (!model.carriesAt(t, c)) throw new FlowsheetFailure("crude.content.carrier", entry.getKey(), on.getKey());
                contents[t][c] = on.getValue();
            }
        }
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
     * A sheet vessel's water chemistry (WP8b, D15): the world's closure ({@link AqueousExchange#answer}) on the
     * held stream, where it holds free water, before its phases split. Where only ions move, the temperature and the pressure stay and
     * the fluid is restated on the new amounts with the same solids; where gas binds to an amine, or leaves it, the stream keeps its enthalpy and its
     * temperature follows, as a vessel keeps its energy. A vessel asks again at each start; a sheet's drum has no next one, so the closure is asked of its
     * own end until it moves nothing ({@link AqueousExchange.Approach}), and what leaves is at rest. Not at rest after {@link #MOST_ANSWERS} the last
     * answer leaves, and where there is none (the law, a flash or the enthalpy's closure) the split it stands at, each with a notice of
     * {@code unit}. A compound that became ions is mass on a tag now, which no
     * stream's {@code mass} counts, so the fluid's mass and enthalpy it lost are booked on {@code report} as leaving the sheet
     * there ({@link Report#leaves}; a gain, as with a debt settled, is a negative leaving): the run's mass and energy balances
     * close over the unit. The pH of the free water is the reading {@code ph} (NaN where nothing was solved).
     */
    public static FlowStream speciate(FlowThermo thermo, String unit, FlowStream held, Report report) {
        if (held.empty() || held.state() == null || thermo.tagModel().aqueous() == null) return held;
        var out = held;
        double pH = Double.NaN;
        var approach = new AqueousExchange.Approach();
        try {
            for (int answers = 0; SoluteExchange.freeWater(thermo.model(), out.state()) > 0; answers++) {
                var from = out;
                var state = from.state();
                var answer = AqueousExchange.answer(thermo.model(), thermo.tagModel(), from.amounts(), from.tags(), state,
                        (kelvin, amounts) -> thermo.model().flashTP(kelvin, state.pressure(), amounts, thermo.checkpoint()).withSolids(state.solids()), FluidThermodynamics.State::enthalpy, approach);
                if (answer == null) {
                    if (approach.refused()) report.note(Note.warning(unit, "aqueous.no_answer"));
                    break;
                }
                if (answers == MOST_ANSWERS) {
                    report.note(Note.warning(unit, "aqueous.unsettled"));
                    break;
                }
                var after = answer.kg() == null ? from.tags() : thermo.tagModel().set(answer.kg());
                var restated = answer.state();
                out = restated != null ? new FlowStream(restated.temperature(), restated.pressure(), answer.amounts(), restated.enthalpy(), restated.mass(), restated, after)
                        : thermo.atEnthalpy(from.pressure(), from.enthalpy() + answer.energy(), answer.amounts(), from.temperature(), from.solids(), after);
                pH = answer.pH();
            }
        } catch (SparseNewton.Nonconvergence | IllegalArgumentException | FlowsheetFailure unanswered) {
            // As a world's vessel: the drum keeps the split it has.
            SolverDiagnostics.count(SolverDiagnostics.aqueousSkips);
            report.note(Note.warning(unit, "aqueous.no_answer"));
        }
        if (out == held) {
            if (held.tags() != null) report.reading(PH, Double.NaN);
            return held;
        }
        report.leaves(held.mass() - out.mass(), held.enthalpy() - out.enthalpy());
        report.reading(PH, pH);
        return out;
    }

    /** The most answers of the water chemistry a drum takes ({@link #speciate}). */
    static final int MOST_ANSWERS = 40;

    /** The reading of a unit's free-water pH (WP8b): a vessel's, a kettle's or a column's sour water. */
    public static final String PH = "ph";

    /**
     * A vessel's phase outlets carrying {@code held}'s tags by the network's rule per carrier ({@link PhaseSplit}): a bound tag
     * with its carrier's moles in every phase, a dissolved one with its carrier's liquid, an acid gas with the liquids where its
     * carrier has liquid; {@code liquid[k]} whether outlet {@code k} is a liquid. What no outlet holds goes to the first with
     * flow, on its carrier. With no tags on {@code held} the outlets are returned as they are. {@code aqueous[k]} (null: none)
     * whether outlet {@code k} is the free water: the water's ions go with it alone (WP6 P3a).
     */
    public static List<FlowStream> phases(FlowThermo thermo, FlowStream held, List<FlowStream> outlets, boolean[] liquid) { return phases(thermo, held, outlets, liquid, null); }
    public static List<FlowStream> phases(FlowThermo thermo, FlowStream held, List<FlowStream> outlets, boolean[] liquid, boolean[] aqueous) {
        var tags = held.tags();
        if (tags == null) return outlets;
        int n = outlets.size();
        var moles = new double[n][];
        for (int k = 0; k < n; k++) moles[k] = outlets.get(k).amountsView();
        var result = PhaseSplit.split(thermo.tagModel(), tags.kg(), moles, liquid, aqueous != null ? aqueous : new boolean[n]);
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
     * A column unit's products after its top (WP8b, plan 7.4 and 8.3, the world's {@code ColumnOperation} cycle): the acid and
     * base gases of {@code pooled} (what the feed, the steam rows and an ejector's motive steam brought) split on the sour water
     * by {@link TopSplit#split}, then the rest by {@link #split} (TagSplit) with the bottoms as the liquid. {@code products} are
     * the column's in the order off gas, distillate, sour water, bottoms, then its draws, each at its own temperature and
     * pressure. The receiver stands at the sour water's temperature and pressure (the distillate's where no water leaves, and
     * then nothing is solved). Where no overhead product has flow, a compound's molecular part goes by the products' own shares
     * of it (the bottoms where none holds it). Each product whose entry compounds moved is restated at its own temperature and
     * pressure; the fluid mass and enthalpy the top turned into ions (or gained from a settled debt) are booked on
     * {@code report} as leaving there ({@link Report#leaves}), so the unit's balances close. The entries' ion rows go on the
     * sour water's water; a kept debt (D15) leaves on the sour water's water where it has flow, else on the bottoms on its
     * carriers as pooled, so each entry closes over the unit. The sour water's pH is the reading {@link #PH}. With
     * {@code pooled} null, or no speciation in the model, this is {@link #split}. In amine service ({@code solvent}) what
     * stays dissolved in the solvent stands in the bottoms' water ({@link com.wormzjl.icheme.science.plant.column.AqueousService#salts}).
     */
    public static List<FlowStream> top(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> products, Report report, boolean solvent) {
        var plan = pooled == null ? null : thermo.tagModel().aqueous();
        if (!solvent || pooled == null || products.get(BOTTOMS).empty()) return top(thermo, pooled, products, report, plan, true);
        var model = thermo.tagModel();
        double[][] kg = pooled.kg(), rows = new double[kg.length][pooled.carriers()];
        double[] salts = com.wormzjl.icheme.science.plant.column.AqueousService.salts(model, kg);
        for (int t = 0; t < rows.length; t++) rows[t][pooled.carriers() - 1] = salts[t];
        var out = new ArrayList<>(top(thermo, model.set(kg), products, report, plan, false));
        out.set(BOTTOMS, out.get(BOTTOMS).withTags(out.get(BOTTOMS).tags().plus(model.set(rows))));
        return out;
    }

    /**
     * A sour water stripper's products in {@link #top}'s order, each gas whole in them: the share {@code ions} give of what the bottoms hold of each
     * compound becomes its ion, a tag on their water, and the fluid's mass and enthalpy it takes, at the running column's own price, are booked as
     * leaving, as a receiver's are; null without a flow. The strong ions and what else is dissolved go down with the water, the rest by {@link #split}.
     */
    public static List<FlowStream> sourWater(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> products, Report report, com.wormzjl.icheme.science.plant.column.SplitTable.Solvent.@Nullable Ions ions) {
        var model = thermo.tagModel();
        var held = products.get(BOTTOMS);
        if (held.empty() || model.tagCount() == 0) return split(thermo, pooled, products, BOTTOMS);
        double[][] kg = pooled == null ? new double[model.tagCount()][held.amountsView().length] : pooled.kg(), rows = new double[kg.length][held.amountsView().length];
        double[] salts = com.wormzjl.icheme.science.plant.column.AqueousService.dissolved(model, kg);
        int water = thermo.water();
        for (int t = 0; t < rows.length; t++) rows[t][water] = salts[t];
        double[] left = held.amounts();
        double less = 0;
        boolean ionised = false;
        var plan = model.aqueous();
        if (ions != null && plan != null) for (int m : plan.tagged()) {
            int c = plan.compound(m);
            double x = plan.strong(m) ? 0 : left[c] * ions.share(c);
            if (!(x > 0)) continue;
            left[c] -= x;
            less += x * ions.leaving(c);
            rows[plan.tag(m)][water] += x * plan.molarMass(m);
            ionised = true;
        }
        var moved = new ArrayList<>(products);
        if (ionised) {
            var restated = thermo.atEnthalpy(held.pressure(), held.enthalpy() - less, left, held.temperature(), held.solids());
            report.leaves(held.mass() - restated.mass(), held.enthalpy() - restated.enthalpy());
            moved.set(BOTTOMS, restated);
        }
        var out = new ArrayList<>(split(thermo, model.set(kg), moved, BOTTOMS));
        var tags = out.get(BOTTOMS).tags();
        out.set(BOTTOMS, out.get(BOTTOMS).withTags(tags == null ? model.set(rows) : tags.plus(model.set(rows))));
        return out;
    }

    /**
     * An absorber's two products, its treated gas and its bottoms, after its trays: what is dissolved goes down with the solvent
     * where that holds water ({@link com.wormzjl.icheme.science.plant.column.AqueousService#dissolved}), the rest by {@link #split}.
     */
    public static List<FlowStream> contact(FlowThermo thermo, @Nullable TagSet pooled, FlowStream gas, FlowStream bottoms) {
        var outlets = List.of(gas, bottoms);
        if (pooled == null || !(bottoms.amountsView()[thermo.water()] > 0)) return split(thermo, pooled, outlets, 1);
        var model = thermo.tagModel();
        double[][] kg = pooled.kg(), rows = new double[kg.length][pooled.carriers()];
        double[] salts = com.wormzjl.icheme.science.plant.column.AqueousService.dissolved(model, kg);
        for (int t = 0; t < rows.length; t++) rows[t][pooled.carriers() - 1] = salts[t];
        var out = split(thermo, model.set(kg), outlets, 1);
        return List.of(out.get(0), out.get(1).withTags(out.get(1).tags().plus(model.set(rows))));
    }

    /** {@link #top(FlowThermo, TagSet, List, Report, boolean)} in hydrocarbon service. */
    public static List<FlowStream> top(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> products, Report report) {
        return top(thermo, pooled, products, report, false);
    }

    private static List<FlowStream> top(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> products, Report report, com.wormzjl.icheme.science.aqueous.@Nullable AqueousPlan plan, boolean acids) {
        if (plan == null) return split(thermo, pooled, products, BOTTOMS);
        var model = thermo.tagModel();
        int n = products.size(), carriers = pooled.carriers();
        var moles = new double[n][];
        var pooledMoles = new double[carriers];
        for (int k = 0; k < n; k++) {
            moles[k] = products.get(k).amounts();
            for (int c = 0; c < carriers; c++) pooledMoles[c] += moles[k][c];
        }
        int gas = flows(products, OFF_GAS), liquid = flows(products, DISTILLATE), sour = flows(products, SOUR_WATER);
        var receiver = sour >= 0 ? products.get(sour) : liquid >= 0 ? products.get(liquid) : null;
        double kelvin = receiver == null ? Double.NaN : receiver.temperature(), pascal = receiver == null ? Double.NaN : receiver.pressure();
        var phases = new double[][]{gas < 0 ? null : moles[gas], liquid < 0 ? null : moles[liquid], sour < 0 ? null : moles[sour]};
        var vapour = new boolean[]{true, false, false};
        var result = TopSplit.splitWith(plan, acids, pooled.kg(), pooledMoles, moles, alone -> lone(moles, alone), gas, liquid, sour, kelvin,
                compound -> SoluteExchange.fugacityPerMole(thermo.model(), kelvin, pascal, compound, phases, vapour), thermo.molarMass(plan.water()));
        var moved = new ArrayList<FlowStream>(n);
        double mass = 0, enthalpy = 0;
        for (int k = 0; k < n; k++) {
            var product = products.get(k);
            boolean changed = false;
            var amounts = moles[k].clone();
            for (int c = 0; c < carriers; c++) {
                if (result.change()[k][c] == 0) continue;
                amounts[c] = result.after()[k][c];
                changed = true;
            }
            if (!changed) { moved.add(product); continue; }
            var restated = thermo.atTemperature(product.temperature(), product.pressure(), amounts, product.solids());
            mass += product.mass() - restated.mass();
            enthalpy += product.enthalpy() - restated.enthalpy();
            moved.add(restated);
        }
        report.leaves(mass, enthalpy);
        report.reading(PH, result.pH());
        var out = new ArrayList<>(split(thermo, model.set(result.rest()), moved, BOTTOMS));
        var rows = result.tags();
        var kept = result.kept();
        int debtor = sour >= 0 && !moved.get(sour).empty() ? sour : !moved.get(BOTTOMS).empty() ? BOTTOMS : -1;
        for (int k = 0; k < n && debtor < 0; k++) if (!moved.get(k).empty()) debtor = k;
        int water = model.water();
        for (int t = 0; t < kept.length; t++) {
            double sum = 0;
            for (int c = 0; c < carriers; c++) sum += kept[t][c];
            if (sum == 0 || debtor < 0) continue;
            if (debtor == sour) rows[sour][t][water] += sum;
            else for (int c = 0; c < carriers; c++) rows[debtor][t][c] += kept[t][c];
        }
        for (int k = 0; k < n; k++) {
            var stream = out.get(k);
            if (stream.empty() || zero(rows[k])) continue;
            var held = stream.tags();
            var add = model.set(rows[k]);
            out.set(k, stream.withTags(held == null ? add : held.plus(add)));
        }
        return out;
    }

    /** The column's products in {@link #top}'s order. */
    public static final int OFF_GAS = 0, DISTILLATE = 1, SOUR_WATER = 2, BOTTOMS = 3;

    /** {@code products}' index {@code k} where it has flow, else -1. */
    private static int flows(List<FlowStream> products, int k) {
        return products.get(k).empty() ? -1 : k;
    }

    /**
     * {@link TopSplit.Lone} on a sheet: {@code alone} by each product's own share of each compound; where no product holds it,
     * to the bottoms, or the first product with flow where the bottoms have none.
     */
    private static double[][] lone(double[][] moles, double[] alone) {
        int n = moles.length, carriers = alone.length;
        var rows = new double[n][carriers];
        int fallback = -1;
        for (int k = BOTTOMS; k < BOTTOMS + n && fallback < 0; k++) {
            double sum = 0;
            for (double v : moles[k % n]) sum += v;
            if (sum > 0) fallback = k % n;
        }
        if (fallback < 0) fallback = BOTTOMS;
        for (int c = 0; c < carriers; c++) {
            if (alone[c] == 0) continue;
            double total = 0;
            int last = -1;
            for (int k = 0; k < n; k++) if (moles[k][c] > 0) { total += moles[k][c]; last = k; }
            if (last < 0) { rows[fallback][c] = alone[c]; continue; }
            double rest = alone[c];
            for (int k = 0; k < last; k++) {
                if (!(moles[k][c] > 0)) continue;
                double share = alone[c] * (moles[k][c] / total);
                rows[k][c] = share;
                rest -= share;
            }
            rows[last][c] = rest;
        }
        return rows;
    }

    private static boolean zero(double[][] rows) {
        for (var row : rows) for (double v : row) if (v != 0) return false;
        return true;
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

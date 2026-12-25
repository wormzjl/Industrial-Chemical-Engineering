package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizedPassages;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.BottomSite;
import com.wormzjl.icheme.science.plant.column.SplitTable;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.SiteReaction;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A sheet's reaction sites (batch 2026-11-16-solute-reaction-system, WP8c; plan 7.2, 8.2, 8.5): a heat side's records over its
 * passage and the residence time that drives them, the world's own laws on a stream's tags. Minecraft-free.
 *
 * <p>The residence time is the world's ({@code Reactions.side}, D-r10): the passage's volume over the oil liquid's volume flow,
 * the mean of its two ends, an end without oil liquid taking the other's. The volume is the unit's sized passage's
 * ({@link Passages#volume}); an unsized fired heater's is its Auto size's from its own duty ({@link #autoCoils}); an unsized
 * exchanger's its Auto size's where both its sides are solved in one calculation ({@link #autoExchanger}), else none.</p>
 *
 * <p>The records a sheet runs ({@link #records}): first-order and at-once laws only: on a heat side the chloride's hydrolysis
 * and the caustic's at-once records; in a column's sump those and the resins', asphaltenes' and cores' records. Held back on a
 * sheet, in this one place ({@link #heldBack}), each a reading of 0 conversion on the unit: thermal cracking (T3 on the sheet
 * comes after the T3 thread's stages), surface coking (its scale is a world setting, the fouling asymptote, with no sheet
 * fact behind it) and the heat side's ammonium chloride salt (it needs its solid on a wall, which a sheet's stream has not).</p>
 */
public final class SheetReactions {
    private SheetReactions() {
    }

    /** A unit's reading of its residence time, s (NaN: none could be had). */
    public static final String RESIDENCE = "residence";
    /** A unit's reading where a heat side had no residence time and applied no record: 1. */
    public static final String NO_RESIDENCE = "residence_unknown";
    /** A unit's reading of the deposit its records made, kg/s. */
    public static final String DEPOSIT = "deposit";
    /** The prefix of a record's conversion reading: its share {@code X}, by the record's id. */
    public static final String CONVERSION = "conversion/";

    /** The catalog's records of {@code site} that a sheet runs: first-order and at-once laws, in the catalog's order. */
    public static List<Reaction> records(FlowThermo thermo, Reaction.Site site) {
        var catalog = thermo.catalog();
        if (catalog == null) return List.of();
        return catalog.reactions().stream().filter(r -> r.sites().contains(site) && (r.law() instanceof Reaction.FirstOrder || r.law() instanceof Reaction.Transfer)).toList();
    }

    /**
     * The catalog's records of {@code site} a sheet holds back (see the class): the cracking law, the threshold deposit (surface
     * coking), the equilibrium salt and an amine's loss (a sheet has no amine service). Each gives a reacting unit a conversion reading of 0, so its page can say the record is
     * not on a sheet.
     */
    public static List<Reaction> heldBack(FlowThermo thermo, Reaction.Site site) {
        return heldBack(thermo.catalog(), site);
    }

    /** {@link #heldBack(FlowThermo, Reaction.Site)} on {@code catalog} (a page reads it with no {@link FlowThermo}); none without one. */
    public static List<Reaction> heldBack(@Nullable com.wormzjl.icheme.science.material.MaterialCatalog catalog, Reaction.Site site) {
        if (catalog == null) return List.of();
        return catalog.reactions().stream().filter(r -> r.sites().contains(site)
                && (r.law() instanceof Reaction.Cracking || r.law() instanceof Reaction.ThresholdDeposit || r.law() instanceof Reaction.Equilibrium || r.law() instanceof Reaction.Degradation)).toList();
    }

    /** {@code stream}'s oil liquid volume flow, m³/s: its oil slot's volume; 0 where it holds none. */
    public static double oilFlow(FlowStream stream) {
        var state = stream.state();
        if (stream.empty() || state == null) return 0;
        int slot = state.slot(FluidThermodynamics.OIL);
        return slot < 0 ? 0 : state.slotVolume(slot);
    }

    /** {@code volume} m³ over the mean oil liquid volume flow of {@code in} and {@code out}, s; 0 where either is none. */
    public static double residence(double volume, FlowStream in, FlowStream out) {
        double a = oilFlow(in), b = oilFlow(out);
        if (!(a > 0)) a = b;
        if (!(b > 0)) b = a;
        double flow = (a + b) / 2;
        return volume > 0 && flow > 0 ? volume / flow : 0;
    }

    /**
     * The coils' volume of the Auto heater for a pair that fires {@code duty} W (m³; NaN for none): {@code HeaterSizing.auto}
     * at {@code duty} times the design flow, its coils by {@link SizedPassages#coilVolume}. A pure function of the duty.
     */
    public static double autoCoils(double duty, double designFlow, String passage) {
        if (!(duty > 0)) return Double.NaN;
        var size = HeaterSizing.auto(new HeaterSizing.Load(duty / 1e6 * designFlow, null), null).size();
        return size == null ? Double.NaN : SizedPassages.coilVolume(size, passage);
    }

    /**
     * The Auto exchanger's volumes {tube, shell} for its two solved sides (m³; null where none): {@code ExchangerSizing.Load.of}
     * at the design flow and {@code ExchangerSizing.auto}. A kettle's shell, its pool, has none (NaN).
     */
    public static double @Nullable [] autoExchanger(boolean kettle, FlowStream tubeIn, FlowStream tubeOut, FlowStream shellIn, FlowStream shellOut, double designFlow, FlowThermo thermo) {
        if (tubeIn.empty() || shellIn.empty()) return null;
        var basis = new DesignBasis(designFlow, DesignBasis.DEFAULT.lineLength(), DesignBasis.DEFAULT.paFall());
        ExchangerSizing.Load load;
        try {
            load = ExchangerSizing.Load.of(kettle, tubeIn, tubeOut, shellIn, shellOut, basis, thermo, new MixtureViscosity.Workspace());
        } catch (IllegalArgumentException refused) {
            return null;
        }
        var size = load == null ? null : ExchangerSizing.auto(load).size();
        if (size == null) return null;
        return new double[]{SizedPassages.tubeVolume(size), kettle ? Double.NaN : SizedPassages.shellVolume(size)};
    }

    /**
     * {@code out} with the records of a heat side applied to its tags over a passage from {@code in} whose volume
     * {@code volume} gives, m³, asked only where a record acts (NaN: no residence time, no record, and the reading
     * {@link #NO_RESIDENCE}). A record acts where the hotter end lies in its window (the world's {@code Reactions.inside}); a
     * first-order record converts {@code X = 1 - exp(-k τ)} with {@code k} the Simpson mean of the inlet, the middle and the
     * outlet temperature; an at-once record settles ({@link SiteReaction}). No compound moles change: the stream's moles and
     * enthalpy stay the unit's, and a record's heat is booked on {@code report} as leaving there. Readings, after
     * {@code prefix} (an exchanger's {@code tube/}, {@code shell/}): {@link #RESIDENCE}, each acting record's
     * {@link #CONVERSION}. A stream without tags, or where no record's window holds, is returned as it is, with no reading.
     */
    public static FlowStream side(FlowThermo thermo, FlowStream in, FlowStream out, java.util.function.DoubleSupplier volume, Report report, String prefix) {
        var tags = out.tags();
        if (tags == null || out.empty() || in.empty()) return out;
        for (var held : heldBack(thermo, Reaction.Site.HEAT_SIDE)) report.reading(prefix + CONVERSION + held.id(), 0);
        var records = records(thermo, Reaction.Site.HEAT_SIDE);
        var hot = (out.temperature() >= in.temperature() ? out : in).state();
        if (records.isEmpty() || hot == null) return out;
        var model = thermo.tagModel();
        int n = records.size();
        var used = new int[n][];
        var made = new int[n][];
        var acts = new boolean[n];
        boolean any = false;
        for (int r = 0; r < n; r++) {
            var record = records.get(r);
            used[r] = SiteReaction.indices(model, record.uses().stream().map(Reaction.Use::tag).toList());
            made[r] = SiteReaction.indices(model, record.makes().stream().map(Reaction.Make::tag).toList());
            acts[r] = used[r] != null && made[r] != null && inside(record.window(), hot);
            any |= acts[r];
        }
        if (!any) return out;
        double v = volume.getAsDouble();
        if (!(v > 0)) {
            report.reading(prefix + RESIDENCE, Double.NaN);
            report.reading(prefix + NO_RESIDENCE, 1);
            return out;
        }
        double tau = residence(v, in, out);
        report.reading(prefix + RESIDENCE, tau);
        if (!(tau > 0)) return out;
        var k = new double[n];
        double t0 = in.temperature(), t1 = out.temperature();
        for (int r = 0; r < n; r++) if (acts[r] && records.get(r).law() instanceof Reaction.FirstOrder first) k[r] = first.k(t0, (t0 + t1) / 2, t1);
        var outcome = SiteReaction.react(model, records, used, made, acts, tags.kg(), out.amountsView(), k, tau, 0);
        var kg = tags.kg();
        var delta = outcome.delta();
        for (int t = 0; t < kg.length; t++) for (int c = 0; c < kg[t].length; c++) if (delta[t][c] != 0) kg[t][c] += delta[t][c];
        for (int r = 0; r < n; r++) if (acts[r]) report.reading(prefix + CONVERSION + records.get(r).id(), outcome.share()[r]);
        double deposit = 0;
        for (double d : outcome.deposit()) deposit += d;
        if (deposit != 0) report.reading(prefix + DEPOSIT, deposit);
        if (outcome.heat() != 0) report.leaves(0, outcome.heat());
        return out.withTags(model.set(kg));
    }

    /** What a column's bottom did (WP8c): the pooled tags it leaves for the top, and the bottoms, restated where a record's heat moved them. */
    public record Bottom(@Nullable TagSet pooled, FlowStream bottoms) {}

    /**
     * A column's bottom as a reaction site on a sheet (WP8c; the world's {@code ColumnOperation} cycle, plan 7.2, 8.2, 8.5):
     * {@code pooled} (what the feed, the steam and an ejector's steam brought) through {@link BottomSite#apply} with the
     * catalog's {@code COLUMN_BOTTOM} records (those of {@link #records}), at the bottoms' temperature, for the sump's residence
     * time: the world's own {@code SplitTable.Sump}, {@code ColumnTrays.sumpVolume} of {@code diameter} (the one the V3 input
     * took) over the bottoms' liquid volume flow. No diameter (a prescribed drop), no bottoms or no liquid: no site. A record's
     * heat comes off the bottoms, restated at their pressure and the lower enthalpy, as the world's {@code Account} takes it
     * off the bottoms' energy. The tray deposit leaves the tags as the reading {@link #DEPOSIT} (kg/s). Readings:
     * {@link #RESIDENCE}, each acting record's {@link #CONVERSION}. {@code products}: the column's, the bottoms at
     * {@code bottoms}.
     */
    public static Bottom bottom(FlowThermo thermo, @Nullable TagSet pooled, List<FlowStream> products, int bottoms, double diameter, Report report) {
        var b = products.get(bottoms);
        if (pooled == null || b.empty() || b.state() == null || !(diameter > 0)) return new Bottom(pooled, b);
        double held = b.total(), liquid = FluidThermodynamics.liquidStreamVolume(b.state());
        if (!(liquid > 0)) return new Bottom(pooled, b);
        double tau = new SplitTable.Sump(ColumnTrays.sumpVolume(diameter), liquid / held).residence(held, 1);
        report.reading(RESIDENCE, tau);
        for (var back : heldBack(thermo, Reaction.Site.COLUMN_BOTTOM))
            // An amine's loss: only where the bottoms hold that amine.
            if (!(back.law() instanceof Reaction.Degradation law) || holds(b, thermo.axis().indexOf(law.amine()))) report.reading(CONVERSION + back.id(), 0);
        var records = records(thermo, Reaction.Site.COLUMN_BOTTOM);
        int carriers = pooled.carriers();
        var pooledMoles = new double[carriers];
        for (var p : products) {
            var a = p.amountsView();
            for (int c = 0; c < carriers; c++) pooledMoles[c] += a[c];
        }
        var site = BottomSite.apply(thermo.tagModel(), records, pooled.kg(), pooledMoles, b.amounts(), b.temperature(), tau);
        for (int r = 0; r < records.size(); r++) if (site.share()[r] != 0) report.reading(CONVERSION + records.get(r).id(), site.share()[r]);
        if (site.depositKg() != 0) report.reading(DEPOSIT, site.depositKg());
        var restated = site.heat() == 0 ? b : thermo.atEnthalpy(b.pressure(), b.enthalpy() - site.heat(), b.amounts(), b.temperature(), b.solids());
        return new Bottom(thermo.tagModel().set(site.pooled()), restated);
    }

    private static boolean holds(FlowStream stream, int component) { return component >= 0 && stream.amountsView()[component] > 0; }

    /** Whether {@code state} lies in {@code window}: the temperature first, then the phases (the world's {@code Reactions.inside}). */
    static boolean inside(Reaction.Window window, FluidThermodynamics.State state) {
        if (state.temperature() < window.minimumKelvin()) return false;
        if (window.oil() && !FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return false;
        if (window.freeWater() && !FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS)) return false;
        if (window.freeWaterForbidden() && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS)) return false;
        return !window.gas() || FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS);
    }
}

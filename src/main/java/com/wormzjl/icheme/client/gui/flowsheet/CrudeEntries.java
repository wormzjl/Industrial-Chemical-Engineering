package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.solute.StockContents;
import com.wormzjl.icheme.science.solute.TagKind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A feed's crude as an assay sheet states it (batch 2026-11-16-solute-reaction-system, WP8e, the owner's pick 1A): the whole
 * crude's sulfur, nickel, vanadium, asphaltenes, salt, hydrolysable chloride and acid number, each read as a vessel's page
 * reads a stock ({@link StockContents}) on the tags the run gives the feed ({@link SheetTags#crude}). The file keeps what it
 * kept (format 2): a profile tag's factor, a holdup tag's target. A typed value is solved back to the one factor or
 * target that gives it on the feed's present cuts, the others held; when the cuts change later, the factor or target stays
 * and the whole-crude value moves. A tag the crude states per carrier (a pasted stream's own, {@link Flowsheet.Crude#carriers})
 * keeps its split over the carriers: a typed value scales its stated contents by one ratio, and 0 clears them. Minecraft-free.
 */
public final class CrudeEntries {
    /** The bisection's steps: a double's mantissa and the doublings of the bracket. */
    private static final int STEPS = 200;

    private CrudeEntries() {
    }

    /**
     * One entry: its tag id, the key of its name and its row on a vessel's page ({@code contents_<name>}), its unit and its
     * shown digits, the vessel page's.
     */
    public record Entry(String tag, String name, String unit, int digits) {
    }

    /** The entries {@code axis} has a tag for, in the assay sheet's order. */
    public static List<Entry> entries(StockContents.Axis axis) {
        var model = axis.tags();
        var out = new ArrayList<Entry>();
        int[] index = {axis.sulfur(), axis.nickel(), axis.vanadium(), axis.asphaltenes(), axis.salt(), axis.hydrolysable(), axis.acid()};
        String[] names = {"sulfur", "nickel", "vanadium", "asphaltenes", "salt", "hydrolysable", "acid"};
        String[] units = {"wt%", "mg/kg", "mg/kg", "wt%", "PTB", "mg/kg", DeviceMeters.ACID_UNIT};
        int[] digits = {2, 1, 1, 2, 1, 1, 2};
        for (int i = 0; i < index.length; i++) if (index[i] >= 0) out.add(new Entry(model.tags().get(index[i]).id(), names[i], units[i], digits[i]));
        return out;
    }

    /** {@code e}'s value in {@code r}, NaN for none. */
    public static double value(StockContents.@Nullable Reading r, Entry e) {
        if (r == null) return Double.NaN;
        return switch (e.name()) {
            case "sulfur" -> r.sulfur();
            case "nickel" -> r.nickel();
            case "vanadium" -> r.vanadium();
            case "asphaltenes" -> r.asphaltenes();
            case "salt" -> r.salt();
            case "hydrolysable" -> r.hydrolysableChloride();
            case "acid" -> r.acidNumber();
            default -> Double.NaN;
        };
    }

    /**
     * The whole crude's readings of {@code crude} on a feed of {@code moles} (mol/s on the axis, whose carriers are
     * {@code components} by id), null where it holds no oil or the crude names a tag the data lacks.
     */
    public static StockContents.@Nullable Reading reading(StockContents.Axis axis, List<String> components, Flowsheet.Crude crude, double[] moles) {
        var model = axis.tags();
        if (moles.length != model.carrierCount()) return null;
        double oil = 0;
        for (int c = 0; c < moles.length; c++) if (c != model.water() && moles[c] > 0) oil += moles[c];
        if (!(oil > 0)) return null;
        try {
            var tags = SheetTags.crude(model, components, crude, moles);
            return StockContents.of(axis, new StockContents.Stock(tags, moles, oil, Double.NaN, 0, 0, Double.NaN));
        } catch (RuntimeException refused) {
            return null;
        }
    }

    /**
     * {@code crude} with entry {@code e} at {@code wanted} (its unit) on the feed's present cuts: its factor (a profile tag) or
     * its target (a tag spread over the cuts by their holdup weights, whose reading is linear in the target up to its cap) solved by
     * bisection, every other factor and target held. A value under what the others give (salt counts the hydrolysable
     * chloride's chlorine too) sets 0; one above what the tag's cap allows sets the most it can give. A tag the crude states
     * per carrier is solved as one ratio on its stated contents, its split kept; 0 clears them (the tag stated on no carrier).
     * Unchanged where the feed holds no oil.
     */
    public static Flowsheet.Crude typed(StockContents.Axis axis, List<String> components, Flowsheet.Crude crude, double[] moles, Entry e, double wanted) {
        if (!(wanted >= 0) || !Double.isFinite(wanted) || reading(axis, components, crude, moles) == null) return crude;
        var model = axis.tags();
        int t = model.indexOf(e.tag());
        boolean stated = crude.carriers().containsKey(e.tag());
        boolean target = model.tags().get(t).distribution() == TagKind.Distribution.HOLDUP;
        java.util.function.DoubleFunction<Flowsheet.Crude> at = stated ? x -> scaled(crude, e.tag(), x) : x -> with(crude, e.tag(), target, x);
        double lo = 0, hi = stated ? 1 : target ? Math.max(1e-6, crude.targets().getOrDefault(e.tag(), 0.0)) : Math.max(1, crude.factors().getOrDefault(e.tag(), 1.0));
        if (value(reading(axis, components, at.apply(0), moles), e) >= wanted) return at.apply(0);
        int grow = 0;
        while (value(reading(axis, components, at.apply(hi), moles), e) < wanted && grow++ < 60) {
            lo = hi;
            hi *= 2;
        }
        if (grow > 60) return crude;
        for (int i = 0; i < STEPS && hi - lo > Math.ulp(hi); i++) {
            double mid = .5 * (lo + hi);
            if (value(reading(axis, components, at.apply(mid), moles), e) < wanted) lo = mid;
            else hi = mid;
        }
        return at.apply(hi);
    }

    /** {@code crude} with tag {@code tag}'s stated contents times {@code ratio}; 0 leaves the tag stated on no carrier. */
    static Flowsheet.Crude scaled(Flowsheet.Crude crude, String tag, double ratio) {
        var carriers = new LinkedHashMap<>(crude.carriers());
        var row = new LinkedHashMap<String, Double>();
        if (ratio > 0) crude.carriers().get(tag).forEach((component, kgPerKg) -> row.put(component, kgPerKg * ratio));
        carriers.put(tag, row);
        return new Flowsheet.Crude(crude.label(), crude.factors(), crude.unknown(), crude.targets(), carriers);
    }

    /** {@code crude} with tag {@code tag}'s factor or target {@code x}. */
    static Flowsheet.Crude with(Flowsheet.Crude crude, String tag, boolean target, double x) {
        var factors = new LinkedHashMap<>(crude.factors());
        var targets = new LinkedHashMap<>(crude.targets());
        if (target) targets.put(tag, x);
        else factors.put(tag, x);
        return new Flowsheet.Crude(crude.label(), factors, crude.unknown(), targets, crude.carriers());
    }
}

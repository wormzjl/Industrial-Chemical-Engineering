package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import org.jetbrains.annotations.Nullable;

/**
 * A boiler drum at steady state on a sheet (batch 2026-12-04-steam-generation WP9, plan sections 3.3 and 3.11): the world's
 * boiler unit ({@code BoilerOperation}) with its cycle averaged out. The drum stands at its set {@code P_set}. Its steam is stated
 * at {@code h_g} of the world's release floor (Q1 B): a fired drum's at {@code h_g(T_sat(outlet))}, saturated at the outlet
 * pressure {@link BoilerLaws#outlet} (the set less the outlet's loss, batch 2026-12-11-boiler-one-pressure), the difference from
 * {@code h_g(P_set)} counted in the drum's heat (batch 2026-12-10-test-world-utilities, D9); a kettle's, whose floor is its set,
 * at {@code h_g(P_set)} throttled to the outlet pressure. The blowdown leaves at {@code h_f(P_set)} at the outlet pressure (it
 * flashes in the line). The blowdown law holds the drum's dissolved salts at the target {@code b}: with the feed's {@code f} (kg
 * per kg of water), {@code B = S f/(b − f)}, so of each kg of feed {@code (b − f)/b} leaves as steam and {@code f/b} as blowdown.
 * The salts are {@code dissolved_salts} and 1.648 times the chlorine of {@code salt} and {@code hydrolysable_chloride}; the
 * hardness precipitates in the drum and is no salt (plan 3.1). Of the hardness, {@link BoilerLaws#KAPPA} of what the steam leaves
 * behind lands on the wall, the rest leaves as sludge with the blowdown: at steady state the drum water holds
 * {@code c = F H/(B + κ S)} and the scale grows at {@code κ S c}.
 *
 * <p>Water the sheet states no contents for is the sheet's water: the design basis's hardness and the intake's dissolved salts
 * (plan 3.2), {@link #INTAKE_SALTS}. Water that arrives with a crude carries its own tags, whose hardness default is 0.
 * Compounds other than water pass to the steam at the enthalpy they came with (Q6 A), with a notice.
 *
 * <p>Pure functions of the sheet's model; enthalpies on its datum, which is the network's, so the capacity is
 * {@link BoilerLaws#capacity} on the model's own {@code h_g − h_f(105 °C)} (WP3 correction (a)).
 */
public final class SteamDrum {
    /** The intake's dissolved salts, kg per kg of water: moderate water's 110 mg/kg (plan 3.2, the water rule's contents). */
    public static final double INTAKE_SALTS = 110e-6;
    /** Sodium chloride over chlorine, kg/kg: a chlorine tag's kg as salt (plan 3.1). */
    public static final double SALT_PER_CHLORINE = 1.648;
    /** Below this share of the feed's moles, other compounds raise no notice. */
    private static final double TRACE = 1e-9;

    private SteamDrum() {
    }

    /**
     * A water's quality, kg per kg of its water: its hardness (as CaCO3) and its dissolved salts as the blowdown law counts them.
     */
    public record Water(double hardness, double salts) {
    }

    /** {@code stream}'s water quality: its tags where it states them, else the sheet's water ({@code sheetHardness}, the intake's salts). */
    public static Water water(FlowThermo thermo, FlowStream stream, double sheetHardness) {
        var tags = stream.tags();
        if (tags == null) return new Water(sheetHardness, INTAKE_SALTS);
        double water = stream.amountsView()[thermo.water()] * thermo.waterMass();
        if (!(water > 0)) return new Water(0, 0);
        var model = thermo.tagModel();
        return new Water(total(tags, model.indexOf("hardness")) / water, salts(tags, model) / water);
    }

    /** The salts {@code tags} hold, kg (or kg/s): {@code dissolved_salts} and 1.648 times the chlorine of {@code salt} and {@code hydrolysable_chloride}. */
    public static double salts(TagSet tags, com.wormzjl.icheme.science.solute.TagModel model) {
        return total(tags, model.indexOf("dissolved_salts")) + SALT_PER_CHLORINE * (total(tags, model.indexOf("salt")) + total(tags, model.indexOf("hydrolysable_chloride")));
    }

    private static double total(TagSet tags, int tag) {
        return tag < 0 ? 0 : tags.total(tag);
    }

    /**
     * Saturated water at {@code pressure} on the sheet's model: its temperature (K) and each phase's enthalpy per mole (J/mol), each
     * stated with all the water in one slot, as the world's table ({@code BoilerTable}) states a row.
     */
    public record Saturation(double temperature, double liquid, double vapour) {
    }

    public static Saturation saturation(FluidThermodynamics model, double pressure) {
        double t = model.saturationTemperature(pressure);
        return new Saturation(t, liquid(model, t, pressure), vapour(model, t, pressure));
    }

    private static double liquid(FluidThermodynamics model, double t, double p) {
        int n = model.componentCount();
        var one = new double[n];
        one[n - 1] = 1;
        return model.state(t, p, new double[n], new double[n], one).enthalpy();
    }

    private static double vapour(FluidThermodynamics model, double t, double p) {
        int n = model.componentCount();
        var one = new double[n];
        one[n - 1] = 1;
        return model.state(t, p, one, new double[n], new double[n]).enthalpy();
    }

    /**
     * What one kg of rated steam at {@code pressure} takes, J/kg: {@code h_g − h_f(105 °C)} on the model (WP3 correction (a)), the
     * denominator of {@link BoilerLaws#capacity}.
     */
    public static double ratedEnthalpy(FluidThermodynamics model, double pressure) {
        double mw = model.molecularWeight(model.componentCount() - 1), t = BoilerLaws.FEED_TEMPERATURE;
        return (saturation(model, pressure).vapour() - liquid(model, t, model.saturationPressure(t))) / mw;
    }

    /**
     * What one kg of a stream-heated drum's steam at {@code pressure} is stated on, J/kg: the latent heat {@code h_g − h_f} at
     * that pressure on the model, the denominator of a kettle's {@link BoilerLaws#capacity} (the owner's option 1, 2026-12-09).
     */
    public static double latentEnthalpy(FluidThermodynamics model, double pressure) {
        var s = saturation(model, pressure);
        return (s.vapour() - s.liquid()) / model.molecularWeight(model.componentCount() - 1);
    }

    /** A fired drum's capacity {@code S_cap}, kg/s, of a rating (W) on {@code h_g} at {@code pressure}, its release floor (its outlet, D9): {@link BoilerLaws#capacity}. */
    public static double capacity(FluidThermodynamics model, double rating, double pressure) {
        double dh = ratedEnthalpy(model, pressure);
        return BoilerLaws.capacity(rating, dh, 0);
    }

    /** The share of a kg of feed that leaves as steam at the blowdown law's steady state: {@code (b − f)/b}. Refused where the feed holds the target or more. */
    public static double steamShare(double feedSalts, double target) {
        if (!(target > feedSalts)) throw new FlowsheetFailure("steam_generator.feed_salts");
        return (target - feedSalts) / target;
    }

    /**
     * The water flow (mol/s) a drum needs to make {@code steam} kg/s at the blowdown law: {@code S b/(b − f)} in kg, over water's molar mass.
     */
    public static double feedForSteam(FlowThermo thermo, double steam, double feedSalts, double target) {
        return steam / steamShare(feedSalts, target) / thermo.waterMass();
    }

    /**
     * The water flow (mol/s) that takes {@code heat} W into the drum at the blowdown law, from a feed whose water holds
     * {@code feedEnthalpy} J/mol: {@code F [(b − f)/b h_g + f/b h_f − h_F] = Q}. 0 where the heat is not positive.
     */
    public static double feedForHeat(Saturation drum, double feedEnthalpy, double heat, double feedSalts, double target) {
        double share = steamShare(feedSalts, target), per = share * drum.vapour() + (1 - share) * drum.liquid() - feedEnthalpy;
        return heat > 0 && per > 0 ? heat / per : 0;
    }

    /**
     * The drum's steady state.
     *
     * @param steam    the steam, its water at {@code h_g} of the release floor (a fired drum's outlet, a kettle's set) and the feed's
     *                 other compounds, at the outlet pressure
     * @param blowdown the blowdown at {@code h_f(P_set)}, at the outlet pressure
     * @param heat     the heat into the water, W
     * @param steamKg  the steam's water, kg/s
     * @param blowdownKg the blowdown, kg/s
     * @param salts    the drum water's dissolved salts, kg per kg
     * @param hardness the drum water's hardness, sludge included, kg per kg
     * @param scale    the scale's growth, kg/s
     */
    public record State(FlowStream steam, FlowStream blowdown, double heat, double steamKg, double blowdownKg, double salts, double hardness, double scale,
                        Saturation drum, Water feed) {
    }

    /**
     * A fired drum: the feed {@code in} sets the steam, {@code (b − f)/b} of its water, and the heat is the answer. The steam leaves
     * saturated at the outlet pressure {@link BoilerLaws#outlet}, as the world's fired drum releases it (its floor is the outlet,
     * D9), and the heat counts it so.
     *
     * @param set      the drum's set, Pa
     */
    public static State fired(FlowThermo thermo, FlowStream in, double set, double target, double sheetHardness, String unit, Report report) {
        var feed = water(thermo, in, sheetHardness);
        double share = steamShare(feed.salts(), target), outlet = BoilerLaws.outlet(set);
        var drum = saturation(thermo.model(), set);
        double stated = saturation(thermo.model(), outlet).vapour();
        double moles = in.amountsView()[thermo.water()];
        double others = otherEnthalpy(thermo, in, unit, report);
        double steam = moles * share, blowdown = moles - steam;
        double heat = steam * stated + blowdown * drum.liquid() + others - in.enthalpy();
        return state(thermo, in, steam, blowdown, steam * stated + others, drum, outlet, feed, heat);
    }

    /**
     * A kettle's drum: the heat {@code heat} W boils what it can of the feed {@code in}; the rest leaves as blowdown. Mass and energy
     * set both: {@code S h_g + B h_f = F h_F + Q}, {@code S + B = F}. The feed the blowdown law asks is
     * {@link #feedForHeat}; a fed drum blows down more and reads under its target, one fed short reads above it
     * ({@code steam_generator.tds_high}). Heat that boils all the feed superheats the steam, with {@code steam_generator.boils_dry}.
     * The steam, at {@code h_g(P_set)}, and the blowdown leave throttled to the outlet pressure {@link BoilerLaws#outlet}.
     */
    public static State heated(FlowThermo thermo, FlowStream in, double heat, double set, double target, double sheetHardness, String unit, Report report) {
        var feed = water(thermo, in, sheetHardness);
        var drum = saturation(thermo.model(), set);
        double moles = in.amountsView()[thermo.water()];
        double others = otherEnthalpy(thermo, in, unit, report);
        double water = in.enthalpy() - others + heat;
        double steam = Math.max(0, Math.min(moles, (water - moles * drum.liquid()) / (drum.vapour() - drum.liquid())));
        boolean dry = steam >= moles;
        if (dry) report.note(Note.warning(unit, "steam_generator.boils_dry"));
        // A drum that boils all its feed passes the rest of the heat to the steam, which leaves superheated.
        var state = state(thermo, in, steam, moles - steam, dry ? in.enthalpy() + heat : steam * drum.vapour() + others, drum, BoilerLaws.outlet(set), feed, heat);
        if (state.salts() > BoilerLaws.HIGH_TDS_FACTOR * target) report.note(Note.warning(unit, "steam_generator.tds_high"));
        return state;
    }

    /**
     * The enthalpy the feed's other compounds bring, W: the feed's less its water's alone at the feed's temperature and pressure.
     * 0 with none; a notice above a trace (Q6 A).
     */
    private static double otherEnthalpy(FlowThermo thermo, FlowStream in, String unit, Report report) {
        double total = in.total(), water = in.amountsView()[thermo.water()];
        if (!(total - water > TRACE * total)) return 0;
        report.note(Note.warning(unit, "steam_generator.other_compounds"));
        if (!(water > 0)) return in.enthalpy();
        return in.enthalpy() - thermo.atTemperature(in.temperature(), in.pressure(), thermo.waterAlone(water), com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY).enthalpy();
    }

    private static State state(FlowThermo thermo, FlowStream in, double steam, double blowdown, double steamEnthalpy, Saturation drum, double outlet, Water feed, double heat) {
        double mw = thermo.waterMass(), feedKg = in.amountsView()[thermo.water()] * mw, steamKg = steam * mw, blowdownKg = blowdown * mw;
        // At steady state the salts leave with the blowdown alone; the hardness with the blowdown and the scale.
        double salts = blowdownKg > 0 ? feedKg * feed.salts() / blowdownKg : feed.salts() > 0 ? Double.POSITIVE_INFINITY : 0;
        double removed = blowdownKg + BoilerLaws.KAPPA * steamKg;
        double hardness = removed > 0 ? feedKg * feed.hardness() / removed : 0;
        double scale = Math.min(feedKg * feed.hardness(), BoilerLaws.KAPPA * steamKg * hardness);
        double[] steamAmounts = in.amounts(), blowdownAmounts = thermo.waterAlone(blowdown);
        steamAmounts[thermo.water()] = steam;
        var tags = tags(thermo, in, blowdown > 0, scale);
        var steamOut = thermo.atEnthalpy(outlet, steamEnthalpy, steamAmounts, drum.temperature(), in.solids(), tags == null ? null : tags[0]);
        var solids = com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        FlowStream blowdownOut;
        if (blowdown > 0) {
            // A blowdown short of liquid's own enthalpy (a kettle whose heat boils none of a cold feed) leaves at what it holds.
            double h = steam > 0 ? blowdown * drum.liquid() : in.enthalpy() + heat - steamEnthalpy;
            blowdownOut = thermo.atEnthalpy(outlet, h, blowdownAmounts, drum.temperature(), solids, tags == null ? null : tags[1]);
        } else blowdownOut = FlowStream.empty(blowdownAmounts.length);
        return new State(steamOut, blowdownOut, heat, steamKg, blowdownKg, salts, hardness, scale, drum, feed);
    }

    /**
     * The outlets' tags where the feed states them: the steam takes those on its other compounds, the blowdown those on the water
     * less the scale's hardness; with no blowdown the water's stay on the steam. Null where the feed states none.
     */
    private static TagSet @Nullable [] tags(FlowThermo thermo, FlowStream in, boolean blowsDown, double scale) {
        var tags = in.tags();
        if (tags == null) return null;
        var model = thermo.tagModel();
        int water = thermo.water(), hardness = model.indexOf("hardness");
        double[][] kg = tags.kg(), steam = new double[kg.length][kg.length == 0 ? 0 : kg[0].length], blowdown = new double[kg.length][steam.length == 0 ? 0 : steam[0].length];
        for (int t = 0; t < kg.length; t++)
            for (int c = 0; c < kg[t].length; c++) {
                if (c == water && blowsDown) blowdown[t][c] = kg[t][c];
                else steam[t][c] = kg[t][c];
            }
        if (hardness >= 0) {
            double[] row = blowsDown ? blowdown[hardness] : steam[hardness];
            row[water] = Math.max(0, row[water] - scale);
        }
        return new TagSet[]{model.set(steam), model.set(blowdown)};
    }

    /** The drum's readings on {@code report}: rates in kg/s, the drum water's salts and hardness and the feed's in kg per kg. */
    public static void read(Report report, State state, double set) {
        report.reading("steam", state.steamKg());
        report.reading("blowdown", state.blowdownKg());
        report.reading("feed", state.steamKg() + state.blowdownKg());
        report.reading("heat", state.heat());
        if (state.steamKg() > 0) report.reading("blowdown_share", state.blowdownKg() / state.steamKg());
        if (Double.isFinite(state.salts())) report.reading("tds", state.salts());
        report.reading("drum_hardness", state.hardness());
        report.reading("feed_tds", state.feed().salts());
        report.reading("feed_hardness", state.feed().hardness());
        report.reading("scale", state.scale());
        report.reading("drum_pressure", set);
        report.reading("outlet_pressure", BoilerLaws.outlet(set));
        report.reading("drum_temperature", state.drum().temperature());
    }

    /**
     * The door's drum set, Pa: from {@link #MIN_SET} to 101 bar (plan 3.3), else refused. The drum has one pressure; its steam and
     * blowdown leave at {@link BoilerLaws#outlet} of it (batch 2026-12-11-boiler-one-pressure). A setting the door no longer has
     * is not read.
     */
    public static double set(com.wormzjl.icheme.science.flowsheet.Params params) {
        double set = params.number("pressure", SET);
        if (!(set >= MIN_SET - 1e-6 && set <= com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE)) throw new FlowsheetFailure("unit.setting", "pressure");
        return set;
    }

    /** The door's blowdown target, kg of salts per kg of water: 500 to 5000 mg/kg (plan 3.3), else refused. */
    public static double target(com.wormzjl.icheme.science.flowsheet.Params params) {
        double tds = params.number("tds", BoilerLaws.TDS_DEFAULT);
        if (!(tds >= BoilerLaws.TDS_MIN - 1e-12 && tds <= BoilerLaws.TDS_MAX + 1e-12)) throw new FlowsheetFailure("unit.setting", "tds");
        return tds;
    }

    /**
     * A new door's drum set, Pa: 10.2 bar, so the steam leaves at the 10 bar class the plan's reference boiler delivers (plan 1.3)
     * after the outlet's loss {@link BoilerLaws#OUTLET_LOSS}.
     */
    public static final double SET = 10.2e5;
    /**
     * The least drum set, Pa: the world's least relief ({@code FluidDeviceSpec.MIN_RELIEF}, ambient plus 0.1 bar) plus the
     * outlet's loss, as the world's boiler bounds its set.
     */
    public static final double MIN_SET = com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE + 1e4 + BoilerLaws.OUTLET_LOSS;
}

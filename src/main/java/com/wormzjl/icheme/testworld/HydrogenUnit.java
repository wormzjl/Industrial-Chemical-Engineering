package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * U-800, the reaction test world's hydrogen unit (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_HYDROGEN_PLAN.md}; the owner's design of 2026-12-25): a shifted reformer gas and
 * the three gas loops' purges go through one set of pressure swing adsorbers, whose product is the hydrogen header at its own 22 bar (owner, 2026-12-28); each loop lifts its make-up from there itself
 * ({@link MakeupTrain}). The flowsheet is made by {@code HydrogenUnitSheets}, among the tests.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase} the settled sheet. {@code HydrogenUnitTest} makes both again.
 */
public final class HydrogenUnit {
    private HydrogenUnit() {}

    /** The unit's tag: the adsorbers. */
    public static final String ADSORBERS = "X-801";
    /** The sheet's joints, which the plant pipes as tees. */
    static final String FEED_MIXER = "M-801", HEADER_SPLIT = "S-801";

    /** The streams across the unit's edge; the make-ups and the purges are named with their unit ({@link #makeup(String)}, {@link #purge(String)}). */
    public static final String RAW = "RAW HYDROGEN", TAIL = "TAIL GAS";
    /** The adsorbers' feed, and the header, which is their product. */
    public static final String FEED = "adsorber feed", HEADER = "hydrogen header";
    /** The loops' purges as one line into the feed, in the plant. */
    public static final String PURGES = "LOOP PURGES";
    /** Hydrogen from outside the world at {@link #IMPORT_PRESSURE} behind the check valve {@link #IMPORT_VALVE}: it carries the make-ups until the adsorbers give, and whenever the units take more than they make. */
    public static final String IMPORT = "HYDROGEN IMPORT", IMPORT_VALVE = "V-801";
    /** The adsorbent's record. */
    public static final String ADSORBENT = "activated_carbon";

    /** The stream that takes hydrogen to {@code unit}, and the one its loop's purge comes in. */
    public static String makeup(String unit) {
        return "HYDROGEN TO " + unit;
    }

    public static String purge(String unit) {
        return "PURGE FROM " + unit;
    }

    // The set points: Pa absolute, K, mol/s, m.
    /** A shifted reformer gas, dry, by moles. */
    public static final Map<String, Double> RAW_GAS = ordered(Map.entry("Hydrogen", .755), Map.entry("CarbonDioxide", .175), Map.entry("Methane", .04), Map.entry("CarbonMonoxide", .025), Map.entry("Nitrogen", .005));
    public static final double RAW_PRESSURE = 23e5, RAW_TEMPERATURE = 310.15, RAW_FLOW = 840;
    /** The adsorbers: their beds, a bed's diameter, m; the product's and the tail gas's pressure; the feed that ends a step, bed volumes; the purge ratio; the equalizations. */
    public static final int BEDS = 4, EQUALIZATIONS = 2;
    public static final double DIAMETER = 3.2, PRODUCT_PRESSURE = 22e5, TAIL_PRESSURE = 1.5e5, STEP_VOLUMES = 1.35, PURGE_RATIO = 1.2;
    /** The header where the units take it, Pa: the product's pressure less what its lines lose; its temperature, K, the product's. The import's, just under them: its check valve shuts while the adsorbers give enough. */
    public static final double HEADER_PRESSURE = 21.8e5, HEADER_TEMPERATURE = 320.37, IMPORT_PRESSURE = 21.5e5, IMPORT_TEMPERATURE = 313.15;

    /**
     * What a unit takes from the header and what its loop gives back, mol/s, on fresh catalyst.
     *
     * @param unit  the unit
     * @param takes its make-up
     * @param purge its purge by component
     */
    public record Loop(String unit, double takes, Map<String, Double> purge) {
        public Loop {
            purge = Collections.unmodifiableMap(new LinkedHashMap<>(purge));
        }

        double gives() {
            return purge.values().stream().mapToDouble(n -> n).sum();
        }
    }

    /** The three loops, as their sheets have them; {@code HydrogenUnitTest} reads each again. */
    public static final List<Loop> LOOPS = List.of(
            new Loop("U-300", HydroUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 2.610), Map.entry("CarbonMonoxide", .0018), Map.entry("Water", .0086))),
            new Loop("U-400", HydroResidueUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 9.089), Map.entry("Methane", 1.039), Map.entry("Ethane", .2689), Map.entry("Propane", .1014),
                    Map.entry("N-butane", .0302), Map.entry("N-pentane", .0246), Map.entry("CarbonMonoxide", .0189), Map.entry("Water", .0175))),
            new Loop("U-500", HydroCrackerUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 25.27), Map.entry("Methane", .0992), Map.entry("Ethane", .0121), Map.entry("Propane", .0202), Map.entry("Isobutane", .0306),
                    Map.entry("CarbonMonoxide", .0311), Map.entry("Water", .0344))));

    /** The hydrogen in the header by moles, as the sheet gives it. */
    public static final Map<String, Double> HYDROGEN = ordered(Map.entry("Hydrogen", .99963), Map.entry("CarbonMonoxide", .00036), Map.entry("Nitrogen", .00001));

    /** A unit's make-up from the header, {@code flow} mol/s. */
    static Flowsheet.Feed makeup(double flow) {
        var amounts = new LinkedHashMap<String, Double>();
        HYDROGEN.forEach((id, share) -> amounts.put(id, share * flow));
        return new Flowsheet.Feed(HEADER_TEMPERATURE, HEADER_PRESSURE, amounts, List.of(), new JsonObject());
    }

    @SafeVarargs
    private static Map<String, Double> ordered(Map.Entry<String, Double>... entries) {
        var out = new LinkedHashMap<String, Double>();
        for (var entry : entries) out.put(entry.getKey(), entry.getValue());
        return Collections.unmodifiableMap(out);
    }

    // ---- what the simulator gave ------------------------------------------------------------------------------------------

    /** Every unit and line as Size all gave it. */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), Map.of(), lines(), Map.of(), Map.of(), products(), products());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(ADSORBERS, new AdsorberSizing.Size(DIAMETER, BEDS));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(RAW, new LineSizing.Size(.3, 1));
        out.put(purge("U-300"), new LineSizing.Size(.025, 1));
        out.put(purge("U-400"), new LineSizing.Size(.05, 1));
        out.put(purge("U-500"), new LineSizing.Size(.075, 1));
        out.put(FEED, new LineSizing.Size(.3, 1));
        out.put(TAIL, new LineSizing.Size(.5, 1));
        out.put(HEADER, new LineSizing.Size(.25, 1));
        out.put(makeup("U-300"), new LineSizing.Size(.075, 1));
        out.put(makeup("U-400"), new LineSizing.Size(.15, 1));
        out.put(makeup("U-500"), new LineSizing.Size(.2, 1));
        return out;
    }

    private static Map<String, HydroUnit.Product> products() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(TAIL, new HydroUnit.Product(8.096, 294.33, 1.5e5, 0));
        out.put(makeup("U-300"), new HydroUnit.Product(.06340, HEADER_TEMPERATURE, PRODUCT_PRESSURE, 0));
        out.put(makeup("U-400"), new HydroUnit.Product(.3909, HEADER_TEMPERATURE, PRODUCT_PRESSURE, 0));
        out.put(makeup("U-500"), new HydroUnit.Product(.5565, HEADER_TEMPERATURE, PRODUCT_PRESSURE, 0));
        return out;
    }

    /** The settled sheet with its sizes and results: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u800.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }
}

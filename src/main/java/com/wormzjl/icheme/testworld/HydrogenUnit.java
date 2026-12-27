package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * U-800, the reaction test world's hydrogen unit (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_HYDROGEN_PLAN.md}; the owner's design of 2026-12-25): a shifted reformer gas and
 * the three gas loops' purges go through one set of pressure swing adsorbers, and three stages of compression lift the hydrogen to the header the loops' make-ups come from. The flowsheet is
 * {@link HydrogenUnitSheets#hydrogen}.
 *
 * <p>As in {@link HydroUnit}, the game runs no sheet: {@link #SIZED} holds what the simulator's Size all gave, {@link #simulatorCase} the settled sheet. {@code HydrogenUnitTest} makes both again.
 */
public final class HydrogenUnit {
    private HydrogenUnit() {}

    /** The unit's tags: the adsorbers, then each stage's frame and the cooler behind it. */
    public static final String ADSORBERS = "X-801";
    public static final List<String> COMPRESSORS = List.of("K-801", "K-802", "K-803"), COOLERS = List.of("A-801", "A-802", "A-803");
    /** The sheet's joints, which the plant pipes as tees. */
    static final String FEED_MIXER = "M-801", HEADER_SPLIT = "S-801";

    /** The streams across the unit's edge; the make-ups and the purges are named with their unit ({@link #makeup(String)}, {@link #purge(String)}). */
    public static final String RAW = "RAW HYDROGEN", TAIL = "TAIL GAS";
    /** The adsorbers' feed and product, and the header. */
    public static final String FEED = "adsorber feed", PRODUCT = "hydrogen 1", HEADER = "hydrogen header";
    /** The loops' purges as one line into the feed, in the plant. */
    public static final String PURGES = "LOOP PURGES";
    /** Hydrogen from outside the world at {@link #IMPORT_PRESSURE} behind the check valve {@link #IMPORT_VALVE}: it fills the empty loops, and the header over that pressure takes none. */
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
    public static final double RAW_PRESSURE = 23e5, RAW_TEMPERATURE = 310.15, RAW_FLOW = 1148;
    /** The adsorbers: their beds, a bed's diameter, m; the product's and the tail gas's pressure; the feed that ends a step, bed volumes; the purge ratio; the equalizations. */
    public static final int BEDS = 4, EQUALIZATIONS = 2;
    public static final double DIAMETER = 3.4, PRODUCT_PRESSURE = 22e5, TAIL_PRESSURE = 1.5e5, STEP_VOLUMES = 1.35, PURGE_RATIO = 1.2;
    /** Each stage's discharge: so chosen that none leaves over the 135 °C a hydrogen compressor may; the last is the header, over the loops at 152 bar. */
    public static final List<Double> STAGES = List.of(41.2e5, 81.1e5, 160e5);
    public static final double HEADER_PRESSURE = 160e5, COOLED = 313.15, COOLER_DROP = .5e5, IMPORT_PRESSURE = 156e5;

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
            new Loop("U-300", HydroUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 2.578), Map.entry("CarbonMonoxide", .0033), Map.entry("Water", .0086))),
            new Loop("U-400", HydroResidueUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 7.514), Map.entry("Methane", 1.291), Map.entry("Ethane", .3133), Map.entry("Propane", .1077),
                    Map.entry("N-butane", .0292), Map.entry("N-pentane", .0235), Map.entry("crude_pc01", .0130), Map.entry("CarbonMonoxide", .0531), Map.entry("Water", .0164))),
            new Loop("U-500", HydroCrackerUnit.MAKEUP_FLOW, ordered(Map.entry("Hydrogen", 9.676), Map.entry("Methane", .1770), Map.entry("Ethane", .0225), Map.entry("Propane", .0101),
                    Map.entry("CarbonMonoxide", .0711), Map.entry("Water", .0162))));

    /**
     * The header's bore in the plant, m, and its branches' to U-300 and to U-400, over the sheet's 0.15, 0.05 and 0.1: at a start the import fills the three loops at once, 8 kg/s in all and 9.6 with a fifth to
     * spare, 18 m/s here at 156 bar.
     */
    static final double HEADER_BORE = .25;
    static final Map<String, Double> BRANCH_BORES = Map.of("U-300", .05, "U-400", .15);

    /** The hydrogen in the header by moles, as the sheet gives it. */
    public static final Map<String, Double> HYDROGEN = ordered(Map.entry("Hydrogen", .99937), Map.entry("CarbonMonoxide", .00061), Map.entry("Nitrogen", .00002));

    /** A unit's make-up from the header, {@code flow} mol/s. */
    static Flowsheet.Feed makeup(double flow) {
        var amounts = new LinkedHashMap<String, Double>();
        HYDROGEN.forEach((id, share) -> amounts.put(id, share * flow));
        return new Flowsheet.Feed(COOLED, HEADER_PRESSURE, amounts, List.of(), new JsonObject());
    }

    @SafeVarargs
    private static Map<String, Double> ordered(Map.Entry<String, Double>... entries) {
        var out = new LinkedHashMap<String, Double>();
        for (var entry : entries) out.put(entry.getKey(), entry.getValue());
        return Collections.unmodifiableMap(out);
    }

    // ---- what the simulator gave ------------------------------------------------------------------------------------------

    /** Every unit and line as Size all gave it. */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), Map.of(), lines(), Map.of(), null, products(), products());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(ADSORBERS, new AdsorberSizing.Size(DIAMETER, BEDS));
        out.put("K-801", new CompressorSizing.Size(UnitType.PISTON, .3, 4));
        out.put("A-801", new AirCoolerSizing.Size(5, 10, new ProcessUnit.Bank(1, 3), 1));
        out.put("K-802", new CompressorSizing.Size(UnitType.PISTON, .3, 2));
        out.put("A-802", new AirCoolerSizing.Size(4, 8, new ProcessUnit.Bank(5, 1), 1));
        out.put("K-803", new CompressorSizing.Size(UnitType.PISTON, .25, 2));
        out.put("A-803", new AirCoolerSizing.Size(5, 10, new ProcessUnit.Bank(1, 3), 1));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(RAW, new LineSizing.Size(.35, 1));
        out.put(purge("U-300"), new LineSizing.Size(.025, 1));
        out.put(purge("U-400"), new LineSizing.Size(.05, 1));
        out.put(purge("U-500"), new LineSizing.Size(.05, 1));
        out.put(FEED, new LineSizing.Size(.35, 1));
        out.put(TAIL, new LineSizing.Size(.6, 1));
        out.put(PRODUCT, new LineSizing.Size(.25, 1));
        out.put("hydrogen 2", new LineSizing.Size(.2, 1));
        out.put("hydrogen 3", new LineSizing.Size(.2, 1));
        out.put("hydrogen 4", new LineSizing.Size(.15, 1));
        out.put("hydrogen 5", new LineSizing.Size(.15, 1));
        out.put("hydrogen 6", new LineSizing.Size(.15, 1));
        out.put(HEADER, new LineSizing.Size(.15, 1));
        out.put(makeup("U-300"), new LineSizing.Size(.05, 1));
        out.put(makeup("U-400"), new LineSizing.Size(.1, 1));
        out.put(makeup("U-500"), new LineSizing.Size(.1, 1));
        return out;
    }

    private static Map<String, HydroUnit.Product> products() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(TAIL, new HydroUnit.Product(11.036, 294.03, 1.5e5, 0));
        out.put(makeup("U-300"), new HydroUnit.Product(.05292, COOLED, 160.5e5, 0));
        out.put(makeup("U-400"), new HydroUnit.Product(.6105, COOLED, 160.5e5, 0));
        out.put(makeup("U-500"), new HydroUnit.Product(.6784, COOLED, 160.5e5, 0));
        return out;
    }

    /** The settled sheet with its sizes and results: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u800.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }
}

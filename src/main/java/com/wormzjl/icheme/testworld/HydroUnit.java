package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.Condensate;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * U-300, the reaction test world's diesel hydrotreater (batch 2026-12-23-test-world-hydroprocessing, P2): its tags, streams, set
 * points and sizes, and its stripper's rig options. 22.7 kg/s of the crude unit's diesel with 3,683 ppm sulfur meets 291 mol/s of
 * purified hydrogen over chelated cobalt-molybdenum at 335 °C and 50 bar; the product holds 0.02 ppm sulfur on fresh catalyst and
 * 0.6 ppm on catalyst a year old. The flowsheet is {@link HydroUnitSheets#diesel}.
 *
 * <p>The sheet is not run in a game: the set points below draw it, {@link #SIZED} holds what the simulator's Size all gave on it,
 * and {@link #simulatorCase} the settled sheet for the process simulator at spawn. The test {@code HydroDieselUnitTest}
 * sizes the unit again and compares each of them.
 */
public final class HydroUnit {
    private HydroUnit() {}

    /** The unit's tags. */
    public static final String CHARGE_PUMP = "P-301", FEED_EXCHANGER = "E-301", HEATER = "H-301", REACTOR = "R-301", HYDROGEN_EXCHANGER = "E-302", STRIPPER_EXCHANGER = "E-303",
            EFFLUENT_COOLER = "A-301", HP_SEPARATOR = "D-301", COMPRESSOR = "K-301", LETDOWN = "V-301", LP_SEPARATOR = "D-302", STRIPPER = "T-301", WASH_PUMP = "P-302";
    /** The stripper's members, as the sizing names them. */
    public static final String CONDENSER = SheetSizing.member(STRIPPER, "condenser"), RECEIVER = SheetSizing.member(STRIPPER, "receiver"), REFLUX_PUMP = SheetSizing.member(STRIPPER, "reflux pump");
    /** The sheet's joints, which the plant pipes as tees: the wash water's and the make-up's; the purge's and the quench's. */
    static final String WASH_MIXER = "M-301", MAKEUP_MIXER = "M-302", PURGE_SPLIT = "S-301", QUENCH_SPLIT = "S-302";

    /** The streams across the unit's edge. The flash drum gives no water at the set points. */
    public static final String FEED = "DIESEL FEED", WASH_WATER = "WASH WATER", MAKEUP = "MAKE-UP HYDROGEN", SOUR_WATER = "SOUR WATER", FLASH_GAS = "FLASH GAS",
            FLASH_WATER = "FLASH WATER", OFF_GAS = "OFF GAS", NAPHTHA = "NAPHTHA", STRIPPER_WATER = "STRIPPER WATER", PRODUCT = "DIESEL";
    /** The streams at the reactor's four nozzles, the treated gas at the compressor, the whole gas after the make-up, the stripper's feed. */
    public static final String CHARGE = "charge", HYDROGEN = "hydrogen 2", QUENCH = "quench", EFFLUENT = "effluent 1", RECYCLE = "recycle 1", TREAT_GAS = "treat gas", STRIPPER_FEED = "stripper feed";
    /** The wash water behind its pump. */
    static final String WASHED = "wash";

    // The set points: Pa absolute, K, mol/s, m; the quench in kg/s.
    /** The feed at the unit's edge; the charge pump's discharge, over the exchanger, the heater's coils and the reactor. */
    public static final double FEED_PRESSURE = 3e5, CHARGE_PRESSURE = 66e5;
    /** The catalyst hours the aged case runs at: one catalyst year, 125 h of play at the default settings ({@code catalyst.yearProcessHours}). */
    public static final double COKED_HOURS = 8760;
    /** The oil out of the feed-effluent exchanger and out of the heater. The same set serves fresh catalyst and one a year old: both make the product in specification. */
    public static final double FEED_PREHEAT = 573.15, REACTOR_INLET = 608.15;
    /** The reactor: its diameter, its beds from the top, its outlet's pressure. */
    public static final double REACTOR_DIAMETER = 2.5, REACTOR_PRESSURE = 50e5;
    public static final List<Double> BEDS = List.of(3.5, 6.5);
    /** The quench between the beds: its valve's set and capacity; the share of the treat gas its line takes on the sheet. */
    public static final double QUENCH_FLOW = .072, QUENCH_CAPACITY = 1, QUENCH_SHARE = .13;
    /** The hydrogen out of its exchanger and the stripper's feed out of its. */
    public static final double HYDROGEN_PREHEAT = 533.15, STRIPPER_PREHEAT = 503.15;
    /** The wash water ahead of the air cooler, which dissolves the ammonium salts, and what its pump lifts it to; the water's and the make-up hydrogen's temperature. */
    public static final double WASH_FLOW = 40, WASH_PRESSURE = 49e5, SUPPLY_TEMPERATURE = 313.15;
    /** The cold high-pressure separator, which the purge valve holds. */
    public static final double SEPARATOR_TEMPERATURE = 318.15, SEPARATOR_PRESSURE = 47e5;
    /** The absorber behind the separator, under it by its trays: it sets the pressure of the loop's gas in the plant, 46.5 bar. */
    public static final LoopAbsorber ABSORBER = new LoopAbsorber("T-302", "U-300", 1, 46.4e5, 20);
    /** The gas loop: the compressor's discharge and set flow, the make-up: what reacts and dissolves, and 1 % of the recycle for the purge; and on catalyst a year old, which takes less. */
    public static final double LOOP_PRESSURE = 54e5, RECYCLE_FLOW = 260, MAKEUP_FLOW = 31.3, COKED_MAKEUP_FLOW = 26.1;
    /** The make-up's compression from U-800's header, into the recycle compressor's discharge. */
    public static final MakeupTrain TRAIN = MakeupTrain.of("K-302", "A-302", LOOP_PRESSURE);
    /** The low-pressure drum. */
    public static final double FLASH_PRESSURE = 7e5;
    /** The stripper: its trays, its feed's from the top, its top's pressure, a tray's drop; its condenser, organic reflux ratio, and stripping steam under the last tray. */
    public static final int TRAYS = 12, FEED_TRAY = 4;
    public static final double STRIPPER_PRESSURE = 2e5, TRAY_DROP = 700, CONDENSER_TEMPERATURE = 313.15, REFLUX = 2, STEAM_FLOW = 20, STEAM_TEMPERATURE = 523.15;
    /** The stripper's design feed over the sheet's: a set feed over the design's is refused, and a level loop only lowers it. */
    public static final double DESIGN_MARGIN = 1.2;
    /**
     * The share of the feed a charge heater brings to its reactor's temperature with no hot effluent to warm it: its hardest case. A start has the whole
     * feed on the heater, which then brings it part of the way; the effluent, warmer each minute, brings the rest.
     */
    public static final double START_SHARE = .5;

    /** A pump's duty at design flow: m³/h and m of its liquid. */
    public record Pump(double flow, double head) {
    }

    /** What a fired heater fires at most, running or with no hot effluent, W; its fuel gas line, m. */
    public record Fire(double duty, double fuelBore) {
    }

    /**
     * A column.
     *
     * @param diameter        m
     * @param feedTemperature the temperature its feed enters at, K, after its flash to the column's pressure
     * @param feed            its feed on the sheet, mol/s by compound, without the trace of water the drum leaves in it
     * @param condenserWater  its condenser's cooling water line, m
     */
    public record Column(double diameter, double feedTemperature, Map<String, Double> feed, double condenserWater) {
        public Column {
            feed = ordered(feed);
        }
    }

    private static <T> Map<String, T> ordered(Map<String, T> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }

    /** A stream as the sheet gives it: kg/s, K, Pa, and its sulfur bound in oil, a mass share. */
    public record Product(double mass, double temperature, double pressure, double sulfur) {
    }

    /**
     * What the valve in the bypass round an exchanger's shell passes when it holds the tube side's outlet at {@code set} K: its share of
     * the hot stream on the exchanger's built surface, clean and behind both sides' design deposits, on fresh and on aged catalyst.
     */
    public record Bypass(double set, double freshClean, double freshFouled, double cokedClean, double cokedFouled) {
    }

    /**
     * A unit as the process simulator sizes it, each item the larger of what fresh and aged catalyst ask for, the fired
     * heater on its hardest case.
     *
     * @param units  each item's size by tag, a column's members as {@code T-301/condenser}; the column itself is {@code column}
     * @param pumps  each pump's duty by tag
     * @param lines  each stream's line by its name, the column's own as {@code T-301/overhead}
     * @param fires  each fired heater's by tag
     * @param columns its columns by tag, most units' one or none
     * @param fresh  the streams that leave, on fresh catalyst
     * @param coked  the same on aged catalyst
     */
    public record Sized(Map<String, UnitSize> units, Map<String, Pump> pumps, Map<String, LineSizing.Size> lines, Map<String, Fire> fires, Map<String, Column> columns,
                        Map<String, Product> fresh, Map<String, Product> coked) {
        /** A unit of one column, whatever its tag. */
        public Sized(Map<String, UnitSize> units, Map<String, Pump> pumps, Map<String, LineSizing.Size> lines, Map<String, Fire> fires, Column column, Map<String, Product> fresh, Map<String, Product> coked) {
            this(units, pumps, lines, fires, Map.of("", column), fresh, coked);
        }

        /** The unit's only column, null where it has none. @throws IllegalStateException for a unit of several */
        public @Nullable Column column() {
            if (columns.size() > 1) throw new IllegalStateException("Several columns: " + columns.keySet());
            return columns.isEmpty() ? null : columns.values().iterator().next();
        }

        /** Column {@code tag}; the unit's only one by any tag. */
        public Column column(String tag) {
            return Objects.requireNonNull(columns.containsKey(tag) || columns.size() > 1 ? columns.get(tag) : column(), tag);
        }

        public Sized {
            units = ordered(units);
            pumps = ordered(pumps);
            lines = ordered(lines);
            fires = ordered(fires);
            columns = ordered(columns);
            fresh = ordered(fresh);
            coked = ordered(coked);
        }

        /** {@code tag}'s size. @throws IllegalArgumentException for a tag that has none */
        public UnitSize size(String tag) {
            var size = units.get(tag);
            if (size == null) throw new IllegalArgumentException("No size for " + tag + ": " + units.keySet());
            return size;
        }

        /** What the constructor builds of {@code tag}'s size, a pump at its duty. The letdown valve has no shape: it is laid at its line's bore. */
        public EquipmentShape shape(String tag) {
            var pump = pumps.get(tag);
            var shape = pump == null ? UnitSize.built(size(tag)) : PumpSizing.built((PumpSizing.Size) size(tag), new PumpSizing.Duty(pump.flow(), pump.head(), Double.NaN, Double.NaN, Double.NaN));
            if (shape == null) throw new IllegalArgumentException("Nothing is built of " + tag + "'s " + size(tag));
            return shape;
        }

        /** How many of {@link #shape} stand in parallel (exchanger shells, heaters). */
        public int count(String tag) {
            return size(tag).count();
        }

        /** The bore {@code line} is laid at, m: one line of its runs' area ({@link CrudeUnitPlant#bore}). */
        public double bore(String line) {
            var size = lines.get(line);
            if (size == null) throw new IllegalArgumentException("No size for the line " + line + ": " + lines.keySet());
            return CrudeUnitPlant.bore(size);
        }
    }

    // -- sizes, as Size all gives them --
    /** U-300's sizes: what the simulator's Size all gave on 2026-12-29 (saturation revision 2), each item the larger of the fresh and the one-year case. The heater fires most on half of the feed with no hot effluent. */
    public static final Sized SIZED = new Sized(units(), pumps(), lines(), fires(), new Column(3.0, 499.591, columnFeed(), 0.2), fresh(), coked());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(CHARGE_PUMP, new PumpSizing.Size(0.125));
        out.put(HEATER, new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 3.5, 7));
        out.put(FEED_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 4));
        out.put(REACTOR, new ReactorSizing.Size(reactor()));
        out.put(HYDROGEN_EXCHANGER, new ExchangerSizing.Size(false, 1, 1.0, 5));
        out.put(STRIPPER_EXCHANGER, new ExchangerSizing.Size(false, 1, 0.75, 6));
        out.put(EFFLUENT_COOLER, new AirCoolerSizing.Size(2.0, 4, new ProcessUnit.Bank(3, 4), 1));
        out.put(HP_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, true));
        out.put(COMPRESSOR, new CompressorSizing.Size(UnitType.PISTON, 0.2, 2));
        out.put(LETDOWN, new ValveSizing.Size(0.15));
        out.put(LP_SEPARATOR, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 6, false));
        out.put(CONDENSER, new ExchangerSizing.Size(false, 1, 0.75, 3));
        out.put(RECEIVER, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, true));
        out.put(REFLUX_PUMP, new PumpSizing.Size(0.05));
        out.put(WASH_PUMP, new PumpSizing.Plunger(1));
        out.put("K-302", new CompressorSizing.Size(UnitType.PISTON, 0.15, 2));
        out.put("A-302", new AirCoolerSizing.Size(1.5, 3, new ProcessUnit.Bank(1, 3), 1));
        out.put("K-303", new CompressorSizing.Size(UnitType.PISTON, 0.15, 2));
        out.put("A-303", new AirCoolerSizing.Size(1.5, 3, new ProcessUnit.Bank(1, 3), 1));
        return out;
    }

    private static Map<String, Pump> pumps() {
        var out = new LinkedHashMap<String, Pump>();
        out.put(CHARGE_PUMP, new Pump(133.022, 950.085));
        out.put(REFLUX_PUMP, new Pump(21.1622, 23.3373));
        return out;
    }

    private static Map<String, Fire> fires() {
        var out = new LinkedHashMap<String, Fire>();
        out.put(HEATER, new Fire(3180970.0, 0.075));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, new LineSizing.Size(0.2, 1));
        out.put("feed 1", new LineSizing.Size(0.15, 1));
        out.put("feed 2", new LineSizing.Size(0.15, 1));
        out.put(CHARGE, new LineSizing.Size(0.15, 1));
        out.put(EFFLUENT, new LineSizing.Size(0.2, 1));
        out.put("effluent 2", new LineSizing.Size(0.2, 1));
        out.put("effluent 3", new LineSizing.Size(0.2, 1));
        out.put("effluent 4", new LineSizing.Size(0.2, 1));
        out.put(WASH_WATER, new LineSizing.Size(0.05, 1));
        out.put(WASHED, new LineSizing.Size(0.05, 1));
        out.put("effluent 5", new LineSizing.Size(0.2, 1));
        out.put("effluent 6", new LineSizing.Size(0.2, 1));
        out.put(SOUR_WATER, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.PURGE, new LineSizing.Size(0.025, 1));
        out.put(LoopAbsorber.GAS, new LineSizing.Size(0.15, 1));
        out.put(LoopAbsorber.LEAN, new LineSizing.Size(0.05, 1));
        out.put(LoopAbsorber.RICH, new LineSizing.Size(0.075, 1));
        out.put(RECYCLE, new LineSizing.Size(0.15, 1));
        out.put("recycle 2", new LineSizing.Size(0.15, 1));
        out.put(MAKEUP, new LineSizing.Size(0.075, 1));
        out.put(TREAT_GAS, new LineSizing.Size(0.15, 1));
        out.put(QUENCH, new LineSizing.Size(0.05, 1));
        out.put("hydrogen 1", new LineSizing.Size(0.15, 1));
        out.put(HYDROGEN, new LineSizing.Size(0.15, 1));
        out.put("separator oil", new LineSizing.Size(0.15, 1));
        out.put("flashing oil", new LineSizing.Size(0.15, 1));
        out.put(FLASH_GAS, new LineSizing.Size(0.05, 1));
        out.put("flashed oil", new LineSizing.Size(0.15, 1));
        out.put(STRIPPER_FEED, new LineSizing.Size(0.15, 1));
        out.put(OFF_GAS, new LineSizing.Size(0.05, 1));
        out.put(NAPHTHA, new LineSizing.Size(0.05, 1));
        out.put(STRIPPER_WATER, new LineSizing.Size(0.025, 1));
        out.put(PRODUCT, new LineSizing.Size(0.25, 1));
        out.put(SheetSizing.member(STRIPPER, "overhead"), new LineSizing.Size(0.25, 1));
        out.put(SheetSizing.member(STRIPPER, "receiver out"), new LineSizing.Size(0.1, 1));
        out.put(SheetSizing.member(STRIPPER, "pump out"), new LineSizing.Size(0.075, 1));
        out.put(SheetSizing.member(STRIPPER, "reflux"), new LineSizing.Size(0.075, 1));
        out.put(LoopAbsorber.TREATED, new LineSizing.Size(0.15, 1));
        out.put("make-up 1", new LineSizing.Size(0.075, 1));
        out.put("make-up 2", new LineSizing.Size(0.05, 1));
        out.put("make-up 3", new LineSizing.Size(0.05, 1));
        out.put("make-up 4", new LineSizing.Size(0.05, 1));
        return out;
    }

    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Methane", 0.000678847);
        out.put("Ethane", 0.0072928);
        out.put("Propane", 0.0400642);
        out.put("Isobutane", 0.0313182);
        out.put("N-butane", 0.0800163);
        out.put("Isopentane", 0.0931689);
        out.put("N-pentane", 0.131954);
        out.put("crude_pc01", 0.612454);
        out.put("crude_pc02", 2.73851);
        out.put("crude_pc03", 8.58107);
        out.put("crude_pc04", 68.8046);
        out.put("crude_pc05", 50.9626);
        out.put("crude_pc06", 0.00588856);
        out.put("Hydrogen", 0.924015);
        out.put("HydrogenSulfide", 0.876901);
        out.put("Ammonia", 0.00062638);
        out.put("Nitrogen", 4.6194e-5);
        out.put("CarbonMonoxide", 0.00314225);
        return out;
    }

    private static Map<String, Product> fresh() {
        var out = new LinkedHashMap<String, Product>();
        out.put(SOUR_WATER, new Product(0.721205, 318.224, 4700000.0, 1.33273e-13));
        out.put(LoopAbsorber.PURGE, new Product(0.00564537, 325.297, 4640000.0, 5.48001e-9));
        out.put(LoopAbsorber.RICH, new Product(1.36752, 319.101, 4649550.0, 5.14045e-12));
        out.put(FLASH_GAS, new Product(0.0198262, 320.516, 700000.0, 1.87019e-8));
        out.put(OFF_GAS, new Product(0.0329313, 313.15, 200000.0, 1.03322e-7));
        out.put(NAPHTHA, new Product(1.37416, 313.15, 200000.0, 1.01838e-7));
        out.put(STRIPPER_WATER, new Product(0.362645, 313.15, 200000.0, 0));
        out.put(PRODUCT, new Product(21.2917, 472.318, 205171.0, 2.19124e-8));
        return out;
    }

    private static Map<String, Product> coked() {
        var out = new LinkedHashMap<String, Product>();
        out.put(SOUR_WATER, new Product(0.721221, 318.221, 4700000.0, 1.12134e-12));
        out.put(LoopAbsorber.PURGE, new Product(0.00559441, 325.331, 4640000.0, 5.01038e-8));
        out.put(LoopAbsorber.RICH, new Product(1.36785, 319.091, 4649550.0, 4.67529e-11));
        out.put(FLASH_GAS, new Product(0.0198007, 320.513, 700000.0, 1.67556e-7));
        out.put(OFF_GAS, new Product(0.0330766, 313.15, 200000.0, 8.6365e-7));
        out.put(NAPHTHA, new Product(1.37406, 313.15, 200000.0, 1.65818e-6));
        out.put(STRIPPER_WATER, new Product(0.362642, 313.15, 200000.0, 0));
        out.put(PRODUCT, new Product(21.2818, 472.308, 205171.0, 5.59117e-7));
        return out;
    }

    /** R-301 as it is ordered, its catalyst not loaded: what the constructor and the sheet take. {@code TrickleBedUnit.filled} gives each bed its catalyst's mass. */
    public static ReactorDesign reactor() {
        var beds = new ArrayList<ReactorDesign.Zone>();
        for (double height : BEDS) beds.add(new ReactorDesign.Zone(height, Optional.of(HydroCatalysts.design(HydroCatalysts.COMO)), 0));
        return ReactorDesign.checked(new ReactorDesign(REACTOR_DIAMETER, beds, List.of(new ReactorDesign.Distributor(true, QUENCH_CAPACITY)), List.of(),
                new ReactorDesign.Sets(REACTOR_PRESSURE, new double[]{QUENCH_FLOW})));
    }

    /** The settled sheet with its sizes and results, fresh catalyst: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u300.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return simulatorCase(CASE);
    }

    static byte[] simulatorCase(String path) {
        try (var in = HydroUnit.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("The mod holds no " + path);
            return in.readAllBytes();
        } catch (IOException damaged) {
            throw new UncheckedIOException(damaged);
        }
    }

    /**
     * T-301's design on {@code s}: the sheet's column at {@link #DESIGN_MARGIN} times its feed and its stripping steam, at the sized
     * diameter. Its rates per mole of feed are the sheet's.
     */
    public static V3ColumnInput stripper(MaterialCatalog catalog, Sized s) {
        return design(catalog, s.column(STRIPPER), HydroUnitSheets.stripper(), new V3SteamFeedSpec(TRAYS + 1, DESIGN_MARGIN * STEAM_FLOW, STEAM_TEMPERATURE));
    }

    /** {@code column} on the sheet's {@code settings}, its feed {@link #DESIGN_MARGIN} times the sheet's; its draws and {@code steam} hold the margin already. */
    static V3ColumnInput design(MaterialCatalog catalog, Column column, String settings, V3SteamFeedSpec steam) {
        var pack = catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog));
        double[] feed = new double[pack.components().size()];
        column.feed().forEach((id, n) -> {
            int i = pack.components().indexOf(id);
            if (i < 0) throw new IllegalStateException("The network package holds no " + id);
            feed[i] = DESIGN_MARGIN * n;
        });
        var input = ColumnDoor.of(CrudeUnitPlant.json(settings)).input(pack, feed, column.feedTemperature(), List.of(steam));
        return input.withColumnDiameter(column.diameter());
    }

    /** T-301's rig on {@code s} ({@link #options(Tower, Sized)}), its feed from E-303. */
    public static CrudeUnitPlant.Options options(MaterialCatalog catalog, Sized s) {
        return options(new Tower(STRIPPER, stripper(catalog, s), STRIPPER_FEED, Map.of("offgas", OFF_GAS, "distillate", NAPHTHA, "water", STRIPPER_WATER, CrudeUnitPlant.BOTTOMS, PRODUCT)), s);
    }

    /**
     * A column of these units, steam stripped or an amine's with a kettle, as its rig is laid.
     *
     * @param tag      its tag, which its members' names start with
     * @param feed     the stream that feeds it
     * @param products the stream each of the rig's product lines carries: {@code offgas}, {@code distillate}, {@code water}, {@code drawN}, {@code bottoms}; a column that returns all of its condensate has neither the second nor the third
     */
    record Tower(String tag, V3ColumnInput input, String feed, Map<String, String> products) {
    }

    /**
     * {@code tower}'s rig on {@code s}, as {@link VacuumUnitPlant#options} makes its column's: the condenser's shells and the receiver, booted where the column gives
     * water, north-west of the column, the reflux pump west of it, the kettle of a column that has one east of it, no pumparound, the pumps' motors on FE. Its feed comes from the unit: the
     * caller lays the rig with the feed line open ({@link CrudeUnitPlant.Rig#layout}) and pipes to {@link CrudeUnitPlant.Rig#feedLine}.
     *
     * @throws IllegalStateException where two units would stand within two blocks of each other
     */
    static CrudeUnitPlant.Options options(Tower tower, Sized s) {
        var input = tower.input();
        String condenserTag = SheetSizing.member(tower.tag(), "condenser"), receiverTag = SheetSizing.member(tower.tag(), "receiver"), refluxTag = SheetSizing.member(tower.tag(), "reflux pump");
        var design = ColumnDesign.of(input, new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of()).withCondensate(Condensate.of(input)));
        var column = EquipmentShape.column(design.diameter(), design.trays(), EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(design.diameter()));
        int gap = 7;
        var boxes = new LinkedHashMap<String, int[]>();
        int[] c = put(boxes, "column", column, BlockPos.ZERO);
        int north = c[4] - gap;
        var condenser = s.shape(condenserTag);
        int[] e = CrudeUnitPlant.extent(condenser);
        var condensers = new ArrayList<BlockPos>();
        for (int i = 0, z = north; i < s.count(condenserTag); i++) {
            var at = new BlockPos(c[0] - gap - e[1], 0, z - e[5]);
            z = put(boxes, "condenser " + (i + 1), condenser, at)[4] - gap;
            condensers.add(at);
        }
        // The receiver on saddles high enough for its boot's drain line to clear the ground.
        boolean boot = design.components().overhead().parts();
        var sized = s.shape(receiverTag);
        double diameter = sized.diameter(), length = sized.tangentLength();
        int support = Math.max(CrudeUnitPlant.RECEIVER_SUPPORT, sized.support());
        var receiver = CrudeUnitPlant.receiver(diameter, length, support, boot);
        while (boot && CrudeUnitPlant.foot(receiver, Role.BOOT_DRAIN) < 0) receiver = CrudeUnitPlant.receiver(diameter, length, ++support, boot);
        int[] r = CrudeUnitPlant.extent(receiver);
        var drumAt = new BlockPos(condensers.getFirst().getX() + e[0] - gap - r[1], 0, north - r[5]);
        put(boxes, "receiver", receiver, drumAt);
        var reflux = s.shape(refluxTag);
        int[] p = CrudeUnitPlant.extent(reflux);
        var refluxAt = new BlockPos(c[0] - gap - 3 - p[1], 0, c[4] - p[4]);
        put(boxes, "reflux pump", reflux, refluxAt);
        EquipmentShape kettle = null;
        BlockPos kettleAt = null;
        if (design.components().kettle()) {
            var built = s.shape(SheetSizing.member(tower.tag(), "reboiler"));
            kettle = EquipmentShape.designed(built.kind(), built.diameter(), (int) Math.round(built.tangentLength()), built.front(), Math.max(KETTLE_SUPPORT, built.support()), built.bank())
                    .withExchangerType(built.exchangerType());
            kettleAt = new BlockPos(c[1] + KETTLE_GAP - CrudeUnitPlant.extent(kettle)[0], 0, 0);
            put(boxes, "kettle", kettle, kettleAt);
        }
        int[] box = box(boxes);
        var layout = new CrudeUnitPlant.Layout(condensers, List.of(), drumAt, diameter, length, support, refluxAt, List.of(), List.of(), kettleAt, CrudeUnitPlant.Layout.REVIEW.corner(),
                new BlockPos(box[0] - 16, 0, box[4] - 16), new BlockPos(box[1] + 16, Math.max(box[3] + 8, 44), box[5] + 16));
        var products = new LinkedHashMap<String, Double>();
        tower.products().forEach((line, stream) -> products.put(line, s.bore(stream)));
        var lines = Map.of("overhead", s.bore(SheetSizing.member(tower.tag(), "overhead")), "receiver out", s.bore(SheetSizing.member(tower.tag(), "receiver out")),
                "reflux", Math.max(s.bore(SheetSizing.member(tower.tag(), "pump out")), s.bore(SheetSizing.member(tower.tag(), "reflux"))), CrudeUnitPlant.CONDENSER_WATER, s.column(tower.tag()).condenserWater());
        IChemE.LOGGER.info("hydro_unit layout tag={} column={} box={}..{}", tower.tag(), CrudeUnitPlant.describe(column), layout.below().toShortString(), layout.above().toShortString());
        // No pumparound: the cooler's shape is asked for and never placed.
        return new CrudeUnitPlant.Options(1, any -> input, ColumnComponents.Condenser.EXCHANGER, condenser, null, condenser, kettle, s.bore(tower.feed()), CrudeUnitPlant.STEAM_BORE, 0, 0, true, false,
                layout, input.columnDiameterMetres(), reflux, List.of(), List.of(), products, lines, CrudeUnitPlant.BEND_COST, null, ColumnDesignSpecs.EMPTY);
    }

    /**
     * A kettle whose product goes on without a pump, m: its saddles, and the skirt that lets its column's sump, a metre or more over the kettle's pool, run into it
     * ({@link CrudeUnitPlant.Rig#skirt}). The solvent leaves the pool boiling, at the column's pressure: the height keeps the drum it goes to from asking for a head.
     */
    static final int KETTLE_SUPPORT = 4, KETTLE_SKIRT = 7;
    /** Blocks between a column's box and its kettle's: its feed line and its valve stand between. */
    private static final int KETTLE_GAP = 9;

    /** {@code shape} at {@code at} among {@code boxes}, each {min x, max x, min y, max y, min z, max z}, clear of the others by two blocks on the ground. */
    private static int[] put(Map<String, int[]> boxes, String name, EquipmentShape shape, BlockPos at) {
        int[] e = CrudeUnitPlant.extent(shape), box = {at.getX() + e[0], at.getX() + e[1], at.getY() + e[2], at.getY() + e[3], at.getZ() + e[4], at.getZ() + e[5]};
        boxes.forEach((other, b) -> {
            if (box[0] - 2 <= b[1] && b[0] - 2 <= box[1] && box[4] - 2 <= b[5] && b[4] - 2 <= box[5]) throw new IllegalStateException("The column's " + name + " stands on its " + other);
        });
        boxes.put(name, box);
        return box;
    }

    private static int[] box(Map<String, int[]> boxes) {
        int[] out = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (var b : boxes.values())
            for (int k = 0; k < 6; k += 2) {
                out[k] = Math.min(out[k], b[k]);
                out[k + 1] = Math.max(out[k + 1], b[k + 1]);
            }
        return out;
    }
}

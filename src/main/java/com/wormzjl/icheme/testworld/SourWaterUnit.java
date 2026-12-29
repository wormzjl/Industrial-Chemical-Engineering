package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToDoubleFunction;

/**
 * U-700, the sour water stripper of the reaction test world's three hydroprocessing units (batch 2026-12-25-amine-absorption, T1.8b): its tags, streams, set points and
 * sizes, and its column's rig options. The wash water takes the feeds' nitrogen out of the units as ammonium bisulfide, 6 mol/s of it in 6.4 kg/s of water; at 114 °C the salt comes apart, and 2.5 MW
 * of steam carry both gases out of the column's top. The stripped water is cooled and pumped back to the three as their wash water ({@link #WASHES}); 0.9 kg/s is left over, as U-400's flash steam
 * condenses into its sour water. The flowsheet is {@link SourWaterUnitSheets#stripping}. As {@link TreatingUnit}: the test {@code SourWaterUnitTest} sizes the unit again.
 */
public final class SourWaterUnit {
    private SourWaterUnit() {}

    /** The two gases the water holds. */
    public static final String AMMONIA = "Ammonia", SULFIDE = "HydrogenSulfide";

    /** The unit's tags. */
    public static final String DRUM = "D-701", FEED_PUMP = "P-701", EXCHANGER = "E-701", STRIPPER = "T-701", WASH_COOLER = "A-701", WASH_DRUM = "D-702", WASH_PUMP = "P-702";
    /** The sheet's joint, which the plant pipes as a tee: the wash water and what is left over. */
    static final String WASH_SPLIT = "S-701";
    /** The stripper's members, as the sizing names them. */
    public static final String CONDENSER = SheetSizing.member(STRIPPER, "condenser"), RECEIVER = SheetSizing.member(STRIPPER, "receiver"), REFLUX_PUMP = SheetSizing.member(STRIPPER, "reflux pump"),
            KETTLE = SheetSizing.member(STRIPPER, "reboiler");

    /** The streams across the unit's edge: {@link #WASH} goes back to the three units, {@link #STRIPPED} is what they do not take. The nitrogen, its vent and the soft water are the plant's alone. */
    public static final String FEED = "SOUR WATER", DRUM_GAS = "DRUM GAS", SOUR_GAS = "SOUR GAS", STRIPPED = "STRIPPED WATER", STEAM = "REBOILER STEAM", CONDENSATE = "REBOILER CONDENSATE", NITROGEN = "NITROGEN", STORED = "STORED SOUR WATER",
            WASH = "WASH WATER", SOFT_WATER = "SOFT WATER MAKE-UP", WASH_NITROGEN = "WASH DRUM NITROGEN", VENT = "NITROGEN VENT";
    /** What P-702 gives over the units' wash, back to D-702. */
    static final String WASH_SPILLBACK = "wash spillback";
    /** The stripper's feed. */
    public static final String COLUMN_FEED = "stripper feed";

    /**
     * A sour water of the three units, mol/s, as its unit's sheet gives it on fresh catalyst.
     *
     * @param unit    the unit
     * @param stream  its name there
     * @param water   its water
     * @param ammonia its ammonia beside the salt's
     * @param sulfide its hydrogen sulfide beside the salt's
     * @param salt    its ammonium bisulfide, as ammonium and bisulfide
     */
    public record Water(String unit, String stream, double water, double ammonia, double sulfide, double salt) {
        /** Its line to U-700. */
        public String line() {
            return stream + " FROM " + unit;
        }

        /** Its water, kg/s. */
        public double mass() {
            return water * SourWaterUnitSheets.WATER_MASS;
        }
    }

    /**
     * The waters U-700 takes. U-300's stripper water and U-500's column water hold under 0.001 mol/s of either gas on their sheets, and their rigs' columns end them: they stay where they are.
     */
    public static final List<Water> WATERS = List.of(new Water("U-300", HydroUnit.SOUR_WATER, 40.004, .0017289, .011835, .053120), new Water("U-400", HydroResidueUnit.SOUR_WATER, 100.508, .21533, .19222, 4.4587),
            new Water("U-400", HydroResidueUnit.OVERHEAD_WATER, 56.112, .058016, .0039824, .15117), new Water("U-500", HydroCrackerUnit.SOUR_WATER, 100.819, .065054, .085676, 1.3304),
            new Water("U-500", HydroCrackerUnit.SOUR_WATER_2, 59.453, 1.29e-6, .0014936, 4.5e-4));

    /**
     * A wash water of the three units.
     *
     * @param unit   the unit
     * @param stream its name there
     * @param pump   the plunger pump that brings it to the unit's pressure
     * @param flow   what it takes, mol/s
     */
    public record Wash(String unit, String stream, String pump, double flow) {
        /** Its line from U-700. */
        public String line() {
            return stream + " TO " + unit;
        }

        /** What it takes, kg/s. */
        public double mass() {
            return flow * SourWaterUnitSheets.WATER_MASS;
        }
    }

    public static final List<Wash> WASHES = List.of(new Wash("U-300", HydroUnit.WASH_WATER, HydroUnit.WASH_PUMP, HydroUnit.WASH_FLOW), new Wash("U-400", HydroResidueUnit.WASH_WATER, HydroResidueUnit.WASH_PUMP, HydroResidueUnit.WASH_FLOW),
            new Wash("U-500", HydroCrackerUnit.WASH_WATER, HydroCrackerUnit.WASH_PUMP, HydroCrackerUnit.WASH_FLOW), new Wash("U-500", HydroCrackerUnit.WASH_WATER_2, HydroCrackerUnit.WASH_PUMP_2, HydroCrackerUnit.WASH_FLOW_2));

    /** What {@link #WASHES} take together, mol/s. */
    public static double washed() {
        return WASHES.stream().mapToDouble(Wash::flow).sum();
    }

    /** The bore, m, of a line between the units that carries {@code flow} kg/s of water: under half a metre a second, so 400 blocks lose 0.2 bar. */
    static double branch(double flow) {
        return flow > 1.5 ? .075 : .05;
    }

    /** The bore, m, of the two lines that go through and carry all of it: the sour waters' to D-701 and the wash water's from P-702. */
    static final double TRUNK = .1;

    /** What {@code part} of the waters adds up to, mol/s; their water. */
    public static double sum(ToDoubleFunction<Water> part) {
        return WATERS.stream().mapToDouble(part).sum();
    }

    public static double water() {
        return sum(Water::water);
    }

    // The set points: Pa absolute, K, kg/s, mol/s where a comment says so.
    /** The hydrogen dissolved in the five waters, mol/s; what they mix to, behind the units' level valves. */
    public static final double HYDROGEN = .025, FEED_TEMPERATURE = 319.7, LINE_PRESSURE = 1.3e5;
    /** The drum that lets the hydrogen go: under U-400's overhead drum, 1.4 bar, whose water has no pump. What its nitrogen holds it at until there is gas, and its level, percent. */
    public static final double DRUM_PRESSURE = 1.2e5, DRUM_BLANKET = 1.1e5, DRUM_LEVEL = 40, STORED_LEVEL = 35;
    /** Behind the pump: the feed stays water in the exchanger. The feed out of it, under the boiling point its gases leave it; the stripped water off the kettle, the sheet's first estimate. */
    public static final double PUMP_PRESSURE = 4e5, FEED_PREHEAT = 368.15, WATER_BOILS = 387;
    /** The stripper: its trays, its feed's from the top, its top's pressure, and its condenser: warm, so no ammonium bisulfide falls out of the gas, which it does under 40 °C. */
    public static final int TRAYS = 12, FEED_TRAY = 2;
    public static final double COLUMN_PRESSURE = 1.6e5, CONDENSER_TEMPERATURE = 358.15;
    /** Its reboiler at the sheet's feed, W: 390 kJ per kg of water; the steam it takes, the sheet's first guess, and what the valve on its condensate passes at most: the design takes 1.41. */
    public static final double REBOILER_DUTY = 2.5e6, STEAM_FLOW = 1.1, STEAM_MOST = 1.6;
    /** What the stripped water may hold of ammonia in all its forms, a mass share: the alarm's limit. The sheet leaves some 46 % of it. */
    public static final double STRIPPED_AMMONIA = 100e-6;

    /** The stripped water out of A-701, the wash water of the three units' sheets; its density, kg/m³. */
    public static final double WASH_TEMPERATURE = 313.15, WATER_DENSITY = 992.2;
    /** D-702 under its nitrogen, and where its vent opens: under the column by enough for the stripped water to reach it without a pump, as D-602. Its level, percent: soft water under the first, what is left over leaves above the second. Between them lie 4 minutes of stripped water for the units' wash pumps when the stripper trips; the column's 0.9 kg/s too much takes 7,200 ticks to fill them. */
    public static final double WASH_BLANKET = 1.1e5, WASH_DRUM_PRESSURE = 1.2e5, SOFT_LEVEL = 30, WASH_LEVEL = 45;
    /** What P-702 holds the wash header at, and what the soft water stands at; the sour waters' line at the units' edges, over D-701 by its way. */
    public static final double WASH_HEADER = 5e5, SOFT_SUPPLY = 4e5, SOUR_HEADER = 1.8e5;

    // -- sizes --
    /** The receiver and the wash water's drum, whose sizes are the player's: both lie. */
    static final DrumSizing.Size RECEIVER_SIZE = new DrumSizing.Size(UnitType.LYING_DRUM, 1.5, 4, false), WASH_DRUM_SIZE = new DrumSizing.Size(UnitType.LYING_DRUM, 1.5, 4, false);
    /** The kettle, a metre longer than Size all gives it, as {@link TreatingUnit}'s. */
    static final ExchangerSizing.Size KETTLE_SIZE = new ExchangerSizing.Size(true, 1, .5, 5);

    /** U-700's sizes: what Size all gives of the sheet, but for the three above; {@code SourWaterUnitTest} makes them again. */
    /** The stripped water's line from E-701 to D-702, m: it runs on the column's pressure alone, 0.25 bar, of which the sized 0.075 m takes 0.23 at a fifth over the flow. */
    static final double STRIPPED_BORE = .1;

    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), Map.of(FEED_PUMP, new HydroUnit.Pump(25.819, 28.870), REFLUX_PUMP, new HydroUnit.Pump(3.2286, 23.718), WASH_PUMP, new HydroUnit.Pump(21.57, 39.05)), lines(), Map.of(),
            new HydroUnit.Column(1.5, 367.87, columnFeed(), .15), products(), products());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 1.5, 4, false));
        out.put(FEED_PUMP, new PumpSizing.Size(.065));
        out.put(EXCHANGER, new ExchangerSizing.Size(false, 1, .75, 3));
        out.put(CONDENSER, new ExchangerSizing.Size(false, 1, .75, 3));
        out.put(KETTLE, KETTLE_SIZE);
        out.put(RECEIVER, RECEIVER_SIZE);
        out.put(REFLUX_PUMP, new PumpSizing.Size(.05));
        out.put(WASH_COOLER, new AirCoolerSizing.Size(2.5, 5, new ProcessUnit.Bank(1, 2), 1));
        out.put(WASH_DRUM, WASH_DRUM_SIZE);
        out.put(WASH_PUMP, new PumpSizing.Size(.05));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(FEED, line(.075));
        out.put(DRUM_GAS, line(.025));
        out.put("sour 1", line(.1));
        out.put("sour 2", line(.075));
        out.put(COLUMN_FEED, line(.075));
        out.put(SOUR_GAS, line(.15));
        out.put(STEAM, line(.15));
        out.put(CONDENSATE, line(.05));
        out.put("stripped 1", line(.15));
        out.put("stripped 2", line(.075));
        out.put("stripped 3", line(.075));
        out.put("wash 1", line(.075));
        out.put("wash 2", line(.1));
        out.put(WASH, line(.075));
        out.put(STRIPPED, line(.05));
        out.put(SheetSizing.member(STRIPPER, "overhead"), line(.2));
        out.put(SheetSizing.member(STRIPPER, "receiver out"), line(.05));
        out.put(SheetSizing.member(STRIPPER, "pump out"), line(.075));
        out.put(SheetSizing.member(STRIPPER, "reflux"), line(.075));
        return out;
    }

    private static LineSizing.Size line(double bore) {
        return new LineSizing.Size(bore, 1);
    }

    /** Its feed, mol/s, each ion counted as the gas it comes from: ammonium as ammonia, bisulfide as hydrogen sulfide. */
    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Hydrogen", 9.395e-5);
        out.put(SULFIDE, 6.2345);
        out.put(AMMONIA, 6.3338);
        out.put("Water", 356.89);
        return out;
    }

    private static Map<String, HydroUnit.Product> products() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(DRUM_GAS, new HydroUnit.Product(.0020488, FEED_TEMPERATURE, DRUM_PRESSURE, 0));
        out.put(SOUR_GAS, new HydroUnit.Product(.43870, CONDENSER_TEMPERATURE, COLUMN_PRESSURE, 0));
        out.put(CONDENSATE, new HydroUnit.Product(1.1719, 424.40, 4.9187e5, 0));
        out.put(WASH, new HydroUnit.Product(5.4046, 313.2, WASH_HEADER, 0));
        out.put(STRIPPED, new HydroUnit.Product(.9065, WASH_TEMPERATURE, WASH_DRUM_PRESSURE, 0));
        return out;
    }

    /** The settled sheet with its sizes and results: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u700.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }

    /** T-701's design on {@code s}: the sheet's column at {@link HydroUnit#DESIGN_MARGIN} times its feed, whose ions count as their gases, and its reboiler's duty, at the sized diameter. */
    public static V3ColumnInput stripper(MaterialCatalog catalog, HydroUnit.Sized s) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        var axis = FluidThermodynamics.forNetwork(catalog, network).components();
        var column = Objects.requireNonNull(s.column());
        double[] feed = new double[axis.size()];
        column.feed().forEach((id, n) -> feed[axis.indexOf(id)] = HydroUnit.DESIGN_MARGIN * n);
        return ColumnDoor.of(CrudeUnitPlant.json(SourWaterUnitSheets.column(HydroUnit.DESIGN_MARGIN))).solvent(network, axis, feed, column.feedTemperature()).withColumnDiameter(column.diameter());
    }

    /** T-701's rig on {@code s} ({@link HydroUnit#options(HydroUnit.Tower, HydroUnit.Sized)}), its feed from E-701, its water to E-701's shell. */
    public static CrudeUnitPlant.Options options(MaterialCatalog catalog, HydroUnit.Sized s) {
        return HydroUnit.options(new HydroUnit.Tower(STRIPPER, stripper(catalog, s), COLUMN_FEED, Map.of("offgas", SOUR_GAS, CrudeUnitPlant.BOTTOMS, "stripped 1")), s);
    }
}

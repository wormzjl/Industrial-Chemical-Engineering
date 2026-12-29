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

/**
 * U-600, the amine regeneration unit of the reaction test world's three hydroprocessing units (batch 2026-12-25-amine-absorption, T1): its tags,
 * streams, set points and sizes, and its regenerator's rig options. 22.1 kg/s of 45 wt% methyldiethanolamine brings 25 mol/s of hydrogen sulfide out of
 * the three hydrogen loops; stripped with 300 kJ of steam per kilogram it goes back at a loading of 0.00315, and the acid gas leaves at 1.8 bar. The
 * flowsheet is {@link TreatingUnitSheets#treating}. As {@link HydroUnit}: the test {@code TreatingUnitTest} sizes the unit again.
 */
public final class TreatingUnit {
    private TreatingUnit() {}

    /** The solvent's amine. */
    public static final String AMINE = "Methyldiethanolamine";

    /** The unit's tags. */
    public static final String FLASH_DRUM = "D-601", EXCHANGER = "E-601", REGENERATOR = "T-601", LEAN_COOLER = "A-601", SURGE_DRUM = "D-602";
    /** The regenerator's members, as the sizing names them. */
    public static final String CONDENSER = SheetSizing.member(REGENERATOR, "condenser"), RECEIVER = SheetSizing.member(REGENERATOR, "receiver"), REFLUX_PUMP = SheetSizing.member(REGENERATOR, "reflux pump"),
            KETTLE = SheetSizing.member(REGENERATOR, "reboiler");
    /** The sheet's joints, which the plant pipes as tees: the make-up water's, and the lean pumps' suctions'. */
    static final String MAKEUP_MIXER = "M-601", LEAN_SPLIT = "S-601";

    /** The streams across the unit's edge. The flash drum gives no oil at the set points; the solution and the nitrogen are the plant's alone. */
    public static final String RICH = "RICH SOLVENT", FLASH_GAS = "FLASH GAS", SKIMMED_OIL = "SKIMMED OIL", ACID_GAS = "ACID GAS", STEAM = "REBOILER STEAM", CONDENSATE = "REBOILER CONDENSATE", WATER_MAKEUP = "WATER MAKE-UP",
            SOLUTION_MAKEUP = "SOLUTION MAKE-UP", NITROGEN = "NITROGEN", VENT = "NITROGEN VENT", FLASH_NITROGEN = "FLASH DRUM NITROGEN";
    /** The regenerator's feed; the lean solvent at the three pumps' suctions. */
    public static final String COLUMN_FEED = "regenerator feed", LEAN = "lean 5";

    /**
     * A lean solvent pump.
     *
     * @param tag       its tag
     * @param unit      the unit whose absorber it feeds
     * @param flow      that absorber's solvent, kg/s: one rich loading of 0.30 for the three
     * @param discharge the pressure its spillback valve holds behind it, Pa: 5 bar over the absorber's
     */
    public record LeanPump(String tag, String unit, double flow, double discharge) {
        /** What its drive holds, m³/s at suction: the absorber's solvent and the spare of every machine ({@link HydroUnit#DESIGN_MARGIN}). A plunger pump's speed is its flow, whatever stands behind it. */
        public double set() {
            return HydroUnit.DESIGN_MARGIN * flow / SOLVENT_DENSITY;
        }

        /** The line that takes back to the surge drum what the absorber's valve does not. */
        public String spillback() {
            return "spillback " + tag;
        }

        /** The stream to its suction. */
        public String suction() {
            return "suction " + tag;
        }

        /** The stream to its absorber. */
        public String lean() {
            return "LEAN SOLVENT TO " + unit;
        }

        /** The stream back from its absorber, let down there. */
        public String rich() {
            return RICH + " FROM " + unit;
        }
    }

    public static final List<LeanPump> LEAN_PUMPS = List.of(new LeanPump("P-602", "U-300", 1.32, 52e5), new LeanPump("P-603", "U-400", 14.1, 150e5), new LeanPump("P-604", "U-500", 6.64, 136e5));

    // The set points: Pa absolute, K, kg/s, mol/s where a comment says so.
    /** The lean solvent the three absorbers take, and the share of amine in it by mass. */
    public static final double SOLVENT_FLOW = LEAN_PUMPS.stream().mapToDouble(LeanPump::flow).sum(), AMINE_SHARE = .45;
    /** What the solvent takes up in the three absorbers after the wash water's ionisation, mol/s: hydrogen sulfide (1.50, 15.97 and 7.52), hydrogen, water; and the acid gas per amine it comes with. */
    public static final double SULFIDE_TAKEN = 24.99, HYDROGEN_TAKEN = 1.09, WATER_TAKEN = 2, LEAN_LOADING = .00315;
    /**
     * The rich solvent at the unit's edge, let down at the absorbers; the flash drum, whose pressure lifts it into the column, and what its nitrogen holds it at: the
     * hydrogen the solvent gives up, 1 mol/s, would take two hours to fill the drum.
     */
    public static final double RICH_TEMPERATURE = 327.15, RICH_PRESSURE = 9e5, FLASH_PRESSURE = 7e5, FLASH_BLANKET = 6.7e5;
    /** The rich solvent out of its exchanger; the lean solvent out of the kettle, the sheet's first estimate. */
    public static final double FEED_PREHEAT = 378.15, LEAN_BOILS = 395.15;
    /** The regenerator: its trays, its feed's from the top, its top's pressure, its condenser: at 60 °C the acid gas takes more water than the absorbers bring. */
    public static final int TRAYS = 24, FEED_TRAY = 3;
    public static final double COLUMN_PRESSURE = 1.8e5, CONDENSER_TEMPERATURE = 333.15;
    /** Its reboiler, W, at the sheet's feed: 300 kJ/kg, 144 kg of steam per m³ of solvent. A running column's duty goes with its feed, so its design, {@link HydroUnit#DESIGN_MARGIN} over the sheet, takes 7.9 MW. */
    public static final double REBOILER_DUTY = 6.6e6;
    /** The kettle's steam, a little over its saturation; the sheet's first guess of its flow, and what the valve on its condensate passes at most: the design takes 3.7. */
    public static final double STEAM_PRESSURE = 5e5, STEAM_TEMPERATURE = 433.15, STEAM_FLOW = 3.2, STEAM_MOST = 4.2;
    /** The lean solvent at the pumps' suction, kg/m³. */
    public static final double SOLVENT_DENSITY = 1025;
    /** The lean solvent out of its cooler: 5 K over the absorbers' gas, so no hydrocarbon condenses in it. */
    public static final double LEAN_TEMPERATURE = 323.15;
    /**
     * The surge drum under its nitrogen, and where its vent opens: under the kettle's 1.9 bar by enough for the lean solvent to pass both coolers without a pump. What the
     * supplies of water and solution stand at; the water the acid gas takes beyond what the absorbers bring, mol/s.
     */
    public static final double SURGE_PRESSURE = 1.1e5, VENT_PRESSURE = 1.2e5, SUPPLY_PRESSURE = 4e5, WATER_LOST = 1.1;
    /** The levels the flash drum and the surge drum are held at, percent; the most water its valve passes, kg/s. */
    public static final double FLASH_LEVEL = 40, SURGE_LEVEL = 40, WATER_MOST = 1;

    // -- sizes --
    /** The two drums whose size is the player's: 5 minutes of solvent at half, with a boot for the oil that may come; a receiver that lies. */
    static final DrumSizing.Size FLASH_DRUM_SIZE = new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, true), RECEIVER_SIZE = new DrumSizing.Size(UnitType.LYING_DRUM, 1.5, 4, false);
    /** The kettle: its flux at the sheet's duty stands under its limit by the spare of every machine, where Size all fills it to nine tenths. */
    static final ExchangerSizing.Size KETTLE_SIZE = new ExchangerSizing.Size(true, 1, .75, 6);
    /** The lean solvent's air cooler: one bay, where Size all gives sixteen of 1.5 m; the next bay down has 18 % to spare. */
    static final AirCoolerSizing.Size COOLER_SIZE = new AirCoolerSizing.Size(5, 10, new ProcessUnit.Bank(1, 1), 1);

    /** U-600's sizes: what Size all gives of the sheet, but for the four above; {@code TreatingUnitTest} makes them again. */
    public static final HydroUnit.Sized SIZED = new HydroUnit.Sized(units(), Map.of(REFLUX_PUMP, new HydroUnit.Pump(6.9209, 28.701)), lines(), Map.of(), new HydroUnit.Column(2.5, 378.17, columnFeed(), .25), products(), products());

    private static Map<String, UnitSize> units() {
        var out = new LinkedHashMap<String, UnitSize>();
        out.put(FLASH_DRUM, FLASH_DRUM_SIZE);
        out.put(EXCHANGER, new ExchangerSizing.Size(false, 1, .75, 8));
        out.put(LEAN_COOLER, COOLER_SIZE);
        out.put(SURGE_DRUM, new DrumSizing.Size(UnitType.LYING_DRUM, 2.0, 5, false));
        out.put("P-602", new PumpSizing.Plunger(2));
        out.put("P-603", new PumpSizing.Plunger(4));
        out.put("P-604", new PumpSizing.Plunger(3));
        out.put(CONDENSER, new ExchangerSizing.Size(false, 1, .75, 3));
        out.put(KETTLE, KETTLE_SIZE);
        out.put(RECEIVER, RECEIVER_SIZE);
        out.put(REFLUX_PUMP, new PumpSizing.Size(.05));
        return out;
    }

    private static Map<String, LineSizing.Size> lines() {
        var out = new LinkedHashMap<String, LineSizing.Size>();
        out.put(RICH, line(.15));
        out.put(FLASH_GAS, line(.025));
        out.put("rich 1", line(.15));
        out.put(COLUMN_FEED, line(.15));
        out.put(ACID_GAS, line(.15));
        out.put(STEAM, line(.2));
        out.put(CONDENSATE, line(.075));
        out.put("lean 1", line(.2));
        for (String name : List.of("lean 2", "lean 3", "lean 4", LEAN)) out.put(name, line(.15));
        out.put(WATER_MAKEUP, line(.025));
        double[] suctions = {.075, .15, .1}, leans = {.05, .1, .075};
        for (int i = 0; i < suctions.length; i++) {
            out.put(LEAN_PUMPS.get(i).suction(), line(suctions[i]));
            out.put(LEAN_PUMPS.get(i).lean(), line(leans[i]));
        }
        out.put(SheetSizing.member(REGENERATOR, "overhead"), line(.3));
        out.put(SheetSizing.member(REGENERATOR, "receiver out"), line(.075));
        out.put(SheetSizing.member(REGENERATOR, "pump out"), line(.05));
        out.put(SheetSizing.member(REGENERATOR, "reflux"), line(.05));
        return out;
    }

    private static LineSizing.Size line(double bore) {
        return new LineSizing.Size(bore, 1);
    }

    /** The lines the sheet does not size, m: the skimmed oil's; the solution's, which fills the loop; the two drums' nitrogen; the reboiler's condensate, which carries steam until the column takes heat. */
    public static final double SKIM_BORE = .05, SOLUTION_BORE = .15, NITROGEN_BORE = .05, CONDENSATE_BORE = .2;

    private static Map<String, Double> columnFeed() {
        var out = new LinkedHashMap<String, Double>();
        out.put("Hydrogen", .05728);
        out.put("HydrogenSulfide", .7111);
        out.put(AMINE, 58.80);
        out.put(AMINE + "HydrogenSulfide", 24.507);
        out.put("Water", 675.5);
        return out;
    }

    private static Map<String, HydroUnit.Product> products() {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        out.put(FLASH_GAS, new HydroUnit.Product(.0036340, 327.07, FLASH_PRESSURE, 0));
        out.put(ACID_GAS, new HydroUnit.Product(.9080, CONDENSER_TEMPERATURE, COLUMN_PRESSURE, 0));
        out.put(CONDENSATE, new HydroUnit.Product(3.0918, 424.07, 4.8756e5, 0));
        for (var pump : LEAN_PUMPS) out.put(pump.lean(), new HydroUnit.Product(pump.flow(), 324.1, pump.discharge(), 0));
        return out;
    }

    /** The settled sheet with its sizes and results: the body a process simulator loads ({@code SheetBody}). */
    public static final String CASE = "/data/icheme/test_world/u600.case";

    /** {@link #CASE}'s bytes. */
    public static byte[] simulatorCase() {
        return HydroUnit.simulatorCase(CASE);
    }

    /** T-601's design on {@code s}: the sheet's column at {@link HydroUnit#DESIGN_MARGIN} times its feed and its reboiler's duty, at the sized diameter. */
    public static V3ColumnInput regenerator(MaterialCatalog catalog, HydroUnit.Sized s) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        var axis = FluidThermodynamics.forNetwork(catalog, network).components();
        var column = Objects.requireNonNull(s.column());
        double[] feed = new double[axis.size()];
        column.feed().forEach((id, n) -> feed[axis.indexOf(id)] = HydroUnit.DESIGN_MARGIN * n);
        return ColumnDoor.of(CrudeUnitPlant.json(TreatingUnitSheets.column(HydroUnit.DESIGN_MARGIN))).solvent(network, axis, feed, column.feedTemperature()).withColumnDiameter(column.diameter());
    }

    /** T-601's rig on {@code s} ({@link HydroUnit#options(HydroUnit.Tower, HydroUnit.Sized)}), its feed from E-601, its lean solvent to E-601's shell. */
    public static CrudeUnitPlant.Options options(MaterialCatalog catalog, HydroUnit.Sized s) {
        return HydroUnit.options(new HydroUnit.Tower(REGENERATOR, regenerator(catalog, s), COLUMN_FEED, Map.of("offgas", ACID_GAS, CrudeUnitPlant.BOTTOMS, "lean 1")), s);
    }
}

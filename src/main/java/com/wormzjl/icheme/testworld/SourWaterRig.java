package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.ColumnUnit;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static net.minecraft.core.Direction.*;

/**
 * U-700, the sour water stripper, as a plant (batch 2026-12-25-amine-absorption, T1.8c): {@link SourWaterUnit#SIZED}'s equipment laid west to east from the column, north up.
 *
 * <pre>
 *  condenser              steam            sour water
 *    ####        T-701  kettle    |            |
 *  receiver       ##     ##    E-701         D-701
 *    ####  pump   ##     ##     #             ##    P-701
 *                                               gas, nitrogen
 *                              stripped water
 * </pre>
 * The waters collect in D-701, whose level the column's feed holds; P-701 runs at its duty behind that valve. Sour water from storage fills the drum to just under that level. Its pressure, with the kettle on high saddles, brings the stripped water through E-701 and out without
 * a pump. Alone, the unit takes the five waters as one stream of its own. The offsets below are from the stripper's column. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder; its feed and its
 * kettle's product and heat are this unit's, as {@link TreatingRig}'s are.
 */
public final class SourWaterRig extends HydroUnitRig {
    /** The box: the stripper's rig reaches 16 cells round its own units. */
    public static final BlockPos BELOW = new BlockPos(-44, 0, -31), ABOVE = new BlockPos(64, 44, 44);
    /** The five waters' end on the north edge, from the base. */
    static final BlockPos SOUR_END = new BlockPos(44, 0, -27);
    /** The stand-in for the five waters stands over the drum by what its valve lets down; what the products leave at, Pa. */
    static final double SOUR_SUPPLY = 3e5, CONDENSATE_HEADER = 3e5;
    /** What P-701 gives at most, m³/s: its duty. */
    static final double FEED_VOLUME = Objects.requireNonNull(SourWaterUnit.SIZED.pumps().get(SourWaterUnit.FEED_PUMP)).flow() / 3600;
    /** kg/mol of ammonia, of hydrogen sulfide. */
    private static final double AMMONIA_MASS = .0170305, SULFIDE_MASS = .0340809;
    /** The bores the sheet does not size, m: the drum's nitrogen; the reboiler's condensate, which carries steam until the column takes heat. */
    private static final double NITROGEN_BORE = .05, CONDENSATE_BORE = .15;
    private static final List<String> OUT = List.of(SourWaterUnit.DRUM_GAS, SourWaterUnit.SOUR_GAS, SourWaterUnit.STRIPPED);

    private SourWaterRig(PlantBuilder plant, CrudeUnitPlant.Rig tools) {
        super(plant, tools, SourWaterUnit.SIZED);
    }

    /** The unit with its stripper's column at {@code base}; nothing is placed yet. */
    public static SourWaterRig of(ServerLevel level, BlockPos base) {
        MaterialCatalog catalog = MaterialRuntime.active();
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        plant.services = Service::sourWater;
        return new SourWaterRig(plant, new CrudeUnitPlant.Rig(plant, SourWaterUnit.options(catalog, SourWaterUnit.SIZED)));
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        tools.skirt = HydroUnit.KETTLE_SKIRT;
        // The overhead holds the ammonium bisulfide at its strongest, and the column's wall is read with its condenser's: stainless steel loses 0.18 mm/y there, the alloy 0.018.
        tools.overhead = Metallurgy.NICKEL_ALLOY;
        tools.layout(true, true, true);
        units();
        lines();
        tools.finish();
        ends.put(SourWaterUnit.SOUR_GAS, Objects.requireNonNull(tools.ends.get("offgas")));
        install();
        powered();
        holds(SourWaterUnit.FEED_PUMP, FEED_VOLUME);
    }

    private void units() {
        // The sour water's side of the exchanger, its tubes, to the south, where the bundle is drawn.
        exchanger(SourWaterUnit.EXCHANGER, Heading.SOUTH, 28, 0);
        drum(SourWaterUnit.DRUM, Heading.SOUTH, 4, 44, 0);
        pump(SourWaterUnit.FEED_PUMP, Heading.NORTH, 54, 15);
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var steam = edge(SourWaterUnit.STEAM, generator(), 12, 0, -27, SOUTH, 4);
        var condensate = edge(SourWaterUnit.CONDENSATE, sink(), 20, 0, -27, SOUTH, 4);
        var sour = openEdge(SourWaterUnit.FEED, generator(), SOUR_END, SOUTH, 4);
        var stored = edge(SourWaterUnit.STORED, generator(), 50, 0, -27, SOUTH, 4);
        var stripped = edge(SourWaterUnit.STRIPPED, sink(), 34, 0, 40, NORTH, 4);
        var gas = edge(SourWaterUnit.DRUM_GAS, sink(), 40, 0, 40, NORTH, 4);
        var nitrogen = edge(SourWaterUnit.NITROGEN, generator(), 47, 0, 40, NORTH, 4);
        var feed = open(tools.feedLine, CrudeUnitPlant.out(plant.column, Role.FEED, 0));
        var kettle = Objects.requireNonNull(tools.kettle);
        var bottoms = open(Objects.requireNonNull(tools.kettleLine), CrudeUnitPlant.out(kettle, Role.LIQUID_OUTLET, 0));

        var steamIn = lead(kettle, Role.TUBE_INLET);
        var steamOut = lead(kettle, Role.TUBE_OUTLET);
        var waterIn = lead(SourWaterUnit.EXCHANGER, Role.TUBE_INLET, SOUTH);
        var waterHot = lead(SourWaterUnit.EXCHANGER, Role.TUBE_OUTLET);
        var cleanIn = lead(SourWaterUnit.EXCHANGER, Role.SHELL_INLET);
        var cleanOut = lead(SourWaterUnit.EXCHANGER, Role.SHELL_OUTLET, EAST);
        var drumIn = lead(SourWaterUnit.DRUM, Role.SIDE);
        var drumGas = lead(SourWaterUnit.DRUM, Role.VAPOUR_OUTLET);
        var drumOut = lead(SourWaterUnit.DRUM, Role.LIQUID_OUTLET, SOUTH);
        var suction = lead(SourWaterUnit.FEED_PUMP, Role.SUCTION);
        var discharge = lead(SourWaterUnit.FEED_PUMP, Role.DISCHARGE);

        line(SourWaterUnit.STEAM, steam, steamIn, sized.bore(SourWaterUnit.STEAM));
        line(SourWaterUnit.CONDENSATE, steamOut, condensate, CONDENSATE_BORE);

        line(SourWaterUnit.FEED, sour, drumIn, sized.bore(SourWaterUnit.FEED));
        tee(SourWaterUnit.STORED, stored, SourWaterUnit.FEED, false, sized.bore(SourWaterUnit.FEED));
        line(SourWaterUnit.DRUM_GAS, drumGas, gas, NITROGEN_BORE);
        tee(SourWaterUnit.NITROGEN, nitrogen, SourWaterUnit.DRUM_GAS, true, NITROGEN_BORE);
        line("sour 1", drumOut, suction, sized.bore("sour 1"));
        line("sour 2", discharge, waterIn, sized.bore("sour 2"));
        line(SourWaterUnit.COLUMN_FEED, waterHot, feed, sized.bore(SourWaterUnit.COLUMN_FEED));

        line("stripped 1", bottoms, cleanIn, sized.bore("stripped 1"));
        line(SourWaterUnit.STRIPPED, cleanOut, stripped, sized.bore(SourWaterUnit.STRIPPED));

        // Joined, the units' own level valves let their waters down.
        if (!joined) valve(SourWaterUnit.FEED, SourWaterUnit.FEED, true, Duty.FLOW, sourFlow());
        valve(SourWaterUnit.CONDENSATE, SourWaterUnit.CONDENSATE, false, Duty.FLOW, SourWaterUnit.STEAM_MOST);
        valve(SourWaterUnit.DRUM_GAS, SourWaterUnit.DRUM_GAS, false, Duty.PRESSURE, SourWaterUnit.DRUM_PRESSURE);
        lowLevel(SourWaterUnit.FEED_PUMP, SourWaterUnit.DRUM, 52, 26);
        // The drum stands ready for the units' waters; they hold it over this set, and the valve stays shut.
        valve(SourWaterUnit.STORED, SourWaterUnit.STORED, true, Duty.LEVEL, 0);
        fill(SourWaterUnit.DRUM, SourWaterUnit.STORED, SourWaterUnit.STORED_LEVEL);
        feedLevel(SourWaterUnit.DRUM, SourWaterUnit.DRUM_LEVEL, 38, 26);
    }

    /** The five waters by what a meter weighs, kg/s: their compounds, an ion's mass being its tag's. */
    static double sourFlow() {
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(MaterialRuntime.active(), com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(MaterialRuntime.active()));
        var mass = model.molecularWeights();
        double sum = 0;
        for (var e : SourWaterUnitSheets.sour().amounts().entrySet()) sum += e.getValue() * mass[model.components().indexOf(e.getKey())];
        return sum;
    }

    @Override
    protected void settings() {
        var catalog = MaterialRuntime.active();
        double[] nitrogen = tools.only(catalog, "Nitrogen"), water = tools.only(catalog, "Water");
        supply(SourWaterUnit.STEAM, new FluidDeviceSpec(1, TreatingUnit.STEAM_TEMPERATURE, TreatingUnit.STEAM_PRESSURE, water), sized.bore(SourWaterUnit.STEAM), true);
        supply(SourWaterUnit.NITROGEN, new FluidDeviceSpec(1, 298.15, SourWaterUnit.DRUM_BLANKET, nitrogen), NITROGEN_BORE, true);
        sink(SourWaterUnit.CONDENSATE, CONDENSATE_BORE, CONDENSATE_HEADER, water);
        sink(SourWaterUnit.DRUM_GAS, NITROGEN_BORE, CrudeUnitPlant.ATMOSPHERE, nitrogen);
        sink(SourWaterUnit.SOUR_GAS, sized.bore(SourWaterUnit.SOUR_GAS), CrudeUnitPlant.ATMOSPHERE, nitrogen);
        sink(SourWaterUnit.STRIPPED, sized.bore(SourWaterUnit.STRIPPED), CrudeUnitPlant.ATMOSPHERE, water);
        var sour = SourWaterUnitSheets.sour();
        var waters = new FluidDeviceSpec(1, sour.temperature(), SOUR_SUPPLY, fractions(sour.amounts())).withContents(SourWaterUnitSheets.ions());
        supply(SourWaterUnit.STORED, waters, sized.bore(SourWaterUnit.FEED), true);
        if (!joined) supply(SourWaterUnit.FEED, waters, sized.bore(SourWaterUnit.FEED), true);
    }

    @Override
    protected Map<String, Double> oils() {
        return Map.of();
    }

    @Override
    protected double charge() {
        return sourFlow();
    }

    @Override
    protected List<String> products() {
        return List.of(SourWaterUnit.SOUR_GAS, SourWaterUnit.STRIPPED, SourWaterUnit.CONDENSATE);
    }

    /** {@code amounts} by component as shares on the network's axis. */
    private double[] fractions(Map<String, Double> amounts) {
        var axis = plant.world.model().components();
        double[] out = new double[axis.size()];
        double total = amounts.values().stream().mapToDouble(Double::doubleValue).sum();
        amounts.forEach((id, n) -> out[axis.indexOf(id)] = n / total);
        return out;
    }

    // ---- the readings ------------------------------------------------------------------------------------------------------

    /** What the stripper last gave its kettle's line holds of ammonia in all its forms, by mass of its water; NaN while it stands. */
    public double strippedAmmonia() {
        return stripped(SourWaterUnit.AMMONIA, "ammonium", SourWaterUnitSheets.NITROGEN, AMMONIA_MASS);
    }

    /** The same of hydrogen sulfide. */
    public double strippedSulfide() {
        return stripped(SourWaterUnit.SULFIDE, "bisulfide", SourWaterUnitSheets.SULFUR, SULFIDE_MASS);
    }

    private double stripped(String compound, String ion, double atom, double mass) {
        var unit = plant.world.column(plant.position(plant.column.origin()));
        ColumnUnit.Station s = unit == null ? null : unit.station(Port.BOTTOMS, 0);
        if (s == null) return Double.NaN;
        var axis = plant.world.model().components();
        var n = s.account().moles();
        double water = n[axis.indexOf("Water")] * SourWaterUnitSheets.WATER_MASS;
        var ions = s.tags() == null ? null : s.tags().byId().get(ion);
        double held = n[axis.indexOf(compound)] + (ions == null ? 0 : java.util.Arrays.stream(ions).sum() / atom);
        return water > 1 ? held * mass / water : Double.NaN;
    }

    /** What the unit took in less what it gave since its first tick: its water and gases by their compounds, kg; its ammonia and its sulfide, mol, each with its ion. */
    public Map<String, Double> imbalance() {
        var streams = new ArrayList<>(List.of(SourWaterUnit.FEED, SourWaterUnit.STORED, SourWaterUnit.NITROGEN));
        streams.addAll(OUT);
        var out = new LinkedHashMap<String, Double>();
        out.put("ammonia", streams.stream().mapToDouble(s -> bookedMoles(s, SourWaterUnit.AMMONIA) + booked(s, "ammonium") / SourWaterUnitSheets.NITROGEN).sum());
        out.put("sulfide", streams.stream().mapToDouble(s -> bookedMoles(s, SourWaterUnit.SULFIDE) + booked(s, "bisulfide") / SourWaterUnitSheets.SULFUR).sum());
        out.put("water", streams.stream().mapToDouble(s -> bookedMoles(s, "Water")).sum());
        return out;
    }

    /** What the unit holds of each in its drum and its column's accounts. */
    public Map<String, Double> held() {
        var drum = List.of(SourWaterUnit.DRUM);
        var out = new LinkedHashMap<String, Double>();
        out.put("ammonia", heldMoles(drum, SourWaterUnit.AMMONIA) + relaxedMoles(SourWaterUnit.AMMONIA) + ions("ammonium") / SourWaterUnitSheets.NITROGEN);
        out.put("sulfide", heldMoles(drum, SourWaterUnit.SULFIDE) + relaxedMoles(SourWaterUnit.SULFIDE) + ions("bisulfide") / SourWaterUnitSheets.SULFUR);
        out.put("water", heldMoles(drum, "Water") + relaxedMoles("Water"));
        return out;
    }

    /** What the drum and the column's accounts hold of the ion {@code tag}, kg of its atom. */
    private double ions(String tag) {
        double sum = heldTag(SourWaterUnit.DRUM, tag);
        var unit = plant.world.column(plant.position(plant.column.origin()));
        if (unit != null) for (var s : unit.stations()) if (s.tags() != null && s.tags().byId().containsKey(tag)) sum += java.util.Arrays.stream(s.tags().byId().get(tag)).sum();
        return sum;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        var out = new StringBuilder(String.format(Locale.ROOT, "D-701 %.3f bar level %.1f; P-701 %s; T-701 %s %s%s feed %.1f C, %.1f C at the kettle, water %.1f mg/kg ammonia %.2f sulfide", pressure(SourWaterUnit.DRUM) / 1e5,
                levelPercent(SourWaterUnit.DRUM, false), duty(SourWaterUnit.FEED_PUMP), view == null ? "stands" : view.phase(), view == null ? "" : view.conditions().stream().map(c -> c.condition().name()).toList(),
                view == null || !view.refused() ? "" : " REFUSED", temperature(SourWaterUnit.COLUMN_FEED) - 273.15, temperature("stripped 1") - 273.15, 1e6 * strippedAmmonia(), 1e6 * strippedSulfide()));
        out.append("; kg/s");
        for (var stream : List.of(SourWaterUnit.FEED, SourWaterUnit.STORED, SourWaterUnit.STEAM, SourWaterUnit.NITROGEN, SourWaterUnit.DRUM_GAS, SourWaterUnit.SOUR_GAS, SourWaterUnit.STRIPPED, SourWaterUnit.CONDENSATE))
            out.append(String.format(Locale.ROOT, " %s %.3f", stream, crossing(stream)));
        return out.toString();
    }

    /** How far the drum's pressure may lie from its set. */
    static final double PRESSURE_BAND = .05;

    /** What a report finds away from the unit's sets, its balances aside. */
    public List<String> misses() {
        var out = new ArrayList<>(offLevels());
        double p = pressure(SourWaterUnit.DRUM) / SourWaterUnit.DRUM_PRESSURE;
        if (!(Math.abs(p - 1) <= PRESSURE_BAND)) out.add("D-701 at " + p + " of its pressure");
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        if (view == null || view.phase() != OperationView.Phase.RUNNING || view.refused()) out.add("T-701 " + (view == null ? "stands" : view.phase()));
        if (!(strippedAmmonia() <= SourWaterUnit.STRIPPED_AMMONIA)) out.add("the stripped water holds " + 1e6 * strippedAmmonia() + " mg/kg of ammonia");
        return out;
    }
}

package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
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
 * U-600, the amine regeneration unit, as a plant (batch 2026-12-25-amine-absorption, T1.2): {@link TreatingUnit#SIZED}'s equipment laid west to
 * east from the regenerator in the order the solvent passes it, north up.
 *
 * <pre>
 *  a character is 2 blocks, x from -40
 *    condenser                  steam  rich        water, solution, nitrogen
 *    ####        T-601  kettle    |     |               |
 *  receiver       ##     ##    E-601  D-601   A-601   D-602   P-602  P-603  P-604
 *    ####  pump   ##     ##     #      ##     ######   ###     #      ##     ##
 *                                      gas, oil                  |      |      |
 *                                                                lean solvent to the absorbers, on the north edge
 * </pre>
 * The solvent goes round without a booster pump: D-601's pressure lifts it into the column, and the column's, with the kettle on high saddles, brings it back through both
 * exchangers to D-602. Alone, the unit takes a rich stream of its own and gives its lean solvent to voids that stand at the absorbers' pressures, behind valves that pass what
 * the absorbers ask; in the reaction test world its solvent's ends are left open for {@link RackLines}, and the absorbers' own valves are the only ones. A lean pump runs at a set flow, a fifth over that; what the valve leaves goes back to D-602.
 *
 * <p>The offsets below are from the regenerator's column. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder; its feed and its kettle's product and heat are this unit's.
 */
public final class TreatingRig extends HydroUnitRig {
    /** The box: the regenerator's rig reaches 16 cells round its own units. */
    public static final BlockPos BELOW = new BlockPos(-44, 0, -31), ABOVE = new BlockPos(122, 44, 44);
    /** The stand-in for the absorbers alone, a share of the solvent they ask: a drum that is only filled needs what it sends to be over what comes back. Its pressure, Pa: a valve lets it down, and D-601's inlet is 9 m up. */
    static final double RICH_SHARE = .98, RICH_SUPPLY = 12e5;
    /** What the unit's edge takes its products at, Pa: the flash gas a fuel gas main, the oil a tank, the condensate its header; the absorbers stand 5 bar under the lean pumps' discharge. */
    static final double MAIN = 3e5, TANK = 2e5, CONDENSATE_HEADER = 3e5, ABSORBER_UNDER = 5e5;
    /** The solvent's ends on the north edge, from the base: the rich one, and the first pump's lean one, the others' a pump's place further east each. */
    static final BlockPos RICH_END = new BlockPos(36, 0, -27), LEAN_END = new BlockPos(88, 0, -27);
    /** Blocks from one lean pump to the next. */
    static final int PUMPS_APART = 11;
    private static final List<String> DRUMS = List.of(TreatingUnit.FLASH_DRUM, TreatingUnit.SURGE_DRUM);
    /** The solvent's compounds: its amine, free and with a gas bound to it; the sulfide, free and bound. */
    private static final List<String> AMINES = List.of(TreatingUnit.AMINE, TreatingUnit.AMINE + "HydrogenSulfide", TreatingUnit.AMINE + "CarbonDioxide"),
            SULFIDES = List.of("HydrogenSulfide", TreatingUnit.AMINE + "HydrogenSulfide");
    private static final List<String> IN = List.of(TreatingUnit.RICH, TreatingUnit.STEAM, TreatingUnit.WATER_MAKEUP, TreatingUnit.SOLUTION_MAKEUP, TreatingUnit.NITROGEN, TreatingUnit.FLASH_NITROGEN),
            OUT = List.of(TreatingUnit.FLASH_GAS, TreatingUnit.SKIMMED_OIL, TreatingUnit.ACID_GAS, TreatingUnit.CONDENSATE, TreatingUnit.VENT);

    private TreatingRig(PlantBuilder plant, CrudeUnitPlant.Rig tools) {
        super(plant, tools, TreatingUnit.SIZED);
    }

    /** The unit with its regenerator's column at {@code base}; nothing is placed yet. */
    public static TreatingRig of(ServerLevel level, BlockPos base) {
        MaterialCatalog catalog = MaterialRuntime.active();
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        plant.services = Service::treating;
        return new TreatingRig(plant, new CrudeUnitPlant.Rig(plant, TreatingUnit.options(catalog, TreatingUnit.SIZED)));
    }

    /** The unit beside its rack, east of the main rack, its battery limit on the rack's centre line at {@code limit}; nothing is placed yet. */
    public static TreatingRig racked(ServerLevel level, BlockPos limit) {
        var side = RefineryPlot.Side.EAST;
        MaterialCatalog catalog = MaterialRuntime.active();
        var plan = UnitPlans.treating(UnitPlans.feet(TreatingUnit.SIZED), RefineryPlot.NARROWEST);
        var plant = racked(level, plan, side, limit, TreatingUnit.REGENERATOR);
        plant.services = Service::treating;
        var rig = new TreatingRig(plant, new CrudeUnitPlant.Rig(plant, TreatingUnit.options(catalog, TreatingUnit.SIZED)));
        rig.stands(plan, side, TreatingUnit.REGENERATOR);
        return rig;
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        // Before the column's own lines, which then go round them.
        rack();
        if (racked()) units();
        tools.skirt = HydroUnit.KETTLE_SKIRT;
        tools.openOffgas = racked();
        tools.layout(true, true, true);
        if (!racked()) units();
        lines();
        tools.finish();
        if (!racked()) ends.put(TreatingUnit.ACID_GAS, Objects.requireNonNull(tools.ends.get("offgas")));
        install();
        powered(TreatingUnit.LEAN_COOLER);
    }

    /** The drums' saddles, m: the flash drum high over its boot's line; the surge drum low, under what the column's pressure has left. */
    private static final int FLASH_SADDLES = 5, SURGE_SADDLES = 2;

    private void units() {
        if (racked()) {
            byPlan(TreatingUnit.EXCHANGER, (front, x, z) -> exchanger(TreatingUnit.EXCHANGER, front, x, z));
            byPlan(TreatingUnit.FLASH_DRUM, (front, x, z) -> drum(TreatingUnit.FLASH_DRUM, front, FLASH_SADDLES, x, z));
            byPlan(TreatingUnit.LEAN_COOLER, (front, x, z) -> cooler(TreatingUnit.LEAN_COOLER, front, x, z));
            byPlan(TreatingUnit.SURGE_DRUM, (front, x, z) -> drum(TreatingUnit.SURGE_DRUM, front, SURGE_SADDLES, x, z));
            for (var pump : TreatingUnit.LEAN_PUMPS) byPlan(pump.tag(), (front, x, z) -> plunger(pump.tag(), front, pump.set(), pump.discharge(), x, z));
            return;
        }
        // The rich solvent's side of the exchanger, its tubes, to the south, where the bundle is drawn.
        exchanger(TreatingUnit.EXCHANGER, Heading.SOUTH, 28, 0);
        drum(TreatingUnit.FLASH_DRUM, Heading.SOUTH, FLASH_SADDLES, 38, 0);
        cooler(TreatingUnit.LEAN_COOLER, Heading.SOUTH, 50, -4);
        drum(TreatingUnit.SURGE_DRUM, Heading.SOUTH, SURGE_SADDLES, 72, 0);
        int x = 86;
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            plunger(pump.tag(), Heading.NORTH, pump.set(), pump.discharge(), x, 0);
            x += PUMPS_APART;
        }
    }

    /**
     * The ends beside a rack: at the battery limit, north of it what the flash drum takes and gives, south of it the lean solvent; past the rack's far end the acid gas, whose taker a sulfur plant would be,
     * and the supplies of the reboiler and of the surge drum, which stand nearer there.
     */
    private Map<String, Lead> rackEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(TreatingUnit.RICH, atLimit(TreatingUnit.RICH, generator(), -7, true));
        out.put(TreatingUnit.SKIMMED_OIL, atLimit(TreatingUnit.SKIMMED_OIL, sink(), -10, false));
        out.put(TreatingUnit.FLASH_GAS, atLimit(TreatingUnit.FLASH_GAS, sink(), -13, false));
        out.put(TreatingUnit.FLASH_NITROGEN, atLimit(TreatingUnit.FLASH_NITROGEN, generator(), -16, false));
        // The pump farthest out nearest to the rack, which its line comes off.
        int across = 6;
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            out.put(pump.lean(), atLimit(pump.lean(), sink(), across, true));
            across += 3;
        }
        // Beside the rack's end, not before it, where the lines it carries come down.
        out.put(TreatingUnit.STEAM, atFarEnd(TreatingUnit.STEAM, generator(), -11));
        out.put(TreatingUnit.CONDENSATE, atFarEnd(TreatingUnit.CONDENSATE, sink(), -8));
        out.put(TreatingUnit.ACID_GAS, atFarEnd(TreatingUnit.ACID_GAS, sink(), -5));
        out.put(TreatingUnit.NITROGEN, atFarEnd(TreatingUnit.NITROGEN, generator(), 5));
        out.put(TreatingUnit.VENT, atFarEnd(TreatingUnit.VENT, sink(), 8));
        out.put(TreatingUnit.WATER_MAKEUP, atFarEnd(TreatingUnit.WATER_MAKEUP, generator(), 11));
        out.put(TreatingUnit.SOLUTION_MAKEUP, atFarEnd(TreatingUnit.SOLUTION_MAKEUP, generator(), 14));
        return out;
    }

    /** The ends in the row. */
    private Map<String, Lead> rowEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(TreatingUnit.STEAM, edge(TreatingUnit.STEAM, generator(), 12, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.CONDENSATE, edge(TreatingUnit.CONDENSATE, sink(), 20, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.RICH, openEdge(TreatingUnit.RICH, generator(), RICH_END, SOUTH, 4));
        out.put(TreatingUnit.WATER_MAKEUP, edge(TreatingUnit.WATER_MAKEUP, generator(), 62, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.SOLUTION_MAKEUP, edge(TreatingUnit.SOLUTION_MAKEUP, generator(), 66, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.NITROGEN, edge(TreatingUnit.NITROGEN, generator(), 76, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.VENT, edge(TreatingUnit.VENT, sink(), 80, 0, -27, SOUTH, 4));
        out.put(TreatingUnit.SKIMMED_OIL, edge(TreatingUnit.SKIMMED_OIL, sink(), 38, 0, 40, NORTH, 4));
        out.put(TreatingUnit.FLASH_GAS, edge(TreatingUnit.FLASH_GAS, sink(), 43, 0, 40, NORTH, 4));
        out.put(TreatingUnit.FLASH_NITROGEN, edge(TreatingUnit.FLASH_NITROGEN, generator(), 48, 0, 40, NORTH, 4));
        for (int i = 0; i < TreatingUnit.LEAN_PUMPS.size(); i++) out.put(TreatingUnit.LEAN_PUMPS.get(i).lean(), openEdge(TreatingUnit.LEAN_PUMPS.get(i).lean(), sink(), LEAN_END.east(PUMPS_APART * i), SOUTH, 4));
        return out;
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var at = racked() ? rackEnds() : rowEnds();
        var feed = open(tools.feedLine, CrudeUnitPlant.out(plant.column, Role.FEED, 0));
        var kettle = Objects.requireNonNull(tools.kettle);
        var bottoms = open(Objects.requireNonNull(tools.kettleLine), CrudeUnitPlant.out(kettle, Role.LIQUID_OUTLET, 0));

        var acidGas = racked() ? open(Objects.requireNonNull(tools.offgasLine), CrudeUnitPlant.out(plant.drum, Role.VAPOUR_OUTLET, 0)) : null;

        var steamIn = lead(kettle, Role.TUBE_INLET);
        var steamOut = lead(kettle, Role.TUBE_OUTLET);
        var richIn = lead(TreatingUnit.EXCHANGER, Role.TUBE_INLET, front(TreatingUnit.EXCHANGER));
        var richHot = lead(TreatingUnit.EXCHANGER, Role.TUBE_OUTLET);
        var leanIn = lead(TreatingUnit.EXCHANGER, Role.SHELL_INLET);
        var leanOut = lead(TreatingUnit.EXCHANGER, Role.SHELL_OUTLET, outward());
        var flashIn = lead(TreatingUnit.FLASH_DRUM, Role.SIDE);
        var flashGas = lead(TreatingUnit.FLASH_DRUM, Role.VAPOUR_OUTLET);
        var flashOil = lead(TreatingUnit.FLASH_DRUM, Role.LIQUID_OUTLET, front(TreatingUnit.FLASH_DRUM));
        // To the exchanger, which stands beyond the drum by the rack and before it in the row.
        var flashed = lead(TreatingUnit.FLASH_DRUM, Role.BOOT_DRAIN, racked() ? outward() : WEST);
        var coolerIn = lead(TreatingUnit.LEAN_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(TreatingUnit.LEAN_COOLER, Role.PROCESS_OUTLET, front(TreatingUnit.LEAN_COOLER).getOpposite());
        var surgeIn = lead(TreatingUnit.SURGE_DRUM, Role.SIDE);
        var surgeGas = lead(TreatingUnit.SURGE_DRUM, Role.VAPOUR_OUTLET);
        var surgeOut = lead(TreatingUnit.SURGE_DRUM, Role.LIQUID_OUTLET, front(TreatingUnit.SURGE_DRUM));
        var suctions = new ArrayList<Lead>();
        var discharges = new ArrayList<Lead>();
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            suctions.add(lead(pump.tag(), Role.SUCTION));
            discharges.add(lead(pump.tag(), Role.DISCHARGE));
        }

        line(TreatingUnit.STEAM, at.get(TreatingUnit.STEAM), steamIn, sized.bore(TreatingUnit.STEAM), GASES);
        line(TreatingUnit.CONDENSATE, steamOut, at.get(TreatingUnit.CONDENSATE), TreatingUnit.CONDENSATE_BORE, LIQUIDS);
        if (acidGas != null) line(TreatingUnit.ACID_GAS, acidGas, at.get(TreatingUnit.ACID_GAS), sized.bore(TreatingUnit.ACID_GAS), GASES);

        line(TreatingUnit.RICH, at.get(TreatingUnit.RICH), flashIn, sized.bore(TreatingUnit.RICH));
        line(TreatingUnit.FLASH_GAS, flashGas, at.get(TreatingUnit.FLASH_GAS), sized.bore(TreatingUnit.FLASH_GAS));
        tee(TreatingUnit.FLASH_NITROGEN, at.get(TreatingUnit.FLASH_NITROGEN), TreatingUnit.FLASH_GAS, true, TreatingUnit.NITROGEN_BORE);
        line(TreatingUnit.SKIMMED_OIL, flashOil, at.get(TreatingUnit.SKIMMED_OIL), TreatingUnit.SKIM_BORE);
        line("rich 1", flashed, richIn, sized.bore("rich 1"));
        line(TreatingUnit.COLUMN_FEED, richHot, feed, sized.bore(TreatingUnit.COLUMN_FEED), LIQUIDS);

        line("lean 1", bottoms, leanIn, sized.bore("lean 1"), LIQUIDS);
        line("lean 2", leanOut, coolerIn, sized.bore("lean 2"), LIQUIDS);
        // The make-ups join ahead of the drum: what is read near the line's end is what the pumps will send.
        line("lean 4", coolerOut, surgeIn, sized.bore("lean 4"));
        tee(TreatingUnit.WATER_MAKEUP, at.get(TreatingUnit.WATER_MAKEUP), "lean 4", true, sized.bore(TreatingUnit.WATER_MAKEUP), LIQUIDS);
        tee(TreatingUnit.SOLUTION_MAKEUP, at.get(TreatingUnit.SOLUTION_MAKEUP), "lean 4", true, TreatingUnit.SOLUTION_BORE, LIQUIDS);
        line(TreatingUnit.VENT, surgeGas, at.get(TreatingUnit.VENT), TreatingUnit.NITROGEN_BORE, GASES);
        tee(TreatingUnit.NITROGEN, at.get(TreatingUnit.NITROGEN), TreatingUnit.VENT, true, TreatingUnit.NITROGEN_BORE, GASES);

        // One line out of the drum to the largest pump, at the bore its suction takes; the other two draw from it.
        var pumps = TreatingUnit.LEAN_PUMPS;
        int largest = 0;
        for (int i = 1; i < pumps.size(); i++) if (pumps.get(i).flow() > pumps.get(largest).flow()) largest = i;
        line(TreatingUnit.LEAN, surgeOut, suctions.get(largest), sized.bore(pumps.get(largest).suction()));
        for (int i = 0; i < pumps.size(); i++) {
            var pump = pumps.get(i);
            if (i != largest) suction(pump.suction(), TreatingUnit.LEAN, suctions.get(i), false, sized.bore(pump.suction()));
            line(pump.lean(), discharges.get(i), at.get(pump.lean()), sized.bore(pump.lean()), LIQUIDS);
        }

        // Joined, the absorbers' own valves let the rich solvent down and take the lean one.
        if (!joined) valve(TreatingUnit.RICH, TreatingUnit.RICH, true, Duty.FLOW, richFlow());
        valve(TreatingUnit.CONDENSATE, TreatingUnit.CONDENSATE, false, Duty.FLOW, TreatingUnit.STEAM_MOST);
        valve(TreatingUnit.FLASH_GAS, TreatingUnit.FLASH_GAS, false, Duty.PRESSURE, TreatingUnit.FLASH_PRESSURE);
        valve(TreatingUnit.SKIMMED_OIL, TreatingUnit.SKIMMED_OIL, true, Duty.SHUTOFF, 0);
        valve(TreatingUnit.VENT, TreatingUnit.VENT, false, Duty.PRESSURE, TreatingUnit.VENT_PRESSURE);
        valve(TreatingUnit.WATER_MAKEUP, TreatingUnit.WATER_MAKEUP, true, Duty.FLOW, 0);
        valve(TreatingUnit.SOLUTION_MAKEUP, TreatingUnit.SOLUTION_MAKEUP, true, Duty.LEVEL, 0);
        // A plunger pump gives what its speed displaces: the absorber's valve takes its set of it, and the spillback the rest, at the pressure its valve holds.
        for (var pump : pumps) {
            if (joined) gauge(pump.lean());
            else valve(pump.lean(), pump.lean(), false, Duty.FLOW, pump.flow());
            if (!racked()) spillback(pump.spillback(), pump.lean(), "lean 4", sized.bore(pump.lean()), pump.discharge());
        }
        if (racked()) {
            // The largest pump's goes back to the drum, and the others' join it: one line on the rack, and one tee ahead of the drum.
            var back = pumps.get(largest);
            spillback(back.spillback(), back.lean(), "lean 4", sized.bore(back.lean()), back.discharge());
            for (var pump : pumps) if (pump != back) spillback(pump.spillback(), pump.lean(), back.spillback(), sized.bore(pump.lean()), pump.discharge());
        }

        var desk = desk(TreatingUnit.FLASH_DRUM, 34, 26);
        feedLevel(TreatingUnit.FLASH_DRUM, TreatingUnit.FLASH_LEVEL, desk.getX(), desk.getZ());
        desk = desk(TreatingUnit.FLASH_DRUM, 46, 26);
        skim(TreatingUnit.FLASH_DRUM, TreatingUnit.SKIMMED_OIL, desk.getX(), desk.getZ());
        fill(TreatingUnit.SURGE_DRUM, TreatingUnit.SOLUTION_MAKEUP, TreatingUnit.SURGE_LEVEL);
        desk = desk(TreatingUnit.LEAN_COOLER, 66, 26);
        strength(TreatingUnit.WATER_MAKEUP, "lean 4", TreatingUnit.AMINE, TreatingUnit.AMINE_SHARE, TreatingUnit.WATER_MOST, desk.getX(), desk.getZ());
        for (int i = 0; i < pumps.size(); i++) {
            desk = desk(pumps.get(i).tag(), 84 + PUMPS_APART * i, 26);
            lowLevel(pumps.get(i).tag(), TreatingUnit.SURGE_DRUM, desk.getX(), desk.getZ());
        }
    }

    private static Flowsheet.Feed richFeed() {
        return TreatingUnitSheets.rich(MaterialRuntime.active());
    }

    /** What the stand-in sends, kg/s. */
    static double richFlow() {
        var catalog = MaterialRuntime.active();
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
        var mass = model.molecularWeights();
        double sum = 0;
        for (var e : richFeed().amounts().entrySet()) sum += e.getValue() * mass[model.components().indexOf(e.getKey())];
        return RICH_SHARE * sum;
    }

    @Override
    String columnTag() {
        return TreatingUnit.REGENERATOR;
    }

    @Override
    UnitSheet sheet() {
        return UnitSheet.treating();
    }

    @Override
    protected void settings() {
        boundaries();
        cools(TreatingUnit.LEAN_COOLER, TreatingUnit.LEAN_TEMPERATURE);
    }

    @Override
    protected Map<String, Double> oils() {
        return Map.of();
    }

    @Override
    protected double charge() {
        return TreatingUnit.SOLVENT_FLOW;
    }

    @Override
    protected List<String> products() {
        var out = new ArrayList<>(List.of(TreatingUnit.FLASH_GAS, TreatingUnit.ACID_GAS, TreatingUnit.CONDENSATE));
        for (var pump : TreatingUnit.LEAN_PUMPS) out.add(pump.lean());
        return out;
    }

    /** The share of the design's acid gas that counts as made: what the loops' sulfur gives goes with their crude and their beds. */
    private static final double ACID = .5;

    /**
     * What treats is a flow: each absorber's solvent and the rich solvent at their full rates, and the acid gas out of the regenerator. The first filling of a lean line once stood for its solvent through three
     * runs in which none came.
     */
    @Override
    public Map<String, java.util.function.BooleanSupplier> marks() {
        var out = super.marks();
        for (var pump : TreatingUnit.LEAN_PUMPS) out.put(pump.lean(), () -> crossing(pump.lean()) >= FULL * asked(pump));
        out.put(TreatingUnit.RICH, () -> crossing(TreatingUnit.RICH) >= FULL * TreatingUnit.LEAN_PUMPS.stream().mapToDouble(this::asked).sum());
        out.put(TreatingUnit.ACID_GAS, () -> crossing(TreatingUnit.ACID_GAS) >= ACID * TreatingUnit.SIZED.fresh().get(TreatingUnit.ACID_GAS).mass());
        return out;
    }

    /** The supplies, open, and the products' voids. */
    private void boundaries() {
        var catalog = MaterialRuntime.active();
        double[] nitrogen = tools.only(catalog, "Nitrogen"), water = tools.only(catalog, "Water"), solution = fractions(TreatingUnitSheets.solution());
        supply(TreatingUnit.STEAM, new FluidDeviceSpec(1, TreatingUnit.STEAM_TEMPERATURE, TreatingUnit.STEAM_PRESSURE, water), sized.bore(TreatingUnit.STEAM), true);
        supply(TreatingUnit.WATER_MAKEUP, new FluidDeviceSpec(1, HydroUnit.SUPPLY_TEMPERATURE, TreatingUnit.SUPPLY_PRESSURE, water), sized.bore(TreatingUnit.WATER_MAKEUP), true);
        supply(TreatingUnit.SOLUTION_MAKEUP, new FluidDeviceSpec(1, HydroUnit.SUPPLY_TEMPERATURE, TreatingUnit.SUPPLY_PRESSURE, solution), TreatingUnit.SOLUTION_BORE, true);
        supply(TreatingUnit.NITROGEN, new FluidDeviceSpec(1, 298.15, TreatingUnit.SURGE_PRESSURE, nitrogen), TreatingUnit.NITROGEN_BORE, true);
        supply(TreatingUnit.FLASH_NITROGEN, new FluidDeviceSpec(1, 298.15, TreatingUnit.FLASH_BLANKET, nitrogen), TreatingUnit.NITROGEN_BORE, true);
        sink(TreatingUnit.FLASH_GAS, sized.bore(TreatingUnit.FLASH_GAS), MAIN, nitrogen);
        sink(TreatingUnit.SKIMMED_OIL, TreatingUnit.SKIM_BORE, TANK, water);
        sink(TreatingUnit.CONDENSATE, TreatingUnit.CONDENSATE_BORE, CONDENSATE_HEADER, water);
        sink(TreatingUnit.VENT, TreatingUnit.NITROGEN_BORE, CrudeUnitPlant.ATMOSPHERE, nitrogen);
        sink(TreatingUnit.ACID_GAS, sized.bore(TreatingUnit.ACID_GAS), CrudeUnitPlant.ATMOSPHERE, nitrogen);
        if (joined) return;
        var rich = richFeed();
        supply(TreatingUnit.RICH, new FluidDeviceSpec(1, rich.temperature(), RICH_SUPPLY, fractions(rich.amounts())), sized.bore(TreatingUnit.RICH), true);
        for (var pump : TreatingUnit.LEAN_PUMPS) sink(pump.lean(), sized.bore(pump.lean()), pump.discharge() - ABSORBER_UNDER, solution);
    }

    /** {@code amounts} by component as shares on the network's axis. */
    private static double[] fractions(Map<String, Double> amounts) {
        var catalog = MaterialRuntime.active();
        var axis = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog)).components();
        double[] out = new double[axis.size()];
        double total = amounts.values().stream().mapToDouble(Double::doubleValue).sum();
        amounts.forEach((id, n) -> out[axis.indexOf(id)] = n / total);
        return out;
    }

    // ---- the readings ------------------------------------------------------------------------------------------------------

    /** The acid gas per amine of the solution in drum {@code tag}, mol/mol; NaN while it holds none. */
    public double loading(String tag) {
        var state = state(tag);
        return state == null ? Double.NaN : loading(state.phaseMoles()[1]);
    }

    /** The same of what the regenerator last gave its kettle's line; NaN while it stands. */
    public double regenerated() {
        var unit = plant.world.column(plant.position(plant.column.origin()));
        if (unit == null) return Double.NaN;
        for (var s : unit.stations()) if (s.port().name().equals("BOTTOMS")) return loading(s.account().moles());
        return Double.NaN;
    }

    private double loading(double[] moles) {
        var axis = plant.world.model().components();
        double amine = AMINES.stream().mapToDouble(id -> moles[axis.indexOf(id)]).sum();
        return amine > 1e-9 ? WaterTrays.on(axis).loading(moles) : Double.NaN;
    }

    /** The amine's share of the solution in D-602, by mass. */
    public double strength() {
        var state = state(TreatingUnit.SURGE_DRUM);
        if (state == null) return Double.NaN;
        var model = plant.world.model();
        var water = state.phaseMoles()[1];
        double all = 0, amine = 0;
        for (int c = 0; c < water.length; c++) all += water[c] * model.molecularWeights()[c];
        int free = model.components().indexOf(TreatingUnit.AMINE);
        for (String id : AMINES) amine += water[model.components().indexOf(id)] * model.molecularWeights()[free];
        return all > 0 ? amine / all : Double.NaN;
    }

    /** What the unit took in less what it gave since its first tick: its mass, kg, its amine and its sulfide, mol, each free and bound. */
    public Map<String, Double> imbalance() {
        var streams = new ArrayList<>(IN);
        streams.addAll(OUT);
        for (var pump : TreatingUnit.LEAN_PUMPS) streams.add(pump.lean());
        var out = new LinkedHashMap<String, Double>();
        out.put("mass", streams.stream().mapToDouble(this::booked).sum());
        out.put("amine", streams.stream().mapToDouble(s -> AMINES.stream().mapToDouble(id -> bookedMoles(s, id)).sum()).sum());
        out.put("sulfide", streams.stream().mapToDouble(s -> SULFIDES.stream().mapToDouble(id -> bookedMoles(s, id)).sum()).sum());
        return out;
    }

    /** What the unit holds in its drums and its column's accounts, as {@link #imbalance} counts it, and the compounds its lines' buffers took from what passed them ({@link #relaxedMoles}): a buffer is no inventory. */
    public Map<String, Double> held() {
        var out = new LinkedHashMap<String, Double>();
        double drums = 0;
        for (var tag : DRUMS) drums += state(tag) == null ? 0 : state(tag).mass();
        out.put("mass", drums + columnHeld());
        out.put("amine", AMINES.stream().mapToDouble(id -> heldMoles(DRUMS, id) + relaxedMoles(id)).sum());
        out.put("sulfide", SULFIDES.stream().mapToDouble(id -> heldMoles(DRUMS, id) + relaxedMoles(id)).sum());
        return out;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        var out = new StringBuilder(String.format(Locale.ROOT, "D-601 %.2f bar level %.1f solvent %.1f; T-601 %s %s%s feed %.1f C; lean loading %.4f, %.1f C at the kettle, %.1f C to D-602", pressure(TreatingUnit.FLASH_DRUM) / 1e5,
                levelPercent(TreatingUnit.FLASH_DRUM, false), levelPercent(TreatingUnit.FLASH_DRUM, true), view == null ? "stands" : view.phase(),
                view == null ? "" : view.conditions().stream().map(c -> c.condition().name()).toList(), view == null || !view.refused() ? "" : " REFUSED", temperature(TreatingUnit.COLUMN_FEED) - 273.15, regenerated(),
                temperature("lean 1") - 273.15, temperature("lean 4") - 273.15));
        out.append(String.format(Locale.ROOT, "; D-602 %.2f bar level %.1f loading %.4f strength %.4f", pressure(TreatingUnit.SURGE_DRUM) / 1e5, levelPercent(TreatingUnit.SURGE_DRUM, false), loading(TreatingUnit.SURGE_DRUM), strength()));
        for (var pump : TreatingUnit.LEAN_PUMPS)
            out.append(String.format(Locale.ROOT, "; %s %s rise %.1f bar back %.3f kg/s, %.1f C at the absorber", pump.tag(), duty(pump.tag()), rise(pump.tag()) / 1e5, through(pump.spillback()), temperature(pump.lean()) - 273.15));
        out.append(String.format(Locale.ROOT, "; rich loading %.4f, reboiler %.2f MW", loading(TreatingUnit.FLASH_DRUM), view == null ? Double.NaN
                : view.duties().stream().filter(d -> d.kind() == com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.REBOILER).mapToDouble(com.wormzjl.icheme.science.plant.column.OperationView.Duty::booked).sum() / 1e6));
        out.append(String.format(Locale.ROOT, "; D-602 at %.2f C", state(TreatingUnit.SURGE_DRUM) == null ? Double.NaN : state(TreatingUnit.SURGE_DRUM).temperature() - 273.15));
        out.append("; kg/s");
        for (var stream : IN) out.append(String.format(Locale.ROOT, " %s %.3f", stream, crossing(stream)));
        for (var stream : OUT) out.append(String.format(Locale.ROOT, " %s %.3f", stream, crossing(stream)));
        for (var pump : TreatingUnit.LEAN_PUMPS) out.append(String.format(Locale.ROOT, " %s %.3f", pump.lean(), crossing(pump.lean())));
        return out.toString();
    }

    /** The most loading a lean solvent may have; how far its strength, D-601's pressure, a lean flow and a pump's discharge may lie from their sets, and what a pump gives by mass, which goes
     * with the solvent's density. */
    static final double LEAN_LIMIT = .006, STRENGTH_BAND = .01, PRESSURE_BAND = .05, FLOW_BAND = .002, DISCHARGE_BAND = .02, DENSITY_BAND = .02;

    /** What each lean line's valve is set to, kg/s, by its pump's tag: its pump's design until {@link #solvent} sets another. */
    private final Map<String, Double> asked = new LinkedHashMap<>();

    private double asked(TreatingUnit.LeanPump pump) {
        return asked.getOrDefault(pump.tag(), pump.flow());
    }

    /** The absorber behind {@code pump} to take {@code share} of its design solvent, as a player sets it on that valve's page; the stand-in sends back what the three then take. */
    public void solvent(TreatingUnit.LeanPump pump, double share) {
        asked.put(pump.tag(), share * pump.flow());
        flow(pump.lean(), share * pump.flow());
        flow(TreatingUnit.RICH, richFlow() * TreatingUnit.LEAN_PUMPS.stream().mapToDouble(this::asked).sum() / TreatingUnit.SOLVENT_FLOW);
    }

    /** What the lean pumps give and hold, each against its set: the flow to its absorber, the discharge, the rest through its spillback. */
    public List<String> pumpMisses() {
        var out = new ArrayList<String>();
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            double lean = crossing(pump.lean()), back = through(pump.spillback()), discharge = pressure(TreatingUnit.SURGE_DRUM) + rise(pump.tag());
            if (!(Math.abs(lean / asked(pump) - 1) <= (joined ? SOLVENT_BAND : FLOW_BAND))) out.add(pump.lean() + " " + lean + " kg/s for " + asked(pump));
            if (!(Math.abs(discharge / pump.discharge() - 1) <= DISCHARGE_BAND)) out.add(pump.tag() + "'s discharge " + discharge / 1e5 + " bar for " + pump.discharge() / 1e5);
            double given = pump.set() * TreatingUnit.SOLVENT_DENSITY;
            if (!(Math.abs((lean + back) / given - 1) <= DENSITY_BAND)) out.add(pump.tag() + " gives " + (lean + back) + " kg/s for " + given);
        }
        return out;
    }

    /** What a report finds away from the unit's sets, its balances aside. */
    public List<String> misses() {
        var out = new ArrayList<>(offLevels());
        double p = pressure(TreatingUnit.FLASH_DRUM) / TreatingUnit.FLASH_PRESSURE;
        if (!(Math.abs(p - 1) <= PRESSURE_BAND)) out.add("D-601 at " + p + " of its pressure");
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        if (view == null || view.phase() != com.wormzjl.icheme.science.plant.column.OperationView.Phase.RUNNING || view.refused()) out.add("T-601 " + (view == null ? "stands" : view.phase()));
        if (!(regenerated() <= LEAN_LIMIT)) out.add("the regenerator gives a loading of " + regenerated());
        if (!(loading(TreatingUnit.SURGE_DRUM) <= LEAN_LIMIT)) out.add("D-602 at a loading of " + loading(TreatingUnit.SURGE_DRUM));
        if (!(Math.abs(strength() - TreatingUnit.AMINE_SHARE) <= STRENGTH_BAND)) out.add("D-602 at a strength of " + strength());
        out.addAll(pumpMisses());
        return out;
    }
}

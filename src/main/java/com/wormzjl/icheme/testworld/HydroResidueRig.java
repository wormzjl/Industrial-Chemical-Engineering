package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static com.wormzjl.icheme.testworld.HydroResidueUnit.*;
import static net.minecraft.core.Direction.*;

/**
 * U-400, the residue hydrotreater, as a plant (batch 2026-12-23-test-world-hydroprocessing, P5): {@link HydroResidueUnit#SIZED}'s
 * equipment laid west to east in the order the oil passes it, north up, the spawn on the north. From the west: the feed pump P-401, the
 * heater H-401 with the reactors R-401 and R-402 south of it, the make-up's compression south of those, the exchangers E-402 and E-401,
 * the separator D-401, the gas cooler A-401, the separator D-402 with the absorber T-401 beside it and the recycle compressor K-401 to
 * its south, the let-down drums D-403 and D-404, the surge drum D-405 with the pump P-402, the heater H-402; east of them the columns
 * T-402 and T-403, each a section with its own condenser, receiver and reflux pump.
 *
 * <p>The oil goes through R-401, whose beds take its metals, then R-402, whose beds take its sulfur; cold gas comes in between them. The effluent runs in the exchangers' shells on their north side,
 * round the hydrogen's first, which is the hotter, then part of it round E-401 through its bypass; the residue and the hydrogen enter their tubes from the south, where the bundles are drawn. D-401 parts the effluent hot. Its gas takes the wash water, is
 * cooled into D-402, leaves its hydrogen
 * sulfide to the solvent in T-401, gives the purge to U-800, goes to K-401 and back west, takes the make-up, then gives both reactors' quench and the gas between them.
 * Each separator's oil is let down into a drum of its own, D-403 and D-404; both oils and D-403's gas go to T-402, where steam strips the hydrogen sulfide and the naphtha out. T-402's oil gathers in
 * D-405, which stands at the column's pressure and gives P-402 its head; P-402 sends it through H-402 into T-403, which makes the distillate and the fuel oil. Each column's receiver parts its water into
 * the sour water's line to U-700; P-404 brings the wash water from U-700's header to the loop's pressure.
 */
public final class HydroResidueRig extends HydroUnitRig {
    /** The box: the make-up's compression stands west of the feed. */
    public static final BlockPos BELOW = new BlockPos(-20 - width(TRAIN), 0, -34), ABOVE = new BlockPos(212, 44, 43);
    /**
     * The recycle compressor's motor, kW, and its base speed, rpm. The frame takes 0.0319 m³ a turn, so its set flow, 0.219 m³/s, needs 411 rpm; at the sheet's rise it takes 433 kW there, 10,040 N·m.
     * A motor gives its full torque up to its base speed: 560 kW based at 410 rpm is 13,040 N·m.
     */
    static final double COMPRESSOR_KILOWATTS = 560, COMPRESSOR_SPEED = 410;
    /** The drums' levels, percent of their height, two or three minutes of the oil: the drums stand in series, and each fills to its set before the next gets any. The water's in a boot, percent of its depth. */
    public static final double LEVEL = 25, BOOT_LEVEL = 50;
    /**
     * The sets of D-402 and D-404, percent of their height. Both are sized by their gas. D-402 gets 1.66 l/s of oil: at 10 % it took 3.14 m³ and
     * 9,500 ticks at factor 4 to come to its set, at 2.5 % 0.39 m³ and 1,200 (measured, computed).
     */
    private static final double COLD_LEVEL = 2.5, SMALL_LEVEL = 10;
    /** Where D-402's safety valve opens, Pa. */
    private static final double RELIEF_PRESSURE = relief(COLD_PRESSURE);
    /** The solvent's two ends on the south edge, from the base. */
    static final BlockPos LEAN_END = new BlockPos(117, 0, 40), RICH_END = new BlockPos(121, 0, 40);
    /** Its hydrogen's two, the make-up from U-800's header and the purge to its feed. */
    static final BlockPos MAKEUP_END = trainEnd(BELOW.getX(), 40), PURGE_END = new BlockPos(101, 0, 40);
    /** Its waters' three, the wash water from U-700's header and the two sour waters to its drum. */
    static final BlockPos WASH_END = new BlockPos(97, 0, 40), SOUR_END = new BlockPos(113, 0, 40), OVERHEAD_WATER_END = new BlockPos(157, 0, 40);
    /** The heaters' fuel gas lines, and H-402's shutoff valve. */
    static final String FUEL = "FUEL GAS", COLUMN_FUEL = "COLUMN FUEL GAS", FUEL_SHUTOFF = "XV-402";
    /** The columns' steam, each its own supply beside its column. */
    static final String STRIPPER_STEAM_LINE = "STRIPPER STEAM", FRACTIONATOR_STEAM_LINE = "COLUMN STEAM";
    /** The products by their lines' names, and the unit's other outlets. */
    private static final List<String> OUTLETS = List.of(RELIEF, LoopAbsorber.PURGE, SOUR_WATER, FLASH_GAS, FUEL_OIL, OFF_GAS, NAPHTHA, OVERHEAD_WATER, DISTILLATE, FRACTIONATOR_WATER,
            FRACTIONATOR_GAS);
    /** Every drum, for the unit's inventory. */
    public static final List<String> DRUM_TAGS = List.of(HOT_SEPARATOR, COLD_SEPARATOR, HOT_FLASH, COLD_FLASH, SURGE_DRUM);

    /** Whether the catalyst is 1,000 h old, with the inlet and the make-up it needs. */
    public final boolean aged;
    private final List<CatalystState> catalyst;

    private HydroResidueRig(PlantBuilder plant, List<CatalystState> catalyst) {
        super(plant, new CrudeUnitPlant.Rig(plant), SIZED);
        this.catalyst = catalyst;
        aged = !catalyst.isEmpty();
    }

    /** The unit at {@code base}, on fresh catalyst, or each zone's in its state of {@code aged}, 1,000 h old, R-401's then R-402's, where it is not empty; nothing is placed yet. */
    public static HydroResidueRig of(ServerLevel level, BlockPos base, List<CatalystState> aged) {
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        plant.services = Service::residue;
        return new HydroResidueRig(plant, List.copyOf(aged));
    }

    /** The unit beside its rack, west of the main rack, its battery limit on the rack's centre line at {@code limit}, its catalyst as {@link #of} takes it; nothing is placed yet. */
    public static HydroResidueRig racked(ServerLevel level, BlockPos limit, List<CatalystState> aged) {
        var side = RefineryPlot.Side.WEST;
        var plan = UnitPlans.residue(UnitPlans.feet(SIZED), RefineryPlot.NARROWEST);
        var plant = racked(level, plan, side, limit, null);
        plant.services = Service::residue;
        var rig = new HydroResidueRig(plant, List.copyOf(aged));
        rig.stands(plan, side, null);
        return rig;
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        rack();
        units();
        columnsPlaced();
        lines();
        controlled();
        columnsFinished();
        install();
        powered(HEATER, GAS_COOLER, COLUMN_HEATER);
        powered(TRAIN.coolers().toArray(String[]::new));
        holds(CHARGE_PUMP, FEED_VOLUME);
        holds(COMPRESSOR, RECYCLE_VOLUME);
        holds(OIL_PUMP, OIL_VOLUME);
    }

    /** The drums' saddles, m, over the lines out of their boots, and the standing flash's skirt; the two columns', over D-405's inlet and over the fuel oil's way to the rack. */
    private static final int SADDLES = 4, SKIRTS = 3, COLUMN_SKIRTS = 10;
    /** The columns' bases in the row. */
    private static final BlockPos STRIPPER_BASE = new BlockPos(152, 0, 0), FRACTIONATOR_BASE = new BlockPos(196, 0, 0);

    /** T-402 and T-403, each with its condenser, receiver and reflux pump, laid from a base of its own; their feeds, bottoms and T-402's gas and water end open for the unit's lines. */
    private void columnsPlaced() {
        var catalog = MaterialRuntime.active();
        section(STRIPPER, racked() ? placeOf(STRIPPER) : STRIPPER_BASE, HydroResidueUnit.stripper(catalog, sized));
        section(FRACTIONATOR, racked() ? placeOf(FRACTIONATOR) : FRACTIONATOR_BASE, HydroResidueUnit.fractionator(catalog, sized));
        for (var column : sections) {
            var rig = column.tools();
            rig.skirt = COLUMN_SKIRTS;
            rig.openBottoms = true;
            rig.openOffgas = rig.openWater = column.tag().equals(STRIPPER);
            rig.layout(true, true);
        }
    }

    private void section(String tag, BlockPos at, CrudeUnitPlant.Options options) {
        var beside = plant.beside(at, Service::residueColumn);
        sections.add(new Section(tag, beside, new CrudeUnitPlant.Rig(beside, options)));
    }

    /** The columns' own lines at their bores, and the ends their rigs set: the steam, and what goes to a tank beside its column. */
    private void columnsFinished() {
        for (var column : sections) column.tools().finish();
        var stripper = sections.getFirst().tools();
        var fractionator = sections.getLast().tools();
        ends.put(STRIPPER_STEAM_LINE, stripper.steam);
        ends.put(FRACTIONATOR_STEAM_LINE, fractionator.steam);
        ends.put(NAPHTHA, Objects.requireNonNull(stripper.ends.get("distillate")));
        ends.put(DISTILLATE, Objects.requireNonNull(fractionator.ends.get("distillate")));
        ends.put(FRACTIONATOR_WATER, Objects.requireNonNull(fractionator.ends.get("water")));
        ends.put(FRACTIONATOR_GAS, Objects.requireNonNull(fractionator.ends.get("offgas")));
    }

    /** The reactors' catalyst, fresh or aged, R-401's then R-402's. */
    private void loaded() {
        filled(REACTOR, HydroResidueUnit.reactor(), aged ? catalyst.subList(0, BEDS.size()) : List.of());
        filled(SECOND_REACTOR, secondReactor(), aged ? catalyst.subList(BEDS.size(), catalyst.size()) : List.of());
    }

    private void units() {
        if (racked()) {
            byPlan(CHARGE_PUMP, (front, x, z) -> pump(CHARGE_PUMP, front, x, z));
            byPlan(HEATER, (front, x, z) -> heater(HEATER, front, x, z));
            byPlan(REACTOR, (front, x, z) -> reactor(REACTOR, HydroResidueUnit.reactor(), front, x, z));
            byPlan(SECOND_REACTOR, (front, x, z) -> reactor(SECOND_REACTOR, secondReactor(), front, x, z));
            loaded();
            for (var tag : List.of(HYDROGEN_EXCHANGER, FEED_EXCHANGER)) byPlan(tag, (front, x, z) -> exchanger(tag, front, x, z));
            // An open line joins the two, so they are one gas space.
            charged(ABSORBER.takesFrom(), HOT_SEPARATOR, COLD_SEPARATOR);
            for (var tag : List.of(HOT_SEPARATOR, COLD_SEPARATOR, HOT_FLASH, SURGE_DRUM)) byPlan(tag, (front, x, z) -> drum(tag, front, SADDLES, x, z));
            byPlan(COLD_FLASH, (front, x, z) -> standing(COLD_FLASH, front, SKIRTS, x, z));
            byPlan(COLUMN_HEATER, (front, x, z) -> heater(COLUMN_HEATER, front, x, z));
            byPlan(GAS_COOLER, (front, x, z) -> cooler(GAS_COOLER, front, x, z));
            // Its four nozzles to the rack.
            var at = placeOf(ABSORBER.tag());
            absorber(ABSORBER, ABSORBER.design(MaterialRuntime.active(), streams, ABSORBER.pressure()), Heading.SOUTH, at.getX(), at.getZ());
            byPlan(COMPRESSOR, (front, x, z) -> compressor(COMPRESSOR, front, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, x, z));
            byPlan(OIL_PUMP, (front, x, z) -> pump(OIL_PUMP, front, x, z));
            byPlan(WASH_PUMP, (front, x, z) -> plunger(WASH_PUMP, front, WASH_KILOGRAMS / SourWaterUnit.WATER_DENSITY, HOT_PRESSURE, x, z));
            train(TRAIN, streams, 0);
            return;
        }
        pump(CHARGE_PUMP, Heading.NORTH, -8, 0);
        heater(HEATER, Heading.NORTH, 4, 0);
        reactor(REACTOR, HydroResidueUnit.reactor(), Heading.NORTH, 22, 0);
        reactor(SECOND_REACTOR, secondReactor(), Heading.NORTH, 40, 0);
        loaded();
        // The exchangers' channels to the south: the effluent runs in their shells on the north, what it heats on the south.
        exchanger(HYDROGEN_EXCHANGER, Heading.SOUTH, 57, 0);
        exchanger(FEED_EXCHANGER, Heading.SOUTH, 65, 0);
        // An open line joins the two, so they are one gas space.
        charged(ABSORBER.takesFrom(), HOT_SEPARATOR, COLD_SEPARATOR);
        drum(HOT_SEPARATOR, Heading.SOUTH, SADDLES, 74, 0);
        cooler(GAS_COOLER, Heading.NORTH, 83, -16);
        drum(COLD_SEPARATOR, Heading.SOUTH, SADDLES, 107, 0);
        absorber(ABSORBER, ABSORBER.design(MaterialRuntime.active(), streams, ABSORBER.pressure()), Heading.NORTH, 117, 20);
        compressor(COMPRESSOR, Heading.NORTH, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, 86, 21);
        drum(HOT_FLASH, Heading.SOUTH, SADDLES, 117, 0);
        standing(COLD_FLASH, Heading.NORTH, SKIRTS, 126, 0);
        drum(SURGE_DRUM, Heading.SOUTH, SADDLES, 168, 22);
        pump(OIL_PUMP, Heading.NORTH, 160, 24);
        heater(COLUMN_HEATER, Heading.NORTH, 178, 24);
        plunger(WASH_PUMP, Heading.NORTH, WASH_KILOGRAMS / SourWaterUnit.WATER_DENSITY, HOT_PRESSURE, 76, -31);
        train(TRAIN, streams, BELOW.getX());
    }

    /**
     * The ends beside a rack, all at the battery limit: north of it the solvent, which goes to T-401 in that row, and what the product section on that side gives and takes; south of it, where no piece stands near
     * the limit, the rest, the liquids nearer to the rack. The two sour waters stand side by side: the second ends on the first one's line between the units.
     */
    private Map<String, Lead> rackEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(LoopAbsorber.RICH, atLimit(LoopAbsorber.RICH, sink(), -7, true));
        out.put(LoopAbsorber.LEAN, atLimit(LoopAbsorber.LEAN, generator(), -10, true));
        out.put(FUEL_OIL, atLimit(FUEL_OIL, sink(), -13, false));
        out.put(OFF_GAS, atLimit(OFF_GAS, sink(), -16, false));
        out.put(COLUMN_FUEL, atLimit(COLUMN_FUEL, generator(), -19, false));
        out.put(WASH_WATER, atLimit(WASH_WATER, generator(), 6, true));
        out.put(SOUR_WATER, atLimit(SOUR_WATER, sink(), 9, true));
        out.put(OVERHEAD_WATER, atLimit(OVERHEAD_WATER, sink(), 12, true));
        out.put(FEED, atLimit(FEED, generator(), 15, false));
        out.put(MAKEUP, atLimit(MAKEUP, generator(), 18, true));
        out.put(LoopAbsorber.PURGE, atLimit(LoopAbsorber.PURGE, sink(), 21, true));
        out.put(FLASH_GAS, atLimit(FLASH_GAS, sink(), 24, false));
        out.put(RELIEF, atLimit(RELIEF, sink(), 27, false));
        out.put(FUEL, atLimit(FUEL, generator(), 30, false));
        return out;
    }

    /** The ends in the row. */
    private Map<String, Lead> rowEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(FEED, edge(FEED, generator(), -18, 0, 3, EAST, 4));
        out.put(FUEL, edge(FUEL, generator(), 10, 0, -14, SOUTH, 4));
        out.put(WASH_WATER, openEdge(WASH_WATER, generator(), WASH_END, NORTH, 4));
        out.put(COLUMN_FUEL, edge(COLUMN_FUEL, generator(), 186, 0, 40, NORTH, 4));
        out.put(MAKEUP, openEdge(MAKEUP, generator(), MAKEUP_END, NORTH, 4));
        out.put(LoopAbsorber.PURGE, openEdge(LoopAbsorber.PURGE, sink(), PURGE_END, NORTH, 4));
        out.put(RELIEF, edge(RELIEF, sink(), 109, 0, 40, NORTH, 4));
        out.put(SOUR_WATER, openEdge(SOUR_WATER, sink(), SOUR_END, NORTH, 4));
        out.put(LoopAbsorber.LEAN, openEdge(LoopAbsorber.LEAN, generator(), LEAN_END, NORTH, 4));
        out.put(LoopAbsorber.RICH, openEdge(LoopAbsorber.RICH, sink(), RICH_END, NORTH, 4));
        out.put(FLASH_GAS, edge(FLASH_GAS, sink(), 127, 0, 40, NORTH, 4));
        out.put(FUEL_OIL, edge(FUEL_OIL, sink(), 192, 0, 40, NORTH, 4));
        out.put(OFF_GAS, edge(OFF_GAS, sink(), 149, 0, 40, NORTH, 4));
        out.put(OVERHEAD_WATER, openEdge(OVERHEAD_WATER, sink(), OVERHEAD_WATER_END, NORTH, 4));
        return out;
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var at = racked() ? rackEnds() : rowEnds();

        var suction = lead(CHARGE_PUMP, Role.SUCTION);
        var discharge = lead(CHARGE_PUMP, Role.DISCHARGE);
        var convectionIn = lead(HEATER, Role.CONVECTION_INLET);
        var convectionOut = lead(HEATER, Role.CONVECTION_OUTLET);
        var radiantIn = lead(HEATER, Role.RADIANT_INLET);
        var radiantOut = lead(HEATER, Role.RADIANT_OUTLET);
        var burners = lead(HEATER, Role.FUEL);
        var charge = lead(REACTOR, Role.FEED);
        var hydrogen = lead(REACTOR, Role.HYDROGEN);
        var quench = lead(REACTOR, Role.QUENCH);
        var between = lead(REACTOR, Role.EFFLUENT);
        var secondCharge = lead(SECOND_REACTOR, Role.FEED);
        var secondHydrogen = lead(SECOND_REACTOR, Role.HYDROGEN);
        var secondQuench = lead(SECOND_REACTOR, Role.QUENCH);
        var effluent = lead(SECOND_REACTOR, Role.EFFLUENT);
        var feedIn = lead(FEED_EXCHANGER, Role.TUBE_INLET, front(FEED_EXCHANGER));
        var feedOut = lead(FEED_EXCHANGER, Role.TUBE_OUTLET);
        var feedShellIn = lead(FEED_EXCHANGER, Role.SHELL_INLET);
        var feedShellOut = lead(FEED_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var gasIn = lead(HYDROGEN_EXCHANGER, Role.TUBE_INLET, front(HYDROGEN_EXCHANGER));
        var gasOut = lead(HYDROGEN_EXCHANGER, Role.TUBE_OUTLET);
        var gasShellIn = lead(HYDROGEN_EXCHANGER, Role.SHELL_INLET);
        var gasShellOut = lead(HYDROGEN_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var hotIn = lead(HOT_SEPARATOR, Role.SIDE);
        var hotGas = lead(HOT_SEPARATOR, Role.VAPOUR_OUTLET, UP);
        var hotOil = lead(HOT_SEPARATOR, Role.LIQUID_OUTLET);
        var coolerIn = lead(GAS_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(GAS_COOLER, Role.PROCESS_OUTLET, front(GAS_COOLER).getOpposite());
        var coldIn = lead(COLD_SEPARATOR, Role.SIDE);
        var coldGas = lead(COLD_SEPARATOR, Role.VAPOUR_OUTLET);
        var coldOil = lead(COLD_SEPARATOR, Role.LIQUID_OUTLET, front(COLD_SEPARATOR));
        var coldBoot = lead(COLD_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var sourIn = valved(Role.FEED);
        var leanIn = valved(Role.REFLUX);
        var treatedOut = valved(Role.VAPOUR_OUTLET);
        var richOut = valved(Role.BOTTOMS);
        var gasSuction = lead(COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(COMPRESSOR, Role.DISCHARGE);
        var hotFlashIn = lead(HOT_FLASH, Role.SIDE);
        var hotFlashGas = lead(HOT_FLASH, Role.VAPOUR_OUTLET);
        var hotFlashOil = lead(HOT_FLASH, Role.LIQUID_OUTLET);
        var coldFlashIn = lead(COLD_FLASH, Role.SIDE);
        var coldFlashGas = lead(COLD_FLASH, Role.VAPOUR_OUTLET);
        var coldFlashOil = lead(COLD_FLASH, Role.LIQUID_OUTLET);
        var stripper = sections.getFirst();
        var fractionator = sections.getLast();
        var stripperFeed = open(stripper.tools().feedLine, CrudeUnitPlant.out(stripper.plant().column, Role.FEED, 0));
        var strippedOut = open(Objects.requireNonNull(stripper.tools().bottomsLine), CrudeUnitPlant.out(stripper.plant().column, Role.BOTTOMS, 0));
        var offGas = open(Objects.requireNonNull(stripper.tools().offgasLine), CrudeUnitPlant.out(stripper.plant().drum, Role.VAPOUR_OUTLET, 0));
        var overheadWater = open(Objects.requireNonNull(stripper.tools().waterLine), CrudeUnitPlant.out(stripper.plant().drum, Role.BOOT_DRAIN, 0));
        var fractionatorFeed = open(fractionator.tools().feedLine, CrudeUnitPlant.out(fractionator.plant().column, Role.FEED, 0));
        var fuelOil = open(Objects.requireNonNull(fractionator.tools().bottomsLine), CrudeUnitPlant.out(fractionator.plant().column, Role.BOTTOMS, 0));
        var surgeIn = lead(SURGE_DRUM, Role.SIDE);
        var surgeGas = lead(SURGE_DRUM, Role.VAPOUR_OUTLET);
        var surgeOil = lead(SURGE_DRUM, Role.LIQUID_OUTLET);
        var oilIn = lead(OIL_PUMP, Role.SUCTION);
        var oilOut = lead(OIL_PUMP, Role.DISCHARGE);
        var firedIn = lead(COLUMN_HEATER, Role.CONVECTION_INLET);
        var firedOver = lead(COLUMN_HEATER, Role.CONVECTION_OUTLET);
        var firedRadiant = lead(COLUMN_HEATER, Role.RADIANT_INLET);
        var firedOut = lead(COLUMN_HEATER, Role.RADIANT_OUTLET);
        var firedFuel = lead(COLUMN_HEATER, Role.FUEL);
        var washIn = lead(WASH_PUMP, Role.SUCTION);
        var washOut = lead(WASH_PUMP, Role.DISCHARGE);
        trainLeads();

        line("crossover", convectionOut, radiantIn, sized.bore("feed 2"));
        line(CHARGE, radiantOut, charge, sized.bore(CHARGE));
        line(BETWEEN, between, secondCharge, sized.bore(BETWEEN));
        line(EFFLUENT, effluent, gasShellIn, sized.bore(EFFLUENT));
        line("effluent 2", gasShellOut, feedShellIn, sized.bore("effluent 2"));
        line("effluent 5", feedShellOut, hotIn, sized.bore("effluent 5"));
        bypass(BYPASS, "effluent 2", "effluent 5", BYPASS_BORE, BYPASS_OWN);
        line(FEED, at.get(FEED), suction, sized.bore(FEED), LIQUIDS);
        line("feed 1", discharge, feedIn, sized.bore("feed 1"));
        line("feed 2", feedOut, convectionIn, sized.bore("feed 2"));
        line(FUEL, at.get(FUEL), burners, Objects.requireNonNull(sized.fires().get(HEATER)).fuelBore(), GASES);

        // A line that gives or takes a stream is laid at the wider part's bore from end to end.
        line("hot gas 1", hotGas, coolerIn, sized.bore("hot gas 1"));
        line("hot gas 3", coolerOut, coldIn, sized.bore("hot gas 3"));
        washed(WASHED, WASH_PUMP, washOut, "hot gas 1", false);

        // The gas: the relief ahead of the absorber, the purge behind it; on the compressor's discharge the make-up, then the gas between the reactors and their quench.
        line(LoopAbsorber.GAS, coldGas, sourIn, sized.bore(LoopAbsorber.GAS));
        line(LoopAbsorber.LEAN, at.get(LoopAbsorber.LEAN), leanIn, sized.bore(LoopAbsorber.LEAN), LIQUIDS);
        line(LoopAbsorber.RICH, richOut, at.get(LoopAbsorber.RICH), sized.bore(LoopAbsorber.RICH), LIQUIDS);
        treatedGas(RECYCLE, treatedOut, gasSuction, at.get(LoopAbsorber.PURGE), streams);
        line(TREAT_GAS, gasDischarge, gasIn, sized.bore(TREAT_GAS), GASES);
        line(HYDROGEN, gasOut, hydrogen, sized.bore(HYDROGEN));
        branch(RELIEF, LoopAbsorber.GAS, at.get(RELIEF), true, RELIEF_BORE, GASES);
        trainLines(at.get(MAKEUP), TREAT_GAS, makeupKilograms());
        branch(QUENCH, TREAT_GAS, quench, false, sized.bore(QUENCH), GASES);
        branch(QUENCH_2, TREAT_GAS, secondQuench, false, sized.bore(QUENCH_2), GASES);
        branch(INTERSTAGE, TREAT_GAS, secondHydrogen, false, sized.bore(INTERSTAGE), GASES);
        line(SOUR_WATER, coldBoot, at.get(SOUR_WATER), sized.bore(SOUR_WATER), LIQUIDS);

        // The two oils: each let down into its own drum, then both and the hot drum's gas into T-402's feed line.
        line("hot oil 2", hotOil, hotFlashIn, sized.bore("hot oil 2"), LIQUIDS);
        line("cold oil 2", coldOil, coldFlashIn, sized.bore("cold oil 2"), LIQUIDS);
        line("hot oil 3", hotFlashOil, stripperFeed, sized.bore(STRIPPER_FEED), LIQUIDS);
        tee("cold oil 3", coldFlashOil, "hot oil 3", false, sized.bore("cold oil 3"), LIQUIDS);
        tee("hot flash gas 2", hotFlashGas, "hot oil 3", false, sized.bore("hot flash gas 2"), GASES);
        line(FLASH_GAS, coldFlashGas, at.get(FLASH_GAS), sized.bore(FLASH_GAS), GASES);

        // T-402's bottoms to its surge drum, whose gas joins the column's own; P-402 lifts them through H-402 to T-403.
        line(OFF_GAS, offGas, at.get(OFF_GAS), sized.bore(OFF_GAS), GASES);
        line(STRIPPED, strippedOut, surgeIn, sized.bore(STRIPPED));
        tee(SURGE_GAS, surgeGas, OFF_GAS, true, SURGE_GAS_BORE);
        line("stripped oil 2", surgeOil, oilIn, sized.bore("stripped oil 2"));
        line("stripped oil 3", oilOut, firedIn, sized.bore("stripped oil 3"), LIQUIDS);
        line("crossover 2", firedOver, firedRadiant, sized.bore("stripped oil 3"));
        line(FRACTIONATOR_FEED, firedOut, fractionatorFeed, sized.bore(FRACTIONATOR_FEED));
        line(COLUMN_FUEL, at.get(COLUMN_FUEL), firedFuel, Objects.requireNonNull(sized.fires().get(COLUMN_HEATER)).fuelBore(), GASES);
        line(FUEL_OIL, fuelOil, at.get(FUEL_OIL), sized.bore(FUEL_OIL), LIQUIDS);
        line(OVERHEAD_WATER, overheadWater, at.get(OVERHEAD_WATER), sized.bore(OVERHEAD_WATER), LIQUIDS);
        // Last, across the whole unit: it goes round what stands.
        line(WASH_WATER, at.get(WASH_WATER), washIn, SourWaterUnit.branch(WASH_KILOGRAMS), LIQUIDS);
    }

    /** The valves and what works them (the plan's table of P4a). */
    private void controlled() {
        valve(INTERSTAGE, INTERSTAGE, false, Duty.FLOW, INTERSTAGE_FLOW);
        valve(RELIEF, RELIEF, true, Duty.PRESSURE, RELIEF_PRESSURE);
        valve(LoopAbsorber.PURGE, LoopAbsorber.PURGE, true, Duty.FLOW, streams.get(LoopAbsorber.PURGE).mass());
        // The let-downs beside the drums they fill: what flashes over the valve has a short way.
        valve(HOT_LETDOWN, "hot oil 2", false, Duty.LEVEL, 0);
        valve(COLD_LETDOWN, "cold oil 2", false, Duty.LEVEL, 0);
        valve(HOT_OIL_VALVE, "hot oil 3", true, Duty.LEVEL, 0);
        valve(COLD_OIL_VALVE, "cold oil 3", false, Duty.LEVEL, 0);
        valve(FLASH_GAS_VALVE, "hot flash gas 2", true, Duty.PRESSURE, FLASH_PRESSURE);
        valve(FLASH_GAS, FLASH_GAS, true, Duty.PRESSURE, FLASH_PRESSURE);
        valve(SURGE_GAS, SURGE_GAS, true, Duty.PRESSURE, STRIPPER_PRESSURE);
        valve(FUEL_SHUTOFF, COLUMN_FUEL, true, Duty.SHUTOFF, 0);
        valve(SOUR_WATER, SOUR_WATER, true, Duty.LEVEL, 0);
        treated(RECYCLE);
        level(HOT_SEPARATOR, HOT_LETDOWN, LEVEL);
        level(COLD_SEPARATOR, COLD_LETDOWN, COLD_LEVEL);
        level(HOT_FLASH, HOT_OIL_VALVE, LEVEL);
        level(COLD_FLASH, COLD_OIL_VALVE, SMALL_LEVEL);
        boot(COLD_SEPARATOR, SOUR_WATER, BOOT_LEVEL);
        var desk = desk(OIL_PUMP, 156, 38);
        lowLevel(OIL_PUMP, SURGE_DRUM, LEVEL, SPARE * OIL_VOLUME, desk.getX(), desk.getZ());
        // Without oil in its coils H-402 burns nothing.
        double stripped = streams.get(STRIPPED).mass();
        desk = desk(COLUMN_HEATER, 176, 38);
        fuel(COLUMN_HEATER, FUEL_SHUTOFF, "stripped oil 3", FUEL_ON * stripped, FUEL_OFF * stripped, desk.getX(), desk.getZ());
        desk = desk(WASH_PUMP, 72, -27);
        lowSuction(WASH_PUMP, WASH_WATER, desk.getX(), desk.getZ());
        desk = desk(TRAIN.frames().getLast(), 104, 14);
        refill(MAKEUP, COLD_SEPARATOR, COLD_PRESSURE, MAKEUP_MOST, LoopAbsorber.PURGE, desk.getX(), desk.getZ());
        desk = desk(CHARGE_PUMP, -4, 14);
        permissive(CHARGE_PUMP, HYDROGEN, HYDROGEN_STANDS, HYDROGEN_GONE, HOT_FLASH, REACTOR, desk.getX(), desk.getZ());
        inSeries(REACTOR, SECOND_REACTOR);
        // The gas a reactor's quench meets is all that went in above it: R-402 takes what R-401 lets out and the cold gas between them. Old catalyst has other temperatures.
        double oil = streams.get(CHARGE).mass(), first = streams.get(HYDROGEN).mass() + streams.get(QUENCH).mass();
        List<Double> outlets = aged ? COKED_OUTLETS_1 : OUTLETS_1, outlets2 = aged ? COKED_OUTLETS_2 : OUTLETS_2;
        desk = desk(REACTOR, 15, 14);
        quenches(REACTOR, COMPRESSOR, streams.get(TREAT_GAS), null, null, oil, first, QUENCH_FLOWS, outlets.subList(0, 2), aged ? COKED_INLETS_1 : INLETS_1, over(outlets.subList(1, 3)), desk.getX(), desk.getZ());
        desk = desk(SECOND_REACTOR, 33, 14);
        quenches(SECOND_REACTOR, COMPRESSOR, streams.get(TREAT_GAS), REACTOR, INTERSTAGE, oil, first + streams.get(INTERSTAGE).mass(), SECOND_FLOWS, List.of(outlets.get(2), outlets2.get(0), outlets2.get(1)),
                aged ? COKED_INLETS_2 : INLETS_2, over(outlets2), desk.getX(), desk.getZ());
        // The bypass holds the oil out of E-401; the heater adds what the reactor's inlet needs beyond it.
        desk = desk(FEED_EXCHANGER, 53, 14);
        cascade(BYPASS, "feed 2", FEED_PREHEAT, EFFLUENT, BYPASS_AHEAD, BYPASS_LEAST, BYPASS_MOST, desk.getX(), desk.getZ());
    }

    /** What the drives hold at suction, m³/s: the sheet's 31.97 kg/s of residue at 473 K, its 1,060 mol/s of treated gas at 323 K and 138 bar, its 29.8 kg/s of stripped oil at 540 K. */
    static final double FEED_VOLUME = .03656, RECYCLE_VOLUME = .2188, OIL_VOLUME = .0358;
    /** Of the stripped oil's flow, what H-402 is lit over and shut under. */
    private static final double FUEL_ON = .3, FUEL_OFF = .2;
    /** The bore of D-405's gas line, m: what the oil flashes between T-402's sump and the drum, next to nothing. */
    static final double SURGE_GAS_BORE = .05;
    /** The most E-401's bypass is asked for, kg/s, over the 23 it needs with the effluent 42 K hotter than at rest. To be read again at the plant: over what the valve passes wide open the loop moves nothing. */
    static final double BYPASS_MOST = 25;
    /** What the bypass passes at the effluent's temperature behind E-402, before the loop on feed 2 trims it: 14, 18.6 and 22.4 kg/s at 600, 620 and 650 K on the clean surface (computed). */
    static final HydroControls.Ahead BYPASS_AHEAD = new HydroControls.Ahead(620, 18.6, .15, 4);
    /** The least it is asked for: shut it once sent the feed in 60 °C too hot (measured, fault 45). And the valve's own set, until feed 2 reads: what fresh catalyst takes. */
    static final double BYPASS_LEAST = 7, BYPASS_OWN = 18.4;
    /**
     * The tops of the beds under a quench, K: R-401's second and third, and R-402's three, the first of them behind the gas between the reactors; and the bottoms of R-401's three and R-402's three. All on fresh
     * catalyst, as the sheet at rest has them (2026-12-29, computed). A thermowell stands a little inside its bed: read them again at the plant's rest.
     */
    static final List<Double> INLETS_1 = List.of(637.35, 646.05), OUTLETS_1 = List.of(641.55, 652.35, 659.65), INLETS_2 = List.of(651.15, 659.95, 661.05), OUTLETS_2 = List.of(670.45, 671.15, 672.05);
    /** The same at 1,000 h. */
    static final List<Double> COKED_INLETS_1 = List.of(650.05, 649.55), COKED_OUTLETS_1 = List.of(654.05, 655.45, 655.25), COKED_INLETS_2 = List.of(646.05, 658.85, 663.85),
            COKED_OUTLETS_2 = List.of(668.55, 673.35, 679.45);
    /** R-402's cold gas from the top, kg/s at rest: between the reactors, then its two quench valves. */
    static final List<Double> SECOND_FLOWS = java.util.stream.Stream.concat(java.util.stream.Stream.of(INTERSTAGE_FLOW), SECOND_QUENCH_FLOWS.stream()).toList();
    /** How far over its bottom's temperature at rest a bed is cooled whatever its top reads, K: the hottest then stands at 413 °C, 12 K under the alarm. */
    static final double OVER = 10;

    private static List<Double> over(List<Double> outlets) {
        return outlets.stream().map(k -> k + OVER).toList();
    }

    /** The marks of the hydrogen to R-401, kg/s, its oil waits for: 0.7 and 0.4 of what comes while the loop holds hydrogen alone; the heavier gas of later stands further over them. */
    static final double HYDROGEN_STANDS = 1.1, HYDROGEN_GONE = .63;
    /**
     * The bypass's bore, m, over the sheet's 0.2, which is sized for the sheet's fixed 40 % of the effluent. Holding the oil at its set on the built surface takes 49 % ({@link HydroResidueUnit#BYPASSES}),
     * past a shell that then drops some 6 kPa, and the control valve is part of the way round.
     */
    static final double BYPASS_BORE = .3;
    /** The relief's bore, m, over the sheet's 0.05: 4 kg/s of hot gas passes it at some 60 m/s, five times what the make-up's compression gives. */
    static final double RELIEF_BORE = .1;
    /** The wash water, kg/s, which its pump's drive holds. */
    static final double WASH_KILOGRAMS = WASH_FLOW * .01801528;

    /** The most make-up, kg/s: what its own compression gives ({@link #train}). It holds D-402's pressure: D-402, T-401 and the lines to K-401 are one gas space. */
    static final double MAKEUP_MOST = SPARE * MAKEUP_FLOW * .00201588;

    @Override
    HydroControls.Limits limits() {
        return HydroControls.RESIDUE;
    }

    /** What the unit's edge takes its products at, Pa: the gases at pressure a fuel gas main, the rest tanks at the ground: T-403 stands at 1.6 bar. */
    static final double MAIN = 3e5, TANK = 1.05e5;
    private final Map<String, FlowStream> streams = sheet("U-400", simulatorCase());

    /** What the heater's set stands under the sheet's oil inlet, K. The sheet brings the hydrogen to 350 °C; E-402 as built has no bypass and brings it to 374, 380 on old catalyst (computed, clean). */
    private static final double WARM_HYDROGEN = 7;
    /**
     * What the heater's set rises for fresh catalyst's first coke, K. That coke comes in the first hours and days: without the rise the hottest
     * bed falls from 403 to 385 °C and the vanadium removed from 82 to 65 % (measured 2026-12-25). The aged case has its own inlet. A plant is
     * set once, so the set has it from the build.
     */
    private static final double FIRST_COKE = 6;

    /** The oil's temperature into the reactor, K, and the make-up's set, kg/s, for the catalyst's age. */
    public double inlet() {
        return (aged ? COKED_INLET : REACTOR_INLET + FIRST_COKE) - WARM_HYDROGEN;
    }

    double makeupKilograms() {
        return (aged ? COKED_MAKEUP_FLOW : MAKEUP_FLOW) * .00201588;
    }

    @Override
    UnitSheet sheet() {
        return UnitSheet.residue();
    }

    @Override
    protected void settings() {
        boundaries();
        cools(GAS_COOLER, COLD_TEMPERATURE);
        tools.fire(unit(HEATER), inlet());
        tools.fire(unit(COLUMN_HEATER), FRACTIONATOR_INLET);
    }

    @Override
    protected Map<String, Double> oils() {
        // The first is the oil the unit is laid out for.
        var out = new LinkedHashMap<String, Double>();
        out.put(REACTOR, feed());
        out.put(SECOND_REACTOR, feed());
        return out;
    }

    @Override
    protected List<String> products() {
        return List.of(FUEL_OIL, DISTILLATE, NAPHTHA, OFF_GAS, OVERHEAD_WATER);
    }

    /** The supplies at the settled sheet's own streams, open, and the products' voids. */
    private void boundaries() {
        var catalog = MaterialRuntime.active();
        loopEnds(streams);
        supply(FEED, source(streams.get(FEED)), sized.bore(FEED), true);
        waterEnds(List.of(WASH_WATER), List.of(SOUR_WATER, OVERHEAD_WATER));
        for (var fuel : Map.of(FUEL, HEATER, COLUMN_FUEL, COLUMN_HEATER).entrySet())
            supply(fuel.getKey(), new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, tools.only(catalog, "Methane")), sized.fires().get(fuel.getValue()).fuelBore(), true);
        sink(RELIEF, RELIEF_BORE, MAIN, tools.only(catalog, "Hydrogen"));
        sink(FLASH_GAS, sized.bore(FLASH_GAS), MAIN, tools.only(catalog, "Hydrogen"));
        sink(OFF_GAS, sized.bore(OFF_GAS), TANK, tools.only(catalog, "Hydrogen"));
        sink(FUEL_OIL, sized.bore(FUEL_OIL), TANK, shares(streams.get(FUEL_OIL)));
    }

    /** D-401's temperature, K; 0 before it holds anything. */
    public double hotSeparatorKelvin() {
        var held = state(HOT_SEPARATOR);
        return held == null ? 0 : held.temperature();
    }

    /**
     * D-401's oil: what it holds, kg; what its letdown passes, kg/s; the share of it that cracks at its temperature, 1/s, by the thermal cracking record. The resins and
     * asphaltenes, which the law leaves alone, are counted with it: the share is the most it can be. Zeros before its first reading.
     */
    public double[] hotOil() {
        var held = state(HOT_SEPARATOR);
        if (held == null) return new double[3];
        var law = plant.world.model().tagModel().cracking();
        var mass = plant.world.model().molecularWeights();
        var oil = held.phaseMoles()[0];
        double kg = 0, cracks = 0;
        for (int c = 0; c < oil.length; c++) {
            kg += oil[c] * mass[c];
            if (law != null) cracks += oil[c] * mass[c] * law.rate(c, held.temperature());
        }
        return new double[]{kg, passing(valves.get(HOT_LETDOWN).at()), kg > 0 ? cracks / kg : 0};
    }

    private double charged() {
        var shown = cycle(REACTOR);
        return shown == null ? 0 : shown.feedKilogramsPerSecond();
    }

    private double hydrogenIn() {
        var shown = cycle(REACTOR);
        return shown == null ? 0 : shown.hydrogenKilogramsPerSecond();
    }

    /** The oil the unit is laid out for, kg/s. */
    public double feed() {
        return streams.get(FEED).mass();
    }

    private static String kilograms(double[] flows) {
        return Arrays.stream(flows).mapToObj(f -> String.format(Locale.ROOT, "%.3f", f)).toList().toString();
    }

    /** A bed's pressure drop as its cycle read it, bar; NaN where it read none. */
    private static double dropped(com.wormzjl.icheme.runtime.fluid.ReactorOperation.@org.jetbrains.annotations.Nullable Shown shown) {
        return shown == null || shown.readings() == null ? Double.NaN : shown.readings().pressureDrop() / 1e5;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var out = new StringBuilder();
        for (var tag : DRUM_TAGS) {
            var held = state(tag);
            out.append(String.format(Locale.ROOT, "%s %.2f bar %.0f C %.1f %%; ", tag, pressure(tag) / 1e5, held == null ? Double.NaN : held.temperature() - 273.15, levelPercent(tag, false)));
        }
        var shown = cycle(REACTOR);
        var wells = shown == null || shown.readings() == null ? "none" : Arrays.stream(shown.readings().wellKelvin()).mapToObj(k -> String.format(Locale.ROOT, "%.0f", k - 273.15)).toList().toString();
        out.append(String.format(Locale.ROOT, "boot %.1f %%; K-401 %.4f m3/s %s; P-401 %.4f m3/s %s; P-402 %.5f m3/s %s; feed 2 %.0f C charge %.0f C hydrogen 2 %.0f C; R-401 feed %.2f hydrogen %.3f converting %s wells %s %s", levelPercent(COLD_SEPARATOR, true),
                driven(COMPRESSOR), duty(COMPRESSOR), driven(CHARGE_PUMP), duty(CHARGE_PUMP), driven(OIL_PUMP), duty(OIL_PUMP), temperature("feed 2") - 273.15, temperature(CHARGE) - 273.15, temperature(HYDROGEN) - 273.15, charged(), hydrogenIn(),
                shown != null && shown.converting(), wells, shown == null ? "none" : shown.conditions() + " " + shown.notices()));
        var second = cycle(SECOND_REACTOR);
        var secondWells = second == null || second.readings() == null ? "none" : Arrays.stream(second.readings().wellKelvin()).mapToObj(k -> String.format(Locale.ROOT, "%.0f", k - 273.15)).toList().toString();
        var valves1 = shown == null ? new double[0] : shown.quenchKilogramsPerSecond();
        var valves2 = second == null ? new double[0] : second.quenchKilogramsPerSecond();
        out.append(String.format(Locale.ROOT, " drop %.2f quench %s; R-402 feed %.2f hydrogen %.3f wells %s %s drop %.2f cold gas %.3f quench %s", dropped(shown), kilograms(valves1), second == null ? 0 : second.feedKilogramsPerSecond(), second == null ? 0 : second.hydrogenKilogramsPerSecond(),
                secondWells, second == null ? "none" : second.conditions(), dropped(second), passing(valves.get(INTERSTAGE).at()), kilograms(valves2)));
        out.append(String.format(Locale.ROOT, "; buffers %.1f kg accounts %.1f kg; bypass %.2f; D-402 H2 %.2f%% C1-C3 %.3f%%; recycle line %.2f bar; kg/s feed %.2f wash %.3f makeup %.4f steam %.3f %.3f", buffers(), accounts(REACTOR), passing(valves.get(BYPASS).at()), 100 * gasShare(COLD_SEPARATOR, "Hydrogen"), 100 * lightShare(),
                linePressure(RECYCLE) / 1e5, crossing(FEED), crossing(WASH_WATER), crossing(MAKEUP), crossing(STRIPPER_STEAM_LINE), crossing(FRACTIONATOR_STEAM_LINE)));
        for (var line : List.of("effluent 5", "hot gas 1", "hot gas 3")) {
            var reading = reading(line);
            out.append(String.format(Locale.ROOT, " %s %.3f", line, reading == null ? Double.NaN : reading.massFlow()));
        }
        for (var stream : OUTLETS) out.append(String.format(Locale.ROOT, " %s %.4f", stream.toLowerCase(Locale.ROOT), crossing(stream)));
        for (var column : sections) {
            var view = column.view();
            out.append("; ").append(column.tag()).append(' ').append(view == null ? "stands" : view.phase() + " " + view.conditions().stream().map(c -> c.condition().name()).toList() + (view.refused() ? " REFUSED " + view.engine() : ""));
        }
        out.append(String.format(Locale.ROOT, "; fractionator feed %.0f C stripped oil %.2f", temperature(FRACTIONATOR_FEED) - 273.15, crossing(FUEL_OIL) + crossing(DISTILLATE))).append(";");
        return out.append(washing()).append(absorbed()).append(trainStatus()).append("; ").append(hydrogen(List.of(REACTOR, SECOND_REACTOR), List.of(HOT_SEPARATOR, COLD_SEPARATOR))).toString();
    }

    /** The share of methane, ethane and propane in the cold separator's gas, by moles. */
    public double lightShare() {
        return gasShare(COLD_SEPARATOR, "Methane") + gasShare(COLD_SEPARATOR, "Ethane") + gasShare(COLD_SEPARATOR, "Propane");
    }

    /** The hydrogen sulfide in the gas K-401 takes, T-401's treated gas, by moles; NaN while it passes none. */
    public double hydrogenSulfideToReactor() {
        return treatedSulfide();
    }

    /** What the unit takes less what it gives, kg since its first tick, its fuel gas aside. */
    public double imbalance() {
        double sum = booked(FEED) + booked(WASH_WATER) + booked(MAKEUP) + booked(STRIPPER_STEAM_LINE) + booked(FRACTIONATOR_STEAM_LINE) + booked(LoopAbsorber.LEAN) + booked(LoopAbsorber.RICH);
        for (var stream : OUTLETS) sum += booked(stream);
        return sum;
    }

    /** What the unit keeps, kg: its drums' contents, the coke on the catalyst and what the reactors' and the absorber's nozzles hold in account. */
    public double held() {
        double sum = coke(REACTOR) + accounts(REACTOR) + coke(SECOND_REACTOR) + accounts(SECOND_REACTOR) + absorberHeld() + columnHeld();
        for (var tag : DRUM_TAGS) sum += state(tag) == null ? 0 : state(tag).mass();
        return sum;
    }
}

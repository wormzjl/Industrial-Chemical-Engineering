package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.ReactorCut;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToDoubleBiFunction;

import static com.wormzjl.icheme.testworld.HydroCrackerUnit.*;
import static com.wormzjl.icheme.testworld.HydroCrackerUnit.*;
import static net.minecraft.core.Direction.*;

/**
 * U-500, the two-stage hydrocracker, as a plant on one hydrogen loop: {@link HydroCrackerSheet}'s equipment beside its rack, as {@link UnitPlans#cracker} places it. In the row it has the offsets of
 * the two loops' rig before it.
 *
 * <p>The treating row (north) holds R-501, the common effluent's way through A-501 to D-501, the absorber T-502 and the one recycle compressor K-501; the cracking row (south) R-502, D-504, T-501 and
 * P-502, which sends T-501's bottoms round.
 *
 * <p>T-501 gives its bottoms by the level it holds. P-502 takes its set flow of them, at most {@link #RECYCLE_SHARE}; the bleed's valve holds the pressure of P-502's suction line and so passes the rest.
 * Both reactors' gas comes off K-501's discharge: R-501's behind a flow valve, R-502's what is left. D-504's low-low level shuts T-501's feed and H-503's fuel together, so that the drum's gas
 * at 8 bar never follows its last oil into a column at 1.6.
 */
public final class HydroCrackerRig extends HydroUnitRig {
    public static final BlockPos BELOW = new BlockPos(-138 - width(TRAIN), 0, -116), ABOVE = new BlockPos(24, 44, 43);
    private static final int TREATING = -80;
    /** The least skirt T-501 stands on, m: its bottoms boil, and P-502, multistage, asks some 6 m at 0.064 m³/s (computed from the 3.8 m at 0.033 of the old one). */
    static final int SKIRT = 10;
    /** Of the head from T-501's sump to the bleed's valve, what that valve holds: the rest drives the oil down the line. */
    private static final double HELD_HEAD = .8;
    /** The most of T-501's bottoms P-502 takes: what is left keeps the bleed's line full while the column makes less than the set. */
    static final double RECYCLE_SHARE = .98;
    /** The shares of the recycle's set flow of bottoms P-502 starts at and stops at. */
    private static final double BOTTOMS_STAND = .3, BOTTOMS_GONE = .15;
    /** The shares of each reactor's gas on the sheet, as pure hydrogen, its oil starts at and stops at. */
    private static final double GAS_STANDS = .6, GAS_GONE = .4;
    /** The torque of K-501's motor over what its frame takes. */
    private static final double TORQUE = 1.3;
    /** The drums' levels and D-501's boot's, percent. */
    private static final double LEVEL = 10, BOOT_LEVEL = 50;

    /** The row's ends of the lines to the other units, from the base: the solvent's two, the hydrogen's two, the waters' two. */
    static final BlockPos LEAN_END = new BlockPos(22, 0, TREATING + 18), RICH_END = new BlockPos(22, 0, TREATING + 22), MAKEUP_END = trainEnd(BELOW.getX(), 40),
            PURGE_END = new BlockPos(22, 0, TREATING + 26), SOUR_END = new BlockPos(22, 0, TREATING + 30), WASH_END = new BlockPos(22, 0, TREATING + 34);
    /** The shutoff valves on H-502's fuel, on H-503's and on D-504's oil; R-501's gas valve. R-502's is the sheet's V-502. */
    static final String FUEL_SHUTOFF = "XV-502", COLUMN_FUEL_SHUTOFF = "XV-503", COLUMN_FEED_SHUTOFF = "XV-504", TREATER_GAS_VALVE = "HYDROGEN TO R-501";
    /** What K-501's header stands at before R-502's heater, Pa: the way to R-502 has no set flow of its own, and the bed that lets the gas through easiest would take it all from the other. Over R-501's inlet it leaves its valve and the quenches' something to work with. */
    static final double HEADER_PRESSURE = 139e5;
    /** The heaters' fuel gas, H-501's, H-502's and H-503's; E-501's bypass line, its effluent's valve; T-501's stripping steam. */
    static final String FUEL = "FUEL GAS 1", OIL_FUEL = "FUEL GAS 2", COLUMN_FUEL = "FUEL GAS 3", FEED_BYPASS = "treated bypass 1", FEED_HEAT = "EFFLUENT TO E-501";
    public static final String STEAM = "steam";
    /** The relief's bore, m: 4 kg/s of hot gas passes it at some 60 m/s. What the unit's edge takes its products at, Pa: the gases at pressure a fuel gas main, the rest tanks at the ground. */
    static final double RELIEF_BORE = .1, MAIN = 3e5, TANK = 1.05e5;
    /** The shares of the recycle oil H-502's fuel opens and shuts at. */
    static final double FUEL_ON = .5, FUEL_OFF = .4;
    /** Every drum, for the unit's inventory. */
    public static final List<String> DRUM_TAGS = List.of(TREATER_SEPARATOR, FLASH_DRUM);
    /** T-501's products that leave by its own rig, by their lines' names there. */
    private static final Map<String, String> PRODUCTS = Collections.unmodifiableMap(products(OFF_GAS, "offgas", NAPHTHA, "distillate", COLUMN_WATER, "water", JET, "draw1", DIESEL, "draw2"));

    private final Map<String, FlowStream> streams = sheet("U-500", simulatorCase());
    private final List<CatalystState> treaterCatalyst, crackerCatalyst;
    /** Whether the catalyst is 1,000 h old, with the inlets and the make-up it needs. */
    public final boolean aged;

    private HydroCrackerRig(PlantBuilder plant, List<CatalystState> treater, List<CatalystState> cracker) {
        super(plant, new CrudeUnitPlant.Rig(plant, options(MaterialRuntime.active(), SIZED)), SIZED);
        if (treater.isEmpty() != cracker.isEmpty()) throw new IllegalArgumentException("One reactor aged, one fresh");
        plant.services = Service::cracker;
        treaterCatalyst = List.copyOf(treater);
        crackerCatalyst = List.copyOf(cracker);
        aged = !treater.isEmpty();
    }

    /** The unit with its column at {@code base}, its catalysts fresh or in the states given; nothing is placed yet. */
    public static HydroCrackerRig of(ServerLevel level, BlockPos base, List<CatalystState> treater, List<CatalystState> cracker) {
        return new HydroCrackerRig(ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE), treater, cracker);
    }

    /** The unit beside its rack, west of the main rack, its battery limit on the rack's centre line at {@code limit}, its catalysts as {@link #of} takes them; nothing is placed yet. */
    public static HydroCrackerRig racked(ServerLevel level, BlockPos limit, List<CatalystState> treater, List<CatalystState> cracker) {
        var side = RefineryPlot.Side.WEST;
        var plan = UnitPlans.cracker(UnitPlans.feet(SIZED), RefineryPlot.NARROWEST);
        var rig = new HydroCrackerRig(racked(level, plan, side, limit, COLUMN), treater, cracker);
        rig.stands(plan, side, COLUMN);
        return rig;
    }

    private static Map<String, String> products(String... pairs) {
        var out = new LinkedHashMap<String, String>();
        for (int i = 0; i < pairs.length; i += 2) out.put(pairs[i], pairs[i + 1]);
        return out;
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        // Before the column's own lines, which then go round them.
        rack();
        if (racked()) units();
        tools.skirt = SKIRT;
        tools.openBottoms = true;
        tools.openOffgas = tools.openDraws = racked();
        tools.layout(true, true);
        if (!racked()) units();
        lines();
        controlled();
        tools.finish();
        ends.put(STEAM, tools.steam);
        PRODUCTS.forEach((stream, line) -> {
            if (!ends.containsKey(stream)) ends.put(stream, Objects.requireNonNull(tools.ends.get(line), line));
        });
        install();
        powered(HEATER, TREATER_COOLER, GAS_HEATER, COLUMN_HEATER);
        powered(TRAIN.coolers().toArray(String[]::new));
        holds(CHARGE_PUMP, cubicMetres(FEED));
        holds(OIL_PUMP, cubicMetres(RECYCLE_OIL));
        holds(TREATER_COMPRESSOR, cubicMetres(SUCTION_GAS));
    }

    /** The drums' saddles, m, over the lines out of their boots. */
    private static final int SADDLES = 4;

    private void units() {
        if (racked()) {
            for (var tag : List.of(CHARGE_PUMP, OIL_PUMP)) byPlan(tag, (front, x, z) -> pump(tag, front, x, z));
            for (var tag : List.of(HEATER, GAS_HEATER, COLUMN_HEATER)) byPlan(tag, (front, x, z) -> heater(tag, front, x, z));
            byPlan(TREATER, (front, x, z) -> reactor(TREATER, treater(), front, x, z));
            byPlan(CRACKER, (front, x, z) -> reactor(CRACKER, cracker(), front, x, z));
            filled(TREATER, treater(), treaterCatalyst);
            filled(CRACKER, cracker(), crackerCatalyst);
            for (var tag : List.of(FEED_EXCHANGER, TREAT_GAS_EXCHANGER, CRACKER_GAS_EXCHANGER, PRODUCT_EXCHANGER)) byPlan(tag, (front, x, z) -> exchanger(tag, front, x, z));
            byPlan(TREATER_COOLER, (front, x, z) -> cooler(TREATER_COOLER, front, x, z));
            charged(ABSORBER.takesFrom(), TREATER_SEPARATOR);
            for (var tag : List.of(TREATER_SEPARATOR, FLASH_DRUM)) byPlan(tag, (front, x, z) -> drum(tag, front, SADDLES, x, z));
            // Its four nozzles to the rack.
            var at = placeOf(ABSORBER.tag());
            absorber(ABSORBER, ABSORBER.design(MaterialRuntime.active(), streams, ABSORBER.pressure()), Heading.SOUTH, at.getX(), at.getZ());
            byPlan(TREATER_COMPRESSOR, this::recycleCompressor);
            byPlan(WASH_PUMP, (front, x, z) -> plunger(WASH_PUMP, front, WASH_KILOGRAMS / SourWaterUnit.WATER_DENSITY, WASH_PRESSURE, x, z));
            train(TRAIN, streams, 0);
            return;
        }
        // The treating row, and both effluents' way to D-501.
        pump(CHARGE_PUMP, Heading.NORTH, -130, TREATING);
        heater(HEATER, Heading.NORTH, -118, TREATING);
        reactor(TREATER, treater(), Heading.NORTH, -101, TREATING);
        filled(TREATER, treater(), treaterCatalyst);
        exchanger(FEED_EXCHANGER, Heading.SOUTH, -84, TREATING);
        exchanger(TREAT_GAS_EXCHANGER, Heading.SOUTH, -77, TREATING);
        cooler(TREATER_COOLER, Heading.NORTH, -59, TREATING - 30);
        charged(ABSORBER.takesFrom(), TREATER_SEPARATOR);
        drum(TREATER_SEPARATOR, Heading.SOUTH, SADDLES, -36, TREATING);
        absorber(ABSORBER, ABSORBER.design(MaterialRuntime.active(), streams, ABSORBER.pressure()), Heading.NORTH, -28, TREATING + 18);
        recycleCompressor(Heading.NORTH, -60, TREATING + 21);
        plunger(WASH_PUMP, Heading.NORTH, WASH_KILOGRAMS / SourWaterUnit.WATER_DENSITY, WASH_PRESSURE, -76, TREATING - 33);
        // The cracking row.
        reactor(CRACKER, cracker(), Heading.NORTH, -128, 0);
        filled(CRACKER, cracker(), crackerCatalyst);
        heater(GAS_HEATER, Heading.NORTH, -132, 18);
        exchanger(CRACKER_GAS_EXCHANGER, Heading.SOUTH, -104, 0);
        exchanger(PRODUCT_EXCHANGER, Heading.SOUTH, -95, 0);
        drum(FLASH_DRUM, Heading.SOUTH, SADDLES, -57, 0);
        heater(COLUMN_HEATER, Heading.NORTH, -47, 0);
        pump(OIL_PUMP, Heading.NORTH, -18, 22);
        train(TRAIN, streams, BELOW.getX());
    }

    /** K-501, its motor's base speed the one its frame takes the sheet's gas at: a frame's torque goes with its pressures, and a motor gives its full torque up to its base speed. */
    private void recycleCompressor(Heading front, int x, int z) {
        EquipmentShape frame = sized.shape(TREATER_COMPRESSOR);
        double speed = UnitRatings.compressorSpeed(frame.diameter()) * cubicMetres(SUCTION_GAS) / UnitDesign.displacement(frame);
        double watts = streams.get(TREAT_GAS).enthalpy() - streams.get(SUCTION_GAS).enthalpy();
        compressor(TREATER_COMPRESSOR, front, Motor.ratingFor(TORQUE * watts) / 1000, speed, x, z);
    }

    /**
     * The ends beside a rack, all at the battery limit: north of it the solvent, which goes to T-502 in that row, T-501's products and its heater's fuel; south of it, where no piece stands near the limit, the
     * rest, the liquids nearer to the rack. T-501's naphtha and its water stay at its receiver.
     */
    private Map<String, Lead> rackEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(LoopAbsorber.RICH, atLimit(LoopAbsorber.RICH, sink(), -7, true));
        out.put(LoopAbsorber.LEAN, atLimit(LoopAbsorber.LEAN, generator(), -10, true));
        out.put(DIESEL, atLimit(DIESEL, sink(), -13, false));
        out.put(JET, atLimit(JET, sink(), -16, false));
        out.put(OFF_GAS, atLimit(OFF_GAS, sink(), -19, false));
        out.put(COLUMN_FUEL, atLimit(COLUMN_FUEL, generator(), -22, false));
        out.put(WASH_WATER, atLimit(WASH_WATER, generator(), 6, true));
        out.put(SOUR_WATER, atLimit(SOUR_WATER, sink(), 9, true));
        out.put(FEED, atLimit(FEED, generator(), 12, false));
        out.put(UNCONVERTED, atLimit(UNCONVERTED, sink(), 15, false));
        out.put(MAKEUP, atLimit(MAKEUP, generator(), 18, true));
        out.put(LoopAbsorber.PURGE, atLimit(LoopAbsorber.PURGE, sink(), 21, true));
        out.put(FLASH_GAS, atLimit(FLASH_GAS, sink(), 24, false));
        out.put(RELIEF, atLimit(RELIEF, sink(), 27, false));
        out.put(FUEL, atLimit(FUEL, generator(), 30, false));
        out.put(OIL_FUEL, atLimit(OIL_FUEL, generator(), 33, false));
        return out;
    }

    /** The ends in the row. */
    private Map<String, Lead> rowEnds() {
        var out = new LinkedHashMap<String, Lead>();
        out.put(FEED, edge(FEED, generator(), -136, 0, TREATING + 3, EAST, 4));
        out.put(FUEL, edge(FUEL, generator(), -114, 0, TREATING - 14, SOUTH, 4));
        out.put(WASH_WATER, openEdge(WASH_WATER, generator(), WASH_END, WEST, 4));
        out.put(LoopAbsorber.PURGE, openEdge(LoopAbsorber.PURGE, sink(), PURGE_END, WEST, 4));
        out.put(RELIEF, edge(RELIEF, sink(), -38, 0, TREATING + 40, NORTH, 4));
        out.put(SOUR_WATER, openEdge(SOUR_WATER, sink(), SOUR_END, WEST, 4));
        out.put(LoopAbsorber.LEAN, openEdge(LoopAbsorber.LEAN, generator(), LEAN_END, WEST, 4));
        out.put(LoopAbsorber.RICH, openEdge(LoopAbsorber.RICH, sink(), RICH_END, WEST, 4));
        out.put(OIL_FUEL, edge(OIL_FUEL, generator(), -137, 0, 14, EAST, 4));
        out.put(MAKEUP, openEdge(MAKEUP, generator(), MAKEUP_END, NORTH, 4));
        out.put(FLASH_GAS, edge(FLASH_GAS, sink(), -53, 0, 40, NORTH, 4));
        out.put(UNCONVERTED, edge(UNCONVERTED, sink(), -6, 0, 40, NORTH, 4));
        out.put(COLUMN_FUEL, edge(COLUMN_FUEL, generator(), -42, 0, -14, SOUTH, 4));
        return out;
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var at = racked() ? rackEnds() : rowEnds();
        var columnFeed = open(tools.feedLine, CrudeUnitPlant.out(plant.column, Role.FEED, 0));
        var bottoms = open(Objects.requireNonNull(tools.bottomsLine), CrudeUnitPlant.out(plant.column, Role.BOTTOMS, 0));
        // T-501's own products, by the lines' names here.
        var products = new LinkedHashMap<String, Lead>();
        if (racked()) {
            products.put(OFF_GAS, open(Objects.requireNonNull(tools.offgasLine), CrudeUnitPlant.out(plant.drum, Role.VAPOUR_OUTLET, 0)));
            products.put(JET, open(tools.drawLines.get(0), CrudeUnitPlant.out(plant.column, Role.DRAW, 0)));
            products.put(DIESEL, open(tools.drawLines.get(1), CrudeUnitPlant.out(plant.column, Role.DRAW, 1)));
        }

        var suction = lead(CHARGE_PUMP, Role.SUCTION);
        var discharge = lead(CHARGE_PUMP, Role.DISCHARGE);
        var charging = new Fired(HEATER);
        var charge = lead(TREATER, Role.FEED);
        var hydrogen = lead(TREATER, Role.HYDROGEN);
        var quench = lead(TREATER, Role.QUENCH);
        var treated = lead(TREATER, Role.EFFLUENT);
        var feedSides = new Sides(FEED_EXCHANGER);
        var gasSides = new Sides(TREAT_GAS_EXCHANGER);
        var coolerIn = lead(TREATER_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(TREATER_COOLER, Role.PROCESS_OUTLET, front(TREATER_COOLER).getOpposite());
        var separatorIn = lead(TREATER_SEPARATOR, Role.SIDE);
        var separatorGas = lead(TREATER_SEPARATOR, Role.VAPOUR_OUTLET);
        var separatorOil = lead(TREATER_SEPARATOR, Role.LIQUID_OUTLET, front(TREATER_SEPARATOR));
        var boot = lead(TREATER_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var sourIn = valved(Role.FEED);
        var leanIn = valved(Role.REFLUX);
        var treatedOut = valved(Role.VAPOUR_OUTLET);
        var richOut = valved(Role.BOTTOMS);
        var gasSuction = lead(TREATER_COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(TREATER_COMPRESSOR, Role.DISCHARGE);
        var washIn = lead(WASH_PUMP, Role.SUCTION);
        var washOut = lead(WASH_PUMP, Role.DISCHARGE);

        var recycleCharge = lead(CRACKER, Role.FEED);
        var hydrogen2 = lead(CRACKER, Role.HYDROGEN);
        var quench2 = lead(CRACKER, Role.QUENCH);
        var cracked = lead(CRACKER, Role.EFFLUENT);
        var recycling = new Fired(GAS_HEATER);
        var gasSides2 = new Sides(CRACKER_GAS_EXCHANGER);
        var productSides = new Sides(PRODUCT_EXCHANGER);
        var flashIn = lead(FLASH_DRUM, Role.SIDE);
        var flashVapour = lead(FLASH_DRUM, Role.VAPOUR_OUTLET);
        var flashOil = lead(FLASH_DRUM, Role.LIQUID_OUTLET);
        var fractionating = new Fired(COLUMN_HEATER);
        var oilSuction = lead(OIL_PUMP, Role.SUCTION);
        var oilDischarge = lead(OIL_PUMP, Role.DISCHARGE);
        trainLeads();

        // The treating stage.
        charging.crossover("crossover 1", "feed 2");
        line(CHARGE, charging.out, charge, sized.bore(CHARGE));
        line(TREATED, treated, feedSides.shellIn, sized.bore(TREATED));
        line("treated 4", feedSides.shellOut, gasSides.shellIn, sized.bore("treated 4"));
        throttled(FEED_HEAT, FEED_BYPASS, TREATED, "treated 4", sized.bore(TREATED), 1, FEED_HEAT_MOST);
        line(FEED, at.get(FEED), suction, sized.bore(FEED), LIQUIDS);
        line("feed 1", discharge, feedSides.tubeIn, sized.bore("feed 1"));
        line("feed 2", feedSides.tubeOut, charging.in, sized.bore("feed 2"));
        line(FUEL, at.get(FUEL), charging.fuel, fuelBore(HEATER), GASES);

        // Both effluents to D-501: R-501's line on to the cooler at the whole effluent's bore, R-502's onto its start, the wash water behind both.
        line(EFFLUENT, gasSides.shellOut, coolerIn, sized.bore(EFFLUENT));
        line("effluent 2", coolerOut, separatorIn, sized.bore("effluent 2"));
        line(CRACKED, cracked, gasSides2.shellIn, sized.bore(CRACKED));
        line("cracked 2", gasSides2.shellOut, productSides.shellIn, sized.bore("cracked 2"));
        tee("cracked 3", productSides.shellOut, EFFLUENT, true, sized.bore("cracked 3"));
        washed(WASHED, WASH_PUMP, washOut, EFFLUENT, false);

        // D-501's gas: the relief ahead of the absorber, the purge behind it, then the make-up at K-501's suction.
        line(LoopAbsorber.GAS, separatorGas, sourIn, sized.bore(LoopAbsorber.GAS));
        branch(RELIEF, LoopAbsorber.GAS, at.get(RELIEF), true, RELIEF_BORE, GASES);
        line(LoopAbsorber.LEAN, at.get(LoopAbsorber.LEAN), leanIn, sized.bore(LoopAbsorber.LEAN), LIQUIDS);
        line(LoopAbsorber.RICH, richOut, at.get(LoopAbsorber.RICH), sized.bore(LoopAbsorber.RICH), LIQUIDS);
        treatedGas(RECYCLE, treatedOut, gasSuction, at.get(LoopAbsorber.PURGE), streams);
        trainLines(at.get(MAKEUP), RECYCLE, makeupMost());

        // K-501's gas: the whole line to R-502, R-501's gas and both quenches off it.
        line(TREAT_GAS, gasDischarge, gasSides2.tubeIn, sized.bore(TREAT_GAS), GASES);
        branch("hydrogen 1", TREAT_GAS, gasSides.tubeIn, true, sized.bore("hydrogen 1"), GASES);
        branch(TREATER_QUENCH, TREAT_GAS, quench, true, sized.bore(TREATER_QUENCH), GASES);
        branch(CRACKER_QUENCH, TREAT_GAS, quench2, true, sized.bore(CRACKER_QUENCH), GASES);
        line(TREATER_HYDROGEN, gasSides.tubeOut, hydrogen, sized.bore(TREATER_HYDROGEN));
        line(CRACKER_HYDROGEN, gasSides2.tubeOut, hydrogen2, sized.bore(CRACKER_HYDROGEN));
        line(SOUR_WATER, boot, at.get(SOUR_WATER), sized.bore(SOUR_WATER), LIQUIDS);

        // The oil: let down into D-504, warmed at E-506 and fired in H-503 for the column.
        line("flashing oil 1", separatorOil, flashIn, sized.bore("flashing oil 1"), LIQUIDS);
        line(FLASH_GAS, flashVapour, at.get(FLASH_GAS), sized.bore(FLASH_GAS), GASES);
        line("product oil 1", flashOil, productSides.tubeIn, sized.bore("product oil 1"), LIQUIDS);
        line("product oil 2", productSides.tubeOut, fractionating.in, sized.bore("product oil 2"), LIQUIDS);
        fractionating.crossover("crossover 3", "product oil 2");
        line(COLUMN_FEED, fractionating.out, columnFeed, sized.bore(COLUMN_FEED));
        line(COLUMN_FUEL, at.get(COLUMN_FUEL), fractionating.fuel, fuelBore(COLUMN_HEATER), GASES);

        // T-501's bottoms to P-502, the bleed off that line; round through H-502 to R-502.
        line(BOTTOMS, bottoms, oilSuction, sized.bore(BOTTOMS));
        branch(UNCONVERTED, BOTTOMS, at.get(UNCONVERTED), false, sized.bore(UNCONVERTED), LIQUIDS);
        line("recycle oil 2", oilDischarge, recycling.in, sized.bore("recycle oil 2"), LIQUIDS);
        recycling.crossover("crossover 2", "recycle oil 2");
        line(RECYCLE_CHARGE, recycling.out, recycleCharge, sized.bore(RECYCLE_CHARGE));
        line(OIL_FUEL, at.get(OIL_FUEL), recycling.fuel, fuelBore(GAS_HEATER), GASES);

        products.forEach((stream, from) -> line(stream, from, at.get(stream), sized.bore(stream), stream.equals(OFF_GAS) ? GASES : LIQUIDS));

        // Last, across the whole row: it goes round what stands.
        line(WASH_WATER, at.get(WASH_WATER), washIn, SourWaterUnit.branch(WASH_KILOGRAMS), LIQUIDS);
    }

    /** An exchanger's four runs: the effluent through its shell, eastward out, away from the reactors; the tubes from the channel's side. */
    private final class Sides {
        final Lead tubeIn, tubeOut, shellIn, shellOut;

        Sides(String tag) {
            tubeIn = lead(tag, Role.TUBE_INLET, front(tag));
            tubeOut = lead(tag, Role.TUBE_OUTLET);
            shellIn = lead(tag, Role.SHELL_INLET);
            shellOut = lead(tag, Role.SHELL_OUTLET, EAST);
        }
    }

    /** A heater's runs: its convection coil's inlet, its radiant coil's outlet, its burners' fuel. */
    private final class Fired {
        final Lead in, convection, radiant, out, fuel;

        Fired(String tag) {
            in = lead(tag, Role.CONVECTION_INLET);
            convection = lead(tag, Role.CONVECTION_OUTLET);
            radiant = lead(tag, Role.RADIANT_INLET);
            out = lead(tag, Role.RADIANT_OUTLET);
            fuel = lead(tag, Role.FUEL);
        }

        void crossover(String name, String stream) {
            line(name, convection, radiant, sized.bore(stream));
        }
    }

    private double fuelBore(String heater) {
        return Objects.requireNonNull(sized.fires().get(heater)).fuelBore();
    }

    /** The valves and what works them. */
    private void controlled() {
        valve(RELIEF, RELIEF, true, Duty.PRESSURE, relief(SEPARATOR_PRESSURE));
        valve(LoopAbsorber.PURGE, LoopAbsorber.PURGE, true, Duty.FLOW, mass(LoopAbsorber.PURGE));
        valve(TREATER_GAS_VALVE, "hydrogen 1", true, Duty.FLOW, mass("hydrogen 1"));
        valve(CRACKER_GAS_VALVE, TREAT_GAS, false, Duty.PRESSURE, HEADER_PRESSURE);
        lastOn(CRACKER_GAS_VALVE, TREAT_GAS);
        valve(FLASH_GAS, FLASH_GAS, true, Duty.PRESSURE, FLASH_PRESSURE);
        valve(TREATER_LETDOWN, "flashing oil 1", false, Duty.LEVEL, 0);
        valve(SOUR_WATER, SOUR_WATER, true, Duty.LEVEL, 0);
        valve(FUEL_SHUTOFF, OIL_FUEL, true, Duty.SHUTOFF, 0);
        valve(COLUMN_FUEL_SHUTOFF, COLUMN_FUEL, true, Duty.SHUTOFF, 0);
        valve(COLUMN_FEED_SHUTOFF, "product oil 1", true, Duty.SHUTOFF, 0);
        valve(UNCONVERTED, UNCONVERTED, true, Duty.PRESSURE, bleedPressure());
        treated(RECYCLE);
        level(TREATER_SEPARATOR, TREATER_LETDOWN, LEVEL);
        boot(TREATER_SEPARATOR, SOUR_WATER, BOOT_LEVEL);
        var desk = desk(FLASH_DRUM, -50, 16);
        feedLevel(FLASH_DRUM, LEVEL, desk.getX(), desk.getZ());
        desk = desk(FLASH_DRUM, -54, 16);
        lowLow(FLASH_DRUM, List.of(COLUMN_FEED_SHUTOFF, COLUMN_FUEL_SHUTOFF), "COLUMN FEED", desk.getX(), desk.getZ());
        desk = desk(FEED_EXCHANGER, -89, TREATING + 14);
        cascade(FEED_HEAT, "feed 2", inlet() - FEED_BELOW_INLET, 0, FEED_HEAT_MOST, true, desk.getX(), desk.getZ());
        desk = desk(TRAIN.frames().getLast(), -108, 30);
        refill(MAKEUP, TREATER_SEPARATOR, ABSORBER.takesFrom(), makeupMost(), LoopAbsorber.PURGE, desk.getX(), desk.getZ());
        // Oil on a bed without hydrogen turns to coke.
        desk = desk(CHARGE_PUMP, -124, TREATING + 14);
        permissive(CHARGE_PUMP, TREATER_HYDROGEN, GAS_STANDS * hydrogen(TREATER_HYDROGEN), GAS_GONE * hydrogen(TREATER_HYDROGEN), TREATER_SEPARATOR, TREATER, desk.getX(), desk.getZ());
        double recycle = mass(RECYCLE_OIL);
        desk = desk(OIL_PUMP, -24, 30);
        permissive(OIL_PUMP, CRACKER_HYDROGEN, GAS_STANDS * hydrogen(CRACKER_HYDROGEN), GAS_GONE * hydrogen(CRACKER_HYDROGEN), TREATER_SEPARATOR, CRACKER,
                new Bottoms(RECYCLE_SHARE, recycle, recycle / cubicMetres(RECYCLE_OIL), BOTTOMS_STAND * recycle, BOTTOMS_GONE * recycle), desk.getX(), desk.getZ());
        desk = desk(TREATER, -131, TREATING + 14);
        quenches(TREATER, TREATER_COMPRESSOR, streams.get(TREAT_GAS), mass(FEED), mass("hydrogen 1") + mass(TREATER_QUENCH), TREATER_QUENCH_FLOWS, aged ? COKED_TREATER_OUTLETS : TREATER_OUTLETS,
                aged ? COKED_TREATER_INLETS : TREATER_INLETS, desk.getX(), desk.getZ());
        desk = desk(CRACKER, -127, 14);
        quenches(CRACKER, TREATER_COMPRESSOR, streams.get(TREAT_GAS), recycle, mass("hydrogen 3") + mass(CRACKER_QUENCH), CRACKER_QUENCH_FLOWS, aged ? COKED_CRACKER_OUTLETS : CRACKER_OUTLETS,
                aged ? COKED_CRACKER_INLETS : CRACKER_INLETS, desk.getX(), desk.getZ());
        // The wash water follows the fresh feed, which brings all the nitrogen.
        desk = desk(WASH_PUMP, -66, TREATING - 28);
        lowSuction(WASH_PUMP, WASH_WATER, CHARGE_PUMP, WASH_KILOGRAMS / mass(FEED), WASH_KILOGRAMS, desk.getX(), desk.getZ());
        desk = desk(GAS_HEATER, -120, 14);
        fuel(GAS_HEATER, FUEL_SHUTOFF, "recycle oil 2", FUEL_ON * recycle, FUEL_OFF * recycle, desk.getX(), desk.getZ());
    }

    /** What the bleed's valve holds in P-502's suction line, Pa: T-501's sump and most of the head of its liquid down to the valve, over the oil's own boiling. */
    private double bleedPressure() {
        double metres = plant.column.origin().getY() + plant.column.shape().sumpLevel() - lines.get(UNCONVERTED).getFirst().getY() - .5;
        return streams.get(BOTTOMS).pressure() + HELD_HEAD * mass(BOTTOMS) / cubicMetres(BOTTOMS) * 9.80665 * Math.max(0, metres);
    }

    /** The most effluent E-501's valve is asked for, kg/s: the whole of it. The sheet takes no bypass, and the size to come says what the exchanger needs. */
    private static final double FEED_HEAT_MOST = 29;

    public double inlet() {
        return aged ? COKED_INLET : TREATER_INLET;
    }

    private double mass(String stream) {
        return streams.get(stream).mass();
    }

    /** {@code stream}'s moles as pure hydrogen, kg/s: before the oil the gas is purer, so the same moles of it weigh less. */
    private double hydrogen(String stream) {
        return streams.get(stream).total() * .00201588;
    }

    private double makeupMost() {
        return SPARE * mass(MAKEUP);
    }

    /** The wash water, kg/s, which its pump's drive holds. */
    static final double WASH_KILOGRAMS = WASH_FLOW * .01801528;

    /** The volume of {@code stream}, m³/s, at the sheet's temperature and pressure. */
    private double cubicMetres(String stream) {
        var s = streams.get(stream);
        return model().flashTP(s.temperature(), s.pressure(), s.amounts(), () -> {
        }).volume();
    }

    @Override
    String columnTag() {
        return COLUMN;
    }

    @Override
    UnitSheet sheet() {
        return UnitSheet.cracker();
    }

    @Override
    protected void settings() {
        var catalog = MaterialRuntime.active();
        double[] methane = tools.only(catalog, "Methane"), hydrogen = tools.only(catalog, "Hydrogen");
        loopEnds(streams);
        supply(FEED, source(streams.get(FEED)), sized.bore(FEED), true);
        waterEnds(List.of(WASH_WATER), List.of(SOUR_WATER));
        for (var fuel : List.of(Map.entry(FUEL, HEATER), Map.entry(OIL_FUEL, GAS_HEATER), Map.entry(COLUMN_FUEL, COLUMN_HEATER)))
            supply(fuel.getKey(), new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, methane), fuelBore(fuel.getValue()), true);
        sink(RELIEF, RELIEF_BORE, MAIN, hydrogen);
        sink(FLASH_GAS, sized.bore(FLASH_GAS), MAIN, hydrogen);
        // By the rack these have ends of their own; in the row the column's rig sets them.
        if (racked()) {
            sink(OFF_GAS, sized.bore(OFF_GAS), CrudeUnitPlant.ATMOSPHERE, hydrogen);
            for (var oil : List.of(JET, DIESEL)) sink(oil, sized.bore(oil), CrudeUnitPlant.ATMOSPHERE, shares(streams.get(oil)));
        }
        sink(UNCONVERTED, sized.bore(UNCONVERTED), TANK, shares(streams.get(UNCONVERTED)));
        cools(TREATER_COOLER, SEPARATOR_TEMPERATURE);
        tools.fire(unit(HEATER), inlet());
        tools.fire(unit(GAS_HEATER), aged ? COKED_CRACKER_INLET : CRACKER_INLET);
        tools.fire(unit(COLUMN_HEATER), COLUMN_INLET);
    }

    @Override
    protected Map<String, Double> oils() {
        var out = new LinkedHashMap<String, Double>();
        out.put(TREATER, mass(FEED));
        out.put(CRACKER, mass(RECYCLE_OIL));
        return out;
    }

    @Override
    protected List<String> products() {
        var out = new ArrayList<>(PRODUCTS.keySet());
        out.add(UNCONVERTED);
        return out;
    }

    private double kelvin(String drum) {
        var held = state(drum);
        return held == null ? Double.NaN : held.temperature();
    }

    private double charged(String reactor) {
        var shown = cycle(reactor);
        return shown == null ? 0 : shown.feedKilogramsPerSecond();
    }

    private boolean converting(String reactor) {
        var shown = cycle(reactor);
        return shown != null && shown.converting();
    }

    /** Whether the recycle oil flows again, so that H-502 may burn. */
    public boolean oilBack() {
        return charged(CRACKER) >= FUEL_ON * mass(RECYCLE_OIL);
    }

    /** What H-502 burns, kg/s. */
    public double gasFired() {
        return crossing(OIL_FUEL);
    }

    /** Adds to {@code out} what report {@code n} finds wrong with T-501: it runs on a solved table and turns no feed away. */
    public void columnMisses(int n, List<String> out) {
        tools.report(n);
        // A solve pending (OFF_TABLE) is a running column's own: the level loop moves its feed, and it runs on its last table meanwhile.
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        if (view == null || view.phase() != com.wormzjl.icheme.science.plant.column.OperationView.Phase.RUNNING || view.refused()
                || view.conditions().stream().anyMatch(c -> c.condition() == com.wormzjl.icheme.science.plant.column.Condition.PASSING)) out.add(COLUMN + " " + fractionated());
    }

    private String fractionated() {
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        return view == null ? "stands" : view.phase() + " " + view.conditions().stream().map(c -> c.condition().name()).toList() + (view.refused() ? " REFUSED " + view.engine() : "");
    }

    /**
     * R-502's conversion as its simulator reads it: the share of the oil boiling at 370 °C or over that leaves it lighter. From what stands at its oil and
     * effluent nozzles, and its last cycle's flows; NaN before one took oil.
     */
    public double conversion() {
        var shown = cycle(CRACKER);
        if (shown == null || !(shown.feedKilogramsPerSecond() > 0)) return Double.NaN;
        double out = shown.feedKilogramsPerSecond() + shown.hydrogenKilogramsPerSecond() + Arrays.stream(shown.quenchKilogramsPerSecond()).sum();
        return 1 - heavy(CRACKER, ReactorCut.Nozzle.EFFLUENT) * out / (heavy(CRACKER, ReactorCut.Nozzle.FEED) * shown.feedKilogramsPerSecond());
    }

    /** The mass share boiling at {@link TrickleBedUnit#CONVERSION_CUT_KELVIN} or over of what stands at nozzle {@code nozzle} of reactor {@code tag}. */
    private double heavy(String tag, ReactorCut.Nozzle nozzle) {
        var catalog = MaterialRuntime.active();
        var pack = catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog));
        return at(tag, nozzle, (node, model) -> {
            double heavy = 0;
            for (int c = 0; c < model.components().size(); c++) {
                int p = pack.components().indexOf(model.components().get(c));
                if (p >= 0 && pack.properties().get(p) != null && pack.properties().get(p).normalBoilingPoint() >= TrickleBedUnit.CONVERSION_CUT_KELVIN) heavy += moles(node)[c] * model.molecularWeights()[c];
            }
            return heavy / node.state().mass();
        });
    }

    /** What fitting {@code node}'s state holds of each compound, the water last. Its inventory is a buffer of another mass. */
    private static double[] moles(PassiveNetwork.Reservoir node) {
        double[] sum = FluidThermodynamics.phaseMoles(node.state(), 0).clone();
        for (int phase = 1; phase < 3; phase++) {
            double[] held = FluidThermodynamics.phaseMoles(node.state(), phase);
            for (int c = 0; c < sum.length; c++) sum[c] += held[c];
        }
        return sum;
    }

    /**
     * {@code read} of what stands at nozzle {@code nozzle} of reactor {@code tag}; NaN where nothing does. An outlet's own end holds what the reactor gives; an
     * inlet's end is a boundary with no contents of its own, so the fitting ahead of it is read.
     */
    private double at(String tag, ReactorCut.Nozzle nozzle, ToDoubleBiFunction<PassiveNetwork.Reservoir, FluidThermodynamics> read) {
        long id = ReactorCut.identity(tools.fluidId(unit(tag)), nozzle, true);
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var nodes = snapshot.graph().reservoirs();
            for (int n = 0; n < nodes.size(); n++) {
                if (nodes.get(n).id() != id) continue;
                int end = n;
                var stands = nodes.get(n);
                if (nozzle != ReactorCut.Nozzle.EFFLUENT) for (var pipe : snapshot.graph().pipes()) if (pipe.second() == end) stands = nodes.get(pipe.first());
                return stands.empty() || stands.inventory().placeholder() ? Double.NaN : read.applyAsDouble(stands, plant.world.diagnosticModel(snapshot.id()));
            }
        }
        return Double.NaN;
    }

    /** The hydrogen sulfide in the gas both reactors get, by moles, T-502's treated gas; NaN before a first. */
    public double sulfideToReactors() {
        return treatedSulfide();
    }

    /** The oil round R-502, kg/s, and the bleed. */
    public double[] recycled() {
        return new double[]{charged(CRACKER), crossing(UNCONVERTED)};
    }

    /** Whether drum {@code tag}'s body stands within a tenth of its level's set. */
    public boolean atLevel(String tag) {
        return Math.abs(levelPercent(tag, false) / LEVEL - 1) <= .1;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var out = new StringBuilder();
        for (var tag : DRUM_TAGS) out.append(String.format(Locale.ROOT, "%s %.2f bar %.0f C %.1f %%; ", tag, pressure(tag) / 1e5, kelvin(tag) - 273.15, levelPercent(tag, false)));
        out.append(String.format(Locale.ROOT, "boot %.1f %%; K-501 %.4f m3/s %s; P-501 %.4f m3/s %s; P-502 %.4f m3/s %s", levelPercent(TREATER_SEPARATOR, true), driven(TREATER_COMPRESSOR), duty(TREATER_COMPRESSOR),
                driven(CHARGE_PUMP), duty(CHARGE_PUMP), driven(OIL_PUMP), duty(OIL_PUMP)));
        for (var tag : List.of(TREATER, CRACKER)) {
            var shown = cycle(tag);
            var wells = shown == null || shown.readings() == null ? "none" : Arrays.stream(shown.readings().wellKelvin()).mapToObj(k -> String.format(Locale.ROOT, "%.0f", k - 273.15)).toList().toString();
            out.append(String.format(Locale.ROOT, "; %s feed %.2f hydrogen %.3f converting %s wells %s %s", tag, charged(tag), shown == null ? 0 : shown.hydrogenKilogramsPerSecond(), converting(tag), wells,
                    shown == null ? "none" : shown.conditions() + " " + shown.notices()));
        }
        out.append(String.format(Locale.ROOT, "; feed 2 %.0f C charge %.0f C recycle oil 3 %.0f C hydrogen 4 %.0f C; through E-501 %.2f; D-501 H2 %.2f%% NH3 %.1f ppm; kg/s feed %.2f wash %.3f makeup %.4f",
                temperature("feed 2") - 273.15, temperature(CHARGE) - 273.15, temperature(RECYCLE_CHARGE) - 273.15, temperature(CRACKER_HYDROGEN) - 273.15, passing(valves.get(FEED_HEAT).at()),
                100 * gasShare(TREATER_SEPARATOR, "Hydrogen"), 1e6 * gasShare(TREATER_SEPARATOR, "Ammonia"), crossing(FEED), crossing(WASH_WATER), crossing(MAKEUP)));
        out.append(String.format(Locale.ROOT, "; T-501 %s feed %.0f C steam %.3f;", fractionated(), temperature(COLUMN_FEED) - 273.15, crossing(STEAM)));
        for (var stream : outlets()) out.append(String.format(Locale.ROOT, " %s %.4f", stream.toLowerCase(Locale.ROOT), crossing(stream)));
        return out.append(sumps()).append(washing()).append(absorbed()).append(trainStatus()).append("; ").append(hydrogen(List.of(TREATER, CRACKER), List.of(TREATER_SEPARATOR))).toString();
    }

    /** Every stream that leaves the unit, by its name. */
    public List<String> outlets() {
        var out = new ArrayList<>(List.of(RELIEF, LoopAbsorber.PURGE, SOUR_WATER, FLASH_GAS));
        out.addAll(products());
        return out;
    }

    /** What the unit takes less what it gives, kg since its first tick, its fuel gas aside. */
    public double imbalance() {
        double sum = booked(FEED) + booked(WASH_WATER) + booked(MAKEUP) + booked(LoopAbsorber.LEAN) + booked(LoopAbsorber.RICH) + booked(STEAM);
        for (var stream : outlets()) sum += booked(stream);
        return sum;
    }

    /** What the unit keeps, kg, by where: its drums' contents, the accounts at the reactors', the absorber's and the column's ports, and the coke on the catalysts. */
    public Map<String, Double> parts() {
        var out = new LinkedHashMap<String, Double>();
        for (var tag : DRUM_TAGS) out.put(tag, state(tag) == null ? 0 : state(tag).mass());
        var topology = plant.world.powerTopology();
        for (var tag : List.of(TREATER, CRACKER)) {
            var reactor = topology.reactor(tools.fluidId(unit(tag)));
            out.put(tag, reactor == null ? 0 : accounts(reactor.accounts()));
        }
        out.put(ABSORBER.tag(), absorberHeld());
        out.put(COLUMN, columnHeld());
        out.put("coke", coke(TREATER) + coke(CRACKER));
        return out;
    }

    /** The sum of {@link #parts}, kg. */
    public double held() {
        return parts().values().stream().mapToDouble(Double::doubleValue).sum();
    }
}

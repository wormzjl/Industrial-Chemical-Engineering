package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.ReactorCut;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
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
import static net.minecraft.core.Direction.*;

/**
 * U-500, the two-stage hydrocracker, as a plant (batch 2026-12-23-test-world-hydroprocessing, P6): {@link HydroCrackerUnit#SIZED}'s
 * equipment in two rows, each laid west to east in the order the oil passes it, north up. In one row it would be 220 blocks long.
 *
 * <pre>
 *  north; a character is 2 blocks by 4, x from -138, z from -116; m a motor; the gas oil comes from the west
 *
 *                                        A-501
 *                                       ########
 *      P-501 H-501    R-501  E-501 E-504########        D-501
 *     ##    ####    #####   #  ##  ##                   ##
 *     ##    ####    #####   #  ##  ##                   ##       the treating stage
 *     m                                D-502       X-501
 *                              P-502 ##    K-501  ###
 *                                ##  ##    ####m  ###
 *                                m
 *
 *                                 A-502
 *                               ########                       condenser, receiver
 *                               ########
 *         R-502   E-503 E-502 E-506      D-503 D-504 H-503      T-501
 *        ####     #   ##  #              ##   ##   #####          ##
 *        ####     #   ##  #              ##   ##   #####          ##   the cracking stage
 *             H-502
 *         ####             K-502
 *         ####             ###m
 * </pre>
 * The effluents run in the exchangers' shells on their north side, part of each round E-501, E-505 and E-503 through an open bypass; what they
 * heat enters the tubes from the south, where the bundles are drawn. D-501's oil is let down at E-505 and boils in D-502 beside it, which
 * stands on 8 m saddles for P-502's suction: the oil boils at 2 bar and 250 °C. P-502 lifts it to the cracking stage; its start-up line
 * leads the oil off the unit while it still holds nitrogen. All make-up hydrogen enters behind K-502. What that loop leaves over goes
 * through V-503 to D-501's gas, ahead of the purifier: the treating loop lives on it. The make-up holds D-501's pressure, two volumes away.
 *
 * <p>The offsets below are from T-501. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder, or not at all: both loops then
 * run alone, the cracked oil ending in a void behind H-503, which is not fired.
 */
public final class HydroCrackerRig extends HydroUnitRig {
    /** The box: the column's rig reaches 16 cells round its own units. */
    public static final BlockPos BELOW = new BlockPos(-138, 0, -116), ABOVE = new BlockPos(24, 44, 43);
    /** The treating row's offset, south. */
    private static final int TREATING = -80;
    /**
     * The frames' motors, kW, and their base speeds, rpm: the speed each takes its set flow at. K-501 is 2 throws of 0.25 m, 0.0319 m³ a
     * turn, so 0.219 m³/s at 412 rpm; K-502 6 of 0.15 m, 0.0292 m³ a turn, 0.312 m³/s at 642 rpm. On the sheet's pressures they need 7,600
     * and 5,820 N·m. A motor holds its full torque up to its base speed: 9,320 and 7,460 N·m, 1.2 and 1.3 times that. Based at the frames'
     * rated 738 and 873 rpm the same motors give 5,180 and 5,470 N·m, and would stall.
     */
    static final double TREATER_KILOWATTS = 400, TREATER_SPEED = 410, CRACKER_KILOWATTS = 500, CRACKER_SPEED = 640;
    /**
     * The least height, m, of D-502's oil nozzle over P-502's suction. The oil boils, so the height alone feeds the pump: it needs 3.8 m at
     * 0.0334 m³/s, and its suction line takes a part.
     */
    static final int SUCTION_HEAD = 5;
    /** The levels' sets, percent of the drum's height; the water's in a boot, percent of the boot's depth. */
    public static final double LEVEL = 50;
    /**
     * D-501's and D-502's, percent. The first oil passes a cold bed and is led off until it holds no nitrogen. At 50 % the two drums hold 45 t of it, and at half the
     * oil the nitrogen falls by a factor e in 17,000 ticks (measured); at 25 % in 5,000 to 6,400.
     */
    public static final double TREATED_LEVEL = 25;
    /** The shutoff valve on H-502's fuel, and the valve at the column feed's end without a column. */
    static final String FUEL_SHUTOFF = "XV-502", OIL_VALVE = "LV-504";
    /** The heaters' fuel gas lines. */
    static final String FUEL = "FUEL GAS 1", GAS_HEATER_FUEL = "FUEL GAS 2", COLUMN_FUEL = "FUEL GAS 3";
    /** The clean oil's way off the unit while it holds nitrogen; the cracked oil's where no column takes it. */
    public static final String START_UP_OIL = "START-UP OIL", CRACKED_OIL = "CRACKED OIL";
    /** The bypasses of E-501, E-505 and E-503, open lines. */
    static final String FEED_BYPASS = "treated bypass 1", LETDOWN_BYPASS = "treated bypass 2", OIL_BYPASS = "cracked bypass";
    /** The valves of E-501, E-505 and E-503: the effluent each takes; the rest goes round through its open bypass. */
    static final String FEED_HEAT = "EFFLUENT TO E-501", LETDOWN_HEAT = "EFFLUENT TO E-505", OIL_HEAT = "EFFLUENT TO E-503";
    /** T-501's stripping steam, on its rig, and its products by their lines' names there. */
    public static final String STEAM = "steam";
    private static final Map<String, String> PRODUCTS = products();
    /** Every drum the loops hold their oil in. */
    public static final List<String> DRUM_TAGS = List.of(TREATER_SEPARATOR, GAS_DRUM, CRACKER_SEPARATOR, FLASH_DRUM);

    /** Whether the column stands. */
    public final boolean column;
    /** Whether the catalyst is 1,000 h old, with the inlets and the make-up it needs. */
    public final boolean aged;
    private final List<CatalystState> treaterCatalyst, crackerCatalyst;

    private HydroCrackerRig(PlantBuilder plant, CrudeUnitPlant.Rig tools, boolean column, List<CatalystState> treater, List<CatalystState> cracker) {
        super(plant, tools, SIZED);
        this.column = column;
        treaterCatalyst = treater;
        crackerCatalyst = cracker;
        aged = !treater.isEmpty();
    }

    /**
     * The unit with its column at {@code base}, or its two loops alone, on fresh catalyst, or each zone's of R-501 and R-502 in its state of
     * {@code treater} and {@code cracker}, 1,000 h old, where they are not empty; nothing is placed yet.
     */
    public static HydroCrackerRig of(ServerLevel level, BlockPos base, boolean column, List<CatalystState> treater, List<CatalystState> cracker) {
        if (treater.isEmpty() != cracker.isEmpty()) throw new IllegalArgumentException("One reactor aged, one fresh");
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        return new HydroCrackerRig(plant, column ? new CrudeUnitPlant.Rig(plant, options(MaterialRuntime.active(), SIZED)) : new CrudeUnitPlant.Rig(plant), column, List.copyOf(treater), List.copyOf(cracker));
    }

    private static Map<String, String> products() {
        var out = new LinkedHashMap<String, String>();
        out.put(OFF_GAS, "offgas");
        out.put(NAPHTHA, "distillate");
        out.put(COLUMN_WATER, "water");
        out.put(JET, "draw1");
        out.put(DIESEL, "draw2");
        out.put(UNCONVERTED, CrudeUnitPlant.BOTTOMS);
        return Collections.unmodifiableMap(out);
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        if (column) tools.layout(true, true);
        units();
        lines();
        controlled();
        if (column) {
            tools.finish();
            ends.put(STEAM, tools.steam);
            PRODUCTS.forEach((stream, line) -> ends.put(stream, Objects.requireNonNull(tools.ends.get(line), line)));
        }
        install();
        powered(HEATER, TREATER_COOLER, GAS_HEATER, CRACKER_COOLER, COLUMN_HEATER);
        holds(CHARGE_PUMP, FEED_VOLUME);
        holds(OIL_PUMP, OIL_VOLUME);
        holds(TREATER_COMPRESSOR, TREATER_VOLUME);
        holds(CRACKER_COMPRESSOR, CRACKER_VOLUME);
    }

    private void units() {
        // The treating row.
        pump(CHARGE_PUMP, Heading.NORTH, -130, TREATING);
        heater(HEATER, Heading.NORTH, -118, TREATING);
        reactor(TREATER, treater(), Heading.NORTH, -101, TREATING);
        exchanger(FEED_EXCHANGER, Heading.SOUTH, -84, TREATING);
        exchanger(TREAT_GAS_EXCHANGER, Heading.SOUTH, -77, TREATING);
        exchanger(LETDOWN_EXCHANGER, Heading.SOUTH, -68, TREATING);
        cooler(TREATER_COOLER, Heading.NORTH, -59, TREATING - 15);
        drum(TREATER_SEPARATOR, Heading.SOUTH, 4, -36, TREATING);
        purifier(PURIFIER, Heading.NORTH, -46, TREATING + 18);
        compressor(TREATER_COMPRESSOR, Heading.NORTH, TREATER_KILOWATTS, TREATER_SPEED, -60, TREATING + 21);
        drum(GAS_DRUM, Heading.SOUTH, 8, -72, TREATING + 20);
        pump(OIL_PUMP, Heading.NORTH, -80, TREATING + 22);
        int head = CrudeUnitPlant.front(unit(GAS_DRUM), Role.LIQUID_OUTLET, 0).getY() - CrudeUnitPlant.front(unit(OIL_PUMP), Role.SUCTION, 0).getY();
        if (head < SUCTION_HEAD) throw new IllegalStateException("D-502's oil leaves " + head + " m over P-502's suction");
        // The cracking row.
        reactor(CRACKER, cracker(), Heading.NORTH, -128, 0);
        heater(GAS_HEATER, Heading.NORTH, -132, 18);
        exchanger(OIL_EXCHANGER, Heading.SOUTH, -112, 0);
        exchanger(CRACKER_GAS_EXCHANGER, Heading.SOUTH, -104, 0);
        exchanger(PRODUCT_EXCHANGER, Heading.SOUTH, -95, 0);
        cooler(CRACKER_COOLER, Heading.NORTH, -88, -18);
        drum(CRACKER_SEPARATOR, Heading.SOUTH, 4, -66, 0);
        drum(FLASH_DRUM, Heading.SOUTH, 4, -57, 0);
        compressor(CRACKER_COMPRESSOR, Heading.NORTH, CRACKER_KILOWATTS, CRACKER_SPEED, -90, 22);
        heater(COLUMN_HEATER, Heading.NORTH, -47, 0);
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var feed = edge(FEED, generator(), -136, 0, TREATING + 3, EAST, 4);
        var fuel = edge(FUEL, generator(), -114, 0, TREATING - 14, SOUTH, 4);
        var wash = edge(WASH_WATER, generator(), -63, 0, TREATING - 32, SOUTH, 4);
        var startUp = edge(START_UP_OIL, sink(), -84, 0, TREATING + 40, NORTH, 4);
        var drumGas = edge(DRUM_GAS, sink(), -66, 0, TREATING + 40, NORTH, 4);
        var purifierOff = edge(PURIFIER_OFF_GAS, sink(), -45, 0, TREATING + 40, NORTH, 4);
        var purge = edge(PURGE, sink(), -38, 0, TREATING + 40, NORTH, 4);
        var sour = edge(SOUR_WATER, sink(), -32, 0, TREATING + 40, NORTH, 4);
        var gasFuel = edge(GAS_HEATER_FUEL, generator(), -137, 0, 14, EAST, 4);
        var wash2 = edge(WASH_WATER_2, generator(), -92, 0, -30, SOUTH, 4);
        var makeup = edge(MAKEUP, generator(), -98, 0, 40, NORTH, 4);
        var sour2 = edge(SOUR_WATER_2, sink(), -62, 0, 40, NORTH, 4);
        var flash = edge(FLASH_GAS, sink(), -53, 0, 40, NORTH, 4);
        var columnFuel = edge(COLUMN_FUEL, generator(), -42, 0, -14, SOUTH, 4);
        var oilOut = column ? open(tools.feedLine, CrudeUnitPlant.out(plant.column, Role.FEED, 0)) : edge(CRACKED_OIL, sink(), -40, 0, 40, NORTH, 4);

        var suction = lead(CHARGE_PUMP, Role.SUCTION);
        var discharge = lead(CHARGE_PUMP, Role.DISCHARGE);
        var charging = new Fired(HEATER);
        var charge = lead(TREATER, Role.FEED);
        var hydrogen = lead(TREATER, Role.HYDROGEN);
        var quench = lead(TREATER, Role.QUENCH);
        var treated = lead(TREATER, Role.EFFLUENT);
        var feedSides = new Sides(FEED_EXCHANGER);
        var gasSides = new Sides(TREAT_GAS_EXCHANGER);
        var letdownSides = new Sides(LETDOWN_EXCHANGER);
        var coolerIn = lead(TREATER_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(TREATER_COOLER, Role.PROCESS_OUTLET, SOUTH);
        var separatorIn = lead(TREATER_SEPARATOR, Role.SIDE);
        var separatorGas = lead(TREATER_SEPARATOR, Role.VAPOUR_OUTLET);
        var separatorOil = lead(TREATER_SEPARATOR, Role.LIQUID_OUTLET, SOUTH);
        var boot = lead(TREATER_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var purifierIn = lead(PURIFIER, Role.FEED);
        var purified = lead(PURIFIER, Role.PRODUCT);
        var regeneration = lead(PURIFIER, Role.REGENERATION_OUTLET);
        var gasSuction = lead(TREATER_COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(TREATER_COMPRESSOR, Role.DISCHARGE);
        var drumIn = lead(GAS_DRUM, Role.SIDE);
        var drumVapour = lead(GAS_DRUM, Role.VAPOUR_OUTLET);
        var drumOil = lead(GAS_DRUM, Role.LIQUID_OUTLET);
        var oilSuction = lead(OIL_PUMP, Role.SUCTION);
        var oilDischarge = lead(OIL_PUMP, Role.DISCHARGE);

        var cleanCharge = lead(CRACKER, Role.FEED);
        var hydrogen2 = lead(CRACKER, Role.HYDROGEN);
        var quench2 = lead(CRACKER, Role.QUENCH);
        var cracked = lead(CRACKER, Role.EFFLUENT);
        var heating = new Fired(GAS_HEATER);
        var oilSides = new Sides(OIL_EXCHANGER);
        var gasSides2 = new Sides(CRACKER_GAS_EXCHANGER);
        var productSides = new Sides(PRODUCT_EXCHANGER);
        var coolerIn2 = lead(CRACKER_COOLER, Role.PROCESS_INLET);
        var coolerOut2 = lead(CRACKER_COOLER, Role.PROCESS_OUTLET, SOUTH);
        var separatorIn2 = lead(CRACKER_SEPARATOR, Role.SIDE);
        var separatorGas2 = lead(CRACKER_SEPARATOR, Role.VAPOUR_OUTLET);
        var separatorOil2 = lead(CRACKER_SEPARATOR, Role.LIQUID_OUTLET, SOUTH);
        var boot2 = lead(CRACKER_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var gasSuction2 = lead(CRACKER_COMPRESSOR, Role.SUCTION);
        var gasDischarge2 = lead(CRACKER_COMPRESSOR, Role.DISCHARGE);
        var flashIn = lead(FLASH_DRUM, Role.SIDE);
        var flashVapour = lead(FLASH_DRUM, Role.VAPOUR_OUTLET);
        var flashOil = lead(FLASH_DRUM, Role.LIQUID_OUTLET);
        var fractionating = new Fired(COLUMN_HEATER);

        // The treating stage. A line that gives or takes a stream is laid at the wider part's bore from end to end.
        charging.crossover("crossover 1", "feed 2");
        line(CHARGE, charging.out, charge, sized.bore(CHARGE));
        line(TREATED, treated, feedSides.shellIn, sized.bore(TREATED));
        line("treated 4", feedSides.shellOut, gasSides.shellIn, sized.bore("treated 4"));
        line("treated 5", gasSides.shellOut, letdownSides.shellIn, sized.bore("treated 5"));
        line("treated 8", letdownSides.shellOut, coolerIn, sized.bore("treated 8"));
        line("treated 10", coolerOut, separatorIn, sized.bore("treated 10"));
        throttled(FEED_HEAT, FEED_BYPASS, TREATED, "treated 4", sized.bore(FEED_BYPASS), 1);
        throttled(LETDOWN_HEAT, LETDOWN_BYPASS, "treated 5", "treated 8", sized.bore(LETDOWN_BYPASS), 4);
        line(FEED, feed, suction, sized.bore(FEED));
        line("feed 1", discharge, feedSides.tubeIn, sized.bore("feed 1"));
        line("feed 2", feedSides.tubeOut, charging.in, sized.bore("feed 2"));
        line(FUEL, fuel, charging.fuel, fuelBore(HEATER));
        tee(WASH_WATER, wash, "treated 8", false, sized.bore(WASH_WATER));

        // Its gas: the purge and the cracking loop's surplus ahead of the purifier, which feeds the compressor.
        line(PURIFIER_FEED, separatorGas, purifierIn, sized.bore(PURIFIER_FEED));
        line(RECYCLE, purified, gasSuction, sized.bore(RECYCLE));
        line(PURIFIER_OFF_GAS, regeneration, purifierOff, sized.bore(PURIFIER_OFF_GAS));
        line(TREAT_GAS, gasDischarge, gasSides.tubeIn, sized.bore(TREAT_GAS));
        line(TREATER_HYDROGEN, gasSides.tubeOut, hydrogen, sized.bore(TREATER_HYDROGEN));
        tee(TREATER_QUENCH, quench, TREAT_GAS, false, sized.bore(TREATER_QUENCH));
        tee(PURGE, purge, PURIFIER_FEED, true, PURGE_BORE);
        line(SOUR_WATER, boot, sour, sized.bore(SOUR_WATER));

        // Its oil: let down at the exchanger, boiled in D-502, lifted to the cracking stage or led off.
        line("flashing oil 1", separatorOil, letdownSides.tubeIn, sized.bore("flashing oil 1"));
        line(DRUM_FEED, letdownSides.tubeOut, drumIn, sized.bore(DRUM_FEED));
        line(DRUM_GAS, drumVapour, drumGas, sized.bore(DRUM_GAS));
        line(CLEAN_OIL, drumOil, oilSuction, sized.bore(CLEAN_OIL));
        line("clean oil 2", oilDischarge, oilSides.tubeIn, sized.bore("clean oil 2"));
        tee(START_UP_OIL, startUp, "clean oil 2", true, START_UP_BORE);

        // The cracking stage.
        line(CLEAN_CHARGE, oilSides.tubeOut, cleanCharge, sized.bore(CLEAN_CHARGE));
        line(CRACKED, cracked, oilSides.shellIn, sized.bore(CRACKED));
        line("cracked 4", oilSides.shellOut, gasSides2.shellIn, sized.bore("cracked 4"));
        line("cracked 5", gasSides2.shellOut, productSides.shellIn, sized.bore("cracked 5"));
        line("cracked 7", productSides.shellOut, coolerIn2, sized.bore("cracked 7"));
        line("cracked 8", coolerOut2, separatorIn2, sized.bore("cracked 8"));
        throttled(OIL_HEAT, OIL_BYPASS, CRACKED, "cracked 4", OIL_BYPASS_BORE, 1);
        tee(WASH_WATER_2, wash2, "cracked 7", false, sized.bore(WASH_WATER_2));

        // Its gas: the surplus to the treating loop, the rest through the compressor; the make-up, then the quench.
        line(RECYCLE_2, separatorGas2, gasSuction2, sized.bore(RECYCLE_2));
        line(TREAT_GAS_2, gasDischarge2, gasSides2.tubeIn, sized.bore(TREAT_GAS_2));
        heating.crossover("crossover 2", "hydrogen 4");
        line("hydrogen 4", gasSides2.tubeOut, heating.in, sized.bore("hydrogen 4"));
        line(CRACKER_HYDROGEN, heating.out, hydrogen2, sized.bore(CRACKER_HYDROGEN));
        line(GAS_HEATER_FUEL, gasFuel, heating.fuel, fuelBore(GAS_HEATER));
        tee(MAKEUP, makeup, TREAT_GAS_2, true, sized.bore(MAKEUP));
        tee(CRACKER_QUENCH, quench2, TREAT_GAS_2, false, sized.bore(CRACKER_QUENCH));
        line(SOUR_WATER_2, boot2, sour2, sized.bore(SOUR_WATER_2));
        link(BLEED, RECYCLE_2, PURIFIER_FEED, sized.bore(BLEED));

        // The cracked oil: let down into D-504, warmed at E-506 and fired in H-503 for the column.
        line("flashing oil 3", separatorOil2, flashIn, sized.bore("flashing oil 3"));
        line(FLASH_GAS, flashVapour, flash, sized.bore(FLASH_GAS));
        line("product oil 1", flashOil, productSides.tubeIn, sized.bore("product oil 1"));
        // The sheet has two lines of 0.1 m here: one of 0.15 m has their area.
        line("product oil 2", productSides.tubeOut, fractionating.in, PRODUCT_BORE);
        fractionating.crossover("crossover 3", "product oil 1");
        line(COLUMN_FEED, fractionating.out, oilOut, sized.bore(COLUMN_FEED));
        line(COLUMN_FUEL, columnFuel, fractionating.fuel, fuelBore(COLUMN_HEATER));
    }

    /** An exchanger's four runs: the effluent through its shell, eastward out; the tubes from the south. */
    private final class Sides {
        final Lead tubeIn, tubeOut, shellIn, shellOut;

        Sides(String tag) {
            tubeIn = lead(tag, Role.TUBE_INLET, SOUTH);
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
            convection = lead(tag, Role.CONVECTION_OUTLET, DOWN);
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

    /** The valves and what works them (the plan's table of P4a, with what U-300 and U-400 taught). */
    private void controlled() {
        valve(WASH_WATER, WASH_WATER, true, Duty.FLOW, 0);
        valve(WASH_WATER_2, WASH_WATER_2, true, Duty.FLOW, 0);
        valve(MAKEUP, MAKEUP, true, Duty.FLOW, 0);
        valve(START_UP_OIL, START_UP_OIL, true, Duty.FLOW, 0);
        valve(PURGE, PURGE, true, Duty.PRESSURE, TREATER_SEPARATOR_PRESSURE);
        valve(BLEED_VALVE, BLEED, true, Duty.PRESSURE, CRACKER_SEPARATOR_PRESSURE);
        valve(DRUM_GAS, DRUM_GAS, true, Duty.PRESSURE, GAS_DRUM_PRESSURE);
        valve(FLASH_GAS, FLASH_GAS, true, Duty.PRESSURE, FLASH_PRESSURE);
        // The let-downs beside what they fill: what flashes over the valve has a short way.
        valve(TREATER_LETDOWN, "flashing oil 1", false, Duty.LEVEL, 0);
        valve(CRACKER_LETDOWN, "flashing oil 3", false, Duty.LEVEL, 0);
        valve(SOUR_WATER, SOUR_WATER, true, Duty.LEVEL, 0);
        valve(SOUR_WATER_2, SOUR_WATER_2, true, Duty.LEVEL, 0);
        valve(FUEL_SHUTOFF, GAS_HEATER_FUEL, true, Duty.SHUTOFF, 0);
        level(TREATER_SEPARATOR, TREATER_LETDOWN, TREATED_LEVEL);
        level(CRACKER_SEPARATOR, CRACKER_LETDOWN, LEVEL);
        driveLevel(GAS_DRUM, OIL_PUMP, TREATED_LEVEL, -86, TREATING + 28);
        boot(TREATER_SEPARATOR, SOUR_WATER, LEVEL);
        boot(CRACKER_SEPARATOR, SOUR_WATER_2, LEVEL);
        if (column) feedLevel(FLASH_DRUM, LEVEL, -50, 16);
        else {
            valve(OIL_VALVE, COLUMN_FEED, false, Duty.LEVEL, 0);
            level(FLASH_DRUM, OIL_VALVE, LEVEL);
        }
        // Each valve holds the oil out of its exchanger by the effluent it lets through.
        cascade(FEED_HEAT, "feed 2", FEED_PREHEAT, FEED_HEAT_MOST, true, -89, TREATING + 14);
        cascade(LETDOWN_HEAT, DRUM_FEED, GAS_DRUM_TEMPERATURE, LETDOWN_HEAT_MOST, true, -62, TREATING + 14);
        cascade(OIL_HEAT, CLEAN_CHARGE, OIL_INLET, OIL_HEAT_MOST, true, -116, 14);
        refill(MAKEUP, TREATER_SEPARATOR, TREATER_COMPRESSOR, RECYCLE, -104, 30);
        // With no oil R-502 takes its gas's heat, 460 °C: H-502 goes out with the oil's flow.
        trip("Fuel off if the clean oil stops", FUEL_SHUTOFF, "clean oil 2", TRIP_SHARE * CLEAN_KILOGRAMS, -120, 14);
    }

    /**
     * What the drives hold at suction, m³/s: the sheet's 26.4 kg/s of gas oil at 528 K, its 26.1 kg/s of clean oil at 523 K and 2 bar, 1,000
     * mol/s of purified gas at 319 K and 130 bar, 1,550 mol/s of D-503's gas at 318 K and 142 bar.
     */
    static final double FEED_VOLUME = .03393, OIL_VOLUME = .03344, TREATER_VOLUME = .2191, CRACKER_VOLUME = .3121;
    /**
     * The most each exchanger's valve is asked for, kg/s: a little over the most its exchanger needs, fresh or aged, clean or fouled (4.6, 14.9 and 15.1). A loop
     * that may ask for far more than the open valve passes gets no answer to its moves and stays where it is.
     */
    static final double FEED_HEAT_MOST = 6, LETDOWN_HEAT_MOST = 18, OIL_HEAT_MOST = 16;
    /** E-503's bypass, m, for the sheet's 0.15: it takes 0.62 of the effluent, and at 0.15 m an open one took 0.09. */
    static final double OIL_BYPASS_BORE = .2;
    /** The purge's bore, m, over the sheet's 0.05: the start sweeps hot gas through it, as in U-400. The start-up oil's and the column heater's feed's. */
    static final double PURGE_BORE = .1, START_UP_BORE = .15, PRODUCT_BORE = .15;
    /** The two wash waters' sets and the clean oil, kg/s, as the sheet has them. */
    static final double WASH_KILOGRAMS = WASH_FLOW * .01801528, WASH_KILOGRAMS_2 = WASH_FLOW_2 * .01801528, CLEAN_KILOGRAMS = 26.105;
    /** The share of the clean oil's flow under which H-502 goes out: under the half R-502 is run in at, or the start itself would trip it. */
    static final double TRIP_SHARE = .4;

    // ---- the start ------------------------------------------------------------------------------------------------------

    /**
     * The make-up while the loops are filled, kg/s: 35 m/s in its 0.1 m line at 152 bar. D-503 and D-501 hold 24.5 and 65 m³: 243 and
     * 597 kg of hydrogen at their pressures and 45 °C, some 400 and 1,000 online ticks at this flow and time factor 4.
     */
    static final double FILLING = 3;
    /** What the wash waters stand at behind their valves, Pa: over their lines, where the sheet has them under. */
    static final double WASH_SUPPLY = 140e5, WASH_SUPPLY_2 = 150e5;
    /** What the unit's edge takes its products at, Pa: the gases at pressure a fuel gas main, the rest tanks at the ground: D-502 and T-501 stand at 2 and 1.6 bar. */
    static final double MAIN = 3e5, TANK = 1.05e5;
    /** The share of a set a step counts as reached; K the beds may have on gas alone; K H-502 heats the gas to before the oil; K a stream may lack; K the feeds may lack at half load. */
    static final double REACHED = .95, GAS_LIMIT = 503.15, GAS_INLET = 493.15, WITHIN = 10, HALF_LOAD = 25;
    /** The oils' share the start runs the beds in at; the level a drum's pump and the column start at, percent; the start-up valve's set, over all the oil: wide open. */
    static final double START_SHARE = .5, PUMP_START = 35, WIDE = 40;
    /** The level P-502 starts at, percent. After half, the shares of the oil the start goes up in: the whole at once cooled the charge by 90 K, and its nitrogen reached R-502. */
    static final double OIL_PUMP_START = 20, SHARE_STEP = .1;
    /** Online ticks without R-501's hydrogen that stop the fresh oil, a cycle of the reactor (measured: a bed at 461 °C 300 ticks after the loss), and those it has to stand before the oil runs. */
    private static final int SHORT = 100, STANDING = 300;
    /** T-501's start: its feed's share of the design's, what half the oil flashes to, and its side draws' share, for oil a fifth converted. */
    static final double COLUMN_START_FEED = .35, COLUMN_START_DRAWS = .4;
    /** The share R-502 converts, fresh and aged, before T-501's side draws go to their sets. */
    static final double FRESH_CONVERSION = .45, AGED_CONVERSION = .25;
    /** The most organic nitrogen the oil may carry to R-502, kg/kg. */
    static final double NITROGEN_LIMIT = 5e-6;
    private static final String LED_OFF = "P-502 on D-502's level, its oil led off until it holds no nitrogen";
    /** Online ticks a step may stand still. */
    static final int PATIENCE = 6000;

    private final Map<String, FlowStream> streams = new LinkedHashMap<>();

    /** The oil's temperature into R-501, K. */
    public double inlet() {
        return aged ? COKED_INLET : TREATER_INLET;
    }

    /** R-502's hydrogen's, K. */
    public double gasInlet() {
        return aged ? COKED_HYDROGEN_INLET : CRACKER_HYDROGEN_INLET;
    }

    /**
     * What works the make-up once the beds are on gas. All of it enters the cracking loop, and the treating loop lives on that loop's surplus through V-503. So the
     * make-up does not hold D-503, whose bleed it would shut, but D-501, at 130.8 bar: X-501 takes gas from 130.5, the purge opens at 131. A treating loop
     * short of gas asks for more, D-503 rises to its 142 bar, and V-503 passes the rest on. With the purge shut the unit uses 0.97 of the sheet's make-up.
     * Estimated, for the first run to correct: the treating loop takes up 3.3 kg a bar and holds 60 s of K-501's flow outside D-501.
     */
    ControlExamples.Makeup makeup() {
        return new ControlExamples.Makeup(.97 * makeupKilograms(), 4 * makeupKilograms(), 130.8e5, 3.3e-5, TREATER_VOLUME, 9.2, 60, 60);
    }

    double makeupKilograms() {
        return (aged ? COKED_MAKEUP_FLOW : MAKEUP_FLOW) * .00201588;
    }

    /** The supplies at the settled sheet's own streams and the products' voids: the metered ones open behind their shut valves, the feed and the fuel gases shut. */
    public void boundaries() {
        var catalog = MaterialRuntime.active();
        try {
            var body = SheetBody.unpack(simulatorCase());
            var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
            streams.putAll(SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams());
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet of U-500 is refused", e);
        }
        supply(FEED, source(streams.get(FEED)), sized.bore(FEED), false);
        supply(MAKEUP, source(streams.get(MAKEUP)), sized.bore(MAKEUP), true);
        supply(WASH_WATER, new FluidDeviceSpec(1, SUPPLY_TEMPERATURE, WASH_SUPPLY, tools.only(catalog, "Water")), sized.bore(WASH_WATER), true);
        supply(WASH_WATER_2, new FluidDeviceSpec(1, SUPPLY_TEMPERATURE, WASH_SUPPLY_2, tools.only(catalog, "Water")), sized.bore(WASH_WATER_2), true);
        for (var fuel : List.of(Map.entry(FUEL, HEATER), Map.entry(GAS_HEATER_FUEL, GAS_HEATER), Map.entry(COLUMN_FUEL, COLUMN_HEATER)))
            supply(fuel.getKey(), new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, tools.only(catalog, "Methane")), fuelBore(fuel.getValue()), false);
        sink(PURGE, PURGE_BORE, MAIN, tools.only(catalog, "Hydrogen"));
        for (var gas : List.of(PURIFIER_OFF_GAS, FLASH_GAS)) sink(gas, sized.bore(gas), MAIN, tools.only(catalog, "Hydrogen"));
        sink(DRUM_GAS, sized.bore(DRUM_GAS), TANK, tools.only(catalog, "Hydrogen"));
        for (var water : List.of(SOUR_WATER, SOUR_WATER_2)) sink(water, sized.bore(water), TANK, tools.only(catalog, "Water"));
        sink(START_UP_OIL, START_UP_BORE, TANK, shares(CLEAN_OIL));
        if (!column) sink(CRACKED_OIL, sized.bore(COLUMN_FEED), TANK, shares(COLUMN_FEED));
    }

    private double[] shares(String stream) {
        var s = streams.get(stream);
        return Arrays.stream(s.amounts()).map(n -> n / s.total()).toArray();
    }

    private double kelvin(String drum) {
        var held = state(drum);
        return held == null ? Double.NaN : held.temperature();
    }

    private double charged(String reactor) {
        var shown = cycle(reactor);
        return shown == null ? 0 : shown.feedKilogramsPerSecond();
    }

    /**
     * What reactor {@code reactor}'s hydrogen port takes, kg/s of the design's gas {@code design}: by moles, as the beds need it. A compressor takes a volume,
     * and the start's gas is purer than the running loop's, so the same moles of it weigh less.
     */
    private double hydrogenIn(String reactor, String design) {
        var shown = cycle(reactor);
        if (shown == null || !(shown.hydrogenKilogramsPerSecond() > 0)) return 0;
        double molarMass = at(reactor, ReactorCut.Nozzle.HYDROGEN, (node, model) -> node.state().mass() / Arrays.stream(moles(node)).sum());
        return Double.isNaN(molarMass) ? 0 : shown.hydrogenKilogramsPerSecond() / molarMass * streams.get(design).mass() / streams.get(design).total();
    }

    private boolean oilAsked, oilRuns, hydrogen;
    /** The tick R-501's hydrogen came to its flow or left it. */
    private long turned;

    /** The fresh oil asked for or not: it runs as {@link #interlock} lets it. */
    public void feedOil(boolean on) {
        oilAsked = on;
        interlock();
    }

    /**
     * The fresh oil's interlock, called every tick, as every such unit has one (U-400's is {@link HydroResidueRig#interlock}): the oil goes off once K-501's flow or
     * R-501's hydrogen has been short for {@link #SHORT} ticks, and runs once both have stood for {@link #STANDING}. Oil on a bed without hydrogen turns to coke.
     */
    public void interlock() {
        long now = plant.world.onlineTick();
        boolean allowed = driven(TREATER_COMPRESSOR) >= REACHED * TREATER_VOLUME && hydrogenIn(TREATER, TREATER_HYDROGEN) >= REACHED * REACHED * streams.get(TREATER_HYDROGEN).mass();
        if (allowed != hydrogen) {
            hydrogen = allowed;
            turned = now;
        }
        boolean runs = oilAsked && (oilRuns ? hydrogen || now - turned < SHORT : hydrogen && now - turned >= STANDING);
        if (runs == oilRuns) return;
        oilRuns = runs;
        supply(FEED, runs);
        com.wormzjl.icheme.IChemE.LOGGER.info("hydro_cracker interlock t={} oil={} asked={}", now, runs, oilAsked);
    }

    private boolean converting(String reactor) {
        var shown = cycle(reactor);
        return shown != null && shown.converting();
    }

    private double linePressure(String name) {
        var reading = reading(name);
        return reading == null ? 0 : reading.pressure();
    }

    private boolean filled() {
        return pressure(CRACKER_SEPARATOR) >= REACHED * CRACKER_SEPARATOR_PRESSURE && pressure(TREATER_SEPARATOR) >= REACHED * TREATER_SEPARATOR_PRESSURE;
    }

    private boolean cold(String drum) {
        return kelvin(drum) <= SEPARATOR_TEMPERATURE + WITHIN;
    }

    /**
     * The start, in the order a crew takes it. The cracking loop comes first at every turn, since the treating loop lives on its surplus.
     * As in U-300 and U-400 the level controls go on before the hydrogen comes, and each oil only once its own reactor's hydrogen port has its
     * flow. The clean oil leaves the unit until D-502's holds no nitrogen, and only then reaches R-502, whose catalyst is slow to lose it.
     */
    public List<HydroUnitStart.Step> steps() {
        var out = new ArrayList<HydroUnitStart.Step>();
        out.add(new HydroUnitStart.Step("valves, meters, cables and power stand", () -> {
        }, this::ready, this::missing, null, PATIENCE));
        out.add(new HydroUnitStart.Step("every nozzle joined, catalyst in, level controls on", () -> {
            var open = unjoined();
            if (open != null) throw new IllegalStateException(open);
            boundaries();
            cools(TREATER_COOLER, SEPARATOR_TEMPERATURE);
            cools(CRACKER_COOLER, SEPARATOR_TEMPERATURE);
            purifies(PURIFIER, PURIFIER_PRESSURE);
            fill();
            controls();
            arm(false);
            // Open from the first gas: E-505's leg, shut while the wash water ran, held 2.5 t of water and gave it to D-501 at 14 kg/s when its loop opened the valve.
            flow(FEED_HEAT, FEED_HEAT_MOST);
            flow(LETDOWN_HEAT, LETDOWN_HEAT_MOST);
            flow(OIL_HEAT, OIL_HEAT_MOST);
        }, () -> true, () -> "", null, PATIENCE));
        out.add(new HydroUnitStart.Step("the cracking loop filled with hydrogen", () -> flow(MAKEUP, FILLING), () -> pressure(CRACKER_SEPARATOR) >= REACHED * CRACKER_SEPARATOR_PRESSURE, this::status,
                () -> pressure(CRACKER_SEPARATOR) / 1e5, PATIENCE));
        out.add(new HydroUnitStart.Step("the treating loop filled from its surplus, D-503 cold", () -> {
        }, () -> filled() && cold(CRACKER_SEPARATOR), this::status, () -> pressure(TREATER_SEPARATOR) / 1e5, PATIENCE));
        out.add(new HydroUnitStart.Step("wash waters on", () -> {
            flow(WASH_WATER, WASH_KILOGRAMS);
            flow(WASH_WATER_2, WASH_KILOGRAMS_2);
        }, () -> true, this::status, null, PATIENCE));
        // K-502's suction is D-503 itself: what it takes is what it is given.
        out.addAll(HydroUnitStart.compressorBehindPurifier(share -> drive(CRACKER_COMPRESSOR, share * CRACKER_VOLUME, true), () -> driven(CRACKER_COMPRESSOR) / CRACKER_VOLUME, () -> driven(CRACKER_COMPRESSOR) / CRACKER_VOLUME,
                this::filled, this::status, this, PATIENCE));
        out.addAll(HydroUnitStart.compressorBehindPurifier(share -> drive(TREATER_COMPRESSOR, share * TREATER_VOLUME, true), () -> driven(TREATER_COMPRESSOR) / TREATER_VOLUME, () -> product(PURIFIER) / streams.get(RECYCLE).mass(),
                this::filled, this::status, this, PATIENCE));
        // The filling heats D-501's gas by compression, and the surplus enters behind the drum: only the loop's own flow, washed and cooled, sweeps it.
        out.add(new HydroUnitStart.Step("the hot gas swept out of D-501", () -> {
        }, () -> cold(TREATER_SEPARATOR), this::status, () -> -kelvin(TREATER_SEPARATOR), PATIENCE));
        out.add(new HydroUnitStart.Step("beds on gas, at most 230 C, H-502 at 220 C", () -> {
            flow(MAKEUP, makeupKilograms());
            makeup(MAKEUP, makeup());
            tools.fire(unit(GAS_HEATER), GAS_INLET);
            supply(GAS_HEATER_FUEL, true);
        }, () -> hottest(TREATER) <= GAS_LIMIT && hottest(CRACKER) <= GAS_LIMIT && temperature(CRACKER_HYDROGEN) >= GAS_INLET - WITHIN, this::status, () -> temperature(CRACKER_HYDROGEN), PATIENCE));
        int gas = out.size();
        out.add(HydroUnitStart.hydrogenBeforeOil(() -> hydrogenIn(TREATER, TREATER_HYDROGEN), () -> REACHED * streams.get(TREATER_HYDROGEN).mass(), this::status, this, PATIENCE));
        out.add(new HydroUnitStart.Step("half the gas oil through R-501", () -> {
            feedOil(true);
            drive(CHARGE_PUMP, START_SHARE * FEED_VOLUME, true);
        }, () -> charged(TREATER) >= REACHED * START_SHARE * streams.get(FEED).mass(), this::status, () -> charged(TREATER), PATIENCE));
        out.add(new HydroUnitStart.Step("H-501 at its set, R-501 converting, its feed warm", () -> {
            tools.fire(unit(HEATER), inlet());
            supply(FUEL, true);
            cascades(true);
        }, () -> temperature(CHARGE) >= inlet() - WITHIN && converting(TREATER) && temperature("feed 2") >= FEED_PREHEAT - HALF_LOAD, this::status, () -> temperature("feed 2"), PATIENCE));
        out.add(new HydroUnitStart.Step("oil in D-502 for P-502", () -> {
        }, () -> levelPercent(GAS_DRUM, false) >= OIL_PUMP_START, this::status, () -> filling(TREATER_SEPARATOR) + filling(GAS_DRUM), PATIENCE));
        out.add(new HydroUnitStart.Step(LED_OFF, () -> {
            flow(START_UP_OIL, WIDE);
            drive(OIL_PUMP, START_SHARE * OIL_VOLUME, true);
            driveLevels(true);
        }, HydroUnitStart.standing(this, () -> bound(GAS_DRUM, "nitrogen") <= NITROGEN_LIMIT && kelvin(GAS_DRUM) >= GAS_DRUM_TEMPERATURE - HALF_LOAD), this::status, () -> -1e6 * bound(GAS_DRUM, "nitrogen"), PATIENCE));
        out.add(HydroUnitStart.hydrogenBeforeOil(() -> hydrogenIn(CRACKER, CRACKER_HYDROGEN), () -> REACHED * streams.get(CRACKER_HYDROGEN).mass(), this::status, this, PATIENCE));
        out.add(new HydroUnitStart.Step("half the oil through R-502", () -> flow(START_UP_OIL, 0), HydroUnitStart.standing(this, () -> charged(CRACKER) >= REACHED * START_SHARE * CLEAN_KILOGRAMS), this::status, () -> charged(CRACKER), PATIENCE));
        out.add(new HydroUnitStart.Step("H-502 at its set, R-502 converting", () -> tools.fire(unit(GAS_HEATER), gasInlet()),
                HydroUnitStart.standing(this, () -> temperature(CRACKER_HYDROGEN) >= gasInlet() - WITHIN && converting(CRACKER)), this::status, () -> temperature(CRACKER_HYDROGEN), PATIENCE));
        if (column) {
            out.add(new HydroUnitStart.Step("oil in D-504 for T-501, its pumps' drives armed, the column complete", () -> {
            }, () -> levelPercent(FLASH_DRUM, false) >= PUMP_START && tools.complete() && tools.prepareColumnDrives(), () -> status() + " " + plant.faults(), () -> levelPercent(FLASH_DRUM, false), PATIENCE));
            out.add(new HydroUnitStart.Step("T-501 runs on the cracked oil, H-503 at its set", () -> {
                String[] refused = {null};
                // At what half the oil gives it: at its design's feed it emptied D-504 in 600 ticks.
                columnSets(COLUMN_START_FEED, COLUMN_START_DRAWS);
                tools.start(refused);
                if (refused[0] != null) throw new IllegalStateException(refused[0]);
                tools.fire(unit(COLUMN_HEATER), COLUMN_INLET);
                supply(COLUMN_FUEL, true);
            }, () -> tools.past() && tools.fed() && temperature(COLUMN_FEED) >= COLUMN_INLET - WITHIN, this::status, () -> temperature(COLUMN_FEED), PATIENCE));
            out.add(new HydroUnitStart.Step("T-501's feed on D-504's level", () -> feedLevels(true), () -> atLevel(FLASH_DRUM), this::status, () -> levelPercent(FLASH_DRUM, false), PATIENCE));
            // A loop takes a column's feed below its set, never over it: from here on the level alone says what T-501 takes.
            out.add(new HydroUnitStart.Step("T-501's feed set at its design's", () -> columnSets(1, COLUMN_START_DRAWS), () -> true, this::status, null, PATIENCE));
        }
        for (int step = 1; START_SHARE + step * SHARE_STEP < 1 + 1e-9; step++) {
            double share = START_SHARE + step * SHARE_STEP;
            out.add(new HydroUnitStart.Step(String.format(Locale.ROOT, "%.0f %% of the oil", 100 * share), () -> drive(CHARGE_PUMP, share * FEED_VOLUME, true),
                    HydroUnitStart.standing(this, () -> charged(TREATER) >= REACHED * share * streams.get(FEED).mass() && atLevel(GAS_DRUM)
                            && temperature(CHARGE) >= inlet() - WITHIN && bound(GAS_DRUM, "nitrogen") <= NITROGEN_LIMIT),
                    this::status, () -> charged(CRACKER), PATIENCE));
        }
        out.add(new HydroUnitStart.Step("H-502's trip armed, the preheat at its set", () -> arm(true), () -> Math.abs(temperature("feed 2") - FEED_PREHEAT) <= WITHIN, this::status, () -> -Math.abs(temperature("feed 2") - FEED_PREHEAT), PATIENCE));
        if (column) {
            // The draws are a share of the feed: asked for at 9 % converted, T-501 refused them, and asks for a refused set again only once it is changed.
            out.add(new HydroUnitStart.Step("R-502's conversion up, for T-501's side draws", () -> {
            }, HydroUnitStart.standing(this, () -> conversion() >= (aged ? AGED_CONVERSION : FRESH_CONVERSION)), this::status, this::conversion, PATIENCE));
            out.add(new HydroUnitStart.Step("T-501's side draws at their sets", () -> columnSets(1, 1), HydroUnitStart.standing(this, () -> tools.past()), this::status, null, PATIENCE));
        }
        out.add(new HydroUnitStart.Step("levels at their sets", () -> {
        }, () -> DRUM_TAGS.stream().allMatch(this::atLevel) && Math.abs(pressure(TREATER_SEPARATOR) / TREATER_SEPARATOR_PRESSURE - 1) <= .02 && Math.abs(pressure(CRACKER_SEPARATOR) / CRACKER_SEPARATOR_PRESSURE - 1) <= .02,
                this::status, () -> DRUM_TAGS.stream().mapToDouble(tag -> -Math.abs(levelPercent(tag, false) - level(tag))).sum(), PATIENCE));
        // The fresh oil's interlock works from the hydrogen's step on.
        for (int i = gas; i < out.size(); i++) {
            var step = out.get(i);
            out.set(i, new HydroUnitStart.Step(step.name(), step.act(), () -> {
                interlock();
                return step.reached().getAsBoolean();
            }, step.missing(), step.progress(), step.patience()));
        }
        return out;
    }

    /** The steps of {@link #steps} that bring up the treating stage: both loops on hydrogen, R-501 on half its oil, and that oil led off after D-502 until it holds no nitrogen. */
    public List<HydroUnitStart.Step> treatingSteps() {
        var out = steps();
        for (int i = 0; i < out.size(); i++) if (out.get(i).name().equals(LED_OFF)) return List.copyOf(out.subList(0, i + 1));
        throw new IllegalStateException("No step " + LED_OFF);
    }

    /**
     * P-502 off, as when it fails, or on again on D-502's level. Off, D-502 takes R-501's oil: from 25 % it fills to some 60 % in 240 s of the process. H-502's
     * trip answers by itself, and stays out until {@link #relight}.
     */
    public void oilPump(boolean on) {
        if (!on) driveLevels(false);
        drive(OIL_PUMP, OIL_VOLUME, on);
        if (on) driveLevels(true);
    }

    /** Whether the clean oil flows again, so that H-502 may burn. */
    public boolean oilBack() {
        return charged(CRACKER) >= START_SHARE * CLEAN_KILOGRAMS;
    }

    /** Whether R-502's last cycle took less oil than the share under which H-502's trip shuts its fuel: the bed is on gas alone, or was for most of the cycle. */
    public boolean onGasAlone() {
        return charged(CRACKER) < TRIP_SHARE * CLEAN_KILOGRAMS;
    }

    /** The trip on H-502's fuel reset, as an operator does once the clean oil flows. */
    public void relight() {
        arm(false);
        arm(true);
    }

    /** What H-502 burns, kg/s. */
    public double gasFired() {
        return crossing(GAS_HEATER_FUEL);
    }

    /** Adds to {@code out} what report {@code n} finds wrong with T-501: it runs on a solved table and turns no feed away. */
    public void columnMisses(int n, List<String> out) {
        tools.report(n);
        // A solve pending (OFF_TABLE) is a running column's own: the level loop moves its feed, and it runs on its last table meanwhile.
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        if (view == null || view.phase() != com.wormzjl.icheme.science.plant.column.OperationView.Phase.RUNNING || view.refused()
                || view.conditions().stream().anyMatch(c -> c.condition() == com.wormzjl.icheme.science.plant.column.Condition.PASSING)) out.add(COLUMN + " " + fractionated());
    }

    /**
     * T-501's feed at {@code feed} of its design's and its side draws at {@code draws} of theirs, as its Operation tab sets them. A draw is a share of the feed:
     * oil that is little converted holds less jet and diesel than the sheet's, and the trays under a draw that takes more than comes run dry.
     */
    private void columnSets(double feed, double draws) {
        var view = Objects.requireNonNull(com.wormzjl.icheme.runtime.assembly.AssemblyService.operation(plant.level, plant.column.origin(), null));
        var s = view.setpoints();
        if (designDraws == null) designDraws = s.drawsPerFeed();
        var values = new ArrayList<>(List.of(feed * s.designFeedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed()));
        for (double v : s.steamPerFeed()) values.add(v);
        for (double v : designDraws) values.add(draws * v);
        for (double v : s.pumparoundsPerFeed()) values.add(v);
        var refused = com.wormzjl.icheme.runtime.assembly.AssemblyService.setpoints(plant.level, plant.column.origin(), values);
        if (refused != null) throw new IllegalStateException(COLUMN + "'s sets: " + refused);
    }

    private double[] designDraws;

    private String fractionated() {
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        return view == null ? "stands" : view.phase() + " " + view.conditions().stream().map(c -> c.condition().name()).toList() + (view.refused() ? " REFUSED " + view.engine() : "");
    }

    /** Both reactors' catalyst: fresh, or each zone's in its aged state. */
    public void fill() {
        fill(TREATER, treater(), treaterCatalyst);
        fill(CRACKER, cracker(), crackerCatalyst);
    }

    private void fill(String tag, ReactorDesign design, List<CatalystState> states) {
        load(tag, design, states.isEmpty() ? Collections.nCopies(design.zones().size(), HydroCatalysts.LOADED) : states);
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

    /** The hydrogen sulfide in the gas R-501 gets, by moles, from X-501's readings, and in what K-502 gives R-502, which is D-503's gas; NaN before a first. */
    public double[] sulfideToReactors() {
        return new double[]{sulfideOut(PURIFIER), gasShare(CRACKER_SEPARATOR, "HydrogenSulfide")};
    }

    /** What passes from the cracking loop to the treating loop, kg/s. */
    public double bled() {
        return passing(valves.get(BLEED_VALVE).at());
    }

    /** What K-501 takes, and K-502, as shares of their flows. */
    public double[] recycled() {
        return new double[]{driven(TREATER_COMPRESSOR) / TREATER_VOLUME, driven(CRACKER_COMPRESSOR) / CRACKER_VOLUME};
    }

    /** How far drum {@code tag} has filled towards its level's set, percent: a drum ahead fills before the next one gets anything. */
    private double filling(String tag) {
        double level = levelPercent(tag, false);
        return level > 0 ? Math.min(level, level(tag)) : 0;
    }

    private static double level(String tag) {
        return tag.equals(TREATER_SEPARATOR) || tag.equals(GAS_DRUM) ? TREATED_LEVEL : LEVEL;
    }

    /** Whether drum {@code tag}'s body stands within a tenth of its level's set. */
    public boolean atLevel(String tag) {
        return Math.abs(levelPercent(tag, false) / level(tag) - 1) <= .1;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var out = new StringBuilder();
        for (var tag : DRUM_TAGS) out.append(String.format(Locale.ROOT, "%s %.2f bar %.0f C %.1f %%; ", tag, pressure(tag) / 1e5, kelvin(tag) - 273.15, levelPercent(tag, false)));
        out.append(String.format(Locale.ROOT, "boots %.1f %.1f %%; K-502 %.4f m3/s %s; K-501 %.4f m3/s %s; P-501 %.4f m3/s %s; P-502 %.4f m3/s %s", levelPercent(TREATER_SEPARATOR, true), levelPercent(CRACKER_SEPARATOR, true),
                driven(CRACKER_COMPRESSOR), duty(CRACKER_COMPRESSOR), driven(TREATER_COMPRESSOR), duty(TREATER_COMPRESSOR), driven(CHARGE_PUMP), duty(CHARGE_PUMP), driven(OIL_PUMP), duty(OIL_PUMP)));
        for (var tag : List.of(TREATER, CRACKER)) {
            var shown = cycle(tag);
            var wells = shown == null || shown.readings() == null ? "none" : Arrays.stream(shown.readings().wellKelvin()).mapToObj(k -> String.format(Locale.ROOT, "%.0f", k - 273.15)).toList().toString();
            out.append(String.format(Locale.ROOT, "; %s feed %.2f hydrogen %.3f converting %s wells %s %s", tag, charged(tag), cycle(tag) == null ? 0 : cycle(tag).hydrogenKilogramsPerSecond(), converting(tag), wells, shown == null ? "none" : shown.conditions() + " " + shown.notices()));
        }
        out.append(String.format(Locale.ROOT, "; feed 2 %.0f C charge %.0f C D-502's feed %.0f C clean oil 3 %.0f C hydrogen 5 %.0f C; bypasses (through E-501, E-505, E-503) %.2f %.2f %.2f; D-502 N %.3f ppm; D-503 H2 %.2f%% NH3 %.1f ppm; D-501 H2 %.2f%%; kg/s feed %.2f wash %.3f %.3f makeup %.4f bleed %.3f",
                temperature("feed 2") - 273.15, temperature(CHARGE) - 273.15, temperature(DRUM_FEED) - 273.15, temperature(CLEAN_CHARGE) - 273.15, temperature(CRACKER_HYDROGEN) - 273.15,
                passing(valves.get(FEED_HEAT).at()), passing(valves.get(LETDOWN_HEAT).at()), passing(valves.get(OIL_HEAT).at()), 1e6 * bound(GAS_DRUM, "nitrogen"), 100 * gasShare(CRACKER_SEPARATOR, "Hydrogen"),
                1e6 * gasShare(CRACKER_SEPARATOR, "Ammonia"), 100 * gasShare(TREATER_SEPARATOR, "Hydrogen"), crossing(FEED), crossing(WASH_WATER), crossing(WASH_WATER_2), crossing(MAKEUP), passing(valves.get(BLEED_VALVE).at())));
        if (column) out.append(String.format(Locale.ROOT, "; T-501 %s feed %.0f C steam %.3f;", fractionated(), temperature(COLUMN_FEED) - 273.15, crossing(STEAM)));
        for (var stream : outlets()) out.append(String.format(Locale.ROOT, " %s %.4f", stream.toLowerCase(Locale.ROOT), crossing(stream)));
        var page = plant.world.view(tools.fluidId(unit(PURIFIER)));
        if (page != null && page.purifier() != null) out.append(String.format(Locale.ROOT, "; X-501 line %.2f bar %s feed %.3f product %.3f off gas %.4f", linePressure(RECYCLE) / 1e5, page.status(), page.purifier().feed(), page.purifier().product(), page.purifier().offGas()));
        return out.toString();
    }

    /** Every stream that leaves the unit, by its name. */
    public List<String> outlets() {
        var out = new ArrayList<>(List.of(PURGE, PURIFIER_OFF_GAS, SOUR_WATER, DRUM_GAS, START_UP_OIL, SOUR_WATER_2, FLASH_GAS));
        if (column) out.addAll(PRODUCTS.keySet());
        else out.add(CRACKED_OIL);
        return out;
    }

    /** What the unit takes less what it gives, kg since its first tick, its fuel gas aside. */
    public double imbalance() {
        double sum = booked(FEED) + booked(WASH_WATER) + booked(WASH_WATER_2) + booked(MAKEUP) + (column ? booked(STEAM) : 0);
        for (var stream : outlets()) sum += booked(stream);
        return sum;
    }

    /** What the unit keeps, kg, by where: its drums' contents, the accounts at the reactors', the purifier's and the column's ports, and the coke on the catalysts. */
    public Map<String, Double> parts() {
        var out = new LinkedHashMap<String, Double>();
        for (var tag : DRUM_TAGS) out.put(tag, state(tag) == null ? 0 : state(tag).mass());
        var topology = plant.world.powerTopology();
        for (var tag : List.of(TREATER, CRACKER)) {
            var reactor = topology.reactor(tools.fluidId(unit(tag)));
            out.put(tag, reactor == null ? 0 : accounts(reactor.accounts()));
        }
        var purifier = topology.purifier(tools.fluidId(unit(PURIFIER)));
        out.put(PURIFIER, purifier == null ? 0 : accounts(purifier.accounts()));
        if (column) out.put(COLUMN, columnHeld());
        out.put("coke", coke(TREATER) + coke(CRACKER));
        return out;
    }

    /** The sum of {@link #parts}, kg. */
    public double held() {
        return parts().values().stream().mapToDouble(Double::doubleValue).sum();
    }
}

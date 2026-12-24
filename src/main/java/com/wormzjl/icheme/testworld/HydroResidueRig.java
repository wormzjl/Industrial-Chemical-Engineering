package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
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

import static com.wormzjl.icheme.testworld.HydroResidueUnit.*;
import static net.minecraft.core.Direction.*;

/**
 * U-400, the residue hydrotreater, as a plant (batch 2026-12-23-test-world-hydroprocessing, P5): {@link HydroResidueUnit#SIZED}'s
 * equipment laid west to east in the order the oil passes it, north up, the spawn on the north.
 *
 * <pre>
 *  north, the spawn's side; a character is 2 blocks by 4, x from 0, z from -30; m a motor; the residue comes from the west
 *                                       wash
 *                                        |
 *                                           A-401                steam    A-402
 *             fuel gas                     ##########              |      ###
 *               |                          ##########              |      ###
 *               |                          ##########              |      ###
 *     P-401  H-401    R-401  E-401 E-402              D-402 D-403  | D-405###  D-406
 *      ##    #####    #####   #   #    ##              ##   ##   ##  ##        ##
 *      ##    #####    #####   #   #    ##              ##   ##   ##  ##        ##
 *      m     #####    #####       #    ##              ##   ##  D-404          ##
 *                                     D-401                                       P-402
 *                                            K-401   X-401                         m#
 *                                            #####  ###                            m
 *                                            #mm##  ###
 *                                             mm    ###
 *
 *                                        |          |   | |      |    |     |   |    |
 *                                       X-401 off gas     sour fuel oil     off gas  distillate
 *                                  make-up          purge        flash gas      water
 * </pre>
 * The effluent runs in the exchangers' shells on their north side, part of it round E-401 through its bypass; the residue and the
 * hydrogen enter their tubes from the south, where the bundles are drawn. D-401 parts the effluent hot. Its gas takes the wash water, is
 * cooled into D-402, gives the purge, passes the purifier X-401 to K-401, goes back west, takes the make-up, then gives the quench.
 * Each separator's oil is let down into a drum of its own, D-403 and D-404; both oils join the steam on its way into D-405, whose oil is the
 * fuel oil. D-405's vapour and D-403's gas are condensed in A-402 into D-406; its oil leaves on P-402. No drum here stands above another:
 * every oil is moved by the pressure it is let down from, but the distillate, for which D-406 stands on 4 m legs; A-402 is over it, so the condensate runs down.
 */
public final class HydroResidueRig extends HydroUnitRig {
    /** The box. */
    public static final BlockPos BELOW = new BlockPos(-2, 0, -34), ABOVE = new BlockPos(170, 44, 43);
    /**
     * The recycle compressor's motor, kW, and its base speed, rpm: the speed the frame takes its set flow at (0.01885 m³ a turn, so
     * 0.189 m³/s at 601 rpm). At the sheet's 16 bar of rise the frame takes 375 kW, 5,960 N·m. A motor holds its full torque up to its base
     * speed: 450 kW based at 600 rpm gives 7,160 N·m; based at the frame's rated 800 rpm, 5,370 N·m, and it would stall.
     */
    static final double COMPRESSOR_KILOWATTS = 450, COMPRESSOR_SPEED = 600;
    /** The levels' sets, percent of the drum's height; the water's in a boot, percent of the boot's depth. */
    public static final double LEVEL = 50;
    /**
     * D-402's set, percent of its height: 0.3 m, some 3 m³, 20 minutes of the 1.8 kg/s of oil it lets down. The drum is sized by its gas;
     * half full it would take three hours of process time to fill, while the catalyst ages.
     */
    private static final double COLD_LEVEL = 10;
    /**
     * X-401's product, Pa: the sheet has it a bar under D-402, and it takes gas from half a bar over its product, so D-401 and D-402 could give the
     * loop nothing. In a feed outage the reactor gives its gas back some 50 kg later than before, K-401's suction ran down to 78 bar and the loop
     * stood still beside 600 kg of gas (measured 2026-12-24). Here the drums may fall 7.5 bar, some 50 kg, and K-401 has the displacement and the power for it.
     */
    private static final double PRODUCT_PRESSURE = 137e5;
    /** The fuel oil's level valve; the pressure valves of the two flashes' gas are the sheet's V-404 and the lines' own. */
    static final String FUEL_OIL_VALVE = "LV-405";
    /** The heater's fuel gas line. */
    static final String FUEL = "FUEL GAS";
    /** The products by their lines' names, and the unit's other outlets. */
    private static final List<String> OILS = List.of(FUEL_OIL, DISTILLATE), OUTLETS = List.of(PURGE, PURIFIER_OFF_GAS, SOUR_WATER, FLASH_GAS, FUEL_OIL, OFF_GAS, OVERHEAD_WATER, DISTILLATE);
    /** Every drum, for the unit's inventory. */
    public static final List<String> DRUM_TAGS = List.of(HOT_SEPARATOR, COLD_SEPARATOR, HOT_FLASH, COLD_FLASH, STEAM_FLASH, OVERHEAD_DRUM);

    /** Whether the catalyst is 1,000 h old, with the inlet and the make-up it needs. */
    public final boolean aged;
    private final List<CatalystState> catalyst;

    private HydroResidueRig(PlantBuilder plant, List<CatalystState> catalyst) {
        super(plant, new CrudeUnitPlant.Rig(plant), SIZED);
        this.catalyst = catalyst;
        aged = !catalyst.isEmpty();
    }

    /** The unit at {@code base}, on fresh catalyst, or each zone's in its state of {@code aged}, 1,000 h old, where it is not empty; nothing is placed yet. */
    public static HydroResidueRig of(ServerLevel level, BlockPos base, List<CatalystState> aged) {
        return new HydroResidueRig(ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE), List.copyOf(aged));
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        units();
        lines();
        controlled();
        install();
        powered(HEATER, GAS_COOLER, OVERHEAD_COOLER);
        holds(CHARGE_PUMP, FEED_VOLUME);
        holds(COMPRESSOR, RECYCLE_VOLUME);
        holds(DISTILLATE_PUMP, DISTILLATE_VOLUME);
    }

    private void units() {
        pump(CHARGE_PUMP, Heading.NORTH, 10, 0);
        heater(HEATER, Heading.NORTH, 22, 0);
        reactor(REACTOR, HydroResidueUnit.reactor(), Heading.NORTH, 40, 0);
        // The exchangers' channels to the south: the effluent runs in their shells on the north, what it heats on the south.
        exchanger(FEED_EXCHANGER, Heading.SOUTH, 57, 0);
        exchanger(HYDROGEN_EXCHANGER, Heading.SOUTH, 65, 0);
        drum(HOT_SEPARATOR, Heading.SOUTH, 4, 74, 0);
        cooler(GAS_COOLER, Heading.NORTH, 83, -16);
        drum(COLD_SEPARATOR, Heading.SOUTH, 4, 107, 0);
        purifier(PURIFIER, Heading.NORTH, 100, 18);
        compressor(COMPRESSOR, Heading.NORTH, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, 86, 21);
        drum(HOT_FLASH, Heading.SOUTH, 4, 117, 0);
        standing(COLD_FLASH, Heading.NORTH, 3, 126, 0);
        standing(STEAM_FLASH, Heading.NORTH, 3, 135, 0);
        // The condenser over its drum: the condensate runs down.
        cooler(OVERHEAD_COOLER, Heading.NORTH, 12, 144, -18);
        drum(OVERHEAD_DRUM, Heading.SOUTH, 4, 155, 0);
        pump(DISTILLATE_PUMP, Heading.NORTH, 163, 15);
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var feed = edge(FEED, generator(), 0, 0, 3, EAST, 4);
        var fuel = edge(FUEL, generator(), 28, 0, -14, SOUTH, 4);
        var wash = edge(WASH_WATER, generator(), 79, 0, -32, SOUTH, 4);
        var steam = edge(STEAM, generator(), 131, 0, -20, SOUTH, 4);
        var makeup = edge(MAKEUP, generator(), 78, 0, 40, NORTH, 4);
        var purifierOff = edge(PURIFIER_OFF_GAS, sink(), 101, 0, 40, NORTH, 4);
        var purge = edge(PURGE, sink(), 109, 0, 40, NORTH, 4);
        var sour = edge(SOUR_WATER, sink(), 113, 0, 40, NORTH, 4);
        var flash = edge(FLASH_GAS, sink(), 127, 0, 40, NORTH, 4);
        var fuelOil = edge(FUEL_OIL, sink(), 137, 0, 40, NORTH, 4);
        var offGas = edge(OFF_GAS, sink(), 149, 0, 40, NORTH, 4);
        var overheadWater = edge(OVERHEAD_WATER, sink(), 157, 0, 40, NORTH, 4);
        var distillate = edge(DISTILLATE, sink(), 167, 0, 40, NORTH, 4);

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
        var effluent = lead(REACTOR, Role.EFFLUENT);
        var feedIn = lead(FEED_EXCHANGER, Role.TUBE_INLET, SOUTH);
        var feedOut = lead(FEED_EXCHANGER, Role.TUBE_OUTLET);
        var feedShellIn = lead(FEED_EXCHANGER, Role.SHELL_INLET);
        var feedShellOut = lead(FEED_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var gasIn = lead(HYDROGEN_EXCHANGER, Role.TUBE_INLET, SOUTH);
        var gasOut = lead(HYDROGEN_EXCHANGER, Role.TUBE_OUTLET);
        var gasShellIn = lead(HYDROGEN_EXCHANGER, Role.SHELL_INLET);
        var gasShellOut = lead(HYDROGEN_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var hotIn = lead(HOT_SEPARATOR, Role.SIDE);
        var hotGas = lead(HOT_SEPARATOR, Role.VAPOUR_OUTLET, UP);
        var hotOil = lead(HOT_SEPARATOR, Role.LIQUID_OUTLET);
        var coolerIn = lead(GAS_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(GAS_COOLER, Role.PROCESS_OUTLET, SOUTH);
        var coldIn = lead(COLD_SEPARATOR, Role.SIDE);
        var coldGas = lead(COLD_SEPARATOR, Role.VAPOUR_OUTLET);
        var coldOil = lead(COLD_SEPARATOR, Role.LIQUID_OUTLET, SOUTH);
        var coldBoot = lead(COLD_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var purifierIn = lead(PURIFIER, Role.FEED);
        var purified = lead(PURIFIER, Role.PRODUCT);
        var regeneration = lead(PURIFIER, Role.REGENERATION_OUTLET);
        var gasSuction = lead(COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(COMPRESSOR, Role.DISCHARGE);
        var hotFlashIn = lead(HOT_FLASH, Role.SIDE);
        var hotFlashGas = lead(HOT_FLASH, Role.VAPOUR_OUTLET);
        var hotFlashOil = lead(HOT_FLASH, Role.LIQUID_OUTLET);
        var coldFlashIn = lead(COLD_FLASH, Role.SIDE);
        var coldFlashGas = lead(COLD_FLASH, Role.VAPOUR_OUTLET);
        var coldFlashOil = lead(COLD_FLASH, Role.LIQUID_OUTLET);
        var steamFlashIn = lead(STEAM_FLASH, Role.SIDE);
        var steamFlashGas = lead(STEAM_FLASH, Role.VAPOUR_OUTLET);
        var steamFlashOil = lead(STEAM_FLASH, Role.LIQUID_OUTLET);
        var overheadIn = lead(OVERHEAD_COOLER, Role.PROCESS_INLET);
        var overheadOut = lead(OVERHEAD_COOLER, Role.PROCESS_OUTLET, SOUTH);
        var overheadDrumIn = lead(OVERHEAD_DRUM, Role.SIDE);
        var overheadGas = lead(OVERHEAD_DRUM, Role.VAPOUR_OUTLET);
        var overheadOil = lead(OVERHEAD_DRUM, Role.LIQUID_OUTLET);
        var overheadBoot = lead(OVERHEAD_DRUM, Role.BOOT_DRAIN, EAST);
        var distillateIn = lead(DISTILLATE_PUMP, Role.SUCTION);
        var distillateOut = lead(DISTILLATE_PUMP, Role.DISCHARGE);

        line("crossover", convectionOut, radiantIn, sized.bore("feed 2"));
        line(CHARGE, radiantOut, charge, sized.bore(CHARGE));
        line(EFFLUENT, effluent, feedShellIn, sized.bore(EFFLUENT));
        line("effluent 4", feedShellOut, gasShellIn, sized.bore("effluent 4"));
        line("effluent 5", gasShellOut, hotIn, sized.bore("effluent 5"));
        bypass(BYPASS, EFFLUENT, "effluent 4", BYPASS_BORE);
        line(FEED, feed, suction, sized.bore(FEED));
        line("feed 1", discharge, feedIn, sized.bore("feed 1"));
        line("feed 2", feedOut, convectionIn, sized.bore("feed 2"));
        line(FUEL, fuel, burners, Objects.requireNonNull(sized.fires().get(HEATER)).fuelBore());

        // A line that gives or takes a stream is laid at the wider part's bore from end to end.
        line("hot gas 1", hotGas, coolerIn, sized.bore("hot gas 1"));
        line("hot gas 3", coolerOut, coldIn, sized.bore("hot gas 3"));
        tee(WASH_WATER, wash, "hot gas 1", false, sized.bore(WASH_WATER));

        // The gas: the purge ahead of the purifier, which feeds the compressor; on its discharge the make-up, then the quench.
        line(PURIFIER_FEED, coldGas, purifierIn, sized.bore(PURIFIER_FEED));
        line(RECYCLE, purified, gasSuction, sized.bore(RECYCLE));
        line(PURIFIER_OFF_GAS, regeneration, purifierOff, sized.bore(PURIFIER_OFF_GAS));
        line(TREAT_GAS, gasDischarge, gasIn, sized.bore(TREAT_GAS));
        line(HYDROGEN, gasOut, hydrogen, sized.bore(HYDROGEN));
        tee(PURGE, purge, PURIFIER_FEED, true, PURGE_BORE);
        tee(MAKEUP, makeup, TREAT_GAS, true, sized.bore(MAKEUP));
        tee(QUENCH, quench, TREAT_GAS, false, sized.bore(QUENCH));
        line(SOUR_WATER, coldBoot, sour, sized.bore(SOUR_WATER));

        // The two oils: each let down into its own drum, then both onto the steam's way into the flash.
        line("hot oil 2", hotOil, hotFlashIn, sized.bore("hot oil 2"));
        line("cold oil 2", coldOil, coldFlashIn, sized.bore("cold oil 2"));
        line(STEAM, steam, steamFlashIn, sized.bore("flash feed"));
        tee("hot oil 3", hotFlashOil, STEAM, false, sized.bore("hot oil 3"));
        tee("cold oil 3", coldFlashOil, STEAM, false, sized.bore("cold oil 3"));
        line(FLASH_GAS, coldFlashGas, flash, sized.bore(FLASH_GAS));
        line(FUEL_OIL, steamFlashOil, fuelOil, sized.bore(FUEL_OIL));

        line("overhead 1", steamFlashGas, overheadIn, sized.bore("overhead 1"));
        tee("hot flash gas 2", hotFlashGas, "overhead 1", true, sized.bore("hot flash gas 2"));
        line("overhead 2", overheadOut, overheadDrumIn, sized.bore("overhead 2"));
        line(OFF_GAS, overheadGas, offGas, sized.bore(OFF_GAS));
        line(OVERHEAD_WATER, overheadBoot, overheadWater, sized.bore(OVERHEAD_WATER));
        line("distillate 1", overheadOil, distillateIn, sized.bore("distillate 1"));
        line(DISTILLATE, distillateOut, distillate, sized.bore(DISTILLATE));
    }

    /** The valves and what works them (the plan's table of P4a). */
    private void controlled() {
        valve(WASH_WATER, WASH_WATER, true, Duty.FLOW, 0);
        valve(MAKEUP, MAKEUP, true, Duty.FLOW, 0);
        valve(STEAM, STEAM, true, Duty.FLOW, 0);
        valve(PURGE, PURGE, true, Duty.PRESSURE, COLD_PRESSURE);
        // The let-downs beside the drums they fill: what flashes over the valve has a short way.
        valve(HOT_LETDOWN, "hot oil 2", false, Duty.LEVEL, 0);
        valve(COLD_LETDOWN, "cold oil 2", false, Duty.LEVEL, 0);
        valve(HOT_OIL_VALVE, "hot oil 3", false, Duty.LEVEL, 0);
        valve(COLD_OIL_VALVE, "cold oil 3", false, Duty.LEVEL, 0);
        valve(FUEL_OIL_VALVE, FUEL_OIL, false, Duty.LEVEL, 0);
        valve(FLASH_GAS_VALVE, "hot flash gas 2", true, Duty.PRESSURE, FLASH_PRESSURE);
        valve(FLASH_GAS, FLASH_GAS, true, Duty.PRESSURE, FLASH_PRESSURE);
        valve(OFF_GAS, OFF_GAS, true, Duty.PRESSURE, OVERHEAD_PRESSURE);
        valve(SOUR_WATER, SOUR_WATER, true, Duty.LEVEL, 0);
        valve(OVERHEAD_WATER, OVERHEAD_WATER, true, Duty.LEVEL, 0);
        level(HOT_SEPARATOR, HOT_LETDOWN, LEVEL);
        level(COLD_SEPARATOR, COLD_LETDOWN, COLD_LEVEL);
        level(HOT_FLASH, HOT_OIL_VALVE, LEVEL);
        level(COLD_FLASH, COLD_OIL_VALVE, LEVEL);
        level(STEAM_FLASH, FUEL_OIL_VALVE, LEVEL);
        driveLevel(OVERHEAD_DRUM, DISTILLATE_PUMP, LEVEL, 161, 24);
        boot(COLD_SEPARATOR, SOUR_WATER, LEVEL);
        boot(OVERHEAD_DRUM, OVERHEAD_WATER, LEVEL);
        refill(MAKEUP, COLD_SEPARATOR, COMPRESSOR, RECYCLE, 104, 14);
        // The bypass holds the oil out of E-401; the heater adds what the reactor's inlet needs beyond it.
        cascade(BYPASS, "feed 2", FEED_PREHEAT, BYPASS_MOST, 53, 14);
    }

    /** The product X-401 may give over what K-401 takes (at its lowest speed more than a small share), and the online ticks a step of its start stands before the next: three of its cycles. */
    private static final double SETTLED = 1.15;
    private static final int STANDS = 300;
    private long standsSince = Long.MAX_VALUE;
    /** What the drives hold at suction, m³/s: the sheet's 31.97 kg/s of residue at 473 K, its 950 mol/s of purified gas at 318 K and {@link #PRODUCT_PRESSURE}, its 4.10 kg/s of distillate. */
    static final double FEED_VOLUME = .03656, RECYCLE_VOLUME = .1980, DISTILLATE_VOLUME = .00469;
    /**
     * The most the feed exchanger's bypass is asked for, kg/s: what its valve passes wide open, 27 to 29 (measured). Fresh catalyst takes 24.6
     * and 1,000 h old 26.4. Asked for 31, the loop had to come back through 3 kg/s that move nothing, and feed 2 stood 16 K low for 4,000 ticks.
     */
    static final double BYPASS_MOST = 27;
    /**
     * The bypass's bore, m, over the sheet's 0.15, which is sized for the sheet's fixed 40 % of the effluent. Holding the oil at its set on the
     * built surface takes 76 % ({@link HydroResidueUnit#BYPASSES}), past a shell that then drops a kilopascal: wide open 0.15 m passes 46 %, 0.25 m
     * 77 and 0.3 m 85. Short of it the exchanger heated the oil 12 K past the heater's set.
     */
    static final double BYPASS_BORE = .3;
    /** The purge's bore, m, over the sheet's 0.05: the start sweeps {@link #FILLING} of hot gas through it, some 60 m/s. */
    static final double PURGE_BORE = .1;
    /** The flash's steam, kg/s, as the sheet has it. */
    static final double STEAM_KILOGRAMS = STEAM_FLOW * .01801528;
    /** The wash water's set, kg/s. */
    static final double WASH_KILOGRAMS = WASH_FLOW * .01801528;

    // ---- the start ------------------------------------------------------------------------------------------------------

    /**
     * The make-up while the loop is filled, kg/s: some 45 m/s in its 0.1 m line at 160 bar. D-401 and D-402 hold 92 m³: 930 kg of
     * hydrogen at 145 bar and 45 °C, some 1,200 online ticks at this flow and time factor 4.
     */
    static final double FILLING = 4;
    /**
     * What works the make-up once the beds are on gas. X-401 takes gas from half a bar over its product and the purge opens at 145 bar: the make-up holds
     * D-402 just under it, so at rest the purge is shut. The unit then uses 0.93 of the sheet's make-up: 0.045 of 0.639 kg/s went to the purge (measured).
     * The loop outside X-401 takes up some 6 kg of hydrogen a bar and holds 240 kg outside D-402, 125 s of K-401's flow (measured); 60 s is three cycles.
     */
    static final double MAKEUP_PRESSURE = 144.5e5, MAKEUP_REST = .93, MAKEUP_MOST = 4;

    private ControlExamples.Makeup makeup() {
        return new ControlExamples.Makeup(MAKEUP_REST * makeupKilograms(), MAKEUP_MOST * makeupKilograms(), MAKEUP_PRESSURE, 6e-5, RECYCLE_VOLUME, 9.7, 125, 60);
    }

    /** What the wash water and the steam stand at behind their valves, Pa. */
    static final double WASH_SUPPLY = 155e5, STEAM_MAIN = 4e5;
    /** What the unit's edge takes its products at, Pa: the gases at pressure a fuel gas main, the rest tanks at the ground: the steam flash and the overhead drum stand at 1.6 and 1.4 bar. */
    static final double MAIN = 3e5, TANK = 1.05e5;
    /** The share of a set a step counts as reached; K the beds may have on gas alone; K a stream may lack; K the feed may lack behind E-401 at half load. */
    static final double REACHED = .95, GAS_LIMIT = 503.15, WITHIN = 10, HALF_LOAD = 25;
    /** The feed's share the start runs the beds in at; the overhead drum's level P-402 starts at, percent. */
    static final double START_SHARE = .5, PUMP_START = 35;
    /** The oil's shares on the way up, an eighth of the feed a step, and the bypass's flow on hand at each, kg/s: what holds feed 2 near its set (measured). */
    private static final double[] OIL_SHARES = {START_SHARE, .625, .75, .875, 1}, HAND_BYPASS = {10, 14.5, 19, 21.5, 24.6};
    /** Online ticks feed 2 and the charge stay in range before the start goes on, and those the loop may take to bring feed 2 to its set. */
    private static final int STANDING = 600, SETTLING = 24000;
    /** Online ticks without the reactor's hydrogen that stop the oil: three of the reactor's cycles, so that one short reading does not. */
    private static final int SHORT = 300;
    /** The last tick feed 2 or the charge was out of range. */
    private long swung;
    /** The last step of the high-pressure loop's start: its reactor on all of the oil, let down to D-403 and D-404, feed 2 at its set. */
    private static final String LOOP_END = "the bypass's loop on, feed 2 at its set";
    /** Online ticks a step may stand still. */
    static final int PATIENCE = 6000;

    private final Map<String, FlowStream> streams = new LinkedHashMap<>();

    /**
     * What the heater's set stands under the sheet's oil inlet, K. The sheet brings the hydrogen to 300 °C; E-402 as built has no bypass and brings
     * it to 322, 330 on 1,000 h old catalyst. With the oil 4 K cooler the two mix at the sheet's temperature within 1 K, and the hottest bed
     * leaves at 403 °C, the sheet's 406; at the sheet's inlet it would leave at 415 (sheet runs with E-402 at its surface, 2026-12-24).
     */
    private static final double WARM_HYDROGEN = 4;
    /** The same on 1,000 h old catalyst, whose hotter effluent warms the hydrogen to 358 °C as the unit starts: 4 K lower ran a bed to 422 °C (measured 2026-12-24). At 8 K the sheet has 406 °C and removes 97 % of the sulfur. */
    private static final double WARM_HYDROGEN_AGED = 8;
    /**
     * What the heater's set rises once fresh catalyst has its first coke, K. That coke comes in the first hours: by the end of the start the
     * hottest bed has fallen from 405 to 391 °C and the vanadium removed to 70 % (measured 2026-12-24). Later coke is slow, and the 1,000 h
     * case has its own inlet.
     */
    private static final double FIRST_COKE = 6;

    /** The oil's temperature into the reactor, K, and the make-up's set, kg/s, for the catalyst's age. */
    public double inlet() {
        return aged ? COKED_INLET - WARM_HYDROGEN_AGED : REACTOR_INLET - WARM_HYDROGEN;
    }

    double makeupKilograms() {
        return (aged ? COKED_MAKEUP_FLOW : MAKEUP_FLOW) * .00201588;
    }

    /** The supplies at the settled sheet's own streams and the products' voids: the metered ones open behind their shut valves, the feed and the fuel gas shut. */
    public void boundaries() {
        var catalog = MaterialRuntime.active();
        try {
            var body = SheetBody.unpack(simulatorCase());
            var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
            streams.putAll(SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams());
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet of U-400 is refused", e);
        }
        supply(FEED, source(streams.get(FEED)), sized.bore(FEED), false);
        supply(MAKEUP, source(streams.get(MAKEUP)), sized.bore(MAKEUP), true);
        supply(WASH_WATER, new FluidDeviceSpec(1, SUPPLY_TEMPERATURE, WASH_SUPPLY, tools.only(catalog, "Water")), sized.bore(WASH_WATER), true);
        supply(STEAM, new FluidDeviceSpec(1, STEAM_TEMPERATURE, STEAM_MAIN, tools.only(catalog, "Water")), sized.bore("flash feed"), true);
        supply(FUEL, new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, tools.only(catalog, "Methane")), sized.fires().get(HEATER).fuelBore(), false);
        sink(PURGE, PURGE_BORE, MAIN, tools.only(catalog, "Hydrogen"));
        for (var gas : List.of(PURIFIER_OFF_GAS, FLASH_GAS)) sink(gas, sized.bore(gas), MAIN, tools.only(catalog, "Hydrogen"));
        sink(OFF_GAS, sized.bore(OFF_GAS), TANK, tools.only(catalog, "Hydrogen"));
        for (var water : List.of(SOUR_WATER, OVERHEAD_WATER)) sink(water, sized.bore(water), TANK, tools.only(catalog, "Water"));
        for (var oil : OILS) {
            var stream = streams.get(oil);
            // The distillate at the edge's pressure: into a tank it would run from D-406 through P-402, whatever the pump's level loop asks.
            sink(oil, sized.bore(oil), oil.equals(DISTILLATE) ? DISTILLATE_PRESSURE : TANK, Arrays.stream(stream.amounts()).map(n -> n / stream.total()).toArray());
        }
    }

    private double drumTemperature() {
        var held = state(COLD_SEPARATOR);
        return held == null ? Double.NaN : held.temperature();
    }

    /** D-401's temperature, K; 0 before it holds anything. */
    public double hotSeparatorKelvin() {
        var held = state(HOT_SEPARATOR);
        return held == null ? 0 : held.temperature();
    }

    private double charged() {
        var shown = cycle(REACTOR);
        return shown == null ? 0 : shown.feedKilogramsPerSecond();
    }

    private double hydrogenIn() {
        var shown = cycle(REACTOR);
        return shown == null ? 0 : shown.hydrogenKilogramsPerSecond();
    }

    private double feed() {
        return streams.get(FEED).mass();
    }

    /** The pressure at the end of line {@code name}, Pa; 0 before its first reading. */
    private double linePressure(String name) {
        var reading = reading(name);
        return reading == null ? 0 : reading.pressure();
    }

    /**
     * The start, in the order a crew takes it. As in U-300, the level controls go on before the hydrogen comes, and the oil only once
     * the reactor's own hydrogen nozzle has its flow; the compressor starts once the purifier's product line stands near its set.
     */
    public List<HydroUnitStart.Step> steps() {
        var out = new ArrayList<HydroUnitStart.Step>();
        out.add(new HydroUnitStart.Step("valves, meters, cables and power stand", () -> {
        }, this::ready, this::missing, null, PATIENCE));
        out.add(new HydroUnitStart.Step("every nozzle joined, catalyst in, level controls on", () -> {
            var open = unjoined();
            if (open != null) throw new IllegalStateException(open);
            boundaries();
            cools(GAS_COOLER, COLD_TEMPERATURE);
            cools(OVERHEAD_COOLER, OVERHEAD_TEMPERATURE);
            purifies(PURIFIER, PRODUCT_PRESSURE);
            var design = HydroResidueUnit.reactor();
            load(REACTOR, design, aged ? catalyst : Collections.nCopies(design.zones().size(), HydroCatalysts.LOADED));
            controls();
        }, () -> true, () -> "", null, PATIENCE));
        out.add(new HydroUnitStart.Step("loop filled with hydrogen", () -> flow(MAKEUP, FILLING), () -> pressure(COLD_SEPARATOR) >= REACHED * COLD_PRESSURE,
                this::status, () -> pressure(COLD_SEPARATOR) / 1e5, PATIENCE));
        // The filling heats the gas in the drums by compression; the make-up sweeps it out through the purge, which holds the pressure.
        out.add(new HydroUnitStart.Step("the hot gas swept out, the purifier's product line at pressure", () -> {
        }, () -> pressure(COLD_SEPARATOR) >= REACHED * COLD_PRESSURE && drumTemperature() <= COLD_TEMPERATURE + WITHIN && linePressure(RECYCLE) >= REACHED * PRODUCT_PRESSURE,
                this::status, () -> -drumTemperature(), PATIENCE));
        // As U-300's: the purifier opens twofold a cycle, so the compressor is raised by the same factor, each time the purifier gives the share. It gives more than the
        // share before its product's line is full and it falls back to what the line takes, so a step waits until it has stood at the share. The oil waits for the whole.
        for (int part = 32; part >= 1; part /= 2) {
            double share = 1.0 / part;
            boolean first = part == 32;
            out.add(new HydroUnitStart.Step(first ? "wash water on, recycle compressor on 1/32 of its flow" : part == 1 ? "recycle compressor on its flow" : "recycle compressor on 1/" + part + " of its flow", () -> {
                drive(COMPRESSOR, share * RECYCLE_VOLUME, true);
                if (first) flow(WASH_WATER, WASH_KILOGRAMS);
            }, () -> steady(driven(COMPRESSOR) >= REACHED * share * RECYCLE_VOLUME && purified(PURIFIER) >= REACHED * share * streams.get(RECYCLE).mass()
                    && purified(PURIFIER) <= SETTLED * driven(COMPRESSOR) / RECYCLE_VOLUME * streams.get(RECYCLE).mass() && linePressure(RECYCLE) >= REACHED * PRODUCT_PRESSURE && pressure(COLD_SEPARATOR) >= REACHED * COLD_PRESSURE),
                    this::status, () -> purified(PURIFIER), PATIENCE));
        }
        int gas = out.size();
        out.add(new HydroUnitStart.Step("beds on gas, at most 230 C, the hydrogen nozzle at its flow", () -> {
            flow(MAKEUP, makeupKilograms());
            makeup(MAKEUP, makeup());
        },
                () -> hottest(REACTOR) <= GAS_LIMIT && hydrogenIn() >= REACHED * REACHED * streams.get(HYDROGEN).mass(), this::status, this::hydrogenIn, PATIENCE));
        out.add(new HydroUnitStart.Step("half the oil through the beds", () -> {
            feedOil(true);
            drive(CHARGE_PUMP, START_SHARE * FEED_VOLUME, true);
        }, () -> charged() >= REACHED * START_SHARE * feed(), this::status, this::charged, PATIENCE));
        out.add(new HydroUnitStart.Step("heater at its set, the reactor converting, the feed exchanger warm", () -> {
            tools.fire(unit(HEATER), inlet());
            supply(FUEL, true);
            flow(BYPASS, HAND_BYPASS[0]);
            swung = plant.world.onlineTick();
        }, () -> feedStands(HALF_LOAD) && cycle(REACTOR) != null && cycle(REACTOR).converting(), this::status, () -> temperature("feed 2"), PATIENCE));
        // More oil cools the feed exchanger for some 600 ticks and warms it after. The bypass's loop took each dip for its own answer, shut the bypass
        // and came back too late: beds ran to 421 to 438 °C. So the bypass is on hand on the way up, as an operator has it.
        for (int i = 1; i < OIL_SHARES.length; i++) {
            double share = OIL_SHARES[i], bypass = HAND_BYPASS[i];
            out.add(new HydroUnitStart.Step(share == 1 ? "all of the oil" : "oil to " + Math.round(100 * share) + " %", () -> {
                swung = plant.world.onlineTick();
                flow(BYPASS, bypass);
                drive(CHARGE_PUMP, share * FEED_VOLUME, true);
            }, () -> feedStands(HALF_LOAD) && charged() >= REACHED * share * feed(), this::status, this::charged, PATIENCE));
        }
        // It takes over where the valve stands.
        out.add(new HydroUnitStart.Step(LOOP_END, () -> {
            swung = plant.world.onlineTick();
            cascades(true);
        }, () -> feedStands(WITHIN), this::status, null, SETTLING));
        // Steam strips oil: let into the empty flash drum it would only fill it, and A-402 and D-406 behind it, with water.
        out.add(new HydroUnitStart.Step("oil in D-405", () -> {
        }, () -> levelPercent(STEAM_FLASH, false) >= PUMP_START, this::status, () -> levelPercent(STEAM_FLASH, false) + levelPercent(HOT_SEPARATOR, false), PATIENCE));
        out.add(new HydroUnitStart.Step("steam to D-405, oil in D-406", () -> flow(STEAM, STEAM_KILOGRAMS), () -> levelPercent(OVERHEAD_DRUM, false) >= PUMP_START, this::status,
                () -> levelPercent(OVERHEAD_DRUM, false), PATIENCE));
        if (!aged) out.add(new HydroUnitStart.Step("heater up for the catalyst's first coke", () -> tools.fire(unit(HEATER), inlet() + FIRST_COKE),
                () -> temperature(CHARGE) >= inlet() + FIRST_COKE - WITHIN, this::status, () -> temperature(CHARGE), PATIENCE));
        out.add(new HydroUnitStart.Step("P-402 on D-406's level, levels at their sets", () -> {
            drive(DISTILLATE_PUMP, DISTILLATE_VOLUME, true);
            driveLevels(true);
        }, () -> DRUM_TAGS.stream().allMatch(this::atLevel) && Math.abs(pressure(COLD_SEPARATOR) / COLD_PRESSURE - 1) <= .02, this::status,
                () -> DRUM_TAGS.stream().mapToDouble(tag -> -Math.abs(levelPercent(tag, false) - set(tag))).sum(), PATIENCE));
        // The oil's interlock works from the hydrogen's step on.
        for (int i = gas; i < out.size(); i++) {
            var step = out.get(i);
            out.set(i, new HydroUnitStart.Step(step.name(), step.act(), () -> {
                interlock();
                return step.reached().getAsBoolean();
            }, step.missing(), step.progress(), step.patience()));
        }
        return out;
    }

    /** The start of the high-pressure loop and its reactor alone: {@link #steps} up to {@link #LOOP_END}. */
    public List<HydroUnitStart.Step> loopSteps() {
        var steps = steps();
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).name().equals(LOOP_END)) return steps.subList(0, i + 1);
        throw new IllegalStateException("No step \"" + LOOP_END + "\"");
    }

    /** Drum {@code tag}'s level set, percent of its body's height. */
    private static double set(String tag) {
        return tag.equals(COLD_SEPARATOR) ? COLD_LEVEL : LEVEL;
    }

    /** Whether the reactor may take oil: K-401 on its flow and the hydrogen nozzle at its own. Oil on a bed without hydrogen turns to coke. */
    public boolean oilAllowed() {
        return driven(COMPRESSOR) >= REACHED * RECYCLE_VOLUME && hydrogenIn() >= REACHED * REACHED * streams.get(HYDROGEN).mass();
    }

    private boolean oilAsked, oilRuns, hydrogen;
    /** The tick the hydrogen came to its flow or left it. */
    private long turned;

    /** The oil asked for or not: it runs as {@link #interlock} lets it. */
    public void feedOil(boolean on) {
        oilAsked = on;
        interlock();
    }

    /**
     * The oil's interlock, called every tick, as every such unit has one: the oil goes off once the reactor's hydrogen has been short for {@link #SHORT}
     * ticks, and runs once it has stood for {@link #STANDING}: a surge is none.
     */
    public void interlock() {
        long now = plant.world.onlineTick();
        if (oilAllowed() != hydrogen) {
            hydrogen = !hydrogen;
            turned = now;
        }
        boolean runs = oilAsked && (oilRuns ? hydrogen || now - turned < SHORT : hydrogen && now - turned >= STANDING);
        if (runs == oilRuns) return;
        oilRuns = runs;
        supply(FEED, runs);
        com.wormzjl.icheme.IChemE.LOGGER.info("hydro_residue interlock t={} oil={} asked={}", now, runs, oilAsked);
    }

    /** Whether the interlock has the oil running. */
    public boolean oilRuns() {
        return oilRuns;
    }

    /** Whether feed 2 has stood within {@code within} K of its set, the charge at its own, for {@link #STANDING} ticks; asked every tick. */
    private boolean feedStands(double within) {
        long now = plant.world.onlineTick();
        if (!(temperature(CHARGE) >= inlet() - WITHIN && Math.abs(temperature("feed 2") - FEED_PREHEAT) <= within)) swung = now;
        return now - swung >= STANDING;
    }

    /** Whether drum {@code tag}'s body stands within a tenth of its level's set. */
    public boolean atLevel(String tag) {
        return Math.abs(levelPercent(tag, false) / set(tag) - 1) <= .1;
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
        out.append(String.format(Locale.ROOT, "boots %.1f %.1f %%; K-401 %.4f m3/s %s; P-401 %.4f m3/s %s; P-402 %.5f m3/s %s; feed 2 %.0f C charge %.0f C hydrogen 2 %.0f C; R-401 feed %.2f hydrogen %.3f converting %s wells %s %s", levelPercent(COLD_SEPARATOR, true),
                levelPercent(OVERHEAD_DRUM, true), driven(COMPRESSOR), duty(COMPRESSOR), driven(CHARGE_PUMP), duty(CHARGE_PUMP), driven(DISTILLATE_PUMP), duty(DISTILLATE_PUMP), temperature("feed 2") - 273.15, temperature(CHARGE) - 273.15, temperature(HYDROGEN) - 273.15, charged(), hydrogenIn(),
                shown != null && shown.converting(), wells, shown == null ? "none" : shown.conditions() + " " + shown.notices()));
        out.append(String.format(Locale.ROOT, "; buffers %.1f kg accounts %.1f kg; bypass %.2f; D-402 H2 %.2f%% C1-C3 %.3f%%; recycle line %.2f bar; kg/s feed %.2f wash %.3f makeup %.4f steam %.3f", buffers(), accounts(REACTOR) + accounts(PURIFIER), passing(valves.get(BYPASS).at()), 100 * gasShare(COLD_SEPARATOR, "Hydrogen"), 100 * lightShare(),
                linePressure(RECYCLE) / 1e5, crossing(FEED), crossing(WASH_WATER), crossing(MAKEUP), crossing(STEAM)));
        for (var line : List.of("effluent 5", "hot gas 1", "hot gas 3")) {
            var reading = reading(line);
            out.append(String.format(Locale.ROOT, " %s %.3f", line, reading == null ? Double.NaN : reading.massFlow()));
        }
        for (var stream : OUTLETS) out.append(String.format(Locale.ROOT, " %s %.4f", stream.toLowerCase(Locale.ROOT), crossing(stream)));
        var page = plant.world.view(tools.fluidId(unit(PURIFIER)));
        if (page != null && page.purifier() != null) out.append(String.format(Locale.ROOT, "; X-401 %s feed %.3f product %.3f off gas %.4f", page.status(), page.purifier().feed(), page.purifier().product(), page.purifier().offGas()));
        return out.append("; ").append(hydrogen(List.of(REACTOR, PURIFIER), List.of(HOT_SEPARATOR, COLD_SEPARATOR))).toString();
    }

    /** The share of methane, ethane and propane in the cold separator's gas, by moles. */
    public double lightShare() {
        return gasShare(COLD_SEPARATOR, "Methane") + gasShare(COLD_SEPARATOR, "Ethane") + gasShare(COLD_SEPARATOR, "Propane");
    }

    /** Whether {@code stands} has held for {@link #STANDS} online ticks, asked each tick. */
    private boolean steady(boolean stands) {
        long now = plant.world.onlineTick();
        if (!stands) standsSince = Long.MAX_VALUE;
        else if (standsSince == Long.MAX_VALUE) standsSince = now;
        if (!stands || now - standsSince < STANDS) return false;
        standsSince = Long.MAX_VALUE;
        return true;
    }

    /** The hydrogen sulfide in the gas K-401 takes: the share X-401's product carries, by moles, from its page's readings; NaN while it passes none. */
    public double hydrogenSulfideToReactor() {
        var page = plant.world.view(tools.fluidId(unit(PURIFIER)));
        return page == null || page.purifier() == null || page.purifier().sulfideOut() == null ? Double.NaN : page.purifier().sulfideOut();
    }

    /** What the unit takes less what it gives, kg since its first tick, its fuel gas aside. */
    public double imbalance() {
        double sum = booked(FEED) + booked(WASH_WATER) + booked(MAKEUP) + booked(STEAM);
        for (var stream : OUTLETS) sum += booked(stream);
        return sum;
    }

    /** What the unit keeps, kg: its drums' contents, the coke on the catalyst and what the reactor's and the purifier's nozzles hold in account. */
    public double held() {
        double sum = coke(REACTOR) + accounts(REACTOR) + accounts(PURIFIER);
        for (var tag : DRUM_TAGS) sum += state(tag) == null ? 0 : state(tag).mass();
        return sum;
    }
}

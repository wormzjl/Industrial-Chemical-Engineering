package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.ReactorOperation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static net.minecraft.core.Direction.*;

/**
 * U-300, the diesel hydrotreater, as a plant (batch 2026-12-23-test-world-hydroprocessing, P4r): {@link HydroUnit.Sized}'s
 * equipment laid west to east in the order the oil passes it, north up, the spawn on the north.
 *
 * <pre>
 *  north, the spawn's side; a character is 2 blocks, x from -134
 *              fuel gas           wash   A-301                            receiver
 *                 |                 |     ##                               ## condenser
 *                 |                 |     ##                               ####
 *                 |                 |     ##                               ####
 *                 |                 |     ##                               ####
 *                 |                       ##
 *         P-301 H-301  R-301 E-301 E-302  ##     D-301 D-302        T-301
 *          ##   ####    ####   #  ##  #   ##      ##   ##        p#  ####
 *  feed -> ##   ####    ####   #  ##  #   ##      ##   ##        p#  ####
 *          ##   ####    ####   #  ##  #   ##      ##   ##            ####
 *               ####    ####      ##  #   ##      ##   ##            ####
 *                                    E-303##           ##
 *                                         ##
 *                                         ##
 *                                              X-301
 *                                              ###
 *                                        K-301 ###
 *                                         ########
 *                                         ########
 *                                        motor ###
 *                                              ###
 *                                     |         | | |    |
 *                                     |         | | |    |
 *                                  make-up    off gas, purge, sour water, flash gas
 * </pre>
 * The effluent runs down through the exchangers' shells on their north side; the feed, the hydrogen and the flashed oil enter their
 * tubes from the south, where the bundles are drawn. D-301's gas gives the purge, passes the purifier
 * X-301 to the compressor, goes back west, takes the make-up, then gives the quench. Without T-301 the loop's oil leaves on the south
 * edge too. The only meters ahead of a pressure valve have the high-pressure drum between.
 *
 * <p>The offsets below are from the stripper's column. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder in its own
 * box to the east, or not at all: the high-pressure loop runs alone, its oil then ending in a void.
 */
public final class HydroDieselRig extends HydroUnitRig {
    /** The box: the stripper's rig reaches 16 cells round its own units. */
    public static final BlockPos BELOW = new BlockPos(-134, 0, -31), ABOVE = new BlockPos(24, 44, 42);
    /**
     * The recycle compressor's motor, kW, and its base speed, rpm: the speed the frame takes its set flow at (0.0188 m³ a turn, so
     * 0.155 m³/s at 493 rpm). A motor gives its full power from its base speed up and its full torque below it, and a piston
     * frame's torque goes with its pressures, not its speed: the plan's 160 kW at 800 rpm gave 95 kW at 478 rpm, and stalled.
     */
    static final double COMPRESSOR_KILOWATTS = 160, COMPRESSOR_SPEED = 480;
    /** The levels' sets, percent of the drum's height; the boot's drain opens and shuts, percent of the boot's depth. */
    public static final double LEVEL = 50, BOOT_LOW = 30, BOOT_HIGH = 70;
    /** The boot's drain runs at this many times the wash water while it is open. */
    static final double DRAIN_MARGIN = 1.5;
    /** The loop's oil where no stripper takes it. */
    public static final String LOOP_OIL = "LOOP OIL";
    /** T-301's stripping steam and its products, by their lines' names on the column's rig: gas, naphtha, water and the unit's diesel. */
    public static final String STEAM = "steam", OFF_GAS = "offgas", NAPHTHA = "distillate", STRIPPER_WATER = "water", PRODUCT = CrudeUnitPlant.BOTTOMS;
    private static final List<String> PRODUCTS = List.of(OFF_GAS, NAPHTHA, STRIPPER_WATER, PRODUCT);
    /** The boot's shutoff valve; the valve at the stripper feed's end without a stripper. */
    static final String BOOT_SHUTOFF = "XV-301", OIL_VALVE = "LV-302";

    /** Whether the stripper stands. */
    public final boolean stripper;

    private HydroDieselRig(PlantBuilder plant, CrudeUnitPlant.Rig tools, boolean stripper) {
        super(plant, tools, HydroUnit.SIZED);
        this.stripper = stripper;
    }

    /** The unit with its stripper's column at {@code base}, or the high-pressure loop alone; nothing is placed yet. */
    public static HydroDieselRig of(ServerLevel level, BlockPos base, boolean stripper) {
        MaterialCatalog catalog = MaterialRuntime.active();
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        return new HydroDieselRig(plant, stripper ? new CrudeUnitPlant.Rig(plant, HydroUnit.options(catalog, HydroUnit.SIZED)) : new CrudeUnitPlant.Rig(plant), stripper);
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        if (stripper) tools.layout(true, true);
        units();
        lines();
        if (stripper) {
            tools.finish();
            ends.put(STEAM, tools.steam);
            for (var product : PRODUCTS) ends.put(product, Objects.requireNonNull(tools.ends.get(product), product));
        }
        install();
        powered(HydroUnit.HEATER, HydroUnit.EFFLUENT_COOLER);
        holds(HydroUnit.CHARGE_PUMP, FEED_VOLUME);
        holds(HydroUnit.COMPRESSOR, RECYCLE_VOLUME);
    }

    private void units() {
        pump(HydroUnit.CHARGE_PUMP, Heading.NORTH, -118, 0);
        heater(HydroUnit.HEATER, Heading.NORTH, -107, 0);
        reactor(HydroUnit.REACTOR, HydroUnit.reactor(), Heading.NORTH, -92, 0);
        // The exchangers' channels to the south: the effluent runs in their shells on the north, what it heats on the south.
        exchanger(HydroUnit.FEED_EXCHANGER, Heading.SOUTH, -77, 0);
        exchanger(HydroUnit.HYDROGEN_EXCHANGER, Heading.SOUTH, -71, 0);
        exchanger(HydroUnit.STRIPPER_EXCHANGER, Heading.SOUTH, -63, 0);
        cooler(HydroUnit.EFFLUENT_COOLER, Heading.SOUTH, -55, -12);
        drum(HydroUnit.HP_SEPARATOR, Heading.SOUTH, 4, -40, 0);
        drum(HydroUnit.LP_SEPARATOR, Heading.SOUTH, 3, -30, 0);
        purifier(HydroUnit.PURIFIER, Heading.NORTH, -45, 17);
        compressor(HydroUnit.COMPRESSOR, Heading.NORTH, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, -56, 20);
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var feed = edge(HydroUnit.FEED, generator(), -130, 0, 3, EAST, 4);
        var fuel = edge(FUEL, generator(), -104, 0, -14, SOUTH, 4);
        var wash = edge(HydroUnit.WASH_WATER, generator(), -58, 0, -14, SOUTH, 4);
        var makeup = edge(HydroUnit.MAKEUP, generator(), -64, 0, 36, NORTH, 4);
        var offGas = edge(HydroUnit.PURIFIER_OFF_GAS, sink(), -44, 0, 36, NORTH, 4);
        var purge = edge(HydroUnit.PURGE, sink(), -39, 0, 36, NORTH, 4);
        var sour = edge(HydroUnit.SOUR_WATER, sink(), -36, 0, 36, NORTH, 4);
        var flash = edge(HydroUnit.FLASH_GAS, sink(), -26, 0, 36, NORTH, 4);
        var oilOut = stripper ? open(tools.feedLine, CrudeUnitPlant.out(plant.column, Role.FEED, 0)) : edge(LOOP_OIL, sink(), -20, 0, 36, NORTH, 4);

        var suction = lead(HydroUnit.CHARGE_PUMP, Role.SUCTION);
        var discharge = lead(HydroUnit.CHARGE_PUMP, Role.DISCHARGE);
        var convectionIn = lead(HydroUnit.HEATER, Role.CONVECTION_INLET);
        var convectionOut = lead(HydroUnit.HEATER, Role.CONVECTION_OUTLET);
        var radiantIn = lead(HydroUnit.HEATER, Role.RADIANT_INLET);
        var radiantOut = lead(HydroUnit.HEATER, Role.RADIANT_OUTLET);
        var burners = lead(HydroUnit.HEATER, Role.FUEL);
        var charge = lead(HydroUnit.REACTOR, Role.FEED);
        var hydrogen = lead(HydroUnit.REACTOR, Role.HYDROGEN);
        var quench = lead(HydroUnit.REACTOR, Role.QUENCH);
        var effluent = lead(HydroUnit.REACTOR, Role.EFFLUENT);
        var feedIn = lead(HydroUnit.FEED_EXCHANGER, Role.TUBE_INLET, SOUTH);
        var feedOut = lead(HydroUnit.FEED_EXCHANGER, Role.TUBE_OUTLET);
        var feedShellIn = lead(HydroUnit.FEED_EXCHANGER, Role.SHELL_INLET);
        var feedShellOut = lead(HydroUnit.FEED_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var gasIn = lead(HydroUnit.HYDROGEN_EXCHANGER, Role.TUBE_INLET, SOUTH);
        var gasOut = lead(HydroUnit.HYDROGEN_EXCHANGER, Role.TUBE_OUTLET);
        var gasShellIn = lead(HydroUnit.HYDROGEN_EXCHANGER, Role.SHELL_INLET);
        var gasShellOut = lead(HydroUnit.HYDROGEN_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var oilIn = lead(HydroUnit.STRIPPER_EXCHANGER, Role.TUBE_INLET, SOUTH);
        var oilHot = lead(HydroUnit.STRIPPER_EXCHANGER, Role.TUBE_OUTLET);
        var oilShellIn = lead(HydroUnit.STRIPPER_EXCHANGER, Role.SHELL_INLET);
        var oilShellOut = lead(HydroUnit.STRIPPER_EXCHANGER, Role.SHELL_OUTLET, EAST);
        var coolerIn = lead(HydroUnit.EFFLUENT_COOLER, Role.PROCESS_INLET);
        var coolerOut = lead(HydroUnit.EFFLUENT_COOLER, Role.PROCESS_OUTLET, NORTH);
        var separatorIn = lead(HydroUnit.HP_SEPARATOR, Role.SIDE);
        var separatorGas = lead(HydroUnit.HP_SEPARATOR, Role.VAPOUR_OUTLET);
        var separatorOil = lead(HydroUnit.HP_SEPARATOR, Role.LIQUID_OUTLET, SOUTH);
        var boot = lead(HydroUnit.HP_SEPARATOR, Role.BOOT_DRAIN, EAST);
        var flashIn = lead(HydroUnit.LP_SEPARATOR, Role.SIDE);
        var flashGas = lead(HydroUnit.LP_SEPARATOR, Role.VAPOUR_OUTLET);
        var flashOil = lead(HydroUnit.LP_SEPARATOR, Role.LIQUID_OUTLET);
        var purifierIn = lead(HydroUnit.PURIFIER, Role.FEED);
        var purified = lead(HydroUnit.PURIFIER, Role.PRODUCT);
        var regeneration = lead(HydroUnit.PURIFIER, Role.REGENERATION_OUTLET);
        var gasSuction = lead(HydroUnit.COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(HydroUnit.COMPRESSOR, Role.DISCHARGE);

        line(HydroUnit.FEED, feed, suction, sized.bore(HydroUnit.FEED));
        line("feed 1", discharge, feedIn, sized.bore("feed 1"));
        line("feed 2", feedOut, convectionIn, sized.bore("feed 2"));
        line("crossover", convectionOut, radiantIn, sized.bore("feed 2"));
        line(HydroUnit.CHARGE, radiantOut, charge, sized.bore(HydroUnit.CHARGE));
        line(FUEL, fuel, burners, Objects.requireNonNull(sized.fires().get(HydroUnit.HEATER)).fuelBore());

        line(HydroUnit.EFFLUENT, effluent, feedShellIn, sized.bore(HydroUnit.EFFLUENT));
        line("effluent 2", feedShellOut, gasShellIn, sized.bore("effluent 2"));
        line("effluent 3", gasShellOut, oilShellIn, sized.bore("effluent 3"));
        line("effluent 4", oilShellOut, coolerIn, sized.bore("effluent 4"));
        line("effluent 6", coolerOut, separatorIn, sized.bore("effluent 6"));
        tee(HydroUnit.WASH_WATER, wash, "effluent 4", true, sized.bore(HydroUnit.WASH_WATER));

        // The gas: the purge ahead of the purifier, which feeds the compressor; on its discharge the make-up, then the quench.
        line(HydroUnit.PURIFIER_FEED, separatorGas, purifierIn, sized.bore(HydroUnit.PURIFIER_FEED));
        line(HydroUnit.RECYCLE, purified, gasSuction, sized.bore(HydroUnit.RECYCLE));
        line(HydroUnit.PURIFIER_OFF_GAS, regeneration, offGas, sized.bore(HydroUnit.PURIFIER_OFF_GAS));
        line(HydroUnit.TREAT_GAS, gasDischarge, gasIn, sized.bore(HydroUnit.TREAT_GAS));
        line(HydroUnit.HYDROGEN, gasOut, hydrogen, sized.bore(HydroUnit.HYDROGEN));
        tee(HydroUnit.PURGE, purge, HydroUnit.PURIFIER_FEED, true, PURGE_BORE);
        tee(HydroUnit.MAKEUP, makeup, HydroUnit.TREAT_GAS, true, sized.bore(HydroUnit.MAKEUP));
        tee(HydroUnit.QUENCH, quench, HydroUnit.TREAT_GAS, false, sized.bore(HydroUnit.QUENCH));

        line("separator oil", separatorOil, flashIn, sized.bore("separator oil"));
        line("flashed oil", flashOil, oilIn, sized.bore("flashed oil"));
        line(HydroUnit.STRIPPER_FEED, oilHot, oilOut, sized.bore(HydroUnit.STRIPPER_FEED));
        line(HydroUnit.SOUR_WATER, boot, sour, sized.bore(HydroUnit.SOUR_WATER));
        line(HydroUnit.FLASH_GAS, flashGas, flash, sized.bore(HydroUnit.FLASH_GAS));

        valve(HydroUnit.WASH_WATER, HydroUnit.WASH_WATER, true, Duty.FLOW, 0);
        valve(HydroUnit.MAKEUP, HydroUnit.MAKEUP, true, Duty.FLOW, 0);
        valve(HydroUnit.PURGE, HydroUnit.PURGE, true, Duty.PRESSURE, HydroUnit.SEPARATOR_PRESSURE);
        valve(HydroUnit.LETDOWN, "separator oil", false, Duty.LEVEL, 0);
        valve(HydroUnit.FLASH_GAS, HydroUnit.FLASH_GAS, true, Duty.PRESSURE, HydroUnit.FLASH_PRESSURE);
        valve(BOOT_SHUTOFF, HydroUnit.SOUR_WATER, true, Duty.SHUTOFF, 0);
        valve(HydroUnit.SOUR_WATER, HydroUnit.SOUR_WATER, true, Duty.FLOW, DRAIN_MARGIN * WASH_KILOGRAMS);
        level(HydroUnit.HP_SEPARATOR, HydroUnit.LETDOWN, LEVEL);
        boot(HydroUnit.HP_SEPARATOR, BOOT_SHUTOFF, BOOT_LOW, BOOT_HIGH, -46, 14);
        refill(HydroUnit.MAKEUP, HydroUnit.HP_SEPARATOR, HydroUnit.COMPRESSOR, HydroUnit.RECYCLE, -58, 26);
        if (!stripper) {
            valve(OIL_VALVE, HydroUnit.STRIPPER_FEED, false, Duty.LEVEL, 0);
            level(HydroUnit.LP_SEPARATOR, OIL_VALVE, LEVEL);
        } else feedLevel(HydroUnit.LP_SEPARATOR, LEVEL, -22, 14);
    }

    /**
     * What the two drives hold at suction, m³/s: the sheet's 22.71 kg/s of diesel at 503.8 K and 3 bar, and its 260 mol/s of
     * purified gas at 321 K and 46 bar.
     */
    static final double FEED_VOLUME = .0336, RECYCLE_VOLUME = .1547;
    /** The purge's bore, m, over the sheet's 0.025: the start sweeps 0.6 kg/s of hot gas through it, 66 m/s, and a loop that takes less hydrogen vents there. */
    static final double PURGE_BORE = .05;
    /** The heater's fuel gas line. */
    static final String FUEL = "FUEL GAS";
    /** The wash water's set, kg/s. */
    static final double WASH_KILOGRAMS = HydroUnit.WASH_FLOW * .01801528;

    // ---- the start ------------------------------------------------------------------------------------------------------

    /**
     * The make-up while the loop is filled, kg/s: 75 m/s in its 0.05 m line at 54 bar. The drums and lines hold about 80 kg of
     * hydrogen at 47 bar.
     */
    static final double FILLING = .6;
    /** The make-up's set, kg/s: the sheet's 26.75 mol/s of hydrogen. */
    static final double MAKEUP_KILOGRAMS = HydroUnit.MAKEUP_FLOW * .00201588;
    /**
     * What works the make-up once the beds are on gas. X-301 takes gas from 46.5 bar and the purge opens at 47: the make-up holds D-301 between them, so at rest
     * the purge is shut and the light ends leave with X-301's off gas alone. The unit uses 0.93 of the sheet's make-up with the purge shut. The loop takes up
     * some 1.4 kg a bar (1.15 while it was filled, hot) and holds 67 s of K-301's flow outside D-301 (its return from an outage); 60 s is three cycles.
     */
    static final double MAKEUP_PRESSURE = 46.8e5, MAKEUP_REST = .93, MAKEUP_MOST = 4;

    static ControlExamples.Makeup makeup() {
        return new ControlExamples.Makeup(MAKEUP_REST * MAKEUP_KILOGRAMS, MAKEUP_MOST * MAKEUP_KILOGRAMS, MAKEUP_PRESSURE, 1.4e-5, RECYCLE_VOLUME, 3.4, 67, 60);
    }

    /** What the unit's edge takes its products at, Pa: the purge, the purifier's off gas and the flash gas a fuel gas main, the water and the oil their tanks. */
    static final double MAIN = 3e5, TANK = 2e5;
    /** The share of a set a step counts as reached; K the beds may have on gas alone; K a heated stream may lack; K the feed may lack behind E-301 at half load. */
    static final double REACHED = .95, GAS_LIMIT = 503.15, WITHIN = 10, HALF_LOAD = 25;
    /** D-302's level the stripper starts at, percent. */
    static final double COLUMN_START = 35;
    /** The most sulfur the oil may carry, kg/kg. */
    static final double SULFUR_LIMIT = 10e-6;
    /** Online ticks a step may stand still. */
    static final int PATIENCE = 6000;

    private final Map<String, FlowStream> streams = new LinkedHashMap<>();

    /**
     * The supplies at the settled sheet's own streams and the products' voids. The make-up and the wash water stand open behind
     * their shut valves, as a unit's supplies do; the feed and the fuel gas, which have none, are shut.
     */
    public void boundaries() {
        try {
            var body = SheetBody.unpack(HydroUnit.simulatorCase());
            var catalog = MaterialRuntime.active();
            var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
            streams.putAll(SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams());
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet of U-300 is refused", e);
        }
        for (var stream : List.of(HydroUnit.FEED, HydroUnit.WASH_WATER, HydroUnit.MAKEUP)) supply(stream, source(streams.get(stream)), sized.bore(stream), !stream.equals(HydroUnit.FEED));
        var catalog = MaterialRuntime.active();
        supply(FUEL, new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, tools.only(catalog, "Methane")), sized.fires().get(HydroUnit.HEATER).fuelBore(), false);
        sink(HydroUnit.PURGE, PURGE_BORE, MAIN, tools.only(catalog, "Hydrogen"));
        sink(HydroUnit.PURIFIER_OFF_GAS, sized.bore(HydroUnit.PURIFIER_OFF_GAS), MAIN, tools.only(catalog, "Hydrogen"));
        sink(HydroUnit.FLASH_GAS, sized.bore(HydroUnit.FLASH_GAS), MAIN, tools.only(catalog, "Hydrogen"));
        sink(HydroUnit.SOUR_WATER, sized.bore(HydroUnit.SOUR_WATER), TANK, tools.only(catalog, "Water"));
        if (!stripper) sink(LOOP_OIL, sized.bore(HydroUnit.STRIPPER_FEED), TANK, Arrays.stream(streams.get(HydroUnit.STRIPPER_FEED).amounts()).map(n -> n / streams.get(HydroUnit.STRIPPER_FEED).total()).toArray());
    }

    /** R-301's last cycle, or null before its first. */
    public ReactorOperation.@Nullable Shown reactor() {
        return plant.world.reactors().operation().shown(tools.fluidId(unit(HydroUnit.REACTOR)));
    }

    /** The sulfur bound in the oil that leaves R-301, at its effluent nozzle, kg/kg. */
    public double effluentSulfur() {
        return boundSulfur(com.wormzjl.icheme.runtime.fluid.ReactorCut.identity(tools.fluidId(unit(HydroUnit.REACTOR)), com.wormzjl.icheme.runtime.fluid.ReactorCut.Nozzle.EFFLUENT, true));
    }

    /** R-301's hottest thermowell, K; NaN where its last cycle reads none. */
    public double hottest() {
        var shown = reactor();
        return shown == null || shown.readings() == null ? Double.NaN : Arrays.stream(shown.readings().wellKelvin()).max().orElse(Double.NaN);
    }

    private double drumTemperature() {
        var held = state(HydroUnit.HP_SEPARATOR);
        return held == null ? Double.NaN : held.temperature();
    }

    private double charged() {
        var shown = reactor();
        return shown == null ? 0 : shown.feedKilogramsPerSecond();
    }

    private double feed() {
        return streams.get(HydroUnit.FEED).mass();
    }

    /**
     * The start, in the order a crew takes it (the plan's P4a, step 5). One step stands earlier than the plan has it: the level
     * controls go on before the hydrogen comes, not last. An automated valve no program works stands open, so the boot's drain
     * would let the hydrogen out as fast as it comes (measured: 0.60 kg/s in, 0.60 out, the drum at 39 bar), and a level loop keeps
     * its valve shut under its set, so it costs nothing on an empty drum.
     */
    public List<HydroUnitStart.Step> steps() {
        var out = new ArrayList<HydroUnitStart.Step>();
        out.add(new HydroUnitStart.Step("valves, meters, cables and power stand", () -> {
        }, this::ready, this::missing, null, PATIENCE));
        out.add(new HydroUnitStart.Step("every nozzle joined, catalyst in, level controls on", () -> {
            var open = unjoined();
            if (open != null) throw new IllegalStateException(open);
            boundaries();
            cools(HydroUnit.EFFLUENT_COOLER, HydroUnit.SEPARATOR_TEMPERATURE);
            purifies(HydroUnit.PURIFIER, HydroUnit.PURIFIER_PRESSURE);
            load(HydroUnit.REACTOR, HydroUnit.reactor(), HydroCatalysts.LOADED);
            controls();
        }, () -> true, () -> "", null, PATIENCE));
        out.add(new HydroUnitStart.Step("loop filled with hydrogen", () -> flow(HydroUnit.MAKEUP, FILLING), () -> pressure(HydroUnit.HP_SEPARATOR) >= REACHED * HydroUnit.SEPARATOR_PRESSURE,
                this::status, () -> pressure(HydroUnit.HP_SEPARATOR) / 1e5, PATIENCE));
        // Filling heats the gas in the drum to some 140 C by compression. Cooled in a closed loop it would lose a quarter of its pressure and stall the compressor,
        // which works against the reactor's inlet: the make-up sweeps it out through the purge valve first, which holds the pressure.
        out.add(new HydroUnitStart.Step("the hot gas swept out", () -> {
        }, () -> pressure(HydroUnit.HP_SEPARATOR) >= REACHED * HydroUnit.SEPARATOR_PRESSURE && drumTemperature() <= HydroUnit.SEPARATOR_TEMPERATURE + WITHIN, this::status, () -> -drumTemperature(), PATIENCE));
        out.add(new HydroUnitStart.Step("wash water on", () -> flow(HydroUnit.WASH_WATER, WASH_KILOGRAMS), () -> true, this::status, null, PATIENCE));
        out.addAll(HydroUnitStart.compressorBehindPurifier(share -> drive(HydroUnit.COMPRESSOR, share * RECYCLE_VOLUME, true), () -> driven(HydroUnit.COMPRESSOR) / RECYCLE_VOLUME, () -> product() / streams.get(HydroUnit.RECYCLE).mass(),
                () -> pressure(HydroUnit.HP_SEPARATOR) >= REACHED * HydroUnit.SEPARATOR_PRESSURE, this::status, this, PATIENCE));
        out.add(new HydroUnitStart.Step("beds on gas, at most 230 C", () -> {
            flow(HydroUnit.MAKEUP, MAKEUP_KILOGRAMS);
            makeup(HydroUnit.MAKEUP, makeup());
        }, () -> hottest() <= GAS_LIMIT, this::status, null, PATIENCE));
        out.add(HydroUnitStart.hydrogenBeforeOil(() -> reactor() == null ? 0 : reactor().hydrogenKilogramsPerSecond(), () -> REACHED * streams.get(HydroUnit.HYDROGEN).mass(), this::status, this, PATIENCE));
        out.add(new HydroUnitStart.Step("half the oil through the beds", () -> {
            supply(HydroUnit.FEED, true);
            drive(HydroUnit.CHARGE_PUMP, HydroUnit.START_SHARE * FEED_VOLUME, true);
        }, () -> charged() >= REACHED * HydroUnit.START_SHARE * feed(), this::status, this::charged, PATIENCE));
        out.add(new HydroUnitStart.Step("heater at 335 C, the reactor converting, the exchanger at its duty", () -> {
            tools.fire(unit(HydroUnit.HEATER), HydroUnit.REACTOR_INLET);
            supply(FUEL, true);
        }, () -> temperature(HydroUnit.CHARGE) >= HydroUnit.REACTOR_INLET - WITHIN && reactor() != null && reactor().converting() && temperature("feed 2") >= HydroUnit.FEED_PREHEAT - HALF_LOAD,
                this::status, () -> temperature("feed 2"), PATIENCE));
        out.add(new HydroUnitStart.Step("all of the oil", () -> drive(HydroUnit.CHARGE_PUMP, FEED_VOLUME, true),
                () -> charged() >= REACHED * feed() && temperature(HydroUnit.CHARGE) >= HydroUnit.REACTOR_INLET - WITHIN, this::status, this::charged, PATIENCE));
        if (stripper) {
            // The column takes nothing until it runs: D-302 collects the oil it starts on, a third of the drum in some 60 s of the process.
            out.add(new HydroUnitStart.Step("oil in D-302 for the stripper, its pumps' drives armed, the column complete", () -> {
            }, () -> levelPercent(HydroUnit.LP_SEPARATOR, false) >= COLUMN_START && tools.complete() && tools.prepareColumnDrives(), () -> status() + " " + plant.faults(),
                    () -> levelPercent(HydroUnit.LP_SEPARATOR, false), PATIENCE));
            out.add(new HydroUnitStart.Step("T-301 runs on the flashed oil", () -> {
                String[] refused = {null};
                tools.start(refused);
                if (refused[0] != null) throw new IllegalStateException(refused[0]);
            }, () -> tools.past() && tools.fed(), this::status, null, PATIENCE));
            out.add(new HydroUnitStart.Step("T-301's feed on D-302's level", () -> feedLevels(true), () -> atLevel(HydroUnit.LP_SEPARATOR), this::status, null, PATIENCE));
        }
        out.add(new HydroUnitStart.Step("levels at their sets", () -> {
        }, () -> atLevel(HydroUnit.HP_SEPARATOR) && atLevel(HydroUnit.LP_SEPARATOR) && Math.abs(pressure(HydroUnit.HP_SEPARATOR) / HydroUnit.SEPARATOR_PRESSURE - 1) <= .02,
                this::status, () -> levelPercent(HydroUnit.LP_SEPARATOR, false), PATIENCE));
        // The separator still holds the start's oil: it washes out with what follows, by half in some 280 s of the process.
        out.add(new HydroUnitStart.Step("the separator's oil on its specification", () -> {
        }, () -> boundSulfur(HydroUnit.HP_SEPARATOR) <= SULFUR_LIMIT, this::status, () -> -1e6 * boundSulfur(HydroUnit.HP_SEPARATOR), PATIENCE));
        if (stripper) out.add(new HydroUnitStart.Step("the diesel on its specification", () -> {
        }, () -> sulfur(PRODUCT) <= SULFUR_LIMIT, this::status, () -> -1e6 * sulfur(PRODUCT), PATIENCE));
        return out;
    }

    /** Whether drum {@code tag}'s body stands within a tenth of its level's set. */
    public boolean atLevel(String tag) {
        return Math.abs(levelPercent(tag, false) / LEVEL - 1) <= .1;
    }

    /** The share of methane, ethane and propane in D-301's gas, by moles. */
    public double lightShare() {
        return gasShare(HydroUnit.HP_SEPARATOR, "Methane") + gasShare(HydroUnit.HP_SEPARATOR, "Ethane") + gasShare(HydroUnit.HP_SEPARATOR, "Propane");
    }

    /** What K-301 takes, as a share of what it is asked for. */
    public double recycled() {
        return driven(HydroUnit.COMPRESSOR) / RECYCLE_VOLUME;
    }

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var shown = reactor();
        var wells = shown == null || shown.readings() == null ? "none" : Arrays.stream(shown.readings().wellKelvin()).mapToObj(k -> String.format(Locale.ROOT, "%.0f", k - 273.15)).toList().toString();
        return String.format(Locale.ROOT, "D-301 %.2f bar %.0f C level %.1f boot %.1f; D-302 %.2f bar level %.1f; K-301 %.4f m3/s; P-301 %.4f m3/s %s; feed 2 %.0f C charge %.0f C; R-301 feed %.2f hydrogen %.3f converting %s wells %s conditions %s; H2 %.2f%%; S %.2f, D-302 %.2f ppm; kg/s feed %.2f wash %.3f makeup %.4f purge %.4f water %.3f flash %.4f oil %.2f",
                pressure(HydroUnit.HP_SEPARATOR) / 1e5, drumTemperature() - 273.15, levelPercent(HydroUnit.HP_SEPARATOR, false), levelPercent(HydroUnit.HP_SEPARATOR, true), pressure(HydroUnit.LP_SEPARATOR) / 1e5, levelPercent(HydroUnit.LP_SEPARATOR, false),
                driven(HydroUnit.COMPRESSOR), driven(HydroUnit.CHARGE_PUMP), plant.world.view(tools.fluidId(unit(HydroUnit.CHARGE_PUMP))).status(), temperature("feed 2") - 273.15, temperature(HydroUnit.CHARGE) - 273.15,
                charged(), shown == null ? 0 : shown.hydrogenKilogramsPerSecond(), shown != null && shown.converting(), wells, shown == null ? "none" : shown.conditions() + " " + shown.notices(),
                100 * gasShare(HydroUnit.HP_SEPARATOR, "Hydrogen"), 1e6 * boundSulfur(HydroUnit.HP_SEPARATOR), 1e6 * boundSulfur(HydroUnit.LP_SEPARATOR), crossing(HydroUnit.FEED), crossing(HydroUnit.WASH_WATER), crossing(HydroUnit.MAKEUP), crossing(HydroUnit.PURGE),
                crossing(HydroUnit.SOUR_WATER), crossing(HydroUnit.FLASH_GAS), stripper ? crossing(PRODUCT) : crossing(LOOP_OIL)) + String.format(Locale.ROOT, "; effluent %.3f ppm, D-301's gas %.0f ppm H2S, R-301's activity %s; K-301 %s", 1e6 * effluentSulfur(), 1e6 * gasShare(HydroUnit.HP_SEPARATOR, "HydrogenSulfide"),
                shown == null ? "none" : Arrays.stream(shown.zoneActivity()).mapToObj(a -> String.format(Locale.ROOT, "%.4f", a)).toList(), duty(HydroUnit.COMPRESSOR)) + purified() + (stripper ? stripped() : "");
    }

    /** What the purifier gives the compressor, kg/s. */
    private double product() {
        var view = plant.world.view(tools.fluidId(unit(HydroUnit.PURIFIER)));
        return view == null || view.purifier() == null ? 0 : view.purifier().product();
    }

    private String purified() {
        var view = plant.world.view(tools.fluidId(unit(HydroUnit.PURIFIER)));
        var page = view == null ? null : view.purifier();
        return page == null ? "; X-301 none" : String.format(Locale.ROOT, "; X-301 %s feed %.3f product %.3f off gas %.4f kg/s", view.status(), page.feed(), page.product(), page.offGas());
    }

    private String stripped() {
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        return String.format(Locale.ROOT, "; T-301 %s %s %s feed %.1f C; diesel %.3f kg/s S %.2f ppm, %.2f of it as H2S; naphtha %.3f off-gas %.4f water %.3f steam %.3f kg/s", view == null ? "stands" : view.phase(),
                view == null ? "" : view.conditions().stream().map(c -> c.condition().name()).toList(), view == null || !view.refused() ? "" : "REFUSED", temperature(HydroUnit.STRIPPER_FEED) - 273.15, crossing(PRODUCT), 1e6 * sulfur(PRODUCT), 1e6 * dissolvedSulfur(PRODUCT), crossing(NAPHTHA), crossing(OFF_GAS),
                crossing(STRIPPER_WATER), crossing(STEAM));
    }

    /** The unit's products as the sheet gives them, kg/s, and how far a report may lie from them. */
    static final double DIESEL_RATE = 21.3, NAPHTHA_RATE = 1.4, RATE_BAND = .05, NAPHTHA_BAND = .15;

    /** Adds to {@code out} what report {@code n} finds away from the stripper's duty: the column solved and running, the diesel's and the naphtha's mean flows over the report, kg/s, the diesel's sulfur. */
    public void stripperMisses(int n, double diesel, double naphtha, List<String> out) {
        tools.report(n);
        // A solve pending (OFF_TABLE) is a running column's own: the level loop moves its feed, and it runs on its last table meanwhile.
        var view = plant.world.columnView(plant.position(plant.column.origin()));
        if (view == null || view.phase() != com.wormzjl.icheme.science.plant.column.OperationView.Phase.RUNNING || view.refused() || view.conditions().stream().anyMatch(c -> c.condition() == com.wormzjl.icheme.science.plant.column.Condition.PASSING))
            out.add("T-301 " + stripped());
        double ppm = 1e6 * sulfur(PRODUCT);
        if (!(Math.abs(diesel / DIESEL_RATE - 1) <= RATE_BAND)) out.add("diesel " + diesel + " kg/s");
        if (!(Math.abs(naphtha / NAPHTHA_RATE - 1) <= NAPHTHA_BAND)) out.add("naphtha " + naphtha + " kg/s");
        if (!(ppm <= 1e6 * SULFUR_LIMIT)) out.add("diesel " + ppm + " ppm S");
    }

    /** What the unit takes less what it gives, kg since its first tick, its fuel gas aside. */
    public double imbalance() {
        return booked(HydroUnit.FEED) + booked(HydroUnit.WASH_WATER) + booked(HydroUnit.MAKEUP) + booked(HydroUnit.PURGE) + booked(HydroUnit.PURIFIER_OFF_GAS) + booked(HydroUnit.SOUR_WATER) + booked(HydroUnit.FLASH_GAS) + (stripper ? booked(STEAM) + PRODUCTS.stream().mapToDouble(this::booked).sum() : booked(LOOP_OIL));
    }

    /** The coke on the catalyst, kg. */
    public double coke() {
        var reactor = plant.world.view(tools.fluidId(unit(HydroUnit.REACTOR))).reactor();
        if (reactor == null) return 0;
        double[] share = reactor.zoneCoke(), catalyst = reactor.catalystKilograms();
        double sum = 0;
        for (int z = 0; z < Math.min(share.length, catalyst.length); z++) sum += share[z] * catalyst[z];
        return sum;
    }

    /** What the unit keeps, kg, by where: the two drums' contents, the accounts at the reactor's, the purifier's and the stripper's ports, and the coke on the
     * catalyst, which the oil gives and which a fresh bed takes up fast. */
    public Map<String, Double> parts() {
        var out = new java.util.LinkedHashMap<String, Double>();
        for (var tag : List.of(HydroUnit.HP_SEPARATOR, HydroUnit.LP_SEPARATOR)) out.put(tag, state(tag) == null ? 0 : state(tag).mass());
        var topology = plant.world.powerTopology();
        var reactor = topology.reactor(tools.fluidId(unit(HydroUnit.REACTOR)));
        var purifier = topology.purifier(tools.fluidId(unit(HydroUnit.PURIFIER)));
        out.put(HydroUnit.REACTOR, reactor == null ? 0 : accounts(reactor.accounts()));
        out.put(HydroUnit.PURIFIER, purifier == null ? 0 : accounts(purifier.accounts()));
        if (stripper) out.put("T-301", columnHeld());
        out.put("coke", coke());
        return out;
    }

    /** The sum of {@link #parts}, kg. */
    public double held() {
        return parts().values().stream().mapToDouble(Double::doubleValue).sum();
    }
}

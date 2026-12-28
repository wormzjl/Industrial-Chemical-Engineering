package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.ReactorOperation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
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
 *              fuel gas          P-302   A-301                            receiver
 *                 |                #      ##                               ## condenser
 *                 |                m      ##                               ####
 *                 |                       ##                               ####
 *                 |                       ##                               ####
 *                 |                       ##
 *         P-301 H-301  R-301 E-301 E-302  ##     D-301 D-302        T-301
 *          ##   ####    ####   #  ##  #   ##      ##   ##        p#  ####
 *  feed -> ##   ####    ####   #  ##  #   ##      ##   ##        p#  ####
 *          ##   ####    ####   #  ##  #   ##      ##   ##            ####
 *               ####    ####      ##  #   ##      ##   ##            ####
 *                                    E-303##           ##
 *                                         ##
 *                                         ##
 *                                                     T-302
 *                                                      #
 *                                        K-301
 *                                         ####
 *                                         ####
 *                                        motor
 *
 *                                     |       | | | | | | |
 *                                     |       | | | | | | |
 *                                  make-up  wash water, purge, relief, sour water, lean and rich solvent, flash gas
 * </pre>
 * The effluent runs down through the exchangers' shells on their north side; the feed, the hydrogen and the flashed oil enter their
 * tubes from the south, where the bundles are drawn. D-301's gas leaves its hydrogen
 * sulfide to the solvent in T-302, gives the purge to U-800, goes to the compressor and back west, takes the make-up, then gives the quench. Without T-301 the loop's oil leaves on the south
 * edge too. P-302 lifts the wash water from U-700's header to the effluent, a plunger pump whose speed is its flow. The only meters ahead of a pressure valve have the high-pressure drum between.
 *
 * <p>The offsets below are from the stripper's column. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder in its own
 * box to the east, or not at all: the high-pressure loop runs alone, its oil then ending in a void.
 */
public final class HydroDieselRig extends HydroUnitRig {
    /** The box: the stripper's rig reaches 16 cells round its own units, and the make-up's compression stands west of the feed. */
    public static final BlockPos BELOW = new BlockPos(-134 - width(HydroUnit.TRAIN), 0, -31), ABOVE = new BlockPos(24, 44, 42);
    /**
     * The recycle compressor's motor, kW, and its base speed, rpm: the speed the frame takes its set flow at (0.0188 m³ a turn, so
     * 0.158 m³/s at 503 rpm). It takes some 160 kW from 45.5 to 54 bar. A motor gives its full power from its base speed up and its full torque below it, and a piston
     * frame's torque goes with its pressures, not its speed: 160 kW based at 800 rpm gave 95 kW at 478 rpm, and stalled.
     */
    static final double COMPRESSOR_KILOWATTS = 200, COMPRESSOR_SPEED = 480;
    /** The drums' levels, percent of their height, a minute or two of the oil: the drums stand in series, and each fills to its set before the next gets any. The water's in the boot, percent of its depth. */
    public static final double LEVEL = 25, BOOT_LEVEL = 50;
    /** The loop's oil where no stripper takes it. */
    public static final String LOOP_OIL = "LOOP OIL";
    /** T-301's stripping steam and its products, by their lines' names on the column's rig: gas, naphtha, water and the unit's diesel. */
    public static final String STEAM = "steam", OFF_GAS = "offgas", NAPHTHA = "distillate", STRIPPER_WATER = "water", PRODUCT = CrudeUnitPlant.BOTTOMS;
    private static final List<String> PRODUCTS = List.of(OFF_GAS, NAPHTHA, STRIPPER_WATER, PRODUCT);
    /** The valve at the stripper feed's end without a stripper. */
    static final String OIL_VALVE = "LV-302";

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
        plant.services = Service::diesel;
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
        powered(HydroUnit.TRAIN.coolers().toArray(String[]::new));
        holds(HydroUnit.CHARGE_PUMP, FEED_VOLUME);
        holds(HydroUnit.COMPRESSOR, RECYCLE_VOLUME);
    }

    private void units() {
        pump(HydroUnit.CHARGE_PUMP, Heading.NORTH, -118, 0);
        heater(HydroUnit.HEATER, Heading.NORTH, -107, 0);
        reactor(HydroUnit.REACTOR, HydroUnit.reactor(), Heading.NORTH, -92, 0);
        filled(HydroUnit.REACTOR, HydroUnit.reactor(), List.of());
        // The exchangers' channels to the south: the effluent runs in their shells on the north, what it heats on the south.
        exchanger(HydroUnit.FEED_EXCHANGER, Heading.SOUTH, -77, 0);
        exchanger(HydroUnit.HYDROGEN_EXCHANGER, Heading.SOUTH, -71, 0);
        exchanger(HydroUnit.STRIPPER_EXCHANGER, Heading.SOUTH, -63, 0);
        cooler(HydroUnit.EFFLUENT_COOLER, Heading.SOUTH, -55, -12);
        charged(LoopAbsorber.takesFrom(HydroUnit.ABSORBER.pressure()), HydroUnit.HP_SEPARATOR);
        drum(HydroUnit.HP_SEPARATOR, Heading.SOUTH, 4, -40, 0);
        drum(HydroUnit.LP_SEPARATOR, Heading.SOUTH, 3, -30, 0);
        absorber(HydroUnit.ABSORBER, HydroUnit.ABSORBER.design(MaterialRuntime.active(), streams, HydroUnit.ABSORBER.pressure()), Heading.NORTH, -34, 20);
        compressor(HydroUnit.COMPRESSOR, Heading.NORTH, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, -56, 20);
        plunger(HydroUnit.WASH_PUMP, Heading.NORTH, WASH_KILOGRAMS / SourWaterUnit.WATER_DENSITY, HydroUnit.WASH_PRESSURE, -64, -28);
        train(HydroUnit.TRAIN, streams, BELOW.getX());
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var feed = edge(HydroUnit.FEED, generator(), -130, 0, 3, EAST, 4);
        var fuel = edge(FUEL, generator(), -104, 0, -14, SOUTH, 4);
        var wash = openEdge(HydroUnit.WASH_WATER, generator(), WASH_END, NORTH, 4);
        var makeup = openEdge(HydroUnit.MAKEUP, generator(), MAKEUP_END, NORTH, 4);
        var purge = openEdge(LoopAbsorber.PURGE, sink(), PURGE_END, NORTH, 4);
        var relief = edge(RELIEF, sink(), -39, 0, 36, NORTH, 4);
        var sour = openEdge(HydroUnit.SOUR_WATER, sink(), SOUR_END, NORTH, 4);
        var flash = edge(HydroUnit.FLASH_GAS, sink(), -26, 0, 36, NORTH, 4);
        var lean = openEdge(LoopAbsorber.LEAN, generator(), LEAN_END, NORTH, 4);
        var rich = openEdge(LoopAbsorber.RICH, sink(), RICH_END, NORTH, 4);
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
        var sourIn = valved(Role.FEED);
        var leanIn = valved(Role.REFLUX);
        var treatedOut = valved(Role.VAPOUR_OUTLET);
        var richOut = valved(Role.BOTTOMS);
        var gasSuction = lead(HydroUnit.COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(HydroUnit.COMPRESSOR, Role.DISCHARGE);
        var washIn = lead(HydroUnit.WASH_PUMP, Role.SUCTION);
        var washOut = lead(HydroUnit.WASH_PUMP, Role.DISCHARGE);
        trainLeads();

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
        washed(HydroUnit.WASHED, HydroUnit.WASH_PUMP, washOut, "effluent 4", true);

        // The gas: the relief ahead of the absorber, the purge behind it; on the compressor's discharge the make-up, then the quench.
        line(LoopAbsorber.GAS, separatorGas, sourIn, sized.bore(LoopAbsorber.GAS));
        line(LoopAbsorber.LEAN, lean, leanIn, sized.bore(LoopAbsorber.LEAN));
        line(LoopAbsorber.RICH, richOut, rich, sized.bore(LoopAbsorber.RICH));
        treatedGas(HydroUnit.RECYCLE, treatedOut, gasSuction, purge, streams);
        line(HydroUnit.TREAT_GAS, gasDischarge, gasIn, sized.bore(HydroUnit.TREAT_GAS));
        line(HydroUnit.HYDROGEN, gasOut, hydrogen, sized.bore(HydroUnit.HYDROGEN));
        branch(RELIEF, LoopAbsorber.GAS, relief, true, RELIEF_BORE);
        trainLines(makeup, HydroUnit.TREAT_GAS, MAKEUP_KILOGRAMS);
        branch(HydroUnit.QUENCH, HydroUnit.TREAT_GAS, quench, false, sized.bore(HydroUnit.QUENCH));

        line("separator oil", separatorOil, flashIn, sized.bore("separator oil"));
        line("flashed oil", flashOil, oilIn, sized.bore("flashed oil"));
        line(HydroUnit.STRIPPER_FEED, oilHot, oilOut, sized.bore(HydroUnit.STRIPPER_FEED));
        line(HydroUnit.SOUR_WATER, boot, sour, sized.bore(HydroUnit.SOUR_WATER));
        line(HydroUnit.FLASH_GAS, flashGas, flash, sized.bore(HydroUnit.FLASH_GAS));

        // Last, across the whole unit: it goes round what stands.
        line(HydroUnit.WASH_WATER, wash, washIn, SourWaterUnit.branch(WASH_KILOGRAMS));

        valve(RELIEF, RELIEF, true, Duty.PRESSURE, HydroUnit.SEPARATOR_PRESSURE);
        valve(LoopAbsorber.PURGE, LoopAbsorber.PURGE, true, Duty.FLOW, streams.get(LoopAbsorber.PURGE).mass());
        valve(HydroUnit.LETDOWN, "separator oil", false, Duty.LEVEL, 0);
        valve(HydroUnit.FLASH_GAS, HydroUnit.FLASH_GAS, true, Duty.PRESSURE, HydroUnit.FLASH_PRESSURE);
        valve(HydroUnit.SOUR_WATER, HydroUnit.SOUR_WATER, true, Duty.LEVEL, 0);
        treated(HydroUnit.RECYCLE);
        level(HydroUnit.HP_SEPARATOR, HydroUnit.LETDOWN, LEVEL);
        boot(HydroUnit.HP_SEPARATOR, HydroUnit.SOUR_WATER, BOOT_LEVEL);
        lowSuction(HydroUnit.WASH_PUMP, HydroUnit.WASH_WATER, -59, -23);
        refill(HydroUnit.MAKEUP, HydroUnit.HP_SEPARATOR, HydroUnit.COMPRESSOR, HydroUnit.RECYCLE, makeup(), -58, 26);
        permissive(HydroUnit.CHARGE_PUMP, HydroUnit.HYDROGEN, HYDROGEN_STANDS, HYDROGEN_GONE, HydroUnit.LP_SEPARATOR, HydroUnit.REACTOR, -114, 14);
        if (!stripper) {
            valve(OIL_VALVE, HydroUnit.STRIPPER_FEED, false, Duty.LEVEL, 0);
            level(HydroUnit.LP_SEPARATOR, OIL_VALVE, LEVEL);
        } else feedLevel(HydroUnit.LP_SEPARATOR, LEVEL, -22, 14);
    }

    /**
     * What the two drives hold at suction, m³/s: the sheet's 22.71 kg/s of diesel at 503.8 K and 3 bar, and its 260 mol/s of
     * treated gas at 325 K and 46.4 bar.
     */
    static final double FEED_VOLUME = .0336, RECYCLE_VOLUME = .1551;
    /** The relief's bore, m, over the sheet's 0.025: it passes 0.6 kg/s of hot gas at 66 m/s, ten times what the make-up's compression gives; a loop that takes less hydrogen vents there. */
    static final double RELIEF_BORE = .05;
    /** The solvent's two ends on the south edge, from the base. */
    static final BlockPos LEAN_END = new BlockPos(-33, 0, 36), RICH_END = new BlockPos(-30, 0, 36);
    /** Its hydrogen's two, the make-up from U-800's header and the purge to its feed. */
    static final BlockPos MAKEUP_END = trainEnd(BELOW.getX(), 36), PURGE_END = new BlockPos(-44, 0, 36);
    /** Its waters' two, the wash water from U-700's header and the sour water to its drum. */
    static final BlockPos WASH_END = new BlockPos(-47, 0, 36), SOUR_END = new BlockPos(-36, 0, 36);
    /** The heater's fuel gas line. */
    static final String FUEL = "FUEL GAS";
    /** The wash water, kg/s, which its pump's drive holds. */
    static final double WASH_KILOGRAMS = HydroUnit.WASH_FLOW * .01801528;

    /** The marks of the hydrogen to R-301, kg/s, its oil waits for: 0.9 and 0.5 of the sheet's. */
    static final double HYDROGEN_STANDS = .453, HYDROGEN_GONE = .252;
    /** The make-up valve's own set, kg/s: the sheet's 26.0 mol/s of hydrogen. */
    static final double MAKEUP_KILOGRAMS = HydroUnit.MAKEUP_FLOW * .00201588;
    /**
     * What works the make-up. T-302 takes all gas over 46.5 bar and so holds D-301 there; the relief opens at 47. The make-up's set is T-302's pressure, so at rest
     * D-301 lacks nothing and the relief is shut. The unit uses the sheet's make-up: what reacts, what leaves in the oil, and the purge, which its valve holds. The loop takes up
     * some 1.4 kg a bar (1.15 while it was filled, hot) and holds 67 s of K-301's flow outside D-301 (its return from an outage); 60 s is three cycles.
     * The most, kg/s, is what its own compression gives ({@link #train}).
     */
    static final double MAKEUP_PRESSURE = LoopAbsorber.takesFrom(HydroUnit.ABSORBER.pressure()), MAKEUP_MOST = SPARE * MAKEUP_KILOGRAMS;

    static ControlExamples.Makeup makeup() {
        return new ControlExamples.Makeup(MAKEUP_KILOGRAMS, MAKEUP_MOST, MAKEUP_PRESSURE, HydroUnit.SEPARATOR_PRESSURE, 1.4e-5, RECYCLE_VOLUME, 3.4, 67, 60);
    }

    /** What the unit's edge takes its products at, Pa: the relief and the flash gas a fuel gas main, the oil its tank. */
    static final double MAIN = 3e5, TANK = 2e5;
    /** The most sulfur the oil may carry, kg/kg. */
    static final double SULFUR_LIMIT = 10e-6;

    private final Map<String, FlowStream> streams = sheet("U-300", HydroUnit.simulatorCase());

    @Override
    protected void settings() {
        boundaries();
        cools(HydroUnit.EFFLUENT_COOLER, HydroUnit.SEPARATOR_TEMPERATURE);
        tools.fire(unit(HydroUnit.HEATER), HydroUnit.REACTOR_INLET);
    }

    @Override
    protected Map<String, Double> oils() {
        return Map.of(HydroUnit.REACTOR, feed());
    }

    @Override
    protected List<String> products() {
        return stripper ? PRODUCTS : List.of(LOOP_OIL);
    }

    /** The supplies at the settled sheet's own streams, open, and the products' voids. */
    private void boundaries() {
        loopEnds(streams);
        waterEnds(List.of(HydroUnit.WASH_WATER), List.of(HydroUnit.SOUR_WATER));
        supply(HydroUnit.FEED, source(streams.get(HydroUnit.FEED)), sized.bore(HydroUnit.FEED), true);
        var catalog = MaterialRuntime.active();
        supply(FUEL, new FluidDeviceSpec(1, 298.15, CrudeUnitPlant.FUEL_SUPPLY, tools.only(catalog, "Methane")), sized.fires().get(HydroUnit.HEATER).fuelBore(), true);
        sink(RELIEF, RELIEF_BORE, MAIN, tools.only(catalog, "Hydrogen"));
        sink(HydroUnit.FLASH_GAS, sized.bore(HydroUnit.FLASH_GAS), MAIN, tools.only(catalog, "Hydrogen"));
        if (!stripper) sink(LOOP_OIL, sized.bore(HydroUnit.STRIPPER_FEED), TANK, shares(streams.get(HydroUnit.STRIPPER_FEED)));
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

    /** The oil the unit is laid out for, kg/s. */
    public double feed() {
        return streams.get(HydroUnit.FEED).mass();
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
                100 * gasShare(HydroUnit.HP_SEPARATOR, "Hydrogen"), 1e6 * boundSulfur(HydroUnit.HP_SEPARATOR), 1e6 * boundSulfur(HydroUnit.LP_SEPARATOR), crossing(HydroUnit.FEED), crossing(HydroUnit.WASH_WATER), crossing(HydroUnit.MAKEUP), crossing(RELIEF),
                crossing(HydroUnit.SOUR_WATER), crossing(HydroUnit.FLASH_GAS), stripper ? crossing(PRODUCT) : crossing(LOOP_OIL)) + String.format(Locale.ROOT, "; effluent %.3f ppm, D-301's gas %.0f ppm H2S, R-301's activity %s; K-301 %s", 1e6 * effluentSulfur(), 1e6 * gasShare(HydroUnit.HP_SEPARATOR, "HydrogenSulfide"),
                shown == null ? "none" : Arrays.stream(shown.zoneActivity()).mapToObj(a -> String.format(Locale.ROOT, "%.4f", a)).toList(), duty(HydroUnit.COMPRESSOR)) + washing() + absorbed() + String.format(Locale.ROOT, ", purge %.4f kg/s", crossing(LoopAbsorber.PURGE)) + trainStatus() + (stripper ? stripped() : "");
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
        return booked(HydroUnit.FEED) + booked(HydroUnit.WASH_WATER) + booked(HydroUnit.MAKEUP) + booked(LoopAbsorber.LEAN) + booked(LoopAbsorber.RICH) + booked(RELIEF) + booked(LoopAbsorber.PURGE) + booked(HydroUnit.SOUR_WATER) + booked(HydroUnit.FLASH_GAS) + (stripper ? booked(STEAM) + PRODUCTS.stream().mapToDouble(this::booked).sum() : booked(LOOP_OIL));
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

    /** What the unit keeps, kg, by where: the two drums' contents, the accounts at the reactor's, the absorber's and the stripper's ports, and the coke on the
     * catalyst, which the oil gives and which a fresh bed takes up fast. */
    public Map<String, Double> parts() {
        var out = new java.util.LinkedHashMap<String, Double>();
        for (var tag : List.of(HydroUnit.HP_SEPARATOR, HydroUnit.LP_SEPARATOR)) out.put(tag, state(tag) == null ? 0 : state(tag).mass());
        var topology = plant.world.powerTopology();
        var reactor = topology.reactor(tools.fluidId(unit(HydroUnit.REACTOR)));
        out.put(HydroUnit.REACTOR, reactor == null ? 0 : accounts(reactor.accounts()));
        out.put(HydroUnit.ABSORBER.tag(), absorberHeld());
        if (stripper) out.put("T-301", columnHeld());
        out.put("coke", coke());
        return out;
    }

    /** The sum of {@link #parts}, kg. */
    public double held() {
        return parts().values().stream().mapToDouble(Double::doubleValue).sum();
    }
}

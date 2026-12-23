package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import static net.minecraft.core.Direction.*;

/**
 * U-300, the diesel hydrotreater, as a plant (batch 2026-12-23-test-world-hydroprocessing, P4r): {@link HydroUnit.Sized}'s
 * equipment laid west to east in the order the oil passes it, north up, the spawn on the north.
 *
 * <pre>
 *  north, the spawn's side; a character is 2 blocks, x from -134                              receiver
 *                 fuel gas              wash water                                             ##  condenser
 *                    |                     |                                                   ##  ##
 *                    |                     |                                                   ##  ##
 *                    |                     |
 *          P-301 H-301   R-301   E-301 E-302 E-303 A-301   D-301 D-302                              T-301
 *  feed -> ##    ####    ####      #    ##    ##   ####     ##    ##                          p#    ####
 *          ##    ####    ####      #    ##    ##   ####     ##    ##                          ##    ####
 *          ##    ####    ####      #    ##    ##   ####     ##    ##                                ####
 *          motor ####    ####           ##         ####     ##    ##
 *                                                  ####
 *                                               K-301
 *                                               #####
 *                                               #####
 *                                               motor
 *                                          |            |    |    |     |
 *                                       make-up       purge sour flash (loop oil, without T-301)
 *                                                           water gas
 * </pre>
 * The effluent runs down through the exchangers' shells on their north side; the feed, the hydrogen and the flashed oil enter their
 * tubes from the south, where the bundles are drawn. The gas goes back west from the compressor, takes the make-up, then gives the
 * quench. The only meters ahead of a pressure valve have the high-pressure drum between.
 *
 * <p>The offsets below are from the stripper's column. Its rig ({@link CrudeUnitPlant.Rig}) stands on the same builder in its own
 * box to the east, or not at all: the high-pressure loop runs alone, its oil then ending in a void.
 */
public final class HydroDieselRig extends HydroUnitRig {
    /** The box: the stripper's rig reaches 16 cells round its own units. */
    public static final BlockPos BELOW = new BlockPos(-134, 0, -31), ABOVE = new BlockPos(24, 44, 42);
    /** The recycle compressor's motor: the frame takes 0.251 m³/s at 800 rpm, {@code CompressorDesign}'s own speed; the drive turns it down to the set flow. */
    static final double COMPRESSOR_KILOWATTS = 160, COMPRESSOR_SPEED = 800;
    /** The levels' sets, percent of the drum's height; the boot's drain opens and shuts, percent of the boot's depth. */
    public static final double LEVEL = 50, BOOT_LOW = 30, BOOT_HIGH = 70;
    /** The boot's drain runs at this many times the wash water while it is open. */
    static final double DRAIN_MARGIN = 1.5;
    /** The loop's oil where no stripper takes it. */
    public static final String LOOP_OIL = "LOOP OIL";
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
        if (stripper) tools.finish();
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
        cooler(HydroUnit.EFFLUENT_COOLER, Heading.SOUTH, -55, 0);
        drum(HydroUnit.HP_SEPARATOR, Heading.SOUTH, 4, -40, 0);
        drum(HydroUnit.LP_SEPARATOR, Heading.SOUTH, 3, -30, 0);
        compressor(HydroUnit.COMPRESSOR, Heading.NORTH, COMPRESSOR_KILOWATTS, COMPRESSOR_SPEED, -56, 20);
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var feed = edge(HydroUnit.FEED, generator(), -130, 0, 3, EAST, 4);
        var fuel = edge(FUEL, generator(), -104, 0, -14, SOUTH, 4);
        var wash = edge(HydroUnit.WASH_WATER, generator(), -58, 0, -14, SOUTH, 4);
        var makeup = edge(HydroUnit.MAKEUP, generator(), -64, 0, 36, NORTH, 4);
        var purge = edge(HydroUnit.PURGE, sink(), -44, 0, 36, NORTH, 4);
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
        var gasSuction = lead(HydroUnit.COMPRESSOR, Role.SUCTION);
        var gasDischarge = lead(HydroUnit.COMPRESSOR, Role.DISCHARGE);

        line(HydroUnit.FEED, feed, suction, sized.bore(HydroUnit.FEED));
        line("feed 1", discharge, feedIn, sized.bore("feed 1"));
        line("feed 2", feedOut, convectionIn, sized.bore("feed 2"));
        line("crossover", convectionOut, radiantIn, sized.bore("feed 2"));
        line(HydroUnit.CHARGE, radiantOut, charge, sized.bore(HydroUnit.CHARGE));
        line(FUEL, fuel, burners, java.util.Objects.requireNonNull(sized.fires().get(HydroUnit.HEATER)).fuelBore());

        line(HydroUnit.EFFLUENT, effluent, feedShellIn, sized.bore(HydroUnit.EFFLUENT));
        line("effluent 2", feedShellOut, gasShellIn, sized.bore("effluent 2"));
        line("effluent 3", gasShellOut, oilShellIn, sized.bore("effluent 3"));
        line("effluent 4", oilShellOut, coolerIn, sized.bore("effluent 4"));
        line("effluent 6", coolerOut, separatorIn, sized.bore("effluent 6"));
        tee(HydroUnit.WASH_WATER, wash, "effluent 4", true, sized.bore(HydroUnit.WASH_WATER));

        // The gas: over the compressor's suction the purge; on its discharge the make-up, then the quench.
        line(HydroUnit.RECYCLE, separatorGas, gasSuction, sized.bore(HydroUnit.RECYCLE));
        line(HydroUnit.TREAT_GAS, gasDischarge, gasIn, sized.bore(HydroUnit.TREAT_GAS));
        line(HydroUnit.HYDROGEN, gasOut, hydrogen, sized.bore(HydroUnit.HYDROGEN));
        tee(HydroUnit.PURGE, purge, HydroUnit.RECYCLE, true, sized.bore(HydroUnit.PURGE));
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
        if (!stripper) {
            valve(OIL_VALVE, HydroUnit.STRIPPER_FEED, false, Duty.LEVEL, 0);
            level(HydroUnit.LP_SEPARATOR, OIL_VALVE, LEVEL);
        }
    }

    /**
     * What the two drives hold at suction, m³/s: the sheet's 22.71 kg/s of diesel at 503.8 K and 3 bar, and its 260 mol/s of
     * recycle gas at 318 K and 47 bar.
     */
    static final double FEED_VOLUME = .0336, RECYCLE_VOLUME = .1497;
    /** The heater's fuel gas line. */
    static final String FUEL = "FUEL GAS";
    /** The wash water's set, kg/s. */
    static final double WASH_KILOGRAMS = HydroUnit.WASH_FLOW * .01801528;
}

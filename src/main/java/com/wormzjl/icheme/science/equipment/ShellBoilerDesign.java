package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;

import java.util.ArrayList;
import java.util.List;

/**
 * A packaged shell boiler (steam generation batch, plan section 3.6, 8a WP4): a lying fire-tube drum 1.2 to 3.8 m across in
 * 0.2 m steps, 3 to 10 m long, on two saddles {@link #SADDLE} m high, heated as its {@link BoilerHeater} says. Its rating
 * goes with the shell's volume ({@link #rating}): 0.44 MW on the 1.2 by 3 m drum, 13.3 MW on the 3.8 by 9 m one, the
 * plan's 0.5 to 20 t/h; its heated area with the rating ({@link #area}).
 *
 * <p>Nozzles (8a WP4, the main thread's roles): the feedwater on top near the front ({@code FEEDWATER}, BULK), the steam on
 * top at the middle ({@code VAPOUR_OUTLET}, VAPOUR), the bottom blowdown under the rear ({@code DRAIN}, LIQUID), and a fuel
 * burner's fuel under the front ({@code FUEL}, BULK; a fuel heater only), declared in that order so the boiler unit's nozzles
 * ({@code BoilerCut.Nozzle}) read BULK 0, VAPOUR 0, LIQUID 0 and BULK 1. A solid heater takes its items from its slot, which
 * a hopper can feed, and has no solids nozzles; ash is not modelled. An electric heater takes FE at its service case's gland.
 *
 * <p>The body is plain: the shell with its flat end plates, the firing front (a firing door, a burner or a terminal box), the
 * rear smoke box and, for a fired heater, its stack.
 */
public final class ShellBoilerDesign extends UnitDesign {
    /** The saddles' height: the shell's bottom over the ground, m. */
    static final double SADDLE = 1;
    /** The rating per cubic metre of shell, W/m³ [cand]: packaged three-pass boilers of 0.5 to 20 t/h hold 120 to 150 kW/m³. */
    static final double RATING_PER_VOLUME = 130e3;
    /** The heat flux over the heated area at the rating, W/m² [cand]: a fire-tube boiler's 25 to 35 kW/m². */
    public static final double RATED_FLUX = 26e3;
    /** The smoke box's depth behind the rear plate, m. */
    static final double SMOKE_BOX = .6;

    ShellBoilerDesign() {
        // Support fixed: the design draws its own saddles SADDLE high.
        super(new Sizes(1.2, 3.8, .2,
                Sizes.COMPUTED, 10,
                0, 0,
                Orientation.HORIZONTAL, "shell_boiler.diameter", "shell_boiler.length", null, false,
                1));
    }

    @Override
    public int minLength(double size) {
        // Three rows at least: the feedwater and the fuel in the first, the steam and the blowdown in the last, one free
        // block between the pipes on each side, the saddles clear of the bottom nozzles' pipe blocks.
        return Math.max(3, (int) Math.ceil(1.6 * size - 1e-9));
    }

    @Override
    public int defaultLength(double size) {
        return Math.clamp((int) Math.ceil(2.3 * size - 1e-9), minLength(size), maxLength(size));
    }

    @Override
    public double startSize() {
        return 2.4;
    }

    @Override
    public int startLength(double size) {
        return defaultLength(size);
    }

    /** The shell's volume, m³: the cylinder between its flat end plates. */
    static double shellVolume(double diameter, double length) {
        return Math.PI * diameter * diameter / 4 * length;
    }

    /** The rating, W into the water: {@link #RATING_PER_VOLUME} times the shell's volume. */
    public static double rating(double diameter, double length) {
        return RATING_PER_VOLUME * shellVolume(diameter, length);
    }

    /** The heated area, m²: the furnace and the tube passes, the rating over {@link #RATED_FLUX}. */
    public static double area(double diameter, double length) {
        return rating(diameter, length) / RATED_FLUX;
    }

    @Override
    public Line held(EquipmentShape shape) {
        double d = shape.diameter(), l = shape.tangentLength();
        return new Line("shell_boiler.held", number(rating(d, l) / 1e6), whole(area(d, l)));
    }

    @Override
    public String variant(EquipmentShape shape) {
        return "." + shape.boilerHeater().key();
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), l = shape.tangentLength();
        return List.of(new Line("shell_boiler", size(d), number(l), whole(shape.volume())),
                new Line("shell_boiler.rating", number(rating(d, l) / 1e6), whole(area(d, l))),
                new Line("shell_boiler.heater." + shape.boilerHeater().key()));
    }

    @Override
    void build(ProcessUnit u) {
        var heater = u.shape.boilerHeater();
        double d = u.shape.diameter(), r = d / 2, length = u.shape.tangentLength();
        double y = SADDLE + r, a = ProcessUnit.centre(r), top = y + r;
        int n = ProcessUnit.sides(d);
        // The firing front stands one block clear of the frame's front for the door, the burner or the terminal box.
        double z0 = 1, z1 = z0 + length, plate = .06;
        var f = new Frame(new double[]{a, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.prism(f, r, z0, z1, n, Material.SHELL);
        u.mesh.ring(f, 0, r + .03, z0 - plate, z0, n, 3, Material.HEAD);
        u.mesh.ring(f, 0, r + .03, z1, z1 + plate, n, 3, Material.HEAD);
        var axis = new double[]{a, y, 0};
        u.solids.add(Solid.rod(axis, 2, z0 - plate, z1 + plate, r + .03, 0));
        u.volumes.add(Solid.rod(axis, 2, z0, z1, .94 * r, 0));
        u.round(a, y, z0, z1, r);
        // The drum's node: the lowest inside cell at mid-length.
        u.fluidPoint = new double[]{a, y - r + .01, (z0 + z1) / 2};

        // The firing front: the furnace tube's mouth low on the front plate, under its firing door, burner or terminal box.
        double furnace = y - .3 * r, front = z0 - plate, half = Math.max(.25, .22 * d);
        switch (heater) {
            case SOLID -> u.box(new double[]{a - half, furnace - half, front - .25}, new double[]{a + half, furnace + half, front}, Material.MACHINE, true);
            case FUEL -> {
                var burner = new Frame(new double[]{a, furnace, 0}, new double[]{0, 0, -1}, new double[]{0, 1, 0});
                u.mesh.cylinder(burner, half, -front, -front + .5, ProcessUnit.sides(2 * half), Material.MACHINE);
                u.solids.add(Solid.rod(new double[]{a, furnace, 0}, 2, front - .5, front, half, 0));
            }
            case ELECTRIC -> u.box(new double[]{a - .8 * r, y - .2 * r, front - .3}, new double[]{a + .8 * r, y + .5 * r, front}, Material.CABINET, true);
        }

        // The rear smoke box over the plate's full width; a fired heater's stack rises from its top.
        double back = z1 + plate;
        u.box(new double[]{a - .9 * r, y - .9 * r, back}, new double[]{a + .9 * r, y + .9 * r, back + SMOKE_BOX}, Material.STEELWORK, true);
        if (heater.fired()) {
            double stack = .1 + .12 * d, zs = back + SMOKE_BOX / 2;
            var up = Frame.of(new double[]{a, 0, zs}, 1, 1);
            u.mesh.cylinder(up, stack, y + .9 * r, top + 1.5, ProcessUnit.sides(2 * stack), Material.STEELWORK);
            u.solids.add(ProcessUnit.span(new double[]{a - stack, y + .9 * r, zs - stack}, new double[]{a + stack, top + 1.5, zs + stack}));
        }

        // The nozzles, in the boiler unit's order: feedwater, steam, blowdown, fuel.
        double water = Math.min(PipeSizes.MAX_OUTSIDE, .15 * d), steam = Math.min(PipeSizes.MAX_OUTSIDE, .2 * d);
        // Each at a cell centre over the shell: the feedwater and the fuel in the first row, the blowdown in the last, the
        // steam at the middle, two rows at least behind the feedwater (one free block between their pipes).
        double zFeed = Math.floor(z0) + .5, zLast = Math.ceil(z1 - 1e-9) - .5, zFuel = zFeed, zDrain = zLast;
        double zSteam = Math.min(zLast, Math.max(zFeed + 2, Math.floor((z0 + z1) / 2) + .5));
        u.radialNozzle(ProcessUnit.radial(Role.FEEDWATER, a, y, r, n, zFeed, 1, ColumnStructure.size(.05 * d, water)), r, n);
        u.radialNozzle(ProcessUnit.radial(Role.VAPOUR_OUTLET, a, y, r, n, zSteam, 1, ColumnStructure.size(.1 * d, steam)), r, n);
        u.radialNozzle(ProcessUnit.radial(Role.DRAIN, a, y, r, n, zDrain, -1, ColumnStructure.size(.03 * d, water)), r, n);
        var under = new ArrayList<Double>(List.of(zDrain));
        if (heater == BoilerHeater.FUEL) {
            u.radialNozzle(ProcessUnit.radial(Role.FUEL, a, y, r, n, zFuel, -1, ColumnStructure.size(.03 * d, water)), r, n);
            under.add(zFuel);
        }
        double[] pipes = under.stream().mapToDouble(Double::doubleValue).toArray();
        double w = ProcessUnit.saddleWidth(r);
        u.saddle(ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1, pipes), a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1, pipes), a, y, r, w, 0);
    }
}

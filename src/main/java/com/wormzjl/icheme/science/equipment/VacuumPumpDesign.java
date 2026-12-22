package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.VacuumPump;
import com.wormzjl.icheme.science.machine.VacuumPump.Model;

import java.util.List;

/**
 * A vacuum pump casing on a shaft train (batch 2026-11-10-vacuum-pump, VACUUM_PUMP_PLAN.md sections 2 and 4, owner "Both
 * types & different models"): a liquid ring of one or two stages, or a dry screw, each a catalogue of models. The shape's
 * size is the model's number (1 to 4), its length a liquid ring's stages (1 or 2; the largest ring is single stage only),
 * so a model is the kind and those two: no shape field of its own. The suction and discharge grow from the top at the two
 * ends of a casing at least 3 m long, so their pipe blocks have a full free block between them; the shaft end, its half
 * coupling under its guard, is at the back, where a shaft block joins the driver. A liquid ring is a round casing between
 * its two port heads; its seal is internal (owner V2 B). A dry screw is a ribbed, water-jacketed box.
 */
final class VacuumPumpDesign extends UnitDesign {
    // The catalogue (RINGS, SCREWS, Model) and the law of a model are VacuumPump's (science/machine; codebase review E6), as
    // PrimeMover.MODELS is; this design picks a shape's model and draws it.

    /** The nozzles' line speed at the nominal capacity, m/s (the vendors' flange sizes); below {@code VACUUM_SPEED} at every duty. */
    static final double NOZZLE_SPEED = 25;
    static final double PLINTH = .25, GROUT = .04, BASEPLATE = .16;

    private final boolean ring;

    VacuumPumpDesign(boolean ring) {
        // Computed in its overrides: maxSize, maxLength, lengthRow.
        // Layout 2: the service case at the shaft end, on the machine (batch 2026-12-01-equipment-visual-refinements, case placement).
        super(new Sizes(1, Sizes.COMPUTED, 1,
                1, Sizes.COMPUTED,
                0, 0,
                Orientation.HORIZONTAL, "vacuum_pump.model", null, null, true,
                2));
        this.ring = ring;
    }

    private List<Model> models() {
        return ring ? VacuumPump.RINGS : VacuumPump.SCREWS;
    }

    /** The model of {@code shape}. */
    static Model model(EquipmentShape shape) {
        return VacuumPump.model(shape.kind() == EquipmentShape.Kind.LIQUID_RING_PUMP ? VacuumPump.RINGS : VacuumPump.SCREWS, shape.diameter());
    }

    /** The law of {@code shape}: its type, capacity and design speed. */
    static VacuumPump law(EquipmentShape shape) {
        return VacuumPump.of(model(shape), shape.kind() == EquipmentShape.Kind.DRY_SCREW_PUMP, shape.tangentLength());
    }

    /** The model's name: {@code LR1-500}, {@code LR2-150}, {@code DS-650}. */
    static String name(EquipmentShape shape) {
        var m = model(shape);
        return shape.kind() == EquipmentShape.Kind.LIQUID_RING_PUMP ? "LR" + Math.max(1, (int) shape.tangentLength()) + "-" + m.name() : m.name();
    }

    /** The nozzles' outside diameter, m: the nominal capacity at {@link #NOZZLE_SPEED}, to the nearest 0.05 m. */
    static double nozzle(Model m) {
        return PipeSizes.od(Math.sqrt(4 * m.capacity() / 3600 / (Math.PI * NOZZLE_SPEED)), .05, .4);
    }

    @Override public double maxSize() {
        return models().size();
    }

    /** A ring of one or two stages, the largest single stage only; a screw has none. */
    @Override public int maxLength(double size) {
        return ring && Math.round(size) < VacuumPump.RINGS.size() ? 2 : 1;
    }

    /** A model reads as its capacity, the unit beside the box (the box holds the number only); its name is on the datasheet. */
    @Override public String sizeUnit() {
        return "m³/h";
    }

    @Override public String sizeText(double size) {
        return whole(VacuumPump.model(models(), size).capacity());
    }

    @Override public String lengthRow() {
        return ring ? "vacuum_pump.stages" : null;
    }

    @Override public boolean lengthInMetres() {
        return false;
    }

    @Override public Line held(EquipmentShape shape) {
        var law = law(shape);
        // The middle display's line fits 180 px (UnitTextTest): the shaft power stays on the datasheet, a whole motor rating
        // reads without its decimal (200 kW, 7.5 kW).
        double motor = Motor.ratingFor(law.maximumShaftPower()) / 1e3;
        return new Line("vacuum_pump.held", name(shape), whole(model(shape).capacity()), motor == Math.rint(motor) ? whole(motor) : number(motor));
    }

    @Override public List<Line> datasheet(EquipmentShape shape) {
        var law = law(shape);
        var m = model(shape);
        double blank = law.type().blankOff();
        var lines = new java.util.ArrayList<Line>();
        lines.add(new Line("vacuum_pump." + law.type().key(), name(shape), whole(m.capacity()), whole(m.speed())));
        lines.add(new Line("vacuum_pump.limits", blank >= 100 ? number(blank / 1e3) + " kPa" : whole(blank) + " Pa", number(VacuumPump.MAXIMUM_DISCHARGE / 1e3)));
        lines.add(new Line("vacuum_pump.power", number(law.maximumShaftPower() / 1e3), number(Motor.ratingFor(law.maximumShaftPower()) / 1e3)));
        // The internal seal's heat and water (owner V2 B): all the shaft power at a 5 K rise.
        if (law.type().liquidRing()) lines.add(new Line("vacuum_pump.seal", number(law.maximumShaftPower() / (4186 * 5) * 3.6)));
        return lines;
    }

    /**
     * A liquid ring package as the vendors ship it (owner: "Pump and separator"): from the front, a vertical separator on the
     * skid, the outboard bearing, the front port head with the suction flange on its top, the short ring housing (wider than it
     * is long; two stages a little longer, with a waist between them), the back port head, the drive-end bearing and the
     * coupling. The front head's discharge port runs into the separator's side; the gas leaves from the separator's top; the
     * seal water (internal, owner V2 B) shows as a stub on the housing's side. Every part scales with the model's rotor.
     */
    private void buildRing(ProcessUnit u) {
        var shape = u.shape;
        var m = model(shape);
        var law = law(shape);
        int h = shape.support();
        boolean two = shape.tangentLength() >= 2;
        double w = m.width(), ax = .5, od = nozzle(m);
        double r = .7 * w + .1, rh = r + .05, th = Math.max(.12 + .12 * w, od + .08);
        double housing = two ? 1.8 * r : 1.2 * r;
        double bearingRadius = .2 * w + .06, bearing = .15 + .15 * w;
        double rs = .3 + .3 * w, minimumDeck = PLINTH + GROUT + BASEPLATE;
        double ys = Math.ceil(minimumDeck + rh + .08 - .5) + .5;
        double base = Math.min(ys - rh - .12, Math.floor(ys) - .04) - GROUT - BASEPLATE, deck = base + GROUT + BASEPLATE;
        // Along z: the separator's centre, then the suction (the front head's centre) two cells on at least, clear of it.
        double sepZ = Math.ceil(rs + .05 - .5) + .5, suction = sepZ + 2;
        while (suction - th / 2 - bearing < sepZ + rs + .1) suction += 1;
        double h0 = suction - th / 2, r0 = suction + th / 2, r1 = r0 + housing, h1 = r1 + th;
        var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * rh);
        // The ring housing: one ring, or two with a waist between the stages.
        if (two) {
            double waist = .12 + .1 * w, mid = (r0 + r1) / 2;
            u.mesh.prism(along, r, r0, mid - waist / 2, n, Material.PUMP_CASTING);
            u.mesh.prism(along, .82 * r, mid - waist / 2, mid + waist / 2, n, Material.PUMP_JOINT);
            u.mesh.prism(along, r, mid + waist / 2, r1, n, Material.PUMP_CASTING);
            u.mesh.annulus(along, .82 * r, r, mid - waist / 2, n, 1, Material.PUMP_CASTING);
            u.mesh.annulus(along, .82 * r, r, mid + waist / 2, n, -1, Material.PUMP_CASTING);
        } else u.mesh.prism(along, r, r0, r1, n, Material.PUMP_CASTING);
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, r0, r1, r, 0));
        u.volumes.add(Solid.rod(new double[]{ax, ys, 0}, 2, r0 + .03, r1 - .03, r - .05, 0));
        u.round(ax, ys, r0, r1, r);
        // The two thick port heads, round castings standing on feet.
        for (double[] head : new double[][]{{h0, r0}, {r1, h1}}) {
            u.mesh.band(along, rh, rh, head[0], head[1], n, Material.PUMP_JOINT);
            u.mesh.disc(along, rh, head[0], n, -1, Material.PUMP_DISC);
            u.mesh.disc(along, rh, head[1], n, 1, Material.PUMP_DISC);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, head[0], head[1], rh, 0));
            // The foot stands behind both recessed faces, so their lowest nuts stay clear.
            double in = u.mesh.pumpCoverInset(rh) + .005;
            u.box(new double[]{ax - .8 * rh, deck, head[0] + in}, new double[]{ax + .8 * rh, ys - .6 * rh, head[1] - in}, Mesh.ALL_FACES & ~4, Material.PUMP_CASTING, false);
            u.pedestalPlate(ax, .8 * rh, deck, head[0] + in, head[1] - in);
            u.solids.add(Solid.box(new double[]{ax - .8 * rh, deck, head[0] + .01}, new double[]{ax + .8 * rh, ys - .6 * rh, head[1] - .01}));
        }
        // The bearing housings on their pedestals, outboard of both heads, and the front cover.
        double zb0 = h0 - bearing, zb1 = h1 + bearing, cover = zb0 - .05;
        int nb = ProcessUnit.sides(2 * bearingRadius);
        for (double[] span : new double[][]{{zb0, h0}, {h1, zb1}}) {
            // Into the cover's recessed face at its inboard end.
            double recess = u.mesh.pumpCoverInset(rh);
            u.mesh.prism(along, bearingRadius, span[0] == h1 ? h1 - recess : zb0, span[0] == h1 ? zb1 : h0 + recess, nb, Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, span[0], span[1], bearingRadius, 0));
            double wide = Math.max(.18, .95 * bearingRadius), narrow = .65 * bearingRadius, top = ys - .6 * bearingRadius, p0 = span[0] + .02, p1 = span[1] - .02;
            u.extrude(List.of(new double[]{ax - wide, deck + .04}, new double[]{ax + wide, deck + .04},
                    new double[]{ax + narrow, top}, new double[]{ax - narrow, top}), p0, p1, Material.PUMP_CASTING);
            u.solids.add(Solid.box(new double[]{ax - wide, deck, p0}, new double[]{ax + wide, top, p1}));
            u.pedestalPlate(ax, wide, deck, p0, p1);
        }
        u.mesh.band(along, bearingRadius, bearingRadius, cover, zb0, nb, Material.PUMP_JOINT);
        u.mesh.disc(along, bearingRadius, cover, nb, -1, Material.PUMP_DISC);
        u.mesh.annulus(along, .02 + .03 * w, bearingRadius, zb1, nb, 1, Material.PUMP_CASTING);
        // The seal water's stub on the housing's side, flanged.
        var pipework = u.mesh.pipework();
        double seal = .03 + .02 * w, sealY = ys - .35 * r, sealZ = (r0 + r1) / 2;
        var sideways = Frame.of(new double[]{0, sealY, sealZ}, 0, 1);
        pipework.cylinder(sideways, seal, ax - r - .2, ax - .6 * r, 8, Material.PIPE);
        u.flangePair(new double[]{0, sealY, sealZ}, 0, ax - r - .22, 2 * seal);
        // The discharge: out of a boss on the front head's face beside the bearing housing, along the skid and into the
        // separator's side, flanged at both.
        double rp = Math.max(.04, .4 * od), px = ax + Math.max(bearingRadius + rp + .06, .55 * rh), py = ys - .2 * rh;
        int np = ProcessUnit.sides(2 * rp);
        var crossDischarge = Frame.of(new double[]{0, py, suction}, 0, 1);
        double pair = 2 * PipeSizes.flangeThickness(2 * rp), wall = sepZ + Math.sqrt(rs * rs - (px - ax) * (px - ax));
        var discharge = Frame.of(new double[]{px, py, 0}, 2, 1);
        u.mesh.cylinder(discharge, rp + .045, h0 - .045, h0 + .03, 12, Material.PUMP_CASTING);
        u.flangePair(new double[]{px, py, 0}, 2, h0 - .02 - pair, 2 * rp);
        u.flangePair(new double[]{px, py, 0}, 2, wall + .06, 2 * rp);
        pipework.prism(discharge, rp, wall + .03 + pair, h0 + .01 - pair, np, Material.PIPE);
        u.mesh.prism(discharge, rp, sepZ, wall + .09, np, Material.SHELL);
        u.pipeSolid(rp, crossDischarge.along(ax + .4 * rh), crossDischarge.along(px + rp));
        u.solids.add(Solid.rod(new double[]{px, py, 0}, 2, sepZ, suction + rp, rp, 0));
        // The separator: a vertical vessel on its base ring on the skid, a 2:1 head on top, the gas outlet up out of it.
        double top = deck + 1.3 + 2.4 * rs, apex = .5 * rs;
        var up = Frame.of(new double[]{ax, 0, sepZ}, 1, 1);
        int ns = ProcessUnit.sides(2 * rs);
        u.mesh.prism(up, rs, deck, top, ns, Material.SHELL);
        u.mesh.prism(up, rs + .07, deck, deck + .025, ns, Material.SUPPORT);
        u.mesh.annulus(up, .95 * rs, rs + .07, deck + .025, ns, 1, Material.SUPPORT);
        for (int k = 0; k < 8; k++)
            u.mesh.flangeNut(Frame.of(up.at(Math.PI / 4 * (k + .5), rs + .032, 0), 1, 1), .022, deck + .025, deck + .047, 6, Material.BOLT);
        u.mesh.head(up, rs, top, apex, ns, Material.HEAD);
        u.solids.add(Solid.rod(new double[]{ax, 0, sepZ}, 1, deck, top + apex, rs, 0));
        u.round(new double[]{ax, 0, sepZ}, 1, deck, top, rs);
        double rn = od / 2 + .03, neck = top + apex + .05;
        pipework.cylinder(up, rn, top, neck, ProcessUnit.sides(2 * rn), Material.MACHINE);
        u.pumpNozzle(Role.DISCHARGE, new double[]{ax, 0, sepZ}, 1, 1, neck, Math.ceil(neck + .02 + PipeSizes.flangeThickness(od) + EquipmentShape.STAND_OUT), od, od / 2);
        // The suction flange on top of the front head.
        double low = ys + .3 * rh, sNeck = ys + rh + .05;
        u.mesh.cylinder(Frame.of(new double[]{ax, 0, suction}, 1, 1), rn, low, sNeck, ProcessUnit.sides(2 * rn), Material.PUMP_CASTING);
        u.solids.add(Solid.rod(new double[]{ax, 0, suction}, 1, low, sNeck, rn, 0));
        u.pumpNozzle(Role.SUCTION, new double[]{ax, 0, suction}, 1, 1, sNeck, Math.ceil(ys + rh + .07 + PipeSizes.flangeThickness(od) + EquipmentShape.STAND_OUT), od, od / 2);
        // The shaft end and its coupling at the back; the skid under it all.
        double shaft = ProcessUnit.shaftRadius(law.maximumShaftPower() / 1e3, m.speed()), face = Math.ceil(zb1 + .2 + shaft - 1e-9);
        double half = Math.max(rh, rs) + .15, x0 = ax - half, x1 = ax + half, z0 = sepZ - rs - .12, z1 = face - .01;
        u.coupling(ax, ys, zb1, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        u.baseplate(x0, x1, base + GROUT, deck, z0, z1);
        u.box(new double[]{x0 + .02, base, z0 + .02}, new double[]{x1 - .02, base + GROUT, z1 - .02}, Material.CONCRETE, false);
        u.driverBase(x0 - .08, x1 + .08, z0 - .08, z1, base, h);
    }

    /** A section about (x, y) {@code w} either side and {@code h} up and down, its flats {@code top} and {@code side} half long: a chamfered rectangle. */
    private static List<double[]> octagon(double x, double y, double w, double h, double top, double side) {
        return List.of(new double[]{x - top, y - h}, new double[]{x + top, y - h}, new double[]{x + w, y - side}, new double[]{x + w, y + side},
                new double[]{x + top, y + h}, new double[]{x - top, y + h}, new double[]{x - w, y + side}, new double[]{x - w, y - side});
    }

    @Override void build(ProcessUnit u) {
        if (ring) {
            buildRing(u);
            return;
        }
        var shape = u.shape;
        var m = model(shape);
        var law = law(shape);
        int h = shape.support();
        double w = m.width(), ax = .5;
        // The body: a ring's casing 1.3 rotor diameters across, a screw's housing as wide as its rotors' pair; the port heads
        // or the jacket's ends at both ends; the port rows two cells apart at least.
        double r = ring ? .65 * w + .05 : .5 * w + .05, cap = r + .06 + .05 * w, capLength = .08 + .06 * w;
        double length = Math.max(3, (ring ? 1.1 + .5 * shape.tangentLength() : 2.2) * w);
        double inRow = .5, outRow = Math.floor(length - 1) + .5;
        double minimumDeck = PLINTH + GROUT + BASEPLATE;
        double ys = Math.ceil(minimumDeck + cap + .08 - .5) + .5;
        double base = Math.min(ys - cap - .12, Math.floor(ys) - .04) - GROUT - BASEPLATE, deck = base + GROUT + BASEPLATE;
        var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * cap);
        if (ring) {
            u.mesh.prism(along, r, 0, length, n, Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, 0, length, r, 0));
            u.volumes.add(Solid.rod(new double[]{ax, ys, 0}, 2, .05, length - .05, r - .05, 0));
            u.round(ax, ys, 0, length, r);
            // A ring between stages for a two-stage casing.
            if (shape.tangentLength() >= 2) u.mesh.band(along, cap, cap, length / 2 - capLength / 2, length / 2 + capLength / 2, n, Material.PUMP_JOINT);
        } else {
            // The housing's edges are chamfered to stay inside the round end rings.
            double inside = .97 * cap - .005, flat = Math.sqrt(inside * inside - r * r);
            u.extrude(octagon(ax, ys, r, r, flat, flat), 0, length, Material.PUMP_CASTING);
            u.solids.add(Solid.box(new double[]{ax - r, ys - r, 0}, new double[]{ax + r, ys + r, length}));
            u.volumes.add(Solid.box(new double[]{ax - r + .05, ys - r + .05, .05}, new double[]{ax + r - .05, ys + r - .05, length - .05}));
            // The cooling jacket's ribs across the housing.
            for (double z = .4; z < length - .3; z += .3)
                u.extrude(octagon(ax, ys, r + .03, r - .004, flat + .03, flat), z - .025, z + .025, Material.PUMP_CASTING);
        }
        for (double[] end : new double[][]{{-capLength, 0, -1}, {length, length + capLength, 1}}) {
            u.mesh.band(along, cap, cap, end[0], end[1], n, Material.PUMP_JOINT);
            u.mesh.disc(along, cap, end[2] < 0 ? end[0] : end[1], n, (int) end[2], Material.PUMP_DISC);
            u.mesh.annulus(along, ring ? r : 0, cap, end[2] < 0 ? end[1] : end[0], n, -(int) end[2], Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, end[0], end[1], cap, 0));
        }
        // The bearing housings on their pedestals at the two ends.
        double housing = .25 * w + .06, bearing = .15 + .2 * w;
        double zb0 = -capLength - bearing, zb1 = length + capLength + bearing, cover = zb0 - .06;
        int nb = ProcessUnit.sides(2 * housing);
        for (double[] span : new double[][]{{zb0, -capLength}, {length + capLength, zb1}}) {
            // Into the end ring's recessed face at its inboard end.
            double recess = u.mesh.pumpCoverInset(cap);
            u.mesh.prism(along, housing, span[0] - (span[0] > 0 ? recess : 0), span[1] + (span[0] > 0 ? 0 : recess), nb, Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, span[0], span[1], housing, 0));
            double wide = Math.max(.2, .95 * housing), narrow = .65 * housing, top = ys - .6 * housing, p0 = span[0] + .03, p1 = span[1] - .03;
            u.extrude(List.of(new double[]{ax - wide, deck + .04}, new double[]{ax + wide, deck + .04},
                    new double[]{ax + narrow, top}, new double[]{ax - narrow, top}), p0, p1, Material.PUMP_CASTING);
            u.solids.add(Solid.box(new double[]{ax - wide, deck, p0}, new double[]{ax + wide, top, p1}));
            u.pedestalPlate(ax, wide, deck, p0, p1);
        }
        u.mesh.band(along, housing, housing, cover, zb0, nb, Material.PUMP_JOINT);
        u.mesh.disc(along, housing, cover, nb, -1, Material.PUMP_DISC);
        u.mesh.annulus(along, .02 + .03 * w, housing, zb1, nb, 1, Material.PUMP_CASTING);
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, cover, zb0, housing, 0));
        // The suction at the front and the discharge at the back, straight up out of the casing's top.
        double od = nozzle(m);
        for (int which = 0; which < 2; which++) {
            double z = which == 0 ? inRow : outRow, rn = od / 2 + .03, low = ys + .55 * r, neck = ys + r + .05;
            var up = Frame.of(new double[]{ax, 0, z}, 1, 1);
            u.mesh.cylinder(up, rn, low, neck, ProcessUnit.sides(2 * rn), Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{ax, 0, z}, 1, low, neck, rn, 0));
            u.pumpNozzle(which == 0 ? Role.SUCTION : Role.DISCHARGE, new double[]{ax, 0, z}, 1, 1,
                    neck, Math.ceil(ys + r + .07 + PipeSizes.flangeThickness(od) + EquipmentShape.STAND_OUT), od, od / 2);
        }
        // The shaft end and its coupling at the back; the baseplate on its grout and plinth.
        double rs = ProcessUnit.shaftRadius(law.maximumShaftPower() / 1e3, m.speed()), face = Math.ceil(zb1 + .2 + rs - 1e-9);
        double half = cap + .2, x0 = ax - half, x1 = ax + half, z0 = cover - .15, z1 = face - .01;
        u.coupling(ax, ys, zb1, face, 1, rs, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        u.baseplate(x0, x1, base + GROUT, deck, z0, z1);
        u.box(new double[]{x0 + .02, base, z0 + .02}, new double[]{x1 - .02, base + GROUT, z1 - .02}, Material.CONCRETE, false);
        u.driverBase(x0 - .08, x1 + .08, z0 - .08, z1, base, h);
    }
}

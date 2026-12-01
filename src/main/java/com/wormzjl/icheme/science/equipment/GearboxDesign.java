package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.machine.ShaftNetwork;

import java.util.List;

/**
 * An industrial parallel-shaft gearbox (batch 2026-11-03-rotating-machinery, W4; plan section 6): its design point is
 * its rated power, from the IEC list (0.75 kW to 20 MW, the main size). Two shaft ends: the input at its back, the output
 * at its front, a whole cell apart across (two from 5 MW), both on one cell centre's height; its ratio is set in the
 * game (W3), about 98 % efficient. A split housing with chamfered top edges, as tall and long as its power asks
 * ({@link #housing}): the lower casing finned along both sides, the bolted split flange on the shafts' line, the cover
 * above it with its bolted inspection cover and a breather on top, feet along both sides, on a baseplate on a chamfered plinth at grade or a concrete table {@code support} metres up. The drawing takes a
 * nominal 1,500 rpm at its slow shaft and 4 times that at its fast one for the shafts' sizes. With Create installed, a
 * Create coupling on its slow end brings Create's rotation in (W6b).
 */
final class GearboxDesign extends UnitDesign {
    /** The drawing's nominal slow-shaft speed, rpm, and ratio. */
    static final double SLOW = 1500, RATIO = ShaftNetwork.DEFAULT_GEARBOX_RATIO;
    /** The plinth at grade and the baseplate, m. */
    static final double PLINTH = .2, BASEPLATE = .08;

    GearboxDesign() {
        // sizeStep: A notional step; the sizes are the IEC list ({@link #sizes()}).
        // moves: The couplings' hubs turn.
        super(new Sizes(MachineDuty.MOTOR_POWERS.getFirst(), MachineDuty.MOTOR_POWERS.getLast(), .05,
                1, 1,
                0, 8,
                Orientation.HORIZONTAL, "gearbox.power", null, "machine_table", true,
                2));
    }

    @Override
    public List<Double> sizes() {
        return MachineDuty.MOTOR_POWERS;
    }

    @Override
    public double snap(double size) {
        return Double.isFinite(size) ? MachineDuty.nearest(MachineDuty.MOTOR_POWERS, size) : minSize();
    }

    @Override
    public double step(double size, int steps) {
        return MachineDuty.step(MachineDuty.MOTOR_POWERS, size, steps);
    }

    @Override
    public String sizeUnit() {
        return "kW";
    }

    @Override
    public String sizeText(double size) {
        return size < 10 ? UnitDesign.size(size) : whole(size);
    }

    @Override
    public boolean hasDuty() {
        return true;
    }

    @Override
    public MachineDuty duty(double size, int length) {
        return MachineDuty.gearbox(size);
    }

    @Override
    public double size(MachineDuty duty) {
        return duty.power();
    }

    @Override
    void checkDuty(MachineDuty duty) {
        if (!MachineDuty.MOTOR_POWERS.contains(duty.power()))
            throw new IllegalArgumentException("A gearbox's rated power is one of the IEC list, 0.75 to 20,000 kW, not " + duty.power());
        if (!duty.equals(MachineDuty.gearbox(duty.power()))) throw new IllegalArgumentException("A gearbox's design point is its power");
    }

    /** Power steps along the IEC list. */
    @Override
    public MachineDuty step(MachineDuty duty, String setting, int steps) {
        return setting.equals("power") ? MachineDuty.gearbox(MachineDuty.step(MachineDuty.MOTOR_POWERS, duty.power(), steps)) : duty;
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("gearbox.rating", sizeText(shape.duty().power()), whole(offset(shape.duty().power())));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        return List.of(held(shape));
    }

    /** The shafts' offset across, whole metres: one cell, two from 5 MW. */
    static int offset(double kw) {
        return kw >= 5000 ? 2 : 1;
    }

    /** The housing's half height over the shafts' line and its length, m: growing with the fourth root of the power. */
    static double[] housing(double kw) {
        double q = Math.sqrt(Math.sqrt(kw));
        return new double[]{.22 + .05 * q, .45 + .09 * q};
    }

    @Override
    void build(ProcessUnit u) {
        double kw = u.shape.duty().power(), rsSlow = ProcessUnit.shaftRadius(kw, SLOW), rsFast = ProcessUnit.shaftRadius(kw, SLOW * RATIO);
        int h = u.shape.support(), apart = offset(kw);
        double[] size = housing(kw);
        double hh = size[0], length = size[1], floor = h == 0 ? PLINTH : h, deck = floor + BASEPLATE;
        // The shafts on the lowest cell centre whose housing stands on its feet on the baseplate: the input (slow) at x a,
        // the output (fast) a whole cell or two to +x.
        double y = Math.ceil(deck + .7 * hh + .08 - .5) + .5, a = ProcessUnit.centre(hh + .4), b = a + apart;
        double x0 = a - hh - .05, x1 = b + .75 * hh + .05, bottom = deck + .05, top = y + hh, chamfer = .3 * hh;
        // Along z: the output's coupling face at z 1 or 2 (the front), the housing behind it, the input's face behind that.
        double front = Math.ceil(.25 + rsFast + .1 - 1e-9), z0 = front + .15 + rsFast, z1 = z0 + length, back = Math.ceil(z1 + .2 + rsSlow - 1e-9);
        // The split flange on the shafts' line; the lower casing under it, finned along both sides; the cover above it with
        // its chamfered top edges.
        double sp = .02 + .01 * hh;
        u.box(new double[]{x0, bottom, z0}, new double[]{x1, y - sp, z1}, 4 | 16 | 32, Material.GEARBOX_CASING, false);
        u.box(new double[]{x0, bottom, z0}, new double[]{x1, y - sp, z1}, 1 | 2, Material.GEARBOX_FINS, false);
        u.extrude(List.of(new double[]{x0, y + sp}, new double[]{x1, y + sp}, new double[]{x1, top - chamfer}, new double[]{x1 - chamfer, top},
                new double[]{x0 + chamfer, top}, new double[]{x0, top - chamfer}), z0, z1, Material.GEARBOX_CASING);
        u.solids.add(ProcessUnit.Solid.box(new double[]{x0, bottom, z0}, new double[]{x1, top, z1}));
        u.volumes.add(ProcessUnit.Solid.box(new double[]{x0 + .05, bottom + .05, z0 + .05}, new double[]{x1 - .05, top - .05, z1 - .05}));
        splitFlange(u, new double[]{x0 - .03, y - sp, z0 - .02}, new double[]{x1 + .03, y + sp, z1 + .02});
        // The bolted inspection cover and the breather on top, the feet along both sides.
        double xm = (x0 + x1) / 2, zm = (z0 + z1) / 2;
        u.mesh.box(new double[]{xm - .25 * (x1 - x0), top, zm - .25 * length}, new double[]{xm + .25 * (x1 - x0), top + .03, zm + .25 * length}, Mesh.ALL_FACES,
                Material.GEARBOX_CASING, 3, Material.GEARBOX_COVER);
        double rb = .025 + .01 * hh;
        var breather = Mesh.Frame.of(new double[]{xm + .3 * (x1 - x0), 0, zm}, 1, 1);
        u.mesh.cylinder(breather, rb, top, top + .08, 8, Material.PIPE);
        u.mesh.cylinder(breather, 2.2 * rb, top + .08, top + .08 + 1.2 * rb, 8, Material.PIPE);
        for (int side = -1; side <= 1; side += 2) {
            double xf0 = side < 0 ? x0 : x1, xf1 = xf0 + side * (.05 + .05 * hh);
            u.box(new double[]{Math.min(xf0, xf1), deck, z0 + .03}, new double[]{Math.max(xf0, xf1), deck + .08 + .05 * hh, z1 - .03}, Material.GEARBOX_CASING, false);
        }
        // The bearing caps where the shafts leave, and the shaft ends: the input at the back, the output at the front.
        for (double[] cap : new double[][]{{a, z1, 1, rsSlow}, {b, z0, -1, rsFast}}) {
            var f = Mesh.Frame.of(new double[]{cap[0], y, 0}, 2, 1);
            double rc = 2 * cap[3] + .06, c0 = cap[2] > 0 ? cap[1] : cap[1] - .06, c1 = cap[2] > 0 ? cap[1] + .06 : cap[1];
            u.mesh.cylinder(f, rc, c0, c1, 12, Material.GEARBOX_CASING);
        }
        u.coupling(a, y, z1 + .06, back, 1, rsSlow, deck, ProcessUnit.shown(SLOW), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        u.coupling(b, y, z0 - .06, front, -1, rsFast, deck, ProcessUnit.shown(SLOW * RATIO), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        // End-face plates beside the bearings stay legible even when a guard is too short for a word marking.
        portPlate(u, a + 2 * rsSlow + .33, y + .15, z1 + .003, 1, Material.SHAFT_INPUT);
        portPlate(u, b - 2 * rsFast - .33, y + .15, z0 - .003, -1, Material.SHAFT_OUTPUT);
        // The baseplate and the plinth or table under it.
        double p0 = front + .15, p1 = back - .2;
        u.box(new double[]{x0 - .15, floor, p0}, new double[]{x1 + .15, deck, p1}, Material.STEELWORK, true);
        u.driverBase(x0 - .25, x1 + .25, p0 - .1, p1 + .1, PLINTH, h);
    }

    /**
     * The split flange from {@code lo} to {@code hi}: its outer edges carry the joint line and a cast bolt boss every
     * 250 mm ({@link Material#GEARBOX_FLANGE}, tiled along the edge, stretched over its depth); its rims are the casing's.
     */
    private static void splitFlange(ProcessUnit u, double[] lo, double[] hi) {
        double depth = hi[1] - lo[1];
        u.mesh.box(lo, hi, 4 | 8, Material.GEARBOX_CASING);
        var down = new Mesh.Uv(new double[]{0, lo[1], 0}, new double[]{0, 1, 0}, 0, depth);
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? lo[0] : hi[0], z = side == 0 ? lo[2] : hi[2];
            u.mesh.flat(List.of(new double[]{x, lo[1], lo[2]}, new double[]{x, lo[1], hi[2]}, new double[]{x, hi[1], hi[2]}, new double[]{x, hi[1], lo[2]}),
                    new double[]{side == 0 ? -1 : 1, 0, 0}, Material.GEARBOX_FLANGE, new Mesh.Uv(new double[3], new double[]{0, 0, 1}, 0, 1), down);
            u.mesh.flat(List.of(new double[]{lo[0], lo[1], z}, new double[]{hi[0], lo[1], z}, new double[]{hi[0], hi[1], z}, new double[]{lo[0], hi[1], z}),
                    new double[]{0, 0, side == 0 ? -1 : 1}, Material.GEARBOX_FLANGE, new Mesh.Uv(new double[3], new double[]{1, 0, 0}, 0, 1), down);
        }
    }

    /** A fixed, untinted role plate on the housing, clear of the bearing and coupling guard. */
    private static void portPlate(ProcessUnit u, double x, double y, double z, int sign, Material marking) {
        double width = .4, height = .16;
        var across = new Mesh.Uv(new double[]{x - sign * width / 2, y + height / 2, z}, new double[]{sign, 0, 0}, 0, width);
        var up = new Mesh.Uv(new double[]{x, y - height / 2, z}, new double[]{0, 1, 0}, 0, height);
        u.mesh.add(List.of(new double[]{x - width / 2, y - height / 2, z}, new double[]{x + width / 2, y - height / 2, z},
                        new double[]{x + width / 2, y + height / 2, z}, new double[]{x - width / 2, y + height / 2, z}),
                new double[]{x, y, z - sign}, Mesh.FLAT, marking, across, up);
    }
}

package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;

import java.util.List;

/**
 * An electrical substation (batch 2026-12-01-control-system, plan section 10; owner, 2026-12-02: it buffers power, works
 * only on a power circuit, and is a scalable kind with one fixed energy capacity a size). Its main size is its rated
 * power, kW, from {@link #POWERS}; each size has its energy capacity, 5 min of play at its rated power
 * ({@link com.wormzjl.icheme.science.machine.ElectricStore#bufferCapacity}, brief 18). It has one power socket
 * (owner, 2026-12-02: "One power socket is enough"): its standard service case's FE gland, beside the data gland.
 *
 * <p>The yard, from its front (frame -z): a switchgear kiosk of breaker cubicles and a control cubicle, the service case
 * on its post at the control cubicle's end, fed into the kiosk's end wall; behind it an oil-filled power transformer in its bund (ribbed tank, bushings
 * on its cover bridged to the kiosk's roof bushings, a radiator bank on headers behind it, a conservator with its relay
 * pipe and breather, a cabinet on its end); beside the transformer the energy buffer. The transformer grows with the
 * fourth root of the rated power; the kiosk with its cubicles; the buffer with the capacity.
 *
 * <p>The buffer is battery cabinets (owner's pick, 2026-12-02: "A, battery cabinets"; SUBSTATION_LOOK_REVIEW.md). Its
 * store is a ledger unit of its own ({@code runtime.fluid.BufferUnit}) on its one power socket (brief 18).
 */
final class SubstationDesign extends UnitDesign {
    /** The rated powers, kW: every fourth step of the R10 series, 1 to 630 MW. */
    static final List<Double> POWERS = List.of(1000.0, 2500.0, 6300.0, 16000.0, 40000.0, 100000.0, 250000.0, 630000.0);
    /** Each size's breaker cubicles in the kiosk (a drawing size: the substation has one power socket). */
    private static final int[] CUBICLES = {2, 3, 4, 4, 6, 6, 8, 8};
    /** Each size's buffer modules (battery cabinets, capacitor tiers). */
    private static final int[] MODULES = {1, 2, 3, 4, 6, 8, 12, 16};
    /** The yard's slab, the kiosk's base frame and body, m. */
    static final double SLAB = .1, BASE = .15, KIOSK_HEIGHT = 2.3, KIOSK_DEPTH = 1.4, KIOSK_FRONT = .12, AISLE = 1;

    SubstationDesign() {
        // sizeStep: a notional step; the sizes are the list ({@link #sizes()}).
        super(new Sizes(POWERS.getFirst(), POWERS.getLast(), .05,
                1, 1,
                0, 0,
                Orientation.HORIZONTAL, "substation.power", null, null, false,
                1));
    }

    @Override
    public List<Double> sizes() {
        return POWERS;
    }

    @Override
    public double snap(double size) {
        return Double.isFinite(size) ? MachineDuty.nearest(POWERS, size) : minSize();
    }

    @Override
    public double step(double size, int steps) {
        return MachineDuty.step(POWERS, size, steps);
    }

    /** Its size reads in MW, one decimal (the R10 steps 2.5 and 6.3; 630,000 kW is wider than the box); the fact stays in kW. */
    @Override
    public String sizeUnit() {
        return "MW";
    }

    @Override
    public String sizeText(double size) {
        return number(size / 1000);
    }

    private static int index(double kw) {
        return Math.max(0, POWERS.indexOf(MachineDuty.nearest(POWERS, kw)));
    }

    /** The breaker cubicles of a substation of {@code kw}. */
    static int cubicles(double kw) {
        return CUBICLES[index(kw)];
    }

    /** The buffer modules of a substation of {@code kw}. */
    static int modules(double kw) {
        return MODULES[index(kw)];
    }

    /**
     * Its rated power and the play minutes its buffer carries it (brief 18): the capacity's law is
     * {@link com.wormzjl.icheme.science.machine.ElectricStore#bufferCapacity}, and its joules, which follow the time factor,
     * are on the equipment's own screen.
     */
    @Override
    public Line held(EquipmentShape shape) {
        double kw = shape.diameter();
        return new Line("substation.rating", sizeText(kw), whole(bufferMinutes()));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        return List.of(held(shape));
    }

    /** The transformer's scale: the fourth root of its rated power in MW. */
    static double scale(double kw) {
        return Math.sqrt(Math.sqrt(kw / 1000));
    }

    @Override
    void build(ProcessUnit u) {
        double kw = u.shape.diameter(), q = scale(kw);
        int cubicles = cubicles(kw), modules = modules(kw);
        // The transformer's tank along x, its radiators behind it, its bund round both; the buffer beside it.
        double length = 1.5 * q, width = .6 * q + .3, radiator = .25 * q + .15, cabinet = .2 * q + .1, margin = .45;
        double bundX = length + 2 * (cabinet + margin), bundZ = width + radiator + .1 * q + 2 * margin;
        double[] buffer = batterySize(modules);
        double kiosk = cubicles + 1, back = Math.max(bundX + AISLE + buffer[0], kiosk + 2);
        double x0 = .5, x1 = Math.ceil(x0 + back + .5 - 1e-9) - .5, xm = (x0 + x1) / 2;
        double kz0 = KIOSK_FRONT, kz1 = kz0 + KIOSK_DEPTH, bz0 = kz1 + AISLE, deep = Math.max(bundZ, buffer[1]);
        double z1 = Math.ceil(bz0 + deep + .3 - 1e-9);
        // The yard's slab.
        u.box(new double[]{x0 - .5, 0, 0}, new double[]{x1 + .5, SLAB, z1}, Mesh.ALL_FACES & ~4, Material.CONCRETE, true);
        double row = xm - (bundX + AISLE + buffer[0]) / 2, xt = row + bundX / 2, zt = bz0 + margin + width / 2;
        double[] bushings = transformer(u, xt, zt, q, new double[]{row, bz0, row + bundX, bz0 + bundZ});
        double kx0 = Math.floor(xm - kiosk / 2 + 1e-9), kx1 = kx0 + kiosk;
        double[] roof = kiosk(u, kx0, kx1, kz0, kz1, cubicles);
        bridge(u, bushings, roof, xt, q);
        double bx = row + bundX + AISLE;
        battery(u, bx, bz0, modules);
        // The cable trench's cover from the kiosk to the buffer's and the transformer's fronts.
        u.box(new double[]{kx0 + .3, SLAB, kz1 + .25}, new double[]{Math.max(kx1 - .3, bx + buffer[0] - .3), SLAB + .02, kz1 + .65}, Mesh.ALL_FACES & ~4, Material.GRATING, false);
        u.box(new double[]{xt - .2, SLAB, kz1 + .65}, new double[]{xt + .2, SLAB + .02, bz0}, Mesh.ALL_FACES & ~4, Material.GRATING, false);
        // The service case's post by the control cubicle's end, its lid away from the kiosk; its FE feed enters the end wall.
        // One cell further than the first past the kiosk's end: a facet in a cell's boundary plane marks both cells
        // (ShapeRasterizer.cells), so the cell beside the end wall is a shell cell and a lead through it reaches the battery.
        u.serviceAnchor = new double[]{Math.ceil(kx1 - 1e-9) + 1.5, EquipmentServices.CASE_CENTRE, kz0 + .6};
        u.terminalBox = new double[]{kx1, SLAB + BASE + .35, kz0 + .6};
        // The live parts a sign names: the kiosk.
        u.hazard(new double[]{kx0, 0, kz0}, new double[]{kx1, SLAB + BASE + KIOSK_HEIGHT, kz1}, true, EquipmentSigns.Sign.W012);
        u.framePoints.add(new double[]{x0 - .5, 0, 0});
        u.framePoints.add(new double[]{x1 + .5, SLAB, z1});
    }

    // ---- The transformer --------------------------------------------------------------------------------------------

    /**
     * An oil-filled power transformer at (x, z), its tank {@code 1.5 q} along x, in its bund (x0, z0, x1, z1): returns its
     * three cover bushings' tops, {x of the first, their pitch, y, z}.
     */
    private static double[] transformer(ProcessUnit u, double x, double z, double q, double[] bund) {
        double length = 1.5 * q, width = .6 * q + .3, height = .9 * q + .4, hl = length / 2, hw = width / 2;
        // The bund: a kerb round a pit under a steel grating.
        double kerb = .3, wall = .15, pit = SLAB + .05;
        for (int side = 0; side < 2; side++) {
            double zk = side == 0 ? bund[1] : bund[3] - wall, xk = side == 0 ? bund[0] : bund[2] - wall;
            u.box(new double[]{bund[0], SLAB, zk}, new double[]{bund[2], kerb, zk + wall}, Mesh.ALL_FACES & ~4, Material.CONCRETE, true);
            u.box(new double[]{xk, SLAB, bund[1] + wall}, new double[]{xk + wall, kerb, bund[3] - wall}, 1 | 2 | 8, Material.CONCRETE, true);
        }
        u.box(new double[]{bund[0] + wall, SLAB, bund[1] + wall}, new double[]{bund[2] - wall, pit, bund[3] - wall}, 8, Material.GRATING, false);
        // The skid's two beams and the tank on them.
        double skid = pit + .08 + .04 * q, top = skid + height, lid = top + .03 + .01 * q, rim = .03 + .01 * q;
        for (int s : new int[]{-1, 1})
            u.box(new double[]{x - hl - .05, pit, z + s * .6 * hw - .06 * q}, new double[]{x + hl + .05, skid, z + s * .6 * hw + .06 * q}, Mesh.ALL_FACES & ~4, Material.STEELWORK, false);
        u.box(new double[]{x - hl, skid, z - hw}, new double[]{x + hl, top, z + hw}, Mesh.ALL_FACES & ~8, Material.TRANSFORMER, false);
        u.box(new double[]{x - hl - rim, top, z - hw - rim}, new double[]{x + hl + rim, lid, z + hw + rim}, Material.CABINET, false);
        u.solids.add(ProcessUnit.Solid.box(new double[]{x - hl - rim, pit, z - hw - rim}, new double[]{x + hl + rim, lid, z + hw + rim}));
        // The front wall's stiffeners and its belt.
        int ribs = Math.clamp((int) Math.round(length / .55), 2, 7);
        double rib = .04 + .015 * q, proud = .03 + .02 * q;
        for (int k = 0; k < ribs; k++) {
            double xr = x - hl + (k + .5) * length / ribs;
            u.box(new double[]{xr - rib, skid + .05, z - hw - proud}, new double[]{xr + rib, top - .02, z - hw}, Mesh.ALL_FACES & ~32, Material.TRANSFORMER, false);
        }
        // The cable box on the front wall's middle, its duct down into the trench.
        double bw = .15 * q + .12, bh = .25 * q + .2, bd = .1 * q + .08, by = skid + .3 * height;
        u.mesh.box(new double[]{x - bw, by, z - hw - bd}, new double[]{x + bw, by + bh, z - hw}, Mesh.ALL_FACES & ~32, Material.CABINET, 4, Material.CABINET_DOOR);
        u.box(new double[]{x - .5 * bw, pit, z - hw - .8 * bd}, new double[]{x + .5 * bw, by, z - hw - .2 * bd}, Mesh.ALL_FACES & ~(4 | 8), Material.CABINET, false);
        // The radiator bank behind the tank: panels across x on a top and a bottom header, each fed from the tank.
        double depth = .25 * q + .15, pitch = .1 * q + .08, panel = .015 + .012 * q, r0 = z + hw + .06 * q + .04, r1 = r0 + depth;
        double low = skid + .15 * height, high = top - .08 * height, header = .03 + .02 * q;
        int panels = Math.max(3, (int) Math.floor((length - .2 * q) / pitch));
        double first = x - (panels - 1) * pitch / 2;
        for (int k = 0; k < panels; k++) {
            double xp = first + k * pitch;
            u.box(new double[]{xp - panel, low, r0}, new double[]{xp + panel, high, r1}, Material.TRANSFORMER, false);
        }
        for (double y : new double[]{low + 1.5 * header, high - 1.5 * header}) {
            u.mesh.cylinder(new Frame(new double[]{0, y, (r0 + r1) / 2}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), header, first - pitch / 2, first + (panels - .5) * pitch, 8, Material.CABINET);
            for (int s : new int[]{-1, 1})
                u.mesh.cylinder(new Frame(new double[]{x + s * .3 * length + pitch / 2 * (panels % 2 == 0 ? 0 : 1), y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}), .8 * header, z + hw, (r0 + r1) / 2, 8, Material.CABINET);
        }
        u.solids.add(ProcessUnit.Solid.box(new double[]{first - pitch / 2, low, z + hw}, new double[]{first + (panels - .5) * pitch, high, r1}));
        // The conservator over the cover's back half on two legs, its relay pipe with the gas relay's box, its breather
        // down the +x end wall: a silica-gel cylinder (orange) at a hand's height.
        double rc = .1 * q + .1, yc = lid + .15 * q + .1 + rc, zc = z + .3 * hw, lc = .35 * length;
        var along = new Frame(new double[]{0, yc, zc}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
        u.mesh.cylinder(along, rc, x - lc, x + lc, ProcessUnit.sides(2 * rc), Material.CABINET);
        for (int s : new int[]{-1, 1})
            u.box(new double[]{x + s * .7 * lc - .03 * q - .02, lid, zc - .6 * rc}, new double[]{x + s * .7 * lc + .03 * q + .02, yc - .7 * rc, zc + .6 * rc}, Mesh.ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
        double relay = .015 + .01 * q;
        u.line(relay, Material.PIPE, new double[]{x - .5 * lc, lid, zc - 1.6 * rc}, new double[]{x - .5 * lc, yc - .2 * rc, zc - 1.6 * rc}, new double[]{x - .5 * lc, yc - .2 * rc, zc - .9 * rc});
        u.box(new double[]{x - .5 * lc - 2.5 * relay, lid + .04, zc - 1.6 * rc - 2.5 * relay}, new double[]{x - .5 * lc + 2.5 * relay, lid + .04 + 5 * relay, zc - 1.6 * rc + 2.5 * relay}, Material.CABINET, false);
        double xb = x + hl + rim + 2.5 * relay, breather = Math.min(skid + .9, top - .3);
        double breatherTube = .6 * relay;
        int tubeSides = ProcessUnit.tubeSides(breatherTube);
        u.roundedTube(breatherTube, tubeSides, Material.PIPE,
                new double[]{x + lc, yc, zc}, new double[]{xb, yc, zc}, new double[]{xb, breather + .3, zc});
        u.mesh.cylinder(Frame.of(new double[]{xb, 0, zc}, 1, 1), 2 * relay, breather, breather + .3, 8, Material.ACTUATOR);
        TubeSupport.draw(u.mesh, Frame.of(new double[]{xb, (breather + .3 + top) / 2, zc}, 1, 1),
                breatherTube, tubeSides, new double[]{1, 0, 0}, xb - (x + hl));
        // The marshalling cabinet on the -x end wall, its door outward.
        double cw = .25 * q + .15, ch = .35 * q + .3, cd = .2 * q + .1, cy = Math.min(skid + .25 * height, 1.0);
        u.mesh.box(new double[]{x - hl - cd, cy, z - cw}, new double[]{x - hl, cy + ch, z + cw}, Mesh.ALL_FACES & ~2, Material.CABINET, 0, Material.CABINET_DOOR);
        // The three bushings on the cover's front half: a turret, the porcelain with its sheds, the terminal's cap.
        double pitchB = Math.clamp(.38 * q, .38, 1.4), rb = .03 * q + .04, turret = .1 * q + .05, porcelain = .3 * q + .3, zb = z - .35 * hw;
        for (int k = -1; k <= 1; k++) bushing(u, x + k * pitchB, lid, zb, rb, turret, porcelain);
        return new double[]{x - pitchB, pitchB, lid + turret + porcelain + .5 * rb, zb};
    }

    /** A bushing standing at (x, y, z): a turret, the porcelain's tapered column with four sheds, a cap. */
    private static void bushing(ProcessUnit u, double x, double y, double z, double r, double turret, double porcelain) {
        var up = Frame.of(new double[]{x, 0, z}, 1, 1);
        u.mesh.cylinder(up, 1.8 * r, y, y + turret, 8, Material.CABINET);
        u.mesh.frustum(up, r, .65 * r, y + turret, y + turret + porcelain, 8, Material.PORCELAIN);
        u.mesh.annulus(up, .5 * r, .65 * r, y + turret + porcelain, 8, 1, Material.PORCELAIN);
        for (int k = 0; k < 4; k++) {
            // A shed closes on the column, which narrows by 0.35 r over its height.
            double rise = (k + .6) / 4.4, ys = y + turret + rise * porcelain, rs = (1.9 - .2 * k) * r;
            u.mesh.frustum(up, rs, (.98 - .35 * (rise + .07)) * r, ys, ys + .07 * porcelain, 8, Material.PORCELAIN);
            u.mesh.disc(up, rs, ys, 8, -1, Material.PORCELAIN);
        }
        u.mesh.cylinder(up, .5 * r, y + turret + porcelain, y + turret + porcelain + .5 * r, 8, Material.PIPE);
    }

    /** The three conductors from the transformer's bushings to the roof bushings, {x of the first, their pitch, y, z}. */
    private static void bridge(ProcessUnit u, double[] from, double[] to, double xt, double q) {
        double r = .012 + .006 * q;
        for (int k = 0; k < 3; k++) {
            double xa = from[0] + k * from[1], xb = to[0] + k * to[1], stub = .08 + .03 * q;
            double[][] run = {{xa, from[2], from[3]}, {xa, from[2] + stub, from[3]}, {xb, to[2] + .1, to[3]}, {xb, to[2], to[3]}};
            u.line(r, 6, Material.COPPER, run);
            // The turns are sharp: the legs' ends show beside the ball there, so they are closed.
            for (int leg = 0; leg < 3; leg++) {
                double[] along = Mesh.sub(run[leg + 1], run[leg]), dir = Mesh.unit(along);
                var f = new Frame(run[leg], dir, Mesh.unit(Mesh.cross(dir, Math.abs(dir[1]) < .9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0})));
                if (leg > 0) u.mesh.pipework().disc(f, r, 0, 6, -1, Material.COPPER);
                if (leg < 2) u.mesh.pipework().disc(f, r, Math.sqrt(Mesh.dot(along, along)), 6, 1, Material.COPPER);
            }
        }
    }

    // ---- The switchgear ---------------------------------------------------------------------------------------------

    /**
     * The switchgear kiosk from x0 to x1 and z0 (its front) to z1: a base frame, the body under an overhanging roof, a door
     * a cubicle, each breaker cubicle's bolted cable compartment cover under its door, louvres high on both ends, three
     * roof bushings at its back.
     * Returns the roof bushings' tops.
     */
    private static double[] kiosk(ProcessUnit u, double x0, double x1, double z0, double z1, int breakers) {
        double floor = SLAB, base = floor + BASE, top = base + KIOSK_HEIGHT, roof = top + .08, over = .1;
        u.box(new double[]{x0 + .03, floor, z0 + .03}, new double[]{x1 - .03, base, z1 - .03}, Mesh.ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
        u.box(new double[]{x0, base, z0}, new double[]{x1, top, z1}, Mesh.ALL_FACES & ~8, Material.CABINET, false);
        u.box(new double[]{x0 - over, top, z0 - over}, new double[]{x1 + over, roof, z1 + over}, Material.CABINET, false);
        u.solids.add(ProcessUnit.Solid.box(new double[]{x0, floor, z0}, new double[]{x1, roof, z1}));
        int cubicles = (int) Math.round(x1 - x0);
        double each = (x1 - x0) / cubicles;
        for (int k = 0; k < cubicles; k++) {
            double xa = x0 + k * each + .05, xb = x0 + (k + 1) * each - .05;
            boolean power = k < breakers;
            // The door over the cable compartment's plate.
            u.mesh.box(new double[]{xa, base + (power ? .75 : .1), z0 - .02}, new double[]{xb, top - .1, z0}, Mesh.ALL_FACES & ~32, Material.CABINET, 4,
                    power ? Material.SWITCHGEAR_PANEL : Material.CABINET_DOOR);
            u.mesh.box(new double[]{xa, base + .1, z1}, new double[]{xb, top - .1, z1 + .02}, Mesh.ALL_FACES & ~16, Material.CABINET, 5, Material.CABINET_DOOR);
            if (!power) continue;
            u.box(new double[]{xa + .08, base + .08, z0 - .012}, new double[]{xb - .08, base + .65, z0}, Mesh.ALL_FACES & ~32, Material.STEELWORK, false);
            // No safety sign over the breaker door's meters and handles.
            u.signClear.add(new double[]{xa, base + .7, z0 - .02 - EquipmentSigns.BRACKET - EquipmentSigns.THICK, xb, top - .1, z0 - .02});
        }
        for (int side = 0; side < 2; side++) {
            double xl = side == 0 ? x0 : x1, out = side == 0 ? -1 : 1;
            u.mesh.box(new double[]{Math.min(xl, xl + out * .02), top - .7, z0 + .25}, new double[]{Math.max(xl, xl + out * .02), top - .15, z1 - .25},
                    Mesh.ALL_FACES & ~(side == 0 ? 2 : 1), Material.CABINET, side, Material.MOTOR_LOUVRE);
        }
        return roofBushings(u, (x0 + x1) / 2, roof, z1 - .3);
    }

    /** Three roof bushings round x at (roof, z): returns {x of the first, their pitch, y of their tops, z}. */
    private static double[] roofBushings(ProcessUnit u, double x, double roof, double z) {
        double pitch = .38, r = .05, turret = .08, porcelain = .4;
        for (int k = -1; k <= 1; k++) bushing(u, x + k * pitch, roof, z, r, turret, porcelain);
        return new double[]{x - pitch, pitch, roof + turret + porcelain + .5 * r, z};
    }

    // ---- The buffer -------------------------------------------------------------------------------------------------

    /** A battery cabinet: across, deep, high over its skid, m; the most cabinets in one row. */
    private static final double CABINET_WIDTH = 1, CABINET_DEPTH = 1.3, CABINET_HEIGHT = 2.2;
    private static final int ROW = 8;

    private static double[] batterySize(int modules) {
        int rows = (modules + ROW - 1) / ROW, per = (modules + rows - 1) / rows;
        return new double[]{per * CABINET_WIDTH + .3, rows * CABINET_DEPTH + (rows - 1) * AISLE + .2};
    }

    /**
     * Battery cabinets from (x, z): rows of up to eight under one roof on a skid, a door each on the row's front, a thermal
     * unit with its louvre on each cabinet's roof, lifting castings on the row's top corners, in the cabinets' paint.
     */
    private static void battery(ProcessUnit u, double x, double z, int modules) {
        int rows = (modules + ROW - 1) / ROW, per = (modules + rows - 1) / rows;
        for (int row = 0; row < rows; row++) {
            double x0 = x + .15, x1 = x0 + per * CABINET_WIDTH, z0 = z + .1 + row * (CABINET_DEPTH + AISLE), z1 = z0 + CABINET_DEPTH;
            double base = SLAB + BASE, top = base + CABINET_HEIGHT;
            u.box(new double[]{x0 + .03, SLAB, z0 + .03}, new double[]{x1 - .03, base, z1 - .03}, Mesh.ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
            u.box(new double[]{x0, base, z0}, new double[]{x1, top, z1}, Material.CABINET, false);
            u.solids.add(ProcessUnit.Solid.box(new double[]{x0, SLAB, z0}, new double[]{x1, top + .3, z1}));
            for (int k = 0; k < per; k++) {
                double xa = x0 + k * CABINET_WIDTH;
                u.mesh.box(new double[]{xa + .05, base + .08, z0 - .02}, new double[]{xa + CABINET_WIDTH - .05, top - .08, z0}, Mesh.ALL_FACES & ~32, Material.CABINET, 4, Material.BATTERY_DOOR);
                u.mesh.box(new double[]{xa + .15, base + .2, z1}, new double[]{xa + CABINET_WIDTH - .15, base + .9, z1 + .015}, Mesh.ALL_FACES & ~16, Material.CABINET, 5, Material.MOTOR_LOUVRE);
                // The thermal unit on the roof: its louvre to the front.
                u.mesh.box(new double[]{xa + .12, top, z0 + .15}, new double[]{xa + CABINET_WIDTH - .12, top + .3, z1 - .15}, Mesh.ALL_FACES & ~4, Material.CABINET, 4, Material.MOTOR_LOUVRE);
            }
            for (double xc : new double[]{x0, x1})
                for (double zc : new double[]{z0, z1})
                    u.box(new double[]{xc - .06, top - .12, zc - .06}, new double[]{xc + .06, top + .04, zc + .06}, Material.CABINET, false);
        }
    }

    /** The play minutes a substation's buffer carries its rated power: {@code ElectricStore.BUFFER_TICKS} in play seconds. */
    static double bufferMinutes() {
        return com.wormzjl.icheme.science.fluid.SimulationTime.playSeconds(com.wormzjl.icheme.science.machine.ElectricStore.BUFFER_TICKS) / 60;
    }
}

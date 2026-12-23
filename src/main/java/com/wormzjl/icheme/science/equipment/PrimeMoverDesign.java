package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.PrimeMover;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.List;

/**
 * A fuelled prime mover on a shaft train (batch 2026-11-10-prime-movers, PRIME_MOVERS_PLAN.md section 7): a liquid-fuel
 * combustion engine or a gas turbine package, one of its family's catalogue models ({@link PrimeMover#MODELS}). The shape's
 * size is the model's number (1 up), and a gas turbine's length selection chooses a direct stack or heat recovery.
 * Its shaft end is at the back, where a shaft block
 * joins the generator or the machine it drives. An engine stands on its base frame with a free-end radiator and FUEL
 * on its right. Its exhaust ends at an upward pipe connection. A gas turbine carries its filter house over the compressor
 * end at the back and exhausts forward into its integral exhaust. Both mark their smoke outlet as {@code stack_top_0}.
 */
final class PrimeMoverDesign extends UnitDesign {
    static final double PLINTH = .25;
    private static final int TURBINE_LAYOUT_REVISION = 19;
    /**
     * A gas turbine's body starts this far behind its exhaust duct's neck, m (it drifted from 0.75 to 1.75 m with the stack
     * before). Any sleeve from 1.35 to 1.55 m keeps the fuel nozzle to coupling gap of every model but IND-5 as it was in
     * 0.37.2 (batch 2026-11-28-engine-equipment-tweaks, PRIME_MOVER_EFFICIENCY_REVIEW.md); this is its middle.
     */
    private static final double TURBINE_SLEEVE = 1.45;
    /** Unpainted brushed-metal sheet, using the seamless stainless texture. */
    private static final Material EXHAUST_SKIN = Material.STAINLESS_LINE;
    private static final double RADIATOR_RECESS = .07, RADIATOR_RAIL = .07;
    private static final double CYLINDER_BANK_ANGLE = Math.toRadians(25);
    /** The fuel line's speed at the rated fuel, m/s: a liquid's 1.5, a gas's 20 at its supply's pressure. */
    static final double LIQUID_SPEED = 1.5, GAS_SPEED = 20;
    /** The coil's steam line, m/s, at 40 bar and 400 °C (13 kg/m³), and its water line, m/s. */
    static final double STEAM_SPEED = 25, STEAM_DENSITY = 13, WATER_SPEED = 2;

    private final PrimeMover.Family family;

    PrimeMoverDesign(PrimeMover.Family family) {
        // moves: The coupling's hub and the radiator's fans turn.
        // The fuel family determines the model catalogue and exhaust selections.
        // Engine layout 8 (batch 2026-12-22-model-texture-review): the exhaust neck is no wider than its pipe and the exhaust
        // headers end at the turbocharger, so three models drop the shell cells only those reached. No nozzle moved.
        // Engine layout 9: the valve, filter and rails its fuel line feeds (batch 2026-12-22-model-texture-review, structural faults). No nozzle moved.
        super(new Sizes(1, Sizes.COMPUTED, 1,
                1, Sizes.COMPUTED,
                0, 0,
                Orientation.HORIZONTAL, "prime_mover.model", null, null, true,
                family == PrimeMover.Family.ENGINE ? 9 : TURBINE_LAYOUT_REVISION));
        this.family = family;
    }

    private List<PrimeMover.Model> models() {
        return PrimeMover.models(family);
    }

    /** The model of {@code shape}. */
    static PrimeMover.Model model(EquipmentShape shape) {
        var list = PrimeMover.models(family(shape.kind()));
        return list.get((int) Math.max(0, Math.min(list.size() - 1, Math.round(shape.diameter()) - 1)));
    }

    /** The family a kind builds. */
    static PrimeMover.Family family(EquipmentShape.Kind kind) {
        return kind == EquipmentShape.Kind.GAS_TURBINE ? PrimeMover.Family.GAS_TURBINE : PrimeMover.Family.ENGINE;
    }

    /** Whether {@code shape} is a gas turbine with its steam coil. */
    static boolean coil(EquipmentShape shape) {
        return TurbineExhaustLayout.recoveryPackage(shape);
    }

    /** The steam line's outside diameter, m, at the coil's design steam. */
    static double steamNozzle(PrimeMover.Model m) {
        return PipeSizes.od(Math.sqrt(4 * designSteam(m) / STEAM_DENSITY / STEAM_SPEED / Math.PI), .05, PipeSizes.MAX_OUTSIDE);
    }

    /** The coil's tube surface, m²: its design duty at a 5 kW/m² mean flux (finned tubes; it sizes nothing, the coil is designed to its pinch). */
    static double coilSurface(PrimeMover.Model m) {
        return Math.max(1, designSteam(m) * 2.127e6 / 5e3);
    }

    /**
     * The coil's passage: its parallel tubes as one line of twice the steam line's area, 30 m long, so its water side loses
     * a few kPa at its design flow.
     */
    static com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry coilPassage(PrimeMover.Model m) {
        return new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(30, Math.sqrt(2) * steamNozzle(m), HeatSides.TUBE_ROUGHNESS, 0);
    }

    /** The coil's design steam, kg/s: what the exhaust above a 260 °C pinch raises to 400 °C steam (plan section 10), for its nozzle sizes. */
    static double designSteam(PrimeMover.Model m) {
        var law = new PrimeMover(m);
        double heat = law.exhaustHeat(m.ratedFuel(), m.power()), flue = law.flue(heat);
        return Math.max(0, flue * (m.exhaust() - 533.15)) / 2.127e6;
    }

    @Override public double maxSize() {
        return models().size();
    }

    @Override public int minLength(double size) {
        return family == PrimeMover.Family.GAS_TURBINE ? TurbineExhaustLayout.PACKAGE_STACK : super.minLength(size);
    }

    @Override public int maxLength(double size) {
        return family == PrimeMover.Family.GAS_TURBINE ? TurbineExhaustLayout.PACKAGE_RECOVERY : 1;
    }

    @Override public int startLength(double size) {
        return family == PrimeMover.Family.GAS_TURBINE ? minLength(size) : super.startLength(size);
    }

    /** A model reads as its rated power, the unit beside the box; its name is on the datasheet. */
    @Override public String sizeUnit() {
        return "MW";
    }

    @Override public String sizeText(double size) {
        var m = models().get((int) Math.max(0, Math.min(models().size() - 1, Math.round(size) - 1)));
        return number(m.power() / 1e6);
    }

    @Override public boolean lengthInMetres() {
        return false;
    }

    @Override public Line held(EquipmentShape shape) {
        var m = model(shape);
        var law = new PrimeMover(m);
        // The middle display's line fits 180 px (UnitTextTest): the generator's rating stays on the datasheet.
        return new Line("prime_mover.held", m.name(), number(law.ratedNet() / 1e6), whole(m.speed()));
    }

    @Override public List<Line> datasheet(EquipmentShape shape) {
        var m = model(shape);
        var law = new PrimeMover(m);
        double fuel = m.ratedFuel(), heat = law.exhaustHeat(fuel, m.power());
        var lines = new ArrayList<Line>();
        lines.add(new Line("prime_mover.rating", m.name(), number(law.ratedNet() / 1e6), whole(m.speed()), number(100 * m.efficiency())));
        lines.add(new Line("prime_mover.fuel", number(fuel / 1e6), number(fuel / law.defaultHeatingValue()), number(m.required() / 1e5)));
        lines.add(new Line("prime_mover.exhaust", number(law.exhaustFlow(heat)), whole(m.exhaust() - 273.15), number(heat / 1e6)));
        if (family == PrimeMover.Family.ENGINE)
            lines.add(new Line("prime_mover.radiator", number(law.cooling(fuel, m.power()) / 1e6), whole(law.fans(fuel, m.power()) / 1e3)));
        else lines.add(new Line("prime_mover.combustor", number(m.ratio()), number(m.combustor() / 1e5)));
        if (coil(shape)) lines.add(new Line("prime_mover.coil", number(designSteam(m))));
        lines.add(new Line("prime_mover.generator", number(Motor.generatorRatingFor(law.ratedNet()) / 1e6), Integer.toString(poles(m.speed()))));
        return lines;
    }

    /** A generator's poles at {@code rpm} on 50 Hz: 2 at 3000 to 12 at 500. */
    static int poles(double rpm) {
        return (int) Math.round(6000 / rpm);
    }

    /** The fuel nozzle's outside diameter, m: the rated fuel at the line's speed, a gas at its required supply. */
    static double fuelNozzle(PrimeMover.Model m) {
        var law = new PrimeMover(m);
        double mass = m.ratedFuel() / law.defaultHeatingValue();
        double volume = m.family() == PrimeMover.Family.ENGINE ? mass / 850 / LIQUID_SPEED : mass / (m.required() * .016 / (8.314 * 298.15)) / GAS_SPEED;
        return PipeSizes.od(Math.sqrt(4 * volume / Math.PI), .05, .4);
    }

    @Override void build(ProcessUnit u) {
        if (family == PrimeMover.Family.ENGINE) buildEngine(u);
        else buildTurbine(u);
    }

    /** A nozzle up out of a box top at {@code y}, on cell column ({@code x}, {@code z}). */
    static void up(ProcessUnit u, Role role, double x, double z, double y, double od) {
        double rn = od / 2 + .03, neck = y + .1;
        var frame = Frame.of(new double[]{x, 0, z}, 1, 1);
        // Into the flange pair, whose bolted face lies back from its rim.
        u.mesh.pipework().cylinder(frame, rn, y - .05, neck + .5 * PipeSizes.flangeThickness(od), ProcessUnit.sides(2 * rn), Material.PIPE);
        u.solids.add(Solid.rod(new double[]{x, 0, z}, 1, y - .05, neck, rn, 0));
        u.pumpNozzle(role, new double[]{x, 0, z}, 1, 1, neck, Math.ceil(neck + .02 + PipeSizes.flangeThickness(od) + EquipmentShape.STAND_OUT), od, od / 2);
    }

    /** A nozzle out of a box side at {@code x} towards +x, on cell row ({@code y}, {@code z}). */
    private static void side(ProcessUnit u, Role role, double x, double y, double z, double od) {
        double rn = od / 2 + .03, neck = x + .1;
        var frame = Frame.of(new double[]{0, y, z}, 0, 1);
        u.mesh.pipework().cylinder(frame, rn, x - .05, neck, ProcessUnit.sides(2 * rn), Material.PIPE);
        u.solids.add(Solid.rod(new double[]{0, y, z}, 0, x - .05, neck, rn, 0));
        u.pumpNozzle(role, new double[]{0, y, z}, 0, 1, neck, Math.ceil(neck + .02 + PipeSizes.flangeThickness(od) + EquipmentShape.STAND_OUT), od, od / 2);
    }

    /** The four sides of a duct from corners {@code a} to corners {@code b} (each four points in order round it), around {@code centre}. */
    static void loft(ProcessUnit u, double[][] a, double[][] b, double[] centre, Material material) {
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            var face = List.of(a[i], a[j], b[j], b[i]);
            double[] out = new double[3];
            for (var p : face) for (int k = 0; k < 3; k++) out[k] += p[k] / 4;
            for (int k = 0; k < 3; k++) out[k] -= centre[k];
            u.mesh.flat(face, out, material);
        }
    }

    /** The corners of a rectangle across z at {@code z}: x from x0 to x1, y from y0 to y1. */
    static double[][] across(double x0, double y0, double x1, double y1, double z) {
        return new double[][]{{x0, y0, z}, {x1, y0, z}, {x1, y1, z}, {x0, y1, z}};
    }

    /**
     * A turbocharger lying across x at height {@code y} and station {@code z}: its turbine's snail housing centred at
     * {@code tx}, its bearing housing, its compressor's snail housing and air filter towards {@code sg} (±x), the charge-air
     * pipe sweeping down from the compressor beside the cylinder bank into the engine at {@code block}.
     */
    private static void turbocharger(ProcessUnit u, double tx, double y, double z, double r, int sg, double block) {
        var dir = new double[]{sg, 0, 0};
        var f = new Frame(new double[]{tx, y, z}, dir, new double[]{0, 1, 0});
        var c = new Frame(new double[]{tx + sg * 1.05 * r, y, z}, dir, new double[]{0, 1, 0});
        int n = ProcessUnit.sides(2 * r);
        u.mesh.cylinder(f, .7 * r, -.28 * r, .28 * r, n, Material.MACHINE);
        scroll(u.mesh, f, .62 * r, .34 * r, Material.MACHINE);
        u.mesh.cylinder(f, .32 * r, .28 * r, .8 * r, 10, Material.MOTOR_PLAIN);
        u.mesh.cylinder(c, .72 * r, -.25 * r, .25 * r, n, Material.MOTOR_PLAIN);
        scroll(u.mesh, c, .6 * r, .3 * r, Material.MOTOR_PLAIN);
        u.mesh.cylinder(c, .55 * r, .25 * r, .75 * r, n, Material.AC_FINS);
        double xc = tx + sg * 1.05 * r;
        double turn = y - 1.55 * r, inlet = xc + sg * 1.15 * r;
        u.smoothSolidPipe(.37 * r, 12, new double[]{xc, y - .50 * r, z}, new double[]{xc, turn, z},
                new double[]{inlet, turn, z}, new double[]{inlet, block, z});
        double x0 = Math.min(tx - .95 * r, xc + sg * .75 * r), x1 = Math.max(tx + .95 * r, xc + sg * .75 * r);
        x0 = Math.min(x0, tx + sg * .95 * r);
        x1 = Math.max(x1, tx + sg * .95 * r);
        u.solids.add(Solid.rod(new double[]{0, y, z}, 0, Math.min(x0, xc - r), Math.max(x1, xc + r), .95 * r, 0));
    }

    /** A turbocharger's scroll round frame {@code f}: most of a ring of tube radius {@code tube}, both its ends closed. */
    private static void scroll(Mesh mesh, Frame f, double bend, double tube, Material material) {
        double from = .3, to = 1.75 * Math.PI;
        mesh.torus(f, bend, tube, from, to, 10, 8, material);
        for (int end : new int[]{-1, 1}) {
            double angle = end < 0 ? from : to;
            var out = Mesh.sub(f.at(angle, 1, 0), f.origin());
            mesh.annulus(new Frame(f.at(angle, bend, 0), Mesh.cross(f.axis(), out), out), 0, tube, 0, 8, end, material);
        }
    }

    /** An exhaust outlet casting seated in the turbine housing, wider than it and so closed underneath; its sides are the exhaust nozzle's, which it meets. */
    private static void exhaustNeck(ProcessUnit u, Frame up, double seat, double top, double root, double radius) {
        int sides = PipeSizes.sides(2 * radius);
        u.mesh.pipework().frustum(up, root, radius, seat, top, sides, Material.PIPE);
        u.mesh.pipework().annulus(up, 0, root, seat, sides, -1, Material.PIPE);
        u.solids.add(Solid.cone(up.origin(), 1, seat, top, root, radius, 0));
    }

    /** A vertical exhaust connection from the outlet casting to the pipe grid. */
    private static void exhaustOutlet(ProcessUnit u, Frame up, double seat, double radius) {
        double od = PipeSizes.od(2 * radius, .15, PipeSizes.MAX_OUTSIDE);
        // Leave room for the hub and plate even when the attached pipe uses the largest flange.
        double maximum = PipeSizes.MAX_OUTSIDE;
        double face = Math.ceil(seat + PipeSizes.hub(maximum) + PipeSizes.flangeThickness(maximum) + .04);
        double[] base = {up.origin()[0], seat - .01, up.origin()[2]};
        u.nozzleRoots.put(u.nozzles.size(), new ProcessUnit.NozzleRoot(radius, .22, Double.POSITIVE_INFINITY, Material.PIPE, true));
        u.nozzles.add(new EquipmentShape.Nozzle(Role.EXHAUST, base, 1, 1, face - base[1], od, 0));
        u.mouth("stack_top_0", base[0], base[2], .43 * od, face);
    }

    /** The fin pack sits behind the fan deck, between the header tanks and inside its steel frame. */
    private static void radiatorCore(ProcessUnit u, double[] lo, double[] hi, double headerLength, double recess) {
        u.solids.add(Solid.box(lo, hi));
        var finLo = lo.clone();
        var finHi = hi.clone();
        finLo[0] += headerLength;
        finHi[0] -= headerLength;
        var firstEnd = hi.clone();
        var lastStart = lo.clone();
        firstEnd[0] = finLo[0];
        lastStart[0] = finHi[0];
        u.box(lo, firstEnd, Material.AC_HEADER, false);
        u.box(lastStart, hi, Material.AC_HEADER, false);

        var firstRail = finHi.clone();
        var lastRail = finLo.clone();
        firstRail[1] = finLo[1] + RADIATOR_RAIL;
        lastRail[1] = finHi[1] - RADIATOR_RAIL;
        u.box(finLo, firstRail, Material.AC_PLENUM, false);
        u.box(lastRail, finHi, Material.AC_PLENUM, false);
        finLo[1] = firstRail[1];
        finHi[1] = lastRail[1];
        finLo[2] += recess;
        u.box(finLo, finHi, Material.RADIATOR_CORE, false);
    }

    /** A vertical radiator on the free end, with two stacked fans on a medium-speed set. */
    private static void engineRadiator(ProcessUnit u, double x, double half, double width, double deck, double top,
                                       double front, double back, boolean medium) {
        double headerWidth = .11 * width;
        double faceWidth = 2 * (half - headerWidth);
        int fans = medium ? 2 : 1;
        double pitch = (top - deck) / fans;
        double radius = .42 * Math.min(faceWidth, pitch);
        // Recess the core farther behind the larger rotors so clearance and blade width grow with the guard.
        double recess = medium ? .14 * radius : RADIATOR_RECESS;
        radiatorCore(u, new double[]{x - half, deck, front}, new double[]{x + half, top, back}, headerWidth, recess);
        double left = x - half + headerWidth, right = x + half - headerWidth;
        for (int row = 0; row < fans; row++) {
            double low = Math.max(deck + RADIATOR_RAIL, deck + pitch * row);
            double high = Math.min(top - RADIATOR_RAIL, deck + pitch * (row + 1));
            var at = Frame.of(new double[]{x, deck + pitch * (row + .5), front}, 2, -1);
            var shroud = List.of(new double[]{left, low, front}, new double[]{right, low, front},
                    new double[]{right, high, front}, new double[]{left, high, front});
            u.radiatorFan(at, radius, .1, .1 + recess, shroud);
        }
    }

    /** Narrow oil sump, crankcase doors and the mounts that transfer the engine's weight into the skid. */
    private static void engineCrankcase(ProcessUnit u, double x, double width, double deck, double crank,
                                        double start, double end, int cylinders) {
        double bottom = deck + .22 * (crank - deck);
        u.box(new double[]{x - .33 * width, deck, start + .12}, new double[]{x + .33 * width, bottom + .01, end - .006}, Material.MOTOR_PLAIN, true);
        u.box(new double[]{x - .5 * width, bottom, start}, new double[]{x + .5 * width, crank, end}, Material.MACHINE, true);
        double pitch = (end - start - .4) / cylinders;
        int mounts = end - start > 5 ? 3 : 2;
        for (int side : new int[]{-1, 1}) {
            double wall = x + side * .5 * width, door = wall + side * .025;
            for (int k = 0; k < cylinders; k++) {
                double z = start + .2 + pitch * (k + .5);
                u.box(new double[]{Math.min(wall, door), bottom + .18 * (crank - bottom), z - .31 * pitch},
                        new double[]{Math.max(wall, door), bottom + .75 * (crank - bottom), z + .31 * pitch}, Material.MOTOR_PLAIN, false);
            }
            double foot = x + side * .43 * width, span = .12 * width;
            for (int k = 0; k < mounts; k++) {
                double z = start + (end - start) * (k + .5) / mounts;
                u.box(new double[]{foot - span, deck, z - span}, new double[]{foot + span, deck + .08, z + span}, Material.STEELWORK, true);
                u.box(new double[]{foot - .6 * span, deck + .07, z - .7 * span},
                        new double[]{foot + .6 * span, bottom + .04, z + .7 * span}, Material.MOTOR_PLAIN, true);
            }
        }
    }

    /** Beveled covers fitted to a cylinder bank's inclined deck. */
    private static void engineHeadCovers(ProcessUnit u, double[] deck, double[] up, double[] across, double coverHalf,
                                         double coverHeight, double start, double pitch, int cylinders) {
        double crown = coverHalf * (.165 / .208), halfLength = .35 * pitch;
        var coverTop = plus(deck, up, coverHeight);
        var coverBase = plus(deck, up, -.01);
        var coverShoulder = plus(coverTop, up, -coverHeight / 3);
        var coverOutline = List.of(plus(coverBase, across, -coverHalf), plus(coverBase, across, coverHalf),
                plus(coverShoulder, across, coverHalf), plus(coverTop, across, crown),
                plus(coverTop, across, -crown), plus(coverShoulder, across, -coverHalf));
        var coverX = times(across, crown);
        var coverY = times(up, (coverHeight + .01) / 2);
        var coverZ = new double[]{0, 0, halfLength};
        for (int k = 0; k < cylinders; k++) {
            double z = start + .2 + pitch * (k + .5);
            var cover = plus(deck, up, (coverHeight - .01) / 2);
            cover[2] = z;
            u.extrude(coverOutline, z - halfLength + .006, z + halfLength - .006, Material.MOTOR_PLAIN);
            u.solids.add(Solid.block(cover, coverX, coverY, coverZ));
        }
    }

    /** A raised sheet-metal jacket around both exhaust headers, clear of the turbo takeoff. */
    private static void engineExhaustJacket(ProcessUnit u, double x, double y, double width, double side, double start, double end) {
        double crown = side - .04 * width, bottom = y - .102 * width, top = y + .153 * width;
        double shoulder = top - .047 * width;
        u.extrude(List.of(new double[]{x - side, bottom}, new double[]{x + side, bottom},
                new double[]{x + side, shoulder}, new double[]{x + crown, top},
                new double[]{x - crown, top}, new double[]{x - side, shoulder}), start, end, Material.CLADDING);
        u.solids.add(Solid.box(new double[]{x - side, bottom, start}, new double[]{x + side, shoulder, end}));
        u.solids.add(Solid.box(new double[]{x - crown, shoulder, start}, new double[]{x + crown, top, end}));
    }

    /**
     * The engine's own fuel line from the connection: an isolating valve on a pad on the crankcase, its lever along the line; the
     * duplex filter hung on the wall between two doors, its two bowls under the change-over head; the riser to the right
     * bank's rail, below its heads, a branch into each cylinder; the left bank's rail fed across the front of the banks.
     */
    private static void engineFuel(ProcessUnit u, double x, double width, double crank, double top, double y, double z, double od,
                                   double start, double end, int cylinders) {
        double wall = x + .5 * width, pitch = (end - start - .4) / cylinders, k = Math.max(.6, Math.min(1.15, pitch / .8));
        double r = Math.max(.014, .32 * od), run = wall + .06, rv = od / 2 + .05;
        var m = u.mesh;
        // The pad with its bolts, the valve's body on it, the stem and the lever.
        u.box(new double[]{wall - .01, y - rv - .04, z - rv - .04}, new double[]{wall + .02, y + rv + .04, z + rv + .04}, Material.MACHINE, false);
        for (int a = -1; a <= 1; a += 2)
            for (int b = -1; b <= 1; b += 2)
                m.nut(Frame.of(new double[]{wall + .02, y + a * (rv + .01), z + b * (rv + .01)}, 0, 1), .014, 0, .012, 6, Material.BOLT);
        u.box(new double[]{wall + .02, y - rv, z - rv}, new double[]{wall + .1, y + rv, z + rv}, Material.VALVE_BODY, true);
        m.cylinder(Frame.of(new double[]{run, 0, z}, 1, 1), .012, y + rv, y + rv + .04, 8, Material.SHAFT);
        u.box(new double[]{run - .012, y + rv + .035, z - .02}, new double[]{run + .012, y + rv + .05, z + .17 * k + .05}, Material.ACTUATOR, false);
        // The filter: in the first gap between two doors far enough behind the valve.
        double zf = start + .2 + pitch;
        while (zf < z + rv + .3 * k + .08) zf += pitch;
        double head = .055 * k, half = .2 * k, bowl = .07 * k, depth = Math.min(.17 * k, .22), drop = .36 * k, xb = wall + depth - bowl - .005;
        u.smoothPipe(r, 8, new double[]{run, y, z + rv - .01}, new double[]{run, y, zf - half + .01});
        m.cylinder(Frame.of(new double[]{run, y, 0}, 2, 1), r + .016, z + rv, z + rv + .03, 6, Material.BOLT);
        m.cylinder(Frame.of(new double[]{run, y, 0}, 2, 1), r + .016, zf - half - .03, zf - half, 6, Material.BOLT);
        u.box(new double[]{wall - .01, y - head, zf - half}, new double[]{wall + depth, y + head, zf + half}, Material.STRAINER_BODY, true);
        for (int side = -1; side <= 1; side += 2) {
            var down = Frame.of(new double[]{xb, y - head, zf + side * .52 * half}, 1, -1);
            m.cylinder(down, bowl, 0, drop, 12, Material.STRAINER_BODY);
            m.hoop(down, bowl, bowl + .008, .01, .035, 12, Material.BOLT);
            m.cylinder(down, .3 * bowl, drop, drop + .03, 8, Material.BOLT);
            u.solids.add(Solid.rod(new double[]{xb, 0, zf + side * .52 * half}, 1, y - head - drop, y - head, bowl, 0));
        }
        // The change-over lever on the head's front.
        m.cylinder(Frame.of(new double[]{0, y, zf}, 0, 1), .02 * k, wall + depth, wall + depth + .02, 8, Material.SHAFT);
        u.box(new double[]{wall + depth + .015, y - .012, zf - .012}, new double[]{wall + depth + .027, y + .012, zf + .12 * k}, Material.ACTUATOR, false);
        // The rails, below the heads' overhang and clear of the cylinders ({@link #engineCylinderBank}), a branch with its union
        // into each; the riser to the right one, the line across to the left one.
        double sn = DeterministicMath.sin(CYLINDER_BANK_ANGLE), cs = DeterministicMath.cos(CYLINDER_BANK_ANGLE);
        double rise = top - crank, base = crank - .06 * rise, stem = (top - base) / cs;
        double rr = Math.max(.018, .5 * od), cylinder = .105 * width, out = cylinder + .035 + rr, along = .73 * stem - .036 * width - rr;
        double railX = .12 * width + along * sn + out * cs, railY = base + along * cs - out * sn, front = start + .08 - 2 * rr, back = end - .2 - .3 * pitch;
        for (int side = -1; side <= 1; side += 2) {
            m.pipework().cylinder(Frame.of(new double[]{x + side * railX, railY, 0}, 2, 1), rr, front, back, 8, Material.PIPE);
            double[] into = {-side * cs, sn, 0};
            for (int c = 0; c < cylinders; c++) {
                var branch = new Frame(new double[]{x + side * railX, railY, start + .2 + pitch * (c + .5)}, into, new double[]{0, 0, 1});
                m.pipework().prism(branch, .6 * rr, 0, out - cylinder + .01, 8, Material.PIPE);
                m.cylinder(branch, rr + .004, out - cylinder - .02, out - cylinder + .005, 6, Material.BOLT);
            }
        }
        u.smoothPipe(r, 8, new double[]{run, y + head - .01, zf}, new double[]{run, railY, zf}, new double[]{x + railX, railY, zf});
        u.smoothPipe(r, 8, new double[]{x - railX, railY, front + rr}, new double[]{x + railX, railY, front + rr});
    }

    /** Inclined cylinder castings with beveled covers and runners from their inner shoulders to the exhaust header. */
    private static void engineCylinderBank(ProcessUnit u, double x, double width, double crank, double top,
                                           double start, double end, int cylinders, int side, double[] header, double pipeRadius) {
        double rise = top - crank, pitch = (end - start - .4) / cylinders;
        double sn = DeterministicMath.sin(CYLINDER_BANK_ANGLE), cs = DeterministicMath.cos(CYLINDER_BANK_ANGLE);
        double[] up = {side * sn, cs, 0}, out = {side * cs, -sn, 0};
        double base = crank - .06 * rise, stem = (top - base) / cs;
        double rootX = x + side * .12 * width;
        var deck = plus(new double[]{rootX, base, 0}, up, stem);
        // A continuous casting behind the cylinders leaves their outer faces and individual heads visible.
        var casting = plus(plus(new double[]{rootX, base, (start + end) / 2}, up, .37 * stem), out, -.036 * width);
        var castingX = times(out, .083 * width);
        var castingY = times(up, .38 * stem);
        var castingZ = new double[]{0, 0, (end - start) / 2 - .08};
        u.mesh.block(casting, castingX, castingY, castingZ, Material.MACHINE);
        u.solids.add(Solid.block(casting, castingX, castingY, castingZ));
        engineHeadCovers(u, deck, up, out, .127 * width, Math.min(.105 * width, .30 * rise), start, pitch, cylinders);
        for (int k = 0; k < cylinders; k++) {
            double z = start + .2 + pitch * (k + .5);
            double[] root = {rootX, base, z};
            var stemCentre = plus(root, up, .43 * stem);
            var stemX = times(out, .105 * width);
            var stemY = times(up, .43 * stem);
            var stemZ = new double[]{0, 0, .29 * pitch};
            u.mesh.block(stemCentre, stemX, stemY, stemZ, Material.MACHINE);
            u.solids.add(Solid.block(stemCentre, stemX, stemY, stemZ));
            var head = plus(root, up, .87 * stem);
            var headX = times(out, .135 * width);
            var headY = times(up, .14 * stem);
            var headZ = new double[]{0, 0, .38 * pitch};
            u.mesh.block(head, headX, headY, headZ, Material.MACHINE);
            u.solids.add(Solid.block(head, headX, headY, headZ));
            var shoulder = plus(head, out, -.10 * width);
            double dx = header[0] - shoulder[0], dy = header[1] - shoulder[1];
            double run = Math.sqrt(dx * dx + dy * dy);
            var runner = new Frame(shoulder, new double[]{dx / run, dy / run, 0}, new double[]{0, 0, 1});
            u.mesh.pipework().prism(runner, .48 * pipeRadius, 0, run, 8, Material.PIPE);
        }
    }

    /**
     * A V engine with an upright radiator at the free end (front). Medium-speed sets are taller and longer, with two
     * stacked fans. The heads feed the round exhaust headers between the banks. At the shaft end the turbocharger
     * (two from 15 MW) sits above the flywheel housing, with the exhaust flange on top and the coupling behind.
     */
    private void buildEngine(ProcessUnit u) {
        var pipework = u.mesh.pipework();
        var m = model(u.shape);
        var law = new PrimeMover(m);
        boolean medium = m.speed() <= 750;
        double s = DeterministicMath.cbrt(m.power() / 1e6), length = (medium ? 4.8 : 3.8) * s, width = 1.65 * s, height = (medium ? 2.3 : 2.0) * s;
        double frame = .1 + .08 * s, deck = PLINTH + frame;
        int perBank = m.cylinders() / 2;
        double half = width / 2 + .15;
        // Retain the frame datum of the former side cooler so the fuel and shaft blocks stay put at every heading.
        double left = half + (medium ? .5 + .8 * width : 0);
        double ax = ProcessUnit.centre(left + .12);
        if (medium) u.framePoints.add(new double[]{ax - left - .1, 0, 0});
        double ys = Math.ceil(deck + .35 * height - .5) + .5;
        double zr0 = .3, zr1 = zr0 + (medium ? .7 : .25 * width + .2), zb0 = zr1 + .3;
        engineRadiator(u, ax, half, width, deck, deck + 1.05 * height, zr0, zr1, medium);
        double zb1 = (medium ? .5 : zb0) + length;
        double crank = ys + .05 * height, blockTop = deck + height;
        engineCrankcase(u, ax, width, deck, crank, zb0, zb1, perBank);
        double r = .05 + .025 * s;
        double turn = (zr1 + zb0) / 2;
        for (int side : new int[]{-1, 1}) {
            double coolantY = deck + (side < 0 ? .38 : .82) * (crank - deck);
            double headerX = ax + side * (half - .055 * width), engineX = ax + side * .38 * width;
            u.smoothPipe(r, ProcessUnit.sides(2 * r), new double[]{headerX, coolantY, zr1 - .03},
                    new double[]{headerX, coolantY, turn}, new double[]{engineX, coolantY, turn},
                    new double[]{engineX, coolantY, zb0 + .03});
        }
        double rm = .061 * width;
        boolean twin = medium && m.power() >= 1.5e7;
        double headerOffset = (twin ? .12 : .094) * width, headerY = blockTop + .15 * width;
        double[][] manifold = {{ax - headerOffset, headerY}, {ax + headerOffset, headerY}};
        // A narrow casting between the banks leaves the head covers and pipes exposed.
        u.box(new double[]{ax - .19 * width, crank - .02, zb0 + .086},
                new double[]{ax + .19 * width, crank + .40 * (blockTop - crank), zb1 - .086}, Material.MOTOR_PLAIN, true);
        for (int b = 0; b < manifold.length; b++)
            engineCylinderBank(u, ax, width, crank, blockTop, zb0, zb1, perBank, b == 0 ? -1 : 1, manifold[b], rm);

        // The turbochargers on a carrier above the shaft end, with the exhaust connection above.
        double rt = (twin ? .1 : .14) * width, yt = blockTop + .19 * width + .21 * width;
        double zt = Math.floor(zb1 - rt - .65) + .5;
        engineExhaustJacket(u, ax, headerY, width, headerOffset + .082 * width, zb0 + .18, zt - .24 * width);
        double discharge = Math.max(.08, law.stackDiameter() / 2);
        // A single turbocharger's outlet is as wide as the exhaust pipe on it; a pair's meet in a collector.
        if (!twin) discharge = PipeSizes.od(2 * discharge, .15, PipeSizes.MAX_OUTSIDE) / 2;
        double[] turbines = twin ? new double[]{ax - headerOffset, ax + headerOffset} : new double[]{ax};
        double carrier = (twin ? .21 : .10) * width, carrierBase = blockTop - .23 * (blockTop - crank);
        u.box(new double[]{ax - .36 * width, carrierBase, zt - .64 * rt},
                new double[]{ax + .36 * width, carrierBase + .09 * width, zt + .64 * rt}, Material.STEELWORK, true);
        u.box(new double[]{ax - carrier, carrierBase + .08 * width, zt - .55 * rt},
                new double[]{ax + carrier, yt - .71 * rt, zt + .55 * rt}, Material.MOTOR_PLAIN, true);
        double chargeInlet = crank + .45 * (blockTop - crank);
        for (int k = 0; k < turbines.length; k++) {
            int outward = twin && k == 0 ? -1 : 1;
            turbocharger(u, turbines[k], yt, zt, rt, outward, chargeInlet);
        }
        double seat = yt + .35 * rt;
        double root = Math.min(.72 * rt, .84 * discharge);
        var outlet = Frame.of(new double[]{ax, 0, zt}, 1, 1);
        double flangeY = yt + 1.08 * rt;
        if (twin) {
            double branchRadius = discharge / Math.sqrt(2);
            double collectorFloor = flangeY;
            flangeY += .46 * discharge;
            for (double tx : turbines) {
                var branch = Frame.of(new double[]{tx, 0, zt}, 1, 1);
                exhaustNeck(u, branch, seat, collectorFloor + .02, root, branchRadius);
            }
            u.pipeBox(new double[]{turbines[0] - .8 * discharge, collectorFloor, zt - discharge},
                    new double[]{turbines[1] + .8 * discharge, flangeY, zt + discharge}, Material.MACHINE, true);
        } else {
            exhaustNeck(u, outlet, seat, flangeY, root, discharge);
        }
        // Each bank has a round header with a domed end behind its last runner and its branch, which rises into the turbocharger.
        double lastRunner = zb1 - .2 - (zb1 - zb0 - .4) / perBank / 2;
        double headerEnd = Math.min(zb1 - .12 - .5 * rm, Math.max(lastRunner + .6 * rm, zt + rm));
        for (int b = 0; b < manifold.length; b++) {
            double mx = manifold[b][0], my = manifold[b][1], tx = turbines[twin ? b : 0];
            double exhaustInlet = yt - .36 * rt;
            int sides = ProcessUnit.sides(2 * rm);
            var header = Frame.of(new double[]{mx, my, 0}, 2, 1);
            pipework.prism(header, rm, zb0 + .12, headerEnd, sides, Material.PIPE);
            pipework.annulus(header, 0, rm, zb0 + .12, sides, -1, Material.PIPE);
            pipework.head(header, rm, headerEnd, .5 * rm, sides, 2, Material.PIPE);
            u.solids.add(Solid.rod(header.origin(), 2, zb0 + .12, headerEnd + .5 * rm, rm, 0));
            if (twin) {
                u.smoothSolidPipe(.82 * rm, sides, new double[]{mx, my, zt - .24 * width}, new double[]{mx, my, zt},
                        new double[]{mx, exhaustInlet, zt});
            } else {
                u.smoothSolidPipe(.70 * rm, sides, new double[]{mx, my, zt}, new double[]{mx, exhaustInlet, zt},
                        new double[]{tx, exhaustInlet, zt});
            }
        }
        // The flywheel housing and the coupling at the back.
        double rf = .42 * width, zf = zb1 + .15 + .1 * s;
        var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
        u.mesh.cylinder(along, rf, zb1, zf, ProcessUnit.sides(2 * rf), Material.MACHINE);
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zb1, zf, rf, 0));
        // The load shaft turning in its open guard (owner: visible turning parts), then the half coupling under its guard.
        double shaft = ProcessUnit.shaftRadius(m.power() / 1e3, m.speed()), zl = zf + .5 + .2 * s, face = Math.ceil(zl + .2 + shaft - 1e-9);
        u.loadShaft(ax, ys, zf, zl, shaft, deck, ProcessUnit.shown(m.speed()), false);
        u.coupling(ax, ys, zl, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        // The torsional damper turning on the crankshaft's free end.
        u.damper(ax, ys, zb0 - .08 - .05 * s, zb0, .22 * width, ProcessUnit.shown(m.speed()));
        // The fuel connection on the right, near the front of the block, and what it feeds.
        double fuelZ = medium ? 1.5 : Math.floor(zb0 + 1) + .5;
        side(u, Role.FUEL, ax + width / 2, ys, fuelZ, fuelNozzle(m));
        engineFuel(u, ax, width, crank, blockTop, ys, fuelZ, fuelNozzle(m), zb0, zb1, perBank);
        exhaustOutlet(u, outlet, flangeY, discharge);
        // The base frame on the plinth, out to under the coupling guard's end.
        double xl = ax - half;
        u.box(new double[]{xl, PLINTH, zr0 - .05}, new double[]{ax + half, deck, face - .015}, Material.STEELWORK, true);
        u.driverBase(xl - .1, ax + half + .1, zr0 - .15, face - .005, PLINTH, 0);
    }

    private static double[] plus(double[] p, double[] d, double t) {
        return new double[]{p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2]};
    }

    private static double[] times(double[] d, double t) {
        return new double[]{t * d[0], t * d[1], t * d[2]};
    }

    /** Turbine casing proportions and shaft centreline. */
    record TurbineDimensions(double scale, double length, double width, double height, double shaftY) {
        static TurbineDimensions of(PrimeMover.Model model) {
            boolean heavy = model.name().startsWith("HD");
            double s = DeterministicMath.cbrt(model.power() / 3e7);
            double width = 2.4 * s + 1.2, height = 2.6 * s + 1.4;
            double rc = .38 * width, deck = PLINTH + .2;
            double own = Math.ceil(deck + (heavy ? 1.2 * rc + .05 : .3 * height) - .5) + .5;
            double generator = ProcessUnit.generatorShaft(Motor.generatorRatingFor(model.power()) / 1e3, poles(model.speed()));
            double shaftY = Double.isNaN(generator) ? own : Math.max(own, generator);
            return new TurbineDimensions(s, 6 * s + 3.5, width, height, shaftY);
        }
    }

    /** Radius of a straight or tapering part of the turbine casing, in the shaft datum. */
    private record CasingRun(double start, double end, double startRadius, double endRadius) {
        double station(double fraction) {
            return start + fraction * (end - start);
        }

        double radiusAt(double z) {
            return startRadius + (endRadius - startRadius) * (z - start) / (end - start);
        }
    }

    /** Round cuff and full-bore adapter on the exhaust duct's existing mouth. */
    private static void exhaustOutlet(ProcessUnit u, Frame casing, int sides, double radius, double roundZ,
                                      double half, double ductZ) {
        double sleeve = roundZ - ductZ;
        double cuff = Math.min(.11 + .025 * radius / 1.15, .28 * sleeve);
        double transitionStart = roundZ - cuff;
        roundedOutlet(u.mesh, casing, sides, radius, half, transitionStart, ductZ);
        u.mesh.prism(casing, radius, transitionStart, roundZ, sides, Material.TURBINE_CASTING);
        u.solids.add(Solid.rod(casing.origin(), 2, ductZ, roundZ, radius, 0));
    }

    /** Blend the round cuff into the existing square mouth without closing either end. */
    private static void roundedOutlet(Mesh mesh, Frame casing, int sides, double radius, double half,
            double inlet, double outlet) {
        int bands = mesh.detail() == RenderDetail.LOW ? 2 : 3;
        double[][][] points = new double[bands + 1][sides][];
        double[][] rays = new double[sides][2];
        double[] square = new double[sides];
        for (int sector = 0; sector < sides; sector++) {
            double angle = 2 * Math.PI * sector / sides;
            rays[sector][0] = DeterministicMath.cos(angle);
            rays[sector][1] = DeterministicMath.sin(angle);
            square[sector] = half / Math.max(Math.abs(rays[sector][0]), Math.abs(rays[sector][1]));
            for (int station = 0; station <= bands; station++) {
                double t = (double) station / bands, blend = t * t * (3 - 2 * t);
                points[station][sector] = casing.at(angle, radius + blend * (square[sector] - radius),
                        inlet + (outlet - inlet) * t);
            }
        }
        double span = inlet - outlet;
        for (int sector = 0; sector < sides; sector++) {
            int next = (sector + 1) % sides;
            double angle = 2 * Math.PI * (sector + .5) / sides;
            double x = DeterministicMath.cos(angle), y = DeterministicMath.sin(angle);
            double sideX = Math.abs(x) > Math.abs(y) ? Math.signum(x) : 0;
            double sideY = sideX == 0 ? Math.signum(y) : 0;
            for (int station = 0; station < bands; station++) {
                double before = (double) station / bands, after = (double) (station + 1) / bands;
                var a = points[station][sector];
                var b = points[station][next];
                var c = points[station + 1][next];
                var d = points[station + 1][sector];
                var na = outletNormal(before, rays[sector], sideX, sideY, (square[sector] - radius) / span);
                var nb = outletNormal(before, rays[next], sideX, sideY, (square[next] - radius) / span);
                var nc = outletNormal(after, rays[next], sideX, sideY, (square[next] - radius) / span);
                var nd = outletNormal(after, rays[sector], sideX, sideY, (square[sector] - radius) / span);
                double u0 = sector * 2 * Math.PI * radius / sides, u1 = (sector + 1) * 2 * Math.PI * radius / sides;
                double v0 = a[2] - outlet, v1 = d[2] - outlet;
                var uva = new double[]{u0, v0};
                var uvb = new double[]{u1, v0};
                var uvc = new double[]{u1, v1};
                var uvd = new double[]{u0, v1};
                // Each strip is twisted, so split it into two consistently outward-facing triangles.
                var first = new double[][]{a, c, b};
                var second = new double[][]{a, d, c};
                mesh.imported(first, first, new double[][]{uva, uvc, uvb}, new double[][]{na, nc, nb}, Material.TURBINE_CASTING);
                mesh.imported(second, second, new double[][]{uva, uvd, uvc}, new double[][]{na, nd, nc}, Material.TURBINE_CASTING);
            }
        }
    }

    private static double[] outletNormal(double t, double[] radial, double sideX, double sideY, double expansion) {
        double blend = t * t * (3 - 2 * t);
        double x = (1 - blend) * radial[0] + blend * sideX;
        double y = (1 - blend) * radial[1] + blend * sideY;
        double z = 6 * t * (1 - t) * expansion * (x * radial[0] + y * radial[1]);
        return Mesh.unit(new double[]{x, y, z});
    }

    /** The split diffuser casting bolts to the round outlet at two mating flanges outside the gas path. */
    private static double exhaustCasingJoint(Mesh mesh, Frame casing, CasingRun diffuser,
            int sides, double rc, double splitWidth) {
        double station = diffuser.start(), radius = diffuser.startRadius();
        double halfWidth = .055 + .025 * rc, halfGap = .009 + .002 * rc;
        double outletFace = station - halfWidth, diffuserFace = station + halfWidth;
        double rim = radius + 1.4 * splitWidth, gasket = rim - .022 * rc;
        double diffuserRadius = diffuser.radiusAt(diffuserFace);
        mesh.prism(casing, rim, outletFace, station - halfGap, sides, Material.TURBINE_CASTING);
        mesh.prism(casing, gasket, station - halfGap, station + halfGap, sides, Material.FLANGE);
        mesh.prism(casing, rim, station + halfGap, diffuserFace, sides, Material.TURBINE_CASTING);
        mesh.annulus(casing, radius, rim, outletFace, sides, -1, Material.TURBINE_CASTING);
        mesh.annulus(casing, gasket, rim, station - halfGap, sides, 1, Material.TURBINE_CASTING);
        mesh.annulus(casing, gasket, rim, station + halfGap, sides, -1, Material.TURBINE_CASTING);
        mesh.annulus(casing, diffuserRadius, rim, diffuserFace, sides, 1, Material.TURBINE_CASTING);
        int boltCount = 4 * Math.clamp((int) Math.round(2 * radius), 2, 6);
        // Cast joints use the mesh's relief nuts. The flange pair supplies the silhouette.
        double drawnBoltSize = Math.min(2 * radius, .68);
        mesh.bolts(casing, drawnBoltSize, radius, rim, outletFace, -1, boltCount, Material.BOLT);
        mesh.bolts(casing, drawnBoltSize, radius, rim, diffuserFace, 1, boltCount, Material.BOLT);
        return diffuserFace;
    }

    /** Combustion cans and gas distribution on the smaller frames. */
    private static void combustorFuel(ProcessUnit u, double x, double y, double z, double rc, double width,
            double scale, double deck, double fuelZ, double fuelDiameter, double mountTilt) {
        boolean low = u.mesh.detail() == RenderDetail.LOW;
        int cans = (int) Math.max(8, Math.min(14, Math.round(6 + 3.7 * scale)));
        int canSides = low ? 6 : 8, pipeSides = low ? 4 : 8;
        double root = .82 * rc, radius = .13 * rc, canLength = .55 * rc;
        double coverRadius = 1.2 * radius, coverEnd = canLength + .06 + .02 * scale;
        // The lowest cover clears the foundation without moving the shaft, and the ring fits inside the skid envelope.
        double room = Math.min(y - PLINTH - .045, .54 * width) - root;
        double maxTilt = DeterministicMath.asin(Math.min(1, room / DeterministicMath.hypot(coverEnd, coverRadius)))
                - DeterministicMath.atan2(coverRadius, coverEnd);
        double beta = Math.min(mountTilt, maxTilt);
        double radial = DeterministicMath.sin(beta), axial = DeterministicMath.cos(beta);
        double ringRadius = .94 * rc;
        double ringZ = z + coverEnd * axial + .20 * rc + .14;
        double headerRadius = Math.max(.03, .32 * fuelDiameter);
        double branchRadius = Math.max(.015, .18 * fuelDiameter);
        var ring = Frame.of(new double[]{x, y, ringZ}, 2, 1);
        var pipework = u.mesh.pipework();
        // The half pitch puts a header vertex at each can centre and at the skid feed on the right.
        pipework.bend(ring, ringRadius, headerRadius, 0, 2 * Math.PI, 2 * cans, pipeSides, true, Material.PIPE);
        for (int k = 0; k < cans; k++) {
            double phi = 2 * Math.PI * (k + .5) / cans;
            double cx = DeterministicMath.cos(phi), cy = DeterministicMath.sin(phi);
            double[] tangent = {-cy, cx, 0};
            var can = new Frame(new double[]{x + root * cx, y + root * cy, z},
                    new double[]{cx * radial, cy * radial, axial}, tangent);
            u.mesh.prism(can, radius, 0, canLength, canSides, Material.BURNER);
            u.mesh.prism(can, coverRadius, canLength, coverEnd, canSides, Material.FLANGE);
            u.mesh.annulus(can, radius, coverRadius, canLength, canSides, -1, Material.FLANGE);
            u.mesh.disc(can, coverRadius, coverEnd, canSides, 1, Material.FLANGE);
            if (!low)
                u.mesh.bolts(can, 2 * coverRadius, .45 * radius, coverRadius, coverEnd, 1, 6, Material.BOLT);
            // Every fitting clocks toward the shaft in its cover frame, between the center and bolt circle.
            int branchSides = low ? 4 : 6;
            var fitting = new Frame(can.at(Math.PI / 2, .28 * coverRadius, coverEnd), can.axis(), tangent);
            double neckRadius = 1.12 * branchRadius, unionRadius = 1.4 * branchRadius;
            double neckEnd = .024 + branchRadius, unionEnd = neckEnd + 1.5 * branchRadius;
            pipework.prism(fitting, neckRadius, -.003, neckEnd, branchSides, Material.INSTRUMENT_STEEL);
            pipework.prism(fitting, unionRadius, neckEnd, unionEnd, branchSides, Material.FLANGE);
            pipework.annulus(fitting, neckRadius, unionRadius, neckEnd, branchSides, -1, Material.FLANGE);
            pipework.annulus(fitting, branchRadius, unionRadius, unionEnd, branchSides, 1, Material.FLANGE);
            // Keep a straight lead past the union before returning to the header at its same-clocked vertex.
            var lead = fitting.along(unionEnd + 6.5 * branchRadius);
            var takeoff = ring.at(phi, ringRadius, 0);
            bentTube(pipework, branchRadius, branchSides, 2.5 * branchRadius, Material.STAINLESS_LINE,
                    fitting.along(unionEnd - .005), lead, takeoff);
        }
        double valveX = combustorFuelValve(u, x, y, rc, width, deck, fuelZ, fuelDiameter);
        u.smoothPipe(headerRadius, pipeSides, new double[]{valveX, y, fuelZ},
                new double[]{valveX, y, ringZ}, ring.at(0, ringRadius, 0));
    }

    /** The large-frame covers sit on the compressor shoulder, with room to read the entire plate from the cold side. */
    private static void largeCombustorFuel(ProcessUnit u, double x, double y, CasingRun shoulder, double rc, double width,
            double scale, double deck, double fuelZ, double fuelDiameter) {
        boolean low = u.mesh.detail() == RenderDetail.LOW;
        int cans = (int) Math.min(14, Math.round(6 + 3.7 * scale));
        int canSides = low ? 16 : 24, pipeSides = low ? 4 : 8;
        double tilt = Math.toRadians(38), radial = DeterministicMath.sin(tilt), axial = DeterministicMath.cos(tilt);
        double root = .855 * rc, coverEnd = .425 * rc, faceRadius = root + coverEnd * radial;
        double coverRadius = .89 * faceRadius * DeterministicMath.sin(Math.PI / cans);
        double coverStart = coverEnd - .11 * coverRadius, stubRadius = .90 * coverRadius;
        double rootZ = shoulder.start() + .115 * rc - coverEnd * axial;
        double ringZ = shoulder.start() + .60 * rc, ringRadius = .78 * rc;
        double headerRadius = .022 * rc, branchRadius = .014 * rc;
        var ring = Frame.of(new double[]{x, y, ringZ}, 2, 1);
        var pipework = u.mesh.pipework();
        // The supply circle follows the cold shoulder below the can faces. The photo shows the individual returns.
        pipework.bend(ring, ringRadius, headerRadius, 0, 2 * Math.PI, 2 * cans, pipeSides, true, Material.PIPE);
        for (int support : new int[]{1, 3, 5}) {
            double angle = support * Math.PI / 3;
            u.mesh.bar(ring.at(angle, shoulder.radiusAt(ringZ) - .03, 0), ring.at(angle, ringRadius, 0),
                    .065, ring.axis(), Mesh.NO_ENDS, Material.INSTRUMENT_STEEL);
        }
        for (int k = 0; k < cans; k++) {
            double phi = 2 * Math.PI * (k + .5) / cans;
            double cx = DeterministicMath.cos(phi), cy = DeterministicMath.sin(phi);
            double[] tangent = {-cy, cx, 0};
            var can = new Frame(new double[]{x + root * cx, y + root * cy, rootZ},
                    new double[]{cx * radial, cy * radial, axial}, tangent);
            u.mesh.prism(can, stubRadius, 0, coverStart, canSides, Material.BURNER);
            u.mesh.prism(can, coverRadius, coverStart, coverEnd, canSides, Material.FLANGE);
            u.mesh.annulus(can, stubRadius, coverRadius, coverStart, canSides, -1, Material.FLANGE);
            // The flat face carries the full perimeter stud circle in the cover relief texture.
            u.mesh.disc(can, coverRadius, coverEnd, canSides, 1, Material.TURBINE_END_COVER);

            boolean splitJoint = k % (cans / 2) == 0, stagger = k % 2 != 0;
            // Most leads rise in the preceding can gap. At the horizontal joint they stay clear of the split-flange studs.
            var vertex = ring.at(phi, ringRadius, 0);
            var chord = Mesh.sub(ring.at(phi - Math.PI / cans, ringRadius, 0), vertex);
            var takeoff = plus(vertex, chord, splitJoint ? .27 : stagger ? .89 : .96);
            double station = splitJoint ? .37 : stagger ? .192 : .15;
            double standOff = splitJoint ? .15 : .047;
            double gapZ = shoulder.start() + station * rc;
            var gap = plus(new double[]{x, y, gapZ}, Mesh.unit(Mesh.sub(takeoff, ring.origin())),
                    shoulder.radiusAt(gapZ) + standOff * rc);
            var face = new Frame(can.along(coverEnd), can.axis(), tangent);
            largeInjectorFeed(pipework, face, coverRadius, takeoff, gap, branchRadius, pipeSides);
        }
        double valveX = combustorFuelValve(u, x, y, rc, width, deck, fuelZ, fuelDiameter);
        var tee = plus(ring.at(0, ringRadius, 0),
                Mesh.sub(ring.at(Math.PI / cans, ringRadius, 0), ring.at(0, ringRadius, 0)), .43);
        double riseZ = ringZ + .19 * rc;
        u.smoothPipe(Math.max(headerRadius, .26 * fuelDiameter), pipeSides,
                new double[]{valveX, y, fuelZ}, new double[]{valveX, y, riseZ},
                new double[]{valveX, tee[1], riseZ}, new double[]{valveX, tee[1], ringZ}, tee);
    }

    /** The short return comes around the rim into a separate, off-centre fitting. */
    private static void largeInjectorFeed(Mesh pipework, Frame face, double coverRadius,
            double[] takeoff, double[] gap, double tubeRadius, int sides) {
        pipework.prism(face, .35 * coverRadius, -.012, .24 * coverRadius, 12, Material.INSTRUMENT_STEEL);
        pipework.disc(face, .35 * coverRadius, .24 * coverRadius, 12, 1, Material.INSTRUMENT_STEEL);
        // Clock each fitting identically in its own cover's frame.
        double clocking = Math.toRadians(35);
        var towardsRim = plus(times(face.ref(), -DeterministicMath.cos(clocking)), face.side(), DeterministicMath.sin(clocking));
        var fitting = new Frame(plus(face.origin(), towardsRim, .56 * coverRadius), face.axis(), face.ref());
        pipework.prism(fitting, .107 * coverRadius, -.012, .205 * coverRadius, 8, Material.INSTRUMENT_STEEL);
        pipework.disc(fitting, .107 * coverRadius, .205 * coverRadius, 8, 1, Material.INSTRUMENT_STEEL);
        var union = new Frame(fitting.along(.145 * coverRadius), towardsRim, face.axis());
        double unionEnd = .16 * coverRadius, unionRadius = 1.32 * tubeRadius;
        pipework.prism(union, unionRadius, .073 * coverRadius, unionEnd, 6, Material.FLANGE);
        pipework.disc(union, unionRadius, unionEnd, 6, 1, Material.FLANGE);
        var overRim = plus(face.along(.145 * coverRadius), towardsRim, 1.24 * coverRadius);
        bentTube(pipework, tubeRadius, sides, .18 * coverRadius, Material.STAINLESS_LINE,
                takeoff, gap, overRim, union.along(unionEnd));
    }

    /** Round the turns and carry the same pipe section through each straight and bend. */
    private static void bentTube(Mesh pipework, double tubeRadius, int sides, double bend, Material material, double[]... points) {
        var start = points[0];
        var direction = Mesh.unit(Mesh.sub(points[1], start));
        var rim = Mesh.unit(Mesh.cross(direction, Mesh.sub(points[2], points[1])));
        int segments = pipework.detail() == RenderDetail.LOW ? 2 : 3;
        for (int i = 1; i < points.length - 1; i++) {
            var incoming = Mesh.sub(points[i], points[i - 1]);
            var outgoing = Mesh.sub(points[i + 1], points[i]);
            double inLength = Math.sqrt(Mesh.dot(incoming, incoming)), outLength = Math.sqrt(Mesh.dot(outgoing, outgoing));
            var next = times(outgoing, 1 / outLength);
            var cross = Mesh.cross(direction, next);
            double sine = Math.sqrt(Mesh.dot(cross, cross));
            double angle = DeterministicMath.atan2(sine, Mesh.dot(direction, next));
            double half = angle / 2, tanHalf = DeterministicMath.sin(half) / DeterministicMath.cos(half);
            double trim = Math.min(.45 * Math.min(inLength, outLength), bend * tanHalf), radius = trim / tanHalf;
            var binormal = times(cross, 1 / sine);
            var radial = Mesh.cross(direction, binormal);
            var arcStart = plus(points[i], direction, -trim);
            pipework.prism(new Frame(start, direction, rim), tubeRadius, 0,
                    Mesh.dot(Mesh.sub(arcStart, start), direction), sides, material);
            var arc = new Frame(plus(arcStart, radial, -radius), binormal, radial);
            double phase = DeterministicMath.atan2(Mesh.dot(rim, binormal), Mesh.dot(rim, radial));
            pipework.torus(arc, radius, tubeRadius, 0, angle, segments, sides, phase, material);
            start = plus(points[i], next, trim);
            rim = plus(times(Mesh.cross(next, binormal), DeterministicMath.cos(phase)),
                    binormal, DeterministicMath.sin(phase));
            direction = next;
        }
        pipework.prism(new Frame(start, direction, rim), tubeRadius, 0,
                Mesh.dot(Mesh.sub(points[points.length - 1], start), direction), sides, material);
    }

    /** The original grid nozzle enters the outside of the fuel valve housing. */
    private static double combustorFuelValve(ProcessUnit u, double x, double y, double rc, double width,
            double deck, double fuelZ, double fuelDiameter) {
        double valveX = x + 1.10 * rc, valveHalf = .15 + .45 * fuelDiameter;
        u.box(new double[]{x + 1.01 * rc, y - valveHalf, fuelZ - valveHalf},
                new double[]{x + width / 2, y + valveHalf, fuelZ + valveHalf}, Material.MOTOR_PLAIN, true);
        u.box(new double[]{valveX - .07, deck, fuelZ - .08},
                new double[]{valveX + .07, y - valveHalf, fuelZ + .08}, Mesh.ALL_FACES & ~12, Material.STEELWORK, true);
        return valveX;
    }

    /** Painted steel rails carry two pairs of casing feet, clear of the combustor ring. */
    private static void turbineSkid(ProcessUnit u, double x, double y, double rc, double deck,
            double zg0, double zt0, double zt1, double zc1, double zi0) {
        double front = zt0 + .45 * (zt1 - zt0), rear = zc1 + .82 * (zi0 - zc1);
        double railHalf = .09 + .04 * rc;
        for (int side : new int[]{-1, 1}) {
            double rail = x + side * 1.10 * rc;
            double flange = .038, web = .44 * railHalf;
            u.box(new double[]{rail - railHalf, PLINTH, zg0}, new double[]{rail + railHalf, PLINTH + flange, zi0},
                    Mesh.ALL_FACES & ~(4 | 16 | 32), Material.STEELWORK, false);
            u.box(new double[]{rail - web, PLINTH + flange, zg0}, new double[]{rail + web, deck - flange, zi0},
                    3, Material.STEELWORK, false);
            u.box(new double[]{rail - railHalf, deck - flange, zg0}, new double[]{rail + railHalf, deck, zi0},
                    Mesh.ALL_FACES & ~(16 | 32), Material.STEELWORK, false);
            u.solids.add(Solid.box(new double[]{rail - railHalf, PLINTH, zg0},
                    new double[]{rail + railHalf, deck, zi0}));
            turbineMount(u, side, rail, railHalf, front, y - .50 * rc, x + side * .68 * rc, deck);
            turbineMount(u, side, rail, railHalf, rear, y - .38 * rc, x + side * .38 * rc, deck);
        }
    }

    /** A fabricated, tapered pedestal transfers the cast casing foot into the skid rail through a sole plate. */
    private static void turbineMount(ProcessUnit u, int side, double rail, double railHalf, double z,
            double seat, double shoe, double deck) {
        double depth = railHalf + .09, plate = .06, web = .6 * railHalf;
        double base = deck + plate, head = seat - plate, heel = rail + side * web;
        u.box(new double[]{rail - railHalf, deck, z - depth}, new double[]{rail + railHalf, base, z + depth},
                Mesh.ALL_FACES & ~4, Material.STEELWORK, true);
        for (int end : new int[]{-1, 1})
            u.mesh.nut(Frame.of(new double[]{rail, base, z + end * (depth - .022)}, 1, 1),
                    .017, 0, .012, 6, Material.BOLT);
        u.extrude(List.of(new double[]{rail - side * web, base}, new double[]{heel, base},
                        new double[]{heel, head}, new double[]{shoe, head}),
                z - depth + .04, z + depth - .04, Material.STEELWORK);
        u.box(new double[]{Math.min(shoe, rail - railHalf), head, z - depth},
                new double[]{Math.max(shoe, rail + railHalf), seat + plate, z + depth},
                Material.TURBINE_CASTING, true);

        // Retain the rail-side web and diagonal collision volumes under the new pedestal skin.
        u.solids.add(Solid.box(new double[]{rail - web, base, z - depth + .04},
                new double[]{rail + web, head, z + depth - .04}));
        double dx = shoe - rail, dy = seat - base, run = DeterministicMath.hypot(dx, dy);
        u.solids.add(Solid.block(new double[]{(rail + shoe) / 2, (base + seat) / 2, z},
                new double[]{dx / 2, dy / 2, 0}, new double[]{web * dy / run, -web * dx / run, 0},
                new double[]{0, 0, web}));
    }

    /** Compact compressor exteriors. Axial fractions run from the combustor shoulder towards the inlet. */
    private static double compactCompressor(Mesh mesh, String model, Frame casing, double rc, double outlet,
            double inlet, int sides, double splitThickness, double splitWidth, double atlasStart) {
        double span = inlet - outlet;
        var body = switch (model) {
            case "IND-1" -> new CasingRun(outlet, inlet, .64 * rc, .70 * rc);
            case "IND-5" -> new CasingRun(outlet, inlet, .58 * rc, .72 * rc);
            case "IND-15" -> new CasingRun(outlet, inlet, .62 * rc, .75 * rc);
            case "IND-30" -> new CasingRun(outlet, outlet + .75 * span, .58 * rc, .71 * rc);
            case "AE-35" -> new CasingRun(outlet, inlet, .50 * rc, .61 * rc);
            case "AE-50" -> new CasingRun(outlet, inlet, .51 * rc, .83 * rc);
            default -> null;
        };
        if (body == null) return 0;
        mesh.casingFrustum(casing, body.startRadius(), body.endRadius(), body.start(), body.end(), sides, atlasStart, inlet);
        switch (model) {
            case "IND-1" -> {
                compactCasingFlange(mesh, casing, body, sides, .63, .69, .76 * rc);
                compactCasingFlange(mesh, casing, body, sides, .89, 1, .85 * rc);
            }
            case "IND-5" -> {
                compactCasingFlange(mesh, casing, body, sides, .29, .35, .70 * rc);
                compactCasingFlange(mesh, casing, body, sides, .65, .71, .78 * rc);
                compactCasingFlange(mesh, casing, body, sides, .94, 1, .80 * rc);
                compactVaneDrive(mesh, casing, body, .78, Math.toRadians(39), rc);
            }
            case "IND-15" -> {
                compactSplit(mesh, casing, body, .12, .96, splitThickness, splitWidth);
                compactCasingFlange(mesh, casing, body, sides, .06, .15, .76 * rc);
                compactCasingFlange(mesh, casing, body, sides, .94, 1, .85 * rc);
                compactVaneDrive(mesh, casing, body, .78, Math.toRadians(57), rc);
            }
            case "IND-30" -> {
                compactSplit(mesh, casing, body, .08, 1, splitThickness, 1.2 * splitWidth);
                compactCasingFlange(mesh, casing, body, sides, .47, .57, .79 * rc);
                var frame = new CasingRun(body.end(), inlet, .82 * rc, .83 * rc);
                compactInletModule(mesh, casing, body, frame, sides, .29, .91 * rc, atlasStart, inlet);
                compactVaneDrive(mesh, casing, frame, .37, Math.toRadians(15), rc);
            }
            case "AE-35" -> {
                compactCasingFlange(mesh, casing, body, sides, .57, .63, .67 * rc);
                compactCasingFlange(mesh, casing, body, sides, .71, .77, .69 * rc);
                compactCasingFlange(mesh, casing, body, sides, .94, 1, .68 * rc);
                compactServiceTubes(mesh, casing, body, rc, sides);
            }
            case "AE-50" -> {
                // Keep the interstage flange close to the taper and the inlet flange at the plenum.
                compactCasingFlange(mesh, casing, body, sides, .59, .65, .76 * rc);
                compactCasingFlange(mesh, casing, body, sides, .9426, 1, .88 * rc);
                compactBleedValve(mesh, casing, body, rc);
            }
        }
        return body.startRadius();
    }

    private static void compactCasingFlange(Mesh mesh, Frame casing, CasingRun body, int sides,
            double from, double to, double radius) {
        double start = body.station(from), end = to == 1 ? body.end() : body.station(to);
        mesh.prism(casing, radius, start, end, sides, Material.TURBINE_CASTING);
        mesh.annulus(casing, body.radiusAt(start), radius, start, sides, -1, Material.TURBINE_CASTING);
        if (to < 1) mesh.annulus(casing, body.radiusAt(end), radius, end, sides, 1, Material.TURBINE_CASTING);
    }

    /** A separate upstream module with a full flange face where it meets the smaller casting. */
    private static void compactInletModule(Mesh mesh, Frame casing, CasingRun body, CasingRun module,
            int sides, double flangeEnd, double flangeRadius, double atlasStart, double atlasEnd) {
        double rimEnd = module.station(flangeEnd);
        mesh.casingFrustum(casing, module.radiusAt(rimEnd), module.endRadius(), rimEnd, module.end(),
                sides, atlasStart, atlasEnd);
        mesh.prism(casing, flangeRadius, module.start(), rimEnd, sides, Material.TURBINE_CASTING);
        mesh.annulus(casing, body.endRadius(), flangeRadius, module.start(), sides, -1, Material.TURBINE_CASTING);
        mesh.annulus(casing, module.radiusAt(rimEnd), flangeRadius, rimEnd, sides, 1, Material.TURBINE_CASTING);
    }

    private static void compactSplit(Mesh mesh, Frame casing, CasingRun body, double from, double to,
            double thickness, double width) {
        double x = casing.origin()[0], y = casing.origin()[1];
        double start = body.station(from), end = body.station(to);
        for (int side : new int[]{-1, 1})
            ProcessUnit.flangeLedge(mesh, x, side, start, body.radiusAt(start), end, body.radiusAt(end),
                    y - thickness / 2, y + thickness / 2, width, true, to < 1, Material.TURBINE_CASTING);
    }

    /** The exposed ledge end beyond a casing step's polygonal rim, one convex face on each side of the shaft height. */
    private static void splitLedgeStepCap(Mesh mesh, Frame casing, CasingRun run, int side, int casingSides,
            double halfThickness, double width) {
        double x = casing.origin()[0], y = casing.origin()[1], z = run.end(), radius = run.endRadius();
        // The rim has a vertex at shaft height. The two adjoining chords recede by tan(pi / sides) per unit height.
        double halfAngle = Math.PI / casingSides;
        double recess = halfThickness * DeterministicMath.sin(halfAngle) / DeterministicMath.cos(halfAngle);
        double atShaft = x + side * radius, atEdge = x + side * (radius - recess);
        double outer = x + side * (radius + width);
        for (int vertical : new int[]{-1, 1}) {
            double edgeY = y + vertical * halfThickness;
            mesh.flat(List.of(new double[]{atShaft, y, z}, new double[]{outer, y, z},
                    new double[]{outer, edgeY, z}, new double[]{atEdge, edgeY, z}),
                    new double[]{0, 0, 1}, Material.TURBINE_CASTING);
        }
    }

    /** An axial actuator on a casing saddle pulls a short arm on a radial vane shaft. */
    private static void compactVaneDrive(Mesh mesh, Frame casing, CasingRun body,
            double station, double angle, double rc) {
        double z = body.station(station), pivotZ = Math.min(body.end() - .10 * rc, z + .34 * rc);
        double pivotRadius = body.radiusAt(pivotZ);
        var radial = Mesh.unit(Mesh.sub(casing.at(angle, 1, 0), casing.origin()));
        var actuator = new Frame(casing.at(angle, pivotRadius + .16 * rc, z), casing.axis(), radial);
        var pivot = new Frame(casing.along(pivotZ), radial, casing.axis());
        int sides = mesh.detail() == RenderDetail.LOW ? 6 : 8;
        mesh.bar(casing.at(angle, body.radiusAt(z) - .07 * rc, z), actuator.origin(),
                .14 * rc, casing.axis(), Mesh.NO_ENDS, Material.TURBINE_CASTING);
        mesh.cylinder(actuator, .083 * rc, -.13 * rc, .115 * rc, sides, Material.ACTUATOR);
        mesh.cylinder(actuator, .034 * rc, .115 * rc, pivotZ - z, 6, Material.SHAFT);
        mesh.cylinder(pivot, .071 * rc, pivotRadius - .065 * rc, pivotRadius + .105 * rc, sides, Material.INSTRUMENT_STEEL);
        mesh.bar(pivot.along(pivotRadius + .078 * rc), actuator.along(pivotZ - z),
                .070 * rc, casing.axis(), Material.INSTRUMENT_STEEL);
    }

    private static void compactServiceTubes(Mesh mesh, Frame casing, CasingRun body, double rc, int casingSides) {
        double from = body.station(.15), to = body.station(.53), standOff = body.radiusAt(to) + .13 * rc;
        double station = (from + to) / 2, tubeRadius = .021 * rc;
        // The casing tapers under the foot. Seat its whole width into the narrower end.
        double footHalf = TubeSupport.footHalfLength(tubeRadius);
        double shell = Math.min(body.radiusAt(station - footHalf), body.radiusAt(station + footHalf));
        double seat = TubeSupport.seatingRadius(mesh, shell, casingSides) - .004 * rc;
        int sides = mesh.detail() == RenderDetail.LOW ? 4 : 6;
        for (double angle : new double[]{Math.toRadians(40), Math.toRadians(55)}) {
            bentTube(mesh.pipework(), tubeRadius, sides, .09 * rc, Material.STAINLESS_LINE,
                    casing.at(angle, body.radiusAt(from) - .055 * rc, from), casing.at(angle, standOff, from),
                    casing.at(angle, standOff, to), casing.at(angle, body.radiusAt(to) - .055 * rc, to));
            var radial = Mesh.sub(casing.at(angle, 1, station), casing.along(station));
            var tube = new Frame(casing.at(angle, standOff, station), casing.axis(), Mesh.cross(radial, casing.axis()));
            TubeSupport.draw(mesh, tube, tubeRadius, sides, radial, standOff - seat);
        }
    }

    private static void compactBleedValve(Mesh mesh, Frame casing, CasingRun body, double rc) {
        // The bleed remains at the original station, .84 of the old .59-span high-pressure case.
        double z = body.station(.4956), radius = body.radiusAt(z), angle = Math.toRadians(68);
        var radial = Mesh.unit(Mesh.sub(casing.at(angle, 1, 0), casing.origin()));
        var neck = new Frame(casing.along(z), radial, casing.axis());
        var cap = new Frame(neck.along(radius + .13 * rc), casing.axis(), radial);
        int sides = mesh.detail() == RenderDetail.LOW ? 6 : 8;
        mesh.cylinder(neck, .094 * rc, radius - .065 * rc, radius + .10 * rc, sides, Material.INSTRUMENT_STEEL);
        mesh.cylinder(cap, .106 * rc, -.10 * rc, .09 * rc, sides, Material.FLANGE);
        mesh.cylinder(cap, .073 * rc, .09 * rc, .15 * rc, sides, Material.ACTUATOR);
    }

    /** Compact hot-end service fittings and skid-mounted instrument junction. */
    private static void compactTurbineDetails(ProcessUnit u, String model, Frame casing, CasingRun turbine,
            double rc, double deck) {
        boolean aero = model.startsWith("AE-");
        boolean small = model.equals("IND-1") || model.equals("IND-5");
        int sides = u.mesh.detail() == RenderDetail.LOW ? 6 : 8;
        double coverZ = turbine.station(aero ? .30 : .48);
        double angle = Math.toRadians(aero ? 56 : 47);
        var radial = Mesh.sub(casing.at(angle, 1, coverZ), casing.along(coverZ));
        var cover = new Frame(casing.along(coverZ), radial, casing.axis());
        double wall = turbine.radiusAt(coverZ), bossRadius = (aero ? .13 : .17) * rc;
        double coverFace = wall + .075 * rc;
        u.mesh.prism(cover, bossRadius, wall - .115 * rc, wall + .040 * rc, sides, Material.TURBINE_CASTING);
        u.mesh.prism(cover, 1.08 * bossRadius, wall + .040 * rc, coverFace, sides, Material.INSTRUMENT_STEEL);
        u.mesh.annulus(cover, bossRadius, 1.08 * bossRadius, wall + .040 * rc, sides, -1, Material.INSTRUMENT_STEEL);
        u.mesh.disc(cover, 1.08 * bossRadius, coverFace, sides, 1, Material.INSTRUMENT_STEEL);

        double x = casing.origin()[0], y = casing.origin()[1];
        double boxX = x + 1.10 * rc, boxZ = turbine.station(.90);
        double halfWidth = (aero ? .10 : .14) * rc, halfDepth = (small ? .13 : .16) * rc;
        double bottom = deck + .075 * rc, top = bottom + (aero ? .24 : .29) * rc;
        u.mesh.box(new double[]{boxX - .065 * rc, deck, boxZ - .085 * rc},
                new double[]{boxX + .065 * rc, bottom, boxZ + .085 * rc}, Mesh.ALL_FACES & ~12, Material.STEELWORK);
        u.mesh.box(new double[]{boxX - halfWidth, bottom, boxZ - halfDepth},
                new double[]{boxX + halfWidth, top, boxZ + halfDepth}, Mesh.ALL_FACES & ~2, Material.SERVICE_CASE);
        u.mesh.boxWithCover(new double[]{boxX + halfWidth, bottom - .012 * rc, boxZ - halfDepth - .012 * rc},
                new double[]{boxX + halfWidth + .028 * rc, top + .012 * rc, boxZ + halfDepth + .012 * rc},
                Mesh.ALL_FACES, 1, Material.INSTRUMENT_JUNCTION_COVER);

        double raceway = boxX + .065 * rc;
        compactInstrumentTap(u, turbine, x, y, rc, .22, .38, raceway, top, boxZ - .067 * rc, aero);
        if (!small)
            compactInstrumentTap(u, turbine, x, y, rc, .61, .55, raceway, top, boxZ + .067 * rc, aero);
        if (!small || model.equals("IND-5"))
            compactLiftEyes(u.mesh, turbine, x, y, rc, sides);
    }

    private static void turbineInspectionCovers(Mesh mesh, Frame casing, CasingRun turbine, double rc) {
        double station = turbine.station(.53), radius = turbine.radiusAt(station);
        double coverRadius = .105 * rc, seat = radius + .046 * rc, face = seat + .022 * rc;
        int sides = mesh.detail() == RenderDetail.LOW ? 8 : 12;
        for (double angle : new double[]{.52, Math.PI - .52}) {
            var radial = Mesh.sub(casing.at(angle, 1, station), casing.along(station));
            var cover = new Frame(casing.along(station), radial, casing.axis());
            mesh.prism(cover, coverRadius, radius - .065 * rc, seat, sides, Material.TURBINE_CASTING);
            mesh.prism(cover, 1.08 * coverRadius, seat, face, sides, Material.INSTRUMENT_STEEL);
            mesh.annulus(cover, coverRadius, 1.08 * coverRadius, seat, sides, -1, Material.INSTRUMENT_STEEL);
            mesh.disc(cover, 1.08 * coverRadius, face, sides, 1, Material.TURBINE_END_COVER);
        }
    }

    /** A casing pickup and right-angle conduit ending at a gland in the junction cover. */
    private static void compactInstrumentTap(ProcessUnit u, CasingRun turbine, double x, double y, double rc,
            double station, double height, double raceway, double boxTop, double glandZ, boolean aero) {
        double z = turbine.station(station), h = height * rc, radius = turbine.radiusAt(z), tapY = y + h;
        double shell = x + Math.sqrt(radius * radius - h * h);
        var tap = Frame.of(new double[]{shell, tapY, z}, 0, 1);
        double fitting = (aero ? .061 : .077) * rc, tube = (aero ? .025 : .032) * rc;
        // Bury each socket opening inside even the four-sided Low-detail tube.
        double bore = .70 * tube;
        int sides = u.mesh.detail() == RenderDetail.LOW ? 4 : 6;
        u.mesh.prism(tap, fitting, -.14 * rc, .060 * rc, 6, Material.INSTRUMENT_STEEL);
        u.mesh.annulus(tap, .70 * fitting, fitting, .060 * rc, 6, 1, Material.INSTRUMENT_STEEL);
        u.mesh.prism(tap, .70 * fitting, .060 * rc, .113 * rc, 6, Material.INSTRUMENT_STEEL);
        u.mesh.annulus(tap, bore, .70 * fitting, .113 * rc, 6, 1, Material.INSTRUMENT_STEEL);
        var gland = Frame.of(new double[]{raceway, boxTop, glandZ}, 1, 1);
        u.mesh.prism(gland, 1.5 * tube, 0, .037 * rc, 6, Material.INSTRUMENT_STEEL);
        u.mesh.annulus(gland, bore, 1.5 * tube, .037 * rc, 6, 1, Material.INSTRUMENT_STEEL);
        bentTube(u.mesh.pipework(), tube, sides, .15, aero ? Material.STAINLESS_LINE : Material.INSTRUMENT_CONDUIT,
                tap.along(.11 * rc), new double[]{raceway, tapY, z},
                new double[]{raceway, tapY, glandZ}, gland.along(.035 * rc));
    }

    /** Pair of short casing lugs, with through holes and pads sunk into the curvature. */
    private static void compactLiftEyes(Mesh mesh, CasingRun turbine, double x, double y, double rc, int sides) {
        double z = turbine.station(.80), offset = .32 * rc, radius = turbine.radiusAt(z);
        double seat = y + Math.sqrt(radius * radius - offset * offset);
        for (double flank : new double[]{x - offset, x + offset}) {
            mesh.box(new double[]{flank - .063 * rc, seat - .12 * rc, z - .12 * rc},
                    new double[]{flank + .063 * rc, seat + .022 * rc, z + .12 * rc},
                    Mesh.ALL_FACES & ~4, Material.TURBINE_CASTING);
            var eye = Frame.of(new double[]{flank, seat + .086 * rc, z}, 0, 1);
            mesh.ring(eye, .050 * rc, .101 * rc, -.028 * rc, .028 * rc, sides, 3, Material.INSTRUMENT_STEEL);
        }
    }

    /** The compressor inlet guide vanes share a unison ring, driven tangentially by a hydraulic cylinder. */
    private static void guideVaneDrive(ProcessUnit u, Frame casing, int sides, double radius, double inlet, double plenum) {
        double x = casing.origin()[0], y = casing.origin()[1], ring = inlet + .32 * (plenum - inlet);
        double cylinderX = x + radius + .30, clevisY = y + .24 * radius, saddleY = y + .69 * radius;
        var vertical = Frame.of(new double[]{cylinderX, 0, ring}, 1, 1);
        u.mesh.hoop(casing, radius - .01, radius + .105, ring - .045, ring + .045, sides, Material.INSTRUMENT_STEEL);
        u.mesh.box(new double[]{x + .68 * radius, saddleY - .08, ring - .23},
                new double[]{cylinderX + .12, saddleY + .08, ring - .075}, Mesh.ALL_FACES, Material.STEELWORK);
        u.mesh.box(new double[]{cylinderX - .14, saddleY - .12, ring - .095},
                new double[]{cylinderX + .14, saddleY + .12, ring + .11}, Mesh.ALL_FACES, Material.STEELWORK);
        u.mesh.cylinder(vertical, .13, y + .43 * radius, y + .88 * radius, 8, Material.ACTUATOR);
        u.mesh.cylinder(vertical, .055, clevisY, y + .44 * radius, 6, Material.SHAFT);
        // The piston rod pulls this lug on the ring. The clevis pin is parallel to the turbine shaft.
        u.mesh.box(new double[]{x + radius + .025, clevisY - .059, ring - .060},
                new double[]{cylinderX + .08, clevisY + .059, ring + .060}, Mesh.ALL_FACES, Material.INSTRUMENT_STEEL);
        u.mesh.cylinder(Frame.of(new double[]{cylinderX, clevisY, ring}, 2, 1),
                .075, -.085, .085, 6, Material.SHAFT);
        if (u.mesh.detail() == RenderDetail.LOW) return;

        // Exposed vane spindle ends and crank links ahead of the unison ring.
        for (double angle : new double[]{Math.toRadians(42), Math.toRadians(76)}) {
            double cos = DeterministicMath.cos(angle), sin = DeterministicMath.sin(angle);
            double[] radial = {cos, sin, 0};
            var spindle = new Frame(casing.along(ring - .17), radial, new double[]{0, 0, 1});
            u.mesh.cylinder(spindle, .085, radius - .04, radius + .08, 6, Material.MOTOR_PLAIN);
            u.mesh.bar(spindle.along(radius + .065), casing.at(angle - .075, radius + .083, ring - .01),
                    .065, radial, Material.INSTRUMENT_STEEL);
        }
    }

    /** Three variable stator rows immediately behind the inlet collar, driven together by a tangential cylinder. */
    private static void compressorStatorDrive(ProcessUnit u, Frame casing, CasingRun compressor, double splitLedge) {
        boolean low = u.mesh.detail() == RenderDetail.LOW;
        double span = compressor.end() - compressor.start();
        double first = compressor.end() - .10 * span, pitch = .095 * span, last = first - 2 * pitch;
        double angle = Math.toRadians(52), linkRadius = compressor.radiusAt(first) + .27;
        double driveZ = last - .23;
        double[] radial = Mesh.unit(Mesh.sub(casing.at(angle, 1, 0), casing.origin()));
        double[] tangent = Mesh.cross(casing.axis(), radial);
        double[] drive = casing.at(angle, linkRadius, driveZ);
        u.mesh.bar(drive, casing.at(angle, linkRadius, first + .08), .095, radial, Material.INSTRUMENT_STEEL);

        int arcSections = low ? 8 : 12;
        int cranks = low ? 2 : 5, spindleSides = low ? 4 : 6;
        double crankSetback = Math.toRadians(low ? 40 : 30);
        for (int row = 0; row < 3; row++) {
            double z = first - row * pitch, radius = compressor.radiusAt(z);
            double halfWidth = .045;
            double maxCaseRadius = Math.max(compressor.radiusAt(z - halfWidth), compressor.radiusAt(z + halfWidth));
            statorRing(u.mesh, casing, z, halfWidth, radius, maxCaseRadius + splitLedge, arcSections);
            u.mesh.bar(casing.at(angle, radius + .085, z), casing.at(angle, linkRadius, z),
                    .082, casing.axis(), Mesh.NO_ENDS, Material.INSTRUMENT_STEEL);
            var pin = new Frame(casing.at(angle, linkRadius, z), radial, casing.axis());
            u.mesh.annulus(pin, 0, .044, .049, 6, 1, Material.SHAFT);

            double spindleZ = z + .139, spindleRadius = compressor.radiusAt(spindleZ);
            for (int half = 0; half < 2; half++)
                for (int i = 0; i < cranks; i++) {
                    double phi = half * Math.PI + crankSetback + (Math.PI - 2 * crankSetback) * i / (cranks - 1);
                    double[] out = Mesh.unit(Mesh.sub(casing.at(phi, 1, 0), casing.origin()));
                    var spindle = new Frame(casing.along(spindleZ), out, casing.axis());
                    u.mesh.prism(spindle, .065, spindleRadius - .045, spindleRadius + .15, spindleSides, Material.INSTRUMENT_STEEL);
                    u.mesh.annulus(spindle, 0, .065, spindleRadius + .15, spindleSides, 1, Material.SHAFT);
                    u.mesh.bar(spindle.along(spindleRadius + .114), casing.at(phi + .085, radius + .060, z),
                            .064, out, Mesh.NO_ENDS, Material.INSTRUMENT_STEEL);
                }
        }

        var cylinder = new Frame(drive, tangent, casing.axis());
        u.mesh.cylinder(cylinder, .107, -.70, -.28, low ? 6 : 8, Material.ACTUATOR);
        u.mesh.cylinder(cylinder, .047, -.29, .025, 6, Material.SHAFT);
        u.mesh.cylinder(Frame.of(drive, 2, 1), .073, -.059, .059, 6, Material.INSTRUMENT_STEEL);
        double[] barrelTail = cylinder.along(-.64);
        double[] centre = casing.along(driveZ);
        double[] support = Mesh.unit(Mesh.sub(barrelTail, centre));
        u.mesh.bar(plus(centre, support, compressor.radiusAt(driveZ) - .045), barrelTail,
                .16, casing.axis(), Mesh.NO_ENDS, Material.STEELWORK);
    }

    private record StatorRingEdge(double[] inner, double[] outer, boolean bridge) {}

    /** Each ring follows the casing except for two raised bridges across the horizontal joint and its studs. */
    private static void statorRing(Mesh mesh, Frame casing, double z, double halfWidth, double radius,
            double splitOuter, int arcSections) {
        double bridgeAngle = Math.PI / 12, transition = Math.PI / 8, base = z - halfWidth;
        double bridgeInner = (splitOuter + .025) / DeterministicMath.cos(bridgeAngle);
        var points = new ArrayList<StatorRingEdge>();
        for (int half = 0; half < 2; half++) {
            double phi = half * Math.PI;
            for (double angle : new double[]{phi - bridgeAngle, phi + bridgeAngle})
                points.add(new StatorRingEdge(casing.at(angle, bridgeInner, base), casing.at(angle, bridgeInner + .08, base), true));
            for (int i = 0; i <= arcSections; i++) {
                double angle = phi + transition + (Math.PI - 2 * transition) * i / arcSections;
                points.add(new StatorRingEdge(casing.at(angle, radius - .025, base), casing.at(angle, radius + .11, base), false));
            }
        }
        double[] width = times(casing.axis(), 2 * halfWidth), centre = casing.along(base);
        for (int i = 0; i < points.size(); i++) {
            var a = points.get(i);
            var b = points.get((i + 1) % points.size());
            double[] outward = Mesh.sub(Mesh.plus(a.outer(), b.outer()), times(centre, 2));
            var aInner = Mesh.plus(a.inner(), width);
            var aOuter = Mesh.plus(a.outer(), width);
            var bInner = Mesh.plus(b.inner(), width);
            var bOuter = Mesh.plus(b.outer(), width);
            Material metal = Material.CARBON_STEEL_LINE;
            mesh.flat(List.of(a.inner(), b.inner(), b.outer(), a.outer()), times(casing.axis(), -1), metal);
            mesh.flat(List.of(aInner, bInner, bOuter, aOuter), casing.axis(), metal);
            mesh.flat(List.of(a.outer(), b.outer(), bOuter, aOuter), outward, metal);
            if (a.bridge() || b.bridge())
                mesh.flat(List.of(a.inner(), b.inner(), bInner, aInner), times(outward, -1), metal);
        }
    }

    /** Two filter bowls on a skid-mounted service module, with oil supply and return for both bearing frames. */
    private static void turbineOilService(ProcessUnit u, double x, double y, double rc, double deck, double zc1,
            CasingRun turbine, CasingRun compressor) {
        double zt0 = turbine.start(), zt1 = turbine.end(), zi0 = compressor.end();
        double rail = x + 1.10 * rc, railHalf = .09 + .04 * rc, pack = zt0 - .15;
        double filterSeat = deck + .51, filterHead = filterSeat + .44;
        u.mesh.box(new double[]{rail - .42, deck - .015, pack - .77},
                new double[]{rail + .42, deck + .075, pack + .77}, Mesh.ALL_FACES, Material.STEELWORK);
        u.mesh.box(new double[]{rail - .32, deck + .075, pack - .70},
                new double[]{rail + .39, filterSeat, pack + .70}, Mesh.ALL_FACES & ~4, Material.TURBINE_CASTING);
        for (double z : new double[]{pack - .42, pack + .42}) {
            var bowl = Frame.of(new double[]{rail + .06, 0, z}, 1, 1);
            u.mesh.cylinder(bowl, .185, filterSeat, filterHead, 8, Material.MOTOR_PLAIN);
            u.mesh.cylinder(bowl, .216, filterHead, filterHead + .085, 8, Material.INSTRUMENT_STEEL);
        }
        u.mesh.box(new double[]{rail + .02, filterSeat + .19, pack - .46},
                new double[]{rail + .20, filterSeat + .37, pack + .46}, Mesh.ALL_FACES, Material.INSTRUMENT_STEEL);
        // Changeover lever on the bridge between the two filter bowls.
        var selector = Frame.of(new double[]{rail + .19, filterSeat + .28, pack}, 0, 1);
        u.mesh.cylinder(selector, .105, 0, .075, 8, Material.INSTRUMENT_STEEL);
        u.mesh.bar(selector.along(.07), new double[]{rail + .37, filterSeat + .51, pack + .105},
                .063, new double[]{0, 0, 1}, Material.ACTUATOR);

        double hot = zt0 + .45 * (zt1 - zt0), cold = zc1 + .82 * (zi0 - zc1);
        // The runs are clipped to the outboard side of the rail, leaving the foot and fuel-valve supports clear.
        for (double z : new double[]{zt1 - .25, zc1 - .12, cold - .85}) {
            u.mesh.box(new double[]{rail + railHalf - .045, deck - .03, z - .065},
                    new double[]{rail + railHalf + .24, deck + .39, z + .065}, Mesh.ALL_FACES, Material.STEELWORK);
        }
        bearingOilRun(u, x, y, rc, deck, rail + railHalf + .075, pack + .70,
                hot + .34, cold - .27, turbine, compressor, true);
        bearingOilRun(u, x, y, rc, deck, rail + railHalf + .18, pack + .70,
                hot + .65, cold - .53, turbine, compressor, false);
    }

    /** A through run to the compressor bearing gallery, with a branch to the turbine bearing gallery. */
    private static void bearingOilRun(ProcessUnit u, double x, double y, double rc, double deck, double lineX,
            double oilPackEnd, double hot, double cold, CasingRun turbine, CasingRun compressor, boolean feed) {
        double pipeY = deck + (feed ? .36 : .22), pipeRadius = feed ? .039 : .055;
        double hotY = y - (feed ? .43 : .55) * rc, coldY = y - (feed ? .28 : .40) * rc;
        double hotRadius = turbine.radiusAt(hot), coldRadius = compressor.radiusAt(cold);
        double turbineSeat = x + Math.sqrt(hotRadius * hotRadius - (y - hotY) * (y - hotY)) - .06;
        double compressorSeat = x + Math.sqrt(coldRadius * coldRadius - (y - coldY) * (y - coldY)) - .06;
        int sides = u.mesh.detail() == RenderDetail.LOW ? 4 : 6;
        Material pipe = feed ? Material.STAINLESS_LINE : Material.CARBON_STEEL_LINE;
        u.pipe(pipeRadius, sides, pipe, false, new double[]{lineX, pipeY, oilPackEnd},
                new double[]{lineX, pipeY, cold}, new double[]{lineX, coldY, cold},
                new double[]{compressorSeat + .16, coldY, cold});
        u.pipe(pipeRadius, sides, pipe, false, new double[]{lineX, pipeY, hot},
                new double[]{lineX, hotY, hot}, new double[]{turbineSeat + .16, hotY, hot});
        u.mesh.cylinder(Frame.of(new double[]{turbineSeat, hotY, hot}, 0, 1), .08 + pipeRadius,
                0, .19, 8, Material.INSTRUMENT_STEEL);
        u.mesh.cylinder(Frame.of(new double[]{compressorSeat, coldY, cold}, 0, 1), .08 + pipeRadius,
                0, .19, 8, Material.INSTRUMENT_STEEL);
    }

    /** Two compressor instrument pickups with protected cable runs back to a local junction enclosure. */
    private static void turbineInstrumentation(ProcessUnit u, double x, double y, double rc, CasingRun compressor) {
        double zc1 = compressor.start(), zi0 = compressor.end();
        double span = zi0 - zc1, boxZ = zc1 + .28 * span, boxY = y - .47 * rc, boxX = x + .85 * rc;
        double boxTop = boxY + .29, racewayX = boxX + .035;
        double supportBottom = boxY - .16, supportRadius = compressor.radiusAt(boxZ - .17);
        double supportDrop = y - supportBottom;
        double supportRoot = x + Math.sqrt(supportRadius * supportRadius - supportDrop * supportDrop) - .04;
        u.mesh.box(new double[]{supportRoot, supportBottom, boxZ - .17},
                new double[]{boxX - .14, boxY + .16, boxZ + .17}, Mesh.ALL_FACES, Material.STEELWORK);
        u.mesh.box(new double[]{boxX - .16, boxY - .29, boxZ - .29},
                new double[]{boxX + .17, boxTop, boxZ + .29}, Mesh.ALL_FACES & ~2, Material.SERVICE_CASE);
        u.mesh.boxWithCover(new double[]{boxX + .17, boxY - .31, boxZ - .31},
                new double[]{boxX + .21, boxTop + .02, boxZ + .31}, Mesh.ALL_FACES, 1,
                Material.INSTRUMENT_JUNCTION_COVER);
        int sides = u.mesh.detail() == RenderDetail.LOW ? 4 : 6;
        for (int side : new int[]{-1, 1}) {
            double position = side < 0 ? .10 : .58, z = zc1 + position * span;
            double radial = compressor.radiusAt(z), height = .27 * rc;
            double wall = x + Math.sqrt(radial * radial - height * height) - .065, tapY = y + height;
            double glandZ = boxZ + side * .15;
            u.mesh.cylinder(Frame.of(new double[]{wall, tapY, z}, 0, 1),
                    .092, 0, .19, 8, Material.INSTRUMENT_STEEL);
            u.mesh.cylinder(Frame.of(new double[]{wall + .18, tapY, z}, 0, 1),
                    .068, 0, .12, 6, Material.INSTRUMENT_STEEL);
            bentTube(u.mesh.pipework(), .032, sides, .15, Material.INSTRUMENT_CONDUIT,
                    new double[]{wall + .29, tapY, z}, new double[]{racewayX, tapY, z},
                    new double[]{racewayX, y + .17 * rc, z}, new double[]{racewayX, y + .17 * rc, glandZ},
                    new double[]{racewayX, boxTop, glandZ});
            u.mesh.cylinder(Frame.of(new double[]{racewayX, boxTop, glandZ}, 1, 1),
                    .067, 0, .075, 6, Material.INSTRUMENT_STEEL);
        }
    }

    /** Lifting eyes on the upper turbine casing half, with open bores for shackles. */
    private static void turbineLiftEyes(ProcessUnit u, double x, double y, double rc, CasingRun turbine) {
        double start = turbine.start(), end = turbine.end(), offset = .41 * rc;
        for (double station : new double[]{start + .22 * (end - start), start + .76 * (end - start)}) {
            double radius = turbine.radiusAt(station), seat = y + Math.sqrt(radius * radius - offset * offset);
            for (double flank : new double[]{x - offset, x + offset}) {
                u.mesh.box(new double[]{flank - .12, seat - .08, station - .22},
                        new double[]{flank + .12, seat + .085, station + .22}, Mesh.ALL_FACES & ~4, Material.TURBINE_CASTING);
                u.mesh.ring(Frame.of(new double[]{flank, seat + .20, station}, 0, 1),
                        .105, .195, -.054, .054, 8, 3, Material.INSTRUMENT_STEEL);
            }
        }
    }

    /** The filter house admits air at the shaft end. Its clean side feeds the plenum through a descending duct. */
    private static void turbineIntake(ProcessUnit u, TurbineDimensions dimensions, double x, double deck,
                                      double casingRadius, double skidStart, double plenumStart, double end) {
        double width = dimensions.width(), height = dimensions.height(), left = x - .55 * width, right = x + .55 * width;
        double back = end - .45 * dimensions.length(), projection = Math.min(.66, .24 + .065 * width);
        double face = end - projection, screen = face - .08, rail = .07 + .012 * width;
        double plenumTop = dimensions.shaftY() + 1.1 * casingRadius;
        double floor = plenumTop + Math.max(2, .5 * height), roof = floor + .7 * height;
        u.box(new double[]{x - .5 * width, deck, plenumStart}, new double[]{x + .5 * width, plenumTop, end}, Material.FAN_HOUSING, true);

        double plenumLength = end - plenumStart, ductLeft = x - .30 * width, ductRight = x + .30 * width;
        double throat = plenumStart + .10 * plenumLength, ductEnd = end - .14 * plenumLength;
        double upperThroat = back + .16 * (face - back), upperEnd = screen - .12;
        double elbow = (plenumTop + floor) / 2;
        u.box(new double[]{ductLeft, plenumTop, throat}, new double[]{ductRight, elbow, ductEnd},
                Mesh.ALL_FACES & ~12, Material.TOWER_PANEL, true);
        loft(u, new double[][]{{ductLeft, elbow, throat}, {ductRight, elbow, throat}, {ductRight, elbow, ductEnd}, {ductLeft, elbow, ductEnd}},
                new double[][]{{ductLeft, floor, upperThroat}, {ductRight, floor, upperThroat}, {ductRight, floor, upperEnd},
                        {ductLeft, floor, upperEnd}}, new double[]{x, (elbow + floor) / 2, (throat + ductEnd + upperThroat + upperEnd) / 4},
                Material.TOWER_PANEL);
        u.solids.add(Solid.box(new double[]{ductLeft, elbow, throat}, new double[]{ductRight, floor, upperEnd}));
        double band = .14 + .04 * width;
        u.box(new double[]{ductLeft - .045, elbow - band - .05, throat - .045},
                new double[]{ductRight + .045, elbow - .05, ductEnd + .045}, Material.MOTOR_PLAIN, false);

        // The bank's recessed filter screen sits behind the weather face, away from the clean-air outlet.
        u.box(new double[]{left, floor, back}, new double[]{right, roof, face}, Mesh.ALL_FACES & ~32, Material.TOWER_PANEL, false);
        u.solids.add(Solid.box(new double[]{left, floor, back}, new double[]{right, roof, end}));
        u.box(new double[]{left, floor, screen}, new double[]{right, roof, screen}, 32, Material.MOTOR_LOUVRE, false);
        intakeLouvers(u, left + rail, right - rail, floor, roof, face, projection, rail);

        double post = .12 + .02 * width, backPost = back + post, facePost = face - post;
        for (double edge : new double[]{left, right - post}) {
            double postX = edge + post / 2;
            u.box(new double[]{edge, floor - rail, back}, new double[]{edge + post, floor, face}, Material.STEELWORK, true);
            for (double z : new double[]{backPost, facePost}) {
                double foundation = z < skidStart ? PLINTH : deck;
                double footTop = foundation + Math.min(.08, post / 3), stem = .41 * post;
                u.box(new double[]{edge, foundation, z - post / 2}, new double[]{edge + post, footTop, z + post / 2},
                        Mesh.ALL_FACES & ~4, Material.STEELWORK, false);
                u.box(new double[]{edge, footTop, z - stem}, new double[]{edge + post, floor - rail, z + stem},
                        Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
                u.solids.add(Solid.box(new double[]{edge, PLINTH, z - post / 2},
                        new double[]{edge + post, floor - rail, z + post / 2}));
            }
            // Keep the shaft alley clear by bracing along the two outer sides.
            u.bar(new double[]{postX, floor - rail - .08, backPost}, new double[]{postX, deck + .12, facePost},
                    .55 * post, new double[]{1, 0, 0}, Mesh.NO_ENDS, Material.STEELWORK, true);
        }
    }

    /** Two banks of outward-projecting weather blades, with the same silhouette at low detail. */
    private static void intakeLouvers(ProcessUnit u, double left, double right, double floor, double roof,
                                     double face, double projection, double rail) {
        double mid = (floor + roof) / 2, bankHeight = (roof - floor - 3 * rail) / 2;
        int maxRows = u.mesh.detail() == RenderDetail.LOW ? 4 : 6;
        int rows = Math.clamp((int) Math.round(bankHeight / .38), 3, maxRows);
        double pitch = bankHeight / rows, drop = .60 * pitch, run = projection - .025;
        double thickness = (.012 + .02 * pitch) / DeterministicMath.hypot(run, drop);
        double x = (left + right) / 2;
        double[] span = {(right - left) / 2, 0, 0}, normal = {0, run * thickness, drop * thickness};
        double[] slope = {0, -.5 * drop, .5 * run};
        for (double base : new double[]{floor + rail, mid + rail / 2}) {
            for (int i = 0; i < rows; i++) {
                double y = base + (i + .92) * pitch;
                u.mesh.block(new double[]{x, y - .5 * drop, face + .5 * run}, span, normal, slope,
                        Mesh.ALL_FACES & ~16, Material.MOTOR_PLAIN);
            }
        }
        double rim = face + rail;
        for (double y : new double[]{floor, mid - rail / 2, roof - rail})
            u.box(new double[]{left, y, face}, new double[]{right, y + rail, rim}, Mesh.ALL_FACES & ~16, Material.STEELWORK, false);
        for (double x0 : new double[]{left - rail, right})
            u.box(new double[]{x0, floor, face}, new double[]{x0 + rail, roof, rim}, Mesh.ALL_FACES & ~16, Material.STEELWORK, false);
        u.box(new double[]{x - .27 * rail, floor + rail, face}, new double[]{x + .27 * rail, roof - rail, face + .72 * run},
                Mesh.ALL_FACES & ~16, Material.STEELWORK, false);
    }

    /** An exposed frame with its intake, integral exhaust, and rear shaft connection. */
    private static void buildTurbine(ProcessUnit u) {
        u.mesh.unpaintedSteelwork();
        var m = model(u.shape);
        var dimensions = TurbineDimensions.of(m);
        boolean largeFrame = m.power() >= 130e6;
        double s = dimensions.scale(), length = dimensions.length(), width = dimensions.width();
        double deck = PLINTH + .2, rc = .38 * width, ys = dimensions.shaftY(), fuelDiameter = fuelNozzle(m);
        double stackRadius = Math.max(.2, new PrimeMover(m).stackDiameter() / 2);
        double half = Math.max(.55 * width, stackRadius + .3) + .15, ax = ProcessUnit.centre(half + .12);
        double stackHalf = stackRadius + .25;
        double stackCentre = Math.ceil(stackHalf + .2 - .5) + .5;
        // The exhaust is drawn forward from the duct's neck, a block line less 0.75 m past the stack's clearance. The body starts
        // a fixed sleeve behind the neck (owner, 2026-11-28: snap to the grid), so its fuel nozzle and coupling face keep their
        // blocks when a new rating moves the stack by a few centimetres.
        double ductZ = Math.floor(stackCentre + stackHalf + Math.max(.4, .2 * stackRadius)) - .75;
        double zg0 = ductZ + TURBINE_SLEEVE;
        var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
        // A multiple of eight gives the transition a vertex at each rectangular corner.
        int casingSides = u.mesh.detail().sides(8 * ((ProcessUnit.sides(2 * rc) + 7) / 8));
        double exhaustRadius = 1.15 * rc, diffuserHalf = exhaustRadius + .035;
        buildTurbineExhaust(u, dimensions, ax, ductZ, diffuserHalf, coil(u.shape));
        exhaustOutlet(u, along, casingSides, exhaustRadius, zg0, diffuserHalf, ductZ);

        double zg1 = zg0 + length;
        double zi0 = zg1 - .2 * length;
        double plenumStart = largeFrame ? zi0 + .30 * (zg1 - zi0) : zi0;
        double zt0 = zg0 + .22 * length, zt1 = zg0 + .38 * length, zc1 = zg0 + .52 * length;
        // Feed the header from the compressor side, beyond the combustor casing.
        double fuelZ = Math.floor((zc1 + .2 * rc + zi0) / 2) + .5;
        double turbineOutlet = (largeFrame ? 1.10 : 1) * rc, turbineInlet = (largeFrame ? 1.08 : 1) * rc;
        double combustorRadius = (largeFrame ? 1.08 : .90) * rc;
        double compressorOutlet = (largeFrame ? .62 : .75) * rc, compressorInlet = (largeFrame ? .75 : .62) * rc;
        double shoulderEnd = largeFrame ? zc1 + .62 * rc : zc1, shoulderRadius = largeFrame ? 1.04 * rc : compressorOutlet;
        var diffuser = new CasingRun(zg0, zt0, exhaustRadius, turbineOutlet);
        var turbine = new CasingRun(zt0, zt1, turbineOutlet, turbineInlet);
        var combustor = new CasingRun(zt1, zc1, combustorRadius, combustorRadius);
        var shoulder = new CasingRun(zc1, shoulderEnd, shoulderRadius, compressorOutlet);
        var compressor = new CasingRun(shoulderEnd, zi0, compressorOutlet, compressorInlet);
        // Compact profiles replace only visible compressor facets. The split flange and stud row of the heavy frames stay.
        double th = .08 + .04 * s, e = .1 * rc, stud = .03 + .01 * s;
        double compactOutlet = largeFrame ? 0 : compactCompressor(u.mesh, m.name(), along, rc, zc1, zi0, casingSides, th, e, zg0);
        // The compact burner stays full-width over the injector roots, then tapers into the compressor.
        double compactShoulder = combustor.station(.48);
        var runs = largeFrame
                ? List.of(diffuser, turbine, combustor, shoulder, compressor)
                : compactOutlet > 0 ? List.of(diffuser, turbine,
                        new CasingRun(zt1, compactShoulder, combustorRadius, combustorRadius),
                        new CasingRun(compactShoulder, zc1, combustorRadius, compactOutlet))
                : List.of(diffuser, turbine, combustor, compressor);
        for (var run : runs) {
            u.mesh.casingFrustum(along, run.startRadius(), run.endRadius(), run.start(), run.end(),
                    casingSides, zg0, plenumStart);
        }
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zg0, zi0, exhaustRadius, 0));
        double jointFace = exhaustCasingJoint(u.mesh, along, diffuser, casingSides, rc, e);
        // The split flange along both sides at the shaft, its bolt row on top.
        for (int i = 0; i < runs.size(); i++) {
            var run = runs.get(i);
            double start = i == 0 ? jointFace : run.start();
            boolean last = i == runs.size() - 1;
            // The aft flange closes the diffuser ledge. At a receding step, the casing ring closes the inner part.
            boolean startCap = i > 0 && runs.get(i - 1).endRadius() < run.startRadius();
            double nextRadius = last ? run.endRadius() : runs.get(i + 1).startRadius();
            boolean endsAtStep = run.endRadius() > nextRadius;
            if (endsAtStep)
                u.mesh.annulus(along, nextRadius, run.endRadius(), run.end(), casingSides, 1, Material.TURBINE_CASTING);
            for (int side = -1; side <= 1; side += 2) {
                ProcessUnit.flangeLedge(u.mesh, ax, side, start, run.radiusAt(start), run.end(), run.endRadius(),
                        ys - th / 2, ys + th / 2, e, startCap, last, Material.TURBINE_CASTING);
                if (endsAtStep)
                    splitLedgeStepCap(u.mesh, along, run, side, casingSides, th / 2, e);
                int studs = Math.max(1, (int) Math.floor((run.end() - start) / .35));
                for (int k = 0; k < studs; k++) {
                    double t = (k + .5) / studs, z = start + (run.end() - start) * t;
                    double x = ax + side * (run.radiusAt(z) + .55 * e);
                    u.mesh.box(new double[]{x - stud, ys + th / 2, z - stud}, new double[]{x + stud, ys + th / 2 + 2 * stud + .02, z + stud}, Mesh.ALL_FACES & ~4, Material.BOLT);
                }
            }
        }
        if (largeFrame) largeCombustorFuel(u, ax, ys, shoulder, rc, width, s, deck, fuelZ, fuelDiameter);
        else {
            // The AE-50 cans sweep closer to the axis at the tapered compressor end.
            double mountTilt = Math.toRadians(m.name().equals("AE-50") ? 49 : 55);
            combustorFuel(u, ax, ys, zt1 + .25 * (zc1 - zt1), rc, width, s, deck, fuelZ, fuelDiameter, mountTilt);
        }
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zt1, zc1 + .2 * rc, 1.45 * rc, 0));
        turbineSkid(u, ax, ys, rc, deck, zg0, zt0, zt1, zc1, zi0);
        // The wide inlet collar houses the guide-vane drive ahead of the compressor throat.
        if (largeFrame) {
            double collarRadius = .88 * rc;
            u.mesh.casingFrustum(along, collarRadius, collarRadius, zi0, plenumStart, casingSides, zg0, plenumStart);
            u.mesh.annulus(along, compressorInlet, collarRadius, zi0, casingSides, -1, Material.TURBINE_CASTING);
            u.solids.add(Solid.rod(along.origin(), 2, zi0, plenumStart, .62 * rc, 0));
            guideVaneDrive(u, along, casingSides, collarRadius, zi0, plenumStart);
            compressorStatorDrive(u, along, compressor, e);
            turbineOilService(u, ax, ys, rc, deck, zc1, turbine, compressor);
            turbineInstrumentation(u, ax, ys, rc, compressor);
            turbineLiftEyes(u, ax, ys, rc, turbine);
            turbineInspectionCovers(u.mesh, along, turbine, rc);
        } else {
            compactTurbineDetails(u, m.name(), along, turbine, rc, deck);
        }
        turbineIntake(u, dimensions, ax, deck, rc, zi0, plenumStart, zg1);

        side(u, Role.FUEL, ax + width / 2, ys, fuelZ, fuelDiameter);
        // The coupling at the back; the base on its plinth.
        // The slotted shaft hood keeps the turning flanges visible ahead of the half coupling.
        double shaft = ProcessUnit.shaftRadius(m.power() / 1e3, m.speed()), zl = zg1 + .6 + .2 * s, face = Math.ceil(zl + .2 + shaft - 1e-9);
        u.loadShaft(ax, ys, zg1, zl, shaft, deck, ProcessUnit.shown(m.speed()), true);
        u.coupling(ax, ys, zl, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        u.box(new double[]{ax - half, PLINTH, ductZ - .05}, new double[]{ax + half, deck, zg0}, Material.STEELWORK, true);
        u.box(new double[]{ax - half, PLINTH, zi0}, new double[]{ax + half, deck, face - .015}, Material.STEELWORK, true);
        u.driverBase(ax - half - .1, ax + half + .1, ductZ - .15, face - .005, PLINTH, 0);
    }

    // ---- Gas turbine exhaust ---------------------------------------------------------------------------------------

    /** The exhaust duct, integral stack and optional heat-recovery casing of the gas turbine package. */
    private static void buildTurbineExhaust(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck,
                                            double diffuserHalf, boolean recovery) {
        var model = model(u.shape);
        boolean largest = model.name().equals("HD-300");
        boolean heavy = largest || model.name().equals("HD-130");
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double flare = Math.clamp(.45 * stackRadius, .18, .42);
        double upperRadius = heavy ? stackRadius : stackRadius + .65 * flare;
        double ys = dimensions.shaftY();
        double foundation = PLINTH, deck = foundation + .2;
        double housingHalf = Math.max(.66 * dimensions.width(),
                stackRadius + flare + Math.min(.09, .12 * stackRadius) + .04);
        double exhaustHeight = Math.max(ys + .28 * dimensions.width() + .35, 2 * stackRadius + .5);
        double housingRoof = exhaustHeight + Math.max(1.2, .6 * dimensions.height());
        double inletEnd = neck - .25 - Math.max(1.1, .8 * stackRadius);
        double recoveryLength = 6.4 * dimensions.scale() + 2.3;
        double padInlet = inletEnd - (recovery ? recoveryLength : 0);
        double stackZ = padInlet - (stackRadius + .55);
        double rearDepth = stackRadius + .65, plinthBack = stackZ - rearDepth;
        double housingHalfDepth = stackRadius + .45, housingFront = stackZ + housingHalfDepth;

        // The diffuser expands in one run to the full housing section on either route.
        double diffuserEnd = recovery ? inletEnd : housingFront;
        loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                across(ax - housingHalf, deck, ax + housingHalf, housingRoof, diffuserEnd),
                new double[]{ax, (ys + housingRoof) / 2, (neck + diffuserEnd) / 2}, EXHAUST_SKIN);
        u.solids.add(Solid.box(new double[]{ax - diffuserHalf, Math.max(ys - diffuserHalf, deck), diffuserEnd},
                new double[]{ax + diffuserHalf, ys + diffuserHalf, neck}));
        u.mesh.box(new double[]{ax - housingHalf, foundation, diffuserEnd}, new double[]{ax + housingHalf, deck, diffuserEnd},
                32, EXHAUST_SKIN);

        if (recovery) {
            double steamSize = steamNozzle(model);
            double feedSize = PipeSizes.od(Math.sqrt(4 * designSteam(model) / 1000 / WATER_SPEED / Math.PI), .05, .4);
            double header = Math.max(.18, Math.max(steamSize, feedSize) / 2 + .06);
            double feedZ = Math.floor(padInlet + .8) + .5;
            recoveryCasing(u, ax, housingHalf, foundation, housingRoof, housingFront, inletEnd, heavy);
            waterPort(u, Role.STEAM, ax, Math.floor(inletEnd - .8) + .5, housingHalf, housingRoof, header, steamSize);
            waterPort(u, Role.FEEDWATER, ax, feedZ, housingHalf, housingRoof, header, feedSize);
        }

        // The short direct-stack plinth fits the turbine's established transverse grid.
        double padHalf = recovery ? housingHalf + .18 : Math.min(housingHalf + .18, ax);
        u.driverBase(ax - padHalf, ax + padHalf, plinthBack, inletEnd, foundation, 0);

        var vertical = Frame.of(new double[]{ax, 0, stackZ}, 1, 1);
        int sides = u.mesh.detail().sides(ProcessUnit.sides(2 * upperRadius));
        double stackTop = Math.max(exhaustHeight + Math.max(.45, .46 * stackRadius) + 4, 6 + 5.57 * dimensions.scale());
        double shoulder = heavy ? .84 * stackRadius
                : Math.max(.6, .75 * (Math.max(housingHalf, housingHalfDepth) - upperRadius));
        double collarBase = housingRoof + shoulder;
        double mouthHeight = heavy ? stackTop + (largest ? 9 : 3) : stackTop + 1.25 + dimensions.scale();
        double stackBase = stackHousingConnection(u, vertical, sides, foundation, housingHalf, housingRoof,
                housingHalfDepth, upperRadius, collarBase);
        stack(u, vertical, upperRadius, stackBase, mouthHeight, sides);
        if (!heavy) return;

        double ring = mouthHeight - 2;
        // The platform uses the smaller of the two rear cell clearances so either route can use the same deck.
        double directStackZ = inletEnd - (stackRadius + .55);
        double recoveryStackZ = directStackZ - recoveryLength;
        double rearClearance = Math.min(directStackZ - Math.floor(directStackZ - rearDepth + 1e-9),
                recoveryStackZ - Math.floor(recoveryStackZ - rearDepth + 1e-9));
        heavyStackAccess(u, ax, stackZ, housingHalf, housingRoof, stackRadius, collarBase, stackBase,
                ring, sides, rearClearance);
        stackServiceDetails(u, vertical, sides, foundation, housingHalf, housingHalfDepth, housingRoof,
                stackRadius, collarBase, stackBase, ring, mouthHeight);
        if (recovery) expansionJoint(u, ax, housingFront, housingHalf, foundation, housingRoof);
    }

    /** Recessed jacket panels inside the perimeter frame, with service hatches facing the access side. */
    private static void recoveryCasing(ProcessUnit u, double x, double half, double base, double roof,
                                       double stackEnd, double turbineEnd, boolean heavy) {
        double height = roof - base;
        double rail = Math.clamp(.035 * height, .115, .32);
        double recess = Math.clamp(.018 * height, .075, .16);
        int bays = Math.clamp((int) Math.ceil((turbineEnd - stackEnd) / 2.6), 2, 6);
        double pitch = (turbineEnd - stackEnd - rail) / bays;
        u.box(new double[]{x - half, base, stackEnd}, new double[]{x + half, roof, turbineEnd},
                4 | 8, EXHAUST_SKIN, true);

        for (int side : new int[]{-1, 1}) {
            double edge = x + side * half, panel = edge - side * recess;
            int outward = side < 0 ? 0 : 1;
            int outerFace = 1 << outward;
            u.mesh.box(new double[]{panel, base + rail, stackEnd}, new double[]{panel, roof - rail, turbineEnd},
                    outerFace, Material.HEAT_RECOVERY_PANEL);
            double left = Math.min(panel, edge), right = Math.max(panel, edge);
            // The roof and floor supply the outer caps. Leave shared rail and post faces open.
            u.mesh.box(new double[]{left, base, stackEnd}, new double[]{right, base + rail, turbineEnd},
                    outerFace | 8, EXHAUST_SKIN);
            u.mesh.box(new double[]{left, roof - rail, stackEnd}, new double[]{right, roof, turbineEnd},
                    outerFace | 4, EXHAUST_SKIN);
            for (int rib = 0; rib <= bays; rib++) {
                double first = stackEnd + rib * pitch;
                double end = rib == bays ? turbineEnd : first + rail;
                int reveals = outerFace | (rib > 0 ? 16 : 0) | (rib < bays ? 32 : 0);
                u.mesh.box(new double[]{left, base + rail, first}, new double[]{right, roof - rail, end},
                        reveals, EXHAUST_SKIN);
            }

            if (side > 0) {
                double hatchBottom = base + rail + .14;
                double hatchTop = hatchBottom + Math.min(1.48, .43 * height);
                double hatchHalf = Math.min(.57, .32 * pitch);
                double face = panel + .85 * recess;
                for (int bay : heavy ? new int[]{1, bays - 2} : new int[]{bays / 2}) {
                    double centre = stackEnd + rail + (bay + .5) * pitch - rail / 2;
                    var lo = new double[]{panel, hatchBottom, centre - hatchHalf};
                    var hi = new double[]{face, hatchTop, centre + hatchHalf};
                    u.mesh.box(lo, hi, 4 | 8 | 16 | 32, EXHAUST_SKIN);
                    u.mesh.boxWithCover(lo, hi, outerFace, outward, Material.HEAT_RECOVERY_HATCH);
                }
            }
        }
    }

    /** Open stack barrel, rim and recessed liner, with its smoke mouth at the rim height. */
    private static void stack(ProcessUnit u, Frame vertical, double radius, double bottom, double top, int sides) {
        var pipework = u.mesh.pipework();
        pipework.prism(vertical, radius, bottom, top, sides, EXHAUST_SKIN);
        u.solids.add(Solid.rod(vertical.origin(), 1, bottom, top, radius, 0));
        double lip = Math.min(.5, 1.2 * radius);
        pipework.ring(vertical, .96 * radius, radius + .03 + .02 * radius, top - .1, top + .02,
                sides, 3, Material.FLANGE);
        pipework.bore(vertical, .96 * radius, top - .1 - lip, top - .1, sides, Material.OPENING);
        pipework.disc(vertical, .96 * radius, top - .1 - lip, sides, 1, Material.OPENING);
        u.mouth("stack_top_0", vertical.origin()[0], vertical.origin()[2], .92 * radius, top);
    }

    /** The outlet housing supports a rectangular-to-round transition and the barrel's flanged collar. */
    private static double stackHousingConnection(ProcessUnit u, Frame vertical, int sides, double foundation,
                                                 double halfWidth, double roof, double halfDepth, double stackRadius,
                                                 double collarBase) {
        double x = vertical.origin()[0], z = vertical.origin()[2];
        double face = z + halfDepth;
        u.box(new double[]{x - halfWidth, foundation, z - halfDepth}, new double[]{x + halfWidth, roof, face},
                Mesh.ALL_FACES & ~(4 | 8 | 32), EXHAUST_SKIN, true);

        double collarTop = collarBase + .38 * stackRadius;
        double collarRadius = 1.05 * stackRadius, flangeRadius = 1.16 * stackRadius;
        double flangeTop = collarBase + .07 * stackRadius;
        u.transition(1, x - halfWidth, x + halfWidth, z - halfDepth, face, roof,
                x, z, collarRadius, collarBase, sides, EXHAUST_SKIN, false);
        stiffenTransition(u.mesh, vertical, halfWidth, halfDepth, roof, collarBase, collarRadius);
        // The cone stays inside the blended rectangular and round sections.
        u.solids.add(Solid.cone(vertical.origin(), 1, roof, collarBase, Math.min(halfWidth, halfDepth), collarRadius, 0));

        var pipework = u.mesh.pipework();
        pipework.hoop(vertical, collarRadius, flangeRadius, collarBase, flangeTop, sides, Material.FLANGE);
        pipework.bolts(vertical, 2 * stackRadius, collarRadius, flangeRadius, flangeTop, 1, 8, Material.BOLT);
        pipework.prism(vertical, collarRadius, flangeTop, collarTop, sides, EXHAUST_SKIN);
        pipework.annulus(vertical, stackRadius, collarRadius, collarTop, sides, 1, Material.FLANGE);
        u.solids.add(Solid.rod(vertical.origin(), 1, collarBase, flangeTop, flangeRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, flangeTop, collarTop, collarRadius, 0));
        return collarTop;
    }

    /** One straight caged ladder on the clear side wall, stepping through to the upper ring platform. */
    private static void heavyStackAccess(ProcessUnit u, double x, double z, double halfWidth, double roof,
                                         double radius, double collarBase, double collarTop, double ring, int sides,
                                         double rearClearance) {
        double rungOut = Math.max(radius + .45, halfWidth + Access.STANDOFF), rungX = x - rungOut;
        u.ladder(rungX, z, new double[]{-1, 0, 0}, .04, 0, ring + Access.LANDING, true);

        // The rail plane stays vertical while the ladder's brackets follow the three sections behind it.
        double collarRadius = 1.05 * radius;
        double flangeTop = collarBase + .07 * radius;
        for (double y = 1; y <= ring - .30; y += 2) {
            double back = halfWidth;
            if (y > roof && y < collarBase)
                back += (collarRadius - halfWidth) * (y - roof) / (collarBase - roof);
            else if (y >= collarBase) {
                double skin = y <= flangeTop ? 1.16 * radius : y <= collarTop ? collarRadius : radius;
                back = Math.sqrt(skin * skin - Access.LADDER_HALF * Access.LADDER_HALF) * DeterministicMath.cos(Math.PI / sides);
            }
            for (double side : new double[]{-1, 1}) {
                double railZ = z + side * Access.LADDER_HALF;
                u.mesh.bar(new double[]{x - back + .04, y, railZ}, new double[]{rungX + .02, y, railZ},
                        .085, new double[]{0, 1, 0}, Material.STEELWORK);
            }
        }

        double width = Math.ceil((Access.GAP + Access.PLAYER + Access.RAIL_BAND) * 20) / 20;
        double edge = radius + width, level = ring - Access.DECK;
        double angle = Math.PI, clear = DeterministicMath.asin((Access.WALK_THROUGH + .06) / rungOut);
        // Close the deck at the back of the placement envelope, leaving full walking width on both sides.
        double rearAngle = DeterministicMath.asin(Math.min(1, (rearClearance - .12) / edge));
        var nearDeck = new Access.Arc(x, z, radius, -rearAngle, angle - clear, edge, Access.Arc.step(edge));
        var farDeck = new Access.Arc(x, z, radius, angle + clear, angle + rearAngle, edge, Access.Arc.step(edge));
        u.platform(nearDeck, level, width, true, false);
        u.platform(farDeck, level, width, false, true);
        // The ring brackets at both joins also support the shorter threshold sector.
        var threshold = new Access.Arc(x, z, radius, angle - clear, angle + clear, rungOut, Access.Arc.step(rungOut));
        u.platform(threshold, level, rungOut - radius, Access.WALL_EDGE, false, false);
        double guardAngle = Access.RAIL_BAND / rungOut;
        for (double end : new double[]{farDeck.from(), nearDeck.to()}) {
            double guardWall = rungOut - .12;
            var guard = new Access.Arc(x, z, guardWall, end, end + guardAngle, edge, Access.Arc.step(edge));
            Access.endRail(u.mesh, guard, 0, level, edge - guardWall, true);
            double start = end == farDeck.from() ? end : end - guardAngle;
            u.solids.add(Solid.ring(x, z, ring, ring + Access.FENCE, rungOut, edge, start, start + guardAngle));
        }
        landingGate(u.mesh, farDeck, ring, rungOut, clear);
    }

    /** Service details drawn on the heavy frames without changing their process connections or solids. */
    private static void stackServiceDetails(ProcessUnit u, Frame vertical, int sides, double foundation, double halfWidth,
                                            double halfDepth, double roof, double radius, double collarBase,
                                            double collarTop, double ring, double mouth) {
        double x = vertical.origin()[0], z = vertical.origin()[2], wallX = x + halfWidth;
        var mesh = u.mesh;
        for (double side : new double[]{-1, 1})
            for (double station : new double[]{-.78, .78}) {
                double ribX = x + side * halfWidth, ribZ = z + station * halfDepth;
                mesh.box(new double[]{ribX - .075, foundation + .13, ribZ - .065},
                        new double[]{ribX + .075, roof - .17, ribZ + .065}, Mesh.ALL_FACES, Material.STEELWORK);
                mesh.box(new double[]{ribX - .16, foundation, ribZ - .20},
                        new double[]{ribX + .16, foundation + .14, ribZ + .20}, Mesh.ALL_FACES, Material.STEELWORK);
                for (double offset : new double[]{-.13, .13}) {
                    var stud = Frame.of(new double[]{ribX + .105 * side, 0, ribZ + offset}, 1, 1);
                    mesh.disc(stud, .037, foundation + .1404, 6, 1, Material.BOLT_FACE);
                }
            }
        inspectionDoor(mesh, wallX, z + .13 * halfDepth, foundation + .25, .44, 1.32);

        double drainZ = z + .56 * halfDepth, drainY = foundation + .31;
        var drain = Frame.of(new double[]{wallX, drainY, drainZ}, 0, 1);
        mesh.cylinder(drain, .086, -.02, .09, 8, Material.FLANGE);
        u.roundedTube(.046, 8, Material.PIPE, drain.along(.05), drain.along(.23),
                new double[]{wallX + .23, foundation + .11, drainZ});
        var drainTip = Frame.of(new double[]{wallX + .23, 0, drainZ}, 1, 1);
        mesh.cylinder(drainTip, .062, foundation + .07, foundation + .13, 8, Material.PIPE);

        double portAngle = Math.toRadians(-29);
        samplingPort(mesh, x, z, radius, portAngle, ring + 1.00);
        samplingPort(mesh, x, z, radius, Math.toRadians(18), ring + .86);
        instrumentRun(mesh, x, z, halfWidth, roof, radius, foundation,
                collarBase, collarTop, ring, portAngle);

        // A short exposed liner nests inside the existing mouth's bore. The full outlet stays open.
        var pipework = mesh.pipework();
        pipework.bore(vertical, .945 * radius, mouth - .44, mouth - .11, sides, Material.CARBON_STEEL);
        pipework.annulus(vertical, .945 * radius, .96 * radius, mouth - .11, sides, 1, Material.CARBON_STEEL);
    }

    /** Sealed hinged cover on a positive-X wall. */
    private static void inspectionDoor(Mesh mesh, double x, double z, double bottom, double half, double height) {
        double top = bottom + height;
        mesh.box(new double[]{x - .015, bottom, z - half}, new double[]{x + .06, top, z + half},
                Mesh.ALL_FACES & ~1, Material.INSTRUMENT_STEEL);
        mesh.box(new double[]{x + .06, bottom + .075, z - half + .075},
                new double[]{x + .102, top - .075, z + half - .075}, Mesh.ALL_FACES & ~1, EXHAUST_SKIN);
        var hinge = Frame.of(new double[]{x + .13, 0, z - half + .08}, 1, 1);
        for (double y : new double[]{bottom + .26, top - .26})
            mesh.cylinder(hinge, .055, y - .09, y + .09, 8, Material.INSTRUMENT_STEEL);
        double handleZ = z + half - .17;
        mesh.box(new double[]{x + .102, bottom + .45 * height, handleZ - .064},
                new double[]{x + .16, bottom + .57 * height, handleZ + .064}, Mesh.ALL_FACES & ~1, Material.INSTRUMENT_STEEL);
        mesh.bar(new double[]{x + .18, bottom + .52 * height, handleZ - .15},
                new double[]{x + .18, bottom + .52 * height, handleZ + .04}, .065, new double[]{0, 1, 0}, Material.SHAFT);
    }

    /** Shallow full-section convolutions over the flush rectangular connection. */
    private static void expansionJoint(ProcessUnit u, double x, double z, double half, double bottom, double roof) {
        double[] stations = {0, .09, .185, .285, .385, .48, .57};
        double[] beads = {.012, .108, .015, .115, .015, .105, .012};
        for (int i = 1; i < stations.length; i++) {
            double low = beads[i - 1], high = beads[i];
            loft(u, across(x - half - low, bottom, x + half + low, roof + low, z + stations[i - 1]),
                    across(x - half - high, bottom, x + half + high, roof + high, z + stations[i]),
                    new double[]{x, (roof + bottom) / 2, z + (stations[i - 1] + stations[i]) / 2}, EXHAUST_SKIN);
        }
    }

    private static void samplingPort(Mesh mesh, double x, double z, double radius, double angle, double y) {
        var frame = new Frame(new double[]{x, y, z}, new double[]{DeterministicMath.cos(angle), 0, DeterministicMath.sin(angle)},
                new double[]{0, 1, 0});
        mesh.cylinder(frame, .155, radius - .09, radius + .035, 10, Material.FLANGE);
        mesh.cylinder(frame, .091, radius + .025, radius + .27, 8, Material.INSTRUMENT_STEEL);
        mesh.cylinder(frame, .130, radius + .26, radius + .35, 8, EXHAUST_SKIN);
    }

    /** Cabinet, external raceway and a junction below the sampling fittings. */
    private static void instrumentRun(Mesh mesh, double x, double z, double halfWidth, double roof,
                                      double radius, double foundation, double collarBase, double collarTop, double ring,
                                      double angle) {
        double bundle = radius + .17;
        double portX = x + bundle * DeterministicMath.cos(angle), portZ = z + bundle * DeterministicMath.sin(angle);
        double wallX = x + halfWidth, bottom = foundation + .63, top = bottom + .89;
        double cabinetZ = portZ;
        mesh.box(new double[]{wallX - .01, bottom, cabinetZ - .32}, new double[]{wallX + .26, top, cabinetZ + .32},
                Mesh.ALL_FACES & ~1, Material.STACK_SAMPLING_CASE);
        mesh.box(new double[]{wallX + .26, bottom + .04, cabinetZ - .29},
                new double[]{wallX + .292, top - .04, cabinetZ + .29}, Mesh.ALL_FACES & ~1,
                Material.STACK_SAMPLING_CASE, 1, Material.STACK_SAMPLING_COVER);
        mesh.box(new double[]{wallX + .29, bottom + .42, cabinetZ - .21}, new double[]{wallX + .324, bottom + .56, cabinetZ - .13},
                Mesh.ALL_FACES & ~1, Material.INSTRUMENT_STEEL);

        double boxY = ring + .64;
        mesh.box(new double[]{portX - .109, boxY - .119, portZ - .08}, new double[]{portX + .109, boxY + .119, portZ + .08},
                Mesh.ALL_FACES, Material.INSTRUMENT_STEEL);
        double collarRadius = 1.05 * radius, rise = collarBase - roof;
        double ribHeight = stiffenerHeight(collarRadius);
        double standOff = stiffenerProjection(collarRadius) + (halfWidth - collarRadius) * ribHeight / rise + .09;
        double shoulderStart = wallX + standOff;
        double shoulderEnd = x + Math.max(collarRadius + standOff, 1.16 * radius + .09);
        // Follow the outside of the ribs, then turn in above the collar towards the sampling port.
        mesh.rail(List.of(new double[]{wallX + .13, top, cabinetZ},
                        new double[]{wallX + .13, roof - .35, portZ},
                        new double[]{shoulderStart, roof, portZ},
                        new double[]{shoulderEnd, collarBase, portZ},
                        new double[]{shoulderEnd, collarTop + .10, portZ},
                        new double[]{portX, collarTop + .60, portZ},
                        new double[]{portX, boxY - .1, portZ}),
                .073, new double[]{0, 0, 1}, 3, Material.INSTRUMENT_CONDUIT);
        for (double fraction : new double[]{.32, .52}) {
            double y = roof + fraction * rise;
            double skin = wallX + fraction * (x + collarRadius - wallX);
            double conduit = shoulderStart + fraction * (shoulderEnd - shoulderStart);
            mesh.bar(new double[]{skin - .02, y, portZ}, new double[]{conduit, y, portZ},
                    .051, new double[]{0, 1, 0}, Material.STEELWORK);
        }
        mesh.bar(new double[]{portX, boxY + .07, portZ},
                new double[]{portX, ring + .98, portZ}, .041, new double[]{0, 0, 1}, Material.INSTRUMENT_CONDUIT);
    }

    /** The safety gate opens toward the ring, leaving the ladder landing clear. */
    private static void landingGate(Mesh mesh, Access.Arc deck, double ring, double rungOut, double clear) {
        var hinge = deck.at(0, rungOut - deck.wall() + .03, ring);
        double opening = 2 * rungOut * DeterministicMath.sin(clear);
        double swing = deck.from() + Math.toRadians(125);
        double dx = opening * DeterministicMath.cos(swing), dz = opening * DeterministicMath.sin(swing);
        var latch = new double[]{hinge[0] + dx, ring, hinge[2] + dz};
        for (var end : new double[][]{hinge, latch})
            mesh.bar(atHeight(end, ring + .08), atHeight(end, ring + 1.07), .075, new double[]{dx, 0, dz}, Material.GUARD);
        for (double y : new double[]{ring + .26, ring + .65, ring + 1.07})
            mesh.bar(atHeight(hinge, y), atHeight(latch, y), .069, new double[]{0, 1, 0}, Material.GUARD);
        // The toe board, a plate between the two posts.
        mesh.block(new double[]{(hinge[0] + latch[0]) / 2, ring + .205, (hinge[2] + latch[2]) / 2}, new double[]{dx / 2, 0, dz / 2},
                new double[]{0, .095, 0}, new double[]{-.006 * dz / opening, 0, .006 * dx / opening}, Mesh.ALL_FACES & ~3, Material.GUARD);
    }

    /** Horizontal stiffeners fit across the flat main panels of the transition, between its tapered corners. */
    private static void stiffenTransition(Mesh mesh, Frame vertical, double halfWidth, double halfDepth,
                                          double bottom, double top, double radius) {
        double rise = top - bottom, height = stiffenerHeight(radius), projection = stiffenerProjection(radius);
        for (double fraction : new double[]{.20, .42, .64}) {
            double y = bottom + rise * fraction, upper = fraction + height / rise;
            for (int axis : new int[]{0, 2}) {
                int across = 2 - axis;
                double half = axis == 0 ? halfWidth : halfDepth;
                double span = (axis == 0 ? halfDepth : halfWidth) * (1 - upper);
                double inner = half + upper * (radius - half) - .02;
                double outer = half + fraction * (radius - half) + projection;
                for (int side : new int[]{-1, 1}) {
                    var lo = vertical.along(y);
                    var hi = vertical.along(y + height);
                    lo[across] -= span;
                    hi[across] += span;
                    lo[axis] += side < 0 ? -outer : inner;
                    hi[axis] += side < 0 ? -inner : outer;
                    int back = 1 << (2 * axis + (side < 0 ? 1 : 0));
                    mesh.box(lo, hi, Mesh.ALL_FACES & ~back, EXHAUST_SKIN);
                }
            }
        }
    }

    private static double stiffenerHeight(double radius) {
        return .07 + .015 * radius;
    }

    private static double stiffenerProjection(double radius) {
        return .07 + .035 * radius;
    }

    private static double[] atHeight(double[] point, double y) {
        return new double[]{point[0], y, point[2]};
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        var pipework = u.mesh.pipework();
        int round = ProcessUnit.sides(2 * header);
        double dome = .5 * header;
        pipework.prism(frame, header, start + dome, end - dome, round, Material.PIPE);
        pipework.head(frame, header, end - dome, dome, round, 2, Material.PIPE);
        pipework.head(new Frame(frame.origin(), new double[]{-1, 0, 0}, frame.ref()), header, -start - dome, dome, round, 2, Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        // The collector branches penetrate the roof below the header, away from the central connection.
        double branch = .57 * header;
        int sides = pipework.detail().sides(ProcessUnit.sides(2 * branch));
        for (double supportX : new double[]{x - .48 * half, x + .48 * half}) {
            var riser = Frame.of(new double[]{supportX, 0, z}, 1, 1);
            pipework.prism(riser, branch, roof + .12 * header, roof + .57 * header, sides, Material.PIPE);
            pipework.cylinder(riser, .84 * header, roof, roof + .12 * header, sides, Material.FLANGE);
        }
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}

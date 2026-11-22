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
    private static final int TURBINE_LAYOUT_REVISION = 9;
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
        super(new Sizes(1, Sizes.COMPUTED, 1,
                1, Sizes.COMPUTED,
                0, 0,
                Orientation.HORIZONTAL, "prime_mover.model", null, null, true,
                family == PrimeMover.Family.ENGINE ? 6 : TURBINE_LAYOUT_REVISION));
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
        lines.add(new Line("prime_mover.rating", m.name(), number(law.ratedNet() / 1e6), whole(m.speed()), whole(100 * m.efficiency())));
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
        u.mesh.pipework().cylinder(frame, rn, y - .05, neck, ProcessUnit.sides(2 * rn), Material.PIPE);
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

    /** An exhaust stack at ({@code x}, {@code z}) of radius {@code r} from {@code y0} to {@code y1}: its open top's rim and dark inside, its mouth marked for the smoke. */
    static void stack(ProcessUnit u, double x, double z, double r, double y0, double y1, double silencer) {
        var pipework = u.mesh.pipework();
        var up = Frame.of(new double[]{x, 0, z}, 1, 1);
        int n = ProcessUnit.sides(2 * r);
        pipework.prism(up, r, y0, y1, n, Material.PIPE);
        u.solids.add(Solid.rod(new double[]{x, 0, z}, 1, y0, y1, r, 0));
        if (silencer > 0) {
            double s0 = y0 + .3 * (y1 - y0), s1 = s0 + silencer;
            pipework.cylinder(up, 1.5 * r, s0, s1, ProcessUnit.sides(3 * r), Material.MACHINE);
            u.solids.add(Solid.rod(new double[]{x, 0, z}, 1, s0, s1, 1.5 * r, 0));
        }
        double lip = Math.min(.5, 1.2 * r);
        pipework.ring(up, .96 * r, r + .03 + .02 * r, y1 - .1, y1 + .02, n, 3, Material.FLANGE);
        pipework.bore(up, .96 * r, y1 - .1 - lip, y1 - .1, n, Material.OPENING);
        pipework.disc(up, .96 * r, y1 - .1 - lip, n, 1, Material.OPENING);
        u.mouth("stack_top_0", x, z, .92 * r, y1);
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
        u.mesh.torus(f, .62 * r, .34 * r, .3, 1.75 * Math.PI, 10, 8, Material.MACHINE);
        u.mesh.cylinder(f, .32 * r, .28 * r, .8 * r, 10, Material.MOTOR_PLAIN);
        u.mesh.cylinder(c, .72 * r, -.25 * r, .25 * r, n, Material.MOTOR_PLAIN);
        u.mesh.torus(c, .6 * r, .3 * r, .3, 1.75 * Math.PI, 10, 8, Material.MOTOR_PLAIN);
        u.mesh.cylinder(c, .55 * r, .25 * r, .75 * r, n, Material.AC_FINS);
        double xc = tx + sg * 1.05 * r;
        double turn = y - 1.55 * r, inlet = xc + sg * 1.15 * r;
        u.smoothPipe(.37 * r, 10, new double[]{xc, y - .50 * r, z}, new double[]{xc, turn, z},
                new double[]{inlet, turn, z}, new double[]{inlet, block, z});
        double x0 = Math.min(tx - .95 * r, xc + sg * .75 * r), x1 = Math.max(tx + .95 * r, xc + sg * .75 * r);
        x0 = Math.min(x0, tx + sg * .95 * r);
        x1 = Math.max(x1, tx + sg * .95 * r);
        u.solids.add(Solid.rod(new double[]{0, y, z}, 0, Math.min(x0, xc - r), Math.max(x1, xc + r), .95 * r, 0));
    }

    /** An exhaust outlet casting seated in the turbine housing. */
    private static void exhaustNeck(ProcessUnit u, Frame up, double seat, double top, double root, double radius) {
        u.mesh.pipework().frustum(up, root, radius, seat, top, ProcessUnit.sides(2 * radius), Material.PIPE);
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
        u.box(new double[]{x - .33 * width, deck, start + .12}, new double[]{x + .33 * width, bottom + .01, end}, Material.MOTOR_PLAIN, true);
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
            u.extrude(coverOutline, z - halfLength, z + halfLength, Material.MOTOR_PLAIN);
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
        u.box(new double[]{ax - .19 * width, crank - .02, zb0 + .08},
                new double[]{ax + .19 * width, crank + .40 * (blockTop - crank), zb1 - .08}, Material.MOTOR_PLAIN, true);
        for (int b = 0; b < manifold.length; b++)
            engineCylinderBank(u, ax, width, crank, blockTop, zb0, zb1, perBank, b == 0 ? -1 : 1, manifold[b], rm);

        // The turbochargers on a carrier above the shaft end, with the exhaust connection above.
        double rt = (twin ? .1 : .14) * width, yt = blockTop + .19 * width + .21 * width;
        double zt = Math.floor(zb1 - rt - .65) + .5;
        engineExhaustJacket(u, ax, headerY, width, headerOffset + .082 * width, zb0 + .18, zt - .24 * width);
        double discharge = Math.max(.08, law.stackDiameter() / 2);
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
        // Each bank has a round header capped at both ends, with a branch rising into the turbocharger.
        for (int b = 0; b < manifold.length; b++) {
            double mx = manifold[b][0], my = manifold[b][1], tx = turbines[twin ? b : 0];
            double exhaustInlet = yt - .36 * rt;
            int sides = ProcessUnit.sides(2 * rm);
            var header = Frame.of(new double[]{mx, my, 0}, 2, 1);
            pipework.cylinder(header, rm, zb0 + .12, zb1 - .12, sides, Material.PIPE);
            u.solids.add(Solid.rod(header.origin(), 2, zb0 + .12, zb1 - .12, rm, 0));
            if (twin) {
                u.smoothPipe(.82 * rm, sides, new double[]{mx, my, zt - .24 * width}, new double[]{mx, my, zt},
                        new double[]{mx, exhaustInlet, zt});
            } else {
                u.smoothPipe(.70 * rm, sides, new double[]{mx, my, zt}, new double[]{mx, exhaustInlet, zt},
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
        u.loadShaft(ax, ys, zf, zl, shaft, deck, ProcessUnit.shown(m.speed()));
        u.coupling(ax, ys, zl, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        // The torsional damper turning on the crankshaft's free end.
        u.damper(ax, ys, zb0 - .08 - .05 * s, zb0, .22 * width, ProcessUnit.shown(m.speed()));
        // The fuel connection on the right, near the front of the block.
        side(u, Role.FUEL, ax + width / 2, ys, medium ? 1.5 : Math.floor(zb0 + 1) + .5, fuelNozzle(m));
        exhaustOutlet(u, outlet, flangeY, discharge);
        // The base frame on the plinth.
        double xl = ax - half;
        u.box(new double[]{xl, PLINTH, zr0 - .05}, new double[]{ax + half, deck, face - .2}, Material.STEELWORK, true);
        u.driverBase(xl - .1, ax + half + .1, zr0 - .15, face - .1, PLINTH, 0);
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

    private record CasingRun(double start, double end, double startRadius, double endRadius) {
        double radiusAtFraction(double fraction) {
            return startRadius + (endRadius - startRadius) * fraction;
        }
    }

    /** The round exhaust outlet meets the open rectangular duct at the adapter plate. */
    private static void exhaustOutlet(ProcessUnit u, Frame casing, int sides, double radius, double roundZ,
                                      double half, double ductZ) {
        var rectangle = new double[sides][];
        for (int i = 0; i < sides; i++) {
            double angle = 2 * Math.PI * i / sides;
            double dx = DeterministicMath.cos(angle), dy = DeterministicMath.sin(angle);
            double edge = Math.max(Math.abs(dx), Math.abs(dy));
            rectangle[i] = new double[]{casing.origin()[0] + half * dx / edge,
                    casing.origin()[1] + half * dy / edge, ductZ};
        }
        for (int i = 0; i < sides; i++) {
            int next = (i + 1) % sides;
            var a = casing.at(2 * Math.PI * i / sides, radius, ductZ);
            var b = casing.at(2 * Math.PI * next / sides, radius, ductZ);
            u.mesh.flat(List.of(rectangle[i], rectangle[next], b, a), casing.axis(), Material.FLANGE);
        }
        u.mesh.prism(casing, radius, ductZ, roundZ, sides, Material.MACHINE);
        u.solids.add(Solid.rod(casing.origin(), 2, ductZ, roundZ, radius, 0));
    }

    /** Draw the mating flanges, then give the split ledge its start at the diffuser-side flange. */
    private static CasingRun exhaustCasingJoint(Mesh mesh, Frame casing, CasingRun diffuser, int sides,
            double rc, double splitWidth) {
        double station = diffuser.start(), radius = diffuser.startRadius();
        double halfWidth = .055 + .025 * rc, halfGap = .009 + .002 * rc;
        double outletFace = station - halfWidth, diffuserFace = station + halfWidth;
        double rim = radius + 1.4 * splitWidth, gasket = rim - .022 * rc;
        double diffuserFaceRadius = diffuser.radiusAtFraction(halfWidth / (diffuser.end() - station));
        mesh.prism(casing, rim, outletFace, station - halfGap, sides, Material.MACHINE);
        mesh.prism(casing, gasket, station - halfGap, station + halfGap, sides, Material.FLANGE);
        mesh.prism(casing, rim, station + halfGap, diffuserFace, sides, Material.MACHINE);
        mesh.annulus(casing, radius, rim, outletFace, sides, -1, Material.MACHINE);
        mesh.annulus(casing, gasket, rim, station - halfGap, sides, 1, Material.MACHINE);
        mesh.annulus(casing, gasket, rim, station + halfGap, sides, -1, Material.MACHINE);
        mesh.annulus(casing, diffuserFaceRadius, rim, diffuserFace, sides, 1, Material.MACHINE);
        int boltCount = 4 * Math.clamp((int) Math.round(2 * radius), 2, 6);
        // The paired faces share one bolt circle. Relief nuts keep the flange profile visible at low cost.
        double boltSizeBasis = Math.min(2 * radius, .68);
        mesh.bolts(casing, boltSizeBasis, radius, rim, outletFace, -1, boltCount, Material.BOLT);
        mesh.bolts(casing, boltSizeBasis, radius, rim, diffuserFace, 1, boltCount, Material.BOLT);
        return new CasingRun(diffuserFace, diffuser.end(), diffuserFaceRadius, diffuser.endRadius());
    }

    /** A ring of bolted combustion cans and the external gas distribution from the skid's fuel valve. */
    private static void combustorFuel(ProcessUnit u, double x, double y, double z, double rc, double width,
            double scale, double deck, double fuelZ, double fuelDiameter) {
        boolean low = u.mesh.detail() == RenderDetail.LOW;
        int cans = (int) Math.max(8, Math.min(14, Math.round(6 + 3.7 * scale)));
        int canSides = low ? 6 : 8, pipeSides = low ? 4 : 8;
        double root = .82 * rc, radius = .13 * rc, canLength = .55 * rc;
        double coverRadius = 1.2 * radius, coverEnd = canLength + .06 + .02 * scale;
        // The lowest cover clears the foundation without moving the shaft, and the ring fits inside the skid envelope.
        double room = Math.min(y - PLINTH - .045, .54 * width) - root;
        double maxTilt = DeterministicMath.asin(Math.min(1, room / DeterministicMath.hypot(coverEnd, coverRadius)))
                - DeterministicMath.atan2(coverRadius, coverEnd);
        double beta = Math.min(Math.toRadians(55), maxTilt);
        double radial = DeterministicMath.sin(beta), axial = DeterministicMath.cos(beta);
        double ringRadius = .94 * rc, ringZ = z + coverEnd * axial + .20 * rc + .14;
        double headerRadius = Math.max(.03, .32 * fuelDiameter);
        double branchRadius = Math.max(.015, .18 * fuelDiameter);
        var ring = Frame.of(new double[]{x, y, ringZ}, 2, 1);
        var pipework = u.mesh.pipework();
        // The half pitch puts a header vertex at both each branch and the skid feed on the right.
        pipework.bend(ring, ringRadius, headerRadius, 0, 2 * Math.PI, 2 * cans, pipeSides, true, Material.PIPE);
        for (int k = 0; k < cans; k++) {
            double phi = 2 * Math.PI * (k + .5) / cans;
            double cx = DeterministicMath.cos(phi), cy = DeterministicMath.sin(phi);
            double[] tangent = {-cy, cx, 0};
            var can = new Frame(new double[]{x + root * cx, y + root * cy, z},
                    new double[]{cx * radial, cy * radial, axial}, tangent);
            u.mesh.prism(can, radius, 0, canLength, canSides, Material.MACHINE);
            u.mesh.prism(can, coverRadius, canLength, coverEnd, canSides, Material.FLANGE);
            u.mesh.annulus(can, radius, coverRadius, canLength, canSides, -1, Material.FLANGE);
            u.mesh.disc(can, coverRadius, coverEnd, canSides, 1, Material.FLANGE);
            if (!low)
                u.mesh.bolts(can, 2 * coverRadius, .45 * radius, coverRadius, coverEnd, 1, 6, Material.BOLT);

            double unionEnd = coverEnd + .05 + branchRadius;
            pipework.prism(can, 1.35 * branchRadius, coverEnd, unionEnd, pipeSides, Material.FLANGE);
            pipework.annulus(can, branchRadius, 1.35 * branchRadius, unionEnd, pipeSides, 1, Material.FLANGE);
            var from = can.along(unionEnd - .01);
            var to = ring.at(phi, ringRadius, 0);
            double[] run = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
            double length = Math.sqrt(run[0] * run[0] + run[1] * run[1] + run[2] * run[2]);
            pipework.prism(new Frame(from, times(run, 1 / length), tangent), branchRadius, 0, length, pipeSides, Material.PIPE);
        }
        double valveX = x + 1.10 * rc, valveHalf = .15 + .45 * fuelDiameter;
        // The original grid nozzle enters the outside of this valve housing; its outlet feeds the header around the casing.
        u.box(new double[]{x + 1.01 * rc, y - valveHalf, fuelZ - valveHalf},
                new double[]{x + width / 2, y + valveHalf, fuelZ + valveHalf}, Material.MOTOR_PLAIN, true);
        u.box(new double[]{valveX - .07, deck, fuelZ - .08},
                new double[]{valveX + .07, y - valveHalf, fuelZ + .08}, Mesh.ALL_FACES & ~12, Material.STEELWORK, true);
        u.smoothPipe(headerRadius, pipeSides, new double[]{valveX, y, fuelZ},
                new double[]{valveX, y, ringZ}, ring.at(0, ringRadius, 0));
    }

    private static void turbineSkid(ProcessUnit u, double x, double y, double rc, double deck,
            double zg0, double zt0, double zt1, double zc1, double zi0) {
        double front = zt0 + .45 * (zt1 - zt0), rear = zc1 + .82 * (zi0 - zc1);
        double railHalf = .09 + .04 * rc;
        for (int side : new int[]{-1, 1}) {
            double rail = x + side * 1.10 * rc;
            u.box(new double[]{rail - railHalf, PLINTH, zg0}, new double[]{rail + railHalf, deck, zi0},
                    Mesh.ALL_FACES & ~(4 | 16 | 32), Material.STEELWORK, true);
            turbineMount(u, x, side, rail, railHalf, front, y - .50 * rc, .68 * rc, deck);
            turbineMount(u, x, side, rail, railHalf, rear, y - .38 * rc, .38 * rc, deck);
        }
    }

    /** A sole plate, web and diagonal brace under a casing foot: no support occupies the combustor station. */
    private static void turbineMount(ProcessUnit u, double x, int side, double rail, double railHalf, double z,
            double seat, double inset, double deck) {
        double foot = x + side * inset, depth = railHalf + .09, plate = .06, web = .6 * railHalf;
        u.box(new double[]{rail - railHalf, deck, z - depth}, new double[]{rail + railHalf, deck + plate, z + depth},
                Mesh.ALL_FACES & ~4, Material.FLANGE, true);
        u.box(new double[]{rail - web, deck + plate, z - depth + .04}, new double[]{rail + web, seat - plate, z + depth - .04},
                Mesh.ALL_FACES & ~12, Material.STEELWORK, true);
        u.box(new double[]{Math.min(foot, rail - railHalf), seat - plate, z - depth},
                new double[]{Math.max(foot, rail + railHalf), seat + plate, z + depth},
                Material.MACHINE, true);
        u.bar(new double[]{rail, deck + plate, z}, new double[]{foot, seat, z},
                2 * web, new double[]{0, 0, 1}, Mesh.NO_ENDS, Material.STEELWORK, true);
    }

    /** The filter house admits air at the shaft end. Its clean side feeds the plenum through a descending duct. */
    private static void turbineIntake(ProcessUnit u, TurbineDimensions dimensions, double x, double deck,
                                      double casingRadius, double plenumStart, double end) {
        double width = dimensions.width(), height = dimensions.height(), left = x - .55 * width, right = x + .55 * width;
        double back = end - .45 * dimensions.length(), projection = Math.min(.66, .24 + .065 * width);
        double face = end - projection, screen = face - .08, rail = .07 + .012 * width;
        double plenumTop = dimensions.shaftY() + 1.1 * casingRadius;
        double floor = plenumTop + Math.max(2, .5 * height), roof = floor + .7 * height;
        u.box(new double[]{x - .5 * width, deck, plenumStart}, new double[]{x + .5 * width, plenumTop, end}, Material.MACHINE, true);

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
                u.box(new double[]{edge, PLINTH, z - post / 2}, new double[]{edge + post, floor - rail, z + post / 2},
                        Mesh.ALL_FACES & ~12, Material.STEELWORK, true);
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
        double thickness = (.012 + .02 * pitch) / Math.hypot(run, drop);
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
                Mesh.ALL_FACES & ~(4 | 8 | 16), Material.STEELWORK, false);
    }

    /** An exposed frame with its intake, integral exhaust, and rear shaft connection. */
    private static void buildTurbine(ProcessUnit u) {
        var m = model(u.shape);
        var dimensions = TurbineDimensions.of(m);
        double s = dimensions.scale(), length = dimensions.length(), width = dimensions.width();
        double deck = PLINTH + .2, rc = .38 * width, ys = dimensions.shaftY(), fuelDiameter = fuelNozzle(m);
        double stackRadius = Math.max(.2, new PrimeMover(m).stackDiameter() / 2);
        double half = Math.max(.55 * width, stackRadius + .3) + .15, ax = ProcessUnit.centre(half + .12);
        double stackHalf = stackRadius + .25;
        double stackCentre = Math.ceil(stackHalf + .2 - .5) + .5;
        double zg0 = stackCentre + stackHalf + Math.max(.4, .2 * stackRadius);
        double ductZ = Math.floor(zg0) - .75;
        var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
        // A multiple of eight gives the transition a vertex at each rectangular corner.
        int casingSides = u.mesh.detail().sides(8 * ((ProcessUnit.sides(2 * rc) + 7) / 8));
        double exhaustRadius = 1.15 * rc, diffuserHalf = exhaustRadius + .035;
        TurbineExhaustDesign.buildAttached(u, dimensions, ax, ductZ, diffuserHalf, coil(u.shape));
        exhaustOutlet(u, along, casingSides, exhaustRadius, zg0, diffuserHalf, ductZ);

        double zg1 = zg0 + length;
        double zi0 = zg1 - .2 * length;
        double zt0 = zg0 + .22 * length, zt1 = zg0 + .38 * length, zc1 = zg0 + .52 * length;
        // Feed the header from the compressor side, beyond the combustor casing.
        double fuelZ = Math.floor((zc1 + .2 * rc + zi0) / 2) + .5;
        // The exhaust diffuser widening forward into the plenum, the turbine, the combustors' section, the narrower compressor.
        u.mesh.frustum(along, exhaustRadius, rc, zg0, zt0, casingSides, Material.MACHINE);
        u.mesh.prism(along, rc, zt0, zt1, casingSides, Material.MACHINE);
        u.mesh.annulus(along, .9 * rc, rc, zt1, casingSides, 1, Material.MACHINE);
        u.mesh.prism(along, .9 * rc, zt1, zc1, casingSides, Material.MACHINE);
        u.mesh.annulus(along, .75 * rc, .9 * rc, zc1, casingSides, 1, Material.MACHINE);
        u.mesh.frustum(along, .75 * rc, .62 * rc, zc1, zi0, casingSides, Material.MACHINE);
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zg0, zi0, exhaustRadius, 0));
        // The split flange along both sides at the shaft, its bolt row on top.
        double th = .08 + .04 * s, e = .1 * rc, stud = .03 + .01 * s;
        var diffuserLedge = exhaustCasingJoint(u.mesh, along, new CasingRun(zg0, zt0, exhaustRadius, rc), casingSides, rc, e);
        var runs = List.of(diffuserLedge, new CasingRun(zt0, zt1, rc, rc),
                new CasingRun(zt1, zc1, .9 * rc, .9 * rc), new CasingRun(zc1, zi0, .75 * rc, .62 * rc));
        for (int side = -1; side <= 1; side += 2)
            for (int i = 0; i < runs.size(); i++) {
                var run = runs.get(i);
                // The circular flange closes the diffuser ledge. The turbine ledge meets it at the other end.
                ProcessUnit.ledge(u.mesh, ax, side, run.start(), run.startRadius(), run.end(), run.endRadius(),
                        ys - th / 2, ys + th / 2, e, false, i != 0, Material.MACHINE);
                double span = run.end() - run.start();
                int studs = Math.max(1, (int) Math.floor(span / .35));
                for (int k = 0; k < studs; k++) {
                    double t = (k + .5) / studs;
                    double z = run.start() + span * t, x = ax + side * (run.radiusAtFraction(t) + .55 * e);
                    u.mesh.box(new double[]{x - stud, ys + th / 2, z - stud}, new double[]{x + stud, ys + th / 2 + 2 * stud + .02, z + stud}, Mesh.ALL_FACES & ~4, Material.BOLT);
                }
            }
        double zc = zt1 + .25 * (zc1 - zt1);
        combustorFuel(u, ax, ys, zc, rc, width, s, deck, fuelZ, fuelDiameter);
        u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zt1, zc1 + .2 * rc, 1.45 * rc, 0));
        turbineSkid(u, ax, ys, rc, deck, zg0, zt0, zt1, zc1, zi0);
        // On the two largest frames, a horizontal neck connects the compressor to the inlet plenum.
        double plenumStart = zi0;
        if (m.power() >= 130e6) {
            plenumStart += .30 * (zg1 - zi0);
            double inletRadius = .62 * rc;
            u.mesh.prism(along, inletRadius, zi0, plenumStart, casingSides, Material.MACHINE);
            u.solids.add(Solid.rod(along.origin(), 2, zi0, plenumStart, inletRadius, 0));
        }
        turbineIntake(u, dimensions, ax, deck, rc, plenumStart, zg1);

        side(u, Role.FUEL, ax + width / 2, ys, fuelZ, fuelDiameter);
        // The coupling at the back; the base on its plinth.
        // The load shaft turning in its open guard (owner: visible turning parts), then the half coupling under its guard.
        double shaft = ProcessUnit.shaftRadius(m.power() / 1e3, m.speed()), zl = zg1 + .6 + .2 * s, face = Math.ceil(zl + .2 + shaft - 1e-9);
        u.loadShaft(ax, ys, zg1, zl, shaft, deck, ProcessUnit.shown(m.speed()));
        u.coupling(ax, ys, zl, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        u.box(new double[]{ax - half, PLINTH, ductZ - .05}, new double[]{ax + half, deck, zg0}, Material.STEELWORK, true);
        u.box(new double[]{ax - half, PLINTH, zi0}, new double[]{ax + half, deck, face - .2}, Material.STEELWORK, true);
        u.driverBase(ax - half - .1, ax + half + .1, ductZ - .15, face - .1, PLINTH, 0);
    }
}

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
 * size is the model's number (1 up), a gas turbine's length its steam coil (1 none, 2 a coil in its exhaust duct, owner P8
 * A), so a model is the kind and those two: no shape field of its own. Its shaft end is at the back, where a shaft block
 * joins the generator or the machine it drives. An engine stands on its base frame with a free-end radiator and FUEL
 * on its right. Its exhaust ends at an upward pipe connection. A gas turbine has its own stack; both mark their smoke
 * outlet as {@code stack_top_0}. A gas turbine's enclosure (an open casing for a heavy-duty frame) carries its filter house over
 * the compressor end at the back; its exhaust leaves forward through a duct (with the coil: FEEDWATER at the duct's cold
 * end, STEAM at its hot end, on its top) to the stack at the front.
 */
final class PrimeMoverDesign extends UnitDesign {
    static final double PLINTH = .25;
    private static final double RADIATOR_RECESS = .07;
    private static final double CYLINDER_BANK_ANGLE = Math.toRadians(25);
    /** The fuel line's speed at the rated fuel, m/s: a liquid's 1.5, a gas's 20 at its supply's pressure. */
    static final double LIQUID_SPEED = 1.5, GAS_SPEED = 20;
    /** The coil's steam line, m/s, at 40 bar and 400 °C (13 kg/m³), and its water line, m/s. */
    static final double STEAM_SPEED = 25, STEAM_DENSITY = 13, WATER_SPEED = 2;

    private final PrimeMover.Family family;

    PrimeMoverDesign(PrimeMover.Family family) {
        // moves: The coupling's hub and the radiator's fans turn.
        // Computed in its overrides: maxSize, maxLength, lengthRow.
        super(new Sizes(1, Sizes.COMPUTED, 1,
                1, Sizes.COMPUTED,
                0, 0,
                Orientation.HORIZONTAL, "prime_mover.model", null, null, true,
                family == PrimeMover.Family.ENGINE ? 5 : 1));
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
        return shape.kind() == EquipmentShape.Kind.GAS_TURBINE && shape.tangentLength() >= 2;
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

    /** A gas turbine with or without its steam coil; an engine has none. */
    @Override public int maxLength(double size) {
        return family == PrimeMover.Family.GAS_TURBINE ? 2 : 1;
    }

    /** A model reads as its rated power, the unit beside the box; its name is on the datasheet. */
    @Override public String sizeUnit() {
        return "MW";
    }

    @Override public String sizeText(double size) {
        var m = models().get((int) Math.max(0, Math.min(models().size() - 1, Math.round(size) - 1)));
        return number(m.power() / 1e6);
    }

    @Override public String lengthRow() {
        return family == PrimeMover.Family.GAS_TURBINE ? "gas_turbine.coil" : null;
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
    private static void up(ProcessUnit u, Role role, double x, double z, double y, double od) {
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
    private static void stack(ProcessUnit u, double x, double z, double r, double y0, double y1, double silencer) {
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
    private static void loft(ProcessUnit u, double[][] a, double[][] b, double[] centre, Material material) {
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
    private static double[][] across(double x0, double y0, double x1, double y1, double z) {
        return new double[][]{{x0, y0, z}, {x1, y0, z}, {x1, y1, z}, {x0, y1, z}};
    }

    /** The corners of a level rectangle at {@code y}: x from x0 to x1, z from z0 to z1. */
    private static double[][] level(double x0, double z0, double x1, double z1, double y) {
        return new double[][]{{x0, y, z0}, {x1, y, z0}, {x1, y, z1}, {x0, y, z1}};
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

    /**
     * A vertical box face's weather hoods: rows of hoods across x from {@code x0} to {@code x1}, each over its dark slot, on
     * the face at {@code z} facing {@code sign} along z, from {@code y0} to {@code y1}.
     */
    private static void hoods(ProcessUnit u, double x0, double x1, double y0, double y1, double z, int sign) {
        int rows = Math.max(2, (int) Math.floor((y1 - y0) / .5));
        double pitch = (y1 - y0) / rows;
        for (int k = 0; k < rows; k++) {
            double yt = y1 - k * pitch - .05, yb = yt - .55 * pitch;
            u.box(new double[]{x0, yb, Math.min(z, z + sign * .01)}, new double[]{x1, yt, Math.max(z, z + sign * .01)}, Material.OPENING, false);
            u.box(new double[]{x0 - .02, yt - .06, Math.min(z, z + sign * .18)}, new double[]{x1 + .02, yt + .02, Math.max(z, z + sign * .18)}, Material.MOTOR_PLAIN, false);
        }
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
    private static void radiatorCore(ProcessUnit u, double[] lo, double[] hi, double headerLength) {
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
        firstRail[1] = finLo[1] + .07;
        lastRail[1] = finHi[1] - .07;
        u.box(finLo, firstRail, Material.AC_PLENUM, false);
        u.box(lastRail, finHi, Material.AC_PLENUM, false);
        finLo[1] = firstRail[1];
        finHi[1] = lastRail[1];
        finLo[2] += RADIATOR_RECESS;
        u.box(finLo, finHi, Material.AC_FINS, false);
    }

    /** A vertical radiator on the free end, with fans and guards outside the recessed coil face. */
    private static void engineRadiator(ProcessUnit u, double x, double half, double width, double deck, double top,
                                       double front, double back, boolean medium) {
        double headerWidth = .11 * width;
        radiatorCore(u, new double[]{x - half, deck, front}, new double[]{x + half, top, back}, headerWidth);
        double faceWidth = 2 * (half - headerWidth);
        int columns = Math.max(1, (int) Math.round(width / 1.4));
        int rows = medium ? 2 : 1;
        double pitchX = faceWidth / columns, pitchY = (top - deck) / rows;
        double radius = .42 * Math.min(pitchX, pitchY);
        for (int row = 0; row < rows; row++)
            for (int col = 0; col < columns; col++) {
                double fx = x - faceWidth / 2 + pitchX * (col + .5);
                double fy = deck + pitchY * (row + .5);
                var at = Frame.of(new double[]{fx, fy, 0}, 2, -1);
                u.radiatorFan(at, radius, -front + .1, .1 + RADIATOR_RECESS);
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

    /** The inline engine's inclined casting, with head covers and exhaust runners in the same frame. */
    private static double[] engineInlineBlock(ProcessUnit u, double x, double width, double crank, double top,
                                               double start, double end, int cylinders, double pipeRadius) {
        double sn = DeterministicMath.sin(CYLINDER_BANK_ANGLE), cs = DeterministicMath.cos(CYLINDER_BANK_ANGLE);
        double[] root = {x, crank, 0}, up = {sn, cs, 0}, across = {cs, -sn, 0};
        double rise = top - crank, deckRise = rise - .065 * width;
        var shoulder = plus(root, up, rise - .15 * width);
        var deck = plus(root, up, deckRise);
        double lowerHalf = .38 * width, headHalf = .28 * width;
        var nearShoulder = plus(shoulder, across, lowerHalf);
        double z0 = start + .09, z1 = end - .09;
        u.extrude(List.of(new double[]{x - lowerHalf, crank - .01}, new double[]{x + lowerHalf, crank - .01},
                nearShoulder, plus(deck, across, headHalf), plus(deck, across, -headHalf),
                plus(shoulder, across, -lowerHalf)), z0, z1, Material.MACHINE);
        u.solids.add(Solid.box(new double[]{x - .30 * width, crank, z0}, new double[]{x + .30 * width, nearShoulder[1], z1}));
        var body = plus(root, up, deckRise / 2);
        body[2] = (z0 + z1) / 2;
        u.solids.add(Solid.block(body, times(across, headHalf), times(up, deckRise / 2), new double[]{0, 0, (z1 - z0) / 2}));

        var exhaust = plus(root, up, rise - .10 * width);
        var header = plus(exhaust, across, -.425 * width);
        var runnerRoot = plus(exhaust, across, -.26 * width);
        var runnerDirection = times(across, -1);
        double pitch = (end - start - .4) / cylinders;
        engineHeadCovers(u, deck, up, across, .208 * width, .105 * width, start, pitch, cylinders);
        var pipework = u.mesh.pipework();
        for (int k = 0; k < cylinders; k++) {
            double z = start + .2 + pitch * (k + .5);
            var runner = new Frame(new double[]{runnerRoot[0], runnerRoot[1], z}, runnerDirection, new double[]{0, 0, 1});
            pipework.prism(runner, .6 * pipeRadius, 0, .165 * width, 8, Material.PIPE);
        }
        return header;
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

    /** A raised sheet-metal jacket around the exhaust header or pair of headers, clear of the turbo takeoff. */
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
     * An engine with an upright radiator at the free end (front). Medium-speed sets are taller and longer, with two
     * rows of fans. The inline engine has one inclined bank and low head covers. V engines have two inclined banks.
     * The heads feed the round exhaust headers. At the shaft end the
     * turbocharger (two from 15 MW) sits above the flywheel housing, with the exhaust flange on top and the coupling behind.
     */
    private void buildEngine(ProcessUnit u) {
        var pipework = u.mesh.pipework();
        var m = model(u.shape);
        var law = new PrimeMover(m);
        boolean medium = m.speed() <= 750;
        double s = DeterministicMath.cbrt(m.power() / 1e6), length = (medium ? 4.8 : 3.8) * s, width = 1.65 * s, height = (medium ? 2.3 : 2.0) * s;
        double frame = .1 + .08 * s, deck = PLINTH + frame;
        boolean vee = m.cylinders() > 10;
        int banks = vee ? 2 : 1, perBank = m.cylinders() / banks;
        double half = width / 2 + .15;
        // Retain the frame datum of the former side cooler so the fuel and shaft blocks stay put at every heading.
        double left = half + (medium ? .5 + .8 * width : 0);
        double ax = ProcessUnit.centre(left + .12);
        if (medium) u.framePoints.add(new double[]{ax - left - .1, 0, 0});
        double ys = Math.ceil(deck + .35 * height - .5) + .5;
        double zr0 = .3, zr1 = zr0 + (medium ? .7 : .25 * width + .2), zb0 = zr1 + .3;
        engineRadiator(u, ax, half, width, deck, deck + 1.05 * height, zr0, zr1, medium);
        double zb1 = (medium ? .5 : zb0) + length;
        double crank = ys + (vee ? .05 : .15) * height, blockTop = deck + height;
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
        double[][] manifold = new double[banks][];
        if (vee) {
            // A narrow casting between the banks leaves the head covers and pipes exposed.
            u.box(new double[]{ax - .19 * width, crank - .02, zb0 + .08},
                    new double[]{ax + .19 * width, crank + .40 * (blockTop - crank), zb1 - .08}, Material.MOTOR_PLAIN, true);
            for (int b = 0; b < banks; b++) {
                int side = b == 0 ? -1 : 1;
                manifold[b] = new double[]{ax + side * headerOffset, headerY};
                engineCylinderBank(u, ax, width, crank, blockTop, zb0, zb1, perBank, side, manifold[b], rm);
            }
        } else {
            manifold[0] = engineInlineBlock(u, ax, width, crank, blockTop, zb0, zb1, perBank, rm);
        }

        // The turbochargers on a carrier above the shaft end, with the exhaust connection above.
        double rt = (twin ? .1 : .14) * width, yt = blockTop + .19 * width + .21 * width;
        double zt = Math.floor(zb1 - rt - .65) + .5;
        double jacketX = vee ? ax : manifold[0][0], jacketY = vee ? headerY : manifold[0][1];
        double jacketHalf = vee ? headerOffset + .082 * width : .138 * width;
        engineExhaustJacket(u, jacketX, jacketY, width, jacketHalf, zb0 + .18, zt - .24 * width);
        double discharge = Math.max(.08, law.stackDiameter() / 2);
        double[] turbines = twin ? new double[]{ax - headerOffset, ax + headerOffset} : new double[]{ax};
        double carrier = (twin ? .21 : .10) * width, carrierBase = blockTop - .23 * (blockTop - crank);
        u.box(new double[]{ax - .36 * width, carrierBase, zt - .64 * rt},
                new double[]{ax + .36 * width, carrierBase + .09 * width, zt + .64 * rt}, Material.STEELWORK, true);
        u.box(new double[]{ax - carrier, carrierBase + .08 * width, zt - .55 * rt},
                new double[]{ax + carrier, yt - .71 * rt, zt + .55 * rt}, Material.MOTOR_PLAIN, true);
        for (int k = 0; k < turbines.length; k++) {
            int outward = twin && k == 0 ? -1 : 1;
            double chargeInlet = vee ? crank + .45 * (blockTop - crank) : blockTop - .22 * width;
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
        for (int b = 0; b < banks; b++) {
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
                double branchRadius = (vee ? .70 : .82) * rm;
                u.smoothPipe(branchRadius, sides, new double[]{mx, my, zt}, new double[]{mx, exhaustInlet, zt},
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

    /**
     * A gas turbine package (owner review G1 to G5): from the front, its stack on a rectangular-to-round transition over the
     * exhaust plenum (with the coil: the HRSG casing, taller than the package, its headers on top carrying FEEDWATER and
     * STEAM, an expanding inlet duct behind it); the turbine: an enclosure with louvred sides and roof fans, or a
     * heavy-duty frame's open casing (the diffuser widening into the plenum, the turbine, the ring of combustor cans, the
     * narrower compressor, its split flange and bolt row) with its inlet plenum at the compressor's front and its raised
     * filter house on a vertical inlet duct with its silencer; an enclosure's filter house on its roof over the compressor
     * end. Every filter house shows its weather hoods. The coupling at the back. Its sizes go by the cube root of its power
     * over 30 MW; its shaft lies at its generator's height.
     */
    private void buildTurbine(ProcessUnit u) {
        var m = model(u.shape);
        var law = new PrimeMover(m);
        boolean heavy = m.name().startsWith("HD"), coil = coil(u.shape);
        double s = DeterministicMath.cbrt(m.power() / 3e7), length = 6 * s + 3.5, width = 2.4 * s + 1.2, height = 2.6 * s + 1.4;
        double rs = Math.max(.2, law.stackDiameter() / 2), deck = PLINTH + .2, rc = .38 * width;
        double top = deck + height, filterTop = top + .6 * height;
        // The shaft at its generator's height (owner review T1), above the diffuser's or the enclosure's floor.
        double own = Math.ceil(deck + (heavy ? 1.2 * rc + .05 : .3 * height) - .5) + .5;
        double generator = ProcessUnit.generatorShaft(Motor.generatorRatingFor(m.power()) / 1e3, poles(m.speed()));
        double ys = Double.isNaN(generator) ? own : Math.max(own, generator);
        // The plenum (the HRSG casing with the coil) at the front, the stack over its front end.
        double dh = coil ? Math.max(.65 * width, rs + .35) : Math.max(.55 * width, rs + .3);
        double half = Math.max(dh, .55 * width) + .15, ax = ProcessUnit.centre(half + .12);
        double hz = rs + .25, zs = Math.ceil(hz + .2 - .5) + .5, zp0 = zs - hz;
        double zp1 = coil ? zs + hz + Math.max(4, 1.5 * rs + 2) : zs + hz + Math.max(.4, .2 * rs);
        // The package's top: an enclosure's filter house, or a heavy frame's raised one (below); the HRSG casing stands clear above it.
        double packageTop = heavy ? ys + 1.1 * rc + Math.max(2, .5 * height) + .7 * height : filterTop;
        double plenumTop = coil ? Math.max(packageTop + Math.max(1.5, .4 * height), deck + 2.4 * hz) : Math.max(deck + .8 * height, Math.max(deck + 2 * hz, heavy ? ys + 1.2 * rc + .1 : 0));
        u.box(new double[]{ax - dh, deck, zp0}, new double[]{ax + dh, plenumTop, zp1}, Material.HEATER, true);
        // The stack (owner review G1): about four enclosure heights over the deck (HD-300: 30 m), on its transition.
        double y1 = plenumTop + 1.2 * rs, stackTop = Math.max(deck + 4.2 * height, y1 + Math.max(6, 4 * rs)), hx = Math.min(dh - .05, 1.4 * rs);
        double[] mid = {ax, (plenumTop + y1) / 2, zs};
        loft(u, level(ax - hx, zs - hz + .05, ax + hx, zs + hz - .05, plenumTop), level(ax - .72 * rs, zs - .72 * rs, ax + .72 * rs, zs + .72 * rs, y1), mid, Material.HEATER);
        u.solids.add(Solid.box(new double[]{ax - hx, plenumTop, zs - hz}, new double[]{ax + hx, y1, zs + hz}));
        stack(u, ax, zs, rs, y1 - .1, stackTop, 0);
        // With the coil: the expanding inlet duct from the turbine's exhaust to the casing.
        double zg0 = zp1, mouthTop = heavy ? ys + 1.25 * rc : top, mouthHalf = heavy ? .6 * width : width / 2;
        if (coil) {
            double inlet = Math.max(1.5, .6 * height);
            zg0 = zp1 + inlet;
            loft(u, across(ax - dh, deck, ax + dh, plenumTop, zp1), across(ax - mouthHalf, deck, ax + mouthHalf, mouthTop, zg0), new double[]{ax, (deck + plenumTop) / 2, (zp1 + zg0) / 2},
                    Material.HEATER);
            u.solids.add(Solid.box(new double[]{ax - dh, deck, zp1}, new double[]{ax + dh, plenumTop, zg0}));
        }
        double zg1 = zg0 + length, zf0 = zg1 - .45 * length;
        // The fuel connection's row: the package's middle; a heavy frame's over its compressor (below).
        double fuelZ = Math.floor((zg0 + zg1) / 2) + .5;
        if (heavy) {
            var along = Frame.of(new double[]{ax, ys, 0}, 2, 1);
            int n = ProcessUnit.sides(2 * rc);
            double zt0 = zg0 + .22 * length, zt1 = zg0 + .38 * length, zc1 = zg0 + .52 * length, zi0 = zg1 - .2 * length;
            // The package's middle lies in the combustors' ring (its solid 1.45 rc across the half width's 1.32 rc), so a heavy
            // frame's fuel comes in over the compressor (0.75 to 0.62 rc): HD-300's 0.8 m neck met the ring (lane fixes 0.25.0).
            fuelZ = Math.floor((zc1 + .2 * rc + zi0) / 2) + .5;
            // The exhaust diffuser widening forward into the plenum, the turbine, the combustors' section, the narrower compressor.
            u.mesh.frustum(along, 1.15 * rc, rc, zg0, zt0, n, Material.MACHINE);
            u.mesh.prism(along, rc, zt0, zt1, n, Material.MACHINE);
            u.mesh.annulus(along, .9 * rc, rc, zt1, n, 1, Material.MACHINE);
            u.mesh.prism(along, .9 * rc, zt1, zc1, n, Material.MACHINE);
            u.mesh.annulus(along, .75 * rc, .9 * rc, zc1, n, 1, Material.MACHINE);
            u.mesh.frustum(along, .75 * rc, .62 * rc, zc1, zi0, n, Material.MACHINE);
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zg0, zi0, 1.15 * rc, 0));
            // The split flange along both sides at the shaft, its bolt row on top.
            double th = .08 + .04 * s, e = .1 * rc, stud = .03 + .01 * s;
            double[][] runs = {{zg0, 1.15 * rc, zt0, rc}, {zt0, rc, zt1, rc}, {zt1, .9 * rc, zc1, .9 * rc}, {zc1, .75 * rc, zi0, .62 * rc}};
            for (int side = -1; side <= 1; side += 2)
                for (var run : runs) {
                    ProcessUnit.ledge(u.mesh, ax, side, run[0], run[1], run[2], run[3], ys - th / 2, ys + th / 2, e, true, true, Material.MACHINE);
                    int studs = Math.max(1, (int) Math.floor((run[2] - run[0]) / .35));
                    for (int k = 0; k < studs; k++) {
                        double t = (k + .5) / studs, z = run[0] + (run[2] - run[0]) * t, x = ax + side * (run[1] + (run[3] - run[1]) * t + .55 * e);
                        u.mesh.box(new double[]{x - stud, ys + th / 2, z - stud}, new double[]{x + stud, ys + th / 2 + 2 * stud + .02, z + stud}, Mesh.ALL_FACES & ~4, Material.BOLT);
                    }
                }
            // The ring of combustor cans, angled out towards the compressor (the lowest ones behind the base left out).
            int cans = (int) Math.max(8, Math.min(14, Math.round(6 + 3.7 * s)));
            double zc = zt1 + .25 * (zc1 - zt1), rk = .13 * rc, lk = .55 * rc, beta = Math.toRadians(55);
            for (int k = 0; k < cans; k++) {
                double phi = 2 * Math.PI * (k + .5) / cans, cx = DeterministicMath.cos(phi), cy = DeterministicMath.sin(phi);
                if (cy < -.35) continue;
                double[] dir = {cx * DeterministicMath.sin(beta), cy * DeterministicMath.sin(beta), DeterministicMath.cos(beta)}, t = {-cy, cx, 0};
                var can = new Frame(new double[]{ax + .82 * rc * cx, ys + .82 * rc * cy, zc}, dir, t);
                u.mesh.cylinder(can, rk, 0, lk, 8, Material.MACHINE);
                u.mesh.cylinder(can, 1.2 * rk, lk, lk + .06 + .02 * s, 8, Material.FLANGE);
            }
            u.solids.add(Solid.rod(new double[]{ax, ys, 0}, 2, zt1, zc1 + .2 * rc, 1.45 * rc, 0));
            u.box(new double[]{ax - width / 2, deck, zg0}, new double[]{ax + width / 2, ys - .8 * rc, zi0}, Material.STEELWORK, true);
            // The inlet plenum at the compressor's front; the vertical inlet duct with its silencer up to the raised filter house.
            double pt = ys + 1.1 * rc;
            u.box(new double[]{ax - .5 * width, deck, zi0}, new double[]{ax + .5 * width, pt, zg1}, Material.MACHINE, true);
            double dz = .4 * (zg1 - zi0), zd = (zi0 + zg1) / 2, fy0 = pt + Math.max(2, .5 * height), fy1 = fy0 + .7 * height;
            u.box(new double[]{ax - .3 * width, pt, zd - dz}, new double[]{ax + .3 * width, fy0, zd + dz}, Material.TOWER_PANEL, true);
            double sm = (pt + fy0) / 2;
            u.box(new double[]{ax - .3 * width - .08, sm - .4, zd - dz - .08}, new double[]{ax + .3 * width + .08, sm + .4, zd + dz + .08}, Material.MOTOR_PLAIN, false);
            u.box(new double[]{ax - .55 * width, fy0, zf0}, new double[]{ax + .55 * width, fy1, zg1}, Material.TOWER_PANEL, true);
            hoods(u, ax - .5 * width, ax + .5 * width, fy0 + .15, fy1 - .1, zf0, -1);
            for (int side = -1; side <= 1; side += 2) {
                double xp = ax + side * .5 * width;
                u.box(new double[]{xp - .1, deck, zf0 + .05}, new double[]{xp + .1, fy0, zf0 + .25}, Material.STEELWORK, true);
            }
            // The fuel gas module on the right beside the combustors.
            double zn = Math.floor((zg0 + zg1) / 2) + .5;
            u.box(new double[]{ax + rc + .2, ys - .5, zn - .45}, new double[]{ax + width / 2, ys + .5, zn + .45}, Material.MACHINE, true);
        } else {
            // The enclosure, louvre bars over its vents, its roof fans; the filter house on its roof over the compressor end.
            u.box(new double[]{ax - width / 2, deck, zg0}, new double[]{ax + width / 2, top, zg1}, Material.MACHINE, true);
            for (int side = -1; side <= 1; side += 2) {
                double xf = ax + side * width / 2;
                for (double zl = zg0 + .6; zl < zg1 - .6; zl += 1.2)
                    for (int k = 0; k < 4; k++) {
                        double yb = deck + .3 * height + k * .1 * height;
                        u.box(new double[]{Math.min(xf, xf + side * .06), yb, zl - .3}, new double[]{Math.max(xf, xf + side * .06), yb + .04, zl + .3}, Material.MOTOR_PLAIN, false);
                    }
            }
            int fans = length > 7 ? 2 : 1;
            double rf = Math.min(.5, .1 * width + .15);
            for (int k = 0; k < fans; k++) {
                double fz = zg0 + (zf0 - zg0) * (k + 1) / (fans + 1);
                var f = Frame.of(new double[]{ax - .2 * width, 0, fz}, 1, 1);
                int n = ProcessUnit.sides(2 * rf);
                u.mesh.ring(f, rf, rf + .05, top, top + .3, n, 2, Material.AC_RING);
                u.grilledFan(f, rf, top + .3, .2, n, ProcessUnit.FAN_SPEED);
                u.solids.add(Solid.rod(new double[]{ax - .2 * width, 0, fz}, 1, top, top + .3, rf + .05, 0));
            }
            u.box(new double[]{ax - .55 * width, top, zf0}, new double[]{ax + .55 * width, filterTop, zg1}, Material.TOWER_PANEL, true);
            hoods(u, ax - .5 * width, ax + .5 * width, top + .15, filterTop - .1, zf0, -1);
        }
        // The coil's headers across the casing's top, each carrying its nozzle: steam at the hot end, feed water at the cold end.
        if (coil) {
            double steam = designSteam(m);
            double so = steamNozzle(m);
            double wo = PipeSizes.od(Math.sqrt(4 * steam / 1000 / WATER_SPEED / Math.PI), .05, .4);
            double rh = Math.max(Math.max(so, wo) / 2 + .06, .18);
            double cold = Math.ceil(zs + hz + rh + .05 - .5) + .5, hot = Math.floor(zp1 - .6) + .5;
            if (hot - cold < 2) hot = cold + 2;
            for (double zh : new double[]{cold, hot}) {
                u.mesh.pipework().cylinder(Frame.of(new double[]{0, plenumTop + rh, zh}, 0, 1), rh, ax - .7 * dh, ax + .7 * dh, ProcessUnit.sides(2 * rh), Material.PIPE);
                u.solids.add(Solid.rod(new double[]{0, plenumTop + rh, zh}, 0, ax - .7 * dh, ax + .7 * dh, rh, 0));
            }
            up(u, Role.STEAM, ax, hot, plenumTop + 2 * rh - .02, so);
            up(u, Role.FEEDWATER, ax, cold, plenumTop + 2 * rh - .02, wo);
        }
        // The fuel connection on the right, near the middle (a heavy frame's over its compressor).
        side(u, Role.FUEL, ax + width / 2, ys, fuelZ, fuelNozzle(m));
        // The coupling at the back; the base on its plinth.
        // The load shaft turning in its open guard (owner: visible turning parts), then the half coupling under its guard.
        double shaft = ProcessUnit.shaftRadius(m.power() / 1e3, m.speed()), zl = zg1 + .6 + .2 * s, face = Math.ceil(zl + .2 + shaft - 1e-9);
        u.loadShaft(ax, ys, zg1, zl, shaft, deck, ProcessUnit.shown(m.speed()));
        u.coupling(ax, ys, zl, face, 1, shaft, deck, ProcessUnit.shown(m.speed()), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
        u.box(new double[]{ax - half, PLINTH, zp0 - .05}, new double[]{ax + half, deck, face - .2}, Material.STEELWORK, true);
        u.driverBase(ax - half - .1, ax + half + .1, zp0 - .15, face - .1, PLINTH, 0);
    }
}

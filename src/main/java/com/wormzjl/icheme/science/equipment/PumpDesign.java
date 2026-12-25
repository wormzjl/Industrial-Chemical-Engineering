package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.List;

/**
 * A centrifugal pump casing by its design point ({@link #build}; batch 2026-11-03-rotating-machinery, W4):
 * rated flow, rated head and speed class (2 or 4 poles). Its discharge carries the flow at 3 m/s; its impeller follows
 * the head and the speed. API 610 OH2 up to a {@link ProcessUnit#OH2_MAX} discharge, BB2 radially split between bearings above, both nozzles on top, up to
 * 0.6 m; a pump of more than one stage ({@link UnitRatings#stages}: over 300 m) a BB5 barrel at every bore ({@link #barrelPump}). It has no motor of its own: its shaft end takes a driver through a shaft block (owner decision D4). Its plinth
 * stands at grade; the constructor's Up (the placement offset; a pump has no support size) lifts it onto a deck. A pump saved before its design point takes the datasheet's
 * values of its discharge (decision A3): the flow at 3 m/s, 100 m, 2 poles.
 */
final class PumpDesign extends UnitDesign {
    /** The pump's heads, m, and the least flow, m³/h. */
    static final double MIN_HEAD = 5, MAX_HEAD = UnitRatings.PUMP_MAX_HEAD, MIN_FLOW = 1;
    /**
     * The low OH2's stack under its casing, m (batch 2026-12-01-equipment-visual-refinements, owner "A: only the 50 mm OH2
     * drops"): a channel baseplate 0.1 m deep, a 25 mm grout line and at least a 0.1 m foundation, a real pump
     * foundation's 0.15 to 0.3 m over grade at its low end.
     */
    static final double THIN_PLATE = .1, THIN_GROUT = .025, LEAST_FOUNDATION = .1;

    /**
     * Whether an OH2 whose casing reaches {@code reach} m under its shaft (the scroll's bottom and its clearance to the
     * baseplate) stands with its shaft on the first cell centre, 0.5 m: its thin stack ({@link #THIN_PLATE}) fits under
     * it. Reach 0.81 di + 0.05 up to 0.275 m: an impeller to 0.278 m, which only the 50 mm discharge has (its least
     * impeller 0.24 m), to 97 m of head at 2 poles and 24 m at 4. The pump then draws at most 8 kW, so its motor (11 kW or
     * less) stands at grade with its shaft at 0.5 m too.
     */
    static boolean lowShaft(double reach) {
        return .5 - reach - THIN_PLATE - THIN_GROUT >= LEAST_FOUNDATION - 1e-9;
    }

    /** A pump saved before its design point: its head, m, and its poles (decision A3). */
    static final double DEFAULT_HEAD = 100;
    static final int DEFAULT_POLES = 2;

    PumpDesign() {
        // maxSize: The largest discharge whose suction, one size larger (ProcessUnit.pumpSuction), is a pipe's largest.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements).
        // Layout 4: the 50 mm OH2 to 97 m (2 poles) on a thin foundation with its shaft at 0.5 m (lowShaft, same batch).
        // Layout 5: the service case at the shaft end, on the machine (batch 2026-12-01-equipment-visual-refinements, case placement).
        // sizeStep: A notional step; the sizes are the list ({@link #sizes()}: UnitRatings.PUMP_DISCHARGES).
        // Layout 6: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(ProcessUnit.SUCTION_STEP, .6, ProcessUnit.SUCTION_STEP,
                1, 1,
                0, 0,
                Orientation.HORIZONTAL, "pump_discharge", null, null, true,
                6));
    }

    /** The discharges: 50, 65, 80, 100 and 125 mm, then the 0.05 m grid to 0.6 m ({@link UnitRatings#PUMP_DISCHARGES}). */
    @Override
    public List<Double> sizes() {
        return UnitRatings.PUMP_DISCHARGES;
    }

    /** The nearest discharge; halfway between two, the larger, as the 0.05 m grid's rounding gave (0.325 m snaps to 0.35). */
    @Override
    public double snap(double size) {
        if (!Double.isFinite(size)) return minSize();
        double best = minSize();
        for (double d : UnitRatings.PUMP_DISCHARGES) if (Math.abs(d - size) < Math.abs(best - size) + 1e-9) best = d;
        return best;
    }

    @Override
    public double step(double size, int steps) {
        return MachineDuty.step(UnitRatings.PUMP_DISCHARGES, size, steps);
    }

    /** The constructor's first pump, 0.35 m: the middle of the 0.05 m grid it offered before 65, 80 and 125 mm joined it. */
    @Override
    public double startSize() {
        return .35;
    }

    @Override
    public boolean hasDuty() {
        return true;
    }

    @Override
    public MachineDuty duty(double size, int length) {
        return MachineDuty.pump(UnitRatings.pumpFlow(size), DEFAULT_HEAD, DEFAULT_POLES);
    }

    @Override
    public double size(MachineDuty duty) {
        return UnitRatings.pumpDischarge(duty.flow());
    }

    @Override
    void checkDuty(MachineDuty duty) {
        if (!(duty.flow() >= MIN_FLOW && duty.flow() <= UnitRatings.pumpFlow(maxSize()) + 1e-6))
            throw new IllegalArgumentException("A pump's rated flow is " + MIN_FLOW + " to " + whole(UnitRatings.pumpFlow(maxSize())) + " m³/h, not " + duty.flow());
        if (!(duty.head() >= MIN_HEAD && duty.head() <= MAX_HEAD)) throw new IllegalArgumentException("A pump's rated head is 5 to 3,000 m, not " + duty.head());
        if (duty.poles() != 2 && duty.poles() != 4) throw new IllegalArgumentException("A pump runs at 2 or 4 poles, not " + duty.poles());
        if (duty.polytropicHead() != 0 || duty.power() != 0 || duty.steam() != null || duty.exhaust() != 0 || duty.drive() != MachineDuty.Drive.FIXED)
            throw new IllegalArgumentException("A pump's design point is its flow, head and speed");
    }

    /** The head's steps, m: the R10 numbers from 5 to 3,000 m, and 300 m, one stage's top (WP7 step 2). */
    static final List<Double> HEADS = heads();

    private static List<Double> heads() {
        var out = new ArrayList<>(MachineDuty.series(MIN_HEAD, MAX_HEAD));
        if (!out.contains(UnitRatings.PUMP_STAGE_HEAD)) out.add(UnitRatings.PUMP_STAGE_HEAD);
        out.sort(null);
        return List.copyOf(out);
    }

    /** Flow and head step along the R10 numbers, to the largest discharge's flow and to 3,000 m with 300 m kept ({@link #HEADS}). */
    @Override
    public MachineDuty step(MachineDuty duty, String setting, int steps) {
        return switch (setting) {
            case "flow" -> MachineDuty.pump(MachineDuty.step(MachineDuty.series(MIN_FLOW, UnitRatings.pumpFlow(maxSize())), duty.flow(), steps), duty.head(), duty.poles()).withBaseSpeed(duty.baseSpeed());
            case "head" -> MachineDuty.pump(duty.flow(), MachineDuty.step(HEADS, duty.head(), steps), duty.poles()).withBaseSpeed(duty.baseSpeed());
            case "base_speed" -> duty.withBaseSpeed(Math.clamp(UnitDesign.designSpeed(EquipmentShape.Kind.PUMP,duty)+steps*100,300,com.wormzjl.icheme.science.machine.Motor.MAXIMUM_RPM));
            default -> duty;
        };
    }

    @Override
    public Line held(EquipmentShape shape) {
        var duty = shape.duty();
        return new Line("pump_flow", whole(duty.flow()), whole(duty.head()), whole(UnitRatings.pumpPower(duty)));
    }

    @Override
    public String variant(EquipmentShape shape) {
        return UnitRatings.stages(shape.duty().head()) > 1 ? ".barrel" : shape.diameter() > ProcessUnit.OH2_MAX + 1e-9 ? ".split" : "";
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter();
        var duty = shape.duty();
        var lines = new ArrayList<>(List.of(new Line("pump", size(d), size(ProcessUnit.pumpSuction(d))),
                new Line("pump_duty", whole(duty.flow()), whole(duty.head()), whole(duty.speed()), whole(UnitRatings.pumpPower(duty)))));
        // A pump of more than one stage: its stages and each one's head (a pump of one stage keeps its two lines).
        int stages = UnitRatings.stages(duty.head());
        if (stages > 1) lines.add(new Line("pump_stages", stages, whole(duty.head() / stages)));
        return List.copyOf(lines);
    }

    /**
     * An API 610 OH2 pump (owner decision M2 2026-10-17; {@code MACHINES_HEATERS_SURVEY.md}) on its baseplate, its shaft
     * along z through a cell centre at height y. From the front: the pump's suction flange on a short cast bell; the
     * volute, its scroll growing from 0.52 to 0.9 impeller diameters round a hub, a rib along its crown, its throat turning
     * up into the cast discharge neck on the casing's centre line; the heavy cover on its joint ring, its studs on its face;
     * the bearing bracket with a window each side showing the seal chamber and gland; the bearing housing (oil sump in
     * front with its constant-level oiler, finned behind, its bolted end cover, a vent on top); the shaft end, its half
     * coupling under a half-round guard on a block face, where a shaft block joins the driver (batch
     * 2026-11-03-rotating-machinery, owner decision D4). The casing stands on its centreline feet on short pedestals (API
     * 610 allows no foot under the bearing housing). From 0.1 m a seal pot (API 682 plans 52/53) stands on its stand beside
     * the bracket, from 0.15 m a plan 11 flush line runs from the discharge neck to the gland, clamped to the casing foot.
     * The baseplate's drain-rim deck stands on a grout line on a chamfered concrete block, which rises to bring the
     * baseplate up under the casing:
     * the shaft's height is the suction line's. The 50 mm OH2 whose casing clears a thin channel baseplate on a thin
     * foundation stands with its shaft at 0.5 m on them instead ({@link #lowShaft}). Where a line runs {@link ProcessUnit#pairRun} or more from the pump to its block face,
     * the pump's flange and the line's meet at the casting ({@link ProcessUnit#pumpNozzle}). The fins, rib, studs, rims and channels
     * are baked into the pump's sprites ({@code tools/pump-sprites}, the cooling tower's way). Sizes follow the discharge d
     * (the rated flow at 3 m/s): suction {@link ProcessUnit#pumpSuction}, impeller from the rated head and speed ({@link #impeller}),
     * at least 0.18 + 1.2 d.
     */
    @Override
    void build(ProcessUnit u) {
        var pipework = u.mesh.pipework();
        if (UnitRatings.stages(u.shape.duty().head()) > 1) {
            barrelPump(u);
            return;
        }
        if (u.shape.diameter() > ProcessUnit.OH2_MAX + 1e-9) {
            betweenBearingsPump(u);
            return;
        }
        double d = u.shape.diameter(), s = ProcessUnit.pumpSuction(d), di = impeller(u, .18 + 1.2 * d);
        double rh = .42 * di, rv0 = .52 * di, rv1 = .9 * di, width = .4 * di + .06, joint = .7 * di, tj = .04 + .05 * di;
        double plate = .2 + .1 * di, grout = .04;
        double rb = .08 + .22 * di, lb = .3 + .6 * di, lk = .2 + .3 * di, shaft = .03 + .05 * di, rs = pumpShaft(u);
        // Keep the established port clearances; the shared nozzle mesh draws the flange at the connection face.
        double ts = 1.3 * PipeSizes.flangeThickness(s), td = 1.3 * PipeSizes.flangeThickness(d);
        double bell = .08 + .7 * s, pot = d >= .1 ? .07 + .1 * d : 0;
        double half = Math.max(rv1 + .14, pot > 0 ? .6 * di + 2 * pot + .11 : 0), base = half + .12;
        double a = ProcessUnit.centre(base);
        // Heights. The baseplate's top stands 0.05 + 0.1 di under the scroll's bottom, so the pedestals stay short. A casing
        // that clears a thin channel baseplate on its grout and a thin foundation with the shaft on the first cell centre
        // stands there ({@link #lowShaft}), a 50 mm discharge only (owner A; the 65 and 80 mm casings of batch
        // 2026-12-04-test-world-pump-control, whose motors may pass 11 kW, keep the deep baseplate). Any other: the shaft on the lowest cell centre whose casing clears the deep
        // drain-rim baseplate on a 0.15 m block; the block rises to bring the baseplate up under it.
        double low = (rv0 + rv1) / 2, reach = low + .05 + .1 * di, y, plinth;
        if (d <= .05 + 1e-9 && lowShaft(reach)) {
            plate = THIN_PLATE;
            grout = THIN_GROUT;
            y = .5;
            plinth = y - reach - plate - grout;
        } else {
            y = Math.max(.5, Math.ceil(.15 + .04 + plate + .06 + rv1 - .5) + .5);
            plinth = Math.max(.15, y - low - .05 - .1 * di - plate - .04);
        }
        double top = plinth + grout + plate;
        // Along z: the line, the suction bell, the casing (its middle on a cell centre, the discharge's line), the cover, the
        // bracket, the bearing housing, the shaft end under its guard to the coupling face on a block face.
        double zc = Math.ceil(.25 + ts + bell + .3 * width - .5) + .5, z0 = zc - width / 2, z1 = zc + width / 2, zh = zc - .3 * width, zs = zh - bell;
        double zk = z1 + tj, zb0 = zk + lk, zb1 = zb0 + lb, coupling = Math.ceil(zb1 + .2 + rs - 1e-9), seal = zk + .45 * lk;
        var f = Frame.of(new double[]{a, y, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * rv1), nb = ProcessUnit.sides(2 * rb);
        // The suction bell, the volute and its hub, the cover on its joint ring.
        // The hub's front is recessed round the bell where 50 mm and more of it show; round a wider bell it is flush, 3 mm
        // behind the scroll's front. It reaches under the scroll's wall and into the bell, whose corners are others.
        double root = .43 * s + .04;
        boolean recessed = rh - root >= .05;
        double hub = recessed ? zh : z0 + .003;
        u.mesh.frustum(f, .5 * s + .04, root, zs, hub, n, Material.PUMP_CASTING);
        u.mesh.annulus(f, 0, .5 * s + .04, zs, n, -1, Material.PUMP_CASTING);
        // The scroll starts and ends inside the discharge's throat, half width hx, half depth hz, up to where the scroll's
        // chamfer starts at its end: its cut ends never show (owner 2026-12-22, on the step beside the neck: "what is this").
        double hx = .6 * d + .03, hz = .5 * width + .004, throat = y + rv1 - .3 * (rv0 - rh);
        u.scroll(a, y, z0, z1, recessed ? zh : z0, rh, rv0, rv1, Math.min(.45, (hx - .01) / rv0), Math.min(.1, (hx - .01) / rv1), Material.PUMP_CASTING, Material.PUMP_VOLUTE);
        u.mesh.prism(f, rh, hub, z1, n, Material.PUMP_CASTING);
        if (1.04 * rh > .9 * root) u.mesh.annulus(f, .9 * root, 1.04 * rh, hub, n, -1, Material.PUMP_CASTING);
        u.mesh.annulus(f, 0, joint, z1, n, -1, Material.PUMP_CASTING);
        u.mesh.band(f, joint, joint, z1, zk, n, Material.PUMP_JOINT);
        u.mesh.disc(f, joint, zk, n, 1, Material.PUMP_DISC);
        // The bracket, windowed each side over the seal chamber, its gland and the shaft turning with its seal's collar.
        double coverFace = zk - u.mesh.pumpCoverInset(joint);
        u.bracket(f, .5 * di, rb + .03, coverFace, zb0, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .27 * di, coverFace, seal, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .2 * di, seal, seal + .05, n, Material.FLANGE);
        u.shaft(f, shaft, new double[][]{{seal + .05, zb0}}, seal + .05 + ProcessUnit.collar(shaft) / 2);
        // The bearing housing: its oil sump, the round body finned behind it, the bolted end cover; the oiler on the sump,
        // the vent on top.
        double sump = zb0 + .45 * lb;
        u.box(new double[]{a - .9 * rb, y - 1.2 * rb, zb0}, new double[]{a + .9 * rb, y + .55 * rb, sump}, Material.PUMP_CASTING, false);
        u.mesh.prism(f, rb, zb0, sump, nb, Material.PUMP_CASTING);
        u.mesh.band(f, rb, rb, sump, zb1, nb, Material.PUMP_FINS);
        // The front reaches under the shaft flats; the rear shoulder overlaps the smaller housing facets.
        double shaftFlat = shaft * DeterministicMath.cos(Math.PI / ShaftGeometry.SIDES);
        double housingFlat = rb * DeterministicMath.cos(Math.PI / u.mesh.detail().sides(nb));
        u.mesh.annulus(f, shaftFlat, rb + .03, zb0, n, -1, Material.PUMP_CASTING);
        u.mesh.annulus(f, housingFlat, rb + .03, zb0, n, 1, Material.PUMP_CASTING);
        u.mesh.disc(f, rb, zb1, nb, 1, Material.PUMP_DISC);
        double bulb = .035 + .02 * di, oiler = y - .8 * rb, xo = a + .9 * rb + .06 + bulb;
        u.pipeBox(new double[]{a + .9 * rb, oiler - .015, zb0 + .2 * lb - .015}, new double[]{xo, oiler + .015, zb0 + .2 * lb + .015}, Material.PIPE, false);
        // The oiler's glass bulb upside down in its cast cup.
        var cup = Frame.of(new double[]{xo, 0, zb0 + .2 * lb}, 1, 1);
        u.mesh.cylinder(cup, bulb + .005, oiler - .02, oiler + .035, 8, Material.FLANGE);
        u.mesh.cylinder(cup, bulb, oiler + .035, oiler + .13 + .05 * di, 8, Material.GLASS);
        pipework.cylinder(Frame.of(new double[]{a, 0, sump + .6 * (zb1 - sump)}, 1, 1), .025 + .01 * di, y + rb - .01, y + rb + .05, 8, Material.PIPE);
        // The shaft end: the half coupling under its guard, the driver joined by a shaft block beyond the face.
        u.coupling(a, y, zb1, coupling, 1, rs, top, ProcessUnit.shown(u.shape.duty().speed()), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        // The casing's centreline feet near its cover on their short pedestals.
        double footTop = y + .02;
        for (int side = -1; side <= 1; side += 2) {
            double inner = a + side * rh, outer = a + side * (rv1 + .1), px = a + side * (rv1 + .02);
            u.box(new double[]{Math.min(inner, outer), y - .06, zc}, new double[]{Math.max(inner, outer), footTop, zk}, Material.PUMP_CASTING, false);
            u.box(new double[]{px - .07, top, zc + .02}, new double[]{px + .07, y - .06, zk - .02}, Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
            double bolt = a + side * (rv1 + .055), l = zk - zc, web = (zc + zk) / 2;
            footing(u, px, .07, zc + .02, zk - .02, top, y - .06, footTop, new double[][]{{bolt, zc + .22 * l}, {bolt, zk - .22 * l}});
            // The web from the foot up into the casing, between the bolts.
            double[] in = {inner, footTop}, out = {a + side * (rv1 + .01), footTop}, apex = {a + side * .5 * rv0, y + .84 * rv0};
            if (u.mesh.detail().full()) u.extrude(side > 0 ? List.of(in, out, apex) : List.of(out, in, apex), web - .012, web + .012, Material.PUMP_CASTING);
        }
        // The cast discharge: a throat of about 1.2 DN by the casing's width turning round into the neck, 0.12 + 0.2 d over the crown.
        double neck = y + rv1 + .12 + .2 * d;
        u.box(new double[]{a - hx, y + rh, zc - hz}, new double[]{a + hx, throat, zc + hz}, Mesh.ALL_FACES & ~8, Material.PUMP_CASTING, false);
        u.transition(1, a - hx, a + hx, zc - hz, zc + hz, throat, a, zc, .5 * d + .025, neck, 4 * ((ProcessUnit.sides(d) + 3) / 4), Material.PUMP_CASTING, false);
        // The neck's top closed on the transition's own corners: the nozzle's neck, narrower, rises from it with no seam.
        var cap = new ArrayList<double[]>();
        for (int i = 0, m = 4 * ((ProcessUnit.sides(d) + 3) / 4); i < m; i++)
            cap.add(new double[]{a + (.5 * d + .025) * DeterministicMath.cos(2 * Math.PI * i / m), neck, zc + (.5 * d + .025) * DeterministicMath.sin(2 * Math.PI * i / m)});
        u.mesh.flat(cap, new double[]{0, 1, 0}, Material.PUMP_CASTING);
        // The baseplate on its grout line and chamfered block, both to the coupling's face.
        double zp0 = zs - .05, zp1 = coupling - .01, chamfer = .04;
        u.baseplate(a - half, a + half, plinth + grout, top, zp0, zp1);
        u.box(new double[]{a - half + .02, plinth, zp0 + .02}, new double[]{a + half - .02, plinth + grout, zp1 - .02}, Mesh.ALL_FACES & ~12, Material.CONCRETE, false);
        u.extrude(List.of(new double[]{a - base, 0}, new double[]{a + base, 0}, new double[]{a + base, plinth - chamfer}, new double[]{a + base - chamfer, plinth},
                new double[]{a - base + chamfer, plinth}, new double[]{a - base, plinth - chamfer}), zp0 - .12, zp1, Material.CONCRETE);
        u.solids.add(Solid.box(new double[]{a - base, 0, zp0 - .12}, new double[]{a + base, plinth + grout, zp1}));
        // The seal's pot on its stand beside the bracket and its two lines into the gland; the flush line from the neck.
        if (pot > 0) {
            double xp = a - (.6 * di + pot + .05), bottom = y - .05, height = .55 + 1.2 * d;
            var p = Frame.of(new double[]{xp, 0, seal}, 1, 1);
            u.mesh.prism(p, pot, bottom, bottom + height, 12, Material.SHELL);
            u.mesh.head(p, pot, bottom + height, pot / 2, 12, Material.HEAD);
            u.mesh.annulus(p, 0, pot, bottom, 12, -1, Material.HEAD);
            u.box(new double[]{xp - .04, top, seal - .04}, new double[]{xp + .04, bottom, seal + .04}, Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
            potStand(u, xp, seal, top, bottom);
            for (double yl : new double[]{y - .02, y + .14 * di})
                pipework.cylinder(Frame.of(new double[]{0, yl, seal + .025}, 0, 1), .012, xp + pot - .01, a, 6, Material.PIPE);
            u.solids.add(Solid.rod(new double[]{xp, 0, seal}, 1, bottom, bottom + height, pot, pot / 2));
        }
        if (d >= .15) {
            double x1 = a + rv1 + .06, tap = (y + rv0 + neck) / 2, lowLine = Math.max(y + .1 * di, footTop + BOLT_TOP + .025);
            double tubeRadius = .015;
            int tubeSides = 6;
            u.roundedTube(tubeRadius, tubeSides, Material.PIPE,
                    new double[]{a + .5 * d + .02, tap, zc}, new double[]{x1, tap, zc},
                    new double[]{x1, lowLine, zc}, new double[]{x1, lowLine, seal + .025},
                    new double[]{a, lowLine, seal + .025});
            TubeSupport.draw(u.mesh, Frame.of(new double[]{x1, lowLine, (zc + zk) / 2}, 2, 1),
                    tubeRadius, tubeSides, new double[]{0, 1, 0}, lowLine - footTop);
        }
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, zs, zk, Math.max(rv1, joint), 0));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, zk, zb1, Math.max(rb + .03, .5 * di), 0));
        u.round(a, y, z0, z1, rv1);
        // The suction along -z and the discharge up, each from its casting to its connection face on a block face.
        u.pumpNozzle(Role.SUCTION, new double[]{a, y, 0}, 2, -1, zs, 0, s, .5 * s + .025);
        u.pumpNozzle(Role.DISCHARGE, new double[]{a, 0, zc}, 1, 1, neck, Math.ceil(neck + td + EquipmentShape.STAND_OUT), d, .5 * d + .01);
    }

    /**
     * This pump's impeller, m: one stage's, from its design point's head over its stages ({@link UnitRatings#stages}) and its
     * speed, {@code D = 60/(π n) √(2 g H / stages)} (plan section 6), at least {@code least}, the casing that takes its
     * discharge's throat (the drawing's proportions before the design point).
     */
    private static double impeller(ProcessUnit u, double least) {
        var duty = u.shape.duty();
        return Math.max(least, 60 / (Math.PI * duty.speed()) * Math.sqrt(2 * 9.81 * duty.head() / UnitRatings.stages(duty.head())));
    }

    /** This pump's drawn shaft end radius: its rated power at its speed ({@link ProcessUnit#shaftRadius}). */
    private static double pumpShaft(ProcessUnit u) {
        return ProcessUnit.shaftRadius(UnitRatings.pumpPower(u.shape.duty()), u.shape.duty().speed());
    }

    /**
     * An API 610 BB5 pump (WP7 of batch 2026-11-27-port-lines-and-desalter-unit; {@code PUMP_TYPES_REVIEW.md}: above 100 bar
     * a flammable liquid takes a radially split casing, and the BB5 is the hydrotreater's charge pump), drawn from four
     * makers' barrel pumps and a package's photographs (the owner, 2026-11-27: "too bare", "find some good reference
     * first"): between bearings, multistage. The barrel: a thick body, the wide flange its head bolts to at the free end, a
     * reduced end at the drive end. The head on its ring of large studs, their tall nuts proud of its face, a lifting eye
     * over the joint. Both branches on top on the shaft's line, each a forged neck on a reinforcing boss, the discharge
     * next to the head, the suction at the drive end, a whole number of blocks apart. The balance line, flanged, from the
     * head over the barrel into the suction neck. Four centreline feet with gussets on capped pedestals tied across under
     * the barrel. Two drains from the barrel to a header with hand valves along the baseplate. At each end a windowed
     * bracket over the seal chamber and its gland, a seal pot on its stand beside it, and a finned bearing housing, the
     * thrust end's larger, each with its junction box; the lube oil's flat reservoir under the barrel, its duplex filter and
     * pump beside the thrust housing, its line to both housings. The shaft end's half coupling under its guard behind, on one baseplate, grout line
     * and plinth. Sizes follow the discharge d and one stage's impeller ({@link #impeller}, at least 0.2 + 0.8 d): the
     * barrel's radius 1.05 of it, a stage 0.32 of it and 0.04 m along the shaft. The small parts (nuts, gussets, the eye,
     * the valves, the boxes, the filters) and the small lines (drains, seal and lube oil) are drawn at normal detail
     * only; the balance line stays at low detail.
     */
    private static void barrelPump(ProcessUnit u) {
        int stages = UnitRatings.stages(u.shape.duty().head());
        boolean fine = u.mesh.detail().full();
        var pipework = u.mesh.pipework();
        double d = u.shape.diameter(), s = ProcessUnit.pumpSuction(d), di = impeller(u, .2 + .8 * d);
        double rc = 1.05 * di, pitch = .28 * di + .03, ls = Math.max(.55 * di, s + .12), ld = Math.max(.45 * di, d + .12);
        // The flange and the head, the head a little the smaller; the head's boss; the reduced end; the head's studs.
        double rf = rc + .1 + .12 * di, tf = .1 + .16 * di, th = .12 + .2 * di, hb = .3 * th, re = .72 * rc, le = .12 + .2 * di;
        int count = di < .3 ? 12 : di < .6 ? 16 : 20;
        double ds = Math.max(.035, .11 * di), circle = (rc + rf) / 2, rhd = rf - .025;
        double fs = 1.15 * PipeSizes.flange(s) / 2, ts = 1.3 * PipeSizes.flangeThickness(s), fd = 1.15 * PipeSizes.flange(d) / 2, td = 1.3 * PipeSizes.flangeThickness(d);
        double rb = .1 + .2 * di, lb = .25 + .35 * di, lk = .2 + .25 * di, shaft = .04 + .05 * di, rs = pumpShaft(u), plate = .2 + .1 * di;
        // The thrust end's housing; a seal's pot.
        double rt = 1.2 * rb, lt = 1.25 * lb, pot = d >= .1 ? .07 + .1 * d : 0;
        // Across x: both branches on the shaft's line; the baseplate holds the pedestals and, beside the brackets, the seal pots
        // on one side and the lube oil filter and pump on the other.
        double deck = Math.max(rf + .2, rc + .36);
        double a = ProcessUnit.centre(Math.max(Math.max(fs, fd) + .05, deck + .12));
        // Heights: the shaft on the lowest cell centre whose head clears a baseplate on a 0.3 m plinth by 0.1 m; the plinth rises
        // to bring the baseplate up to 0.1 m under the head, so the pedestals stay short (as the OH2's block).
        double y = Math.ceil(.3 + .04 + plate + rf + .1 - .5) + .5, plinth = Math.max(.3, y - rf - .1 - .04 - plate), top = plinth + .04 + plate;
        // Along z: the thrust housing and its bracket, the head's boss, the head, the flange, the body (the discharge chamber
        // under its branch on a cell centre, the stages, the suction chamber under its branch a whole number of blocks on),
        // the reduced end, the drive end's bracket and housing, the shaft end under its guard to the coupling face.
        double zd = Math.ceil(.15 + lt + lk + hb + th + tf + ld / 2 - .5) + .5, z0 = zd - ld / 2, zj = z0 - tf, zh0 = zj - th, zhb = zh0 - hb, zf1 = zhb - lk, zf0 = zf1 - lt;
        double run = ld / 2 + stages * pitch + ls / 2, apart = Math.max(Math.ceil(run - 1e-9), Math.ceil(fs + fd + .1 - 1e-9));
        double zs = zd + apart, z1 = zs + ls / 2, zk = z1 + le, zb0 = zk + lk, zb1 = zb0 + lb, face = Math.ceil(zb1 + .2 + rs - 1e-9);
        var f = Frame.of(new double[]{a, y, 0}, 2, 1);
        int n = Math.max(16, ProcessUnit.sides(2 * rf)), nb = ProcessUnit.sides(2 * rb), nt = ProcessUnit.sides(2 * rt);
        // The head: its boss, its free face, the joint's rim over head and flange; the body; the shoulder and the reduced end.
        u.mesh.cylinder(f, .5 * rf, zhb, zh0, n, Material.PUMP_CASTING);
        // Its face plain where the studs are modelled (the disc's sprite and its nuts would be a second set).
        u.mesh.disc(f, rhd, zh0, n, -1, fine ? Material.PUMP_CASTING : Material.PUMP_DISC);
        u.mesh.band(f, rhd, rhd, zh0, zj, n, Material.PUMP_JOINT);
        u.mesh.annulus(f, rhd, rf, zj, n, -1, Material.PUMP_CASTING);
        u.mesh.band(f, rf, rf, zj, z0, n, Material.PUMP_JOINT);
        u.mesh.annulus(f, rc, rf, z0, n, 1, Material.PUMP_CASTING);
        u.mesh.band(f, rc, rc, z0, z1, n, Material.PUMP_CASTING);
        u.mesh.frustum(f, rc, re, z1, z1 + .35 * le, n, Material.PUMP_CASTING);
        u.mesh.band(f, re, re, z1 + .35 * le, zk, n, Material.PUMP_CASTING);
        u.mesh.annulus(f, 0, re, zk, n, 1, Material.PUMP_CASTING);
        if (fine) {
            // The head's studs: a tall nut and the stud's end on each, proud of the free face; the lifting eye on the head's rim.
            double nut = Math.max(Mesh.MIN_NUT, 1.6 * ds) / Math.sqrt(3);
            for (int k = 0; k < count; k++) {
                double t = 2 * Math.PI * (k + .5) / count;
                var stud = new Frame(new double[]{a + circle * DeterministicMath.cos(t), y + circle * DeterministicMath.sin(t), zh0}, new double[]{0, 0, -1}, new double[]{0, 1, 0});
                u.mesh.nut(stud, nut, 0, 1.4 * ds, 6, Material.BOLT);
                u.mesh.cylinder(stud, ds / 2, 1.4 * ds, 2.3 * ds, 6, Material.BOLT);
            }
            // An eyebolt: its collar on the rim, its shank, its eye across the shaft (owner 2026-12-22, on the flat ring it had: "what is this").
            var eye = Frame.of(new double[]{a, 0, (zh0 + zj) / 2}, 1, 1);
            u.mesh.cylinder(eye, .034, y + rhd * DeterministicMath.cos(Math.PI / n) - .01, y + rhd + .012, 10, Material.STEELWORK);
            u.mesh.cylinder(eye, .016, y + rhd + .012, y + rhd + .03, 8, Material.STEELWORK);
            u.mesh.torus(Frame.of(new double[]{a, y + rhd + .068, (zh0 + zj) / 2}, 2, 1), .036, .012, 0, 2 * Math.PI, 12, 6, Material.STEELWORK);
        }
        // The branches: a reinforcing boss on the crown, a forged neck rising from it to the equipment neck, the suction first.
        double[] neck = new double[2], at = {zs, zd};
        for (int i = 0; i < 2; i++) {
            double bore = i == 0 ? s : d, rn = .5 * bore + .04, boss = rn + .05 + .1 * bore, low = y + .5 * rc, crown = y + rc + .06;
            neck[i] = y + rc + .12 + .2 * bore;
            var up = Frame.of(new double[]{a, 0, at[i]}, 1, 1);
            u.mesh.cylinder(up, boss, low, crown, ProcessUnit.sides(2 * boss), Material.PUMP_CASTING);
            u.mesh.cylinder(up, rn, crown - .01, neck[i], ProcessUnit.sides(2 * rn), Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{a, 0, at[i]}, 1, low, neck[i], boss, 0));
            u.round(new double[]{a, 0, at[i]}, 1, low, neck[i], boss);
        }
        // The centreline feet near both ends of the body, each with two gussets on its capped pedestal; the pedestals of a
        // station tied across under the barrel.
        double lf = .25, under = Math.min(y - rc - .08, top + .14);
        double[] stations = {z0 + .08, z1 - lf - .08};
        for (double z : stations) {
            for (int side = -1; side <= 1; side += 2) {
                double inner = a + side * .85 * rc, outer = a + side * (rc + .2), px = a + side * (rc + .1);
                u.box(new double[]{Math.min(inner, outer), y - .07, z}, new double[]{Math.max(inner, outer), y + .03, z + lf}, Material.PUMP_CASTING, false);
                u.box(new double[]{px - .1, top, z + .02}, new double[]{px + .1, y - .1, z + lf - .02}, Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
                u.box(new double[]{px - .13, y - .1, z - .01}, new double[]{px + .13, y - .07, z + lf + .01}, Material.STEELWORK, false);
                footing(u, px, .1, z + .02, z + lf - .02, top, 0, y + .03, new double[][]{{a + side * (rc + .055), z + lf / 2}, {a + side * (rc + .15), z + lf / 2}});
                if (fine) for (double zg : new double[]{z + .03, z + lf - .06}) {
                    double[] apex = {a + side * .74 * rc, y + .64 * rc}, in = {inner, y + .03}, out = {outer, y + .03};
                    u.extrude(side > 0 ? List.of(in, out, apex) : List.of(out, in, apex), zg, zg + .03, Material.PUMP_CASTING);
                }
            }
            if (under > top + .06) u.box(new double[]{a - rc - .2, top, z + .05}, new double[]{a + rc + .2, under, z + lf - .05}, Material.STEELWORK, false);
        }
        // The balance line, from the head's rim up over the barrel on the -x side and into the suction neck; its flanged joints.
        // It clears the body flange's rim and enters the neck between its boss and its flange.
        double rl = .02 + .04 * d, xb = a - .5 * rf, yb = y + Math.max(rc + .09 + .1 * s, .87 * rf + rl + .01), zm = zh0 + th / 2;
        u.roundedTube(rl, ProcessUnit.tubeSides(rl), Material.PIPE, new double[]{xb, y + .6 * rf, zm}, new double[]{xb, yb, zm}, new double[]{xb, yb, zs}, new double[]{a - .25 * s, yb, zs});
        if (fine) for (double zq : new double[]{z0 + .05, zs - .35})
            pipework.cylinder(Frame.of(new double[]{xb, yb, 0}, 2, 1), 2.3 * rl, zq, zq + .05, 8, Material.FLANGE);
        // The drains: two stubs from the barrel's underside on the -x side down to a header along the baseplate, a hand valve
        // and a blind flange at each of its ends.
        double yh = top + .12, xh = a - (deck - .12);
        double[] drains = {z0 + .3 * (z1 - z0), z0 + .68 * (z1 - z0)};
        if (fine) {
            for (double z : drains)
                u.roundedTube(.02, 6, Material.PIPE, new double[]{a - .6 * rc, y - .7 * rc, z}, new double[]{a - .6 * rc, yh, z}, new double[]{xh, yh, z});
            u.line(.025, Material.PIPE, new double[]{xh, yh, drains[0] - .3}, new double[]{xh, yh, drains[1] + .3});
            for (double z : new double[]{drains[0] - .3, drains[1] + .28})
                pipework.cylinder(Frame.of(new double[]{xh, yh, 0}, 2, 1), .045, z, z + .02, 8, Material.FLANGE);
            for (double z : new double[]{drains[0] + .10, drains[1] - .10})
                TubeSupport.draw(u.mesh, Frame.of(new double[]{xh, yh, z}, 2, 1),
                        .025, 6, new double[]{0, 1, 0}, yh - top);
            for (double z : new double[]{drains[0] - .16, drains[1] + .16}) handValve(u, xh, yh, z);
        }
        // The brackets, the seal chambers and their glands at both ends; the shaft through them.
        double gf = zhb - .55 * lk, gd = zk + .55 * lk;
        u.bracket(f, rt + .03, .45 * di, zf1, zhb, n, Material.PUMP_CASTING);
        u.bracket(f, .45 * di, rb + .03, zk, zb0, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .22 * di, gf, zhb, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .22 * di, zk, gd, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .28 * di, gf - .04, gf, n, Material.FLANGE);
        u.mesh.cylinder(f, .28 * di, gd, gd + .04, n, Material.FLANGE);
        u.shaft(f, shaft, new double[][]{{zf1, gf - .04}, {gd + .04, zb0}}, gf - .04 - ProcessUnit.collar(shaft) / 2, gd + .04 + ProcessUnit.collar(shaft) / 2);
        // The finned bearing housings, the thrust end's larger, each with its vent and its junction box.
        for (int e = 0; e < 2; e++) {
            double h0 = e == 0 ? zf0 : zb0, h1 = e == 0 ? zf1 : zb1, r = e == 0 ? rt : rb, mid = (h0 + h1) / 2;
            int nh = e == 0 ? nt : nb;
            u.mesh.band(f, r, r, h0, h1, nh, Material.PUMP_FINS);
            // Close the housing behind its bracket; tuck the bore under the hexagonal shaft so the joint cannot leak light.
            u.mesh.annulus(f, shaft * DeterministicMath.cos(Math.PI / ShaftGeometry.SIDES), r + .03, e == 0 ? h1 : h0, n, e == 0 ? 1 : -1, Material.PUMP_CASTING);
            shoulder(u, f, r, nh, e == 0 ? h1 : h0, n, e == 0);
            u.mesh.disc(f, r, e == 0 ? zf0 : zb1, nh, e == 0 ? -1 : 1, Material.PUMP_DISC);
            pipework.cylinder(Frame.of(new double[]{a, 0, mid}, 1, 1), .025 + .01 * di, y + r - .01, y + r + .05, 8, Material.PIPE);
            if (fine) u.box(new double[]{a - r - .09, y - .06, mid - .06}, new double[]{a - r + .01, y + .08, mid + .06}, Material.MACHINE, false);
        }
        // A seal's pot on its stand beside each bracket, on the -x side, and its two lines into the gland.
        if (pot > 0) for (double zp : new double[]{zhb - .3 * lk, zk + .3 * lk}) {
            double xp = a - (deck - pot - .06), bottom = y - .1, height = .5 + 1.2 * d;
            var p = Frame.of(new double[]{xp, 0, zp}, 1, 1);
            u.mesh.prism(p, pot, bottom, bottom + height, 12, Material.SHELL);
            u.mesh.head(p, pot, bottom + height, pot / 2, 12, Material.HEAD);
            u.mesh.annulus(p, 0, pot, bottom, 12, -1, Material.HEAD);
            u.box(new double[]{xp - .04, top, zp - .04}, new double[]{xp + .04, bottom, zp + .04}, Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
            potStand(u, xp, zp, top, bottom);
            if (fine) for (double yq : new double[]{y - .08 * di, y + .08 * di})
                pipework.cylinder(Frame.of(new double[]{0, yq, zp}, 0, 1), .012, xp + pot - .01, a - .15 * di, 6, Material.PIPE);
            u.solids.add(Solid.rod(new double[]{xp, 0, zp}, 1, bottom, bottom + height, pot, pot / 2));
        }
        // The lube oil: a flat reservoir on the baseplate under the barrel between the pedestals' ties, clear of the drains on
        // the -x side; its duplex filter and
        // its pump on the baseplate beside the thrust housing on the +x side; its line along that side to both housings.
        double tank = y - rc - .05, cz0 = stations[0] + lf + .06, cz1 = stations[1] - .06;
        if (tank > top + .1 && cz1 - cz0 > .4) u.box(new double[]{a - .6 * rc + .05, top, cz0}, new double[]{a + .8 * rc, tank, cz1}, Material.MACHINE, true);
        double xc = a + deck - .13, zc = (zf0 + zf1) / 2, yl = y - .2;
        if (fine) {
            for (double z : new double[]{zc - .16, zc - .03}) {
                var filter = Frame.of(new double[]{xc, 0, z}, 1, 1);
                u.mesh.cylinder(filter, .05, top, top + .3, 8, Material.MACHINE);
                u.mesh.cylinder(filter, .062, top, top + .012, 8, Material.FLANGE);
            }
            // The oil pump on its motor's end, both on one foot; its discharge over the motor into the two filters.
            var pump = Frame.of(new double[]{xc, top + .08, 0}, 2, 1);
            u.mesh.cylinder(pump, .07, zc + .08, zc + .25, 8, Material.MOTOR);
            u.mesh.cylinder(pump, .048, zc + .25, zc + .34, 8, Material.MACHINE);
            u.box(new double[]{xc - .05, top, zc + .1}, new double[]{xc + .05, top + .04, zc + .32}, Mesh.ALL_FACES & ~4, Material.STEELWORK, false);
            u.line(.015, Material.PIPE, new double[]{xc, top + .08, zc + .3}, new double[]{xc, top + .19, zc + .3}, new double[]{xc, top + .19, zc - .16});
        }
        // Each end of a line lies inside the part it joins: a housing is entered through its side, half its radius under the shaft.
        double zdh = (zb0 + zb1) / 2;
        if (fine) u.line(.015, Material.PIPE, new double[]{xc, top + .3, zc - .03}, new double[]{xc, y - .5 * rt, zc - .03}, new double[]{a + .7 * rt, y - .5 * rt, zc - .03});
        if (fine) u.tee(new double[]{xc, yl, zc - .03}, 1, .015, .015, Material.PIPE);
        if (fine) u.line(.015, Material.PIPE, new double[]{xc, yl, zc - .03}, new double[]{xc, yl, zdh}, new double[]{xc, y - .5 * rb, zdh}, new double[]{a + .7 * rb, y - .5 * rb, zdh});
        // The pump's suction from the reservoir, along the baseplate.
        if (fine && tank > top + .1 && cz1 - cz0 > .4) {
            double suctionRun = (zc + .34 + cz0 + .1) / 2;
            u.roundedTube(.02, 6, Material.PIPE, new double[]{xc, top + .08, zc + .34}, new double[]{xc, top + .08, cz0 + .1}, new double[]{a + .7 * rc, top + .08, cz0 + .1});
            TubeSupport.draw(u.mesh, Frame.of(new double[]{xc, top + .08, suctionRun}, 2, 1),
                    .02, 6, new double[]{0, 1, 0}, .08);
        }
        // The shaft end: the half coupling under its guard, the driver joined by a shaft block beyond the face.
        u.coupling(a, y, zb1, face, 1, rs, top, ProcessUnit.shown(u.shape.duty().speed()), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        // The baseplate on its grout line and chamfered plinth, both to the coupling's face.
        double zp0 = zf0 - .15, zp1 = face - .01, base = deck + .12, chamfer = .04;
        u.baseplate(a - deck, a + deck, plinth + .04, top, zp0, zp1);
        u.box(new double[]{a - deck + .02, plinth, zp0 + .02}, new double[]{a + deck - .02, plinth + .04, zp1 - .02}, Mesh.ALL_FACES & ~12, Material.CONCRETE, false);
        u.extrude(List.of(new double[]{a - base, 0}, new double[]{a + base, 0}, new double[]{a + base, plinth - chamfer}, new double[]{a + base - chamfer, plinth},
                new double[]{a - base + chamfer, plinth}, new double[]{a - base, plinth - chamfer}), zp0 - .12, zp1, Material.CONCRETE);
        u.solids.add(Solid.box(new double[]{a - base, 0, zp0 - .12}, new double[]{a + base, plinth + .04, zp1}));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, zh0, z0, rf, 0));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, z0, zk, rc, 0));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, zf0, zb1, Math.max(rt + .03, .45 * di), 0));
        u.volumes.add(Solid.rod(new double[]{a, y, 0}, 2, z0 + .05, z1 - .05, rc - .05, 0));
        u.round(a, y, z0, z1, rc);
        // One equipment neck on each branch, up to its connection face on a block face.
        for (int i = 0; i < 2; i++) {
            double bore = i == 0 ? s : d, top0 = Math.ceil(neck[i] + (i == 0 ? ts : td) + EquipmentShape.STAND_OUT);
            u.pumpNozzle(i == 0 ? Role.SUCTION : Role.DISCHARGE, new double[]{a, 0, at[i]}, 1, 1, neck[i], top0, bore, .5 * bore + .025);
        }
    }

    /** The seal pot's stand's base plate, bolted to the baseplate's top {@code top}, and its cap plate under the pot's bottom. */
    private static void potStand(ProcessUnit u, double x, double z, double top, double bottom) {
        if (!u.mesh.detail().full()) return;
        footing(u, x, .09, z - .04, z + .04, top, 0, top + .014, new double[][]{{x - .074, z}, {x + .074, z}});
        u.box(new double[]{x - .055, bottom - .014, z - .055}, new double[]{x + .055, bottom, z + .055}, Mesh.ALL_FACES & ~8, Material.STEELWORK, false);
    }

    /** A hand valve on a line along z at (x, y, z): its body, its stem up and its handwheel. */
    private static void handValve(ProcessUnit u, double x, double y, double z) {
        u.mesh.pipework().cylinder(Frame.of(new double[]{x, y, 0}, 2, 1), .045, z - .05, z + .05, 8, Material.VALVE_BODY);
        u.line(.01, Material.PIPE, new double[]{x, y + .04, z}, new double[]{x, y + .13, z});
        u.mesh.ring(Frame.of(new double[]{x, 0, z}, 1, 1), .03, .06, y + .13, y + .145, 8, 3, Material.STEELWORK);
    }

    /**
     * An API 610 BB2 pump (owner pick 2026-11-04, {@code PUMP_TYPES_REVIEW.md} option A; it replaces the axially split BB1,
     * a water pump, which API 610 does not allow at 200 °C and above or for light hydrocarbon): between bearings, single
     * stage, double suction, its casing split radially, the cover bolted on its joint ring at the drive end. Top suction
     * and top discharge: each a cast branch rising from the casing's side, one block either side of the shaft's line (the
     * suction on the right seen from the constructor), so one free block stands between their pipes. Centreline feet near
     * both ends of the casing on pedestals; seal chambers in windowed brackets and finned bearing housings at both ends;
     * the shaft end's half coupling under its guard behind, on one baseplate, grout line and plinth. The OH2's sprites
     * ({@link #build}): a rib round the volute, studs on the cover, fins on the housings, the drain-rim deck. Sizes follow
     * the discharge d: suction {@link ProcessUnit#pumpSuction}, impeller from the rated head and speed ({@link #impeller}), at least
     * 0.35 + 0.8 d.
     */
    private static void betweenBearingsPump(ProcessUnit u) {
        double d = u.shape.diameter(), s = ProcessUnit.pumpSuction(d), di = impeller(u, .35 + .8 * d);
        double rv = .9 * di, rc = .72 * di, wv = .5 * di, lc = 1.5 * di, joint = rc + .1, tj = .04 + .04 * di;
        double fs = 1.15 * PipeSizes.flange(s) / 2, ts = 1.3 * PipeSizes.flangeThickness(s), fd = 1.15 * PipeSizes.flange(d) / 2, td = 1.3 * PipeSizes.flangeThickness(d);
        double rb = .1 + .2 * di, lb = .25 + .35 * di, lk = .2 + .25 * di, shaft = .04 + .05 * di, rs = pumpShaft(u), plate = .2 + .1 * di;
        // Across x: the branches one block either side of the shaft's line; the box holds their flanges and the baseplate.
        double off = 1, deck = rv + .2;
        double a = ProcessUnit.centre(Math.max(off + Math.max(fs, fd) + .05, deck + .12));
        // Heights: a 0.3 m plinth, a grout line, the baseplate; the shaft on the lowest cell centre whose casing clears the
        // baseplate by 0.1 m.
        double plinth = .3, top = plinth + .04 + plate, y = Math.ceil(top + rv + .1 - .5) + .5;
        // Along z: the free end's housing and bracket, the casing (its middle, the branches' line, on a cell centre), the
        // cover's joint ring, the drive end's bracket and housing, the shaft end under its guard to the coupling face.
        double zc = Math.ceil(.15 + lb + lk + lc / 2 - .5) + .5, z0 = zc - lc / 2, z1 = zc + lc / 2, zk = z1 + tj;
        double zf1 = z0 - lk, zf0 = zf1 - lb, zb0 = zk + lk, zb1 = zb0 + lb, face = Math.ceil(zb1 + .2 + rs - 1e-9);
        var f = Frame.of(new double[]{a, y, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * rv), nb = ProcessUnit.sides(2 * rb);
        // The casing: the suction chambers either side of the volute, the end wall, the cover on its joint ring.
        u.mesh.annulus(f, 0, rc, z0, n, -1, Material.PUMP_CASTING);
        u.mesh.prism(f, rc, z0, zc - wv / 2, n, Material.PUMP_CASTING);
        u.mesh.annulus(f, rc, rv, zc - wv / 2, n, -1, Material.PUMP_CASTING);
        u.mesh.band(f, rv, rv, zc - wv / 2, zc + wv / 2, n, Material.PUMP_VOLUTE);
        u.mesh.annulus(f, rc, rv, zc + wv / 2, n, 1, Material.PUMP_CASTING);
        u.mesh.prism(f, rc, zc + wv / 2, z1, n, Material.PUMP_CASTING);
        u.mesh.annulus(f, 0, joint, z1, n, -1, Material.PUMP_CASTING);
        u.mesh.band(f, joint, joint, z1, zk, n, Material.PUMP_JOINT);
        u.mesh.disc(f, joint, zk, n, 1, Material.PUMP_DISC);
        // The branches: a web from the casing's side, a round neck rising over the casing to the equipment neck.
        double[] neck = new double[2];
        for (int side = -1; side <= 1; side += 2) {
            int i = side < 0 ? 0 : 1;
            double bore = side < 0 ? s : d, rn = .5 * bore + .04, xb = a + side * off, low = y - .35 * rv, half = Math.min(rn, lc / 2);
            neck[i] = y + rv + .12 + .2 * bore;
            // The web stays between the feet and clear of their bolts; the neck's bottom is a head, the web's at its tangent line.
            double web = Math.min(half, lc / 2 - .32), tangent = low + rn / 2;
            u.box(new double[]{Math.min(a, xb), tangent, zc - web}, new double[]{Math.max(a, xb), y + .3 * rv, zc + web}, Material.PUMP_CASTING, false);
            var up = Frame.of(new double[]{xb, 0, zc}, 1, 1);
            int nn = ProcessUnit.sides(2 * rn);
            u.mesh.head(Frame.of(new double[]{xb, 0, zc}, 1, -1), rn, -tangent, rn / 2, nn, Material.PUMP_CASTING);
            u.mesh.prism(up, rn, tangent, neck[i], nn, Material.PUMP_CASTING);
            u.mesh.annulus(up, 0, rn, neck[i], nn, 1, Material.PUMP_CASTING);
            u.solids.add(Solid.rod(new double[]{xb, 0, zc}, 1, low, neck[i], rn, 0));
            u.solids.add(Solid.box(new double[]{Math.min(a, xb), low, zc - half}, new double[]{Math.max(a, xb), y + .3 * rv, zc + half}));
            u.round(new double[]{xb, 0, zc}, 1, low, neck[i], rn);
        }
        // The centreline feet near both ends of the casing, each on its pedestal.
        for (int side = -1; side <= 1; side += 2)
            for (double z : new double[]{z0 + .05, z1 - .3}) {
                double inner = a + side * rc, outer = a + side * (rv + .12), px = a + side * (rv + .05);
                u.box(new double[]{Math.min(inner, outer), y - .06, z}, new double[]{Math.max(inner, outer), y + .02, z + .25}, Material.PUMP_CASTING, false);
                u.box(new double[]{px - .09, top, z + .02}, new double[]{px + .09, y - .06, z + .23}, Mesh.ALL_FACES & ~12, Material.STEELWORK, false);
                double bolt = a + side * (rv + .065);
                footing(u, px, .09, z + .02, z + .23, top, y - .06, y + .02, new double[][]{{bolt, z + .07}, {bolt, z + .18}});
            }
        // The brackets, seal chambers and finned bearing housings at both ends; the shaft through them.
        u.bracket(f, rb + .03, .45 * di, zf1, z0, n, Material.PUMP_CASTING);
        u.bracket(f, .45 * di, rb + .03, zk, zb0, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .22 * di, z0 - .55 * lk, z0, n, Material.PUMP_CASTING);
        u.mesh.cylinder(f, .22 * di, zk, zk + .55 * lk, n, Material.PUMP_CASTING);
        u.shaft(f, shaft, new double[][]{{zf1, z0 - .55 * lk}, {zk + .55 * lk, zb0}}, z0 - .55 * lk - ProcessUnit.collar(shaft) / 2, zk + .55 * lk + ProcessUnit.collar(shaft) / 2);
        for (int e = 0; e < 2; e++) {
            double h0 = e == 0 ? zf0 : zb0, h1 = e == 0 ? zf1 : zb1;
            u.mesh.band(f, rb, rb, h0, h1, nb, Material.PUMP_FINS);
            // Close the housing behind its bracket; tuck the bore under the hexagonal shaft so the joint cannot leak light.
            u.mesh.annulus(f, shaft * DeterministicMath.cos(Math.PI / ShaftGeometry.SIDES), rb + .03, e == 0 ? h1 : h0, n, e == 0 ? 1 : -1, Material.PUMP_CASTING);
            shoulder(u, f, rb, nb, e == 0 ? h1 : h0, n, e == 0);
            u.mesh.disc(f, rb, e == 0 ? zf0 : zb1, nb, e == 0 ? -1 : 1, Material.PUMP_DISC);
            u.mesh.pipework().cylinder(Frame.of(new double[]{a, 0, (h0 + h1) / 2}, 1, 1), .025 + .01 * di, y + rb - .01, y + rb + .05, 8, Material.PIPE);
        }
        // The shaft end: the half coupling under its guard, the driver joined by a shaft block beyond the face.
        u.coupling(a, y, zb1, face, 1, rs, top, ProcessUnit.shown(u.shape.duty().speed()), EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
        // The baseplate on its grout line and chamfered plinth, both to the coupling's face.
        double zp0 = zf0 - .15, zp1 = face - .01, base = deck + .12, chamfer = .04;
        u.baseplate(a - deck, a + deck, plinth + .04, top, zp0, zp1);
        u.box(new double[]{a - deck + .02, plinth, zp0 + .02}, new double[]{a + deck - .02, plinth + .04, zp1 - .02}, Mesh.ALL_FACES & ~12, Material.CONCRETE, false);
        u.extrude(List.of(new double[]{a - base, 0}, new double[]{a + base, 0}, new double[]{a + base, plinth - chamfer}, new double[]{a + base - chamfer, plinth},
                new double[]{a - base + chamfer, plinth}, new double[]{a - base, plinth - chamfer}), zp0 - .12, zp1, Material.CONCRETE);
        u.solids.add(Solid.box(new double[]{a - base, 0, zp0 - .12}, new double[]{a + base, plinth + .04, zp1}));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, z0, zk, Math.max(rv, joint), 0));
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, zf0, zb1, Math.max(rb + .03, .45 * di), 0));
        u.volumes.add(Solid.rod(new double[]{a, y, 0}, 2, z0 + .05, z1 - .05, rc - .05, 0));
        u.round(a, y, zc - wv / 2, zc + wv / 2, rv);
        // One equipment neck on each branch, up to its connection face on a block face.
        for (int side = -1; side <= 1; side += 2) {
            int i = side < 0 ? 0 : 1;
            double bore = side < 0 ? s : d, top0 = Math.ceil(neck[i] + (side < 0 ? ts : td) + EquipmentShape.STAND_OUT);
            u.pumpNozzle(side < 0 ? Role.SUCTION : Role.DISCHARGE, new double[]{a + side * off, 0, zc}, 1, 1, neck[i], top0, bore, .5 * bore + .025);
        }
    }

    /**
     * The shoulder where a bracket of {@code n} sides, 30 mm over the housing, meets a bearing housing of radius {@code r}
     * and {@code sides} sides at {@code z}, seen from the housing's side: from inside the housing's flats out to the
     * bracket, so no slit opens between them (owner 2026-12-22: "seams"). A bracket that starts there ({@code start})
     * draws its own wall's end, 25 mm, and the shoulder stops at it.
     */
    private static void shoulder(ProcessUnit u, Frame f, double r, int sides, double z, int n, boolean start) {
        double flat = r * DeterministicMath.cos(Math.PI / u.mesh.detail().sides(sides));
        u.mesh.annulus(f, flat, r + (start ? .03 - .025 : .03), z, n, start ? -1 : 1, Material.PUMP_CASTING);
    }

    /** A foot's hold-down bolt: its nut's corner radius (45 mm across flats, M30), and how far its stud's end stands over the foot, m. */
    private static final double NUT = .026, BOLT_TOP = .038;

    /**
     * What holds a casing's centreline foot on its pedestal (batch 2026-12-22-model-texture-review, owner: "better with some
     * fixture"; API 610 pumps' photographs): the machined pad under the foot, {@code half} of the pedestal either side of
     * {@code px} and from {@code z0} to {@code z1}, 25 mm thick under {@code under} (0: the pedestal has its own cap); the
     * weld plate at the pedestal's foot on the baseplate's top {@code base}; and at each of {@code bolts} ({x, z}) a washer,
     * a hex nut and its stud's end on the foot's top {@code top}. All within the foot's and the baseplate's own cells.
     */
    private static void footing(ProcessUnit u, double px, double half, double z0, double z1, double base, double under, double top, double[][] bolts) {
        var m = u.mesh;
        if (under > base + .08) u.box(new double[]{px - half - .01, under - .025, z0 - .012}, new double[]{px + half + .01, under, z1 + .012}, Material.STEELWORK, false);
        if (m.detail().full()) u.box(new double[]{px - half - .018, base, z0 - .018}, new double[]{px + half + .018, base + .014, z1 + .018}, Mesh.ALL_FACES & ~4, Material.STEELWORK, false);
        for (var at : bolts) {
            var up = Frame.of(new double[]{at[0], 0, at[1]}, 1, 1);
            if (m.detail().full()) {
                m.prism(up, .033, top, top + .005, 10, Material.FLANGE);
                m.disc(up, .033, top + .005, 10, 1, Material.FLANGE);
                m.prism(up, .012, top + .029, top + BOLT_TOP, 6, Material.BOLT);
                m.disc(up, .012, top + BOLT_TOP, 6, 1, Material.BOLT);
            }
            m.flangeNut(up, NUT, top + (m.detail().full() ? .005 : 0), top + .029, 6, Material.BOLT);
        }
    }
}

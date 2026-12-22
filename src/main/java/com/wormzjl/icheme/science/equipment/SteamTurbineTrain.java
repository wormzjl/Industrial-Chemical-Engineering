package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

import static com.wormzjl.icheme.science.equipment.Mesh.ALL_FACES;

/**
 * A mechanical-drive steam turbine (owner decision D5, batch 2026-11-03-rotating-machinery; its proportions from
 * {@code NEW_UNITS_SURVEY_ROTATING.md} section 2), drawn by {@link SteamTurbineDesign}. Its shaft runs along frame z; from
 * the front: the front standard over the front bearing (the governor actuator and the overspeed trip on its face), the
 * turbine casing, the rear bearing pedestal, and the shaft end, a half coupling under its guard, where its driven
 * machine joins it through a shaft block. Across the top of the casing's HP end lies the steam chest with its governor
 * valves; beside it stands the trip-and-throttle valve, which with the steam chest is the turbine's signature from 10 to
 * 30 m. The generator, gear, exciter, TEWAC cooler, auxiliary oil pump and sentinel valve of the generator sets it
 * replaces are gone: a generator is a machine of its own.
 *
 * <p>Proportions in Dc, the exhaust-end casing's outside diameter (survey, typ.): the HP end 0.8 Dc (back pressure) or
 * 0.65 Dc (vacuum), joined to the exhaust end by a cone; (0.5 + 0.15 N) Dc between the end walls for N stages, a third of
 * it the HP barrel under its aluminium cladding and half the bare, ribbed exhaust barrel; the horizontal split flange
 * 0.08 Dc proud with its studs from Dc 1 m (smaller ones are left out first); the shaft about 0.6 Dc (back pressure) or
 * 0.45 Dc (vacuum) over the base frame, on a cell centre; the front standard 0.6 Dc long. The steam chest, 0.25 Dc across
 * and 0.8 Dc long, carries one governor valve (N 3 at most) to five under a bar-lift bridge 0.2 Dc high worked by a
 * hydraulic servo 0.13 Dc across; a single-stage turbine (API 611) has one governor valve on a lever and one to three
 * hand valves with handwheels of 0.15 to 0.25 m. The trip-and-throttle valve's body is 0.25 Dc, its handwheel 0.4 to
 * 0.6 m, its hydraulic trip cylinder beside its yoke, its steam line 0.15 Dc. Gland condenser, drains, lube console and
 * instrument tubing are left out (survey: leave out first). The coupling's hub turns.
 */
final class SteamTurbineTrain {
    /** A set's power, MW: about 5 Dc² (survey, within a factor of 2; 13 MW at about 1.6 m). */
    static double power(double d) {
        return 5 * d * d;
    }

    /**
     * The turbine's speed, rev/min, to the next 100: the last stage's tip (about 0.8 Dc across) at 300 m/s, 3,000 to
     * 13,500 rpm (API 612 sets; the 13 MW set turns 4,500 rpm); a gearbox matches it to the machine it drives.
     */
    static double speed(double d) {
        return Math.round(Math.max(3000, Math.min(13500, 7200 / d)) / 100) * 100.0;
    }

    final double d, hp, casing, rise, flange;
    /** An LP hood's half width where the casing is an LP hood (an LP turbine above one casing), else 0. */
    final double hood;
    final int stages, valves;
    final boolean vacuum;
    /** Stations along z from the front standard's front face: its back, the casing's HP end wall, the HP barrel's end, the cone's end, the exhaust end wall, the rear pedestal. */
    final double standard, hpEnd, hpBarrel, coneEnd, exhaustEnd, pedestal0, pedestal1;
    /** The exhaust barrel's middle, the steam chest's axis. */
    final double exhaust, chest;

    /**
     * The casing's profile from its HP end wall: each barrel's start and end (from the front standard's front) and radius,
     * one barrel per section, short cones between them. A casing of one section has today's two barrels (the HP end and
     * the exhaust end) and its cone.
     */
    final double[] barrelStart, barrelEnd, barrelRadius;

    /** A turbine of one section ({@link #SteamTurbineTrain(double, int, boolean, double, double[])}). */
    SteamTurbineTrain(double d, int stages, boolean vacuum, double rise) {
        this(d, stages, vacuum, rise, new double[]{1}, 0);
    }

    /**
     * A turbine of exhaust-end casing {@code d} and {@code stages}, exhausting to a condenser where {@code vacuum}, its
     * shaft {@code rise} over its base frame; its casing stepped into one barrel per section, each as long as its
     * {@code drops} share (batch 2026-11-15-equipment-visual-design, owner: the HP turbine includes the MP and LP
     * sections). The barrels: the front one the HP end's ({@link #hp}), the last one Dc, a middle one 0.85 Dc (0.9 Dc
     * behind a back-pressure HP end). Every station that places a nozzle, the steam chest or a solid stays where one
     * section put it: the end walls, {@link #coneEnd} and {@link #exhaust}.
     */
    SteamTurbineTrain(double d, int stages, boolean vacuum, double rise, double[] drops) {
        this(d, stages, vacuum, rise, drops, 0);
    }

    /**
     * A turbine whose casing is an LP hood {@code hood} either side of its shaft ({@link #hood}): an LP turbine above one
     * casing (owner: "LP=LP"), the steam chest and the trip-and-throttle valve over and beside the hood. 0 for barrels.
     */
    SteamTurbineTrain(double d, int stages, boolean vacuum, double rise, double[] drops, double hood) {
        this.hood = hood;
        this.d = d;
        this.stages = stages;
        this.vacuum = vacuum;
        this.rise = rise;
        hp = hood > 0 ? 2 * hood : (vacuum ? .65 : .8) * d;
        casing = (.5 + .15 * stages) * d;
        flange = .08 * d;
        valves = Math.max(1, Math.min(5, (stages - 1) / 2));
        standard = .6 * d;
        hpEnd = standard + .08 * d + .04;
        hpBarrel = hpEnd + .3 * casing;
        coneEnd = hpEnd + .5 * casing;
        exhaustEnd = hpEnd + casing;
        pedestal0 = exhaustEnd + .08 * d + .03;
        pedestal1 = pedestal0 + .25 * d + .05;
        exhaust = (coneEnd + exhaustEnd) / 2;
        chest = hpEnd + Math.max(.14 * d, .15 * casing);
        int k = drops.length;
        barrelStart = new double[Math.max(2, k)];
        barrelEnd = new double[barrelStart.length];
        barrelRadius = new double[barrelStart.length];
        if (k <= 1) {
            barrelStart[0] = hpEnd;
            barrelEnd[0] = hpBarrel;
            barrelRadius[0] = hp / 2;
            barrelStart[1] = coneEnd;
            barrelEnd[1] = exhaustEnd;
            barrelRadius[1] = d / 2;
            return;
        }
        // Short cones between the barrels; the barrels share what is left by their drops. The front barrel reaches past the
        // steam chest on its top; the last starts before the exhaust branch it carries (its radius as one section gave it).
        double cone = Math.min(.15 * d, .1 * casing), room = casing - (k - 1) * cone, total = 0;
        for (double x : drops) total += Math.max(0, x);
        double[] length = new double[k];
        for (int i = 0; i < k; i++) length[i] = room * (total > 0 ? Math.max(0, drops[i]) / total : 1.0 / k);
        double branch = Math.min(.2 * d, .25 * casing - .02 * d);
        double first = chest - hpEnd + chestRadius() + .03, last = casing - (.75 * casing - branch - .02 * d), middle = .12 * casing;
        length[0] = Math.max(length[0], first);
        length[k - 1] = Math.max(length[k - 1], last);
        if (k > 2) {
            double rest = room - length[0] - length[k - 1];
            // A middle barrel keeps a share of the casing; the last, then the front, give way to it down to their least.
            if (rest < middle * (k - 2)) {
                double need = middle * (k - 2) - rest, give = Math.min(need, Math.max(0, length[k - 1] - last));
                length[k - 1] -= give;
                need -= give;
                give = Math.min(need, Math.max(0, length[0] - first));
                length[0] -= give;
                rest = room - length[0] - length[k - 1];
            }
            double share = 0;
            for (int i = 1; i < k - 1; i++) share += length[i];
            for (int i = 1; i < k - 1; i++) length[i] = share > 0 ? rest * length[i] / share : rest / (k - 2);
        } else {
            length[1] = Math.max(room - length[0], last);
            length[0] = room - length[1];
        }
        double z = hpEnd;
        for (int i = 0; i < k; i++) {
            barrelStart[i] = z;
            barrelEnd[i] = i == k - 1 ? exhaustEnd : z + length[i];
            barrelRadius[i] = i == 0 ? hp / 2 : i == k - 1 ? d / 2 : Math.max(.85 * d, (hp + d) / 2) / 2;
            z = barrelEnd[i] + cone;
        }
    }

    /** The last barrel's start: the exhaust end's, where the cladding ends and the casing's feet stand. */
    double lastBarrel() {
        return barrelStart[barrelStart.length - 1];
    }

    /** The rear pedestal's back face from the front standard's front. */
    double length() {
        return pedestal1;
    }

    /** The steam chest's axis over the base. */
    double chestAxis() {
        return rise + hp / 2 + .08 * d;
    }

    double chestRadius() {
        return .125 * d;
    }

    /** The trip-and-throttle valve's body radius, its handwheel across, the steam line's outside diameter (0.15 Dc, 0.05 m at least). */
    double valveBody() {
        return Math.max(.06, .125 * d);
    }

    double handwheel() {
        return Math.max(.4, Math.min(.6, .15 * d + .3));
    }

    double steamLine() {
        return Math.max(.05, .15 * d);
    }

    /** The least offset of the trip-and-throttle valve from the shaft along +x: clear of the steam chest's end and the HP casing's split flange. */
    double valveOffset() {
        return Math.max(.4 * d + .2 + valveBody(), hp / 2 + flange + valveBody() + .08);
    }

    /** The governor actuator's reach in front of the front standard. */
    double frontReach() {
        return .8 * Math.max(.06, .1 * d) + .02;
    }

    /** How far the turbine reaches to -x from its shaft: the governor's servo, the split flange. */
    double leftReach() {
        return Math.max(Math.max(.63 * d + .02, .5 * d + flange + .02), hood + .04 * d + .02);
    }

    // ---- Drawing ----------------------------------------------------------------------------------------------------

    /**
     * Draws the turbine on {@code base} (the base frame's top), its shaft along z at x {@code a}, its front standard's
     * front face at {@code z0}; the trip-and-throttle valve's body centred at (xv, yv, zv), its inlet towards +x, its
     * outlet to the steam chest's +x end. The shaft end follows the rear pedestal ({@link #couple}).
     */
    void draw(ProcessUnit u, double a, double base, double z0, double xv, double yv, double zv) {
        var m = u.mesh;
        double shaft = base + rise, r = d / 2, e = flange;
        int n = ProcessUnit.sides(d);
        var f = Frame.of(new double[]{a, shaft, 0}, 2, 1);
        double zs = z0 + standard, zh = z0 + hpEnd, z1 = z0 + hpBarrel, z2 = z0 + coneEnd, ze = z0 + exhaustEnd;

        // The front standard over the front bearing and its cap; the governor actuator and the overspeed trip on its face.
        double sx = Math.max(.2, .32 * d), top = shaft + Math.max(.12, .2 * d), ga = Math.max(.06, .1 * d);
        u.box(new double[]{a - sx, base, z0}, new double[]{a + sx, top, zs}, Material.TURBINE_CASTING, true);
        sole(u, a - sx, a + sx, z0, zs, base, false);
        u.box(new double[]{a - .6 * sx, top, z0 + .25 * standard}, new double[]{a + .6 * sx, top + .02 + .04 * d, zs - .25 * standard}, Material.TURBINE_CASTING, false);
        u.box(new double[]{a - ga, shaft + .02, z0 - .8 * ga}, new double[]{a + ga, shaft + .02 + 1.8 * ga, z0}, Material.ACTUATOR, true);
        u.serviceHousing=new double[]{a-ga,shaft+.02,z0-.8*ga,a+ga,shaft+.02+1.8*ga,z0};
        m.cylinder(Frame.of(new double[]{a + .55 * sx, shaft - .05 * d - .05, 0}, 2, 1), .04 * d + .02, z0 - .05 * d - .03, z0, 10, Material.TURBINE_CASTING);

        if (hood > 0) {
            // An LP turbine above one casing (W6): its LP casing and the pedestal the tandem casings have; no HP steam chest
            // and no trip-and-throttle valve (its inlet riser and exhaust neck are the design's, SteamTurbineDesign.build).
            lpCasing(u, a, base, z0, shaft, f, n);
            pedestal(u, a, base, shaft, z0 + pedestal0, z0 + pedestal1, d);
            return;
        }
        casing(u, a, base, z0, shaft, f, n);

        // The rear bearing pedestal and its cap.
        double px = Math.max(.15, .25 * d), p0 = z0 + pedestal0, p1 = z0 + pedestal1, pt = shaft + .15 * d;
        u.box(new double[]{a - px, base, p0}, new double[]{a + px, pt, p1}, Material.TURBINE_CASTING, true);
        sole(u, a - px, a + px, p0, p1, base, false);
        u.box(new double[]{a - .6 * px, pt, p0 + .2 * (p1 - p0)}, new double[]{a + .6 * px, pt + .02 + .03 * d, p1 - .2 * (p1 - p0)}, Material.TURBINE_CASTING, false);

        steamChest(u, a, base + chestAxis(), z0 + chest);
        tripThrottle(u, a, xv, yv, zv, base + chestAxis(), z0 + chest);
    }

    // ---- An LP turbine above one casing (W6) ----------------------------------------------------------------------

    /** Whether the LP hood is a double flow's (above {@link SteamTurbineDesign#DOUBLE_FLOW}): over the whole casing. */
    boolean doubleFlowHood() {
        return 2 * hood > SteamTurbineDesign.LP_WIDTH * d + 1e-9;
    }

    /** The LP inlet's outside diameter: a quarter of Dc, a pipe's largest at most. */
    double inletOutside() {
        return Math.min(PipeSizes.MAX_OUTSIDE, .25 * d);
    }

    /** A single flow's inlet belt's length from the HP end wall: a fifth of the casing, room for the inlet, at most 0.35 of it. */
    double beltLength() {
        return Math.min(Math.max(.2 * casing, inletOutside() + .12 * d), .35 * casing);
    }

    /** A single flow's flare from the belt to the hood, its length. */
    double flareLength() {
        return coneEnd - hpEnd - beltLength();
    }

    /** Where the inlet riser stands from the front standard's front: over the belt's middle, or a double flow's hood's middle. */
    double inletStation() {
        return doubleFlowHood() ? (hpEnd + exhaustEnd) / 2 : hpEnd + beltLength() / 2;
    }

    /** Where the exhaust hood starts from the front standard's front: the flare's end, or the HP end wall on a double flow. */
    double hoodStart() {
        return doubleFlowHood() ? hpEnd : coneEnd;
    }

    /** The casing's top over the shaft where the inlet riser stands: the belt's, or the hood's. */
    double inletTop() {
        return doubleFlowHood() ? hood : .32 * d;
    }

    /** The inlet's dome radius: the riser's wafer and some, no wider than the belt. */
    double domeRadius() {
        double r = inletOutside() / 2 + .04 * d;
        return doubleFlowHood() ? r : Math.min(r, beltLength() / 2 - .01);
    }

    /**
     * The LP casing (W6; owner on the first LP drawing: "really need to improve its visual"): a single flow's inlet belt
     * (0.32 Dc), its casing flaring to 0.6 Dc with two girth ribs, its joint flange and a foot under the belt, then the
     * exhaust hood at the rear only; a double flow's hood over the whole length. The glands; the interior as before.
     */
    private void lpCasing(ProcessUnit u, double a, double base, double z0, double shaft, Frame f, int n) {
        var m = u.mesh;
        double zs = z0 + standard, zh = z0 + hpEnd, ze = z0 + exhaustEnd, zc = z0 + hoodStart();
        if (doubleFlowHood()) hood(u, a, base, shaft, zh, ze, hood, true, d);
        else {
            double rb = .32 * d, rf = .6 * d, zb = zh + beltLength(), th = Math.max(.05, .1 * d);
            m.prism(f, .1 * d + .02, zs, zh, n, Material.TURBINE_CASTING);
            m.annulus(f, 0, rb, zh, n, -1, Material.CLADDING);
            m.prism(f, rb, zh, zb, n, Material.CLADDING);
            m.frustum(f, rb, rf, zb, zc, n, Material.CLADDING);
            for (int k = 1; k <= 2; k++) {
                double z = zb + (zc - zb) * k / 3, r = rb + (rf - rb) * k / 3, w = .02 + .005 * d;
                // Its inside reaches the flare at its narrow edge.
                m.hoop(f, r - (rf - rb) * w / (zc - zb) - .01, r + .025 * d, z - w, z + w, n, Material.TURBINE_CASTING);
            }
            for (int side = -1; side <= 1; side += 2) {
                ProcessUnit.flangeLedge(m, a, side, zh, rb, zb, rb, shaft - th / 2, shaft + th / 2, flange, true, false,
                        Material.CLADDING);
                ProcessUnit.flangeLedge(m, a, side, zb, rb, zc, rf, shaft - th / 2, shaft + th / 2, flange, false, true,
                        Material.CLADDING);
                studs(m, a, side, zh, rb, zb, rb, shaft + th / 2, flange);
                studs(m, a, side, zb, rb, zc, rf, shaft + th / 2, flange);
            }
            u.box(new double[]{a - .2 * d, base, zh + beltLength() / 4}, new double[]{a + .2 * d, shaft - rb, zh + .75 * beltLength()}, Material.TURBINE_CASTING, true);
            sole(u, a - .2 * d, a + .2 * d, zh + beltLength() / 4, zh + .75 * beltLength(), base, false);
            u.solids.add(ProcessUnit.Solid.rod(new double[]{a, shaft, 0}, 2, zh, zc, rf, 0));
            u.round(a, shaft, zh, zb, rb);
            hood(u, a, base, shaft, zc, ze, hood, false, d, false);
        }
        u.volumes.add(ProcessUnit.Solid.rod(new double[]{a, shaft, 0}, 2, zh + .05, ze - .05, .9 * hood, 0));
    }

    /**
     * The barrels' casing on the shaft at (a, shaft), its front standard's front at {@code z0}: the clad HP end wall, the
     * clad barrels of the sections before the last and the cones between them, the bare exhaust barrel and its end wall;
     * the cladding's edge over the bare casing, the exhaust barrel's girth ribs; the glands at both ends; the split flange,
     * its studs and the casing's feet.
     */
    private void casing(ProcessUnit u, double a, double base, double z0, double shaft, Frame f, int n) {
        var m = u.mesh;
        double r = d / 2, e = flange, zs = z0 + standard, zh = z0 + hpEnd, ze = z0 + exhaustEnd, z2;
        int last = barrelStart.length - 1;
        z2 = z0 + lastBarrel();
        m.annulus(f, 0, hp / 2, zh, n, -1, Material.CLADDING);
        for (int k = 0; k <= last; k++) {
            double s = z0 + barrelStart[k], t = z0 + barrelEnd[k], rk = barrelRadius[k];
            m.prism(f, rk, s, t, n, k == last ? Material.TURBINE_CASTING : Material.CLADDING);
            if (k < last && barrelRadius[k + 1] > rk) m.frustum(f, rk, barrelRadius[k + 1], t, z0 + barrelStart[k + 1], n, Material.CLADDING);
            else if (k < last) m.prism(f, rk, t, z0 + barrelStart[k + 1], n, Material.CLADDING);
            u.round(a, shaft, s, t, rk);
        }
        m.annulus(f, 0, r, ze, n, 1, Material.TURBINE_CASTING);
        m.hoop(f, r, r + .02 + .01 * d, z2, z2 + .04, n, Material.CLADDING);
        if (d >= 1) {
            int ribs = Math.max(1, (int) Math.round((exhaustEnd - coneEnd) / (.35 * d))); // as many as one section's exhaust barrel had
            for (int k = 1; k <= ribs; k++) {
                double z = z2 + (ze - z2) * k / (ribs + 1), w = .02 + .005 * d;
                m.hoop(f, r, r + .025 * d, z - w, z + w, n, Material.TURBINE_CASTING);
            }
        }
        m.prism(f, .1 * d + .02, zs, zh, n, Material.TURBINE_CASTING);
        m.prism(f, .1 * d + .02, ze, z0 + pedestal0, n, Material.TURBINE_CASTING);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{a, shaft, 0}, 2, zh, ze, r, 0));
        u.volumes.add(ProcessUnit.Solid.rod(new double[]{a, shaft, 0}, 2, zh + .05, ze - .05, .9 * hp / 2, 0));

        // The horizontal split flange along both sides of every barrel and cone, its studs on top from 1 m; the casing's
        // feet under it before the exhaust barrel.
        double th = Math.max(.05, .1 * d);
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k <= last; k++) {
                double s = z0 + barrelStart[k], t = z0 + barrelEnd[k], rk = barrelRadius[k];
                ProcessUnit.flangeLedge(m, a, side, s, rk, t, rk, shaft - th / 2, shaft + th / 2, e, k == 0, k == last,
                        k == last ? Material.TURBINE_CASTING : Material.CLADDING);
                if (k < last) ProcessUnit.flangeLedge(m, a, side, t, rk, z0 + barrelStart[k + 1], barrelRadius[k + 1],
                        shaft - th / 2, shaft + th / 2, e, false, false, Material.CLADDING);
            }
            if (d >= 1) {
                int studs = (int) Math.floor((ze - zh) / .3);
                for (int k = 0; k < studs; k++) {
                    double z = zh + (ze - zh) * (k + .5) / studs, x = a + side * (radius(z - z0) + .55 * e);
                    m.box(new double[]{x - .025, shaft + th / 2, z - .025}, new double[]{x + .025, shaft + th / 2 + .06, z + .025}, ALL_FACES & ~4, Material.BOLT);
                }
            }
            // The feet, solids, stand where one section placed them (at its cone's end, on its profile), so the stepped
            // casing keeps the cells a placed turbine has.
            double zf1 = z0 + coneEnd - .06, zf0 = Math.max(zh + .02, zf1 - .2 * d), x = a + side * (oneSection((zf0 + zf1) / 2 - z0) + .55 * e), w = .02 + .02 * d;
            u.box(new double[]{x - w, base, zf0}, new double[]{x + w, shaft - th / 2, zf1}, Material.TURBINE_CASTING, true);
            sole(u, x - w, x + w, zf0, zf1, base, true);
        }
    }

    /**
     * Studs on a split flange's top {@code y} along a casing's {@code side}, about 0.3 m apart from station {@code z0}
     * (the casing's radius there {@code r0}) to {@code z1} ({@code r1}), on the middle of the {@code out} it stands proud.
     */
    static void studs(Mesh m, double a, int side, double z0, double r0, double z1, double r1, double y, double out) {
        int count = Math.max(1, (int) Math.floor((z1 - z0) / .3));
        for (int k = 0; k < count; k++) {
            double t = (k + .5) / count, z = z0 + (z1 - z0) * t, x = a + side * (r0 + (r1 - r0) * t + .55 * out);
            m.box(new double[]{x - .025, y, z - .025}, new double[]{x + .025, y + .06, z + .025}, ALL_FACES & ~4, Material.BOLT);
        }
    }

    /**
     * The sole plate's two lips beside a cast foot from (x0, z0) to (x1, z1) on the base frame's top {@code base}, either side
     * of the shaft or, {@code along}, before and behind the foot: a nut at each end of a lip (one where the foot is narrow).
     * A lip stays in the foot's own cells ({@link #lip}).
     */
    static void sole(ProcessUnit u, double x0, double x1, double z0, double z1, double base, boolean along) {
        double top = base + ProcessUnit.BASE_PLATE;
        int axis = along ? 2 : 0;
        for (int side = 0; side < 2; side++) {
            double[] lo = {x0, base, z0}, hi = {x1, top, z1};
            double out = side == 0 ? lip(lo[axis] - Math.floor(lo[axis])) : lip(Math.ceil(hi[axis]) - hi[axis]);
            if (out == 0) continue;
            if (side == 0) {
                hi[axis] = lo[axis];
                lo[axis] -= out;
            } else {
                lo[axis] = hi[axis];
                hi[axis] += out;
            }
            u.box(lo, hi, ALL_FACES & ~4 & ~(1 << (2 * axis + 1 - side)), Material.TURBINE_CASTING, false);
            double middle = (lo[axis] + hi[axis]) / 2;
            for (double t : along ? ends(x0, x1) : ends(z0, z1)) nut(u.mesh, along ? t : middle, top, along ? middle : t);
        }
    }

    /** How far a sole plate stands out for its nuts, m: 0.06 where its cell has {@code room}, none under 0.03. */
    private static double lip(double room) {
        return room < .035 ? 0 : Math.min(.06, room - .005);
    }

    /** Where nuts stand along a lip from {@code from} to {@code to}: near both ends, or its middle under 0.2 m. */
    private static double[] ends(double from, double to) {
        return to - from < .2 ? new double[]{(from + to) / 2} : new double[]{from + .05, to - .05};
    }

    private static void nut(Mesh m, double x, double y, double z) {
        m.flangeNut(Frame.of(new double[]{x, y, z}, 1, 1), .024, 0, .024, 6, Material.BOLT);
    }

    /**
     * The side of a prism of radius {@code r} on {@code f} from {@code z0} to {@code z1} over the angles {@code from} to
     * {@code to} only (a vault: an LP hood's or a bearing cap's half-round top on its box), in as many of {@code n} facets
     * (at the mesh's detail) as the arc spans, lit as the round body; its edges at {@code from} and {@code to} left open
     * for the part it closes. Here, not in {@link Mesh}, which another thread of the batch owns.
     */
    static void vault(Mesh m, Frame f, double r, double z0, double z1, int n, double from, double to, Material material) {
        n = m.detail().sides(n);
        int count = Math.max(1, (int) Math.round(n * (to - from) / (2 * Math.PI)));
        double chord = 2 * r * DeterministicMath.sin((to - from) / count / 2);
        var shading = new Mesh.Radial(f.origin(), f.axis());
        var along = new Mesh.Uv(f.along(z0), f.axis(), 0, material.period());
        for (int i = 0; i < count; i++) {
            double a0 = from + (to - from) * i / count, a1 = from + (to - from) * (i + 1) / count;
            var w0 = f.at(a0, r, z0);
            var around = new Mesh.Uv(w0, Mesh.neg(Mesh.unit(Mesh.sub(f.at(a1, r, z0), w0))), -i * chord, material.period());
            m.add(List.of(w0, f.at(a1, r, z0), f.at(a1, r, z1), f.at(a0, r, z1)), f.along((z0 + z1) / 2), shading, material, around, along);
        }
    }

    /**
     * An LP casing's exhaust hood along z at (a, shaft) from {@code z1} to {@code z2} (batch 2026-11-15-equipment-visual-design,
     * W3 and W6; redrawn in batch 2026-12-22-model-texture-review from photographs of condensing turbines, owner on the duct
     * sheet it wore: "doesn't look really good"): smooth painted plate ({@link Material#TURBINE_HOOD}). A box {@code half}
     * either side from {@code base} to the shaft line; an arched cover set in 0.06 Dc at both ends, its shoulders rounded
     * into end walls that radial ribs stiffen; the bolted joint flange all round between them (0.04 Dc proud, as deep as
     * the casing's split flange); girth ribs, up the box's walls and on over the cover at the same stations; a gland cone
     * 0.08 Dc out from each end wall; a double flow's relief diaphragm on its cover. It collides as the box and the round
     * body over its whole length.
     */
    static void hood(ProcessUnit u, double a, double base, double shaft, double z1, double z2, double half, boolean doubleFlow, double d) {
        hood(u, a, base, shaft, z1, z2, half, doubleFlow, d, true);
    }

    /** {@link #hood}, its front gland cone left out where {@code frontGland} is false (a casing joins it there and hides it). */
    static void hood(ProcessUnit u, double a, double base, double shaft, double z1, double z2, double half, boolean doubleFlow, double d, boolean frontGland) {
        var m = u.mesh;
        var axis = Frame.of(new double[]{a, shaft, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * half);
        // The cover set in 0.06 Dc, but no further than the cell its end stands in: a unit's cells are those its facets
        // reach (W6). Where a casing joins the hood its cover starts at the joint, or the gap between them shows.
        double c1 = frontGland ? Math.min(z1 + .06 * d, Math.floor(z1) + 1 - 1e-3) : z1, c2 = coverEnd(z2, d), th = Math.max(.05, .1 * d), e = .04 * d;
        double bend = SHOULDER * d, front = frontGland ? bend : 0, gland = .35 * half, w = (.02 + .01 * d) / 2;
        u.box(new double[]{a - half, base, z1}, new double[]{a + half, shaft, z2}, ALL_FACES & ~8, Material.TURBINE_HOOD, true);
        vault(m, axis, half, c1 + front, c2 - bend, n, 0, Math.PI, Material.TURBINE_HOOD);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{a, shaft, 0}, 2, z1, z2, half, 0));
        for (int end = -1; end <= 1; end += 2) {
            double c = end < 0 ? c1 : c2, turn = end < 0 ? front : bend;
            if (turn > 0) shoulder(m, axis, half, turn, c, end, n, Material.TURBINE_HOOD);
            int count = arc(m, n);
            var cap = new java.util.ArrayList<double[]>();
            for (int i = 0; i <= count; i++) cap.add(axis.at(Math.PI * i / count, half - turn, c));
            m.flat(cap, new double[]{0, 0, end}, Material.TURBINE_HOOD);
            // A casing that joins the hood closes against a square end wall, which it hides.
            for (int k = 1; k < 6 && turn > 0; k++) endRib(m, axis, Math.PI * k / 6, gland + .02, half - bend, c, c + end * .045 * d, w, Material.TURBINE_HOOD);
        }
        // The joint flange all round: at the ends within the end walls' cells, none where a casing joins the hood.
        double f1 = frontGland ? Math.max(0, Math.min(e, z1 - Math.floor(z1) - 1e-3)) : 0, f2 = Math.max(0, Math.min(e, Math.floor(z2) + 1 - z2 - 1e-3));
        u.splitFlange(new double[]{a - half - e, shaft - th / 2, z1 - f1}, new double[]{a + half + e, shaft + th / 2, z2 + f2}, Material.TURBINE_HOOD);
        int ribs = Math.max(1, (int) Math.round((z2 - z1) / (.5 * d)) - 1);
        for (int k = 1; k <= ribs; k++) {
            double z = z1 + (z2 - z1) * k / (ribs + 1);
            for (int side = -1; side <= 1; side += 2) {
                double x0 = side < 0 ? a - half - .06 * d : a + half, x1 = side < 0 ? a - half : a + half + .06 * d;
                m.box(new double[]{x0, base, z - w}, new double[]{x1, shaft - th / 2, z + w}, ALL_FACES & ~(side < 0 ? 2 : 1), Material.TURBINE_HOOD);
            }
            arch(m, axis, half, half + e, z - w, z + w, n, Material.TURBINE_HOOD);
        }
        // The glands: a cone from each end wall out to the shaft's gland, 0.08 Dc long but within the end wall's cell.
        double g1 = Math.min(.08 * d, z1 - Math.floor(z1) - 1e-3), g2 = Math.min(.08 * d, Math.floor(z2) + 1 - z2 - 1e-3);
        if (frontGland && g1 > .02) m.frustum(axis, .1 * d + .02, gland, z1 - g1, z1, n, Material.TURBINE_HOOD);
        if (g2 > .02) m.frustum(axis, gland, .1 * d + .02, z2, z2 + g2, n, Material.TURBINE_HOOD);
        if (doubleFlow) {
            // The relief diaphragm between the front shoulder and the first girth rib.
            double rd = .12 * d, zd = (c1 + bend + z1 + (z2 - z1) / (ribs + 1) - w) / 2, top = shaft + half + .03 + .01 * d;
            var up = Frame.of(new double[]{a, 0, zd}, 1, 1);
            int nd = ProcessUnit.sides(2 * rd);
            m.prism(up, rd, shaft + half - .02, top, nd, Material.TURBINE_HOOD);
            m.disc(up, rd, top, nd, 1, Material.RELIEF_DISC);
        }
        u.round(a, shaft, z1, z2, half);
    }

    /** The bend of an LP hood's rounded shoulders, in Dc. */
    static final double SHOULDER = .12;

    /** Where the arched cover of an LP hood that ends at {@code z2} ends: set in 0.06 Dc, but no further than the cell the hood's end stands in. */
    static double coverEnd(double z2, double d) {
        return Math.max(z2 - .06 * d, Math.ceil(z2) - 1 + 1e-3);
    }

    /**
     * The exhaust's short neck on a casing's crown (radius {@code r} about the shaft, the crown at height {@code crown},
     * {@code fall} lower a metre further forward): from a round root {@code wide} at most up to radius {@code rc} at
     * ({@code zx}, {@code top}). The root stands whole on the crown before {@code back}, where the crown ends, and the neck
     * rakes back from there to a port that stands behind it, so it is open nowhere. The root is sunk under the crown's
     * sides, within the cells of the crown's row.
     */
    static void exhaustNeck(ProcessUnit u, double a, double crown, double r, double fall, double back, double zx, double wide, double rc, double top) {
        double room = crown - Math.floor(crown - .02) - .012 - 2 * wide * fall;
        double root = room >= r ? wide : Math.min(wide, Math.sqrt(r * r - (r - room) * (r - room)));
        double low = crown - (r - Math.sqrt(r * r - root * root)) - 2 * root * fall - .01, zr = Math.min(zx, back - root);
        var m = u.mesh.pipework();
        Frame foot = Frame.of(new double[]{a, low, zr}, 1, 1), head = Frame.of(new double[]{a, top, zx}, 1, 1);
        int n = m.detail().sides(ProcessUnit.sides(2 * wide));
        double[] inside = {a, (low + top) / 2, (zr + zx) / 2};
        var shading = new Mesh.Radial(inside, foot.axis());
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            m.add(List.of(foot.at(a0, root, 0), foot.at(a1, root, 0), head.at(a1, rc, 0), head.at(a0, rc, 0)), inside, shading, Material.PIPE, null, null);
        }
    }

    /** The facets of a half circle of a round of {@code n} sides at the mesh's detail, as {@link #vault} counts them. */
    private static int arc(Mesh m, int n) {
        return Math.max(1, (int) Math.round(m.detail().sides(n) / 2.0));
    }

    /**
     * The rounded shoulder of a half-round cover of radius {@code r}: a quarter bend of radius {@code bend} from the end
     * wall at station {@code c} (facing {@code end} along the axis) into the cover, in two steps, lit as the bend it is.
     */
    private static void shoulder(Mesh m, Frame f, double r, double bend, double c, int end, int n, Material material) {
        int count = arc(m, n), steps = m.detail().full() ? 2 : 1;
        double ring = r - bend, zc = c - end * bend;
        var shading = new Mesh.Torus(f.along(zc), f.axis(), ring);
        for (int s = 0; s < steps; s++) {
            double t0 = Math.PI / 2 * s / steps, t1 = Math.PI / 2 * (s + 1) / steps;
            double r0 = ring + bend * DeterministicMath.sin(t0), r1 = ring + bend * DeterministicMath.sin(t1);
            double s0 = zc + end * bend * DeterministicMath.cos(t0), s1 = zc + end * bend * DeterministicMath.cos(t1);
            for (int i = 0; i < count; i++) {
                double a0 = Math.PI * i / count, a1 = Math.PI * (i + 1) / count;
                var w0 = f.at(a0, r1, s1);
                var around = new Mesh.Uv(w0, Mesh.unit(Mesh.sub(f.at(a1, r1, s1), w0)), 0, material.period());
                var along = new Mesh.Uv(f.along(Math.min(s0, s1)), f.axis(), 0, material.period());
                m.add(List.of(f.at(a0, r0, s0), f.at(a1, r0, s0), f.at(a1, r1, s1), w0), f.along(zc), shading, material, around, along);
            }
        }
    }

    /** A half-round rib over a cover from {@code r0} out to {@code r1} between stations {@code z0} and {@code z1}: its edge and both sides, none of it under the cover's joint. */
    private static void arch(Mesh m, Frame f, double r0, double r1, double z0, double z1, int n, Material material) {
        vault(m, f, r1, z0, z1, n, 0, Math.PI, material);
        int count = arc(m, n);
        for (int i = 0; i < count; i++) {
            double a0 = Math.PI * i / count, a1 = Math.PI * (i + 1) / count;
            for (double z : new double[]{z0, z1})
                m.flat(List.of(f.at(a0, r0 - .03, z), f.at(a1, r0 - .03, z), f.at(a1, r1, z), f.at(a0, r1, z)), new double[]{0, 0, z == z0 ? -1 : 1}, material);
        }
    }

    /** A radial flat-bar rib on an end wall at station {@code c}, at {@code angle} from radius {@code r0} to {@code r1}, its edge at {@code edge}, {@code w} either side. */
    private static void endRib(Mesh m, Frame f, double angle, double r0, double r1, double c, double edge, double w, Material material) {
        var foot = f.along(0);
        var out = Mesh.sub(f.at(angle, 1, 0), foot);
        var across = Mesh.sub(f.at(angle + Math.PI / 2, 1, 0), foot);
        var corner = new double[2][2][2][];
        for (int i = 0; i < 2; i++)
            for (int j = 0; j < 2; j++)
                for (int k = 0; k < 2; k++) {
                    double r = i == 0 ? r0 : r1, s = j == 0 ? -w : w, z = k == 0 ? c : edge;
                    corner[i][j][k] = new double[]{foot[0] + r * out[0] + s * across[0], foot[1] + r * out[1] + s * across[1], z};
                }
        m.flat(List.of(corner[0][0][1], corner[1][0][1], corner[1][1][1], corner[0][1][1]), new double[]{0, 0, edge - c}, material);
        for (int i = 0; i < 2; i++)
            m.flat(List.of(corner[i][0][0], corner[i][1][0], corner[i][1][1], corner[i][0][1]), i == 0 ? Mesh.neg(out) : out, material);
        for (int j = 0; j < 2; j++)
            m.flat(List.of(corner[0][j][0], corner[1][j][0], corner[1][j][1], corner[0][j][1]), j == 0 ? Mesh.neg(across) : across, material);
    }

    /**
     * A casing's bearing pedestal from {@code p0} to {@code p1} along the shaft (K15, W6): its base block on the frame,
     * nuts on its lips, the narrower pedestal body and the half-round bearing cap over the shaft. It collides as the box it stands in (the
     * old pedestal's, so its cells stay).
     */
    static void pedestal(ProcessUnit u, double a, double base, double shaft, double p0, double p1, double d) {
        var m = u.mesh;
        double px = Math.max(.15, .25 * d), cap = .15 * d, foot = Math.max(.05, .06 * d);
        u.solids.add(ProcessUnit.Solid.box(new double[]{a - px, base, p0}, new double[]{a + px, shaft + cap, p1}));
        m.box(new double[]{a - px, base, p0}, new double[]{a + px, base + foot, p1}, ALL_FACES & ~4, Material.TURBINE_CASTING);
        m.box(new double[]{a - cap, base + foot, p0}, new double[]{a + cap, shaft, p1}, ALL_FACES & ~12, Material.TURBINE_CASTING);
        for (int side = -1; side <= 1; side += 2)
            for (double z : ends(p0, p1)) nut(m, a + side * (cap + px) / 2, base + foot, z);
        var axis = Frame.of(new double[]{a, shaft, 0}, 2, 1);
        int n = ProcessUnit.sides(2 * cap), count = Math.max(1, (int) Math.round(n / 2.0));
        vault(m, axis, cap, p0, p1, n, 0, Math.PI, Material.TURBINE_CASTING);
        for (double z : new double[]{p0, p1}) {
            var end = new java.util.ArrayList<double[]>();
            for (int i = 0; i <= count; i++) end.add(axis.at(Math.PI * i / count, cap, z));
            m.flat(end, new double[]{0, 0, z == p0 ? -1 : 1}, Material.TURBINE_CASTING);
        }
    }

    /** A casing of one section's radius at station {@code z} from the front standard's front: the HP barrel's, the cone's, the exhaust barrel's. */
    private double oneSection(double z) {
        if (z <= hpBarrel) return hp / 2;
        if (z >= coneEnd) return d / 2;
        return hp / 2 + (d - hp) / 2 * (z - hpBarrel) / (coneEnd - hpBarrel);
    }

    /** The casing's radius at station {@code z} from the front standard's front: a barrel's, or a cone's between two. */
    double radius(double z) {
        int last = barrelStart.length - 1;
        if (z <= barrelEnd[0]) return barrelRadius[0];
        for (int k = 0; k < last; k++) {
            if (z <= barrelEnd[k]) return barrelRadius[k];
            if (z < barrelStart[k + 1])
                return barrelRadius[k] + (barrelRadius[k + 1] - barrelRadius[k]) * (z - barrelEnd[k]) / (barrelStart[k + 1] - barrelEnd[k]);
        }
        return barrelRadius[last];
    }

    /**
     * The shaft end behind the rear pedestal: the shaft and the half coupling at {@code face} (a block face), under its
     * guard on {@code base}, turning at the turbine's shown speed; a {@link EquipmentShape.ShaftEnd.Role#DRIVER_OUTPUT}.
     */
    void couple(ProcessUnit u, double a, double base, double z0, double face, double rs, double rpm) {
        u.coupling(a, base + rise, z0 + pedestal1, face, 1, rs, base, ProcessUnit.shown(rpm), EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
    }

    /**
     * The steam chest across the HP end's top at (yc, zc), its covers' flanges at both ends (steam in at +x). Its
     * governor valves' bonnets and spindles rise to a bar-lift bridge 0.2 Dc over it, which a hydraulic servo on a bracket
     * beyond its -x end lifts by a lever; a single-stage turbine's one governor valve hangs on the servo's lever, and one to
     * three hand valves (1, 2 from 1.2 m, 3 from 2.2 m) stand beside it with their handwheels.
     */
    private void steamChest(ProcessUnit u, double a, double yc, double zc) {
        var m = u.mesh;
        double rc = chestRadius(), xl = a - .4 * d, xr = a + .4 * d, cap = .03 + .01 * d, rf = rc + .02 + .01 * d;
        var fc = Frame.of(new double[]{0, yc, zc}, 0, 1);
        int nc = ProcessUnit.sides(2 * rc);
        m.prism(fc, rc, xl, xr, nc, Material.CLADDING);
        m.cylinder(fc, rf, xl - cap, xl, nc, Material.FLANGE);
        m.cylinder(fc, rf, xr, xr + cap, nc, Material.FLANGE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{0, yc, zc}, 0, xl - cap, xr + cap, rf, 0));
        double ct = yc + rc, bar = ct + .2 * d, w = Math.max(.04, .05 * d), xs = xl - cap - .03 - .065 * d, rs = Math.max(.04, .065 * d), st = bar + .08 * d;
        // The servo on its bracket beyond the -x end, its piston rod.
        m.cylinder(Frame.of(new double[]{xs, 0, zc}, 1, 1), rs, yc - .06 * d, st, 12, Material.ACTUATOR);
        m.bar(new double[]{xl - cap, yc, zc}, new double[]{xs, yc, zc}, Math.max(.04, .04 * d), new double[]{0, 1, 0}, Material.TURBINE_CASTING);
        m.cylinder(Frame.of(new double[]{xs, 0, zc}, 1, 1), .015 + .006 * d, st, st + .06 * d + .02, 6, Material.PIPE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{xs, 0, zc}, 1, yc - .06 * d, st, rs, 0));
        double lever = st + .06 * d + .02;
        if (stages >= 2) {
            for (int k = 0; k < valves; k++) spindle(m, a - .28 * d + .56 * d * (k + .5) / valves, ct, bar, zc);
            for (int s = -1; s <= 1; s += 2)
                m.bar(new double[]{a + s * .34 * d, ct - .02, zc}, new double[]{a + s * .34 * d, bar + w / 2, zc}, w, new double[]{0, 0, 1}, Material.TURBINE_CASTING);
            m.bar(new double[]{a - .37 * d, bar, zc}, new double[]{a + .37 * d, bar, zc}, 1.2 * w, new double[]{0, 1, 0}, Material.TURBINE_CASTING);
            m.bar(new double[]{xs, lever, zc}, new double[]{a - .37 * d, bar + .6 * w, zc}, .8 * w, new double[]{0, 0, 1}, Material.TURBINE_CASTING);
            u.solids.add(ProcessUnit.Solid.box(new double[]{a - .37 * d, ct, zc - .6 * w}, new double[]{a + .37 * d, bar + .6 * w, zc + .6 * w}));
            return;
        }
        double xg = a - .15 * d, gTop = ct + .12 * d;
        spindle(m, xg, ct, gTop, zc);
        m.bar(new double[]{xs, lever, zc}, new double[]{xg, gTop, zc}, .8 * w, new double[]{0, 0, 1}, Material.TURBINE_CASTING);
        int hand = d < 1.2 ? 1 : d < 2.2 ? 2 : 3;
        double hw = Math.max(.15, Math.min(.25, .08 * d + .1)) / 2;
        for (int k = 0; k < hand; k++) {
            double x = a + .05 * d + k * (2 * hw + .04), yh = ct + .1 * d + .06;
            spindle(m, x, ct, yh, zc);
            var fw = Frame.of(new double[]{x, 0, zc}, 1, 1);
            m.ring(fw, hw - .025, hw, yh - .015, yh + .015, 12, 3, Material.ACTUATOR);
            m.bar(new double[]{x - hw + .02, yh, zc}, new double[]{x + hw - .02, yh, zc}, .02, new double[]{0, 1, 0}, Material.ACTUATOR);
            m.bar(new double[]{x, yh, zc - hw + .02}, new double[]{x, yh, zc + hw - .02}, .02, new double[]{0, 1, 0}, Material.ACTUATOR);
        }
    }

    /** A governor or hand valve on the chest's top {@code from} at (x, zc): its bonnet and its spindle up to {@code to}. */
    private void spindle(Mesh m, double x, double from, double to, double zc) {
        var up = Frame.of(new double[]{x, 0, zc}, 1, 1);
        double bonnet = from + .06 * d + .02;
        m.cylinder(up, .04 * d + .015, from - .02, bonnet, 10, Material.TURBINE_CASTING);
        m.cylinder(up, Math.max(.012, .01 * d + .006), bonnet, to, 6, Material.PIPE);
    }

    /**
     * The trip-and-throttle valve, its body centred at (xv, yv, zv): a globe body, its outlet's neck and flange towards
     * the steam chest and its inlet's towards +x; the bonnet, the
     * yoke's two arms and head, the stem and the handwheel on top; the hydraulic trip cylinder on a bracket beside the
     * yoke. Its outlet line runs to the chest's +x cover at (yc, zc), jogging where the valve stands off the chest's row.
     */
    private void tripThrottle(ProcessUnit u, double a, double xv, double yv, double zv, double yc, double zc) {
        var pipework = u.mesh.pipework();
        var m = u.mesh;
        double rb = valveBody(), od = steamLine(), rf = PipeSizes.flange(od) / 2 + .02, neck = .55 * rb, hw = handwheel();
        int nv = ProcessUnit.sides(2 * rb);
        pipework.sphere(new double[]{xv, yv, zv}, rb, nv, Material.VALVE_BODY);
        var fx = Frame.of(new double[]{0, yv, zv}, 0, 1);
        pipework.prism(fx, neck, xv - rb - .05, xv - .5 * rb, 12, Material.VALVE_BODY);
        pipework.cylinder(fx, rf, xv - rb - .08, xv - rb - .05, 12, Material.FLANGE);
        pipework.prism(fx, neck, xv + .5 * rb, xv + rb + .05, 12, Material.VALVE_BODY);
        pipework.cylinder(fx, rf, xv + rb + .05, xv + rb + .08, 12, Material.FLANGE);
        double yB = yv + rb + .08 * d + .03, yY = yB + .3 * d + .1, arm = .03 * d + .02, head = .04 + .02 * d, yH = yY + head + .08;
        var up = Frame.of(new double[]{xv, 0, zv}, 1, 1);
        pipework.cylinder(up, .6 * rb, yv + .5 * rb, yB, nv, Material.VALVE_BODY);
        for (int s = -1; s <= 1; s += 2)
            m.bar(new double[]{xv, yB - .01, zv + s * .5 * rb}, new double[]{xv, yY, zv + s * .5 * rb}, arm, new double[]{1, 0, 0}, Material.TURBINE_CASTING);
        u.box(new double[]{xv - .25 * rb - .02, yY, zv - .5 * rb - arm}, new double[]{xv + .25 * rb + .02, yY + head, zv + .5 * rb + arm}, Material.VALVE_BODY, false);
        m.cylinder(up, .015 + .006 * d, yB, yH + .05, 6, Material.PIPE);
        m.ring(up, hw / 2 - .03, hw / 2, yH - .02, yH + .02, 16, 3, Material.ACTUATOR);
        m.bar(new double[]{xv - hw / 2 + .02, yH, zv}, new double[]{xv + hw / 2 - .02, yH, zv}, .025, new double[]{0, 1, 0}, Material.ACTUATOR);
        m.bar(new double[]{xv, yH, zv - hw / 2 + .02}, new double[]{xv, yH, zv + hw / 2 - .02}, .025, new double[]{0, 1, 0}, Material.ACTUATOR);
        double rt = .045 * d + .025, zt = zv + .5 * rb + arm + rt + .03;
        m.cylinder(Frame.of(new double[]{xv, 0, zt}, 1, 1), rt, yB - .02, yB + .2 * d + .12, 12, Material.ACTUATOR);
        m.bar(new double[]{xv, yB + .1 * d + .05, zv + .5 * rb}, new double[]{xv, yB + .1 * d + .05, zt - rt}, Math.max(.04, .03 * d), new double[]{0, 1, 0}, Material.TURBINE_CASTING);
        u.solids.add(ProcessUnit.Solid.box(new double[]{xv - rb, yv - rb, zv - rb}, new double[]{xv + rb, yY + head, zt + rt}));
        u.solids.add(ProcessUnit.Solid.box(new double[]{xv - hw / 2, yH - .02, zv - hw / 2}, new double[]{xv + hw / 2, yH + .02, zv + hw / 2}));
        // The outlet line to the chest's +x cover ({@link ProcessUnit#pipe}, which leaves out a jog of no length): its legs
        // across, along z, up or down and across again.
        double xo = xv - rb - .08, xc = a + .4 * d + .03 + .01 * d, xm = (xo + xc) / 2;
        u.pipe(od / 2, Material.PIPE, true, new double[]{xo, yv, zv}, new double[]{xm, yv, zv}, new double[]{xm, yv, zc}, new double[]{xm, yc, zc}, new double[]{xc, yc, zc});
    }
}

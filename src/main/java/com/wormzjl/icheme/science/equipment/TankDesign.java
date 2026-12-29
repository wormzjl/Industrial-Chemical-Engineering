package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.math.DeterministicMath;

import static com.wormzjl.icheme.science.equipment.FloatingRoofParts.*;

import java.util.List;

/**
 * An external floating-roof tank (owner request 2026-10-21, batch 2026-10-21-floating-roof-tanks,
 * {@code FLOATING_ROOF_TANKS_PLAN.md} section 3.3; concept sheet and photo survey approved 2026-10-21): an open vertical
 * cylinder of diameter D, 4 to 40 m in whole metres, its shell 4 to 24 m high, standing at grade on a concrete ringwall.
 * The roof floats on the liquid, so the tank keeps only liquid at ambient pressure up to its fill height H, the shell
 * less the roof's own depth ({@link FloatingRoofParts#FREEBOARD}): {@code volume() = π D²/4 · H}, {@code levelHeight() = H}.
 *
 * <p>In the chunk mesh: the shell in 2 m courses (rows clear of everything else are body rows), the top angle,
 * a rim-level ring walkway merged with the gauger's landing, straight external ladders and
 * the front service region for the optional level-gauge accessory. A tank under {@link FloatingRoofParts#RING_SIZE} across has no ring
 * walkway but retains the landing. Below {@link FloatingRoofParts#COMPACT_LIMIT} in both diameter
 * and shell height, it instead has a plain external rim ladder, with no platform or rolling ladder. Tanks taller than
 * their diameter also omit the rolling ladder, retaining the platform with a closed inner railing. Tanks without a
 * rolling ladder carry a fixed see-through safety grating across the rim.
 * Drawn by the client, apart ({@link ProcessUnit#floating}):
 * the roof (pontoon ring 0.1 D wide, centre deck, rim seal, legs 1.8 m, drain sump), floating on the liquid and landing on
 * its legs, and the rolling ladder, as long as the fill height, hinged at the platform with its foot on a runway on the
 * deck. Nozzles, fixed, each with one direction (batch 2026-12-25-amine-absorption; its unit is {@code StorageCut}): the outlets at front and back
 * ({@link Role#LIQUID_OUTLET}), centered opposite each other, and from {@link #WIDE} m across one more either side of the back one; the inlets on the
 * left ({@link Role#FEED}), two, and from that size three and one more on the right behind the ladder; and the overflow on the front at the fill height
 * ({@link Role#OVERFLOW}). All the bottom nozzles are alike, and two on a side stand {@link #PITCH} m apart, so their pipes never touch.
 *
 * <p>The interior holds the liquid: its cells collide as a drum's but pass light, so the roof shows from above (the
 * world side). The tank's {@code tangentLength} is its shell height; it has no support.
 *
 * <p>A liquid fluid converter's process tank from 4 m across is this tank, drawn by the same builder
 * ({@link FloatingRoofParts#floatingRoofTank}, batch 2026-12-01-equipment-visual-refinements) on the converter's slab: no ringwall, no ring
 * walkway, its access on its outer side, and on a shell under 4 m the roof's legs shortened ({@link FloatingRoofParts#legs}).
 */
final class TankDesign extends UnitDesign {

    TankDesign() {
        // minLength: The shell's height: 4 to 24 m (photo survey: large crude tanks stand 15 to 22 m).
        // minSupport: At grade on its ringwall.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements).
        // Layout 4: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        // Layout 5: its inlets on the left and right and two more outlets at the back (batch 2026-12-25-amine-absorption); no nozzle moved.
        super(new Sizes(4, 40, 1,
                4, 24,
                0, 0,
                Orientation.VERTICAL, "tank.diameter", "tank.shell", null, false,
                5));
    }

    /** The least diameter with four inlets and four outlets, m; a smaller tank has two of each. */
    static final double WIDE = 6;
    /** The distance between two bottom nozzles on a side, m. */
    static final double PITCH = 2;

    /** A new tank's shell: 0.6 D (the concept sheet's 20 m tank on a 12 m shell), within its range. */
    @Override
    public int defaultLength(double size) {
        return Math.max(minLength(size), Math.min(maxLength(size), (int) Math.round(.6 * size)));
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("tank.held", whole(shape.volume()), number(shape.fillHeight()));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter();
        return List.of(new Line("tank", size(d), (int) shape.tangentLength(), number(shape.fillHeight())),
                new Line("tank.roof", number(PONTOON * d), number(LEGS)),
                Plan.of(d, (int) shape.tangentLength()).compact() ? new Line("tank.access.compact", number(shape.tangentLength())) :
                        d >= RING_SIZE ? new Line("tank.access", number(shape.tangentLength() + Access.DECK)) : new Line("tank.access.ladder", number(shape.tangentLength())));
    }

    @Override
    void build(ProcessUnit u) {
        var p = Plan.of(u.shape.diameter(), (int) u.shape.tangentLength());
        TankPlacement.of(p.d(), p.shell()).retain(u);
        var gauge = p.gauge();
        floatingRoofTank(u, p, true, new double[]{gauge.x(), gauge.z()}, gaugeLow(), p.fill(), gauge.out());
        boolean wide = p.d() >= WIDE;
        // Front, then back: the two a tank always had keep their places in the order, which names their lines (StorageCut.Nozzle).
        u.nozzles.add(nozzle(Role.LIQUID_OUTLET, p, 2, -1, 0, .5));
        u.nozzles.add(nozzle(Role.LIQUID_OUTLET, p, 2, 1, 0, .5));
        if (wide) for (int side : new int[]{-1, 1}) u.nozzles.add(nozzle(Role.LIQUID_OUTLET, p, 2, 1, side * PITCH, .5));
        // The left face, front to back; the right one behind the ladder in its middle.
        for (double z : wide ? new double[]{-PITCH, 0, PITCH} : new double[]{-PITCH / 2, PITCH / 2}) u.nozzles.add(nozzle(Role.FEED, p, 0, 1, z, .5));
        if (wide) u.nozzles.add(nozzle(Role.FEED, p, 0, -1, PITCH, .5));
        overflow(u, p);
        u.fluidPoint = new double[]{p.a(), .01, p.a() - p.r() + .02};
    }


    /** The overflow and its mouth, seen in the open tank: a pipe of its own size there, the neck rooted in it at every connected size. */
    private static void overflow(ProcessUnit u, Plan p) {
        var nozzle = nozzle(Role.OVERFLOW, p, 2, -1, 0, p.shell() - .5);
        double r = p.defaultOd() / 2, bore = .86 * r;
        u.rootedNozzle(nozzle, r, Mesh.Material.PIPE, 0);
        int sides = PipeSizes.sides(2 * r);
        var in = new Mesh.Frame(nozzle.base(), new double[]{0, 0, 1}, new double[]{1, 0, 0});
        var pipework = u.mesh.pipework(Role.OVERFLOW);
        pipework.annulus(in, bore, r, 0, sides, 1, Mesh.Material.PIPE);
        // The neck starts just inside the plate's inner face, which the mouth's dark stands clear of.
        pipework.bore(in, bore, -.008, 0, sides, Mesh.Material.PIPE);
        pipework.disc(in, bore, -.008, sides, 1, Mesh.Material.OPENING);
    }

    /** The level gauge's chamber bottom over grade, m: where its bands start. */
    static double gaugeLow() {
        return GAUGE_LOW;
    }

    /**
     * The level gauge ({@link Plan#gauge}): a clear sleeve inside its guard rails, from just over grade to above the
     * fill height, its drain down to grade and its vent cap above; round equalizing pipes connect both end manifolds
     * to the shell, with union fittings and support clips between; the
     * pale scale board behind it, ticked dark at each metre over the floor, the fifth ones across the whole board.
     */
    static void gauge(Mesh mesh, Plan p) {
        TankGaugeGeometry.draw(mesh, p.gaugePlace());
    }

    /**
     * A bottom nozzle or the overflow along frame axis {@code axis}, on the front or right (sign -1) or the back or left (sign +1), {@code offset} m
     * from that side's middle, at height {@code y}, its neck from under the shell where a pipe's largest neck's
     * edge meets it (owner decision 2026-10-21: a 1 m pipe has a 1 m root), its flange face on the next block face
     * {@link EquipmentShape#STAND_OUT} beyond the shell.
     */
    private static Nozzle nozzle(Role role, Plan p, int axis, int sign, double offset, double y) {
        double apothem = p.r() * DeterministicMath.cos(Math.PI / p.n()), edge = Math.abs(offset) + PipeSizes.MAX_OUTSIDE / 2;
        double start = Math.sqrt(apothem * apothem - edge * edge) - .03;
        double centre = axis == 0 ? p.x() : p.z();
        double plane = sign < 0 ? Math.floor(centre - p.r() - EquipmentShape.STAND_OUT) : Math.ceil(centre + p.r() + EquipmentShape.STAND_OUT);
        double base = centre + sign * start;
        return new Nozzle(role, axis == 0 ? new double[]{base, y, p.z() + offset} : new double[]{p.x() + offset, y, base}, axis, sign, sign * (plane - base), p.defaultOd(), 0);
    }

}

package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.fluid.network.Chimney;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/**
 * A chimney (batch 2026-11-10-chimney, owner C3 A): a self-supporting steel stack ({@link #steelStack}) or a
 * tapered brick or concrete chimney with a steel liner ({@link #brickChimney}). Its main size is the exit
 * diameter on its form's grid ({@link Chimney.Form}), its second the height in whole metres (owner: "Scalable").
 */
final class ChimneyDesign extends UnitDesign {
    private final Chimney.Form form;

    ChimneyDesign(Chimney.Form form) {
        // Computed in its overrides: minSize, maxSize, sizeStep, minLength, maxLength.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements).
        // Layout 4: a steel stack's service case turned round its plinth where its glands' cables reach free cells (batch 2026-12-03-performance-mod-compat).
        // Layout 5: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(Sizes.COMPUTED, Sizes.COMPUTED, Sizes.COMPUTED,
                Sizes.COMPUTED, Sizes.COMPUTED,
                0, 0,
                Orientation.VERTICAL, "chimney_diameter", "chimney_height", null, false,
                5));
        this.form = form;
    }

    @Override
    public double minSize() {
        return form.minDiameter;
    }

    @Override
    public double maxSize() {
        return form.maxDiameter;
    }

    @Override
    public double sizeStep() {
        return form.diameterStep;
    }

    @Override
    public int minLength(double size) {
        return form.minHeight;
    }

    @Override
    public int maxLength(double size) {
        return form.maxHeight(size);
    }

    /** A new chimney stands at the height good engineering practice gives a 15 m building beside it (37.5 m), within its range. */
    @Override
    public int defaultLength(double size) {
        return Math.max(minLength(size), Math.min(maxLength(size), Chimney.gepHeight(15)));
    }

    @Override
    public Line held(EquipmentShape shape) {
        double d = shape.diameter();
        return new Line("chimney_rating", number(Chimney.ratedVolumeFlow(d)), number(form.designVelocity * Math.PI * d * d / 4 / Chimney.SPARE));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter();
        return List.of(new Line("chimney", size(d), whole(shape.tangentLength())),
                new Line("chimney.duty", number(Chimney.ratedVolumeFlow(d)), whole(form.hotLimit - 273.15)));
    }

    @Override
    void build(ProcessUnit u) {
        if (form == Chimney.Form.STEEL) steelStack(u);
        else brickChimney(u);
    }

    /** A steel stack's plinth radius at least, m. */
    static final double STACK_PLINTH = .45;

    /** A brick chimney's wall at its top beyond the liner, m (liner, air gap, brick), and its foot's radius over its top's (owner: "wider at the foot"). */
    static final double CHIMNEY_WALL = .3, CHIMNEY_TAPER = 1.6;

    /**
     * A self-supporting steel stack (batch 2026-11-10-chimney): its shell {@code diameter} across inside up to
     * {@code tangentLength} on a concrete plinth 2 m high that takes the gas inlet at the front, its centre
     * {@link com.wormzjl.icheme.science.fluid.network.Chimney#INLET} up on its pipe block's centre line, and the data socket
     * on its side; one caged ladder up the back (no rest platforms: owner 2026-12-01) and a ring platform 2 m under the top (owner: "a ladder and a platform near the top").
     */
    private static void steelStack(ProcessUnit u) {
        double d = u.shape.diameter(), od = d + .02, r = od / 2, top = u.shape.tangentLength(), plinth = Math.max(r + .15, STACK_PLINTH);
        double a = ProcessUnit.centre(plinth + Access.MIN_DECK + .1);
        int n = ProcessUnit.sides(od), m = ProcessUnit.sides(2 * plinth);
        var up = Frame.of(new double[]{a, 0, a}, 1, 1);
        u.mesh.prism(up, plinth, 0, 2, m, Material.SUPPORT);
        u.mesh.annulus(up, r, plinth, 2, m, 1, Material.SUPPORT);
        u.stackRing(up, plinth, m);
        u.solids.add(Solid.rod(new double[]{a, 0, a}, 1, 0, 2, plinth, 0));
        u.stack(a, a, od, n, 2, top, Material.STEELWORK, null, false);
        u.mouth("stack_top", a, a, .92 * r, top);
        // The tip registers in the top cell on the axis: the stack is the run up to it.
        u.fluidPoint = new double[]{a, top - .5, a};
        // One caged ladder up the back, clear of the plinth, its brackets reaching in to the shell above the plinth, onto the
        // whole ring, whose deck and brackets run in to the shell too.
        int level = (int) Math.floor(top - 2);
        double t = Math.PI / 2 - .7, rung = plinth + Access.STANDOFF, clear = Access.clearance(plinth), edge = plinth + Access.MIN_DECK;
        double[] out = {DeterministicMath.cos(t), 0, DeterministicMath.sin(t)};
        double landing = level + Access.DECK + Access.LANDING;
        var climb = new Access.Climb(a + rung * out[0], a + rung * out[2], out[0], out[2], 0, landing, landing);
        Access.ladder(u.mesh, climb, plinth - r + Access.roundLadderBack(r, n), Access.caged(0, landing), Access.roundLadderBack(plinth, m), 2);
        u.ladders.add(climb);
        u.platform(new Access.Arc(a, a, r, t + clear, t + 2 * Math.PI - clear, edge, Access.Arc.step(edge)), level, edge - r, false, false);
        u.nozzles.add(ProcessUnit.radialSide(Role.STACK_GAS, a, com.wormzjl.icheme.science.fluid.network.Chimney.INLET, a, plinth, m, -1, Math.min(PipeSizes.MAX_OUTSIDE, od)));
    }

    /**
     * A tapered brick chimney with a concrete cap and a steel liner (batch 2026-11-10-chimney): its liner {@code diameter} across
     * inside, standing 1 m proud of the shell's cap at {@code tangentLength}; the shell {@link #CHIMNEY_WALL} beyond the liner
     * at the top and {@link #CHIMNEY_TAPER} times as wide at the foot; a railed gallery 3 m under the cap (climbed inside),
     * an access door at the back, lightning rods on the rim, the gas inlet at the front through the foot, its centre
     * {@link com.wormzjl.icheme.science.fluid.network.Chimney#INLET} up.
     */
    private static void brickChimney(ProcessUnit u) {
        double d = u.shape.diameter(), liner = d / 2 + .02, top = u.shape.tangentLength(), rt = d / 2 + CHIMNEY_WALL, rf = CHIMNEY_TAPER * rt;
        double gallery = top - 3, rg = rf + (rt - rf) * gallery / top;
        double a = ProcessUnit.centre(Math.max(rf, rg + Access.MIN_DECK) + .1);
        int n = ProcessUnit.sides(2 * rf);
        var up = Frame.of(new double[]{a, 0, a}, 1, 1);
        u.mesh.frustum(up, rf, rt, 0, top, n, Material.CHIMNEY_BRICK);
        u.mesh.annulus(up, liner, rt, top, n, 1, Material.CONCRETE);
        u.solids.add(Solid.cone(new double[]{a, 0, a}, 1, 0, top, rf, rt, 0));
        // The liner's head over the cap.
        u.mesh.prism(up, liner, top, top + 1, n, Material.SHELL);
        u.band(up, liner, top + .6, n, Material.STEELWORK);
        u.mesh.annulus(up, .92 * liner, liner, top + 1, n, 1, Material.SHELL);
        u.mesh.bore(up, .92 * liner, top + .7, top + 1, n, Material.SHELL);
        u.mesh.annulus(up, 0, .92 * liner, top + .7, n, 1, Material.OPENING);
        u.solids.add(Solid.rod(new double[]{a, 0, a}, 1, top, top + 1, liner, 0));
        u.mouth("stack_top", a, a, .92 * liner, top + 1);
        u.fluidPoint = new double[]{a, top + .5, a};
        for (int k = 0; k < 3; k++) {
            double t = 2 * Math.PI * k / 3 + Math.PI / 2, x = a + (rt - .1) * DeterministicMath.cos(t), z = a + (rt - .1) * DeterministicMath.sin(t);
            u.mesh.bar(new double[]{x, top, z}, new double[]{x, top + 1.5, z}, .03, new double[]{1, 0, 0}, Material.PIPE);
        }
        // The gallery, two railed half rings meeting open.
        double edge = rg + Access.MIN_DECK, step = Access.Arc.step(edge);
        for (int k = 0; k < 2; k++)
            u.platform(new Access.Arc(a, a, rg, k * Math.PI, (k + 1) * Math.PI, edge, step), gallery, Access.MIN_DECK, false, false);
        // The access door at the foot, and the one out onto the gallery from the climb inside.
        double lean = (rf - rt) / top, sill = gallery + Access.DECK + .1;
        hatch(u, a, rf, lean, n, .25, a + rf + .075, 0);
        // The gallery's door stands proud as far as the cells the wall stands in leave room, row by row.
        double proud = .06;
        for (double y = sill; y < sill + 1.9; y = Math.floor(y) + 1) {
            double wall = a + rf - lean * y;
            proud = Math.min(proud, Math.ceil(wall - 1e-6) - .006 - wall);
        }
        hatch(u, a, rf, lean, n, sill, a + rf - lean * sill + Math.max(.001, proud), lean);
        double inlet = rf + (rt - rf) * com.wormzjl.icheme.science.fluid.network.Chimney.INLET / top;
        u.nozzles.add(ProcessUnit.radialSide(Role.STACK_GAS, a, com.wormzjl.icheme.science.fluid.network.Chimney.INLET, a, inlet, n, -1, PipeSizes.MAX_OUTSIDE));
    }

    /**
     * A steel door 1.9 m high from {@code sill} in the back of a brick shell, {@code foot} its radius at the ground and
     * {@code lean} less a metre higher, of {@code n} sides with a corner on the door's middle: a frame let in as far as the
     * wall falls back beside it, its front at z {@code front} at the sill and {@code tilt} less a metre higher, and the door's
     * plate on it.
     */
    private static void hatch(ProcessUnit u, double a, double foot, double lean, int n, double sill, double front, double tilt) {
        double across = .45, height = 1.9, fall = 1;
        for (int k = 0; k < n / 4; k++) {
            double t0 = 2 * Math.PI * k / n, t1 = 2 * Math.PI * (k + 1) / n, at = across / (foot - lean * sill);
            double x0 = DeterministicMath.sin(t0), x1 = DeterministicMath.sin(t1), z0 = DeterministicMath.cos(t0), z1 = DeterministicMath.cos(t1);
            if (at >= x0 && at <= x1) fall = z0 + (z1 - z0) * (at - x0) / (x1 - x0);
        }
        double top = sill + height, back0 = a + fall * (foot - lean * sill), back1 = a + fall * (foot - lean * top), front1 = front - tilt * height;
        for (int side = -1; side <= 1; side += 2) {
            double x = a + side * across;
            u.mesh.flat(List.of(new double[]{x, sill, back0}, new double[]{x, sill, front}, new double[]{x, top, front1}, new double[]{x, top, back1}), new double[]{side, 0, 0}, Material.STEELWORK);
        }
        u.mesh.flat(List.of(new double[]{a - across, sill, back0}, new double[]{a + across, sill, back0}, new double[]{a + across, sill, front}, new double[]{a - across, sill, front}), new double[]{0, -1, 0}, Material.STEELWORK);
        u.mesh.flat(List.of(new double[]{a - across, top, back1}, new double[]{a + across, top, back1}, new double[]{a + across, top, front1}, new double[]{a - across, top, front1}), new double[]{0, 1, 0}, Material.STEELWORK);
        u.mesh.flat(List.of(new double[]{a - across, sill, front}, new double[]{a + across, sill, front}, new double[]{a + across, top, front1}, new double[]{a - across, top, front1}), new double[]{0, tilt, 1}, Material.STEELWORK);
        u.mesh.fitted(new double[]{a, (sill + top) / 2, (front + front1) / 2 + .005}, new double[]{0, tilt, 1}, new double[]{1, 0, 0}, Mesh.unit(0, 1, -tilt), across - .03, height / 2 - .03, Material.HEAT_RECOVERY_HATCH);
    }
}

package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/**
 * A TEMA AES shell-and-tube exchanger ({@link #build}): shell 0.75 to 2.5 m, tubes three shells to 12 m long. The 0.5 m shell
 * went (owner's pick, 2026-12-04): its one-block frame left its service case no place on the exchanger.
 */
final class ExchangerDesign extends UnitDesign {
    ExchangerDesign() {
        // minSupport: The shell's bottom 2 m up leaves a block under its bottom nozzles for their pipes.
        // Computed in its overrides: minLength.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements).
        super(new Sizes(.75, 2.5, ProcessUnit.SHELL_STEP,
                Sizes.COMPUTED, 12,
                2, EquipmentShape.MAX_SUPPORT,
                Orientation.HORIZONTAL, "shell", "tubes", "shell_bottom", false,
                2));
    }

    @Override
    public int minLength(double size) {
        return (int) Math.ceil(3 * size - 1e-9);
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("surface", number(UnitRatings.tubeSurface(shape.diameter(), shape.tangentLength())));
    }

    @Override
    public String variant(EquipmentShape shape) {
        return shape.exchangerType()==ExchangerType.STANDARD?"":"."+shape.exchangerType().key();
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), tubes = shape.tangentLength();
        return List.of(new Line("shell", size(d)), new Line("tubes", number(tubes), number(UnitRatings.tubeSurface(d, tubes))),
                new Line("exchanger_bypass." + shape.exchangerBypass().name().toLowerCase(java.util.Locale.ROOT)));
    }

    /**
     * A TEMA AES exchanger lying along z on two saddles, its bottom {@code support} up: from the front, the channel's
     * cover, the channel (tube side in at its bottom, out at its top), the tubesheet's flange, the shell (shell side in
     * on top near the back, out at the bottom near the front), the floating head's flange and its cover.
     */
    @Override
    void build(ProcessUnit u) {
        // The body flanges reach 0.1 r past the shell (the floating head's 0.08 r), and at least the land their nuts need:
        // below 2 m the thin rings showed no bolts (owner, 2026-12-01: "Small heat exchanger flange also need bolts").
        double d = u.shape.diameter(), r = d / 2, rim = r + Math.max(.1 * r, Mesh.boltLand(d)), tail = r + Math.max(.08 * r, Mesh.boltLand(d));
        double y = u.shape.support() + r, a = ProcessUnit.centre(rim);
        int n = ProcessUnit.sides(d);
        // A readable cover pattern at game scale: roughly 0.3 m pitch, in fours, with at least eight bolts.
        int bolts = Math.max(8, 4 * (int) Math.ceil(Math.PI * d / 1.2));
        double channel = .5 * d + .2, zn = Math.ceil(.08 + channel / 2 - .5) + .5;
        double c0 = zn - channel / 2 - .08, ch1 = zn + channel / 2, s0 = ch1 + .1, s1 = s0 + .95 * u.shape.tangentLength(), end = s1 + .1;
        var f = new Frame(new double[]{a, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.hoop(f, r, rim, c0, c0 + .08, n, Material.BODY_FLANGE);
        u.mesh.annulus(f, 0, r, c0, n, -1, Material.SHELL);
        u.mesh.annulus(f, 0, r, c0 + .08, n, 1, Material.SHELL);
        u.mesh.bolts(f, d, r, rim, c0, -1, bolts, Material.BOLT);
        u.mesh.prism(f, r, c0 + .08, ch1, n, Material.SHELL);
        u.mesh.ring(f, r, rim, ch1, s0, n, 3, Material.BODY_FLANGE);
        u.mesh.bolts(f, d, r, rim, ch1, -1, bolts, Material.BOLT);
        u.mesh.bolts(f, d, r, rim, s0, 1, bolts, Material.BOLT);
        u.mesh.prism(f, r, s0, s1, n, Material.SHELL);
        u.mesh.ring(f, r, tail, s1, end, n, 3, Material.BODY_FLANGE);
        u.mesh.bolts(f, d, r, tail, s1, -1, bolts, Material.BOLT);
        u.mesh.bolts(f, d, r, tail, end, 1, bolts, Material.BOLT);
        u.mesh.head(f, r, end, d / 4, n, Material.HEAD);
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, c0, end, 1.05 * r, d / 4));
        u.volumes.add(Solid.rod(new double[]{a, y, 0}, 2, c0 + .1, end, .94 * r, .9 * d / 4));
        u.round(a, y, c0, end, r);

        double tube = Math.min(PipeSizes.MAX_OUTSIDE, .4 * d), shellOd = Math.min(PipeSizes.MAX_OUTSIDE, d / 2), flange = PipeSizes.flange(shellOd);
        shellNozzle(u, ProcessUnit.radial(Role.TUBE_INLET, a, y, r, n, zn, -1, ColumnStructure.size(.25 * d, tube)), r, n);
        shellNozzle(u, ProcessUnit.radial(Role.TUBE_OUTLET, a, y, r, n, zn, 1, ColumnStructure.size(.25 * d, tube)), r, n);
        // The shell nozzles near the tubesheets, two rows at least behind the channel's (one free block between pipes).
        double zIn = Math.max(Math.floor(s1 - flange / 2 - .1 - .5) + .5, zn + 2), zOut = Math.max(Math.ceil(s0 + flange / 2 + .1 - .5) + .5, zn + 2);
        var layout=u.shape.exchangerType().layout();
        if(layout.transverseShell()) {
            // TEMA X-shell: distribution and collection are internal; the outer pressure shell stays cylindrical.
            zIn=zOut=Math.max(zn+2,Math.floor((s0+s1)/2)+.5);
        }
        shellNozzle(u, ProcessUnit.radial(Role.SHELL_INLET, a, y, r, n, zIn, 1, ColumnStructure.size(.3 * d, shellOd)), r, n);
        shellNozzle(u, ProcessUnit.radial(Role.SHELL_OUTLET, a, y, r, n, zOut, -1, ColumnStructure.size(.3 * d, shellOd)), r, n);
        // The saddles a fifth of the shell in from its ends, off the pipe blocks under the tube inlet and the shell outlet.
        double w = ProcessUnit.saddleWidth(r), length = s1 - s0;
        u.saddle(ProcessUnit.saddleAt(s0 + .2 * length, w, s0, s1, zn, zOut), a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(s1 - .2 * length, w, s0, s1, zn, zOut), a, y, r, w, 0);
    }

    /** A small shell needs an inset neck where the largest connected pipe extends beyond its width. */
    private static void shellNozzle(ProcessUnit u, Nozzle nozzle, double radius, int sides) {
        if (radius * DeterministicMath.cos(Math.PI / sides) < PipeSizes.MAX_OUTSIDE / 2)
            u.rootedNozzle(nozzle, nozzle.defaultOd() / 2, Material.PIPE);
        else
            u.nozzles.add(nozzle);
    }
}

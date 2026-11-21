package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.PrimeMoverDesign.TurbineDimensions;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.machine.PrimeMover;

import java.util.List;

import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.across;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.loft;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.up;

/** A supported turn-up stack, optionally with an unfired HRSG upstream of the stack. */
final class TurbineExhaustDesign {
    private TurbineExhaustDesign() {}

    static void buildAttached(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck, double diffuserHalf,
                              boolean recovery) {
        var model = PrimeMoverDesign.model(u.shape);
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double takeoffRadius = stackRadius + Math.min(.45 * stackRadius, .42);
        double collarRadius = takeoffRadius + Math.min(.09, .12 * stackRadius);
        double ys = dimensions.shaftY();
        double foundation = PrimeMoverDesign.PLINTH, deck = foundation + .2;
        double turnHalf = Math.max(.43 * dimensions.width() + .12, collarRadius + .04), turnLength = 2 * stackRadius + 1.1;
        double outletDeck = Math.max(ys + .28 * dimensions.width() + .35, 2 * stackRadius + .5);
        // The direct duct needs space for the diffuser's full outlet section.
        double turnRoof = recovery ? outletDeck : Math.max(outletDeck, ys + diffuserHalf);
        double inletEnd = neck - .25 - Math.max(1.1, .8 * stackRadius);
        double turnInlet = inletEnd - (recovery ? 6.4 * dimensions.scale() + 2.3 : 0);
        double turnEnd = turnInlet - turnLength, stackZ = (turnEnd + turnInlet) / 2;
        double boilerHalf = Math.max(turnHalf, .66 * dimensions.width());
        double boilerRoof = turnRoof + Math.max(1.2, .6 * dimensions.height());

        double half = recovery ? boilerHalf : turnHalf;
        double roof = recovery ? boilerRoof : turnRoof;
        loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                across(ax - half, deck, ax + half, roof, inletEnd),
                new double[]{ax, (ys + roof) / 2, (neck + inletEnd) / 2}, Material.CLADDING);
        u.solids.add(Solid.box(new double[]{ax - diffuserHalf, ys - diffuserHalf, inletEnd},
                new double[]{ax + diffuserHalf, ys + diffuserHalf, neck}));

        if (recovery) {
            u.box(new double[]{ax - boilerHalf, deck, turnInlet}, new double[]{ax + boilerHalf, boilerRoof, inletEnd}, Material.TOWER_PANEL, true);
            for (int side : new int[]{-1, 1}) {
                double x = ax + side * (boilerHalf - .15);
                for (double z : new double[]{turnInlet + .35, (turnInlet + inletEnd) / 2, inletEnd - .35})
                    u.box(new double[]{x - .1, foundation, z - .1}, new double[]{x + .1, boilerRoof, z + .1}, Material.STEELWORK, true);
            }
            double steamSize = PrimeMoverDesign.steamNozzle(model);
            double feedSize = PipeSizes.od(Math.sqrt(4 * PrimeMoverDesign.designSteam(model) / 1000 / PrimeMoverDesign.WATER_SPEED / Math.PI), .05, .4);
            double header = Math.max(.18, Math.max(steamSize, feedSize) / 2 + .06);
            waterPort(u, Role.STEAM, ax, Math.floor(inletEnd - .8) + .5, boilerHalf, boilerRoof, header, steamSize);
            waterPort(u, Role.FEEDWATER, ax, Math.floor(turnInlet + .8) + .5, boilerHalf, boilerRoof, header, feedSize);
            u.driverBase(ax - boilerHalf - .18, ax + boilerHalf + .18, turnInlet, inletEnd, foundation, 0);
        }

        // The outlet deck closes the plenum around the circular stack opening.
        u.box(new double[]{ax - turnHalf, deck, turnEnd}, new double[]{ax + turnHalf, turnRoof, turnInlet},
                Mesh.ALL_FACES & ~8, Material.HEATER, true);
        u.driverBase(ax - turnHalf - .18, ax + turnHalf + .18, turnEnd - .1, turnInlet, foundation, 0);

        var vertical = Frame.of(new double[]{ax, 0, stackZ}, 1, 1);
        // Use the barrel's angular grid at every joint, including in low detail.
        int sides = u.mesh.detail().sides(ProcessUnit.sides(2 * stackRadius));
        double collarTop = turnRoof + Math.max(.09, .04 * stackRadius);
        double spoolHeight = Math.max(.45, .46 * stackRadius);
        double spoolTop = turnRoof + spoolHeight;
        double stackBase = spoolTop + Math.max(.56, 3 * (takeoffRadius - stackRadius));
        double[][] corners = {{ax + turnHalf, turnRoof, turnInlet}, {ax + turnHalf, turnRoof, turnEnd},
                {ax - turnHalf, turnRoof, turnEnd}, {ax - turnHalf, turnRoof, turnInlet}};
        outletDeck(u.mesh, vertical, corners, turnRoof, collarRadius, sides);
        var pipework = u.mesh.pipework();
        pipework.prism(vertical, collarRadius, turnRoof, collarTop, sides, Material.FLANGE);
        pipework.annulus(vertical, takeoffRadius, collarRadius, collarTop, sides, 1, Material.FLANGE);
        pipework.prism(vertical, takeoffRadius, collarTop, spoolTop, sides, Material.PIPE);
        pipework.frustum(vertical, takeoffRadius, stackRadius, spoolTop, stackBase, sides, Material.PIPE);
        u.solids.add(Solid.rod(vertical.origin(), 1, turnRoof, collarTop, collarRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, collarTop, spoolTop, takeoffRadius, 0));
        u.solids.add(Solid.cone(vertical.origin(), 1, spoolTop, stackBase, takeoffRadius, stackRadius, 0));
        double stackTop = Math.max(outletDeck + spoolHeight + 4, 6 + 5.57 * dimensions.scale());
        PrimeMoverDesign.stack(u, ax, stackZ, stackRadius, stackBase, stackTop, 0);
    }

    /** Flat plate from the plenum walls to the round takeoff flange, with the opening left clear. */
    private static void outletDeck(Mesh mesh, Frame frame, double[][] corners, double roof, double radius, int sides) {
        var ring = new double[sides][];
        for (int i = 0; i < sides; i++) ring[i] = frame.at(2 * Math.PI * i / sides, radius, roof);
        int quarter = sides / 4;
        for (int side = 0; side < 4; side++) {
            int first = side * quarter, end = first + quarter;
            var corner = corners[side];
            mesh.flat(List.of(corners[(side + 3) % 4], corner, ring[first]), frame.axis(), Material.HEATER);
            for (int i = first; i < end; i++)
                mesh.flat(List.of(corner, ring[i], ring[(i + 1) % sides]), frame.axis(), Material.HEATER);
        }
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        u.mesh.pipework().cylinder(frame, header, start, end, ProcessUnit.sides(2 * header), Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}

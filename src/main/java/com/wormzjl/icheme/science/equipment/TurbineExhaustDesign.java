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

/** Exhaust stacks fed by a rectangular duct, optionally downstream of heat recovery. */
final class TurbineExhaustDesign {
    /** Unpainted brushed-metal sheet, using the seamless stainless texture. */
    private static final Material EXHAUST_SKIN = Material.STAINLESS_LINE;

    private TurbineExhaustDesign() {}

    static void buildAttached(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck, double diffuserHalf,
                              boolean recovery) {
        var model = PrimeMoverDesign.model(u.shape);
        boolean largest = model.name().equals("HD-300");
        boolean heavy = largest || model.name().equals("HD-130");
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double barrelRadius = stackRadius + Math.clamp(.45 * stackRadius, .18, .42);
        double upperRadius = heavy ? stackRadius : stackRadius + .65 * (barrelRadius - stackRadius);
        double anchorLip = Math.min(.09, .12 * stackRadius);
        double ys = dimensions.shaftY();
        double foundation = PrimeMoverDesign.PLINTH, deck = foundation + .2;
        double foundationHalf = Math.max(.43 * dimensions.width() + .12, barrelRadius + anchorLip + .04);
        double exhaustHeight = Math.max(ys + .28 * dimensions.width() + .35, 2 * stackRadius + .5);
        double ductHeight = recovery ? exhaustHeight : Math.max(exhaustHeight, ys + diffuserHalf);
        double inletEnd = neck - .25 - Math.max(1.1, .8 * stackRadius);
        double padInlet = inletEnd - (recovery ? 6.4 * dimensions.scale() + 2.3 : 0);
        double padEnd = padInlet - (2 * stackRadius + 1.1);
        double plinthBack = padEnd - .10;
        double stackZ = (padEnd + padInlet) / 2;
        double housingHalfDepth = padInlet - stackZ - .10;
        double boilerHalf = Math.max(foundationHalf, .66 * dimensions.width());
        double boilerRoof = exhaustHeight + Math.max(1.2, .6 * dimensions.height());

        double breechHalf = .90 * barrelRadius;
        double breechFloor = deck + .18;
        // Preserve at least the area of the drawn round exhaust outlet, including on the smallest stack.
        double breechRoof = Math.max(ductHeight, breechFloor + Math.PI * diffuserHalf * diffuserHalf / (2 * breechHalf));
        double breechStart = padInlet + .35;

        if (recovery) {
            double steamSize = PrimeMoverDesign.steamNozzle(model);
            double feedSize = PipeSizes.od(Math.sqrt(4 * PrimeMoverDesign.designSteam(model) / 1000 / PrimeMoverDesign.WATER_SPEED / Math.PI), .05, .4);
            double header = Math.max(.18, Math.max(steamSize, feedSize) / 2 + .06);
            double feedZ = Math.floor(padInlet + .8) + .5;
            double casingStart = stackZ + housingHalfDepth;
            loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                    across(ax - boilerHalf, deck, ax + boilerHalf, boilerRoof, inletEnd),
                    new double[]{ax, (ys + boilerRoof) / 2, (neck + inletEnd) / 2}, EXHAUST_SKIN);
            u.solids.add(Solid.box(new double[]{ax - diffuserHalf, ys - diffuserHalf, inletEnd},
                    new double[]{ax + diffuserHalf, ys + diffuserHalf, neck}));
            u.box(new double[]{ax - boilerHalf, foundation, casingStart}, new double[]{ax + boilerHalf, boilerRoof, inletEnd},
                    Mesh.ALL_FACES & ~(16 | 32), EXHAUST_SKIN, true);
            u.mesh.box(new double[]{ax - boilerHalf, foundation, inletEnd}, new double[]{ax + boilerHalf, deck, inletEnd},
                    32, EXHAUST_SKIN);
            waterPort(u, Role.STEAM, ax, Math.floor(inletEnd - .8) + .5, boilerHalf, boilerRoof, header, steamSize);
            waterPort(u, Role.FEEDWATER, ax, feedZ, boilerHalf, boilerRoof, header, feedSize);
            u.driverBase(ax - boilerHalf - .18, ax + boilerHalf + .18, plinthBack, inletEnd, foundation, 0);
        } else {
            loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                    across(ax - breechHalf, breechFloor, ax + breechHalf, breechRoof, breechStart),
                    new double[]{ax, (ys + (breechFloor + breechRoof) / 2) / 2, (neck + breechStart) / 2}, EXHAUST_SKIN);
            double half = Math.min(diffuserHalf, breechHalf);
            u.solids.add(Solid.box(new double[]{ax - half, Math.max(ys - diffuserHalf, breechFloor), breechStart},
                    new double[]{ax + half, Math.min(ys + diffuserHalf, breechRoof), neck}));
        }

        double lowerRadius = barrelRadius;
        double stackPadFront = padInlet;
        if (!heavy && !recovery) {
            // Leave room for the duct and the foundation without moving the stack centre.
            double rearLimit = Math.floor(plinthBack + 1e-9);
            double availableRadius = Math.min(stackZ - rearLimit - anchorLip - .10, breechStart - stackZ - .10);
            lowerRadius = Math.clamp(1.25 * barrelRadius, barrelRadius, Math.max(barrelRadius, availableRadius));
            plinthBack = Math.min(plinthBack, stackZ - lowerRadius - anchorLip - .10);
            stackPadFront = Math.max(padInlet, stackZ + lowerRadius + anchorLip + .10);
        }
        if (!recovery) {
            double padHalf = Math.max(foundationHalf + .18, lowerRadius + anchorLip + .14);
            u.driverBase(ax - padHalf, ax + padHalf, plinthBack, stackPadFront, foundation, 0);
        }
        var vertical = Frame.of(new double[]{ax, 0, stackZ}, 1, 1);
        // Use the upper stack's angular grid at every joint, including in low detail.
        int sides = u.mesh.detail().sides(ProcessUnit.sides(2 * upperRadius));
        double stackTop = Math.max(exhaustHeight + Math.max(.45, .46 * stackRadius) + 4, 6 + 5.57 * dimensions.scale());
        if (heavy || recovery) {
            double housingHalf = recovery ? boilerHalf : foundationHalf - .04;
            double housingRoof = recovery ? boilerRoof : Math.max(boilerRoof, breechRoof + .32 * stackRadius);
            double shoulder = heavy ? .84 * stackRadius
                    : Math.max(.6, .75 * (Math.max(housingHalf, housingHalfDepth) - upperRadius));
            double collarBase = housingRoof + shoulder;
            double mouthHeight = heavy ? stackTop + (largest ? 3 : 0) : stackTop + 1.25 + dimensions.scale();
            double stackBase = stackHousingConnection(u, vertical, sides, foundation, housingHalf, housingRoof,
                    housingHalfDepth, upperRadius, breechStart, breechHalf, breechFloor, breechRoof, collarBase, recovery);
            stack(u, vertical, upperRadius, stackBase, mouthHeight, sides);
            if (!heavy) return;
            double ring = mouthHeight - 2;
            double rearClearance = stackZ - Math.floor(plinthBack + 1e-9);
            heavyStackAccess(u, ax, stackZ, housingHalf, housingRoof, stackRadius, collarBase, stackBase,
                    ring, sides, rearClearance);
            stackServiceDetails(u, vertical, sides, foundation, housingHalf, housingHalfDepth, housingRoof,
                    stackRadius, collarBase, stackBase, ring, mouthHeight);
            if (recovery) {
                double joint = stackZ + housingHalfDepth;
                expansionJoint(u, ax, joint, housingHalf, foundation, housingRoof);
                inspectionDoor(u.mesh, ax + boilerHalf, (joint + inletEnd) / 2, foundation + .25, .54, 1.46);
            }
            return;
        }

        double anchorRadius = lowerRadius + anchorLip;
        double footHalf = Math.min(.09, .16 * breechHalf);
        // Place the inner corners clear of the full anchor flange, while the feet bear on the duct floor.
        double innerFoot = breechHalf - 2 * footHalf;
        double footClearance = anchorRadius + .04;
        double footBack = Math.max(padInlet - .24,
                stackZ + Math.sqrt(footClearance * footClearance - innerFoot * innerFoot));
        for (int side : new int[]{-1, 1}) {
            double postX = ax + side * (breechHalf - footHalf);
            u.box(new double[]{postX - footHalf, foundation, footBack},
                    new double[]{postX + footHalf, breechFloor, footBack + 2 * footHalf},
                    Mesh.ALL_FACES & ~(4 | 8), Material.STEELWORK, true);
        }

        double anchorTop = foundation + Math.max(.09, .04 * stackRadius);
        double barrelTop = breechRoof + Math.max(.14, .10 * lowerRadius);
        double stackBase = barrelTop + Math.max(.56, 3 * (lowerRadius - upperRadius));
        var pipework = u.mesh.pipework();
        pipework.prism(vertical, anchorRadius, foundation, anchorTop, sides, Material.FLANGE);
        pipework.annulus(vertical, lowerRadius, anchorRadius, anchorTop, sides, 1, Material.FLANGE);
        sideEntry(u.mesh, vertical, sides, lowerRadius, anchorTop, barrelTop, breechStart, breechHalf, breechFloor, breechRoof);
        pipework.frustum(vertical, lowerRadius, upperRadius, barrelTop, stackBase, sides, EXHAUST_SKIN);
        u.solids.add(Solid.rod(vertical.origin(), 1, foundation, anchorTop, anchorRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, anchorTop, barrelTop, lowerRadius, 0));
        u.solids.add(Solid.cone(vertical.origin(), 1, barrelTop, stackBase, lowerRadius, upperRadius, 0));
        double ductEnd = stackZ + Math.sqrt(lowerRadius * lowerRadius - breechHalf * breechHalf);
        u.solids.add(Solid.box(new double[]{ax - breechHalf, breechFloor, ductEnd}, new double[]{ax + breechHalf, breechRoof, breechStart}));
        stack(u, vertical, upperRadius, stackBase, stackTop + 1.25 + dimensions.scale(), sides);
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
                                                 double breechStart, double breechHalf, double breechFloor, double breechRoof,
                                                 double collarBase, boolean recovery) {
        double x = vertical.origin()[0], z = vertical.origin()[2];
        double face = z + halfDepth;
        if (!recovery) {
            u.box(new double[]{x - breechHalf, breechFloor, face}, new double[]{x + breechHalf, breechRoof, breechStart},
                    Mesh.ALL_FACES & ~(16 | 32), EXHAUST_SKIN, true);
            breechOpening(u.mesh, x, face, halfWidth, foundation, roof, breechHalf, breechFloor, breechRoof, 32);
        }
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
                back = Math.sqrt(skin * skin - Access.LADDER_HALF * Access.LADDER_HALF) * Math.cos(Math.PI / sides);
            }
            for (double side : new double[]{-1, 1}) {
                double railZ = z + side * Access.LADDER_HALF;
                u.mesh.bar(new double[]{x - back + .04, y, railZ}, new double[]{rungX + .02, y, railZ},
                        .085, new double[]{0, 1, 0}, Material.STEELWORK);
            }
        }

        double width = Math.ceil((Access.GAP + Access.PLAYER + Access.RAIL_BAND) * 20) / 20;
        double edge = radius + width, level = ring - Access.DECK;
        double angle = Math.PI, clear = Math.asin((Access.WALK_THROUGH + .06) / rungOut);
        // Close the deck at the back of the placement envelope, leaving full walking width on both sides.
        double rearAngle = Math.asin(Math.min(1, (rearClearance - .12) / edge));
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
            Access.endRail(u.mesh, guard, 0, level, edge - guardWall);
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
        u.pipe(.046, 8, Material.DRAIN, false, drain.along(.05), drain.along(.23),
                new double[]{wallX + .23, foundation + .11, drainZ});
        var drainTip = Frame.of(new double[]{wallX + .23, 0, drainZ}, 1, 1);
        mesh.cylinder(drainTip, .062, foundation + .07, foundation + .13, 8, Material.DRAIN);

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
        double[] stations = {-.075, .015, .11, .21, .31, .405, .495};
        double[] beads = {.012, .108, .015, .115, .015, .105, .012};
        for (int i = 1; i < stations.length; i++) {
            double low = beads[i - 1], high = beads[i];
            loft(u, across(x - half - low, bottom, x + half + low, roof + low, z + stations[i - 1]),
                    across(x - half - high, bottom, x + half + high, roof + high, z + stations[i]),
                    new double[]{x, (roof + bottom) / 2, z + (stations[i - 1] + stations[i]) / 2}, EXHAUST_SKIN);
        }
    }

    private static void samplingPort(Mesh mesh, double x, double z, double radius, double angle, double y) {
        var frame = new Frame(new double[]{x, y, z}, new double[]{Math.cos(angle), 0, Math.sin(angle)},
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
        double portX = x + bundle * Math.cos(angle), portZ = z + bundle * Math.sin(angle);
        double wallX = x + halfWidth, bottom = foundation + .63, top = bottom + .89;
        double cabinetZ = portZ;
        mesh.box(new double[]{wallX - .01, bottom, cabinetZ - .32}, new double[]{wallX + .26, top, cabinetZ + .32},
                Mesh.ALL_FACES & ~1, Material.SERVICE_CASE);
        mesh.box(new double[]{wallX + .26, bottom + .04, cabinetZ - .29}, new double[]{wallX + .292, top - .04, cabinetZ + .29},
                Mesh.ALL_FACES & ~1, Material.SERVICE_COVER);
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
        double opening = 2 * rungOut * Math.sin(clear);
        double swing = deck.from() + Math.toRadians(125);
        double dx = opening * Math.cos(swing), dz = opening * Math.sin(swing);
        var latch = new double[]{hinge[0] + dx, ring, hinge[2] + dz};
        for (var end : new double[][]{hinge, latch})
            mesh.bar(atHeight(end, ring + .08), atHeight(end, ring + 1.07), .075, new double[]{dx, 0, dz}, Material.GUARD);
        for (double y : new double[]{ring + .26, ring + .65, ring + 1.07})
            mesh.bar(atHeight(hinge, y), atHeight(latch, y), .069, new double[]{0, 1, 0}, Material.GUARD);
        mesh.flat(List.of(atHeight(hinge, ring + .11), atHeight(latch, ring + .11),
                        atHeight(latch, ring + .30), atHeight(hinge, ring + .30)), new double[]{dz, 0, -dx}, Material.GUARD);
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

    /** Close the end wall around the rectangular breeching opening. */
    private static void breechOpening(Mesh mesh, double x, double z, double half, double bottom, double top,
                                       double openingHalf, double openingBottom, double openingTop, int face) {
        mesh.box(new double[]{x - half, bottom, z}, new double[]{x + half, openingBottom, z}, face, EXHAUST_SKIN);
        mesh.box(new double[]{x - half, openingTop, z}, new double[]{x + half, top, z}, face, EXHAUST_SKIN);
        mesh.box(new double[]{x - half, openingBottom, z}, new double[]{x - openingHalf, openingTop, z}, face, EXHAUST_SKIN);
        mesh.box(new double[]{x + openingHalf, openingBottom, z}, new double[]{x + half, openingTop, z}, face, EXHAUST_SKIN);
    }

    /** Cut an opening in the upstream (+Z) half of the barrel. The duct shares each cut edge with the barrel. */
    private static void sideEntry(Mesh mesh, Frame frame, int sides, double radius, double base, double top,
                                  double start, double half, double floor, double roof) {
        var shell = mesh.pipework();
        var shading = new Mesh.Radial(frame.origin(), frame.axis());
        double left = frame.origin()[0] - half, right = frame.origin()[0] + half;
        for (int i = 0; i < sides; i++) {
            var a = frame.at(2 * Math.PI * i / sides, radius, 0);
            var b = frame.at(2 * Math.PI * (i + 1) / sides, radius, 0);
            boolean upstream = i < sides / 4 || i >= 3 * sides / 4;
            if (!upstream || a[0] >= right || b[0] <= left) {
                barrelPanel(shell, shading, a, b, base, top);
                continue;
            }

            var cutA = a[0] < left ? atX(a, b, left) : a;
            var cutB = b[0] > right ? atX(a, b, right) : b;
            barrelPanel(shell, shading, cutA, cutB, base, floor);
            barrelPanel(shell, shading, cutA, cutB, roof, top);
            if (a[0] < left) barrelPanel(shell, shading, a, cutA, base, top);
            if (b[0] > right) barrelPanel(shell, shading, cutB, b, base, top);

            for (double y : new double[]{floor, roof}) {
                mesh.flat(List.of(new double[]{cutA[0], y, start}, new double[]{cutB[0], y, start},
                                atHeight(cutB, y), atHeight(cutA, y)),
                        new double[]{0, y == floor ? -1 : 1, 0}, EXHAUST_SKIN);
            }
            if (a[0] <= left) ductSide(mesh, cutA, start, floor, roof, -1);
            if (b[0] >= right) ductSide(mesh, cutB, start, floor, roof, 1);
        }
    }

    private static void barrelPanel(Mesh mesh, Mesh.Radial shading, double[] a, double[] b, double bottom, double top) {
        mesh.add(List.of(atHeight(a, bottom), atHeight(b, bottom), atHeight(b, top), atHeight(a, top)),
                shading.centre(), shading, EXHAUST_SKIN, null, null);
    }

    private static void ductSide(Mesh mesh, double[] edge, double start, double floor, double roof, int side) {
        mesh.flat(List.of(new double[]{edge[0], floor, start}, new double[]{edge[0], roof, start},
                        atHeight(edge, roof), atHeight(edge, floor)), new double[]{side, 0, 0}, EXHAUST_SKIN);
    }

    private static double[] atX(double[] a, double[] b, double x) {
        double fraction = (x - a[0]) / (b[0] - a[0]);
        return new double[]{x, 0, a[2] + fraction * (b[2] - a[2])};
    }

    private static double[] atHeight(double[] point, double y) {
        return new double[]{point[0], y, point[2]};
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        u.mesh.pipework().cylinder(frame, header, start, end, ProcessUnit.sides(2 * header), Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}

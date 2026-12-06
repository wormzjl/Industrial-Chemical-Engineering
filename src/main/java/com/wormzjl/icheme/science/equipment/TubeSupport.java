package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.math.DeterministicMath;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/** A saddle and strap seated on an existing equipment face. Dimensions are scaled from a 30 mm tube. */
final class TubeSupport {
    private TubeSupport() {}

    /** A safe seating radius for a flat foot on a faceted round casing. */
    static double seatingRadius(Mesh mesh, double radius, int sides) {
        return radius * DeterministicMath.cos(Math.PI / mesh.detail().sides(sides));
    }

    /** Half the base plate's length along a tube of {@code radius}, for a caller that seats the plate. */
    static double footHalfLength(double radius) {
        return .027 * radius / .015;
    }

    /** The frame matches the tube's profile; the normal points from the mounting face toward its axis. */
    static void draw(Mesh mesh, Frame tube, double radius, int sides, double[] normal, double clearance) {
        double size = radius / .015;
        double saddleTop = clearance - .8 * radius;
        double plateTop = Math.min(.012 * size, saddleTop / 2);
        var foot = plus(tube.origin(), scale(normal, -clearance));
        var across = cross(normal, tube.axis());
        var plate = plus(foot, scale(normal, plateTop / 2));
        var saddle = plus(foot, scale(normal, (plateTop + saddleTop) / 2));
        int sidesAndTop = ALL_FACES & ~4;
        mesh.block(plate, scale(across, .034 * size), scale(normal, plateTop / 2),
                scale(tube.axis(), .027 * size), sidesAndTop, Material.FLANGE);
        mesh.block(saddle, scale(across, .018 * size), scale(normal, (saddleTop - plateTop) / 2),
                scale(tube.axis(), .018 * size), sidesAndTop, Material.FLANGE);
        double strapRadius = Math.min(radius + .008 * size, clearance);
        mesh.hoop(tube, radius, strapRadius, -.019 * size, .019 * size, sides, Material.FLANGE);
        for (int side : new int[]{-1, 1}) {
            var centre = plus(plus(foot, scale(normal, plateTop + .0004)), scale(across, side * .026 * size));
            mesh.disc(new Frame(centre, normal, across), .006 * size, 0, 6, 1, Material.BOLT_FACE);
        }
    }
}

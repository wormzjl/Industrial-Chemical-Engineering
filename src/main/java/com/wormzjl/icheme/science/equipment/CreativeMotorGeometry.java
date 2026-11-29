package com.wormzjl.icheme.science.equipment;

import java.util.List;

/**
 * The creative motor's exposed shaft and the data socket on its terminal box.
 */
public final class CreativeMotorGeometry {
    private CreativeMotorGeometry() {}

    /**
     * The shared shaft profile between the bearing shield and the output block face, {@code pixels} across: the size its
     * train draws, the machines' it drives ({@code CreativeMotorBlock.SIZE}).
     */
    public static List<Mesh.Polygon> shaft(int axis, int sign, int pixels) {
        double length = 4 / 16.0;
        double start = sign < 0 ? 0 : 1 - length;
        return ShaftGeometry.polygons(axis, pixels).stream().map(polygon -> {
            var positions = polygon.positions().clone();
            for (int i = axis; i < positions.length; i += 3)
                positions[i] = start + length * positions[i];
            return new Mesh.Polygon(positions, polygon.uvs(), polygon.normals(), polygon.material());
        }).toList();
    }

    /** The socket's centre, x, y, z in sixteenths, facing north: the centre of the terminal box's lid (the box x 5..11, y 12.5..16,
     * z 6..11). */
    public static final double[] SOCKET = {8, 16, 8.5};
    /** The socket's outward face, facing north (a direction's ordinal: 1, up). */
    public static final int SOCKET_OUTWARD = 1;

    /**
     * {@link #SOCKET} for a motor whose shaft leaves face {@code facing} (a horizontal direction's ordinal: 2 north, 3 south,
     * 4 west, 5 east), as the blockstate turns the model about the vertical: east is north turned a quarter clockwise seen
     * from above, {@code (x, z) -> (16 - z, x)}.
     */
    public static double[] socket(int facing) {
        double x = SOCKET[0], y = SOCKET[1], z = SOCKET[2];
        return switch (facing) {
            case 2 -> new double[] {x, y, z};
            case 5 -> new double[] {16 - z, y, x};
            case 3 -> new double[] {16 - x, y, 16 - z};
            case 4 -> new double[] {z, y, 16 - x};
            default -> throw new IllegalArgumentException("A creative motor faces a horizontal direction, not " + facing);
        };
    }

    /** {@link #SOCKET_OUTWARD} turned as {@link #socket}: up and down stay; a horizontal face turns with the motor. */
    public static int socketOutward(int facing) {
        if (SOCKET_OUTWARD < 2) return SOCKET_OUTWARD;
        int turns = switch (facing) {
            case 2 -> 0;
            case 5 -> 1;
            case 3 -> 2;
            case 4 -> 3;
            default -> throw new IllegalArgumentException("A creative motor faces a horizontal direction, not " + facing);
        };
        // North, east, south, west in clockwise order seen from above.
        int[] ring = {2, 5, 3, 4};
        int at = java.util.Arrays.stream(ring).boxed().toList().indexOf(SOCKET_OUTWARD);
        return ring[(at + turns) % 4];
    }
}

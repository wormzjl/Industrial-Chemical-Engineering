package com.wormzjl.icheme.science.equipment;

import java.util.List;

/**
 * A shell boiler's or a steam kettle's side elevation as its design places it (batch 2026-12-09-boiler-revision, D5): the
 * pieces the Overview's figure draws, in the unit's frame, metres along its length ({@code z}, the front first) and up from
 * the ground ({@code y}). The nozzles come from the shape ({@link EquipmentShape#nozzles()}), in the same frame. Display
 * data only: nothing here is saved or simulated.
 *
 * @param pieces  what is drawn, in drawing order
 * @param bottom  the shell's bottom over the ground, m
 * @param diameter the shell's diameter, m
 * @param relief  the safety valve's place on the shell's top, z; NaN where the design has no room for it
 * @param station the instruments' station, z: the pressure transmitter on the top, the level transmitter on the side
 */
public record BoilerElevation(List<Piece> pieces, double bottom, double diameter, double relief, double station) {
    public BoilerElevation {
        pieces = List.copyOf(pieces);
    }

    /** The elevation of a shell boiler, or of a kettle in steam service. */
    public static BoilerElevation of(EquipmentShape shape) {
        if (shape.kind() == EquipmentShape.Kind.SHELL_BOILER) return ShellBoilerDesign.elevation(shape);
        if (shape.kind() == EquipmentShape.Kind.KETTLE && shape.steamService()) return KettleDesign.elevation(shape);
        throw new IllegalArgumentException("No boiler elevation for " + shape.kind());
    }

    /** What a piece is; the figure draws each kind its own way inside its box. */
    public enum Kind {
        /** The shell: a flat-ended cylinder; {@code extra} the depth of a dished rear head (0 for flat). */
        SHELL,
        /** A shell boiler's furnace tube, cut away. */
        FURNACE,
        /** The tube passes over the furnace, cut away: the band the internals take. */
        TUBES,
        /** The wet-back reversal chamber at the rear. */
        REVERSAL,
        /** The front door over the front plate. */
        DOOR,
        /** A solid fuel fired boiler's firing door. */
        FIRING_DOOR,
        /** The ash door under the firing door: the ash pit. */
        ASH_DOOR,
        /** The stoker's screw into the furnace. */
        SCREW,
        /** The coal hopper: its open top from z0 to z1 at y1; {@code extra} the half-width of its bottom at y0. */
        HOPPER,
        /** The ash conveyor's spout, its mouth down at y0. */
        ASH_SPOUT,
        /** A liquid fuel burner's fan box. */
        BURNER,
        /** The rear smoke box. */
        SMOKE_BOX,
        /** The stack on the smoke box's crown, from y0 up to its top at y1. */
        STACK,
        /** An electric boiler's elements' terminal enclosure on the rear plate. */
        ELEMENTS,
        /** The electric elements in the water, cut away. */
        ELEMENT_RODS,
        /** A saddle, from the ground to the shell's bottom. */
        SADDLE,
        /** A kettle's channel. */
        CHANNEL,
        /** A kettle's eccentric cone from the channel to the shell, flat along its bottom; {@code extra} the top of its small end. */
        CONE,
        /** A kettle's tube bundle, cut away, on the shell's bottom. */
        BUNDLE,
        /** A kettle's weir past the bundle, its top at y1. */
        WEIR
    }

    /** A piece's box in the frame, m. */
    public record Piece(Kind kind, double z0, double y0, double z1, double y1, double extra) {
        public Piece(Kind kind, double z0, double y0, double z1, double y1) {
            this(kind, z0, y0, z1, y1, 0);
        }
    }

    /** The span of every piece along the length and up, {z0, y0, z1, y1}. */
    public double[] bounds() {
        double z0 = Double.POSITIVE_INFINITY, y0 = 0, z1 = Double.NEGATIVE_INFINITY, y1 = 0;
        for (var piece : pieces) {
            z0 = Math.min(z0, Math.min(piece.z0(), piece.z1()));
            z1 = Math.max(z1, Math.max(piece.z0(), piece.z1()));
            y1 = Math.max(y1, Math.max(piece.y0(), piece.y1()));
        }
        return new double[]{z0, y0, z1, y1};
    }

    /** The first piece of this kind, or null. */
    public Piece piece(Kind kind) {
        for (var piece : pieces) if (piece.kind() == kind) return piece;
        return null;
    }
}

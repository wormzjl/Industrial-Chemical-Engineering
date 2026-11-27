package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A desalter's four plant connections, named for what joins there (owner, 2026-11-27: "you need markers on the inlet to
 * make it obvious for users about where to connect oil and where to connect water, as well as outlets"): the crude and the
 * wash water in, the desalted crude and the brine out. The oil's two in one colour, the water's two in the other.
 */
public final class DesalterPlantPorts {
    /** The oil's colour and the water's (the exchanger's shell and tube colours, {@link ExchangerPlantPorts#rgb}). */
    public static final int OIL = 0xE6AC68, WATER = 0x76CBD2;

    public enum Id {
        CRUDE_IN(Role.FEED, true, OIL),
        WASH_IN(Role.WATER, true, WATER),
        CRUDE_OUT(Role.LIQUID_OUTLET, false, OIL),
        BRINE_OUT(Role.BOOT_DRAIN, false, WATER);

        private final Role role;
        private final boolean inlet;
        private final int rgb;

        Id(Role role, boolean inlet, int rgb) {
            this.role = role;
            this.inlet = inlet;
            this.rgb = rgb;
        }

        public Role role() { return role; }
        public boolean inlet() { return inlet; }
        public int rgb() { return rgb; }

        /** Its name's translation key. */
        public String key() { return "gui.icheme.fluid.overview.desalter." + name().toLowerCase(java.util.Locale.ROOT); }

        public static @Nullable Id of(Role role) {
            for (var id : values()) if (id.role == role) return id;
            return null;
        }
    }

    public record Port(Id id, Cell cell, Face face) {
        /** The free cell across the exposed face, in the equipment's local grid. */
        public Cell firstPipe() { return face.from(cell); }
    }

    private DesalterPlantPorts() {}

    /** A desalter's connections in {@link Id} order; none for another kind. */
    public static List<Port> of(EquipmentShape shape) {
        if (shape.kind() != EquipmentShape.Kind.DESALTER) return List.of();
        var ports = new ArrayList<Port>(4);
        for (var id : Id.values()) {
            var at = NozzleFaces.of(shape, id.role());
            if (at != null) ports.add(new Port(id, at.cell(), at.face()));
        }
        return List.copyOf(ports);
    }

    /** The connection a desalter's nozzle of {@code role} is; null for another kind or role. */
    public static @Nullable Id of(EquipmentShape shape, Role role) {
        return shape.kind() == EquipmentShape.Kind.DESALTER ? Id.of(role) : null;
    }
}

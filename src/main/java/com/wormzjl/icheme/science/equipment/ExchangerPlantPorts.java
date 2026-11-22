package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Plant connections in role order, from the same rotated layout that places the equipment. */
public final class ExchangerPlantPorts {
    public enum Id {
        T1(Role.TUBE_INLET, Side.TUBE, true),
        T2(Role.TUBE_OUTLET, Side.TUBE, false),
        S1(Role.SHELL_INLET, Side.SHELL, true),
        S2(Role.SHELL_OUTLET, Side.SHELL, false);

        private final Role role;
        private final Side side;
        private final boolean inlet;

        Id(Role role, Side side, boolean inlet) {
            this.role = role;
            this.side = side;
            this.inlet = inlet;
        }

        public Role role() { return role; }
        public Side side() { return side; }
        public boolean inlet() { return inlet; }
        public int rgb() { return ExchangerPlantPorts.rgb(side); }

        public static Id at(Side side, boolean inlet) {
            return side == Side.TUBE ? (inlet ? T1 : T2) : (inlet ? S1 : S2);
        }

        public static @Nullable Id of(Role role) {
            return switch (role) {
                case TUBE_INLET -> T1;
                case TUBE_OUTLET -> T2;
                case SHELL_INLET -> S1;
                case SHELL_OUTLET -> S2;
                default -> null;
            };
        }
    }

    public record Port(Id id, Cell cell, Face face) {
        /** The free cell across the exposed face, in the equipment's local grid. */
        public Cell firstPipe() { return face.from(cell); }
    }

    private ExchangerPlantPorts() {}

    public static int rgb(Side side) {
        return side == Side.TUBE ? 0x76CBD2 : 0xE6AC68;
    }

    public static List<Port> of(EquipmentShape shape) {
        return of(shape, ExchangerBypassRoute.of(shape));
    }

    public static List<Port> of(EquipmentShape shape, @Nullable ExchangerBypassRoute route) {
        if (shape.kind() != EquipmentShape.Kind.EXCHANGER) return List.of();
        var nozzles = ShapeRasterizer.ports(shape);
        var ports = new ArrayList<Port>(4);
        for (var id : Id.values()) {
            if (route != null && fitted(shape, id)) {
                ports.add(id.inlet ? new Port(id, route.feed(), route.feedFace())
                        : new Port(id, route.product(), route.productFace()));
                continue;
            }
            for (var port : nozzles) {
                if (shape.nozzles().get(port.nozzle()).role() != id.role) continue;
                var cell = port.cell();
                var out = new Cell(cell.x() + port.dx(), cell.y() + port.dy(), cell.z() + port.dz());
                ports.add(new Port(id, cell, Face.between(cell, out)));
                break;
            }
        }
        return List.copyOf(ports);
    }

    public static boolean fitted(EquipmentShape shape, Id id) {
        var bypass = shape.exchangerBypass();
        return bypass.fitted() && bypass.tube() == (id.side == Side.TUBE);
    }
}

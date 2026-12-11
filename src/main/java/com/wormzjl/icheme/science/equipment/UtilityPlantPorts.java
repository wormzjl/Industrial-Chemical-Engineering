package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The plant connections of the utility units, named for what joins there as the desalter's are ({@link DesalterPlantPorts};
 * owner, 2026-12-11: "Port indicator for boiler and water cooler"): a shell boiler's feedwater and fuel in, its steam and
 * blowdown out; a cooling tower's warm water and makeup in, its cold water and blowdown out. The flange ring, the arrow and
 * the label are the shared connection marks of the placement ghost and the line tool.
 */
public final class UtilityPlantPorts {
    /**
     * The colours: water's (the desalter's), steam's, the warm return's, a fuel's (the desalter's oil) and a blowdown's
     * (salt-laden water). Each in and out pair of one stream shares its colour.
     */
    public static final int WATER = DesalterPlantPorts.WATER, STEAM = 0xDCE2E6, WARM = 0xE0826A, FUEL = DesalterPlantPorts.OIL, BLOWDOWN = 0xB8A27E;

    /** The utility a unit kind is. */
    public enum Unit { BOILER, TOWER }

    public enum Id {
        FEEDWATER_IN(Unit.BOILER, Role.FEEDWATER, true, WATER, "feedwater_in"),
        STEAM_OUT(Unit.BOILER, Role.VAPOUR_OUTLET, false, STEAM, "steam_out"),
        BOILER_BLOWDOWN_OUT(Unit.BOILER, Role.DRAIN, false, BLOWDOWN, "blowdown_out"),
        FUEL_IN(Unit.BOILER, Role.FUEL, true, FUEL, "fuel_in"),
        WARM_WATER_IN(Unit.TOWER, Role.HOT_WATER_INLET, true, WARM, "warm_water_in"),
        COLD_WATER_OUT(Unit.TOWER, Role.COLD_WATER_OUTLET, false, WATER, "cold_water_out"),
        MAKEUP_IN(Unit.TOWER, Role.WATER, true, WATER, "makeup_in"),
        TOWER_BLOWDOWN_OUT(Unit.TOWER, Role.BLOWDOWN, false, BLOWDOWN, "blowdown_out");

        private final Unit unit;
        private final Role role;
        private final boolean inlet;
        private final int rgb;
        private final String name;

        Id(Unit unit, Role role, boolean inlet, int rgb, String name) {
            this.unit = unit;
            this.role = role;
            this.inlet = inlet;
            this.rgb = rgb;
            this.name = name;
        }

        public Unit unit() { return unit; }
        public Role role() { return role; }
        public boolean inlet() { return inlet; }
        public int rgb() { return rgb; }

        /** Its name's translation key: the boiler's and the tower's blowdown share one. */
        public String key() { return "gui.icheme.fluid.overview.utility." + name; }

        public static @Nullable Id of(Unit unit, Role role) {
            for (var id : values()) if (id.unit == unit && id.role == role) return id;
            return null;
        }
    }

    /** Connection {@code id} at its nozzle's port cell and face ({@link NozzleFaces}). */
    public record Port(Id id, NozzleFaces.At at) {
    }

    private UtilityPlantPorts() {}

    /** The utility {@code shape} is: a shell boiler, or a cooling tower of either draught; null for another kind. */
    public static @Nullable Unit unit(EquipmentShape shape) {
        if (shape.kind() == EquipmentShape.Kind.SHELL_BOILER) return Unit.BOILER;
        return shape.kind().coolingTower() ? Unit.TOWER : null;
    }

    /** A utility unit's connections in {@link Id} order, those its shape has (a fuel inlet only on a fuel-fired boiler); none for another kind. */
    public static List<Port> of(EquipmentShape shape) {
        var unit = unit(shape);
        if (unit == null) return List.of();
        var ports = new ArrayList<Port>(4);
        for (var id : Id.values()) {
            if (id.unit != unit) continue;
            var at = NozzleFaces.of(shape, id.role());
            if (at != null) ports.add(new Port(id, at));
        }
        return List.copyOf(ports);
    }

    /** The connection a utility unit's nozzle of {@code role} is; null for another kind or role. */
    public static @Nullable Id of(EquipmentShape shape, Role role) {
        var unit = unit(shape);
        return unit == null ? null : Id.of(unit, role);
    }
}

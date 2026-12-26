package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import java.util.ArrayList;
import org.jetbrains.annotations.Nullable;

/** Port labels and connections shared by the design sheet and the live plant sheet. */
public final class PortHover {
    private static final String PORT = "flowsheet.port.";

    private PortHover() {}

    public static @Nullable String plant(SheetLayout layout, SheetLayout.Place place, Texts texts) {
        return describe(layout, place, texts, true);
    }

    static @Nullable String simulator(SheetLayout layout, SheetLayout.Place place, Texts texts) {
        return describe(layout, place, texts, false);
    }

    private static @Nullable String describe(SheetLayout layout, SheetLayout.Place place, Texts texts, boolean plant) {
        var box = layout.box(place.unit());
        if (box == null) return null;
        var unit = box.unit();
        var wiring = layout.wiring();
        var passage = wiring.passage(unit.id(), place.port());
        boolean free = passage != null && wiring.free(unit.id(), place.port());
        String role = passage == null ? place.port() : free || Boolean.TRUE.equals(wiring.isInlet(unit.id(), place.port()))
                ? passage.in() : passage.out();
        String label = free ? texts.get(PORT + "either", name(texts, passage.in()), Door.lower(name(texts, passage.out())))
                : gas(unit, role) ? texts.get(PORT + "gas") : plant ? physicalName(texts, unit.type(), role, box.placeholder()) : name(texts, role);
        var lines = new ArrayList<String>();
        lines.add(plant && unit.name().isBlank() ? label : texts.get(PORT + "hover", unit.name(), label));
        boolean both = plant || passage != null;
        for (var stream : layout.sheet().streams()) {
            boolean from = (both || place.direction() == Port.Direction.OUT) && meets(stream.from(), place);
            boolean to = (both || place.direction() == Port.Direction.IN) && meets(stream.to(), place);
            if (!from && !to) continue;
            String connected = plant && stream.name().isBlank() ? texts.get(PORT + "connected")
                    : texts.get(PORT + "holds", stream.name());
            if (from) lines.add(connected);
            if (to) lines.add(connected);
        }
        if (plant) {
            if (lines.size() == 1) lines.add(texts.get("fluid.overview.unconnected"));
        } else {
            var port = modelPort(unit, role);
            if (port != null) lines.add(texts.get(PORT + left(port)));
        }
        return String.join("\n", lines);
    }

    /** Whether a unit's {@code role} is the inlet of the gas an absorber treats, which the model calls its feed. */
    static boolean gas(Flowsheet.Unit unit, String role) {
        return role.equals("feed") && unit.type().equals("column") && com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(unit.params()).absorber();
    }

    private static boolean meets(Flowsheet.@Nullable End end, SheetLayout.Place place) {
        return end != null && end.unit().equals(place.unit()) && end.port().equals(place.port());
    }

    /** A model port's name. A numbered port names its row, and a passage role names its end. */
    static String name(Texts texts, String port) {
        var parts = port.split("/", -1);
        return switch (parts[0]) {
            case "pa" -> parts.length > 2 ? texts.get(PORT + "pa_" + parts[2], parts[1]) : texts.get(PORT + port);
            case "in", "out", "steam", "draw", "cut" -> parts.length > 1
                    ? texts.get(PORT + parts[0] + "_row", parts[1]) : texts.get(PORT + port);
            default -> texts.get(PORT + port);
        };
    }

    private static String physicalName(Texts texts, String type, String role, boolean placeholder) {
        if (role.equals("blanket") || role.equals("relief")) return texts.get("fluid.accessory." + role);
        // A tower's water ports by their vessel roles; its makeup and blowdown by their model ports' names.
        if ((type.equals(CoolingTowerUnit.INDUCED) || type.equals(CoolingTowerUnit.NATURAL)) && (role.equals("in") || role.equals("out")))
            return texts.get("vessel.role." + (role.equals("in") ? "hot_water_inlet" : "cold_water_outlet"));
        var vesselRole = switch (role) {
            case "water_a" -> "water_inlet";
            case "water_b" -> "water_outlet";
            case "vapour" -> "vapour_outlet";
            case "overflow" -> "overflow";
            default -> null;
        };
        if (vesselRole != null) return texts.get("vessel.role." + vesselRole);
        int slash = role.indexOf('/');
        if (slash > 0 && (placeholder || role.startsWith("side/") || role.startsWith("bottom/")))
            return physicalName(texts, type, role.substring(0, slash), true) + " " + role.substring(slash + 1);
        String key = placeholder ? "vessel.role." + role : PORT + role;
        String label = placeholder ? texts.get(key) : name(texts, role);
        if (!label.equals(key) && !label.equals("gui.icheme." + key)) return label;
        String words = role.replace('_', ' ').replace('/', ' ').strip();
        return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static String left(Port port) {
        if (port.direction() == Port.Direction.OUT) return "left_open";
        if (port.required()) return "left_required";
        boolean nothing = port.id().startsWith("in/") || port.id().startsWith("steam/") || port.id().equals("convection_in") || port.id().equals("makeup");
        return nothing ? "left_empty" : "left_utility";
    }

    private static @Nullable Port modelPort(Flowsheet.Unit unit, String id) {
        var model = UnitTypes.model(unit.type());
        if (model == null) return null;
        try {
            for (var port : model.ports(unit.params())) if (port.id().equals(id)) return port;
        } catch (FlowsheetFailure noPorts) {
            return null;
        }
        return null;
    }
}

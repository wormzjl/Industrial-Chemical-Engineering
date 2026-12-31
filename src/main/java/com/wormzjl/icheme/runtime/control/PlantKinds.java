package com.wormzjl.icheme.runtime.control;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What a built thing is on a DCS's plant sheet (batch 2026-12-01-control-system, brief 13 section 5.1): the sheet's type (a
 * {@code UnitTypes} key; {@code ""} for a placeholder; {@link #FEED} or {@link #PRODUCT} for a creative source's or sink's stream
 * pill), the variant its symbol needs (the {@code UnitType} a sizing's FIXED type takes) and the symbol it then draws, by its
 * {@code Symbol} name; the params its model's ports need; and which model port a built nozzle, a vessel block's phase port or an
 * in-line device's end meets. No Minecraft class. {@code PlantKindsTest} holds every port id it gives to the model's own and every
 * symbol to {@code Tiles.symbol}.
 */
public final class PlantKinds {
    /** A tile's built nozzles in its params: records of {@link #PORT_ID}, {@link #PORT_IN} and, where the role leaves it, {@link #PORT_FREE}. */
    private static final String PHYSICAL_PORTS = "physicalPorts", PORT_ID = "id", PORT_IN = "in", PORT_FREE = "free";

    private PlantKinds() {}

    /** A creative source's and a creative sink's type: a stream pill, as a player's sheet draws its feed and product. */
    public static final String FEED = "feed", PRODUCT = "product";

    /** A tile's kind: its type, the variant its symbol needs (null where the type has none), the symbol's name (null for a placeholder). */
    public record Kind(String type, @Nullable UnitType variant, @Nullable String symbol) {
        public static final Kind PLACEHOLDER = new Kind("", null, null);

        public boolean placeholder() {
            return type.isEmpty();
        }

        /** A stream pill, not a unit: its stream's open end carries its name. */
        public boolean pill() {
            return type.equals(FEED) || type.equals(PRODUCT);
        }
    }

    /**
     * A COMPLETE built column's kind (7a): one tile for its whole assembly, drawn as the sheet's column block with its door
     * ({@code ColumnDoor.drawn}).
     */
    public static final Kind COLUMN = new Kind("column", null, "COLUMN_TOP");

    /**
     * A constructed structure's kind, or null where it is no tile (a shaft unit: a motor, a generator, a gearbox). A column is a
     * placeholder tower here: only a COMPLETE assembly makes it {@link #COLUMN}, which the plant sheet's sources decide.
     */
    public static @Nullable Kind structure(EquipmentShape shape) {
        return structure(shape.kind(), shape.orientation().horizontal(), shape.trays());
    }

    /**
     * {@link #structure(EquipmentShape)} by its parts: the kind, whether it lies, and a column's design (unused: a column is a
     * placeholder tower by itself, 7a). A lying drum with a boot draws as a lying drum: the boot shows only from a sizing's size,
     * which a built drum does not carry.
     */
    public static @Nullable Kind structure(EquipmentShape.Kind kind, boolean lying, @Nullable ColumnTrays trays) {
        return switch (kind) {
            case DRUM -> lying ? new Kind("drum", UnitType.LYING_DRUM, "LYING") : new Kind("drum", UnitType.STANDING_DRUM, "DRUM");
            case TANK -> new Kind("storage_tank", UnitType.FLOATING_ROOF, "TANK");
            case SPHERE -> new Kind("storage_tank", UnitType.SPHERE, "SPHERE");
            case EXCHANGER -> new Kind("exchanger", null, "EXCHANGER");
            case KETTLE -> new Kind("kettle", null, "KETTLE");
            case AIR_COOLER -> new Kind("cooler", UnitType.AIR_COOLER, "AIR_COOLER");
            case INDUCED_DRAFT_COOLING_TOWER -> new Kind(CoolingTowerUnit.INDUCED, null, "INDUCED_TOWER");
            case NATURAL_DRAFT_COOLING_TOWER -> new Kind(CoolingTowerUnit.NATURAL, null, "COOLING_TOWER");
            case VERTICAL_HEATER -> new Kind("fired_heater", UnitType.VERTICAL_HEATER, "HEATER");
            case CABIN_HEATER -> new Kind("fired_heater", UnitType.CABIN_HEATER, "CABIN");
            case DESALTER -> new Kind("desalter", null, "LYING");
            // A shell boiler (steam generation batch, WP4) on the sheet's shell boiler tile (WP9).
            case SHELL_BOILER -> new Kind("shell_boiler", null, "LYING");
            case BATCH_STILL -> new Kind("batch_still", null, "STILL");
            case EJECTOR -> new Kind("ejector", null, "EJECTOR");
            case FLARE_STACK -> new Kind("flare", null, "FLARE");
            case STEEL_STACK, BRICK_CHIMNEY -> new Kind("chimney", null, "FLARE");
            case PUMP -> new Kind("pump", UnitType.CENTRIFUGAL_PUMP, "PUMP");
            case PLUNGER_PUMP -> new Kind("pump", UnitType.PLUNGER, "PUMP");
            case COMPRESSOR -> new Kind("compressor", UnitType.PISTON, "COMPRESSOR");
            case CENTRIFUGAL_COMPRESSOR -> new Kind("compressor", UnitType.TURBO, "TURBO");
            case LIQUID_RING_PUMP, DRY_SCREW_PUMP -> new Kind("vacuum_pump", null, "COMPRESSOR");
            case STEAM_TURBINE -> new Kind("steam_turbine", null, "TURBINE");
            // A prime mover takes its fuel (and a gas turbine its feedwater and steam) through pipes, so a run ends at its tile.
            case COMBUSTION_ENGINE -> new Kind("combustion_engine", null, "COMPRESSOR");
            case GAS_TURBINE -> new Kind("gas_turbine", null, "TURBINE");
            // A substation stands on a power circuit, no process line: no tile, as a motor (control system brief 18).
            case MOTOR, GENERATOR, GEARBOX, SUBSTATION -> null;
            case TRICKLE_BED_REACTOR -> new Kind(TrickleBedUnit.TYPE, null, "TRICKLE");
            case ADSORBER -> new Kind(AdsorberUnit.TYPE, null, "ADSORBER");
            // The other reactors, the cyclone, the other boilers, gasifiers and the converters have no simulator model.
            default -> Kind.PLACEHOLDER;
        };
    }

    /**
     * The params a structure's model needs to show its physical ports. A COMPLETE column's door comes from its assembly. A built
     * nozzle's port carries its direction from its role ({@link EquipmentShape.Role#inlet}); a role that leaves it to the plant (a
     * drum's side nozzle) is marked free and takes the direction of the stream drawn on it ({@link #used}),
     * else, unconnected, its role's phase rule: a nozzle that draws a phase first is an outlet, a bulk nozzle an inlet.
     */
    public static Params params(EquipmentShape shape) {
        var params = params(shape.kind());
        switch (shape.kind()) {
            case DRUM, TANK, SPHERE, BATCH_STILL, VERTICAL_HEATER, CABIN_HEATER, GAS_TURBINE -> {
                var ports = new JsonArray();
                var seen = new HashMap<String, JsonObject>();
                var counts = new EnumMap<EquipmentShape.Role, Integer>(EquipmentShape.Role.class);
                for (var nozzle : shape.nozzles()) {
                    var role = nozzle.role();
                    var id = port(shape, role, counts.merge(role, 1, Integer::sum));
                    if (id == null) continue;
                    var designed = designed(shape.kind(), role);
                    boolean in = designed != null ? designed : role.port == EquipmentShape.PortClass.BULK;
                    var entry = seen.get(id);
                    if (entry == null) {
                        entry = new JsonObject();
                        entry.addProperty(PORT_ID, id);
                        entry.addProperty(PORT_IN, in);
                        if (designed == null) entry.addProperty(PORT_FREE, true);
                        seen.put(id, entry);
                        ports.add(entry);
                    } else if (designed == null || entry.get(PORT_IN).getAsBoolean() != in) {
                        // Two roles on one port that disagree, or one that leaves it open: the plant decides.
                        entry.addProperty(PORT_FREE, true);
                    }
                }
                params.json().add(PHYSICAL_PORTS, ports);
            }
            default -> {}
        }
        return params;
    }

    /**
     * A built nozzle's direction by its design ({@link EquipmentShape.Role#inlet}), null where the plant decides; a gas turbine's
     * steam nozzle sends out the steam its coil raises, where every other unit's steam nozzle takes steam in.
     */
    static @Nullable Boolean designed(EquipmentShape.Kind kind, EquipmentShape.Role role) {
        return kind == EquipmentShape.Kind.GAS_TURBINE && role == EquipmentShape.Role.STEAM ? Boolean.FALSE : role.inlet();
    }

    /**
     * {@code params} as a drawn tile carries them: each free physical port (one its role leaves to the plant) in the direction
     * {@code used} gives it, the direction of the stream the plant sheet draws on it (into the tile: in), and the free marks
     * dropped, which only this step reads. {@code params} itself where it has no physical port.
     */
    public static Params used(Params params, java.util.Map<String, Port.Direction> used) {
        if (!params.json().has(PHYSICAL_PORTS)) return params;
        var json = params.json().deepCopy();
        for (var element : json.getAsJsonArray(PHYSICAL_PORTS)) {
            var entry = element.getAsJsonObject();
            if (entry.remove(PORT_FREE) == null) continue;
            var direction = used.get(entry.get(PORT_ID).getAsString());
            if (direction != null) entry.addProperty(PORT_IN, direction == Port.Direction.IN);
        }
        return new Params(json);
    }

    static Params params(EquipmentShape.Kind kind) {
        var json = new JsonObject();
        if (kind == EquipmentShape.Kind.VERTICAL_HEATER || kind == EquipmentShape.Kind.CABIN_HEATER)
            json.addProperty(FiredHeaterUnit.COILS, "apart");
        return new Params(json);
    }

    /**
     * A device's kind where it has no structure, or null where it is no tile (a plain pipe or fitting, which the sheet folds; a
     * heat side, which is part of its unit's tile). An in-line device is a pipe whose node carries its {@code control}.
     */
    public static @Nullable Kind device(TopologyCompiler.Kind kind, @Nullable FlowControl control) {
        return switch (kind) {
            case RESERVOIR -> new Kind("drum", UnitType.STANDING_DRUM, "DRUM");
            case PUMP -> new Kind("pump", UnitType.CENTRIFUGAL_PUMP, "PUMP");
            case COMPRESSOR -> new Kind("compressor", UnitType.PISTON, "COMPRESSOR");
            case VALVE -> new Kind("valve", null, "VALVE");
            case FILTER -> new Kind("filter", null, "FILTER");
            case DIVERTER_VALVE -> new Kind("splitter", null, "SPLITTER");
            case EJECTOR -> new Kind("ejector", null, "EJECTOR");
            case TURBINE -> new Kind("steam_turbine", null, "TURBINE");
            case GENERATOR -> new Kind(FEED, null, "FEED");
            case VOID -> new Kind(PRODUCT, null, "PRODUCT");
            case HEAT_SIDE -> null;
            case PIPE -> switch (control) {
                case FlowControl.Pump p -> new Kind("pump", UnitType.CENTRIFUGAL_PUMP, "PUMP");
                case FlowControl.Compressor c -> new Kind("compressor", UnitType.PISTON, "COMPRESSOR");
                case FlowControl.Machine m -> m.liquid() ? new Kind("pump", UnitType.CENTRIFUGAL_PUMP, "PUMP")
                        : new Kind("compressor", UnitType.PISTON, "COMPRESSOR");
                case FlowControl.Ejector e -> new Kind("ejector", null, "EJECTOR");
                case FlowControl.Valve v -> new Kind("valve", null, "VALVE");
                case null, default -> null;
            };
        };
    }

    /** A diverter valve's params: one inlet, three outlets. */
    public static Params diverter() {
        return tee("splitter", 4);
    }

    /**
     * A tee of {@code runs} runs as a {@code mixer} or a {@code splitter}: one way out or in, the rest the other. A mixer counts its
     * inlets ({@code inlets}); a splitter lists its outlets as rows ({@code outlets}, each row's {@code id} its port's number).
     */
    public static Params tee(String type, int runs) {
        var json = new JsonObject();
        int branches = Math.max(2, runs - 1);
        if (type.equals("mixer")) json.addProperty("inlets", branches);
        else {
            var rows = new JsonArray();
            for (int i = 1; i <= branches; i++) {
                var row = new JsonObject();
                row.addProperty("id", String.valueOf(i));
                rows.add(row);
            }
            json.add("outlets", rows);
        }
        return new Params(json);
    }

    /** A built nozzle's port, preserving the ordinal of separate vessel or placeholder nozzles. */
    public static @Nullable String port(EquipmentShape shape, EquipmentShape.Role role, int ordinal) {
        var kind = structure(shape);
        if (kind == null) return null;
        if (kind.placeholder()) return placeholder(role, ordinal);
        if (shape.kind() == EquipmentShape.Kind.DRUM && role == EquipmentShape.Role.SIDE) return "side/" + ordinal;
        if (shape.kind() == EquipmentShape.Kind.TANK) {
            if (role == EquipmentShape.Role.FEED) return "in/" + ordinal;
            if (role == EquipmentShape.Role.LIQUID_OUTLET) return "out/" + ordinal;
            if (role == EquipmentShape.Role.OVERFLOW) return "overflow";
        }
        return port(kind.type(), role, ordinal);
    }

    /** The model or DCS-only port a structure's nozzle of this role and ordinal meets. */
    public static @Nullable String port(String type, EquipmentShape.Role role, int ordinal) {
        return switch (type) {
            case "drum", "storage_tank" -> switch (role) {
                case FEED, SIDE, REFLUX, RETURN, NITROGEN -> "in";
                case VAPOUR_OUTLET, RELIEF, VENT -> "gas";
                case LIQUID_OUTLET, BOTTOMS, BOTTOM, DRAIN, OVERFLOW -> "oil";
                case BOOT_DRAIN -> "water";
                default -> null;
            };
            case "desalter" -> switch (role) {
                case FEED, SIDE -> "in";
                case WATER -> "wash";
                case LIQUID_OUTLET -> "oil";
                case BOOT_DRAIN -> "brine";
                case RELIEF -> "relief";
                default -> null;
            };
            // A shell boiler (WP4) on its tile's three model ports (ShellBoilerUnit); its burner's fuel and a fitted safety valve's
            // outlet on DCS-only ports (the model's heat is the answer, batch 2026-12-12-dcs-boiler-lines).
            case "shell_boiler" -> switch (role) {
                case FEEDWATER -> "feed";
                case VAPOUR_OUTLET -> "steam";
                case DRAIN -> "blowdown";
                case FUEL -> "fuel";
                case RELIEF -> "relief";
                default -> null;
            };
            case "exchanger" -> switch (role) {
                case TUBE_INLET -> "tube_a";
                case TUBE_OUTLET -> "tube_b";
                case SHELL_INLET -> "shell_a";
                case SHELL_OUTLET -> "shell_b";
                default -> null;
            };
            case "kettle" -> switch (role) {
                case TUBE_INLET -> "tube_a";
                case TUBE_OUTLET -> "tube_b";
                case FEED -> "feed";
                case VAPOUR_OUTLET -> "gas";
                case LIQUID_OUTLET, OVERFLOW -> "liquid";
                default -> null;
            };
            case "cooler" -> switch (role) {
                case PROCESS_INLET -> "a";
                case PROCESS_OUTLET -> "b";
                default -> null;
            };
            case CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL -> switch (role) {
                case HOT_WATER_INLET -> "in";
                case COLD_WATER_OUTLET -> "out";
                case WATER -> CoolingTowerUnit.MAKEUP_IN;
                case BLOWDOWN -> CoolingTowerUnit.BLOWDOWN_OUT;
                default -> null;
            };
            case "fired_heater" -> switch (role) {
                case CONVECTION_INLET -> "convection_a";
                case CONVECTION_OUTLET -> "convection_b";
                case RADIANT_INLET -> "radiant_a";
                case RADIANT_OUTLET -> "radiant_b";
                case FUEL -> "fuel";
                default -> null;
            };
            case "pump", "compressor", "vacuum_pump", "steam_turbine" -> switch (role) {
                case SUCTION, STEAM -> "in";
                case DISCHARGE, EXHAUST -> "out";
                default -> null;
            };
            case "ejector" -> switch (role) {
                case SUCTION -> "suction";
                case MOTIVE -> "motive";
                case DISCHARGE -> "discharge";
                default -> null;
            };
            case "batch_still" -> switch (role) {
                case CHARGE -> "charge";
                case VENT -> "vent";
                case VAPOUR_OUTLET -> "vapour";
                case DRAIN -> "residue";
                case DISTILLATE -> ordinal == 1 ? "cut/1" : null;
                case WATER_INLET -> "water_a";
                case WATER_OUTLET -> "water_b";
                case FUEL -> "fuel";
                default -> null;
            };
            case TrickleBedUnit.TYPE -> switch (role) {
                case FEED -> TrickleBedUnit.FEED;
                case HYDROGEN -> TrickleBedUnit.HYDROGEN;
                case QUENCH -> TrickleBedUnit.QUENCH;
                case EFFLUENT -> TrickleBedUnit.EFFLUENT;
                default -> null;
            };
            case AdsorberUnit.TYPE -> switch (role) {
                case FEED -> AdsorberUnit.IN;
                case PRODUCT -> AdsorberUnit.PRODUCT;
                case REGENERATION_OUTLET -> AdsorberUnit.OFF_GAS;
                default -> null;
            };
            case "flare" -> role == EquipmentShape.Role.FLARE_GAS ? "in" : null;
            case "chimney" -> role == EquipmentShape.Role.STACK_GAS ? "in" : null;
            case "combustion_engine" -> role == EquipmentShape.Role.FUEL ? "fuel" : null;
            case "gas_turbine" -> switch (role) {
                case FUEL -> "fuel";
                case FEEDWATER -> "feedwater";
                case STEAM -> "steam";
                default -> null;
            };
            default -> null;
        };
    }

    /**
     * The block port a run leaving a COMPLETE column's assembly meets (7a), by the slot it leaves at: a fitting's ({@code role}
     * null: a valve's outside end) or a unit's nozzle of {@code role}; a row's port by the door's row at the slot's index (from 1).
     * Null where the block has none (a drain, a relief line, an extra branch: the run ends open at the block).
     */
    public static @Nullable String column(Blueprint.Slot slot, EquipmentShape.@Nullable Role role, Params door, ColumnComponents.Condenser condenser) {
        if (role == null) return switch (slot.part()) {
            case "offgas_valve" -> "overhead";
            case "water_valve" -> "water";
            case "distillate_valve" -> "distillate";
            case "feed_valve" -> "feed";
            case "solvent_valve" -> "solvent";
            case "bottoms_valve" -> "bottoms";
            case "motive_valve" -> "motive";
            case "steam_valve" -> rowPort(door, "steam", slot.index(), "steam/", "");
            case "draw_valve" -> rowPort(door, "draws", slot.index(), "draw/", "");
            default -> null;
        };
        var water = ColumnBlueprint.waterCooled(condenser);
        if (slot.equals(water)) return tube(role, "condenser_a", "condenser_b");
        return switch (slot.part()) {
            case "reboiler" -> tube(role, "reboiler_a", "reboiler_b");
            case "pa_cooler" -> {
                var a = rowPort(door, "pumparounds", slot.index(), "pa/", "/a");
                yield a == null ? null : tube(role, a, a.substring(0, a.length() - 1) + "b");
            }
            case "ejector" -> role == EquipmentShape.Role.MOTIVE ? "motive" : null;
            default -> null;
        };
    }

    private static @Nullable String tube(EquipmentShape.Role role, String a, String b) {
        return switch (role) {
            case TUBE_INLET -> a;
            case TUBE_OUTLET -> b;
            default -> null;
        };
    }

    /** The port of a door's row: {@code prefix} + its id + {@code suffix} for the row at {@code index} (from 1), null past the rows. */
    private static @Nullable String rowPort(Params door, String key, int index, String prefix, String suffix) {
        var rows = door.rows(key);
        if (index < 1 || index > rows.size()) return null;
        String id = rows.get(index - 1).text("id", "");
        return id.isEmpty() ? null : prefix + id + suffix;
    }

    /** A placeholder's port (a tower that is not assembled, a kind with no model): named by the nozzle's role. */
    public static String placeholder(EquipmentShape.Role role) {
        return role.name().toLowerCase(java.util.Locale.ROOT);
    }

    public static String placeholder(EquipmentShape.Role role, int ordinal) {
        return ordinal == 1 ? placeholder(role) : placeholder(role) + "/" + ordinal;
    }

    /**
     * Exact nozzle inventory where the simulator model has different process abstractions: each built nozzle's port in the
     * direction its params give it ({@link #params(EquipmentShape)}, {@link #used}). {@code type} is unused: the params decide.
     */
    public static @Nullable List<Port> physicalPorts(String type, Params params) {
        if (!params.json().has(PHYSICAL_PORTS)) return null;
        var ports = new ArrayList<Port>();
        for (var element : params.json().getAsJsonArray(PHYSICAL_PORTS)) {
            var entry = element.getAsJsonObject();
            ports.add(new Port(entry.get(PORT_ID).getAsString(), entry.get(PORT_IN).getAsBoolean() ? Port.Direction.IN : Port.Direction.OUT, false));
        }
        return ports;
    }

    /** Connected DCS-only ports with a fixed role, in addition to the stock model ports. */
    public static Port.@Nullable Direction auxiliaryPortDirection(String type, String port) {
        return switch (type) {
            case "", "drum", "storage_tank" -> switch (port) {
                case "blanket" -> Port.Direction.IN;
                case "relief", "overflow" -> Port.Direction.OUT;
                default -> null;
            };
            case "desalter" -> port.equals("relief") ? Port.Direction.OUT : null;
            case "shell_boiler" -> switch (port) {
                case "fuel" -> Port.Direction.IN;
                case "relief" -> Port.Direction.OUT;
                default -> null;
            };
            case "fired_heater" -> port.equals("fuel") ? Port.Direction.IN : null;
            case "batch_still" -> switch (port) {
                case "fuel", "water_a" -> Port.Direction.IN;
                case "vapour", "water_b" -> Port.Direction.OUT;
                default -> null;
            };
            default -> null;
        };
    }

    /** The model port a vessel block's (a drum with no structure) phase port meets: its bulk port the inlet, the rest by phase. */
    public static String vessel(PassiveNetwork.PhasePort phase) {
        return switch (phase) {
            case BULK, SPRAY -> "in";
            case VAPOR -> "gas";
            case LIQUID, OVERFLOW, BOOT_HC -> "oil";
            case BOOT_WATER -> "water";
        };
    }

    /**
     * The model port an in-line device's or a tee's end meets: its upstream end ({@code upstream}) or its downstream end, the
     * {@code ordinal}-th of a tee's or a diverter's many ends (from 1). Null for a type with no in-line ends.
     */
    public static @Nullable String end(String type, boolean upstream, int ordinal) {
        return switch (type) {
            case "pump", "compressor", "vacuum_pump", "steam_turbine" -> upstream ? "in" : "out";
            case "valve", "filter" -> upstream ? "a" : "b";
            case "ejector" -> upstream ? "suction" : "discharge";
            case "splitter" -> upstream ? "in" : "out/" + ordinal;
            case "mixer" -> upstream ? "in/" + ordinal : "out";
            default -> null;
        };
    }
}

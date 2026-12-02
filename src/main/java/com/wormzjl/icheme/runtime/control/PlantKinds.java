package com.wormzjl.icheme.runtime.control;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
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

    /** A constructed structure's kind, or null where it is no tile (a shaft unit: a motor, a generator, a gearbox). */
    public static @Nullable Kind structure(EquipmentShape shape) {
        return structure(shape.kind(), shape.orientation().horizontal(), shape.trays());
    }

    /**
     * {@link #structure(EquipmentShape)} by its parts: the kind, whether it lies, and a column's design (a column without a
     * component design is a placeholder: its door cannot be made). A lying drum with a boot draws as a lying drum: the boot shows
     * only from a sizing's size, which a built drum does not carry.
     */
    public static @Nullable Kind structure(EquipmentShape.Kind kind, boolean lying, @Nullable ColumnTrays trays) {
        return switch (kind) {
            case DRUM -> lying ? new Kind("drum", UnitType.LYING_DRUM, "LYING") : new Kind("drum", UnitType.STANDING_DRUM, "DRUM");
            case TANK -> new Kind("storage_tank", UnitType.FLOATING_ROOF, "TANK");
            case SPHERE -> new Kind("storage_tank", UnitType.SPHERE, "SPHERE");
            case COLUMN -> trays != null && trays.components() != null ? new Kind("column", null, "COLUMN_TOP") : Kind.PLACEHOLDER;
            case EXCHANGER -> new Kind("exchanger", null, "EXCHANGER");
            case KETTLE -> new Kind("kettle", null, "KETTLE");
            case AIR_COOLER -> new Kind("cooler", UnitType.AIR_COOLER, "AIR_COOLER");
            case VERTICAL_HEATER -> new Kind("fired_heater", UnitType.VERTICAL_HEATER, "HEATER");
            case CABIN_HEATER -> new Kind("fired_heater", UnitType.CABIN_HEATER, "CABIN");
            case DESALTER -> new Kind("desalter", null, "LYING");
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
            case MOTOR, GENERATOR, GEARBOX -> null;
            // Reactors, the cyclone, boilers, gasifiers, cooling towers, the adsorber, the converters: no model on a sheet yet.
            default -> Kind.PLACEHOLDER;
        };
    }

    /** The params a structure's model needs for its ports: a column's design door, none for the rest. */
    public static Params params(EquipmentShape shape) {
        var kind = structure(shape);
        return kind != null && kind.type().equals("column") ? ColumnDoor.drawn(shape.trays()) : Params.none();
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
                case FlowControl.Machine m -> new Kind("compressor", UnitType.PISTON, "COMPRESSOR");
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

    /**
     * The model port a structure's nozzle of {@code role} meets, the {@code ordinal}-th of its role on the shape (from 1), or null
     * where the model has none (the run then ends open at the tile): a column's reflux, vapour return and pumparound nozzles, whose
     * flows the model holds inside; a heater's crossover and fuel; a still's vapour, water and fuel.
     */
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
            // The process enters the convection coil and leaves the radiant one; the crossover between them is inside the tile.
            case "fired_heater" -> switch (role) {
                case CONVECTION_INLET -> "a";
                case RADIANT_OUTLET -> "b";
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
                case DRAIN -> "residue";
                case DISTILLATE -> ordinal == 1 ? "cut/1" : null;
                default -> null;
            };
            case "column" -> switch (role) {
                case FEED -> "feed";
                case VAPOUR_OUTLET -> "overhead";
                case BOTTOMS -> "bottoms";
                case DRAW -> ordinal >= 1 && ordinal <= ColumnTrays.MAX_DRAWS ? "draw/" + ordinal : null;
                case STEAM -> ordinal >= 1 && ordinal <= ColumnTrays.MAX_STEAM ? "steam/" + ordinal : null;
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

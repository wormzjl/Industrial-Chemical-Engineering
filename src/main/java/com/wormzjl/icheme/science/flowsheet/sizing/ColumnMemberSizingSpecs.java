package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Part;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Members;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.machine.Motor;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Capture the exported sizes and the design loads the designer had for the placed column's parts. */
final class ColumnMemberSizingSpecs {
    private ColumnMemberSizingSpecs() {
    }

    static ColumnDesignSpecs of(Flowsheet sheet, SheetSizing.Sized sized, String id, ColumnSizing.Size column,
                                EquipmentShape shape, @Nullable Flowsheet.Unit unit) {
        var parts = new HashMap<Slot, Part>();
        parts.put(ColumnBlueprint.COLUMN, spec(column, shape, Rating.NONE, shape.material()));
        var pumparounds = unit == null || column.layout().pumparounds().isEmpty()
                ? List.<ColumnDoor.Pumparound>of() : ColumnDoor.of(unit.params()).pumparounds();
        for (var slot : ColumnBlueprint.of(column.layout()).slots()) {
            String name = member(slot, pumparounds);
            if (name == null) continue;
            String key = SheetSizing.member(id, name);
            var rated = sized.units().get(key);
            if (rated == null) continue;
            var size = SheetSizing.exportSize(sheet, key, rated);
            var memberShape = SheetSizing.exportShape(size, rated.rating());
            if (size != null && memberShape != null)
                parts.put(slot, spec(size, memberShape, rated.rating(), shape.material()));
        }
        return new ColumnDesignSpecs(parts);
    }

    private static @Nullable String member(Slot slot, List<ColumnDoor.Pumparound> pumparounds) {
        return switch (slot.part()) {
            case "condenser", "receiver", "reboiler", "ejector", "vacuum_pump" -> slot.part();
            case "trim_condenser" -> Members.TRIM;
            case "reflux_pump" -> "reflux pump";
            case "pa_pump", "pa_cooler" -> slot.index() <= pumparounds.size()
                    ? Members.Pumparound.name(pumparounds.get(slot.index() - 1).id(),
                    slot.part().equals("pa_pump") ? "pump" : Members.COOLER) : null;
            default -> null;
        };
    }

    private static Part spec(UnitSize size, EquipmentShape shape, Rating rating, Metallurgy material) {
        var values = new EnumMap<Value, Double>(Value.class);
        add(values, Value.COUNT, size.count());
        switch (size) {
            case ColumnSizing.Size column -> {
                add(values, Value.DIAMETER, column.diameter());
                add(values, Value.TANGENT_LENGTH, column.height());
                add(values, Value.TRAYS, column.layout().trays());
                add(values, Value.FEED_TRAY, column.layout().feed());
            }
            case DrumSizing.Size drum -> {
                add(values, Value.DIAMETER, drum.diameter());
                add(values, Value.TANGENT_LENGTH, drum.length());
                measured(values, Value.LIQUID_HOLD, rating, Limit.DRUM_HOLD);
                if (drum.boot()) add(values, Value.WATER_BOOT, 1);
                if (drum.demister()) add(values, Value.DEMISTER, 1);
            }
            case ExchangerSizing.Size exchanger -> {
                add(values, exchanger.kettle() ? Value.BUNDLE_DIAMETER : Value.DIAMETER, exchanger.shell());
                add(values, Value.TUBE_LENGTH, exchanger.tubes());
                add(values, Value.TOTAL_AREA, exchanger.surface());
            }
            case AirCoolerSizing.Size cooler -> {
                add(values, Value.BAY_WIDTH, cooler.width());
                add(values, Value.BAY_LENGTH, cooler.length());
                add(values, Value.BAYS_ACROSS, cooler.bank().parallel());
                add(values, Value.BAYS_ALONG, cooler.bank().series());
                add(values, Value.TOTAL_AREA, cooler.surface());
                rated(values, Value.FAN_POWER, rating, Rating.FAN_POWER);
            }
            case PumpSizing.Size pump -> {
                add(values, Value.DISCHARGE_BORE, pump.discharge());
                pumpDuty(values, shape, rating);
            }
            case PumpSizing.Plunger pump -> {
                add(values, Value.MODEL, pump.model());
                pumpDuty(values, shape, rating);
            }
            case EjectorSizing.Size ejector -> {
                add(values, Value.SUCTION_BORE, ejector.suction());
                var motive = rating.reading(Limit.EJECTOR_MOTIVE);
                if (motive != null) add(values, Value.MOTIVE_STEAM, motive.low());
            }
            case VacuumPumpSizing.Size vacuum -> {
                add(values, Value.MODEL, vacuum.model());
                add(values, Value.SPEED, UnitDesign.designSpeed(shape));
                double peakShaft = UnitDesign.vacuumPump(shape).maximumShaftPower();
                add(values, Value.PEAK_SHAFT_POWER, peakShaft);
                add(values, Value.MOTOR_RATING, Motor.ratingFor(peakShaft));
                var capacity = rating.reading(Limit.COMPRESSOR_DISPLACEMENT);
                if (capacity != null) {
                    add(values, Value.SUCTION_LOAD, capacity.low());
                    add(values, Value.SUCTION_CAPACITY, capacity.value());
                }
            }
            default -> {
                add(values, Value.DIAMETER, shape.diameter());
                add(values, Value.TANGENT_LENGTH, shape.tangentLength());
            }
        }
        return new Part(shape.kind(), shape.kind() == EquipmentShape.Kind.EXCHANGER ? shape.exchangerType() : null,
                shape.column() || shape.fluidDevice() ? material : Metallurgy.CARBON_STEEL, values);
    }

    private static void pumpDuty(EnumMap<Value, Double> values, EquipmentShape shape, Rating rating) {
        var duty = PumpSizing.Duty.of(rating);
        if (duty == null) return;
        add(values, Value.DESIGN_FLOW, duty.flow());
        add(values, Value.HEAD, duty.head());
        add(values, Value.NPSH, duty.npsh());
        add(values, Value.SHAFT_POWER, duty.shaft());
        add(values, Value.MOTOR_RATING, duty.motor());
        add(values, Value.SPEED, UnitDesign.designSpeed(shape));
    }

    private static void measured(EnumMap<Value, Double> values, Value key, Rating rating, Limit limit) {
        var reading = rating.reading(limit);
        if (reading != null) add(values, key, reading.value());
    }

    private static void rated(EnumMap<Value, Double> values, Value key, Rating rating, String ratingKey) {
        add(values, key, rating.values().getOrDefault(ratingKey, Double.NaN));
    }

    private static void add(EnumMap<Value, Double> values, Value key, double value) {
        if (Double.isFinite(value)) values.put(key, value);
    }
}

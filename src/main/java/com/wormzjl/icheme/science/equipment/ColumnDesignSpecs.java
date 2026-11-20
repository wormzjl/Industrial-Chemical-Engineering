package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** The sizing results exported with a column design, by the assembly slot they describe. */
public final class ColumnDesignSpecs {
    public static final ColumnDesignSpecs EMPTY = new ColumnDesignSpecs(Map.of());
    public static final int MAX_PARTS = 8 + 2 * ColumnTrays.MAX_PUMPAROUNDS;

    private final Map<Slot, Part> parts;
    // Shape caches read this whenever a shell cell draws or resolves its geometry.
    private final int hash;

    public ColumnDesignSpecs(Map<Slot, Part> parts) {
        if (parts.size() > MAX_PARTS) throw new IllegalArgumentException("Too many column design specifications");
        this.parts = Map.copyOf(parts);
        hash = this.parts.hashCode();
    }

    public Map<Slot, Part> parts() {
        return parts;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof ColumnDesignSpecs specs && hash == specs.hash && parts.equals(specs.parts);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return "ColumnDesignSpecs[parts=" + parts + "]";
    }

    /** These names and units are part of the saved shape format. */
    public enum Value {
        COUNT, DIAMETER, TANGENT_LENGTH, TRAYS, FEED_TRAY,
        BUNDLE_DIAMETER, TUBE_LENGTH, BAY_WIDTH, BAY_LENGTH, BAYS_ACROSS, BAYS_ALONG, TOTAL_AREA,
        LIQUID_HOLD, DISCHARGE_BORE, SUCTION_BORE, MODEL, DESIGN_FLOW, HEAD, NPSH, SPEED, SHAFT_POWER, PEAK_SHAFT_POWER,
        MOTOR_RATING, SUCTION_LOAD, SUCTION_CAPACITY, MOTIVE_STEAM, FAN_POWER, WATER_BOOT, DEMISTER
    }

    /** Dimensions in m or m², hold in min, volume rates in m³/h, steam in kg/h, speed in rpm and powers in W. */
    public record Part(EquipmentShape.Kind kind, @Nullable ExchangerType exchangerType, Metallurgy material,
                       Map<Value, Double> values) {
        public Part {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(material);
            if (exchangerType != null && kind != EquipmentShape.Kind.EXCHANGER)
                throw new IllegalArgumentException("Exchanger configuration on " + kind);
            var ordered = new EnumMap<Value, Double>(Value.class);
            values.forEach((key, value) -> {
                if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid column design value " + key);
                ordered.put(key, value);
            });
            values = Collections.unmodifiableMap(ordered);
        }
    }
}

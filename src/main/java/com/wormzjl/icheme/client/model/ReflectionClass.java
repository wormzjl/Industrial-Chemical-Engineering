package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.Mesh;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Equipment surface finishes for the native satin pass and LabPBR textures. The native shader uses the sheen share,
 * highlight and environment blur. Shader packs read the LabPBR roughness and F0 channels that
 * {@code tools/pbr-textures/equipment_textures.py} bakes into the textures (the test side's {@code LabFinish} checks them).
 */
public enum ReflectionClass {
    /** Satin paint on shells, covers, frames and safety yellow handrails. */
    PAINT(.11, .24, 36, .24, .68),
    /** Bare steel on equipment bodies, pipework and hardware. */
    STEEL(.37, .24, 42, .42, .34),
    /** Metal insulation jacketing with a broad, soft highlight. */
    CLADDING(.42, .20, 24, .29, .57),
    /** Weathered hot-dip galvanised grating. LabPBR uses iron as its nearest metal ID. */
    GALVANISED(.07, .12, 15, .10, .85),
    /** Painted cast housings, volutes and their cast fins. */
    CAST(.08, .16, 18, .16, .74),
    /** Drawn copper tubing, with a soft neutral highlight in the native pass. */
    COPPER(.37, .24, 22, .32, .47);

    /** Head-on sheen share and the maximum extra share toward grazing angles. */
    public final double sheen, grazingGain;
    /** The highlight's power and strength. */
    public final double exponent, strength;
    private final int environmentBlur;

    ReflectionClass(double sheen, double grazingGain, double exponent, double strength, double environmentBlur) {
        this.sheen = sheen;
        this.grazingGain = grazingGain;
        this.exponent = exponent;
        this.strength = strength;
        this.environmentBlur = (int) Math.round(255 * environmentBlur);
    }

    /** The finishes of the materials eligible for the pass. */
    private static final Map<Mesh.Material, ReflectionClass> CLASSES = new EnumMap<>(Mesh.Material.class);

    static {
        for (var m : new Mesh.Material[]{Mesh.Material.SHELL, Mesh.Material.HEAD, Mesh.Material.BODY_FLANGE, Mesh.Material.SUPPORT, Mesh.Material.HEATER,
                Mesh.Material.MACHINE, Mesh.Material.MOTOR, Mesh.Material.AC_HEADER, Mesh.Material.PUMP_JOINT,
                Mesh.Material.MOTOR_FRAME, Mesh.Material.MOTOR_PLAIN, Mesh.Material.HANDRAIL,
                Mesh.Material.DUCT, Mesh.Material.CONVEYOR, Mesh.Material.FAN_HOUSING, Mesh.Material.BURNER, Mesh.Material.CABINET,
                Mesh.Material.TRANSFORMER, Mesh.Material.CABINET_DOOR, Mesh.Material.GENERATOR_PANEL, Mesh.Material.GENERATOR_BOX,
                Mesh.Material.GENERATOR_GRILLE, Mesh.Material.BATTERY_DOOR, Mesh.Material.SWITCHGEAR_PANEL,
                Mesh.Material.MOTOR_TERMINAL_COVER, Mesh.Material.BURNER_CASING, Mesh.Material.TURBINE_HOOD, Mesh.Material.RELIEF_DISC,
                Mesh.Material.COMPRESSOR_FRAME, Mesh.Material.COMPRESSOR_DOOR})
            CLASSES.put(m, PAINT);
        for (var m : new Mesh.Material[]{Mesh.Material.PUMP_CASTING, Mesh.Material.PUMP_VOLUTE, Mesh.Material.PUMP_FINS,
                Mesh.Material.TURBINE_CASING, Mesh.Material.TURBINE_CASTING, Mesh.Material.GEARBOX_CASING,
                Mesh.Material.VALVE_BODY, Mesh.Material.GEARBOX_FINS, Mesh.Material.GEARBOX_FLANGE, Mesh.Material.GEARBOX_COVER,
                Mesh.Material.VALVE_ARROW})
            CLASSES.put(m, CAST);
        for (var m : new Mesh.Material[]{Mesh.Material.PIPE, Mesh.Material.FLANGE, Mesh.Material.PUMP_FLANGE_RIM, Mesh.Material.BOLT, Mesh.Material.BOLT_FACE, Mesh.Material.SHAFT,
                Mesh.Material.STAINLESS, Mesh.Material.CARBON_STEEL, Mesh.Material.STAINLESS_LINE, Mesh.Material.CARBON_STEEL_LINE,
                Mesh.Material.TURBINE_END_COVER, Mesh.Material.HEAT_RECOVERY_PANEL, Mesh.Material.HEAT_RECOVERY_HATCH,
                Mesh.Material.INTAKE_SCREEN})
            CLASSES.put(m, STEEL);
        CLASSES.put(Mesh.Material.CLADDING, CLADDING);
        CLASSES.put(Mesh.Material.GRATING, GALVANISED);
        CLASSES.put(Mesh.Material.COPPER_LINE, COPPER);
    }

    /** The class of {@code material}, or null where the pass draws nothing (concrete, brick, glass, tower panels, guards, ...). */
    public static @Nullable ReflectionClass of(Mesh.Material material) {
        return CLASSES.get(material);
    }

    /** The environment blur stored in the green byte of the native reflection vertices. */
    public int environmentBlur() {
        return environmentBlur;
    }
}

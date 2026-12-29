package com.wormzjl.icheme.science.tutorial.equipment;

import org.jetbrains.annotations.Nullable;

/** Where ordinary items link into the Field Guide's existing lessons. */
public final class ItemGuideLinks {
    private ItemGuideLinks() {}

    /** The guide step for an item's registry path, or null to open the guide index. */
    public static @Nullable String step(String itemId) {
        return switch (itemId) {
            case "crude_oil_bucket", "liquid_hopper" -> "start/crude";
            case "fluid_generator" -> "still/charge";
            case "water_intake" -> "still/water";
            case "diverter_valve" -> "still/switch";
            case "process_simulator" -> "simulator/open";
            case "equipment_constructor" -> "building/site";
            case "fluid_pipe", "pipe_laying_tool", "pipe_rack", "pipeline_sight_glass",
                    "pipeline_shutoff_valve", "orifice_plate", "accessory_wrench" -> "building/lines";
            case "power_cable", "shaft", "creative_motor", "creative_power", "create_coupling" -> "start/power";
            case "flowmeter", "fluid_void", "waste_outfall" -> "start/cooling";
            case "fluid_reservoir", "liquid_level_gauge" -> "start/tanks";
            case "pressure_control_valve", "pressure_probe", "temperature_probe", "digital_level_meter" -> "control/valve";
            case "fluid_pump", "fluid_compressor" -> "control/pump";
            case "data_cable", "local_controller" -> "control/box";
            case "pipeline_check_valve" -> "boundary/split";
            case "automated_shutoff_valve" -> "control/program";
            case "inline_filter" -> "control/filter";
            case "dcs" -> "control/console";
            case "display_panel" -> "control/wall";
            case "alarm_beacon" -> "control/alarm";
            case "composition_sensor" -> "control/analyser";
            case "catalyst_shop" -> "hydrotreating/shop";
            case "catalyst" -> "hydrotreating/wear";
            case "equipment_trickle_bed_reactor" -> "hydrotreating/build";
            case "adsorbent" -> "adsorption/adsorbent";
            case "equipment_adsorber" -> "adsorption/build";
            default -> null;
        };
    }
}

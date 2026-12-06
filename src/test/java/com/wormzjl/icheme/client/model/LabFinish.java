package com.wormzjl.icheme.client.model;

import java.util.EnumMap;
import java.util.Map;

/**
 * The LabPBR 1.3 finish of each reflection class, as {@code tools/pbr-textures/equipment_textures.py} bakes it into the
 * specular maps. The game reads these channels only from the textures (a shader pack's), so the table lives with the
 * tests that check the baked maps against it.
 */
public final class LabFinish {
    private record Finish(double roughness, int f0) {}

    private static final Map<ReflectionClass, Finish> FINISHES = new EnumMap<>(Map.of(
            ReflectionClass.PAINT, new Finish(.40, 13),
            ReflectionClass.STEEL, new Finish(.47, 230),
            ReflectionClass.CLADDING, new Finish(.55, 232),
            ReflectionClass.GALVANISED, new Finish(.70, 230),
            ReflectionClass.CAST, new Finish(.62, 13),
            ReflectionClass.COPPER, new Finish(.47, 234)));

    private LabFinish() {}

    /** LabPBR 1.3 perceptual smoothness, 0 to 255, from {@code 1 - sqrt(roughness)}. */
    public static int smoothness(ReflectionClass type) {
        return (int) Math.round(255 * (1 - Math.sqrt(FINISHES.get(type).roughness())));
    }

    /** LabPBR 1.3 green channel, with linear dielectric F0 values through 229 and metal IDs from 230. */
    public static int f0(ReflectionClass type) {
        return FINISHES.get(type).f0();
    }
}

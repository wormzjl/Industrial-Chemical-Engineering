package com.wormzjl.icheme.client.fx;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.model.ReflectionClass;
import com.wormzjl.icheme.science.equipment.Paint;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The equipment relief sprites (batch 2026-11-15-equipment-visual-design, RELIEF_SPRITES_PLAN.md 4.1), as
 * {@code tools/pbr-textures/equipment_textures.py} writes them: each baked sprite with its flat albedo and that albedo's
 * LabPBR 1.3 maps, their sizes and channel ranges; no normal map beside a baked sprite; the baked sprites' mean colours
 * as they were before the relief (so paint tints and colours do not move); painted sprites neutral grey; the shell model
 * naming every flat sprite.
 */
class EquipmentTexturesTest {
    private static final Path DIR = Path.of("src/main/resources/assets/icheme/textures/block");
    private static final Path MODELS = Path.of("src/main/resources/assets/icheme/models/block");
    private static final Path SHELL = MODELS.resolve("equipment_shell.json");
    /** Relief sprites and their size. */
    private static final Map<String, Integer> RELIEF = Map.ofEntries(Map.entry("equipment_bolt_face", 32), Map.entry("motor_louvre", 64),
            Map.entry("equipment_cladding", 64), Map.entry("painted_cladding", 64),
            // The component families' sprites (batch 2026-12-01-equipment-visual-refinements, tools/pbr-textures/family_textures.py).
            Map.entry("duct", 128), Map.entry("conveyor", 64), Map.entry("fan_housing", 64), Map.entry("fan_guard", 64), Map.entry("burner", 64),
            Map.entry("cabinet", 64), Map.entry("transformer", 64), Map.entry("gearbox_casing", 64), Map.entry("turbine_casting", 64),
            Map.entry("compressor_frame", 64), Map.entry("valve_body", 64), Map.entry("intake_screen", 64),
            // Features placed once on their part, and the generator frame (ROTATING_TEXTURES_REVIEW.md).
            Map.entry("gearbox_fins", 64), Map.entry("gearbox_flange", 64), Map.entry("gearbox_cover", 64), Map.entry("compressor_door", 64),
            Map.entry("cabinet_door", 64), Map.entry("valve_arrow", 128), Map.entry("generator_panel", 64), Map.entry("generator_box", 64),
            Map.entry("generator_grille", 64),
            Map.entry("motor_cooler_top", 64), Map.entry("motor_cooler_case", 64), Map.entry("motor_terminal_cover", 32),
            // The substation's (batch 2026-12-01-control-system, SUBSTATION_LOOK_REVIEW.md).
            Map.entry("porcelain", 64), Map.entry("battery_door", 64), Map.entry("switchgear_panel", 64));
    /** Heights for the relief sprites that are not square. */
    private static final Map<String, Integer> HEIGHT =
            Map.of("gearbox_flange", 16, "valve_arrow", 64, "motor_cooler_top", 128, "motor_cooler_case", 32);
    /** The families' painted sprites: neutral grey, so the player's paint tints them. */
    private static final String[] FAMILIES = {"duct", "conveyor", "fan_housing", "fan_guard", "burner", "cabinet", "transformer",
            "gearbox_casing", "turbine_casting", "compressor_frame", "valve_body", "gearbox_fins", "gearbox_flange", "gearbox_cover",
            "compressor_door", "cabinet_door", "valve_arrow", "generator_panel", "generator_box", "generator_grille",
            "battery_door", "switchgear_panel", "motor_cooler_top", "motor_cooler_case", "motor_terminal_cover"};
    /**
     * The mean colour of each changed baked sprite before the relief (2026-11-15, eada8e57d), per channel; the relief
     * nut's darker on purpose (owner 2026-11-15, R-W4: "Darken the relief nut?" "yes"; BOLT_FACE_MEAN of the tool).
     */
    private static final Map<String, double[]> MEANS = Map.of(
            "equipment_bolt_face", new double[]{78, 78, 78},
            "equipment_cladding", new double[]{194.2, 197.2, 199.2},
            "painted_cladding", new double[]{234.9, 234.9, 234.9},
            "vessel_shell", new double[]{169.8, 173.8, 177.8},
            "painted_shell", new double[]{237.1, 237.1, 237.1},
            "vessel_head", new double[]{170.0, 174.0, 178.0},
            "painted_head", new double[]{237.0, 237.0, 237.0});

    private static BufferedImage read(String file, int size) throws IOException {
        return read(file, size, size);
    }

    private static BufferedImage read(String file, int width, int height) throws IOException {
        var path = DIR.resolve(file + ".png");
        assertTrue(Files.isRegularFile(path), path + " is missing");
        var image = ImageIO.read(path.toFile());
        assertNotNull(image, path + " is not a PNG");
        assertEquals(width, image.getWidth(), file);
        assertEquals(height, image.getHeight(), file);
        return image;
    }

    @Test
    void everyReliefSpriteHasAFlatAlbedoWithNormalAndSpecularMaps() throws IOException {
        for (var entry : RELIEF.entrySet()) {
            String name = entry.getKey();
            int width = entry.getValue(), height = HEIGHT.getOrDefault(name, width);
            var baked = read(name, width, height);
            var flat = read(name + "_flat", width, height);
            var normal = read(name + "_flat_n", width, height);
            var specular = read(name + "_flat_s", width, height);
            assertFalse(Files.exists(DIR.resolve(name + "_n.png")), name + ": a baked sprite has no normal map, or a shader pack lights its relief twice");
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    assertEquals(255, baked.getRGB(x, y) >>> 24, name + " is opaque");
                    assertEquals(255, flat.getRGB(x, y) >>> 24, name + "_flat is opaque");
                    int n = normal.getRGB(x, y), s = specular.getRGB(x, y);
                    double nx = (n >> 16 & 255) / 127.5 - 1, ny = (n >> 8 & 255) / 127.5 - 1;
                    assertTrue(nx * nx + ny * ny <= 1.02, name + "_flat_n: XY outside the unit disc at " + x + "," + y);
                    assertTrue((n & 255) >= 128, name + "_flat_n: AO below one half at " + x + "," + y);
                    assertTrue((n >>> 24) >= 1, name + "_flat_n: height 0 (LabPBR asks for at least 1) at " + x + "," + y);
                    int f0 = s >> 8 & 255;
                    assertTrue(f0 <= 229 || f0 == 230 || f0 == 232, name + "_flat_s: G is neither F0 nor iron (230) or aluminium (232): " + f0);
                    assertEquals(0, s & 255, name + "_flat_s: no porosity");
                    assertEquals(0, s >>> 24, name + "_flat_s: no emission");
                    assertTrue((s >> 16 & 255) > 0, name + "_flat_s: smoothness 0 at " + x + "," + y);
                }
        }
    }

    @Test
    void bakedSpritesKeepTheirMeanColour() throws IOException {
        for (var entry : MEANS.entrySet()) {
            var image = ImageIO.read(DIR.resolve(entry.getKey() + ".png").toFile());
            double[] sum = new double[3];
            for (int y = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++)
                    for (int c = 0; c < 3; c++) sum[c] += image.getRGB(x, y) >> 16 - 8 * c & 255;
            for (int c = 0; c < 3; c++)
                assertEquals(entry.getValue()[c], sum[c] / (image.getWidth() * image.getHeight()), 2, entry.getKey() + " channel " + c);
        }
    }

    @Test
    void paintedSpritesStayNeutralGrey() throws IOException {
        var names = new java.util.ArrayList<>(java.util.List.of("painted_cladding", "painted_cladding_flat", "painted_shell", "painted_head", "motor_louvre", "motor_louvre_flat"));
        for (var family : FAMILIES) {
            names.add(family);
            names.add(family + "_flat");
        }
        for (var name : names) {
            var image = ImageIO.read(DIR.resolve(name + ".png").toFile());
            for (int y = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++) {
                    int rgb = image.getRGB(x, y);
                    assertTrue((rgb >> 16 & 255) == (rgb & 255) && (rgb >> 8 & 255) == (rgb & 255), name + " is not grey at " + x + "," + y);
                }
        }
    }

    @Test
    void theShellModelNamesEveryFlatSprite() throws IOException {
        String json = Files.readString(SHELL);
        var matcher = Pattern.compile("\"(\\w+)_flat\"\\s*:\\s*\"icheme:block/(\\w+)\"").matcher(json);
        int found = 0;
        while (matcher.find()) {
            found++;
            assertTrue(json.contains("\"" + matcher.group(1) + "\""), matcher.group(1) + "_flat names no material the model has");
            assertTrue(Files.isRegularFile(DIR.resolve(matcher.group(2) + ".png")), matcher.group(2) + " is missing");
            assertTrue(Files.isRegularFile(DIR.resolve(matcher.group(2) + "_n.png")), matcher.group(2) + " has no normal map");
        }
        // 65: the six placed features and the generator frame (ROTATING_TEXTURES_REVIEW.md), the generator's top box and
        // its round grille (GENERATOR_LOOK_REVIEW.md); 68: the substation's three (SUBSTATION_LOOK_REVIEW.md).
        // 69 adds the bronze equipment conduit; 72 includes the motor coolers and terminal covers.
        assertEquals(72, found, "the equipment shell binds each flat finish and normal map");
    }

    @Test
    void placedPipesHaveTheirOwnBakedAndPackFinishes() throws IOException {
        var shell = JsonParser.parseString(Files.readString(SHELL)).getAsJsonObject().getAsJsonObject("textures");
        var fluid = JsonParser.parseString(Files.readString(MODELS.resolve("fluid_device.json")))
                .getAsJsonObject().getAsJsonObject("textures");
        var rack = JsonParser.parseString(Files.readString(MODELS.resolve("pipe_rack.json"))).getAsJsonObject();
        assertEquals("icheme:block/fluid_device", rack.get("parent").getAsString());
        for (var model : new JsonObject[]{shell, fluid}) {
            for (String variant : new String[]{"pipe_mill_steel", "pipe_mill_steel_flat"})
                assertEquals("icheme:block/" + variant, model.get(variant).getAsString());
            assertEquals("icheme:block/equipment_pipe", model.get("pipe").getAsString());
            assertEquals("icheme:block/equipment_pipe", model.get("instrument_steel").getAsString());
        }
        for (String variant : new String[]{"pipe_satin_paint", "pipe_satin_paint_flat"})
            assertEquals("icheme:block/" + variant, fluid.get(variant).getAsString());
        assertEquals("icheme:block/painted_pipe", fluid.get("painted_pipe").getAsString());

        double steelContrast = pipeContrast("pipe_mill_steel", ReflectionClass.STEEL, 122, 128, 131);
        double paintContrast = pipeContrast("pipe_satin_paint", ReflectionClass.PAINT,
                Paint.SPRITE_VALUE, Paint.SPRITE_VALUE, Paint.SPRITE_VALUE);
        assertTrue(steelContrast > 2 && steelContrast < 4, "steel has fine grain");
        assertTrue(paintContrast > .5 && paintContrast < .5 * steelContrast, "paint has softer grain than steel");
    }

    private static double pipeContrast(String name, ReflectionClass finish, int red, int green, int blue) throws IOException {
        int size = 32;
        var baked = read(name, size);
        var flat = read(name + "_flat", size);
        var normal = read(name + "_flat_n", size);
        var specular = read(name + "_flat_s", size);
        assertFalse(Files.exists(DIR.resolve(name + "_n.png")));
        assertFalse(Files.exists(DIR.resolve(name + "_s.png")));
        int[] target = {red, green, blue};
        double[] total = new double[3];
        double variance = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int pixel = baked.getRGB(x, y);
                assertEquals(pixel, flat.getRGB(x, y), name);
                assertEquals(255, pixel >>> 24, name);
                assertEquals(0xff8080ff, normal.getRGB(x, y), name + "_flat_n");
                assertEquals(finish.labSmoothness() << 16 | finish.labF0() << 8, specular.getRGB(x, y), name + "_flat_s");
                int jitter = (pixel >> 16 & 255) - red;
                for (int channel = 0; channel < 3; channel++) {
                    int tone = pixel >> (16 - 8 * channel) & 255;
                    assertEquals(jitter, tone - target[channel], name + " keeps its hue across the grain");
                    total[channel] += tone;
                }
                variance += jitter * jitter;
            }
        }
        int pixels = size * size;
        for (int channel = 0; channel < 3; channel++)
            assertEquals(target[channel], total[channel] / pixels, .05, name + " mean colour");
        return Math.sqrt(variance / pixels);
    }
}

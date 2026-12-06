package com.wormzjl.icheme.client.model;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.equipment.Mesh;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Equipment finish routing and the LabPBR maps written by {@code tools/pbr-textures}.
 */
class ReflectionClassTest {
    private static final Path DIR = Path.of("src/main/resources/assets/icheme/textures/block");
    private static final Path SHELL = Path.of("src/main/resources/assets/icheme/models/block/equipment_shell.json");
    /** The relief sprites keep their own LabPBR maps ({@code EquipmentTexturesTest}). */
    private static final Set<String> RELIEF = Set.of("heat_recovery_panel", "heat_recovery_hatch", "equipment_bolt_face", "motor_louvre", "equipment_cladding", "painted_cladding",
            "turbine_casing_relief", "turbine_end_cover_relief", "duct", "conveyor", "fan_housing", "burner", "cabinet", "transformer",
            "gearbox_casing", "turbine_casting", "compressor_frame", "valve_body", "intake_screen", "gearbox_fins", "gearbox_flange",
            "gearbox_cover", "compressor_door", "cabinet_door", "valve_arrow", "generator_panel", "generator_box", "generator_grille",
            "porcelain", "battery_door", "switchgear_panel");

    @Test
    void theClassesUseTheSatinFinishTable() {
        // Head-on sheen, grazing gain, highlight power and strength, environment blur byte, LabPBR smoothness and F0.
        double[][] table = {
                {.11, .24, 36, .24, 173, 94, 13},
                {.37, .24, 42, .42, 87, 80, 230},
                {.42, .20, 24, .29, 145, 66, 232},
                {.07, .12, 15, .10, 217, 42, 230},
                {.08, .16, 18, .16, 189, 54, 13},
                {.37, .24, 22, .32, 120, 80, 234}
        };
        var classes = ReflectionClass.values();
        assertEquals(table.length, classes.length);
        for (int i = 0; i < classes.length; i++) {
            var type = classes[i];
            assertEquals(table[i][0], type.sheen, type.name());
            assertEquals(table[i][1], type.grazingGain, type.name());
            assertEquals(table[i][2], type.exponent, type.name());
            assertEquals(table[i][3], type.strength, type.name());
            assertEquals((int) table[i][4], type.environmentBlur(), type.name());
            assertEquals((int) table[i][5], type.labSmoothness(), type.name());
            assertEquals((int) table[i][6], type.labF0(), type.name());
        }
    }

    @Test
    void eachMaterialUsesItsOwnFinish() {
        var painted = EnumSet.of(Mesh.Material.SHELL, Mesh.Material.HEAD, Mesh.Material.BODY_FLANGE, Mesh.Material.SUPPORT,
                Mesh.Material.HEATER, Mesh.Material.MACHINE, Mesh.Material.MOTOR,
                Mesh.Material.AC_HEADER, Mesh.Material.PUMP_JOINT, Mesh.Material.MOTOR_FRAME, Mesh.Material.MOTOR_PLAIN,
                Mesh.Material.HANDRAIL, Mesh.Material.PUMP_FLANGE_RIM, Mesh.Material.DUCT, Mesh.Material.CONVEYOR, Mesh.Material.FAN_HOUSING,
                Mesh.Material.BURNER, Mesh.Material.CABINET, Mesh.Material.TRANSFORMER, Mesh.Material.CABINET_DOOR, Mesh.Material.GENERATOR_PANEL,
                Mesh.Material.GENERATOR_BOX, Mesh.Material.GENERATOR_GRILLE, Mesh.Material.BATTERY_DOOR, Mesh.Material.SWITCHGEAR_PANEL);
        var cast = EnumSet.of(Mesh.Material.PUMP_CASTING, Mesh.Material.PUMP_VOLUTE, Mesh.Material.PUMP_FINS,
                Mesh.Material.TURBINE_CASING, Mesh.Material.TURBINE_CASTING, Mesh.Material.GEARBOX_CASING, Mesh.Material.COMPRESSOR_FRAME,
                Mesh.Material.VALVE_BODY, Mesh.Material.GEARBOX_FINS, Mesh.Material.GEARBOX_FLANGE, Mesh.Material.GEARBOX_COVER,
                Mesh.Material.COMPRESSOR_DOOR, Mesh.Material.VALVE_ARROW);
        var steel = EnumSet.of(Mesh.Material.PIPE, Mesh.Material.FLANGE, Mesh.Material.BOLT, Mesh.Material.BOLT_FACE, Mesh.Material.SHAFT,
                Mesh.Material.STAINLESS, Mesh.Material.CARBON_STEEL, Mesh.Material.STAINLESS_LINE, Mesh.Material.CARBON_STEEL_LINE,
                Mesh.Material.TURBINE_END_COVER, Mesh.Material.HEAT_RECOVERY_PANEL, Mesh.Material.HEAT_RECOVERY_HATCH, Mesh.Material.INTAKE_SCREEN);
        for (var m : Mesh.Material.values()) {
            var expected = painted.contains(m) ? ReflectionClass.PAINT : cast.contains(m) ? ReflectionClass.CAST
                    : steel.contains(m) ? ReflectionClass.STEEL : m == Mesh.Material.CLADDING ? ReflectionClass.CLADDING
                    : m == Mesh.Material.GRATING ? ReflectionClass.GALVANISED
                    : m == Mesh.Material.COPPER_LINE ? ReflectionClass.COPPER : null;
            assertEquals(expected, ReflectionClass.of(m), m.name());
        }
        assertNull(ReflectionClass.of(Mesh.Material.GLASS));
        assertNull(ReflectionClass.of(Mesh.Material.CONCRETE));
    }

    @Test
    void labPbrMapsUseTheBodyFinishesAndPreserveTheFittingMaps() throws IOException {
        var textures = JsonParser.parseString(Files.readString(SHELL)).getAsJsonObject().getAsJsonObject("textures");
        int checked = 0;
        for (var m : Mesh.Material.values()) {
            var type = ReflectionClass.of(m);
            if (type == null) continue;
            var slot = textures.get(m.texture() + "_flat");
            assertNotNull(slot, m + " has a flat sprite for shader packs");
            String reference = slot.getAsString();
            if (reference.startsWith("#")) reference = textures.get(reference.substring(1)).getAsString();
            String prefix = "icheme:block/", suffix = "_flat";
            assertTrue(reference.startsWith(prefix) && reference.endsWith(suffix), reference);
            String sprite = reference.substring(prefix.length(), reference.length() - suffix.length());
            if (RELIEF.contains(sprite)) continue;
            var specular = ImageIO.read(DIR.resolve(sprite + "_flat_s.png").toFile());
            var albedo = ImageIO.read(DIR.resolve(sprite + ".png").toFile());
            var flat = ImageIO.read(DIR.resolve(sprite + "_flat.png").toFile());
            assertEquals(albedo.getWidth(), specular.getWidth(), sprite);
            assertEquals(albedo.getHeight(), specular.getHeight(), sprite);
            int smoothness = switch (m) {
                case PIPE, FLANGE, BOLT -> 104;
                case PUMP_JOINT, PUMP_FLANGE_RIM -> 115;
                default -> type.labSmoothness();
            };
            for (int y = 0; y < specular.getHeight(); y++)
                for (int x = 0; x < specular.getWidth(); x++) {
                    assertSpecular(smoothness, type.labF0(), specular.getRGB(x, y), sprite);
                    assertEquals(albedo.getRGB(x, y), flat.getRGB(x, y), sprite + "_flat is the sprite itself (no relief)");
                }
            checked++;
        }
        assertEquals(26, checked, "every plain material, including the casing ring that shares the shell sprite");
    }

    @Test
    void claddingMapsPreservePaintAluminiumAndStraps() throws IOException {
        String json = Files.readString(SHELL);
        assertTrue(Pattern.compile("\"cladding_flat\"\\s*:\\s*\"icheme:block/painted_cladding_flat\"").matcher(json).find());
        var painted = ImageIO.read(DIR.resolve("painted_cladding_flat_s.png").toFile());
        var bare = ImageIO.read(DIR.resolve("equipment_cladding_flat_s.png").toFile());
        int smoothness = ReflectionClass.CLADDING.labSmoothness();
        for (int y = 0; y < painted.getHeight(); y++)
            for (int x = 0; x < painted.getWidth(); x++) {
                assertSpecular(smoothness, 10, painted.getRGB(x, y), "painted_cladding");
                if (y == 0 || y == 32) assertSpecular(153, 230, bare.getRGB(x, y), "cladding strap");
                else assertSpecular(smoothness, ReflectionClass.CLADDING.labF0(), bare.getRGB(x, y), "equipment_cladding");
            }
    }

    private static void assertSpecular(int smoothness, int f0, int specular, String sprite) {
        assertEquals(smoothness, specular >> 16 & 255, sprite + "_flat_s smoothness");
        assertEquals(f0, specular >> 8 & 255, sprite + "_flat_s F0");
    }
}

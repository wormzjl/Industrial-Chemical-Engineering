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
            "porcelain", "battery_door", "switchgear_panel", "motor_terminal_cover", "burner_casing", "relief_disc");

    @Test
    void eachMaterialUsesItsOwnFinish() {
        var painted = EnumSet.of(Mesh.Material.SHELL, Mesh.Material.HEAD, Mesh.Material.BODY_FLANGE, Mesh.Material.SUPPORT,
                Mesh.Material.HEATER, Mesh.Material.MACHINE, Mesh.Material.MOTOR,
                Mesh.Material.AC_HEADER, Mesh.Material.PUMP_JOINT, Mesh.Material.MOTOR_FRAME, Mesh.Material.MOTOR_PLAIN,
                Mesh.Material.HANDRAIL, Mesh.Material.DUCT, Mesh.Material.CONVEYOR, Mesh.Material.FAN_HOUSING,
                Mesh.Material.BURNER, Mesh.Material.CABINET, Mesh.Material.TRANSFORMER, Mesh.Material.CABINET_DOOR, Mesh.Material.GENERATOR_PANEL,
                Mesh.Material.GENERATOR_BOX, Mesh.Material.GENERATOR_GRILLE, Mesh.Material.BATTERY_DOOR, Mesh.Material.SWITCHGEAR_PANEL,
                Mesh.Material.MOTOR_TERMINAL_COVER, Mesh.Material.BURNER_CASING, Mesh.Material.TURBINE_HOOD, Mesh.Material.RELIEF_DISC,
                Mesh.Material.COMPRESSOR_FRAME, Mesh.Material.COMPRESSOR_DOOR);
        var cast = EnumSet.of(Mesh.Material.PUMP_CASTING, Mesh.Material.PUMP_VOLUTE, Mesh.Material.PUMP_FINS,
                Mesh.Material.TURBINE_CASING, Mesh.Material.TURBINE_CASTING, Mesh.Material.GEARBOX_CASING,
                Mesh.Material.VALVE_BODY, Mesh.Material.GEARBOX_FINS, Mesh.Material.GEARBOX_FLANGE, Mesh.Material.GEARBOX_COVER,
                Mesh.Material.VALVE_ARROW);
        var steel = EnumSet.of(Mesh.Material.PIPE, Mesh.Material.FLANGE, Mesh.Material.PUMP_FLANGE_RIM, Mesh.Material.BOLT, Mesh.Material.BOLT_FACE, Mesh.Material.SHAFT,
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
                case PIPE, FLANGE, PUMP_FLANGE_RIM, BOLT -> 104;
                case PUMP_JOINT -> 115;
                default -> LabFinish.smoothness(type);
            };
            for (int y = 0; y < specular.getHeight(); y++)
                for (int x = 0; x < specular.getWidth(); x++) {
                    assertSpecular(smoothness, LabFinish.f0(type), specular.getRGB(x, y), sprite);
                    assertEquals(albedo.getRGB(x, y), flat.getRGB(x, y), sprite + "_flat is the sprite itself (no relief)");
                }
        }
    }

    /** A sprite made for painting is near white without its tint, so a material that takes no paint has a sprite of its own. */
    @Test
    void anUnpaintedMaterialDrawsNoSpriteMadeForPainting() throws IOException {
        var textures = JsonParser.parseString(Files.readString(SHELL)).getAsJsonObject().getAsJsonObject("textures");
        var painted = new java.util.HashMap<String, Mesh.Material>();
        var bare = new java.util.EnumMap<Mesh.Material, String>(Mesh.Material.class);
        for (var m : Mesh.Material.values()) {
            var slot = textures.get(m.texture());
            if (slot == null) continue;
            String sprite = slot.getAsString();
            while (sprite.startsWith("#")) sprite = textures.get(sprite.substring(1)).getAsString();
            if (m.channel() >= 0) painted.put(sprite, m);
            else bare.put(m, sprite);
        }
        // The stack's sampling case is painted over the service case's own sprite: the bare one is the finish there.
        bare.remove(Mesh.Material.SERVICE_CASE);
        bare.forEach((m, sprite) -> assertNull(painted.get(sprite), m + " draws " + sprite));
    }

    @Test
    void claddingMapsPreservePaintAluminiumAndStraps() throws IOException {
        String json = Files.readString(SHELL);
        assertTrue(Pattern.compile("\"cladding_flat\"\\s*:\\s*\"icheme:block/painted_cladding_flat\"").matcher(json).find());
        var painted = ImageIO.read(DIR.resolve("painted_cladding_flat_s.png").toFile());
        var bare = ImageIO.read(DIR.resolve("equipment_cladding_flat_s.png").toFile());
        int smoothness = LabFinish.smoothness(ReflectionClass.CLADDING);
        for (int y = 0; y < painted.getHeight(); y++)
            for (int x = 0; x < painted.getWidth(); x++) {
                assertSpecular(smoothness, 10, painted.getRGB(x, y), "painted_cladding");
                if (y == 0 || y == 32) assertSpecular(153, 230, bare.getRGB(x, y), "cladding strap");
                else assertSpecular(smoothness, LabFinish.f0(ReflectionClass.CLADDING), bare.getRGB(x, y), "equipment_cladding");
            }
    }

    private static void assertSpecular(int smoothness, int f0, int specular, String sprite) {
        assertEquals(smoothness, specular >> 16 & 255, sprite + "_flat_s smoothness");
        assertEquals(f0, specular >> 8 & 255, sprite + "_flat_s F0");
    }
}

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import javax.imageio.ImageIO;

/**
 * One full block of a control-room video wall. The flush north face uses the glass sprite and the other faces use
 * steel. The lower-left panel, as viewed from the front, shows the rear service hatch, vents and cable gland.
 * The rear details are part of one texture so the casing remains inside its block.
 */
public final class DisplayPanelAssets {
    private static final int GASKET = 0x354249, EDGE = 0xA5AEAF, HIGHLIGHT = 0xEFF1EE, SHADOW = 0x7E898D, AMBER = 0xC3AD69;
    private static final int GLASS = 0x0A1216, SEAM = 0x04080A, SHEEN = 0x0F1B21, TRIM = 0x2B3237, TRIM_LIGHT = 0x4C575D;
    private DisplayPanelAssets() {}

    /** A flush screen on the north face and one matching rear per panel variant. */
    private static String model(String rear) {
        return """
                {
                  "parent": "minecraft:block/block",
                  "textures": {
                    "particle": "icheme:block/pump_casting",
                    "glass": "icheme:block/display_panel_glass",
                    "rear": "%s",
                    "case": "icheme:block/display_panel_trim"
                  },
                  "elements": [
                    {
                      "from": [0, 0, 0],
                      "to": [16, 16, 16],
                      "faces": {
                        "north": { "texture": "#glass", "cullface": "north" },
                        "east": { "texture": "#case", "cullface": "east" },
                        "south": { "texture": "#rear", "cullface": "south" },
                        "west": { "texture": "#case", "cullface": "west" },
                        "up": { "texture": "#case", "cullface": "up" },
                        "down": { "texture": "#case", "cullface": "down" }
                      }
                    }
                  ]
                }
                """.formatted(rear);
    }

    private static void rect(Graphics2D g, int x, int y, int w, int h, int colour) { ConstructorAssets.rect(g, x, y, w, h, colour); }

    private static void frame(Graphics2D g, int x, int y, int w, int h, int light, int dark) {
        rect(g, x, y, w, 1, light); rect(g, x, y, 1, h, light); rect(g, x, y + h - 1, w, 1, dark); rect(g, x + w - 1, y, 1, h, dark);
    }

    private static void screw(Graphics2D g, int x, int y) {
        rect(g, x, y, 3, 3, EDGE); rect(g, x, y, 3, 1, HIGHLIGHT); rect(g, x + 1, y + 1, 2, 1, GASKET);
    }

    private static BufferedImage painted(BufferedImage steel, int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, steel.getRGB(x % steel.getWidth(), y % steel.getHeight()));
        return image;
    }

    /** Louvre slots: a dark slot under a lit lip, as the control cabinets' vents. */
    private static void louvres(Graphics2D g, int x, int y, int w, int rows) {
        for (int i = 0; i < rows; i++) { rect(g, x, y + 4 * i, w, 2, 0x526169); rect(g, x + 1, y + 4 * i + 2, w - 1, 1, 0xB4BEBD); }
    }

    /** The glass with no picture: near black, a hairline seam at its edge (cube to cube), a faint sheen from the upper left. */
    private static BufferedImage glass() {
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB); var g = image.createGraphics();
        try {
            rect(g, 0, 0, 64, 64, GLASS);
            g.setColor(new Color(SHEEN));
            g.fillPolygon(new int[]{6, 30, 14, 2}, new int[]{2, 2, 34, 34}, 4);
            g.fillPolygon(new int[]{38, 44, 26, 20}, new int[]{2, 2, 40, 40}, 4);
            frame(g, 0, 0, 64, 64, SEAM, SEAM);
            frame(g, 1, 1, 62, 62, 0x121F25, 0x070D10);
        } finally { g.dispose(); }
        return image;
    }

    /**
     * The cabinet's back, 4 texels a model px. The rails stand over columns 12 to 18 and 46 to 52 and the hatch over 22 to 42
     * by 16 to 48: under them a gasket shadow. Between the rails louvres above and below the hatch; outside them corner
     * screws, an amber ID plate and a cable gland. The same either way round, so a panel reads alike from both ends of a wall.
     */
    private static BufferedImage rear(BufferedImage steel) {
        var image = painted(steel, 64, 64); var g = image.createGraphics();
        try {
            frame(g, 0, 0, 64, 64, HIGHLIGHT, SHADOW);
            for (int x : new int[]{11, 45}) rect(g, x, 0, 8, 64, GASKET);
            rect(g, 21, 15, 22, 34, GASKET);
            louvres(g, 22, 4, 20, 3);
            louvres(g, 22, 51, 20, 3);
            for (int x : new int[]{3, 58}) for (int y : new int[]{3, 58}) screw(g, x, y);
            // ID plate, the viewer's left from behind; a two-line stamp.
            rect(g, 2, 22, 8, 9, GASKET); rect(g, 3, 23, 6, 7, AMBER); rect(g, 4, 25, 4, 1, 0x5A4F2A); rect(g, 4, 27, 3, 1, 0x5A4F2A);
            // Lifting eye pad over it and an earth stud under it.
            rect(g, 4, 10, 4, 4, EDGE); rect(g, 5, 11, 2, 2, GASKET);
            rect(g, 4, 40, 4, 4, 0x8C7A3C); rect(g, 5, 41, 2, 2, 0x4A3F1E);
            // A fan grille, the viewer's right from behind.
            rect(g, 54, 12, 8, 14, GASKET);
            for (int y = 14; y < 25; y += 3) rect(g, 55, y, 6, 1, 0x9AA9AB);
            var rail = railSprite();
            for (int x : new int[]{12, 46}) g.drawImage(rail, x, 0, x + 6, 64, 0, 0, 6, 64, null);
            g.drawImage(hatch(steel), 22, 16, 42, 48, 0, 0, 20, 32, null);
            // The rear data socket is centred on the block face.
            g.setColor(new Color(GASKET)); g.fillOval(28, 28, 8, 8);
            g.setColor(new Color(EDGE)); g.drawOval(28, 28, 7, 7);
            g.setColor(new Color(0x1B2327)); g.fillOval(30, 30, 4, 4);
        } finally { g.dispose(); }
        return image;
    }

    /** The service hatch, 5 by 8 model px: a framed cover, two quarter-turn latches and a warning mark. */
    private static BufferedImage hatch(BufferedImage steel) {
        var image = painted(steel, 32, 32); var g = image.createGraphics();
        try {
            frame(g, 0, 0, 20, 32, HIGHLIGHT, SHADOW); frame(g, 2, 2, 16, 28, EDGE, GASKET);
            for (int y : new int[]{5, 24}) { rect(g, 14, y, 3, 3, GASKET); rect(g, 15, y, 1, 3, 0xD1D8D5); }
            rect(g, 6, 6, 1, 1, AMBER); rect(g, 5, 7, 3, 2, AMBER); rect(g, 4, 9, 5, 1, AMBER); rect(g, 6, 8, 1, 1, 0x3B3320);
            for (int y = 22; y < 28; y += 2) rect(g, 4, y, 8, 1, 0x526169);
        } finally { g.dispose(); }
        return image;
    }

    /** Dark anodised trim, brushed along its length either way: a square tile with a light arris. */
    private static BufferedImage trimSprite() {
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int grain = ((x * 7 + y * 13) & 3) - 1;
            int c = x == 0 || y == 0 ? TRIM_LIGHT : TRIM;
            int r = (c >> 16 & 255) + 2 * grain, gr = (c >> 8 & 255) + 2 * grain, b = (c & 255) + 2 * grain;
            image.setRGB(x, y, r << 16 | gr << 8 | b);
        }
        return image;
    }

    /** A slotted rack upright: a lit arris, a shaded one, a slot every 2 model px; its end's plain steel beside it. */
    private static BufferedImage railSprite() {
        var image = new BufferedImage(16, 64, BufferedImage.TYPE_INT_RGB); var g = image.createGraphics();
        try {
            rect(g, 0, 0, 16, 64, 0x596369);
            rect(g, 0, 0, 1, 64, 0x8A959A); rect(g, 5, 0, 1, 64, 0x3A4347);
            for (int y = 2; y < 64; y += 8) { rect(g, 2, y, 2, 4, 0x1B2327); rect(g, 2, y + 4, 2, 1, 0x7B868B); }
        } finally { g.dispose(); }
        return image;
    }

    /** Selects the service assembly only on the lower-left panel, as viewed from the front. */
    private static String blockstate() {
        var parts = new ArrayList<String>();
        String[] facings = {"north", "east", "south", "west"};
        for (int i = 0; i < facings.length; i++) {
            String facing = facings[i];
            int rotation = 90 * i;
            parts.add(part(facing, false, false, "display_panel_origin", rotation));
            // These cases partition every other panel and never layer one cube over another.
            parts.add(part(facing, true, null, "display_panel", rotation));
            parts.add(part(facing, false, true, "display_panel", rotation));
        }
        return "{\n  \"multipart\": [\n" + String.join(",\n", parts) + "\n  ]\n}\n";
    }

    private static String part(String facing, boolean left, Boolean down, String model, int rotation) {
        String downCondition = down == null ? "" : ", \"down\": \"" + down + "\"";
        return """
                    {
                      "when": { "facing": "%s", "left": "%s"%s },
                      "apply": { "model": "icheme:block/%s", "y": %d }
                    }""".formatted(facing, left, downCondition, model, rotation).indent(4).stripTrailing();
    }

    public static void main(String[] args) throws Exception {
        var assets = Path.of(args[0]);
        var texture = assets.resolve("textures/block");
        var steel = ImageIO.read(texture.resolve("pump_casting.png").toFile());
        ImageIO.write(glass(), "png", texture.resolve("display_panel_glass.png").toFile());
        ImageIO.write(rear(steel), "png", texture.resolve("display_panel_rear.png").toFile());
        ImageIO.write(trimSprite(), "png", texture.resolve("display_panel_trim.png").toFile());
        var models = assets.resolve("models/block");
        Files.writeString(models.resolve("display_panel.json"), model("icheme:block/pump_casting"));
        Files.writeString(models.resolve("display_panel_origin.json"), model("icheme:block/display_panel_rear"));
        Files.writeString(assets.resolve("models/item/display_panel.json"), """
                {
                  "parent": "icheme:block/display_panel_origin"
                }
                """);
        Files.writeString(assets.resolve("blockstates/display_panel.json"), blockstate());
    }
}

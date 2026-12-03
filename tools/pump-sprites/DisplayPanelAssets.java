import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * The display panel's look (batch 2026-12-01-control-system, the display wall of brief 20): one module of a control-room
 * video wall, in the workstation finish of {@code ControlAssets}. Facing north: the glass at z 12, the steel cabinet behind
 * it, and on its back two mounting rails that run on from panel to panel, a service hatch, louvres, an ID plate and a
 * cable gland. A slim trim frames each edge with no neighbour panel, 1 px proud of the glass, so it covers the edge of
 * the wall's picture (drawn half a pixel in front of the glass); the wall's lower right corner carries a status lamp.
 * References: control-room and exhibition video walls (rear-projection cubes with hairline seams in a slim frame; LCD
 * arrays on rack uprights); the cue list is in the tool's README.
 *
 * <p>Writes six sprites (each a multiple of 16 px a side, so the block atlas keeps its mip levels), the base model, the four trim models, the corner lamp, the item model, and the corner lamp's
 * entries of the blockstate (the block's own entries stay as they are).
 */
public final class DisplayPanelAssets {
    private static final int GASKET = 0x354249, EDGE = 0xA5AEAF, HIGHLIGHT = 0xEFF1EE, SHADOW = 0x7E898D, AMBER = 0xC3AD69;
    private static final int GLASS = 0x0A1216, SEAM = 0x04080A, SHEEN = 0x0F1B21, TRIM = 0x2B3237, TRIM_LIGHT = 0x4C575D;
    /** The screen's plane and the cabinet's back, model px (the block's {@code DEPTH} is 4). */
    private static final double SCREEN = 12, BODY = 15.5, BACK = 16;
    /** A trim's width and how far it stands before the glass. */
    private static final double TRIM_WIDTH = .5, PROUD = 1;

    private DisplayPanelAssets() {}

    static Map<String, String> textures() {
        var paths = new LinkedHashMap<String, String>();
        paths.put("particle", "icheme:block/pump_casting");
        paths.put("case", "icheme:block/pump_casting");
        paths.put("metal", "icheme:block/equipment_steelwork");
        paths.put("glass", "icheme:block/display_panel_glass");
        paths.put("rear", "icheme:block/display_panel_rear");
        paths.put("hatch", "icheme:block/display_panel_hatch");
        paths.put("trim", "icheme:block/display_panel_trim");
        paths.put("lamp", "icheme:block/display_panel_lamp");
        paths.put("rail", "icheme:block/display_panel_rail");
        return paths;
    }

    /** A box whose faces take the texture at its own size (no stretching), {@code skip} faces left out. */
    private static ConstructorAssets.Box box(String name, double x, double y, double z, double X, double Y, double Z, String texture, String... skip) {
        var box = ConstructorAssets.box(name, x, y, z, X, Y, Z, texture);
        box.faces().put("north", new ConstructorAssets.Face(texture, new double[]{0, 0, X - x, Y - y}));
        box.faces().put("south", new ConstructorAssets.Face(texture, new double[]{0, 0, X - x, Y - y}));
        box.faces().put("east", new ConstructorAssets.Face(texture, new double[]{0, 0, Z - z, Y - y}));
        box.faces().put("west", new ConstructorAssets.Face(texture, new double[]{0, 0, Z - z, Y - y}));
        box.faces().put("up", new ConstructorAssets.Face(texture, new double[]{0, 0, X - x, Z - z}));
        box.faces().put("down", new ConstructorAssets.Face(texture, new double[]{0, 0, X - x, Z - z}));
        for (var face : skip) box.faces().remove(face);
        return box;
    }

    static List<ConstructorAssets.Box> base() {
        var boxes = new ArrayList<ConstructorAssets.Box>();
        var body = box("cabinet, glass to the north", 0, 0, SCREEN, 16, 16, BODY, "trim");
        body.faces().put("north", new ConstructorAssets.Face("glass"));
        body.faces().put("south", new ConstructorAssets.Face("rear"));
        boxes.add(body);
        // Hat-section rails: at the same x on every panel, so they run on up a wall's back as its rack uprights.
        boxes.add(rail("mounting rail, the viewer's right from behind", 3));
        boxes.add(rail("mounting rail, the viewer's left from behind", 11.5));
        var hatch = box("service hatch", 5.5, 4, BODY, 10.5, 12, BODY + .3, "case", "north");
        // The hatch's 20 by 32 texels stand in a 32 by 32 sprite (every sprite a multiple of 16, for the atlas's mip levels).
        hatch.faces().put("south", new ConstructorAssets.Face("hatch", new double[]{0, 0, 10, 16}));
        boxes.add(hatch);
        return boxes;
    }

    /** A rack upright 1.5 px wide: its 6 by 64 texels stand in a 16 by 64 sprite. */
    private static ConstructorAssets.Box rail(String name, double x) {
        var rail = box(name, x, 0, BODY, x + 1.5, 16, BACK, "rail", "north");
        rail.faces().put("south", new ConstructorAssets.Face("rail", new double[]{0, 0, 6, 16}));
        for (var side : List.of("east", "west")) rail.faces().put(side, new ConstructorAssets.Face("rail", new double[]{0, 0, 2, 16}));
        for (var end : List.of("up", "down")) rail.faces().put(end, new ConstructorAssets.Face("rail", new double[]{8, 0, 14, 2}));
        return rail;
    }

    /** The trim of edge {@code edge} (the viewer's left, right, up or down of a screen facing north). */
    static List<ConstructorAssets.Box> trim(String edge) {
        double front = SCREEN - PROUD;
        return List.of(switch (edge) {
            case "left" -> box("trim, the viewer's left edge", 16 - TRIM_WIDTH, 0, front, 16, 16, SCREEN, "trim", "south");
            case "right" -> box("trim, the viewer's right edge", 0, 0, front, TRIM_WIDTH, 16, SCREEN, "trim", "south");
            case "up" -> box("trim, the viewer's up edge", 0, 16 - TRIM_WIDTH, front, 16, 16, SCREEN, "trim", "south");
            case "down" -> box("trim, the viewer's down edge", 0, 0, front, 16, TRIM_WIDTH, SCREEN, "trim", "south");
            default -> throw new IllegalArgumentException(edge);
        });
    }

    /** The status lamp on the lower trim at the wall's lower right corner. */
    static List<ConstructorAssets.Box> lamp() {
        var lamp = box("status lamp", 1.2, .1, SCREEN - PROUD - .08, 1.8, .4, SCREEN - PROUD, "trim", "south");
        lamp.faces().put("north", new ConstructorAssets.Face("lamp", new double[]{0, 0, 8, 4}));
        return List.of(lamp);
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
            // Cable gland and a fan grille, the viewer's right from behind.
            g.setColor(new Color(GASKET)); g.fillOval(54, 37, 8, 8);
            g.setColor(new Color(EDGE)); g.drawOval(54, 37, 7, 7);
            g.setColor(new Color(0x1B2327)); g.fillOval(56, 39, 4, 4);
            rect(g, 54, 12, 8, 14, GASKET);
            for (int y = 14; y < 25; y += 3) rect(g, 55, y, 6, 1, 0x9AA9AB);
        } finally { g.dispose(); }
        return image;
    }

    /** The service hatch, 5 by 8 model px: a framed cover, two quarter-turn latches, a recessed pull and a warning mark. */
    private static BufferedImage hatch(BufferedImage steel) {
        var image = painted(steel, 32, 32); var g = image.createGraphics();
        try {
            frame(g, 0, 0, 20, 32, HIGHLIGHT, SHADOW); frame(g, 2, 2, 16, 28, EDGE, GASKET);
            for (int y : new int[]{5, 24}) { rect(g, 14, y, 3, 3, GASKET); rect(g, 15, y, 1, 3, 0xD1D8D5); }
            rect(g, 6, 13, 8, 5, GASKET); rect(g, 7, 14, 6, 1, 0x1B2327); rect(g, 7, 16, 6, 1, 0x9AA9AB);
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

    /** The lamp's 8 by 4 texels in the corner of a 16 by 16 sprite. */
    private static BufferedImage lampSprite() {
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB); var g = image.createGraphics();
        try { rect(g, 0, 0, 16, 16, 0x1C3A2A); rect(g, 1, 1, 6, 2, 0x58E38A); rect(g, 2, 1, 3, 1, 0xC8FFDC); } finally { g.dispose(); }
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

    /** Adds the corner lamp's four entries to the blockstate where they are not there yet; the block's own entries stay. */
    private static String withLamp(String blockstate) {
        if (blockstate.contains("display_panel_lamp")) return blockstate;
        var entries = new StringBuilder();
        String[] facings = {"north", "east", "south", "west"};
        for (int i = 0; i < 4; i++)
            entries.append(",\n    {\n      \"when\": {\n        \"facing\": \"").append(facings[i])
                    .append("\",\n        \"right\": \"false\",\n        \"down\": \"false\"\n      },\n      \"apply\": {\n        \"model\": \"icheme:block/display_panel_lamp\",\n        \"y\": ")
                    .append(90 * i).append("\n      }\n    }");
        int end = blockstate.lastIndexOf(']');
        int last = blockstate.lastIndexOf('}', end);
        // The file's own line ends (a CRLF working copy stays CRLF).
        String added = blockstate.contains("\r\n") ? entries.toString().replace("\n", "\r\n") : entries.toString();
        return blockstate.substring(0, last + 1) + added + blockstate.substring(last + 1);
    }

    public static void main(String[] args) throws Exception {
        var assets = Path.of(args[0]);
        var texture = assets.resolve("textures/block");
        var steel = ImageIO.read(texture.resolve("pump_casting.png").toFile());
        var images = new LinkedHashMap<String, BufferedImage>();
        images.put("display_panel_glass", glass());
        images.put("display_panel_rear", rear(steel));
        images.put("display_panel_hatch", hatch(steel));
        images.put("display_panel_trim", trimSprite());
        images.put("display_panel_lamp", lampSprite());
        images.put("display_panel_rail", railSprite());
        for (var entry : images.entrySet()) ImageIO.write(entry.getValue(), "png", texture.resolve(entry.getKey() + ".png").toFile());
        var models = assets.resolve("models/block");
        Files.writeString(models.resolve("display_panel.json"), ConstructorAssets.model(textures(), base()));
        for (var edge : List.of("left", "right", "up", "down"))
            Files.writeString(models.resolve("display_panel_bezel_" + edge + ".json"), ConstructorAssets.model(textures(), trim(edge)));
        Files.writeString(models.resolve("display_panel_lamp.json"), ConstructorAssets.model(textures(), lamp()));
        // The item: one panel alone, framed on every edge, with its lamp.
        var item = new ArrayList<>(base());
        for (var edge : List.of("left", "right", "up", "down")) item.addAll(trim(edge));
        item.addAll(lamp());
        Files.writeString(models.resolve("display_panel_item.json"), ConstructorAssets.model(textures(), item));
        Files.writeString(assets.resolve("models/item/display_panel.json"), "{\n  \"parent\": \"icheme:block/display_panel_item\"\n}\n");
        var blockstate = assets.resolve("blockstates/display_panel.json");
        Files.writeString(blockstate, withLamp(Files.readString(blockstate)));
    }
}

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * The catalyst shop's bench (batch 2026-12-11-catalyst-trickle-bed): a screw extruder with its feed hopper and a muffle furnace on
 * the constructor's steel cabinet, and the catalyst item's sprite. It shares the constructor's steelwork and vanilla-model
 * writer. North is the front.
 */
public final class CatalystShopAssets {
    private CatalystShopAssets() {}

    /** The collision envelope, facing north: {@code CatalystShopBlock.SHAPES} repeats these by hand. */
    static final double[][] COLLISION = {
            {.75, 0, .75, 15.25, 2, 15.25}, {1, 2, 2.5, 15.1, 7, 15.1}, {1, 7, 0, 15, 8.015, 15},
            {7.5, 8, 4.6, 14.6, 16, 14.5}, {1.5, 8, 3.5, 6.5, 15, 14.5}, {1.6, 8, .8, 6.4, 8.9, 3.3}, {9, 8, 1.3, 14.2, 8.9, 2.9}
    };

    private static ConstructorAssets.Box faced(ConstructorAssets.Box box, String direction, String texture) {
        box.faces().put(direction, new ConstructorAssets.Face(texture));
        return box;
    }

    static List<ConstructorAssets.Box> boxes() {
        var boxes = new ArrayList<ConstructorAssets.Box>();
        // The bench: the constructor's and the simulator's steel cabinet under a stainless worktop.
        boxes.add(ConstructorAssets.box("steel cabinet plinth", .75, 0, .75, 15.25, 2, 15.25, "dark"));
        boxes.add(ConstructorAssets.box("bench cabinet", 1, 2, 3, 15, 7, 15, "cabinet"));
        boxes.add(ConstructorAssets.box("pressed worktop", 1, 7, 0, 15, 8, 15, "dark"));
        boxes.add(ConstructorAssets.box("stainless worktop skin", 1.12, 7.88, .12, 14.88, 8.015, 14.88, "frame"));
        boxes.add(ConstructorAssets.box("store door gasket", 8, 2.4, 2.82, 14.5, 6.6, 3.02, "black"));
        boxes.add(ConstructorAssets.box("store door", 8.2, 2.6, 2.7, 14.3, 6.4, 2.85, "cabinet"));
        boxes.add(ConstructorAssets.box("quarter-turn door latch", 8.6, 4.05, 2.55, 8.9, 4.8, 2.74, "dark"));
        for (double y : new double[]{3.1, 5.5}) boxes.add(ConstructorAssets.box("store door hinge", 13.95, y, 2.56, 14.35, y + .55, 3.02, "frame"));
        boxes.add(faced(ConstructorAssets.box("control panel", 1.6, 2.5, 2.6, 7.4, 6.5, 3.02, "dark"), "north", "panel"));
        for (int row = 0; row < 4; row++) {
            double y = 3.3 + .5 * row;
            boxes.add(ConstructorAssets.box("rear cooling louvre", 3, y, 14.99, 13, y + .16, 15.06, "black"));
        }

        // The muffle furnace: a sheet body with a rounded crown, a door plate with a peephole on a dark ring, a lever with a ball
        // knob, a dial on the crown, an extraction stub at the rear and louvres in the flank.
        boxes.add(faced(ConstructorAssets.box("furnace body", 7.5, 8.015, 6, 14.5, 14, 14.5, "sheet"), "east", "vents"));
        boxes.add(ConstructorAssets.box("furnace crown", 8.5, 14, 6, 13.5, 14.6, 14.5, "sheet"));
        boxes.add(ConstructorAssets.box("furnace mouth ring", 8.1, 8.6, 5.75, 13.9, 13.6, 6, "dark"));
        boxes.add(faced(ConstructorAssets.box("furnace door", 9, 9.4, 5.3, 13, 12.8, 5.75, "frame"), "north", "door"));
        boxes.add(ConstructorAssets.box("door lever", 12.9, 10.9, 4.95, 14.1, 11.3, 5.35, "frame"));
        boxes.add(ConstructorAssets.box("lever ball knob", 13.9, 10.7, 4.6, 14.6, 11.5, 5.1, "black"));
        boxes.add(faced(ConstructorAssets.box("temperature dial", 10, 14.6, 9.6, 12, 16, 10.3, "dark"), "north", "dial"));
        boxes.add(ConstructorAssets.box("extraction hood", 9.3, 14.6, 11.3, 12.7, 15.3, 14.2, "hood"));
        boxes.add(ConstructorAssets.box("extraction duct collar", 10.1, 15.3, 12, 11.9, 16, 13.6, "frame"));

        // The screw extruder: a drive housing, a barrel with a clamp ring, a die head, a square hopper in three steps holding
        // the support's powder, and a tray of extrudates under the die.
        boxes.add(ConstructorAssets.box("extruder drive housing", 1.5, 8.015, 9.5, 6.5, 13, 14.5, "sheet"));
        boxes.add(ConstructorAssets.box("extruder barrel", 3, 9.6, 4.2, 5, 11.6, 9.5, "frame"));
        boxes.add(ConstructorAssets.box("barrel clamp ring", 2.8, 9.4, 6.5, 5.2, 11.8, 6.9, "dark"));
        boxes.add(faced(ConstructorAssets.box("die head", 2.6, 9.2, 3.5, 5.4, 12, 4.2, "dark"), "north", "die"));
        boxes.add(ConstructorAssets.box("hopper throat", 3.2, 11.6, 7.3, 4.8, 12.4, 9.1, "frame"));
        boxes.add(ConstructorAssets.box("hopper waist", 2.7, 12.4, 6.8, 5.3, 13.6, 9.4, "frame"));
        boxes.add(faced(ConstructorAssets.box("hopper mouth", 2.2, 13.6, 6.3, 5.8, 15, 9.5, "frame"), "up", "powder"));
        boxes.add(faced(ConstructorAssets.box("extrudate tray", 1.6, 8.015, .8, 6.4, 8.5, 3.3, "frame"), "up", "pellets"));
        boxes.add(ConstructorAssets.box("extrudate heap", 2.7, 8.5, 1.4, 5.3, 8.85, 2.7, "heap"));

        // On the worktop before the furnace: two crucibles and the tongs.
        boxes.add(ConstructorAssets.box("crucible", 9, 8.015, 1.5, 10, 8.9, 2.5, "black"));
        boxes.add(ConstructorAssets.box("small crucible", 10.6, 8.015, 2.1, 11.4, 8.7, 2.9, "black"));
        boxes.add(ConstructorAssets.box("tongs", 12, 8.015, 1.3, 14.2, 8.13, 1.55, "frame"));
        return List.copyOf(boxes);
    }

    static Map<String, String> texturePaths() {
        var paths = new LinkedHashMap<String, String>();
        paths.put("particle", "icheme:block/pump_casting");
        paths.put("cabinet", "icheme:block/pump_casting");
        paths.put("frame", "icheme:block/equipment_flange");
        paths.put("dark", "icheme:block/equipment_steelwork");
        paths.put("black", "icheme:block/equipment_opening");
        paths.put("vents", "icheme:block/simulator_vents");
        for (var name : sprites().keySet()) paths.put(name, "icheme:block/catalyst_shop_" + name);
        return paths;
    }

    private static int hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0x7fffffff;
    }

    static Map<String, BufferedImage> sprites() {
        var out = new LinkedHashMap<String, BufferedImage>();

        // Painted sheet steel: a light grey body with a lit top edge, a shaded foot and four corner screws.
        var sheet = ConstructorAssets.surface(32, 32, 0xB4B9B5);
        var g = sheet.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 32, 1, 0xD3D7D3); ConstructorAssets.rect(g, 0, 31, 32, 1, 0x7F8784);
        ConstructorAssets.rect(g, 0, 1, 1, 30, 0xC3C8C4); ConstructorAssets.rect(g, 31, 1, 1, 30, 0x929A97);
        for (int x : new int[]{3, 27}) for (int y : new int[]{3, 27}) {
            ConstructorAssets.rect(g, x, y, 2, 2, 0x8C9491); ConstructorAssets.rect(g, x, y, 2, 1, 0x5D6664);
        }
        g.dispose(); out.put("sheet", sheet);

        // The door plate: a rim, a raised plug, four bolts and the peephole glowing at the centre.
        var door = ConstructorAssets.surface(32, 32, 0x9BA19D); g = door.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 32, 2, 0xC4C9C5); ConstructorAssets.rect(g, 0, 30, 32, 2, 0x5F6866);
        ConstructorAssets.rect(g, 0, 2, 2, 28, 0xAEB4B0); ConstructorAssets.rect(g, 30, 2, 2, 28, 0x737C79);
        ConstructorAssets.rect(g, 5, 5, 22, 22, 0x858C89); ConstructorAssets.rect(g, 6, 6, 20, 20, 0xA7ADA9);
        ConstructorAssets.rect(g, 6, 6, 20, 1, 0xC6CBC7); ConstructorAssets.rect(g, 6, 25, 20, 1, 0x6E7774);
        for (int x : new int[]{2, 28}) for (int y : new int[]{2, 28}) ConstructorAssets.rect(g, x, y, 2, 2, 0x4E5856);
        ConstructorAssets.rect(g, 13, 13, 6, 6, 0x3A4442); ConstructorAssets.rect(g, 14, 14, 4, 4, 0xE8772A);
        ConstructorAssets.rect(g, 15, 14, 2, 4, 0xFFB14A); ConstructorAssets.rect(g, 15, 15, 2, 2, 0xFFE08A);
        g.dispose(); out.put("door", door);

        // The dial: a black bezel, a white face with its scale arc and a red needle.
        var dial = ConstructorAssets.surface(32, 24, 0x2A3336); g = dial.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 32, 1, 0x5A6669); ConstructorAssets.rect(g, 0, 23, 32, 1, 0x161D1F);
        g.setColor(new Color(0xE9EAE2)); g.fillOval(6, 2, 20, 20);
        g.setColor(new Color(0x2A3336)); g.drawArc(9, 5, 14, 14, 20, 140);
        for (int tick = 0; tick < 5; tick++) {
            double a = Math.toRadians(160 - 35 * tick);
            g.drawLine((int) Math.round(16 + 7 * Math.cos(a)), (int) Math.round(12 - 7 * Math.sin(a)),
                    (int) Math.round(16 + 9 * Math.cos(a)), (int) Math.round(12 - 9 * Math.sin(a)));
        }
        g.setColor(new Color(0xC6402F)); g.drawLine(16, 14, 21, 7);
        ConstructorAssets.rect(g, 15, 13, 2, 2, 0x2A3336);
        g.dispose(); out.put("dial", dial);

        // The extraction stub: cream enamel, lit from the left, with a seam band at its foot.
        var hood = ConstructorAssets.surface(16, 16, 0xD8CEA6); g = hood.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 3, 16, 0xE8E0BD); ConstructorAssets.rect(g, 13, 0, 3, 16, 0xB5AB86);
        ConstructorAssets.rect(g, 0, 13, 16, 1, 0x9C9371); ConstructorAssets.rect(g, 0, 14, 16, 2, 0xC4BA94);
        g.dispose(); out.put("hood", hood);

        // The die: a steel plate with four bolts and seven trilobe holes round the centre.
        var die = ConstructorAssets.surface(32, 32, 0x54625F); g = die.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 32, 1, 0x8A9694); ConstructorAssets.rect(g, 0, 31, 32, 1, 0x2F3A38);
        g.setColor(new Color(0x8F9B98)); g.fillOval(4, 4, 24, 24);
        g.setColor(new Color(0xAEB8B5)); g.drawArc(4, 4, 24, 24, 45, 180);
        for (int x : new int[]{1, 29}) for (int y : new int[]{1, 29}) ConstructorAssets.rect(g, x, y, 2, 2, 0x242D2C);
        int[][] holes = {{15, 15}, {15, 8}, {21, 11}, {21, 19}, {15, 22}, {9, 19}, {9, 11}};
        for (var hole : holes) {
            ConstructorAssets.rect(g, hole[0], hole[1], 2, 2, 0x1B2322); ConstructorAssets.rect(g, hole[0] + 1, hole[1] - 1, 1, 1, 0x1B2322);
            ConstructorAssets.rect(g, hole[0] - 1, hole[1] + 1, 1, 1, 0x1B2322);
        }
        g.dispose(); out.put("die", die);

        // The hopper's mouth from above: the wall's lip, its shaded inside and a heap of white alumina powder.
        var powder = ConstructorAssets.surface(16, 16, 0x8C9895); g = powder.createGraphics();
        ConstructorAssets.rect(g, 1, 1, 14, 14, 0x4D5957); ConstructorAssets.rect(g, 2, 2, 12, 12, 0xD9D6CA);
        ConstructorAssets.rect(g, 3, 3, 10, 10, 0xE6E3D8); ConstructorAssets.rect(g, 5, 4, 6, 7, 0xF1EFE6);
        ConstructorAssets.rect(g, 6, 5, 3, 3, 0xFAF9F2); ConstructorAssets.rect(g, 2, 13, 12, 1, 0xBDB9AC);
        g.dispose(); out.put("powder", powder);

        // The tray from above: a stainless rim round a bed of short extrudates, the pale green of an oxide nickel-molybdenum
        // catalyst; and the heap's own sprite, the same bed without the rim.
        for (var name : new String[]{"pellets", "heap"}) {
            boolean tray = name.equals("pellets");
            var bed = ConstructorAssets.surface(tray ? 32 : 16, 16, 0x8DB5A1); g = bed.createGraphics();
            for (int y = 0; y < 16; y += 2) for (int x = 0; x < bed.getWidth(); x += 2) {
                int h = hash(x / 2, y / 2 + (tray ? 0 : 40));
                if (h % 5 == 0) ConstructorAssets.rect(g, x, y, 1, 1, 0x4F6F60);
                else if (h % 5 == 1) ConstructorAssets.rect(g, x, y, (h >> 4) % 2 == 0 ? 3 : 1, (h >> 4) % 2 == 0 ? 1 : 3, 0xC6E2D2);
                else if (h % 5 == 2) ConstructorAssets.rect(g, x + 1, y + 1, 1, 1, 0x6E937F);
            }
            if (tray) {
                ConstructorAssets.rect(g, 0, 0, 32, 2, 0xAEB9B8); ConstructorAssets.rect(g, 0, 14, 32, 2, 0x6D7A79);
                ConstructorAssets.rect(g, 0, 2, 2, 12, 0x98A5A4); ConstructorAssets.rect(g, 30, 2, 2, 12, 0x7C8988);
                ConstructorAssets.rect(g, 2, 2, 28, 1, 0x47594F);
            }
            g.dispose(); out.put(name, bed);
        }

        // The control panel: a pressure gauge, two red displays, the yellow isolator with its red handle and four push buttons.
        var panel = ConstructorAssets.surface(48, 32, 0x33464A); g = panel.createGraphics();
        ConstructorAssets.rect(g, 0, 0, 48, 1, 0x899A9D); ConstructorAssets.rect(g, 0, 31, 48, 1, 0x1E2D31);
        ConstructorAssets.rect(g, 0, 1, 1, 30, 0x5E7175); ConstructorAssets.rect(g, 47, 1, 1, 30, 0x24353A);
        g.setColor(new Color(0xB9C3C3)); g.fillOval(3, 3, 12, 12);
        g.setColor(new Color(0xF0F1EA)); g.fillOval(4, 4, 10, 10);
        g.setColor(new Color(0x1F2A2D)); g.drawLine(9, 9, 12, 6);
        for (int x : new int[]{18, 33}) {
            ConstructorAssets.rect(g, x, 4, 12, 7, 0x0D1416); ConstructorAssets.rect(g, x + 1, 5, 10, 5, 0x2A0B08);
            for (int digit = 0; digit < 3; digit++) {
                ConstructorAssets.rect(g, x + 2 + 3 * digit, 6, 2, 3, 0xE8492F);
            }
        }
        ConstructorAssets.rect(g, 19, 15, 9, 10, 0xE2BC3A); ConstructorAssets.rect(g, 19, 15, 9, 1, 0xF3D873);
        ConstructorAssets.rect(g, 22, 17, 3, 6, 0xC6362B); ConstructorAssets.rect(g, 22, 17, 3, 1, 0xE8685D);
        int[] buttons = {0x3C8ED0, 0xD0413A, 0x4FAF5A, 0xE0A63A};
        for (int i = 0; i < 4; i++) {
            int x = i < 2 ? 4 + 6 * i : 33 + 6 * (i - 2);
            ConstructorAssets.rect(g, x - 1, 18, 5, 5, 0x1E2D31); ConstructorAssets.rect(g, x, 19, 3, 3, buttons[i]);
        }
        ConstructorAssets.rect(g, 4, 27, 12, 2, 0xC9B36E); ConstructorAssets.rect(g, 33, 27, 11, 1, 0x94A3A3);
        g.dispose(); out.put("panel", panel);
        return out;
    }

    /** The catalyst item: a heap of extrudates, transparent round it. */
    static BufferedImage item() {
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        // Each pellet: x, y, length, 0 lying or 1 standing, shade.
        int[][] pellets = {
                {1, 12, 5, 0, 1}, {7, 12, 5, 0, 0}, {12, 11, 3, 1, 1},
                {3, 9, 5, 0, 0}, {9, 9, 4, 0, 1}, {1, 8, 3, 1, 0},
                {5, 6, 5, 0, 1}, {11, 6, 3, 1, 0}, {7, 3, 3, 1, 1}, {3, 5, 2, 1, 1}
        };
        int outline = 0xFF3F5A4F;
        for (var p : pellets) {
            int w = p[3] == 0 ? p[2] : 2, h = p[3] == 0 ? 2 : p[2];
            int body = p[4] == 0 ? 0xFF86AE9A : 0xFF9CC2AE, light = p[4] == 0 ? 0xFFB5D6C4 : 0xFFCDE6D8;
            for (int y = -1; y <= h; y++) for (int x = -1; x <= w; x++) {
                int px = p[0] + x, py = p[1] + y;
                if (px < 0 || py < 0 || px > 15 || py > 15) continue;
                boolean inside = x >= 0 && y >= 0 && x < w && y < h, corner = (x == -1 || x == w) && (y == -1 || y == h);
                if (inside) image.setRGB(px, py, (p[3] == 0 ? y == 0 : x == 0) ? light : body);
                else if (!corner && image.getRGB(px, py) >>> 24 == 0) image.setRGB(px, py, outline);
            }
        }
        return image;
    }

    /** Every box inside the collision envelope and the block: its corners, edge middles and centre. */
    static int covered() {
        int samples = 0;
        for (var box : boxes()) {
            var a = box.from(); var b = box.to();
            for (int k = 0; k < 3; k++) if (!(0 <= a[k] && a[k] < b[k] && b[k] <= 16)) throw new IllegalStateException(box.name() + " leaves the block");
            for (int i = 0; i < 27; i++) {
                double[] p = new double[3];
                for (int k = 0, n = i; k < 3; k++, n /= 3) p[k] = n % 3 == 0 ? a[k] : n % 3 == 1 ? (a[k] + b[k]) / 2 : b[k];
                boolean inside = false;
                for (var c : COLLISION) inside |= c[0] - 1e-8 <= p[0] && p[0] <= c[3] + 1e-8 && c[1] - 1e-8 <= p[1] && p[1] <= c[4] + 1e-8 && c[2] - 1e-8 <= p[2] && p[2] <= c[5] + 1e-8;
                if (!inside) throw new IllegalStateException(box.name() + " leaves the collision envelope at " + java.util.Arrays.toString(p));
                samples++;
            }
        }
        return samples;
    }

    public static void main(String[] args) throws Exception {
        System.out.println(boxes().size() + " boxes, " + covered() + " collision samples covered");
        var assets = Path.of(args[0]);
        for (var entry : sprites().entrySet()) ImageIO.write(entry.getValue(), "png",
                assets.resolve("textures/block/catalyst_shop_" + entry.getKey() + ".png").toFile());
        ImageIO.write(item(), "png", assets.resolve("textures/item/catalyst.png").toFile());
        Files.writeString(assets.resolve("models/block/catalyst_shop.json"), ConstructorAssets.model(texturePaths(), boxes()));
        Files.writeString(assets.resolve("models/item/catalyst.json"),
                "{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {\n    \"layer0\": \"icheme:item/catalyst\"\n  }\n}\n");
        System.out.println("Wrote the catalyst shop's model, " + sprites().size() + " sprites and the catalyst item's sprite");
    }
}

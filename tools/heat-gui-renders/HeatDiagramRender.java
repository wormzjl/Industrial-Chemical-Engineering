import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.client.gui.common.AssemblyDiagram;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.HeatDiagram;
import com.wormzjl.icheme.client.gui.common.HeatFlowsheet;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.HeldDraws;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.assembly.ExchangerBlueprint;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Software renders of the heat units' Control tab to PNG (batch 2026-10-28-gui-toolkit): the page as {@code FluidDeviceScreen}
 * lays it out at 464 by 254 GUI px (the 480 by 270 GUI of GUI scale 2 at 960 by 540, or the automatic scale at 1920 by
 * 1080), drawn by the code the screen draws with — {@code HeatFlowsheet}, {@code HeatControlColumn} in layout C, the kit's
 * {@code Column}, {@code ScrollView} and {@code PanelSkin} — on a Java2D canvas, in the game's own bitmap font (read from
 * the Minecraft resources jar), with illustrative readings and English texts. Each page in the light and the dark panel.
 * Run from the worktree root after {@code ./gradlew compileJava}:
 * {@code java -Djava.awt.headless=true -cp build/classes/java/main tools/heat-gui-renders/HeatDiagramRender.java src/main/resources/assets/icheme/lang/en_us.json tmp/heat-gui-renders build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar}
 */
public final class HeatDiagramRender {
    static final int SCALE = 2, WIDTH = Integer.getInteger("panelWidth", 464), HEIGHT = Integer.getInteger("panelHeight", 254);
    static Map<String, String> lang;
    static GameFont font;

    private record Case(String file, String unit, String side, boolean paired, ExchangerBlueprint.Design design, HeatUnit.Mode mode, boolean powerOn,
                        String actuator, Double effort, FluidView.Lines lines, boolean edit) {
    }

    public static void main(String[] args) throws Exception {
        lang = lang(Path.of(args[0]));
        var out = Path.of(args[1]);
        Files.createDirectories(out);
        var jar = Path.of(args.length > 2 ? args[2] : "build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        font = Files.exists(jar) ? GameFont.load(jar) : null;
        if (font == null) System.out.println("No Minecraft resources jar at " + jar + ": a sans font stands in, so widths differ from the game's");
        var B = ExchangerBlueprint.Lines.BYPASS;
        var R = ExchangerBlueprint.Lines.RATIO;
        var N = ExchangerBlueprint.Lines.NONE;
        var F = ExchangerBlueprint.Lines.FEED;
        var cases = List.of(
                new Case("exchanger-plain", "EXCHANGER", "TUBE", true, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OFF, true, "bypass", 0.25, null, true),
                new Case("exchanger-tube-bypass", "EXCHANGER", "TUBE", true, new ExchangerBlueprint.Design(B, N), HeatUnit.Mode.OUTLET_TEMPERATURE, true, "bypass", 0.3, lines("CHECKED", 1), true),
                new Case("exchanger-shell-bypass", "EXCHANGER", "SHELL", true, new ExchangerBlueprint.Design(N, B), HeatUnit.Mode.OUTLET_TEMPERATURE, true, "bypass_valve", 0.43, lines("COMPLETE", 0), true),
                new Case("exchanger-both-bypass", "EXCHANGER", "SHELL", true, new ExchangerBlueprint.Design(B, B), HeatUnit.Mode.OUTLET_TEMPERATURE, true, "bypass", 0.1, lines("UNMETERED", 1), true),
                new Case("exchanger-ratio", "EXCHANGER", "TUBE", true, new ExchangerBlueprint.Design(R, R), HeatUnit.Mode.RATIO, true, "feed_valve", null, lines("COMPLETE", 0), true),
                new Case("exchanger-bypass-ratio", "EXCHANGER", "SHELL", true, new ExchangerBlueprint.Design(R, B), HeatUnit.Mode.OUTLET_TEMPERATURE, true, "bypass", 0.2, lines("NOT_VALIDATED", 0), true),
                new Case("exchanger-feed", "EXCHANGER", "TUBE", true, new ExchangerBlueprint.Design(F, N), HeatUnit.Mode.OFF, true, "column_valve", null, lines("COMPLETE", 0), true),
                new Case("exchanger-feed-both", "EXCHANGER", "SHELL", true, new ExchangerBlueprint.Design(F, F), HeatUnit.Mode.OFF, true, "column", null, lines("CHECKED", 0), false),
                new Case("air-cooler", "AIR_COOLER", "PROCESS", false, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OFF, true, "fans", 1.0, null, true),
                new Case("air-cooler-reader", "AIR_COOLER", "PROCESS", false, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OUTLET_TEMPERATURE, true, "fans", 0.6, null, false),
                new Case("fired-heater", "FIRED_HEATER", "RADIANT", true, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OFF, true, "burners", 0.7, null, true),
                new Case("kettle", "KETTLE", "TUBE", true, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OUTLET_TEMPERATURE, true, "bypass", 0.2, null, true),
                // A kettle's tubes in the column's mode (batch 2026-11-10-column-failure-modes, stage 4a): a reboiler's utility.
                new Case("kettle-column", "KETTLE", "TUBE", true, new ExchangerBlueprint.Design(F, N), HeatUnit.Mode.OFF, true, "column", null, lines("CHECKED", 1), true),
                new Case("kettle-pool", "KETTLE", "SHELL", true, ExchangerBlueprint.Design.NONE, HeatUnit.Mode.OFF, true, "none", null, null, true));
        // The Control tab is gone (batch 2026-11-28-old-gui-removal): a side's controls render on its Overview
        // (ProcessEquipmentOverviewRender, ExchangerOverviewPrototypes); the drawings stay.
        // Each unit's drawing alone at the design grid's own size (as on a 790 px screen it is about two thirds of this).
        var drawings = new ArrayList<BufferedImage>();
        var names = new ArrayList<String>();
        for (var c : cases)
            if (List.of("exchanger-both-bypass", "exchanger-feed-both", "air-cooler", "fired-heater", "kettle").contains(c.file())) {
                drawings.add(drawing(c));
                names.add(c.file());
            }
        grid(out.resolve("drawings.png"), names, drawings);
    }

    /** {@code c}'s flowsheet alone on the HMI screen's glass, at one GUI pixel per design unit. */
    private static BufferedImage drawing(Case c) {
        int pad = 6, w = HeatDiagram.WIDTH + 2 * pad, h = HeatDiagram.HEIGHT + 2 * pad;
        var image = new BufferedImage(w * SCALE, h * SCALE, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(SCALE, SCALE);
        var canvas = new Java2dCanvas(g);
        canvas.fill(0, 0, w, h, PanelSkin.LIGHT.screen().glass());
        var unit = com.wormzjl.icheme.science.equipment.HeatSides.Unit.valueOf(c.unit());
        var side = com.wormzjl.icheme.science.equipment.HeatSides.Side.valueOf(c.side());
        var sheet = HeatFlowsheet.forDevice(unit, side, c.design());
        sheet.fit(pad, pad, HeatDiagram.WIDTH, HeatDiagram.HEIGHT);
        sheet.draw(canvas, data());
        canvas.count(c.file() + " drawing");
        g.dispose();
        return image;
    }

    /** The illustrative readings, the English texts, and line parts cycling teal, yellow and red to show the legend's colours. */
    static HeatFlowsheet.Data data() {
        String[] cycle = {"OK", "WRONG_ORDER", "MISSING"};
        var states = new HashMap<String, String>();
        return new HeatFlowsheet.Data() {
            @Override
            public String value(HeatDiagram.Value v) {
                return HeatDiagramRender.value(v);
            }

            @Override
            public String state(String slot) {
                return states.computeIfAbsent(slot, s -> cycle[states.size() % 3]);
            }

            @Override
            public String text(AssemblyDiagram.Text text) {
                return tr(HeatDiagram.KEY + text.key(), text.args().toArray());
            }
        };
    }

    private static FluidView.Lines lines(String status, int missing) {
        return new FluidView.Lines(status, missing, List.of());
    }

    static Map<String, String> lang(Path file) throws Exception {
        var map = new HashMap<String, String>();
        var m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(Files.readString(file, StandardCharsets.UTF_8));
        while (m.find()) map.put(m.group(1), unescape(m.group(2)));
        return map;
    }

    /** A JSON string's escapes: {@code \\uXXXX}, {@code \\n}, {@code \\"}, {@code \\\\}, {@code \\/}. */
    private static String unescape(String s) {
        var out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != '\\' || i + 1 >= s.length()) {
                out.append(ch);
                continue;
            }
            char next = s.charAt(++i);
            switch (next) {
                case 'u' -> {
                    out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                default -> out.append(next);
            }
        }
        return out.toString();
    }

    static String tr(String key, Object... args) {
        String line = lang.get(key);
        return line == null ? "?" + key : args.length == 0 ? line : String.format(Locale.ROOT, line, args);
    }

    /** Illustrative readings: a stream's temperature (°C) and flow (kg/s). */
    private static String value(HeatDiagram.Value v) {
        var t = new HashMap<>(Map.of("port:SHELL_INLET", 20.0, "port:SHELL_OUTLET", 37.5, "part:shell_outlet_tee", 30.0, "part:shell_inlet_tee", 20.0, "port:TUBE_INLET", 90.0,
                "port:TUBE_OUTLET", 72.6, "port:PROCESS_INLET", 85.0, "port:PROCESS_OUTLET", 80.0, "port:CONVECTION_INLET", 50.0, "air", 25.0));
        t.put("port:CONVECTION_OUTLET",80.0);
        t.put("port:RADIANT_INLET",80.0);
        t.put("port:RADIANT_OUTLET",200.0);
        var f = Map.of("port:SHELL_INLET", 9.8, "part:shell_bypass_valve", 7.4, "port:TUBE_INLET", 5.9, "part:tube_bypass_valve", 1.2, "port:PROCESS_INLET", 13.5,
                "port:CONVECTION_INLET", 4.0, "port:RADIANT_INLET", 4.0, "port:FEED", 2.1, "port:VAPOUR_OUTLET", 1.2, "port:LIQUID_OUTLET", 0.9);
        for (var s : v.sources()) {
            switch (v.show()) {
                case DUTY -> {
                    return s.equals("coil:RADIANT") ? "1000.0 kW" : s.equals("coil:CONVECTION") ? "240.0 kW" : "433.0 kW";
                }
                case TEMPERATURE -> {
                    if (t.containsKey(s)) return String.format(Locale.ROOT, s.equals("air") ? "Air at %.1f °C" : "%.1f °C", t.get(s));
                }
                case FLOW -> {
                    if (f.containsKey(s)) return String.format(Locale.ROOT, "%.1f kg/s", f.get(s));
                }
                case BOTH -> {
                    if (t.containsKey(s) || f.containsKey(s)) return String.format(Locale.ROOT, "%.1f °C · %.1f kg/s", t.getOrDefault(s, 150.0), f.getOrDefault(s, 0.0));
                }
            }
        }
        return v.show() == HeatDiagram.Show.TEMPERATURE ? "150.0 °C" : "";
    }

    /**
     * The game's bitmap font as {@code assets/minecraft/font/include/default.json} and {@code space.json} define it: each
     * character's pixels from its sheet, its advance the glyph's inked width plus one (a space 4), its top at the line's
     * top plus 7 less its ascent. A character no sheet holds (the game's unifont) is drawn and measured in a sans font.
     */
    static final class GameFont {
        private record Glyph(BufferedImage sheet, int x0, int y0, int width, int height, float scale, int ascent, int advance) {
        }

        private final Map<Integer, Glyph> glyphs = new HashMap<>();
        private final Font fallback = new Font(Font.SANS_SERIF, Font.PLAIN, 9);

        static GameFont load(Path jar) throws IOException {
            var font = new GameFont();
            try (var zip = new ZipFile(jar.toFile())) {
                String json = new String(zip.getInputStream(zip.getEntry("assets/minecraft/font/include/default.json")).readAllBytes(), StandardCharsets.UTF_8);
                for (String block : json.split("\"type\"\\s*:\\s*\"bitmap\"")) {
                    String file = group(block, "\"file\"\\s*:\\s*\"([^\"]+)\"");
                    if (file == null) continue;
                    int ascent = Integer.parseInt(group(block, "\"ascent\"\\s*:\\s*(-?\\d+)"));
                    String height = group(block, "\"height\"\\s*:\\s*(\\d+)");
                    var rows = new ArrayList<int[]>();
                    Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(block.substring(block.indexOf('[', block.indexOf("\"chars\"")), block.indexOf(']', block.indexOf("\"chars\""))));
                    while (m.find()) rows.add(unescape(m.group(1)).codePoints().toArray());
                    var sheet = ImageIO.read(zip.getInputStream(zip.getEntry("assets/minecraft/textures/" + file.substring(file.indexOf(':') + 1))));
                    int cw = sheet.getWidth() / rows.getFirst().length, ch = sheet.getHeight() / rows.size();
                    float scale = (height == null ? 8f : Integer.parseInt(height)) / ch;
                    for (int r = 0; r < rows.size(); r++)
                        for (int col = 0; col < rows.get(r).length; col++) {
                            int cp = rows.get(r)[col];
                            if (cp == 0 || cp == ' ' || font.glyphs.containsKey(cp)) continue;
                            int inked = inked(sheet, col * cw, r * ch, cw, ch);
                            font.glyphs.put(cp, new Glyph(sheet, col * cw, r * ch, inked, ch, scale, ascent, (int) (0.5f + inked * scale) + 1));
                        }
                }
            }
            return font;
        }

        private static String group(String text, String regex) {
            var m = Pattern.compile(regex).matcher(text);
            return m.find() ? m.group(1) : null;
        }

        /** The glyph's width to its rightmost inked column, as the game measures it. */
        private static int inked(BufferedImage sheet, int x0, int y0, int w, int h) {
            for (int i = w - 1; i >= 0; i--)
                for (int k = 0; k < h; k++) if ((sheet.getRGB(x0 + i, y0 + k) >>> 24) != 0) return i + 1;
            return 0;
        }

        int width(Graphics2D g, String text) {
            int w = 0;
            for (int cp : text.codePoints().toArray()) w += advance(g, cp);
            return w;
        }

        private int advance(Graphics2D g, int cp) {
            if (cp == ' ') return 4;
            if (cp == 0x200c) return 0;
            var glyph = glyphs.get(cp);
            if (glyph != null) return glyph.advance();
            return (int) Math.ceil(g.getFontMetrics(fallback).getStringBounds(new String(Character.toChars(cp)), g).getWidth()) + 1;
        }

        void draw(Graphics2D g, String text, float x, float y, float s, Color colour) {
            g.setColor(colour);
            float at = x;
            for (int cp : text.codePoints().toArray()) {
                var glyph = glyphs.get(cp);
                if (glyph != null) {
                    float px = glyph.scale() * s, top = y + (7 - glyph.ascent()) * s;
                    for (int i = 0; i < glyph.width(); i++)
                        for (int k = 0; k < glyph.height(); k++)
                            if ((glyph.sheet().getRGB(glyph.x0() + i, glyph.y0() + k) >>> 24) != 0) g.fill(new Rectangle2D.Float(at + i * px, top + k * px, px, px));
                } else if (cp != ' ' && cp != 0x200c) {
                    var saved = g.getTransform();
                    g.translate(at, y);
                    g.scale(s, s);
                    g.setFont(fallback);
                    g.drawString(new String(Character.toChars(cp)), 0, 7);
                    g.setTransform(saved);
                }
                at += advance(g, cp) * s;
            }
        }
    }

    /** A Java2D canvas in GUI pixels, drawn at {@link #SCALE}, in the game font (or a 9 px sans font standing in). */
    static final class Java2dCanvas implements Canvas {
        private final Graphics2D g;
        private final Font sans = new Font(Font.SANS_SERIF, Font.PLAIN, 9);
        private final FontMetrics metrics;
        private final Measure measure;

        /** The graphics under this canvas: the simulator sheets paint their vector symbols on it. */
        Graphics2D graphics() {
            return g;
        }

        private static final Map<String, BufferedImage> ATLASES = new HashMap<>(), TINTED = new HashMap<>();

        /** The PNG the game's texture names, from the sources, white masks in alpha. */
        private static BufferedImage atlas(String texture) {
            return ATLASES.computeIfAbsent(texture, t -> {
                try {
                    var at = t.split(":");
                    return ImageIO.read(Path.of("src/main/resources/assets", at[0], at[1]).toFile());
                } catch (IOException missing) {
                    throw new java.io.UncheckedIOException(missing);
                }
            });
        }

        /** The sprite's cell, tinted as the game's {@code setColor} does. */
        private static BufferedImage tinted(Sprite s, int argb) {
            return TINTED.computeIfAbsent(s + " " + argb, k -> {
                var out = new BufferedImage(s.w(), s.h(), BufferedImage.TYPE_INT_ARGB);
                var atlas = atlas(s.texture());
                int a = argb >>> 24;
                // An item's texture (the tutorial's equipment pages, P5) is a picture, not a mask: drawn white, it keeps its colours.
                // The guide's photographs (batch 2026-11-18-tutorial-photos) too.
                boolean picture = (s.texture().contains(":textures/item/") || s.texture().contains(":textures/tutorial/")) && argb == 0xFFFFFFFF;
                for (int y = 0; y < s.h(); y++)
                    for (int x = 0; x < s.w(); x++) {
                        if (picture) {
                            out.setRGB(x, y, atlas.getRGB(s.u() + x, s.v() + y));
                            continue;
                        }
                        int mask = atlas.getRGB(s.u() + x, s.v() + y) >>> 24;
                        out.setRGB(x, y, (mask * a / 255) << 24 | argb & 0xFFFFFF);
                    }
                return out;
            });
        }

        @Override
        public void sprite(Sprite s, float x0, float y0, float x1, float y1, int argb) {
            sprites++;
            int before = held.draws();
            held.sprite(x0, y0, x1, y1, () -> blit(s, x0, y0, x1, y1, argb));
            site("sprite", before);
        }

        private void blit(Sprite s, float x0, float y0, float x1, float y1, int argb) {
            var hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            var at = java.awt.geom.AffineTransform.getTranslateInstance(x0, y0);
            at.scale((x1 - x0) / s.w(), (y1 - y0) / s.h());
            g.drawImage(tinted(s, argb), at, null);
            if (hint != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
        }

        Java2dCanvas(Graphics2D g) {
            this.g = g;
            g.setFont(sans);
            metrics = g.getFontMetrics(sans);
            measure = font != null ? text -> font.width(g, text) : text -> (int) Math.ceil(metrics.getStringBounds(text, g).getWidth());
        }

        @Override
        public Measure measure() {
            return measure;
        }

        /** {@code -Dcount}: print each page's draw calls as the game makes them; {@code -Dcount=sites} also by the drawing site that made each. */
        static final boolean COUNT = System.getProperty("count") != null && !"false".equals(System.getProperty("count")), SITES = "sites".equals(System.getProperty("count"));
        /** The page's draw calls by kind and site: the first caller outside the canvas. */
        private final Map<String, int[]> sites = new HashMap<>();

        /** Books the draw calls made since {@code before} to the site that called. */
        private void site(String kind, int before) {
            if (!SITES || held.draws() == before) return;
            String at = StackWalker.getInstance().walk(s -> s.map(f -> f.getClassName().replaceFirst(".*[.]", "") + "." + f.getMethodName())
                    .filter(n -> !n.startsWith("HeatDiagramRender$Java2dCanvas") && !n.startsWith("Canvas.")).findFirst().orElse("?"));
            sites.computeIfAbsent(kind + " " + at, k -> new int[1])[0] += held.draws() - before;
        }

        /**
         * What a batch holds back and the draw calls the game makes for what this canvas drew, as {@code GuiCanvas} does
         * ({@link HeldDraws}): the texts and sprites are drawn in the order the game draws them, so a render shows its result.
         */
        private final HeldDraws held = new HeldDraws();
        private int fills, texts, sprites;

        /** This canvas's draw calls so far, with what made them. */
        String draws() {
            return String.format("%5d draws: %d fill runs, %d text runs, %d sprites (%d fills, %d texts)", held.draws(), held.fillDraws(), held.textDraws(), held.spriteDraws(), fills, texts);
        }

        /** Prints this canvas's draw calls for page {@code name} when {@code -Dcount} is set. */
        void count(String name) {
            if (COUNT) System.out.printf("DRAWS %-60s %s%n", name, draws());
            if (SITES) sites.entrySet().stream().sorted((a, b) -> b.getValue()[0] - a.getValue()[0]).forEach(e -> System.out.printf("SITE  %-60s %5d %s%n", name, e.getValue()[0], e.getKey()));
            sites.clear();
        }

        @Override
        public void batch(Runnable body) {
            held.begin(() -> {
            });
            try {
                body.run();
            } finally {
                int before = held.draws();
                held.end();
                site("end", before);
            }
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills++;
            int before = held.draws();
            held.fill(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
            site("fill", before);
            if (x1 <= x0 || y1 <= y0) return;
            g.setColor(new Color(argb, true));
            g.fillRect(x0, y0, x1 - x0, y1 - y0);
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            text(text, x, y, 1, argb);
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            texts++;
            int before = held.draws();
            held.text(x, y, x + measure.width(text) * scale, y + measure.height() * scale, () -> draw(text, x, y, scale, argb));
            site("text", before);
        }

        private void draw(String text, float x, float y, float scale, int argb) {
            if (font != null) {
                font.draw(g, text, x, y, scale, new Color(argb, true));
                return;
            }
            var saved = g.getTransform();
            g.translate(x, y);
            g.scale(scale, scale);
            g.setColor(new Color(argb, true));
            g.drawString(text, 0, 7);
            g.setTransform(saved);
        }

        @Override
        public void clip(Rect area) {
            int before = held.draws();
            held.clip();
            site("clip", before);
            // As GuiGraphics' scissor stack: a clip inside a clip is their intersection, and its end restores the outer one.
            var r = new java.awt.Rectangle(area.x(), area.y(), area.w(), area.h());
            if (!clips.isEmpty()) r = r.intersection(clips.peek());
            clips.push(r);
            g.setClip(r);
        }

        @Override
        public void unclip() {
            int before = held.draws();
            held.clip();
            site("clip", before);
            if (!clips.isEmpty()) clips.pop();
            g.setClip(clips.isEmpty() ? null : clips.peek());
        }

        private final java.util.ArrayDeque<java.awt.Rectangle> clips = new java.util.ArrayDeque<>();
    }

    /** Pages side by side, each under its title. */
    static void grid(Path file, List<String> titles, List<BufferedImage> pages) throws Exception {
        int w = pages.getFirst().getWidth(), h = pages.getFirst().getHeight(), label = 40, rows = (pages.size() + 1) / 2;
        var sheet = new BufferedImage(2 * w, rows * (h + label), BufferedImage.TYPE_INT_RGB);
        var g = sheet.createGraphics();
        g.setColor(new Color(0x101418));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.setColor(new Color(0xEAF1F5));
        for (int i = 0; i < pages.size(); i++) {
            int x = (i % 2) * w, y = (i / 2) * (h + label);
            g.drawString(titles.get(i), x + 14, y + 29);
            g.drawImage(pages.get(i), x, y + label, null);
        }
        g.dispose();
        ImageIO.write(sheet, "png", file.toFile());
    }
}

package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.BoilerColumn;
import com.wormzjl.icheme.client.gui.common.BoilerFigure;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The boiler figure's gates (batch 2026-12-09-boiler-revision, D5), in the kit's gate style: at every glass the Overview's
 * layout gives it, nothing drawn outside the glass, no text cut or overlapping another, every port reachable by its hit and
 * its hover, the readouts giving way from the last.
 */
class BoilerFigureTest {
    private static final Measure FONT = Measure.fixed(6);
    private static final java.util.Map<String, String> ENGLISH = english();
    private static final Set<String> MISSING = new java.util.TreeSet<>();
    private static final HeatControlColumn.Texts TEXTS = texts("gui.icheme.fluid."), NAMES = texts("gui.icheme.");

    private static java.util.Map<String, String> english() {
        try (var reader = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("src/main/resources/assets/icheme/lang/en_us.json"))) {
            var out = new java.util.HashMap<String, String>();
            for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().entrySet())
                out.put(entry.getKey(), entry.getValue().getAsString());
            return out;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The English lines as the game fills them; a key with no line is recorded and fails the test. */
    private static HeatControlColumn.Texts texts(String prefix) {
        return (key, args) -> {
            String line = ENGLISH.get(prefix + key);
            if (line == null) {
                MISSING.add(prefix + key);
                return key;
            }
            return args.length == 0 ? line : String.format(Locale.ROOT, line, args);
        };
    }
    private static final BoilerColumn.Units UNITS = new BoilerColumn.Units() {
        public String pressure(double pascals) { return String.format(Locale.ROOT, "%.6f", pascals / 1e5); }
        public String pressureSymbol() { return "bar"; }
        public String temperature(double kelvin) { return String.format(Locale.ROOT, "%.1f", kelvin - 273.15); }
        public String temperatureSymbol() { return "°C"; }
        public String number(double value) { return String.format(Locale.ROOT, "%.1f", value); }
        public String flow(double kgPerSecond) { return String.format(Locale.ROOT, "%.1f", 3600 * kgPerSecond); }
        public String flowSymbol() { return "kg/h"; }
    };

    private static List<EquipmentShape> shapes() {
        var out = new ArrayList<EquipmentShape>();
        var boiler = UnitDesign.of(Kind.SHELL_BOILER);
        for (var heater : BoilerHeater.values())
            for (double d : new double[]{1.2, 2.4, 3.8})
                out.add(EquipmentShape.unit(Kind.SHELL_BOILER, d, boiler.defaultLength(d), Heading.NORTH, 0).withBoilerHeater(heater));
        var kettle = UnitDesign.of(Kind.KETTLE);
        for (double db : new double[]{.75, 2.0}) {
            int length = kettle.defaultLength(db, EquipmentShape.Service.STEAM_GENERATOR);
            out.add(EquipmentShape.unit(Kind.KETTLE, db, length, Heading.NORTH, kettle.defaultSupport(db, length))
                    .withService(EquipmentShape.Service.STEAM_GENERATOR));
        }
        return out;
    }

    /** A drum at its level and rated steam, its nozzles' samples by cell and face as the game publishes them. */
    static FluidView view(EquipmentShape shape) {
        var g = shape.fluidGeometry();
        double water = BoilerLaws.level(g), levelSet = g.heightAt(water);
        String heater = shape.kind() == Kind.SHELL_BOILER ? shape.boilerHeater().name() : "PROCESS";
        var supply = switch (heater) {
            case "SOLID" -> new FluidView.BoilerSupply("minecraft:coal", 24, 24 * 24e6, 12e6, null, null, null, .35);
            case "FUEL" -> new FluidView.BoilerSupply("", 0, 0, 0, .08, null, .6);
            case "ELECTRIC" -> new FluidView.BoilerSupply("", 0, 0, 0, null, 1.8e9);
            default -> null;
        };
        var page = new FluidView.Boiler(heater, 1_000_000, 1_020_000, 1_122_000, 3000e-6, true, g.height(), levelSet,
                1_017_000.0, 453.4, levelSet, 1.389, 1.442, .053, supply == null ? null : 3.26e6, 2980e-6, 12e-6, null,
                4.2, .07, 1e-5, List.of(), null, null, supply, .42);
        var nozzles = new ArrayList<FluidView.VesselNozzle>();
        var all = shape.nozzles();
        for (var port : ShapeRasterizer.ports(shape)) {
            var role = all.get(port.nozzle()).role();
            if (role == Role.TUBE_INLET || role == Role.TUBE_OUTLET) continue;
            boolean in = role == Role.FEEDWATER || role == Role.FEED || role == Role.FUEL;
            double[][] moles = {new double[1], new double[1], new double[1]};
            var sample = new FluidView.Port(role.name(), 400.0, 1e6, 1, moles, new double[3], null, null);
            String face = port.dy() < 0 ? "DOWN" : port.dy() > 0 ? "UP" : port.dz() < 0 ? "NORTH" : port.dz() > 0 ? "SOUTH" : port.dx() < 0 ? "WEST" : "EAST";
            var cell = port.cell();
            nozzles.add(new FluidView.VesselNozzle(new PhysicalFluidTopology.Position("minecraft:overworld", cell.x(), cell.y(), cell.z()),
                    PhysicalFluidTopology.Direction.valueOf(face), true, true, in ? sample : null, in ? null : sample));
        }
        var tank = new FluidView.Tank(g.height(), false, 0, 0, g.capacity(), 1e6, 1e6, g, null, List.copyOf(nozzles), null);
        return new FluidView(1, 0, 0, 0, "RUNNING", null, 0, List.of()).withTank(tank).withBoiler(page);
    }

    /** The figure's glass at a window: the Overview's figure pane inside its well's rim. */
    private static Rect glass(int width, int height) {
        var pane = VesselOverview.boiler(width, height).figure();
        return new Rect(pane.x() + 2, pane.y() + 2, pane.w() - 4, pane.h() - 4);
    }

    private record Drawn(List<Rect> fills, List<String> texts, List<Rect> boxes) {}

    private static Drawn draw(BoilerFigure.Layout layout) {
        var fills = new ArrayList<Rect>();
        var texts = new ArrayList<String>();
        var boxes = new ArrayList<Rect>();
        BoilerFigure.draw(new Canvas() {
            @Override public Measure measure() { return FONT; }
            @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
                if (x1 > x0 && y1 > y0) fills.add(new Rect(x0, y0, x1 - x0, y1 - y0));
            }
            @Override public void text(String text, int x, int y, int argb) {
                texts.add(text);
                boxes.add(new Rect(x, y, FONT.width(text), FONT.height()));
            }
            @Override public void text(String text, float x, float y, float scale, int argb) { throw new AssertionError(text); }
            @Override public void clip(Rect area) {}
            @Override public void unclip() {}
        }, layout, null);
        return new Drawn(fills, texts, boxes);
    }

    /** Whether {@code line} is whole words of {@code text} in order (a wrapped line), or a word list of it. */
    private static boolean whole(String line, String text) {
        var words = List.of(text.split(" "));
        var parts = List.of(line.split(" "));
        return java.util.Collections.indexOfSubList(words, parts) >= 0;
    }

    @Test
    void nothingIsCutOrDrawnOutsideTheGlassAtAnyWindow() {
        int[] heights = {224, 254, 360, 524};
        for (var shape : shapes()) {
            var data = new BoilerOverviewData(shape, 0, 0, 0);
            for (var view : new FluidView[]{null, view(shape)}) {
                var input = data.view(view, 1_150_000, UNITS, TEXTS, NAMES).figure();
                var allowed = new ArrayList<String>();
                for (var port : input.ports()) allowed.add(port.caption());
                for (var instrument : input.instruments()) allowed.add(instrument.tag());
                if (input.relief() != null) allowed.add(input.relief().tag());
                allowed.add(input.texts().steam());
                allowed.add(input.texts().water());
                assertTrue(input.readouts().size() <= 2, "two readouts at most");
                assertTrue(input.instruments().stream().noneMatch(i -> i.tag().startsWith("TT")), "no temperature probe");
                String joined = String.join(BoilerFigure.JOIN, input.readouts().stream().map(BoilerFigure.Readout::text).toList());
                for (int width = 304; width <= 790; width += 7) {
                    for (int height : heights) {
                        var area = glass(width, height);
                        var layout = BoilerFigure.layout(area, input, FONT);
                        var drawn = draw(layout);
                        String where = shape.kind() + " " + shape.diameter() + " " + (view == null ? "waiting" : "running") + " at " + width + "x" + height;
                        for (var fill : drawn.fills()) assertTrue(fill.inside(area), where + ": a fill outside the glass " + fill);
                        for (int i = 0; i < drawn.texts().size(); i++) {
                            String text = drawn.texts().get(i);
                            var box = drawn.boxes().get(i);
                            assertTrue(box.inside(area), where + ": " + text + " outside the glass");
                            boolean known = allowed.contains(text) || text.equals(joined) || input.readouts().stream().anyMatch(r -> whole(text, r.text()));
                            assertTrue(known, where + ": a cut text " + text);
                            for (int j = 0; j < i; j++)
                                assertFalse(box.overlaps(drawn.boxes().get(j)), where + ": " + text + " over " + drawn.texts().get(j));
                        }
                        // The readouts give way from the last: a shown readout's every line, and every earlier readout shown.
                        boolean gap = false;
                        var lines = new ArrayList<String>();
                        for (var t : drawn.texts()) if (!allowed.contains(t)) lines.addAll(List.of(t.split(BoilerFigure.JOIN)));
                        for (var readout : input.readouts()) {
                            boolean shown = lines.stream().anyMatch(t -> whole(t, readout.text()));
                            if (shown) assertFalse(gap, where + ": " + readout.text() + " shown after one left out, of " + input.readouts() + " drawn " + drawn.texts());
                            else gap = true;
                        }
                    }
                }
            }
        }
    }

    @Test
    void everyPortIsReachableByItsHitAndItsHover() {
        for (var shape : shapes()) {
            var data = new BoilerOverviewData(shape, 0, 0, 0);
            var input = data.view(view(shape), 1_150_000, UNITS, TEXTS, NAMES).figure();
            for (var area : List.of(glass(464, 254), glass(720, 900))) {
                var layout = BoilerFigure.layout(area, input, FONT);
                assertTrue(layout.drawn());
                var keys = new HashSet<String>();
                var tips = new HashSet<List<String>>();
                for (int x = area.x(); x < area.right(); x++)
                    for (int y = area.y(); y < area.bottom(); y++) {
                        var hit = layout.hit(x, y);
                        var tip = layout.tip(x, y);
                        if (!tip.isEmpty()) tips.add(tip);
                        if (hit == null) continue;
                        keys.add(hit);
                        var port = input.ports().stream().filter(p -> p.key().equals(hit)).findFirst().orElseThrow();
                        assertEquals(port.tooltip(), tip, "a port's hit and its hover agree");
                    }
                Set<String> expected = new HashSet<>();
                for (var port : input.ports()) expected.add(port.key());
                assertEquals(expected, keys, shape.kind() + " " + shape.boilerHeater() + " " + shape.diameter());
                for (var instrument : input.instruments()) assertTrue(tips.contains(instrument.tooltip()), instrument.tag());
                if (input.relief() != null) assertTrue(tips.contains(input.relief().tooltip()), "the safety valve's hover");
                for (var tip : input.pieceTips().values()) assertTrue(tips.contains(tip), "a piece's hover " + tip);
                assertTrue(tips.contains(input.texts().waterTip()), "the water's hover");
                // At the page every caption is on the glass: the kettle's Feed water beside Blowdown in its lane.
                if (area.w() < 200) for (var port : input.ports()) if (!port.caption().isBlank())
                    assertTrue(layout.labels().stream().anyMatch(l -> port.key().equals(l.key())), shape.kind() + " " + shape.diameter() + ": " + port.caption());
                assertNull(layout.hit(area.x() - 1, area.y()));
                assertTrue(layout.tip(area.right(), area.bottom()).isEmpty());
            }
        }
    }

    @Test
    void theOverviewNamesTheBoilersNozzlesAndCarriesTheDrumsSamples() {
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        var shape = EquipmentShape.unit(Kind.SHELL_BOILER, 2.4, design.defaultLength(2.4), Heading.NORTH, 0).withBoilerHeater(BoilerHeater.FUEL);
        var overview = new BoilerOverviewData(shape, 0, 0, 0).view(view(shape), 1_150_000, UNITS, TEXTS, NAMES);
        var captions = overview.figure().ports().stream().map(BoilerFigure.Port::caption).toList();
        assertEquals(List.of("Feed water", "Steam", "Blowdown", "Fuel"), captions);
        var fittings = overview.figure().ports().stream().map(BoilerFigure.Port::fitting).toList();
        assertEquals(List.of(BoilerFigure.Fitting.CONTROL_VALVE, BoilerFigure.Fitting.STOP_VALVE, BoilerFigure.Fitting.CONTROL_VALVE,
                BoilerFigure.Fitting.FUEL_TRAIN), fittings);
        assertEquals(List.of(BoilerFigure.Flow.IN, BoilerFigure.Flow.OUT, BoilerFigure.Flow.OUT, BoilerFigure.Flow.IN),
                overview.figure().ports().stream().map(BoilerFigure.Port::flow).toList());
        // The inventory first, then each nozzle's sample under its own key: the figure's keys select them.
        assertEquals(VesselOverviewData.INVENTORY, overview.sources().getFirst().key());
        for (var port : overview.figure().ports())
            assertTrue(overview.sources().stream().anyMatch(s -> s.nozzle().equals(port.key())), port.key());
        assertEquals("PT-1 10.17 bar", overview.figure().readouts().getFirst().text());
        assertEquals(2, overview.figure().readouts().size());
        // C's readings: the valve lifts (its tag red, its flow in its hover), the burner's buffer, the furnace lit while on.
        assertTrue(overview.figure().relief().relieving());
        assertTrue(overview.figure().relief().tooltip().stream().anyMatch(line -> line.startsWith("Relieving")));
        assertEquals(.6, overview.figure().buffer());
        assertEquals(Boolean.TRUE, overview.figure().firing());
        assertTrue(overview.figure().pieceTips().get(com.wormzjl.icheme.science.equipment.BoilerElevation.Kind.BURNER).contains("Burners: On"));
        var solid = shape.withBoilerHeater(BoilerHeater.SOLID);
        var pit = new BoilerOverviewData(solid, 0, 0, 0).view(view(solid), 1_150_000, UNITS, TEXTS, NAMES).figure();
        assertEquals(.35, pit.ashPit());
        assertEquals(24 / 192.0, pit.hopper(), 1e-12);
        // The fittings' detail only where the shell is drawn tall enough: the page-scale figure shows bow ties alone.
        var input = overview.figure();
        assertFalse(BoilerFigure.layout(glass(464, 254), input, FONT).detailed());
        assertTrue(BoilerFigure.layout(glass(720, 900), input, FONT).detailed());
        assertEquals("10.17", BoilerOverviewData.trim("10.170000"));
        assertEquals("180", BoilerOverviewData.trim("180.0"));
        assertEquals("1500", BoilerOverviewData.trim("1500"));
        // Waiting: no level drawn, one readout.
        var waiting = new BoilerOverviewData(shape, 0, 0, 0).view(null, 0, UNITS, TEXTS, NAMES).figure();
        assertNull(waiting.level());
        assertNull(waiting.relief());
        assertEquals(1, waiting.readouts().size());
        assertEquals(Set.of(), MISSING, "every text the overview names has its English line");
    }
}

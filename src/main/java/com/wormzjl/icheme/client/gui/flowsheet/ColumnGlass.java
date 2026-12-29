package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn.Connection;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn.Mark;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn.Metric;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn.Page;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnInspection;
import com.wormzjl.icheme.science.column.v3.V3ColumnTemplate;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import static com.wormzjl.icheme.client.gui.flowsheet.ColumnDoors.*;

/**
 * The column door's glass (batch 2026-11-02-process-simulator, split from {@link ColumnDoors}): the column drawing, the block's connection
 * points and the Results pages' sheets and plots. Minecraft-free.
 */
final class ColumnGlass {
    private ColumnGlass() {
    }

    // ---- The glass ----

    static Door.Glass drawing(SheetContext x, String id, ColumnDoor door, Door.View view) {
        return new Door.Glass() {
            private CalculatorColumn.Drawing placed(Rect box) {
                int n = door.stages();
                var draws = new ArrayList<Mark>();
                var pas = new ArrayList<Mark>();
                var steams = new ArrayList<Mark>();
                for (int i = 0; i < door.draws().size(); i++) draws.add(new Mark(i, door.draws().get(i).tray(), 0));
                for (int i = 0; i < door.pumparounds().size(); i++) pas.add(new Mark(i, door.pumparounds().get(i).drawTray(), door.pumparounds().get(i).returnTray()));
                for (int i = 0; i < door.steam().size(); i++) steams.add(new Mark(i, door.steam().get(i).stage(), 0));
                var display = display(x, id);
                var inspection = display == null ? null : display.inspection().orElse(null);
                double[] shares = null;
                if (inspection != null && inspection.nodes().size() == n + 2 && inspection.input().absorber() == door.absorber()) {
                    var trays = trays(inspection);
                    double min = trays.stream().mapToDouble(V3ColumnInspection.Node::temperatureKelvin).min().orElse(0), max = trays.stream().mapToDouble(V3ColumnInspection.Node::temperatureKelvin).max().orElse(1);
                    shares = new double[n + 2];
                    for (int i = 0; i < n + 2; i++) shares[i] = (inspection.nodes().get(i).temperatureKelvin() - min) / Math.max(1e-9, max - min);
                }
                var in = new CalculatorColumn.DrawingInput(n, door.feedStage(), draws, pas, steams, Math.clamp(view.tray, door.first(), door.last()), view.connection, view.index, shares, door.absorber());
                return CalculatorColumn.drawing(in, box, 0, x.m(), x.t(), node -> "");
            }

            @Override public void draw(Canvas c, Skin skin, Rect box) {
                c.clip(box);
                CalculatorColumn.draw(c, placed(box), x.t());
                c.unclip();
            }

            @Override public @Nullable String click(Rect box, double px, double py) {
                var hit = placed(box).at(px, py);
                return hit == null ? null : hit.action();
            }
        };
    }

    /** The nodes a player calls trays: an absorber's two ends are none. */
    private static List<V3ColumnInspection.Node> trays(V3ColumnInspection view) {
        return view.input().absorber() ? view.nodes().subList(1, view.input().stageCount() + 1) : view.nodes();
    }

    /** A connection point's place in the list: what goes in, the pairs, what comes out. */
    private static int rank(String port) {
        return port.equals("feed") || port.equals("solvent") ? 0 : port.startsWith("steam/") || port.equals("motive") ? 1 : port.startsWith("condenser") ? 2 : port.startsWith("reboiler") ? 3 : port.startsWith("pa/") ? 4 : port.equals("overhead") ? 5 : port.equals("distillate") ? 6
                : port.equals("water") ? 7 : port.startsWith("draw/") ? 8 : 9;
    }

    /** A connection point's name, with its tray where it has one. */
    private static String point(SheetContext x, ColumnDoor door, String port) {
        int tray = port.equals("feed") && !door.absorber() ? door.feedStage() : -1;
        for (var draw : door.draws()) if (port.equals("draw/" + draw.id())) tray = draw.tray();
        for (var steam : door.steam()) if (port.equals("steam/" + steam.id())) tray = steam.stage();
        String name = door.absorber() && port.equals("feed") ? x.text("port.gas") : StreamDoors.portName(x, port);
        return tray < 0 ? name : x.text("door.port_tray", name, tray + 1);
    }

    /**
     * The block's pumps and connection points (W8, D43): the pumps' duties as one table ({@link CalculatorColumn#pumpDuties}), then what
     * each connection point carries, read from the last run, as a grid that stacks where the glass is narrow ({@link CalculatorColumn.SheetBuilder#grid}).
     * Where the two are taller than the glass, they scroll in {@code view}'s own view (D44), the pumps first.
     */
    static Door.Glass connections(SheetContext x, Flowsheet.Unit unit, ColumnDoor door, List<CalculatorColumn.PumpDuty> pumps, Door.View view) {
        return new Door.Glass() {
            // D44: the content at its full height, through the view's own bar where it is taller than the glass.
            @Override public void draw(Canvas c, Skin skin, Rect box) {
                var content = equipment(x, unit, door, pumps, box, c.measure());
                var scroll = view.glass;
                scroll.layout(box, box.right() - ScrollView.BAR, content.height());
                var area = new Rect(box.x(), box.y(), content.width(), box.h());
                c.clip(box);
                CalculatorColumn.draw(c, content.duties(), area, scroll.offset());
                CalculatorColumn.draw(c, content.points(), area, scroll.offset() - content.below());
                c.unclip();
                scroll.drawBar(c, skin);
            }

            @Override public ScrollView scroll() {
                return view.glass;
            }
        };
    }

    /** The Equipment glass's content {@code width} wide: the pumps' duties, a blank line, then the connection points. */
    record Equipment(int width, CalculatorColumn.Sheet duties, CalculatorColumn.Sheet points) {
        int height() {
            return below() + points.height();
        }

        /** Where the connection points start: under the pumps, where there are any. */
        int below() {
            return duties.height() == 0 ? 0 : duties.height() + CalculatorColumn.PITCH;
        }
    }

    /** The content as the glass {@code box} shows it: its whole width where it fits the glass's height, else beside the bar. */
    static Equipment equipment(SheetContext x, Flowsheet.Unit unit, ColumnDoor door, List<CalculatorColumn.PumpDuty> pumps, Rect box, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        var whole = equipment(x, unit, door, pumps, box.w(), m);
        if (whole.height() <= box.h()) return whole;
        var stacked = equipment(x, unit, door, pumps, box.w() - ScrollView.BAR - 2, m);
        // A narrower grid can move a column to the next line, leaving more space for names and reducing wrapping.
        // If those rows fit, keep that arrangement and let the glass use the space where the bar would have gone.
        return stacked.height() > box.h() ? stacked : new Equipment(box.w(), stacked.duties(), stacked.points());
    }

    private static Equipment equipment(SheetContext x, Flowsheet.Unit unit, ColumnDoor door, List<CalculatorColumn.PumpDuty> pumps, int width, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        var u = x.units();
        var head = List.of(x.text("door.connection"), x.text("door.stream"), x.text("door.temperature"), x.text("door.heat"));
        var results = x.state().shown(unit.id());
        var rows = new ArrayList<List<String>>();
        var ports = new ArrayList<>(UnitTypes.model("column").ports(unit.params()));
        ports.sort(java.util.Comparator.comparingInt(port -> rank(port.id())));
        for (var port : ports) {
            var stream = port.direction() == Port.Direction.IN ? x.into(unit.id(), port.id()) : x.outOf(unit.id(), port.id());
            var props = x.props(stream);
            double heat = results == null ? Double.NaN : heat(results, unit, door, port.id());
            rows.add(List.of(point(x, door, port.id()), stream == null ? x.text("door.none") : stream.name(), props == null ? "" : u.t(props.temperature()) + " " + u.temperature().symbol(),
                    Double.isNaN(heat) ? "" : SheetUnits.megawatts(Math.abs(heat)) + " MW"));
        }
        return new Equipment(width, pumps.isEmpty() ? new CalculatorColumn.SheetBuilder(width, m).build() : CalculatorColumn.pumpDuties(pumps, width, m, x.t()), new CalculatorColumn.SheetBuilder(width, m).grid(head, rows, 2).build());
    }

    /** The heat of a pair, shown on its inlet: a part's reading, {@code T-101/pa 1}; air then water's, its trim's. */
    private static double heat(SheetResults results, Flowsheet.Unit unit, ColumnDoor door, String port) {
        // Air then water's pair is its trim's (C1): the water's share, not the whole condenser.
        if (port.equals("condenser_in")) return results.reading(unit.id(), door.condenser() == ColumnComponents.Condenser.AIR_THEN_WATER ? "condenser_water" : "condenser");
        if (port.equals("reboiler_in")) return results.reading(unit.id(), "reboiler");
        if (port.startsWith("pa/") && port.endsWith("/in")) return results.part(unit.id(), "pa " + port.split("/")[1], "duty");
        return Double.NaN;
    }

    /** A tray's drop, Pa. */
    private static double drop(V3ColumnInspection view, int tray) {
        return view.nodes().get(tray).pressurePascal() - view.nodes().get(tray - 1).pressurePascal();
    }

    /** The trays' whole drop, Pa. */
    static double totalDrop(V3ColumnInspection view) {
        int n = view.input().stageCount();
        return n < 2 ? 0 : view.nodes().get(n).pressurePascal() - view.nodes().get(1).pressurePascal();
    }

    /** A drop on the pressure key, with its unit (1c). */
    static String dropText(SheetContext x, double pascals) {
        return x.units().drop(pascals) + " " + x.units().pressure().symbol();
    }

    private static String fraction(double value) {
        return String.format(Locale.ROOT, "%.5g", value);
    }

    /** The Products view's flow, mass flow, temperature and pressure on the display keys: flows stay molar, on the time key. */
    static List<List<String>> streamPairs(SheetContext x, double moles, double kilograms, double kelvin, double pascals) {
        var u = x.units();
        return List.of(List.of(c(x, "field.flow"), u.moles(moles) + " " + u.molesUnit()), List.of(c(x, "reading.mass_flow"), SheetUnits.number(1, u.time().display(kilograms)) + " " + u.time().unit("kg")),
                List.of(c(x, "field.temperature"), u.t(kelvin) + " " + u.temperature().symbol()), List.of(c(x, "reading.pressure"), u.p(pascals) + " " + u.pressure().symbol()));
    }

    /** The Products view's table heads: its rates per the time key. */
    static List<String> productHeader(SheetContext x) {
        var u = x.units();
        return List.of(c(x, "component"), c(x, "mole_percent"), u.molesUnit(), c(x, "mass_percent"), u.time().unit("kg"));
    }

    /** The Tray view's readings on the display keys; {@code dropPascals} NaN where the stage has no tray (the condenser, the reboiler). */
    static List<List<String>> nodePairs(SheetContext x, V3ColumnInspection.Node node, double dropPascals) {
        return nodePairs(x, node, dropPascals, null);
    }

    /** The name of the one liquid on the trays {@code input} was solved with, an amine's solvent or another water, by what it is fed; null for oil beside water. */
    private static @Nullable String liquid(com.wormzjl.icheme.science.column.v3.V3ColumnInput input) {
        return input.chemistry() == null ? null : com.wormzjl.icheme.science.plant.column.WaterTrays.holdsAmine(input.componentBasis().componentIds(), input.feedComponentMolarFlowsMolPerSecond()) ? "solvent_phase" : "traffic.aqueous";
    }

    /** {@code liquid}: a tray that holds one solution of this name and one vapour, water among both, and no other phase; null for an oil's. */
    static List<List<String>> nodePairs(SheetContext x, V3ColumnInspection.Node node, double dropPascals, @Nullable String liquid) {
        var u = x.units();
        String p = " " + u.pressure().symbol(), flow = " " + u.molesUnit();
        var out = List.of(List.of(c(x, "field.temperature"), u.t(node.temperatureKelvin()) + " " + u.temperature().symbol()), List.of(c(x, "reading.pressure"), u.p(node.pressurePascal()) + p),
                List.of(c(x, "tray_dp"), Double.isNaN(dropPascals) ? "—" : u.drop(dropPascals) + p), List.of(c(x, liquid != null ? liquid : "hc_liquid"), u.moles(node.liquidMolPerSecond()) + flow),
                List.of(c(x, liquid != null ? "vapor_phase" : "hc_vapor"), u.moles(node.vaporMolPerSecond()) + flow), List.of(c(x, "water_vapor"), u.moles(node.waterVaporMolPerSecond()) + flow),
                List.of(c(x, "free_water"), u.moles(node.freeWaterMolPerSecond()) + flow));
        return liquid != null ? out.subList(0, 5) : out;
    }

    /**
     * The Results page's glass: the calculator's profiles, products, heat, tray and solver sheets. A sheet taller than the glass scrolls in
     * {@code view}'s own view (D44), beside its bar; a profile is a plot fitted to the glass and does not.
     */
    record ResultGlass(SheetContext x, String id, ColumnDoor door, Door.View view) implements Door.Glass {
        @Override public void draw(Canvas c, Skin skin, Rect box) {
            var display = display(x, id);
            var inspection = display == null ? null : display.inspection().orElse(null);
            var scroll = view.glass;
            int width = box.w();
            var sheet = sheet(display, inspection, width, c);
            if (sheet != null && sheet.height() > box.h()) sheet = sheet(display, inspection, width = box.w() - ScrollView.BAR - 2, c);
            scroll.layout(box, box.right() - ScrollView.BAR, sheet == null ? 0 : sheet.height());
            c.clip(box);
            if (sheet == null) profile(c, box, inspection);
            else CalculatorColumn.draw(c, sheet, new Rect(box.x(), box.y(), width, box.h()), scroll.offset());
            c.unclip();
            scroll.drawBar(c, skin);
        }

        @Override public ScrollView scroll() {
            return view.glass;
        }

        /** The view's sheet {@code width} wide, or null for a profile, which plots. */
        private CalculatorColumn.@Nullable Sheet sheet(@Nullable V3ColumnDisplayResult display, @Nullable V3ColumnInspection inspection, int width, Canvas c) {
            if (view.results == CalculatorColumn.View.PROFILES)
                return inspection == null ? new CalculatorColumn.SheetBuilder(width, c.measure()).note(c(x, "solve_profiles"), Palette.MUTED).build() : null;
            return (switch (view.results) {
                case PRODUCTS -> products(display, width, c);
                case HEAT -> heat(display, width, c);
                case TRAY -> tray(inspection, width, c);
                default -> solver(display, inspection, width, c);
            }).build();
        }

        private double value(V3ColumnInspection.Node node, int series) {
            return switch (view.metric) {
                case TEMPERATURE -> x.units().temperature().display(node.temperatureKelvin());
                case PRESSURE -> x.units().pressure().display(node.pressurePascal());
                case TRAFFIC -> switch (series) {
                    case 0 -> x.units().time().display(node.liquidMolPerSecond()) / 1000;
                    case 1 -> x.units().time().display(node.vaporMolPerSecond()) / 1000;
                    case 2 -> x.units().time().display(node.waterVaporMolPerSecond()) / 1000;
                    default -> x.units().time().display(node.freeWaterMolPerSecond()) / 1000;
                };
                case DROP -> throw new IllegalStateException("A drop is a bar, not a profile");
            };
        }

        private void profile(Canvas c, Rect box, V3ColumnInspection inspection) {
            var m = c.measure();
            // The plots number their first node 1: an absorber's top tray, a condenser.
            var trays = trays(inspection);
            boolean absorber = inspection.input().absorber();
            int nodes = trays.size();
            if (view.metric == Metric.DROP) {
                int head = CalculatorColumn.heading(c, box, x.text("door.column_dp", x.units().drop(totalDrop(inspection)), x.units().pressure().symbol()), List.of(), m);
                var values = new double[inspection.nodes().size()];
                for (int i = 2; i <= inspection.input().stageCount(); i++) values[i] = drop(inspection, i);
                CalculatorColumn.drops(c, CalculatorColumn.plot(box, head), values, pascals -> dropText(x, pascals), absorber ? 0 : 1);
                return;
            }
            boolean traffic = view.metric == Metric.TRAFFIC, aqueous = inspection.input().chemistry() != null;
            var legend = !traffic ? List.<CalculatorColumn.Legend>of() : aqueous ? List.of(new CalculatorColumn.Legend(c(x, liquid(inspection.input())), CalculatorColumn.TRAFFIC[0]), new CalculatorColumn.Legend(c(x, "vapor_phase"), CalculatorColumn.TRAFFIC[1])) : List.of(new CalculatorColumn.Legend(c(x, "traffic.organic"), CalculatorColumn.TRAFFIC[0]), new CalculatorColumn.Legend(c(x, "traffic.vapor"), CalculatorColumn.TRAFFIC[1]),
                    new CalculatorColumn.Legend(c(x, "traffic.water"), CalculatorColumn.TRAFFIC[2]), new CalculatorColumn.Legend(c(x, "traffic.aqueous"), CalculatorColumn.TRAFFIC[3]));
            String title = switch (view.metric) {
                case TEMPERATURE -> c(x, "temperature", x.units().temperature().symbol());
                case PRESSURE -> x.text("door.profile_pressure", x.units().pressure().symbol());
                default -> x.text("door.profile_traffic", x.units().molesUnit());
            };
            int head = CalculatorColumn.heading(c, box, title, legend, m);
            var plot = CalculatorColumn.plot(box, head);
            if (plot.h() < 12) return;
            int series = !traffic ? 1 : aqueous ? 2 : 4;
            var values = new double[series][nodes];
            for (int s = 0; s < series; s++) for (int i = 0; i < nodes; i++) values[s][i] = value(trays.get(i), s);
            if (!CalculatorColumn.profile(c, plot, values, traffic ? CalculatorColumn.TRAFFIC : new int[]{Palette.ACCENT}))
                CalculatorColumn.draw(c, new CalculatorColumn.SheetBuilder(box.w(), m).note(c(x, "absent_phase"), Palette.WARN).build(), new Rect(box.x(), box.y() + head, box.w(), box.h() - head), 0);
        }

        private String material(String id) {
            return x.fluids().names().apply(id);
        }

        private CalculatorColumn.SheetBuilder products(@Nullable V3ColumnDisplayResult display, int width, Canvas c) {
            var m = c.measure();
            var out = new CalculatorColumn.SheetBuilder(width, m);
            if (display == null || display.streams().isEmpty()) return out.note(c(x, "solve_products"), Palette.MUTED);
            var stream = display.streams().get(Math.clamp(view.stream, 0, display.streams().size() - 1));
            var time = x.units().time();
            for (var pair : streamPairs(x, stream.molarFlowMolPerSecond(), stream.massFlowKgPerSecond(), stream.temperatureKelvin(), stream.pressurePascal())) out.pair(pair.get(0), pair.get(1));
            out.blank();
            var header = productHeader(x);
            var rows = new ArrayList<List<String>>();
            for (var part : stream.moleFractions())
                rows.add(List.of(material(part.componentId()), SheetUnits.reading(1, part.moleFraction() * 100), SheetUnits.reading(1, time.display(stream.molarFlowMolPerSecond() * part.moleFraction()) / 1000), SheetUnits.reading(1, part.massFraction() * 100),
                        SheetUnits.reading(1, time.display(stream.massFlowKgPerSecond() * part.massFraction()))));
            if (CalculatorColumn.SheetBuilder.fits(header, rows, width - 80 + m.width(header.getFirst()), m)) return out.table(header, rows);
            return out.table(header.subList(0, 3), rows.stream().map(r -> r.subList(0, 3)).toList());
        }

        private CalculatorColumn.SheetBuilder heat(@Nullable V3ColumnDisplayResult display, int width, Canvas c) {
            var out = new CalculatorColumn.SheetBuilder(width, c.measure()).note(c(x, "signed_heat"), Palette.MUTED);
            if (display != null && door.absorber()) display.dutyLedger().ifPresent(d -> out.note(c(x, "feed_enthalpy", SheetUnits.number(1, d.feedEnthalpyWatts() / 1e6)), Palette.TEXT));
            else if (display != null) display.dutyLedger().ifPresent(d -> {
                out.note(c(x, "tray_duty", 1, SheetUnits.number(1, d.condenserWatts() / 1e6)), Palette.TEXT).note(c(x, "tray_duty", door.stages() + 2, SheetUnits.number(1, d.reboilerWatts() / 1e6)), Palette.TEXT)
                        .note(c(x, "stage_heat", SheetUnits.number(1, d.stageHeatTotalWatts() / 1e6)), Palette.TEXT).note(c(x, "feed_enthalpy", SheetUnits.number(1, d.feedEnthalpyWatts() / 1e6)), Palette.TEXT).note(c(x, "steam_enthalpy", SheetUnits.number(1, d.steamEnthalpyWatts() / 1e6)), Palette.TEXT);
                for (var stage : d.stageDuties()) out.note(c(x, "tray_duty", stage.trayNumber() + 1, SheetUnits.number(1, stage.dutyWatts() / 1e6)), Palette.TEXT);
            });
            return out;
        }

        private CalculatorColumn.SheetBuilder tray(@Nullable V3ColumnInspection inspection, int width, Canvas c) {
            var out = new CalculatorColumn.SheetBuilder(width, c.measure());
            int n = door.stages(), selected = Math.clamp(view.tray, door.first(), door.last());
            out.note(c(x, selected == 0 ? "top_tray" : selected == n + 1 ? "bottom_tray" : "tray", door.number(selected)), Palette.TEXT);
            if (inspection == null || selected >= inspection.nodes().size()) return out.note(c(x, "solve_to_inspect"), Palette.MUTED);
            var node = inspection.nodes().get(selected);
            for (var pair : nodePairs(x, node, selected > (door.absorber() ? 1 : 0) && selected <= n ? drop(inspection, selected) : Double.NaN, liquid(inspection.input()))) out.pair(pair.get(0), pair.get(1));
            out.blank();
            var rows = new ArrayList<List<String>>();
            var basis = inspection.input().componentBasis();
            for (int i = 0; i < basis.componentCount(); i++) rows.add(List.of(material(basis.componentId(i)), node.liquidMolPerSecond() == 0 ? "—" : SheetUnits.reading(1, node.liquidFractions().get(i) * 100), node.vaporMolPerSecond() == 0 ? "—" : SheetUnits.reading(1, node.vaporFractions().get(i) * 100)));
            return out.table(List.of(c(x, "component"), c(x, "liquid_percent"), c(x, "vapor_percent")), rows);
        }

        private CalculatorColumn.SheetBuilder solver(@Nullable V3ColumnDisplayResult display, @Nullable V3ColumnInspection inspection, int width, Canvas c) {
            var out = new CalculatorColumn.SheetBuilder(width, c.measure());
            if (display == null) return out.note(c(x, "solve_profiles"), Palette.MUTED);
            if (inspection != null) {
                var wet = new ArrayList<String>();
                for (int i = 1; i <= inspection.input().stageCount(); i++) if (inspection.nodes().get(i).freeWaterMolPerSecond() > 0) wet.add(Integer.toString(door.number(i)));
                // Trays that hold a water hold no other beside it: what it is stands in the wet trays' place.
                out.note(inspection.input().chemistry() != null ? c(x, "solved_trays_hold", ColumnDoors.water(x, inspection.input().componentBasis().componentIds(), inspection.input().feedComponentMolarFlowsMolPerSecond()))
                        : c(x, "wet_trays", wet.isEmpty() ? c(x, "none") : String.join(", ", wet)), Palette.TEXT).note(x.text("door.column_dp", x.units().drop(totalDrop(inspection)), x.units().pressure().symbol()), Palette.TEXT);
                display.trayHydraulics().ifPresent(h -> out.note(c(x, h.floods() ? "flooding" : "below_flood", door.number(h.maximumFloodTray())), h.floods() ? Palette.WARN : Palette.TEXT).note(c(x, "worst_flood", SheetUnits.number(1, h.maximumFloodFraction() * 100)), Palette.TEXT));
            }
            out.note(c(x, "iterations", display.newtonIterations()), Palette.TEXT).note(c(x, "residual", fraction(display.maximumScaledResidual())), Palette.TEXT).note(c(x, "closure", fraction(display.closureTolerance())), Palette.TEXT);
            display.inspection().ifPresent(v -> {
                for (var check : v.audit().checks()) out.note(c(x, "audit_value", check.family(), fraction(check.value()), fraction(check.limit())), Palette.TEXT);
            });
            return out;
        }
    }
}

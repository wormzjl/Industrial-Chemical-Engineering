import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * WP9 P2 of batch 2026-11-16-solute-reaction-system (owner's pick B): a vessel's Contents on its glass (-Donly=contents-), from
 * the shipped code: the keys of {@link DeviceColumn#glassKeys} at the device screen's places, the Contents key latched, the
 * rows of {@link DeviceMeters#contents} in {@link DialogColumns#table}, scrolled to the end where they do not fit. A drum of
 * the medium crude with free water, every optional row, a default-profile stock, water alone and a generator of the
 * medium crude (WP9 P4), at 464 by 254 and in a 320 by 240 window, drawn at the 304 by 224 image it gives; an empty drum
 * with its Contents key off at 464 by 254.
 */
final class ContentsPrototypes {
    private ContentsPrototypes() {
    }

    /** A sample stock: its view's contents (null: an empty drum), and its oil and free water by volume, %. */
    record Sample(String name, FluidView.Contents contents, double oil, double water, Kind kind) {
        Sample(String name, FluidView.Contents contents, double oil, double water) {
            this(name, contents, oil, water, Kind.RESERVOIR);
        }
    }

    static List<Sample> samples() {
        return List.of(new Sample("wet", new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 45.7, 2.56, true), 58, 12),
                new Sample("all", new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, 0.4, 15.2, 0.8, 0.45, 45.7, 2.56, true), 58, 12),
                new Sample("default", new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 45.7, null, false), 70, 0),
                new Sample("water", new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 7.0, true), 0, 64),
                new Sample("empty", null, 0, 0),
                // WP9 P4: a generator of the medium crude's preset, its assay as it makes it.
                new Sample("generator", new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 4.5, null, 15.2, null, 0.31, 45.7, null, true), 70, 0, Kind.GENERATOR));
    }

    static List<GuiPrototypes.Prototype> contents() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var s : samples())
            for (int[] size : new int[][]{{464, 254}, {304, 224}}) {
                if (s.contents() == null && size[0] == 304) continue;
                out.add(sheet(s, size[0], size[1]));
            }
        return out;
    }

    static GuiPrototypes.Prototype sheet(Sample s, int w, int h) {
        boolean empty = s.contents() == null;
        var base = empty ? List.of(GuiPrototypes.meter("temperature", "—", "°C"), GuiPrototypes.meter("pressure", "—", "bar"))
                : List.of(GuiPrototypes.meter("temperature", "40.0", "°C"), GuiPrototypes.meter("pressure", "2.50", "bar"),
                new DeviceColumn.Meter("net_flow", "0.0", "kg/h", GuiPrototypes.TEXTS.get("net_flow.hint")));
        double filled = s.oil() + s.water();
        boolean generator = s.kind() == Kind.GENERATOR;
        var input = new DeviceColumn.Input(s.kind(), true, false, true, "bar", "°C", "/h", DeviceColumn.Valve.NONE, null, false,
                generator ? null : new DeviceColumn.Level(filled / 100, String.valueOf((int) (17.7 * filled)), "1770.0", false), null, List.of(),
                GuiPrototypes.phases("volume", s.oil(), s.water(), 100 - filled, 0), base, null, null);
        var tank = generator ? null : new FluidView.Tank(2, false, 0, 0, 1.77, 250000.0, 260000.0);
        var meters = new DeviceMeters(new DeviceMeters.Data(s.kind(), new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank).withContents(s.contents()),
                List.of("Water"), List.of(0.018), true, null, false, List.of()), null, DeviceMeters.PhaseRatioBasis.VOLUME, DisplayUnit.TemperatureUnit.CELSIUS,
                DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR, true, GuiPrototypes.TEXTS);
        // A small sheet is named by its window (320 by 240) and drawn at the image that window gives (304 by 224).
        return new GuiPrototypes.Prototype("contents-" + s.name() + "-" + (w == 304 ? "320x240" : w + "x" + h), w, h, (d, k) -> {
            d.title(generator ? "Generator" : "Drum");
            d.name(generator ? "Crude feed" : "V-101", generator);
            if (generator) d.tabs(0, "Overview", "Composition", "Solids");
            else d.tabs(0, "Overview", "Outlets", "Datasheet");
            d.status(empty ? "EMPTY: holds nothing" : "RUNNING", empty ? Palette.MUTED : Palette.ACCENT);
            GuiPrototypes.device(d, input, DeviceColumn.rows(input, GuiPrototypes.TEXTS), Map.of());
            // The device screen's places (FluidDeviceScreen): the glass from x side + 24, tableWidth wide; the keys at y 82;
            // the phase tables' header at y 114 (tableTop 130 less 16).
            int x = FluidGuiLayout.side(w) + 24, tw = w - x - 22;
            var keys = DeviceColumn.glassKeys(tw, true, -1, meters.contentsKey(), meters.contentsOff(), d.m, GuiPrototypes.TEXTS);
            int latched = empty ? 0 : 4;
            for (int i = 0; i < keys.size(); i++) {
                var key = keys.get(i);
                d.skin.button(d.c, new Rect(x + key.x(), 82, key.w(), 18), key.label(), i == latched ? Skin.Press.CURRENT : key.on() ? Skin.Press.REST : Skin.Press.OFF, false);
            }
            if (empty) {
                d.c.text(GuiPrototypes.TEXTS.get("absent"), x, 130 + 8, Palette.MUTED);
                System.out.println("contents  " + w + " by " + h + ": the Contents key off, its hover: " + keys.getLast().hint());
            } else {
                var rows = meters.contents().stream().map(r -> List.of(GuiPrototypes.TEXTS.get(r.key()), r.value(), r.unit())).toList();
                var glass = DialogColumns.table(List.of(GuiPrototypes.TEXTS.get("phase.contents"), GuiPrototypes.TEXTS.get("contents_value"), GuiPrototypes.TEXTS.get("contents_unit")),
                        rows, meters.contentsStated() ? null : GuiPrototypes.TEXTS.get("contents.default_hint"), tw - 1, d.m);
                int lines = Math.max(1, (h - 64 - 130 + 16) / DialogColumns.PITCH);
                var box = new Rect(x - 3, 130 - 18, tw - 1, lines * DialogColumns.PITCH + 2);
                int offset = d.end ? Math.max(0, glass.lines().size() - lines) * DialogColumns.PITCH : 0;
                d.c.clip(box);
                DialogColumns.draw(d.c, glass, box, offset);
                d.c.unclip();
                if (glass.lines().size() > lines) {
                    var bar = new ScrollView();
                    bar.layout(new Rect(box.x(), box.y(), box.w() + 13, box.h()), w - 16, glass.lines().size() * DialogColumns.PITCH);
                    while (d.end && bar.offset() < bar.max()) bar.wheel(box.x() + 2, box.y() + 2, -1);
                    bar.drawBar(d.c, d.skin);
                }
                if (!d.end && d.skin == com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT)
                    System.out.printf(java.util.Locale.ROOT, "contents  %d by %d: %d lines in a %d-line glass%s; keys %s%n", w, h, glass.lines().size(), lines,
                            glass.stacked() ? ", stacked" : "", keys.stream().map(DeviceColumn.GlassKey::label).toList());
            }
            d.footer(2, "Close", "Mole", "°C", "bar", "/h");
        }, true);
    }
}

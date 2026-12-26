import com.wormzjl.icheme.client.gui.common.AdsorberChart;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.PurifierColumn;
import com.wormzjl.icheme.client.gui.common.ReactorColumn;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier.StepMode;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * An adsorber set's pages as the game builds them (batch 2026-12-25-pressure-swing-adsorption, W3): the Overview ({@link PurifierColumn}
 * with the set's schematic) and the Controls page with the step chart ({@link AdsorberChart}), at 464 by 254 and at the 320 by 240 window
 * (304 by 224), light and dark. {@code -Donly=adsorber-set-built}. The figures are illustrative: a sheet shows a layout, not a result.
 */
final class AdsorberSetRender {
    private static final String PREFIX = "adsorber-set-built-";

    /** What the sheet shows: not charged, running, running with an edit that waits, stopped, its step time and purge held by a controller, a set of two beds. */
    enum State { UNCHARGED, RUNNING, PENDING, STOPPED, HELD, TWO_BEDS }

    private AdsorberSetRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var state : State.values())
            for (boolean controls : new boolean[]{false, true}) {
                String name = PREFIX + (controls ? "controls-" : "overview-") + state.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
                out.add(new GuiPrototypes.Prototype(name, 464, 254, (d, s) -> draw(d, state, controls), true));
                out.add(new GuiPrototypes.Prototype(name + "-minimum", 304, 224, (d, s) -> draw(d, state, controls), true));
            }
        out.add(new GuiPrototypes.Prototype(PREFIX + "controls-tall", 720, 600, (d, s) -> draw(d, State.PENDING, true), true));
        return out;
    }

    private static FluidView.Purifier page(State state) {
        int beds = state == State.TWO_BEDS ? 2 : 4, equalizations = beds == 2 ? 1 : 2;
        var now = new FluidView.PurifierProgram(29e5, 1.5e5, StepMode.TIME, 150, 1.4, 1.2, equalizations);
        if (state == State.UNCHARGED) return new FluidView.Purifier(29e5, 0., 0., 0., 0., 0., null, null, null, beds, null, null, null, null, List.of("NO_ADSORBENT"), null);
        var charge = new FluidView.PurifierCharge("icheme:activated_carbon", 1800, 1810);
        if (state == State.STOPPED) return new FluidView.Purifier(29e5, 0., 0., 0., 0., 0., null, null, null, beds, now, null, charge,
                new FluidView.PurifierBed(.42, 600, .99995, .883, 0., .214, 910., 331.4, null, 52100.), List.of("SEQUENCER_STOPPED"), null);
        var held = state == State.HELD ? new FluidView.PurifierHeld(90., null, .9, null) : null;
        if (held != null) now = new FluidView.PurifierProgram(29e5, 1.5e5, StepMode.TIME, 90, 1.4, .9, equalizations);
        var next = state == State.PENDING ? new FluidView.PurifierProgram(29e5, 1.5e5, StepMode.TIME, 200, 1.4, .8, equalizations) : null;
        double seconds = com.wormzjl.icheme.science.adsorption.CycleChart.cycleSeconds(beds, equalizations, now.adsorptionSeconds());
        return new FluidView.Purifier(29e5, 2.664, .369, 2.295, 182.5, 24.1, 317.8, .0208, 0., beds, now, next, charge,
                new FluidView.PurifierBed(.42, seconds, .99995, .883, .052, .214, 910., 331.4, 296.2, 52100.), List.of(), held);
    }

    private static void draw(GuiPrototypes.Door d, State state, boolean controls) {
        var t = GuiPrototypes.TEXTS;
        var units = BoilerOverviewRender.UNITS;
        var page = page(state);
        String words = PurifierColumn.status(page, t);
        String status = words == null ? "Running" : words;
        int tone = words == null ? Palette.ACCENT : Palette.WARN;
        if (!controls) {
            var in = new PurifierColumn.Input(page, page.charge() == null ? null : GuiPrototypes.DIALOG.get("adsorbent.activated_carbon"),
                    page.charge() == null ? List.of() : List.of("Hydrogen from reformer gas"), true, true);
            var example = new ProcessEquipmentOverviewRender.Example("adsorber-set", "Adsorber set", ProcessEquipmentFigure.Kind.PURIFIER,
                    List.of("Overview", "Controls", "Datasheet"), new String[]{"Feed"}, new String[]{"Product", "Tail gas"}, false);
            ProcessEquipmentOverviewRender.equipment(d, example, VesselOverview.alignedUnits(PurifierColumn.overview(in, true, units, t)), status, tone);
            return;
        }
        d.title("Adsorber set");
        d.name("X-101", false);
        d.tabs(1, "Overview", "Controls", "Datasheet");
        d.status(status, tone);
        d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
        var asked = new FluidDeviceSpec.Purifier(29e5, 1.5e5, StepMode.TIME, state == State.PENDING ? 200 : 150, 1.4, state == State.PENDING ? .8 : 1.2,
                FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, state != State.STOPPED);
        var places = ReactorColumn.pages(d.w, d.h);
        VesselOverviewRender.drawColumn(d, PurifierColumn.controls(page, asked, true, units, t), places.door(), Map.of(PurifierColumn.SET, units.pressure(asked.productSet()),
                PurifierColumn.TAIL_SET, units.pressure(asked.tailSet()), PurifierColumn.SECONDS, units.number(asked.adsorptionSeconds()), PurifierColumn.PURGE, String.valueOf(asked.purge())), "", false);
        var glass = d.well(places.glass());
        var in = AdsorberChart.Input.of(page, units);
        if (in == null) AdsorberChart.waiting(d.c, glass, t);
        else AdsorberChart.draw(d.c, AdsorberChart.layout(glass, in, t, d.m), t);
    }
}

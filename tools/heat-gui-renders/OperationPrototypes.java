import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.AssemblyColumn;
import com.wormzjl.icheme.client.gui.common.AssemblyDiagram;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.InformationDetail;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.Group;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.Page;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.StreamKey;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.plant.column.ColumnStatus;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.science.plant.column.OperationView.Fraction;
import com.wormzjl.icheme.science.plant.column.OperationView.FluidPhase;
import com.wormzjl.icheme.science.plant.column.OperationView.PhaseShare;
import com.wormzjl.icheme.science.plant.column.OperationView.ReadingSource;
import com.wormzjl.icheme.science.plant.column.OperationView.StreamState;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SplitTable.PortIndex;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The placed-column screen through its shipped layout and painters, with illustrative operating data. */
final class OperationPrototypes {
    private OperationPrototypes() {
    }

    static final OperationColumn.Units UNITS = new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE);

    static List<GuiPrototypes.Prototype> operation() {
        return List.of(
                new GuiPrototypes.Prototype("operation-basic-info", 624, 344, (d, s) -> door(d, withReadings(), Page.BASIC_INFO, false, false, UNITS), true),
                new GuiPrototypes.Prototype("operation-basic-info-mass", 464, 254, (d, s) -> door(d, crude(2, 3, 3), Page.BASIC_INFO, false, false,
                        new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, true)), true),
                new GuiPrototypes.Prototype("operation-outlet-limit", 464, 254, (d, s) -> door(d, outletLimited(), Page.BASIC_INFO, false, false, UNITS), true),
                new GuiPrototypes.Prototype("operation-outlet-limit-narrow", 304, 224, (d, s) -> door(d, outletLimited(), Page.BASIC_INFO, false, false, UNITS), true),
                crudeCuts("operation-compositions-crude-cuts", 464, 254),
                crudeCuts("operation-compositions-crude-cuts-minimum", 304, 224),
                composition("operation-compositions-input", 464, 254, Group.INPUT, UNITS),
                composition("operation-compositions-input-minimum", 304, 224, Group.INPUT, UNITS),
                phaseInspection("operation-compositions-phase", 464, 254),
                phaseInspection("operation-compositions-phase-minimum", 304, 224),
                composition("operation-compositions-output-mass", 464, 254, Group.OUTPUT,
                        new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, true)),
                composition("operation-compositions-stream-sections", 624, 360, Group.OUTPUT,
                        new OperationColumn.Units(UNITS.temperature(), UNITS.pressure(), UNITS.time(), true)),
                composition("operation-compositions-stream-sections-minimum", 304, 224, Group.OUTPUT, UNITS),
                composition("operation-compositions-pa", 464, 254, Group.PA, UNITS),
                contents("operation-compositions-contents", 464, 254),
                contents("operation-compositions-contents-320x240", 320, 240),
                feedContents("operation-compositions-feed-contents", 624, 344),
                feedContents("operation-compositions-feed-contents-small", 464, 254),
                new GuiPrototypes.Prototype("operation-compositions-pa-pair", 624, 344,
                        (d, s) -> door(d, pairedPumparound(), Page.COMPOSITIONS, false, false, UNITS, InformationDetail.NORMAL, Group.PA), true),
                composition("operation-compositions-utilities-minimum", 304, 224, Group.UTILITIES, UNITS),
                new GuiPrototypes.Prototype("operation-hydraulics", 624, 344, (d, s) -> door(d, flooding(), Page.HYDRAULICS, false, false, UNITS)),
                new GuiPrototypes.Prototype("operation-integrity-stopped", 624, 344, (d, s) -> door(d, stopped(), Page.INTEGRITY, false, false, UNITS)),
                solver("operation-solver", 464, 254, InformationDetail.NORMAL),
                solver("operation-solver-detailed", 464, 254, InformationDetail.DETAILED),
                solver("operation-solver-narrow", 320, 240, InformationDetail.NORMAL),
                solver("operation-solver-narrow-detailed", 320, 240, InformationDetail.DETAILED),
                new GuiPrototypes.Prototype("operation-minimum-basic-info", 304, 224, (d, s) -> door(d, crude(2, 4, 4), Page.BASIC_INFO, false, true, UNITS), true),
                new GuiPrototypes.Prototype("operation-minimum-settings", 304, 224, (d, s) -> door(d, stopped(), Page.BASIC_INFO, true, true, UNITS), true),
                // Control system brief 17: a controller holds the reflux at its saved value, the condenser warmer and the first draw.
                new GuiPrototypes.Prototype("operation-held", 464, 254, (d, s) -> door(d, held(), Page.BASIC_INFO, false, false, UNITS), true),
                new GuiPrototypes.Prototype("operation-held-790x524", 790, 524, (d, s) -> door(d, held(), Page.BASIC_INFO, false, false, UNITS), true),
                new GuiPrototypes.Prototype("operation-held-320x240", 320, 240, (d, s) -> door(d, held(), Page.BASIC_INFO, true, false, UNITS), true));
    }

    private static GuiPrototypes.Prototype solver(String name, int width, int height, InformationDetail detail) {
        return new GuiPrototypes.Prototype(name, width, height,
                (d, s) -> door(d, solverAdvisories(), Page.SOLVER, false, false, UNITS, detail), true);
    }

    private static GuiPrototypes.Prototype composition(String name, int width, int height, Group group, OperationColumn.Units units) {
        return new GuiPrototypes.Prototype(name, width, height,
                (d, s) -> door(d, withReadings(), Page.COMPOSITIONS, false, false, units, InformationDetail.NORMAL, group), true);
    }

    /**
     * The products' Contents under their compositions (CONTENTS_DISPLAY_REVIEW.md, the owner's 2026-11-22 "show the whole
     * stream content below the composition"): the distillate (crude_pc01 and pc02) and a bottoms of the residue cuts
     * (crude_pc10 to pc12), each read as the engine reads a product's last cycle; at the end the glass scrolled to the bottoms.
     */
    private static GuiPrototypes.Prototype contents(String name, int width, int height) {
        return new GuiPrototypes.Prototype(name, width, height,
                (d, s) -> door(d, withContents(), Page.COMPOSITIONS, false, false, UNITS, InformationDetail.NORMAL, Group.OUTPUT), true);
    }

    /** The feed with its Contents open, as after a press on their heading: they stand in the feed's own frame. */
    private static GuiPrototypes.Prototype feedContents(String name, int width, int height) {
        var view = withReadings();
        var feed = view.compositions().stream().filter(c -> c.kind() == CompositionKind.FEED).findFirst().orElseThrow();
        return new GuiPrototypes.Prototype(name, width, height, (d, s) -> door(d, view.withContents(List.of(tagged(CompositionKind.FEED, feed.fractions(), true))),
                Page.COMPOSITIONS, false, false, UNITS, InformationDetail.NORMAL, Group.INPUT, Map.of(), java.util.Set.of(new StreamKey(CompositionKind.FEED, 0))), true);
    }

    /** {@link #withReadings} with a bottoms, and the distillate's and the bottoms' contents from the catalog. */
    private static OperationView withContents() {
        var view = withReadings();
        var bottoms = List.of(new Fraction("crude_pc10", .42, .36), new Fraction("crude_pc11", .33, .33), new Fraction("crude_pc12", .25, .31));
        var compositions = new ArrayList<>(view.compositions());
        compositions.add(new Composition(CompositionKind.BOTTOMS, 0, bottoms, state(618.15, 265_000, FluidPhase.ORGANIC, 95, 52.1)));
        var distillate = compositions.stream().filter(c -> c.kind() == CompositionKind.DISTILLATE).findFirst().orElseThrow();
        return view.withReadings(compositions, view.airCondenser(), view.ejector())
                .withContents(List.of(tagged(CompositionKind.DISTILLATE, distillate.fractions(), false), tagged(CompositionKind.BOTTOMS, bottoms, true)));
    }

    /**
     * A product of {@code fractions} as the engine publishes it: the network's default profile on its cuts and, where
     * {@code salted}, the medium crude's chloride (91 mg/kg as Cl, 0.1667 hydrolysable) on them, as a bottoms takes every
     * dissolved tag; the whole stream's readings and each carrier's own tags.
     */
    private static OperationView.Tagged tagged(CompositionKind kind, List<Fraction> fractions, boolean salted) {
        var catalog = MaterialCatalog.bundled();
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, catalog.presets().network().packageId());
        var axis = com.wormzjl.icheme.science.fluid.thermo.StockAxes.contents(catalog, model);
        var tags = axis.tags();
        var names = model.components();
        var moles = new double[names.size()];
        for (var f : fractions) {
            int c = names.indexOf(f.component());
            moles[c] = 1000 * f.moleFraction();
        }
        var crude = new com.wormzjl.icheme.science.flowsheet.Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(),
                salted ? Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667) : Map.of());
        var set = com.wormzjl.icheme.science.flowsheet.SheetTags.crude(tags, names, crude, moles);
        var stock = new com.wormzjl.icheme.science.solute.StockContents.Stock(set, moles, moles, null, Double.NaN);
        var reading = com.wormzjl.icheme.science.solute.StockContents.of(axis, stock);
        var carriers = new ArrayList<OperationView.Carrier>();
        for (var c : com.wormzjl.icheme.science.solute.StockContents.carriers(axis, stock)) {
            var shares = new ArrayList<OperationView.Share>();
            for (int t = 0; t < tags.tagCount(); t++) if (c.at(t) > 0) shares.add(new OperationView.Share(tags.tags().get(t).id(), c.at(t)));
            if (shares.isEmpty()) continue;
            carriers.add(new OperationView.Carrier(names.get(c.carrier()), shares, c.carrier() == tags.water()));
        }
        return new OperationView.Tagged(kind, 0, reading, carriers);
    }

    private static GuiPrototypes.Prototype phaseInspection(String name, int width, int height) {
        var selection = Map.of(new StreamKey(CompositionKind.FEED, 0), CompositionPhase.ORGANIC);
        return new GuiPrototypes.Prototype(name, width, height,
                (d, s) -> door(d, withReadings(), Page.COMPOSITIONS, false, false, UNITS, InformationDetail.NORMAL, Group.INPUT, selection), true);
    }

    private static GuiPrototypes.Prototype crudeCuts(String name, int width, int height) {
        return new GuiPrototypes.Prototype(name, width, height, (d, s) -> {
            var feed = List.of(
                    new Fraction("crude_pc12", .26, .50), new Fraction("crude_pc02", .35, .30),
                    new Fraction("crude_pc01", .37, .199), new Fraction("Methane", .02, .001));
            var state = new StreamState(633.25, 250_100, ReadingSource.NOZZLE, List.of(), 710, 164);
            var view = crude(2, 3, 3).withReadings(List.of(new Composition(CompositionKind.FEED, 0, feed, state)), null, null);
            var units = new OperationColumn.Units(UNITS.temperature(), UNITS.pressure(), UNITS.time(), true);
            door(d, view, Page.COMPOSITIONS, false, false, units, InformationDetail.DETAILED, Group.INPUT);
        }, true);
    }

    /** Brief 17: {@link #withReadings} with a controller holding the reflux at its saved value, the condenser 3 K warmer and the first draw 10 % up. */
    private static OperationView held() {
        var v = withReadings();
        var s = v.setpoints();
        var held = new java.util.HashMap<String, Double>();
        held.put("reflux", s.refluxRatio());
        held.put("condenser", s.condenserTemperature() + 3);
        if (s.drawsPerFeed().length > 0) held.put("draw:0", s.drawsPerFeed()[0] * 1.1);
        return v.withHeld(held);
    }

    private static OperationView withReadings() {
        var feed = List.of(new Fraction("crude_pc01", .316, .224), new Fraction("crude_pc02", .284, .272),
                new Fraction("crude_pc04", .20, .221), new Fraction("crude_pc06", .15, .253), new Fraction("Water", .05, .03));
        var water = List.of(new Fraction("Water", 1, 1));
        var pumparound = List.of(new Fraction("crude_pc04", .65, .58), new Fraction("crude_pc06", .35, .42));
        var feedState = new StreamState(353.15, 250_000, ReadingSource.NOZZLE, List.of(
                new PhaseShare(FluidPhase.VAPOR, .13, .06, List.of(new Fraction("crude_pc01", 1, 1))),
                new PhaseShare(FluidPhase.ORGANIC, .82, .91, List.of(
                        new Fraction("crude_pc01", .186 / .82, .164 / .91),
                        new Fraction("crude_pc02", .284 / .82, .272 / .91),
                        new Fraction("crude_pc04", .20 / .82, .221 / .91),
                        new Fraction("crude_pc06", .15 / .82, .253 / .91))),
                new PhaseShare(FluidPhase.AQUEOUS, .05, .03, water)), 710, 164);
        return crude(2, 3, 3).withReadings(List.of(
                new Composition(CompositionKind.FEED, 0, feed, feedState),
                new Composition(CompositionKind.OFF_GAS, 0, List.of(new Fraction("Methane", .75, .615),
                        new Fraction("Ethane", .25, .385)), state(332.15, 250_000, FluidPhase.VAPOR, 50, .975)),
                new Composition(CompositionKind.SOUR_WATER, 0, water, state(332.15, 250_000, FluidPhase.AQUEOUS, 300, 5.405)),
                new Composition(CompositionKind.DISTILLATE, 0,
                        List.of(new Fraction("crude_pc01", .98, .975), new Fraction("crude_pc02", .02, .025)),
                        state(332.15, 250_000, FluidPhase.ORGANIC, 105, 8.58)),
                new Composition(CompositionKind.PUMPAROUND_DRAW, 0, pumparound,
                        new StreamState(463.15, 263_000, ReadingSource.SOLVED,
                                List.of(new PhaseShare(FluidPhase.ORGANIC, 1, 1, pumparound)), 670, 139)),
                new Composition(CompositionKind.PUMPAROUND_RETURN, 0, List.of()),
                new Composition(CompositionKind.STRIPPING_STEAM, 0, water, state(673.15, 350_000, FluidPhase.VAPOR, 320, 5.765)),
                new Composition(CompositionKind.STRIPPING_STEAM, 1, water,
                        new StreamState(668.15, Double.NaN, ReadingSource.COLUMN_CYCLE, List.of())),
                new Composition(CompositionKind.CONDENSER_WATER_IN, 0, water, state(292.15, 295_000, FluidPhase.AQUEOUS, 2830, 50.98)),
                new Composition(CompositionKind.CONDENSER_WATER_OUT, 0, water, state(306.15, 278_000, FluidPhase.AQUEOUS, 2830, 50.98)),
                new Composition(CompositionKind.EJECTOR_MOTIVE, 0, water, state(515.15, 430_000, FluidPhase.VAPOR, 21.1, .38))),
                new OperationView.AirCondenser(-3_400_000), new OperationView.Ejector(24_000, 104_000, 430_000, .38, 21.1));
    }

    /** An accepted cooler model supplies outlet temperature and bulk parts, with no outlet pressure or phase sample. */
    private static OperationView pairedPumparound() {
        var view = withReadings();
        var draw = view.compositions().stream().filter(s -> s.kind() == CompositionKind.PUMPAROUND_DRAW).findFirst().orElseThrow();
        var returned = new Composition(CompositionKind.PUMPAROUND_RETURN, 0, draw.fractions(),
                new StreamState(433.15, Double.NaN, ReadingSource.COOLER_MODEL, List.of(), draw.state().molarFlow(), draw.state().massFlow()));
        return view.withReadings(List.of(draw, returned), view.airCondenser(), view.ejector());
    }

    private static StreamState state(double temperature, double pressure, FluidPhase phase, double molarFlow, double massFlow) {
        return new StreamState(temperature, pressure, ReadingSource.NOZZLE, List.of(new PhaseShare(phase, 1, 1)), molarFlow, massFlow);
    }

    /** A crude column with the given steam inlets, draws and pumparounds, at 86% of its 45 kmol/min feed. */
    static OperationView crude(int steam, int draws, int pumparounds) {
        double design = 750, alpha = .86;
        double[] s = new double[steam], d = new double[draws], p = new double[pumparounds];
        for (int j = 0; j < steam; j++) s[j] = .05 / steam;
        for (int j = 0; j < draws; j++) d[j] = .155 + .033 * j;
        for (int j = 0; j < pumparounds; j++) p[j] = -63000 - 28500 * j;
        var set = new Setpoints(design, design, 318.15, 2.5, 0, s, d, p);
        double f = design * alpha;
        var streams = new ArrayList<OperationView.Stream>();
        streams.add(stream(Port.FEED, 0, f, design, .100, 613.15, 240_000, .35));
        for (int j = 0; j < steam; j++) streams.add(stream(Port.STEAM, j, f * s[j], design * s[j], .018, 673.15, 350_000, .30));
        streams.add(stream(Port.OFF_GAS, 0, f * .0175, design * .0175, .032, 318.15, 130_000, .48));
        streams.add(stream(Port.SOUR_WATER, 0, f * .051, design * .051, .018, 318.15, 130_000, .40));
        streams.add(stream(Port.DISTILLATE, 0, f * .262, design * .262, .072, 318.15, 130_000, .51));
        for (int j = 0; j < draws; j++) streams.add(stream(Port.DRAW, j, f * d[j], design * d[j], .090 + .020 * j, 463.15 + 32 * j, 162_000 + 13_000 * j, .55 - .03 * j));
        streams.add(stream(Port.BOTTOMS, 0, f * .377, design * .377, .200, 604.15, 195_000, .58));
        var duties = new ArrayList<OperationView.Duty>();
        duties.add(new OperationView.Duty(OperationView.DutyKind.CONDENSER, 0, -8.51e6 * alpha, -8.51e6));
        for (int j = 0; j < pumparounds; j++) duties.add(new OperationView.Duty(OperationView.DutyKind.PUMPAROUND, j, p[j] * f, p[j] * design));
        duties.add(new OperationView.Duty(OperationView.DutyKind.FANS, 0, 168.2e3 * alpha, 168.2e3));
        var conditions = List.of(new Condition.Active(Condition.COOLING_SHORT, alpha), new Condition.Active(Condition.HIGH_LOAD, .88, 27, "tray 28 at 88 % of flood"));
        return new OperationView(OperationView.Phase.LIMITED, conditions, alpha, null, "LIMITED: condenser, 86 %", true, true, set, null, streams, duties,
                new OperationView.Solve(DriftBands.Trigger.ENTHALPY, OperationView.Solve.Route.WARM, 45), new OperationView.Trays(16_900, .88, 21_800, .72, 28, 29),
                new OperationView.Wear(.3, .81, .38, Metallurgy.CARBON_STEEL));
    }

    private static OperationView.Stream stream(Port port, int index, double rate, double target, double kgPerMole, double temperature, double pressure, double fill) {
        return new OperationView.Stream(port, index, rate, rate * kgPerMole, target, target * kgPerMole, temperature, pressure, fill);
    }

    /** An absorber on a hydrotreater's loop gas (batch 2026-12-25-amine-absorption): short of solvent and foaming. */
    static OperationView absorber() {
        var streams = List.of(stream(Port.FEED, 0, 265, Double.NaN, .00224, 318.15, 48e5, .4), stream(Port.SOLVENT, 0, 41.7, 46.3, .0291, 323.15, 48e5, .5),
                stream(Port.OFF_GAS, 0, 263.6, Double.NaN, .00208, 325.2, 47e5, .4), stream(Port.BOTTOMS, 0, 43.1, Double.NaN, .0294, 319.2, 47.1e5, .6));
        var conditions = List.of(new Condition.Active(Condition.SOLVENT_SHORT, .9, -1, "90 % of the set solvent is there"),
                new Condition.Active(Condition.HIGH_LOAD, .87, 15, "tray 15 at 87 % of flood"), new Condition.Active(Condition.FOAMING, .8, -1, "foaming: 80 % of the clean trays' capacity"));
        var bottoms = List.of(new OperationView.Fraction("Water", .885, .698), new OperationView.Fraction("Methyldiethanolamine", .080, .240),
                new OperationView.Fraction("MethyldiethanolamineHydrogenSulfide", .034, .061), new OperationView.Fraction("HydrogenSulfide", .001, .001));
        return new OperationView(OperationView.Phase.RUNNING, conditions, 1, null, "RUNNING", true, true, Setpoints.absorber(265, 1.35), null, streams, List.of(),
                new OperationView.Solve(DriftBands.Trigger.SOLVENT_RATIO, OperationView.Solve.Route.WARM, 45), new OperationView.Trays(7_070, .87, 7_070, .167, 15, 15),
                new OperationView.Wear(0, .97, .04, Metallurgy.CARBON_STEEL), List.of(new OperationView.Composition(OperationView.CompositionKind.BOTTOMS, 0, bottoms)), null, null)
                .withWater(true);
    }

    private static OperationView outletLimited() {
        var base = crude(1, 3, 1);
        var condition = new Condition.Active(Condition.PRODUCT_FULL, base.alpha(), 2, "", new PortIndex(Port.DISTILLATE, 0));
        return new OperationView(OperationView.Phase.LIMITED, List.of(condition), base.alpha(), null,
                "LIMITED: outlet, 86 %", true, true, base.setpoints(), null, base.streams(), base.duties(),
                base.solve(), base.trays(), base.wear());
    }

    /**
     * The crude column stopped after a run on a feed with solids (WP8 of batch 2026-11-16-fouling-corrosion): its trays fouled
     * to 0.8 (68% of their capacity left), its chrome steel wall weeping.
     */
    static OperationView stopped() {
        var base = crude(1, 2, 2);
        var conditions = List.of(new Condition.Active(Condition.TRAYS_FOULED, .68, -1, "trays fouled: 68 % of their clean capacity left"),
                new Condition.Active(Condition.WEEPING, .92, -1, "weeping: 92 % of the corrosion allowance used"));
        return new OperationView(OperationView.Phase.STOPPED, conditions, 0, null, "STOPPED", false, true, base.setpoints(), null, List.of(), List.of(), null,
                OperationView.Trays.NONE, new OperationView.Wear(.8, .08, 0, Metallurgy.CHROME_STEEL));
    }

    /** The crude column past flood at its set feed (W7): flooding binds at 92 %, a refused set point leaves the accepted steam and draws. */
    static OperationView flooding() {
        var base = crude(1, 2, 2);
        var s = base.setpoints();
        double[] steam = s.steamPerFeed().clone(), draws = s.drawsPerFeed().clone();
        steam[0] *= .8;
        draws[1] *= .9;
        var accepted = new Setpoints(s.designFeedRate(), s.feedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed(), steam, draws, s.pumparoundsPerFeed());
        var conditions = List.of(new Condition.Active(Condition.FLOODING, .92, 27, ""), new Condition.Active(Condition.HIGH_LOAD, 1, 27, "tray 28 at 100 % of flood"),
                new Condition.Active(Condition.SETPOINT_REFUSED, "the setpoint solve failed (no convergence), the table of 40 s ago kept"));
        return new OperationView(OperationView.Phase.LIMITED, conditions, .92, null, "LIMITED: flooding, 92 %", true, true, s, accepted, base.streams(), base.duties(),
                new OperationView.Solve(null, OperationView.Solve.Route.RESTORED, 40), new OperationView.Trays(20_300, 1.0, 21_100, .75, 28, 29), base.wear());
    }

    private static OperationView solverAdvisories() {
        var base = flooding();
        var conditions = new ArrayList<>(base.conditions());
        for (String text : List.of(
                "Warning: tray pressure drop is too high: tray 28 is at 100% of flood",
                "RECONSTRUCTED_PETROLEUM_PROPERTIES: cut properties reconstructed from Tia Juana Light assay data",
                "ESTIMATED_HEAVY_RESIDUE: extrapolated critical properties for the heaviest fractions",
                "THERMAL_FIT: degree-five Cp fit, analytic H relative to 298.15 K; validated over 298.15..900 K",
                "PR78_MODEL_DIFFERENCE: V3 low-omega coefficient 1.54226; reconstruction source 1.5422")) {
            conditions.add(new Condition.Active(Condition.ADVISORY, text));
        }
        String engine = ColumnStatus.line(true, conditions, base.alpha(), Double.NaN, Double.NaN);
        return new OperationView(base.phase(), conditions, base.alpha(), base.resolving(), engine, base.running(), base.editable(),
                base.setpoints(), base.accepted(), base.streams(), base.duties(), base.solve(), base.trays(), base.wear());
    }

    /** The Operation page as AssemblyScreen draws it, through the shipped OperationColumn. */
    static void door(GuiPrototypes.Door d, OperationView view, Page page, boolean settings, boolean pending, OperationColumn.Units units) {
        door(d, view, page, settings, pending, units, InformationDetail.NORMAL);
    }

    private static void door(GuiPrototypes.Door d, OperationView view, Page page, boolean settings, boolean pending,
                             OperationColumn.Units units, InformationDetail detail) {
        door(d, view, page, settings, pending, units, detail, Group.INPUT);
    }

    private static void door(GuiPrototypes.Door d, OperationView view, Page page, boolean settings, boolean pending,
                             OperationColumn.Units units, InformationDetail detail, Group group) {
        door(d, view, page, settings, pending, units, detail, group, Map.of());
    }

    private static void door(GuiPrototypes.Door d, OperationView view, Page page, boolean settings, boolean pending,
                             OperationColumn.Units units, InformationDetail detail, Group group, Map<StreamKey, CompositionPhase> selections) {
        door(d, view, page, settings, pending, units, detail, group, selections, java.util.Set.of());
    }

    private static void door(GuiPrototypes.Door d, OperationView view, Page page, boolean settings, boolean pending,
                             OperationColumn.Units units, InformationDetail detail, Group group, Map<StreamKey, CompositionPhase> selections,
                             java.util.Set<StreamKey> open) {
        var t = GuiPrototypes.DIALOG;
        d.title(t.get(AssemblyColumn.KEY + (view.setpoints().absorber() ? "title_absorber" : "title")));
        var tabs = AssemblyColumn.tabs(true, true, t);
        var tabSlots = AssemblyColumn.tabSlots(d.w);
        for (int i = 0; i < tabs.size(); i++) {
            var spec = tabs.get(i);
            d.skin.button(d.c, tabSlots.get(i), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
        }
        var status = OperationColumn.status(view, t, detail);
        String text = pending ? t.get(OperationColumn.KEY + "status.queued", status.text(), 1) : status.text();
        d.skin.status(d.c, AssemblyColumn.display(d.w), text, status.palette());
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - AssemblyColumn.DIVIDER);
        var layout = OperationColumn.layout(d.w, d.h);
        var in = new OperationColumn.Input(view, pending, units);
        d.skin.group(d.c, layout.control(), List.of(t.get(OperationColumn.KEY + "group.control")));
        boolean on = pending ? !view.running() : view.running();
        RotarySwitch.draw(d.c, d.skin, layout.selector(), new RotarySwitch.State(on, pending),
                t.get(OperationColumn.KEY + "off"), t.get(OperationColumn.KEY + "on"), false);
        for (var tab : OperationReadouts.tabs(layout, page, settings, t, d.m))
            d.skin.button(d.c, tab.slot(), tab.button().text(), tab.button().latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
        if (!settings) drawReadout(d, page, in, on, layout, detail, group, selections, open);
        if (!layout.compact() || settings) drawSettings(d, in, layout.settings());
        var keys = OperationColumn.footerButtons(OperationColumn.applies(in, java.util.Map.of()), t);
        var footer = FluidGuiLayout.footer(d.w);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        var unitLabels = List.of(t.get(units.mass() ? "fluid.mass_basis_short" : "fluid.mole_basis_short"),
                units.temperature().symbol(), units.pressure().symbol(), units.time().suffix());
        for (int i = 0; i < footer.size(); i++) {
            var slot = footer.get(i);
            var rect = new Rect(slot.x(), d.h - 27, slot.width(), 18);
            if (i >= keys.size()) d.skin.softKey(d.c, rect, unitLabels.get(i - keys.size()), false);
            else {
                var key = keys.get(i);
                d.skin.button(d.c, rect, key.text(), !key.active() ? Skin.Press.OFF : i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
            }
        }
    }

    private static void drawReadout(GuiPrototypes.Door d, Page page, OperationColumn.Input in, boolean on, OperationColumn.Layout layout,
                                    InformationDetail detail, Group group, Map<StreamKey, CompositionPhase> selections, java.util.Set<StreamKey> open) {
        var t = GuiPrototypes.DIALOG;
        var box = d.well(layout.glass());
        if (page == Page.COMPOSITIONS) {
            for (var tab : OperationReadouts.compositionTabs(box, group, t, d.m))
                d.skin.button(d.c, tab.slot(), tab.button().text(), tab.button().latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            box = OperationReadouts.compositionScroll(box);
        }
        var lines = new Rect(box.x(), box.y(), box.w() - ScrollView.BAR - 2, box.h());
        var diagram = page == Page.COMPOSITIONS ? AssemblyDiagram.of(GuiPrototypes.COUNTED) : null;
        var catalog = MaterialCatalog.bundled();
        var reading = OperationReadouts.layout(page, in.view(), in.units(), t, lines.w(), d.m, detail, group,
                id -> catalog.name(id).english().replace(" (estimated)", ""), diagram, selections, open, layout.compact(),
                com.wormzjl.icheme.client.gui.common.ColumnComposition::of);
        var glassView = new ScrollView();
        glassView.layout(box, box.right() - ScrollView.BAR, reading.height());
        if (!selections.isEmpty())
            glassView.scrollTo(reading.revealOffset(selections.keySet().iterator().next(), glassView.offset(), box.h()));
        while (d.end && glassView.offset() < glassView.max()) glassView.wheel(box.x() + 2, box.y() + 2, -1);
        d.c.clip(box);
        reading.draw(d.c, lines, glassView.offset(), d.m, d.skin, null);
        d.c.unclip();
        glassView.drawBar(d.c, d.skin);
    }

    private static void drawSettings(GuiPrototypes.Door d, OperationColumn.Input in, Rect area) {
        var t = GuiPrototypes.DIALOG;
        var rows = OperationColumn.rows(in, t);
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        var column = Column.place(rows, area.x(), area.y(), tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w(), d.m, Column.Metrics.COMPACT);
        var scroll = new ScrollView();
        scroll.layout(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()), area.right() - ScrollView.BAR + 2, column.bounds().h());
        while (d.end && scroll.offset() < scroll.max()) scroll.wheel(scroll.viewport().x() + 2, scroll.viewport().y() + 2, -1);
        var values = OperationColumn.values(in.view().setpoints(), in.units());
        d.c.clip(scroll.viewport());
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f && scroll.visible(p.slots().get(f.key())))
                d.skin.field(d.c, scroll.onScreen(p.slots().get(f.key())), values.getOrDefault(f.key(), ""), "", false);
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    // ---- batch 2026-11-16-solute-reaction-system: the column one wall, its attack named (WP7g, -Donly=operation-wall),
    // and the column's Reactions table (WP9 P3, option A, -Donly=operation-reactions), both on the Integrity page ----

    /** The running and the stopped sample at the design size and the smallest window, on the Integrity page. */
    static List<GuiPrototypes.Prototype> wall() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (int[] size : new int[][]{{464, 254}, {320, 240}})
            for (boolean running : new boolean[]{true, false}) {
                boolean r = running;
                out.add(new GuiPrototypes.Prototype("operation-wall-" + (r ? "running" : "stopped") + "-" + size[0] + "x" + size[1], size[0], size[1],
                        (d, s) -> door(d, r ? wallRunning() : wallStopped(), Page.INTEGRITY, false, false, UNITS)));
            }
        return out;
    }

    /** Sample 1: the medium crude preset new on carbon steel: its worst spot the wet top, 14.36 mm/y by acid chloride at pH 0.94 (WP7g). */
    static OperationView wallRunning() {
        var base = crude(1, 3, 2);
        return new OperationView(base.phase(), base.conditions(), base.alpha(), null, base.engine(), true, true, base.setpoints(), null, base.streams(), base.duties(),
                base.solve(), base.trays(), new OperationView.Wear(0, 1, 14.36, Metallurgy.CARBON_STEEL, com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE, true, .941),
                base.compositions(), base.airCondenser(), base.ejector());
    }

    /** Sample 2: the same column worn and stopped: no rate, no attack. */
    static OperationView wallStopped() {
        var base = crude(1, 3, 2);
        return new OperationView(OperationView.Phase.STOPPED, List.of(), 0, null, "STOPPED", false, true, base.setpoints(), null, List.of(), List.of(), null,
                OperationView.Trays.NONE, new OperationView.Wear(.175, .38, 0, Metallurgy.CARBON_STEEL));
    }

    /**
     * The shipped Reactions table on the Integrity page: the medium crude preset (sour water pH 1.94 from WP7c's test, a 453 s
     * sump, hydrolysis complete, no cores), the column without sour water, and the bottom whose site did not run ("none active").
     */
    static List<GuiPrototypes.Prototype> reactions() {
        var preset = new OperationView.Bottom(453, List.of(new OperationView.Conversion("chloride_hydrolysis", 1), new OperationView.Conversion("asphaltene_reaction", .021),
                new OperationView.Conversion("resin_reaction", .01), new OperationView.Conversion("thermal_cracking", .003), new OperationView.Conversion("core_coking", 0)));
        record Sample(String name, double sourPh, OperationView.Bottom bottom) {
        }
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var s : List.of(new Sample("preset", 1.94, preset), new Sample("no-sour-water", Double.NaN, preset), new Sample("none-active", 1.94, null)))
            for (int[] size : new int[][]{{464, 254}, {320, 240}}) {
                if (!s.name().equals("preset") && size[0] == 320) continue;
                out.add(new GuiPrototypes.Prototype("operation-reactions-" + s.name() + "-" + size[0] + "x" + size[1], size[0], size[1],
                        (d, k) -> door(d, wallRunning().withReactions(s.sourPh(), s.bottom()), Page.INTEGRITY, false, false, UNITS), true));
            }
        return out;
    }
}

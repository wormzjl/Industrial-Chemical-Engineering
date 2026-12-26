package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.column.v3.V3AbsorberRun;
import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3Foaming;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnInspection;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.V3TrayHydraulics;
import com.wormzjl.icheme.science.column.v3.V3TrayHydraulicsSummary;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.DesignHydraulics;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A column (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.1, 3.4 and 3.5): its diameter in the world's half
 * metres, each rated by the real solver on the run's own column input at that diameter. The run's solve stands for the door's
 * diameter, so only another diameter takes a trial. A trial that does not solve is no fit, red on {@link Limit#COLUMN_SOLVES}.
 *
 * <p>Auto starts where the run's flood says: at a fixed traffic flood goes as one over the area, so the door's diameter times the
 * square root of its design flood over the Should's gives the first trial. From there it steps down while a size meets every limit
 * and up while none does. Every row falls as the column widens (flood, downcomer speed, tray drop, height over diameter) or rises
 * (sump hold), so the answer is the one a walk from the smallest would take, in two or three trials instead of thirty.
 */
public final class ColumnSizing {
    /** The step between the diameters the constructor builds, m. */
    private static final double STEP = .5;
    /** The solves an absorber's trial may take to come to rest. */
    private static final int SETTLING = 8;

    private ColumnSizing() {
    }

    /**
     * A size of column.
     *
     * @param diameter m, in half metres
     * @param layout   its trays and components, as the door's column builds them at any diameter
     */
    public record Size(double diameter, ColumnTrays layout) implements UnitSize {
        /** Throws for a diameter the constructor does not build, or a shell whose nozzles find no row. */
        @Override public EquipmentShape shape() {
            var design = new ColumnDesign(layout, diameter);
            var shape = EquipmentShape.column(design.diameter(), design.trays(), EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(diameter));
            ColumnDesign.misfit(shape).ifPresent(reason -> {
                throw new IllegalArgumentException(reason);
            });
            return shape;
        }

        /** The diameter is the door's. */
        @Override public boolean fact() {
            return false;
        }

        /** The height over grade of stage {@code k}'s liquid (1 the top tray, the tray count plus 1 the sump), m: the skirt and the tray's place on the shell. */
        public double level(int k) {
            return EquipmentShape.minimumSkirt(diameter) + layout.trayHeight(diameter, k);
        }

        /** Tangent to tangent, m. */
        public double height() {
            return layout.tangentLength(diameter);
        }
    }

    /**
     * A column as the run left it.
     *
     * @param solved     the column input its last solve took, the feed V3 saw included
     * @param layout     its trays and components
     * @param diameter   the door's, m
     * @param hydraulics the run's tray hydraulics, at the door's diameter
     * @param liquid     the most liquid on any tray at design flow, m³/s: the downcomer's
     * @param bottoms    the bottoms at design flow, m³/s: the sump's
     * @param design     the design flow over the steady
     */
    public record Load(V3ColumnInput solved, ColumnTrays layout, double diameter, V3TrayHydraulicsSummary hydraulics, double liquid, double bottoms, double design) {
        /**
         * {@code door}'s column as its run's {@code display} shows it; null if the shown run has no profile or hydraulics, or its
         * trays cannot be laid out.
         */
        public static @Nullable Load of(ColumnDoor door, V3ColumnDisplayResult display, FlowStream bottoms, DesignBasis basis, FlowThermo thermo) {
            var inspection = display.inspection().orElse(null);
            var hydraulics = display.trayHydraulics().orElse(null);
            if (inspection == null || hydraulics == null) return null;
            // A condenser that idles leaves the request it closed on in the profile; the column is the door's, all of its condensate back.
            var ran = inspection.input();
            var solved = ran.chemistry() == null || ran.absorber() ? ran : new V3ColumnInput(ran.schemaVersion(), ran.packageId(), ran.assayId(), ran.componentBasis(), ran.feedComponentMolarFlowsMolPerSecond(),
                    ran.feedTemperatureKelvin(), ran.stageCount(), ran.feedStageNumber(), ran.topPressurePascal(), ran.stagePressureDropPascal(), door.specifications(), ran.sideDraws(), live(ran),
                    ran.pumparounds(), ran.columnDiameterMetres()).withChemistry(ran.chemistry()).withFoaming(ran.foaming());
            ColumnTrays layout;
            try {
                // The shell carries the door's steam rows: water the feed brings joins V3's steam on the feed tray, through the feed nozzle.
                var steam = door.steam().stream().map(s -> new V3SteamFeedSpec(s.stage(), s.flow(), s.temperature())).toList();
                layout = ColumnDesign.layout(at(solved, steam, solved.columnDiameterMetres()), door.choices());
            } catch (IllegalArgumentException refused) {
                return null;
            }
            double liquid = 0;
            var nodes = inspection.nodes();
            for (int k = 1; k <= solved.stageCount(); k++) {
                var node = nodes.get(k);
                if (node.liquidMolPerSecond() > 0) liquid = Math.max(liquid, ColumnSizing.liquid(thermo, solved, node).state().volume());
            }
            return new Load(solved, layout, door.diameter(), hydraulics, liquid * basis.designFlow(), bottoms.empty() ? 0 : bottoms.state().volume() * basis.designFlow(), basis.designFlow());
        }

        /** The steam rows of a request that ran: a sour water's, which it took as feeds of water ({@link V3ColumnInput#withSteamOnAxis}), as rows again. */
        private static List<V3SteamFeedSpec> live(V3ColumnInput ran) {
            if (ran.furtherFeeds().isEmpty()) return ran.steamFeeds();
            return ran.furtherFeeds().stream().map(f -> new V3SteamFeedSpec(f.stageNumber(), f.componentMolarFlowsMolPerSecond().stream().mapToDouble(Double::doubleValue).sum(), f.temperatureKelvin())).toList();
        }

        /** Its size at {@code diameter}. */
        public Size size(double diameter) {
            return new Size(diameter, layout);
        }
    }

    /** {@code node}'s liquid on the sheet's axis, at the node's own temperature and pressure, as the column's draws leave. */
    /**
     * What a kettle reboiler boils (batch 2026-12-10-test-world-utilities, D11): the bottom tray's liquid of the solved column
     * {@code solved}, with its profile {@code nodes}. The sizing rates the kettle on it and {@link #kettleBoiled}; the run's steam
     * rule ({@code ColumnSides.steam}) holds its steam above the second.
     */
    public static FlowStream kettleFeed(FlowThermo thermo, V3ColumnInput solved, java.util.List<V3ColumnInspection.Node> nodes) {
        return liquid(thermo, solved, nodes.get(solved.stageCount()));
    }

    /** {@code feed} ({@link #kettleFeed}) boiled by {@code duty} W at the reboiler's pressure: the hottest point a kettle's liquid boils at. */
    public static FlowStream kettleBoiled(FlowThermo thermo, V3ColumnInput solved, java.util.List<V3ColumnInspection.Node> nodes, FlowStream feed, double duty) {
        return thermo.heated(feed, duty, nodes.get(solved.stageCount() + 1).pressurePascal());
    }

    static FlowStream liquid(FlowThermo thermo, V3ColumnInput solved, V3ColumnInspection.Node node) {
        return liquid(thermo, solved, node, node.liquidMolPerSecond());
    }

    /**
     * {@code flow} mol/s of {@code node}'s liquid. In amine service its gas is bound to the amine as the network carries it, and it
     * is the liquid the column solved, which a flash at its boiling point need not find.
     */
    static FlowStream liquid(FlowThermo thermo, V3ColumnInput solved, V3ColumnInspection.Node node, double flow) {
        var chemistry = solved.chemistry();
        if (chemistry == null) return stream(thermo, solved, node.liquidFractions(), flow, 0, node.temperatureKelvin(), node.pressurePascal());
        var axis = thermo.axis();
        var ids = solved.componentBasis().componentIds();
        double[] apparent = new double[axis.size()], none = new double[axis.size()];
        for (int i = 0; i < ids.size(); i++) ColumnUnit.add(apparent, axis, ids.get(i), node.liquidFractions().get(i), flow);
        var service = com.wormzjl.icheme.science.plant.column.AqueousService.of(chemistry, axis);
        return thermo.at(thermo.model().state(node.temperatureKelvin(), node.pressurePascal(), none, none, service.network(apparent, node.temperatureKelvin(), chemistry.strongAnionPerAmine())));
    }

    /** {@code flow} mol/s of {@code fractions} on the column's basis, plus {@code water} mol/s, on the sheet's axis. */
    static FlowStream stream(FlowThermo thermo, V3ColumnInput solved, List<Double> fractions, double flow, double water, double temperature, double pressure) {
        var axis = thermo.axis();
        var ids = solved.componentBasis().componentIds();
        double[] amounts = new double[axis.size()];
        for (int i = 0; i < ids.size(); i++) ColumnUnit.add(amounts, axis, ids.get(i), fractions.get(i), flow);
        amounts[thermo.water()] += water;
        return thermo.atTemperature(temperature, pressure, amounts, SolidInventory.EMPTY);
    }

    /**
     * {@code input} at {@code diameter}, with {@code steam}, as a design states it: without what a solve works out of its own, the
     * efficiencies of an absorber's trays and its solvent's foam.
     */
    private static V3ColumnInput at(V3ColumnInput input, List<V3SteamFeedSpec> steam, double diameter) {
        if (input.foaming() != null) input = input.withFoaming(null);
        if (input.trayEfficiencies() != null) input = input.withTrayEfficiencies(null);
        if (input.absorber()) return input.withColumnDiameter(diameter);
        String beyond = com.wormzjl.icheme.science.equipment.ColumnService.beyond(input);
        if (beyond != null) throw new IllegalArgumentException("A column with " + beyond + " cannot be sized yet");
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(),
                input.stageCount(), input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(), input.specifications(), input.sideDraws(), steam, input.pumparounds(), diameter).withChemistry(input.chemistry());
    }

    /**
     * The real column at each diameter a sizing asks for, once each: the door's from the run, any other by a solve of the run's own
     * input, warm from the last trial that solved, the first from where the run's own solve ended. It runs on the caller's thread,
     * and {@code checkpoint} reaches every solve.
     */
    public static final class Trials {
        private final Load load;
        private final MaterialCatalog catalog;
        private final Runnable checkpoint;
        private final Map<Double, Optional<V3TrayHydraulicsSummary>> done = new HashMap<>();
        private @Nullable V3NeuralSeed seed;
        private V3AbsorberRun.@Nullable Lagged lagged;
        private int solves;

        /** @param start where the run's own solve of the column ended, or null: the first trial then starts cold, as the running column does */
        public Trials(Load load, MaterialCatalog catalog, Runnable checkpoint, @Nullable V3NeuralSeed start) {
            this(load, catalog, checkpoint, start, null);
        }

        /** @param left what an absorber's own solve in the run left to its next, or null */
        Trials(Load load, MaterialCatalog catalog, Runnable checkpoint, @Nullable V3NeuralSeed start, V3AbsorberRun.@Nullable Lagged left) {
            lagged = left;
            this.load = load;
            this.catalog = catalog;
            this.checkpoint = checkpoint;
            seed = start;
            done.put(load.diameter(), Optional.of(load.hydraulics()));
        }

        /** The tray hydraulics at {@code diameter}, null if the column does not solve there. */
        public @Nullable V3TrayHydraulicsSummary at(double diameter) {
            var known = done.get(diameter);
            if (known != null) return known.orElse(null);
            solves++;
            // The solvent foams at another diameter as it does at the run's; what its trays carry is that solve's own.
            var foam = load.solved().foaming();
            var asked = ColumnSizing.at(load.solved(), load.solved().steamFeeds(), diameter)
                    .withFoaming(foam == null ? null : new V3Foaming(foam.oil(), foam.salts(), foam.degradedAmine(), foam.solids(), foam.cleanFactor(), foam.mistPad()));
            var outcome = asked.absorber() ? absorber(asked) : ColumnSolve.calculate(asked.withSteamOnAxis(), seed, catalog, ColumnUnit.SCREEN, ColumnSolve.ColdStart.LEARNED, checkpoint);
            V3TrayHydraulicsSummary hydraulics = null;
            if (outcome instanceof V3ColumnOutcome.Success success) {
                seed = success.result().warmSeed().orElse(seed);
                hydraulics = success.result().trayHydraulics().orElse(null);
            }
            done.put(diameter, Optional.ofNullable(hydraulics));
            return hydraulics;
        }

        /** An absorber on the profile of its last trial, solved until its trays rest. */
        private V3ColumnOutcome absorber(V3ColumnInput asked) {
            return MaterialRuntime.with(catalog, asked.packageId(), () -> {
                var answer = V3AbsorberRun.solve(asked, lagged, checkpoint::run);
                for (int k = 1; k < SETTLING && answer.next() != null && !answer.settled(); k++) answer = V3AbsorberRun.solve(asked, answer.next(), checkpoint::run);
                if (answer.next() != null) lagged = answer.next();
                return answer.outcome();
            });
        }

        /** How many solves the trials took. */
        public int solves() {
            return solves;
        }

        /** Attach the accepted result for the chosen size, using only trials the sizing already ran. */
        Size withDesignHydraulics(Size size) {
            var layout = size.layout();
            var point = layout.operating();
            if (point == null) return size;
            double diameter = size.diameter();
            var summary = done.getOrDefault(diameter, Optional.empty()).orElse(null);
            var reference = summary == null ? null : DesignHydraulics.matching(point.input(layout, diameter), load.solved().withColumnDiameter(diameter), summary);
            var withReference = point.withHydraulics(reference);
            return withReference == point ? size : new Size(diameter, layout.withOperating(withReference));
        }
    }

    /**
     * How much sooner {@code solved}'s trays flood by the system factor a design uses than by the one of the solvent it ran on, at least 1
     * (F1b of batch 2026-12-25-amine-absorption): a new solvent is clean and does not stay so. 1 for a column without a solvent.
     */
    static double dirtyLater(V3ColumnInput solved) {
        var foam = solved.foaming();
        // A sour water foams by what it is: its factor holds that already.
        if (foam == null || solved.chemistry().sourWater() != null) return 1;
        double design = solved.absorber() ? FoamingLaw.ABSORBER_DESIGN : FoamingLaw.REGENERATOR_DESIGN;
        return Math.max(1, FoamingLaw.systemFactor(foam.cleanFactor(), FoamingLaw.foam(foam.oil(), foam.salts(), foam.degradedAmine(), foam.solids())) / design);
    }

    /** Every limit of {@code load} read at {@code size}: the door's diameter on the run's own solve, another on its trial. */
    public static Rating rate(Load load, Size size, Trials trials) {
        var shape = UnitSize.built(size);
        var readings = UnitSize.readings(shape);
        double d = size.diameter(), area = Math.PI * d * d / 4;
        readings.add(Limit.COLUMN_DIAMETER.read(d));
        readings.add(Limit.COLUMN_TRAYS.read(load.solved().stageCount()));
        if (shape == null) return new Rating(readings);
        var hydraulics = trials.at(d);
        readings.add(Limit.COLUMN_SOLVES.read(hydraulics == null ? 0 : 1));
        if (hydraulics != null) {
            double flood = 100 * hydraulics.maximumFloodFraction() * load.design() * dirtyLater(load.solved());
            readings.add(Limit.COLUMN_FLOOD_WORLD.read(flood));
            readings.add(Limit.COLUMN_FLOOD.read(flood));
            // The dry tray loses the square of its vapour's speed; the liquid's head on it stands as solved.
            readings.add(Limit.COLUMN_TRAY_DROP.read((hydraulics.worstTrayDryPascal() * load.design() * load.design() + hydraulics.worstTrayLiquidPascal()) / 1e3));
        }
        readings.add(Limit.COLUMN_DOWNCOMER.read(load.liquid() / (V3TrayHydraulics.DOWNCOMER_AREA_FRACTION * area)));
        if (load.bottoms() > 0) readings.add(Limit.COLUMN_SUMP.read(area * ColumnTrays.bottomSpace(d) / 2 / load.bottoms() / 60));
        readings.add(Limit.COLUMN_SLENDERNESS.read(size.height() / d));
        return new Rating(readings);
    }

    /** The least diameter that meets every limit; where none does, as {@link Selection#smallest} answers among those tried. */
    public static Selection.Choice<Size> auto(Load load, Trials trials) {
        var rated = new HashMap<Double, Rating>();
        java.util.function.DoubleFunction<Rating> rating = d -> rated.computeIfAbsent(d, at -> rate(load, load.size(at), trials));
        double low = EquipmentShape.MIN_DIAMETER, high = EquipmentShape.MAX_COLUMN_DIAMETER;
        double flood = 100 * load.hydraulics().maximumFloodFraction() * load.design() * dirtyLater(load.solved());
        double d = Math.max(low, Math.min(high, Math.ceil(load.diameter() * Math.sqrt(flood / Limit.COLUMN_FLOOD.value()) / STEP - 1e-9) * STEP));
        if (rating.apply(d).settled()) while (d - STEP >= low - 1e-9 && rating.apply(d - STEP).settled()) d -= STEP;
        else while (d + STEP <= high + 1e-9 && !rating.apply(d += STEP).settled()) {
        }
        var tried = rated.keySet().stream().sorted().map(load::size).toList();
        return Selection.smallest(tried, size -> rated.get(size.diameter()));
    }
}

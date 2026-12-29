package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorHost;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.ProcessSolveServices;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.ShaftTrains;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.RevisionNotice;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialAxis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The crude unit test plant (used by the column test world and the review GameTests): the default column template at its
 * full feed, sized by the process simulator's Size all, with its condenser, receiver, pumps, pumparound coolers on the
 * crude, charge pump on a flow-regulating drive, residue exchanger and fired heaters ({@link #review}), and its own utilities:
 * fuel-fired shell boilers for the column's steam and an induced-draft cooling tower loop for the condenser's water
 * ({@link Utilities}, batch 2026-12-10-test-world-utilities; the column tests' plants keep their generators); its rig ({@link Rig})
 * builds it with a {@link PlantBuilder} and starts it. Moved from the review GameTest {@code ColumnOperationReviewWorld}
 * (owner, 2026-11-17: the column test world is a world type of the mod); the layouts and options of the column tests'
 * fixed plants ({@link Options#REVIEW}) moved with it.
 */
public final class CrudeUnitPlant {
    private CrudeUnitPlant() {}

    /** The share of the template's feed the column takes; its area takes the same share, so each tray carries the template's loading. */
    public static final double SCALE = 1 / 16.0;
    /** The sized review plant's share of the template's feed ({@link #sized}, {@link #review}): the template's full flow. */
    public static final double SIZED_SCALE = 1;
    /** The supply pressure of the feed, the steam and the cooling water, Pa; the atmosphere the products leave to. */
    public static final double SUPPLY = 500_000, WATER = 400_000, ATMOSPHERE = 101_325;
    /** The cooling water's supply temperature, K. */
    public static final double WATER_TEMPERATURE = 298.15;
    /** Liquid water's viscosity at {@link #WATER_TEMPERATURE}, Pa s; the world's velocity limit for water, m/s (its 100 m/s cap). */
    public static final double WATER_VISCOSITY = 8.9e-4, WATER_SPEED_LIMIT = 100;
    /** The condenser's shell size, m: larger than the least exchanger, for the overhead's duty. */
    public static final double CONDENSER_SIZE = 1.5;
    /** The feed's and the steam's line bores, m (their generators' too). */
    public static final double FEED_BORE = .25, STEAM_BORE = .15;
    /** The review plant's least receiver saddles, m: the boot's drain line, three pipes and its void, clears the ground. */
    public static final int RECEIVER_SUPPORT = 5;
    /** The sized review plant's cost of a bend, in pipes: its lines run straight where a few pipes more allow it (owner, 2026-11-17). */
    public static final int BEND_COST = 8;

    /** The charge pump's set flow, a share of the design feed's volume flow at suction (owner, 2026-11-17; PUMP_DRIVE_FLOW_PLAN.md). */
    public static final double CHARGE_SHARE = 1.05;

    /**
     * The rig built as {@code options} say with its column's origin at {@code base} (on the ground: the first free block) in
     * {@code level}, its pipes in the layout's box round it: the one entry both the GameTest (the review GameTests' {@code ColumnOperationReviewWorld.rig})
     * and the column test world ({@link ColumnTestWorld}) build through. The ground in the box must be clear.
     */
    public static Rig rig(net.minecraft.server.level.ServerLevel level, BlockPos base, Options options) {
        return new Rig(ColumnTestWorld.refineryBuilder(level, base, options.layout().below(), options.layout().above()), options);
    }

    /**
     * Where a rig's units stand, offsets from the column's origin (batch 2026-11-10-column-failure-modes, stage 5): the
     * condenser's units (an exchanger's shells or an air cooler's banks), the trim's shells (air then water), the receiver
     * and its size, the reflux pump, each pumparound's pump and cooler, the kettle (where the design has one); the box the
     * pipes stay in and the corner, from the test's cell, the search for clear ground starts at.
     */
    public record Layout(List<BlockPos> condenser, List<BlockPos> trim, BlockPos drum, double drumDiameter, double drumLength, int drumSupport,
                  BlockPos refluxPump, List<BlockPos> pumps, List<BlockPos> coolers, @Nullable BlockPos kettle, BlockPos corner, BlockPos below, BlockPos above) {
        /** The review plant's: the 2 m column of {@link #SCALE}. */
        public static final Layout REVIEW = new Layout(List.of(new BlockPos(-14, 0, -20)), List.of(), new BlockPos(-24, 0, -6), 1.5, 4, 5, new BlockPos(-10, 0, -8),
                List.of(new BlockPos(-7, 0, 9), new BlockPos(-7, 0, 17), new BlockPos(-7, 0, 25)),
                List.of(new BlockPos(-16, 0, 9), new BlockPos(-16, 0, 17), new BlockPos(-16, 0, 25)), null,
                new BlockPos(48, 0, -64), new BlockPos(-34, 0, -32), new BlockPos(24, 44, 36));
    }

    /**
     * How a rig is built (stage 5 of batch 2026-11-10-column-failure-modes; the review plant's are {@link #REVIEW}): the
     * share of the design's feed, the design (null: the network's default column template), the condenser, the units'
     * shapes (the condenser's, the trim's, a pumparound cooler's, the kettle's), the feed's, steam's and utility lines'
     * bores (0: as laid), whether each pump turns on a motor fed with FE (else a creative motor), and whether every supply
     * and product line carries a shutoff valve beyond its boundary valve. Batch 2026-11-16-review-plant-sizing: the column's
     * diameter (null: the design's, at the scale's area), the reflux pump's shape (null: the least pump), each pumparound's
     * pump and cooler (a list shorter than the pumparounds: the least pump, {@code coolerUnit}), and a bore by product line
     * name ({@code offgas}, {@code water}, {@code distillate}, {@code drawN}, {@code bottoms}) over {@code productBore}, and a
     * bore by internal line name ({@link Rig#routes}: {@code overhead}, {@code receiver out}, {@code reflux}, {@code paN draw},
     * {@code paN return}, {@code condenser water}, {@code paN water}; a line not named stays as laid), and the cost of a bend
     * in pipes for the lines between units ({@code PlantBuilder#bendCost}: 0, the shortest line of any shape). A column under
     * vacuum ({@link VacuumUnitPlant.Vacuum}, batch 2026-12-22-test-world-vacuum-unit): its charge pump and heater ahead of it and the
     * pumps its products leave through; its steam and its cooling water stay from generators.
     */
    public record Options(double scale, @Nullable java.util.function.Function<MaterialCatalog, V3ColumnInput> design, ColumnComponents.Condenser condenser,
                   EquipmentShape condenserUnit, @Nullable EquipmentShape trimUnit, EquipmentShape coolerUnit, @Nullable EquipmentShape kettleUnit,
                   double feedBore, double steamBore, double waterBore, double productBore, boolean motors, boolean shutoffs, Layout layout,
                   @Nullable Double diameter, @Nullable EquipmentShape refluxPumpUnit, List<EquipmentShape> pumpUnits, List<EquipmentShape> coolerUnits,
                   Map<String, Double> productBores, Map<String, Double> lineBores, int bendCost, @Nullable Preheat preheat, ColumnDesignSpecs designSpecs,
                   @Nullable Utilities utilities, @Nullable VacuumUnitPlant.Vacuum vacuum) {
        /** The fixed units of the column tests and the failure-modes plants: the steam and the condenser's water from generators. */
        public static final Options REVIEW = new Options(SCALE, null, ColumnComponents.Condenser.EXCHANGER, exchanger(CONDENSER_SIZE), null,
                PlantBuilder.unit(Kind.EXCHANGER), null, FEED_BORE, STEAM_BORE, 0, 0, false, false, Layout.REVIEW);

        public Options {
            pumpUnits = List.copyOf(pumpUnits);
            coolerUnits = List.copyOf(coolerUnits);
            productBores = Map.copyOf(productBores);
            lineBores = Map.copyOf(lineBores);
        }

        /** No utilities of the plant's own: the steam and the condenser's water from generators. */
        public Options(double scale, @Nullable java.util.function.Function<MaterialCatalog, V3ColumnInput> design, ColumnComponents.Condenser condenser,
                EquipmentShape condenserUnit, @Nullable EquipmentShape trimUnit, EquipmentShape coolerUnit, @Nullable EquipmentShape kettleUnit,
                double feedBore, double steamBore, double waterBore, double productBore, boolean motors, boolean shutoffs, Layout layout,
                @Nullable Double diameter, @Nullable EquipmentShape refluxPumpUnit, List<EquipmentShape> pumpUnits, List<EquipmentShape> coolerUnits,
                Map<String, Double> productBores, Map<String, Double> lineBores, int bendCost, @Nullable Preheat preheat, ColumnDesignSpecs designSpecs) {
            this(scale, design, condenser, condenserUnit, trimUnit, coolerUnit, kettleUnit, feedBore, steamBore, waterBore, productBore, motors, shutoffs, layout,
                    diameter, refluxPumpUnit, pumpUnits, coolerUnits, productBores, lineBores, bendCost, preheat, designSpecs, null, null);
        }

        /** The design's diameter, the least pumps, {@code coolerUnit} on every pumparound, the product lines at {@code productBore}. */
        public Options(double scale, @Nullable java.util.function.Function<MaterialCatalog, V3ColumnInput> design, ColumnComponents.Condenser condenser,
                EquipmentShape condenserUnit, @Nullable EquipmentShape trimUnit, EquipmentShape coolerUnit, @Nullable EquipmentShape kettleUnit,
                double feedBore, double steamBore, double waterBore, double productBore, boolean motors, boolean shutoffs, Layout layout) {
            this(scale, design, condenser, condenserUnit, trimUnit, coolerUnit, kettleUnit, feedBore, steamBore, waterBore, productBore, motors, shutoffs, layout,
                    null, null, List.of(), List.of(), Map.of(), Map.of(), 0, null, ColumnDesignSpecs.EMPTY, null, null);
        }

        public EquipmentShape pumpUnit(int j) {
            return j < pumpUnits.size() ? pumpUnits.get(j) : PlantBuilder.unit(Kind.PUMP);
        }

        public EquipmentShape coolerUnit(int j) {
            return j < coolerUnits.size() ? coolerUnits.get(j) : coolerUnit;
        }
    }

    /** Whether every column from {@code low} to {@code high} has its surface at {@code ground}: nothing stands on it. */
    public static boolean clear(net.minecraft.server.level.ServerLevel level, BlockPos low, BlockPos high, int ground) {
        for (int x = low.getX(); x <= high.getX(); x++)
            for (int z = low.getZ(); z <= high.getZ(); z++) {
                level.getChunk(x >> 4, z >> 4);
                if (level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) != ground) return false;
            }
        return true;
    }

    /** The design at {@code scale} of its feed, its draws, steam, pumparound duties and reboiler duty, its column area in step. */
    public static V3ColumnInput scaled(V3ColumnInput in, double scale) {
        if (scale == 1) return in;
        double[] feed = in.feedComponentMolarFlowsMolPerSecond().clone();
        for (int c = 0; c < feed.length; c++) feed[c] *= scale;
        var draws = in.sideDraws().stream().map(d -> new V3SideDrawSpec(d.trayNumber(), d.molarFlowMolPerSecond() * scale)).toList();
        var steam = in.steamFeeds().stream().map(s -> new V3SteamFeedSpec(s.stageNumber(), s.molarFlowMolPerSecond() * scale, s.temperatureKelvin())).toList();
        var specifications = in.specifications().stream().map(sp -> sp instanceof com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.ReboilerDuty r
                ? (com.wormzjl.icheme.science.column.v3.V3ColumnSpecification) new com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.ReboilerDuty(r.watts() * scale) : sp).toList();
        var pumparounds = in.pumparounds().stream().map(p -> new V3PumparoundSpec(p.returnTray(), p.drawTray(), p.dutyWatts() * scale, p.split())).toList();
        return new V3ColumnInput(in.schemaVersion(), in.packageId(), in.assayId(), in.componentBasis(), feed, in.feedTemperatureKelvin(), in.stageCount(),
                in.feedStageNumber(), in.topPressurePascal(), in.stagePressureDropPascal(), specifications, draws, steam, pumparounds,
                in.columnDiameterMetres() * Math.sqrt(scale));
    }

    /**
     * {@code in} with its steam rows at {@code temperature}, K, the steam the plant's boilers deliver ({@link #deliveredSteam};
     * batch 2026-12-10-test-world-utilities, D8), in place of the preset's superheated 533.15 K, so the column is designed on the
     * steam it gets; the flows stay.
     */
    static V3ColumnInput delivered(V3ColumnInput in, double temperature) {
        var steam = in.steamFeeds().stream().map(s -> new V3SteamFeedSpec(s.stageNumber(), s.molarFlowMolPerSecond(), temperature)).toList();
        return new V3ColumnInput(in.schemaVersion(), in.packageId(), in.assayId(), in.componentBasis(), in.feedComponentMolarFlowsMolPerSecond(), in.feedTemperatureKelvin(),
                in.stageCount(), in.feedStageNumber(), in.topPressurePascal(), in.stagePressureDropPascal(), in.specifications(), in.sideDraws(), steam, in.pumparounds(),
                in.columnDiameterMetres());
    }

    /**
     * The boilers' steam at the column's steam port, K (D8): the mixer's outlet from a run of the boilers and their mixer alone,
     * the stream {@code STEAM} with its column end open. The plant's run makes the same steam in the same calculations, since
     * nothing downstream reaches back into the boilers, so the row equals the steam the column gets to the last digit and the
     * column's {@code column.steam_cool} check ({@code supply < row}) stays quiet. Saturated at {@link #SUPPLY} since D9, about
     * 425 K; it follows the drums' outlet, {@link #BOILER_SET} less the outlet's loss.
     *
     * @throws IllegalStateException where that run is not steady
     */
    static double deliveredSteam(MaterialCatalog catalog, String network, FlowThermo thermo, ColumnDoor door) {
        var units = new ArrayList<Flowsheet.Unit>();
        var streams = new ArrayList<Flowsheet.Stream>();
        boilers(door, thermo, units, streams);
        String steam = sheetName("steam1");
        streams.replaceAll(s -> s.id().equals(steam) ? new Flowsheet.Stream(s.id(), s.name(), s.from(), null, null) : s);
        var sheet = new Flowsheet(new Flowsheet.Basis(network, catalog.requirePackage(network).revision(), thermo.model().components()), units, streams,
                FlowsheetSolver.Settings.DEFAULT);
        var run = steady(FlowsheetEngine.run(sheet, catalog, () -> {
        }, null, FlowsheetSolver.Progress.NONE), "boilers' run");
        return run.streams().get(steam).temperature();
    }

    /** {@code in} at a column diameter of {@code diameter}, m. */
    public static V3ColumnInput withDiameter(V3ColumnInput in, double diameter) {
        return in.withColumnDiameter(diameter);
    }

    /**
     * The extent of {@code shape}'s cells and nozzle pipe blocks, {min x, max x, min y, max y, min z, max z}, from its origin;
     * a shape that rasterizes no cells spans its size from the origin.
     */
    /** Shape {@code shape}'s port for its nozzle of role {@code role}, its cell from the shape's origin. */
    static ShapeRasterizer.Port shapePort(EquipmentShape shape, Role role) {
        for (var p : ShapeRasterizer.ports(shape)) if (shape.nozzles().get(p.nozzle()).role() == role) return p;
        throw new IllegalStateException("No " + role + " on the " + shape.kind());
    }

    public static int[] extent(EquipmentShape shape) {
        int[] e = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        var layout = ShapeRasterizer.layout(shape);
        var cells = new ArrayList<int[]>();
        for (var c : layout.shell()) cells.add(new int[]{c.x(), c.y(), c.z()});
        for (var c : layout.interior()) cells.add(new int[]{c.x(), c.y(), c.z()});
        for (var p : ShapeRasterizer.ports(shape)) cells.add(new int[]{p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz()});
        if (cells.isEmpty()) return new int[]{0, shape.sizeX() - 1, 0, shape.sizeY() - 1, 0, shape.sizeZ() - 1};
        for (var c : cells) {
            e[0] = Math.min(e[0], c[0]);
            e[1] = Math.max(e[1], c[0]);
            e[2] = Math.min(e[2], c[1]);
            e[3] = Math.max(e[3], c[1]);
            e[4] = Math.min(e[4], c[2]);
            e[5] = Math.max(e[5], c[2]);
        }
        return e;
    }

    /** The rig's receiver: a lying drum heading north on saddles {@code support} high, with its boot. */
    public static EquipmentShape receiver(double diameter, double length, int support) {
        return receiver(diameter, length, support, true);
    }

    /** The same, without a {@code boot} where the column gives no water. */
    static EquipmentShape receiver(double diameter, double length, int support, boolean boot) {
        return EquipmentShape.drum(diameter, length, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, support,
                EquipmentShape.defaultConnections(diameter, length, EquipmentShape.Orientation.HORIZONTAL, support, boot), boot);
    }

    /** The height above the ground of the foot of the boundary line out of {@code shape}'s {@code role} nozzle ({@link Rig#line}: three pipes, then its end). */
    public static int foot(EquipmentShape shape, Role role) {
        for (var p : ShapeRasterizer.ports(shape))
            if (shape.nozzles().get(p.nozzle()).role() == role) return p.cell().y() + p.dy() + 3 * p.dy();
        throw new IllegalStateException("The " + shape.kind() + " has no " + role);
    }

    /** {@code exchanger} on the least support from its own up that its {@code role} boundary line stands on. */
    public static EquipmentShape standing(EquipmentShape exchanger, Role role) {
        var shape = exchanger;
        for (int support = exchanger.support(); foot(shape, role) < 0; )
            shape = EquipmentShape.designed(exchanger.kind(), exchanger.diameter(), (int) Math.round(exchanger.tangentLength()), EquipmentShape.Heading.NORTH, ++support, exchanger.bank())
                    .withExchangerType(exchanger.exchangerType());
        return shape;
    }

    /** The column's tag on the review plant's sheet. */
    private static final String TOWER = "T-101";

    /**
     * The review plant as the process simulator sizes it (batch 2026-11-16-review-plant-sizing): the column's diameter, the
     * condenser's shells and their count, the receiver, the reflux pump, each pumparound's cooler and pump, and each boundary
     * line's bore by its name ({@code feed}, {@code steam1}, the products'), and each internal line's by the rig's name
     * ({@link Rig#routes}). Also holds the column's exported member specifications and the simulator's steady-state case.
     */
    public record SizedPlant(V3ColumnInput input, double diameter, EquipmentShape condenser, int condensers, EquipmentShape receiver, EquipmentShape refluxPump,
                      List<EquipmentShape> coolers, List<EquipmentShape> pumps, Map<String, Double> bores, Map<String, Double> lines,
                      EquipmentShape chargePump, EquipmentShape exchanger, EquipmentShape heater, int heaters, double fuelBore, double chargeSetFlow,
                      EquipmentShape desalter, EquipmentShape washPump, EquipmentShape startupHeater, double startupFuelBore, byte[] sheetFile,
                      ColumnDesignSpecs designSpecs, byte[] simulatorCase, SizedUtilities utilities, Residue residue) {
        /** Read-only: one plant's sizes serve every build of the game's run ({@link SizingCache}). */
        public SizedPlant {
            coolers = List.copyOf(coolers);
            pumps = List.copyOf(pumps);
            bores = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(bores));
            lines = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(lines));
            sheetFile = sheetFile.clone();
            simulatorCase = simulatorCase.clone();
        }

        /** The unsized simulator sheet with explicit furnace crossovers, exported as the bundled "Crude unit (CDU)" example. */
        @Override
        public byte[] sheetFile() {
            return sheetFile.clone();
        }

        @Override
        public byte[] simulatorCase() {
            return simulatorCase.clone();
        }
    }

    /**
     * The residue as the sized run sends it out of the residue exchanger: mol/s by compound, its contents by tag on each compound
     * (kg/kg, every tag of the run named, one the residue holds none of with no compound; empty: contents not known), and K. A
     * vacuum unit's feed is a share of it ({@link VacuumUnitPlant}).
     */
    public record Residue(Map<String, Double> amounts, Map<String, Map<String, Double>> contents, double temperature) {
        public Residue {
            amounts = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
            var tags = new LinkedHashMap<String, Map<String, Double>>();
            contents.forEach((tag, on) -> tags.put(tag, java.util.Collections.unmodifiableMap(new LinkedHashMap<>(on))));
            contents = java.util.Collections.unmodifiableMap(tags);
        }
    }

    /**
     * The crude unit ahead of the tower (owner, 2026-11-17): the charge pump, the residue exchanger and the fired heaters (in
     * parallel), each shape and where each stands (offsets from the column's origin); the crude's supply bore, m, and each
     * heater's fuel line's; the charge pump's set flow at suction, m3/s. The pumparound coolers' cold sides carry the crude (no
     * cooling water), the bottoms runs through the exchanger's shell to the residue's void, and the heaters' outlets are the tower's feed line.
     */
    public record Preheat(EquipmentShape chargePump, BlockPos chargePumpAt, EquipmentShape exchanger, BlockPos exchangerAt, EquipmentShape heater, List<BlockPos> heatersAt,
                   double crudeBore, double fuelBore, double chargeSetFlow, @Nullable Desalting desalting) {
        public Preheat {
            heatersAt = List.copyOf(heatersAt);
        }

        public Preheat(EquipmentShape chargePump, BlockPos chargePumpAt, EquipmentShape exchanger, BlockPos exchangerAt, EquipmentShape heater, List<BlockPos> heatersAt,
                double crudeBore, double fuelBore, double chargeSetFlow) {
            this(chargePump, chargePumpAt, exchanger, exchangerAt, heater, heatersAt, crudeBore, fuelBore, chargeSetFlow, null);
        }
    }

    /**
     * The desalter on the preheat line (batch 2026-11-24-test-world-desalter): the crude leaves the crude side of the
     * pumparound cooler {@link #DESALTER_AFTER} through a tee where the wash water joins, into the desalter's feed; its oil
     * goes on to the next cooler, its brine to a void. The wash pump draws fresh water from a generator at {@link #WATER},
     * its drive holding the pump's discharge at {@link #WASH_PRESSURE} as the charge pump's holds its own at {@link
     * #CHARGE_PRESSURE} ({@link Rig#holdCharge}). Each shape and where it stands (offsets from the column's origin); the wash
     * water's supply bore, m.
     */
    public record Desalting(EquipmentShape desalter, BlockPos desalterAt, EquipmentShape washPump, BlockPos washPumpAt, double washBore,
                            EquipmentShape startupHeater, BlockPos startupHeaterAt, double startupFuelBore) {
    }

    /**
     * The plant's own utilities as Size all sizes them on the sheet (batch 2026-12-10-test-world-utilities, D6): the boilers'
     * drum with its fuel burner and how many stand in parallel; their feed's, blowdown's and steam's bores, m (the steam's the
     * header's); their fuel line's bore, m; the tower and the circulation pump; the circulation, kg/s and m³/s at the pump's
     * suction; the tower's makeup and blowdown bores, m.
     */
    public record SizedUtilities(EquipmentShape boiler, int boilers, double feedwaterBore, double boilerBlowdownBore, double headerBore, double fuelBore,
                                 EquipmentShape tower, EquipmentShape pump, double circulation, double circulationVolume, double makeupBore, double towerBlowdownBore) {
    }

    /**
     * The test world's own steam and condenser water (batch 2026-12-10-test-world-utilities, WP2; set only by {@link
     * #review(SizedPlant)}): fuel-fired shell boilers in parallel, each fed boiler water from a generator at
     * {@link #FEEDWATER_PRESSURE} and {@code BoilerLaws.FEED_TEMPERATURE} on a {@code feedwaterBore} line, methane at
     * {@link #FUEL_SUPPLY} on a {@code fuelBore} line, its blowdown to a void, its steam onto one header into the column's
     * steam line; an induced-draft cooling tower whose basin outlet feeds a circulation pump, whose discharge runs through the
     * condenser's tubes back to the tower's spray inlet, its makeup from a generator at {@link #WATER} on a {@code makeupBore}
     * line, its blowdown to a void on a {@code blowdownBore} line. The pump's drive regulates its flow at {@code circulation}
     * m³/s at suction, the condenser's {@code condenserWater} kg/s (the circulation Size all set on the sheet); each boiler's
     * blowdown on a {@code boilerBlowdownBore} line. Each shape and where it stands (offsets from the column's origin).
     */
    public record Utilities(EquipmentShape boiler, List<BlockPos> boilersAt, double feedwaterBore, double fuelBore,
                            EquipmentShape tower, BlockPos towerAt, EquipmentShape pump, BlockPos pumpAt, double circulation, double condenserWater,
                            double makeupBore, double blowdownBore, double boilerBlowdownBore) {
        public Utilities {
            boilersAt = List.copyOf(boilersAt);
        }
    }

    /**
     * The boilers' feedwater supply, Pa (15 bar: over the drum's {@code P_high}, 11.22 bar at the world's default set of 10.2 bar
     * that a drum holds until the start sets it to {@link #BOILER_SET}, 5.72 bar after, so the feed void always takes it); the least bore of the world's makeup line, m (or the nozzle's largest), through which the
     * empty basin fills; the circulation pump's head over the tower's spray nozzle, m: the condenser's tubes and the loop's
     * piping, on the high side (a regulated drive turns slower, never past its top).
     */
    public static final double FEEDWATER_PRESSURE = 15e5, MAKEUP_BORE = .2, CIRCULATION_HEAD = 20;
    /**
     * The sheet's boilers ({@link #boilers}): how many stand in parallel; their drums' set, Pa: the header's {@link #SUPPLY} plus
     * the outlet's loss {@code BoilerLaws.OUTLET_LOSS}, 5.2 bar, so the steam leaves at the header's 5 bar (batch
     * 2026-12-11-boiler-one-pressure: a drum has one pressure; 10.2 bar, the world's default, before);
     * their heater by the tile's name ({@code liquid}: the fuel burner, {@code EquipmentShape.BoilerHeater.FUEL}); the mixer
     * that joins their steam; where they stand on the drawing.
     */
    public static final int BOILERS = 2;
    public static final double BOILER_SET = SUPPLY + com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS;
    public static final String BOILER_HEATER = "liquid", STEAM_MIXER = "M-101";
    static final int BOILER_X = 700, BOILER_Y = 262, BOILER_PITCH = 88, MIXER_X = 848, MIXER_Y = 304;
    /**
     * The sheet's tower loop ({@link #coolingLoop}): the tower's tag, its cells' width, m, and count (one row), the least fill
     * area that holds the condenser's water at the tower's design loading (2 kg/s per m²: Size all's 811 kg/s on 406 m², three
     * cells of 12 m, 432 m², batch 2026-12-11-crude-heater-outlet; six of 8 m before; checked against the sized circulation); the
     * circulation pump's tag; the loop's streams; the makeup's first guess,
     * kg/s (the tower sets it); where they stand on the drawing; liquid water's density, kg/m³, and gravity, m/s², for the pump's
     * rise.
     */
    public static final String COOLING_TOWER = "CT-101", CIRCULATION_PUMP = "P-103", COLD_WATER = "cold water", COOLING_WATER = "cooling water", WARM_WATER = "warm water",
            MAKEUP_WATER = "MAKEUP WATER", TOWER_BLOWDOWN = "TOWER BLOWDOWN";
    public static final double TOWER_CELL = 12, MAKEUP_GUESS = 15, WATER_DENSITY = 997, GRAVITY = 9.81;
    public static final int TOWER_CELLS = 3;
    static final int TOWER_X = 744, TOWER_Y = 10, CIRCULATION_X = 830, CIRCULATION_Y = 96;
    /**
     * The utilities' lines on the drawing, sheet units: their bends, and a pill's centre last where the line ends at the sheet's
     * edge (the column's members stand where its block puts them: the condenser's water on the frame's left at y 28 and 48, the
     * steam row on the left at y 319). The tower and its pump stand east of the products, the boilers and their mixer below them;
     * the condenser's water runs over the frame's top, under the off-gas pill, and the column's steam under the frame to the
     * steam row, so no line crosses a unit, a pill or the frame, and the drawing fits the simulator's sheet at about its size.
     */
    private static final Map<String, List<Flowsheet.Point>> ROUTES = Map.of(
            COLD_WATER, route(806, 45, 806, 109),
            COOLING_WATER, route(878, 109, 878, 12, 308, 12, 308, 28),
            WARM_WATER, route(300, 48, 300, 3, 730, 3, 730, 31),
            TOWER_BLOWDOWN, route(768, 100, 720, 100),
            "STEAM", route(880, 317, 880, 414, 352, 414, 352, 319));

    /** The bends {@code xy} (x, y pairs) as a stream's route. */
    private static List<Flowsheet.Point> route(int... xy) {
        var points = new ArrayList<Flowsheet.Point>();
        for (int i = 0; i < xy.length; i += 2) points.add(new Flowsheet.Point(xy[i], xy[i + 1]));
        return List.copyOf(points);
    }

    /** A stream as {@link Flowsheet.Stream}'s short form, with its route on the drawing ({@link #ROUTES}, none where it has none). */
    private static Flowsheet.Stream drawn(String id, Flowsheet.@Nullable End from, Flowsheet.@Nullable End to, Flowsheet.@Nullable Feed feed, List<Flowsheet.Point> route) {
        return new Flowsheet.Stream(id, id, from, to, feed, route, new com.google.gson.JsonObject());
    }
    /** Methane's lower heating value, J/kg (as the heaters' fuel lines are sized on, {@link #fuel}). */
    public static final double METHANE_LHV = 50.0e6;
    /** The internal line names of the steam header (the boilers to the column's steam line) and the tower loop (the condenser's water). */
    public static final String STEAM_HEADER = "steam header", CONDENSER_WATER = "condenser water";
    /** The share of the condenser's design water at which the loop counts as running ({@link Rig#up}). */
    public static final double WATER_READY = .5;

    /** The desalter's tag, the wash pump, and the streams round them on the sheet (and the rig's laid lines). */
    public static final String DESALTER = "V-101", WASH_PUMP = "P-102", WASH_WATER = "WASH WATER", WASH = "wash", DESALTER_FEED = "desalter feed",
            DESALTED = "desalted crude", BRINE = "BRINE", STARTUP_HEATER = "H-102";
    /** The startup heater's set outlet, K (130 °C, the desalter's band's middle): it fires only while the crude comes colder. */
    public static final double STARTUP_OUTLET = 403.15;
    /**
     * The wash water, a share of the crude's oil by mass (the desalter's sizing limits, 3 to 8 %); the pumparound cooler (from
     * the top, 0 the first) after whose crude side the desalter stands; the desalter's temperature band, K (its sizing limits,
     * 110 to 150 °C), which the sized run must put it in.
     */
    public static final double WASH_SHARE = .05, DESALTER_COLD = 383.15, DESALTER_HOT = 423.15;
    public static final int DESALTER_AFTER = 1;

    /**
     * The review plant sized by the process simulator's rules: the network's default column template at
     * {@link #SIZED_SCALE}, with crude fed through the charge pump, pumparound coolers, residue exchanger and fired heater.
     * The plant's own utilities stand on the sheet (batch 2026-12-10-test-world-utilities, D6, D7): two fuel-fired shell boilers whose
     * steam a mixer joins into the column's steam row at {@link #SUPPLY}, and the induced-draft tower's closed loop through the
     * circulation pump and the condenser's tubes. Run, then Size all
     * ({@code Proposal.sizeAll}: the column's half-metre diameters by real solves, every member
     * Auto, exchangers on their design deposit with the 20 % spare, at {@link DesignBasis#DEFAULT}'s design flow). Logs one
     * {@code review_operation sizing} line per unit and line, with every rating row that is not green.
     *
     * @throws IllegalStateException where a run is not steady, or a size is one the rig does not build
     */
    public static SizedPlant sized(MaterialCatalog catalog) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        return MaterialRuntime.with(catalog, network, () -> sizing(catalog, network));
    }

    /**
     * The test world's sizing sheet: the crude unit from the default column preset at {@link #SIZED_SCALE}, its fired heaters'
     * coils in series (the internal sizing form; the player's sheet sets them apart, {@link #simulatorSheet}). No run.
     */
    static Flowsheet sizingSheet(MaterialCatalog catalog) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        return MaterialRuntime.with(catalog, network, () -> sheet(catalog, network).sheet());
    }

    /** The sizing sheet with the column input, its door and the thermodynamics it was built on. */
    private record SizingSheet(V3ColumnInput input, ColumnDoor door, FlowThermo thermo, Flowsheet sheet) {
    }

    private static SizingSheet sheet(MaterialCatalog catalog, String network) {
        var template = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(catalog.presets().column(catalog.presets().network().defaultColumnPreset()), catalog);
        var model = FluidThermodynamics.forNetwork(catalog, network);
        var thermo = new FlowThermo(model, catalog, network, () -> {
        });
        var preset = scaled(template, SIZED_SCALE);
        var input = delivered(preset, deliveredSteam(catalog, network, thermo, ColumnDoor.of(ColumnDoor.from(preset, ColumnComponents.Condenser.EXCHANGER))));
        var params = ColumnDoor.from(input, ColumnComponents.Condenser.EXCHANGER);
        var door = ColumnDoor.of(params);
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = input.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) amounts.merge(input.componentBasis().componentId(c), flows[c], Double::sum);
        var streams = new ArrayList<Flowsheet.Stream>();
        if (door.pumparounds().size() < DESALTER_AFTER + 2)
            throw new IllegalStateException("The desalter stands between pumparound coolers " + (DESALTER_AFTER + 1) + " and " + (DESALTER_AFTER + 2) + ": the column has " + door.pumparounds().size());
        // The crude unit (owner, 2026-11-17): the crude from storage through the charge pump, the pumparound coolers' cold sides
        // from the coolest (the top) down, the residue exchanger's tubes and the fired heater into the tower's feed; the bottoms
        // through the exchanger's shell to the residue's rundown. The crude carries its assay's stated contents (its salt).
        var assay = new Flowsheet.Crude(input.assayId(), Map.of(), new com.google.gson.JsonObject(), salt(catalog, input.assayId()));
        IChemE.LOGGER.info("review_operation sizing crude assay={} targets={}", assay.label(), assay.targets());
        streams.add(new Flowsheet.Stream(CRUDE, CRUDE, null, new Flowsheet.End(CHARGE_PUMP, "in"),
                new Flowsheet.Feed(CRUDE_TEMPERATURE, CRUDE_SUPPLY, amounts, List.of(), new com.google.gson.JsonObject(), assay)));
        var from = new Flowsheet.End(CHARGE_PUMP, "out");
        for (int j = 0; j < door.pumparounds().size(); j++) {
            var pa = door.pumparounds().get(j);
            var into = new Flowsheet.End(TOWER, ColumnUnit.PUMPAROUND + pa.id() + "/a");
            if (j == DESALTER_AFTER + 1) {
                // The desalter (batch 2026-11-24-test-world-desalter): the crude through the startup heater (fired to the
                // desalter's temperature while the pumparounds are cold, out once they bring the crude past it), then into the
                // desalter's crude inlet (its wash water into its own inlet, D7), its desalted oil on to this cooler.
                streams.add(new Flowsheet.Stream(preheat(j), preheat(j), from, new Flowsheet.End(STARTUP_HEATER, "a"), null));
                streams.add(new Flowsheet.Stream(DESALTER_FEED, DESALTER_FEED, new Flowsheet.End(STARTUP_HEATER, "b"), new Flowsheet.End(DESALTER, com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit.IN), null));
                streams.add(new Flowsheet.Stream(DESALTED, DESALTED, new Flowsheet.End(DESALTER, "oil"), into, null));
            } else streams.add(new Flowsheet.Stream(preheat(j), preheat(j), from, into, null));
            // A pumparound cooler's cold side by its passage's ends (ColumnUnit.passages): a in, b out.
            from = new Flowsheet.End(TOWER, ColumnUnit.PUMPAROUND + pa.id() + "/b");
        }
        // The wash water: fresh water at the cooling water's supply, WASH_SHARE of the crude's oil by mass, through its pump
        // into the desalter's wash water inlet (owner "S1 two ports"); the brine to its rundown.
        double oil = 0;
        for (var amount : amounts.entrySet())
            if (!amount.getKey().equals("Water")) oil += amount.getValue() * thermo.molarMass(model.components().indexOf(amount.getKey()));
        streams.add(new Flowsheet.Stream(WASH_WATER, WASH_WATER, null, new Flowsheet.End(WASH_PUMP, "in"),
                new Flowsheet.Feed(WATER_TEMPERATURE, WATER, Map.of("Water", WASH_SHARE * oil / thermo.waterMass()), List.of())));
        streams.add(new Flowsheet.Stream(WASH, WASH, new Flowsheet.End(WASH_PUMP, "out"), new Flowsheet.End(DESALTER, com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit.WASH), null));
        streams.add(new Flowsheet.Stream(BRINE, BRINE, new Flowsheet.End(DESALTER, "brine"), null, null));
        int n = door.pumparounds().size();
        streams.add(new Flowsheet.Stream(preheat(n), preheat(n), from, new Flowsheet.End(RESIDUE_EXCHANGER, "tube_a"), null));
        streams.add(new Flowsheet.Stream(preheat(n + 1), preheat(n + 1), new Flowsheet.End(RESIDUE_EXCHANGER, "tube_b"), new Flowsheet.End(HEATER, "a"), null));
        streams.add(new Flowsheet.Stream(CHARGE, CHARGE, new Flowsheet.End(HEATER, "b"), new Flowsheet.End(TOWER, ColumnUnit.FEED), null));
        streams.add(new Flowsheet.Stream(BOTTOMS, BOTTOMS, new Flowsheet.End(TOWER, ColumnUnit.BOTTOMS), new Flowsheet.End(RESIDUE_EXCHANGER, "shell_a"), null));
        streams.add(new Flowsheet.Stream(RESIDUE, RESIDUE, new Flowsheet.End(RESIDUE_EXCHANGER, "shell_b"), null, null));
        var units = new ArrayList<>(List.of(new Flowsheet.Unit(TOWER, "column", TOWER, 372, 20, params),
                new Flowsheet.Unit(CHARGE_PUMP, "pump", CHARGE_PUMP, 60, 60, json("{\"target\":\"outlet\",\"pressure\":" + CHARGE_PRESSURE + "}")),
                new Flowsheet.Unit(RESIDUE_EXCHANGER, "exchanger", RESIDUE_EXCHANGER, 130, 330, json("{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":" + RESIDUE_TEMPERATURE
                        + ",\"tube_drop\":0.5e5,\"shell_drop\":0.3e5}")),
                new Flowsheet.Unit(HEATER, "fired_heater", HEATER, 230, 290, json("{\"coils\":\"series\",\"target\":\"outlet\",\"temperature\":" + input.feedTemperatureKelvin()
                        + ",\"radiant_drop\":5.1e5,\"convection_drop\":2.5e5,\"" + FiredHeaterUnit.PRESSURE + "\":" + (door.topPressure() + HEATER_OUTLET_RISE) + "}")),
                new Flowsheet.Unit(WASH_PUMP, "pump", WASH_PUMP, 130, 250, json("{\"target\":\"outlet\",\"pressure\":" + WASH_PRESSURE + "}")),
                new Flowsheet.Unit(STARTUP_HEATER, "fired_heater", STARTUP_HEATER, 110, 130, json("{\"coils\":\"series\",\"target\":\"outlet\",\"temperature\":" + STARTUP_OUTLET
                        + ",\"radiant_drop\":" + STARTUP_RADIANT_DROP + ",\"convection_drop\":" + STARTUP_CONVECTION_DROP + "}")),
                new Flowsheet.Unit(DESALTER, "desalter", DESALTER, 250, 189, json("{\"pressure_mode\":\"set\",\"pressure\":" + DESALTER_PRESSURE + "}"))));
        boilers(door, thermo, units, streams);
        coolingLoop(thermo, units, streams);
        streams.add(product("offgas", ColumnUnit.OVERHEAD));
        streams.add(product("distillate", ColumnUnit.DISTILLATE));
        streams.add(product("water", ColumnUnit.WATER));
        for (int j = 0; j < door.draws().size(); j++) streams.add(product("draw" + (j + 1), ColumnUnit.drawPort(door.draws().get(j))));
        var sheet = new Flowsheet(new Flowsheet.Basis(network, catalog.requirePackage(network).revision(), model.components()), units, streams, FlowsheetSolver.Settings.DEFAULT);
        return new SizingSheet(input, door, thermo, sheet);
    }

    /**
     * The column's steam from the plant's own boilers (batch 2026-12-10-test-world-utilities, D6): {@link #BOILERS} fuel-fired
     * shell boilers in parallel, each its boiler feed of water alone (the tile sets its flow to make its share of the column's
     * steam row, at {@code BoilerLaws.FEED_TEMPERATURE} and {@link #FEEDWATER_PRESSURE}, at the sheet's water hardness) and its
     * blowdown to the sheet's edge; their steam leaving at {@link #SUPPLY}, joined by {@link #STEAM_MIXER} into the column's
     * steam port as the stream {@code STEAM}. The drums stand at {@link #BOILER_SET}, the header's pressure plus the outlet's
     * loss. The plant has one
     * steam row.
     */
    private static void boilers(ColumnDoor door, FlowThermo thermo, List<Flowsheet.Unit> units, List<Flowsheet.Stream> streams) {
        if (door.steam().size() != 1) throw new IllegalStateException("The plant's boilers feed one steam row: the column has " + door.steam().size());
        var row = door.steam().getFirst();
        double share = row.flow() * thermo.waterMass() / BOILERS;
        for (int k = 1; k <= BOILERS; k++) {
            String tag = boiler(k);
            int y = BOILER_Y + (k - 1) * BOILER_PITCH;
            units.add(new Flowsheet.Unit(tag, "shell_boiler", tag, BOILER_X, y, json("{\"heater\":\"" + BOILER_HEATER
                    + "\",\"pressure\":" + BOILER_SET + ",\"steam\":" + share + "}")));
            streams.add(new Flowsheet.Stream(boilerFeed(k), boilerFeed(k), null, new Flowsheet.End(tag, com.wormzjl.icheme.science.flowsheet.unit.ShellBoilerUnit.FEED),
                    new Flowsheet.Feed(com.wormzjl.icheme.science.fluid.network.BoilerLaws.FEED_TEMPERATURE, FEEDWATER_PRESSURE, Map.of("Water", share / thermo.waterMass()), List.of())));
            // On the drawing the steam rises from the drum's top, passes east of the drums and enters the mixer from the west; the
            // blowdown's pill stands east of the drum's bottom nozzle.
            streams.add(drawn(boilerSteam(k), new Flowsheet.End(tag, com.wormzjl.icheme.science.flowsheet.unit.ShellBoilerUnit.STEAM),
                    new Flowsheet.End(STEAM_MIXER, "in/" + k), null, route(MIXER_X - 12, y - 10, MIXER_X - 12, MIXER_Y + 6 + 14 * (k - 1))));
            streams.add(drawn(boilerBlowdown(k), new Flowsheet.End(tag, com.wormzjl.icheme.science.flowsheet.unit.ShellBoilerUnit.BLOWDOWN), null, null,
                    route(BOILER_X + 32, y + 46, BOILER_X + 88, y + 46)));
        }
        units.add(new Flowsheet.Unit(STEAM_MIXER, "mixer", STEAM_MIXER, MIXER_X, MIXER_Y, json("{\"inlets\":" + BOILERS + "}")));
        streams.add(drawn(sheetName("steam1"), new Flowsheet.End(STEAM_MIXER, "out"), new Flowsheet.End(TOWER, ColumnUnit.steamPort(row)), null, ROUTES.get(sheetName("steam1"))));
    }

    /**
     * The condenser's water from the plant's own tower (D6, D7): an induced-draft tower of {@link #TOWER_CELLS} cells of
     * {@link #TOWER_CELL} m at its default fill depth, cooling to {@link #WATER_TEMPERATURE}; its basin's outlet through the
     * circulation pump into the condenser's tubes, and back to its spray inlet: a loop the solver tears. Its makeup is a sheet feed
     * of water alone at {@link #WATER}, which the tower sets so its basin sends on its circulation; its blowdown leaves the sheet.
     * The pump lifts the water {@link #CIRCULATION_HEAD} m over the spray inlet. Size all sets the circulation from the condenser's
     * duty at the cooling water's 10 K range.
     */
    private static void coolingLoop(FlowThermo thermo, List<Flowsheet.Unit> units, List<Flowsheet.Stream> streams) {
        double depth = UnitDesign.of(Kind.INDUCED_DRAFT_COOLING_TOWER).defaultLength(TOWER_CELL);
        var tower = com.wormzjl.icheme.science.fluid.network.CoolingTower.induced(TOWER_CELL, depth, TOWER_CELLS, 1);
        double rise = WATER_DENSITY * GRAVITY * (tower.distributorHeight() + CIRCULATION_HEAD);
        String ct = COOLING_TOWER;
        units.add(new Flowsheet.Unit(ct, com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.INDUCED, ct, TOWER_X, TOWER_Y, json("{\"cell_width\":" + TOWER_CELL
                + ",\"fill_depth\":" + depth + ",\"columns\":" + TOWER_CELLS + ",\"rows\":1,\"temperature\":" + WATER_TEMPERATURE + "}")));
        units.add(new Flowsheet.Unit(CIRCULATION_PUMP, "pump", CIRCULATION_PUMP, CIRCULATION_X, CIRCULATION_Y, json("{\"target\":\"rise\",\"rise\":" + rise + "}")));
        streams.add(drawn(COLD_WATER, new Flowsheet.End(ct, "out"), new Flowsheet.End(CIRCULATION_PUMP, "in"), null, ROUTES.get(COLD_WATER)));
        streams.add(drawn(COOLING_WATER, new Flowsheet.End(CIRCULATION_PUMP, "out"), new Flowsheet.End(TOWER, "condenser_a"), null, ROUTES.get(COOLING_WATER)));
        streams.add(drawn(WARM_WATER, new Flowsheet.End(TOWER, "condenser_b"), new Flowsheet.End(ct, "in"), null, ROUTES.get(WARM_WATER)));
        streams.add(new Flowsheet.Stream(MAKEUP_WATER, MAKEUP_WATER, null, new Flowsheet.End(ct, com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.MAKEUP_IN),
                new Flowsheet.Feed(WATER_TEMPERATURE, WATER, Map.of("Water", MAKEUP_GUESS / thermo.waterMass()), List.of())));
        streams.add(drawn(TOWER_BLOWDOWN, new Flowsheet.End(ct, com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.BLOWDOWN_OUT), null, null, ROUTES.get(TOWER_BLOWDOWN)));
    }

    /** The {@code k}th boiler's tag (from 1), its boiler feed, its steam to the mixer and its blowdown, by their sheet names. */
    public static String boiler(int k) {
        return "B-10" + k;
    }

    public static String boilerFeed(int k) {
        return "BOILER FEED " + k;
    }

    public static String boilerSteam(int k) {
        return boiler(k) + " steam";
    }

    public static String boilerBlowdown(int k) {
        return "BLOWDOWN " + k;
    }

    private static SizedPlant sizing(MaterialCatalog catalog, String network) {
        var built = sheet(catalog, network);
        var input = built.input();
        var door = built.door();
        var thermo = built.thermo();
        var sheet = built.sheet();
        var streams = sheet.streams();
        var run = steady(FlowsheetEngine.run(sheet, catalog, () -> {
        }, null, FlowsheetSolver.Progress.NONE), "run");
        var all = Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE);
        steady(all.run(), "sized re-run");
        var sized = all.sized();

        // The evidence: every unit and line with its rows off green.
        for (var unit : sized.units().entrySet()) {
            var size = unit.getValue().size();
            var shape = size == null ? null : UnitSize.built(size);
            IChemE.LOGGER.info("review_operation sizing unit=\"{}\" count={} shape={} lamp={} off_green={}", unit.getKey(), size == null ? 0 : size.count(),
                    shape == null ? "none" : describe(shape), unit.getValue().rating().lamp(), offGreen(unit.getValue().rating()));
        }
        for (var line : sized.lines().entrySet()) {
            var size = line.getValue().size();
            IChemE.LOGGER.info("review_operation sizing line=\"{}\" bore={} runs={} lamp={} off_green={}", line.getKey(), size == null ? "none" : size.bore(),
                    size == null ? 0 : size.runs(), line.getValue().rating().lamp(), offGreen(line.getValue().rating()));
        }

        var columnSize = (ColumnSizing.Size) require(sized, TOWER).size();
        var flood = require(sized, TOWER).rating().reading(Limit.COLUMN_FLOOD);
        var condenser = (ExchangerSizing.Size) require(sized, SheetSizing.member(TOWER, "condenser")).size();
        var receiver = (DrumSizing.Size) require(sized, SheetSizing.member(TOWER, "receiver")).size();
        if (receiver.type() != UnitType.LYING_DRUM || !receiver.boot())
            throw new IllegalStateException("The sized receiver is " + receiver + ": the rig builds a lying drum with a boot");
        var refluxPump = pump(require(sized, SheetSizing.member(TOWER, "reflux pump")));
        var coolers = new ArrayList<EquipmentShape>();
        var pumps = new ArrayList<EquipmentShape>();
        for (var pumparound : door.pumparounds()) {
            var cooler = (ExchangerSizing.Size) require(sized, SheetSizing.member(TOWER, SheetSizing.PumparoundMember.name(pumparound.id(), SheetSizing.PumparoundMember.COOLER))).size();
            if (cooler.shells() != 1)
                throw new IllegalStateException("Pumparound " + pumparound.id() + "'s cooler is sized at " + cooler.shells() + " shells: the rig places one cooler shell a pumparound");
            coolers.add(cooler.shape());
            pumps.add(pump(require(sized, SheetSizing.member(TOWER, SheetSizing.PumparoundMember.name(pumparound.id(), "pump")))));
        }
        // The column's own lines by the rig's names. The condenser's outlet to the receiver has no line of its own on the sheet:
        // the rig lays it at the overhead's bore. The reflux pump's discharge and the reflux are one laid line: the larger.
        var lines = new LinkedHashMap<String, Double>();
        lines.put("overhead", internal(sized, "overhead"));
        lines.put("receiver out", internal(sized, "receiver out"));
        lines.put("reflux", Math.max(internal(sized, "pump out"), internal(sized, "reflux")));
        for (int j = 0; j < door.pumparounds().size(); j++) {
            var id = door.pumparounds().get(j).id();
            lines.put("pa" + (j + 1) + " draw", internal(sized, SheetSizing.PumparoundMember.name(id, "draw")));
            lines.put("pa" + (j + 1) + " return", internal(sized, SheetSizing.PumparoundMember.name(id, "return")));
        }
        var bores = new LinkedHashMap<String, Double>();
        for (var stream : streams) {
            var line = sized.lines().get(stream.id());
            if (line == null || line.size() == null) throw new IllegalStateException("The " + stream.id() + " line has no size");
            // By the rig's name of the line (the boundary products' sheet names are a player's, sheetName).
            String rig = stream.id();
            for (var name : List.of("offgas", "distillate", "water")) if (sheetName(name).equals(rig)) rig = name;
            for (int k = 1; k <= Math.max(door.draws().size(), door.steam().size()); k++) {
                if (sheetName("draw" + k).equals(stream.id())) rig = "draw" + k;
                if (sheetName("steam" + k).equals(stream.id())) rig = "steam" + k;
            }
            bores.put(rig, bore(line.size()));
        }
        // The crude unit's lines between units are laid by the rig under their stream's name.
        // The startup heater's outlet to the desalter's crude inlet is one laid line.
        for (int k = 0; k < door.pumparounds().size() + 2; k++) {
            lines.put(preheat(k), bores.remove(preheat(k)));
        }
        lines.put(DESALTER_FEED, bores.remove(DESALTER_FEED));
        lines.put(DESALTED, bores.remove(DESALTED));
        lines.put(WASH, bores.remove(WASH));
        lines.put(CHARGE, bores.remove(CHARGE));
        lines.put(BOTTOMS, bores.remove(BOTTOMS));
        var utilities = utilities(sized, all, bores, lines);
        var desalter = desalter(sized, all.run());
        var washPump = pump(require(sized, WASH_PUMP));
        for (var unit : List.of(CHARGE_PUMP, RESIDUE_EXCHANGER, HEATER, WASH_PUMP, DESALTER))
            IChemE.LOGGER.info("review_operation sizing readings unit=\"{}\" {} rating={}", unit, all.run().reports().containsKey(unit) ? all.run().reports().get(unit).readings() : all.run().reports().keySet(),
                    require(sized, unit).rating().readings().stream().map(r -> r.limit().name() + "=" + String.format(Locale.ROOT, "%.4g[%.4g,%.4g]", r.value(), r.low(), r.high())).toList());
        var chargePump = pump(require(sized, CHARGE_PUMP));
        var exchanger = (ExchangerSizing.Size) require(sized, RESIDUE_EXCHANGER).size();
        if (exchanger.shells() != 1) throw new IllegalStateException("The residue exchanger is sized at " + exchanger.shells() + " shells: the rig places one");
        if (!(require(sized, HEATER).size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.Size running))
            throw new IllegalStateException("The heater's size is not a fired heater's");
        // The heater for the cold start (owner, 2026-11-17: "Bigger furnace"): the crude from the charge pump to the tower's feed
        // with no pumparound or residue heat yet, the charge's enthalpy over the pumped crude's, at the design flow, on Auto.
        var streamsRun = all.run().streams();
        double cold = (streamsRun.get(CHARGE).enthalpy() - streamsRun.get(preheat(0)).enthalpy()) * DesignBasis.DEFAULT.designFlow() / 1e6;
        var heater = com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.auto(new com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.Load(cold, null), null).size();
        if (heater == null) throw new IllegalStateException("No heater holds the cold start's " + cold + " MW");
        IChemE.LOGGER.info("review_operation sizing heater running={} cold_start_MW={} cold_start={}", running, String.format(Locale.ROOT, "%.1f", cold), heater);
        // The charge pump's set flow (owner, 2026-11-17; PUMP_DRIVE_FLOW_PLAN.md): 105 % of the design feed's volume flow at the
        // pump's suction (the crude stream's state), its drive regulating the flow. The column's feed valve asks up to twice its
        // rate while its account is short of its aim (ColumnOperation.inletPlan), so the pump holds the flow and that valve stands
        // open; at 100 % the account would never fill. The built heaters must hold the cold start at that flow with 5 % spare.
        double chargeMass = CHARGE_SHARE * streamsRun.get(preheat(0)).mass();
        var suction = java.util.Objects.requireNonNull(streamsRun.get(CRUDE).state(), "the crude's suction state");
        double suctionDensity = suction.mass() / suction.volume(), chargeSetFlow = chargeMass / suctionDensity;
        double coldAtCharge = cold / DesignBasis.DEFAULT.designFlow() * CHARGE_SHARE, held = heater.held();
        IChemE.LOGGER.info("review_operation sizing charge_pump set_m3_s={} kg_s={} suction_kg_m3={} cold_start_at_charge_MW={} heaters_held_MW={} spare_pct={}",
                String.format(Locale.ROOT, "%.5f", chargeSetFlow), String.format(Locale.ROOT, "%.2f", chargeMass), String.format(Locale.ROOT, "%.1f", suctionDensity),
                String.format(Locale.ROOT, "%.1f", coldAtCharge), String.format(Locale.ROOT, "%.1f", held), String.format(Locale.ROOT, "%.1f", 100 * (held / coldAtCharge - 1)));
        if (held < 1.05 * coldAtCharge) throw new IllegalStateException("The heaters hold " + held + " MW, under 105 % of the cold start at the charge pump's flow, " + coldAtCharge + " MW");
        // The startup heater for the cold start: the pumped crude from 25 °C to its set outlet with no pumparound heat, at the
        // charge pump's flow with 5 % spare, on Auto. On the running sheet the crude may come hotter: then it is out.
        var pumped = streamsRun.get(preheat(0));
        double startupCold = (thermo.atTemperature(pumped, STARTUP_OUTLET, pumped.pressure()).enthalpy() - pumped.enthalpy()) * DesignBasis.DEFAULT.designFlow() / 1e6;
        var startup = com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.auto(new com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.Load(startupCold * CHARGE_SHARE * 1.05, null), null).size();
        if (startup == null || startup.count() != 1)
            throw new IllegalStateException("The startup heater's cold start, " + startupCold + " MW, takes " + startup + ": the rig places one heater");
        IChemE.LOGGER.info("review_operation sizing startup_heater cold_start_MW={} size={} running_inlet_C={}", String.format(Locale.ROOT, "%.1f", startupCold), startup,
                String.format(Locale.ROOT, "%.1f", streamsRun.get(preheat(DESALTER_AFTER + 1)).temperature() - 273.15));
        // Each of Auto's heaters in parallel fires its share; its fuel line is sized for that share of the cold start.
        double heaterDuty = cold * 1e6 / DesignBasis.DEFAULT.designFlow() / heater.count();
        IChemE.LOGGER.info("review_operation sizing column diameter_m={} trays={} flood_pct={} condenser_shells={} condenser_MW={} bores={}", columnSize.diameter(),
                input.stageCount(), flood == null ? "none" : String.format(Locale.ROOT, "%.1f", flood.value()), condenser.shells(),
                String.format(Locale.ROOT, "%.3f", run.reports().get(TOWER).readings().getOrDefault("condenser", Double.NaN) / 1e6), bores);
        // The column's steam as the boilers deliver it, past its inlet valve, the bottoms it leaves, and every note the sized run gave.
        var columnReport = all.run().reports().get(TOWER);
        var steamReadings = new java.util.TreeMap<String, Double>();
        columnReport.readings().forEach((key, value) -> {
            if (key.startsWith("steam_")) steamReadings.put(key, value);
        });
        var notes = new ArrayList<String>();
        for (var report : all.run().reports().values()) for (var note : report.notes()) notes.add(note.toString());
        IChemE.LOGGER.info("review_operation sizing steam supply_K={} column={} bottoms_K={} notes={}", String.format(Locale.ROOT, "%.2f", streamsRun.get(sheetName("steam1")).temperature()),
                steamReadings, String.format(Locale.ROOT, "%.2f", streamsRun.get(BOTTOMS).temperature()), notes);
        double diameter = ColumnDesign.builtDiameter(columnSize.diameter());
        var physicalSheet = RevisionNotice.stamped(all.sheet(), catalog);
        var designSpecs = SheetSizing.designs(physicalSheet, sized).stream()
                .filter(sent -> sent.tag().equals(TOWER) && sent.column() != null)
                .findFirst().orElseThrow(() -> new IllegalStateException("The review plant's column has no sized design"))
                .column().trays().designSpecs();
        var example = FlowsheetFile.write(RevisionNotice.stamped(simulatorSheet(sheet), catalog));
        var simulatorCase = simulatorCase(simulatorSheet(physicalSheet), all.run(), thermo);
        return new SizedPlant(withDiameter(input, diameter), diameter, condenser.shape(), condenser.shells(), receiver.shape(), refluxPump, coolers, pumps, bores, lines,
                chargePump, exchanger.shape(), heater.shape(), heater.count(), fuel(heaterDuty), chargeSetFlow, desalter, washPump,
                startup.shape(), fuel(startupCold * 1e6 / DesignBasis.DEFAULT.designFlow()), example, designSpecs, simulatorCase,
                utilities, residue(streamsRun.get(RESIDUE), thermo));
    }

    /**
     * The plant's own utilities as the sized sheet gives them (D6): the boilers' drum (every boiler's the same) with its fuel
     * burner, their feed, blowdown and steam lines (the largest of each), the fuel line on Auto's gas rule at the drum's rating
     * over the burner's efficiency; the tower at its tile's geometry, the circulation pump, the circulation Size all set (kg/s, and
     * m³/s at the pump's suction), the makeup and blowdown lines. The loop's three streams are one laid line, {@link
     * #CONDENSER_WATER}, at the largest of their bores. Takes the utilities' streams out of {@code bores}.
     *
     * @throws IllegalStateException where a size is one the rig does not build, or the tower is not the least that holds the
     *                               circulation at its design loading
     */
    private static SizedUtilities utilities(SheetSizing.Sized sized, SheetSizing.SizeAll all, Map<String, Double> bores, Map<String, Double> lines) {
        var first = require(sized, boiler(1));
        if (!(first.size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size drum) || first.size().count() != 1)
            throw new IllegalStateException("The sized boiler is " + first.size() + ": the rig builds one shell boiler a tile");
        double feedwater = 0, blowdown = 0, header = 0;
        for (int k = 1; k <= BOILERS; k++) {
            if (!drum.equals(require(sized, boiler(k)).size())) throw new IllegalStateException("The boilers are sized apart: the rig builds one drum for all");
            feedwater = Math.max(feedwater, bores.remove(boilerFeed(k)));
            blowdown = Math.max(blowdown, bores.remove(boilerBlowdown(k)));
            header = Math.max(header, bores.remove(boilerSteam(k)));
        }
        var boilerShape = drum.shape().withBoilerHeater(EquipmentShape.BoilerHeater.FUEL);
        double rating = com.wormzjl.icheme.science.equipment.ShellBoilerDesign.rating(boilerShape.diameter(), boilerShape.tangentLength());
        double fuelMass = rating / com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.FUEL.efficiency() / METHANE_LHV;
        double fuelBore = bore(gas(fuelMass, "boiler's fuel"));
        if (!(require(sized, COOLING_TOWER).size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size tower))
            throw new IllegalStateException("The cooling tower has no size: " + require(sized, COOLING_TOWER).size());
        var towerShape = tower.shape();
        var pump = pump(require(sized, CIRCULATION_PUMP));
        double circulation = all.sheet().units().stream().filter(u -> u.id().equals(COOLING_TOWER)).findFirst().orElseThrow()
                .params().number(com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.FLOW, Double.NaN);
        var cold = all.run().streams().get(COLD_WATER);
        var suction = java.util.Objects.requireNonNull(cold.state(), "the circulation pump's suction state");
        double volume = cold.mass() / (suction.mass() / suction.volume());
        // The tower's rule (plan section 3): the least fill area of one row of cells that holds the circulation at its design loading.
        double need = circulation / com.wormzjl.icheme.science.fluid.network.CoolingTower.DESIGN_LOADING, least = Double.POSITIVE_INFINITY;
        for (double w : UnitDesign.of(Kind.INDUCED_DRAFT_COOLING_TOWER).sizes())
            for (int n = 1; n <= com.wormzjl.icheme.science.equipment.TowerBank.MAX_COLUMNS; n++)
                if (w * w * n >= need * (1 - 1e-9)) least = Math.min(least, w * w * n);
        double area = TOWER_CELL * TOWER_CELL * TOWER_CELLS;
        if (Math.abs(area - least) > 1e-9) throw new IllegalStateException("The tower's " + area + " m² is not the least fill that holds the circulation, " + least + " m² for " + circulation + " kg/s");
        double loop = 0;
        for (var name : List.of(COLD_WATER, COOLING_WATER, WARM_WATER)) loop = Math.max(loop, bores.remove(name));
        lines.put(CONDENSER_WATER, loop);
        double makeup = bores.remove(MAKEUP_WATER), towerBlowdown = bores.remove(TOWER_BLOWDOWN);
        var report = all.run().reports().get(COOLING_TOWER).readings();
        var loopStreams = new LinkedHashMap<String, String>();
        for (var name : List.of(COLD_WATER, COOLING_WATER, WARM_WATER, MAKEUP_WATER, TOWER_BLOWDOWN)) {
            var stream = all.run().streams().get(name);
            loopStreams.put(name, stream == null || stream.empty() ? "none" : String.format(Locale.ROOT, "%.2fkg/s@%.2fK,%.0fkPa", stream.mass(), stream.temperature(), stream.pressure() / 1000));
        }
        // The sized sheet's column, as the world's report reads its own (batch 2026-12-10-test-world-utilities, item 4): each
        // stream into and out of the column and its heater, mass, temperature, pressure and vapour share by volume, and the
        // column's duties.
        var columnStreams = new LinkedHashMap<String, String>();
        for (var stream : all.sheet().streams()) {
            boolean column = stream.to() != null && (TOWER.equals(stream.to().unit()) || HEATER.equals(stream.to().unit()))
                    || stream.from() != null && (TOWER.equals(stream.from().unit()) || HEATER.equals(stream.from().unit()));
            var flow = all.run().streams().get(stream.id());
            if (!column || flow == null || flow.empty() || flow.state() == null) continue;
            double vapour = flow.state().vaporVolume(), held = vapour + flow.state().condensedVolume();
            columnStreams.put(stream.id(), String.format(Locale.ROOT, "%.2fkg/s@%.2fK,%.0fkPa,vv%.3f", flow.mass(), flow.temperature(), flow.pressure() / 1000,
                    held > 0 ? vapour / held : 0));
        }
        var duties = new java.util.TreeMap<String, Double>();
        for (var e : all.run().reports().get(TOWER).readings().entrySet())
            if (e.getKey().contains("condenser") || e.getKey().contains("pa ") || e.getKey().contains("duty")) duties.put(e.getKey(), e.getValue());
        IChemE.LOGGER.info("review_operation sizing column streams={} duties={}", columnStreams, duties);
        IChemE.LOGGER.info("review_operation sizing loop condenser_MW={} streams={} loops={}", String.format(Locale.ROOT, "%.3f",
                all.run().reports().get(TOWER).readings().getOrDefault("condenser", Double.NaN) / 1e6), loopStreams, all.run().loops());
        IChemE.LOGGER.info("review_operation sizing utilities boiler={} boilers={} rating_MW={} fuel_kg_s={} fuel_bore={} feed_bore={} blowdown_bore={} header_bore={} tower={} need_m2={} area_m2={} circulation_kg_s={} circulation_m3_h={} loop_bore={} makeup_bore={} tower_blowdown_bore={} tower={}",
                describe(boilerShape), BOILERS, String.format(Locale.ROOT, "%.2f", rating / 1e6), String.format(Locale.ROOT, "%.3f", fuelMass), fuelBore, feedwater, blowdown, header,
                describe(towerShape), String.format(Locale.ROOT, "%.1f", need), String.format(Locale.ROOT, "%.0f", area), String.format(Locale.ROOT, "%.1f", circulation),
                String.format(Locale.ROOT, "%.0f", volume * 3600), loop, makeup, towerBlowdown, new java.util.TreeMap<>(report));
        return new SizedUtilities(boilerShape, BOILERS, feedwater, blowdown, header, fuelBore, towerShape, pump, circulation, volume, makeup, towerBlowdown);
    }

    /** The player-facing CDU sheet: the sizing sheet with each heater's coils set apart and the convection outlet crossed over to the radiant inlet. */
    static Flowsheet simulatorSheet(Flowsheet sizingSheet) {
        var units = new ArrayList<Flowsheet.Unit>(sizingSheet.units().size());
        for (var unit : sizingSheet.units()) {
            boolean startup = STARTUP_HEATER.equals(unit.id());
            if (!startup && !HEATER.equals(unit.id())) {
                units.add(unit);
                continue;
            }
            var params = unit.params().json().deepCopy();
            params.addProperty(FiredHeaterUnit.COILS, "apart");
            params.addProperty("convection_temperature", startup ? 373.15 : 533.15);
            units.add(new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), new Params(params), unit.unknown()));
        }
        var streams = new ArrayList<Flowsheet.Stream>(sizingSheet.streams().size() + 2);
        for (var stream : sizingSheet.streams()) {
            var from = stream.from();
            var to = stream.to();
            if (from != null && isCduHeater(from.unit())) {
                var outlet = new Flowsheet.End(from.unit(), "radiant_b", from.unknown());
                streams.add(new Flowsheet.Stream(stream.id(), stream.name(), outlet, to, stream.feed(), stream.route(), stream.unknown()));
            } else if (to != null && isCduHeater(to.unit())) {
                String heater = to.unit();
                boolean startup = STARTUP_HEATER.equals(heater);
                // H-102 is fed from the right on the drawing. Keep its external feed clear of the crossover on the left.
                var inlet = new Flowsheet.End(heater, startup ? "convection_b" : "convection_a", to.unknown());
                streams.add(new Flowsheet.Stream(stream.id(), stream.name(), from, inlet, stream.feed(), stream.route(), stream.unknown()));
                String crossover = heater + " preheat";
                var route = startup ? List.of(new Flowsheet.Point(75, 150), new Flowsheet.Point(75, 196)) : List.<Flowsheet.Point>of();
                streams.add(new Flowsheet.Stream(crossover, crossover, new Flowsheet.End(heater, startup ? "convection_a" : "convection_b"),
                        new Flowsheet.End(heater, "radiant_a"), null, route, new com.google.gson.JsonObject()));
            } else {
                streams.add(stream);
            }
        }
        return new Flowsheet(sizingSheet.basis(), units, streams, sizingSheet.settings(), sizingSheet.sizing(), sizingSheet.unknown(), sizingSheet.catalysts());
    }

    private static boolean isCduHeater(String unit) {
        return HEATER.equals(unit) || STARTUP_HEATER.equals(unit);
    }

    /** Saves results only from the split sheet. A display case without a steady result still opens as an editable sheet. */
    static byte[] simulatorCase(Flowsheet sheet, FlowsheetRun sizedRun, FlowThermo thermo) {
        var bytes = FlowsheetFile.write(sheet);
        var run = FlowsheetEngine.run(sheet, thermo.catalog(), thermo.checkpoint(), sizedRun, FlowsheetSolver.Progress.NONE);
        if (run.status() != FlowsheetRun.Status.STEADY) {
            IChemE.LOGGER.warn("column_test_world simulator case={} {}", run.status(), run.log());
            return SheetBody.pack(bytes, new byte[0]);
        }
        double seconds = run.passes().stream().mapToDouble(FlowsheetRun.Pass::seconds).sum();
        var results = new SimulatorHost.Finished(sheet, run, seconds, null, Map.of(sheet.basis().packageId(), sheet.basis().revision()));
        return SheetBody.pack(bytes, SimulatorResults.fitted(results, sheet, bytes));
    }

    /**
     * The sized desalter's shape, after the sized run's checks: liquid full with its field drawing power (gas shorts the
     * grids: the line's pressure at the desalter is under the crude's bubble point there) and within {@link #DESALTER_COLD} to
     * {@link #DESALTER_HOT}. A rating off green (its settling number under the target, say) is logged, not refused.
     */
    private static EquipmentShape desalter(SheetSizing.Sized sized, FlowsheetRun run) {
        var unit = require(sized, DESALTER);
        if (!(unit.size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size size))
            throw new IllegalStateException("The desalter's size is " + unit.size() + ": the rig builds an electric desalter");
        var report = run.reports().get(DESALTER);
        if (report == null) throw new IllegalStateException("The sized run has no desalter report: " + run.reports().keySet());
        var readings = report.readings();
        double temperature = readings.getOrDefault("temperature", Double.NaN), power = readings.getOrDefault("power", 0.0);
        IChemE.LOGGER.info("review_operation sizing desalter size={}x{} T_C={} P_kPa={} power_kW={} wash_pct={} settling={} chloride_removed={} water_in_oil={} lamp={}",
                size.diameter(), size.length(), String.format(Locale.ROOT, "%.1f", temperature - 273.15), String.format(Locale.ROOT, "%.0f", readings.getOrDefault("pressure", Double.NaN) / 1000),
                String.format(Locale.ROOT, "%.1f", power / 1000), String.format(Locale.ROOT, "%.2f", readings.getOrDefault("wash", Double.NaN)),
                String.format(Locale.ROOT, "%.2f", readings.getOrDefault("settling_water", Double.NaN)), String.format(Locale.ROOT, "%.3f", readings.getOrDefault("salt_removed", Double.NaN)),
                String.format(Locale.ROOT, "%.5f", readings.getOrDefault("water_in_oil", Double.NaN)), unit.rating().lamp());
        if (!(power > 0)) throw new IllegalStateException("The desalter's field draws no power on the sized run: a gas phase at " + readings.getOrDefault("pressure", Double.NaN) + " Pa shorts its grids");
        if (!(temperature >= DESALTER_COLD && temperature <= DESALTER_HOT))
            throw new IllegalStateException("The desalter stands at " + (temperature - 273.15) + " °C on the sized run, outside 110 to 150 °C: move it along the preheat train (DESALTER_AFTER)");
        var shape = com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.built(size, unit.rating());
        // D0, D4: V-101 runs at the sheet's pressure, its built-in pressure control's default; the rig sets nothing.
        IChemE.LOGGER.info("review_operation sizing desalter operating_kPa={}", String.format(Locale.ROOT, "%.0f", shape.operatingPressure() / 1000));
        return shape;
    }

    /**
     * The stated contents of assay {@code assayId} (its salt and the other tags, per kg of each compound), from the network's
     * fluid preset of that assay ({@link com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog}): the world's crude generator
     * and the sheet's crude feed carry the same.
     */
    /**
     * The salt of assay {@code assayId} as a sheet's crude states it (the Crude group's targets, kg of chloride per kg of oil):
     * its {@code salt} and {@code hydrolysable_chloride}, the whole crude's values its stated contents reach
     * ({@link MaterialCatalog.AssayContent#reached}). The medium crude's: 91 mg/kg of chloride, 0.1667 of it hydrolysable.
     */
    public static Map<String, Double> salt(MaterialCatalog catalog, String assayId) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        var content = catalog.assayContent(network, assayId).orElseThrow(() -> new IllegalStateException("The assay " + assayId + " states no contents: its crude has no salt"));
        var tags = catalog.tags();
        var out = new LinkedHashMap<String, Double>();
        for (var tag : List.of("salt", "hydrolysable_chloride")) {
            int t = -1;
            for (int k = 0; k < tags.size(); k++) if (tags.get(k).id().equals(tag)) t = k;
            if (t < 0 || !(content.reached()[t] > 0)) throw new IllegalStateException("The assay " + assayId + " states no " + tag);
            out.put(tag, content.reached()[t]);
        }
        return out;
    }

    public static Map<String, Map<String, Double>> contents(MaterialCatalog catalog, String assayId) {
        for (var id : catalog.presets().network().fluidPresets())
            if (assayId.equals(catalog.presets().fluid(id).assayId()))
                for (var preset : com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.resolve(catalog))
                    if (preset.id().equals(id)) {
                        if (preset.contents().isEmpty()) throw new IllegalStateException("The assay " + assayId + " states no contents: its crude has no salt");
                        return preset.contents();
                    }
        throw new IllegalStateException("No fluid preset of the network has the assay " + assayId);
    }

    /**
     * The bore of the heater's fuel gas line, m: methane at {@link #FUEL_SUPPLY} and 25 °C, fired at {@code duty} W over the
     * burners' share ({@code Burners}: the heater takes 80 % of the fuel's heat) at its lower heating value, 50.0 MJ/kg, at the
     * design flow, on Auto's line rule for gas.
     */
    static double fuel(double duty) {
        double mass = duty / .80 / METHANE_LHV * DesignBasis.DEFAULT.designFlow();
        var size = gas(mass, "heater's fuel");
        IChemE.LOGGER.info("review_operation sizing line=\"fuel\" heater_MW={} kg_s={} bore={} runs={}", String.format(Locale.ROOT, "%.1f", duty / 1e6),
                String.format(Locale.ROOT, "%.2f", mass), size.bore(), size.runs());
        return bore(size);
    }

    /** Auto's line for {@code mass} kg/s of methane at {@link #FUEL_SUPPLY} and 25 °C ({@code what} names it in a refusal). */
    private static com.wormzjl.icheme.science.flowsheet.sizing.LineSizing.Size gas(double mass, String what) {
        double density = FUEL_SUPPLY * .01604 / (8.314 * 298.15);
        var line = new com.wormzjl.icheme.science.flowsheet.sizing.LineSizing.Line(com.wormzjl.icheme.science.flowsheet.sizing.Service.GAS, mass, mass / density, density,
                1.1e-5, FUEL_SUPPLY, DesignBasis.DEFAULT.length(null), PipeSizes.MAX_BORE, WATER_SPEED_LIMIT, null);
        var size = com.wormzjl.icheme.science.flowsheet.sizing.LineSizing.auto(line).size();
        if (size == null) throw new IllegalStateException("No line size takes the " + what + ", " + mass + " kg/s");
        return size;
    }

    /** {@code stream} as the vacuum unit's feed states it: its amounts and, where the run carries tags, each tag's content of each compound. */
    static Residue residue(com.wormzjl.icheme.science.flowsheet.FlowStream stream, FlowThermo thermo) {
        var components = thermo.model().components();
        var amounts = new LinkedHashMap<String, Double>();
        double[] n = stream.amounts();
        for (int i = 0; i < n.length; i++) if (n[i] > 0) amounts.put(components.get(i), n[i]);
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        var tags = stream.tags();
        if (tags != null) for (int t = 0; t < tags.tags(); t++) {
            var on = new LinkedHashMap<String, Double>();
            for (int i = 0; i < n.length; i++) if (n[i] > 0 && tags.get(t, i) > 0) on.put(components.get(i), tags.get(t, i) / (n[i] * thermo.molarMass(i)));
            contents.put(thermo.tagModel().tags().get(t).id(), on);
        }
        return new Residue(amounts, contents, stream.temperature());
    }

    /** The crude unit's sheet names (owner, 2026-11-17): its feed, units and the streams between them. */
    public static final String CRUDE = "CRUDE", CHARGE_PUMP = "P-101", RESIDUE_EXCHANGER = "E-101", HEATER = "H-101", CHARGE = "charge", BOTTOMS = "bottoms", RESIDUE = "RESIDUE";

    /**
     * The sheet's id of the boundary stream the rig names {@code rig} ({@code offgas}, {@code distillate}, {@code water},
     * {@code drawN}, {@code steamN}): the product names a player reads on the bundled example (batch
     * 2026-11-24-test-world-desalter); any other name is the sheet's as it is.
     */
    public static String sheetName(String rig) {
        return switch (rig) {
            case "offgas" -> "OFFGAS";
            case "distillate" -> "NAPHTHA";
            case "water" -> "WATER";
            case "draw1" -> "KERO";
            case "draw2" -> "DIESEL";
            case "draw3" -> "AGO";
            case "steam1" -> "STEAM";
            default -> rig.startsWith("draw") || rig.startsWith("steam") ? rig.toUpperCase(Locale.ROOT) : rig;
        };
    }
    /**
     * The crude from storage, K and Pa: 25 °C, at a storage tank's 1.5 bar, so the charge pump makes the line's head and its drive holds the flow (PUMP_DRIVE_FLOW_REVIEW.md); the charge pump's outlet, Pa
     * (19.5 bar; batch 2026-11-27-port-lines-and-desalter-unit, WP7 step 1): a rise of 1,800 kPa, head 212.3 m, rated 194.0 m, one
     * casing within its 300 m. Through the world's line into V-101 at its set it gives 1.207 of the run's flow at its top speed, the
     * least 0.1 bar over the 20 % spare (computed on its law; 19.4 bar gives 1.198; 18.8 bar 1.143 and 16 bar 0.818 before);
     * the wash pump's outlet, Pa (16 bar, over V-101's set); the residue's outlet from the residue
     * exchanger, K (200 °C, as the sheet example's E-101).
     */
    public static final double CRUDE_TEMPERATURE = 298.15, CRUDE_SUPPLY = 1.5e5, CHARGE_PRESSURE = 19.5e5, WASH_PRESSURE = 16e5, RESIDUE_TEMPERATURE = 473.15;
    /**
     * The startup heater's typed coil drops, Pa: its built coils (two of 316 m at a 0.146 m bore) at the charge pump's design
     * flow, 730 m3/h, by flow squared from what they took in the test world (WP6 W2's read-back: convection 75.3 and radiant
     * 59.9 kPa of friction at 131.7 kg/s, 0.152 m3/s). The crude passes them in the steady run with no fire, so the sheet
     * counts them: 0.3 and 0.5 bar typed before.
     */
    public static final double STARTUP_RADIANT_DROP = 1.06e5, STARTUP_CONVECTION_DROP = 1.34e5;
    /**
     * V-101's set pressure, Pa: what the run left at its inlet before it had a set (WP6), so no stream after it moves. It
     * stands 689 kPa over its crude and wash's highest bubble pressure, 732 kPa at the startup heater's 130 °C set.
     */
    public static final double DESALTER_PRESSURE = 1421019.656463519;
    /**
     * H-101's coil outlet over the column's top pressure, Pa (batch 2026-12-11-crude-heater-outlet): the flash zone stands about
     * 0.2 bar over the top (2.71 bar solved at the feed tray), and the transfer line takes up to 0.2 bar (the sized charge line
     * loses 0.013 bar at design flow). The pass valves at the coils' inlet take the rest of the desalter's pressure, as the test
     * world's desalter valve does.
     */
    public static final double HEATER_OUTLET_RISE = 0.4e5;
    /** The heater's fuel gas supply, Pa: methane at 3 bar. */
    public static final double FUEL_SUPPLY = 3e5;

    /** The {@code k}th preheat stream: the charge pump to the first cooler is 0, the residue exchanger to the heater the last. */
    public static String preheat(int k) {
        return "crude " + (k + 1);
    }

    static com.wormzjl.icheme.science.flowsheet.Params json(String text) {
        return new com.wormzjl.icheme.science.flowsheet.Params(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
    }

    /** The sized bore of the column's own line {@code name}, m. */
    private static double internal(SheetSizing.Sized sized, String name) {
        var line = sized.lines().get(SheetSizing.member(TOWER, name));
        if (line == null || line.size() == null) throw new IllegalStateException("The " + name + " line has no size: " + sized.lines().keySet());
        return bore(line.size());
    }

    private static Flowsheet.Stream product(String rig, String port) {
        return new Flowsheet.Stream(sheetName(rig), sheetName(rig), new Flowsheet.End(TOWER, port), null, null);
    }

    static com.wormzjl.icheme.science.flowsheet.FlowsheetRun steady(com.wormzjl.icheme.science.flowsheet.FlowsheetRun run, String what) {
        if (run.status() != com.wormzjl.icheme.science.flowsheet.FlowsheetRun.Status.STEADY)
            throw new IllegalStateException("The review plant's sizing " + what + " is " + run.status() + ": " + (run.log().isEmpty() ? "no message" : run.log().getFirst()));
        return run;
    }

    static SheetSizing.SizedUnit require(SheetSizing.Sized sized, String id) {
        var unit = sized.units().get(id);
        if (unit == null || unit.size() == null) throw new IllegalStateException("The sizing gave " + id + " no size: " + (unit == null ? "absent" : offGreen(unit.rating())));
        return unit;
    }

    /** A sized pump's shape: the rig drives a centrifugal casing, built at its sized duty ({@link PumpSizing#built(SheetSizing.SizedUnit)}). */
    static EquipmentShape pump(SheetSizing.SizedUnit unit) {
        if (!(unit.size() instanceof PumpSizing.Size pump)) throw new IllegalStateException("The sized pump is " + unit.size() + ": the rig builds a centrifugal pump");
        var shape = PumpSizing.built(unit);
        if (shape == null) throw new IllegalStateException("The constructor refuses the sized pump " + pump + " at " + PumpSizing.Duty.of(unit.rating()));
        IChemE.LOGGER.info("review_operation sizing pump_duty discharge_m={} rated_m3_h={} head_m={} poles={} speed_rpm={}", shape.diameter(),
                String.format(Locale.ROOT, "%.1f", shape.duty().flow()), String.format(Locale.ROOT, "%.2f", shape.duty().head()), shape.duty().poles(),
                String.format(Locale.ROOT, "%.0f", UnitDesign.designSpeed(shape)));
        return shape;
    }

    /** A sized line's bore, m: its runs as one line of the same area, up to the next 0.05 m, at most the largest bore. */
    public static double bore(com.wormzjl.icheme.science.flowsheet.sizing.LineSizing.Size size) {
        return size.runs() == 1 ? size.bore() : Math.min(PipeSizes.MAX_BORE, Math.ceil(size.bore() * Math.sqrt(size.runs()) * 20 - 1e-9) / 20);
    }

    static String describe(EquipmentShape shape) {
        return String.format(Locale.ROOT, "%s:%.2fx%.1f:support=%d%s", shape.kind(), shape.diameter(), shape.tangentLength(), shape.support(),
                shape.kind() == Kind.EXCHANGER ? ":" + shape.exchangerType() : "");
    }

    static List<String> offGreen(Rating rating) {
        var out = new ArrayList<String>();
        for (var r : rating.readings())
            if (r.lamp() != Lamp.GREEN && r.lamp() != Lamp.NONE)
                out.add(String.format(Locale.ROOT, "%s=%.4g[%.4g..%.4g]:%s", r.limit().name(), r.value(), r.low(), r.high(), r.lamp()));
        return out;
    }

    /**
     * The review plant's rig on the sizes of {@link #sized}: the column at its sized diameter; the condenser's shells in a row
     * north-west of it, the receiver west of them; the reflux pump west of the column; each pumparound's pump and cooler in a
     * row south-west; the boilers in a row east of the column, the cooling tower west of the receiver with its circulation
     * pump south of it ({@link #utilities}); every unit placed by its extent with a {@code gap} between, the box from the extents.
     */
    public static Options review(MaterialCatalog catalog) {
        return review(SizingCache.plant(catalog));
    }

    static Options review(SizedPlant s) {
        var design = ColumnDesign.of(s.input(), new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                java.util.Collections.nCopies(s.input().pumparounds().size(), ColumnComponents.Pump.STANDARD)));
        var column = extent(EquipmentShape.column(design.diameter(), design.trays(), EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(design.diameter())));
        int gap = 7;
        int north = column[4] - gap;
        var e = extent(s.condenser());
        var first = new BlockPos(column[0] - gap - e[1], 0, north - e[5]);
        var condensers = new ArrayList<BlockPos>();
        for (int i = 0; i < s.condensers(); i++) condensers.add(first.offset(0, 0, -i * (e[5] - e[4] + 1 + gap)));
        int depth = s.condensers() * (e[5] - e[4] + 1) + (s.condensers() - 1) * gap;
        // The receiver as the sizing gives it, its saddles high enough for the boot's drain line to clear the ground.
        var drumShape = s.receiver();
        double dd = drumShape.diameter(), dl = drumShape.tangentLength();
        int support = Math.max(RECEIVER_SUPPORT, drumShape.support());
        var receiver = receiver(dd, dl, support);
        // The boot's drain line (three pipes, then its void) runs down from the boot's nozzle: the least support it stands on.
        while (foot(receiver, Role.BOOT_DRAIN) < 0) receiver = receiver(dd, dl, ++support);
        var r = extent(receiver);
        var drumAt = new BlockPos(first.getX() + e[0] - gap - r[1], 0, north - r[5]);
        var p = extent(s.refluxPump());
        var refluxAt = new BlockPos(column[0] - gap - 3 - p[1], 0, column[4] - p[4]);
        var pumps = new ArrayList<BlockPos>();
        var coolers = new ArrayList<BlockPos>();
        int z = column[5] + gap, west = Math.min(drumAt.getX() + r[0], first.getX() + e[0]), south = column[5];
        for (int j = 0; j < s.pumps().size(); j++) {
            var pj = extent(s.pumps().get(j));
            var cj = extent(s.coolers().get(j));
            var pumpAt = new BlockPos(column[0] - gap - pj[1], 0, z - pj[4]);
            var coolerAt = new BlockPos(pumpAt.getX() + pj[0] - 2 * gap - cj[1], 0, z - cj[4]);
            pumps.add(pumpAt);
            coolers.add(coolerAt);
            west = Math.min(west, coolerAt.getX() + cj[0]);
            south = Math.max(south, z + Math.max(cj[5] - cj[4], pj[5] - pj[4]));
            z += Math.max(cj[5] - cj[4], pj[5] - pj[4] + 8) + gap;
        }
        // The crude unit: the charge pump west of the first cooler, the residue exchanger at the end of the coolers' row (the
        // crude runs down the row), the heater south-east of the column, where the tower's feed line can reach it.
        var c0 = extent(s.coolers().getFirst());
        var cp = extent(s.chargePump());
        var chargeAt = new BlockPos(coolers.getFirst().getX() + c0[0] - gap - cp[1], 0, coolers.getFirst().getZ() + c0[4] - cp[4]);
        west = Math.min(west, chargeAt.getX() + cp[0]);
        var cl = extent(s.coolers().getLast());
        // Its shell's outlet is the residue's boundary line, straight out: its saddles high enough for that line to clear the ground.
        var exchanger = standing(s.exchanger(), Role.SHELL_OUTLET);
        var ex = extent(exchanger);
        var exchangerAt = new BlockPos(coolers.getLast().getX() + cl[1] - ex[1], 0, z - ex[4]);
        west = Math.min(west, exchangerAt.getX() + ex[0]);
        south = Math.max(south, z + ex[5] - ex[4]);
        // The desalter lying north to south west of the coolers' row from the cooler it follows on, its north end level with
        // that cooler's; the wash pump west of its north end, where the line from the cooler to the desalter's feed passes.
        var dx = extent(s.desalter());
        int rowWest = exchangerAt.getX() + ex[0];
        for (int j = DESALTER_AFTER; j < coolers.size(); j++) rowWest = Math.min(rowWest, coolers.get(j).getX() + extent(s.coolers().get(j))[0]);
        var after = coolers.get(DESALTER_AFTER);
        var desalterAt = new BlockPos(rowWest - gap - dx[1], 0, after.getZ() + extent(s.coolers().get(DESALTER_AFTER))[4] - dx[4]);
        var wp = extent(s.washPump());
        var washAt = new BlockPos(desalterAt.getX() + dx[0] - gap - wp[1], 0, desalterAt.getZ() + dx[4] - wp[4]);
        // The startup heater west of them, its north end level with the desalter's.
        var sh = extent(s.startupHeater());
        var startupAt = new BlockPos(Math.min(desalterAt.getX() + dx[0], washAt.getX() + wp[0]) - 2 * gap - sh[1], 0, desalterAt.getZ() + dx[4] - sh[4]);
        west = Math.min(west, startupAt.getX() + sh[0]);
        south = Math.max(south, Math.max(desalterAt.getZ() + dx[5], startupAt.getZ() + sh[5]));
        var hx = extent(s.heater());
        var heatersAt = new ArrayList<BlockPos>();
        for (int k = 0; k < s.heaters(); k++) heatersAt.add(new BlockPos(column[1] + 2 * gap - hx[0] + k * (hx[1] - hx[0] + 1 + 2 * gap), 0, column[5] + gap - hx[4]));
        var heaterAt = heatersAt.getLast();
        south = Math.max(south, heaterAt.getZ() + hx[5]);
        int east = Math.max(column[1] + 24, heaterAt.getX() + hx[1] + 12), top = Math.max(Math.max(column[3] + 8, 44), Math.max(hx[3], sh[3]) + 8);
        int northEdge = north - Math.max(depth, r[5] - r[4]) - 16;
        // The test world's own utilities (batch 2026-12-10-test-world-utilities, WP2), clear of the spawn and the control yard
        // north of the box: the boilers in a row east of the column, near its steam nozzle, between it and the heaters' row; the
        // tower west of the receiver, its north wall level with the receiver's north end, the circulation pump south of its
        // basin outlet, the condenser's tube nozzles a short loop away.
        var u = utilities(s);
        var bx = extent(u.boiler());
        var boilersAt = new ArrayList<BlockPos>();
        for (int k = 0; k < u.boilersAt().size(); k++)
            boilersAt.add(new BlockPos(column[1] + 2 * gap - bx[0] + k * (bx[1] - bx[0] + 1 + 2 * gap), 0, column[5] - bx[5]));
        var tx = extent(u.tower());
        var px = extent(u.pump());
        // D15 (batch 2026-12-10-test-world-utilities): the circulation pump's suction is flooded, as a real circulating pump's.
        // The tower stands on a plinth so its basin outlet is level with the pump's suction: a straight, level suction line,
        // and the pump's eye under the basin's lowest operating water (its level-low share of the level). The sized pump's eye
        // stands 4.5 m up, so the tower stands 4 m up; on the floor the eye stood 3.5 m over the water, and the pump read
        // CAVITATION at a sigma of 3.71 (5.53 raised).
        var outlet = shapePort(u.tower(), Role.COLD_WATER_OUTLET);
        var suction = shapePort(u.pump(), Role.SUCTION);
        int raise = suction.cell().y() + suction.dy() - outlet.cell().y() - outlet.dy();
        double eye = suction.cell().y() + .5, lowest = raise + com.wormzjl.icheme.science.fluid.network.BoilerLaws.LEVEL_LOW_SHARE
                * com.wormzjl.icheme.science.fluid.network.CoolingTower.BASIN_DEPTH;
        if (raise < 0 || eye >= lowest)
            throw new IllegalStateException("The circulation pump's eye at " + eye + " m is not under the basin's lowest operating water at " + lowest + " m");
        var towerAt = new BlockPos(Math.min(drumAt.getX() + r[0], first.getX() + e[0]) - gap - tx[1], raise, drumAt.getZ() + r[4] - tx[4]);
        var pumpAt = new BlockPos(towerAt.getX() + (tx[0] + tx[1]) / 2 - (px[0] + px[1]) / 2, 0, towerAt.getZ() + tx[5] + gap - px[4]);
        var utilities = new Utilities(u.boiler(), boilersAt, u.feedwaterBore(), u.fuelBore(), u.tower(), towerAt, u.pump(), pumpAt, u.circulation(), u.condenserWater(),
                u.makeupBore(), u.blowdownBore(), u.boilerBlowdownBore());
        west = Math.min(west, towerAt.getX() + tx[0]);
        northEdge = Math.min(northEdge, towerAt.getZ() + tx[4] - 16);
        east = Math.max(east, boilersAt.getLast().getX() + bx[1] + 12);
        south = Math.max(south, pumpAt.getZ() + px[5]);
        top = Math.max(top, Math.max(bx[3], raise + tx[3]) + 8);
        var layout = new Layout(condensers, List.of(), drumAt, dd, dl, support, refluxAt, pumps, coolers, null, Layout.REVIEW.corner(),
                new BlockPos(west - 12, 0, northEdge), new BlockPos(east, top, south + 16));
        var bores = new LinkedHashMap<>(s.bores());
        double crude = bores.remove(CRUDE), steam = bores.remove("steam1"), washBore = bores.remove(WASH_WATER);
        bores.keySet().removeIf(k -> k.startsWith("steam"));
        // The steam header at the boilers' sized steam lines' bore; the tower loop at the sheet's loop's (its internal line).
        var lineBores = new LinkedHashMap<>(s.lines());
        lineBores.put(STEAM_HEADER, s.utilities().headerBore());
        var desalting = new Desalting(s.desalter(), desalterAt, s.washPump(), washAt, washBore, s.startupHeater(), startupAt, s.startupFuelBore());
        var preheat = new Preheat(s.chargePump(), chargeAt, exchanger, exchangerAt, s.heater(), heatersAt, crude, s.fuelBore(), s.chargeSetFlow(), desalting);
        IChemE.LOGGER.info("review_operation sizing layout condensers={} drum={} support={} reflux_pump={} pumps={} coolers={} charge_pump={} exchanger={} heater={} desalter={} wash_pump={} startup_heater={} boilers={} tower={} circulation_pump={} below={} above={}",
                condensers, drumAt.toShortString(), support, refluxAt.toShortString(), pumps, coolers, chargeAt.toShortString(), exchangerAt.toShortString(), heatersAt,
                desalterAt.toShortString(), washAt.toShortString(), startupAt.toShortString(), boilersAt, towerAt.toShortString(), pumpAt.toShortString(),
                layout.below().toShortString(), layout.above().toShortString());
        // The tower's feed line is the charge line out of the heater. The pumps turn on motors fed with FE (the flag after the two
        // zeros; owner, 2026-12-01: no creative motor), each wired to a power source in the drive step (Rig#motorsWired).
        // D18 (batch 2026-12-10-test-world-utilities): the world column is designed on the steam its boilers deliver, as the
        // sheet is (D8): the bundled preset with its steam rows at the sized input's, which the rig then scales and sets at
        // the sized diameter (the sized input itself, rebuilt). On the preset's own 533.15 K its start table was built on
        // steam 116 K hotter than it gets, and the first composition solve after it could stall.
        double delivered = s.input().steamFeeds().getFirst().temperatureKelvin();
        java.util.function.Function<MaterialCatalog, V3ColumnInput> designed = c -> delivered(
                com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(c.presets().column(c.presets().network().defaultColumnPreset()), c), delivered);
        return new Options(SIZED_SCALE, designed, ColumnComponents.Condenser.EXCHANGER, s.condenser(), null, s.coolers().getFirst(), null, s.lines().get(CHARGE), steam, 0, 0, true, false, layout,
                s.diameter(), s.refluxPump(), s.pumps(), s.coolers(), bores, lineBores, BEND_COST, preheat, s.designSpecs(), utilities, null);
    }

    /**
     * The test world's utilities on the sized sheet's sizes ({@link SizedUtilities}), their places left at the origin for {@link
     * #review(SizedPlant)}. The makeup line is the larger of its sized bore and {@link #MAKEUP_BORE}: the sheet sizes it for the
     * steady makeup, and the world fills the empty basin through it first.
     */
    static Utilities utilities(SizedPlant s) {
        var u = s.utilities();
        var origins = new ArrayList<BlockPos>();
        for (int k = 0; k < u.boilers(); k++) origins.add(BlockPos.ZERO);
        double makeup = Math.max(u.makeupBore(), MAKEUP_BORE);
        IChemE.LOGGER.info("review_operation sizing world_utilities makeup_bore={} sized_makeup_bore={}", makeup, u.makeupBore());
        return new Utilities(u.boiler(), origins, u.feedwaterBore(), u.fuelBore(), u.tower(), BlockPos.ZERO, u.pump(), BlockPos.ZERO, u.circulationVolume(), u.circulation(),
                makeup, u.towerBlowdownBore(), u.boilerBlowdownBore());
    }

    public static final class Rig {
        public final PlantBuilder plant;
        public final Options options;
        public final List<BlockPos> sinks = new ArrayList<>();
        /** The feed's generator; the steam's and the condenser water's generators, each null where the plant makes its own ({@link Options#utilities}). */
        public BlockPos feed, steam, water;
        /** The plant's own utilities ({@link Options#utilities}): the shell boilers, the cooling tower and its circulation pump, or empty and null. */
        public final List<Vessel> boilers = new ArrayList<>();
        public Vessel tower, cwPump;
        /** Each boiler's feedwater and fuel gas generators, in {@link #boilers}' order; the tower's makeup generator, or null. */
        public final List<BlockPos> feedwater = new ArrayList<>(), boilerFuels = new ArrayList<>();
        public BlockPos makeup;
        /** The open end of the column's steam line, where the boilers' header joins it, or null. */
        public BlockPos steamLine;
        /** Each pumparound cooler's cooling-water generator (W4). */
        public final List<BlockPos> coolingWater = new ArrayList<>();
        /** Every water-cooled condenser unit's generator (the exchanger's shells, or the trim's), {@link #water} the first. */
        public final List<BlockPos> condenserWater = new ArrayList<>();
        /** The kettle's hot utility's generator, or null. */
        public BlockPos heating;
        /** The crude unit's fired heaters in parallel and their fuel gas generators ({@link Options#preheat}), {@code heater} the first or null. */
        public final List<Vessel> heaters = new ArrayList<>();
        public final List<BlockPos> fuels = new ArrayList<>();
        public Vessel heater;
        /** The charge pump ({@link Options#preheat}), or null; its drive regulates its discharge pressure with a desalter, else its flow ({@link #holdCharge}). */
        public Vessel chargePump;
        /** The vacuum pump on the receiver of a column under vacuum ({@link Options#vacuum}), or its steam ejector and the motive steam's generator, or null; every other pump its products leave through, by the product line's name. */
        public Vessel vacuumPump, ejector;
        public BlockPos motive;
        /** The unit's own Control station, or null (the crude unit's stands in the control yard): cabled at the end of its settings. */
        @Nullable UnitStation station;
        public final java.util.Map<String, Vessel> productPumps = new java.util.LinkedHashMap<>();
        /** The crude-to-residue exchanger at the end of the preheat train, or null without preheat. */
        public Vessel residueExchanger;
        /** The desalter and the wash pump ({@link Preheat#desalting}), or null; the wash pump's drive regulates its discharge pressure as the charge pump's ({@link #holdCharge}). */
        public Vessel desalter, washPump;
        /** The wash water's generator, or null. */
        public BlockPos wash;
        /** The startup heater ahead of the desalter (fired to {@link #STARTUP_OUTLET}, out once the crude comes hotter) and its fuel gas generator (one of {@link #fuels}), or null. */
        public Vessel startupHeater;
        public BlockPos startupFuel;
        /** The charge pump's and wash pump's check ({@link #chargeCheck}): why the first that fails does not hold, or null while both hold. */
        public String chargeFault;
        /** The online tick of the first report at which the charge pump's mass flow is above zero, or -1 before it. */
        public long chargeFlowing = -1;
        /** Whether {@link #chargeCheck} has made its check. */
        public boolean chargeChecked;
        /** The online ticks after the charge pump's first flow before its check: at least 6 of its drive's decisions (about 100 ticks each). */
        public static final long CHARGE_TICKS = 800;
        /** The shutoff valves beyond the boundary valves, each with its axis ({@link Options#shutoffs}), and which line each is on. */
        public final java.util.Map<BlockPos, Direction> shutoffs = new java.util.LinkedHashMap<>();
        public final java.util.Map<String, BlockPos> lines = new java.util.LinkedHashMap<>();
        /** Each boundary line's end (its generator or void) by its name, the distillate's void with them. */
        public final java.util.Map<String, BlockPos> ends = new java.util.LinkedHashMap<>();
        /**
         * The laid paths of each internal line by its name: {@code overhead} (the column to the condenser and on to the receiver,
         * every further shell's branches), {@code receiver out} (to the reflux pump), {@code reflux} (the pump's discharge to the
         * column), {@code paN draw} (to the pump), {@code paN return} (the pump through the cooler back to the column).
         */
        public final java.util.Map<String, List<List<BlockPos>>> routes = new java.util.LinkedHashMap<>();
        /** Each utility line's generator and void by its internal line's name ({@link #water(Vessel, BlockState, BlockState, String, String)}). */
        public final java.util.Map<BlockPos, String> utilities = new java.util.LinkedHashMap<>();
        /** The bore each internal line was laid at by {@link #finish} ({@link Options#lineBores}, within its nozzles'), m. */
        public final java.util.Map<String, Double> laidBores = new java.util.LinkedHashMap<>();
        /** The units as placed: the condenser's, the trim's, the receiver, the pumps (the reflux pump first), the coolers, the kettle. */
        public final List<Vessel> condensers = new ArrayList<>(), trims = new ArrayList<>(), pumps = new ArrayList<>(), coolers = new ArrayList<>(), motors = new ArrayList<>();
        /** The sized plant's motors' power sources, one a motor in {@link #motors}' order; empty where the plant wires none. A unit whose terminal box its shell encloses follows them. */
        public final List<BlockPos> motorSources = new ArrayList<>();
        /** What each of {@link #motorSources} feeds through a power cable: the motors, then such units ({@link #power}). */
        private final List<Vessel> cabled = new ArrayList<>();
        private boolean motorsWired;
        private boolean columnDriveCablesLaid;
        public Vessel kettle;
        /** The feed line's last pipe where the feed comes from upstream units the caller builds ({@link #layout(boolean)}). */
        public BlockPos feedLine;
        /** The kettle's product line's last pipe where the caller's units take it ({@link #layout(boolean, boolean, boolean)}), else null. */
        public @Nullable BlockPos kettleLine;
        /** Whether the receiver's gas leaves by a pipe ({@link #offgasLine}) for the caller to pipe on, not to a void over the receiver: set before the layout, of a column at pressure. */
        public boolean openOffgas;
        /** That pipe, the line's last; null without one. */
        public @Nullable BlockPos offgasLine;
        /** Whether the receiver's water leaves by a pipe ({@link #waterLine}) for the caller to pipe on, not to a void: set before the layout. */
        public boolean openWater;
        /** That pipe, the line's last; null without one. */
        public @Nullable BlockPos waterLine;
        /** Whether the bottoms of a column without a kettle leave by a pipe ({@link #bottomsLine}) for the caller to pipe on, not to a void: set before the layout. */
        public boolean openBottoms;
        /** That line's last pipe, else null. */
        public @Nullable BlockPos bottomsLine;
        /** Whether the side draws leave by pipes ({@link #drawLines}) for the caller to pipe on, not to voids beside the column: set before the layout. */
        public boolean openDraws;
        /** Those lines' last pipes, in the draws' order. */
        public final List<BlockPos> drawLines = new ArrayList<>();
        /** The least skirt the column stands on, m, where its caller's lines ask for more than its own outlet's: set before the layout. */
        public int skirt;
        /** What the column and its overhead (condenser, trim, receiver, reflux pump) are made of, set before the layout; null, as the plant's other vessels. */
        public @Nullable Metallurgy overhead;
        public V3ColumnInput input;
        public ColumnDesign design;

        /** The origins of the pieces the column's assembly takes in: on a Control station's sheet they are on the column's tile. */
        List<BlockPos> members() {
            var out = new ArrayList<BlockPos>();
            for (var vessels : List.of(condensers, trims, pumps, coolers)) for (var vessel : vessels) out.add(vessel.origin());
            for (var vessel : new Vessel[]{plant.drum, kettle}) if (vessel != null) out.add(vessel.origin());
            return out;
        }

        public Rig(PlantBuilder plant) {
            this(plant, Options.REVIEW);
        }

        public Rig(PlantBuilder plant, Options options) {
            this.plant = plant;
            this.options = options;
            if (plant.services == null) plant.services = options.vacuum() != null ? Service::vacuum : Service::crude;
        }

        /** The plant, its valves and its supplies: {@link #layout(boolean)}, then {@link #finish()}. */
        public void build() {
            layout(false);
            finish();
        }

        /**
         * The plant, west to east: the overhead train (north: condenser, [trim,] receiver, reflux pump) and the pumparound
         * loops (south: a pump, then an exchanger's shell) on the column's west, where its reflux and pumparound nozzles
         * face; the column; its side draws and its steam to the east; a kettle where the design has one. Boundary lines
         * first, straight out of their nozzles; then the lines between units, each the shortest that touches no other line.
         * {@code openFeed}: the feed line ends at a pipe ({@link #feedLine}) for the caller to feed, else at a generator.
         */
        public void layout(boolean openFeed) {
            layout(openFeed, false);
        }

        /**
         * {@link #layout(boolean)}; {@code wired}: a column with no preheat train and no vacuum pump has its motors' power laid
         * too ({@link #motorsWired}), as those have, and its reflux drive prepared ({@link #prepareColumnDrives}). Else its
         * caller wires them.
         */
        public void layout(boolean openFeed, boolean wired) {
            layout(openFeed, wired, false);
        }

        /**
         * {@link #layout(boolean, boolean)}; {@code openKettle}: what the kettle gives leaves by a pipe ({@link #kettleLine}) for the caller to pipe on, and the caller heats its
         * tubes; else it goes to a void, and water from a generator heats it.
         */
        public void layout(boolean openFeed, boolean wired, boolean openKettle) {
            plant.hold();
            plant.bendCost = options.bendCost();
            MaterialCatalog catalog = MaterialRuntime.active();
            var base = options.design() == null ? com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(catalog.presets().column(catalog.presets().network().defaultColumnPreset()), catalog) : options.design().apply(catalog);
            input = scaled(base, options.scale());
            if (options.diameter() != null) input = withDiameter(input, options.diameter());
            var layout = options.layout();
            int pumparounds = input.pumparounds().size();
            // The blueprint asks for the configuration of the exchangers the rig places (a sized shell may be crossflow).
            var coolerTypes = new ArrayList<com.wormzjl.icheme.science.equipment.ExchangerType>();
            for (int j = 0; j < pumparounds; j++) coolerTypes.add(type(options.coolerUnit(j)));
            var choices = new ColumnComponents.Choices(options.condenser(), ColumnComponents.Pump.STANDARD, java.util.Collections.nCopies(pumparounds, ColumnComponents.Pump.STANDARD),
                    new ColumnComponents.Units(layout.condenser().size(), 1, java.util.Collections.nCopies(pumparounds, 1), Math.max(1, layout.trim().size())),
                    new ColumnComponents.Exchangers(type(options.condenserUnit()), options.trimUnit() == null ? com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD : type(options.trimUnit()), coolerTypes));
            var vacuum = options.vacuum();
            choices = choices.withCondensate(com.wormzjl.icheme.science.equipment.Condensate.of(input));
            if (vacuum != null) choices = choices.withVacuum(vacuum.kind());
            var placedDesign = ColumnDesign.of(input, choices);
            design = new ColumnDesign(placedDesign.trays().withDesignSpecs(options.designSpecs()), placedDesign.diameter());
            var shape = EquipmentShape.column(design.diameter(), design.trays(), EquipmentShape.Heading.NORTH,
                    options.vacuum() == null ? Math.max(skirt, EquipmentShape.minimumSkirt(design.diameter())) : options.vacuum().skirt());
            // A column that returns all of its condensate has neither a distillate nor a water outlet.
            boolean parts = design.components().overhead().parts();
            ColumnDesign.misfit(shape).ifPresent(reason -> {
                throw new IllegalStateException(reason);
            });
            var others = plant.material;
            if (overhead != null) plant.material = overhead;
            var column = plant.column = plant.place(shape, 0, 0, 0);
            for (var at : layout.condenser()) condensers.add(plant.place(options.condenserUnit(), at.getX(), at.getY(), at.getZ()));
            for (var at : layout.trim()) trims.add(plant.place(java.util.Objects.requireNonNull(options.trimUnit()), at.getX(), at.getY(), at.getZ()));
            double dd = layout.drumDiameter(), dl = layout.drumLength();
            var drum = plant.drum = plant.place(receiver(dd, dl, layout.drumSupport(), parts), layout.drum().getX(), layout.drum().getY(), layout.drum().getZ());
            var refluxPump = plant.place(options.refluxPumpUnit() != null ? options.refluxPumpUnit() : PlantBuilder.unit(Kind.PUMP),
                    layout.refluxPump().getX(), layout.refluxPump().getY(), layout.refluxPump().getZ());
            plant.material = others;
            pumps.add(refluxPump);
            var paPumps = new ArrayList<Vessel>();
            for (int j = 0; j < pumparounds; j++) {
                var p = layout.pumps().get(j);
                var c = layout.coolers().get(j);
                paPumps.add(plant.place(options.pumpUnit(j), p.getX(), p.getY(), p.getZ()));
                coolers.add(plant.place(options.coolerUnit(j), c.getX(), c.getY(), c.getZ()));
            }
            pumps.addAll(paPumps);
            var preheat = options.preheat();
            Vessel chargePump = null, exchanger = null;
            if (preheat != null) {
                chargePump = plant.place(preheat.chargePump(), preheat.chargePumpAt().getX(), 0, preheat.chargePumpAt().getZ());
                this.chargePump = chargePump;
                exchanger = residueExchanger = plant.place(preheat.exchanger(), preheat.exchangerAt().getX(), 0, preheat.exchangerAt().getZ());
                for (var at : preheat.heatersAt()) heaters.add(plant.place(preheat.heater(), at.getX(), 0, at.getZ()));
                heater = heaters.getFirst();
                pumps.add(chargePump);
                var d = preheat.desalting();
                if (d != null) {
                    desalter = plant.place(d.desalter(), d.desalterAt().getX(), 0, d.desalterAt().getZ());
                    washPump = plant.place(d.washPump(), d.washPumpAt().getX(), 0, d.washPumpAt().getZ());
                    startupHeater = plant.place(d.startupHeater(), d.startupHeaterAt().getX(), 0, d.startupHeaterAt().getZ());
                }
            }
            if (vacuum != null) {
                if (preheat != null || !options.motors()) throw new IllegalStateException("A column under vacuum has its own charge pump and heater, and its motors on FE");
                chargePump = this.chargePump = vacuum.chargePump().place(plant);
                for (var h : vacuum.heaters()) heaters.add(h.place(plant));
                heater = heaters.getFirst();
                pumps.add(chargePump);
                if (vacuum.kind().pump()) vacuumPump = vacuum.holder().place(plant);
                else ejector = vacuum.holder().place(plant);
                vacuum.productPumps().forEach((name, unit) -> productPumps.put(name, unit.place(plant)));
            }
            if (design.components().kettle()) {
                var k = java.util.Objects.requireNonNull(layout.kettle(), "the design has a kettle: the layout places it");
                kettle = plant.place(java.util.Objects.requireNonNull(options.kettleUnit()), k.getX(), k.getY(), k.getZ());
            }
            // The plant's own utilities (WP2 of batch 2026-12-10-test-world-utilities): the boilers, the tower, its pump.
            var utilities = options.utilities();
            if (utilities != null) {
                if (preheat == null || !options.motors() || input.steamFeeds().size() != 1)
                    throw new IllegalStateException("The utilities serve a sized crude unit with motors on FE and one steam line");
                for (var at : utilities.boilersAt()) boilers.add(plant.place(utilities.boiler(), at.getX(), 0, at.getZ()));
                tower = plant.place(utilities.tower(), utilities.towerAt().getX(), utilities.towerAt().getY(), utilities.towerAt().getZ());
                plant.plinth(tower);
                cwPump = plant.place(utilities.pump(), utilities.pumpAt().getX(), 0, utilities.pumpAt().getZ());
            }
            // A motor on FE beyond each pump's coupling (stage 5), before the lines, which go round it; the circulation pump's
            // last, so the motors stay in driven()'s order (its source follows them, Rig#motorsWired).
            if (options.motors()) for (var pump : driven()) motors.add(plant.motor(pump));
            if (cwPump != null) motors.add(plant.motor(cwPump));
            if (vacuumPump != null) {
                // A vacuum pump's motor on the most its curve takes, at its own speed.
                var law = UnitDesign.vacuumPump(vacuumPump.shape());
                motors.add(plant.motor(vacuumPump, com.wormzjl.icheme.science.machine.Motor.ratingFor(1.2 * law.maximumShaftPower()) / 1000, law.ratedSpeed() > 2000 ? 2 : law.ratedSpeed() > 1200 ? 4 : 6, law.ratedSpeed()));
            }

            // Boundary lines: the feed and steam valves point at the column, the products' away from it.
            var generator = ModBlocks.FLUID_GENERATOR.get().defaultBlockState();
            var sink = ModBlocks.FLUID_VOID.get().defaultBlockState();
            if (openFeed || preheat != null || vacuum != null) feedLine = line(column, Role.FEED, 0, false, null, "feed");
            else feed = line(column, Role.FEED, 0, false, generator, "feed");
            BlockPos bottomsLine = null;
            if (preheat != null) {
                // The crude's supply into the charge pump and the heater's fuel gas: no valve of the plant's on either (the
                // pump draws what the tower's feed valve passes; the burners' own valve meters the fuel).
                feed = supplyLine(chargePump, Role.SUCTION, generator, CRUDE);
                for (int k = 0; k < heaters.size(); k++) fuels.add(supplyLine(heaters.get(k), Role.FUEL, generator, "fuel" + (k + 1)));
                // The bottoms to the residue exchanger's shell, the residue out of it to its void.
                bottomsLine = line(column, Role.BOTTOMS, 0, true, null, BOTTOMS);
                sinks.add(line(exchanger, Role.SHELL_OUTLET, 0, true, sink, RESIDUE));
                // The sized plant's motors (owner, 2026-12-01: motors on FE, no creative motor): a motor's terminal box stands
                // inside its shell, so each gets a source nearby and a power cable to its socket ({@link #motorsWired}).
                for (var m : motors) cabled(m);
                for (var h : heaters) power(h);
                // The desalter: fresh water into the wash pump, the brine out to its void, FE at its transformer's terminal box
                // (every terminal feeds the one store, the field's).
                if (desalter != null) {
                    wash = supplyLine(washPump, Role.SUCTION, generator, WASH_WATER);
                    // The brine line runs straight to its void: V-101's own interface valve works it (batch
                    // 2026-11-24-test-world-desalter, D4), as its own pressure valve works the desalted crude's outlet.
                    sinks.add(line(desalter, Role.BOOT_DRAIN, 0, true, sink, BRINE, false));
                    power(desalter);
                    startupFuel = supplyLine(startupHeater, Role.FUEL, generator, "fuel startup");
                    fuels.add(startupFuel);
                    power(startupHeater);
                }
            }
            if (vacuum != null) {
                // The residue into the charge pump and the heater's fuel gas, as the crude unit's; each product out of its own
                // pump, the off gas out of the vacuum pump: the boundary valves stand on the pumps' discharges. Behind an ejector
                // the receiver's gas and water leave it straight, and the motive steam comes in through a valve of its own.
                feed = supplyLine(chargePump, Role.SUCTION, generator, VacuumUnitPlant.FEED);
                for (int k = 0; k < heaters.size(); k++) fuels.add(supplyLine(heaters.get(k), Role.FUEL, generator, "fuel" + (k + 1)));
                for (var m : motors) cabled(m);
                for (var h : heaters) power(h);
                for (var p : productPumps.entrySet()) sinks.add(line(p.getValue(), Role.DISCHARGE, 0, true, sink, p.getKey()));
                sinks.add(vacuumPump != null ? line(vacuumPump, Role.DISCHARGE, 0, true, sink, "offgas") : line(drum, Role.VAPOUR_OUTLET, 0, true, sink, "offgas"));
                if (!productPumps.containsKey("water")) sinks.add(line(drum, Role.BOOT_DRAIN, 0, true, sink, "water"));
                if (ejector != null) motive = line(ejector, Role.MOTIVE, 0, false, generator, "motive");
            }
            // The steam: from a generator, or with the plant's own boilers an open end their header joins (laid with the units' lines).
            if (utilities != null) steamLine = line(column, Role.STEAM, 0, false, null, "steam1");
            else for (int s = 0; s < input.steamFeeds().size(); s++) {
                var at = line(column, Role.STEAM, s, false, generator, "steam" + (s + 1));
                if (s == 0) steam = at;
            }
            if (utilities != null) {
                // Each boiler: boiler water and methane in with no valve of the plant's (the unit's ports meter both), its
                // blowdown straight out to a void (its own control valve works it). The tower: its makeup in the same way,
                // its blowdown out to a void, FE at its fans' terminal.
                for (int k = 0; k < boilers.size(); k++) {
                    var b = boilers.get(k);
                    feedwater.add(supplyLine(b, Role.FEEDWATER, generator, "boiler" + (k + 1) + " feedwater"));
                    boilerFuels.add(supplyLine(b, Role.FUEL, generator, "boiler" + (k + 1) + " fuel"));
                    sinks.add(line(b, Role.DRAIN, 0, true, sink, "boiler" + (k + 1) + " blowdown", false));
                }
                makeup = supplyLine(tower, Role.WATER, generator, "makeup");
                sinks.add(line(tower, Role.BLOWDOWN, 0, true, sink, "tower blowdown", false));
                power(tower);
            }
            if (wired && preheat == null && vacuum == null) for (var m : motors) cabled(m);
            if (vacuum == null) for (int j = 0; j < input.sideDraws().size(); j++) {
                if (openDraws) drawLines.add(line(column, Role.DRAW, j, true, null, "draw" + (j + 1)));
                else sinks.add(line(column, Role.DRAW, j, true, sink, "draw" + (j + 1)));
            }
            if (openKettle) kettleLine = line(java.util.Objects.requireNonNull(kettle, "the design has no kettle"), Role.LIQUID_OUTLET, 0, true, null, BOTTOMS);
            else if (openBottoms) this.bottomsLine = line(column, Role.BOTTOMS, 0, true, null, BOTTOMS);
            else if (preheat == null && vacuum == null) sinks.add(kettle == null ? line(column, Role.BOTTOMS, 0, true, sink, "bottoms") : line(kettle, Role.LIQUID_OUTLET, 0, true, sink, "bottoms"));
            if (vacuum == null) {
                if (openOffgas) offgasLine = line(drum, Role.VAPOUR_OUTLET, 0, true, null, "offgas");
                else sinks.add(line(drum, Role.VAPOUR_OUTLET, 0, true, sink, "offgas"));
                if (openWater) waterLine = line(drum, Role.BOOT_DRAIN, 0, true, null, "water");
                else if (parts) sinks.add(line(drum, Role.BOOT_DRAIN, 0, true, sink, "water"));
            }
            // The condenser's water: a generator into its tubes, out into a void (the trim's, with air then water).
            // With the plant's own tower, its loop runs through the tubes instead (laid with the units' lines, layLoop).
            var cooled = cooled();
            if (utilities == null) for (int i = 0; i < cooled.size(); i++) condenserWater.add(water(cooled.get(i), generator, sink, i == 0 ? "trim" : "trim" + (i + 1), CONDENSER_WATER));
            water = condenserWater.isEmpty() ? null : condenserWater.getFirst();
            // Each pumparound cooler's water the same way (W4: the column owes it the pumparound's duty; without it the column
            // reads LIMITED: pumparound).
            if (preheat == null) for (int j = 0; j < coolers.size(); j++) coolingWater.add(water(coolers.get(j), generator, sink, "pa" + (j + 1), "pa" + (j + 1) + " water"));
            if (kettle != null && !openKettle) heating = water(kettle, generator, sink, "heating", "heating");

            // The overhead: column, condenser (an air cooler's process side, then the trim's shell, or an exchanger's shell),
            // receiver, reflux pump, the distillate's tee, the reflux back.
            if (options.condenser() == ColumnComponents.Condenser.EXCHANGER) {
                // An ejector stands on it, before the condenser.
                if (ejector != null) laid("overhead", plant.route(PlantBuilder.front(column, Role.VAPOUR_OUTLET), PlantBuilder.front(ejector, Role.SUCTION)));
                var in = laid("overhead", plant.route(ejector != null ? PlantBuilder.front(ejector, Role.DISCHARGE) : PlantBuilder.front(column, Role.VAPOUR_OUTLET), PlantBuilder.front(condensers.getFirst(), Role.SHELL_INLET)));
                var out = laid("overhead", plant.route(PlantBuilder.front(condensers.getFirst(), Role.SHELL_OUTLET), PlantBuilder.front(drum, Role.SIDE)));
                // Every further shell in parallel with the first, as an air cooler's banks.
                for (var shell : condensers.subList(1, condensers.size())) {
                    laid("overhead", plant.join(in, PlantBuilder.front(shell, Role.SHELL_INLET)));
                    laid("overhead", plant.join(out, PlantBuilder.front(shell, Role.SHELL_OUTLET)));
                }
            } else {
                var in = plant.route(PlantBuilder.front(column, Role.VAPOUR_OUTLET), PlantBuilder.front(condensers.getFirst(), Role.PROCESS_INLET));
                var out = trims.isEmpty() ? plant.route(PlantBuilder.front(condensers.getFirst(), Role.PROCESS_OUTLET), PlantBuilder.front(drum, Role.SIDE))
                        : plant.route(PlantBuilder.front(condensers.getFirst(), Role.PROCESS_OUTLET), PlantBuilder.front(trims.getFirst(), Role.SHELL_INLET));
                if (!trims.isEmpty()) plant.route(PlantBuilder.front(trims.getFirst(), Role.SHELL_OUTLET), PlantBuilder.front(drum, Role.SIDE));
                // Every further bank in parallel with the first: its inlet off the overhead line, its outlet onto the first's.
                for (var bank : condensers.subList(1, condensers.size())) {
                    plant.join(in, PlantBuilder.front(bank, Role.PROCESS_INLET));
                    plant.join(out, PlantBuilder.front(bank, Role.PROCESS_OUTLET));
                }
            }
            laid("receiver out", plant.route(PlantBuilder.front(drum, Role.LIQUID_OUTLET), PlantBuilder.front(refluxPump, Role.SUCTION)));
            var reflux = laid("reflux", plant.route(PlantBuilder.front(refluxPump, Role.DISCHARGE), front(column, Role.REFLUX, 0)));
            var before = new HashSet<>(plant.devices);
            if (parts) plant.tee(reflux);
            else plant.refluxValve(reflux);
            plant.paint("distillate", plant.devices.stream().filter(at -> !before.contains(at)).toList());
            // The tee's branch ends at a tank: the distillate leaves to a void instead.
            for (var at : new ArrayList<>(plant.devices))
                if (!before.contains(at) && plant.level.getBlockState(at).is(ModBlocks.FLUID_RESERVOIR.get())) {
                    plant.level.setBlock(at, sink, Block.UPDATE_ALL);
                    sinks.add(at);
                    lines.put("distillate", at);
                    ends.put("distillate", at);
                }
            // Each pumparound: drawn through its pump and its exchanger's shell, back two trays up; the lowest first, the upper ones around it.
            for (int j = pumparounds - 1; j >= 0; j--) {
                laid("pa" + (j + 1) + " draw", plant.route(front(column, Role.PUMPAROUND_DRAW, j), PlantBuilder.front(paPumps.get(j), Role.SUCTION)));
                laid("pa" + (j + 1) + " return", plant.route(PlantBuilder.front(paPumps.get(j), Role.DISCHARGE), PlantBuilder.front(coolers.get(j), Role.SHELL_INLET)));
                laid("pa" + (j + 1) + " return", plant.route(PlantBuilder.front(coolers.get(j), Role.SHELL_OUTLET), front(column, Role.RETURN, j)));
            }
            // The reboiler: the bottoms into the kettle, its vapour back under the bottom tray.
            if (kettle != null) {
                plant.route(PlantBuilder.front(column, Role.BOTTOMS), PlantBuilder.front(kettle, Role.FEED));
                plant.route(PlantBuilder.front(kettle, Role.VAPOUR_OUTLET), PlantBuilder.front(column, Role.VAPOUR_RETURN));
            }
            if (preheat != null) layPreheat(chargePump, exchanger, bottomsLine);
            if (vacuum != null) layVacuum();
            if (utilities != null) {
                laySteam();
                layLoop();
            }
        }

        /** The water-cooled condenser units: the exchanger's shells, or the trim's behind an air cooler; none for an air cooler alone. */
        private List<Vessel> cooled() {
            return options.condenser() == ColumnComponents.Condenser.AIR_THEN_WATER ? trims : options.condenser() == ColumnComponents.Condenser.EXCHANGER ? condensers : List.of();
        }

        /**
         * The steam header ({@link #STEAM_HEADER}): the first boiler's steam outlet to the open end of the column's steam line
         * ({@link #steamLine}), each further boiler's onto it. The column's steam valve stays on its line.
         */
        private void laySteam() {
            var header = laid(STEAM_HEADER, toOpen(PlantBuilder.front(boilers.getFirst(), Role.VAPOUR_OUTLET), steamLine, out(plant.column, Role.STEAM, 0)));
            for (var b : boilers.subList(1, boilers.size())) laid(STEAM_HEADER, plant.join(header, PlantBuilder.front(b, Role.VAPOUR_OUTLET)));
        }

        /**
         * The tower loop ({@link #CONDENSER_WATER}): the basin's outlet to the circulation pump's suction, its discharge into the
         * first condenser unit's tubes (each further unit's inlet off that line, in parallel), the first unit's tube outlet to the
         * tower's spray inlet (each further unit's outlet onto it). The loop has no valve: the pump's drive holds its flow.
         */
        private void layLoop() {
            var cooled = cooled();
            if (cooled.isEmpty()) throw new IllegalStateException("The tower loop has no water-cooled condenser unit");
            laid(CONDENSER_WATER, plant.route(PlantBuilder.front(tower, Role.COLD_WATER_OUTLET), PlantBuilder.front(cwPump, Role.SUCTION)));
            var supply = laid(CONDENSER_WATER, plant.route(PlantBuilder.front(cwPump, Role.DISCHARGE), PlantBuilder.front(cooled.getFirst(), Role.TUBE_INLET)));
            var back = laid(CONDENSER_WATER, plant.route(PlantBuilder.front(cooled.getFirst(), Role.TUBE_OUTLET), PlantBuilder.front(tower, Role.HOT_WATER_INLET)));
            for (var unit : cooled.subList(1, cooled.size())) {
                laid(CONDENSER_WATER, plant.join(supply, PlantBuilder.front(unit, Role.TUBE_INLET)));
                laid(CONDENSER_WATER, plant.join(back, PlantBuilder.front(unit, Role.TUBE_OUTLET)));
            }
        }

        /**
         * The crude unit's lines (owner, 2026-11-17), each a laid path under its sheet stream's name: the charge pump into the
         * first pumparound cooler's tubes, cooler to cooler down the row, the last into the residue exchanger's tubes, out to the
         * heater's convection coil; the convection coil's outlet into both radiant passes, both passes' outlets onto the tower's
         * feed line ({@code charge}); the bottoms line into the exchanger's shell.
         */
        public void layPreheat(Vessel chargePump, Vessel exchanger, BlockPos bottomsLine) {
            var from = PlantBuilder.front(chargePump, Role.DISCHARGE);
            for (int j = 0; j < coolers.size(); j++) {
                if (desalter != null && j == DESALTER_AFTER + 1) {
                    // The cooler's crude through the startup heater's coils (convection, then the radiant passes in parallel),
                    // its outlets into the desalter's crude inlet, the wash pump's discharge to its wash water inlet (D7), the
                    // desalted oil on to this cooler.
                    laid(preheat(j), plant.route(from, PlantBuilder.front(startupHeater, Role.CONVECTION_INLET)));
                    var crossover = new ArrayList<List<BlockPos>>();
                    var radiant = laid(DESALTER_FEED, plant.route(PlantBuilder.front(startupHeater, Role.CONVECTION_OUTLET), front(startupHeater, Role.RADIANT_INLET, 0)));
                    crossover.add(radiant);
                    for (int k = 1; k < count(startupHeater, Role.RADIANT_INLET); k++) crossover.add(laid(DESALTER_FEED, plant.join(radiant, front(startupHeater, Role.RADIANT_INLET, k))));
                    var outlet = new ArrayList<List<BlockPos>>();
                    var feedLine = laid(DESALTER_FEED, plant.route(front(startupHeater, Role.RADIANT_OUTLET, 0), PlantBuilder.front(desalter, Role.FEED)));
                    outlet.add(feedLine);
                    for (int k = 1; k < count(startupHeater, Role.RADIANT_OUTLET); k++) outlet.add(laid(DESALTER_FEED, plant.join(feedLine, front(startupHeater, Role.RADIANT_OUTLET, k))));
                    var joined = joined(crossover, outlet);
                    if (joined != null) throw new IllegalStateException("H-102's crossover joins its outlet line: " + joined);
                    // D7: the wash water runs to the desalter's own wash water inlet (its valve, tee and static mixer built in).
                    laid(WASH, plant.route(PlantBuilder.front(washPump, Role.DISCHARGE), PlantBuilder.front(desalter, Role.WATER)));
                    from = PlantBuilder.front(desalter, Role.LIQUID_OUTLET);
                    laid(DESALTED, plant.route(from, PlantBuilder.front(coolers.get(j), Role.TUBE_INLET)));
                } else laid(preheat(j), plant.route(from, PlantBuilder.front(coolers.get(j), Role.TUBE_INLET)));
                from = PlantBuilder.front(coolers.get(j), Role.TUBE_OUTLET);
            }
            int n = coolers.size();
            laid(preheat(n), plant.route(from, PlantBuilder.front(exchanger, Role.TUBE_INLET)));
            layHeaters(PlantBuilder.front(exchanger, Role.TUBE_OUTLET), preheat(n + 1));
            laid(BOTTOMS, toOpen(PlantBuilder.front(exchanger, Role.SHELL_INLET), bottomsLine, out(plant.column, Role.BOTTOMS, 0)));
        }

        /**
         * The fired heaters' lines: {@code from} into the first heater's convection coil as the internal line {@code name}, each
         * further one's convection inlet off it; each convection coil into its radiant passes; every radiant outlet onto the
         * column's feed line ({@code charge}).
         */
        private void layHeaters(BlockPos from, String name) {
            var heated = laid(name, plant.route(from, PlantBuilder.front(heater, Role.CONVECTION_INLET)));
            var out = laid(CHARGE, toOpen(front(heater, Role.RADIANT_OUTLET, 0), feedLine, out(plant.column, Role.FEED, 0)));
            for (var h : heaters) {
                if (h != heater) laid(name, plant.join(heated, PlantBuilder.front(h, Role.CONVECTION_INLET)));
                var radiant = laid(CHARGE, plant.route(PlantBuilder.front(h, Role.CONVECTION_OUTLET), front(h, Role.RADIANT_INLET, 0)));
                for (int k = 1; k < count(h, Role.RADIANT_INLET); k++) laid(CHARGE, plant.join(radiant, front(h, Role.RADIANT_INLET, k)));
                for (int k = h == heater ? 1 : 0; k < count(h, Role.RADIANT_OUTLET); k++) laid(CHARGE, plant.join(out, front(h, Role.RADIANT_OUTLET, k)));
            }
        }

        /**
         * A vacuum unit's own lines (batch 2026-12-22-test-world-vacuum-unit): the residue from the charge pump through the heater
         * to the column's feed line; the receiver's vapour to a vacuum pump; the boot's water behind one, each side draw and the
         * bottoms to the pump that lifts it, each the internal line {@code <product> suction}.
         */
        private void layVacuum() {
            layHeaters(PlantBuilder.front(chargePump, Role.DISCHARGE), VacuumUnitPlant.PUMPED);
            if (vacuumPump != null) laid("offgas suction", plant.route(PlantBuilder.front(plant.drum, Role.VAPOUR_OUTLET), PlantBuilder.front(vacuumPump, Role.SUCTION)));
            for (var p : productPumps.entrySet()) {
                var from = p.getKey().equals("water") ? PlantBuilder.front(plant.drum, Role.BOOT_DRAIN) : p.getKey().equals(BOTTOMS) ? PlantBuilder.front(plant.column, Role.BOTTOMS)
                        : front(plant.column, Role.DRAW, Integer.parseInt(p.getKey().substring("draw".length())) - 1);
                laid(p.getKey() + " suction", plant.route(from, PlantBuilder.front(p.getValue(), Role.SUCTION)));
            }
        }

        /**
         * Where the pipes of {@code a} and of {@code b} stand in one run: a cell both hold, or two cells side by side (pipe blocks
         * beside each other join), else null. A fired heater's crossover (convection outlet to radiant inlets) and its outlet line
         * (radiant outlets onward) must be two runs, or the stream passes from the convection coil straight to the outlet and the
         * radiant coil stands still (batch 2026-11-24-test-world-desalter, (i2): H-102's two lines were one junction, its radiant
         * coil carried nothing, and V-101 stood at 299 K).
         */
        static @Nullable String joined(List<List<BlockPos>> a, List<List<BlockPos>> b) {
            var in = new HashSet<BlockPos>();
            for (var path : b) in.addAll(path);
            for (var path : a)
                for (var at : path) {
                    if (in.contains(at)) return at.toShortString() + " in both";
                    for (var d : Direction.values()) if (in.contains(at.relative(d))) return at.toShortString() + " beside " + at.relative(d).toShortString();
                }
            return null;
        }

        /**
         * A route from {@code from} to the open end {@code open} of a boundary line laid along {@code d} ({@link #line} with no
         * end: the cell beyond its last pipe), allowed beside that line's pipes.
         */
        public List<BlockPos> toOpen(BlockPos from, BlockPos open, Direction d) {
            return plant.route(from, open, java.util.Set.of(open.relative(d.getOpposite()), open.relative(d), open.relative(d, 2)));
        }

        /**
         * A supply line straight out of {@code vessel}'s {@code role} nozzle to {@code end} (a generator), as {@link #line} lays
         * it but without its valve. Returns the end's position.
         */
        public BlockPos supplyLine(Vessel vessel, Role role, BlockState end, String name) {
            var at = line(vessel, role, 0, false, end, name);
            plant.valves.remove(front(vessel, role, 0).relative(out(vessel, role, 0)));
            return at;
        }

        /** A creative power source on a free ground cell {@code distance} or more from {@code near} ({@link #freeCell}). */
        private BlockPos source(BlockPos near, int distance) {
            var at = freeCell(near, distance);
            plant.level.setBlock(at, ModBlocks.CREATIVE_POWER.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(at);
            return at;
        }

        /** A free ground cell {@code distance} or more from {@code near}, its neighbours free (for its sockets). */
        private BlockPos freeCell(BlockPos near, int distance) {
            for (int r = distance; r < distance + 24; r++)
                for (var d : new Direction[]{Direction.WEST, Direction.SOUTH, Direction.NORTH, Direction.EAST}) {
                    var at = new BlockPos(near.getX(), plant.base.getY(), near.getZ()).relative(d, r);
                    if (!plant.inside(at) || !plant.level.getBlockState(at).isAir() || plant.reserved.contains(at) || plant.devices.contains(at)) continue;
                    boolean clear = true;
                    for (var q : Direction.values())
                        if (q != Direction.DOWN) clear &= plant.level.getBlockState(at.relative(q)).isAir() && !plant.reserved.contains(at.relative(q)) && !plant.devices.contains(at.relative(q));
                    if (clear) return at.immutable();
                }
            throw new IllegalStateException("No free cell near " + near.toShortString());
        }

        /** The cells the motors' power cables will end in ({@link #motorsWired}), which no data cable may take; null until every socket is bound. */
        java.util.@org.jetbrains.annotations.Nullable List<BlockPos> powerEnds() {
            var ends = YardKit.powerEnds(plant, cabled);
            return ends.contains(null) ? null : ends;
        }

        /** {@code vessel}'s own power source nearby, a power cable to its socket laid once both are bound ({@link #motorsWired}). */
        void cabled(Vessel vessel) {
            cabled.add(vessel);
            motorSources.add(source(vessel.origin(), 3));
        }

        /**
         * The motors' FE (sized plant): once every motor's power socket and every source's sockets are bound, one power cable
         * from each motor's source to its socket, laid once. True when laid, or with no motor to wire.
         */
        public boolean motorsWired() {
            if (motorsWired || motorSources.isEmpty()) return true;
            var power = com.wormzjl.icheme.science.equipment.CableMedium.POWER;
            for (var m : cabled) if (PlantBuilder.port(plant, m.origin(), power) == null) return false;
            for (var at : motorSources)
                if (!(plant.level.getBlockEntity(at) instanceof com.wormzjl.icheme.world.level.block.entity.CreativePowerBlockEntity s) || s.powerPorts().size() < 6) return false;
            for (int i = 0; i < cabled.size(); i++) {
                var target = java.util.Objects.requireNonNull(PlantBuilder.port(plant, cabled.get(i).origin(), power));
                var source = (com.wormzjl.icheme.world.level.block.entity.CreativePowerBlockEntity) plant.level.getBlockEntity(motorSources.get(i));
                var face = source.powerPorts().stream().filter(f -> plant.level.getBlockState(f.cell()).isAir() && f.cell().getY() >= plant.base.getY())
                        .min(java.util.Comparator.comparingDouble(f -> f.cell().distSqr(target.cell())))
                        .orElseThrow(() -> new IllegalStateException("No free socket on the motor's power source at " + source.getBlockPos().toShortString()));
                PlantBuilder.lay(plant, List.of(face, target), power);
            }
            motorsWired = true;
            IChemE.LOGGER.info("review_operation motors wired={} units={} sources={}", motors.size(), cabled.size(), motorSources.size());
            return true;
        }

        /**
         * A creative power source beside {@code vessel}'s terminal box, its burners' and fans' FE (as a player wires one), never
         * in the cells its data socket's cable enters by ({@link #dataLead}); where its own shell encloses the box, as a round
         * heater's does, a source nearby and a cable to its socket ({@link #cabled(Vessel)}).
         */
        public void power(Vessel vessel) {
            var cell = ShapeRasterizer.terminal(vessel.shape());
            if (cell == null) throw new IllegalStateException("The " + vessel.shape().kind() + " has no terminal box");
            var box = vessel.origin().offset(cell.x(), cell.y(), cell.z());
            var lead = dataLead(vessel);
            var shell = new java.util.HashSet<BlockPos>();
            for (var c : ShapeRasterizer.layout(vessel.shape()).shell()) shell.add(vessel.origin().offset(c.x(), c.y(), c.z()));
            if (java.util.Arrays.stream(Direction.values()).allMatch(d -> shell.contains(box.relative(d)))) {
                cabled(vessel);
                return;
            }
            for (var d : Direction.values()) {
                var at = box.relative(d);
                if (!plant.level.getBlockState(at).isAir() || plant.devices.contains(at) || plant.reserved.contains(at) || lead.contains(at)) continue;
                plant.level.setBlock(at, ModBlocks.CREATIVE_POWER.get().defaultBlockState(), Block.UPDATE_ALL);
                plant.devices.add(at);
                return;
            }
            var around = new StringBuilder();
            for (var d : Direction.values()) {
                var at = box.relative(d);
                around.append(' ').append(d.getName()).append('=').append(plant.devices.contains(at) ? "device" : plant.reserved.contains(at) ? "reserved"
                        : plant.level.getBlockState(at).getBlock().getDescriptionId());
            }
            throw new IllegalStateException("No room for power beside the " + vessel.shape().kind() + "'s terminal box at " + box.toShortString() + ":" + around);
        }

        /**
         * The cells a cable enters {@code vessel}'s data socket by: its lead cell ({@code DataPorts.leadCell}) and, while that is a
         * cell of its own shell, the cells beyond it, as a port steps through its own casting (at most 8). Empty for no socket.
         */
        static java.util.Set<BlockPos> dataLead(Vessel vessel) {
            var socket = com.wormzjl.icheme.science.equipment.SocketGeometry.data(vessel.shape());
            if (socket == null) return java.util.Set.of();
            var outward = Direction.values()[socket.face()];
            var shell = new java.util.HashSet<BlockPos>();
            for (var c : ShapeRasterizer.layout(vessel.shape()).shell()) shell.add(vessel.origin().offset(c.x(), c.y(), c.z()));
            var out = new java.util.HashSet<BlockPos>();
            var at = com.wormzjl.icheme.runtime.control.DataPorts.leadCell(com.wormzjl.icheme.runtime.control.DataPorts.at(socket, vessel.origin()), outward);
            for (int step = 0; step < 8; step++) {
                out.add(at);
                if (!shell.contains(at)) break;
                at = at.relative(outward);
            }
            return out;
        }

        /** Every heater's coils fire to the tower's feed temperature (FIRING), once their registrations have applied. */
        public void fire() {
            for (var h : heaters) fire(h, coilOutlet());
            // The startup heater to the desalter's temperature: its burners fire only the shortfall, none once the crude comes hotter.
            if (startupHeater != null) fire(startupHeater, STARTUP_OUTLET);
        }

        /** The heaters' coil outlet, K: the column's feed temperature, or a vacuum unit's own, since its feed cools as it flashes into the column. */
        public double coilOutlet() {
            return options.vacuum() == null ? input.feedTemperatureKelvin() : options.vacuum().coilOutlet();
        }

        /** {@code heater}'s coils fire to {@code outlet}, K (FIRING), once their registrations have applied. */
        void fire(Vessel heater, double outlet) {
            var ids = com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, heater);
            var sides = com.wormzjl.icheme.science.equipment.HeatSides.of(heater.shape());
            for (int i = 0; i < Math.min(ids.length, sides.size()); i++) {
                var r = plant.world.registrations().get(ids[i]);
                if (r == null || r.device().heat() == null) throw new IllegalStateException("No registered " + sides.get(i).side() + " side on the heater");
                var control = new com.wormzjl.icheme.runtime.fluid.HeatUnit.Control(com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode.FIRING, outlet, 0, 1);
                plant.world.edit(ids[i], r.revision(), r.device().withHeat(r.device().heat().withControl(control)), r.spec());
            }
        }

        /**
         * The valves, the pumps' drivers and the supplies: the feed and the steam lines sized for their flows on both sides of
         * their valves (the network model's flash): at the review plant's scale the crude is 71 % vapour at 638 K and 5 bar
         * (30.2 kg/m³), 79 % at 632 K and 2.5 bar past the valve (13.5 kg/m³); its start target, 19.9 kg/s, runs at 336 and
         * 750 m/s in the least bore (0.05 m), 13 and 30 m/s at 0.25 m. The steam, 0.75 kg/s at the start (2.1 and 1.0 kg/m³),
         * runs at 185 and 370 m/s at 0.05 m, 21 and 41 m/s at 0.15 m. The velocity goes with the flow over the bore squared.
         */
        public void finish() {
            MaterialCatalog catalog = MaterialRuntime.active();
            var column = plant.column;
            for (var line : List.of(new Object[]{Role.FEED, options.feedBore(), 1}, new Object[]{Role.STEAM, options.steamBore(), input.steamFeeds().size()})) {
                var role = (Role) line[0];
                for (int n = 0; n < (int) line[2]; n++)
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2})
                        resizeLine(front(column, role, n).relative(out(column, role, n), k), (double) line[1]);
            }
            if (options.productBore() > 0) for (var at : sinks) resize(at, options.productBore());
            for (var line : options.productBores().entrySet()) {
                if (kettleLine != null && line.getKey().equals(BOTTOMS)) {
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2})
                        resizeLine(front(kettle, Role.LIQUID_OUTLET, 0).relative(out(kettle, Role.LIQUID_OUTLET, 0), k), line.getValue());
                    continue;
                }
                if (offgasLine != null && line.getKey().equals("offgas")) {
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2}) resizeLine(front(plant.drum, Role.VAPOUR_OUTLET, 0).relative(out(plant.drum, Role.VAPOUR_OUTLET, 0), k), line.getValue());
                    continue;
                }
                if (waterLine != null && line.getKey().equals("water")) {
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2}) resizeLine(front(plant.drum, Role.BOOT_DRAIN, 0).relative(out(plant.drum, Role.BOOT_DRAIN, 0), k), line.getValue());
                    continue;
                }
                if (openBottoms && line.getKey().equals(BOTTOMS)) {
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2}) resizeLine(front(column, Role.BOTTOMS, 0).relative(out(column, Role.BOTTOMS, 0), k), line.getValue());
                    continue;
                }
                if (openDraws && line.getKey().startsWith("draw")) {
                    int j = Integer.parseInt(line.getKey().substring("draw".length())) - 1;
                    for (int k : options.shutoffs() ? new int[]{0, 2, 4} : new int[]{0, 2}) resizeLine(front(column, Role.DRAW, j).relative(out(column, Role.DRAW, j), k), line.getValue());
                    continue;
                }
                var at = ends.get(line.getKey());
                if (at == null) throw new IllegalStateException("No product line " + line.getKey() + " to size: " + ends.keySet());
                resize(at, line.getValue());
            }
            for (var line : options.lineBores().entrySet()) {
                var paths = routes.get(line.getKey());
                if (paths == null) throw new IllegalStateException("No internal line " + line.getKey() + " to size: " + routes.keySet());
                for (var path : paths) {
                    // One bore along a path: the sized one, or the largest its nozzles take.
                    double bore = line.getValue();
                    for (var at : path) bore = Math.min(bore, largest(at));
                    if (bore < line.getValue())
                        IChemE.LOGGER.info("review_operation sizing line=\"{}\" sized_bore={} laid_bore={} (the nozzle's largest)", line.getKey(), line.getValue(), bore);
                    for (var at : path) if (plant.world.at(plant.position(at)).isPresent()) resizeLine(at, bore);
                    laidBores.merge(line.getKey(), bore, Math::min);
                }
            }
            // A sized utility line's void connects at its bore (as its generator, below: a connection is the least bore unless set).
            for (var end : utilities.entrySet()) {
                var bore = laidBores.get(end.getValue());
                if (bore != null && sinks.contains(end.getKey())) connect(end.getKey(), bore);
            }
            if (options.waterBore() > 0) {
                var utilities = new ArrayList<BlockPos>(condenserWater);
                utilities.addAll(coolingWater);
                if (heating != null) utilities.add(heating);
                for (var at : utilities) resize(at, options.waterBore());
            }
            for (var valve : plant.valves.entrySet()) plant.install(valve.getKey(), valve.getValue());
            for (var valve : shutoffs.entrySet()) shutoff(valve.getKey(), valve.getValue());
            // The casings turn only with their shaft trains (W3): a creative motor drives each pump, or a motor on FE (stage 5).
            if (!options.motors()) for (var pump : driven()) plant.drive(pump);

            // The supplies and the sinks.
            var preheat = options.preheat();
            if (preheat != null) {
                // The crude from storage into the charge pump; the fuel gas into the heater's burners.
                resize(feed, preheat.crudeBore());
                // The crude carries its assay's stated contents, its salt with them (the sheet's crude feed carries the same).
                var crudeSpec = new FluidDeviceSpec(1, CRUDE_TEMPERATURE, CRUDE_SUPPLY, crude(catalog));
                if (preheat.desalting() != null) crudeSpec = crudeSpec.withContents(contents(catalog, input.assayId()));
                supply(feed, preheat.crudeBore(), crudeSpec);
                for (var fuel : fuels) {
                    double bore = fuel.equals(startupFuel) ? java.util.Objects.requireNonNull(preheat.desalting()).startupFuelBore() : preheat.fuelBore();
                    resize(fuel, bore);
                    supply(fuel, bore, new FluidDeviceSpec(1, 298.15, FUEL_SUPPLY, only(catalog, "Methane")));
                }
                // The wash water, fresh.
                if (wash != null) {
                    double bore = java.util.Objects.requireNonNull(preheat.desalting()).washBore();
                    resize(wash, bore);
                    supply(wash, bore, new FluidDeviceSpec(1, WATER_TEMPERATURE, WATER, FluidDeviceSpec.water(catalog).composition()));
                }
            } else if (options.vacuum() != null) {
                // The residue as it leaves the crude unit; the heater's fuel gas.
                var vacuum = options.vacuum();
                resize(feed, vacuum.feedBore());
                supply(feed, vacuum.feedBore(), new FluidDeviceSpec(1, vacuum.feedTemperature(), CRUDE_SUPPLY, crude(catalog)));
                for (var fuel : fuels) {
                    resize(fuel, vacuum.fuelBore());
                    supply(fuel, vacuum.fuelBore(), new FluidDeviceSpec(1, 298.15, FUEL_SUPPLY, only(catalog, "Methane")));
                }
                if (motive != null) {
                    resize(motive, VacuumUnitPlant.MOTIVE_BORE);
                    supply(motive, VacuumUnitPlant.MOTIVE_BORE, new FluidDeviceSpec(1, VacuumUnitPlant.MOTIVE_TEMPERATURE, com.wormzjl.icheme.science.machine.SteamEjector.RATED_MOTIVE, FluidDeviceSpec.water(catalog).composition()));
                }
            } else if (feed != null) supply(feed, options.feedBore(), new FluidDeviceSpec(1, input.feedTemperatureKelvin(), SUPPLY, crude(catalog)));
            var waterFluid = FluidDeviceSpec.water(catalog).composition();
            if (steam != null) supply(steam, options.steamBore(), new FluidDeviceSpec(1, input.steamFeeds().getFirst().temperatureKelvin(), SUPPLY, waterFluid));
            var spec = new FluidDeviceSpec(1, WATER_TEMPERATURE, WATER, waterFluid);
            for (var at : condenserWater) water(at, spec);
            for (var at : coolingWater) water(at, spec);
            if (options.utilities() != null) finishUtilities(catalog, waterFluid);
            for (var at : sinks) {
                long id = id(at);
                var r = plant.world.registrations().get(id);
                plant.world.edit(id, r.revision(), r.device(), new FluidDeviceSpec(1, 298.15, ATMOSPHERE, waterFluid));
            }
        }

        /**
         * The plant's own utilities' supplies ({@link Options#utilities}), switched on at once so the drums and the basin fill
         * and fire from the build: each boiler's feedwater at {@link #FEEDWATER_PRESSURE} and {@code BoilerLaws.FEED_TEMPERATURE}
         * and its methane at {@link #FUEL_SUPPLY}, the tower's makeup at {@link #WATER} and {@link #WATER_TEMPERATURE}, each
         * line at its bore or its nozzle's largest. The feedwater and the makeup carry the intake water's contents
         * ({@link #intakeContents}), so the drums scale and blow down and the basin concentrates. The boilers' and the tower's
         * blowdown lines at their bores; the boilers delivering at {@link #SUPPLY} ({@link #delivered}). The voids join {@link #sinks}, set to the
         * atmosphere with them.
         */
        private void finishUtilities(MaterialCatalog catalog, double[] waterFluid) {
            var u = java.util.Objects.requireNonNull(options.utilities());
            var contents = intakeContents();
            for (int k = 0; k < boilers.size(); k++) {
                var b = boilers.get(k);
                double feedBore = Math.min(u.feedwaterBore(), largest(front(b, Role.FEEDWATER, 0)));
                resize(feedwater.get(k), feedBore);
                supply(feedwater.get(k), feedBore, new FluidDeviceSpec(1, com.wormzjl.icheme.science.fluid.network.BoilerLaws.FEED_TEMPERATURE, FEEDWATER_PRESSURE, waterFluid)
                        .withContents(contents));
                double fuelBore = Math.min(u.fuelBore(), largest(front(b, Role.FUEL, 0)));
                resize(boilerFuels.get(k), fuelBore);
                supply(boilerFuels.get(k), fuelBore, new FluidDeviceSpec(1, 298.15, FUEL_SUPPLY, only(catalog, "Methane")));
                var drain = ends.get("boiler" + (k + 1) + " blowdown");
                double drainBore = Math.min(u.boilerBlowdownBore(), largest(front(b, Role.DRAIN, 0)));
                resize(drain, drainBore);
                connect(drain, drainBore);
            }
            double makeupBore = Math.min(u.makeupBore(), largest(front(tower, Role.WATER, 0)));
            resize(makeup, makeupBore);
            supply(makeup, makeupBore, new FluidDeviceSpec(1, WATER_TEMPERATURE, WATER, waterFluid).withContents(contents));
            var blowdown = ends.get("tower blowdown");
            double blowdownBore = Math.min(u.blowdownBore(), largest(front(tower, Role.BLOWDOWN, 0)));
            resize(blowdown, blowdownBore);
            connect(blowdown, blowdownBore);
            drumsSet();
            IChemE.LOGGER.info("review_operation utilities boilers={} feedwater_bore={} fuel_bore={} makeup_bore={} blowdown_bore={} contents={}", boilers.size(),
                    Math.min(u.feedwaterBore(), largest(front(boilers.getFirst(), Role.FEEDWATER, 0))), Math.min(u.fuelBore(), largest(front(boilers.getFirst(), Role.FUEL, 0))),
                    makeupBore, blowdownBore, contents);
        }

        /**
         * The intake water's contents as a spec states them, kg of each tag per kg of water by tag (the {@code minecraft:water}
         * conversion rule's, as the water intake's: 110 mg/kg of hardness and of dissolved salts); untreated, the mod having no
         * softener yet.
         *
         * @throws IllegalStateException where the rule states none: pure water would lay no scale and never blow down
         */
        static Map<String, Map<String, Double>> intakeContents() {
            var tags = com.wormzjl.icheme.science.fluid.conversion.ConversionRuntime.active().contents("minecraft:water");
            if (tags.isEmpty()) throw new IllegalStateException("The minecraft:water conversion rule states no contents: the utilities' water would lay no scale");
            var out = new java.util.TreeMap<String, Map<String, Double>>();
            for (var e : tags.entrySet()) out.put(e.getKey(), Map.of(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER, e.getValue()));
            return out;
        }

        private boolean drumsSet;

        /**
         * Whether every boiler's drum stands set to {@link #BOILER_SET} (always true without boilers), so its steam leaves at
         * {@link #SUPPLY}: each registered drum not yet at it gets its set in one edit, as the boiler page's set points queue it
         * ({@code FluidNetwork.BoilerSets}); {@code P_high} 5.72 bar, under the feedwater's {@link #FEEDWATER_PRESSURE} (batch
         * 2026-12-11-boiler-one-pressure; the drum stayed at the world's 10.2 bar before).
         * False while a drum is not yet registered as a boiler.
         */
        public boolean drumsSet() {
            if (drumsSet) return true;
            for (var b : boilers) {
                var r = plant.world.registrations().get(fluidId(b));
                if (r == null || r.spec().boiler() == null) return false;
            }
            for (var b : boilers) {
                long id = fluidId(b);
                var r = plant.world.registrations().get(id);
                var boiler = r.spec().boiler();
                if (boiler.set() != BOILER_SET) plant.world.edit(id, r.revision(), r.device(), r.spec().withBoiler(boiler.withSet(BOILER_SET)));
            }
            drumsSet = true;
            IChemE.LOGGER.info("review_operation boilers set_kPa={} units={}", String.format(Locale.ROOT, "%.0f", BOILER_SET / 1000), boilers.stream().map(this::fluidId).toList());
            return true;
        }

        /**
         * A utility's generator at {@code at} set to {@code spec}: switched on at {@link Options#waterBore}, or at its line's sized
         * bore ({@link #laidBores}), else charged at the laid bore.
         */
        public void water(BlockPos at, FluidDeviceSpec spec) {
            var sized = laidBores.get(utilities.get(at));
            if (options.waterBore() > 0) supply(at, options.waterBore(), spec);
            else if (sized != null) supply(at, sized, spec);
            else PlantBuilder.charge(plant.world, id(at), spec);
        }

        /** The void at {@code at} connected at bore {@code bore}, m, its fluid as it is. */
        public void connect(BlockPos at, double bore) {
            long id = id(at);
            var r = plant.world.registrations().get(id);
            var g = r.device().geometry();
            plant.world.edit(id, r.revision(), r.device().withGeometry(new PipeResistance.Geometry(g.length(), bore, g.roughness(), g.minorLoss(), g.channels())), r.spec());
        }

        /** The pipes of the straight line from {@code from} up to the end block {@code end}, not the end. */
        public static List<BlockPos> straight(BlockPos from, BlockPos end) {
            var d = Direction.fromDelta(Integer.signum(end.getX() - from.getX()), Integer.signum(end.getY() - from.getY()), Integer.signum(end.getZ() - from.getZ()));
            var path = new ArrayList<BlockPos>();
            for (var at = from; !at.equals(end); at = at.relative(d)) path.add(at);
            return path;
        }

        /** Every pipe of the straight line that ends at {@code end} (a generator or a void) at bore {@code bore}, m, up to the unit it leaves. */
        public void resize(BlockPos end, double bore) {
            for (var d : Direction.values()) {
                var at = end.relative(d);
                if (!plant.devices.contains(at)) continue;
                for (int k = 0; k < 8 && plant.devices.contains(at); k++, at = at.relative(d))
                    if (plant.world.at(plant.position(at)).isPresent()) resizeLine(at, bore);
            }
        }

        /** {@code path} kept as a path of the internal line {@code name} ({@link #routes}). */
        public List<BlockPos> laid(String name, List<BlockPos> path) {
            routes.computeIfAbsent(name, k -> new ArrayList<>()).add(path);
            plant.paint(name, path);
            return path;
        }

        /** The largest bore a pipe at {@code at} takes: the least of the nozzles beside it ({@code NozzleBore}), as the pipeline tool's. */
        public double largest(BlockPos at) {
            return com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.largestBoreBeside(plant.level, at, 0x3F);
        }

        /**
         * The line through the pipe at {@code at} at bore {@code bore}, m, within what the nozzles beside its pipes take.
         *
         * @throws IllegalStateException where the line refuses the bore
         */
        public void resizeLine(BlockPos at, double bore) {
            int pipes = plant.world.resizeLine(id(at), bore, d -> largest(new BlockPos(d.position().x(), d.position().y(), d.position().z())));
            if (pipes < 0) throw new IllegalStateException("The line at " + at.toShortString() + " does not take a bore of " + bore + " m: " + pipes);
        }

        /** A shutoff valve on the pipe at {@code at}, its handle on {@code axis}, open, as the fitting item installs one. */
        public void shutoff(BlockPos at, Direction axis) {
            if (!plant.world.installPipeValve(id(at), com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.valueOf(axis.name()),
                    com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Cutoff.OPEN))
                throw new IllegalStateException("The shutoff valve at " + at.toShortString() + " did not install");
        }

        /**
         * Cooling water through {@code exchanger}'s tubes, straight out of its nozzles: a generator into the inlet, out into a
         * void (a sink), the water running free (branching pipes off the tube nozzles left valves on the water lines: they go;
         * with {@link Options#shutoffs} the inlet's becomes a shutoff named by {@code line}); returns the generator. Both
         * branches are laid paths of the internal line {@code route} ({@link #routes}), the generator and the void its ends
         * ({@link #utilities}).
         */
        public BlockPos water(Vessel exchanger, net.minecraft.world.level.block.state.BlockState generator, net.minecraft.world.level.block.state.BlockState sink, String line, String route) {
            var in = PlantBuilder.front(exchanger, Role.TUBE_INLET);
            plant.pipe(in);
            var source = plant.branch(in, PlantBuilder.out(exchanger, Role.TUBE_INLET), false, generator);
            var out = PlantBuilder.front(exchanger, Role.TUBE_OUTLET);
            plant.pipe(out);
            var drain = plant.branch(out, PlantBuilder.out(exchanger, Role.TUBE_OUTLET), true, sink);
            laid(route, straight(in, source));
            laid(route, straight(out, drain));
            utilities.put(source, route);
            utilities.put(drain, route);
            sinks.add(drain);
            if (options.shutoffs()) lines.put(line + " out", drain);
            for (var q : Direction.values()) {
                var valve = plant.valves.remove(in.relative(q, 2));
                if (valve != null && options.shutoffs()) {
                    shutoffs.put(in.relative(q, 2), valve);
                    lines.put(line, in.relative(q, 2));
                }
                plant.valves.remove(out.relative(q, 2));
            }
            return source;
        }

        /**
         * The generator at {@code at} at bore {@code bore}, m, set to {@code spec} and switched on, in one edit as its own
         * screen makes it: a generator's connection is the least bore unless set.
         */
        public void supply(BlockPos at, double bore, FluidDeviceSpec spec) {
            supply(at, bore, spec, true);
        }

        public void supply(BlockPos at, double bore, FluidDeviceSpec spec, boolean on) {
            long id = id(at);
            var r = plant.world.registrations().get(id);
            var g = r.device().geometry();
            var geometry = new PipeResistance.Geometry(g.length(), bore, g.roughness(), g.minorLoss(), g.channels());
            plant.world.edit(id, r.revision(), r.device().withGeometry(geometry).withGeneratorEnabled(on), spec);
        }

        /** The charge pump's fluid identity. */
        public long chargeId() {
            return fluidId(chargePump);
        }

        /** {@code vessel}'s fluid identity: its fluid cell's. */
        public long fluidId(Vessel pump) {
            var cell = ShapeRasterizer.fluidCell(pump.shape());
            var at = pump.origin().offset(cell.x(), cell.y(), cell.z());
            if (!(plant.level.getBlockEntity(at) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell))
                throw new IllegalStateException("No pump cell at " + at.toShortString());
            return shell.fluidIdentity();
        }

        /** Every pump a drive turns: {@link #pumps}, a vacuum column's product pumps and the wash pump; the circulation and vacuum pumps' motors follow them. */
        public List<Vessel> driven() {
            var all = new ArrayList<>(pumps);
            all.addAll(productPumps.values());
            if (washPump != null) all.add(washPump);
            return all;
        }

        /** Whether the charge pump's train (and the wash pump's) has compiled with its driver and the driver's data socket is bound
         * (always true without a charge pump). */
        public boolean chargeDriven() {
            for (var pump : java.util.Arrays.asList(chargePump, washPump)) {
                if (pump == null) continue;
                var driver = plant.world.shafts().driverOf(fluidId(pump));
                if (driver == null || drivePort(driver.id()) == null) return false;
            }
            return true;
        }

        /** The data socket of drive {@code unit} (a motor's or a creative motor's, its shaft unit the host), or null before its bind. */
        @Nullable DataPort drivePort(long unit) {
            for (var p : plant.world.controls().facts().ports().values())
                if (p.host() == unit && p.kind().medium() == CableMedium.DATA) return p;
            return null;
        }

        private record ColumnPumpDrive(long pump, ShaftUnit driver, DataPort drivePort, DataPort pumpPort) {}

        /**
         * Prepares the sized plant's reflux and pumparound motors. The shafts already join each motor to its pump.
         * Lay the pairs' data cables after the FE cables, then wait for the control network to see them before arming
         * the motors in head regulation. The startup of smaller rigs with creative drives is left to their callers.
         */
        public boolean prepareColumnDrives() {
            if (motorSources.isEmpty()) return true;

            var drives = new ArrayList<ColumnPumpDrive>();
            for (var pump : driven()) {
                if (pump == chargePump || pump == washPump) continue;
                long fluid = fluidId(pump);
                var driver = plant.world.shafts().driverOf(fluid);
                if (driver == null) return false;
                var from = drivePort(driver.id());
                var to = PlantBuilder.port(plant, pump.origin(), CableMedium.DATA);
                if (from == null || to == null) return false;
                drives.add(new ColumnPumpDrive(fluid, driver, from, to));
            }

            if (!columnDriveCablesLaid) {
                for (var drive : drives) PlantBuilder.lay(plant, List.of(drive.drivePort(), drive.pumpPort()), CableMedium.DATA);
                columnDriveCablesLaid = true;
            }
            var controls = plant.world.controls();
            for (var drive : drives)
                if (!controls.connectedHosts(drive.driver().id()).contains(drive.pump())) return false;

            for (var drive : drives) {
                var driver = drive.driver();
                var settings = driver.settings();
                plant.world.shafts().queue(new ShaftTrains.Configure(driver.id(), new ShaftUnit.Settings(
                        true, ShaftTrain.Mode.REGULATE_HEAD, settings.setPoint(), settings.powerLimit(), settings.ratio())));
                IChemE.LOGGER.info("review_operation column pump={} driver={} mode={}", drive.pump(), driver.id(), ShaftTrain.Mode.REGULATE_HEAD);
            }
            return true;
        }

        /**
         * Each driven pump of the crude unit held by its drive through the pump's own target, as a player sets it: the target on
         * the pump's page (the edit its Apply queues), the drive in a regulating mode reading the pump over a data cable from the
         * drive's port to the pump's (else NO DATA LINK), and running. Without a desalter the charge pump
         * holds its set flow, {@link Preheat#chargeSetFlow} at suction (PUMP_DRIVE_FLOW_PLAN.md). With one (owner, 2026-12-04:
         * the test world's pumps are controlled, not set at a speed) the charge and wash pumps hold their discharge at the
         * sheet's targets, {@link #CHARGE_PRESSURE} and {@link #WASH_PRESSURE}, and the desalter's crude and wash valves hold the
         * flows (D7): a flow loop on a pump would fight the valve in series with it, which is the desalter's own and which the
         * drive's trim does not see. The column's reflux and pumparound pumps are prepared separately by
         * {@link #prepareColumnDrives}.
         */
        public void holdCharge(String[] failure) {
            if (chargePump == null) return;
            if (options.vacuum() != null) {
                hold(chargePump, 0, options.vacuum().chargePressure(), "charge_pump", failure);
                return;
            }
            if (washPump == null) {
                hold(chargePump, options.preheat().chargeSetFlow(), 0, "charge_pump", failure);
                return;
            }
            hold(chargePump, 0, CHARGE_PRESSURE, "charge_pump", failure);
            if (failure[0] == null) hold(washPump, 0, WASH_PRESSURE, "wash_pump", failure);
        }

        /** The mode the charge and wash pumps' drives regulate in ({@link #holdCharge}): their discharge with a desalter or ahead of a vacuum column, else the charge pump's flow. */
        private com.wormzjl.icheme.science.machine.ShaftTrain.Mode pumpMode() {
            return washPump != null || options.vacuum() != null ? com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_PRESSURE : com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW;
        }

        /**
         * {@code vessel}'s target held by its drive in {@link #pumpMode}, running: its set flow {@code flow},
         * m3/s at suction, or its discharge {@code pressure}, Pa (0: none).
         */
        private void hold(Vessel vessel, double flow, double pressure, String what, String[] failure) {
            long pump = fluidId(vessel);
            var old = plant.world.registrations().get(pump);
            var d = old.device();
            if (!(d.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.Machine m)) {
                failure[0] = "the " + what + "'s control is " + d.control();
                return;
            }
            plant.world.edit(pump, old.revision(), d.withControl(new com.wormzjl.icheme.science.fluid.network.FlowControl.Machine(m.law(), m.speed(), m.enabled(), flow, pressure)), old.spec());
            var driver = plant.world.shafts().driverOf(pump);
            // The drive regulates the pump over a data cable, a motor's or a creative motor's (part C of PUMP_SPEED_SHUT_VALVE_REVIEW.md).
            var from = drivePort(driver.id());
            var to = PlantBuilder.port(plant, vessel.origin(), com.wormzjl.icheme.science.equipment.CableMedium.DATA);
            if (from == null || to == null) {
                failure[0] = "no data port on the " + what + "'s " + (from == null ? "drive" : "casing");
                return;
            }
            PlantBuilder.lay(plant, List.of(from, to), com.wormzjl.icheme.science.equipment.CableMedium.DATA);
            var s = driver.settings();
            plant.world.shafts().queue(new com.wormzjl.icheme.runtime.fluid.ShaftTrains.Configure(driver.id(),
                    new com.wormzjl.icheme.runtime.fluid.ShaftUnit.Settings(true, pumpMode(), s.setPoint(), s.powerLimit(), s.ratio())));
            IChemE.LOGGER.info("review_operation {} hold pump={} driver={} kind={} mode={} set_m3_s={} set_kPa={} rated_m3_s={} rated_head_m={} shutoff_head_m={} design_speed_rpm={} wired={}", what, pump, driver.id(), driver.kind(),
                    pumpMode(), String.format(Locale.ROOT, "%.5f", flow), String.format(Locale.ROOT, "%.1f", pressure / 1000), String.format(Locale.ROOT, "%.5f", m.law().ratedFlow()), String.format(Locale.ROOT, "%.2f", m.law().ratedHead()),
                    m.law() instanceof com.wormzjl.icheme.science.machine.CentrifugalPump c ? String.format(Locale.ROOT, "%.2f", c.head(0, 1)) : "-",
                    plant.world.shafts().unitOfDevice(pump) == null ? "-" : plant.world.shafts().unitOfDevice(pump).designSpeed(), options.motors());
        }

        /** The machines whose drive's data cable {@link #regulate} has laid. */
        private final java.util.Set<BlockPos> regulated = new HashSet<>();

        /**
         * {@code machine}, a pump on its curve or a compressor frame, held by its drive on a target of its own: its flow
         * {@code flow}, m³/s at suction, or its discharge pressure {@code pressure}, Pa (0: none). As a player sets it: the target
         * on the machine's page, its drive in the regulating mode, the drive's data cable to the machine. The drive stays stopped
         * until {@link #drive}. Asked again each tick until it returns true: the train has compiled and the drive's queued stop is
         * the first thing it does with power, so ask before {@link #motorsWired}, then again after it for the cable.
         */
        boolean regulate(Vessel machine, double flow, double pressure) {
            long id = fluidId(machine);
            var driver = plant.world.shafts().driverOf(id);
            if (plant.world.registrations().get(id) == null || driver == null) return false;
            var mode = flow > 0 ? ShaftTrain.Mode.REGULATE_FLOW : ShaftTrain.Mode.REGULATE_PRESSURE;
            if (target(machine, flow, pressure)) {
                var s = driver.settings();
                plant.world.shafts().queue(new ShaftTrains.Configure(driver.id(), new ShaftUnit.Settings(false, mode, s.setPoint(), s.powerLimit(), s.ratio())));
            }
            var from = drivePort(driver.id());
            var to = PlantBuilder.port(plant, machine.origin(), CableMedium.DATA);
            if (from == null || to == null) return false;
            if (regulated.add(machine.origin())) PlantBuilder.lay(plant, List.of(from, to), CableMedium.DATA);
            return plant.world.controls().connectedHosts(driver.id()).contains(id) && driver.settings().mode() == mode;
        }

        /** The flow, m³/s at suction, or the discharge pressure, Pa (0: none), {@code machine}'s drive holds, as its page's Apply sets it; whether it was another. */
        boolean target(Vessel machine, double flow, double pressure) {
            if (flow > 0 == pressure > 0) throw new IllegalArgumentException("A drive holds a flow or a pressure");
            long id = fluidId(machine);
            var r = plant.world.registrations().get(id);
            var wanted = switch (r.device().control()) {
                case com.wormzjl.icheme.science.fluid.network.FlowControl.Machine m -> new com.wormzjl.icheme.science.fluid.network.FlowControl.Machine(m.law(), m.speed(), m.enabled(), flow, pressure);
                case com.wormzjl.icheme.science.fluid.network.FlowControl.Compressor k -> new com.wormzjl.icheme.science.fluid.network.FlowControl.Compressor(k.requestedVolumeFlow(), k.maximumPressureRatio(), k.enabled(), flow, pressure);
                default -> throw new IllegalStateException("No drive regulates a " + machine.shape().kind() + ": " + r.device().control());
            };
            if (wanted.equals(r.device().control())) return false;
            plant.world.edit(id, r.revision(), r.device().withControl(wanted), r.spec());
            return true;
        }

        /** Turns the generator at {@code at} on or off. */
        public void supply(BlockPos at, boolean on) {
            long id = id(at);
            var r = plant.world.registrations().get(id);
            if (r.device().generatorEnabled() != on) plant.world.edit(id, r.revision(), r.device().withGeneratorEnabled(on), r.spec());
        }

        /** Starts or stops {@code machine}'s drive, its settings kept. */
        public void drive(Vessel machine, boolean on) {
            var driver = plant.world.shafts().driverOf(fluidId(machine));
            var s = driver.settings();
            plant.world.shafts().queue(new com.wormzjl.icheme.runtime.fluid.ShaftTrains.Configure(driver.id(),
                    new com.wormzjl.icheme.runtime.fluid.ShaftUnit.Settings(on, s.mode(), s.setPoint(), s.powerLimit(), s.ratio())));
        }

        /** The islands held now, each with its status. */
        public List<String> heldIslands() {
            return plant.world.diagnosticSnapshots().stream().filter(s -> s.status().startsWith("HELD")).map(s -> "island " + s.id() + " " + s.status()).toList();
        }

        /**
         * The share of V-101's capacity within which its contents stand full ({@link #filled}).
         */
        public static final double FULL_BAND = .01;
        private boolean full;
        private int filling;

        /**
         * Whether V-101 stands full (always true without a desalter): its contents fill its capacity to within
         * {@link #FULL_BAND} of it and hold no gas. V-101 is a desalter unit (batch 2026-11-26-desalter-unit): its contents
         * are the unit's, read through its view by volume ({@code levelRead}). The unit states them at its set from the first
         * gram and a gas-free fill holds no gas (option (f1)), so neither its pressure nor its gas tells how far it filled. The
         * unit draws no oil until its contents reach its capacity, and the column no longer waits on it (owner, 2026-11-26:
         * its inlet is never closed). Logs every 600 calls, and when it changes.
         */
        public boolean filled() {
            if (desalter == null) return true;
            var read = plant.world.levelRead(fluidId(desalter));
            var s = read == null ? null : read.state();
            if (s == null) return false;
            double[] v = s.phaseVolumes();
            boolean before = full;
            full = !(v[2] > 0) && s.volume() >= (1 - FULL_BAND) * s.capacity();
            if (full != before || filling++ % 600 == 0)
                IChemE.LOGGER.info("review_operation filling t={} full={} gas_m3={} oil_m3={} water_m3={} capacity_m3={} P_kPa={} T_K={} status=\"{}\"", plant.world.onlineTick(), full,
                        String.format(Locale.ROOT, "%.2f", v[2]), String.format(Locale.ROOT, "%.2f", v[0]), String.format(Locale.ROOT, "%.3f", v[1]),
                        String.format(Locale.ROOT, "%.1f", s.capacity()), String.format(Locale.ROOT, "%.1f", s.pressure() / 1000),
                        String.format(Locale.ROOT, "%.1f", s.temperature()), plant.world.view(fluidId(desalter)).status());
            return full;
        }

        /** How far V-101 may stand below its mixed inlet temperature ({@link #mixedInlet}) and count as warm, K. */
        public static final double WARM_BAND = 10;
        /** V-101's mixed inlet temperature, K, from its first read's pressure ({@link #cold}); NaN before it. */
        private double mixed = Double.NaN;

        /**
         * Why V-101 is too cold to desalt, or null where it is warm (always without a desalter): its temperature at least its
         * mixed inlet temperature ({@link #mixedInlet}, at its pressure as first read) less {@link #WARM_BAND} (the owner's
         * (k2), 2026-11-27: in place of the startup heater's set outlet less the band, which the cold wash keeps V-101 8 to 9 K
         * under). Cold crude settles badly: at 299 K the crude stands at 11.6 mPa s, the field's drop is the 0.1 mm floor and
         * the carry-over law sends 98.9 % of the wash out with the oil (batch 2026-11-24-test-world-desalter, (i2), run 55; at
         * 393 K and 1.39 mPa s none).
         */
        public @Nullable String cold() {
            if (desalter == null) return null;
            var read = plant.world.levelRead(fluidId(desalter));
            var s = read == null ? null : read.state();
            if (s != null && Double.isNaN(mixed)) mixed = mixedInlet(plant.world.model(), input, s.pressure());
            if (s != null && s.temperature() >= mixed - WARM_BAND) return null;
            return String.format(Locale.ROOT, "the desalter is cold: %s K against its mixed inlet's %.2f K", s == null ? "no state" : String.format(Locale.ROOT, "%.1f", s.temperature()), mixed);
        }

        /**
         * V-101's mixed inlet temperature, K (the owner's (k2), 2026-11-27): the crude, the design's feed {@code design} at
         * the startup heater's set outlet ({@link #STARTUP_OUTLET}), mixed with its wash, {@link #WASH_SHARE} of the crude's
         * oil by mass of water at {@link #WATER_TEMPERATURE} (the streams the plant sets: the crude supply carries the design's
         * feed, the wash line {@link #WASH_SHARE} of its oil), at {@code pressure}, Pa: their fluid enthalpies summed and
         * that sum's equilibrium (an adiabatic mix). The heater's set outlet, not its reading: a cold heater would make a cold
         * mix and pass a cold desalter. NaN where the mix has no equilibrium.
         */
        public static double mixedInlet(FluidThermodynamics model, V3ColumnInput design, double pressure) {
            var ids = model.components();
            double[] crude = new double[ids.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
            for (int c = 0; c < flows.length; c++) {
                int i = ids.indexOf(design.componentBasis().componentId(c));
                if (i >= 0) crude[i] += flows[c];
            }
            int water = ids.indexOf("Water");
            double[] mw = model.molecularWeights();
            double oil = 0;
            for (int i = 0; i < crude.length; i++) if (i != water) oil += crude[i] * mw[i];
            double[] wash = new double[crude.length], both = crude.clone();
            wash[water] = WASH_SHARE * oil / mw[water];
            both[water] += wash[water];
            double h = model.flashTP(STARTUP_OUTLET, pressure, crude.clone(), () -> {}).fluidEnthalpy() + model.flashTP(WATER_TEMPERATURE, pressure, wash.clone(), () -> {}).fluidEnthalpy();
            var mix = model.equilibriumPH(STARTUP_OUTLET, pressure, h, both, () -> {});
            return mix == null ? Double.NaN : mix.temperature();
        }

        /** Each fired heater's sides, outlet K and duty kW, with their burners' demand, firing, fuel and alarms. */
        private List<String> heaterReadings() {
            var outlets = new ArrayList<String>();
            for (var h : heaters) {
                var ids = com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, h);
                for (long id : ids) {
                    var heat = plant.world.view(id).heat();
                    outlets.add(heat == null ? "-" : String.format(Locale.ROOT, "%.1f/%.0fkW", heat.outletTemperature(), heat.heatWatt() / 1000));
                    long burners = plant.world.burners().burnersOf(id);
                    if (burners != 0) {
                        var b = plant.world.burners().view(burners);
                        outlets.add(b == null ? "burners -" : String.format(Locale.ROOT, "burners demand=%.0fkW fired=%.0fkW fuel=%.3fkg/s %s", b.demand() / 1000, b.fired() / 1000, b.fuelFlow(), b.alarms()));
                    }
                }
            }
            return outlets;
        }

        /**
         * The share of the design feed's moles the column's feed carries, at least, for {@link #fed} and at the review's end.
         * The charge pump holds 1.05 times the design flow, and V-101, full, passes on what it takes in less its brine, so a
         * running start reads near the design (the column's feed valve regulates on its feed account, up to twice its aim). A
         * feed valve that stays shut, or a trickle at its crossing, reads near zero (batch 2026-11-24-test-world-desalter, run
         * 33: the review passed with nothing through V-101).
         */
        public static final double FEED_SHARE = .5;
        /**
         * The least molar mass of a feed that carries the charge, kg/mol: the crude reads 0.224, the line's placeholder
         * nitrogen 0.028 and water 0.018 (batch 2026-11-24-test-world-desalter, finding (N)).
         */
        public static final double CHARGE_MOLAR_MASS = .05;
        /**
         * How long the feed carries the charge before {@link #fed} holds, online ticks: past the line's placeholder gas (run 45:
         * 812 kg in H-101's line, a few seconds of half the design feed) and a first slug at the valve's opening.
         */
        public static final int FED_TICKS = 300;
        /** {@link #fed} reads the column's feed every this many calls, and logs every {@code FED_LOG} reads. */
        static final int FED_READ = 20, FED_LOG = 15;
        private long fedSince = -1;
        private int fedCalls;

        /**
         * Whether the column's feed carries the charge: its accepted nozzle reading at least {@link #FEED_SHARE} of the design
         * feed's moles, at a molar mass of at least {@link #CHARGE_MOLAR_MASS}, with the feed valve's island not held, at every
         * read for {@link #FED_TICKS} online ticks (owner, 2026-11-26: the start ends only on a column that the charge feeds;
         * run 54: a held island's last reading carried the charge for 300 ticks while nothing moved). Logs the reading, the feed valve's
         * status and flow and V-101's pressure every {@link #FED_LOG} reads and when the reading starts or stops carrying.
         */
        public boolean fed() {
            if (fedCalls++ % FED_READ != 0) return false;
            long now = plant.world.onlineTick();
            var view = AssemblyService.operation(plant.level, plant.column.origin(), null);
            var feed = view == null ? null : view.compositions().stream().filter(c -> c.kind() == OperationView.CompositionKind.FEED).findFirst()
                    .map(OperationView.Composition::state).orElse(null);
            double design = java.util.Arrays.stream(input.feedComponentMolarFlowsMolPerSecond()).sum();
            String valve = "-";
            boolean advancing = false;
            var unit = plant.world.column(plant.position(plant.column.origin()));
            if (unit != null) for (var s : unit.stations())
                if (s.port() == com.wormzjl.icheme.science.plant.column.Port.FEED) {
                    var v = plant.world.view(s.valve());
                    valve = String.format(Locale.ROOT, "%s %.3f kg/s", v.status(), v.massFlow());
                    advancing = !v.status().startsWith("HELD");
                }
            // A held island keeps its last accepted reading and advances no time: it carries nothing (run 54).
            boolean carries = advancing && feed != null && feed.source() == OperationView.ReadingSource.NOZZLE && feed.molarFlow() >= FEED_SHARE * design
                    && feed.massFlow() >= CHARGE_MOLAR_MASS * feed.molarFlow();
            boolean changed = carries != fedSince >= 0;
            if (!carries) fedSince = -1;
            else if (fedSince < 0) fedSince = now;
            if (changed || fedCalls / FED_READ % FED_LOG == 0) {
                var held = desalter == null ? null : plant.world.view(fluidId(desalter)).state();
                IChemE.LOGGER.info("review_operation fed t={} carries={} since={} source={} mol_s={} kg_s={} design_mol_s={} feed_valve=\"{}\" desalter_kPa={}", now, carries, fedSince,
                        feed == null ? "-" : feed.source(), feed == null ? "-" : String.format(Locale.ROOT, "%.2f", feed.molarFlow()),
                        feed == null ? "-" : String.format(Locale.ROOT, "%.2f", feed.massFlow()), String.format(Locale.ROOT, "%.2f", design), valve,
                        held == null ? "-" : String.format(Locale.ROOT, "%.1f", held.pressure() / 1000));
            }
            return fedSince >= 0 && now - fedSince >= FED_TICKS;
        }

        /** The pure component {@code id} on the network's axis, as mole fractions. */
        public double[] only(MaterialCatalog catalog, String id) {
            var ids = new ArrayList<>(catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog)).components());
            ids.add("Water");
            var axis = new MaterialAxis(ids);
            double[] z = new double[axis.size()];
            z[axis.requireIndex(id)] = 1;
            return z;
        }

        /** The design's feed on the network's axis, as mole fractions. */
        public double[] crude(MaterialCatalog catalog) {
            var ids = new ArrayList<>(catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog)).components());
            ids.add("Water");
            var axis = new MaterialAxis(ids);
            double[] z = new double[axis.size()];
            double[] flows = input.feedComponentMolarFlowsMolPerSecond();
            double total = 0;
            for (double f : flows) total += f;
            for (int c = 0; c < flows.length; c++) z[axis.requireIndex(input.componentBasis().componentId(c))] += flows[c] / total;
            return z;
        }

        /**
         * Puts the heaters on their design set points (FIRING), when the plant has any: H-101's coils at the tower's feed
         * temperature, H-102's at {@link #STARTUP_OUTLET}. A built fired heater fires at {@code HeatUnit.FIRING}'s 300 °C until
         * then, so the start calls this before any crude moves (owner, 2026-11-25: "the setpoint is wrong from the beginning").
         */
        public void light(String[] failure) {
            if (heater != null) try {
                fire();
            } catch (RuntimeException e) {
                failure[0] = "heater: " + e.getMessage();
            }
        }

        /** The alarms that stop a drum's firing or its fuel: none may stand on steam at its set. */
        static final java.util.Set<com.wormzjl.icheme.runtime.fluid.EquipmentAlarm> TRIPS = java.util.EnumSet.of(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.BOIL_DRY,
                com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.NO_FUEL, com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.NOT_COMBUSTIBLE,
                com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.DRUM_PRESSURE_HIGH);

        /** Whether the tower loop carries {@link #WATER_READY} of the condenser's design water or more. */
        private boolean watered() {
            return circulation() >= WATER_READY * java.util.Objects.requireNonNull(options.utilities()).condenserWater();
        }

        /**
         * Whether every drum's last cycle stands at its outlet, {@code BoilerLaws.outlet(BOILER_SET)} (within 0.1 %; batch
         * 2026-12-11-boiler-one-pressure), with no {@link #TRIPS} alarm. Read on the pressure, not on a steam flow: while the column takes
         * none the steam account fills and the release stops.
         */
        private boolean steaming() {
            double outlet = com.wormzjl.icheme.science.fluid.network.BoilerLaws.outlet(BOILER_SET);
            for (var b : boilers) {
                var r = plant.world.boilers().operation().reading(fluidId(b));
                if (r == null || !(r.pressure() >= outlet * (1 - 1e-3)) || !java.util.Collections.disjoint(r.alarms(), TRIPS)) return false;
            }
            return true;
        }

        /** The circulation pump's mass flow, kg/s: the loop's, through the condenser's tubes; 0 without one. */
        public double circulation() {
            return cwPump == null ? 0 : Math.abs(plant.world.view(fluidId(cwPump)).massFlow());
        }

        /**
         * The circulation pump's set before its motor has power (D19, batch 2026-12-10-test-world-utilities), as {@link #hold} sets the
         * charge pump's: its flow on its control ({@link Utilities#circulation}, m³/s at suction, as its page's Apply sets it), its
         * drive on in {@code REGULATE_FLOW}. The loop has no valve: a drive at its default, full speed runs the pump out into the
         * open loop at 1 245 kg/s, its NPSH3 6.07 m and sigma 1.86 (CAVITATION). True once queued; false while the pump has no drive
         * yet, and the motors wait. Always true without a tower.
         */
        private boolean circulationHeld() {
            if (circulationHeld || cwPump == null) return true;
            long pump = fluidId(cwPump);
            var driver = plant.world.shafts().driverOf(pump);
            if (driver == null) return false;
            double flow = java.util.Objects.requireNonNull(options.utilities()).circulation();
            target(cwPump, flow, 0);
            var s = driver.settings();
            plant.world.shafts().queue(new ShaftTrains.Configure(driver.id(), new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_FLOW, s.setPoint(), s.powerLimit(), s.ratio())));
            circulationHeld = true;
            IChemE.LOGGER.info("review_operation circulation_pump hold t={} pump={} driver={} mode={} set_m3_s={}", plant.world.onlineTick(), pump, driver.id(),
                    ShaftTrain.Mode.REGULATE_FLOW, String.format(Locale.ROOT, "%.4f", flow));
            return true;
        }

        private boolean circulationHeld;

        /**
         * A controller box of the unit's own ({@link UnitPermissives}): {@code name}, beside {@code beside}, on readings of
         * {@code read}; it works the drive of {@code pump}, or only sounds where that is null. {@code program}: from the reading of a channel's name and the drive.
         */
        private record Guard(String name, Vessel beside, Vessel read, @Nullable Vessel pump,
                             java.util.function.BiFunction<java.util.function.Function<String, java.util.UUID>, Long, com.wormzjl.icheme.client.gui.control.ProgramDraft> program) {}

        /** The boxes placed, by name. */
        private final Map<String, BlockPos> guards = new java.util.LinkedHashMap<>();
        private boolean guarded;

        /** The circulation pump's permissive on its basin; an alarm on each pump that a shut line can leave without flow, and on the desalter. The column's own pumps are booked by the column, and a heater's fire follows its coil's flow. */
        private List<Guard> guardList() {
            var out = new ArrayList<Guard>();
            if (cwPump != null) out.add(new Guard("Basin low level", cwPump, tower, cwPump, (read, driver) -> UnitPermissives.basin(read.apply("basin_level"), driver)));
            if (chargePump != null) out.add(noFlow("Charge pump no flow", chargePump, designFeed()));
            if (washPump != null) out.add(noFlow("Wash pump no flow", washPump, WASH_SHARE * designFeed()));
            if (desalter != null) out.add(new Guard("Desalter temperature", desalter, desalter, null, (read, none) -> UnitPermissives.desalter(read.apply("temperature"))));
            return out;
        }

        private static Guard noFlow(String name, Vessel pump, double design) {
            return new Guard(name, pump, pump, null, (read, none) -> UnitPermissives.noFlow(read.apply("flow_rate"), read.apply("shaft_speed"), UnitPermissives.NO_FLOW * design));
        }

        /**
         * The boxes of {@link #guardList}, each placed near its machine with its saved program and on one data cable with the drive it works, its
         * pump and the unit it reads. Asked again each tick until every socket is bound.
         */
        private boolean guarded() {
            if (guarded) return true;
            var list = guardList();
            for (var g : list) guards.computeIfAbsent(g.name(), k -> {
                var at = freeCell(g.beside().origin(), 3);
                YardKit.panel(plant, at, Direction.NORTH, false);
                return at;
            });
            var all = new ArrayList<List<DataPort>>();
            for (var g : list) {
                var driver = g.pump() == null ? null : plant.world.shafts().driverOf(fluidId(g.pump()));
                if (g.pump() != null && driver == null) return false;
                var ports = new ArrayList<DataPort>();
                ports.add(YardKit.port(plant, guards.get(g.name())));
                if (g.pump() != null) {
                    ports.add(PlantBuilder.port(plant, g.pump().origin(), CableMedium.DATA));
                    ports.add(drivePort(driver.id()));
                }
                ports.add(PlantBuilder.port(plant, g.read().origin(), CableMedium.DATA));
                if (ports.contains(null)) return false;
                all.add(ports);
            }
            for (int i = 0; i < list.size(); i++) {
                var g = list.get(i);
                PlantBuilder.lay(plant, all.get(i), CableMedium.DATA);
                var at = guards.get(g.name());
                var box = (com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) java.util.Objects.requireNonNull(plant.level.getBlockEntity(at));
                var read = java.util.Objects.requireNonNull(PlantBuilder.port(plant, g.read().origin(), CableMedium.DATA));
                long driver = g.pump() == null ? 0 : plant.world.shafts().driverOf(fluidId(g.pump())).id();
                YardKit.program(plant.world, box.identity(), ControlExamples.programFacts(g.program().apply(channel -> YardKit.builtIn(read, channel), driver), true), g.name());
                IChemE.LOGGER.info("review_operation box \"{}\" t={} at={} drive={}", g.name(), plant.world.onlineTick(), at.toShortString(), driver);
            }
            guarded = true;
            return true;
        }

        /** The online tick {@link #set} finished at, or -1. */
        private long setAt = -1;

        /**
         * The plant's settings, all at once, as the engine binds what was built (owner, 2026-12-24: a plant is built with its running sets
         * and every control on, and comes up by itself): the drums' set, the circulation pump's flow, the
         * motors' power, the controller boxes, the column pumps' drives in head regulation, the charge and wash pumps' targets, the heaters' sets, the column
         * started. Nothing here waits for the process. Asked again each tick until it returns true or names a {@code failure}.
         */
        public boolean set(String[] failure) {
            if (setAt >= 0) return true;
            // Each drive its set before it has power.
            if (!drumsSet() || !circulationHeld() || !motorsWired() || !chargeDriven() || !guarded() || !prepareColumnDrives()) return false;
            holdCharge(failure);
            if (failure[0] == null) light(failure);
            if (failure[0] == null) start(failure);
            if (failure[0] != null) return false;
            setAt = plant.world.onlineTick();
            IChemE.LOGGER.info("review_operation set t={}", setAt);
            return true;
        }

        /** Online ticks since {@link #set}, 0 before it. */
        public long sinceSet() {
            return setAt < 0 ? 0 : plant.world.onlineTick() - setAt;
        }

        /** What the plant has reached since {@link #set}, by name, with the online tick it was first seen at ({@link #up}). */
        private final Map<String, Long> reached = new java.util.LinkedHashMap<>();

        private boolean reached(String what, boolean now) {
            if (now && reached.putIfAbsent(what, plant.world.onlineTick()) == null)
                IChemE.LOGGER.info("review_operation reached \"{}\" t={} since_set={}", what, plant.world.onlineTick(), plant.world.onlineTick() - setAt);
            return now;
        }

        /** The share of the column's design feed, by mass, a product flows at, at least, to count as made ({@link #up}). */
        private static final double PRODUCT_SHARE = .01;

        /**
         * For the reviews, which ask it every tick: whether the plant has come up by itself, the desalter full and warm and the column past
         * its first solve with its feed carrying the charge ({@link #fed}). Logs the first tick of each step on the way: the condenser's
         * water at half its design, the steam at its set, the desalter full, the column's table, its feed and each product.
         */
        public boolean up() {
            if (setAt < 0) return false;
            if (tower != null) {
                reached("condenser water at half flow", watered());
                reached("steam at its set", steaming());
            }
            boolean filled = filled(), past = past(), warm = cold() == null, fed = fed();
            if (desalter != null) reached("desalter full", filled);
            reached("column table", past);
            reached("column fed for " + FED_TICKS + " ticks", fed);
            var unit = plant.world.column(plant.position(plant.column.origin()));
            if (unit != null) for (var s : unit.stations())
                if (!s.port().inlet() && s.valve() != 0) reached("product " + s.port() + s.index(), Math.abs(plant.world.view(s.valve()).massFlow()) > PRODUCT_SHARE * designFeed());
            return reached("up", filled && past && warm && fed);
        }

        /** The design's feed, kg/s. */
        private double designFeed() {
            double kg = 0;
            double[] flows = input.feedComponentMolarFlowsMolPerSecond(), weights = plant.world.model().molecularWeights();
            var ids = plant.world.model().components();
            for (int k = 0; k < flows.length; k++) if (flows[k] > 0) kg += flows[k] * weights[ids.indexOf(input.componentBasis().componentId(k))];
            return kg;
        }

        /**
         * The plant's own utilities' readings at online tick {@code ticks}, one line each (nothing without them): each boiler's
         * last cycle (pressure, temperature, liquid against its level volume, steam, feed, blowdown, firing, fuel, dissolved
         * solids, hardness, scale, alarms, notices); the tower's basin (liquid against its level volume, its cycle's makeup and
         * blowdown, its dissolved solids) and its fill (fan share, spray flow and temperature, fill outlet, duty, status); the
         * circulation pump (flow, speed share, status); and what the column's steam valve passes.
         */
        public void utilityLines(long ticks) {
            if (tower == null) return;
            var operation = plant.world.boilers().operation();
            for (int k = 0; k < boilers.size(); k++) {
                long id = fluidId(boilers.get(k));
                var r = operation.reading(id);
                if (r == null) {
                    IChemE.LOGGER.info("review_operation t={} boiler={} unit={} reading=none status=\"{}\"", ticks, k + 1, id, plant.world.view(id).status());
                    continue;
                }
                IChemE.LOGGER.info("review_operation t={} boiler={} P_kPa={} T_K={} liquid_m3={} level_m3={} steam_kg_s={} feed_kg_s={} blowdown_kg_s={} firing_kW={} fuel_kg_s={} tds_mg_kg={} hardness_mg_kg={} scale_kg={} alarms={} notices={}",
                        ticks, k + 1, String.format(Locale.ROOT, "%.1f", r.pressure() / 1000), String.format(Locale.ROOT, "%.2f", r.temperature()),
                        String.format(Locale.ROOT, "%.2f", r.liquidVolume()), String.format(Locale.ROOT, "%.2f", r.levelVolume()), String.format(Locale.ROOT, "%.3f", r.steam()),
                        String.format(Locale.ROOT, "%.3f", r.feed()), String.format(Locale.ROOT, "%.4f", r.blowdown()), String.format(Locale.ROOT, "%.0f", r.firing() / 1000),
                        String.format(Locale.ROOT, "%.4f", operation.fuelFlow(id, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.FUEL)),
                        String.format(Locale.ROOT, "%.1f", r.tds() * 1e6), String.format(Locale.ROOT, "%.1f", r.hardness() * 1e6), String.format(Locale.ROOT, "%.4f", r.scaleKg()),
                        r.alarms(), r.notices());
            }
            long basin = fluidId(tower);
            var sample = plant.world.towers().sample(basin);
            var rates = plant.world.towers().rates(basin);
            var view = plant.world.view(basin);
            var t = view.tower();
            var fill = t == null || t.rates() == null ? null : t.rates();
            var treated = t == null ? null : t.water();
            IChemE.LOGGER.info("review_operation t={} tower liquid_m3={} level_m3={} makeup_kg_s={} blowdown_kg_s={} tds_mg_kg={} fan_share={} spray_kg_s={} return_K={} fill_out_K={} duty_kW={} alarms={} status=\"{}\"",
                    ticks, sample == null ? "-" : String.format(Locale.ROOT, "%.1f", sample.liquidVolume()),
                    String.format(Locale.ROOT, "%.1f", com.wormzjl.icheme.science.fluid.network.TowerLaws.level(tower.shape().coolingTower())),
                    rates == null ? "-" : String.format(Locale.ROOT, "%.2f", rates[0]), rates == null ? "-" : String.format(Locale.ROOT, "%.3f", rates[1]),
                    treated == null || treated.tds() == null ? "-" : String.format(Locale.ROOT, "%.1f", treated.tds() * 1e6),
                    fill == null ? "-" : String.format(Locale.ROOT, "%.3f", fill.fill().speed()), fill == null ? "-" : String.format(Locale.ROOT, "%.1f", fill.inletFlow()),
                    fill == null ? "-" : String.format(Locale.ROOT, "%.2f", fill.inletTemperature()), fill == null ? "-" : String.format(Locale.ROOT, "%.2f", fill.fill().outletTemperature()),
                    fill == null ? "-" : String.format(Locale.ROOT, "%.0f", fill.fill().dutyWatt() / 1000), plant.world.towers().alarms(basin), view.status());
            long pump = fluidId(cwPump);
            // Its suction (batch 2026-12-10-test-world-utilities, D15): NPSH available and NPSH3 at its flow, m, and their ratio
            // sigma, which the CAVITATION word reads against inception (Wear.INCEPTION).
            var suction = plant.world.health().suction(pump);
            IChemE.LOGGER.info("review_operation t={} circulation_pump permitted={} kg_s={} design_kg_s={} speed_share={} npsh_available_m={} npsh3_m={} sigma={} status=\"{}\"", ticks, guarded,
                    String.format(Locale.ROOT, "%.1f", circulation()), String.format(Locale.ROOT, "%.1f", java.util.Objects.requireNonNull(options.utilities()).condenserWater()),
                    String.format(Locale.ROOT, "%.3f", plant.world.shafts().share(pump)), String.format(Locale.ROOT, "%.2f", suction.available()),
                    String.format(Locale.ROOT, "%.2f", suction.required()), String.format(Locale.ROOT, "%.3f", suction.sigma()), plant.world.view(pump).status());
            var unit = plant.world.column(plant.position(plant.column.origin()));
            if (unit != null) for (var s : unit.stations())
                if (s.port() == com.wormzjl.icheme.science.plant.column.Port.STEAM) {
                    var v = plant.world.view(s.valve());
                    IChemE.LOGGER.info("review_operation t={} steam_valve status=\"{}\" kg_s={} header=\"{}\"", ticks, v.status(), String.format(Locale.ROOT, "%.3f", v.massFlow()),
                            plant.world.view(id(steamLine)).status());
                }
        }

        /** Checks the column's multistructure (the assembly's Check, stored with its report): whether it is complete. */
        public boolean complete() {
            var entry = AssemblyService.validate(plant.level, plant.controller());
            return entry != null && entry.status() == AssemblyStore.Status.COMPLETE;
        }

        /** Validates the plant complete and starts its column. */
        public void start(String[] failure) {
            var entry = AssemblyService.validate(plant.level, plant.controller());
            if (entry == null || entry.status() != AssemblyStore.Status.COMPLETE) {
                failure[0] = "not complete: " + plant.faults();
                return;
            }
            var refused = AssemblyService.start(plant.level, plant.column.origin());
            if (refused != null) {
                for (var s : entry.report().slots()) {
                    var at = BlockPos.of(s.at());
                    IChemE.LOGGER.info("review_operation slot={}#{} at={} block={} registered={}", s.slot().part(), s.slot().index(), at.toShortString(),
                            plant.level.getBlockState(at).getBlock().getDescriptionId(), plant.world.at(plant.position(at)).isPresent());
                }
                failure[0] = "start refused: " + refused;
                return;
            }
            IChemE.LOGGER.info("review_operation status=STARTED slots={} column={} devices={} design_kmol_h={}", entry.report().slots().size(),
                    plant.column.origin().toShortString(), plant.devices.size(),
                    String.format(Locale.ROOT, "%.1f", java.util.Arrays.stream(input.feedComponentMolarFlowsMolPerSecond()).sum() * 3.6));
        }

        /** The reviewer stands north of the column, facing it, at noon. */
        public void spawn() {
            plant.level.setDefaultSpawnPos(plant.base.offset(4, 0, -30), 0);
            plant.level.setDayTime(6000);
        }

        /**
         * Holds the tick until no solve runs on a worker: a GameTest server ticks flat out and would run far ahead of the solves
         * a cycle waits for. A ready job waits for this thread to dispatch it, and a finished one to drain it, so neither counts.
         * A finished one is drained here while another runs: left till that one ends, it would count as answered past its limit, and its network be held for another's solve.
         * Always true.
         */
        public boolean paced() {
            var server = plant.level.getServer();
            while (running(ProcessSolveServices.diagnostics(server)) > 0) try {
                if (ProcessSolveServices.diagnostics(server).pendingCompletions() > 0) com.wormzjl.icheme.runtime.ProcessSolveCoordinator.drainCompletedCalculations(server);
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            return true;
        }

        private static int running(ProcessSolveServices.Diagnostics d) {
            return d.outstandingJobs() - d.readyJobs() - d.pendingCompletions();
        }

        /** Whether the column is past its first solve: running, limited, upset or not ready. */
        public boolean past() {
            var view = plant.world.columnView(plant.position(plant.column.origin()));
            return view != null && view.phase() != OperationView.Phase.STARTING;
        }

        /**
         * The column's Operation view at report {@code n}: its phase, its streams and its duties. Returns whether the column
         * runs on a solved table: RUNNING, its last solve not refused, neither passing its feed nor off its table.
         */
        public boolean report(int n) {
            long ticks = plant.world.onlineTick();
            var view = plant.world.columnView(plant.position(plant.column.origin()));
            if (view == null) {
                IChemE.LOGGER.info("review_operation t={} view=none", ticks);
                return false;
            }
            var named = view.conditions().stream().map(c -> c.condition().name()).toList();
            boolean solved = view.phase() == OperationView.Phase.RUNNING && !view.refused() && !named.contains("PASSING") && !named.contains("OFF_TABLE");
            IChemE.LOGGER.info("review_operation t={} phase={} conditions={} alpha={} ruleA={} refused={} engine=\"{}\"", ticks, view.phase(), view.conditions().stream().map(c -> c.condition().name()).toList(),
                    String.format(Locale.ROOT, "%.3f", view.alpha()), view.ruleA(), view.refused(), view.engine());
            // The supplies: the feed's generator, and the steam's and the condenser water's where the plant makes neither.
            for (var at : java.util.Arrays.asList(feed, steam, water)) {
                if (at == null) continue;
                var d = plant.world.registrations().get(id(at)).device();
                IChemE.LOGGER.info("review_operation t={} generator={} bore={} on={} status=\"{}\"", ticks, at.toShortString(), d.geometry().diameter(), d.generatorEnabled(),
                        plant.world.view(d.id()).status());
            }
            var unit = plant.world.column(plant.position(plant.column.origin()));
            if (unit != null) for (var s : unit.stations())
                if (s.port().inlet()) IChemE.LOGGER.info("review_operation t={} port={}{} device={} valve={} port_status=\"{}\" valve_status=\"{}\" wakes={}", ticks, s.port(), s.index(),
                        s.device(), s.valve(), plant.world.view(s.device()).status(), plant.world.view(s.valve()).status(),
                        com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.couplingWakes.sum());
            // The condenser's water: its generator's line, or the circulation pump's on the tower loop.
            IChemE.LOGGER.info("review_operation t={} solver={} feed_line=\"{}\" water_line=\"{}\"", ticks,
                    com.wormzjl.icheme.runtime.ProcessSolveServices.diagnostics(plant.level.getServer()), plant.world.view(id(feed != null ? feed : feedLine)).status(),
                    water != null ? plant.world.view(id(water)).status() : cwPump != null ? plant.world.view(fluidId(cwPump)).status() : "-");
            utilityLines(ticks);
            for (var s : view.streams())
                IChemE.LOGGER.info("review_operation t={} stream={}{} kmol_h={} T={} P_kPa={} held={}", ticks, s.port(), s.index(),
                        String.format(Locale.ROOT, "%.2f", s.rate() * 3.6), String.format(Locale.ROOT, "%.1f", s.temperature()),
                        String.format(Locale.ROOT, "%.1f", s.pressure() / 1000), String.format(Locale.ROOT, "%.2f", s.held()));
            for (var d : view.duties())
                IChemE.LOGGER.info("review_operation t={} duty={}{} booked_kW={} solved_kW={}", ticks, d.kind(), d.index(),
                        String.format(Locale.ROOT, "%.1f", d.booked() / 1000), String.format(Locale.ROOT, "%.1f", d.solved() / 1000));
            // The crude unit's units: each heat side's status, outlet and duty, the charge pump's status.
            if (heater != null) {
                var units = new ArrayList<>(coolers);
                units.addAll(heaters);
                if (startupHeater != null) units.add(startupHeater);
                for (var v : plant.structures)
                    if (v.shape().kind() == Kind.EXCHANGER && !coolers.contains(v) && !condensers.contains(v)) units.add(v);
                for (var v : units) {
                    var ids = com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, v);
                    var sides = com.wormzjl.icheme.science.equipment.HeatSides.of(v.shape());
                    for (int i = 0; i < Math.min(ids.length, sides.size()); i++) {
                        var side = plant.world.view(ids[i]);
                        var heat = side.heat();
                        IChemE.LOGGER.info("review_operation t={} unit={}@{} side={} status=\"{}\" outlet_K={} duty_kW={}", ticks, v.shape().kind(), v.origin().toShortString(), sides.get(i).side(),
                                side.status(), heat == null ? "-" : String.format(Locale.ROOT, "%.1f", heat.outletTemperature()), heat == null ? "-" : String.format(Locale.ROOT, "%.0f", heat.heatWatt() / 1000));
                    }
                }
                for (int j = 1; j < pumps.size() - 1; j++)
                    IChemE.LOGGER.info("review_operation t={} pa{}_loop status=\"{}\" draw=\"{}\"", ticks, j, plant.world.view(id(PlantBuilder.front(pumps.get(j), Role.DISCHARGE))).status(),
                            plant.world.view(id(front(plant.column, Role.PUMPAROUND_DRAW, j - 1))).status());
                var pump = pumps.getLast();
                IChemE.LOGGER.info("review_operation t={} charge_pump status=\"{}\" fuel=\"{}\"", ticks, plant.world.view(id(PlantBuilder.front(pump, Role.DISCHARGE))).status(),
                        fuels.stream().map(f -> plant.world.view(id(f)).status()).toList());
                if (chargePump != null) chargeCheck(ticks, n);
                if (desalter != null) {
                    var held = plant.world.view(fluidId(desalter));
                    // Its built-in controls (D1, D2): its pressure, its interface over its body bottom and its water layer.
                    var state = held.state();
                    var geometry = held.tank() == null ? null : held.tank().geometry();
                    double water = state == null ? Double.NaN : state.phaseVolumes()[1];
                    IChemE.LOGGER.info("review_operation t={} desalter status=\"{}\" T_K={} P_kPa={} interface_m={} water_m3={} wash=\"{}\" brine=\"{}\"", ticks, held.status(),
                            state == null ? "-" : String.format(Locale.ROOT, "%.1f", state.temperature()), state == null ? "-" : String.format(Locale.ROOT, "%.1f", state.pressure() / 1000),
                            geometry == null || state == null ? "-" : String.format(Locale.ROOT, "%.3f", geometry.heightAt(Math.min(water, geometry.capacity()))),
                            state == null ? "-" : String.format(Locale.ROOT, "%.3f", water), plant.world.view(id(wash)).status(), plant.world.view(id(ends.get(BRINE))).status());
                    // Its salt over the last slice, mg of sodium chloride per kg of oil, and each nozzle's line flow (F3).
                    var salt = held.tank() == null ? null : held.tank().desalter();
                    IChemE.LOGGER.info("review_operation t={} desalter salt_in_mg_kg={} salt_out_mg_kg={} removed={} wash_kg_kg={}", ticks,
                            salt == null || salt.saltIn() == null ? "-" : String.format(Locale.ROOT, "%.3f", salt.saltIn()),
                            salt == null || salt.saltOut() == null ? "-" : String.format(Locale.ROOT, "%.3f", salt.saltOut()),
                            salt == null || salt.removed() == null ? "-" : String.format(Locale.ROOT, "%.4f", salt.removed()),
                            salt == null || salt.wash() == null ? "-" : String.format(Locale.ROOT, "%.4f", salt.wash()));
                    for (var o : held.outlets())
                        IChemE.LOGGER.info("review_operation t={} desalter nozzle face={} port={} kg_s={}", ticks, o.face(), o.port(), String.format(Locale.ROOT, "%.3f", o.massFlow()));
                }
                IChemE.LOGGER.info("review_operation t={} burners heaters={}", ticks, heaterReadings());
            }
            if (view.solve() != null)
                IChemE.LOGGER.info("review_operation t={} solve trigger={} route={} age_s={}", ticks, view.solve().trigger(), view.solve().route(),
                        String.format(Locale.ROOT, "%.0f", view.solve().age()));
            IChemE.LOGGER.info("review_operation t={} report={} solved_table={}", ticks, n, solved);
            return solved;
        }

        /** A held plant's bounds (the review's hold, batch 2026-12-10-test-world-utilities): pressure and level and flow as shares, the fill's outlet in K. */
        public static final double HOLD_PRESSURE = .05, HOLD_LEVEL = .10, HOLD_FLOW = .05, HOLD_TEMPERATURE = 2;

        /**
         * Whether the plant holds steady now (the review's hold, batch 2026-12-10-test-world-utilities): the column on a solved
         * table, with no {@code STEAM_SHORT} or {@code COOLING_SHORT}; each boiler within {@link #HOLD_PRESSURE} of its set
         * {@link #BOILER_SET}, with no alarm and its liquid within {@link #HOLD_LEVEL} of its level volume; the tower's basin within
         * {@link #HOLD_LEVEL} of its level, the circulation within {@link #HOLD_FLOW} of the condenser's design water and the fill's
         * outlet within {@link #HOLD_TEMPERATURE} K of {@link #WATER_TEMPERATURE}; and no island held anywhere. Logs one line,
         * {@code review_operation t= hold}, and returns what missed, or null.
         */
        public @Nullable String held() {
            long ticks = plant.world.onlineTick();
            var misses = new ArrayList<String>();
            var view = plant.world.columnView(plant.position(plant.column.origin()));
            var named = view == null ? List.<String>of() : view.conditions().stream().map(c -> c.condition().name()).toList();
            if (view == null || view.phase() != OperationView.Phase.RUNNING || view.refused()) misses.add("column " + (view == null ? "none" : view.phase() + (view.refused() ? " refused" : "")));
            for (var c : List.of("PASSING", "OFF_TABLE", "STEAM_SHORT", "COOLING_SHORT")) if (named.contains(c)) misses.add("column " + c);
            var boilerText = new ArrayList<String>();
            if (tower != null) {
                var operation = plant.world.boilers().operation();
                for (int k = 0; k < boilers.size(); k++) {
                    var r = operation.reading(fluidId(boilers.get(k)));
                    if (r == null) {
                        misses.add("boiler " + (k + 1) + " no reading");
                        continue;
                    }
                    double pressure = r.pressure() / BOILER_SET - 1, level = r.levelVolume() > 0 ? r.liquidVolume() / r.levelVolume() - 1 : Double.NaN;
                    boilerText.add(String.format(Locale.ROOT, "%.1f/%.0f%%/%.0f%%", r.pressure() / 1000, 100 * pressure, 100 * level));
                    if (!(Math.abs(pressure) <= HOLD_PRESSURE)) misses.add("boiler " + (k + 1) + " pressure " + String.format(Locale.ROOT, "%.1f kPa", r.pressure() / 1000));
                    if (!(Math.abs(level) <= HOLD_LEVEL)) misses.add("boiler " + (k + 1) + " level " + String.format(Locale.ROOT, "%.2f of %.2f m3", r.liquidVolume(), r.levelVolume()));
                    if (!r.alarms().isEmpty()) misses.add("boiler " + (k + 1) + " alarms " + r.alarms());
                }
            }
            String basinText = "-", flowText = "-", outletText = "-";
            if (tower != null) {
                long basin = fluidId(tower);
                var sample = plant.world.towers().sample(basin);
                double levelVolume = com.wormzjl.icheme.science.fluid.network.TowerLaws.level(tower.shape().coolingTower());
                double basinShare = sample == null ? Double.NaN : sample.liquidVolume() / levelVolume - 1;
                basinText = String.format(Locale.ROOT, "%.0f%%", 100 * basinShare);
                if (!(Math.abs(basinShare) <= HOLD_LEVEL)) misses.add("basin level " + (sample == null ? "none" : String.format(Locale.ROOT, "%.1f of %.1f m3", sample.liquidVolume(), levelVolume)));
                double design = java.util.Objects.requireNonNull(options.utilities()).condenserWater(), flow = circulation() / design - 1;
                flowText = String.format(Locale.ROOT, "%.1f%%", 100 * flow);
                if (!(Math.abs(flow) <= HOLD_FLOW)) misses.add("circulation " + String.format(Locale.ROOT, "%.1f of %.1f kg/s", circulation(), design));
                var t = plant.world.view(basin).tower();
                var rates = t == null ? null : t.rates();
                double outlet = rates == null ? Double.NaN : rates.fill().outletTemperature();
                outletText = String.format(Locale.ROOT, "%.2f", outlet);
                if (!(Math.abs(outlet - WATER_TEMPERATURE) <= HOLD_TEMPERATURE)) misses.add("fill outlet " + outletText + " K");
                for (var a : plant.world.towers().alarms(basin)) misses.add("tower alarm " + a);
            }
            var islands = heldIslands();
            misses.addAll(islands);
            IChemE.LOGGER.info("review_operation t={} hold steady={} column={} conditions={} boilers_kPa_pressure_level={} basin_level={} circulation={} fill_out_K={} held_islands={} misses={}", ticks,
                    misses.isEmpty(), view == null ? "none" : view.phase(), named, boilerText, basinText, flowText, outletText, islands.size(), misses);
            return misses.isEmpty() ? null : String.join("; ", misses);
        }

        /**
         * A boundary line straight out of the {@code n}th {@code role} nozzle: three pipes, a valve on the second (its outlet
         * along the line, or back at the nozzle), then {@code end}. With {@link Options#shutoffs} two pipes more, a shutoff
         * valve on the fourth, named {@code name} in {@link #lines}. A null {@code end}: the last pipe is left free, with the
         * cells round it held, for the caller to route to. Returns
         * the end's position (the last pipe's).
         */
        public BlockPos line(Vessel vessel, Role role, int n, boolean outward, @Nullable BlockState end, String name) {
            return line(vessel, role, n, outward, end, name, true);
        }

        /** {@link #line(Vessel, Role, int, boolean, BlockState, String)}, its valve left out where {@code valve} is false (a line the equipment's own valve works). */
        public BlockPos line(Vessel vessel, Role role, int n, boolean outward, @Nullable BlockState end, String name, boolean valve) {
            var from = front(vessel, role, n);
            var d = out(vessel, role, n);
            int pipes = options.shutoffs() ? 5 : 3;
            for (int k = 0; k <= pipes; k++) {
                var at = from.relative(d, k);
                if (k == pipes && end == null) break;
                var allowed = PlantBuilder.around(from, from.relative(d, k - 1), from.relative(d, k + 1));
                if (!plant.free(at, allowed))
                    throw new IllegalStateException(role + " line blocked at " + at.toShortString() + " (" + name + ", pipe " + k + " along " + d + "): " + plant.why(at, allowed));
            }
            var run = new ArrayList<BlockPos>();
            for (int k = 0; k < (end == null ? pipes - 1 : pipes); k++) run.add(from.relative(d, k));
            for (var at : run) plant.pipe(at);
            plant.paint(name, run);
            if (valve) plant.valves.put(from.relative(d), outward ? d : d.getOpposite());
            if (options.shutoffs()) {
                shutoffs.put(from.relative(d, 3), d);
                lines.put(name, from.relative(d, 3));
            }
            if (end == null) {
                // Held free for the caller's route: the lines laid before it go round.
                for (int k = pipes - 1; k <= pipes + 1; k++) plant.reserved.add(from.relative(d, k));
                return from.relative(d, pipes - 1);
            }
            var at = from.relative(d, pipes);
            plant.level.setBlock(at, end, Block.UPDATE_ALL);
            plant.devices.add(at);
            ends.put(name, at);
            return at;
        }

        /**
         * The charge and wash pumps' drives against their targets, logged at every report ({@link #pump}). The column starts
         * before the crude opens, so the charge line runs to the tower's feed valve from the pump's first flow (with a desalter,
         * through the desalter's pressure valve, shut until the desalter stands at its set). The check waits for the first report
         * at least {@link #CHARGE_TICKS} online ticks (at least 6 of the drives' decisions) after the first report that saw the
         * charge pump's flow ({@link #chargeFlowing}) at which both pumps flow: a pump whose valve downstream is shut stands at
         * its dead head, where its discharge says nothing of its drive (the wash valve shuts while the crude stops). There, once,
         * each pump passes {@link #pump}, else {@link #chargeFault} names the first that does not. A pump that never flows again
         * leaves the check unreached ({@link #chargeChecked}), which the review worlds fail on.
         */
        public void chargeCheck(long ticks, int n) {
            boolean pressure = pumpMode() == ShaftTrain.Mode.REGULATE_PRESSURE;
            double set = options.vacuum() != null ? options.vacuum().chargePressure() : CHARGE_PRESSURE;
            String charge = pump(ticks, "charge_pump", chargePump, pressure ? 0 : options.preheat().chargeSetFlow(), pressure ? set : 0);
            String wash = washPump != null ? pump(ticks, "wash_pump", washPump, 0, WASH_PRESSURE) : null;
            if (chargeFlowing < 0 && plant.world.view(chargeId()).massFlow() > 0) chargeFlowing = ticks;
            boolean flowing = plant.world.view(chargeId()).massFlow() > 0 && (washPump == null || plant.world.view(fluidId(washPump)).massFlow() > 0);
            if (chargeChecked || chargeFlowing < 0 || ticks - chargeFlowing < CHARGE_TICKS || !flowing) return;
            chargeChecked = true;
            IChemE.LOGGER.info("review_operation t={} charge_pump check report={} ticks_since_first_flow={} first_flow_t={} charge=\"{}\" wash=\"{}\"", ticks, n, ticks - chargeFlowing,
                    chargeFlowing, charge == null ? "holds" : charge, wash == null ? "holds" : wash);
            chargeFault = charge != null ? charge : wash;
        }

        /**
         * Pump {@code vessel} (logged as {@code what}): its suction, discharge and rise, its flow at suction (its live suction
         * density), its drive's speed against its top (a creative motor's set speed; a motor's
         * {@link com.wormzjl.icheme.science.machine.Motor#MAXIMUM_RPM}) and its status. It holds where its drive regulates in
         * the mode {@link #holdCharge} set ({@link #pumpMode}), names no automatic word ({@code NO DATA LINK}, {@code NO DUTY
         * TARGET}), runs below its top speed, and its duty lies within 2 % of the target: the discharge pressure its curve gives
         * ({@link com.wormzjl.icheme.runtime.fluid.ShaftTrains#machine}) against {@code pressure} (Pa) where that is above zero, else its flow against {@code flow}
         * (m3/s). Returns null where it holds, else why not.
         */
        private String pump(long ticks, String what, Vessel vessel, double flow, double pressure) {
            long id = fluidId(vessel);
            var view = plant.world.view(id);
            var state = view.state();
            double density = state != null && state.volume() > 0 ? state.mass() / state.volume() : Double.NaN;
            double volume = view.massFlow() / density;
            var driver = plant.world.shafts().driverOf(id);
            var train = driver == null ? null : plant.world.shafts().view(driver.id());
            var machine = driver == null ? null : plant.world.shafts().machine(driver.id());
            double speed = train == null ? Double.NaN : train.driverSpeed();
            double top = driver == null ? Double.NaN : driver.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR ? com.wormzjl.icheme.science.machine.Motor.MAXIMUM_RPM
                    : plant.world.shafts().setSpeed(driver.id());
            double discharge = machine == null ? Double.NaN : machine.pressure();
            var mode = driver == null ? null : driver.settings().mode();
            IChemE.LOGGER.info("review_operation t={} {} suction_kPa={} discharge_kPa={} rise_kPa={}", ticks, what, state == null ? "-" : String.format(Locale.ROOT, "%.1f", state.pressure() / 1000),
                    Double.isFinite(discharge) ? String.format(Locale.ROOT, "%.1f", discharge / 1000) : "-",
                    view.devicePressureChange() == null ? "-" : String.format(Locale.ROOT, "%.1f", view.devicePressureChange() / 1000));
            IChemE.LOGGER.info("review_operation t={} {} set_m3_s={} set_kPa={} flow_m3_s={} kg_s={} suction_kg_m3={} speed_rpm={} top_rpm={} speed_share={} mode={} word={} status=\"{}\"", ticks, what,
                    String.format(Locale.ROOT, "%.5f", flow), String.format(Locale.ROOT, "%.1f", pressure / 1000), String.format(Locale.ROOT, "%.5f", volume),
                    String.format(Locale.ROOT, "%.2f", view.massFlow()), String.format(Locale.ROOT, "%.1f", density), String.format(Locale.ROOT, "%.0f", speed),
                    String.format(Locale.ROOT, "%.0f", top), String.format(Locale.ROOT, "%.3f", plant.world.shafts().share(id)), mode == null ? "-" : mode,
                    machine == null ? "-" : machine.word() == null ? "none" : machine.word(), train == null ? "-" : train.status());
            String status = train == null ? "no train" : train.status();
            if (mode != pumpMode()) return String.format(Locale.ROOT, "the %s's drive does not regulate: mode %s, not %s (%s)", what.replace('_', ' '), mode, pumpMode(), status);
            if (machine == null || machine.word() != null)
                return String.format(Locale.ROOT, "the %s's drive has no duty: %s (%s)", what.replace('_', ' '), machine == null ? "no machine" : machine.word(), status);
            if (!(speed < top * (1 - 1e-3))) return String.format(Locale.ROOT, "the %s's drive stands at its top: %.0f of %.0f rpm (%s)", what.replace('_', ' '), speed, top, status);
            if (pressure > 0 ? !(Math.abs(discharge - pressure) <= .02 * pressure) : !(Math.abs(volume - flow) <= .02 * flow))
                return pressure > 0 ? String.format(Locale.ROOT, "the %s's drive does not hold its discharge: %.1f kPa against %.1f (%s)", what.replace('_', ' '), discharge / 1000, pressure / 1000, status)
                        : String.format(Locale.ROOT, "the %s's drive does not hold its flow: %.5f m3/s against %.5f (%s)", what.replace('_', ' '), volume, flow, status);
            return null;
        }

        public long id(BlockPos at) {
            return plant.world.at(plant.position(at)).orElseThrow(() -> new IllegalStateException("Nothing registered at " + at.toShortString())).device().id();
        }
    }

    /** {@code shape}'s exchanger configuration; a unit that is not an exchanger (an air cooler's bank) reads standard. */
    public static com.wormzjl.icheme.science.equipment.ExchangerType type(EquipmentShape shape) {
        return shape.kind() == Kind.EXCHANGER ? shape.exchangerType() : com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD;
    }

    /** An exchanger of shell size {@code size}, m, at its default length and support. */
    public static EquipmentShape exchanger(double size) {
        var d = UnitDesign.of(Kind.EXCHANGER);
        int length = d.defaultLength(size);
        return EquipmentShape.designed(Kind.EXCHANGER, size, length, EquipmentShape.Heading.NORTH, d.defaultSupport(size, length), ProcessUnit.Bank.ONE);
    }

    /** The {@code n}th of {@code vessel}'s {@code role} ports, in the shape's order (a column's from its top tray down). */
    public static ShapeRasterizer.Port port(Vessel vessel, Role role, int n) {
        int seen = 0;
        for (var p : ShapeRasterizer.ports(vessel.shape()))
            if (vessel.shape().nozzles().get(p.nozzle()).role() == role && seen++ == n) return p;
        throw new IllegalStateException("No " + role + " " + n + " on the " + vessel.shape().kind());
    }

    /** How many {@code role} ports {@code vessel} has. */
    public static int count(Vessel vessel, Role role) {
        int seen = 0;
        for (var p : ShapeRasterizer.ports(vessel.shape())) if (vessel.shape().nozzles().get(p.nozzle()).role() == role) seen++;
        return seen;
    }

    public static BlockPos front(Vessel vessel, Role role, int n) {
        var p = port(vessel, role, n);
        return vessel.origin().offset(p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz());
    }

    public static Direction out(Vessel vessel, Role role, int n) {
        var p = port(vessel, role, n);
        return Direction.fromDelta(p.dx(), p.dy(), p.dz());
    }
}

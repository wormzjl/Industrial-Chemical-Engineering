package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A world to review the heat exchanger batch by hand (batch 2026-10-27-heat-exchanger-design): each heat unit built on
 * water lines from generators to voids and left running, west to east along one row.
 *
 * <ol>
 * <li>An exchanger with hot water (90 °C, 2 bar) in its tubes and cold water (20 °C, 1.5 bar) in its shell.</li>
 * <li>The same exchanger with a factory-fitted paired bypass on the shell side and a 30 °C mixed outlet target.</li>
 * <li>A large air cooler on 85 °C water at 2 bar, held at 80 °C by its fans (W5, W4).</li>
 * <li>A vertical fired heater raising 50 °C water at 10 bar to 200 °C steam through its convection then radiant coil, fed at
 * 0.6 kg/s by a pump between a 10 bar generator and a 10 bar void (W6).</li>
 * <li>A kettle of a 1 m bundle: 150 °C water at 6 bar through its tubes into 5 bar, held at a 120 °C tube outlet; its shell fed with 99 °C
 * water from a generator at the atmosphere standing 1 m over the shell's floor, so the level settles there, as on a feed
 * drum's head; its vapour out to the atmosphere through a 0.15 m line (W7).</li>
 * </ol>
 *
 * <p>Not a gate: its namespace runs only in {@code runReviewWorldServer}, which leaves the world in
 * {@code run/review-world/world} to be copied into a client's {@code saves}. After a minute of running the build logs
 * each unit's status line, outlet and duty ({@code review_heat} lines).
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HeatExchangerReviewWorld {
    private HeatExchangerReviewWorld() {}

    /** The row's units, each {@code SPACING} blocks east of the last. */
    private static final int SPACING = 18;

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "review-heat")
    public static void theHeatUnitsStandRunning(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-heat")) return;
        var level = helper.getLevel();
        // West of the column review plant, clear of the test's own structure block, on the ground.
        var corner = helper.absolutePos(new BlockPos(-110, 0, 48));
        level.getChunk(corner.getX() >> 4, corner.getZ() >> 4);
        var base = new BlockPos(corner.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, corner.getX(), corner.getZ()), corner.getZ());
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-8, 0, -12), new BlockPos(5 * SPACING, 26, 14));
        var rig = new Rig(plant);
        String[] failure = {null};
        try {
            rig.build();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("review_heat build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(failure[0] != null || plant.valvesInstalled(), "Waiting for the valves"))
                .thenIdle(20)
                .thenExecute(() -> {
                    if (failure[0] == null) try {
                        rig.controls();
                    } catch (RuntimeException e) {
                        failure[0] = "controls: " + e.getMessage();
                    }
                })
                .thenIdle(1200)
                .thenExecute(() -> {
                    if (failure[0] == null) rig.report();
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                }).thenSucceed();
    }

    private static final class Rig {
        final PlantBuilder plant;
        final FluidWorldAuthority world;
        final double[] water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
        /** The registrations to report, by label. */
        final Map<String, Long> watched = new LinkedHashMap<>();
        Vessel plain, paired, cooler, heater, kettle;

        Rig(PlantBuilder plant) {
            this.plant = plant;
            world = plant.world;
        }

        static EquipmentShape unit(Kind kind) {
            return PlantBuilder.unit(kind);
        }

        /** A unit of {@code kind} at {@code size} (its main size, m), its length, support and a single bank as designed. */
        static EquipmentShape unit(Kind kind, double size) {
            var d = UnitDesign.of(kind);
            int length = d.defaultLength(size);
            return EquipmentShape.designed(kind, size, length, EquipmentShape.Heading.NORTH, d.defaultSupport(size, length), ProcessUnit.Bank.ONE);
        }

        void build() {
            plant.hold();
            plain = plant.place(unit(Kind.EXCHANGER), 0, 3, 0);
            paired = plant.place(unit(Kind.EXCHANGER).withExchangerBypass(ExchangerBypass.SHELL_PAIRED), SPACING, 3, 0);
            cooler = plant.place(unit(Kind.AIR_COOLER, UnitDesign.of(Kind.AIR_COOLER).maxSize()), 2 * SPACING, 1, 0);
            heater = plant.place(unit(Kind.VERTICAL_HEATER), 3 * SPACING, 1, 0);
            kettle = plant.place(unit(Kind.KETTLE, 1), 4 * SPACING + 2, 3, 0);

            // 1. The exchanger without a bypass.
            source(plain, Role.TUBE_INLET, 363.15, 200_000);
            sink(plain, Role.TUBE_OUTLET, 101_325);
            source(plain, Role.SHELL_INLET, 293.15, 150_000);
            sink(plain, Role.SHELL_OUTLET, 101_325);
            // 2. The shell-side bypass connects at its marked feed and product terminals.
            var bypass = ExchangerBypassRoute.of(paired.shape());
            var feedFace = Direction.valueOf(bypass.feedFace().name());
            var productFace = Direction.valueOf(bypass.productFace().name());
            var feedPort = bypass.feed();
            var productPort = bypass.product();
            var feedEnd = line(paired.origin().offset(feedPort.x(), feedPort.y(), feedPort.z()).relative(feedFace),
                    feedFace, ModBlocks.FLUID_GENERATOR.get().defaultBlockState());
            var productEnd = line(paired.origin().offset(productPort.x(), productPort.y(), productPort.z()).relative(productFace),
                    productFace, ModBlocks.FLUID_VOID.get().defaultBlockState());
            generator(feedEnd, 293.15, 150_000);
            sink(productEnd, 101_325);
            source(paired, Role.TUBE_INLET, 363.15, 200_000);
            sink(paired, Role.TUBE_OUTLET, 101_325);
            // 3. The air cooler.
            source(cooler, Role.PROCESS_INLET, 358.15, 200_000);
            sink(cooler, Role.PROCESS_OUTLET, 101_325);
            // 4. The fired heater: a feed pump, the convection coil, then the radiant coil.
            var feed = line(heater, Role.CONVECTION_INLET, ModBlocks.FLUID_GENERATOR.get().defaultBlockState());
            generator(feed, 323.15, 1_000_000);
            pump(feed, PlantBuilder.front(heater, Role.CONVECTION_INLET), .0006);
            plant.route(PlantBuilder.front(heater, Role.CONVECTION_OUTLET), PlantBuilder.front(heater, Role.RADIANT_INLET));
            sink(heater, Role.RADIANT_OUTLET, 1_000_000);
            // 5. The kettle: its tubes, its shell's hydrostatic feed and its vapour.
            source(kettle, Role.TUBE_INLET, 423.15, 600_000);
            sink(kettle, Role.TUBE_OUTLET, 500_000);
            generator(headFeed(kettle, 1), 372.15, 101_325);
            sink(kettle, Role.VAPOUR_OUTLET, 101_325);
            // 0.22 kg/s of steam at the atmosphere is 0.36 m³/s: a 0.15 m line carries it at 20 m/s, under 1 kPa.
            world.resizeLine(id(PlantBuilder.front(kettle, Role.VAPOUR_OUTLET)), .15, d -> PipeSizes.MAX_BORE);
            for (var valve : plant.valves.entrySet()) plant.install(valve.getKey(), valve.getValue());
        }

        /** The units' controls, once their registrations have applied. */
        void controls() {
            var trim = new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 303.15, 0, 0);
            editHeat(paired, HeatSides.Side.SHELL, heat -> heat.withTrim(trim));
            control(cooler, HeatSides.Side.PROCESS, new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 353.15, 0, 1));
            control(heater, HeatSides.Side.CONVECTION, new HeatUnit.Control(HeatUnit.Mode.FIRING, 473.15, 0, 1));
            control(kettle, HeatSides.Side.TUBE, new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 393.15, 0, 0));
            for (var v : List.of(plain, paired, cooler, heater, kettle)) {
                var ids = EquipmentStructure.sideIdentities(plant.level, v);
                var sides = HeatSides.of(v.shape());
                for (int i = 0; i < ids.length; i++)
                    watched.put(v.shape().kind().name().toLowerCase(Locale.ROOT) + "@" + v.origin().getX() + "." + (i < sides.size() ? sides.get(i).side().name() : "POOL"), ids[i]);
            }
            // The reviewer stands west of the row, facing east along it, at noon.
            var spawn = plant.base.offset(-6, 0, 8);
            plant.level.setDefaultSpawnPos(spawn, -90);
            plant.level.setDayTime(6000);
        }

        void control(Vessel v, HeatSides.Side side, HeatUnit.Control control) {
            editHeat(v, side, heat -> heat.withControl(control));
        }

        void editHeat(Vessel v, HeatSides.Side side, java.util.function.UnaryOperator<HeatUnit> edit) {
            var ids = EquipmentStructure.sideIdentities(plant.level, v);
            var sides = HeatSides.of(v.shape());
            for (int i = 0; i < sides.size(); i++) {
                if (sides.get(i).side() != side) continue;
                var r = world.registrations().get(ids[i]);
                if (r == null || r.device().heat() == null) throw new IllegalStateException("No registered " + side + " side on the " + v.shape().kind());
                world.edit(ids[i], r.revision(), r.device().withHeat(edit.apply(r.device().heat())), r.spec());
                return;
            }
            throw new IllegalStateException("No " + side + " side on the " + v.shape().kind());
        }

        /** Each watched registration's status, outlet and duty, and the kettle shell's contents. */
        void report() {
            for (var e : watched.entrySet()) {
                var view = world.view(e.getValue());
                var heat = view.heat();
                IChemE.LOGGER.info("review_heat unit={} status={} outlet={} duty_kW={} state={}", e.getKey(), view.status(),
                        heat == null ? "-" : String.format(Locale.ROOT, "%.2f K", heat.outletTemperature()),
                        heat == null ? "-" : String.format(Locale.ROOT, "%.1f", heat.heatWatt() / 1000),
                        view.state() == null ? "-" : String.format(Locale.ROOT, "%.2f K %.0f Pa %.1f kg", view.state().temperature(), view.state().pressure(), view.state().mass()));
            }
            var valve = world.at(plant.position(plant.bypassValve)).orElseThrow().device();
            IChemE.LOGGER.info("review_heat bypass_valve={} bore={} control={}", plant.bypassValve.toShortString(), valve.geometry().diameter(), valve.control());
            IChemE.LOGGER.info("review_heat status=BUILT spawn={} units={} devices={}", plant.base.offset(-6, 0, 8).toShortString(), watched.size(), plant.devices.size());
        }

        /**
         * An In-line Pump on the line from {@code end} (its generator) to {@code front} (the nozzle's pipe block), on the
         * line's second pipe from the generator, discharging towards the nozzle, at {@code volumeFlow} m³/s and up to 5 bar.
         * It is installed as the item installs it (batch 2026-10-28-old-mover-removal removed the one-block pump).
         */
        void pump(BlockPos end, BlockPos front, double volumeFlow) {
            Direction towards = null;
            for (var q : Direction.values()) if (end.relative(q).distManhattan(front) < end.distManhattan(front) && plant.devices.contains(end.relative(q))) towards = q;
            if (towards == null || towards.getAxis().isVertical()) throw new IllegalStateException("No horizontal pipe beside the generator at " + end.toShortString());
            var at = end.relative(towards, 2);
            if (!plant.devices.contains(at) || at.equals(front)) throw new IllegalStateException("No pipe for the pump at " + at.toShortString());
            var state = plant.level.getBlockState(at).setValue(FluidDeviceBlock.FACING, towards).setValue(FluidDeviceBlock.INLINE_MOVER, FluidDeviceBlock.InlineMover.PUMP);
            plant.level.setBlock(at, FluidDeviceBlock.connectedState(state, plant.level, at), Block.UPDATE_ALL);
            long id = id(at);
            if (!world.installPipeMover(id, PhysicalFluidTopology.Direction.valueOf(towards.name()), TopologyCompiler.Kind.PUMP))
                throw new IllegalStateException("The pipe at " + at.toShortString() + " takes no pump");
            if (plant.level.getBlockEntity(at) instanceof FluidDeviceBlockEntity entity) entity.refreshGeometry(entity.bore(), true);
            var r = world.registrations().get(id);
            world.edit(id, r.revision(), r.device().withControl(new FlowControl.Pump(volumeFlow, 500_000, true)), r.spec());
            // Its FE, as a player gives it: a creative source on a free side (a placed in-line mover's store starts empty, M-04).
            for (var face : java.util.List.of(Direction.UP, Direction.DOWN, towards.getClockWise(), towards.getCounterClockWise())) {
                var beside = at.relative(face);
                if (!plant.level.isEmptyBlock(beside) || plant.devices.contains(beside)) continue;
                plant.devices.add(FluidPumpStartupGameTests.powerInlineMover(plant.level, at, face));
                break;
            }
        }

        /**
         * A kettle's feed from a generator standing {@code level} m over its shell's floor (its pool's node), off to the
         * kettle's west: at the atmosphere, the water runs in until the shell's level stands at the generator's, as from a
         * feed drum's head. Returns the generator's position.
         */
        BlockPos headFeed(Vessel v, int level) {
            var pool = ShapeRasterizer.fluidCells(v.shape()).getLast();
            int y = v.origin().getY() + pool.y() + level;
            var from = PlantBuilder.front(v, Role.FEED);
            int west = v.origin().getX() - 4;
            var at = new BlockPos(west, y, from.getZ());
            var hub = at.relative(Direction.EAST);
            plant.route(from, hub);
            if (!plant.free(at, PlantBuilder.around(hub))) throw new IllegalStateException("No room for the kettle's feed at " + at.toShortString());
            plant.level.setBlock(at, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(at);
            return at;
        }

        /** A line from {@code role}'s nozzle to a generator delivering water at {@code temperature} K and {@code pressure} Pa. */
        void source(Vessel v, Role role, double temperature, double pressure) {
            generator(line(v, role, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()), temperature, pressure);
        }

        /** A line from {@code role}'s nozzle to a void at {@code pressure} Pa. */
        void sink(Vessel v, Role role, double pressure) {
            sink(line(v, role, ModBlocks.FLUID_VOID.get().defaultBlockState()), pressure);
        }

        void generator(BlockPos at, double temperature, double pressure) {
            TankCharge.run(world, id(at), new FluidDeviceSpec(1, temperature, pressure, water));
        }

        void sink(BlockPos at, double pressure) {
            long id = id(at);
            var r = world.registrations().get(id);
            world.edit(id, r.revision(), r.device(), new FluidDeviceSpec(1, 298.15, pressure, water));
        }

        long id(BlockPos at) {
            return world.at(plant.position(at)).orElseThrow(() -> new IllegalStateException("Nothing registered at " + at.toShortString())).device().id();
        }

        /**
         * A line out of {@code role}'s nozzle: its pipe block, two pipes along the nozzle (square to it where that is
         * taken), then {@code end}. Returns the end's position.
         */
        BlockPos line(Vessel v, Role role, BlockState end) {
            return line(PlantBuilder.front(v, role), PlantBuilder.out(v, role), end);
        }

        BlockPos line(BlockPos at, Direction d, BlockState end) {
            var tries = new ArrayList<Direction>(List.of(d));
            for (var q : Direction.values()) if (q.getAxis() != d.getAxis()) tries.add(q);
            for (var q : tries) {
                if (!plant.free(at, PlantBuilder.around(at, at.relative(q)))) break;
                boolean clear = true;
                for (int k = 1; k <= 3 && clear; k++) clear = plant.free(at.relative(q, k), PlantBuilder.around(at.relative(q, k - 1), at.relative(q, k + 1)));
                if (!clear) continue;
                plant.pipe(at);
                for (int k = 1; k <= 2; k++) plant.pipe(at.relative(q, k));
                plant.level.setBlock(at.relative(q, 3), end, Block.UPDATE_ALL);
                plant.devices.add(at.relative(q, 3));
                return at.relative(q, 3);
            }
            throw new IllegalStateException("No room for the line at " + at.toShortString());
        }
    }
}

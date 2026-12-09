package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The first boiler in a world (steam generation batch, WP5): a kettle in steam service placed as a structure, so its shell
 * registers through {@link FluidWorldAuthority} as a boiler unit and its cycles build their steam table on a worker
 * ({@code BoilerOperation.worker()}), which no JUnit test reaches. Its tubes carry water at 300 °C from 120 bar into 119.5
 * bar; its shell's FEED takes water at 105 °C and 20 bar, its VAPOUR_OUTLET goes to a void at 5 bar and its LIQUID_OUTLET (the
 * blowdown) to a void at the ambient. The empty drum fills, the stream heats it to its 10.2 bar set and it raises steam.
 * It logs the 30 cycles after its first steam and each line's island and status, and asserts the steam booked into the
 * void at the steam line's far end (batch review F1: an island compiled in the boiler's own batch was once named no water,
 * so the steam line held from its first slices). Two orders: every line placed with the kettle in one call, and the steam
 * line placed after the shell registers. Not asserted: that the drum releases its duty's steam (the owner's choice C); the
 * JUnit gates of {@code KettleSteamTest} carry C. The kettle is the least in steam service, the 1.25 m shell on its 4 m steam
 * tubes, and its steam line is at the largest bore, so the line takes what the tubes raise and the drum stays under P_high
 * (batch 2026-12-09-boiler-revision: on a 0.75 m shell's default line the heat stepped on and off at P_high, BUILD_REVIEW.md).
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class KettleSteamGameTests {
    private KettleSteamGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 9000, batch = "kettle-steam")
    public static void aKettleInSteamServiceRaisesSteamInTheWorld(GameTestHelper helper) {
        run(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = 9000, batch = "kettle-steam-later")
    public static void aSteamLinePlacedAfterTheKettleRegistersTakesItsSteam(GameTestHelper helper) {
        run(helper, true);
    }

    /** {@code steamLater}: the steam line is placed once the shell has registered, in an engine batch of its own. */
    private static void run(GameTestHelper helper, boolean steamLater) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
        double size = UnitDesign.of(Kind.KETTLE).minSize(EquipmentShape.Service.STEAM_GENERATOR);int length = UnitDesign.of(Kind.KETTLE).defaultLength(size, EquipmentShape.Service.STEAM_GENERATOR);
        var shape = EquipmentShape.designed(Kind.KETTLE, size, length, EquipmentShape.Heading.NORTH, UnitDesign.of(Kind.KETTLE).defaultSupport(size, length), ProcessUnit.Bank.ONE)
                .withService(EquipmentShape.Service.STEAM_GENERATOR);
        String[] failure = {null};
        Vessel[] kettle = {null};
        long[] ids = {0, 0};
        var readings = new ArrayList<com.wormzjl.icheme.runtime.fluid.BoilerOperation.Reading>();
        var ends = new ArrayList<BlockPos>();
        // The steam booked into the steam line's far void, mol (a void's boundary moles are below 0 going in), by accepted interval.
        double[] steam = {0};long[] steamEnd = {0};var seen = new java.util.HashMap<Long, Long>();
        world.observe((changed, timings) -> {
            if (steamEnd[0] == 0) return;
            for (var snapshot : changed) {
                var timing = timings.get(snapshot.id());
                if (timing == null || !timing.accepted() || snapshot.lastResult().isEmpty() || seen.getOrDefault(snapshot.id(), -1L) >= timing.sequence()) continue;
                seen.put(snapshot.id(), timing.sequence());
                for (var b : snapshot.lastResult().get().boundaries()) if (b.nodeId() == steamEnd[0]) for (double n : b.moles()) steam[0] -= n;
            }
        });
        try {
            plant.hold();
            kettle[0] = plant.place(shape, 0, 3, 0);
            var k = kettle[0];
            ends.add(line(plant, k, Role.TUBE_INLET, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            generator(plant, ends.getLast(), 573.15, 120e5, water);
            ends.add(line(plant, k, Role.TUBE_OUTLET, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            sink(plant, ends.getLast(), 119.5e5, water);
            ends.add(line(plant, k, Role.FEED, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            generator(plant, ends.getLast(), 378.15, 20e5, water);
            ends.add(line(plant, k, Role.LIQUID_OUTLET, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            sink(plant, ends.getLast(), 101_325, water);
            if (!steamLater) steamLine(plant, k, ends, water, steamEnd);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("kettle_steam build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var found = EquipmentStructure.sideIdentities(plant.level, kettle[0]);
                    helper.assertTrue(found.length == 2 && found[0] != 0 && found[1] != 0, "Waiting for the kettle's tubes and shell");
                    ids[0] = found[0];ids[1] = found[1];
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null || !steamLater) return;
                    // The boiler applied and running: its first cycle has a reading (a registration alone may still wait in the engine's queue).
                    helper.assertTrue(world.boilers().operation().reading(ids[1]) != null, "Waiting for the boiler's first cycle");
                })
                .thenExecute(() -> {
                    if (failure[0] != null || !steamLater) return;
                    try {steamLine(plant, kettle[0], ends, water, steamEnd);} catch (RuntimeException e) {failure[0] = "steam line: " + e.getMessage();}
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var shell = world.registrations().get(ids[1]);
                    var boiler = shell == null ? null : shell.spec().boiler();
                    if (boiler == null || boiler.heater() != FluidDeviceSpec.Heater.PROCESS) failure[0] = "the shell is no boiler unit: " + (shell == null ? "none" : shell.spec());
                    else if (Math.abs(boiler.area() - UnitRatings.tubeSurface(size, length)) > 1e-9) failure[0] = "the boiler's area is not the tubes' surface: " + boiler.area();
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var reading = world.boilers().operation().reading(ids[1]);
                    helper.assertTrue(reading != null && reading.steam() > 0 && reading.firing() > 0,
                            "Waiting for steam: " + (reading == null ? "no cycle" : line(reading)));
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var reading = world.boilers().operation().reading(ids[1]);
                    if (reading != null && (readings.isEmpty() || readings.getLast() != reading)) {
                        readings.add(reading);
                        IChemE.LOGGER.info("kettle_steam_cycle {} {}", readings.size(), line(reading));
                    }
                    helper.assertTrue(readings.size() >= 30, "Waiting for 30 cycles after the first steam: " + readings.size());
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var reading = world.boilers().operation().reading(ids[1]);
                    var tubes = world.view(ids[0]);
                    IChemE.LOGGER.info("kettle_steam tick={} {} tubes={} shell_island={} restated={} taken={}", plant.level.getGameTime(), line(reading), tubes.status(),
                            world.islandOf(ids[1]), world.boilers().operation().kettles().restated(), world.boilers().operation().kettles().taken());
                    var names = List.of("TUBE_INLET", "TUBE_OUTLET", "FEED", "LIQUID_OUTLET", "VAPOUR_OUTLET");
                    for (int e = 0; e < ends.size(); e++) {
                        long end = id(plant, ends.get(e));
                        IChemE.LOGGER.info("kettle_steam_line {} device={} island={} status={}", names.get(e), end, world.islandOf(end), world.view(end).status());
                    }
                    long end = steamEnd[0];var line = world.view(end).status();
                    IChemE.LOGGER.info("kettle_steam steam_booked_mol={} later={}", steam[0], steamLater);
                    if (world.islandOf(ids[1]) != null) failure[0] = "the shell compiled a node: island " + world.islandOf(ids[1]);
                    else if (line != null && line.startsWith("HELD")) failure[0] = "the steam line holds: " + line;
                    else if (!(steam[0] > 0)) failure[0] = "no steam booked at the steam line's far end: " + steam[0] + " mol";
                    else if (tubes.status() != null && tubes.status().startsWith("HELD")) failure[0] = "the tubes hold: " + tubes.status();
                    else if (world.boilers().overdrawn() != 0 || world.boilers().clamped() != 0) failure[0] = "an account was overdrawn";
                })
                .thenExecute(() -> {world.observe(null);plant.remove();})
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the kettle and its lines to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                })
                .thenSucceed();
    }

    /** The steam line to a void at 5 bar, at the largest bore; its far end is watched. */
    static void steamLine(PlantBuilder plant, Vessel k, List<BlockPos> ends, double[] water, long[] steamEnd) {
        ends.add(line(plant, k, Role.VAPOUR_OUTLET, ModBlocks.FLUID_VOID.get().defaultBlockState()));
        plant.world.resizeLine(id(plant, PlantBuilder.front(k, Role.VAPOUR_OUTLET)), com.wormzjl.icheme.science.equipment.PipeSizes.MAX_BORE, d -> com.wormzjl.icheme.science.equipment.PipeSizes.MAX_BORE);
        sink(plant, ends.getLast(), 5e5, water);
        steamEnd[0] = id(plant, ends.getLast());
    }

    static String line(com.wormzjl.icheme.runtime.fluid.BoilerOperation.Reading r) {
        return String.format(Locale.ROOT, "P=%.0f T=%.2f liquid=%.4f level=%.4f steam=%.4f feed=%.4f blow=%.5f duty=%.0f alarms=%s notices=%s",
                r.pressure(), r.temperature(), r.liquidVolume(), r.levelVolume(), r.steam(), r.feed(), r.blowdown(), r.firing(), r.alarms(), r.notices());
    }

    static void generator(PlantBuilder plant, BlockPos at, double temperature, double pressure, double[] water) {
        TankCharge.run(plant.world, id(plant, at), new FluidDeviceSpec(1, temperature, pressure, water));
    }

    static void sink(PlantBuilder plant, BlockPos at, double pressure, double[] water) {
        long id = id(plant, at);
        var r = plant.world.registrations().get(id);
        plant.world.edit(id, r.revision(), r.device(), new FluidDeviceSpec(1, 298.15, pressure, water));
    }

    static long id(PlantBuilder plant, BlockPos at) {
        return plant.world.at(plant.position(at)).orElseThrow(() -> new IllegalStateException("Nothing registered at " + at.toShortString())).device().id();
    }

    /** A line out of {@code role}'s nozzle: its pipe block, two pipes along the nozzle (square to it where that is taken), then {@code end}. */
    static BlockPos line(PlantBuilder plant, Vessel v, Role role, BlockState end) {
        var at = PlantBuilder.front(v, role);var d = PlantBuilder.out(v, role);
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

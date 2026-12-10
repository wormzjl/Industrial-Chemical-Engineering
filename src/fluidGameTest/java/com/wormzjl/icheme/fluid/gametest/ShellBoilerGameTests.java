package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.BoilerCut;
import com.wormzjl.icheme.runtime.fluid.EquipmentAlarm;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.ShellBoilers;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumMap;
import java.util.Map;

/**
 * A shell boiler in a world (steam generation batch, WP4): the smallest drum (1.2 m by 4 m since batch 2026-12-09-boiler-revision) with a fuel burner placed as a
 * structure, so it registers through {@link FluidWorldAuthority} as a boiler unit with its shape's facts
 * ({@link ShellBoilers#boiler}) and its four nozzles compile as the unit's port nodes, each on the line piped to it: the
 * FEEDWATER from water at 105 °C and 20 bar, the VAPOUR_OUTLET to a void at 5 bar, the DRAIN (the bottom blowdown) to a void
 * at the ambient, the FUEL from methane at 3 bar. The drum is no island node; the feedwater fills it and the burner fires on
 * the methane its FUEL line brings, with no NO_FUEL and no account overdrawn. The empty drum fills as fast as its feed line
 * carries (no feed bound since batch 2026-12-10-test-world-utilities, WP1), and the burner stays off under BOIL_DRY until the water passes
 * the low-low trip, 50 mm over its internals on this 1.2 m drum (1.94 m³ of its flooded 2.62 m³; batch
 * 2026-12-09-boiler-revision, D3 and the owner's decision D): the firing started with 1.96 m³ in the drum. It then waits for steam booked into the void at the
 * steam line's far end (batch review F1: the boiler's own batch once compiled that line's island with no water, and it held),
 * so the test waits up to 80 000.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ShellBoilerGameTests {
    private ShellBoilerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80000, batch = "shell-boiler")
    public static void aFuelFiredShellBoilerRegistersAsABoilerUnitAndFires(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        double size = design.minSize();int length = design.defaultLength(size);
        var shape = EquipmentShape.unit(Kind.SHELL_BOILER, size, length, EquipmentShape.Heading.NORTH, 0).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL);
        String[] failure = {null};
        Vessel[] boiler = {null};
        long[] id = {0};
        var ends = new EnumMap<BoilerCut.Nozzle, BlockPos>(BoilerCut.Nozzle.class);
        // The steam booked into the steam line's far void, mol, by accepted interval (a void's boundary moles are below 0 going in).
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
            boiler[0] = plant.place(shape, 0, 3, 0);
            var b = boiler[0];
            ends.put(BoilerCut.Nozzle.FEEDWATER, KettleSteamGameTests.line(plant, b, Role.FEEDWATER, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            ends.put(BoilerCut.Nozzle.STEAM, KettleSteamGameTests.line(plant, b, Role.VAPOUR_OUTLET, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            ends.put(BoilerCut.Nozzle.BLOWDOWN, KettleSteamGameTests.line(plant, b, Role.DRAIN, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            ends.put(BoilerCut.Nozzle.FUEL, KettleSteamGameTests.line(plant, b, Role.FUEL, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            KettleSteamGameTests.generator(plant, ends.get(BoilerCut.Nozzle.FEEDWATER), 378.15, 20e5, water);
            KettleSteamGameTests.sink(plant, ends.get(BoilerCut.Nozzle.STEAM), 5e5, water);
            steamEnd[0] = KettleSteamGameTests.id(plant, ends.get(BoilerCut.Nozzle.STEAM));
            KettleSteamGameTests.sink(plant, ends.get(BoilerCut.Nozzle.BLOWDOWN), 101_325, water);
            KettleSteamGameTests.generator(plant, ends.get(BoilerCut.Nozzle.FUEL), 298.15, 3e5, ReliefFlareGameTests.methane());
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("shell_boiler build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var cell = ShapeRasterizer.fluidCell(boiler[0].shape());
                    var node = boiler[0].origin().offset(cell.x(), cell.y(), cell.z());
                    var held = world.at(plant.position(node)).orElse(null);
                    helper.assertTrue(held != null && held.spec().boiler() != null, "Waiting for the boiler's registration");
                    id[0] = held.device().id();
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var facts = world.registrations().get(id[0]).spec().boiler();
                    if (!facts.equals(ShellBoilers.boiler(shape))) failure[0] = "the boiler facts are not the shape's: " + facts;
                    else if (facts.heater() != FluidDeviceSpec.Heater.FUEL) failure[0] = "the heater is not the burner: " + facts.heater();
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    for (var nozzle : BoilerCut.Nozzle.values()) {
                        if (!nozzle.declared()) continue;
                        Long port = world.portIslandOf(BoilerCut.identity(id[0], nozzle, true));
                        Long line = world.islandOf(KettleSteamGameTests.id(plant, ends.get(nozzle)));
                        helper.assertTrue(port != null && port.equals(line), "Waiting for the " + nozzle + " port node on its line: port " + port + ", line " + line);
                    }
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var reading = world.boilers().operation().reading(id[0]);
                    helper.assertTrue(reading != null && reading.feed() > 0 && reading.firing() > 0,
                            "Waiting for the feedwater and the firing: " + (reading == null ? "no cycle" : KettleSteamGameTests.line(reading)));
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var reading = world.boilers().operation().reading(id[0]);
                    IChemE.LOGGER.info("shell_boiler tick={} {}", plant.level.getGameTime(), KettleSteamGameTests.line(reading));
                    if (world.islandOf(id[0]) != null) failure[0] = "the drum compiled a node: island " + world.islandOf(id[0]);
                    else if (reading.alarms().contains(EquipmentAlarm.NO_FUEL)) failure[0] = "the burner had no fuel: " + KettleSteamGameTests.line(reading);
                    else if (world.boilers().overdrawn() != 0 || world.boilers().clamped() != 0) failure[0] = "an account was overdrawn";
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var line = world.view(steamEnd[0]).status();
                    if (line != null && line.startsWith("HELD")) {failure[0] = "the steam line holds: " + line;return;}
                    helper.assertTrue(steam[0] > 0, "Waiting for steam at the steam line's far end: " + steam[0] + " mol, " + KettleSteamGameTests.line(world.boilers().operation().reading(id[0])));
                })
                .thenExecute(() -> {
                    IChemE.LOGGER.info("shell_boiler steam_booked_mol={}", steam[0]);
                    world.observe(null);plant.remove();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the boiler and its lines to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                })
                .thenSucceed();
    }

    /**
     * A solid shell boiler's item ports (batch 2026-12-09-boiler-revision D7): the coal hopper's open top takes fuel items into
     * its three fuel slots and gives nothing back; the ash spout's open bottom gives its two ash slots and takes nothing; no
     * other face of those cells, and no face of the drum's cell, has an item handler (WP4's slot on every face is gone). The
     * page's first fuel slot is the inlet's first. The ash pit's fill (D5): 9 ash items and 37.5 kg under one item read
     * (9 × 80 + 37.5) / (128 × 80) = 0.0740, in the engine and on the view's {@code BoilerSupply.ash}.
     */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "shell-boiler-ports")
    public static void aSolidShellBoilersItemPortsAreItsOnlyItemFaces(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var level = plant.level;
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        double size = design.minSize();
        var shape = EquipmentShape.unit(Kind.SHELL_BOILER, size, design.defaultLength(size), EquipmentShape.Heading.NORTH, 0).withBoilerHeater(EquipmentShape.BoilerHeater.SOLID);
        plant.hold();
        var b = plant.place(shape, 0, 3, 0);
        var cell = ShapeRasterizer.fluidCell(b.shape());
        var node = b.origin().offset(cell.x(), cell.y(), cell.z());
        var inlet = ShapeRasterizer.itemInlet(b.shape());
        var ash = ShapeRasterizer.ashOutlet(b.shape());
        var inletCell = b.origin().offset(inlet.cell().x(), inlet.cell().y(), inlet.cell().z());
        var ashCell = b.origin().offset(ash.cell().x(), ash.cell().y(), ash.cell().z());
        var inletFace = net.minecraft.core.Direction.fromDelta(inlet.dx(), inlet.dy(), inlet.dz());
        var ashFace = net.minecraft.core.Direction.fromDelta(ash.dx(), ash.dy(), ash.dz());
        var items = net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK;
        long[] id = {0};
        helper.startSequence()
                .thenWaitUntil(() -> {
                    var held = world.at(plant.position(node)).orElse(null);
                    helper.assertTrue(held != null && held.spec().boiler() != null, "Waiting for the boiler's registration");
                    id[0] = held.device().id();
                    helper.assertTrue(level.getCapability(items, inletCell, inletFace) != null, "Waiting for the coal hopper's inlet");
                })
                .thenExecute(() -> {
                    helper.assertTrue(inletFace == net.minecraft.core.Direction.UP && ashFace == net.minecraft.core.Direction.DOWN, "The hopper opens up and the spout down: " + inletFace + ", " + ashFace);
                    var in = level.getCapability(items, inletCell, inletFace);
                    var out = level.getCapability(items, ashCell, ashFace);
                    helper.assertTrue(out != null && in.getSlots() == 3 && out.getSlots() == 2, "Three fuel slots at the inlet, two ash slots at the outlet");
                    for (var face : net.minecraft.core.Direction.values()) {
                        helper.assertTrue(level.getCapability(items, node, face) == null, "The drum cell's " + face + " face has an item handler");
                        if (face != inletFace) helper.assertTrue(level.getCapability(items, inletCell, face) == null, "The inlet cell's " + face + " face has an item handler");
                        if (face != ashFace) helper.assertTrue(level.getCapability(items, ashCell, face) == null, "The ash cell's " + face + " face has an item handler");
                    }
                    // The fly ash rises at the stack's mouth (its stack_top_0 mark), above the shell, not over the box.
                    var mouth = ShapeRasterizer.marks(b.shape()).get("stack_top_0");
                    var top = ((com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity) level.getBlockEntity(node)).fireTop();
                    helper.assertTrue(mouth != null && BlockPos.containing(b.origin().getX() + (mouth[0] + mouth[3]) / 2, b.origin().getY() + mouth[4], b.origin().getZ() + (mouth[2] + mouth[5]) / 2).equals(top)
                            && top.getY() > node.getY() + 2, "The fly ash does not rise at the stack's mouth: " + top + ", the drum at " + node);
                    var coal = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 5);
                    helper.assertTrue(in.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE), false).getCount() == 1, "The inlet took stone");
                    helper.assertTrue(in.insertItem(0, coal, false).isEmpty(), "The inlet refused coal");
                    helper.assertTrue(in.extractItem(0, 5, false).isEmpty(), "The inlet gave coal back");
                    helper.assertTrue(out.insertItem(0, new net.minecraft.world.item.ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get()), false).getCount() == 1, "The ash outlet took ash in");
                    helper.assertTrue(world.stillFuel(id[0]).getStackInSlot(0).getCount() == 5, "The page's first fuel slot is not the inlet's");
                    helper.assertTrue(world.stillFuel(id[0]).extractItem(0, 5, false).getCount() == 5, "The first fuel slot did not give its coal back");
                    var unit = world.powerTopology().boiler(id[0]);
                    var slots = unit.slots() == null ? com.wormzjl.icheme.runtime.fluid.ItemSlots.EMPTY : unit.slots();
                    String nine = new net.minecraft.world.item.ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get(), 9).save(level.registryAccess()).toString();
                    world.powerTopology().boiler(unit.withSlots(slots.withAsh(0, nine).withAshKg(37.5)));
                    double pit = (9 * 80 + 37.5) / (128 * 80.);
                    var fill = world.stillAshFill(id[0]);
                    helper.assertTrue(fill != null && Math.abs(fill - pit) < 1e-12 && Math.abs(pit - .0740) < 5e-5, "The engine's ash pit fill: " + fill);
                    var page = world.view(id[0]).boiler();
                    var supply = page == null ? null : page.supply();
                    helper.assertTrue(supply != null && supply.ash() != null && Math.abs(supply.ash() - pit) < 1e-12, "The view's ash pit fill: " + supply);
                })
                .thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the boiler to leave"))
                .thenExecute(plant::release)
                .thenSucceed();
    }
}

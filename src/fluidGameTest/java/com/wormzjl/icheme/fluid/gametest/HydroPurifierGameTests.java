package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.PurifierOperation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.HydroResidueUnit;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/**
 * The reaction test world's gas purifier in the game, alone at the residue unit's full rate (batch 2026-12-23-test-world-hydroprocessing,
 * PG): the adsorber set placed as a structure takes no gas before it has a product pressure; with the unit's it makes the sheet's streams.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class HydroPurifierGameTests {
    /** The cycles the steady unit is watched over. */
    private static final int CYCLES = 20;

    private HydroPurifierGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "hydro-purifier")
    public static void thePurifierMakesTheSheetsStreams(GameTestHelper helper) throws Exception {
        var catalog = MaterialRuntime.current();
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
        var body = SheetBody.unpack(HydroResidueUnit.simulatorCase());
        var streams = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams();
        var feed = streams.get(HydroResidueUnit.PURIFIER_FEED);
        var product = streams.get(HydroResidueUnit.RECYCLE);
        var offGas = streams.get(HydroResidueUnit.PURIFIER_OFF_GAS);
        var rig = new HydroReactorGameTests.Rig(helper, Map.of(Role.FEED, HydroResidueUnit.SIZED.bore(HydroResidueUnit.PURIFIER_FEED), Role.PRODUCT, HydroResidueUnit.SIZED.bore(HydroResidueUnit.RECYCLE),
                Role.REGENERATION_OUTLET, HydroResidueUnit.SIZED.bore(HydroResidueUnit.PURIFIER_OFF_GAS)));
        var world = rig.world;
        var plant = rig.plant;
        var metered = List.of(Role.FEED);
        int[] cycles = {0};
        long[] from = {0};
        rig.step(() -> {
            plant.hold();
            rig.vessel = plant.place(HydroResidueUnit.SIZED.shape(HydroResidueUnit.PURIFIER), 0, 0, 0);
            rig.line(Role.FEED, ModBlocks.FLUID_GENERATOR.get().defaultBlockState());
            rig.line(Role.PRODUCT, ModBlocks.FLUID_VOID.get().defaultBlockState());
            rig.line(Role.REGENERATION_OUTLET, ModBlocks.FLUID_VOID.get().defaultBlockState());
        });
        helper.startSequence()
                .thenWaitUntil(() -> rig.until(() -> {
                    var cell = ShapeRasterizer.fluidCell(rig.vessel.shape());
                    var held = world.at(plant.position(rig.vessel.origin().offset(cell.x(), cell.y(), cell.z()))).orElse(null);
                    if (held == null || held.spec().purifier() == null) return false;
                    rig.id = held.device().id();
                    return true;
                }, () -> "the purifier's registration"))
                .thenExecute(() -> rig.step(() -> {
                    int ports = world.registrations().get(rig.id).device().ports().size();
                    if (ports != 3) throw new IllegalStateException("The purifier has " + ports + " ports, not its three working nozzles");
                    rig.size(metered);
                }))
                .thenWaitUntil(() -> rig.until(() -> rig.valves(metered), () -> "the metering valve"))
                .thenExecute(() -> rig.step(() -> {
                    var unjoined = plant.unjoined();
                    if (unjoined != null) throw new IllegalStateException(unjoined);
                    rig.meter(Role.FEED, feed.mass());
                    var charge = HydroReactorGameTests.source(feed);
                    rig.boundary(rig.lines.get(Role.FEED).end(), rig.bores.get(Role.FEED), new FluidDeviceSpec(1, charge.temperature(), charge.pressure() + 2e5, charge.composition()).withContents(charge.contents()), true);
                    rig.boundary(rig.lines.get(Role.PRODUCT).end(), rig.bores.get(Role.PRODUCT), new FluidDeviceSpec(1, 298.15, HydroResidueUnit.PURIFIER_PRESSURE - 1e5, product.amounts()), false);
                    rig.boundary(rig.lines.get(Role.REGENERATION_OUTLET).end(), rig.bores.get(Role.REGENERATION_OUTLET), new FluidDeviceSpec(1, 298.15, 4e5, offGas.amounts()), false);
                    from[0] = plant.level.getGameTime();
                }))
                .thenWaitUntil(() -> rig.until(() -> {
                    var shown = world.purifiers().operation().shown(rig.id);
                    return shown != null && plant.level.getGameTime() - from[0] > 5L * PurifierOperation.CYCLE_TICKS;
                }, () -> "the purifier's first cycles"))
                .thenExecute(() -> rig.step(() -> {
                    var shown = world.purifiers().operation().shown(rig.id);
                    if (shown.feed() != 0 || shown.notices().isEmpty() || !shown.notices().getFirst().startsWith(PurifierOperation.NO_SET))
                        throw new IllegalStateException("With no set pressure it must take nothing and say so: " + shown);
                    var r = world.registrations().get(rig.id);
                    world.edit(rig.id, r.revision(), r.device(), r.spec().withPurifier(new FluidDeviceSpec.Purifier(HydroResidueUnit.PURIFIER_PRESSURE)));
                    from[0] = plant.level.getGameTime();
                }))
                .thenWaitUntil(() -> rig.until(() -> {
                    var page = world.view(rig.id).purifier();
                    return page != null && page.feed() != null && HydroReactorGameTests.near(page.feed(), feed.mass(), .01) && HydroReactorGameTests.near(page.product(), product.mass(), .01)
                            && HydroReactorGameTests.near(page.offGas(), offGas.mass(), .01);
                }, () -> "the sheet's rates: " + world.view(rig.id).purifier() + " " + world.view(rig.id).status()))
                .thenExecute(() -> {
                    IChemE.LOGGER.info("hydro_purifier at its rate after {} ticks: {}", plant.level.getGameTime() - from[0], world.view(rig.id).purifier());
                    from[0] = plant.level.getGameTime();
                })
                .thenWaitUntil(() -> rig.until(() -> {
                    rig.sound();
                    if (plant.level.getGameTime() - from[0] < (long) PurifierOperation.CYCLE_TICKS * (cycles[0] + 1)) return false;
                    return ++cycles[0] >= CYCLES;
                }, () -> CYCLES + " cycles, " + cycles[0] + " seen"))
                .thenExecute(() -> rig.step(() -> {
                    var view = world.view(rig.id);
                    var page = view.purifier();
                    IChemE.LOGGER.info("hydro_purifier sheet feed={} product={} off_gas={} temperature={}; game {} status={}", feed.mass(), product.mass(), offGas.mass(), product.temperature(), page, view.status());
                    if (!HydroReactorGameTests.near(page.feed(), feed.mass(), .01) || !HydroReactorGameTests.near(page.product(), product.mass(), .01) || !HydroReactorGameTests.near(page.offGas(), offGas.mass(), .01)
                            || Math.abs(page.temperature() - product.temperature()) > .5) throw new IllegalStateException("The streams are not the sheet's: " + page);
                    if (view.boundaryNozzles().size() + view.tank().nozzles().size() < 3) throw new IllegalStateException("The page shows no three nozzles");
                    if (world.purifiers().overdrawn() != 0 || world.purifiers().clamped() > 1e-12)
                        throw new IllegalStateException("overdrawn " + world.purifiers().overdrawn() + ", clamped " + world.purifiers().clamped());
                }))
                .thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the purifier and its lines to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (rig.failure != null) helper.fail(rig.failure);
                })
                .thenSucceed();
    }
}

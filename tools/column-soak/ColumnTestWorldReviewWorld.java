package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.Wiring;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.world.level.block.ProcessSimulatorBlock;
import com.wormzjl.icheme.world.level.block.entity.ProcessSimulatorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.WorldPresetTags;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;

/**
 * The column test world's preset path without a client (COLUMN_TEST_WORLD.md): the preset is loaded from the mod's
 * data and listed in the {@code minecraft:normal} tag (the Create World screen's list), its overworld is recognised and the
 * GameTest world's own flat world is not; then the plant is built through the preset's entry ({@link ColumnTestWorld#build})
 * on clear ground of this world and given its settings as the preset gives them ({@link ColumnTestWorld.Start}); it must
 * come up by itself ({@link CrudeUnitPlant.Rig#up}) with the column past its first solve, the desalter full and warm and the column's feed carrying the charge
 * ({@link CrudeUnitPlant.Rig#fed}). After 1600 online ticks more the charge and wash pumps hold their discharge targets, the
 * desalter takes its wash water ({@link #assertPumpsAndWash}) and the column's feed still carries the charge ({@link #FEED_SHARE}).
 *
 * <p>Kept in {@code tools/column-soak/}; copy it into {@code src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/}, then run
 * {@code ./gradlew runReviewWorldServer -PreviewBatch=review-column-test-world} (README).
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ColumnTestWorldReviewWorld {
    private ColumnTestWorldReviewWorld() {}

    static final String BATCH = "review-column-test-world";

    @GameTest(template = "empty", timeoutTicks = 20000, batch = BATCH)
    public static void theColumnTestWorldStartsItsPlant(GameTestHelper helper) {
        AssemblyGameTests.clearStartControls(helper);
        if (!BATCH.equals(System.getProperty(ReviewBatch.PROPERTY, ""))) {
            helper.succeed();
            return;
        }
        var server = helper.getLevel().getServer();
        var registry = server.registryAccess().registryOrThrow(Registries.WORLD_PRESET);
        var preset = registry.getHolder(ColumnTestWorld.PRESET).orElse(null);
        if (preset == null) throw new IllegalStateException("The preset " + ColumnTestWorld.PRESET.location() + " is not loaded");
        if (!preset.is(WorldPresetTags.NORMAL)) throw new IllegalStateException("The preset is not in the minecraft:normal tag: the Create World screen does not list it");
        var settings = ColumnTestWorld.presetSettings(server);
        if (settings == null) throw new IllegalStateException("The preset's overworld is not a flat generator");
        if (!settings.structureOverrides().map(s -> s.size() == 0).orElse(false)) throw new IllegalStateException("The preset carries structures: " + settings.structureOverrides());
        if (!ColumnTestWorld.isPreset(server, new FlatLevelSource(settings))) throw new IllegalStateException("The preset's own overworld is not recognised");
        if (ColumnTestWorld.isPreset(server, helper.getLevel().getChunkSource().getGenerator()))
            throw new IllegalStateException("The GameTest world's flat world is taken for the preset's");
        com.wormzjl.icheme.IChemE.LOGGER.info("column_test_world review preset={} layers={} biome={} recognised=true gametest_world=false", ColumnTestWorld.PRESET.location(),
                settings.getLayersInfo(), settings.getBiome().unwrapKey().map(k -> k.location().toString()).orElse("?"));

        // The plant through the preset's entry, at clear ground of the test grid (the rig's own search).
        var options = CrudeUnitPlant.review(MaterialRuntime.active());
        var base = ColumnOperationReviewWorld.rig(helper, options).plant.base;
        var rig = ColumnTestWorld.build(helper.getLevel(), base);
        if (!rig.plant.base.equals(base)) throw new IllegalStateException("The preset's build stands at " + rig.plant.base.toShortString() + ", not on the ground at " + base.toShortString());
        assertSimulatorCase(helper, rig);
        boolean[] ended = {false, false};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, true);
        ColumnTestWorld.begin(start);
        long[] deadline = {0}, nextSample = {0}, nextReport = {0};
        int[] reports = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ended[0], "Waiting for the column test world's start: " + start.state()))
                .thenExecute(() -> {
                    if (!ended[1]) {
                        rig.plant.release();
                        helper.fail("The column test world's start stopped at " + start.state());
                    }
                })
                .thenWaitUntil(() -> {
                    rig.paced();
                    if (!rig.up()) throw new net.minecraft.gametest.framework.GameTestAssertException("Waiting for the plant to come up by itself");
                    deadline[0] = rig.plant.world.onlineTick() + 1600;
                })
                .thenWaitUntil(() -> {
                    rig.paced();
                    long now = rig.plant.world.onlineTick();
                    if (now >= nextReport[0]) {
                        nextReport[0] = now + 400;
                        rig.report(++reports[0]);
                        logInlets(rig);
                    }
                    if (now >= deadline[0]) return;
                    helper.assertTrue(now >= nextSample[0], "Waiting for the next accepted stream samples");
                    nextSample[0] = now + 20;
                    assertStreamReadings(helper, rig);
                    // A wait ends at its first call that throws nothing: it holds until the review's end.
                    helper.assertTrue(now >= deadline[0], "Waiting for the review's end at t=" + deadline[0]);
                })
                .thenExecute(() -> {
                    try {
                        assertStreamReadings(helper, rig);
                        logInlets(rig);
                        assertPumpsAndWash(helper, rig);
                        assertFeedCarriesCharge(helper, rig);
                    } finally {
                        rig.plant.release();
                    }
                })
                .thenSucceed();
    }

    private static void assertStreamReadings(GameTestHelper helper, CrudeUnitPlant.Rig rig) {
        var view = AssemblyService.operation(helper.getLevel(), rig.plant.column.origin(), null);
        if (view == null) throw new IllegalStateException("The running plant has no Operation readings");
        var feed = sample(view, CompositionKind.FEED);
        var waterIn = sample(view, CompositionKind.CONDENSER_WATER_IN);
        var waterOut = sample(view, CompositionKind.CONDENSER_WATER_OUT);
        var draw = sample(view, CompositionKind.PUMPAROUND_DRAW);
        var returned = sample(view, CompositionKind.PUMPAROUND_RETURN);
        helper.assertTrue(isSample(feed, OperationView.ReadingSource.NOZZLE), "The feed has no accepted nozzle reading: " + feed.state() + " (" + view.engine() + ")");
        helper.assertTrue(feed.state().phases().stream().allMatch(phase -> !phase.fractions().isEmpty()),
                "Every accepted feed phase should have its own component fractions");
        helper.assertTrue(feed.state().molarFlow() > 0 && feed.state().massFlow() > 0,
                "The accepted feed transfer should have both flow bases");
        helper.assertTrue(isSample(waterIn, OperationView.ReadingSource.NOZZLE)
                        && isSample(waterOut, OperationView.ReadingSource.NOZZLE)
                        && waterOut.state().temperature() > waterIn.state().temperature(),
                "The cooling water did not report separate inlet and outlet conditions: " + waterIn.state() + " / " + waterOut.state());
        helper.assertTrue(waterIn.state().molarFlow() > 0 && waterIn.state().massFlow() > 0
                        && waterOut.state().molarFlow() > 0 && waterOut.state().massFlow() > 0,
                "The accepted cooling water inlet and outlet should each carry both flow bases");
        helper.assertTrue(isSample(draw, OperationView.ReadingSource.SOLVED)
                        && draw.state().phases().stream().allMatch(phase -> phase.phase() == OperationView.FluidPhase.ORGANIC),
                "The pumparound has no solved organic phase reading: " + draw.state());
        var outlet = returned.state();
        helper.assertTrue(outlet != null && outlet.source() == OperationView.ReadingSource.COOLER_MODEL
                        && outlet.temperature() <= draw.state().temperature() && Double.isNaN(outlet.pressure())
                        && outlet.phases().isEmpty() && returned.fractions().equals(draw.fractions()),
                "The PA cooler has no matching modeled process outlet: " + outlet);
        helper.assertTrue(outlet.molarFlow() > 0 && outlet.massFlow() > 0
                        && outlet.molarFlow() == draw.state().molarFlow() && outlet.massFlow() == draw.state().massFlow(),
                "The modeled cooler draw and return should have matching circulation rates in both bases");
    }

    /**
     * The charge and wash pumps' check ({@link CrudeUnitPlant.Rig#chargeCheck}) was reached and passed: each pump's drive
     * regulates its discharge pressure in Regulate pressure mode, on the target set on the pump, below its top speed and within
     * 2 % of the target (owner, 2026-12-04: the test world's pumps are controlled, not set at a speed). And the desalter takes
     * its wash water: at least half its set share of the crude's oil ({@link CrudeUnitPlant#WASH_SHARE}).
     */
    private static void assertPumpsAndWash(GameTestHelper helper, CrudeUnitPlant.Rig rig) {
        helper.assertTrue(rig.chargeChecked, "The pumps' check was never reached (first charge flow at " + (rig.chargeFlowing < 0 ? "none" : "t=" + rig.chargeFlowing) + ")");
        helper.assertTrue(rig.chargeFault == null, "The pumps' check failed: " + rig.chargeFault);
        var world = rig.plant.world;
        var held = world.view(rig.fluidId(rig.desalter));
        var salt = held.tank() == null ? null : held.tank().desalter();
        Double wash = salt == null ? null : salt.wash();
        com.wormzjl.icheme.IChemE.LOGGER.info("column_test_world review t={} wash_pump_kg_s={} wash_kg_kg={} set_kg_kg={}", world.onlineTick(),
                String.format(java.util.Locale.ROOT, "%.3f", world.view(rig.fluidId(rig.washPump)).massFlow()), wash == null ? "-" : String.format(java.util.Locale.ROOT, "%.4f", wash),
                CrudeUnitPlant.WASH_SHARE);
        helper.assertTrue(wash != null && wash >= .5 * CrudeUnitPlant.WASH_SHARE, String.format(java.util.Locale.ROOT,
                "The desalter does not take its wash water: %s kg per kg of oil against its set %.3f", wash == null ? "no reading" : String.format(java.util.Locale.ROOT, "%.4f", wash),
                CrudeUnitPlant.WASH_SHARE));
    }

    /** The share of the design feed's moles the column's feed carries at the review's end, at least: the start's own. */
    static final double FEED_SHARE = CrudeUnitPlant.Rig.FEED_SHARE;

    /** The column's feed, its accepted nozzle reading, at least {@link #FEED_SHARE} of the design feed's moles. */
    private static void assertFeedCarriesCharge(GameTestHelper helper, CrudeUnitPlant.Rig rig) {
        var view = AssemblyService.operation(helper.getLevel(), rig.plant.column.origin(), null);
        if (view == null) throw new IllegalStateException("The running plant has no Operation readings");
        var feed = sample(view, CompositionKind.FEED).state();
        double design = java.util.Arrays.stream(rig.input.feedComponentMolarFlowsMolPerSecond()).sum();
        com.wormzjl.icheme.IChemE.LOGGER.info("column_test_world review t={} feed_mol_s={} feed_kg_s={} design_mol_s={}", rig.plant.world.onlineTick(),
                feed == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", feed.molarFlow()), feed == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", feed.massFlow()),
                String.format(java.util.Locale.ROOT, "%.2f", design));
        helper.assertTrue(feed != null && feed.molarFlow() >= FEED_SHARE * design, String.format(java.util.Locale.ROOT,
                "The column's feed does not carry the charge: %s mol/s against the design's %.2f", feed == null ? "no reading" : String.format(java.util.Locale.ROOT, "%.2f", feed.molarFlow()), design));
    }

    /** Each of the column's inlet valves: its status, its flow, its control and its station's feed account. */
    private static void logInlets(CrudeUnitPlant.Rig rig) {
        var world = rig.plant.world;
        var unit = world.column(rig.plant.position(rig.plant.column.origin()));
        if (unit == null) return;
        for (var s : unit.stations()) {
            if (!s.port().inlet()) continue;
            var r = world.registrations().get(s.valve());
            com.wormzjl.icheme.IChemE.LOGGER.info("column_test_world review t={} inlet={}{} valve={} status=\"{}\" kg_s={} control={} account={}", world.onlineTick(), s.port(), s.index(),
                    s.valve(), world.view(s.valve()).status(), String.format(java.util.Locale.ROOT, "%.3f", world.view(s.valve()).massFlow()),
                    r == null ? "-" : r.device().control(), s.account());
        }
    }

    private static OperationView.Composition sample(OperationView view, CompositionKind kind) {
        return view.compositions().stream().filter(composition -> composition.kind() == kind).findFirst().orElseThrow(
                () -> new IllegalStateException("Missing stream " + kind));
    }

    private static boolean isSample(OperationView.Composition sample, OperationView.ReadingSource source) {
        var state = sample.state();
        return !sample.fractions().isEmpty() && state != null && state.source() == source
                && state.temperature() > 0 && state.pressure() > 0 && !state.phases().isEmpty();
    }

    private static void assertSimulatorCase(GameTestHelper helper, CrudeUnitPlant.Rig rig) {
        var plant = rig.plant;
        var at = new BlockPos(plant.base.getX() + 2, plant.base.getY(), plant.low.getZ() - 2);
        if (!(plant.level.getBlockEntity(at) instanceof ProcessSimulatorBlockEntity simulator))
            throw new IllegalStateException("No process simulator in front of the plant");
        helper.assertTrue(simulator.getBlockState().getValue(ProcessSimulatorBlock.FACING) == Direction.NORTH, "The simulator does not face the spawn");

        SheetBody.Contents body;
        try {
            body = SheetBody.unpack(simulator.store().replay());
        } catch (SheetBody.Refused refused) {
            throw new IllegalStateException("The process simulator did not replay a case", refused);
        }
        var sheet = FlowsheetFile.read(body.sheet());
        var tower = sheet.units().stream().filter(unit -> unit.type().equals("column")).findFirst().orElseThrow();
        var door = ColumnDoor.of(tower.params());
        helper.assertTrue(door.stages() == rig.input.stageCount() && door.diameter() == plant.column.shape().diameter()
                && door.units().condenser() == rig.condensers.size(), "The simulator's column does not match the placed design");
        var crude = sheet.streams().stream().filter(stream -> stream.id().equals(CrudeUnitPlant.CRUDE)).findFirst().orElseThrow();
        var feed = crude.feed();
        var expectedAmounts = new LinkedHashMap<String, Double>();
        var flows = rig.input.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) expectedAmounts.merge(rig.input.componentBasis().componentId(c), flows[c], Double::sum);
        helper.assertTrue(crude.to().unit().equals(CrudeUnitPlant.CHARGE_PUMP) && feed != null && feed.temperature() == CrudeUnitPlant.CRUDE_TEMPERATURE
                && feed.pressure() == CrudeUnitPlant.CRUDE_SUPPLY && feed.amounts().equals(expectedAmounts), "The simulator's crude supply does not match the placed plant");
        var charge = sheet.streams().stream().filter(stream -> stream.id().equals(CrudeUnitPlant.CHARGE)).findFirst().orElseThrow();
        helper.assertTrue(charge.from().unit().equals(CrudeUnitPlant.HEATER) && charge.to().equals(new Flowsheet.End(tower.id(), ColumnUnit.FEED)),
                "The fired heater does not feed the simulator's column");
        var wired = Wiring.roles(sheet);
        for (var heater : java.util.List.of(CrudeUnitPlant.HEATER, "H-102")) {
            String crossover = heater + " preheat";
            var stream = wired.streams().stream().filter(line -> line.id().equals(crossover)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("The simulator is missing " + crossover));
            helper.assertTrue(new Flowsheet.End(heater, "convection_out").equals(stream.from())
                    && new Flowsheet.End(heater, "radiant_in").equals(stream.to()), "The simulator's crossover is miswired: " + crossover);
        }
        var model = FluidThermodynamics.forNetwork(MaterialRuntime.active(), sheet.basis().packageId());
        var results = SimulatorResults.read(body.results(), sheet, model);
        helper.assertTrue(results != null && results.sheet().equals(sheet) && results.run().status() == FlowsheetRun.Status.STEADY,
                "The simulator's matching steady-state results were not stored");
        helper.assertFalse(plant.column.shape().trays().designSpecs().parts().isEmpty(), "The placed column has no design specifications");
    }
}

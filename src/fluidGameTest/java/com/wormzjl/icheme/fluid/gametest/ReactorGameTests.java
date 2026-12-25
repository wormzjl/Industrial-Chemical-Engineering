package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.ReactorCut;
import com.wormzjl.icheme.runtime.fluid.ReactorOperation;
import com.wormzjl.icheme.runtime.fluid.ShellReactors;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.material.MaterialAxis;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumMap;

/**
 * A trickle-bed reactor in a world (batch 2026-12-11-catalyst-trickle-bed, W2): the 0.6 m pilot placed as a structure with no
 * design sent and no catalyst, so it registers through {@link FluidWorldAuthority} from its shape alone
 * ({@link ShellReactors#reactor(EquipmentShape)}): no outlet set, it says so and takes nothing. Its outlet set of 30 bar is
 * then edited into its facts (as W4.4's edit will), and its four nozzles' port nodes, each on the line piped to it, take: the FEED and the HYDROGEN from generators at 32 bar, the QUENCH from hydrogen at 32 bar, the EFFLUENT to a void at
 * 29 bar. The vessel is no island node; with no catalyst it passes its intake unconverted and says so, and the intake reaches
 * the void at the effluent line's far end, with no account overdrawn and no composition read ahead of a booking.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ReactorGameTests {
    private ReactorGameTests() {}

    static double[] pure(String id) {
        var catalog = MaterialRuntime.current();
        var ids = new ArrayList<>(catalog.requirePackage(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog)).components());
        ids.add("Water");
        var n = new double[ids.size()];
        n[new MaterialAxis(ids).requireIndex(id)] = 1;
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "reactor")
    public static void aPilotReactorWithNoCatalystRegistersAndPassesItsIntake(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        int beds = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultLength(.6);
        var shape = EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, .6, beds, EquipmentShape.Heading.NORTH,
                com.wormzjl.icheme.science.equipment.ProcessUnit.defaultSupport(Kind.TRICKLE_BED_REACTOR, .6, beds));
        String[] failure = {null};
        Vessel[] reactor = {null};
        long[] id = {0};
        // The counters are the world's: every reactor's before this test in it (the hydroprocessing benches' rounding).
        long overdrawnBefore = world.reactors().overdrawn();
        double clampedBefore = world.reactors().clamped();
        var ends = new EnumMap<ReactorCut.Nozzle, BlockPos>(ReactorCut.Nozzle.class);
        // The effluent booked into its line's far void, mol, by accepted interval (a void's boundary moles are below 0 going in).
        double[] out = {0};
        long[] outEnd = {0};
        var seen = new java.util.HashMap<Long, Long>();
        world.observe((changed, timings) -> {
            if (outEnd[0] == 0) return;
            for (var snapshot : changed) {
                var timing = timings.get(snapshot.id());
                if (timing == null || !timing.accepted() || snapshot.lastResult().isEmpty() || seen.getOrDefault(snapshot.id(), -1L) >= timing.sequence()) continue;
                seen.put(snapshot.id(), timing.sequence());
                for (var b : snapshot.lastResult().get().boundaries()) if (b.nodeId() == outEnd[0]) for (double n : b.moles()) out[0] -= n;
            }
        });
        try {
            plant.hold();
            reactor[0] = plant.place(shape, 0, 3, 0);
            var v = reactor[0];
            ends.put(ReactorCut.Nozzle.FEED, KettleSteamGameTests.line(plant, v, Role.FEED, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            ends.put(ReactorCut.Nozzle.HYDROGEN, KettleSteamGameTests.line(plant, v, Role.HYDROGEN, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            ends.put(ReactorCut.Nozzle.QUENCH, KettleSteamGameTests.line(plant, v, Role.QUENCH, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            ends.put(ReactorCut.Nozzle.EFFLUENT, KettleSteamGameTests.line(plant, v, Role.EFFLUENT, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            var hydrogen = pure("Hydrogen");
            KettleSteamGameTests.generator(plant, ends.get(ReactorCut.Nozzle.FEED), 523.15, 32e5, ReliefFlareGameTests.methane());
            KettleSteamGameTests.generator(plant, ends.get(ReactorCut.Nozzle.HYDROGEN), 523.15, 32e5, hydrogen);
            KettleSteamGameTests.generator(plant, ends.get(ReactorCut.Nozzle.QUENCH), 323.15, 32e5, hydrogen);
            KettleSteamGameTests.sink(plant, ends.get(ReactorCut.Nozzle.EFFLUENT), 29e5, hydrogen);
            outEnd[0] = KettleSteamGameTests.id(plant, ends.get(ReactorCut.Nozzle.EFFLUENT));
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("reactor build failed", e);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var cell = ShapeRasterizer.fluidCell(reactor[0].shape());
                    var node = reactor[0].origin().offset(cell.x(), cell.y(), cell.z());
                    var held = world.at(plant.position(node)).orElse(null);
                    helper.assertTrue(held != null && held.spec().reactor() != null, "Waiting for the reactor's registration");
                    id[0] = held.device().id();
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var facts = world.registrations().get(id[0]).spec().reactor();
                    if (!facts.equals(ShellReactors.reactor(shape))) failure[0] = "the reactor facts are not the shape's: " + facts;
                    else if (facts.designed()) failure[0] = "a design came with no payload: " + facts;
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var shown = world.reactors().operation().shown(id[0]);
                    helper.assertTrue(shown != null && shown.notices().stream().anyMatch(n -> n.startsWith(ReactorOperation.NO_SET)), "Waiting for NO SET PRESSURE: " + shown);
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    if (world.reactors().operation().shown(id[0]).feedKilogramsPerSecond() != 0) {failure[0] = "a reactor with no set took its feed";return;}
                    var r = world.registrations().get(id[0]);
                    var facts = r.spec().reactor();
                    // a hot hydrotreater's wall is chrome steel (9Cr-1Mo): carbon steel suffers hydrogen attack at 350 °C and 30 bar
                    var event = world.edit(id[0], r.revision(), r.device(), r.spec().withMetallurgy(com.wormzjl.icheme.science.integrity.Metallurgy.CHROME_STEEL)
                            .withReactor(facts.withSets(30e5, facts.quenchSets())));
                    IChemE.LOGGER.info("reactor set edit at revision {}: {}", r.revision(), event);
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    for (var nozzle : ReactorCut.Nozzle.values()) {
                        Long port = world.portIslandOf(ReactorCut.identity(id[0], nozzle, true));
                        Long line = world.islandOf(KettleSteamGameTests.id(plant, ends.get(nozzle)));
                        helper.assertTrue(port != null && port.equals(line), "Waiting for the " + nozzle + " port node on its line: port " + port + ", line " + line);
                    }
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var shown = world.reactors().operation().shown(id[0]);
                    var r = world.registrations().get(id[0]);
                    helper.assertTrue(shown != null && shown.feedKilogramsPerSecond() > 0, "Waiting for the feed: " + shown + "; revision " + r.revision() + ", set " + r.spec().reactor().outletSet());
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var shown = world.reactors().operation().shown(id[0]);
                    IChemE.LOGGER.info("reactor tick={} clampedBefore={} clamped={} {}", plant.level.getGameTime(), clampedBefore, world.reactors().clamped(), shown);
                    if (world.islandOf(id[0]) != null) failure[0] = "the vessel compiled a node: island " + world.islandOf(id[0]);
                    else if (shown.converting()) failure[0] = "a reactor with no catalyst converted: " + shown;
                    else if (shown.notices().stream().noneMatch(n -> n.startsWith(ReactorOperation.NO_CATALYST))) failure[0] = "no NO CATALYST notice: " + shown.notices();
                    else if (world.reactors().overdrawn() != overdrawnBefore || world.reactors().clamped() != clampedBefore)
                        failure[0] = "an account was overdrawn: " + world.reactors().overdrawn() + " after " + overdrawnBefore + ", clamped " + world.reactors().clamped() + " mol after " + clampedBefore;
                    else if (world.reactors().ahead() != 0) failure[0] = "a composition read found a booking after its tick";
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var line = world.view(outEnd[0]).status();
                    if (line != null && line.startsWith("HELD")) {failure[0] = "the effluent line holds: " + line;return;}
                    helper.assertTrue(out[0] > 0, "Waiting for the effluent at its line's far end: " + out[0] + " mol");
                })
                .thenExecute(() -> {
                    IChemE.LOGGER.info("reactor effluent_booked_mol={}", out[0]);
                    world.observe(null);
                    plant.remove();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the reactor and its lines to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                })
                .thenSucceed();
    }
}

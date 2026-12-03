package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The fluid GameTest run's batches picked by name: {@code -PfluidGameTestBatches=display-wall,console-open} runs only the
 * tests of those batches (the property {@code icheme.fluid.gameTestBatches}); unset, every test runs, as the lane runs them.
 * The server's tests are filtered before it groups them into batches. A name that picks no test stops the run.
 */
final class FluidGameTestBatches {
    private FluidGameTestBatches() {}

    static final String PROPERTY = "icheme.fluid.gameTestBatches";

    static void select(ServerAboutToStartEvent event) {
        var named = System.getProperty(PROPERTY, "");
        if (named.isBlank() || !(event.getServer() instanceof GameTestServer server)) return;
        Set<String> batches = Arrays.stream(named.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
        try {
            var field = GameTestServer.class.getDeclaredField("testFunctions");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            var tests = (List<TestFunction>) field.get(server);
            tests.removeIf(t -> !batches.contains(t.batchName()));
            var left = tests.stream().map(TestFunction::batchName).collect(Collectors.toSet());
            if (!left.containsAll(batches)) throw new IllegalStateException("No GameTest in the batches " + batches.stream().filter(b -> !left.contains(b)).toList());
            IChemE.LOGGER.info("fluid_gametest batches={} tests={}", batches, tests.size());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The GameTest server's tests could not be filtered", e);
        }
    }
}

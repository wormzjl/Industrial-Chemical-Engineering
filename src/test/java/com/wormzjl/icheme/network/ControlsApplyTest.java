package com.wormzjl.icheme.network;

import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Apply sends every set a device's controls carry ({@link FluidNetwork.Controls#sentByApply}): a set it leaves out can never be given in the game. */
final class ControlsApplyTest {
    /** What every device's controls state, whether or not its page edits it. */
    private static final Set<String> COMMON = Set.of("temperature", "pressure", "diameter", "roughness", "volumeFlow", "maximumAddedPressure", "composition", "solids", "maximumPressureRatio", "power",
            "valveSource", "massFlow", "fixedMover", "sensor", "contentsOf");
    /** A value of every other component: a set only some devices have. */
    private static final Map<String, Object> SETS = Map.of("heat", new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 400, 0, 0), "tower", CoolingTower.induced(8, 2, 1, 1), "still",
            new FluidNetwork.StillControls(.5, 2, false), "blanket", 2e5, "relief", 5e5, "desalter", new FluidNetwork.DesalterSets(10e5, 1, 20, .05), "boiler", new FluidNetwork.BoilerSets(10e5, 3000e-6, true), "towerTds", 1500e-6,
            "reactor", new FluidNetwork.ReactorSets(60e5, new double[]{.1}), "purifier", new FluidNetwork.PurifierSets(144e5, 1.5e5, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, -1, true));

    private static final FluidNetwork.Controls PLAIN = new FluidNetwork.Controls(300, 101325, .05, .000045, .01, 500000, new double[]{1});

    /** {@link #PLAIN} with component {@code name} set to {@code value}, through the record's own constructor. */
    private static FluidNetwork.Controls with(String name, Object value) throws ReflectiveOperationException {
        var parts = FluidNetwork.Controls.class.getRecordComponents();
        var values = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) values[i] = parts[i].getName().equals(name) ? value : parts[i].getAccessor().invoke(PLAIN);
        try {
            return FluidNetwork.Controls.class.getDeclaredConstructor(Arrays.stream(parts).map(java.lang.reflect.RecordComponent::getType).toArray(Class[]::new)).newInstance(values);
        } catch (InvocationTargetException refused) {
            throw new AssertionError(name + ": " + refused.getCause(), refused);
        }
    }

    @Test
    void applySendsEverySetADevicesControlsCarry() throws Exception {
        for (var part : FluidNetwork.Controls.class.getRecordComponents()) {
            String name = part.getName();
            if (COMMON.contains(name)) continue;
            var value = SETS.get(name);
            assertNotNull(value, name + " is a new part of the controls: every device's (COMMON), or a set some have (SETS)");
            for (var kind : Kind.values()) assertEquals(kind != Kind.FILTER, with(name, value).sentByApply(kind), kind + " with a set of its " + name);
        }
    }

    @Test
    void aVesselWithNoSetSendsNothing() throws Exception {
        assertFalse(PLAIN.sentByApply(Kind.RESERVOIR));
        assertFalse(with("tower", CoolingTower.natural(50)).sentByApply(Kind.RESERVOIR), "a natural-draft tower has no fan to set");
        assertFalse(PLAIN.sentByApply(Kind.FILTER));
        for (var kind : List.of(Kind.PUMP, Kind.VALVE, Kind.GENERATOR, Kind.COMPRESSOR)) assertTrue(PLAIN.sentByApply(kind), kind.name());
    }

    /** The screen cannot be made without a client, so its source is read: its Apply asks this rule and holds no list of sets of its own. */
    @Test
    void theScreenAsksThisRule() throws Exception {
        var source = Files.readString(Path.of("src/main/java/com/wormzjl/icheme/client/gui/screens/inventory/FluidDeviceScreen.java"));
        int from = source.indexOf("private boolean deviceControlsApply(){");
        assertTrue(from > 0, "the screen's rule");
        var body = source.substring(from, source.indexOf("\n    }", from));
        assertTrue(body.contains("data.controls().sentByApply(data.kind())"), body);
    }
}

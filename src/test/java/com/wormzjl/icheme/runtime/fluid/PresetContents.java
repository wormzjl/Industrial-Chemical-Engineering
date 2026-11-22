package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;

/**
 * A crude preset's Contents as a generator of it shows them (batch 2026-11-16-solute-reaction-system, WP9 P4 and P6): the
 * preset at 300 K and 5 bar on a generator, read by {@link TankOutlets#contents} on the world's contents axis. For the
 * tutorial's recorder ({@code client.gui.flowsheet.CrudeContentsRecorder}), which lives in another package.
 */
public final class PresetContents {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();

    private PresetContents() {
    }

    /** The network model the reading is made on. */
    public static FluidThermodynamics model() {
        return MODEL;
    }

    /** The stock axis a vessel's Contents table reads on (the world's {@code contentsAxis}). */
    public static com.wormzjl.icheme.science.solute.StockContents.Axis axis() {
        return FluidWorldAuthority.contentsAxis(CATALOG, MODEL);
    }

    /** Preset {@code id}'s mole fractions on the network's axis. */
    public static double[] moles(String id) {
        return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("no preset " + id)).moleFractions().clone();
    }

    /** What a generator of preset {@code id} (as {@code icheme:medium_crude}) shows on its Contents table. */
    public static FluidView.Contents of(String id) {
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("no preset " + id));
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        var node = new FluidDeviceSpec(1, 300, 5e5, preset.moleFractions()).withContents(preset.contents()).initialize(device, MODEL, () -> {
        });
        return TankOutlets.contents(FluidWorldAuthority.contentsAxis(CATALOG, MODEL), node);
    }
}

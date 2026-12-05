package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.PipeObservation;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.jetbrains.annotations.Nullable;

/** Live DCS data from an accepted physical pipe's observation and transport, in SI. */
final class PlantStreamDetails {
    private PlantStreamDetails() {}

    static CompoundTag sample(PlantSheet.Stream stream, @Nullable Snapshot snapshot,
                              List<String> components, List<Double> weights) {
        long pipe = stream.pipe();
        if (pipe == 0 || snapshot == null) return unavailable(stream.key());
        var result = snapshot.lastResult().orElse(null);
        if (result == null) return unavailable(stream.key());
        // Match by pipe identity on the accepted interval's own graph. An edited pipe may have no sample yet.
        var pipes = result.graph().pipes();
        for (int i = 0; i < pipes.size(); i++) {
            if (pipes.get(i).id() != pipe) continue;
            var reading = result.observations().stream().filter(row -> row.pipe() == pipe).findFirst().orElse(null);
            var transfer = result.pipeTransfers().stream().filter(row -> row.pipeId() == pipe).findFirst().orElse(null);
            var flow = result.averageMassFlows();
            return sample(stream.key(), snapshot.clock().committedTick(), result.advancedSeconds(),
                    i < flow.length ? flow[i] : Double.NaN, reading, transfer, components, weights);
        }
        return unavailable(stream.key());
    }

    static CompoundTag sample(String key, long tick, double seconds, double acceptedFlow,
                              @Nullable PipeObservation reading, @Nullable PipeTransfer transfer,
                              List<String> components, List<Double> weights) {
        var out = new CompoundTag();
        double mass = Math.abs(acceptedFlow);
        if (transfer != null && seconds > 0 && Double.isFinite(seconds)) {
            // A pipe has no permanent flow direction. Use the gross interval, as the physical pipe's own page does.
            mass = (transfer.forward().massKg() + transfer.reverse().massKg()) / seconds;
            transport(out, transfer, seconds, components, weights);
        }
        if (Double.isFinite(mass)) out.putDouble("massFlow", mass);
        if (reading != null) {
            double pressure = reading.flowing() && reading.massFlow() < 0 ? reading.secondPressure() : reading.firstPressure();
            if (Double.isFinite(pressure) && pressure > 0) out.putDouble("pressure", pressure);
            if (reading.flowing() && Double.isFinite(reading.temperature()) && reading.temperature() > 0)
                out.putDouble("temperature", reading.temperature());
        }
        if (!out.isEmpty()) {
            out.putLong("tick", tick);
            out.putString("quality", mass == 0 ? "NO_FLOW" : "AVAILABLE");
        } else {
            out.putString("quality", "UNAVAILABLE");
        }
        out.putString("key", key);
        return out;
    }

    private static void transport(CompoundTag out, PipeTransfer transfer, double seconds,
                                  List<String> components, List<Double> weights) {
        var forward = transfer.forward().componentMoles();
        var reverse = transfer.reverse().componentMoles();
        if (forward.length != components.size() || reverse.length != components.size() || weights.size() != components.size()) return;
        double totalMoles = 0, fluidMass = 0;
        for (int c = 0; c < forward.length; c++) {
            double moles = forward[c] + reverse[c];
            totalMoles += moles;
            fluidMass += moles * weights.get(c);
        }
        double molarFlow = totalMoles / seconds;
        if (Double.isFinite(molarFlow)) out.putDouble("molarFlow", molarFlow);
        if (!(totalMoles > 0) || !Double.isFinite(totalMoles) || !(fluidMass > 0) || !Double.isFinite(fluidMass)) return;
        var rows = new ListTag();
        for (int c = 0; c < forward.length; c++) {
            double moles = forward[c] + reverse[c];
            if (!(moles > 0)) continue;
            var row = new CompoundTag();
            row.putString("component", components.get(c));
            row.putDouble("moleFraction", moles / totalMoles);
            row.putDouble("massFraction", moles * weights.get(c) / fluidMass);
            rows.add(row);
        }
        out.put("composition", rows);
    }

    private static CompoundTag unavailable(String key) {
        var out = new CompoundTag();
        out.putString("key", key);
        out.putString("quality", "UNAVAILABLE");
        return out;
    }
}

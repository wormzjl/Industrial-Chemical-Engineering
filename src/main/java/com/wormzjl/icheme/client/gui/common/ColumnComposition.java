package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.Fraction;
import com.wormzjl.icheme.science.plant.column.OperationView.PhaseShare;
import com.wormzjl.icheme.science.plant.column.OperationView.ReadingSource;
import com.wormzjl.icheme.science.plant.column.OperationView.StreamState;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** A cached column stream with the phase identities used for display and selection. */
public record ColumnComposition(Composition stream, List<Phase> phases) {
    public record Phase(CompositionPhase kind, PhaseShare share) {}

    public static ColumnComposition of(Composition stream) {
        var state = stream.state();
        if (state == null || stream.fractions().isEmpty()) return new ColumnComposition(stream, List.of());
        var shares = state.phases().stream().filter(phase -> phase.moleFraction() > 0 || phase.massFraction() > 0)
                .sorted(Comparator.comparing(PhaseShare::phase)).toList();
        boolean dense = shares.size() == 1 && dense(state, shares.getFirst());
        var phases = shares.stream().map(share ->
                new Phase(dense ? CompositionPhase.DENSE : CompositionPhase.from(share.phase()), share)).toList();
        return new ColumnComposition(stream, phases);
    }

    public @Nullable PhaseShare detail(@Nullable CompositionPhase requested) {
        for (var phase : phases)
            if (phase.kind() == requested && !phase.share().fractions().isEmpty()) return phase.share();
        return null;
    }

    private static boolean dense(StreamState state, PhaseShare phase) {
        // The intensives describe the end of the sampled direction. They cannot identify the
        // phases in an interval with transport in multiple rows, or in a modeled column stream.
        if (state.source() != ReadingSource.NOZZLE || phase.moleFraction() != 1 || phase.massFraction() != 1
                || phase.fractions().isEmpty() || !Double.isFinite(state.temperature()) || !Double.isFinite(state.pressure())) return false;
        var axis = phase.fractions().stream().map(Fraction::component).toList();
        var moles = phase.fractions().stream().mapToDouble(Fraction::moleFraction).toArray();
        return DenseLabel.singleFluidWeight(DenseLabel.model(MaterialRuntime.active()), axis,
                state.temperature(), state.pressure(), moles) >= 0;
    }
}

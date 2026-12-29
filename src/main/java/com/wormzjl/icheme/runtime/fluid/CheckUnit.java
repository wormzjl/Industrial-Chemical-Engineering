package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PortAnswer;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A check valve between its two networks (batch 2026-12-25-amine-absorption, {@link CheckCut}), by its pipe's identity: {@code stock}, what stands in
 * it on its way through (a fact, saved where it is not empty), and {@code state}, its cycle's engine state, saved apart from the facts and dropped on
 * any mismatch; null for none.
 */
public record CheckUnit(long id, DesalterUnit.Held stock, @Nullable State state) {
    /**
     * The cycle's engine state: the next cycle's tick; the way the valve faced; its law ({@link CheckLaw.State}; null before both its lines have told how
     * they stand); what it took and gave since the last cycle, kg; and what each line last told (null for nothing yet).
     */
    public record State(long nextCycle, PhysicalFluidTopology.Direction facing, @Nullable CheckLaw.State law, double taken, double given, @Nullable PortAnswer up, @Nullable PortAnswer down) {
        public State {
            Objects.requireNonNull(facing);
            if (!(taken >= 0) || !(given >= 0) || Double.isInfinite(taken + given)) throw new IllegalArgumentException("Invalid check valve state");
        }
    }

    public CheckUnit {
        Objects.requireNonNull(stock);
        if (id <= 0 || stock.tags() != null && !stock.tags().on(stock.account().moles().length)) throw new IllegalArgumentException("Invalid check valve");
    }

    /** A valve that holds nothing, on a list of {@code components}. */
    static CheckUnit empty(long id, int components) {
        return new CheckUnit(id, DesalterUnit.Held.empty(components), null);
    }

    CheckUnit withStock(DesalterUnit.Held value) {
        return new CheckUnit(id, value, state);
    }

    CheckUnit withState(@Nullable State value) {
        return new CheckUnit(id, stock, value);
    }

    /** The stock: every place the valve holds material, for the world's totals. */
    public List<DesalterUnit.Held> holdings() {
        return List.of(stock);
    }
}

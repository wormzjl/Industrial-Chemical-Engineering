package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A gas purifier's pane (batch 2026-12-23-test-world-hydroprocessing, PG): its product's pressure set, under Controls with the key
 * to its adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1); then what its last cycle took and made, and how clean and how whole the hydrogen left. No Minecraft classes: the gates place the
 * rows the screen draws.
 */
public final class PurifierColumn {
    /** The entry's key: the form's field. */
    public static final String SET = "purifier_set";

    /** The key that opens the set's adsorbent menu. */
    public static final String OPEN_CHARGE = "adsorber_charge_open";

    private PurifierColumn() {
    }

    /** The pane of {@code page}: an entry for an editor ({@code canEdit}, the form holds its draft), a meter of the stored set for a reader. */
    public static List<Column.Row> rows(FluidView.Purifier page, boolean canEdit, BoilerColumn.Units u, HeatControlColumn.Texts t) {
        String label = t.get("purifier.product_pressure"), hint = t.get("purifier.product_pressure.hint"), p = u.pressureSymbol(), flow = u.flowSymbol();
        Column.Row set = canEdit ? new Column.Field(SET, label, p, hint)
                : new Column.Reading("meter:" + SET, label, page.productSet() > 0 ? u.pressure(page.productSet()) : "—", p, hint);
        return List.of(new Column.Group(t.get("device_group.boiler_controls"), null, List.of(set,
                        new Column.Buttons(List.of(new Column.Button(OPEN_CHARGE, t.get("purifier.adsorbent"), canEdit, t.get("purifier.adsorbent.hint")))))),
                new Column.Group(t.get("device_group.boiler_flows"), null, List.of(meter("feed", flow(page.feed(), u), flow, t), meter("product", flow(page.product(), u), flow, t),
                        meter("off_gas", flow(page.offGas(), u), flow, t), meter("temperature", page.temperature() == null ? null : u.temperature(page.temperature()), u.temperatureSymbol(), t))),
                new Column.Group(t.get("device_group.purifier_hydrogen"), null, List.of(meter("hydrogen", number(page.hydrogen(), 1, u), "mol/s", t), meter("hydrogen_lost", number(page.hydrogenLost(), 1, u), "mol/s", t))),
                new Column.Group(t.get("device_group.purifier_sulfide"), null, List.of(meter("sulfide_in", number(page.sulfideIn(), 1e6, u), "ppm", t), meter("sulfide_out", number(page.sulfideOut(), 1e6, u), "ppm", t))));
    }

    /** The status line's words where the purifier has no set pressure, so takes nothing; null where the engine's own stand. */
    public static @Nullable String status(FluidView.Purifier page, HeatControlColumn.Texts t) {
        return page.productSet() > 0 ? null : t.get("purifier.no_set");
    }

    private static @Nullable String flow(@Nullable Double value, BoilerColumn.Units u) {
        return value == null ? null : u.flow(value);
    }

    private static @Nullable String number(@Nullable Double value, double scale, BoilerColumn.Units u) {
        return value == null ? null : u.number(scale * value);
    }

    private static Column.Reading meter(String key, @Nullable String value, String unit, HeatControlColumn.Texts t) {
        return new Column.Reading("purifier:" + key, t.get("purifier." + key), value == null ? "—" : value, unit, t.get("purifier." + key + ".hint"));
    }
}

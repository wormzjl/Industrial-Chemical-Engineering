package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;

import java.util.ArrayList;
import java.util.List;

/**
 * A shell boiler on a sheet (batch 2026-12-04-steam-generation WP9, plan sections 3.3, 3.6 and 3.11): feedwater in, steam and
 * blowdown out, the drum at steady state ({@link SteamDrum#fired}). The firing follows the steam the header draws, so the heat is
 * the answer: the feed sets the steam, {@code (b − f)/b} of its water. A feed of water alone straight from the sheet's edge is the
 * unit's to set, as the drum's level law sets its feed: it makes the door's {@code steam} (kg/s). Door: {@code pressure} (the
 * drum's set, Pa; the steam and blowdown leave at it less the outlet's 0.2 bar, batch 2026-12-11-boiler-one-pressure),
 * {@code tds} (the blowdown target, kg per kg) and
 * {@code steam}, and {@code heater} ({@code solid}, {@code liquid} or {@code electric}, the batch still's names; WP4's grate, fuel
 * burner or elements), which only Send to block reads: the sheet's heat into the water is the answer whatever gives it.
 */
public final class ShellBoilerUnit implements UnitModel {
    public static final String FEED = "feed", STEAM = "steam", BLOWDOWN = "blowdown";
    /** A new door's steam, kg/s: the plan's reference boiler, 5 t/h. */
    public static final double STEAM_DEFAULT = 5000 / 3600.;

    /** The door's heater as the shell boiler's kind builds it; an unknown name is refused. */
    public static com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater heater(Params params) {
        String name = params.text("heater", "solid");
        for (var heater : com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.values())
            if (heater.name().toLowerCase(java.util.Locale.ROOT).equals(name)) return com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater.of(heater);
        throw new com.wormzjl.icheme.science.flowsheet.FlowsheetFailure("unit.setting", "heater");
    }

    @Override public List<Port> ports(Params params) {
        return List.of(new Port(FEED, Port.Direction.IN, true, true), Port.out(STEAM), Port.out(BLOWDOWN));
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        heater(u.params());
        var calculations = new ArrayList<Calculation>();
        if (u.utilities().feeds().containsKey(FEED))
            calculations.add(ColumnSides.utility(u, "feed", FEED, FEED, 0, List.of(), List.of(), board -> 0, (board, report, typed, watts, pressure) -> {
                if (typed.empty()) return Double.NaN;
                var params = u.params();
                double steam = params.number("steam", STEAM_DEFAULT);
                if (!(steam >= 0)) throw new com.wormzjl.icheme.science.flowsheet.FlowsheetFailure("unit.setting", "steam");
                var feed = SteamDrum.water(u.thermo(), typed, u.utilities().waterHardness());
                return SteamDrum.feedForSteam(u.thermo(), steam, feed.salts(), SteamDrum.target(params)) / typed.amountsView()[u.thermo().water()];
            }));
        calculations.add(u.calculation(List.of(u.wire(FEED)), List.of(u.out(STEAM), u.out(BLOWDOWN)), (board, report) -> {
            var in = board.stream(u.wire(FEED));
            double set = SteamDrum.set(u.params());
            double target = SteamDrum.target(u.params());
            if (in.empty()) {
                u.write(board, report, STEAM, in);
                u.write(board, report, BLOWDOWN, in);
                return;
            }
            var state = SteamDrum.fired(u.thermo(), in, set, target, u.utilities().waterHardness(), u.id(), report);
            report.duty(state.heat());
            SteamDrum.read(report, state, set);
            u.write(board, report, STEAM, state.steam());
            u.write(board, report, BLOWDOWN, state.blowdown());
        }));
        return calculations;
    }
}

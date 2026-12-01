import com.wormzjl.icheme.runtime.fluid.DesalterStatus;
import com.wormzjl.icheme.runtime.fluid.FluidView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The desalter's page from the shipped code: since the owner's 2026-12-01 list ("Remove the desalting section in desalter
 * GUI", the controls and the readings "shouldn't be put together") the drum's Overview with its set points under Controls,
 * the interface under Readings, its streams named and their Contents folded ({@link VesselOverviewRender#drawDesalter}); the
 * status word {@link DesalterStatus#clause} gives in the client's words. The states of batch 2026-11-16-solute-reaction-system
 * WP6 P4 (the shares from {@code Desalting.removal}): running (N 17.60, 4.96 % wash), nothing entered, no field and gassing
 * (N 0.15), no wash water. At 464 by 254 and in a 320 by 240 window (its 304 by 224 image), both doors: opened and scrolled
 * to the end.
 */
final class DesalterPrototypes {
    private DesalterPrototypes() {
    }

    /** A sample state: the view's desalter readings. */
    record State(String name, FluidView.Desalter desalter) {
    }

    static List<State> states() {
        return List.of(
                new State("running", law(true, false, 17.60, .0496)),
                new State("nothing-entered", new FluidView.Desalter(true, false, null, null, null, null)),
                new State("no-field", law(false, false, .15, .0496)),
                new State("gassing", law(true, true, .15, .0496)),
                new State("no-wash", law(true, false, 17.60, 0)));
    }

    /** The salt-tag and hydrolysable chlorine of the medium crude, mg of sodium chloride per kg of oil (75.8 and 15.2 mg of Cl per kg; 150.0 together). */
    static final double SALT = 125.0, HYDROLYSABLE = 25.0;

    /** The readings {@code DesalterStatus.readings} gives for the law's shares at settling number {@code n} and wash ratio {@code wash}. */
    static FluidView.Desalter law(boolean powered, boolean gas, double n, double wash) {
        var r = com.wormzjl.icheme.science.solute.Desalting.removal(n, 1, 1, wash);
        double in = SALT + HYDROLYSABLE, removed = (r.salt() * SALT + r.hydrolysable() * HYDROLYSABLE) / in;
        return new FluidView.Desalter(powered, gas, wash, in, in * (1 - removed), removed);
    }

    static List<GuiPrototypes.Prototype> all() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var s : states())
            for (int[] size : new int[][]{{464, 254}, {304, 224}}) out.add(sheet(s, size[0], size[1]));
        return out;
    }

    static GuiPrototypes.Prototype sheet(State s, int w, int h) {
        var t = GuiPrototypes.TEXTS;
        // The status line as the client says it: the clause's word in its words (FluidDeviceScreen.clauseText), else RUNNING.
        String clause = DesalterStatus.clause(s.desalter()), word = DesalterStatus.word(clause);
        String status = word == null ? "Running" : t.get("status." + word.toLowerCase(Locale.ROOT).replace(' ', '_'));
        String file = "desalter-" + s.name() + "-" + (w == 304 ? "320x240" : w + "x" + h);
        return new GuiPrototypes.Prototype(file, w, h, (d, k) -> VesselOverviewRender.drawDesalter(d, status, word != null,
                java.util.Set.of(), w == 304), true);
    }
}

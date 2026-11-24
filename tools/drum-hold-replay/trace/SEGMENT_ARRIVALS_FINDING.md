# Fix 5b: the built law holds where the line asks more than holdup + arrivals (2026-11-24)

Built as the plan says (uncommitted, compile clean). SegmentArrivalsTest's table test passes. Measured on fix 5's rig:

## Expected behaviour
The tank (1 atm air, film 2.84 g, fed 0.727 kg/s) starts with its drain asking about 1.6 kg/s (2 m of head). Within a
3.9 ms step the film and the arrivals (2.84 + 2.84 g = 5.7 g) are less than the line asks (1.6 x 3.9 ms = 6.25 g), so the
oil runs out late in the step and the gas follows: over the step, oil out = everything there and arriving, plus some gas.

## What the code does (measured; the trace and the probe grid were scratch logs in `tmp/hold-fixes-5b/` of the hold-trace worktree)
- SegmentBandTest's 3.9 ms settle (it passed at c74064529) now holds at step 12, a line search stall on pass 2. The step's
  decisions are c = 0.303 kg/s, m_in = 0.727 and a = 1.030:
  - oil marginal: q = 1.600 > a, so pinned;
  - pinned (oil at c + gas): q = 0.519, 0.315, 0.215, all < a, so released;
  - it cycles.
- The pinned segment draws c of oil plus gas. Gas is light, so the line's mass flow drops to c + a little.
- So the pinned segment is consistent only where q > a, that is where the gas carries more than m_in / N. A light gas
  through a liquid line rarely does. Where the line asks more than a, neither segment is consistent.
- The old rule (threshold c, draw c) was consistent there: pinned q 0.3-0.5 > c.
- The plan's pitfall says that fix 5's band and fix 4's rule bound the jump at q = a. Refuted: the band is the cap's gap
  (0.5 %), and the jump here is 1.6 against 0.3 kg/s.
- Probe (feed 2.555 MPa, film 0.0727 kg, 0.1 s; the first bisection probe of both rig tests):
  - inflow 0.882 kg/s, c = 0.697, a = 1.579;
  - the start flows are 0.798, then 1.448 under the marginal cap: oil marginal;
  - the line asks about 1.9 kg/s with the oil marginal (0.05 s converges marginal at 1.92 kg/s), so there is no root.
  - Pass 0 hits the Newton iteration limit. No recovery: drainedSeeds acts only on pinned phases, and the iterate's oil
    does not vanish (drain iterate 1.116 kg/s).
- Probe grid: 0.1 s fails at films 0.0727 kg (3 feeds) and 0.01 kg (1 feed); 0.05 s fails twice at 0.01 kg. Films of
  0.2 kg converge at every step.

## Options (main thread)
- **A (the exact law; recommended).** A pinned liquid draws its availability, not its capacity: c at the start state plus
  its share of what arrives within the step, at the arriving streams. The decision and the draw then have one threshold
  a, and the stream is continuous at q = a: marginal draws q of oil, pinned draws a of oil plus q - a of gas. The film
  ends the step at zero, on its phase boundary, as a pinned phase does today. Forms:
  - **A3:** the arriving part tied to the pass's inflow unknowns: the pinned rows read the other connections' flows, a
    new Jacobian coupling. Exact.
  - **A2:** the arriving part frozen at the decision's estimate, at the arriving stream's composition and enthalpy. The
    end state then holds (actual − estimate) dt of oil, which is negative where the converged inflow is lower: no root.
- **B (a hysteresis band [c, a]).** A standing pinned segment is kept while q > c, a marginal one while q <= a, and a new
  decision is made against a. A failed pass with a liquid marginal and q in (c, a] is solved once more with it pinned.
  That is a new recovery rule, beside drainedSeeds. Consistent, but in (c, a) the pinned answer is physically wrong (the
  film survives), so a pass-through film follows the step again whenever the pinned branch stands.
- **C.** Drop 5b and keep fix 5 alone; 941 stays held.

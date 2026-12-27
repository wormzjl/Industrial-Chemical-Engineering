# P-502 may never lift: a still line keeps the gas it was built with

2026-12-27, U-500 alone. Diagnosis and options; nothing is built. *Measured*: by direct call or in the plant's trace. *Read*: in the code. *Candidate*: not shown.

## 1. What a real plant does

P-502's suction stands 6 m under D-502's oil outlet, at the end of 21 m of 0.25 m pipe. When the drum first gets oil, the oil runs down the line and the gas rises past it: a bubble that fills a 0.25 m pipe climbs at 0.35 (g D)^0.5 = 0.55 m/s, so the line is full of oil after some 40 s. The pump then makes 142 bar.
With gas in its casing a centrifugal pump makes some bar at most: its head is a height of what it holds.

## 2. What the code does

*Read.* A line's fitting holds a small stock that only a flow renews (`StepEquations`, the junction rows: `(m/dt + Q) w = m/dt w_old + inflow`). A centrifugal pump's head is taken on the density of the fitting at its suction (`MoverSuction.riseDensity`). With gas there the head is too small, the pump stands `CLOSED` (it lets nothing back), nothing flows, and the gas stays for good.
A set-flow pump reads the density of what stands behind the line instead, for it primes itself; a centrifugal pump does not, which is right.
What is missing is that liquid falls into a line under it.

The rule exists once: when an island is minted, a line at rest is filled with what it hangs from (`PassiveStepSolver.balanceStarts`). An island is minted at a topology event, unless the event leaves its lines the same (`PhysicalRegistry`, `TopologyChange`).

*Measured* by direct call (a drum of water 8 m over a pump that runs, against 142 bar):

| The suction fitting | Drum | Pump |
|---|---|---|
| Minted on gas | 3.5 % or 50 % full, 200 cycles | `CLOSED` in every cycle, no flow, the gas as it was |
| The same island at that instant, minted again | 50 % | lifts 80 kg/s in the first cycle |

**Two runs of one build.** *Measured* in the traces (ticks since the settings; the plant thread's table of both runs is in its worktree, `tmp/merged-engine-faults/P-502.md`): what differs is the order of two events.

- The run that lifts (`trace-pump.txt`): D-502 has liquid at 2,601. Between 3,401 and 3,501 the head P-502 can add at its idling 295 rpm goes from 539 Pa to 2.1 bar in one step, which is its full head on liquid at that speed. The drum's level, its mass and every flow at it stand still meanwhile. So the line was filled by an event, not by a flow. At full speed it lifts, at 4,101.
- The run that does not (`trace-A.txt`): D-502 has its first liquid at 3,701, after that time. At full speed the pump draws 1.0 kW to the end at 6,001, where it drew 99 kW on oil in the other run. So no such event came; that run logged no status of the pump.

*Candidate*: that the event is a mint of the island. Nothing else that was read fills a still line. At 3,501 the pump's status reads `SOLVING`, which fits one. Which topology event it was is not in the trace, nor what the suction line itself held; one line in the plant's status with the tick and cause of each replaced island would name it. The time at which a drum first gets oil moves with the order the workers finish in.

## 3. Options

| | 1. A still line trades with its vessel | 2. The pump reads the liquid behind its line | 3. The line is minted again when the drum gets liquid |
|---|---|---|---|
| Rule | A fitting with no flow, joined to a vessel's liquid outlet by open lines that only fall, and holding something lighter than what the outlet gives, takes the same mass of that and gives its own to the vessel | A centrifugal pump's head on the density of its supply, as a set-flow pump's, where that liquid stands over it | The island's mint, at the first liquid at a dry outlet |
| Books | Both ways on the line, equal mass; the drum takes the gas. *Measured*: moles and energy differ by 0, and the pump lifts 81 kg/s in the first second | Nothing. Its work must read the same density, or the gas's gives a power some 400 times too large | A `MINT` of what fills the fittings: 245 kg in the case above, from nothing |
| Costs in a cycle | A walk up the line from a pump that stands closed, which the solve has made already; one flash when it trades, none after | Nothing | One balance of the island, once for each drum |
| Changes besides | Every still line under a vessel: other pumps' suctions, drains, bypasses at rest. Water sinks under oil by the same rule. A line that flows is untouched, so steady states stand; starts come earlier | Pumps alone. A drain or a gravity line keeps its gas | Every line of the island loses what it held, also those that were right |
| Weak point | The trade takes one cycle, not 40 s. A fitting's mass is kept, so its volume of liquid is small until it flows | Pumps gas through itself against 142 bar for a moment, which no centrifugal pump does | Makes matter where volume is only exchanged |

**Proposed: 1.** It is the mint's own rule, stated where time passes, and it books as an exchange. It belongs to the start of an interval, beside the settling of the vessels (`PassiveIntervalSolver`), with the solver's own bound for a still line.

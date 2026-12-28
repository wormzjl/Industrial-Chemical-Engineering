# P-502 may never lift: a still line keeps the gas it was built with

2026-12-27, U-500 alone. Diagnosis, the options and the rule as built (S48, section 4). Checked by direct call; the plant's run is not made yet. *Measured*: by direct call or in the plant's trace. *Read*: in the code. *Candidate*: not shown.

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

**Chosen: 1**, with lines that stay at or under the outlet's height in place of lines that only fall: a line with ups and downs under the nozzle floods, one that climbs over it does not.

## 4. The rule as built

`StillLines.exchange`, called by `PassiveIntervalSolver.solveKept` at an interval's start, after the vessels' own settling (`SoluteExchange`) and before the inlet check, the rest test and the refresh.

- **Which fittings.** None of its connections moves more than a flow gauge reads (`NetworkReduction.resolutionFlow`), on the last interval's flows. A start that knows no flows trades nothing; a new island was just minted.
- **Which lines.** Both ways open, for the gas comes up as the liquid goes down: no mover, no check valve, no shut or regulating valve, no settled bed. Neither the fitting nor the line's highest point stands over the vessel's outlet: over its nozzle's block (corrected 2026-12-28, section 5), not over the vessel's own.
  A network's line knew the heights of its ends alone. It now holds its highest point where that is over both (`Pipe.crest`, from the blocks at the compile). No save holds it: a load compiles it, as it does a flow meter's place. No format moves.
- **What is lighter.** At least 5 % less dense than what the outlet gives (*choice*): gas under oil or water, oil over water, hot oil under cold. A smaller difference is the same liquid at another temperature, and would trade in every cycle.
- **How much.** The fitting's mass, both ways. Not where its gas needs more than half the space over the vessel's liquid, nor where the vessel holds less than twice the liquid (*choice*). The mass is equal and the volume is not, so the gas is pressed into the vessel, and a full one's pressure would jump. *Computed* at the worlds' time factor of 4: D-502 takes 1 m³ of gas in 21, 2.0 to 2.1 bar once; a 1 m³ tank half full with a 0.1 m line takes 0.16 m³ in 0.5, a third more pressure.
- **Booking.** The vessel's amounts and energy change by what the fitting's do, the energy as a stream's enthalpy. No mint, no boundary record. The two streams stand in the interval's transfers, equal and opposite, so a flow meter reads none and the sulfur, salts and ions go with their liquid. A page that lists what passed a pipe shows both for that cycle.
- **What ends the walk.** From each vessel's liquid outlets hop by hop, each fitting once, up to the first that still holds something lighter. *Measured* on U-300's saved layout with every vessel half full and every fitting on water, the most there can be: 1 fitting walked of 46, in 15 islands with 4 vessels. A vessel's outlet mostly meets its pump or valve at the first hop. A trade costs three flashes, once.

**One rule with the mint?** Not one function. Both take the outlet's stream (`PortStreams.endStream`) and the same shut lines (`DeviceModes.shut`). The mint fills a whole island by a balance's flows, gas lines too, makes the matter, and does not ask the height: a line over the nozzle that is minted under a full drum is filled still.

**Tests**, by direct call.

| Case | Result |
|---|---|
| Drum of 20 m³ at 4 %, pump 6 m under it on nitrogen, against 142 bar | Closed in the first interval, 81 kg/s in the next, 3 steps, none refused. The trade closes on moles and energy to the last bits |
| The line over the nozzle, by a fitting or by its highest point | No trade, the pump `CLOSED`, in the status words it had |
| The drum's first oil before the pump's start, and after | The line full and the pump lifting in both |
| A drain at rest, two fittings deep; water under oil; oil over water | Fills to its shut end; trades; does not |
| A line that flows; a check valve; a settled bed; a drum 99 % full | Untouched |
| Sulfur in the drum's oil | Reaches the line at the drum's content; the interval closes to 1e-12 |
| Placed blocks: a pump built under an empty tank that is fed later; the same over the outlet, and after a save and load | Lifts, 4.2 kg/s; stays closed |

`StillLinesTest`, `TagTransportTest.aStillLineTakesItsVesselsContentsWithItsLiquid`, `StillLineWorldTest`. No stored reference of the network's and the runtime's test classes moved.

## 5. The outlet's height is its nozzle's (2026-12-28)

**Seen** (*measured*, U-500 alone, save `tmp/u800-hold/u500-8`). P-502 turned at 2,950 rpm from tick 1,901 to the end and passed nothing. D-502 filled to 85 %, and no product came. In U-400,
P-402 did the same under D-406 from tick 5,001.

**Expected.** D-502 has 20 m³ of oil at its outlet and 3.8 m³ free. The suction fitting holds 1.2 kg of nitrogen, 0.5 m³ at the drum's pressure, of the 1.9 it may give. The oil runs down and the pump lifts.

**What the code did.** The walk reached the fitting in every interval (`stillLineFittings`) and never traded (`stillLineExchanges` 0). D-502's liquid nozzle stands at -51 and the line runs level from
there before it goes down to P-502 at -58. The rule took the vessel's own block, -52, as the outlet's height, so the line's highest point stood "a block over" it. Most drums have their nozzle over
their own block. Until the compile kept the lines as they were (`NETWORK_FAULTS_REVIEW.md`, section 6), a refill primed such a pump by accident; the late surge of U-400's first distillate was that.

**The cure.** The compile states the height of the nozzle's block on the pipe that meets it (`PhysicalFluidTopology.nozzled`, `Pipe.nozzle`), and `StillLines` holds the fittings and the highest points
against that. Like the highest point it is compiled at a load: no save and no packet has it.

**The pressure the fitting starts on.** Its column runs from the vessel's own height, as the step's balance has it: that stands. It left out the head of the liquid in the vessel, which the balance counts
(`PortStreams.portHead`, 0.1 bar in D-502); it is in now. The step states the pressure again in any case.

**Tests.** `StillLinesTest.aLineStartsAtItsNozzlesHeight` (level with the nozzle it floods; a block over it, or under a drum with no liquid, it does not), `aFloodedFittingStartsAtItsPressureAtRest`;
`StillLineWorldTest.aLineLevelWithASideNozzleFloodsAndOneOverItDoesNot` in placed blocks: 4.15 kg/s and 0. S48's own tests stand unchanged.

## 6. P-602 in U-600 alone (2026-12-28): its suction line climbs over the drum

**Seen** (*measured*, game test `treating`, save `tmp/h2-low/u600`). P-602 turns at 300 rpm for 6,000 ticks and passes nothing; P-603 and P-604 deliver from 200 ticks. D-602 is 40 % full. P-602's suction fitting holds the nitrogen of its start, 1.5 kg/m³ at 25 °C.

**Expected.** D-602's outlet stands at -57. P-602's line leaves the lean header there by a tee on its upper side, climbs to -55, runs 11 m and goes down to the pump. The top is over the drum's liquid, so nothing runs over it: the line keeps its gas. On that gas a plunger pump makes 31 bar at most, and 46 are asked.

**What the code did.** That, and the still line's rule names it: the line climbs over the outlet. *Measured* by direct call on the save: with its highest point at -55 or -56 the fitting trades nothing, at -57 it holds liquid at 1,027 kg/m³ at once.

**Why it ran before.** On 2026-12-26 all three pumps lifted in one step, between 300 and 400 ticks, as the regenerator started. *Inferred* from that and from the code: a network compiled for a new compound filled its lines from a guess, this one too. 48bbb14ce (2026-12-28) ended that. Not proven by a run: the last that passed is of 2026-12-27, 01:43, and other commits lie between. In the joined world P-602 still lifts, by what is not traced.

**The cure, in the rig.** The two branch lines run at or under D-602's outlet (`HydroUnitRig.suction`; a route may be given a height it does not pass). A unit whose pump's suction line stands anywhere over the outlet of the vessel it draws from now counts as not joined (`HydroUnitRig.trapped`): its settings and the batch `review-reaction-build` refuse it. In U-300, U-400, U-500, U-600 and U-800 it finds nothing else.

**What a player sees** on such a pump's page (*read*): "ERROR: pump cannot drive forward flow", and a gas share read from the drum behind the line, so 0 %. Neither names the gas in the line. *Open, not built:* the page says that the suction line holds gas.

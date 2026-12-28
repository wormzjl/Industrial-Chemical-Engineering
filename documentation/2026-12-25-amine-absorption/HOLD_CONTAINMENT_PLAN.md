# Limiting how far a hold spreads (plan)

2026-12-28. **Status: scope approved, nothing designed or built.** Owner, 2026-12-28: "the effect is propagating too far, how can you limit it",
then "Add both": the held-readings rule and the study of a split at one-way devices join the package that starts when the test world passes. The
held readings come first. They are pulled into the test world's package only if the joined world still trips after the valve rule of section 2.

Marks: **[M]** measured in the joined run of 2026-12-28 19:10 (the plant thread's log, read by the main thread); **[R]** read in the code at the
plant branch's 43016e835; **[D]** design direction, not designed; **[C]** candidate, not checked.

## 1. What happened [M]

One network of 136 nodes holds the hydrogen header, the three units' high-pressure loops and, through the let-down valves, their low-pressure
trains: valves and compressors do not split a network. At tick 4,200 the feed valve of U-500's column was asked for 30.3 kg/s, more than its line
brought. The solve was cut off at its 45 s limit 19 times in 26 minutes; the first reached 3.0 of 20 s and no step size passed that instant.
From there: the held network's reactors read 0 kg/s of hydrogen; the hydrogen permissives stopped the oil pumps of all three units; the
reactors booked effluent ahead of the held network (28 `AHEAD` errors); U-400's own network of 48 nodes was then cut off from tick 5,600.

## 2. Three layers

| Layer | Measure | Where |
|---|---|---|
| The solver's rule | A failed pass's last rung opens only a valve that shows it is short (`DeviceModes.openPumping` asked first); `openFailedRegulators`, which opens every regulating flow valve of the network, stays for a pass with no such valve [R] | built in the test world's package |
| The runtime | A held network keeps its last readings | section 3 |
| The network's size | A network ends at a one-way device | section 4, a study first |

Keeping the accepted steps of a cut-off solve (listed with the next package already) saves work and does not limit the spread.

## 3. Held readings [D]

**The physics, or rather its absence.** A hold is the simulator's, not the plant's. Nothing moves in a held network, so its last committed interval
stays true for it until it is solved again. A reading of zero puts an event into every control on it that never happened.

- A meter, a gauge and a unit's nozzle on a held network read its last committed interval, marked stale; a control acts on it as on any reading; the
  station's board says the network is held. "Safe on no reading" stays what it was meant for: a meter that has never read (no flow path, never solved).
- A unit fed by a held network does not book ahead of it: it waits at the network's committed tick [C, from the `AHEAD` errors].
- **Read first, not read yet:** how a meter and a control box are served during a hold (`runtime/fluid/IslandCoordinator`: a round commits its
  results and holds its failures by network [R]; `FluidView`; the control yard's sensors), and what a unit's cut does when its network's tick
  lags (`UnitCut`, `LoggedUnitCut`). `rules/engine-schedule.md` binds it: snapshots on the engine's schedule, a replay only reads.
- **Tests:** a held network's meter keeps its last reading and its permissive does not let go; the readings move again with the first solve
  after the hold; a network never solved reads nothing and its permissive stays off; a unit on a held network books nothing past its tick.
- **What it costs:** for as long as a hold lasts, controls act on readings as old as the hold. The board shows it; no number is new.

## 4. A network that ends at a one-way device: the study [D]

**The physics.** Across a let-down valve with a large pressure drop (a separator at 130 bar into a drum at 8) the downstream side cannot push
back: the flow is set upstream, by the valve and its level control. A piston machine under its limits is the same. Such a device couples two
networks one way, so its flow can be handed over as a unit's effluent is, with no pressure answering back. That is what parts it from the
absorber's buffered boundary, which is two-way and gave this batch its family of faults.

In the run of section 1 the short valve stands in U-500's low-pressure train: split at the let-down valves, the hold stays in that train.

**What the study answers, before any plan:**
1. The criterion, from the device's own law and the fluid, with no new number: when its flow does not answer to its downstream node.
2. The hand-over: upstream solved first in the interval, the flow with its composition and enthalpy booked once by both sides; conservation exact.
3. What happens when the criterion stops holding in a run (the valve goes wide, the pressures come together): the two networks are one again.
4. What the upstream side does while the downstream network is held and cannot take the flow.
5. The other form, inside one solve: the Newton ordered by blocks at one-way devices, no change of the networks; compared on the same cases.
6. Cost by counters on the joined world, before and after; what of the saved state changes (networks are state, not facts).

The study is read-only and ends in options with numbers. Nothing of it is built before the owner has read it.

## 5. Rules that bind it

Works however a player builds: no layout tuned round an engine fault. Conservation of mass, energy and compounds exact. A numerical guard is a
rejected trial step, never a hold. Player inputs and network changes stay queued engine events. One build thread at a time.

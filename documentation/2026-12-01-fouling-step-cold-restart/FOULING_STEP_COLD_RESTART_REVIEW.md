# A fouling step restarts its line empty: review

2026-12-01. Subject: the owner's column test world (main 0.38.2, `e0f7742ac`, `runClient`): the column starves after its
start. Diagnosis only; nothing under `src/main` changed.

Labels: **measured** (read from the save or the log), **read** (in the code), **candidate** (not checked).

Evidence: the client log and the save's two fluid packs (10:18:30, online tick about 29 999; 10:23:30, tick 35 999),
copied to `tmp/column-startup-world/` and decoded by `tools/load-hold/reader/` (plain `java`, no Gradle: a dev client was
running).

## Expected

Coke and fouling build on a heater coil slowly. One deposit step is 5e-5 m²K/W on the wall (`FoulingLaw.STEP`), a
tenth of two 5000 W/m²K films in series (4e-4 m²K/W). The coil moves a little less heat, its burners fire a little
more, and the line keeps its hot crude and its 166 kg/s. The column sees nothing.

## What the code did

1. **Read.** When a heat side's deposit level moves, `Integrity.flushAndRestate` queues its registration again at
   revision + 1 (`FluidWorldAuthority.restate`), and its island compiles again with the new level in the side's films.
2. **Read.** A compiled island keeps its junction states and committed interval only when its lines are the same
   (`TopologyChange.topology`, 111 to 113: `PassiveNetwork.sameLines`). A line's identity holds its heat law's shape
   (`Pipe.Identity.heat`), and `HeatSide.shape()` holds the films, deposit included. So a deposit step is "another line":
   nothing is carried. The island starts from the mint's states with no result.
3. **Measured.** The crude feed line (the desalter's crude outlet, two exchanger sides, both heaters' convection and
   fired coils, the column's feed valve: 17 nodes, 17 pipes, 20 compounds) is such an island. In both packs every one of
   its 15 junctions holds 16.113 kg of gas at 298.15 K and 269 to 272 kPa, the nitrogen of an empty line; the hot crude
   it carried is gone. Pack 1: island 1611, no last result, `HELD: round deadline`. Pack 2: island 1623, flow 0, both
   valves closed, the column's valve asking 317 kg/s.
4. **Measured.** Between the packs coils 18, 19 and 22 passed level 1 (coke resistance 2.6e-6, 1.05e-5, 1.07e-5 to
   7.26e-5, 5.36e-5, 5.05e-5 m²K/W) and their registrations went from revision 1 to 2; no other registration changed.
   The four islands on the desalter were replaced three times (identities 1613 to 1624). Coil 21 stood at 4.75e-5.
5. **Measured.** The reborn island does not get through its first job: 1611 read `HELD: round deadline` 17 times at
   committed tick 15 637, from 10:06:34 to 10:18:49 (retries 3, 4, 6, 10, 18, 34, then every 66 s); after the second
   pack 1623, 1627 and 1631 hold the same way at ticks 36 888, 37 300 and 37 400, 1631 seven times by 10:25:59.
   **Read:** a retry is the same computation on a fresh solver (`IslandCoordinator.hold`), so nothing moves it.
6. **Measured.** With its feed island held the column takes nothing: at the first pack its feed account is 0 mol, its
   products 1 to 6.5 mol each, its last credit at tick 15 779. The desalter fills (crude account 28 291 mol), and at the
   second pack both pump islands read `STEADY: no flow`.
7. **Measured.** Coke on the four coils rose 5 to 28 times between the packs (coil 18: 3.1e-3 to 8.7e-2 kg/m²; 19:
   1.26e-2 to 6.43e-2; 21: 3.2e-3 to 5.7e-2; 22: 1.29e-2 to 6.07e-2), in at most 5 minutes of play, after about
   8 minutes of running had laid down the first amounts. **Candidate:** a coil at full firing on a nearly empty line has
   a hot film, cokes fast, steps its level and restarts the line again: a loop.

## Not identified, not measured

- **The first rebuild, at tick 15 637** (about 10:06:32). Every deposit level was 0 at the first pack and no
  registration of the crude train shows an edit beyond the start-up's, so it was not a fouling step. The save keeps no
  event history. Candidates: an edit on that line in a screen at that time (the control data was saved changed at
  10:08:30), or an event that leaves no revision. The outcome is measured (item 3); the trigger is not.
- **Why the cold job passes the wall budget.** Not replayed. The run folder's config has
  `wallBudgetMilliseconds = 2000`; the code's default is 3 s since 2026-11-18.
- **The junctions' contents.** A replacement that carries nothing drops the old junctions' crude and mints nitrogen. The
  ledger's `destroyed` total is 0 in both packs. Whether that drop is booked anywhere: not read.
- `desalter status=OVERDRAWN` on the brine nozzle at 10:23:31 (given 4/3 of held, 1e-9 mol and 1.9e-4 mol of water):
  not traced.

## Proposal (for the owner)

- **A (proposed).** A deposit level is a coefficient of the line, not its structure: `Pipe.Identity.line()` leaves the
  films' deposit out, as it leaves out a flow valve's set point and a drive's speed. The replacement then carries its
  junction states and interval, and the next job starts warm with 5e-5 m²K/W more on one wall. It removes the cold
  restart at every fouling step of every heat side, and with it this loop's entry.
- **B.** No restate: the level becomes a slice input read at dispatch, as a heat side's reads are. It removes the
  ledger event and the recompile too. A larger change (the compile, the facts' level, the certificates).
- After A or B, one headless run of the test world to the first level step, and a replay of island 1611's first job
  from the copied save, show whether the cold start and the coke jump (items 5 and 7) still need their own fix.

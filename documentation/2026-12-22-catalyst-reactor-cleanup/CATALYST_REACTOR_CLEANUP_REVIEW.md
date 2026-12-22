# Review of the 0.44.0 merge: designed catalysts and the trickle-bed reactor

Scope: `0e44254e8` (440 files, +45,000 lines). Read: the Catalyst Shop, the loading menu, the built reactor's pages, the
designer in the process simulator, the reactor in the fluid engine, their formats, packets and tests. Asked by the owner on
2026-12-22: "review the recent merge, cleanup and consolidate. Look for unreasonable designs and user interactions".

## Summary

- **Worst defect: the reactor's outlet pressure could not be changed in the game.** The Quench page's Apply never sent the
  typed value. A hand-built reactor, which starts with no outlet pressure, could therefore never run.
- **A hand-built reactor also never converted.** The engine required a design from the simulator. It now needs an outlet
  pressure, catalyst and feed; its quench valves are the standard ones of its diameter.
- **A stopped reactor refused catalyst for reasons the model does not have.** It asked the player to cool and vent a bed
  that holds no heat and no gas once it stops. Only "running" refuses now.
- **Temperatures were wrong with little or no oil.** With the feed shut and hydrogen flowing, thermowells read up to about
  1000 K too high, because the hydrogen's heat was divided by the oil's heat capacity alone.
- **A fresh bed could not be sulfided before its first oil.** Gas-only cycles now sulfide, strip and sinter without a table.
- **The status line hid why nothing converted.** Five conditions now say it: no outlet pressure, no catalyst, table being
  worked out, table refused, cycle failed.
- **Fluid pages went stale when the engine moved a pressure**, and the player's next edit was refused. Open pages follow now.
- The interaction changes, engine changes and code removed are in the tables below.
- No saved format changed. The network protocol is `icheme-48`.

## Questions for the owner

| # | Question | Effect now |
|---|---|---|
| Q1 | Breaking a Catalyst Shop destroys up to 32 saved designs. The process simulator and the constructor do the same with theirs. Keep the designs on the dropped item? | Designs are lost |
| Q2 | Oxygen from 0.01 % of the intake by mass stops all conversion while any oil flows. Real hydrotreaters tolerate traces (gum, not a stop). Raise the limit, or let a trace pass with a notice? | A trace of air in the hydrogen stops the unit |
| Q3 | The burn mints the coke's mass: about 10 t for 100 t of catalyst at 10 % coke. The coke was taken from the oil's tags, not its mass. Take the coke's mass from the oil as it is laid? | One MINT record a burn cycle |
| Q4 | A cycle whose table comes late waits for it on the server's schedule. Pass the intake unconverted instead? | The cycle waits |
| Q5 | Two players who edit one device at the same time: the second is refused as stale. Merge edits of different settings? | The second repeats the edit |
| Q6 | The designer's Flow set is a share of the wired quench on the sheet, but a flow in kg/s once built. Make the sheet take the sets as flows? | The hint says it |
| Q7 | The saved field `zoneCapacities` is no longer read by any law. Remove it from the facts before the first release? | Unused bytes in the save |

## Decided here, open to a veto

| Choice | Value | Reason |
|---|---|---|
| Standard quench valve | 0.5 kg/(s m²) of the bed: 2.26 kg/s at 2.4 m, 0.063 kg/s at 0.4 m | The designer started every valve at 2 kg/s, 30 times too large for a pilot reactor |
| Loading needs only a stopped reactor | feed, hydrogen and quench at zero | A stopped bed holds no heat and no gas in this model |
| Tab "Quench" is "Controls" | | It holds the outlet pressure too |
| Items waiting in Load enter the selected zone when they can | | They sat there until the player took them out and put them back |
| Oil under 1e-4 of the intake by mass runs as gas alone | | Recycle hydrogen carries a trace of cuts; it asked a table on almost no oil |

## Findings: interactions

| # | Was | Now |
|---|---|---|
| I1 | Apply on the Quench page did not send the typed outlet pressure | Typed outlet and flow sets, sent together by Apply |
| I2 | Flow sets stepped by 0.1 kg/s, silently cut at the valve's capacity | Typed in the display's unit; a larger flow is refused: "FV-2 passes from 0 to 2.26 kg/s" |
| I3 | Make asked the delivery again and ignored the design's | Make uses the design's and shows it |
| I4 | A refusal in the shop stood below the visible part of the column | On the display |
| I5 | Copy from item read the input slot only, a slot of another page | The hand first, then the input slot |
| I6 | One of the five reference designs was offered | All five, in a group of their own |
| I7 | Closing the shop dropped the draft | The draft is kept |
| I8 | "Ready" while items in Load could not enter | Ready, running, zone full, or another design, each with what to do |
| I9 | Remove zone took the bottom zone | Takes the zone selected, with its thermowells and distributor |
| I10 | The designer gave the catalyst in tonnes, the shop in items | Items to load |
| I11 | TI-1 in the designer and TI-1 on the built reactor were different wells | One numbering from the top down |
| I12 | The designer cut catalyst names on its keys: two designs read "Nickel-molybdenu" | A list of full names |
| I13 | On a small window twelve thermowell tags drew over each other | Every second or third tag stands; a hover names the others |

## Findings: engine

| # | Was | Now |
|---|---|---|
| E1 | Thermowells off by up to 1000 K with little oil | The hydrogen's heat capacity counts |
| E2 | The burn showed no temperatures | Inlet, wells, rise; over the catalyst's limit is an excursion |
| E3 | After a load, an unload or a burn the bed worked from the old catalyst's table | The table is dropped |
| E4 | A change of the hydrogen's composition asked no new table | Its composition is a band (1 %) |
| E5 | Up to two tables in flight, and a refused one asked again each cycle | One in flight; 600 ticks after a refusal |
| E6 | "Table refused" stayed after the inlet was good again | Cleared when the inlet is back in the table's bands |
| E7 | A refused compound list could throw out of the cycle | A refusal like any other |
| E8 | A trace left in a line counted as running, so nothing could be loaded | A trace is booked and is no flow |
| E9 | QUENCH SHORT flashed on rounding | Only below the set by more than 0.1 % |
| E10 | "Sulfide it" was said during a burn | Not while oxygen flows |
| E11 | An engine pressure step made open pages stale | They follow the revision |

## Consolidation

| # | Was | Now |
|---|---|---|
| C1 | Player slots and shift-click written in three menus | `OwnSlotsMenu` |
| C2 | A unit's held fluid saved by four copies (desalter, boiler, tower, reactor) | `FluidFacts.held` |
| C3 | A unit's cycle grid by four copies | `PortAccounts.cycleAfter` |
| C4 | A reactor's facts read by three copies; its quench sum by three; a controller's quench by two rules | `ReactorCut.facts`, `Reactor.quenchAtSets`, `ReactorCut.held` |
| C5 | The compounds a bed makes listed twice; reactor bounds as literals in four classes; the life's span and step in three | `BedTable.COMPOUNDS`, `EquipmentShape`, `BedLife` |
| C6 | The designer's life and aged states filled and stepped by two copies | `TrickleBedUnit.Filled`, `step` |
| C7 | The vessel's strip, chart axis and dashed lines in three drawings | `ReactorElevation` |
| C8 | Members nothing called, and members only tests called, in main | Deleted; the tests call the real ones |
| C9 | Comments naming review rows and plan sections | The reason stands instead, where a file was touched |

Not built:

- **The port-account machinery** is written three times (`ReactorCut`, `DesalterCut`, `BoilerCut`) and in part a fourth
  (`TowerCut`), about 500 lines. It carries three working units, so it is a batch of its own.
- **The designer's life page** averages its zones evenly for "Sites working" and coke, where the bed's mean temperature
  weighs them by catalyst mass. Read, not changed: it moves the page's numbers.

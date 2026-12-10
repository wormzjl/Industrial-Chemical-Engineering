# Boiler revision

Purpose: the owner's review of the 0.42.0 shell boiler and kettle steam generator. One sizing dimension, a safety
valve place, a water holdup that leaves room for the tubes, a boiler figure drawn like the equipment, a feeder with
its own item screen, ash by fuel through an ash port, a liquid fuel buffer, control valves on the model, and the look
and textures from real references.

Status: built, final review fixed, merge preparation on `claude/boiler-merge-prep-b4b03b`, 2026-12-10 (from main `34fe76e29`, 0.42.0; to merge as 0.42.1).

## The owner's requests (2026-12-09)

- Shell boiler and kettle in steam service:
  - one dimension in the constructor;
  - a pressure safety valve can be fitted;
  - a realistic water holdup: the water does not fill the whole volume;
  - the GUI's equipment figure carries at least a drum's information, as an actual drawing.
- Boiler model:
  - the solid fuel fired boiler gets a solid (item) port that supports automation, and a feeder with its own screen;
  - each solid fuel has its own ash content, and the ash leaves by dedicated ports;
  - these two apply to the solid fuel fired still as well;
  - details and textures from a good real reference;
  - the control valves of the ports drawn in the 3D model.
- The three heaters are called Solid fuel fired, Liquid fuel fired and Electric.
- The liquid fuel fired boiler's fuel line is easier to reach, and it has a fuel buffer like the fired heaters'.
- Every GUI: a label goes in two lines beside its box when it can (seen on the boiler page, whose Controls and Drum
  labels stand above their boxes).

## Owner decisions (2026-12-09)

| Question | Decision |
|---|---|
| Which equipment the first four points cover | Both the shell boiler and the kettle in steam service, all four |
| The one dimension | The shell's diameter; the length follows it |
| The feeder's screen | An item screen with the player's inventory: fuel and ash slots, the firing, fuel left and ash-pit fill |
| The ash | Fly ash up the stack as particulate; the rest as ash items at the ash port; a full ash pit stops the firing with an alarm |
| The kettle's bundle | On the shell's bottom, as a real kettle (TEMA K): the cone flat at the bottom; the channel and its tube nozzles move down on every kettle, reboilers too |
| The steam kettle's one dimension | The shell's diameter; the bundle is the shell over 1.6, the tubes follow |
| A safety valve on a boiler or steam kettle | It lifts above its set and vents steam to its outlet pipe, or the air |
| The liquid fuel buffer | One minute of rated firing, as the fired heaters' reserve |
| The plan's five simplifications (section 2.5) | Approved as written |
| Labels in every GUI ("Put text in 2 lines when you can, this applies to all gui") | Beside the box in two lines wherever they fit, wide ratio units broken at the slash; a label that needs three lines goes above its box alone, the rest of its group stays beside (replaces the kit's whole-group rule) |
| Readings pane width | "A: 152 px as today" |
| Chimney | The shell boiler's smoke box and stack are the part to redo |
| Skid | "no skid": the shell boiler stands on its saddles, the cabinet on a 0.2 m plinth |
| Feeder screen look | "A: sunk socket" |
| Protocol number | `icheme-42` on the batch branch only, no reservation commit on main ("No, branch only") |
| The kettle's low-low trip on small units (package A's diagnosis) | D, the real minimum margins: the low-low max(0.03 D, 50 mm) over the top heating surface, the level max(0.05 D, 100 mm) over the low-low; units of 2 m and up unchanged |
| The steam space that D leaves on the 0.75 m kettle (94 mm) | The main thread's option 2, open to the owner's veto: steam service from the 1.25 m shell; the 0.75 m kettle a reboiler only; a saved 0.75 m steam kettle still loads and runs |
| The boiler's control | The firing holds the drum pressure set (as built), up to the rating: the firing limit % is removed ("remove that limit %") and an on/off switch added ("add a on/off switch") |
| The merge to main | "merge this as 0.42.1 when done": when every package, the review and the merge preparation are done; no push |

## Documents

- [BOILER_REVISION_PLAN.md](BOILER_REVISION_PLAN.md): the plan: what the code does today, the physics in numbers
  (holdup, the valve's lift, ash, the fuel buffer), the design per item, formats, work packages, pitfalls, references.
- [BUILD_REVIEW.md](BUILD_REVIEW.md): what was built, with the sweeps, gates and renders (GUI two-line labels first).

## History

- 2026-12-09: batch opened on the owner's review; four readings settled with the owner (table above).
- 2026-12-09: three surveys (the equipment code, the solid fuel and item code, references and data); four more readings
  settled with the owner (the kettle's bundle, its size, the valve's lift, the buffer); the plan written; the label
  package started as thread `gui-two-line-labels`.
- 2026-12-09: GUI two-line labels (`491f4373a`, branch `claude/gui-two-line-labels-09136a`): each label beside its box
  in two lines where it fits, ratio units broken at the slash, the boiler pane on the overviews' 24 px unit place;
  sweep 1988 to 1218 above-labels; selected gates green; the owner kept the overview pane at 152 px (A); a 4 px gap
  now stands over a label above its box after a label beside its box (`BUILD_REVIEW.md`); merged into the batch branch.
- 2026-12-09: package M, the looks (main thread; `7c0018d35`, `43d31bd69`, `b836ee82c`): the shell boiler at one
  dimension with its port valves, side blowdown, fuel train on the burner's flank, solid feeder hopper and ash spout,
  the round rear smoke drum and stack, no skid (owner); the kettle's bundle on the shell's bottom with an eccentric
  cone, its steam service valves; the safety valve places; the still's screw feeder and ash chute; the item port
  marks; `BoilerPortPlacesTest` green. Owner fixes on the way: the chimney, the skid, the blowdown valve cutting into
  the shell.
- 2026-12-09: M verification (`010586d6d`, branch `claude/boiler-m-verify-4b3709`): the saved selection ran (test 3437, holdGates 61, equipmentGates 434). The golden table is updated, two tests updated on purpose, and four type (b) failures went to the main thread. The boiler shell moved one block in z, the kettle's tube inlet stayed, and the still's layout did not change. GameTests shell-boiler, still-unloaded-fuel, kettle-steam passed. Details in BUILD_REVIEW.md, "M verification".
- 2026-12-09: package B, feeder, item ports and ash (branch `claude/boiler-b-feeder-ash-e34f0f`): `ash_fraction` in the
  fuel records (r2; the coke and log figures checked, no change); three fuel slots, two ash slots and the pit's
  remainder appended to the still's and boiler's facts (corpus image `schema-37-feeder`); the inlet face inserts fuel,
  the ash face extracts ash, no other face; 10 % fly ash to `Releases.ash` at the stack's or flue's top; ASH_FULL; the
  ash push each cycle; the `icheme:ash` item. The whole selection ran (option B, 1298 lines: test, holdGates,
  columnGates, equipmentGates; the regression exact); green but `LanguageFilesTest` (translation commit); four
  GameTest batches green (`BUILD_REVIEW.md`, Package B).
- 2026-12-09: package A, holdup and sizing (thread, branch `claude/boiler-a-holdup-d2609a`): `VesselGeometry` gains the
  flat cylinder and internals (facts schema 37 appended, corpus image `schema-37-internals`); the shell boiler's drum
  holds 0.467 of its cylinder at its level (0.83 D, low-low 0.78 D), the steam kettle's its bundle's band (level
  0.755 Ds); `BoilerLaws.level`/`lowLow` read by every reader; the pool's bundle bottom at 0.05 Ds; the steam kettle's
  one dimension, its shell, in the constructor and sizing; an overfull saved drum tested. Selected tests green but four
  of M's equipment gates; the two GameTest batches green (`BUILD_REVIEW.md`, Package A).
- 2026-12-09: package A after the merge of A and B (`e05c6a2f2`): the corpus image `schema-37-internals` written again with
  B's slots; the picked tests and the four boiler GameTests green; the kettle GameTest's BOIL_DRY diagnosed (the test's
  heat steps against a 52 kg band; options in `BUILD_REVIEW.md`, Package A).
- 2026-12-09: package A, rule D (the owner's decision) and steam service from the 1.25 m shell (the main thread's option 2,
  open to veto): `BoilerLaws` low-low max(0.03 D, 50 mm) over the top, level max(0.05 D, 100 mm) over the low-low; units of
  2 m and up unchanged; `UnitDesign.minSize(Service)`; the kettle GameTest on the 1.25 m shell with a full-bore steam line
  holds its level with no alarm. Picked tests and the four boiler GameTests green (`BUILD_REVIEW.md`, Package A).
- 2026-12-10: package A, the feed's first cycle fixed: `BoilerCut` ends every port island's slices at the boiler's cycle
  ticks, so a plan acts from its own tick (test `aFeedPlanStepComesWholeInItsFirstCycle`); the certified replay bound left
  out (it broke the kettle's load continuity: the coordinator ignores `Ports.replayThrough`), open as a follow-up.
- 2026-12-09: package E, feeder screen (branch `claude/boiler-e-feeder-screen`): the owner picked the sunk socket (A);
  `FeederScreen` on `FeederMenu`, three fuel and two ash slots beside the inventory, the Fire group's readings (firing
  %, fuel left h, ash in the fuel %, ash pit filled %); fuel items in, ash out only (`FeederRules`); opened at the
  feeder's cell or by Open feeder, which replaces Load and Take out; fuel left in h on the device pages; protocol
  `icheme-42` on the branch (owner: not reserved on main); two-line labels beside their box at 9 px a line; a four-stop help
  tour (`feeder.slots`); Items and Fuel left on the device pages over the three fuel slots. Selected tests
  and 4 GameTest batches green (`BUILD_REVIEW.md`, Package E).
- 2026-12-09: package C, the safety valve's lift and probes, the fuel buffer and the on/off switch (branch
  `claude/boiler-c-relief-buffer`): the lift to RELIEF, the fifth account (facts schema 37 appended, corpus image
  `schema-37-relief`), its outlet pipe or the air; a steam kettle's valve on its shell; P and L transmitters on shell
  boilers and steam kettles; the FUEL account a minute's buffer with LOW_FUEL; the firing limit replaced by an on/off
  switch (`icheme-42`); ShapeRasterizer plans a boiler's instruments. Open: the shell boilers' cable leg to the case (`BUILD_REVIEW.md`, Package C).
- 2026-12-10: package D, the boiler figure and the heater names (branch `claude/boiler-d-figure`): D6 names the heaters
  Solid fuel fired, Liquid fuel fired and Electric; D5 draws the shell boiler's and the steam kettle's elevation on a
  132 px pane (BoilerElevation, BoilerFigure, BoilerOverviewData, BoilerOverviewRender) with PT-1, LT-1, the PSV, the
  valves, captions and two readouts; C's lift, buffer and on/off wired; `BoilerSupply.ash` added (icheme-42). Select runs
  green (test 703 classes, equipmentGates 45, holdGates 10 picks). Details in BUILD_REVIEW.md, "Package D".
- 2026-12-10: package C follow-up (the main thread's decisions): saved BOILER_LIMIT links dropped on load with a log; a
  shell boiler's case on its saddle, or on its post with a trench at grade; every boiler shape's cable whole; the fuel
  plan's lower branch tested (`BUILD_REVIEW.md`, Package C follow-up).
- 2026-12-10: package C follow-up, off render: the fixture draws the boiler's switch; the switch leads Controls; a switched-off drum's status reads "Off: ..." (`BoilerColumn.status`).
- 2026-12-10: package C follow-up, review fixes: boiler and kettle pages publish (112 presentation failures to 0), fuel refill over max(60 s, C), LOW_FUEL after the burn, RELIEF never stranded, still fuel bound 297, still refresh keeps tags (`BUILD_REVIEW.md`, review fixes).
- 2026-12-10: package C follow-up, final lane: a case's cable leads are checked against the structure's 1/8 m collision (a shell boiler's data lead ran 2.7 cm off its control cabinet); socket-every-equipment green (`BUILD_REVIEW.md`).
- 2026-12-10: merge preparation (branch `claude/boiler-merge-prep-b4b03b`): CHANGELOG 0.42.1 and `mod_version` (`57c8f1ea6`), the tutorial (`4cba81ab9`), the translation commit (`afed21c72`), the code guide at `9a9fd2ca2` (`5fbcf92c4`), no tool folder removed. The final lane at `afed21c72`: two text failures fixed (`c434a1f06`) and the shell boiler's socket GameTest fixed by package C (`e2b71540a`). The rerun of select's picks and the GameTests is green, apart from a known budget-test flake that passed its one replay. Campaign holds as the stored lanes. Details in `BUILD_REVIEW.md`, "Merge preparation".
- 2026-12-10: merged into main as 0.42.1 by the main thread on the owner's word ("merge this as 0.42.1 when done"; the owner asleep, "decide by yourself now"); not pushed.

# 2026-12-12 turbine duty mode: a driver's controls on the page its right-click opens

A gas turbine or a combustion engine gets a Duty mode: a load set point, as a share of its rated net shaft power, held at
its rated speed, as a grid-tied set is run. Its run switch, its mode and its set point move from the machine page (reached
by "Open driver") to the device page its right-click opens. The steam turbine gets the same fix: its Trip and Run, Speed,
Flow or Pressure and its set speed stand on its own device page too, through the same door and the same edit path.

Status: in progress since 2026-12-12, on branch `claude/musing-poitras-2667b5` (base main `009e3d633`), uncommitted.

## Owner decisions

- 2026-12-12: Duty is a load set point as a % of the set's rated net shaft power (the grid-tied form), chosen over a
  power cap on a speed set point.
- 2026-12-12: "The switch/control needs to be in the main GUI, not in the secondary GUI; check other rotating equipment for
  unreasonable controls as well."
- 2026-12-21: "Also fix steam turbine": the steam turbine's controls move to its device page as the prime mover's did.

## History

- 2026-12-12: Duty built: `ShaftTrain.Mode.DUTY` (rated speed, at most the duty, `DUTY LIMITED`), `ShaftTrains.dutyShare`
  (the generators' load cut at the load), `MachineNetwork.checked` (one edit check for both pages),
  `FluidNetwork.shaftEdit` (the device page's edit path), the prime mover's door on its device page.
- 2026-12-12: read-only review of every rotating machine's controls and readings:
  [ROTATING_CONTROLS_REVIEW.md](ROTATING_CONTROLS_REVIEW.md).
- 2026-12-21: steam turbine (review rows 1 and 13): the door generalised as `DriverDoor` (`FluidView.DriverControl`), the
  turbine's Trip and Run, Speed, Flow and Pressure and speed entry on its device page, its machine page read only, its
  speed refusal in rpm; the regulate hover per kind; the prime mover tour's two new stops; tests `ShaftTrainFuelTest`
  (Duty), `ShaftTrainsDutyShareTest`, `MachineNetworkCheckedTest`, `DriverDoorTest`, `MachineColumnTest` and
  `DeviceTourTest` updated; render sheets `process-equipment-overview-gas-turbine-*` and `-steam-turbine`.
- 2026-12-21: the turbine's Flow and Pressure hovers say what a turbine follows (the casing on its shaft), not a motor's
  data cable; the prime mover tour back to seven stops (the status stop left it) and two tour texts within one sentence
  and 25 words. Selected runs (`select --since 009e3d633`, then since each fix): the last, 2,693 tests at 59e6173f1, green
  but `LanguageFilesTest` (the translation commit); `holdGates` and `equipmentGates` green in every run.
- 2026-12-21, row 4 (owner: "through a data cable"; branch `claude/turbine-data-link` from main `48b0150d3`): a steam
  turbine on Flow or Pressure takes the motor's linked-casing path in `ShaftTrains.step`
  (`ShaftNetwork.Kind.regulatesOverDataLink`): the one casing its data cable reaches (read on its structure's socket,
  whose host is its fluid device, not its shaft unit, which no socket is keyed by), its target by the mode picked, the
  speed from that casing's curve, the trim, the words `NO DATA LINK`, `MULTIPLE DUTIES`, `NO DUTY TARGET`. The first-casing
  booking in `ShaftTrains.booked` (`first`) is removed. A word now steps the drive at its last speed, so a turbine's
  governor keeps its steam (it had asked none, which would have stopped it). `ShaftTrain.regulated` (the secant) stays: the
  linked path falls back on it where the casing's curve gives no speed. The turbine's own Flow and Pressure hovers are
  gone (the drive's lines name the data cable); one tour line reworded. New test
  `ShaftCouplingTest.aRegulatingSteamTurbineRunsItsPumpAtTheSetFlowOverItsDataLink`, `DriverDoorTest` case. No save or
  wire format changed. A motor under a word also holds its speed now (it had been stepped by the secant on its first
  casing). The test world drives no pump by a steam turbine: nothing to wire. Not run yet.

## Merge preparation (2026-12-21)

- Version 0.43.6 (the owner's choice, a patch). Main 0.43.5 merged in at b719de6c5.
- Protocol `icheme-45` (720a89f47): `icheme-43` and `icheme-44` are the catalyst work's, on its branch.
- Code guide: rotating-machinery.md, shaft-trains.md and client-screens.md updated, snapshot `720a89f47`.
- Tutorial: no change to the guide. No step teaches a driver's switch or set speed, and "duty" is no glossary term; the
  prime mover tour has its two new stops.
- Tooling: no probe, rig or script made; `main-reach.pl` lists no class of this batch. `tools/heat-gui-renders` keeps
  its new gas and steam turbine sheets (in use). No tool folder removed.
- Translation commit `53f7b2bd8` (Duty as a load: 负荷, Charge, Carga, 負荷); CHANGELOG under 0.43.6 (`2193f198b`).
- Final lane at `2193f198b` (`LANE_OUT=tmp/turbine-duty/lane`): 1,780 tests (test 225, holdGates 4, equipmentGates 5
  classes), no failure; 192 GameTests passed; campaign cold 16 of 18 clean, bundled 14 of 14, coking 30 of 36. The held
  seeds (cold 226, 514; coking 6, 246, 279, 431, 621, 908) hold alike in the five stored lanes of 2026-12-07 to 12-10,
  so none is new and none was replayed; the batch changes no step of a world whose drivers are not on a duty.
- A parallel branch, `codex/turbine-duty` (Codex, 2026-12-13, gas turbine only, wire number `icheme-44` on its branch), built
  the same Duty from this batch's first prototype. Its review found that the duty share credited a generator with more
  than the fuel gave while the fuel followed a load step or a start. The owner chose to port its fix here and retire that
  branch unmerged (2026-12-21): `2d17b2f72` caps the share at the smaller of the duty and the fuel-backed net shaft power
  and has the governor ask the fuel for the whole request.
- Second lane at `8ce5bacc3` (`LANE_SINCE=2193f198b`, `LANE_OUT=tmp/turbine-duty/lane2`): 115 tests (7 classes), no failure;
  192 GameTests passed; campaign cold 16 of 18, bundled 14 of 14, coking 30 of 36, the same held seeds as the first lane.

## Worked case

IND-5 gas turbine, rated 5.7 MW net at 3,000 rpm, η_r = (44.5 − 21.5 · 5.7^−0.34) / 100 = 32.6 %, Q_r = 17.5 MW, idle
share 0.28. On a 60 % duty: at most 3.42 MW of shaft power at 3,000 rpm, on Q_r (0.28 + 0.72 · 0.6) = 12.4 MW of fuel heat
(12.6 MW on the fuel target with `Burners.MARGIN` 1.01). A generator whose store has room for 5 MW takes 3.42 MW at its
shaft and 3.42 × η_gen at its terminal; a 5 MW pump on the same shaft slows the train to 3,000 · (3.42/5)^(1/6) ≈ 2,816 rpm
on the first step (`DUTY LIMITED`).

## Documents

- [ROTATING_CONTROLS_REVIEW.md](ROTATING_CONTROLS_REVIEW.md): every rotating machine's controls and readings, with
  findings 1 to 22.

## Code areas

- `science/machine/ShaftTrain` (`Mode.DUTY`, `Driver.setSpeed`, `Driver.limit`, `fuel`).
- `runtime/fluid/ShaftTrains` (`dutyShare`), `ViewBuilder` (`control`), `FluidView` (`Drive.control`, `DriverControl`).
- `network/MachineNetwork` (`receive`, `checked`), `network/FluidNetwork` (`shaftEdit`).
- `client/gui/common/DriverDoor` (new), `MachineColumn` (own drivers read only), `screens/inventory/FluidDeviceScreen`
  (`driver*`), `ProcessOverviewData.ownDriver`.
- `lang/en_us.json`, `tutorial/tours.json` (`fluid_device.prime_mover`).

## Open items

Before the merge:

- A protocol number: `machine_edit` takes the new `DUTY` ordinal and the live data the `control` field; `icheme-43` and
  `icheme-44` are the catalyst batch's, so this batch reserves the next free one on `main`.
- The translation commit, which retranslates the prime mover tour's shifted lines `.4` to `.7`.
- Not seen in a running world: a generator on a duty staying in its speed window (only the share's arithmetic is tested).

From the review, for the owner; row 4 first:

- Row 4: decided (owner 2026-12-21: through a data cable) and built on `claude/turbine-data-link`: the turbine takes the
  motor's linked-casing path (history line of 2026-12-21, row 4).
- Row 2: a driven pump's or compressor's Off closes the casing while its driver turns; the real start and stop is the
  driver's. Options: the casing's switch acts on the driver, or only through a data cable.
- Row 3: a driven casing's regulation mode is on the driver's page and its target on the casing's; both entries always
  show. Proposed: one Regulate group on the casing with the active target only and a Measured reading.
- Row 5: an in-line pump or compressor has no Off and no controller of its own.
- Row 6: a gearbox's ratio changes while the train turns; 0 is automatic sizing; an out-of-range ratio is refused with an
  engine message.
- Row 7: a fan-assisted cooling tower's fans have no Off.
- Row 18: the turbine's hand Trip acts only after Apply; a real hand trip acts at once.
- No Reset on a device page: no step sets a latched trip (row 21); the motor's Reset stays on its page.
- Not run: no Gradle run of any of this. The tests and renders to run are in the hand-back of 2026-12-21.

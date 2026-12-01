# Service cases on the shaft trains: review

Sub-thread S1 of the batch, branch `claude/case-placement-8fa2dc` from the batch tip ba0cf995e. Owner, on a pump's case on its
post: "these boxes should be connected to the equipment and facing the shaft direction, because they will be connected to
motors behind"; then "Draw a dessin and see how to connect provider to user conveniently"; then a sketch, "something like
this": the provider (driver) and the user (driven machine) in line on their shaft, one straight data cable beside the shaft
from the one's end to the other's.

Labels: *measured* (a test or probe on compiled classes), *read* (in the code), *seen* (in the renders), *candidate* (not
verified). Nothing here was seen in a game client.

## 1. The connection model (read)

- Every machine of a train is its own structure. Shaft blocks join their shaft ends (`ShaftNetwork.compile`); every shaft end
  is at the machine's back (+z facing north), so a train is laid back to back: the motor facing north, the pump facing south.
- Data cable (blue) and FE conduit (orange) are 0.125 m conduit blocks laid with the line tool through free cells
  (`LineLaying`: one lay at most 128 cells, `PipeRoute.Limits.DEFAULT`; it starts within 64 blocks). A cable block takes up to
  four arms and holds endpoints on its faces (`DataBus.Cable`), so the data cables of a train and its controller form one bus
  with tees.
- A gland's cable starts at the first free cell beyond the gland, walking only the machine's own cells (`DataPorts.create`).
  A conduit at head height (cell y = 1) on a walkway blocks it (its collision is its tube, `ConduitBlock.getShape`); at grade a
  player steps over it; overhead (y = 2) is clear.
- Data glands: pumps, compressors, centrifugal compressors and the steam turbine are sensors (inlet and outlet P and T, flow,
  speed); a motor is an actuator (speed, its no-power alarm); a generator gives its speed (`BuiltInInputs`). FE glands: a motor
  takes FE (`POWER_INPUT`), a generator gives it (`POWER_OUTPUT`, `PowerPorts.create`); other providers are the creative FE
  source and foreign FE blocks.
- No case before this package: the plunger, liquid ring and dry screw pumps (their channels exist in `BuiltInInputs` but had no
  socket), the gearbox, the gas turbine and the combustion engine (no channels).
- A motor's or generator's terminal box is on its +x side (`ProcessUnit.motor`, `largeMotor`, the generators).

**The defect in K-A** (seen in the drawings, measured on the routed cables): every case stood on its machine's own +x. Back to
back, the driver's +x and the driven machine's +x are opposite sides of the shaft, so the motor's case stood east of the train
and the pump's west, and every data cable crossed the shaft line. The pump's data gland faced its suction end, away from the
motor.

## 2. The drawings and the options

Drawings (SVG and PNG, git-ignored): `tmp/case-placement/drawings/`; routed with `tmp/case-placement/trains.py` and
`sheets.py` on the K-A export (`tmp/equipment-drawings/cp-before/`):
- `train-A-motor-pump` (FE provider, motor 250 kW, OH2 pump), `train-A-elevation`;
- `train-B-turbine-generator` (steam turbine 12.8 MW, generator, FE out);
- `train-C-motor-gearbox-compressor` (motor 2.5 MW, gearbox, centrifugal compressor).

| Option | Data cable, DCS to both glands (A / B / C trains, cells) | Shaft crossings | Notes |
|---|---|---|---|
| Today (K-A) | 17 / 21 / 24 | 1 / 0 / 1 | cases on opposite sides |
| A: shaft end, lid along the shaft | 17 / 22 / 26 | 1 / 1 / 1 | a motor's or generator's other gland faces the coupling guard; frames +1 block |
| B: shaft end, lid out, K-A order | 15 / 22 / 22 | 0 | the data glands point the same way; on turbine and generator the FE and data leads want one cell |
| C: shaft end, lid out, data to the coupling | 11 / 16 / 20 | 0 | both data glands land on one cable block (jumper 1 cell) |
| D: one case per train on the driver | 11 / 16 / 14 | 0 | a control change, not placement; a generator keeps an FE case |

C was recommended; the owner's sketch is C.

## 3. The choice (owner's sketch, 2026-12-01, relayed by the parent)

- Every rotating machine's case stands at its shaft end, on the machine, at the standard height (1.2 m over its ground).
- **Side**: a driver's case (motor, steam turbine) on its own +x, its terminal box's side; a driven machine's (pumps, compressors,
  generators) on its own -x. A train laid back to back then has both on one side: on the left, seen from the driver toward the
  driven machine. The owner's sketch draws the cable on the right; the layouts' convention (every motor's terminal box on its
  +x) decides, and the two are mirror images.
- **Order**: the data gland faces along the shaft toward the coupling. On a driver this is K-A's order (data on the lid's
  left, FE on its right, FE toward the outboard end). A driven machine's case is mirrored: data on the lid's right, FE on its
  left (the generator's FE leaves toward its outboard end).
- **Gearbox**: no case (it has no channels). Its output shaft is offset one block from its input, so in a gearbox train the
  data cable passes along the gearbox with one jog (7 cells on train C, no crossing).
- **Gas turbine, combustion engine**: no case (no channels).
- **Plunger, liquid ring and dry screw pumps**: a data case each (their channels can be wired at last).

## 4. As built

### The case's rule (read; measured on every size)

`EquipmentServices.atShaftEnd` is tried first for every rotating kind (`rotating`: the pumps, both compressors, the motor,
the generator, the steam turbine, the liquid ring, dry screw and plunger pumps):
- The shaft end whose face points to +z on the north-facing shape (the coupling end). The case stands in the cell column
  beside it on the case's side (`driver`: motor and steam turbine on +x, every other kind on -x), else one or two columns
  further out where the machine's coupling end fills the first.
- The lid faces out, away from the shaft. The data gland faces +z, toward the coupling; the FE gland faces -z, toward the
  outboard end. A driven machine's case is mirrored (`Place.mirror`, `dataSide`).
- Height: centre 1.2 m over the case's ground. The ground is grade, or the baseplate's deck where the deck stands in the
  case's height band (the BB5 pumps of 0.25 and 0.6 m, decks 1.22 and 1.50 m: centres 2.42 and 2.70 m, K-A's rule). On a
  deck the case's post stands on the deck.
- Along the shaft: the data gland as near the coupling face as its tip allows, so its cable's first cell (`DataPorts.create`)
  is the cell beside the shaft block. The search steps back 0.05 m at a time, up to two cells, and accepts a place only where
  the cells from the gland's lead to the coupling face are free (`Fit.straight`), so the cable runs straight on to the face.
- Support, on the machine only: brackets onto a face of the machine behind the case (baseplate, plinth, table, frame or skid
  side, `MACHINE_MOUNT`, standoff 0.03 to 0.30 m), else a short post on the machine's base behind the case, its channel arm
  0.07 to 0.60 m long, its two bars at 0 and +0.12 m from the case's centre (clear of a 1.07 m deck). No case stands on its
  own post from the ground (gated).
- The frame: `ProcessUnit.box()` always holds the column beside the coupling-end shaft on the case's side (owner: "A: grow
  the frame"). This grows 19 shapes by one block on -x (the 25 failing sizes of the first pass, counted at every gated and
  constructor size). No post remains anywhere.
- `MotorDesign` no longer reads `terminalBox` for the case: `serviceAnchor` and the frame points stand at the drive end
  (`face - 0.5`), with the frame widths K-A gave, so no motor or generator shaft block moves for this. The anchor is only
  the fallback if the shaft-end search finds nothing; it finds a place on all 258 rotating shapes.

Measured: the new gate `EquipmentServicesTest.rotatingCasesStandAtTheShaftEndOnOneSideOfTheTrain` passes on all 258
rotating shapes facing north (every gated shape and every constructor size of the nine kinds): the case at the shaft end, on
the machine, lid out, data gland along the shaft, its cable's first cell beside the shaft block (in the coupling row on 255
of 258, one row back on 3 compressor sizes) and the way to the coupling face free.

### One train as built: motor (facing north) to OH2 pump (facing south), one shaft block

Plan, from above (one character column per cell; north up). M motor, P pump, S the shaft block, C a case, d its data gland,
f the motor's FE gland, # the one cable block both data glands land on, = the cable on to the DCS.

```
            west                        east
 z (north)
   .   .   [ M M M ] C<f      motor's case on the motor's +x (east), lid east, FE gland toward the motor's outboard end
   .   .   [ M M M ] C d
   .   .   [ . S . ] # = = =  the cable block beside the shaft block: motor's data from the north face, pump's from the south
   .   .   [ P P P ] C d
   .   .   [ P P P ] C        pump's case on the pump's -x (also east, the pump faces south), lid east, data toward the coupling
 z (south)
```

Elevation, looking west at the cases (the motor left, the pump right):

```
   1.4 m  +-----+         +-----+
          |  C  |d   #   d|  C  |       centre 1.2 m over the ground; the cable block at the glands' height,
   1.0 m  +--+--+         +--+--+       beside the shaft block (S below it at the shaft's height)
             |    [ S ]      |          each case on brackets or a short post on its own machine's base
   ======base======   ======base======
```

Both cases are on one side (left seen from the motor toward the pump). The jumper is one cable block; a tee from it runs
to the DCS. Phase 1 drawings, cell by cell: `tmp/case-placement/drawings/train-A-motor-pump` and `train-A-elevation`
(option C is this build).

### The cable between the two cases

- One cable block, two sockets (read: `LineLaying.handPlaced`, `ConduitLineBackend.socketsAt`). A hand-placed cable block
  binds every data port whose lead cell is that cell, each on its own face, after checking the combined leads
  (`LinePlacement.check`). Back to back, the driver's data gland points at the coupling from one side and the driven
  machine's from the other, so both endpoints land on opposite faces of the one cell. Not checked in a game (no GameTest
  run, per the brief).
- Where the two leads meet (measured: lead cell relative to the +z shaft block, north-facing): motors (1, 0, 0) on 45 of 60
  sizes, pumps (-1, 0, 0) on 18 of 22, generators (-1, 0, 0) on 45 of 86, steam turbines (1, 0, 0) on 11 of 34. Turned 180
  degrees, a driven machine's (-1, 0, 0) is the driver's (1, 0, 0): **the same cell, one cable block**.
- The leads differ in height where a shaft is high, since the case is always 1.2 m over its ground: steam turbines of 9.8 MW
  and up (lead 1 or 2 cells below the shaft block), compressors on foundations, large generators. There the cable climbs 1 or
  2 cells in the same column beside the shaft, still without crossing it. Where a case stands a column further out (the
  largest generators, the 0.25 and 0.6 m BB5 pumps, 3 centrifugal compressor sizes) it also jogs one or two cells across.
- Gearbox trains: no case on the gearbox. Its output shaft is one block over from its input, so the cable passes the gearbox
  with one jog (phase 1 drawing, train C).

### Feeds

- The baseplate route is gone (owner: "don't route the feed through the baseplate"). Every case's FE or instrument feed is
  the ordinary conduit `run()`: from the case's back, high on its FE side, behind, under or over the case to its target.
- Generator: the target is `unit.terminalBox`, the box S2 moves. On this branch the box is still on +x, so the feed runs over
  the machine to it. Once S2's change lands, the feed meets the box from the case's back on -x: on the turbo generator the
  box is under the drive end (zt1 = s1 - 0.06 L), so the feed drops from the case's back under the case into the box; on the
  small generator the box is at 0.3 L from the drive end, so the feed runs back along the -x side, about 0.3 L - 0.3 m, into
  the box's drive-end side. The case's position does not depend on the box.
- Steam turbine: the instrument feed runs to the governor housing (`serviceHousing`) by `run()`.
- Motor: unchanged (`run()` to its terminal box, on its +x, the case's side).

### Moved shaft and pipe blocks (measured; owner: "A: grow the frame")

Probe at every heading on every gated shape and constructor size of the nine kinds (1024 shape and heading pairs): every
shaft's free block and every nozzle's first pipe block relative to the placement origin, against the base commit ba0cf995e
(compiled in a scratch worktree, since removed). 50 blocks moved, at 18 sizes, all at NORTH or EAST, each by one block: the
frame grows on -x, so the origin moves one block at those headings. 76 pairs changed their box (19 shapes); every other
rotating size keeps its box and its blocks. A placed NORTH- or EAST-facing machine of these sizes refreshes with its shaft
and pipes one block over; its shaft line, coupling or pipes are laid again. The OH2 0.05 m pump has two gated forms; both
are listed.

| Kind | Size | Heading | Block | Old cell | New cell |
|---|---|---|---|---|---|
| GENERATOR | d 0.75 l 1.0 sup 0 P 0.75 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 0.75 l 1.0 sup 0 P 0.75 | EAST | shaft | -1,0,0 | -1,0,1 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | NORTH | shaft | 0,1,4 | 1,1,4 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 1,2,0 | 2,2,0 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 1,2,2 | 2,2,2 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 3,2,1 | 3,2,2 |
| PLUNGER_PUMP | d 1.0 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 1,2,1 | 1,2,2 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | shaft | 0,0,2 | 1,0,2 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 0,0,-1 | 1,0,-1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 0,2,0 | 1,2,0 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | shaft | -1,0,0 | -1,0,1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 2,0,0 | 2,0,1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 1,2,0 | 1,2,1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | shaft | 0,0,2 | 1,0,2 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 0,0,-1 | 1,0,-1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | NORTH | pipe BULK | 0,2,0 | 1,2,0 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | shaft | -1,0,0 | -1,0,1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 2,0,0 | 2,0,1 |
| PUMP | d 0.05 l 1.0 sup 0 P 0.0 | EAST | pipe BULK | 1,2,0 | 1,2,1 |
| GENERATOR | d 1.1 l 1.0 sup 0 P 1.1 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 1.1 l 1.0 sup 0 P 1.1 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 1.5 l 1.0 sup 0 P 1.5 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 1.5 l 1.0 sup 0 P 1.5 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 2.2 l 1.0 sup 0 P 2.2 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 2.2 l 1.0 sup 0 P 2.2 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 3.0 l 1.0 sup 0 P 3.0 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 3.0 l 1.0 sup 0 P 3.0 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 4.0 l 1.0 sup 0 P 4.0 | NORTH | shaft | 0,0,2 | 1,0,2 |
| GENERATOR | d 4.0 l 1.0 sup 0 P 4.0 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 5.5 l 1.0 sup 0 P 5.5 | NORTH | shaft | 0,0,3 | 1,0,3 |
| GENERATOR | d 5.5 l 1.0 sup 0 P 5.5 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 7.5 l 1.0 sup 0 P 7.5 | NORTH | shaft | 0,0,3 | 1,0,3 |
| GENERATOR | d 7.5 l 1.0 sup 0 P 7.5 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 11.0 l 1.0 sup 0 P 11.0 | NORTH | shaft | 0,0,3 | 1,0,3 |
| GENERATOR | d 11.0 l 1.0 sup 0 P 11.0 | EAST | shaft | -1,0,0 | -1,0,1 |
| GENERATOR | d 15.0 l 1.0 sup 0 P 15.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 15.0 l 1.0 sup 0 P 15.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 18.5 l 1.0 sup 0 P 18.5 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 18.5 l 1.0 sup 0 P 18.5 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 22.0 l 1.0 sup 0 P 22.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 22.0 l 1.0 sup 0 P 22.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 30.0 l 1.0 sup 0 P 30.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 30.0 l 1.0 sup 0 P 30.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 37.0 l 1.0 sup 0 P 37.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 37.0 l 1.0 sup 0 P 37.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 45.0 l 1.0 sup 0 P 45.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 45.0 l 1.0 sup 0 P 45.0 | EAST | shaft | -1,1,0 | -1,1,1 |
| GENERATOR | d 55.0 l 1.0 sup 0 P 55.0 | NORTH | shaft | 0,1,3 | 1,1,3 |
| GENERATOR | d 55.0 l 1.0 sup 0 P 55.0 | EAST | shaft | -1,1,0 | -1,1,1 |

### Layout table (`EquipmentLayoutGoldenTest`, `src/test/resources/compat/layouts/layouts.txt`; the owner approves at merge)

43 rows moved; none added or removed. Revisions: pump 4 -> 5, centrifugal compressor 3 -> 4, compressor 3 -> 4, motor and
generator 3 -> 4, steam turbine 4 -> 5, liquid ring and dry screw pumps 1 -> 2 (1 prints as "-"), plunger pump 2 -> 3.
Every placed structure of these kinds refreshes. The pipes column (NORTH) moves only on the plunger pump of 1.0 and the
1 x 2 x 2 OH2 of 0.05 m (the -x growth). Three steam turbine rows go back to their cell digest from before K-A (no post).

Rows whose cells moved (31):

| Shape | Box | Shell, interior | Cell digest | Pipes (NORTH) | Terminal | Revision |
|---|---|---|---|---|---|---|
| PUMP 0.05 x 1.0, support 0 | 3 3 2 | 10 interior 0 | ef66371a39cb7049 -> 19c13fa5d6df9cb | 1,1,-1 1,3,0 | - | 4 -> 5 |
| PUMP 0.35 x 1.0, support 0 | 3 3 4 | 22 interior 0 | 859443b30924bd85 -> a83b91964c1f9057 | 1,1,-1 1,3,1 | - | 4 -> 5 |
| COMPRESSOR 0.15 x 2.0, support 1 | 7 4 4 | 51 interior 0 -> 52 interior 0 | cf44cfbad40498ea -> 28c50fb6f496bd4a | 3,4,2 3,0,-1 | - | 3 -> 4 |
| CENTRIFUGAL_COMPRESSOR 0.3 x 2.0, support 0 | 3 2 6 | 22 interior 0 | 81de5e25b226c008 -> 56700a6194b4164a | 1,2,1 1,2,3 | - | 3 -> 4 |
| CENTRIFUGAL_COMPRESSOR 0.9 x 2.0, support 0 | 5 4 7 | 62 interior 1 -> 61 interior 1 | 4760a302a5b45688 -> c84a0712d13a878d | 2,4,2 2,4,4 | - | 3 -> 4 |
| CENTRIFUGAL_COMPRESSOR 1.5 x 2.0, support 0 | 5 5 8 | 101 interior 3 | a9620151145ff38e -> 8886688de559069b | 2,5,2 2,5,4 | - | 3 -> 4 |
| STEAM_TURBINE 0.3 x 1.0, support 0, P 449.99999999999994 | 2 3 3 | 9 interior 0 -> 10 interior 0 | 558a52193b516a7e -> 3dd29b708b0f706c | 2,1,1 0,3,1 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 45000.0 | 6 7 8 | 183 interior 3 -> 181 interior 3 | a2844b7c3acf4423 -> c4e895d8e981ff52 | 6,4,3 2,7,5 | - | 4 -> 5 |
| MOTOR 0.75 x 1.0, support 0, P 0.75 | 2 2 2 | 5 interior 0 -> 4 interior 0 | 6752b1fbb81b5d6f -> 550de7c8c6a1e2f |  | 1,1,1 | 3 -> 4 |
| MOTOR 10000.0 x 1.0, support 0, P 10000.0 | 5 4 5 | 65 interior 3 -> 64 interior 3 | 32321e575a15288d -> 7363995523bfbfea |  | 4,1,2 -> 3,1,4 | 3 -> 4 |
| MOTOR 20000.0 x 1.0, support 0, P 20000.0 | 5 5 6 | 107 interior 3 -> 110 interior 3 | 711e3f4049a2a07d -> 5258dbb60e95ade9 |  | 4,1,2 -> 4,1,5 | 3 -> 4 |
| GENERATOR 0.75 x 1.0, support 0, P 0.75 | 2 2 2 -> 3 2 2 | 5 interior 0 -> 4 interior 0 | 6752b1fbb81b5d6f -> 608b7966c66faa3e |  | 1,1,1 -> 0,1,1 | 3 -> 4 |
| GENERATOR 200000.0 x 1.0, support 0, P 200000.0 | 7 8 9 | 297 interior 64 -> 301 interior 58 | 50dbd992842d059f -> 15b4a5524d8bfa34 |  | 6,1,4 -> 2,1,8 | 3 -> 4 |
| GENERATOR 400000.0 x 1.0, support 0, P 400000.0 | 8 8 11 | 402 interior 104 -> 406 interior 101 | b6992a19053a523 -> 492cc509941510e0 |  | 7,1,4 -> 0,1,10 | 3 -> 4 |
| LIQUID_RING_PUMP 1.0 x 1.0, support 0 | 3 4 5 | 23 interior 0 -> 24 interior 0 | 88fc7440eb4c7f2d -> 1d2370cd2adccfe8 | 1,4,1 1,3,3 | - | - -> 2 |
| LIQUID_RING_PUMP 3.0 x 1.0, support 0 | 3 4 6 | 42 interior 0 -> 43 interior 0 | bace510b468bdcea -> ce407786f9a710de | 1,4,1 1,3,3 | - | - -> 2 |
| DRY_SCREW_PUMP 1.0 x 1.0, support 0 | 3 2 5 | 20 interior 0 -> 21 interior 0 | 3f9e534e9f25f3f9 -> 73d2da16570ed63c | 1,2,1 1,2,3 | - | - -> 2 |
| DRY_SCREW_PUMP 3.0 x 1.0, support 0 | 3 3 5 | 22 interior 0 -> 23 interior 0 | 7c8e722b7b8c68fa -> 4c83a78b864fcb8f | 1,3,1 1,3,3 | - | - -> 2 |
| PLUNGER_PUMP 1.0 x 1.0, support 0 | 2 2 4 -> 3 2 4 | 16 interior 0 -> 17 interior 0 | a102323ca88c56da -> 3f9d4df39e03a879 | 1,2,0 1,2,2 -> 2,2,0 2,2,2 | - | 2 -> 3 |
| LIQUID_RING_PUMP 1.0 x 2.0, support 0 | 3 4 5 | 23 interior 0 -> 24 interior 0 | 88fc7440eb4c7f2d -> 1d2370cd2adccfe8 | 1,4,1 1,3,3 | - | - -> 2 |
| LIQUID_RING_PUMP 3.0 x 2.0, support 0 | 3 4 6 | 42 interior 0 -> 43 interior 0 | bace510b468bdcea -> ce407786f9a710de | 1,4,1 1,3,3 | - | - -> 2 |
| PLUNGER_PUMP 2.0 x 1.0, support 0 | 3 3 4 | 21 interior 0 -> 22 interior 0 | d3d73305cfaf9df8 -> d51711aae477385a | 2,2,0 2,2,2 | - | 2 -> 3 |
| PUMP 0.05 x 1.0, support 0 | 3 3 5 | 29 interior 0 -> 30 interior 0 | 2293f7662986c21d -> 2448fe0fea0d7e38 | 1,3,3 1,3,2 | - | 4 -> 5 |
| PUMP 0.25 x 1.0, support 0 | 3 3 7 | 44 interior 0 | 3185755e3d7dd97d -> f593af79331268df | 1,3,4 1,3,2 | - | 4 -> 5 |
| PUMP 0.05 x 1.0, support 0 | 1 2 2 -> 2 2 2 | 4 interior 0 -> 5 interior 0 | 3f84f388481dcbe9 -> a2e2869e9366b4fa | 0,0,-1 0,2,0 -> 1,0,-1 1,2,0 | - | 4 -> 5 |
| PUMP 0.05 x 1.0, support 0 | 1 2 2 -> 2 2 2 | 4 interior 0 -> 5 interior 0 | 3f84f388481dcbe9 -> a2e2869e9366b4fa | 0,0,-1 0,2,0 -> 1,0,-1 1,2,0 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 300000.0 | 7 8 24 | 592 interior 6 -> 588 interior 6 | 47866a03f98ffc6e -> 34f7f9e07685ebbe | 6,4,4 3,7,21 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 150000.0 | 6 8 12 | 264 interior 2 -> 262 interior 2 | afa725b004d5411 -> 78b90c886d871c30 | 6,4,2 2,6,9 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 80000.0 | 5 8 16 | 373 interior 6 -> 371 interior 6 | e0dd0f06c699c361 -> 4f2a91cbc12d05c0 | 5,4,3 2,6,13 | - | 4 -> 5 |
| GENERATOR 10000.0 x 1.0, support 0, P 10000.0 | 5 4 5 | 65 interior 3 -> 65 interior 2 | 32321e575a15288d -> a321ae2c7b09c87a |  | 4,1,2 -> 1,1,4 | 3 -> 4 |
| GENERATOR 20000.0 x 1.0, support 0, P 20000.0 | 5 5 6 | 107 interior 3 -> 111 interior 2 | 711e3f4049a2a07d -> ff46dfecda2bf1f9 |  | 4,1,2 -> 0,1,5 | 3 -> 4 |

Rows that changed only their revision or terminal (12):

| Shape | Box | Shell, interior | Cell digest | Pipes (NORTH) | Terminal | Revision |
|---|---|---|---|---|---|---|
| PUMP 0.6 x 1.0, support 0 | 3 3 5 | 32 interior 0 | same | 0,3,2 2,3,2 | - | 4 -> 5 |
| COMPRESSOR 0.65 x 2.0, support 3 | 9 7 5 | 141 interior 0 | same | 4,7,2 4,1,-1 | - | 3 -> 4 |
| COMPRESSOR 1.2 x 2.0, support 3 | 13 9 7 | 265 interior 1 | same | 6,9,4 6,1,-1 | - | 3 -> 4 |
| STEAM_TURBINE 1.6 x 1.0, support 0, P 12800.0 | 4 5 6 | 66 interior 0 | same | 4,3,2 1,5,3 | - | 4 -> 5 |
| LIQUID_RING_PUMP 4.0 x 1.0, support 0 | 3 4 6 | 52 interior 0 | same | 1,4,1 1,3,3 | - | - -> 2 |
| DRY_SCREW_PUMP 4.0 x 1.0, support 0 | 3 3 5 | 28 interior 0 | same | 1,3,1 1,3,3 | - | - -> 2 |
| PLUNGER_PUMP 3.0 x 1.0, support 0 | 4 3 4 | 30 interior 0 | same | 3,2,0 3,2,3 | - | 2 -> 3 |
| PLUNGER_PUMP 4.0 x 1.0, support 0 | 4 3 5 | 46 interior 0 | same | 3,2,0 3,2,4 | - | 2 -> 3 |
| PUMP 0.6 x 1.0, support 0 | 3 4 9 | 95 interior 0 | same | 1,4,6 1,4,2 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 63000.0 | 6 8 14 | 303 interior 3 | same | 6,4,3 2,6,11 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 63000.0 | 5 7 10 | 225 interior 10 | same | 2,7,3 2,7,6 | - | 4 -> 5 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 150000.0 | 7 8 10 | 306 interior 38 | same | 3,8,5 3,7,7 | - | 4 -> 5 |

## 5. Renders (seen; git-ignored)

- `tools/equipment-drawings/update.ps1 -Only` the 15 scenes (pumps OH2, BB5 largest, plunger, liquid ring, dry screw;
  reciprocating and centrifugal compressors; gearbox; motors small and large; generators small and turbo; steam turbine; gas
  turbine; combustion engine): before `tmp/equipment-drawings/cp-before/`, after `tmp/equipment-drawings/cp-after/`.
- Textured views with the default paint, 12 scenes from the case's side and the coupling end: `tmp/case-placement/tex-before/`,
  `tex-after/`; the side-by-side sheet `tmp/case-placement/before-after.png`. Seen: every case at the coupling end beside the
  guard, on the machine; no post from the ground; the plunger, liquid ring and dry screw pumps have a case now. The turbo
  generator's case is hidden behind the coupling guard and the base in that view.
- Gearbox, gas turbine and combustion engine: no change.

## 6. Tests (measured)

- Selection: `node tools/merge-lane/affected.mjs select --since ba0cf995e` after `testClasses compileFluidGameTestJava`:
  `test` 395 of 684 classes, `holdGates` 5 of 11, `equipmentGates` 39 of 39, `columnGates` none. `LanguageFilesTest` and
  `UnitTextTest` left out (translation commit). The GameTests are due (a design file changed) and were not run, per the brief.
- Run with `-PlaneTests` and `tools/merge-lane/record.init.gradle`, `--max-workers=4`: `test` 2510 of 2510 pass (394 classes),
  `holdGates` 57 of 57, `equipmentGates` 376 of 376 (38 classes), after the layout table was rewritten.
- Changed tests: `EquipmentServicesTest.standardCase` reads the data gland's side from the place (mirrored cases); new
  `rotatingCasesStandAtTheShaftEndOnOneSideOfTheTrain` (all 258 rotating shapes, above). `EquipmentLayoutGoldenTest`: the
  table rewritten (section 4).
- Probes (compiled classes, not committed; sources in `tmp/case-placement/probe-src/`): the placement probe (258 of 258), the
  moved-block probe against ba0cf995e, the lead-offset probe.

## 7. Open and follow-ups

- In a game: laying the one cable block between two machines' glands, and the generator feed once S2's box lands. Nothing
  here was seen in a client.
- The leads of a train meet in one cell only where both machines' shafts stand at the same height over their own ground;
  with a high shaft (turbines of 9.8 MW and up, compressors on foundations) the cable climbs 1 or 2 cells beside the shaft.
- `MotorDesign.serviceAnchor` is now only a fallback the search never needs on the current sizes; it can go once S2's
  generator work settles.

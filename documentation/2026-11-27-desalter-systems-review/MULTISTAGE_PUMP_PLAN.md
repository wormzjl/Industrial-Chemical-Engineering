# A multistage centrifugal pump: plan

Owner, 2026-11-27: "afterwards there needs to be a 20MPa pump for hydrotreating"; then "do both, and the multistage
pump only need addition of new model (maybe some different back model perhaps)". "Both": the charge pump at the
present limit now (on the build branch), and this pump.

Status: a plan, not built. Every figure is labelled read (in the code of the build branch
`claude/port-lines-and-desalter-unit-211126`), computed, or proposed.

## 1. What exists (read)

- **The law** (`science/machine/CentrifugalPump`): one rated point (flow, head, efficiency, speed), one curve shape,
  the affinity laws. Nothing in it knows a stage or a pressure limit. A multistage pump is the same law at a higher
  rated head.
- **The limit, in three places**:
  - `FlowControl.Pump.MAXIMUM_ADDED_PRESSURE = 2e6` Pa, "the largest rise a pump's controls take, for the reference
    fluid"; used by the device screen's field and by `FluidNetwork`'s validation of a mover's settings;
  - `Limit.PUMP_HEAD`, a MUST of the sheet's pump sizer built from that constant (204.5 m);
  - `PumpDesign.MAX_HEAD = 300` m, the casing design's range (`checkDuty`, the constructor's head stepper).
- **The model** (`science/equipment/PumpDesign`): two casings by discharge size, API 610 OH2 up to 0.4 m and BB2
  above (`variant` gives ".split"). One impeller, `D = 60/(π n) √(2 g H)`: 0.41 m for 204 m at 2 950 rpm, and
  1.34 m for the charge pump's 204 m at 900 rpm (computed).
- **Saved**: a pump's duty holds flow, head, poles and base speed. No stage count.
- **The other high-pressure pump**: the plunger pump, a catalogue of four models of 3, 10, 30 and 100 m³/h with a
  relief rise of 25 MPa. A hydrotreater's charge is several hundred m³/h, above its largest model.
- **Motors**: rated outputs to 20 MW.

## 2. Physics, simplified

A centrifugal stage gives a head set by its impeller's tip speed; a real single stage gives about 150 to 250 m at
2-pole speed. More head is more stages on one shaft: the heads add, the flow is one, the efficiency is that of a
stage, the NPSH is the first stage's. API 610 calls the between-bearings multistage forms BB3 (axially split) and
BB5 (barrel, the high-pressure form used for hydrotreater charge). 20 MPa on a 750 kg/m³ feed is 2 720 m: 14 stages
of about 200 m (computed).

At the process level this is the present law with `H_r` up to that figure. So the owner's reading holds: the work is
a model and the limits, not a new law.

## 3. Proposal

- **Stages are derived, not saved** (proposed): `stages = ceil(H_r / STAGE_HEAD)`, with `STAGE_HEAD` the present
  single-stage limit (204.5 m at water reference, so today's pumps stay single-stage and no saved shape changes).
  No new shape field, no format number.
- **Limits** (proposed): one constant for the top in place of 2 MPa in the three places of section 1; `MAX_HEAD`
  follows it. The figure is open: the setting is the rise for the reference fluid, scaled by the pumped fluid's
  density, so a top of 25 MPa at water reference (the plunger pump's relief rise) gives only 18.75 MPa on a
  750 kg/m³ feed (computed). 20 MPa on a 700 kg/m³ feed needs about 28.6 MPa at water reference; 30 MPa is the
  round figure (computed; the inventory confirms the rule first).
- **Model** (proposed): a third casing form in `PumpDesign` for `stages > 1`: a BB5 barrel between bearings, its
  length growing by the stage count, each impeller from `H_r / stages`; suction and discharge on top at the two
  ends; the same baseplate, plinth and shaft end as the BB2. Variant key ".barrel".
- **Sizer and screens**: the sizer's design point allowed to the new limit; a "stages" line on the datasheet and
  the sizing page; the constructor's head stepper over the new range.
- **Uses**: the test world's charge pump as a two-stage pump with its 20 % spare (212.3 m, computed by the build
  thread), in place of the pump at the head limit; a hydrotreater charge case as the design gate (several hundred
  m³/h at 20 MPa).

## 4. Work packages

- **M0, inventory (read only)**: every reader of the three limits and of `PumpDesign`'s two forms; the tests and
  goldens that pin a pump's shape, datasheet, curve or limit (`LimitTest`, `MachineRpmDesignTest`, `SizingPageTest`,
  `CrudeUnitSampleTest`, `EquipmentShapeCompatTest`, `ProcessUnitTest`, the layout goldens); what the device screen
  and `FluidNetwork` validate; whether any saved image holds a head over 300 m. Stop points named there.
- **M1, the limits**: the one constant; the sizer's MUST; the range. Gate: a pump rated 2 720 m solves in an island
  and holds its curve; every existing pump's result is unchanged (no reference moves).
- **M2, the model**: the barrel form, read with `models-and-sfx` and `rules/equipment.md`; the nozzle-room, deck and
  free-block gates for its sizes; layout goldens for the new sizes only. Software renders for the owner's look.
- **M3, sizer and screens**: the stages line, the stepper, the pump curve page.
- **M4, uses**: the charge pump with 20 % spare; the hydrotreater charge case as a headless gate.

## 5. Open, for the owner

- The look: BB5 barrel (proposed) or BB3 axially split.
- The head per stage (proposed: the present limit) and the top (proposed: 25 MPa).
- Whether it is built on the port-line branch as a further package, or as a batch of its own after that merge.
- "A different back model": read here as a different underlying model. The law needs none; say so if it meant the
  back of the 3D model.

## 5a. After the inventory (2026-11-27)

The build thread's read (its worktree's `tmp/wp7-inventory/INVENTORY.md`) corrects sections 1 to 5:

- **"Three places" is wrong.** A casing has two limits: `PumpDesign.MAX_HEAD`, 300 m on the rated head, and the
  sizer's MUST, the bare in-line pump's 2 MPa turned into 204.5 m and compared with the design head (read by the
  parent). The 2 MPa constant itself bounds only the bare pump (the build thread's read; proven only by the later
  gate, a casing rated 2,720 m in an island).
- **The charge pump needs no second stage.** With its 20 % spare its rated head is 194.1 m, one stage under any
  stage head on the table. Only the sizer's MUST refuses it. So section 3's "two-stage" use and M4's first half are
  withdrawn: the sizer's limit is put on the casing's own range, and the charge pump goes to 19.5 bar, first
  (`tmp/port-lines-briefs/WP7-1.md`). The test world will show no barrel pump.
- **"14 stages" is wrong.** It used the design head. 300 m³/h at 20 MPa on 750 kg/m³ is 2,411 m rated.
- **The top is a head**: 3,000 m (20.6 MPa on 700 kg/m³, 22.1 MPa on 750). Kept by the parent, for the owner's veto.
- **The stage head is 300 m**, today's casing top, not 204.5 m: a casing of 205 to 300 m can be built today and
  must not become a barrel. 2,411 m is then 9 stages of 268 m (computed). Kept, for veto.
- **Unchanged, for veto**: the bare in-line pump's 2 MPa; Auto's plunger choice at 204.5 m for flows up to
  100 m³/h; the 20 MW motor table (it refuses the largest bore at the top head); the datasheet's water-basis power.
- **Open, the owner's**: the speed of a multistage pump. The sizer's NPSH rule gives 900 to 1,200 rpm and an
  impeller of about 1.0 m a stage; a real barrel pump runs at 2-pole speed, about 0.4 m a stage, and its suction
  must then give about 10 m of NPSH (a booster or a pressurised drum). And the look, BB5 or BB3, on renders.
- Then: M1b the range and the stages, M2 the barrel, M3 the sizer and screens, M4b the hydrotreater charge case.

## 5b. The owner's choice of speed, and the form (2026-11-27)

- **Speed, the owner: "2-pole speed".** A pump of more than one stage is built at 2-pole speed; one stage keeps the
  NPSH speed rule (decision D21). The suction must then give the law's NPSH3 at that speed: about 10 m in the
  0.25 m bore (computed), more in a larger bore (a table is asked of the build thread).
- **Form: BB5, not an open choice.** `2026-11-03-rotating-machinery/PUMP_TYPES_REVIEW.md` already holds the casing
  rule the owner's BB2 pick rests on: a flammable liquid above 100 bar takes a radially split casing, and the BB5
  barrel is the hydrotreater charge pump. The axially split BB3 is out by it. The owner judges the look on renders.
- **Order** (`tmp/port-lines-briefs/WP7-2.md`): the law's gate first, in a test only (a casing rated 2,411 m in an
  island at 20 MPa); then the range, the stages, the speed and the barrel in one commit; then renders, and a stop
  for the owner. The sizing page's stages line and the hydrotreater sheet case follow as step 3.

## 5c. The barrel's look: the owner's verdict, references and cues (2026-11-27)

The owner on the build thread's first barrel: "model looks too bare you have to do it by youself", then "find some
good reference first". The bare look was the parent's brief (a plain barrel, no seal pots), not the builder's. The
parent builds the model's look itself, from these references (viewed by the parent in the browser; nothing copied).

References:
- Sulzer CP, volute-style barrel pump (BB5), product render:
  https://www.sulzer.com/en/shared/products/cp-horizontal-radially-split-multistage-barrel-pump
- Sulzer GSG, diffuser-style barrel pump (BB5), product render:
  https://www.sulzer.com/en/shared/products/gsg-diffuser-style-barrel-pump
- Flowserve Byron Jackson HDO/HSO double case (BB5), product render:
  https://flowserve.com/products/products-catalog/pumps/between-bearings-pumps/horizontal-multistage-double-case-hdo-hso
- KSB CHTR barrel pull-out pump (BB5), product render: https://ksb.com/en-za/lc/C38A
- A real package in a dealer's yard, 25 photographs (Byron Jackson P-HDB on its skid, with its lube and seal
  auxiliaries): https://inventory.powerzone.com/item/56151/search/filters

Cues, seen on all four makers' pumps:
1. A thick barrel in two or three diameters: a wide head flange at the discharge end, the body, a reduced neck at
   the other end.
2. The head's closure: a ring of 12 to 20 large studs with tall nuts, standing proud of the head's face. It is the
   pump's signature and has a silhouette, so it is geometry, not only a sprite.
3. Two top nozzles on tall forged necks with very thick high-pressure flanges, side by side near the middle (CP,
   HDO) or one towards each end (GSG, CHTR).
4. Four blocky centreline feet with gussets at the shaft's height.
5. An external balance line: a small-bore pipe with flanged joints from the head's end, over the barrel, to the
   suction.
6. Small flanged drain stubs under the barrel; a lifting eye on the head.
7. At each end a stepped seal chamber with its own stud ring, then a bearing housing (the thrust end's larger),
   with small instrument blocks; a keyed shaft end.

Cues of the installed package (the yard photographs):
8. The barrel on a tall fabricated box pedestal with tall gusseted supports under its feet; nameplates on it.
9. Drain piping with hand valves along the base; a duplex filter on the pedestal's front.
10. Seal reservoirs (two upright pots) on a stand beside the pump; a lube oil cooler and its small piping to both
    bearing housings; a flat skid with a drain rim.

## 6. Ruled out

- A mechanistic pump (the owner's pump model rule): no per-stage hydraulics, no balance drum, no thrust.
- Pumps in series as the answer: it needs two machines, two drives and a line between, where a real plant buys one.

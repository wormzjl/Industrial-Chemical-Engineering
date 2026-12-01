# Rotating equipment and its textures: review

Owner, 2026-12-01: "review the rotating equipment and textures". Batch branch at e4a8582eb, after the dedicated textures
(`TEXTURE_FAMILIES_REVIEW.md`) merged.

Reviewed: 22 scenes rendered with the game's sprites and the default paint (`textured.py --paint`):
- pumps: OH2 smallest/largest, BB2, BB5 largest, plunger, liquid ring, dry screw, inline;
- compressors: reciprocating, centrifugal, inline;
- gearbox, motors small and large, generators small and turbo;
- steam turbine (single and 300 MW tandem), gas turbines (industrial 15 MW, heavy-duty 130 MW), engines 2 and 15 MW.

Each was read against its family's cues in `.claude/skills/models-and-sfx/references/model-cues.md`. Sheets in
`tmp/equipment-visuals/` (git-ignored): `rotating-pumps.png`, `rotating-machines.png`, `rotating-drivers.png`,
`rotating-zoom.png`, `rotating-sprites.png`.

Labels:
- *seen*: in the renders;
- *read*: in the code;
- *candidate*: not verified.

## Findings, ranked by how much each fix helps

| # | Finding | Basis | Proposed fix |
|---|---|---|---|
| R1 | Feature sprites tile by the metre, so their features repeat across every face like wallpaper. The gearbox casing's bolted cover and ribs come back each metre on all sides and the top, and read as carved stone. The compressor frame's bolted cover repeats; the valve body's flow arrows repeat every half metre; the generator panel's louvres and warning label repeat on every panel. | seen; read (`GEARBOX_CASING`, `COMPRESSOR_FRAME`, `VALVE_BODY`, `GENERATOR_PANEL` are period-1 tiled 64 px sprites with features drawn in) | Tiled sprites carry only the finish (cast grain, fine ribs). Features are placed once per part where the real one has them: an inspection cover on the gearbox top, one arrow per valve body, one label per generator. Use a fitted face, a band or a relief decal, as the strainer pot's arrow and the valve caps already are. Check the other new family sprites (cabinet, transformer, conveyor, fan housing, burner) for the same. |
| R2 | The centrifugal compressor reads as a horizontal tank on a skid: a smooth cylinder, a flat bolted end cover, two plain nozzles (the cues' "smooth body reads as a tank"). | seen | A barrel compressor's cues: a heavy stepped barrel with thick end-cover flanges; bearing housings with oil lines and dry-gas-seal housings bolted to each end; large nozzles with their flanges; the coupling guard to the driver; the seal gas panel and lube oil console beside it. A horizontally split casing would show a bolted flange row. Its own cast sprite (finish only, per R1). |
| R3 | The generators show black windows. The small generator's frame is covered with dark louvre panels; the turbo generator's stator has dark bands, and its top cooler and exciter carry the same panels. The yellow lightning label repeats on every panel. The generator cue says "No black windows". | seen; read (`GENERATOR_PANEL` sprite) | A generator frame with ribs or fins (finish only); louvres only at the cooler's air ends; one HV warning label on the terminal box. The turbo stator as one long cylinder with dished end shields, without bands. |
| R4 | The `PUMP_BB2` drawing scene uses a 0.4 m discharge, which is an OH2, so no real BB2 is reviewed or rendered. | read (pump shafts review F1) | Set the scene to 0.45 m or more; review the BB2 then. |
| R5 | The dry screw vacuum pump has no discharge silencer. The cue: "a long finned or ribbed rotor casing, a gear end, a silencer on the discharge". | seen; read (no silencer in `VacuumPumpDesign`) | A vertical silencer on the discharge, its outlet on top. |
| R6 | The industrial gas turbine package is drawn open (casing, combustors and filter house on legs). The cue asks for an enclosure with louvre bars and roof vent fans. | seen; candidate (an earlier owner decision may have chosen it open; not checked) | Check the prime mover batch's decisions. If none chose it open: an enclosure with louvres, roof fans and doors. |
| R7 | The gearbox reads as a box: no fins or breather visible; the input and output guards are on one face. | seen; candidate (re-judge after R1) | The cue's split casing with fins and a breather; shafts at different heights or sides. |

## Outcomes

- R1, R3, R7: built by S2 (`ROTATING_TEXTURES_REVIEW.md`), merged 2026-12-01.
- The service cases (owner, on this review): at the shaft end, on the machine, by S1 (`CASE_PLACEMENT_REVIEW.md`), merged 2026-12-01.
- R3 again: the owner rejected S2's generators; rebuilt from references in the main thread (`GENERATOR_LOOK_REVIEW.md`).
- R6: dropped, the owner chose exposed gas turbines (batch 2026-11-21-gas-turbine-model).
- R2, R4, R5: S3 stopped; to be built from references in the main thread.

## Passing (seen)

The motors (finned frame, fan cowl grille, terminal box; the large motor's top-hat cooler), the steam turbines (split
flange row, steam chest, trip valve; the tandem's LP hood wider than the MP), the engines (inclined banks, beveled head
covers, end radiator with fans, two fans on the larger set), the liquid ring pump (separator beside a short fat ring
housing), the plunger pump, the reciprocating compressor and the inline movers.

## Notes, not fixes

- The tall concrete plinths under 1.5 m shafts stay by the owner's choice on the pump shafts (only the 50 mm OH2 drops).
- All machines take the one body paint; the owner chose dedicated textures over colour.
- Not seen in a game client.

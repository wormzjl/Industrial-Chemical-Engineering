# Alarm sound review (2026-12-06)

Each alarm beacon chooses its horn's sound on its own screen, from eight, with a preview. The work was ported from the plant-monitor branch `claude/admiring-lamarr-7dbc96`, commit `3635ce3e5`. That branch will not merge, because Codex rebuilt the DCS GUI in the meantime. The owner still wants this job (2026-12-06: "Alarm sounds, selectable in alarm's GUI").

## What the player sees

- The beacon's screen has a **Sound** group between Input and Status. It lists eight sounds with a lamp each: Console beeper, Evacuation sweep (DIN), Slow whoop, Intermittent tone, Workshop alarm, Motor siren, Crane buzzer, Alarm bell.
- A press plays the sound once on that client, at volume 0.6, as a preview. An editor's press also chooses it. The choice shows amber until Apply's answer, then green. A reader can listen but cannot choose.
- While the alarm is active, the horn plays the chosen sound as a loop, heard to 48 blocks. Beacons with the same sound merge in the loop budget. Beacons with different sounds play both.
- A new beacon, or one saved before this change, plays the motor siren. The old hi-lo horn (`alarm_horn`) is gone.

The owner made these choices on 2026-12-04, recorded in `documentation/2026-12-04-owner-jobs/README.md` on the plant-monitor branch: the sound is chosen per beacon and saved in its settings; the list of eight; the motor siren as the default; the old horn leaves. The four recordings are CC0 Freesound clips. Their authors, ids, URLs and cuts are in `tools/process-sounds/README.md`.

## Code

- `runtime/control/AlarmSound`: the eight sounds, saved by name. `named` reads an unknown or missing name as `MOTOR_SIREN`.
- `AlarmSettings.sound`: appended to the settings. It is written only when not `MOTOR_SIREN`. A missing value reads as `MOTOR_SIREN`. Corpus image: `compat/control/control-7-alarm-sound.snbt`. The control store format stays 7.
- `alarm_edit` carries the settings, so it carries the sound too. The edit is queued as an engine event and applied at the cadence, like any other settings edit (`ControlAlarms.applyEdits`).
- `AlarmBeaconBlockEntity.show`: the control service copies the beacon's sound into its block entity at the cadence. The update tag carries it to clients as `Sound` (by name). The block entity never saves it.
- `client/AlarmBeaconSounds`: one budget kind per sound (`alarm_<key>`). `ModBlocks.ALARM_SOUNDS` registers the eight fixed-range events (48 blocks).
- `AlarmColumns`, `AlarmBeaconScreen`: the Sound group and the preview. The preview stops at the next press and when the screen closes.
- `kit/Column`: in a channel list, a channel's own colour now wins over the accent of a selected channel, so the chosen sound shows amber while it waits for Apply. This applies to every channel list. Only the beacon sets a colour on a selected channel.

## Merged by hand on this branch

- `sounds.json`: Codex's audio pass gave `alarm_horn` an `attenuation_distance` of 48. Each of the eight new entries has the same value.
- `client/fx/sound/SoundBudget` (Codex's radius table, added after the split): `alarm_horn` at 48 became one 48-block entry for each `AlarmSound` asset. `FxSoundsTest` checks all eight. Without this change, the budget would have held the new loops to 16 blocks while their assets say 48, and `FxSoundsTest` would fail.
- Protocol: `icheme-40`. The brief reserved `icheme-38`, but the batch branch had already used `icheme-38` (the Multitool rack preference) and `icheme-39` (Codex's wall field drops). The parent session was told at once.
- `FORMATS.md`: a sentence at the end of the control store row; an `icheme-40` paragraph; the registrar rows moved to `icheme-40`.
- `en_us.json`: the Sound labels and the eight subtitles only. The keys from the other branch's notes and sensor descriptions stay out.

## Renders

`GuiPrototypes` gains `alarm-beacon-sound-464x254` and `alarm-beacon-sound-320x240`. Each shows the screen at its real height, min(300, window − 8): first at the top, then scrolled to the Sound group (`-Dfocus=Sound`). The existing sheets `alarm-beacon` and `alarm-beacon-sound` show the full column. Both themes. The sheets were sent to the owner. They are not stored here (images stay out of `documentation/`).

Run from the worktree root, after `testClasses`, with Gson 2.10.1 on the class path:

```bash
java -Duser.language=en -Djava.awt.headless=true -Donly=alarm-beacon -Dfocus=Sound -cp "build/classes/java/main;build/classes/java/test;build/resources/main;<gson-2.10.1.jar>" tools/heat-gui-renders/GuiPrototypes.java src/main/resources/assets/icheme/lang/en_us.json tmp/alarm-port/renders
```

## Tests

Selection: `node tools/merge-lane/affected.mjs select --since 39dec1673` on `d49371afc`. It printed no FULL line. `LanguageFilesTest` and `UnitTextTest` were left out because they wait for the translation commit. The `kit/Column` change reaches many classes, so the pick is large.

- `test`: 403 classes, 2405 tests, 1 failure. The failure is `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, the known one that waits for the translation commit.
- `holdGates`: 50 tests pass. `equipmentGates`: 151 tests pass. `columnGates` and `fluidSolverRegression`: nothing selected.
- GameTest `alarm-beacon` (`AlarmBeaconGameTests`), run by batch name: 1 of 1 passes.
- Select also printed "campaign due" (`AlarmSettings` changed). No campaign was run: neither the brief nor AGENTS.md calls for one in a thread. The final lane decides.

## Calls open to the owner's veto

- From the earlier thread: the sound is saved in the alarm's settings (not in a field of its own); the preview plays at 0.6.
- From this port: `icheme-40` instead of the reserved `icheme-38`; the eight entries keep the 48-block `attenuation_distance` in `sounds.json`.

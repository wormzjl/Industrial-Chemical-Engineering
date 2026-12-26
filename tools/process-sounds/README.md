# Process sounds

Purpose: authors the mod's original process loops in `assets/icheme/sounds/`: `flare_roar.ogg` and `flare_pilot.ogg` (an elevated flare), `burner_roar.ogg` (a still's pressure-jet burner, a fired heater's burners), `fire_draught.ogg` (a still's solid-fuel firebox), `pot_boil.ogg` (a boiling still pot, a kettle's pool), and for the plant's other sources (`PROCESS_SOUNDS_REVIEW.md`, table 1) `valve_gas.ogg` (a gas or steam valve's and a vent's hiss), `fan_whoosh.ogg` (axial fans), `water_fall.ogg` (falling water at a tower's inlets), `gear_whine.ogg` (a gearbox) and the one-shot `pipe_knock.ogg` (a water hammer). `valve_candidates.py` made the owner's liquid valve picks of 2026-11-10: `valve_liquid.ogg` (candidate L1, a plain liquid valve's rush), `pump_cavitation.ogg` (L2, a cavitating valve and a cavitating pump) and `valve_flashing.ogg` (F1, a flashing valve's hiss and plug rattle). Authoring only; nothing here runs in the mod.

Batch: `documentation/2026-11-10-custom-shader-system/` (W7, decision X8 A: synthesised loops, no recordings).

## How the loops are made

The `tools/machine-sounds/` route: periodic tones whose cycles fit the loop exactly, noise shaped in the frequency domain over the whole loop (so it is periodic and the loop has no seam), and short bursts that wrap round the loop's end. Level envelopes are smooth periodic noise too. Mono 24 kHz Ogg Vorbis, 4 s. No recordings, samples or external audio.

- Flare roar: broadband combustion noise, most of its energy from 40 to 400 Hz (a lift near 110 Hz), a slow irregular flutter in level (0.5 to 2 a second), and a faint jet hiss about 3.5 kHz on top.
- Flare pilot: the pilots' gas hiss, a steady 2 to 6 kHz band, at a third of the others' RMS.
- Burner roar: combustion roar from 80 to 600 Hz (a lift near 250 Hz), the combustion-air fan's blade pass, 2,900 rpm x 12 blades = 580 Hz, with its 1,160 Hz harmonic and a faint fan rush about 1.8 kHz, and the 2-pole 50 Hz fan motor's faint 100 Hz hum.
- Fire draught: the draught's low roar, 30 to 150 Hz, with about 25 crackles a second (3 to 15 ms bright bursts about 3 kHz and 900 Hz) and about 2 longer pops a second, heavy-tailed (Pareto) in strength, rounded by a soft limit (tanh at 3.2 times the RMS) so they do not clip.
- Pot boil: about 25 bubble bursts a second (decaying sines 150 to 800 Hz, rising a quarter as each bubble shrinks), about 2.5 low thumps a second (40 to 80 Hz) and a faint simmer, soft-limited at 3.0 times the RMS.
- Valve gas: decompression hiss, broadband 1 to 4 kHz (a lift near 2.5 kHz), a faint 150 to 600 Hz pipe rush, almost no flutter.
- Fan whoosh: 40 to 400 Hz rush swelling at the blade pass (300 rpm x 4 blades = 20 Hz), its 20 and 40 Hz tones, a faint 1.5 kHz tip hiss.
- Water fall: a steady 500 Hz to 4 kHz rain rush and about 600 tiny splash bursts a second in the same band.
- Gear whine: the mesh tone (30 teeth at 1,500 rpm = 750 Hz) and its 1,500 and 2,250 Hz harmonics, 25 Hz shaft-rate side bands, a faint 200 Hz to 3 kHz bearing rush.
- Pipe knock (one-shot, 0.8 s, peak 0.7): a 70 Hz thud and the pipe's ring (180 Hz, 470 Hz, 1.1 kHz), a 4 ms strike click, and two weaker echoes at 90 and 180 ms.

Each loop keeps the pump loop's RMS (0.0926, `tools/machine-sounds/`), the pilot a third of it. In game the effect model sets gain and pitch (plan section 4.5).

## Run

From the worktree root, with the authoring Python and the codec packages in `../pump-compressor-controls/python-deps/` (see that README):

```bash
"C:/Users/wormz/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe" -I tools/process-sounds/make_loops.py tmp/process-sounds
```

Then copy the `.ogg` files into `src/main/resources/assets/icheme/sounds/`. The script prints, per loop, its bytes, frames, rate, RMS, peak, the step across the loop's seam and the mean step between samples (the seam step should be of the order of the mean step or below). Ogg stream serials differ per run, so a re-run changes the bytes; copy only loops whose numbers changed.

## Entry points

`make_loops.py <output folder>`; `valve_candidates.py <output folder>` (the valve candidates, 48 kHz); `adsorber_switch_candidates.py <output folder>` (the adsorber set's switching sound, three one-shot candidates, 48 kHz, batch 2026-12-25-pressure-swing-adsorption); `ejector_candidates.py <output folder>` (the steam ejector candidates J1 to J3, 48 kHz, batch 2026-11-10-steam-ejector-flow); `valve_turn_candidates.py <output folder>` (the hand valve turn one-shots A to C, 48 kHz); `prime_candidates.py <output folder>` (the prime movers' running-loop candidates and their start and stop one-shots, 48 kHz, batch 2026-11-10-prime-movers); `meter_tick_synth.py <output folder>` (the pollution meter's warning clicks, three one-second one-shots, 48 kHz, batch 2026-11-15-pollution-system); `pipe_burst_synth.py <output folder>` (a blast-destroyed pipe's rupture with a gas, liquid or no tail, and the rupture candidates A to C, 48 kHz, batch 2026-11-15-pollution-system); `wall_weep_candidates.py <output folder>` (a weeping wall's loop candidates W1 to W3, 48 kHz, batch 2026-11-16-fouling-corrosion); `alarm_candidates.py <output folder> [candidate ...]` and `cut_recordings.py <download folder> <output folder>` (the alarm beacon's eight sounds, below, 48 kHz); `analyse.py <file>...` (a loop's numbers).

## Alarm beacon sounds

The owner's choice of 2026-12-04 (batch `documentation/2026-12-04-owner-jobs/`): the hi-lo `alarm_horn` (610 and 760 Hz alternating, `alarm_horn_candidates.py`, an ambulance's call) left the game; a beacon chooses one of eight horn sounds (`AlarmSound`, default the motor siren). Each is a seamless loop, 48 kHz mono Ogg Vorbis, RMS 0.091 to 0.093.

| Asset | Made from | Source |
| --- | --- | --- |
| `alarm_beeper.ogg` | `alarm_candidates.py`, candidate `alarm-a-beeper` | Own synthesis: a DCS console's double beep, 1.6 kHz, 110 ms on, 70 ms gap, 110 ms on, 710 ms quiet |
| `alarm_din_sweep.ogg` | `alarm_candidates.py`, `alarm-g-din` | Own synthesis of E2S tone 9, "1200/500Hz @ 1Hz - DIN / PFEER P.T.A.P." |
| `alarm_slow_whoop.ogg` | `alarm_candidates.py`, `alarm-h-whoop` | Own synthesis of E2S tone 3, "500/1200Hz @ 0.3Hz 0.5 sec Slow Whoop" |
| `alarm_intermittent.ogg` | `alarm_candidates.py`, `alarm-i-pfeer` | Own synthesis of E2S tone 45, "1KHz 1s on, 1s off Intermittent - PFEER Gen. Alarm" |
| `alarm_workshop.ogg` | `cut_recordings.py`, `alarm-r1-workshop` | CC0 recording by kyles, Freesound 450130 |
| `alarm_motor_siren.ogg` | `cut_recordings.py`, `alarm-r2-motor-siren` | CC0 recording by dcf77, Freesound 208626 |
| `alarm_crane_buzzer.ogg` | `cut_recordings.py`, `alarm-r3-crane-buzzer` | CC0 recording by qubodup, Freesound 832414 |
| `alarm_bell.ogg` | `cut_recordings.py`, `alarm-r4-bell` | CC0 recording by jameswrowles, Freesound 323238 |

The tones: the tone table of the E2S A112N / A121 / A131 / A141 / A105NAX / A121AX / MA112 / MA121 / MCA112-05 sounders (Mechtric catalogue p. 309), https://media.mmem.com.au/Datasheets/E2S/E2S_A121_AL121_AB121LDA_AB121STR.pdf, tones 9, 3 and 45. A tone pattern is a standard signal, not a recording: the audio is the project's own synthesis (an electronic horn sounder's square-ish drive through a re-entrant horn; the script's docstring has the numbers). The beeper is own synthesis with no table.

The recordings: the public HQ previews on freesound.org (no login; downloaded with the owner's approval of 2026-12-04). Each sound page shows Creative Commons 0 (https://creativecommons.org/publicdomain/zero/1.0/) as its only licence. CC0 asks for no attribution; the sources are kept here for provenance. Common processing (`cut_recordings.py`): mono mix, a loop made by crossfading the overrun into the head, a circular FFT high-pass (0 below 60 Hz, cosine ramp to 1 at 120 Hz), DC removed, RMS levelled to 0.093 with the peak under 0.9, 48 kHz mono Ogg Vorbis q0.5.

- Workshop: "General Fusion industrial workshop factory warning alarm basically full sequence L side onmic R side offmic +talking voices o well.wav" by kyles, https://freesound.org/people/kyles/sounds/450130/ (preview https://cdn.freesound.org/previews/450/450130_612689-hq.ogg, stereo 48 kHz, 54.55 s). Cut 33.080 to 36.065 s: two 1.5 s alarm periods, starting 0.15 s before a beep in the quietest gap of the steady 10 to 37 s part, at a rising zero crossing; 20 ms crossfade in the gap.
- Motor siren: "funkehuster.mp3" by dcf77, https://freesound.org/people/dcf77/sounds/208626/ (preview https://cdn.freesound.org/previews/208/208626_3897079-hq.ogg, stereo 48 kHz, 76.67 s). Cut 53.900 to 57.307 s: the steadiest 4 s of the running siren (47 to 70 s), the end at the best waveform match to the head (correlation 0.995); 50 ms crossfade.
- Crane buzzer: "Factory Warning Buzzer" by qubodup, https://freesound.org/people/qubodup/sounds/832414/, a 3 s extract of AstraPLanetshine's 832356 (also CC0) (preview https://cdn.freesound.org/previews/832/832414_71257-hq.ogg, mono 48 kHz, 3.00 s). Cut 0.000 to 3.000 s: the whole clip, one buzz and its decay, so the loop buzzes once every 3 s; 10 ms fade at the end; the preview's peak of 1.01 (clipped) scaled down to 0.74.
- Bell: "Bell better mic  off axis2.wav" by jameswrowles, https://freesound.org/people/jameswrowles/sounds/323238/ (preview https://cdn.freesound.org/previews/323/323238_3874107-hq.ogg, mono 44.1 kHz, 11.30 s, FFT-resampled to 48 kHz). Cut 0.750 to 4.352 s: the steadiest stretch of the ring (0.5 to 8 s), the end at the best waveform match (correlation 0.54); 30 ms crossfade.

Remake (from the worktree root, with the authoring Python; `sndio.py` reads and writes Ogg through the libsndfile DLL of `../pump-compressor-controls/python-deps/`, or the file `ICHEME_LIBSNDFILE` names):

```bash
python -I tools/process-sounds/alarm_candidates.py tmp/alarm-sounds/remake alarm-a-beeper alarm-g-din alarm-h-whoop alarm-i-pfeer
python -I tools/process-sounds/cut_recordings.py tmp/alarm-sounds/downloads tmp/alarm-sounds/remake
```

The downloads go in `tmp/alarm-sounds/downloads/<id>/<id>-hq.ogg` (the preview URLs above), git-ignored and never staged. Copy each output to its asset name. Ogg stream serials differ per run, so a remake differs in bytes; its sizes, RMS and peaks match (checked 2026-12-04: 10,014, 39,301, 27,339, 23,115, 34,108, 43,641, 34,759 and 52,816 bytes). `analyse.py <file>...` prints a loop's length, RMS, peak, seam step and its pitch and level each 50 ms.

## History

- 2026-11-10 (W7): the five loops, 96,000 frames at 24 kHz each:
  - `flare_roar`: 27,020 bytes, RMS 0.0933, peak 0.58, seam step 0.0148 against a mean step of 0.0103 (75th percentile of the steps).
  - `flare_pilot`: 26,149 bytes, RMS 0.0340, peak 0.16, seam step 0.071 against 0.034 (90th percentile; a 2 to 6 kHz hiss, codec noise at the seam).
  - `burner_roar`: 26,192 bytes, RMS 0.0936, peak 0.40, seam step 0.0108 against 0.0164.
  - `fire_draught`: 28,317 bytes, RMS 0.0927, peak 0.34, seam step 0.0030 against 0.0069.
  - `pot_boil`: 28,050 bytes, RMS 0.0941, peak 0.40, seam step 0.0070 against 0.0220.
- 2026-11-10 (phase 2, fx-noise): four loops and the knock; the five loops above re-run unchanged:
  - `valve_gas`: 27,175 bytes, RMS 0.0990, peak 0.45, seam step 0.0097 against 0.0658.
  - `fan_whoosh`: 26,807 bytes, RMS 0.0929, peak 0.50, seam step 0.0046 against 0.0080.
  - `water_fall`: 27,151 bytes, RMS 0.0987, peak 0.64, seam step 0.0817 against 0.0642 (a dense 0.5 to 4 kHz splash train).
  - `gear_whine`: 26,517 bytes, RMS 0.0952, peak 0.38, seam step 0.0661 against 0.0372 (750 Hz tones, codec phase at the seam).
  - `pipe_knock`: 5,828 bytes, 19,200 frames (0.8 s), RMS 0.104, peak 0.71, first sample 0.009, last 0.0001.
- 2026-11-10: owner, "valve sound is not good": `valve_candidates.py` (gas A/B/C, liquid L1/L2, flashing F1/F2). Owner: gas stays; L2 for a cavitating valve and pump (copied over `pump_cavitation.ogg`, 48,873 bytes); "F1 moderate" for a flashing valve (`valve_flashing.ogg`, 48,712 bytes); "Switch to L1" for a plain liquid valve (`valve_liquid.ogg`, 31,211 bytes). The loop is chosen by σ (owner: option A, `PassiveStepSolver.cavitation`).
- 2026-11-10 (batch 2026-11-10-steam-ejector-flow): `ejector_candidates.py`, a steam ejector's motive jet: J1 a steady 2 to 8 kHz hiss over a 100 to 400 Hz diffuser rumble 12 dB under it (42,362 bytes, RMS 0.0887, peak 0.39, seam step 0.034 against 0.060), J2 brighter with a faint 3 kHz screech (41,889 bytes, RMS 0.0886, seam step 0.154 against 0.073, codec noise at the seam), J3 rumble-forward with a 0.3 Hz swell (39,270 bytes, RMS 0.0901, seam step 0.017 against 0.035); in the main checkout's `research/2026-11-10-steam-ejector-flow/sounds/`. J1 stood in as `ejector_jet.ogg` until the owner picked.
- 2026-11-10: the owner picked **J2** ("J2"): `ejector_J2_bright_screech.ogg` is `assets/icheme/sounds/ejector_jet.ogg`.
- 2026-11-10 (owner: "add turning sound and animation for hand valve", "Synthesised candidates"): `valve_turn_candidates.py`, a hand valve's quarter turn, each a packing stick-slip squeak then the stop lug's strike, peak 0.7 as the pipe knock, silent ends, in `tmp/valve-turn/`:
  - A `valve_turn_A_squeak_clunk`: 0.9 s, 10,332 bytes, RMS 0.079; a 620 to 760 Hz squeak at 28 slips a second, a clunk at 0.68 s (rings 1.25, 2.9, 4.7 kHz, 180 Hz body).
  - B `valve_turn_B_grind_thunk`: 1.1 s, 14,271 bytes, RMS 0.078; a gritty scrape at 45 slips a second, a heavier thunk at 0.82 s (95 Hz body).
  - C `valve_turn_C_chirp_clink`: 0.65 s, 8,310 bytes, RMS 0.064; a brisk 950 to 1250 Hz chirp, a light clink at 0.41 s.
  - A stood in as `assets/icheme/sounds/valve_turn.ogg` until the owner judged the three "Not good" and chose "Recorded CC0 sample".
- 2026-11-10: `valve_turn_cc0.py <envelope|cut> <download folder> [<output folder> R1=start,length ...]` cuts the hand valve turn from three CC0 recordings, the freesound.org HQ previews (128 kbps MP3, no account needed). Each is at https://freesound.org/people/(author)/sounds/(id)/ under Creative Commons 0:
  - R1 "Turning gas off.wav" by jokallset (395880);
  - R2 "Leaky_Pipe_Valve_Turn.wav" by mickyman5000 (340643);
  - R3 "Shower handle turn on and off quickly" by SpliceSound (369869).

  Cuts: 1.0 s mono at the source rate, 5 ms fade in, 80 ms fade out, peak 0.7; windows from 0 s (R1), 0.2 s (R2) and 1.24 s (R3). The owner picked **R3** ("R3 shower handle"), then asked for it cleaned ("simply clean the original r3"; synthesised versions S1 to S3 and C1 to C3 from `valve_turn_synth.py` were "too dirty" and not chosen). `valve_turn_cc0.py clean` takes the water's wash off the R3 cut, using a noise profile from the cut's own 0.75 to 0.95 s after the stop (spectral subtraction, smoothed over 3 bins and 3 frames, 1024-sample frames). The background before the turn is 50 dB under the stop and does nothing. Three versions: wash off; wash off with a downward expander 18 dB under the 30 ms peak envelope; and the same band-limited to 70 Hz to 10 kHz. The owner picked **gated** ("Gated"): `valve_turn_R3_clean_wash_off_gated.ogg` (12,765 bytes, 48 kHz, RMS 0.094; its tail −40 to −65 dB, before −26 to −40) is `assets/icheme/sounds/valve_turn.ogg`. The downloads stay in `tmp/valve-turn/cc0/`, which is git-ignored. CC0 asks for no attribution; the sources are recorded here for provenance.
- 2026-11-10 (batch 2026-11-10-prime-movers; owner: "engine sound not good"): `prime_candidates.py`, in `tmp/prime-sounds/` and the main checkout's `research/2026-11-10-prime-movers/sounds/`. Engine A drone, B beat, C knock, each `_hs1500` (V16, 200 Hz firing) and `_ms600` (V18, 90 Hz): pulses with their own decay, cycle-to-cycle jitter, the exhaust's low end; RMS 0.090 to 0.093. Gas turbine A whine, B roar, C inlet; RMS 0.089. One-shots, peak 0.7: `engine_start_air` 3.6 s, `engine_start_electric` 3.0 s, `engine_stop` 3.5 s, `gas_turbine_start` 8 s, `gas_turbine_stop` 9 s (copied to `assets/icheme/sounds/`). The knock loops' seam step (0.06) lies under their own 99th-percentile step: a pulse onset at the seam, periodic by construction.
- 2026-11-10: owner picked gas turbine A (`gas_turbine_A_whine` is `assets/icheme/sounds/gas_turbine_running.ogg`) and asked for a cleaner engine C: `engine_C1_clean_*` (three-mode knock rings, clean 320 Hz slap, jitter halved, floor and grit 13 dB down; RMS 0.092) and `engine_C2_clean_*` (no broadband but a 30 to 120 Hz rumble, short modal clicks; RMS 0.091 to 0.093), each `_hs1500` and `_ms600`.
- 2026-11-10: owner picks recorded: gas turbine **A** (`gas_turbine_A_whine`, `gas_turbine_running.ogg`); the five start and stop one-shots kept as made; engine **C** ("C but needs to be cleaner"), then **C1**: `engine_C1_clean_hs1500` is `engine_running.ogg` (high-speed sets, authored at 1500 rpm) and `engine_C1_clean_ms600` is `engine_running_medium.ogg` (medium-speed sets, 750 rpm and under, authored at 600 rpm; `UnitDesign.ENGINE_MEDIUM_LOOP_RPM`).
- 2026-11-15 (batch 2026-11-15-pollution-system, WP8): `meter_tick_synth.py`, the handheld pollution meter's warning clicks: a piezo sounder's ring as damped modes (3.4 kHz at 4 ms, 6.8 kHz at 2.5 ms, a 1.25 kHz case body at 6 ms; pitch and decay jitter of a few %), a 2 to 9 kHz snap 15 dB under them, at irregular Geiger-like times at least 60 ms apart, none in the last 0.1 s. Mono 48 kHz, 1.0 s, peak 0.7, silent ends, in `tmp/wp8/sounds/` and copied to `assets/icheme/sounds/`: `meter_tick_slow` (1 click, 4,033 bytes, RMS 0.0095), `meter_tick_medium` (3 clicks, 4,429 bytes, RMS 0.0116), `meter_tick_fast` (8 clicks, 5,608 bytes, RMS 0.0190). Made as one set at the brief's word, without candidates; the owner has not judged them yet (offer candidates if they ask).
- 2026-11-15 (batch 2026-11-15-pollution-system, WP10): `gas_alarm_synth.py <output folder>`, the fixed pollution monitor's horn: an electronic sounder's square-ish wave (odd harmonics 3, 5, 7 at -10, -16, -22 dB, a 4 kHz horn-throat roll-off), clean (no noise), 5 ms ramps. Candidates in `tmp/wp10/sounds/`, mono 48 kHz, 2.0 s, peak 0.7, silent ends: A `gas_alarm_a_twotone` (800 / 970 Hz warble at 4 Hz, 12,527 bytes, RMS 0.618), B `gas_alarm_b_pulsed` (1 kHz, 0.25 s on and off, 9,380 bytes, RMS 0.436), C `gas_alarm_c_whoop` (600 to 1200 Hz sweep in 0.9 s, twice, 12,442 bytes, RMS 0.581). A is installed as `assets/icheme/sounds/gas_alarm.ogg` until the owner picks.
- 2026-11-15 (batch 2026-11-15-pollution-system, WP6a; owner: "need a damaged pipe SFX as well"): `pipe_burst_synth.py <output folder>`, a pipe a blast destroys: the rupture (an 85 and 140 Hz pressure thump, then five tearing cracks 30 to 45 ms apart, each the shell's damped rings at 1.3, 2.1 and 3.4 kHz of 4 to 9 ms, a broadband burst 13 dB under each), then a choked jet's 0.9 to 7 kHz hiss falling with a 0.7 s constant (gas), a 150 to 1500 Hz gush with drop splatter and a 60 Hz surge (liquid), or the shell ringing out (empty). Mono 48 kHz, peak 0.7, 5 ms and 80 ms fades, silent ends, in `tmp/wp6/sounds/` and copied to `assets/icheme/sounds/`: `pipe_burst_gas` (2.2 s, 15,150 bytes, RMS 0.0453), `pipe_burst_liquid` (2.0 s, 17,852 bytes, RMS 0.0452), `pipe_burst_empty` (0.9 s, 6,431 bytes, RMS 0.0387). Rupture candidates for the owner, gas tail, in `tmp/wp6/sounds/`: A `pipe_burst_gas_A_clean` (as installed), B `_B_heavy` (modes 0.7 times lower and 1.5 times longer, a large line; RMS 0.0340), C `_C_bright` (1.35 times higher, shorter, a small bore; RMS 0.0525). Installed as A until the owner judges them.
- 2026-11-16 (batch 2026-11-16-fouling-corrosion, WP4): `wall_weep_candidates.py`, a wall at 90 to 100 % of its allowance (sound set A): W1 a thin 3 to 12 kHz pinhole hiss with a 2 to 6 Hz flutter and six clear 1.6 kHz drops (42,446 bytes, RMS 0.0896, peak 0.66, seam step 0.10 against 0.061), W2 drops forward on a puddle, 1.1 kHz with a faint splash, the hiss 18 dB under them (39,800 bytes, RMS 0.0899, peak 0.89, seam step 0.008 against 0.021), W3 a brighter 8 kHz gas seep breathing at 0.5 to 1.5 Hz with three faint high drops (43,417 bytes, RMS 0.0890, peak 0.38, seam step 0.090 against 0.084); in the main checkout's `research/2026-11-16-fouling-corrosion/sounds/`. W1 stands in as `wall_weep.ogg` until the owner picks; it plays at 80 dB (`WallWeeps.LEVEL`), heard to 8 blocks.
- 2026-12-04 (batch 2026-12-04-owner-jobs; the owner had the ambulance-like hi-lo horn replaced): `alarm_candidates.py` (A to I) and `cut_recordings.py` (R1 to R4) made the candidates; the owner chose A, G, H, I and R1 to R4 as the beacon's eight sounds, the motor siren (R2) the default (section "Alarm beacon sounds"). `alarm_horn.ogg` left the game; `alarm_horn_candidates.py` made it.
- 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption; owner: "Make the sounds"): `adsorber_switch_candidates.py`, what one hears beside a pressure swing set when its sequencer moves a bed to its next step: a solenoid's click and the actuator's exhaust puff (3 to 7 kHz, 24 dB under the stop), the ball valve at its travel stop (a 105 Hz thud with rings at 430, 960 and 1850 Hz and two rebounds), and the gas let down through it (a 0.3 to 4.5 kHz hiss whose upper bands fall first). One-shots, peak 0.7, silent first and last samples. Not installed: the owner picks by ear.
  - A `adsorber_switch_A_stroke`: 1.3 s, 8,448 bytes, RMS 0.055; two valves in turn, no gas.
  - B `adsorber_switch_B_blowdown`: 3.4 s, 17,551 bytes, RMS 0.039; one stop, then the tail gas rush 10 dB under it, its centre falling from 1.3 to 0.6 kHz over 3 s, a 90 to 220 Hz rumble 20 dB under the hiss.
  - C `adsorber_switch_C_equalize`: 2.0 s, 10,874 bytes, RMS 0.050; a stop, a 0.5 to 1.8 kHz breath of 0.8 s about 17 dB under it, the second valve's stop.

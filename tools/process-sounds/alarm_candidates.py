"""Six plant-alarm loop candidates to replace the ambulance-like two-tone alarm_horn (owner 2026-12-04). Authoring only:
writes .ogg files to the given folder (default: this script's folder) and touches nothing in the mod. Own synthesis,
no recordings (skill models-and-sfx, decision X8 A). Seamless loops (AlarmBeaconSounds plays the horn through the loop
budget while the beacon is ACTIVE): 4.0 s, 48 kHz mono Ogg Vorbis, RMS 0.0926 like the other loops, peak kept under 0.9.

The shipped alarm_horn is 610 Hz and 760 Hz alternating every 0.5 s with no gap: the European hi-lo ambulance call.
None of A to F alternates two pitches or sweeps; each holds one pitch and is defined by its rhythm and timbre.

  A beeper: a DCS console sounder. A loudspeaker tone of 1.6 kHz (soft 3rd and 5th harmonics, a small-cone response
    of 400 Hz to 6 kHz), as a double beep: 110 ms on, 70 ms gap, 110 ms on, then 710 ms quiet; a 1 s cycle, 4 per loop.
  B klaxon: an AC vibrating-diaphragm horn (the plant's general alarm horn). The armature hammers the diaphragm at
    twice the 50 Hz mains, 100 strikes a second; each strike rings the diaphragm and horn modes at 410, 820, 1230 and
    2050 Hz (T60 18 to 6 ms) through a horn that cuts below 250 Hz. A low raspy honk: a steady 100 Hz harmonic series
    peaking at 400 Hz. Pattern: 1.5 s on (40 ms rise, 80 ms fall), 0.5 s off; a 2 s cycle, 2 per loop.
  C chime: a struck annunciator gong (a motor-struck bell in a control room annunciator). Each strike rings bell
    partials at 0.5, 1, 1.19, 1.5, 2, 2.74 and 3.5 x 1100 Hz with T60 2.0 s down to 0.12 s, the 1 x mode split into
    1100 and 1102.5 Hz for a 2.5 Hz shimmer, plus a 5 ms mallet tick. Pattern: two strikes 0.3 s apart, then rest; a 2 s
    cycle, 2 per loop, the first strike 50 ms in. Tails are added modulo the loop, so the seam carries the last ring.

  D fast beeper: a high-priority DCS sounder, a piezo disc at 2.7 kHz driven by a square wave (odd harmonics 3, 5, 7
    at 1/3, 1/5, 1/7, a resonance peak at 2.7 kHz, cut above 9 kHz): 4 beeps a second, 125 ms on, 125 ms off, no rest;
    16 per loop.
  E buzzer: an industrial pulsed buzzer. A contact buzzer at 125 Hz: a clipped sawtooth with all harmonics to 6 kHz,
    a horn resonance at 700 Hz and contact chatter (a 5 % noise burst each cycle) for the rasp. Pattern: 0.25 s on
    (8 ms rise, 15 ms fall), 0.15 s off; a 0.4 s cycle, 10 per loop.
  F priority: an IEC 60601-1-8 style high-priority burst. A 1 kHz tone with harmonics 2 to 5 (-4 to -12 dB), pulses
    of 100 ms (10 ms rise and fall) as 3 + 2: starts at 0, 0.18, 0.36, 0.81 and 0.99 s, then rest; a 2 s cycle, 2 per
    loop.

  G, H and I are tones from a published industrial sounder tone table: E2S A112N/A121/A131/A141/A105NAX/A121AX/MA112/
  MA121/MCA112-05 tones, Mechtric catalogue p. 309, https://media.mmem.com.au/Datasheets/E2S/E2S_A121_AL121_AB121LDA_AB121STR.pdf
  (these three are not two-pitch alternations; G and H sweep). Timbre: an electronic horn sounder, a square-ish drive
  (odd harmonics 1/k, a 2 % even-harmonic asymmetry, band-limited below 16 kHz on the integrated phase, so the sweeps do
  not alias) through a re-entrant horn: high-pass 450 Hz, a +5 dB driver resonance at 2.6 kHz, low-pass 7 kHz. Dry.
  G din: Tone 9, "1200/500Hz @ 1Hz - DIN / PFEER P.T.A.P." (DIN 33404-3 evacuation, PFEER prepare to abandon): a
    falling sweep 1200 to 500 Hz each second, no gap. Linear sweep (my choice): mean 850 Hz, 3400 cycles in 4 s: periodic.
  H whoop: Tone 3, "500/1200Hz @ 0.3Hz 0.5 sec Slow Whoop": read as a rising sweep 500 to 1200 Hz over 3.0 s, then
    0.5 s silent; a 3.5 s cycle (0.29 Hz), one per loop, so this loop is 3.5 s. (Other tables give the NEN 2575 slow
    whoop as 3.5 s + 0.5 s; not used.)
  I pfeer: Tone 45, "1KHz 1s on, 1s off Intermittent - PFEER Gen. Alarm": 1000 Hz, 1 s on (10 ms rise and fall), 1 s
    off; a 2 s cycle, 2 per loop.

Usage: alarm_candidates.py <output folder> [candidate name ...]   (no names: all candidates)
The game's sounds from this script (owner, 2026-12-04): alarm-a-beeper is alarm_beeper.ogg, alarm-g-din alarm_din_sweep.ogg,
alarm-h-whoop alarm_slow_whoop.ogg and alarm-i-pfeer alarm_intermittent.ogg (README, "Alarm beacon sounds").
"""
from pathlib import Path
import json
import sys

sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))
sys.path.insert(0, str(Path(__file__).parent))
import numpy as np
import sndio

if len(sys.argv) < 2:
    sys.exit("usage: alarm_candidates.py <output folder> [candidate name ...]")
output = Path(sys.argv[1])
output.mkdir(parents=True, exist_ok=True)
rate = 48000
seconds = 4.0
n = int(rate * seconds)
t = np.arange(n) / rate


def response(sound, highpass, lowpass, peak=None, peak_db=0.0, width=1.0):
    """A second-order high-pass and low-pass, and an optional log-Gaussian resonance, over the whole loop in the
    frequency domain, so the loop stays periodic."""
    spectrum = np.fft.rfft(sound)
    f = np.maximum(np.fft.rfftfreq(len(sound), 1 / rate), 1e-3)
    gain = (f / highpass) ** 2 / (1 + (f / highpass) ** 2) / (1 + (f / lowpass) ** 2)
    if peak:
        gain *= 10 ** (peak_db / 20 * np.exp(-.5 * (np.log2(f / peak) / width) ** 2))
    return np.fft.irfft(spectrum * gain, n=len(sound))


def gate(times, on, rise, fall):
    """A level gate: 1 for `on` seconds after each start time (modulo the loop), raised-cosine rise and fall."""
    g = np.zeros(n)
    for start in times:
        s = (t - start) % seconds
        up = np.where(s < rise, .5 - .5 * np.cos(np.pi * s / rise), 1.0)
        down = np.where(s > on, .5 + .5 * np.cos(np.pi * np.minimum((s - on) / fall, 1)), 1.0)
        g = np.maximum(g, np.where(s < on + fall, up * down, 0.0))
    return g


def beeper():
    f0 = 1600.0  # 6400 cycles in 4 s: periodic
    phase = 2 * np.pi * f0 * t
    tone = np.sin(phase) + .12 * np.sin(3 * phase + .5) + .04 * np.sin(5 * phase + 1.1)
    starts = [c + d for c in range(4) for d in (0.0, 0.18)]
    sound = tone * gate(starts, .11, .004, .006)
    return response(sound, 400, 6000, 2200, 2, 1.0)


def klaxon():
    # One strike's ring: damped modes, summed circularly over the loop by an FFT convolution with a 100 Hz train.
    k = np.arange(int(.08 * rate)) / rate
    modes = [(410, 18e-3, 1.0, 0.0), (820, 12e-3, .7, .6), (1230, 9e-3, .5, 1.3), (2050, 6e-3, .3, 2.1)]
    kernel = sum(a * np.sin(2 * np.pi * f * k + p) * np.exp(-6.91 * k / T) for f, T, a, p in modes)
    train = np.zeros(n)
    train[::rate // 100] = 1.0
    ring = np.fft.irfft(np.fft.rfft(train) * np.fft.rfft(kernel, n), n=n)
    ring = np.tanh(1.6 * ring / np.max(np.abs(ring)))  # the diaphragm hits its stop: a little hard clipping
    sound = ring * gate([0.0, 2.0], 1.5, .04, .08)
    return response(sound, 250, 5000, 1000, 4, 1.2)


def chime():
    sound = np.zeros(n)
    f0 = 1100.0
    partials = [(.5, 2.0, .35), (1.0, 1.4, 1.0), (1.0 + 2.5 / f0, 1.4, .5), (1.19, 1.0, .45), (1.5, .7, .35),
                (2.0, .5, .3), (2.74, .25, .2), (3.5, .12, .12)]
    rng = np.random.default_rng(7)
    for strike, start in enumerate([0.05, 0.35, 2.05, 2.35]):
        s = (t - start) % seconds  # tails wrap modulo the loop
        level = 1.0 if strike % 2 == 0 else .85
        for ratio, T60, a in partials:
            sound += level * a * np.sin(2 * np.pi * f0 * ratio * s + rng.uniform(0, 2 * np.pi)) * np.exp(-6.91 * s / T60)
        tick = sum(np.sin(2 * np.pi * f * s) * np.exp(-6.91 * s / 5e-3) for f in (4700, 6100))
        sound += level * .25 * tick
    return response(sound, 300, 9000)


def fast_beeper():
    f0 = 2700.0  # 10800 cycles in 4 s: periodic
    phase = 2 * np.pi * f0 * t
    tone = sum(np.sin(k * phase) / k for k in (1, 3, 5, 7))
    starts = [i * .25 for i in range(16)]
    sound = tone * gate(starts, .125, .002, .004)
    return response(sound, 800, 9000, 2700, 4, .5)


def buzzer():
    f0 = 125.0  # 500 cycles in 4 s: periodic
    saw = sum(np.sin(2 * np.pi * k * f0 * t) / k for k in range(1, 49))  # band-limited to 6 kHz
    saw = np.tanh(2.0 * saw / np.max(np.abs(saw)))  # the clapper hits its stop
    rng = np.random.default_rng(11)
    cycle = (t * f0) % 1.0
    chatter = .05 * rng.standard_normal(n) * np.exp(-cycle / .08)  # contact chatter at each make
    sound = (saw + chatter) * gate([i * .4 for i in range(10)], .25, .008, .015)
    return response(sound, 120, 6000, 700, 6, 1.0)


def priority():
    f0 = 1000.0
    phase = 2 * np.pi * f0 * t
    tone = sum(a * np.sin(k * phase + .4 * k) for k, a in ((1, 1.0), (2, .63), (3, .5), (4, .35), (5, .25)))
    starts = [c + d for c in (0.0, 2.0) for d in (0.0, .18, .36, .81, .99)]
    sound = tone * gate(starts, .09, .01, .01)
    return response(sound, 300, 8000)


def sounder(phase, length):
    """An electronic horn sounder on the integrated phase: odd harmonics 1/k with a small even asymmetry, each harmonic
    kept only while k times the top frequency stays under 16 kHz, then the horn response."""
    f_max = np.max(np.diff(phase)) * rate / (2 * np.pi)
    tone = np.zeros(length)
    for k in range(1, 40):
        if k * f_max > 16000:
            break
        tone += (np.sin(k * phase) / k) if k % 2 else (.02 * np.sin(k * phase + .3))
    return tone


def horn(sound):
    return response(sound, 450, 7000, 2600, 5, .9)


def din():
    # Tone 9: 1200 -> 500 Hz linear each 1 s, no gap. Phase per sweep = 850 cycles: continuous at every restart.
    s = t % 1.0
    phase = 2 * np.pi * (np.floor(t) * 850.0 + 1200.0 * s - 350.0 * s ** 2)
    return horn(sounder(phase, n))


def whoop():
    # Tone 3: 500 -> 1200 Hz over 3.0 s, 0.5 s off; a 3.5 s loop of its own.
    length = int(rate * 3.5)
    tt = np.arange(length) / rate
    phase = 2 * np.pi * (500.0 * tt + 700.0 / 6.0 * tt ** 2)
    on = 3.0
    g = np.where(tt < .015, .5 - .5 * np.cos(np.pi * tt / .015), 1.0)
    g *= np.where(tt > on - .02, .5 + .5 * np.cos(np.pi * np.minimum((tt - on + .02) / .02, 1)), 1.0)
    return horn(sounder(phase, length) * g)


def pfeer():
    # Tone 45: 1000 Hz, 1 s on, 1 s off.
    phase = 2 * np.pi * 1000.0 * t
    return horn(sounder(phase, n) * gate([0.0, 2.0], .99, .01, .01))


builders = {
    "alarm-a-beeper": beeper,
    "alarm-b-klaxon": klaxon,
    "alarm-c-chime": chime,
    "alarm-d-fast-beeper": fast_beeper,
    "alarm-e-buzzer": buzzer,
    "alarm-f-priority": priority,
    "alarm-g-din": din,
    "alarm-h-whoop": whoop,
    "alarm-i-pfeer": pfeer,
}
chosen = sys.argv[2:] or list(builders)
candidates = {name: builders[name]() for name in chosen}

RMS, PEAK = .0926, .9
for name, sound in candidates.items():
    sound = sound - np.mean(sound)
    sound *= RMS / np.sqrt(np.mean(sound ** 2))
    if np.max(np.abs(sound)) > PEAK:  # soft limit only where the crest would clip, then back to the RMS
        sound = PEAK * np.tanh(sound / PEAK)
        sound *= RMS / np.sqrt(np.mean(sound ** 2))
    path = output / (name + ".ogg")
    sndio.write(path, sound, rate)
    decoded, decoded_rate = sndio.read(path)
    print(json.dumps(dict(asset=name, bytes=path.stat().st_size, frames=len(decoded), samples=len(sound), rate=decoded_rate,
                          rms=round(float(np.sqrt(np.mean(decoded ** 2))), 4), peak=round(float(np.max(np.abs(decoded))), 3),
                          seam_step=round(float(abs(decoded[0] - decoded[-1])), 4),
                          typical_step=round(float(np.mean(np.abs(np.diff(decoded)))), 4))))

"""Candidate running loops of a desalter's transformer (batch 2026-11-16-solute-reaction-system, WP6 P2). Authoring only;
writes .ogg files to the given folder and touches nothing in the mod. The same route as make_loops.py and
plunger_candidates.py: synthesised, periodic over the loop, no recordings, mono 48 kHz Vorbis.

Physics. An oil-filled power transformer hums by magnetostriction: its core's laminations lengthen and shorten twice per
cycle of the 50 Hz supply, so the hum is 100 Hz with its even-order family (200, 300, 400 Hz), the tank's panels and
radiator fins ringing them. The load current adds a weaker winding force at the same 100 Hz. A desalter's transformer is
a high-reactance unit (its secondary sees the emulsion between the grids, 15 to 35 kV): when water bridges the grids the
current flickers, a faint irregular buzz above the hum. No fan: it is oil-natural, air-natural (the fins). The loop is
the field's power: silent with no field, louder as the field draws more (Noise.transformer).

The loop is 3 s; every tone holds a whole number of cycles (multiples of 1/3 Hz) and every noise is shaped over the
whole loop, so the seam is clean. RMS is the pump loop's, 0.0926.

Candidates (the skill allows three):
  A core_hum     100 Hz and its harmonics, the tank's 300 Hz ring forward, a faint broadband oil-and-fin hiss;
  B grid_buzz    A's hum with the grids' current flicker: a slow, irregular buzz around 1 to 3 kHz, 12 dB under the hum;
  C clean        pure hum: 100, 200, 300, 400 Hz only, a slow beat from a 0.33 Hz detuned partial (the owner's "cleaner" step).

Usage: transformer_candidates.py <output folder>
"""
from pathlib import Path
import json
import sys

sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))
import numpy as np
import soundfile as sf

output = Path(sys.argv[1])
output.mkdir(parents=True, exist_ok=True)
rate, seconds = 48000, 3
count = rate * seconds
t = np.arange(count) / rate
frequency = np.fft.rfftfreq(count, 1 / rate)


def noise(seed, envelope):
    """Noise with the given amplitude spectrum, periodic over the loop, unit RMS."""
    rng = np.random.default_rng(seed)
    n = np.fft.irfft(envelope * np.exp(2j * np.pi * rng.random(len(frequency))), n=count)
    return n / np.sqrt(np.mean(n ** 2))


def tones(parts):
    """Sum of (frequency Hz, amplitude, phase); every frequency a whole number of cycles in the loop."""
    for f, _, _ in parts:
        assert abs(f * seconds - round(f * seconds)) < 1e-9, f
    return sum(a * np.sin(2 * np.pi * f * t + p) for f, a, p in parts)


def band(centre, width):
    """A smooth band of noise around centre, Hz (log-Gaussian, width in octaves)."""
    with np.errstate(divide="ignore"):
        octaves = np.log2(np.maximum(frequency, 1) / centre)
    return np.exp(-.5 * (octaves / width) ** 2)


hum = tones([(100, 1, 0), (200, .55, .9), (300, .42, 2.1), (400, .16, .4), (500, .07, 1.3), (600, .05, 2.8)])
hiss = noise(7401, band(900, 1.0))
core = hum + .08 * hiss
flicker = noise(7402, np.where((frequency >= .5) & (frequency <= 6), 1.0, 0.0))
buzz = noise(7403, band(1800, .6)) * np.clip(1 + 1.5 * flicker, 0, None)
grid = hum + .08 * hiss + .25 * buzz
clean = tones([(100, 1, 0), (200, .5, .9), (300, .35, 2.1), (400, .12, .4), (100 + 1 / 3, .12, 0)])

PUMP_RMS = .0926
for name, sound in (("transformer_hum_A_core_hum", core), ("transformer_hum_B_grid_buzz", grid), ("transformer_hum_C_clean", clean)):
    sound = sound - np.mean(sound)
    sound *= PUMP_RMS / np.sqrt(np.mean(sound ** 2))
    path = output / (name + ".ogg")
    sf.write(path, sound, rate, format="OGG", subtype="VORBIS")
    decoded, decoded_rate = sf.read(path)
    print(json.dumps(dict(asset=name, bytes=path.stat().st_size, frames=len(decoded), rate=decoded_rate,
                          rms=float(np.sqrt(np.mean(decoded ** 2))), peak=float(np.max(np.abs(decoded))),
                          seam_step=float(abs(decoded[0] - decoded[-1])),
                          typical_step=float(np.mean(np.abs(np.diff(decoded)))))))

"""Candidates of the adsorber set's switching sound (batch 2026-12-25-pressure-swing-adsorption): what one hears beside a
pressure swing set when its sequencer moves a bed to its next step. Authoring only; nothing here runs in the mod.

The machine, and the part that rebuilds it:
  - The pilot: a solenoid's click (3.4 and 5.1 kHz, a few ms) and the actuator's instrument air leaving through its
    exhaust port, a 3 to 7 kHz puff of 0.2 s, 24 dB under the stop.                                        -> pilot()
  - The stroke's end: a quarter-turn ball valve of the 0.1 to 0.6 m lines is driven to its travel stop in about a
    quarter of a second. The stop is a thud of the valve and its spool on the pipe (105 Hz, as the pipe knock's 70 Hz
    on a shorter span) with the body's ring (430, 960 and 1850 Hz, 0.16 to 0.06 s) and two weaker rebounds.  -> stop()
  - The gas: a bed at about 20 bar let down into the tail gas header at about 1.5 bar is a choked jet behind the pipe
    wall, a hiss of 0.3 to 4.5 kHz. By the valve law of the noise watch, Lw = 70 + 20 log10(dP / 20 kPa), it starts
    40 dB over a 20 kPa valve and falls as the bed empties; its upper bands fall first, since the jet leaves choking.
    An equalization between two beds is the same at half the pressure difference, softer and lower.          -> rush()
A real blowdown lasts half a minute or more; the one-shot keeps its first seconds.

Usage, from the worktree root (the authoring Python of README.md):
  python -I tools/process-sounds/adsorber_switch_candidates.py <output folder>
Writes three candidates that differ in character:
  A adsorber_switch_A_stroke     two valves in turn, no gas: click, puff and stop, twice. Clean modes, 1.3 s.
  B adsorber_switch_B_blowdown   one valve's stop, then the tail gas rush falling away over 3 s.
  C adsorber_switch_C_equalize   a stop, a short soft breath between two beds, the second valve's stop. 2 s.
Mono 48 kHz Ogg Vorbis, peak 0.7 (as pipe_knock), a 5 ms fade in and an 80 ms squared fade out, silent first and last
samples.
"""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))

import numpy as np
import soundfile as sf

RATE = 48000
PEAK = .7


def db(level):
    return 10 ** (level / 20)


def band_noise(rng, n, low, high):
    """White noise kept to low..high Hz in the frequency domain, unit RMS."""
    spectrum = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum[(f < low) | (f > high)] = 0
    out = np.fft.irfft(spectrum, n)
    return out / max(1e-12, np.sqrt(np.mean(out ** 2)))


def mode(n, frequency, decay, phase=0.0):
    """A damped mode: sin at frequency Hz falling 60 dB in decay s."""
    t = np.arange(n) / RATE
    return np.sin(2 * np.pi * frequency * t + phase) * np.exp(-6.91 * t / decay)


def place(out, sound, at, level):
    """Adds sound at `at` s, its own peak set to `level` dB."""
    a = int(at * RATE)
    b = min(len(out), a + len(sound))
    if b > a:
        out[a:b] += db(level) * sound[:b - a] / max(1e-12, np.max(np.abs(sound)))


def window(n, attack, release):
    w = np.ones(n)
    a, r = int(attack * RATE), int(release * RATE)
    if a:
        w[:a] = np.linspace(0, 1, a)
    if r:
        w[-r:] *= np.linspace(1, 0, r) ** 2
    return w


def pilot(out, rng, at):
    """The solenoid's click and the actuator's exhaust puff."""
    n = int(.03 * RATE)
    place(out, mode(n, 3400, .006) + .6 * mode(n, 5100, .004), at, -16)
    n = int(.2 * RATE)
    place(out, band_noise(rng, n, 3000, 7000) * window(n, .005, .14), at + .01, -24)


def stop(out, at, level, scale=1.0):
    """The valve at its travel stop: thud, body ring and strike, then two weaker rebounds."""
    n = int(.45 * RATE)
    strike = (mode(n, 105 * scale, .22) + .5 * mode(n, 430 * scale, .16, .7) + .3 * mode(n, 960 * scale, .10, 1.9)
              + .2 * mode(n, 1850 * scale, .06, .4) + .25 * mode(n, 3200 * scale, .005))
    for delay, drop in ((0, 0), (.045, -9), (.085, -15)):
        place(out, strike, at + delay, level + drop)


def rush(out, rng, at, length, rise, tau, bands, level, rumble=None):
    """Gas through the opening valve: each band (low, high, weight, its share of tau) rises with the stroke and falls as
    the bed empties, the upper bands first; a slow flutter keeps it alive."""
    n = int(length * RATE)
    t = np.arange(n) / RATE
    opening = np.where(t < rise, .5 - .5 * np.cos(np.pi * t / rise), 1.0)
    flutter = 1 + .12 * band_noise(rng, n, 6, 22)
    sound = np.zeros(n)
    for low, high, weight, share in bands:
        sound += weight * band_noise(rng, n, low, high) * np.exp(-t / (tau * share))
    if rumble is not None:
        sound += db(rumble) * band_noise(rng, n, 90, 220) * np.exp(-t / (1.3 * tau)) * np.sqrt(sum(w * w for _, _, w, _ in bands))
    place(out, sound * opening * flutter * window(n, 0, .15), at, level)


def finish(out):
    """Peak 0.7, a 5 ms fade in and an 80 ms squared fade out, silent ends."""
    out = out * window(len(out), .005, .08)
    out = PEAK * out / np.max(np.abs(out))
    out[0] = out[-1] = 0
    return out


def stroke(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(1.3 * RATE))
    pilot(out, rng, .03)
    stop(out, .28, 0)
    pilot(out, rng, .55)
    stop(out, .80, -3, 1.12)
    return finish(out)


def blowdown(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(3.4 * RATE))
    pilot(out, rng, .03)
    stop(out, .28, 0)
    rush(out, rng, .2, 3.1, .15, .55, ((2200, 4500, .6, .55), (1200, 2200, 1.0, .8), (600, 1200, .8, 1.0), (300, 600, .4, 1.3)), -7, rumble=-20)
    return finish(out)


def equalize(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(2.0 * RATE))
    pilot(out, rng, .03)
    stop(out, .28, 0)
    rush(out, rng, .2, 1.1, .12, .28, ((1000, 1800, .7, .8), (500, 1000, 1.0, 1.0)), -13)
    pilot(out, rng, 1.15)
    stop(out, 1.40, -2, .9)
    return finish(out)


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    output = Path(sys.argv[1])
    output.mkdir(parents=True, exist_ok=True)
    sets = (("adsorber_switch_A_stroke", stroke(61)), ("adsorber_switch_B_blowdown", blowdown(62)), ("adsorber_switch_C_equalize", equalize(63)))
    for name, sound in sets:
        path = output / (name + ".ogg")
        sf.write(str(path), sound, RATE, format="OGG", subtype="VORBIS")
        rms = float(np.sqrt(np.mean(sound ** 2)))
        print(f"{name}: {path.stat().st_size} bytes, {len(sound)} frames, {len(sound) / RATE:.2f} s, RMS {rms:.4f}, "
              f"peak {np.max(np.abs(sound)):.2f}, first {sound[0]:.4f}, last {sound[-1]:.4f}")


if __name__ == "__main__":
    main()

"""Candidates of the adsorber set's switching sound (batch 2026-12-25-pressure-swing-adsorption): what one hears beside a
pressure swing set when its sequencer moves a bed to its next step. Authoring only; nothing here runs in the mod.

Two rounds. The first (A, B, C) had no recording behind it: the pipe knock's modes, the noise watch's valve law and
estimates. The owner asked for the reference ("what's your reference?", 2026-12-26), so the second round (M1 to M4) is
rebuilt from five Creative Commons 0 recordings of freesound.org, measured with measure_recording.py. No recording is
used: only the numbers below, rebuilt from noise and damped modes. Provenance: README.md.

Measured (levels over each recording's own floor; bands of the STFT, third octaves where a centre is named):
  The dryer room's compressed air valve (725190, six events of an industrial compressor and dryer room):
    onset in under 20 ms, 24 to 25 dB over the floor at 2.5 to 12 kHz, falling to the steady hiss in 0.16 s, straight
    in dB; the hiss holds 4 to 7 s without decay, 11 to 14 dB over the floor, nearly all of it in the 4 and 5 kHz
    third octaves (BURST and HISS below); its last 0.5 to 1.5 s are 8 to 10 dB brighter above 6 kHz (CLOSE); it ends in
    about 70 ms. Nothing under 1 kHz: the valve makes no thud over the room.                              -> purge()
  A dust collector's pulse valve (382969, four pulses): a fixed volume let go. It rises in 0.12 s and falls straight in
    dB, 17 dB in 0.36 s (an amplitude time constant of 0.18 s), flat from 1.6 to 6.4 kHz.               -> blowdown()
  A pressurized air line released (131302): the jet's own thump at 50 to 400 Hz is 19 to 26 dB under its hiss.
  A home oxygen concentrator, a two-bed pressure swing unit (378147, ten switches; 346967 the same kind further off):
    a switch every 8.74 s, the two beds' switches unlike.
    One: a thump at 118 Hz, 9 dB down in 40 ms, with a 50 ms burst at 3.8 to 7.7 kHz, 22 dB under it.     -> thunk()
    The other: a 60 ms tick at 2.5 to 12 kHz, 23 dB under the thump, 1.50 s before it; the thump's parts at 226, 312,
    441 and 721 Hz (0, -8, -11, -15 dB) and no burst.                                                    -> clack()
    Between switches the 6 to 12 kHz hiss rises 5 dB over 6 s and drops at the switch (not rebuilt).
Scaled, not measured: a plant set's lines are 0.1 to 0.6 m, far wider than any recorded valve. M2 lowers the valve's
spectrum by one octave (its peak from 5 to 2.5 kHz, the owner's gas valve band) and stretches the pulse's fall from
0.18 s to 0.9 s for a bed's volume. M1, M3 and M4 keep the measured frequencies and times.

Usage, from the worktree root (the authoring Python of README.md):
  python -I tools/process-sounds/adsorber_switch_candidates.py <output folder>
Writes, as mono 48 kHz Ogg Vorbis one-shots of peak 0.7 with silent first and last samples:
  M1 adsorber_switch_M1_purge      the dryer valve as measured: a crack, a steady 5 kHz hiss, a brighter close. 3 s.
  M2 adsorber_switch_M2_blowdown   the same valve an octave lower, falling as a volume empties, a thump under it. 3.4 s.
  M3 adsorber_switch_M3_thunk      the concentrator's first switch: a 118 Hz thump with a short bright spit. 0.6 s.
  M4 adsorber_switch_M4_clack      its second switch: a tick, 1.5 s, a clack. 2 s.
and the first round, kept for the record:
  A adsorber_switch_A_stroke, B adsorber_switch_B_blowdown, C adsorber_switch_C_equalize.
"""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))

import numpy as np
import soundfile as sf

RATE = 48000
PEAK = .7

# Third-octave levels of the dryer valve (725190), the room's floor taken off, in dB against the steady hiss's 5 kHz band.
HISS = ((2016, -19), (2540, -17), (3200, -16), (4032, -3), (5080, 0), (6400, -10), (8064, -13), (10160, -14), (12801, -18))
BURST = ((1600, -25), (2016, -25), (2540, -24), (3200, -21), (4032, -9), (5080, 0), (6400, -5), (8064, -10), (10160, -11), (12801, -16))
CLOSE = ((2016, -15), (2540, -13), (3200, -12), (4032, 0), (5080, 1), (6400, -2), (8064, -5), (10160, -4), (12801, -7))
OVERSHOOT = 16.0        # dB of the onset over the steady hiss: measures 13 to 14 dB in the recording's 11 ms frames
OVERSHOOT_TIME = .16    # s, falling straight in dB


def db(level):
    return 10 ** (level / 20)


def band_noise(rng, n, low, high):
    """White noise kept to low..high Hz in the frequency domain, unit RMS."""
    spectrum = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum[(f < low) | (f > high)] = 0
    out = np.fft.irfft(spectrum, n)
    return out / max(1e-12, np.sqrt(np.mean(out ** 2)))


def shaped_noise(rng, n, table, shift=1.0):
    """White noise given the third-octave levels of table ((Hz, dB) points, straight between them over log f, 24 dB per
    octave down outside), its frequencies times shift. Unit RMS."""
    spectrum = np.fft.rfft(rng.standard_normal(n))
    f = np.maximum(np.fft.rfftfreq(n, 1 / RATE), 1.0)
    hz = np.log2([h * shift for h, _ in table])
    level = np.array([v for _, v in table], dtype=float)
    lf = np.log2(f)
    gain = np.interp(lf, hz, level)
    gain = np.where(lf < hz[0], level[0] - 24 * (hz[0] - lf), gain)
    gain = np.where(lf > hz[-1], level[-1] - 24 * (lf - hz[-1]), gain)
    # a third octave's width grows with f, so its density is its level less 10 log10 f
    spectrum *= db(gain - 10 * np.log10(f))
    spectrum[0] = 0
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


def add(out, sound, at):
    """Adds sound at `at` s as it is."""
    a = int(at * RATE)
    b = min(len(out), a + len(sound))
    if b > a:
        out[a:b] += sound[:b - a]


def window(n, attack, release):
    w = np.ones(n)
    a, r = int(attack * RATE), int(release * RATE)
    if a:
        w[:a] = np.linspace(0, 1, a)
    if r:
        w[-r:] *= np.linspace(1, 0, r) ** 2
    return w


def finish(out):
    """Peak 0.7, a 5 ms fade in and an 80 ms squared fade out, silent ends."""
    out = out * window(len(out), .005, .08)
    out = PEAK * out / np.max(np.abs(out))
    out[0] = out[-1] = 0
    return out


# ---- the second round: rebuilt from the recordings ----

def valve(rng, length, shift, fall=None, close=None, flutter=.03):
    """The valve's gas, the steady hiss at unit RMS: the onset OVERSHOOT dB over it with the burst's spectrum, crossing
    to the hiss's in OVERSHOOT_TIME; then steady, or falling with the amplitude time constant `fall`; `close` s before
    the end the spectrum crosses to the brighter closing one, and the last 70 ms fall away."""
    n = int(length * RATE)
    t = np.arange(n) / RATE
    burst, hiss = shaped_noise(rng, n, BURST, shift), shaped_noise(rng, n, HISS, shift)
    w = np.clip(1 - t / OVERSHOOT_TIME, 0, 1)
    sound = np.sqrt(w) * burst + np.sqrt(1 - w) * hiss
    gain = OVERSHOOT * w
    if fall:
        gain = gain - 8.686 * t / fall
    if close:
        u = np.clip((t - (length - close)) / close, 0, 1)
        sound = np.sqrt(1 - u) * sound + np.sqrt(u) * shaped_noise(rng, n, CLOSE, shift)
    sound = sound * db(gain) * (1 + flutter * band_noise(rng, n, 4, 20))
    attack, release = int(.004 * RATE), int(.07 * RATE)
    sound[:attack] *= np.linspace(0, 1, attack)
    if not fall:
        sound[-release:] *= np.linspace(1, 0, release)
    return sound


def purge(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(3.0 * RATE))
    add(out, valve(rng, 2.85, 1.0, close=.6), .05)
    return finish(out)


def blowdown_measured(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(3.4 * RATE))
    gas = valve(rng, 3.3, .5, fall=.9, flutter=.06)
    add(out, gas, .05)
    # the jet's own thump, 22 dB under the onset's power (131302: 19 to 26 dB), at the concentrator's 118 Hz
    onset = db(OVERSHOOT)
    add(out, onset * np.sqrt(2) * db(-22) * mode(int(.4 * RATE), 118, .27), .05)
    return finish(out)


def thunk(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(.6 * RATE))
    m = int(.5 * RATE)
    add(out, mode(m, 118, .27) + db(-33) * mode(m, 1357, .05), .05)
    n = int(.05 * RATE)
    add(out, db(-22) / np.sqrt(2) * band_noise(rng, n, 3800, 7700) * window(n, .004, .04), .05)
    return finish(out)


def clack(seed):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(2.0 * RATE))
    n = int(.06 * RATE)
    tick = db(-1.7) * band_noise(rng, n, 2500, 6000) + band_noise(rng, n, 6000, 12000)
    tick /= np.sqrt(np.mean(tick ** 2))
    parts = ((226, 0, .35), (312, -8, .28), (441, -11, .2), (721, -15, .12), (1486, -24, .05))
    m = int(.45 * RATE)
    strike = sum(db(level) * mode(m, f, decay, .6 * k) for k, (f, level, decay) in enumerate(parts))
    add(out, db(-23.5) / np.sqrt(2) * tick * window(n, .004, .05), .05)
    add(out, strike, 1.55)
    return finish(out)


# ---- the first round: estimated, no recording ----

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
    sets = (("adsorber_switch_M1_purge", purge(71)), ("adsorber_switch_M2_blowdown", blowdown_measured(72)),
            ("adsorber_switch_M3_thunk", thunk(73)), ("adsorber_switch_M4_clack", clack(74)),
            ("adsorber_switch_A_stroke", stroke(61)), ("adsorber_switch_B_blowdown", blowdown(62)), ("adsorber_switch_C_equalize", equalize(63)))
    for name, sound in sets:
        path = output / (name + ".ogg")
        sf.write(str(path), sound, RATE, format="OGG", subtype="VORBIS")
        rms = float(np.sqrt(np.mean(sound ** 2)))
        print(f"{name}: {path.stat().st_size} bytes, {len(sound)} frames, {len(sound) / RATE:.2f} s, RMS {rms:.4f}, "
              f"peak {np.max(np.abs(sound)):.2f}, first {sound[0]:.4f}, last {sound[-1]:.4f}")


if __name__ == "__main__":
    main()

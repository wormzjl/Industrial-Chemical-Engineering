"""Measure a recording before a sound is rebuilt from it: where its events are, how each rises and falls, and its spectrum
over the recording's own floor. Authoring only; first used for the adsorber set's switching sound
(adsorber_switch_candidates.py, batch 2026-12-25-pressure-swing-adsorption). Run from the worktree root with the
authoring Python of README.md, -I, on a file libsndfile reads (Ogg, WAV, FLAC):
  measure_recording.py overview <file> [t0 t1]              levels per band in 60 steps; the envelope's periods
  measure_recording.py onsets <file> <t0> <t1> <lo> <hi> [dB]  the moments bands lo..hi (indices of EDGES) rise over their
                                                            3 s running median: time, excess, length, and the gaps
  measure_recording.py zoom <file> <before> <after> <step> <time>...   band levels over the floor around the given event
                                                            times, averaged over the events, in rows of step s
  measure_recording.py thirds <file> <name=t0,t1>...        third-octave levels of the named spans, side by side (take a
                                                            floor span too, and subtract it in power)
  measure_recording.py cycle <file> <t0> <t1> <period>      band envelopes folded over a period, per 0.1 s
  measure_recording.py events <file> <t0> <t1> [dB]         onsets of the whole signal with their band levels
  measure_recording.py spectrum <file> <t0> <t1>            one span's third octaves and its narrow peaks
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))
sys.path.insert(0, str(Path(__file__).parent))
import numpy as np
import sndio

EDGES = (50, 150, 400, 1000, 2500, 6000, 12000)
N, HOP = 2048, 441


def stft_bands(x, r, edges=EDGES, n=N, hop=HOP):
    """Power per band and frame (frames x bands), and the frame times."""
    w = np.hanning(n)
    f = np.fft.rfftfreq(n, 1 / r)
    masks = [(f >= a) & (f < b) for a, b in zip(edges[:-1], edges[1:])]
    count = max(0, (len(x) - n) // hop + 1)
    out = np.zeros((count, len(masks)))
    for start in range(0, count, 4096):
        idx = np.arange(start, min(count, start + 4096))
        frames = np.stack([x[i * hop:i * hop + n] for i in idx]) * w
        p = np.abs(np.fft.rfft(frames, axis=1)) ** 2 / (n * n)
        for k, m in enumerate(masks):
            out[idx, k] = p[:, m].sum(axis=1)
    return out, (np.arange(count) * hop + n / 2) / r


def db(p):
    return 10 * np.log10(np.maximum(p, 1e-14))


def load(path, t0=None, t1=None):
    x, r = sndio.read(path)
    if t0 is not None:
        x = x[int(float(t0) * r):int(float(t1) * r)]
    return x, r


def overview(path, t0=None, t1=None):
    x, r = load(path, t0, t1)
    print(Path(path).name, "rate", r, "length %.2f s" % (len(x) / r), "rms %.4f peak %.3f" % (np.sqrt(np.mean(x ** 2)), np.abs(x).max()))
    p, t = stft_bands(x, r)
    step = max(1, int(round(len(t) / 60)))
    print("bands Hz:", " ".join("%d-%d" % (a, b) for a, b in zip(EDGES[:-1], EDGES[1:])))
    for i in range(0, len(t) - step + 1, step):
        seg = p[i:i + step]
        print("%7.2f s  " % t[i] + " ".join("%6.1f" % v for v in db(seg.mean(axis=0))) + "   max " + " ".join("%6.1f" % v for v in db(seg.max(axis=0))))
    e = db(p[:, 2:].sum(axis=1))
    e = e - e.mean()
    ac = np.fft.irfft(np.abs(np.fft.rfft(e, 2 * len(e))) ** 2)[:len(e)]
    ac /= ac[0]
    lag = np.arange(len(ac)) * HOP / r
    peaks = [i for i in range(2, len(ac) - 2) if ac[i] > ac[i - 1] and ac[i] >= ac[i + 1] and 1.0 < lag[i] < 60 and ac[i] > .15]
    peaks.sort(key=lambda i: -ac[i])
    print("envelope periods (s: correlation):", ", ".join("%.2f: %.2f" % (lag[i], ac[i]) for i in peaks[:10]))


def cycle(path, t0, t1, period):
    x, r = load(path, t0, t1)
    period = float(period)
    p, t = stft_bands(x, r)
    # refine the period by the best fold of the upper bands' envelope
    e = db(p[:, 4:].sum(axis=1))
    best = None
    for q in np.arange(period * .97, period * 1.03, period * .0005):
        phase = np.floor((t % q) / .1).astype(int)
        bins = int(np.ceil(q / .1))
        mean = np.array([e[phase == b].mean() if np.any(phase == b) else e.mean() for b in range(bins)])
        score = mean.var()
        if best is None or score > best[0]:
            best = (score, q)
    q = best[1]
    print("period refined: %.3f s (from %.2f), %d cycles" % (q, period, int((t[-1] - t[0]) / q)))
    phase = np.floor((t % q) / .1).astype(int)
    print("bands Hz:", " ".join("%d-%d" % (a, b) for a, b in zip(EDGES[:-1], EDGES[1:])), "| mean dB, then the max of the frame means")
    for b in range(int(np.ceil(q / .1))):
        m = phase == b
        if np.any(m):
            print("%5.1f s  " % (b * .1) + " ".join("%6.1f" % v for v in db(p[m].mean(axis=0))) + "   p90 " + " ".join("%6.1f" % v for v in db(np.percentile(p[m], 90, axis=0))))


def events(path, t0, t1, threshold=8.0):
    x, r = load(path, t0, t1)
    threshold = float(threshold)
    p, t = stft_bands(x, r, n=1024, hop=220)
    tot = db(p.sum(axis=1))
    k = int(2.0 * r / 220) | 1
    pad = np.pad(tot, k // 2, mode="edge")
    med = np.array([np.median(pad[i:i + k]) for i in range(len(tot))])
    over = tot - med
    i = 0
    found = []
    while i < len(over):
        if over[i] > threshold:
            j = i
            while j < len(over) and over[j] > threshold / 2:
                j += 1
            peak = i + int(np.argmax(over[i:j]))
            found.append((t[peak], over[peak], t[j - 1] - t[i], db(p[peak]), db(np.median(p[max(0, i - k):i + 1], axis=0))))
            i = j + int(.05 * r / 220)
        else:
            i += 1
    print("%d events over %.1f dB; bands Hz:" % (len(found), threshold), " ".join("%d-%d" % (a, b) for a, b in zip(EDGES[:-1], EDGES[1:])))
    for at, level, length, bands, floor in found[:80]:
        print("%8.2f s  +%4.1f dB  %5.2f s   peak " % (at + float(t0 or 0), level, length) + " ".join("%6.1f" % v for v in bands) + "   over floor " + " ".join("%5.1f" % v for v in bands - floor))
    if len(found) > 1:
        gaps = np.diff([f[0] for f in found])
        print("gaps s:", " ".join("%.2f" % g for g in gaps[:60]))


def spectrum(path, t0, t1):
    x, r = load(path, t0, t1)
    n = len(x)
    s = np.abs(np.fft.rfft(x * np.hanning(n))) ** 2
    f = np.fft.rfftfreq(n, 1 / r)
    centres = [50 * 2 ** (k / 3) for k in range(0, 25)]
    row = []
    for c in centres:
        m = (f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6))
        row.append((c, db(s[m].sum() / (n * n)) if np.any(m) else -140))
    top = max(v for _, v in row)
    print("third octaves (Hz: dB re the strongest):", "  ".join("%.0f: %.0f" % (c, v - top) for c, v in row))
    # narrow peaks: local maxima of the spectrum smoothed over 15 Hz
    width = max(1, int(15 * n / r))
    sm = np.convolve(s, np.ones(width) / width, mode="same")
    wide = np.convolve(s, np.ones(width * 12) / (width * 12), mode="same")
    idx = [i for i in range(width, len(sm) - width, width // 2 or 1) if f[i] > 40 and sm[i] == sm[i - width:i + width].max() and sm[i] > 4 * wide[i]]
    idx.sort(key=lambda i: -sm[i])
    print("narrow peaks (Hz: dB re the strongest, dB over the local mean):", ", ".join("%.0f: %.0f, +%.0f" % (f[i], db(sm[i] / sm[idx[0]]), db(sm[i] / wide[i])) for i in idx[:12]) if idx else "none")


def onsets(path, t0, t1, lo, hi, threshold=6.0):
    """Compact: the moments one band group rises over its 3 s running median; time, excess dB, length."""
    x, r = load(path, t0, t1)
    lo, hi, threshold = int(lo), int(hi), float(threshold)
    p, t = stft_bands(x, r, n=1024, hop=220)
    e = db(p[:, lo:hi].sum(axis=1))
    k = int(3.0 * r / 220) | 1
    pad = np.pad(e, k // 2, mode="edge")
    med = np.array([np.median(pad[i:i + k]) for i in range(0, len(e), 20)])
    med = np.interp(np.arange(len(e)), np.arange(0, len(e), 20), med)
    over = e - med
    out, i = [], 0
    while i < len(over):
        if over[i] > threshold:
            j = i
            while j < len(over) and over[j] > threshold / 2:
                j += 1
            out.append((t[i] + float(t0), over[i:j].max(), t[j - 1] - t[i]))
            i = j + 10
        else:
            i += 1
    print("bands %d-%d Hz, floor %.1f dB, %d onsets over %.0f dB (s +dB length):" % (EDGES[lo], EDGES[hi], np.median(e), len(out), threshold))
    print("  " + "  ".join("%.2f +%.0f %.2f" % o for o in out[:120]))
    if len(out) > 1:
        print("  gaps:", " ".join("%.2f" % g for g in np.diff([o[0] for o in out])[:120]))


def zoom(path, before, after, step, *times):
    """Band levels over the floor around the given event times, averaged over the events; rows of `step` s.
    Only rows where a band is 2 dB or more over its floor are printed."""
    x, r = sndio.read(path)
    before, after, step = float(before), float(after), float(step)
    n, hop = 512, 110
    acc = None
    for at in times:
        at = float(at)
        seg = x[int((at - before - 1.0) * r):int((at + after) * r)]
        p, t = stft_bands(seg, r, n=n, hop=hop)
        acc = p if acc is None else acc[:min(len(acc), len(p))] + p[:min(len(acc), len(p))]
    acc /= len(times)
    t = (np.arange(len(acc)) * hop + n / 2) / r - before - 1.0
    floor = np.median(acc[t < -before + .8], axis=0)
    print("%d events; floor dB:" % len(times), " ".join("%6.1f" % v for v in db(floor)), "| bands", " ".join("%d-%d" % (a, b) for a, b in zip(EDGES[:-1], EDGES[1:])))
    rows = int((before + after) / step)
    for k in range(rows):
        m = (t >= -before + k * step) & (t < -before + (k + 1) * step)
        if not np.any(m):
            continue
        over = db(acc[m].mean(axis=0)) - db(floor)
        if np.any(over >= 2.0):
            print("%+6.2f s  " % (-before + k * step) + " ".join("%+5.1f" % v for v in over))


def thirds(path, *spans):
    """Third-octave levels (dB) of the spans name=t0,t1, side by side."""
    x, r = sndio.read(path)
    centres = [63 * 2 ** (k / 3) for k in range(0, 24)]
    cols = []
    for spec in spans:
        name, span = spec.split("=")
        a, b = (float(v) for v in span.split(","))
        seg = x[int(a * r):int(b * r)]
        n = 2048 if len(seg) >= 4096 else 512
        w = np.hanning(n)
        frames = np.stack([seg[i:i + n] * w for i in range(0, len(seg) - n + 1, n // 4)])
        s = (np.abs(np.fft.rfft(frames, axis=1)) ** 2).mean(axis=0) / (n * n)
        f = np.fft.rfftfreq(n, 1 / r)
        cols.append((name, [db(s[(f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6))].sum()) for c in centres]))
    print("Hz".rjust(6), " ".join(n.rjust(7) for n, _ in cols))
    for i, c in enumerate(centres):
        print("%6.0f" % c, " ".join("%7.1f" % col[i] for _, col in cols))


if __name__ == "__main__":
    mode = sys.argv[1]
    {"overview": overview, "cycle": cycle, "events": events, "spectrum": spectrum, "onsets": onsets, "zoom": zoom, "thirds": thirds}[mode](*sys.argv[2:])

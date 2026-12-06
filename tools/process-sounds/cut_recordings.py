"""Cut four CC0 Freesound alarm previews into seamless 48 kHz mono loops for the alarm beacon.

Run: python -I tools/process-sounds/cut_recordings.py <download folder> <output folder> [site-packages with numpy]
The download folder holds each preview as <id>/<id>-hq.ogg (README, "Alarm beacon sounds"; untrusted data, git-ignored, never
shipped); the output folder gets alarm-r1-workshop.ogg to alarm-r4-bell.ogg (copy each to its asset name). Keep the output out of
the download folder. numpy's folder defaults to tools/pump-compressor-controls/python-deps. (-I keeps the current folder off the
import path; only this script's folder, for sndio.py, and numpy's are added.)

Per sound: read the HQ ogg preview (libsndfile via sndio.py), mono mix, resample to 48 kHz if needed, pick the stretch,
make the loop (crossfade of the overrun into the head, so the wrap is continuous), high-pass in the frequency domain
over the loop (circular, so the seam stays continuous; 0 below 60 Hz, cosine ramp to 1 at 120 Hz), level to RMS 0.093
with peak under 0.9, write ogg, read it back and print bytes, RMS, peak and seam step.
"""
import os, sys
if len(sys.argv) < 3:
    sys.exit("usage: cut_recordings.py <download folder> <output folder> [site-packages with numpy]")
TOOL = os.path.dirname(os.path.abspath(__file__))
DL, OUT = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
SITE = sys.argv[3] if len(sys.argv) > 3 else os.path.join(TOOL, "..", "pump-compressor-controls", "python-deps")
if OUT == DL:
    sys.exit("write the loops outside the download folder")
os.makedirs(OUT, exist_ok=True)
sys.path[:0] = [TOOL, SITE]
import numpy as np
import sndio

R = 48000
TARGET_RMS, PEAK_MAX = 0.093, 0.88


def load(sid):
    x, r = sndio.read(os.path.join(DL, sid, sid + "-hq.ogg"))  # sndio.read averages the channels (mono mix)
    if r != R:  # FFT resample (44.1 kHz -> 48 kHz for the bell)
        n = len(x)
        m = int(round(n * R / r))
        X = np.fft.rfft(x)
        Y = np.zeros(m // 2 + 1, complex)
        k = min(len(X), len(Y))
        Y[:k] = X[:k]
        x = np.fft.irfft(Y, m) * (m / n)
    return x


def env(x, win):
    n = len(x) // win
    return np.sqrt((x[: n * win].reshape(n, win) ** 2).mean(axis=1))


def rising_zero(x, i, span=600):
    """Nearest rising zero crossing to sample i."""
    lo, hi = max(1, i - span), min(len(x) - 1, i + span)
    idx = np.where((x[lo - 1: hi - 1] < 0) & (x[lo:hi] >= 0))[0] + lo
    return int(idx[np.argmin(abs(idx - i))]) if len(idx) else i


def best_length(x, s, lmin, lmax, w):
    """Loop length in [lmin, lmax] samples whose continuation best matches the head (normalised correlation)."""
    head = x[s: s + w]
    best, bl = -2, lmin
    for L in range(lmin, lmax, 8):
        c = x[s + L: s + L + w]
        v = np.dot(head, c) / (np.linalg.norm(head) * np.linalg.norm(c) + 1e-12)
        if v > best:
            best, bl = v, L
    # refine at single samples
    for L in range(bl - 8, bl + 9):
        c = x[s + L: s + L + w]
        v = np.dot(head, c) / (np.linalg.norm(head) * np.linalg.norm(c) + 1e-12)
        if v > best:
            best, bl = v, L
    return bl, best


def make_loop(x, s, L, fade):
    seg = x[s: s + L + fade].copy()
    y = seg[:L].copy()
    if fade:
        t = np.linspace(0, 1, fade, endpoint=False)
        y[:fade] = seg[:fade] * t + seg[L: L + fade] * (1 - t)
    return y


def highpass_circular(y, f0=60.0, f1=120.0):
    Y = np.fft.rfft(y)
    f = np.fft.rfftfreq(len(y), 1 / R)
    g = np.clip((f - f0) / (f1 - f0), 0, 1)
    g = 0.5 - 0.5 * np.cos(np.pi * g)
    return np.fft.irfft(Y * g, len(y))


def level(y):
    y = y - y.mean()
    y = y * TARGET_RMS / np.sqrt((y ** 2).mean())
    p = abs(y).max()
    if p > PEAK_MAX:  # soft knee above 0.6 so the RMS stays near target
        k = 0.6
        a = abs(y)
        over = a > k
        y[over] = np.sign(y[over]) * (k + (PEAK_MAX - k) * np.tanh((a[over] - k) / (PEAK_MAX - k)))
    return y


def stats(y):
    md = np.mean(abs(np.diff(y)))
    return np.sqrt((y ** 2).mean()), abs(y).max(), abs(y[0] - y[-1]), md


def finish(name, y, note):
    y = level(highpass_circular(y))
    path = os.path.join(OUT, name)
    sndio.write(path, y, R)
    z, r = sndio.read(path)
    rms, pk, step, md = stats(z)
    print(f"{name}: {note}; {len(z)/r:.3f} s, {os.path.getsize(path)} B, RMS {rms:.4f}, peak {pk:.3f}, "
          f"seam step {step:.4f} vs mean step {md:.4f}")


# r1 workshop alarm (kyles 450130): 1.500 s pattern; two periods, start 0.15 s before an onset (in the gap),
# in the 10-37 s steady part, the pair with the lowest gap floor (least voice and room noise).
x = load("450130")
e = env(x, R // 100)  # 10 ms
on = [i for i in range(1000, 3700) if e[i] > 0.06 and e[i - 1] <= 0.06 and e[i - 5:i].max() < 0.06]
on = [o for k, o in enumerate(on) if k == 0 or o - on[k - 1] > 100]
cands = []
for k in range(len(on) - 2):
    a, b, c = on[k], on[k + 1], on[k + 2]
    gaps = np.concatenate([e[a + 85: b - 5], e[b + 85: c - 5]])
    cands.append((np.median(gaps) + gaps.max() * 0.5, a))
gapscore, a = min(cands)
s = rising_zero(x, a * (R // 100) - int(0.15 * R))
L, corr = best_length(x, s, int(2.98 * R), int(3.02 * R), int(0.08 * R))
y = make_loop(x, s, L, int(0.02 * R))
finish("alarm-r1-workshop.ogg", y, f"cut {s/R:.3f}-{(s+L)/R:.3f} s, match {corr:.3f}, xfade 20 ms")

# r2 motor siren (dcf77 208626): steady part 47-70 s; start where the 10 ms envelope is steadiest over 4 s.
x = load("208626")
e = env(x, R // 100)
best = min(range(4700, 6600, 10), key=lambda i: np.std(e[i:i + 400]) / np.mean(e[i:i + 400]))
s = rising_zero(x, best * (R // 100))
L, corr = best_length(x, s, int(3.4 * R), int(3.9 * R), int(0.05 * R))
y = make_loop(x, s, L, int(0.05 * R))
finish("alarm-r2-motor-siren.ogg", y, f"cut {s/R:.3f}-{(s+L)/R:.3f} s, match {corr:.3f}, xfade 50 ms")

# r3 factory buzzer (qubodup 832414): one buzz (~0.6 s) and its decay to silence; the whole 3.0 s clip is the loop
# (one buzz every 3 s). Start at the first rising zero crossing; the tail is silent, so no crossfade.
x = load("832414")
s = rising_zero(x, 0, span=200)
y = x[s:].copy()
y[-int(0.01 * R):] *= np.linspace(1, 0, int(0.01 * R))
finish("alarm-r3-crane-buzzer.ogg", y, f"cut {s/R:.3f}-{len(x)/R:.3f} s, whole clip, 10 ms tail fade")

# r4 alarm bell (jameswrowles 323238): steady ring 0.5-8 s; steadiest 3.5 s window, best-matching end, 30 ms xfade.
x = load("323238")
e = env(x, R // 100)
best = min(range(50, 420, 5), key=lambda i: np.std(e[i:i + 350]) / np.mean(e[i:i + 350]))
s = rising_zero(x, best * (R // 100))
L, corr = best_length(x, s, int(3.3 * R), int(3.8 * R), int(0.06 * R))
y = make_loop(x, s, L, int(0.03 * R))
finish("alarm-r4-bell.ogg", y, f"cut {s/R:.3f}-{(s+L)/R:.3f} s (48 kHz time), match {corr:.3f}, xfade 30 ms")

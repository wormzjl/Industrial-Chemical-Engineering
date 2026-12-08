"""Analyse .ogg files: length, RMS, peak, seam, and the dominant pitch and level per 50 ms. Usage: analyse.py <file>..."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent.parent / "pump-compressor-controls" / "python-deps"))
sys.path.insert(0, str(Path(__file__).parent))
import numpy as np
import sndio
for p in sys.argv[1:]:
    x, r = sndio.read(p)
    print(Path(p).name, "rate", r, "len %.3f s" % (len(x) / r), "rms %.4f peak %.3f" % (np.sqrt(np.mean(x ** 2)), np.abs(x).max()),
          "seam %.4f typ %.4f" % (abs(x[0] - x[-1]), np.mean(np.abs(np.diff(x)))))
    w = int(.05 * r); out = []
    for i in range(0, len(x) - w + 1, w):
        seg = x[i:i + w] * np.hanning(w); s = np.abs(np.fft.rfft(seg, 8 * w)); f = np.fft.rfftfreq(8 * w, 1 / r)
        out.append("%.2f:%.0f/%.0f" % (i / r, f[np.argmax(s * (f > 80))], 20 * np.log10(np.sqrt(np.mean(seg ** 2)) + 1e-9)))
    print("  t:Hz/dB", " ".join(out))

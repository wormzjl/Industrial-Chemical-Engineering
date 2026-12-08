"""Ogg Vorbis read and write through libsndfile by ctypes (no cffi needed, so it runs on Python 3.13).
The DLL is the one the project's soundfile wheel carries: tools/pump-compressor-controls/python-deps/_soundfile_data/ (git-ignored;
install it from that folder's requirements.txt or copy it from the main checkout's research/tools/pump-compressor-controls/), or the
file the environment variable ICHEME_LIBSNDFILE names."""
import ctypes, os, numpy as np

DLL = os.environ.get("ICHEME_LIBSNDFILE") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "pump-compressor-controls",
                                                          "python-deps", "_soundfile_data", "libsndfile_x64.dll")
if not os.path.isfile(DLL):
    raise SystemExit("libsndfile not found at " + DLL + " (see the docstring of sndio.py)")
lib = ctypes.CDLL(DLL)

class Info(ctypes.Structure):
    _fields_ = [("frames", ctypes.c_int64), ("samplerate", ctypes.c_int), ("channels", ctypes.c_int),
                ("format", ctypes.c_int), ("sections", ctypes.c_int), ("seekable", ctypes.c_int)]

lib.sf_open.restype = ctypes.c_void_p
lib.sf_open.argtypes = [ctypes.c_char_p, ctypes.c_int, ctypes.POINTER(Info)]
lib.sf_writef_double.argtypes = [ctypes.c_void_p, ctypes.POINTER(ctypes.c_double), ctypes.c_int64]
lib.sf_writef_double.restype = ctypes.c_int64
lib.sf_readf_double.argtypes = [ctypes.c_void_p, ctypes.POINTER(ctypes.c_double), ctypes.c_int64]
lib.sf_readf_double.restype = ctypes.c_int64
lib.sf_close.argtypes = [ctypes.c_void_p]
lib.sf_command.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_void_p, ctypes.c_int]
lib.sf_strerror.restype = ctypes.c_char_p
lib.sf_strerror.argtypes = [ctypes.c_void_p]
SFM_READ, SFM_WRITE = 0x10, 0x20
OGG_VORBIS = 0x200000 | 0x0060
SFC_SET_VBR_ENCODING_QUALITY = 0x1300


def write(path, sound, rate, quality=0.5):
    info = Info(0, rate, 1, OGG_VORBIS, 0, 0)
    h = lib.sf_open(str(path).encode(), SFM_WRITE, ctypes.byref(info))
    if not h:
        raise IOError(lib.sf_strerror(None).decode())
    q = ctypes.c_double(quality)
    lib.sf_command(h, SFC_SET_VBR_ENCODING_QUALITY, ctypes.byref(q), ctypes.sizeof(q))
    data = np.ascontiguousarray(sound, dtype=np.float64)
    lib.sf_writef_double(h, data.ctypes.data_as(ctypes.POINTER(ctypes.c_double)), len(data))
    lib.sf_close(h)


def read(path):
    info = Info()
    h = lib.sf_open(str(path).encode(), SFM_READ, ctypes.byref(info))
    if not h:
        raise IOError(lib.sf_strerror(None).decode())
    data = np.zeros(info.frames * info.channels)
    n = lib.sf_readf_double(h, data.ctypes.data_as(ctypes.POINTER(ctypes.c_double)), info.frames)
    lib.sf_close(h)
    data = data[: n * info.channels].reshape(-1, info.channels).mean(axis=1)
    return data, info.samplerate

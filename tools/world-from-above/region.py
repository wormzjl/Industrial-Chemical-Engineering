"""Reads a Minecraft 1.21 world's region files: the blocks and the block entities of a box, without the game."""
import gzip
import pathlib
import struct
import zlib

import numpy as np


def nbt(data):
    """The unnamed root compound of `data` as dicts, lists, numbers, strings and numpy arrays."""
    at = 0

    def take(fmt, size):
        nonlocal at
        value = struct.unpack_from(fmt, data, at)[0]
        at += size
        return value

    def text():
        nonlocal at
        n = take('>H', 2)
        out = data[at:at + n].decode('utf-8', 'replace')
        at += n
        return out

    def array(kind, size):
        nonlocal at
        n = take('>i', 4)
        out = np.frombuffer(data, kind, n, at)
        at += n * size
        return out

    def value(tag):
        if tag == 1: return take('>b', 1)
        if tag == 2: return take('>h', 2)
        if tag == 3: return take('>i', 4)
        if tag == 4: return take('>q', 8)
        if tag == 5: return take('>f', 4)
        if tag == 6: return take('>d', 8)
        if tag == 7: return array('>i1', 1)
        if tag == 8: return text()
        if tag == 9:
            kind, n = take('>b', 1), take('>i', 4)
            return [value(kind) for _ in range(n)]
        if tag == 10:
            out = {}
            while (kind := take('>b', 1)) != 0:
                name = text()
                out[name] = value(kind)
            return out
        if tag == 11: return array('>i4', 4)
        if tag == 12: return array('>i8', 8)
        raise ValueError(f'NBT tag {tag} at {at}')

    kind = take('>b', 1)
    text()
    return value(kind)


def chunks(world):
    """Every saved chunk of the overworld of `world`."""
    for path in sorted(pathlib.Path(world, 'region').glob('r.*.mca')):
        data = path.read_bytes()
        if len(data) < 8192: continue
        for i in range(1024):
            entry = struct.unpack_from('>I', data, 4 * i)[0]
            if entry == 0: continue
            start = (entry >> 8) * 4096
            size, packing = struct.unpack_from('>IB', data, start)
            body = data[start + 5:start + 4 + size]
            if packing == 1: body = gzip.decompress(body)
            elif packing == 2: body = zlib.decompress(body)
            elif packing != 3: raise ValueError(f'{path.name}: compression {packing}')
            yield nbt(body)


def section(states):
    """A section's palette and the palette index of each of its cells, [y, z, x]."""
    palette = states['palette']
    if len(palette) == 1 or 'data' not in states: return palette, np.zeros((16, 16, 16), int)
    bits = max(4, (len(palette) - 1).bit_length())
    longs = states['data'].astype(np.uint64)
    per = 64 // bits
    cells = np.arange(4096)
    index = (longs[cells // per] >> (cells % per * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)
    return palette, index.astype(int).reshape(16, 16, 16)

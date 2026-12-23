"""Escritor mínimo de NBT (gzip, big-endian) para plantillas de estructura de Minecraft."""
import gzip
import struct

END = 0
BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY = range(1, 12)


class Tag:
    def __init__(self, tid, value, elem=None):
        self.tid, self.value, self.elem = tid, value, elem


def i(v): return Tag(INT, v)
def s(v): return Tag(STRING, v)
def lst(elem, items): return Tag(LIST, items, elem)
def comp(d): return Tag(COMPOUND, d)


def _str(b, v):
    raw = v.encode("utf-8")
    b += struct.pack(">H", len(raw)) + raw


def _payload(b, t):
    if t.tid == INT:
        b += struct.pack(">i", t.value)
    elif t.tid == STRING:
        _str(b, t.value)
    elif t.tid == LIST:
        b += struct.pack(">Bi", t.elem, len(t.value))
        for x in t.value:
            _payload(b, x)
    elif t.tid == COMPOUND:
        for k, v in t.value.items():
            b += struct.pack(">B", v.tid)
            _str(b, k)
            _payload(b, v)
        b += b"\x00"
    else:
        raise ValueError(t.tid)


def write_gz(path, root):
    b = bytearray()
    b += struct.pack(">B", COMPOUND)
    _str(b, "")
    _payload(b, comp(root))
    # mtime=0 -> salida reproducible byte a byte
    with open(path, "wb") as f:
        f.write(gzip.compress(bytes(b), compresslevel=9, mtime=0))

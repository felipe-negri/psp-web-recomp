"""Título do jogo (TITLE) a partir do PARAM.SFO: python3 android_title.py <PARAM.SFO>"""
import struct
import sys

data = open(sys.argv[1], "rb").read()
_, _, keys, values, count = struct.unpack_from("<4sIIII", data, 0)
for i in range(count):
    kofs, _, vlen, _, vofs = struct.unpack_from("<HHIII", data, 20 + i * 16)
    key = data[keys + kofs:data.index(b"\0", keys + kofs)].decode()
    if key == "TITLE":
        print(data[values + vofs:values + vofs + vlen].split(b"\0")[0].decode("utf-8", "replace"))
        break
else:
    sys.exit(1)

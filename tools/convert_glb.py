#!/usr/bin/env python3
"""Converte .glb (CC0) em .rmb compacto: textura vira cor de vértice, nós viram geometria.
Uso: convert_glb.py SAIDA_DIR nome=caminho.glb [nome=caminho.glb ...]
Formato RMB1 (little endian): 'RMB1', u32 nv, u32 ni, f32 altura, f32 largura, f32 profundidade,
  f32 pos[nv*3] (altura=1, centrado em xz, base y=0), i8 nrm[nv*3], u8 col[nv*3], u16 idx[ni]."""
import sys, json, struct, io, os
import numpy as np
from PIL import Image

CT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT4': 16}


def load(path):
    d = open(path, 'rb').read()
    if d[:4] != b'glTF':
        raise ValueError('não é glb')
    jl = struct.unpack('<I', d[12:16])[0]
    j = json.loads(d[20:20 + jl])
    binoff = 20 + jl + 8
    return j, d, binoff


def accessor(j, d, bo, i):
    a = j['accessors'][i]
    bv = j['bufferViews'][a['bufferView']]
    dt = np.dtype(CT[a['componentType']])
    n = NC[a['type']]
    off = bo + bv.get('byteOffset', 0) + a.get('byteOffset', 0)
    stride = bv.get('byteStride', 0)
    if stride and stride != dt.itemsize * n:
        raw = np.frombuffer(d, dtype=np.uint8, count=stride * a['count'], offset=off).reshape(a['count'], stride)
        arr = np.frombuffer(raw[:, :dt.itemsize * n].tobytes(), dtype=dt).reshape(a['count'], n)
    else:
        arr = np.frombuffer(d, dtype=dt, count=a['count'] * n, offset=off).reshape(a['count'], n)
    arr = arr.astype(np.float32) if a['componentType'] != 5125 and a['componentType'] != 5123 else arr
    if a.get('normalized') and a['componentType'] != 5126:
        info = {5121: 255.0, 5123: 65535.0, 5120: 127.0, 5122: 32767.0}[a['componentType']]
        arr = arr.astype(np.float32) / info
    return arr


def node_matrix(n):
    if 'matrix' in n:
        return np.array(n['matrix'], dtype=np.float64).reshape(4, 4).T
    t = np.array(n.get('translation', [0, 0, 0]), dtype=np.float64)
    q = n.get('rotation', [0, 0, 0, 1])
    s = np.array(n.get('scale', [1, 1, 1]), dtype=np.float64)
    x, y, z, w = q
    R = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                  [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                  [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
    M = np.eye(4)
    M[:3, :3] = R * s
    M[:3, 3] = t
    return M


def images(j, d, bo):
    out = []
    for im in j.get('images', []):
        if 'bufferView' in im:
            bv = j['bufferViews'][im['bufferView']]
            raw = d[bo + bv.get('byteOffset', 0): bo + bv.get('byteOffset', 0) + bv['byteLength']]
            out.append(np.asarray(Image.open(io.BytesIO(raw)).convert('RGBA'), dtype=np.float32) / 255.0)
        else:
            out.append(None)
    return out


def sample(img, uv):
    h, w = img.shape[:2]
    u = (uv[:, 0] % 1.0) * (w - 1)
    v = (uv[:, 1] % 1.0) * (h - 1)
    x0 = np.floor(u).astype(int); y0 = np.floor(v).astype(int)
    x1 = np.minimum(x0 + 1, w - 1); y1 = np.minimum(y0 + 1, h - 1)
    fx = (u - x0)[:, None]; fy = (v - y0)[:, None]
    return (img[y0, x0] * (1 - fx) * (1 - fy) + img[y0, x1] * fx * (1 - fy)
            + img[y1, x0] * (1 - fx) * fy + img[y1, x1] * fx * fy)


FALLBACK = (0.80, 0.78, 0.74)


def convert(path, out, maxtri=6000):
    j, d, bo = load(path)
    imgs = images(j, d, bo)
    texs = j.get('textures', [])
    P, N, C, I = [], [], [], []
    base = 0
    nodes = j['nodes']

    def walk(ni, M):
        nonlocal base
        n = nodes[ni]
        G = np.eye(4) if 'skin' in n else M @ node_matrix(n)  # malhas com pele ignoram o nó (glTF)
        if 'mesh' in n:
            for pr in j['meshes'][n['mesh']]['primitives']:
                if pr.get('mode', 4) != 4 or 'indices' not in pr:
                    continue
                at = pr['attributes']
                pos = accessor(j, d, bo, at['POSITION']).astype(np.float64)
                nrm = accessor(j, d, bo, at['NORMAL']).astype(np.float64) if 'NORMAL' in at else np.tile([0, 1, 0], (len(pos), 1)).astype(np.float64)
                p4 = np.c_[pos, np.ones(len(pos))] @ G.T
                nm = nrm @ np.linalg.inv(G[:3, :3]).T
                nm /= np.maximum(np.linalg.norm(nm, axis=1, keepdims=True), 1e-9)
                col = np.ones((len(pos), 3), dtype=np.float32) * 0.8
                if 'material' in pr:
                    mt = j['materials'][pr['material']]['pbrMetallicRoughness'] if 'pbrMetallicRoughness' in j['materials'][pr['material']] else {}
                    fac = np.array(mt.get('baseColorFactor', [1, 1, 1, 1]), dtype=np.float32)
                    c = np.ones((len(pos), 4), dtype=np.float32) * fac
                    if 'baseColorTexture' in mt and 'TEXCOORD_0' in at:
                        t = texs[mt['baseColorTexture']['index']]
                        im = imgs[t.get('source', 0)]
                        if im is not None:
                            c = c * sample(im, accessor(j, d, bo, at['TEXCOORD_0']).astype(np.float64))
                    col = c[:, :3]
                if 'COLOR_0' in at:
                    cc = accessor(j, d, bo, at['COLOR_0']).astype(np.float32)
                    col = col * cc[:, :3]
                idx = accessor(j, d, bo, pr['indices']).reshape(-1).astype(np.int64)
                P.append(p4[:, :3]); N.append(nm); C.append(col); I.append(idx + base)
                base += len(pos)
        for c in n.get('children', []):
            walk(c, G)

    sc = j['scenes'][j.get('scene', 0)]
    for r in sc['nodes']:
        walk(r, np.eye(4))
    P = np.concatenate(P); N = np.concatenate(N); C = np.concatenate(C); I = np.concatenate(I)
    if len(I) // 3 > maxtri or len(P) > 65000:
        raise ValueError('modelo grande demais: %d tris' % (len(I) // 3))
    if C.mean() < 0.1:  # material sem textura legível: usa cor neutra clara
        C = np.ones_like(C) * np.array(FALLBACK, dtype=np.float32)
    lo, hi = P.min(0), P.max(0)
    ext = hi - lo
    H = max(ext[1], 1e-6)
    P = (P - np.array([(lo[0] + hi[0]) / 2, lo[1], (lo[2] + hi[2]) / 2])) / H
    buf = io.BytesIO()
    buf.write(b'RMB1' + struct.pack('<IIfff', len(P), len(I), ext[1], ext[0], ext[2]))
    buf.write(P.astype('<f4').tobytes())
    buf.write(np.clip(np.round(N * 127), -127, 127).astype(np.int8).tobytes())
    buf.write(np.clip(np.round(C * 255), 0, 255).astype(np.uint8).tobytes())
    buf.write(I.astype('<u2').tobytes())
    open(out, 'wb').write(buf.getvalue())
    return len(P), len(I) // 3, ext


if __name__ == '__main__':
    od = sys.argv[1]
    os.makedirs(od, exist_ok=True)
    for a in sys.argv[2:]:
        name, path = a.split('=', 1)
        try:
            v, t, e = convert(path, os.path.join(od, name + '.rmb'))
            print('%-14s v=%5d tris=%5d  %.2f x %.2f x %.2f m' % (name, v, t, e[0], e[1], e[2]))
        except Exception as ex:
            print('FALHOU', name, ex)

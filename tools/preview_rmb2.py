#!/usr/bin/env python3
"""Folha de pre-visualizacao de modelos RMB2 (render ortografico em numpy/PIL, textura amostrada, z-buffer).
Uso: python3 -I tools/preview_rmb2.py DIR SAIDA.png nome1 nome2 ... [--cell=200] [--cols=6]
Vista lateral: +x (frente do modelo) aponta para a DIREITA, camera olhando de +z, levemente de cima."""
import sys, os, struct
import numpy as np
from PIL import Image, ImageDraw


def load(d, name):
    b = open(os.path.join(d, name + '.rmb'), 'rb').read()
    nv, ni, nf, ng = struct.unpack_from('<IIII', b, 4)
    off = 32
    grp = []
    for g in range(ng):
        grp.append(struct.unpack_from('<IIiI', b, off)); off += 16
    uv = np.frombuffer(b, '<f4', nv * 2, off).reshape(-1, 2); off += 8 * nv
    col = np.frombuffer(b, np.uint8, nv * 3, off).reshape(-1, 3) / 255.0; off += 3 * nv
    pos = np.frombuffer(b, '<f4', nv * 3, off).reshape(-1, 3); off += 12 * nv
    nrm = np.frombuffer(b, np.int8, nv * 3, off).reshape(-1, 3) / 127.0
    idx = np.frombuffer(b, '<u2', ni, len(b) - 2 * ni).astype(np.int64).reshape(-1, 3)
    texs = {}
    for g in grp:
        if g[2] >= 0 and g[2] not in texs:
            for e in ('jpg', 'png'):
                p = os.path.join(d, '%s_%d.%s' % (name, g[2], e))
                if os.path.exists(p):
                    texs[g[2]] = np.asarray(Image.open(p).convert('RGBA'), dtype=np.float32) / 255.0
    return pos, nrm, uv, col, idx, grp, texs


def render(d, name, S, yaw=25.0, pitch=20.0):
    pos, nrm, uv, col, idx, grp, texs = load(d, name)
    ex = pos.max(0) - pos.min(0)
    cy, cp = np.cos(np.radians(yaw)), np.sin(np.radians(yaw))
    ct, st = np.cos(np.radians(pitch)), np.sin(np.radians(pitch))
    Ry = np.array([[cy, 0, cp], [0, 1, 0], [-cp, 0, cy]])   # gira em torno de y
    Rx = np.array([[1, 0, 0], [0, ct, -st], [0, st, ct]])
    R = Rx @ Ry
    P = (pos - [0, 0.5, 0]) @ R.T
    N = nrm @ R.T
    ext = max(np.abs(P[:, 0]).max() * 2, np.abs(P[:, 1]).max() * 2, 1e-3)
    sc = S * 0.9 / ext
    X = P[:, 0] * sc + S / 2
    Y = S / 2 - P[:, 1] * sc
    Z = P[:, 2]
    img = np.full((S, S, 3), 0.92, np.float32)
    zb = np.full((S, S), -1e9, np.float32)
    tri_group = np.zeros(len(idx), np.int64)
    for gi, g in enumerate(grp):
        tri_group[g[0] // 3:(g[0] + g[1]) // 3] = gi
    light = np.array([0.4, 0.8, 0.5]); light /= np.linalg.norm(light)
    for t in range(len(idx)):
        a, b, c = idx[t]
        x0, x1 = int(max(0, np.floor(min(X[a], X[b], X[c])))), int(min(S - 1, np.ceil(max(X[a], X[b], X[c]))))
        y0, y1 = int(max(0, np.floor(min(Y[a], Y[b], Y[c])))), int(min(S - 1, np.ceil(max(Y[a], Y[b], Y[c]))))
        if x1 < x0 or y1 < y0:
            continue
        den = (Y[b] - Y[c]) * (X[a] - X[c]) + (X[c] - X[b]) * (Y[a] - Y[c])
        if abs(den) < 1e-9:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        l1 = ((Y[b] - Y[c]) * (gx - X[c]) + (X[c] - X[b]) * (gy - Y[c])) / den
        l2 = ((Y[c] - Y[a]) * (gx - X[c]) + (X[a] - X[c]) * (gy - Y[c])) / den
        l3 = 1 - l1 - l2
        m = (l1 >= -1e-4) & (l2 >= -1e-4) & (l3 >= -1e-4)
        if not m.any():
            continue
        z = l1 * Z[a] + l2 * Z[b] + l3 * Z[c]
        u = l1 * uv[a, 0] + l2 * uv[b, 0] + l3 * uv[c, 0]
        v = l1 * uv[a, 1] + l2 * uv[b, 1] + l3 * uv[c, 1]
        g = grp[tri_group[t]]
        cl = l1[..., None] * col[a] + l2[..., None] * col[b] + l3[..., None] * col[c]
        if g[2] in texs:
            T = texs[g[2]]
            tx = (np.mod(u, 1.0) * (T.shape[1] - 1)).astype(int)
            ty = (np.mod(v, 1.0) * (T.shape[0] - 1)).astype(int)
            tc = T[ty, tx]
            m &= tc[..., 3] > 0.5
            cl = cl * tc[..., :3]
        nn = l1[..., None] * N[a] + l2[..., None] * N[b] + l3[..., None] * N[c]
        nn = nn / np.maximum(np.linalg.norm(nn, axis=-1, keepdims=True), 1e-6)
        nl = nn @ (R @ light)
        sh = 0.45 + 0.55 * np.abs(nl)
        m &= z > zb[y0:y1 + 1, x0:x1 + 1]
        sub = img[y0:y1 + 1, x0:x1 + 1]
        sub[m] = np.clip(cl * sh[..., None], 0, 1)[m]
        zb[y0:y1 + 1, x0:x1 + 1][m] = z[m]
    return Image.fromarray((img * 255).astype(np.uint8)), ex


def main():
    a = [x for x in sys.argv[1:] if not x.startswith('--')]
    opt = dict(x[2:].split('=') for x in sys.argv[1:] if x.startswith('--'))
    d, out, names = a[0], a[1], a[2:]
    S = int(opt.get('cell', 200)); cols = int(opt.get('cols', 6))
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * S, rows * S), (255, 255, 255))
    dr = ImageDraw.Draw(sheet)
    for i, n in enumerate(names):
        im, ex = render(d, n, S, float(opt.get('yaw', 25)), float(opt.get('pitch', 20)))
        x, y = (i % cols) * S, (i // cols) * S
        sheet.paste(im, (x, y))
        dr.text((x + 3, y + 2), n, fill=(0, 0, 0))
        dr.rectangle([x, y, x + S - 1, y + S - 1], outline=(180, 180, 180))
    sheet.save(out)


if __name__ == '__main__':
    main()

#!/usr/bin/env python3
"""Pré-visualização de modelos RMB2 (rasterizador numpy/PIL com textura, z-buffer, recorte alfa).

Uso: python3 -I tools/rmb2_preview.py <dir_rmb2> <nome> <saida.png> [quadros ex: 0,1,3,7] [zoom_cabeca]
Lê o .rmb exatamente como o Renderer3D (para validar o arquivo gravado) e desenha os quadros pedidos
em uma grade, vistos de 3/4 (frente = +x do modelo).
"""
import sys, os, struct
import numpy as np
from PIL import Image

Q = 12000.0


def load_rmb2(path):
    d = open(path, 'rb').read()
    assert d[:4] == b'RMB2'
    nv, ni, nf, ng = struct.unpack_from('<IIII', d, 4)
    dims = struct.unpack_from('<fff', d, 20)
    o = 32
    groups = []
    for _ in range(ng):
        groups.append(struct.unpack_from('<IIiI', d, o)); o += 16
    uv = np.frombuffer(d, '<f4', nv * 2, o).reshape(nv, 2); o += nv * 8
    col = np.frombuffer(d, np.uint8, nv * 3, o).reshape(nv, 3); o += nv * 3
    frames = []
    for f in range(nf):
        if f == 0:
            p = np.frombuffer(d, '<f4', nv * 3, o).reshape(nv, 3); o += nv * 12
        else:
            p = np.frombuffer(d, '<i2', nv * 3, o).reshape(nv, 3).astype(np.float32) / Q; o += nv * 6
        n = np.frombuffer(d, np.int8, nv * 3, o).reshape(nv, 3).astype(np.float32) / 127; o += nv * 3
        frames.append((p, n))
    idx = np.frombuffer(d, '<u2', ni, o).astype(np.int64)
    return dict(nv=nv, ni=ni, dims=dims, groups=groups, uv=uv, col=col, frames=frames, idx=idx)


def sample(tex, uv):
    h, w = tex.shape[:2]
    x = np.clip((uv[..., 0] % 1.0) * w - 0.5, 0, w - 1.001)
    y = np.clip((uv[..., 1] % 1.0) * h - 0.5, 0, h - 1.001)
    x0 = x.astype(int); y0 = y.astype(int); fx = (x - x0)[..., None]; fy = (y - y0)[..., None]
    t = tex.astype(np.float32)
    return (t[y0, x0] * (1 - fx) * (1 - fy) + t[y0, x0 + 1] * fx * (1 - fy) + t[y0 + 1, x0] * (1 - fx) * fy + t[y0 + 1, x0 + 1] * fx * fy)


def render(m, frame, texs, W, H, yaw=35.0, center=(0, 0.5), scale=None, bg=(70, 78, 92)):
    """Ortográfico. Modelo: altura 1, frente +x. yaw gira em torno de y."""
    p, n = m['frames'][frame]
    a = np.radians(yaw)
    R = np.array([[np.cos(a), 0, np.sin(a)], [0, 1, 0], [-np.sin(a), 0, np.cos(a)]])
    P = p @ R.T; N = n @ R.T
    # câmera olha para +x do modelo (de frente): tela x = -z', y = y', profundidade = x'
    sc = scale or (H * 0.92)
    sx = W / 2 + (-P[:, 2] - center[0]) * sc
    sy = H / 2 - (P[:, 1] - center[1]) * sc
    zb = np.full((H, W), 1e9, np.float32)
    img = np.zeros((H, W, 3), np.float32); img[:] = bg
    L = np.array([0.55, 0.7, -0.3]); L /= np.linalg.norm(L)
    shade = np.clip(N @ L, 0, 1) * 0.75 + 0.35
    idx = m['idx'].reshape(-1, 3)
    for gi, (first, cnt, tid, flags) in enumerate(m['groups']):
        tex = texs.get(tid) if tid >= 0 else None
        T = idx[first // 3:(first + cnt) // 3]
        for t in T:
            a_, b_, c_ = t
            x0, y0, x1, y1 = sx[a_], sy[a_], sx[b_], sy[b_]
            x2, y2 = sx[c_], sy[c_]
            minx = int(max(0, np.floor(min(x0, x1, x2)))); maxx = int(min(W - 1, np.ceil(max(x0, x1, x2))))
            miny = int(max(0, np.floor(min(y0, y1, y2)))); maxy = int(min(H - 1, np.ceil(max(y0, y1, y2))))
            if minx > maxx or miny > maxy:
                continue
            den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
            if abs(den) < 1e-9:
                continue
            xs = np.arange(minx, maxx + 1) + 0.5; ys = np.arange(miny, maxy + 1) + 0.5
            gx, gy = np.meshgrid(xs, ys)
            l0 = ((y1 - y2) * (gx - x2) + (x2 - x1) * (gy - y2)) / den
            l1 = ((y2 - y0) * (gx - x2) + (x0 - x2) * (gy - y2)) / den
            l2 = 1 - l0 - l1
            ins = (l0 >= -1e-4) & (l1 >= -1e-4) & (l2 >= -1e-4)
            if not ins.any():
                continue
            z = -(l0 * P[a_, 0] + l1 * P[b_, 0] + l2 * P[c_, 0])
            sub = zb[miny:maxy + 1, minx:maxx + 1]
            ok = ins & (z < sub)
            if not ok.any():
                continue
            uvv = l0[..., None] * m['uv'][a_] + l1[..., None] * m['uv'][b_] + l2[..., None] * m['uv'][c_]
            base = (l0[..., None] * m['col'][a_] + l1[..., None] * m['col'][b_] + l2[..., None] * m['col'][c_]) / 255.0
            sh = l0 * shade[a_] + l1 * shade[b_] + l2 * shade[c_]
            if tex is not None:
                tc = sample(tex, uvv)
                rgb = tc[..., :3] * base
                if flags & 1 and tex.shape[2] == 4:
                    ok = ok & (tc[..., 3] > 128)
            else:
                rgb = base * 255
            if not ok.any():
                continue
            out = rgb * sh[..., None]
            sub[ok] = z[ok]
            region = img[miny:maxy + 1, minx:maxx + 1]
            region[ok] = out[ok]
    return np.clip(img, 0, 255).astype(np.uint8)


def load_texs(d, name, m):
    texs = {}
    for g in m['groups']:
        tid = g[2]
        if tid >= 0 and tid not in texs:
            for ext in ('png', 'jpg'):
                f = os.path.join(d, '%s_%d.%s' % (name, tid, ext))
                if os.path.exists(f):
                    im = Image.open(f)
                    texs[tid] = np.asarray(im.convert('RGBA' if ext == 'png' else 'RGB'))
    return texs


if __name__ == '__main__':
    d, name, out = sys.argv[1:4]
    frames = [int(x) for x in sys.argv[4].split(',')] if len(sys.argv) > 4 else [0, 1, 3, 5, 7, 8, 9, 10, 11, 12]
    m = load_rmb2(os.path.join(d, name + '.rmb'))
    texs = load_texs(d, name, m)
    cw, ch = 200, 380
    cols = len(frames)
    sheet = Image.new('RGB', (cw * cols + 340, ch), (70, 78, 92))
    for i, f in enumerate(frames):
        sheet.paste(Image.fromarray(render(m, f, texs, cw, ch, 35, (0, 0.5), ch * 0.9)), (i * cw, 0))
    # close da cabeça (frente) e perfil
    hd = render(m, 0, texs, 340, 380, 0, (0, 0.93), 1500)
    sheet.paste(Image.fromarray(hd), (cw * cols, 0))
    sheet.save(out)
    print(name, 'tris', m['ni'] // 3, 'verts', m['nv'], 'dims', m['dims'])

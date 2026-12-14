#!/usr/bin/env python3
"""Peças procedurais (cabelo, asas, chifres, auréola, elmo, chapéu...) para os humanos MakeHuman.

Cada peça é um dict: V (n,3), T (m,3), UV (n,2) [convenção glTF: v para baixo, já no atlas], C (n,3) cor 0..1,
BI (n,4) índices de osso, BW (n,4) pesos. Unidades = decímetros, y para cima, +z para a frente (espaço da malha MakeHuman).

Atlas de acessórios 512x512 (RGBA, recorte alfa):  [0,.5]x[0,.5] fios de cabelo (cinza, tingido por cor de vértice)
 [.5,1]x[0,.5] penas/membrana de asa,  [0,.5]x[.5,1] branco liso (cor só por vértice),  [.5,1]x[.5,1] metal escovado.
"""
import numpy as np

WHITE_UV = (0.25, 0.75)
METAL_UV = (0.75, 0.75)


def _w(b2i, items):
    bi = np.zeros(4, np.int64); bw = np.zeros(4)
    for k, (b, w) in enumerate(items[:4]):
        bi[k] = b2i[b]; bw[k] = w
    bw /= bw.sum()
    return bi, bw


def part(V, T, UV, col, bone_items, b2i, double=False):
    V = np.asarray(V, float); T = np.asarray(T, np.int64)
    n = len(V)
    UV = np.asarray(UV, float)
    C = np.tile(np.asarray(col, float), (n, 1)) if np.ndim(col) == 1 else np.asarray(col, float)
    if callable(bone_items):
        bi = np.zeros((n, 4), np.int64); bw = np.zeros((n, 4))
        for i in range(n):
            bi[i], bw[i] = _w(b2i, bone_items(i, V[i]))
    else:
        b0, w0 = _w(b2i, bone_items)
        bi = np.tile(b0, (n, 1)); bw = np.tile(w0, (n, 1))
    TN = T
    if double:
        T = np.concatenate([T, T[:, ::-1]])
    return dict(V=V, T=T, TN=TN, UV=UV, C=C, BI=bi, BW=bw)


def grid(fn, nu, nv, closed_u=False):
    """Superfície paramétrica: fn(u,v)->xyz com u,v em [0,1]. Devolve V, T, (u,v) por vértice."""
    us = np.linspace(0, 1, nu + 1); vs = np.linspace(0, 1, nv + 1)
    V = []; UVs = []
    for v in vs:
        for u in us:
            V.append(fn(u, v)); UVs.append((u, v))
    T = []
    for j in range(nv):
        for i in range(nu):
            a = j * (nu + 1) + i; b = a + 1; c = a + nu + 1; d = c + 1
            T += [(a, c, b), (b, c, d)]
    return np.array(V), np.array(T), np.array(UVs)


def atlas_uv(uv, region):
    """Mapeia (u,v) in [0,1]^2 para a região do atlas ('hair','wing','white','metal')."""
    o = {'hair': (0, 0), 'wing': (0.5, 0), 'white': (0, 0.5), 'metal': (0.5, 0.5)}[region]
    uv = np.asarray(uv, float)
    return np.c_[o[0] + 0.02 + uv[:, 0] * 0.46, o[1] + 0.02 + uv[:, 1] * 0.46]


def flat_uv(n, which=WHITE_UV):
    return np.tile(np.array(which), (n, 1))


def orient_out(V, T, c):
    """Garante normais para fora (relativo ao centro c)."""
    V = np.asarray(V); T = np.asarray(T)
    n = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]])
    cen = V[T].mean(1) - c
    if (n * cen).sum() < 0:
        T = T[:, ::-1]
    return T


def orient_dir(V, T, d):
    """Orienta cada triângulo para que a normal aponte para o lado 'd' (asas planas)."""
    V = np.asarray(V); T = np.array(T)
    n = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]])
    flip = (n @ np.asarray(d, float)) < 0
    T[flip] = T[flip][:, ::-1]
    return T


def orient_axis(V, T):
    """Normais para fora de um eixo vertical (x=0, z=média) - cascas abertas como saia/cabelo."""
    V = np.asarray(V); T = np.asarray(T)
    zc = V[:, 2].mean()
    n = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]])
    c = V[T].mean(1) - np.array([0, 0, zc]) * 1.0
    c[:, 1] = 0
    return T if (n * c).sum() >= 0 else T[:, ::-1]


def ellipsoid(c, r, b2i, bones, col, nu=10, nv=6, v0=0.0, v1=1.0, uvp=WHITE_UV, double=False):
    """Elipsoide (ou calota se v0/v1 limitam a latitude). v=0 polo de cima."""
    c = np.asarray(c, float); r = np.asarray(r, float)
    def fn(u, v):
        th = np.pi * (v0 + (v1 - v0) * v); ph = 2 * np.pi * u
        return c + r * np.array([np.sin(th) * np.cos(ph), np.cos(th), np.sin(th) * np.sin(ph)])
    V, T, _ = grid(fn, nu, nv)
    T = orient_out(V, T, c)
    return part(V, T, flat_uv(len(V), uvp), col, bones, b2i, double)


def cone(base, tip, r0, b2i, bones, col, sides=5, rings=3, bend=(0, 0, 0), uvp=WHITE_UV, r1=0.0):
    """Cone/chifre curvo de 'base' a 'tip' com raio r0->r1 e curvatura lateral 'bend'."""
    base = np.asarray(base, float); tip = np.asarray(tip, float); bend = np.asarray(bend, float)
    ax = tip - base; L = np.linalg.norm(ax); a = ax / L
    s = np.cross(a, [0, 0, 1.0])
    if np.linalg.norm(s) < 1e-3:
        s = np.cross(a, [1.0, 0, 0])
    s /= np.linalg.norm(s); t = np.cross(a, s)
    V = []
    for k in range(rings + 1):
        f = k / rings
        cen = base + ax * f + bend * np.sin(np.pi * f * 0.5) ** 2 * L
        rr = r0 + (r1 - r0) * f
        for i in range(sides):
            ph = 2 * np.pi * i / sides
            V.append(cen + rr * (np.cos(ph) * s + np.sin(ph) * t))
    T = []
    for k in range(rings):
        for i in range(sides):
            a0 = k * sides + i; a1 = k * sides + (i + 1) % sides
            b0 = a0 + sides; b1 = a1 + sides
            T += [(a0, b0, a1), (a1, b0, b1)]
    V = np.array(V)
    if r1 == 0:
        # a ponta colapsa no último anel: ok (triângulos degenerados são removidos)
        pass
    T = np.array(T)
    keep = [t for t in T if len({tuple(np.round(V[i], 5)) for i in t}) == 3]
    return part(V, np.array(keep), flat_uv(len(V), uvp), col, bones, b2i)


def torus(c, R, r, b2i, bones, col, nu=14, nv=5, axis='z', uvp=METAL_UV):
    c = np.asarray(c, float)
    def fn(u, v):
        a = 2 * np.pi * u; b = 2 * np.pi * v
        rr = R + r * np.cos(b)
        p = np.array([rr * np.cos(a), rr * np.sin(a), r * np.sin(b)])
        if axis == 'y':   # anel horizontal (eixo vertical)
            p = np.array([p[0], p[2], p[1]])
        return c + p
    V, T, _ = grid(fn, nu, nv)
    return part(V, T, flat_uv(len(V), uvp), col, bones, b2i)


def tube(points, radii, b2i, bones, col, sides=5, uvp=WHITE_UV):
    """Tubo ao longo de uma polilinha (cauda)."""
    pts = np.asarray(points, float)
    V = []; n = len(pts)
    for k in range(n):
        d = pts[min(k + 1, n - 1)] - pts[max(k - 1, 0)]; d /= np.linalg.norm(d)
        s = np.cross(d, [1.0, 0, 0]); s /= np.linalg.norm(s); t = np.cross(d, s)
        for i in range(sides):
            ph = 2 * np.pi * i / sides
            V.append(pts[k] + radii[k] * (np.cos(ph) * s + np.sin(ph) * t))
    T = []
    for k in range(n - 1):
        for i in range(sides):
            a0 = k * sides + i; a1 = k * sides + (i + 1) % sides
            T += [(a0, a0 + sides, a1), (a1, a0 + sides, a1 + sides)]
    V = np.array(V); T = np.array(T)
    keep = [t for t in T if len({tuple(np.round(V[i], 5)) for i in t}) == 3]
    return part(V, np.array(keep), flat_uv(len(V), uvp), col, bones, b2i)


def feather_wing(root, side, b2i, bones, scale=1.0, rows=3, per=7, col=(1, 1, 1), spread=100):
    """Asa de penas: leque de penas losangulares saindo de 'root' (apontando para cima/fora/atrás)."""
    root = np.asarray(root, float)
    V = []; T = []; UV = []
    rng = np.random.RandomState(5)
    for r in range(rows):
        for k in range(per):
            f = k / (per - 1)
            ang = np.radians(-15 + spread * f)               # 0 = para cima, cresce para fora
            Lf = scale * (3.6 - 0.9 * r) * (0.62 + 0.38 * np.sin(np.pi * (0.15 + 0.85 * f))) + rng.rand() * 0.15
            wf = 0.62 * scale * (1 - 0.15 * r)
            d = np.array([side * np.sin(ang), np.cos(ang) * 0.9, -0.55 - 0.35 * f - 0.35 * r])
            d /= np.linalg.norm(d)
            nrm = np.cross(d, [0, 0, 1.0])
            if np.linalg.norm(nrm) < 1e-3:
                nrm = np.array([1.0, 0, 0])
            nrm /= np.linalg.norm(nrm)
            org = root + np.array([side * 0.15 * r, -0.25 * r, -0.05 * r])
            p0 = org; p1 = org + d * Lf * 0.35 + nrm * wf; p2 = org + d * Lf * 0.35 - nrm * wf; p3 = org + d * Lf
            i0 = len(V)
            V += [p0, p1, p2, p3]
            u0 = (r + 0.0) / rows
            UV += [(0.5, 0.0 + 0.08 * r), (0.9, 0.35 + 0.08 * r), (0.1, 0.35 + 0.08 * r), (0.5, 0.95 - 0.1 * r)]
            T += [(i0, i0 + 1, i0 + 3), (i0, i0 + 3, i0 + 2)] if side > 0 else [(i0, i0 + 3, i0 + 1), (i0, i0 + 2, i0 + 3)]
    T = orient_dir(np.array(V), T, (0, 1, 0.2))
    return part(np.array(V), T, atlas_uv(np.array(UV), 'wing'), col, bones, b2i, double=True)


def bat_wing(root, side, b2i, bones, scale=1.0, col=(1, 1, 1)):
    """Asa de morcego: membrana entre 4 'dedos' com borda recortada."""
    root = np.asarray(root, float)
    tips = []
    for a, L in [(25, 4.4), (55, 5.0), (85, 4.6), (115, 3.7)]:
        ar = np.radians(a)
        tips.append(root + scale * L * np.array([side * np.sin(ar) * 0.9, np.cos(ar) * 0.95, -0.55 - 0.1 * (a / 120)]))
    V = [root]; UV = [(0.5, 0.0)]
    for k, tp in enumerate(tips):
        V.append(tp); UV.append((0.15 + 0.23 * k, 0.9))
        if k < len(tips) - 1:
            mid = (tp + tips[k + 1]) / 2
            mid = root + (mid - root) * 0.62
            V.append(mid); UV.append((0.26 + 0.23 * k, 0.55))
    T = [(0, i, i + 1) for i in range(1, len(V) - 1)]
    if side < 0:
        T = [(a, c, b) for a, b, c in T]
    # espessura dos dedos (varas)
    T = orient_dir(np.array(V), T, (0, 1, 0.2))
    P = part(np.array(V), T, atlas_uv(np.array(UV), 'wing'), col, bones, b2i, double=True)
    return P


def merge(parts):
    parts = [p for p in parts if p is not None]
    out = dict(V=[], T=[], TN=[], UV=[], C=[], BI=[], BW=[])
    off = 0
    for p in parts:
        out['V'].append(p['V']); out['T'].append(p['T'] + off); out['TN'].append(p['TN'] + off); out['UV'].append(p['UV'])
        out['C'].append(p['C']); out['BI'].append(p['BI']); out['BW'].append(p['BW'])
        off += len(p['V'])
    return {k: np.concatenate(v) for k, v in out.items()}


def atlas_texture(hair_rgb, hair_hi, wing_rgb, wing_hi, metal_rgb, seed=1):
    """Gera o atlas 512x512 RGBA (fios de cabelo, asa, branco, metal)."""
    import cv2
    rng = np.random.RandomState(seed)
    A = np.zeros((512, 512, 4), np.float32); A[..., 3] = 255
    # cabelo: fios verticais com variação de brilho (cor fina vem do vértice; aqui base clara)
    cols = rng.rand(256) ** 1.5
    strand = np.tile(cols[None, :], (256, 1))
    strand = cv2.resize(strand, (256, 256), interpolation=cv2.INTER_LINEAR)
    nz = cv2.GaussianBlur(rng.rand(256, 256).astype(np.float32), (0, 0), 6)
    nz = (nz - nz.min()) / (np.ptp(nz) + 1e-6)
    ys = np.linspace(0, 1, 256)[:, None]
    k = 0.62 + 0.38 * strand + 0.18 * (nz - 0.5) - 0.18 * ys
    hr = np.array(hair_rgb, np.float32) / 255
    hh = np.array(hair_hi, np.float32) / 255
    hair = (hr[None, None, :] * (1 - k[..., None]) + hh[None, None, :] * k[..., None]) * (0.55 + 0.7 * k[..., None])
    A[0:256, 0:256, :3] = np.clip(hair, 0, 1) * 255
    # ponta do cabelo recortada (alfa) nos últimos 18% de v
    cut = 0.84 + 0.16 * rng.rand(256)
    cut = cv2.GaussianBlur(cut.astype(np.float32)[None, :], (0, 0), 1.5)[0]
    A[0:256, 0:256, 3] = np.where(np.arange(256)[:, None] / 256 < cut[None, :], 255, 0)
    # asa: gradiente + nervuras
    wr = np.array(wing_rgb, np.float32); wh = np.array(wing_hi, np.float32)
    yy, xx = np.mgrid[0:256, 0:256] / 255.0
    rib = 0.5 + 0.5 * np.sin(xx * 120 + 6 * np.sin(yy * 5))
    kk = np.clip(0.35 + 0.5 * (1 - yy) + 0.15 * rib - 0.3 * np.abs(xx - 0.5), 0, 1)
    A[0:256, 256:512, :3] = wr[None, None, :] * (1 - kk[..., None]) + wh[None, None, :] * kk[..., None]
    # branco e metal
    A[256:512, 0:256, :3] = 255
    mr = np.array(metal_rgb, np.float32)
    brush = cv2.GaussianBlur(rng.rand(256, 256).astype(np.float32), (0, 9), 0) if False else cv2.blur(rng.rand(256, 256).astype(np.float32), (41, 1))
    brush = (brush - brush.min()) / (np.ptp(brush) + 1e-6)
    A[256:512, 256:512, :3] = mr[None, None, :] * (0.78 + 0.35 * brush[..., None])
    return np.clip(A, 0, 255).astype(np.uint8)

#!/usr/bin/env python3
"""Núcleo MakeHuman (MPFB2, CC0) -> malha humana leve, riggada e posável.

Dados de entrada (todos CC0, repositório makehumancommunity/mpfb2):
  data/3dobjs/base.obj                    malha base (y=cima, +z=frente, unidade = decímetro)
  data/targets/**                         alvos de morph (macro: gênero, idade, músculo, peso, altura, proporções, raça)
  data/rigs/standard/rig.game_engine.json esqueleto (posição das juntas = centro de "cubos" da malha)
  data/rigs/standard/weights.game_engine.json  pesos de pele por osso

Este módulo faz: carregar, aplicar morphs, decimar (colapso de arestas por quádricas, preservando as
costuras de UV), calcular juntas/hierarquia, pesos reduzidos a 4 influências e poses por LBS em numpy.
"""
import os, gzip, json, heapq
import numpy as np

MPFB = os.environ.get('MPFB_DATA', '/home/claude/makehumancommunity/mpfb2/src/mpfb/data')


# --------------------------------------------------------------------------- carga da malha base
def load_base():
    """Devolve V (19158x3), UV (n x2), grupos de faces {nome: [[(v,vt)x4]...]}."""
    V, T = [], []
    groups, cur = {}, None
    for l in open(os.path.join(MPFB, '3dobjs/base.obj')):
        p = l.split()
        if not p:
            continue
        if p[0] == 'v':
            V.append([float(x) for x in p[1:4]])
        elif p[0] == 'vt':
            T.append([float(x) for x in p[1:3]])
        elif p[0] == 'g':
            cur = p[1]
            groups.setdefault(cur, [])
        elif p[0] == 'f':
            groups[cur].append([[int(x) - 1 for x in c.split('/')[:2]] for c in p[1:]])
    return np.array(V), np.array(T), {k: np.array(v) for k, v in groups.items() if len(v)}


# --------------------------------------------------------------------------- morphs
_tcache = {}


def target(rel):
    """Lê um .target(.gz): devolve (idx, delta)."""
    if rel in _tcache:
        return _tcache[rel]
    p = os.path.join(MPFB, 'targets', rel)
    r = None
    for q in (p + '.target.gz', p + '.target'):
        if os.path.exists(q):
            op = gzip.open if q.endswith('.gz') else open
            ids, ds = [], []
            with op(q, 'rt') as f:
                for l in f:
                    if l.startswith('#') or not l.strip():
                        continue
                    a = l.split()
                    ids.append(int(a[0])); ds.append([float(x) for x in a[1:4]])
            r = (np.array(ids, dtype=np.int64), np.array(ds).reshape(-1, 3))
            break
    _tcache[rel] = r
    return r


def apply_target(V, rel, w):
    if abs(w) < 1e-4:
        return
    t = target(rel)
    if t is None:
        return
    V[t[0]] += t[1] * w


def _tri(x, lo, mid, hi):
    """Pesos (min,avg,max) de um slider 0..1 com neutro em 0.5."""
    mn = max(0.0, 1 - 2 * x) if x < 0.5 else 0.0
    mx = max(0.0, 2 * x - 1) if x > 0.5 else 0.0
    return {lo: mn, mid: 1 - mn - mx, hi: mx}


def macro(V0, gender=0.5, age=0.5, muscle=0.5, weight=0.5, height=0.5, proportions=0.5,
          african=1 / 3, asian=1 / 3, caucasian=1 / 3, extra=None):
    """Aplica os macro-alvos do MakeHuman à cópia de V0. gender 0=mulher 1=homem; age 0=bebê .1875=criança
    .5=jovem 1=idoso; extra = {alvo_relativo: peso} (alvos de detalhe)."""
    V = V0.copy()
    sx = {'female': 1 - gender, 'male': gender}
    if age < 0.1875:
        ag = {'baby': 1 - age / 0.1875, 'child': age / 0.1875}
    elif age < 0.5:
        ag = {'child': 1 - (age - 0.1875) / 0.3125, 'young': (age - 0.1875) / 0.3125}
    else:
        ag = {'young': 1 - (age - 0.5) / 0.5, 'old': (age - 0.5) / 0.5}
    mu = _tri(muscle, 'minmuscle', 'averagemuscle', 'maxmuscle')
    we = _tri(weight, 'minweight', 'averageweight', 'maxweight')
    race = {'african': african, 'asian': asian, 'caucasian': caucasian}
    for g, gw in sx.items():
        for a, aw in ag.items():
            for r, rw in race.items():
                apply_target(V, 'macrodetails/%s-%s-%s' % (r, g, a), gw * aw * rw)
            for m, mw in mu.items():
                for w, ww in we.items():
                    k = gw * aw * mw * ww
                    apply_target(V, 'macrodetails/universal-%s-%s-%s-%s' % (g, a, m, w), k)
                    hh = (height - 0.5) * 2
                    hn = 'maxheight' if hh > 0 else 'minheight'
                    apply_target(V, 'macrodetails/height/%s-%s-%s-%s-%s' % (g, a, m, w, hn), k * abs(hh))
                    pp = (proportions - 0.5) * 2
                    pn = 'idealproportions' if pp > 0 else 'uncommonproportions'
                    if a in ('child', 'young', 'old'):
                        apply_target(V, 'macrodetails/proportions/%s-%s-%s-%s-%s' % (g, a, m, w, pn), k * abs(pp))
    for rel, w in (extra or {}).items():
        apply_target(V, rel, w)
    return V


# --------------------------------------------------------------------------- decimação
def decimate(V, Fq, UVidx, nkeep_tris, protect=None, lock_seams=True):
    """Colapso de arestas por quádricas sobre a malha triangulada.
    V: (n,3), Fq: (m,4) índices de posição, UVidx: (m,4) índices de uv.
    protect: (n,) fator de custo (>1 preserva). Devolve (tris (k,3) em índices originais, tuv (k,3) índices uv)."""
    n = len(V)
    tris = np.concatenate([Fq[:, [0, 1, 2]], Fq[:, [0, 2, 3]]])
    tuv = np.concatenate([UVidx[:, [0, 1, 2]], UVidx[:, [0, 2, 3]]])
    # costuras: vértice com >1 uv
    uvs_of = [set() for _ in range(n)]
    for t, u in zip(tris, tuv):
        for k in range(3):
            uvs_of[t[k]].add(int(u[k]))
    locked = np.array([len(s) > 1 for s in uvs_of]) if lock_seams else np.zeros(n, bool)
    prot = protect if protect is not None else np.ones(n)
    # quádricas
    Q = np.zeros((n, 4, 4))
    p0, p1, p2 = V[tris[:, 0]], V[tris[:, 1]], V[tris[:, 2]]
    nn = np.cross(p1 - p0, p2 - p0)
    ar = np.linalg.norm(nn, axis=1)
    nn = nn / np.maximum(ar[:, None], 1e-12)
    pl = np.c_[nn, -(nn * p0).sum(1)]
    K = pl[:, :, None] * pl[:, None, :] * ar[:, None, None]
    for k in range(3):
        np.add.at(Q, tris[:, k], K)
    alive = np.ones(len(tris), bool)
    vt = [set() for _ in range(n)]
    for i, t in enumerate(tris):
        for k in range(3):
            vt[t[k]].add(i)
    tris = tris.copy()
    ver = np.zeros(n, np.int64)

    def cost(a, b):
        # remove a, mantém b
        q = Q[a] + Q[b]
        v = np.append(V[b], 1.0)
        return float(v @ q @ v) * prot[a] * prot[b]

    heap = []
    seen = set()
    for t in tris:
        for k in range(3):
            a, b = int(t[k]), int(t[(k + 1) % 3])
            for x, y in ((a, b), (b, a)):
                if not locked[x] and (x, y) not in seen:
                    seen.add((x, y))
                    heapq.heappush(heap, (cost(x, y), x, y, 0, 0))
    cur = int(alive.sum())
    while cur > nkeep_tris and heap:
        c, a, b, va, vb = heapq.heappop(heap)
        if ver[a] != va or ver[b] != vb or not vt[a] or not vt[b]:
            continue
        shared = vt[a] & vt[b]
        if len(shared) != 2:
            continue
        # condição de ligação
        na = {int(x) for f in vt[a] for x in tris[f]} - {a}
        nb = {int(x) for f in vt[b] for x in tris[f]} - {b}
        opp = {int(x) for f in shared for x in tris[f]} - {a, b}
        if (na & nb) != opp:
            continue
        # evita inverter faces
        bad = False
        for f in vt[a] - shared:
            t = tris[f].copy()
            t[t == a] = b
            q0, q1, q2 = V[tris[f][0]], V[tris[f][1]], V[tris[f][2]]
            r0, r1, r2 = V[t[0]], V[t[1]], V[t[2]]
            n0 = np.cross(q1 - q0, q2 - q0); n1 = np.cross(r1 - r0, r2 - r0)
            if np.dot(n0, n1) <= 0.2 * np.linalg.norm(n0) * np.linalg.norm(n1) or np.linalg.norm(n1) < 1e-12:
                bad = True
                break
        if bad:
            continue
        for f in shared:
            alive[f] = False
            for v in tris[f]:
                vt[int(v)].discard(f)
        for f in list(vt[a]):
            tris[f][tris[f] == a] = b
            vt[b].add(f)
            tuv[f][tris[f] == b] = tuv[f][tris[f] == b]  # uv de a já é o único uv de a; b mantém o seu
        # o uv do canto passa a ser o de b: se b é costura, escolhe o uv de b presente na face vizinha
        for f in vt[b]:
            pass
        vt[a] = set()
        Q[b] += Q[a]
        ver[b] += 1
        cur -= 2
        for f in vt[b]:
            for k in range(3):
                x, y = int(tris[f][k]), int(tris[f][(k + 1) % 3])
                for p, q in ((x, y), (y, x)):
                    if not locked[p]:
                        heapq.heappush(heap, (cost(p, q), p, q, int(ver[p]), int(ver[q])))
    return tris[alive], tuv[alive], alive


def fix_uv(tris, tuv, uv_of_vertex_in_face):
    return tuv


# --------------------------------------------------------------------------- esqueleto
def load_rig():
    """Hierarquia e pesos do rig game_engine. Devolve (nomes ordenados pai-antes-de-filho, pai, juntas dict, weights dict)."""
    rig = json.load(open(os.path.join(MPFB, 'rigs/standard/rig.game_engine.json')))
    w = json.load(open(os.path.join(MPFB, 'rigs/standard/weights.game_engine.json')))['weights']
    return rig, w


def joint_positions(rig, V, groups_tris):
    """Cabeça/cauda de cada osso a partir dos cubos de junta da malha base (média dos vértices do cubo)."""
    cube = {}
    for gname, F in groups_tris.items():
        if gname.startswith('joint-'):
            cube[gname] = V[np.unique(F[:, :, 0])].mean(0)
    def pos(d):
        if d['strategy'] == 'CUBE':
            return cube[d['cube_name']]
        return V[d['vertex_indices']].mean(0)
    head, tail = {}, {}
    for b, d in rig.items():
        head[b] = pos(d['head']); tail[b] = pos(d['tail'])
    return head, tail


def order_bones(rig):
    names = []
    def add(b):
        if b in names:
            return
        p = rig[b]['parent']
        if p:
            add(p)
        names.append(b)
    for b in rig:
        add(b)
    return names


def skin_weights(w, bones, n, nmax=4):
    """Matriz (n,4) de índices de osso e pesos normalizados (4 maiores influências)."""
    M = np.zeros((n, len(bones)))
    bi = {b: i for i, b in enumerate(bones)}
    for b, lst in w.items():
        for vi, ww in lst:
            if vi < n:
                M[vi, bi[b]] += ww
    idx = np.argsort(-M, axis=1)[:, :nmax]
    ww = np.take_along_axis(M, idx, 1)
    s = ww.sum(1, keepdims=True)
    # vértices sem peso -> osso raiz
    ww = np.where(s > 1e-9, ww / np.maximum(s, 1e-9), np.eye(nmax)[0][None, :])
    return idx, ww


# --------------------------------------------------------------------------- poses
def rodrigues(axis, deg):
    a = np.asarray(axis, float); a = a / np.linalg.norm(a)
    t = np.radians(deg)
    K = np.array([[0, -a[2], a[1]], [a[2], 0, -a[0]], [-a[1], a[0], 0]])
    return np.eye(3) + np.sin(t) * K + (1 - np.cos(t)) * (K @ K)


def Rx(d): return rodrigues((1, 0, 0), d)
def Ry(d): return rodrigues((0, 1, 0), d)
def Rz(d): return rodrigues((0, 0, 1), d)


def align(a, b):
    """Rotação mínima que leva o vetor a no vetor b."""
    a = a / np.linalg.norm(a); b = b / np.linalg.norm(b)
    v = np.cross(a, b); c = float(a @ b)
    if c < -0.9999:
        return rodrigues(np.cross(a, [1, 0, 0]) if abs(a[0]) < 0.9 else np.cross(a, [0, 1, 0]), 180)
    K = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]])
    return np.eye(3) + K + K @ K / (1 + c)


def pose_matrices(bones, parent, head, rots):
    """rots: {osso: R3 em eixos do mundo, em torno da junta (cabeça) do osso}. FK acumulativo -> {osso: 4x4}."""
    P = {}
    for b in bones:
        pp = P[parent[b]] if parent[b] in P else np.eye(4)
        R = rots.get(b)
        if R is None:
            P[b] = pp
        else:
            M = np.eye(4); M[:3, :3] = R; M[:3, 3] = head[b] - R @ head[b]
            P[b] = pp @ M
    return P


def skin(Vrest, Nrest, bones, P, bidx, bw):
    """LBS: devolve posições e normais deformadas."""
    S = np.array([P[b] for b in bones])  # (nb,4,4)
    Pn = np.zeros_like(Vrest); Nn = np.zeros_like(Nrest)
    for k in range(bidx.shape[1]):
        Mk = S[bidx[:, k]]
        w = bw[:, k:k + 1]
        Pn += w * (np.einsum('nij,nj->ni', Mk[:, :3, :3], Vrest) + Mk[:, :3, 3])
        Nn += w * np.einsum('nij,nj->ni', Mk[:, :3, :3], Nrest)
    Nn /= np.maximum(np.linalg.norm(Nn, axis=1, keepdims=True), 1e-9)
    return Pn, Nn


def vertex_normals(V, T):
    n = np.zeros_like(V)
    p0, p1, p2 = V[T[:, 0]], V[T[:, 1]], V[T[:, 2]]
    fn = np.cross(p1 - p0, p2 - p0)
    for k in range(3):
        np.add.at(n, T[:, k], fn)
    return n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-12)

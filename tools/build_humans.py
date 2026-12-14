#!/usr/bin/env python3
"""Gera os personagens humanos realistas do jogo (Plano A: MakeHuman/MPFB2, CC0) em formato RMB2.

Uso:  python3 -I tools/build_humans.py [saida=app/src/main/assets/rmb2] [nomes...]
Pré-requisito: clonar https://github.com/makehumancommunity/mpfb2 (CC0) em /home/claude/makehumancommunity/mpfb2
(ou definir MPFB_DATA=.../src/mpfb/data).

Pipeline: malha base MakeHuman -> macro-morphs (gênero/idade/músculo/peso/altura/raça) -> decimação por quádricas
(preservando costuras de UV) -> pesos do rig game_engine -> pintura procedural de pele/roupa/rosto em textura UV
(pintada por posição 3D, com máscaras de lábios/ouvidos/pálpebras do MPFB) -> cabelo/asas/chifres procedurais ->
13 quadros por LBS (parado, andar x6, ataque x4, magia, pulo) -> RMB2.  Nada é copiado de modelos de terceiros
além das malhas/alvos/pesos/máscaras CC0 do MakeHuman.
"""
import sys, os, io, struct, gzip, json, time
import numpy as np
import cv2
from PIL import Image
from scipy import ndimage
from scipy.spatial import cKDTree
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mh_core as mc
import mh_parts as mp

TEX = 1024            # textura do corpo
TARGET_TRIS = 5600    # triângulos do corpo após decimação
Q = 12000.0
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# ------------------------------------------------------------------------------------------ especificações
def S(**k): return k

SPECS = {
 'char_race0': S(  # Humano
    gender=0.92, age=0.5, muscle=0.58, weight=0.5, height=0.58, prop=0.6, race=(0.15, 0.15, 0.7),
    extra={'head/head-oval': 0.5}, skin=(226, 182, 150), skin_style='plain', lips=(176, 98, 96),
    brow=(60, 40, 30), brow_s=0.9, beard=None, iris=(92, 62, 34), glow=False,
    hair=S(style='short', color=(66, 44, 30), hi=(120, 84, 56)),
    top=S(color=(52, 88, 150), trim=(214, 190, 120), hem='thigh', sleeve='long', flare=0.15),
    pants=S(color=(96, 72, 52), len='long'), boots=S(color=(58, 38, 26), top='calf'),
    belt=S(color=(78, 52, 30), buckle=(210, 190, 110)), acc=[]),
 'char_race1': S(  # Avareza
    gender=0.85, age=0.58, muscle=0.4, weight=0.78, height=0.42, prop=0.4, race=(0.1, 0.3, 0.6),
    extra={'head/head-round': 0.6}, skin=(214, 166, 118), skin_style='plain', lips=(168, 92, 84),
    brow=(30, 22, 18), brow_s=1.0, beard=((30, 22, 18), 0.55, 'mustache'), iris=(70, 46, 24), glow=False,
    hair=S(style='slick', color=(24, 20, 20), hi=(70, 62, 60)),
    top=S(color=(232, 184, 40), trim=(120, 24, 40), hem='thigh', sleeve='long', flare=0.25, pattern='coins'),
    pants=S(color=(64, 30, 74), len='long'), boots=S(color=(30, 24, 24), top='calf', trim=(230, 190, 60)),
    belt=S(color=(110, 20, 30), buckle=(255, 215, 60)), acc=['necklace_gold', 'ring_gold']),
 'char_race2': S(  # Diamante
    gender=0.9, age=0.5, muscle=0.9, weight=0.55, height=0.72, prop=0.8, race=(0.0, 0.0, 1.0),
    extra={'head/head-square': 0.5}, skin=(190, 226, 240), skin_style='crystal', lips=(150, 190, 220),
    brow=(220, 240, 250), brow_s=0.7, beard=None, iris=(30, 190, 255), glow=True,
    hair=S(style='spikes', color=(214, 240, 255), hi=(255, 255, 255)),
    top=S(color=(206, 224, 238), trim=(60, 190, 240), hem='hip', sleeve=None, flare=0.0, pattern='plates'),
    pants=S(color=(120, 160, 200), len='long'), boots=S(color=(200, 220, 235), top='calf', trim=(60, 190, 240)),
    belt=S(color=(60, 100, 150), buckle=(120, 230, 255)), acc=['pauldrons_crystal']),
 'char_race3': S(  # Tritão
    gender=0.85, age=0.5, muscle=0.72, weight=0.4, height=0.62, prop=0.7, race=(0.0, 0.5, 0.5),
    extra={'head/head-oval': 0.6}, skin=(86, 168, 172), skin_style='scales', lips=(60, 120, 130),
    brow=(20, 70, 90), brow_s=0.8, beard=None, iris=(210, 220, 90), glow=False,
    hair=S(style='long', color=(24, 110, 160), hi=(120, 220, 230), length=0.5),
    top=None, pants=S(color=(40, 120, 100), len='knee', trim=(220, 200, 120)), boots=None,
    belt=S(color=(210, 190, 110), buckle=(240, 120, 90)), acc=['ear_fins', 'sash_coral', 'gills']),
 'char_race4': S(  # Anjo
    gender=0.1, age=0.5, muscle=0.42, weight=0.4, height=0.62, prop=0.85, race=(0.0, 0.0, 1.0),
    extra={'head/head-oval': 0.7}, skin=(242, 214, 192), skin_style='plain', lips=(206, 120, 124),
    brow=(150, 120, 70), brow_s=0.7, beard=None, iris=(90, 150, 220), glow=False,
    hair=S(style='long', color=(226, 190, 100), hi=(255, 240, 180), length=0.85),
    top=S(color=(246, 244, 236), trim=(228, 190, 70), hem='calf', sleeve='short', flare=0.55),
    pants=None, boots=S(color=(236, 214, 150), top='ankle', trim=(228, 190, 70)),
    belt=S(color=(228, 190, 70), buckle=(255, 240, 160)), acc=['halo', 'wings_feather']),
 'char_race5': S(  # Cyborgue
    gender=0.9, age=0.5, muscle=0.7, weight=0.45, height=0.66, prop=0.7, race=(0.0, 0.2, 0.8),
    extra={'head/head-rectangular': 0.5}, skin=(206, 198, 192), skin_style='cyber', lips=(150, 110, 110),
    brow=(60, 60, 64), brow_s=0.6, beard=None, iris=(40, 230, 255), glow=True,
    hair=S(style='cap', color=(60, 66, 74), hi=(150, 160, 170)),
    top=S(color=(26, 28, 34), trim=(40, 220, 250), hem='hip', sleeve='short', flare=0.0, pattern='circuit'),
    pants=S(color=(32, 34, 40), len='long', trim=(40, 220, 250)), boots=S(color=(54, 58, 66), top='calf', trim=(40, 220, 250)),
    belt=S(color=(70, 76, 86), buckle=(40, 220, 250)), acc=['antenna', 'cyber_arm']),
 'char_race6': S(  # Demônio
    gender=0.95, age=0.5, muscle=0.82, weight=0.5, height=0.66, prop=0.6, race=(0.4, 0.0, 0.6),
    extra={'head/head-triangular': 0.5}, skin=(150, 44, 40), skin_style='demon', lips=(90, 20, 28),
    brow=(20, 10, 10), brow_s=1.0, beard=None, iris=(255, 210, 40), glow=True,
    hair=S(style='short', color=(18, 12, 14), hi=(70, 40, 40)),
    top=None, pants=S(color=(30, 24, 30), len='long', trim=(160, 30, 30)), boots=S(color=(24, 20, 24), top='calf', trim=(160, 30, 30)),
    belt=S(color=(50, 34, 30), buckle=(200, 170, 60)), acc=['horns', 'wings_bat', 'tail', 'harness', 'pauldrons_spike']),
 'char_npc_aldeao': S(
    gender=0.95, age=0.74, muscle=0.45, weight=0.46, height=0.42, prop=0.4, race=(0.0, 0.1, 0.9),
    extra={'head/head-rectangular': 0.4}, skin=(204, 160, 122), skin_style='plain', lips=(160, 100, 90),
    brow=(110, 100, 92), brow_s=1.0, beard=((126, 118, 108), 0.45, 'stubble'), iris=(86, 90, 60), glow=False,
    hair=S(style='short', color=(112, 102, 92), hi=(170, 160, 150), thin=True),
    top=S(color=(142, 108, 70), trim=(100, 74, 50), hem='thigh', sleeve='short', flare=0.2),
    pants=S(color=(168, 148, 108), len='long'), boots=S(color=(70, 50, 36), top='ankle'),
    belt=S(color=(190, 170, 120), buckle=None), acc=[]),
 'char_npc_mercador': S(
    gender=0.9, age=0.62, muscle=0.35, weight=0.82, height=0.4, prop=0.4, race=(0.0, 0.3, 0.7),
    extra={'head/head-round': 0.7}, skin=(226, 178, 144), skin_style='plain', lips=(176, 98, 90),
    brow=(50, 34, 26), brow_s=1.0, beard=((50, 34, 26), 0.7, 'full'), iris=(60, 80, 50), glow=False,
    hair=S(style='hat', color=(50, 34, 26), hi=(100, 70, 50), hatcol=(110, 30, 70)),
    top=S(color=(36, 94, 70), trim=(220, 184, 80), hem='knee', sleeve='long', flare=0.35, pattern='vest'),
    pants=S(color=(104, 72, 48), len='long'), boots=S(color=(74, 48, 30), top='calf'),
    belt=S(color=(220, 184, 80), buckle=(240, 210, 110)), acc=['necklace_gold']),
 'char_npc_guarda': S(
    gender=0.95, age=0.5, muscle=0.78, weight=0.55, height=0.72, prop=0.7, race=(0.1, 0.0, 0.9),
    extra={'head/head-square': 0.5}, skin=(212, 168, 132), skin_style='plain', lips=(164, 98, 92),
    brow=(60, 44, 34), brow_s=1.0, beard=((70, 56, 44), 0.3, 'stubble'), iris=(84, 100, 120), glow=False,
    hair=S(style='helmet', color=(70, 44, 30), hi=(120, 84, 56), metal=(176, 184, 194)),
    top=S(color=(128, 136, 148), trim=(164, 30, 40), hem='thigh', sleeve='short', flare=0.2, pattern='tabard'),
    pants=S(color=(60, 66, 80), len='long'), boots=S(color=(34, 30, 30), top='knee'),
    belt=S(color=(50, 38, 30), buckle=(200, 190, 150)), acc=['pauldrons_steel']),
 'char_npc_ancia': S(
    gender=0.04, age=0.96, muscle=0.25, weight=0.42, height=0.28, prop=0.4, race=(0.0, 0.2, 0.8),
    extra={'head/head-diamond': 0.4}, skin=(222, 188, 168), skin_style='plain', lips=(176, 120, 118),
    brow=(190, 190, 190), brow_s=0.7, beard=None, iris=(100, 130, 150), glow=False,
    hair=S(style='bun', color=(214, 214, 218), hi=(255, 255, 255)),
    top=S(color=(104, 62, 112), trim=(190, 170, 200), hem='ankle', sleeve='long', flare=0.4, pattern='shawl'),
    pants=None, boots=S(color=(60, 44, 40), top='ankle'),
    belt=S(color=(150, 130, 90), buckle=None), acc=[]),
}

NAMES = list(SPECS)


# ------------------------------------------------------------------------------------------ utilidades
def smooth(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def fbm(rng, size, base, octaves=4, gain=0.5):
    out = np.zeros((size, size), np.float32); amp = 1.0; tot = 0
    for o in range(octaves):
        s = max(2, base * 2 ** o)
        n = cv2.resize(rng.rand(s, s).astype(np.float32), (size, size), interpolation=cv2.INTER_CUBIC)
        out += amp * n; tot += amp; amp *= gain
    out /= tot
    return (out - out.mean()) / (out.std() + 1e-6)


class Base:
    """Dados compartilhados por todos os personagens (malha decimada, pesos, rig)."""
    def __init__(self):
        t = time.time()
        self.V, self.UVobj, self.G = mc.load_base()
        self.rig, self.wj = mc.load_rig()
        self.bones = mc.order_bones(self.rig)
        self.b2i = {b: i for i, b in enumerate(self.bones)}
        self.parent = {b: self.rig[b]['parent'] for b in self.bones}
        B = self.G['body']
        self.nbody = int(B[:, :, 0].max()) + 1
        self.bi, self.bw = mc.skin_weights(self.wj, self.bones, len(self.V))
        # pesos densos para campos de região
        self.Wd = np.zeros((self.nbody, len(self.bones)), np.float32)
        for b, lst in self.wj.items():
            for vi, w in lst:
                if vi < self.nbody:
                    self.Wd[vi, self.b2i[b]] += w
        prot = np.ones(len(self.V))
        head_w = self.Wd[:, self.b2i['head']] + 0.5 * self.Wd[:, self.b2i['neck_01']]
        prot[:self.nbody] += 5.0 * head_w
        hand = sum(self.Wd[:, self.b2i[b]] for b in self.bones if b.startswith(('hand', 'index', 'middle', 'ring', 'pinky', 'thumb')))
        prot[:self.nbody] += 1.5 * hand
        tris, tuv, _ = mc.decimate(self.V, B[:, :, 0], B[:, :, 1], TARGET_TRIS, prot)
        # vértices de saída = pares (posição, uv) únicos
        key = tris.astype(np.int64) * 100000 + tuv
        uk, inv = np.unique(key.reshape(-1), return_inverse=True)
        self.out_v = (uk // 100000).astype(np.int64)
        self.out_uvi = (uk % 100000).astype(np.int64)
        self.tris = inv.reshape(-1, 3)
        uvo = self.UVobj[self.out_uvi]
        self.uv = np.c_[uvo[:, 0], 1 - uvo[:, 1]]          # convenção glTF (v para baixo)
        self.n = len(self.out_v)
        print('base: %d tris, %d verts (%.1fs)' % (len(self.tris), self.n, time.time() - t))
        # máscaras de UV do MPFB (mesmo layout da malha base)
        self.masks = {}
        for nm in ('lips', 'eyelids', 'ears', 'fingernails', 'face'):
            im = Image.open(os.path.join(mc.MPFB, 'textures', 'mpfb_%s.jpg' % nm)).convert('L').resize((TEX, TEX), Image.BILINEAR)
            self.masks[nm] = np.asarray(im, np.float32) / 255.0


# ------------------------------------------------------------------------------------------ geometria do personagem
def build_geometry(base, sp):
    Vm = mc.macro(base.V, gender=sp['gender'], age=sp['age'], muscle=sp['muscle'], weight=sp['weight'],
                  height=sp['height'], proportions=sp['prop'], african=sp['race'][0], asian=sp['race'][1],
                  caucasian=sp['race'][2], extra=sp['extra'])
    head, tail = mc.joint_positions(base.rig, Vm, base.G)
    pos = Vm[base.out_v]
    W = base.Wd[base.out_v]
    b2i = base.b2i

    def wsum(names):
        return sum(W[:, b2i[b]] for b in names if b in b2i)
    fingers = [b for b in base.bones if b.startswith(('index', 'middle', 'ring', 'pinky', 'thumb'))]
    A = np.zeros((base.n, 16), np.float32)
    A[:, 0:3] = pos
    A[:, 3] = wsum(['upperarm_l', 'upperarm_r'])
    A[:, 4] = wsum(['lowerarm_l', 'lowerarm_r'])
    A[:, 5] = wsum(['hand_l', 'hand_r'] + fingers)
    A[:, 6] = wsum(['head'])
    A[:, 7] = wsum(['neck_01'])
    A[:, 8] = wsum(['foot_l', 'foot_r', 'ball_l', 'ball_r'])
    A[:, 9] = wsum(['calf_l', 'calf_r'])
    A[:, 10] = wsum(['thigh_l', 'thigh_r'])
    A[:, 11] = wsum(['pelvis'])
    A[:, 12] = wsum(['spine_01', 'spine_02', 'spine_03', 'clavicle_l', 'clavicle_r'])
    shl, shr = head['upperarm_l'], head['upperarm_r']
    A[:, 13] = np.minimum(np.linalg.norm(pos - shl, axis=1), np.linalg.norm(pos - shr, axis=1))
    A[:, 14] = pos[:, 0]
    A[:, 15] = wsum(['upperarm_l', 'lowerarm_l', 'hand_l'] + [f for f in fingers if f.endswith('_l')])  # braço esquerdo
    J = dict(hip=head['pelvis'][1], waist=tail['spine_01'][1], hipj=head['thigh_l'][1], knee=head['calf_l'][1],
             ankle=head['foot_l'][1], neck=head['neck_01'][1], shoulder=head['upperarm_l'][1],
             elbow=head['lowerarm_l'][1], wrist=head['hand_l'][1], top=pos[:, 1].max(),
             foot=pos[:, 1].min(), wl=head['wrist'] if 'wrist' in head else None)
    return dict(Vm=Vm, head=head, tail=tail, pos=pos, A=A, J=J)


HEM = {'waist': lambda J: J['waist'] + 0.1, 'hip': lambda J: J['hip'] - 0.1, 'thigh': lambda J: (J['hipj'] + J['knee']) / 2 + 0.2,
       'knee': lambda J: J['knee'] + 0.5, 'calf': lambda J: (J['knee'] + J['ankle']) / 2, 'ankle': lambda J: J['ankle'] + 0.55}
PANT = {'short': lambda J: J['knee'] + 1.1, 'knee': lambda J: J['knee'] - 0.2, 'long': lambda J: J['ankle'] + 0.25}
BOOT = {'ankle': lambda J: J['ankle'] + 0.8, 'calf': lambda J: J['knee'] - 1.0, 'knee': lambda J: J['knee'] + 0.3}


def margins(A, J, sp):
    """Margens (positivas = coberto) de cada peça de roupa. Funciona em vértices e em texels."""
    y = A[..., 1]
    isarm = (A[..., 3] + A[..., 4] + A[..., 5]) > 0.5
    ishand = A[..., 5] > 0.5
    ishead = (A[..., 6] + 0.5 * A[..., 7]) > 0.5
    m = {}
    t = sp.get('top')
    big = -9.0
    if t:
        hem = HEM[t['hem']](J)
        neck = J['neck'] - 0.12
        body = np.where(isarm | ishead, big, np.minimum(y - hem, neck - y))
        sl = t.get('sleeve')
        if sl is None:
            slm = np.full_like(y, big)
        else:
            L = {'short': 1.7, 'elbow': 2.9, 'long': 4.9}[sl]
            slm = np.where(isarm & ~ishand, L - A[..., 13], big)
        m['top'] = np.maximum(body, slm)
        m['top_body'] = body
        m['hem'] = hem
    p = sp.get('pants')
    if p:
        bot = PANT[p['len']](J)
        m['pants'] = np.where(isarm | ishead, big, np.minimum(J['waist'] + 0.3 - y, y - bot))
    b = sp.get('boots')
    if b:
        top = BOOT[b['top']](J)
        legs = (A[..., 8] + A[..., 9] + A[..., 10]) > 0.5
        m['boots'] = np.where(legs & ~isarm, top - y, big)
    return m


def vertex_adjacency(tris, n):
    r = np.concatenate([tris[:, [0, 1]], tris[:, [1, 2]], tris[:, [2, 0]]])
    r = np.concatenate([r, r[:, ::-1]])
    import scipy.sparse as sps
    M = sps.coo_matrix((np.ones(len(r)), (r[:, 0], r[:, 1])), shape=(n, n)).tocsr()
    M.data[:] = 1
    deg = np.asarray(M.sum(1)).ravel()
    return M, deg


def inflate_clothes(base, geo, sp):
    """Dá espessura às roupas: empurra os vértices cobertos ao longo da normal e abre a saia (flare)."""
    pos = geo['pos'].astype(np.float64)
    A, J = geo['A'], geo['J']
    m = margins(A, J, sp)
    N = mc.vertex_normals(pos, base.tris)
    d = np.zeros(base.n)
    if 'pants' in m: d = np.maximum(d, 0.05 * np.clip(m['pants'] / 0.2, 0, 1))
    if 'boots' in m: d = np.maximum(d, 0.075 * np.clip(m['boots'] / 0.2, 0, 1))
    if 'top' in m: d = np.maximum(d, 0.07 * np.clip(m['top'] / 0.2, 0, 1))
    M, deg = vertex_adjacency(base.tris, base.n)
    for _ in range(2):
        d = 0.5 * d + 0.5 * (M @ d) / np.maximum(deg, 1)
    out = pos + N * d[:, None]
    t = sp.get('top')
    if False:
        waist = J['waist']
        s = np.clip((waist - A[:, 1]) / max(waist - m['hem'], 0.5), 0, 1) ** 1.2
        s = s * np.clip(m['top_body'] / 0.2, 0, 1)
        for _ in range(2):
            s = 0.5 * s + 0.5 * (M @ s) / np.maximum(deg, 1)
        zc = geo['head']['pelvis'][2]
        k = 1 + 0.55 * t['flare'] * s * (1 + 0.5 * np.clip((waist - A[:, 1]) / 5, 0, 1))
        out[:, 0] *= k
        out[:, 2] = zc + (out[:, 2] - zc) * (1 + (k - 1) * 0.8)
    geo['pos_c'] = out
    geo['margins'] = m
    return out


# ------------------------------------------------------------------------------------------ textura do corpo
def raster_attrs(uv, tris, attr, size):
    """Interpola attr (n,k) sobre o espaço UV. Devolve imagem (size,size,k) e máscara."""
    k = attr.shape[1]
    img = np.zeros((size, size, k), np.float32); mask = np.zeros((size, size), bool)
    px = uv * size
    for t in tris:
        a, b, c = px[t[0]], px[t[1]], px[t[2]]
        x0 = int(max(0, np.floor(min(a[0], b[0], c[0]) - 0.5))); x1 = int(min(size - 1, np.ceil(max(a[0], b[0], c[0]) + 0.5)))
        y0 = int(max(0, np.floor(min(a[1], b[1], c[1]) - 0.5))); y1 = int(min(size - 1, np.ceil(max(a[1], b[1], c[1]) + 0.5)))
        den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
        if abs(den) < 1e-12:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        l0 = ((b[1] - c[1]) * (gx - c[0]) + (c[0] - b[0]) * (gy - c[1])) / den
        l1 = ((c[1] - a[1]) * (gx - c[0]) + (a[0] - c[0]) * (gy - c[1])) / den
        l2 = 1 - l0 - l1
        ins = (l0 >= -0.02) & (l1 >= -0.02) & (l2 >= -0.02)
        if not ins.any():
            continue
        v = l0[ins, None] * attr[t[0]] + l1[ins, None] * attr[t[1]] + l2[ins, None] * attr[t[2]]
        sub = img[y0:y1 + 1, x0:x1 + 1]; sm = mask[y0:y1 + 1, x0:x1 + 1]
        sub[ins] = v; sm[ins] = True
    # preenche vizinhança (padding) com o texel válido mais próximo
    d, (iy, ix) = ndimage.distance_transform_edt(~mask, return_indices=True)
    img = img[iy, ix]
    return img, mask, d


def paint_skin(base, geo, sp, seed):
    """Pinta a textura de pele+roupa do corpo (1024x1024). Devolve uint8 RGB."""
    rng = np.random.RandomState(seed)
    A, J = geo['A'], geo['J']
    size = TEX
    img, mask, dist = raster_attrs(base.uv, base.tris, A, size)
    ys, xs = np.mgrid[0:size, 0:size]
    P = img[..., 0:3].reshape(-1, 3)
    At = img.reshape(-1, A.shape[1])
    n = P.shape[0]
    def F(a): return a.reshape(-1)
    n1 = F(fbm(rng, size, 4)); n2 = F(fbm(rng, size, 24, 3)); n3 = F(fbm(rng, size, 128, 2))
    skin = np.array(sp['skin'], np.float32) / 255
    col = np.tile(skin, (n, 1))
    # variação de tom: avermelhado nas extremidades/rosto, sardas leves
    col *= (1 + 0.05 * n1[:, None] + 0.03 * n2[:, None] + 0.018 * n3[:, None])
    y = At[:, 1]
    ext = np.clip(1 - (A[:, 13].max() - At[:, 13]) / 3.5, 0, 1) * 0  # reservado
    hand = At[:, 5] > 0.5
    col[hand] *= np.array([1.0, 0.96, 0.95], np.float32)
    # máscaras de rosto (lábios, pálpebras, orelhas, unhas, bochechas)
    def mk(nm): return base.masks[nm].reshape(-1)
    face = mk('face'); lips = mk('lips'); lid = mk('eyelids'); ears = mk('ears'); nails = mk('fingernails')
    lipc = np.array(sp['lips'], np.float32) / 255
    col = col * (1 - 0.18 * face[:, None]) + (col * np.array([1.06, 0.9, 0.9], np.float32)) * 0.18 * face[:, None]
    col = col * (1 - lips[:, None]) + lipc * (0.92 + 0.08 * n3[:, None]) * lips[:, None]
    col *= (1 - 0.14 * lid[:, None])
    col = col * (1 - 0.35 * ears[:, None]) + col * np.array([1.05, 0.84, 0.84], np.float32) * 0.35 * ears[:, None]
    nailc = col * 0.5 + np.array([0.95, 0.8, 0.78], np.float32) * 0.5
    col = col * (1 - 0.7 * nails[:, None]) + nailc * 0.7 * nails[:, None]
    # sobrancelhas e barba (pintura 3D)
    hc = geo['head']; Vm = geo['Vm']
    eye_l = Vm[14598:14670].mean(0); eye_r = Vm[14670:14742].mean(0)
    ishead = (At[:, 6] + 0.4 * At[:, 7]) > 0.45
    front = P[:, 2] > eye_l[2] - 0.25
    bc = np.array(sp['brow'], np.float32) / 255
    for e in (eye_l, eye_r):
        sg = np.sign(e[0])
        dx = (P[:, 0] - sg * (abs(e[0]) + 0.1)) / 0.3
        arch = 0.07 * (1 - np.clip(np.abs(dx), 0, 1) ** 2) - 0.06 * np.clip(dx * sg * -1, 0, 1)
        dy = (P[:, 1] - (e[1] + 0.42 + arch)) / (0.05 + 0.025 * np.clip(1 - np.abs(dx), 0, 1))
        r2 = dx * dx * 0.9 + dy * dy
        a = np.clip(1 - r2, 0, 1) * (ishead & front)
        a = np.clip(a * 1.8 * (0.75 + 0.5 * n3.clip(-1, 1) * 0.5), 0, 1) * sp['brow_s']
        col = col * (1 - a[:, None]) + bc * a[:, None] * 0.9
    # sombra de órbita ocular (profundidade)
    for e in (eye_l, eye_r):
        d = np.sqrt(((P[:, 0] - e[0]) / 0.55) ** 2 + ((P[:, 1] - e[1]) / 0.34) ** 2 + ((P[:, 2] - e[2]) / 0.6) ** 2)
        a = np.clip(1.25 - d, 0, 1) * ishead * 0.07
        col *= (1 - a[:, None])
    # linha da boca
    lm = lips > 0.4
    if lm.any():
        mouth = P[lm].mean(0)
        mouth_y = P[lm][:, 1].mean()
    else:
        mouth = np.array([0, eye_l[1] - 1.0, eye_l[2]]); mouth_y = mouth[1]
    if sp['beard']:
        bcol, bs, kind = sp['beard']
        bcol = np.array(bcol, np.float32) / 255
        chin = P[ishead][:, 1].min()
        if kind == 'mustache':
            ytop = P[lm][:, 1].max() if lm.any() else mouth_y
            reg = np.clip(1 - (P[:, 0] / 0.6) ** 2 - ((P[:, 1] - (ytop + 0.12)) / 0.16) ** 2, 0, 1) * 1.6 * front
        else:
            reg = smooth(mouth_y + 0.3 - P[:, 1], 0, 0.25) * smooth(P[:, 1] - chin, 0.0, 0.15) * smooth(1.5 - np.abs(P[:, 0]), 0, 0.3) * front
        reg = reg * (ishead & (lips < 0.25))
        dens = np.clip(0.8 + 0.3 * n3, 0, 1) if kind != 'stubble' else np.clip(0.45 + 0.25 * n3, 0, 1)
        a = np.clip(reg, 0, 1) * dens * bs * 0.9
        col = col * (1 - a[:, None]) + bcol * a[:, None]
    # envelhecimento: manchas e rugas leves
    if sp['age'] > 0.7:
        wr = np.clip(np.abs(np.sin((P[:, 1] * 9 + n2 * 1.2))) ** 14, 0, 1) * ishead * 0.22 * (sp['age'] - 0.6)
        col *= (1 - wr[:, None])
        sp_ = np.clip(n2 - 1.0, 0, 1) * 0.25
        col = col * (1 - sp_[:, None]) + col * np.array([0.82, 0.72, 0.66], np.float32) * sp_[:, None]
    # estilos de pele
    style = sp['skin_style']
    if style in ('scales', 'crystal', 'cyber', 'demon'):
        pts = rng.rand(1400 if style != 'scales' else 3000, 3) * (P.max(0) - P.min(0)) + P.min(0)
        tree = cKDTree(pts)
        dd, ii = tree.query(P[:: 1], k=2, workers=-1)
        edge = dd[:, 1] - dd[:, 0]
        cell = rng.rand(len(pts))[ii[:, 0]]
        if style == 'scales':
            line = np.clip(1 - edge / 0.07, 0, 1)
            shade = 0.9 + 0.2 * cell
            belly = np.clip((P[:, 2] - 0.4) / 1.2, 0, 1) * (np.abs(P[:, 0]) < 1.8) * ((At[:, 12] + At[:, 11]) > 0.5)
            col = col * shade[:, None] * (1 - 0.3 * line[:, None]) + np.array([0.12, 0.22, 0.20], np.float32) * 0.0
            col = col * (1 - 0.35 * belly[:, None]) + np.array([0.75, 0.9, 0.8], np.float32) * 0.35 * belly[:, None]
            hl = np.clip(1 - np.abs(edge - 0.1) / 0.03, 0, 1) * 0.15
            col += hl[:, None] * 0.6
        elif style == 'crystal':
            line = np.clip(1 - edge / 0.05, 0, 1)
            shade = 0.78 + 0.45 * cell
            tint = np.array([0.82, 0.96, 1.08], np.float32) * (0.9 + 0.2 * cell[:, None])
            col = col * shade[:, None] * tint
            col = col * (1 - 0.6 * line[:, None]) + np.array([1.0, 1.0, 1.0], np.float32) * 0.6 * line[:, None]
            sparkle = (n3 > 2.3) * 0.7
            col += sparkle[:, None]
        elif style == 'demon':
            line = np.clip(1 - edge / 0.04, 0, 1) * (n1 > 0.2)
            col = col * (1 - 0.4 * line[:, None]) + np.array([0.9, 0.35, 0.08], np.float32) * 0.45 * line[:, None]
            col *= (0.85 + 0.15 * cell[:, None])
        elif style == 'cyber':
            line = np.clip(1 - edge / 0.03, 0, 1)
            arm = At[:, 15] > 0.5
            metal = (np.array([0.62, 0.66, 0.72], np.float32) * (0.75 + 0.25 * cell[:, None]) + 0.06 * n3[:, None])
            metal = metal * (1 - 0.55 * line[:, None]) + np.array([0.1, 0.9, 1.0], np.float32) * 0.0
            glow = (np.abs(np.sin(P[:, 1] * 7)) > 0.985) & arm
            metal[glow] = np.array([0.15, 0.9, 1.0], np.float32)
            col = np.where(arm[:, None], metal, col)
            # painéis ciberneticos no rosto/pescoço
            pan = ishead & (P[:, 0] > 0.15) & (mk('face') > 0.3) & (P[:, 1] < eye_l[1] + 0.2) & (P[:, 1] > eye_l[1] - 0.9) & (P[:, 0] > 0.55)
            col = np.where(pan[:, None], metal * 0.95, col)
            ln = ishead & (np.abs(P[:, 1] - (eye_l[1] - 0.15)) < 0.025) & (P[:, 0] > 0.5) & front
            col[ln] = np.array([0.15, 0.9, 1.0], np.float32)
    # ---------------- roupas
    m = margins(A.__class__(At) if False else At, J, sp)
    def soft(mg, w=0.03): return np.clip(mg / w + 0.5, 0, 1)
    zc = geo['head']['pelvis'][2]

    def fabric(c, k=0.05):
        c = np.array(c, np.float32) / 255
        wv = 0.5 + 0.5 * np.sin(P[:, 0] * 55 + 4 * n1) * np.sin(P[:, 1] * 55 + 3 * n2)
        return c * (1 + k * n3[:, None] * 0.6 + 0.018 * n2[:, None] + 0.02 * (wv[:, None] - 0.5))
    def lay(a, c):
        nonlocal col
        col = col * (1 - a[:, None]) + c * a[:, None]
    p = sp.get('pants')
    if p:
        a = soft(m['pants'])
        lay(a, fabric(p['color']))
        if p.get('trim'):
            lay(a * soft(0.16 - np.abs(m['pants'] - 0.1) * 0 - np.minimum(m['pants'], 9)) * (1), np.array(p['trim'], np.float32) / 255 * 0 + col)
            bot = PANT[p['len']](J)
            tb = a * soft(0.14 - (P[:, 1] - bot)) * (P[:, 1] < bot + 0.14)
            lay(tb, np.array(p['trim'], np.float32) / 255)
        seam = np.clip(1 - np.abs(np.abs(P[:, 0]) - 0.0) / 0.03, 0, 1) * 0.0
    b = sp.get('boots')
    if b:
        a = soft(m['boots'])
        bc_ = fabric(b['color'], 0.03)
        lay(a, bc_ * (0.9 + 0.15 * np.clip(n3[:, None], -1, 1)))
        top = BOOT[b['top']](J)
        if b.get('trim'):
            lay(a * soft(0.18 - (top - P[:, 1])), np.array(b['trim'], np.float32) / 255)
        sole = a * soft(0.22 - (P[:, 1] - J['foot']))
        lay(sole, np.array([0.1, 0.09, 0.09], np.float32))
    t = sp.get('top')
    if t:
        a = soft(m['top'])
        tc = fabric(t['color'])
        lay(a, tc)
        hem = m['hem']
        pat = t.get('pattern')
        body_a = soft(m['top_body'])
        if pat == 'tabard':
            tb = body_a * (np.abs(P[:, 0]) < 1.25) * (P[:, 1] < J['neck'] - 0.3) * ((P[:, 2] > zc) | (P[:, 2] < zc - 1.5))
            lay(tb * (P[:, 1] < J['waist'] + 3.2), fabric(t['trim']))
            mail = body_a * (P[:, 1] > J['waist'] + 3.2)
            ring = 0.5 + 0.5 * np.sin(P[:, 0] * 90) * np.sin(P[:, 1] * 90)
            lay(mail * 0.8, np.array(t['color'], np.float32) / 255 * (0.8 + 0.3 * ring[:, None]))
        elif pat == 'vest':
            cream = body_a * (np.abs(P[:, 0]) < 0.55) * (P[:, 2] > zc) * (P[:, 1] < J['neck'] - 0.2)
            lay(cream * soft(0.45 - np.abs(P[:, 0])) , fabric((236, 220, 180)))
            for yy in np.linspace(J['waist'] + 0.4, J['neck'] - 0.7, 4):
                bt = body_a * (np.abs(P[:, 0]) < 0.05) * (np.abs(P[:, 1] - yy) < 0.07) * (P[:, 2] > zc)
                lay(bt, np.array([0.9, 0.75, 0.3], np.float32))
        elif pat == 'coins':
            cx = (np.sin(P[:, 0] * 18) * np.sin(P[:, 1] * 18))
            lay(body_a * (cx > 0.9) * 0.8, np.array([1.0, 0.9, 0.4], np.float32))
        elif pat == 'plates':
            ln = np.abs(np.sin(P[:, 1] * 6.5)) < 0.05
            lay(body_a * ln * 0.7, np.array([0.3, 0.8, 0.95], np.float32))
            chest = body_a * (P[:, 1] > J['waist'] + 1.6) * (P[:, 2] > zc + 0.3) * (np.abs(P[:, 0]) < 1.9)
            lay(chest * 0.35, np.array([0.95, 0.98, 1.0], np.float32))
        elif pat == 'circuit':
            gx = np.abs(np.sin(P[:, 0] * 14 + n1 * 0.8)) < 0.04
            gy = np.abs(np.sin(P[:, 1] * 14 + n2 * 0.5)) < 0.03
            lay(body_a * (gx | gy) * (n3 > 0.2) * 0.9, np.array(t['trim'], np.float32) / 255)
            lay(soft(m['top']) * (np.abs(P[:, 0]) < 0.9) * (P[:, 2] > zc + 0.5) * (P[:, 1] > J['waist'] + 1.5) * (P[:, 1] < J['neck'] - 0.5) * 0.9,
                np.array([0.45, 0.5, 0.58], np.float32) * (0.9 + 0.06 * n3[:, None]))
        elif pat == 'shawl':
            sh = (P[:, 1] > J['neck'] - 1.6 - 0.8 * np.abs(P[:, 0]) * 0.5) * (P[:, 1] < J['neck'] - 0.1)
            sh = body_a * sh * ((P[:, 2] > zc - 3) | True)
            lay(sh, fabric((120, 120, 128)))
            stripe = sh * (np.abs(np.sin(P[:, 1] * 20)) < 0.2)
            lay(stripe * 0.6, fabric((160, 160, 168)))
        if t.get('trim'):
            tr = np.array(t['trim'], np.float32) / 255
            lay(body_a * soft(0.16 - (P[:, 1] - hem)) * (P[:, 1] < hem + 0.16), tr)
            lay(body_a * soft(0.14 - (J['neck'] - 0.12 - P[:, 1])), tr)
            sl = t.get('sleeve')
            if sl:
                L = {'short': 1.7, 'elbow': 2.9, 'long': 4.9}[sl]
                arms = ((At[:, 3] + At[:, 4]) > 0.5) & (At[:, 5] < 0.5)
                lay(arms * soft(0.2 - (L - At[:, 13])) * soft(L - At[:, 13]), tr)
        # sombras de dobra
        fold = 0.5 + 0.5 * np.sin(P[:, 0] * 22 + P[:, 1] * 3 + 0.3 * n1)
        col = np.where((a > 0.5)[:, None], col * (0.93 + 0.1 * fold[:, None]), col)
    bl = sp.get('belt')
    if bl and (sp.get('top') or sp.get('pants')):
        yb = J['waist'] + 0.2
        bm = (np.abs(P[:, 1] - yb) < 0.15) & ((At[:, 3] + At[:, 4] + At[:, 5] + At[:, 6]) < 0.4) & (At[:, 12] + At[:, 11] > 0.5)
        lay(soft(0.15 - np.abs(P[:, 1] - yb)) * bm, fabric(bl['color'], 0.04))
        if bl.get('buckle'):
            bk = bm & (np.abs(P[:, 0]) < 0.2) & (P[:, 2] > zc + 0.2)
            lay(bk * 1.0, np.array(bl['buckle'], np.float32) / 255)
    ac = sp.get('acc', [])
    if 'necklace_gold' in ac:
        r = np.sqrt((P[:, 0] / 0.9) ** 2 + ((P[:, 1] - (J['neck'] - 0.35 - 0.55 * np.clip(1 - (P[:, 0] / 0.9) ** 2, 0, 1))) / 0.07) ** 2)
        lay(np.clip(1.3 - r, 0, 1) * (P[:, 2] > zc) * (At[:, 6] < 0.4) * (np.abs(P[:, 0]) < 0.9), np.array([1.0, 0.82, 0.25], np.float32))
    if 'ring_gold' in ac:
        pass
    if 'sash_coral' in ac:
        d = (P[:, 1] - J['waist']) + 0.55 * P[:, 0] - 1.4
        s = (np.abs(d - 0.0) < 0.28) & (At[:, 12] + At[:, 11] > 0.5) & ((At[:, 3] + At[:, 4]) < 0.3)
        lay(soft(0.28 - np.abs(d)) * s, fabric((226, 110, 90)))
    if 'gills' in ac:
        for k in range(3):
            g = (np.abs(P[:, 1] - (J['waist'] + 1.0 + 0.35 * k)) < 0.03) & (np.abs(np.abs(P[:, 0]) - 1.45) < 0.4) & (At[:, 12] > 0.5) & (At[:, 3] < 0.4)
            lay(g * 0.7, np.array([0.12, 0.3, 0.32], np.float32))
    if 'harness' in ac:
        for sgn in (1, -1):
            d = (P[:, 1] - J['waist'] - 1.2) - sgn * 0.95 * P[:, 0] * 1.05
            s = (np.abs(d - 1.0) < 0.14) & (At[:, 12] > 0.4) & (At[:, 3] < 0.4) & (P[:, 1] < J['neck'] - 0.2)
            lay(soft(0.14 - np.abs(d - 1.0)) * s, fabric((40, 30, 28), 0.04))
        ring = (np.sqrt((P[:, 0]) ** 2 + (P[:, 1] - (J['waist'] + 2.2)) ** 2) < 0.2) & (P[:, 2] > zc)
        lay(ring * 1.0, np.array([0.8, 0.65, 0.2], np.float32))
    if 'cyber_arm' in ac:
        pass
    # sombreamento ambiente simples: escurece axilas/virilha/pescoço de leve
    # bake em uint8, com padding
    col = np.clip(col, 0, 1)
    out = (col.reshape(size, size, 3) * 255).astype(np.uint8)
    return out


def paint_eye(sp, glow, seed):
    s = 128
    rng = np.random.RandomState(seed)
    yy, xx = np.mgrid[0:s, 0:s] / (s - 1.0)
    dx = xx - 0.5; dy = yy - 0.5
    r = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)
    iris = np.array(sp['iris'], np.float32) / 255
    img = np.zeros((s, s, 3), np.float32)
    scl = np.array([0.93, 0.92, 0.9], np.float32) * (1 - 0.25 * np.clip((r - 0.3) / 0.2, 0, 1))[..., None]
    img[:] = scl
    ir = 0.17
    striat = 0.75 + 0.5 * (0.5 + 0.5 * np.sin(ang * 36 + 3 * rng.rand())) * (0.5 + 0.5 * np.sin(ang * 13))
    ic = iris[None, None, :] * (striat[..., None] * (1.3 - 1.0 * np.clip(r / ir, 0, 1))[..., None])
    ic = ic + (np.array([0.9, 0.8, 0.5], np.float32) * 0.0)
    inside = r < ir
    limb = np.clip((r - ir * 0.82) / (ir * 0.18), 0, 1)
    ic = ic * (1 - 0.7 * limb[..., None] * inside[..., None])
    img = np.where(inside[..., None], ic, img)
    pupil = r < ir * 0.38
    img[pupil] = 0.02 if not glow else np.array([1, 1, 1]) * 0.95
    if glow:
        img = np.where(inside[..., None], np.clip(img * 1.4 + 0.15 * iris, 0, 1), img)
        img[pupil] = np.clip(iris * 0.4 + 0.7, 0, 1)
    spec = np.sqrt((dx + 0.06) ** 2 + (dy + 0.07) ** 2) < 0.028
    img[spec] = 1.0
    return (np.clip(img, 0, 1) * 255).astype(np.uint8)


# ------------------------------------------------------------------------------------------ montagem
class Ctx: pass


def build_extras(base, geo, sp, Nb):
    """Cabelo, olhos e acessórios. Devolve (partes_olhos, partes_acessórios) em espaço da malha MakeHuman."""
    b2i = base.b2i
    pos = geo['pos_c']; A = geo['A']; J = geo['J']; Vm = geo['Vm']; head = geo['head']
    hv = A[:, 6] > 0.5
    hp = pos[hv]
    cx = (hp[:, 0].min() + hp[:, 0].max()) / 2; cz = (hp[:, 2].min() + hp[:, 2].max()) / 2
    hw = (hp[:, 0].max() - hp[:, 0].min()) / 2
    topY = hp[:, 1].max()
    el = Vm[14598:14670]; er = Vm[14670:14742]
    ecl = el.mean(0); ecr = er.mean(0)
    eye_y = ecl[1]
    rad = float(np.mean(el.max(0) - el.min(0)) / 2)
    parts_eye = []
    for ec in (ecl, ecr):
        def fn(u, v, ec=ec):
            th = np.pi * v; ph = 2 * np.pi * u
            return ec + rad * 1.0 * np.array([np.sin(th) * np.sin(ph), np.cos(th), np.sin(th) * np.cos(ph)]) + np.array([0, 0, 0.0])
        V, T, uvv = grid_(fn, 12, 8)
        uv = np.c_[0.5 + (V[:, 0] - ec[0]) / (2 * rad), 0.5 - (V[:, 1] - ec[1]) / (2 * rad)]
        uv = np.clip(uv, 0.01, 0.99)
        T = mp.orient_out(V, T, ec)
        p = mp.part(V, T, uv, (1, 1, 1), [('head', 1.0)], b2i)
        parts_eye.append(p)
    acc = []
    h = sp['hair']; style = h['style']; hc = np.array(h['color'], float) / 255
    ac = sp['acc']
    # ---- cabelo / elmo / chapéu
    # calota: triângulos do corpo cuja posição está acima da linha do cabelo
    ang = np.arctan2(pos[:, 0] - cx, pos[:, 2] - cz)
    f = np.cos(ang)
    hairline = eye_y + np.interp(f, [-1, -0.5, 0, 0.5, 0.8, 1], [-0.95, -0.8, 0.45, 0.85, 0.95, 0.95])
    if style == 'cap':
        hairline = hairline + 0.8
    sel = hv & (pos[:, 1] > hairline) & (np.abs(pos[:, 0]) < hw * 1.02)
    # evita orelhas: remove vértices muito laterais abaixo do topo das orelhas
    tri_ok = sel[base.tris].all(1)
    if style in ('short', 'slick', 'long', 'bun', 'spikes', 'cap', 'helmet', 'hat') and tri_ok.any():
        Tc = base.tris[tri_ok]
        used = np.unique(Tc)
        remap = -np.ones(base.n, np.int64); remap[used] = np.arange(len(used))
        Vc = pos[used].copy(); Nc = Nb[used]
        thick = {'short': 0.1, 'slick': 0.07, 'long': 0.11, 'bun': 0.1, 'spikes': 0.08, 'cap': 0.06, 'helmet': 0.2, 'hat': 0.12}[style]
        vol = {'short': 1.03, 'slick': 1.01, 'long': 1.035, 'bun': 1.03, 'spikes': 1.02, 'cap': 1.01, 'helmet': 1.06, 'hat': 1.04}[style]
        cen = np.array([cx, eye_y - 0.2, cz])
        Vc = cen + (Vc - cen) * vol + Nc * thick
        angc = np.arctan2(Vc[:, 0] - cx, Vc[:, 2] - cz)
        u = np.abs(angc) / np.pi
        vtop = (topY - Vc[:, 1]) / max(topY - (eye_y - 1.0), 1.0)
        if style in ('helmet',):
            uv = mp.atlas_uv(np.c_[u, vtop], 'metal'); col = np.array(h.get('metal', (180, 186, 196))) / 255.0
        elif style == 'cap':
            uv = mp.atlas_uv(np.c_[u, vtop], 'metal'); col = hc
        else:
            uv = mp.atlas_uv(np.c_[u, np.clip(vtop, 0, 1) * 0.75], 'hair'); col = (1, 1, 1)
        acc.append(mp.part(Vc, remap[Tc], uv, col, [('head', 1.0)], b2i))
        if style == 'helmet':
            acc.append(mp.torus([cx, eye_y + 0.95, cz], hw * 1.07, 0.09, b2i, [('head', 1.0)], np.array(h.get('metal')) / 255 * 0.8, nu=16, nv=4, axis='y'))
            acc.append(mp.cone([cx, topY + 0.1, cz - 0.9], [cx, topY + 0.65, cz + 0.9], 0.22, b2i, [('head', 1.0)], (0.62, 0.1, 0.13), sides=4, rings=2, r1=0.1))
    t = sp.get('top')
    if t and t.get('flare', 0) > 0 and t['hem'] in ('thigh', 'knee', 'calf', 'ankle'):
        acc.append(build_skirt(base, geo, sp, Nb))
    if style == 'long':
        # manto de cabelo atrás
        Lh = h.get('length', 0.8)
        torso_like = (A[:, 6] + A[:, 7] + A[:, 12] + A[:, 11]) > 0.5
        tp = pos[torso_like]
        y0 = eye_y - 0.55; y1 = J['shoulder'] - 0.2 - 2.4 * (Lh - 0.5) * 2
        ysamp = np.linspace(y0, y1, 24)
        hx = []; bz = []; fz = []
        for yv in ysamp:
            s = tp[np.abs(tp[:, 1] - yv) < 0.3]
            if len(s) < 3:
                hx.append(hx[-1] if hx else hw); bz.append(bz[-1] if bz else cz - 1); fz.append(fz[-1] if fz else cz + 1)
            else:
                hx.append(np.percentile(np.abs(s[:, 0]), 96)); bz.append(s[:, 2].min()); fz.append(s[:, 2].max())
        hx = ndimage.uniform_filter1d(np.array(hx), 3); bz = ndimage.uniform_filter1d(np.array(bz), 3); fz = ndimage.uniform_filter1d(np.array(fz), 3)
        amax = np.radians(100)
        def fnl(u, v):
            th = (u - 0.5) * 2 * amax
            k = v * (len(ysamp) - 1); i0 = int(min(k, len(ysamp) - 2)); fr = k - i0
            hxv = hx[i0] * (1 - fr) + hx[i0 + 1] * fr; bzv = bz[i0] * (1 - fr) + bz[i0 + 1] * fr; fzv = fz[i0] * (1 - fr) + fz[i0 + 1] * fr
            yv = y0 + (y1 - y0) * v
            zc_ = (bzv + fzv) / 2 - 0.1 * v
            rx = hxv + 0.2 + 0.25 * v; rz = (fzv - bzv) / 2 + 0.2 + 0.1 * v
            return np.array([rx * np.sin(th), yv, zc_ - rz * np.cos(th)])
        V, T, uvv = grid_(fnl, 16, 12)
        T = mp.orient_axis(V, T)
        uvh = np.c_[np.abs(2 * uvv[:, 0] - 1), uvv[:, 1] * 0.9 + 0.05]
        vv = uvv[:, 1]
        tt = smooth(vv, 0.3, 0.85)
        itm = lambda i, p: [('head', 1 - tt[i]), ('spine_03', tt[i] + 1e-4)] if tt[i] > 0.01 else [('head', 1.0)]
        acc.append(mp.part(V, T, mp.atlas_uv(uvh, 'hair'), (1, 1, 1), itm, b2i, double=True))
    if style == 'bun':
        acc.append(mp.ellipsoid([cx, topY - 0.55, cz - hw * 0.95], [0.62, 0.5, 0.58], b2i, [('head', 1.0)], hc * 0.95, 10, 6))
    if style == 'spikes':
        rng = np.random.RandomState(9)
        for k in range(11):
            a = 2 * np.pi * k / 11 + 0.2
            rr = hw * 0.62 * (0.4 + 0.6 * (k % 2))
            base_p = [cx + rr * np.sin(a), topY - 0.15 - 0.1 * (k % 3), cz + rr * np.cos(a) * 0.9]
            tip = [cx + rr * 1.5 * np.sin(a), topY + 0.9 + 0.7 * (k % 3) / 2, cz + rr * 1.5 * np.cos(a) * 0.9 - 0.2]
            acc.append(mp.cone(base_p, tip, 0.2, b2i, [('head', 1.0)], hc, sides=4, rings=2))
    if style == 'hat':
        hcol = np.array(h['hatcol']) / 255.0
        acc.append(mp.ellipsoid([cx, topY - 0.85, cz - 0.05], [hw * 1.08, 1.05, hw * 1.15], b2i, [('head', 1.0)], hcol, 12, 5, 0.0, 0.5))
        def fnb(u, v):
            a = 2 * np.pi * u; r = hw * 1.05 + 0.1 + v * 1.0
            return np.array([cx + r * np.sin(a), topY - 0.85 - 0.12 * v, cz - 0.05 + r * np.cos(a)])
        V, T, _ = grid_(fnb, 16, 2)
        acc.append(mp.part(V, T, mp.flat_uv(len(V)), hcol * 0.9, [('head', 1.0)], b2i, double=True))
    # ---- acessórios
    sh_l = head['upperarm_l']; sh_r = head['upperarm_r']; cl_l = head['clavicle_l']
    for a in ac:
        if a == 'halo':
            acc.append(mp.torus([cx, topY + 1.2, cz - 0.2], 0.95, 0.07, b2i, [('head', 1.0)], (1.0, 0.86, 0.3), nu=20, nv=5, axis='y'))
        elif a == 'horns':
            for s in (1, -1):
                acc.append(mp.cone([cx + s * hw * 0.5, topY - 0.45, cz + 0.35], [cx + s * hw * 0.95, topY + 1.7, cz - 0.55], 0.32, b2i, [('head', 1.0)],
                                   (0.16, 0.12, 0.12), sides=6, rings=4, bend=[s * 0.0, 0.0, -0.55]))
        elif a == 'antenna':
            acc.append(mp.cone([cx - hw * 0.95, eye_y + 0.2, cz - 0.3], [cx - hw * 1.05, eye_y + 2.6, cz - 0.9], 0.07, b2i, [('head', 1.0)], (0.62, 0.66, 0.72), sides=4, rings=3, r1=0.04))
            acc.append(mp.ellipsoid([cx - hw * 1.05, eye_y + 2.65, cz - 0.9], [0.12, 0.12, 0.12], b2i, [('head', 1.0)], (0.2, 0.95, 1.0), 6, 4))
        elif a == 'ear_fins':
            for s in (1, -1):
                acc.append(mp.cone([cx + s * hw * 0.98, eye_y + 0.1, cz - 0.15], [cx + s * (hw + 1.5), eye_y + 0.7, cz - 0.9], 0.34, b2i, [('head', 1.0)], (0.2, 0.55, 0.62), sides=3, rings=3, r1=0.05))
        elif a.startswith('pauldrons'):
            colp = np.array({'pauldrons_crystal': (0.8, 0.94, 1.0), 'pauldrons_steel': (0.62, 0.66, 0.72), 'pauldrons_spike': (0.16, 0.13, 0.14)}[a])
            for sh, s in ((sh_l, 1), (sh_r, -1)):
                acc.append(mp.ellipsoid(sh + np.array([s * 0.15, 0.1, 0.0]), [0.95, 0.75, 0.95], b2i, [('clavicle_l' if s > 0 else 'clavicle_r', 1.0)], colp, 10, 5, 0.0, 0.52, uvp=mp.METAL_UV))
                if a == 'pauldrons_spike':
                    acc.append(mp.cone(sh + np.array([s * 0.2, 0.55, 0.0]), sh + np.array([s * 0.45, 1.5, -0.1]), 0.2, b2i, [('clavicle_l' if s > 0 else 'clavicle_r', 1.0)], colp * 1.4, sides=4, rings=2))
                if a == 'pauldrons_crystal':
                    acc.append(mp.cone(sh + np.array([s * 0.3, 0.55, 0.0]), sh + np.array([s * 0.7, 1.7, 0.0]), 0.24, b2i, [('clavicle_l' if s > 0 else 'clavicle_r', 1.0)], (0.7, 0.95, 1.0), sides=4, rings=2))
        elif a in ('wings_feather', 'wings_bat'):
            spine = tp_back(base, geo, J['shoulder'] - 0.9)
            for s in (1, -1):
                root = np.array([s * 0.55, J['shoulder'] - 0.75, spine - 0.25])
                if a == 'wings_feather':
                    acc.append(mp.feather_wing(root, s, b2i, [('spine_03', 1.0)], scale=1.25, rows=3, per=7, col=(1, 1, 1)))
                else:
                    acc.append(mp.bat_wing(root, s, b2i, [('spine_03', 1.0)], scale=0.95, col=(1, 1, 1)))
        elif a == 'tail':
            zb = tp_back(base, geo, J['hip'] - 0.2)
            pts = [[0, J['hip'] - 0.3, zb + 0.2], [0, J['hip'] - 0.6, zb - 0.7], [0.1, J['hip'] - 1.8, zb - 1.7], [0.55, J['hip'] - 3.3, zb - 2.3], [1.2, J['hip'] - 4.3, zb - 2.0], [1.7, J['hip'] - 4.5, zb - 1.2]]
            rr = [0.2, 0.18, 0.14, 0.1, 0.06, 0.02]
            acc.append(mp.tube(pts, rr, b2i, [('pelvis', 1.0)], tuple(np.array(sp['skin']) / 255 * 0.8)))
            acc.append(mp.cone(pts[-1], [pts[-1][0] + 0.25, pts[-1][1] + 0.05, pts[-1][2] + 0.7], 0.2, b2i, [('pelvis', 1.0)], tuple(np.array(sp['skin']) / 255 * 0.8), sides=4, rings=2, r1=0.0))
    return parts_eye, acc, dict(eye_y=eye_y)


def build_skirt(base, geo, sp, Nb):
    """Saia/túnica solta: superfície de revolução da cintura até a barra, pesos misturados pelve/coxas."""
    A, J, pos = geo['A'], geo['J'], geo['pos_c']
    t = sp['top']; hem = HEM[t['hem']](J)
    notarm = ((A[:, 3] + A[:, 4] + A[:, 5] + A[:, 6]) < 0.3)
    tp = pos[notarm]
    y0 = J['waist'] + 0.1
    ys = np.linspace(y0, hem, 20)
    hx = []; bz = []; fz = []
    for yv in ys:
        s = tp[np.abs(tp[:, 1] - yv) < 0.3]
        hx.append(np.percentile(np.abs(s[:, 0]), 98)); bz.append(s[:, 2].min()); fz.append(s[:, 2].max())
    hx = ndimage.uniform_filter1d(np.array(hx), 3); bz = ndimage.uniform_filter1d(np.array(bz), 3); fz = ndimage.uniform_filter1d(np.array(fz), 3)
    fl = t['flare']; col = np.array(t['color']) / 255.0; tr = np.array(t.get('trim', t['color'])) / 255.0
    def fn(u, v):
        k = v * (len(ys) - 1); i0 = int(min(k, len(ys) - 2)); fr = k - i0
        hxv = hx[i0] * (1 - fr) + hx[i0 + 1] * fr; bzv = bz[i0] * (1 - fr) + bz[i0 + 1] * fr; fzv = fz[i0] * (1 - fr) + fz[i0 + 1] * fr
        yv = y0 + (hem - y0) * v
        zc = (bzv + fzv) / 2
        g = 0.3 + fl * 2.0 * v ** 1.2
        a = 2 * np.pi * u
        return np.array([(hxv + g) * np.sin(a), yv, zc + ((fzv - bzv) / 2 + g * 0.85) * np.cos(a)])
    V, T, uvv = mp.grid(fn, 20, 8)
    T = mp.orient_axis(V, T)
    cols = np.where((uvv[:, 1] > 0.93)[:, None], tr, col)
    pw = lambda i, p: [('pelvis', 1 - 0.55 * uvv[i, 1]), ('thigh_l' if p[0] > 0 else 'thigh_r', 0.55 * uvv[i, 1] + 1e-4)] if uvv[i, 1] > 0.05 else [('pelvis', 1.0)]
    return mp.part(V, T, mp.flat_uv(len(V)), cols, pw, base.b2i, double=True)


def tp_back(base, geo, y):
    A = geo['A']; pos = geo['pos_c']
    tl = ((A[:, 6] + A[:, 7] + A[:, 12] + A[:, 11]) > 0.5) & (np.abs(pos[:, 1] - y) < 0.35)
    return float(pos[tl][:, 2].min()) if tl.any() else float(pos[:, 2].min())


def grid_(fn, nu, nv):
    return mp.grid(fn, nu, nv)


# ------------------------------------------------------------------------------------------ poses
def make_poses(base, geo):
    """13 conjuntos de rotações (mundo) por osso: idle, walk x6, atk x4, cast, jump."""
    head = geo['head']; tail = geo['tail']; bones = base.bones; par = base.parent
    rest = {b: (tail[b] - head[b]) for b in bones}
    def rdir(b): return rest[b] / np.linalg.norm(rest[b])
    down = np.array([0, -1.0, 0])

    def pose(spine_lean=0, twist=0, arm=None, leg=None, pelvis_t=0, head_t=0):
        """arm[side]=(swing, elbow, abduction), leg[side]=(swing, knee, tilt). Ângulos em graus."""
        W = {}
        fr = [0.25, 0.6, 1.0]
        for k, nm in enumerate(['spine_01', 'spine_02', 'spine_03']):
            W[nm] = mc.Ry(fr[k] * twist) @ mc.Rx(fr[k] * spine_lean)
        W['pelvis'] = mc.Ry(pelvis_t)
        W['neck_01'] = mc.Ry(0.4 * twist) @ mc.Rx(0.6 * spine_lean)
        W['head'] = mc.Ry(0.2 * twist + head_t) @ mc.Rx(0.3 * spine_lean)
        for s, sd in (('l', 1), ('r', -1)):
            W['clavicle_' + s] = W['spine_03']
            a = (arm or {}).get(s, (0, 8, 10, 0))
            sw, el, ab = a[0], a[1], a[2]
            outx = np.sign(head['upperarm_' + s][0])
            d_up = mc.Rx(-sw) @ np.array([outx * np.sin(np.radians(ab)), -np.cos(np.radians(ab)), 0])
            d_lo = mc.Rx(-(sw + el)) @ np.array([outx * np.sin(np.radians(ab * 0.6)), -np.cos(np.radians(ab * 0.6)), 0])
            Rsp = W['spine_03']
            W['upperarm_' + s] = Rsp @ mc.align(rdir('upperarm_' + s), Rsp.T @ d_up) if False else mc.align(rdir('upperarm_' + s), Rsp @ d_up)
            W['lowerarm_' + s] = mc.align(rdir('lowerarm_' + s), Rsp @ d_lo)
            l = (leg or {}).get(s, (0, 4, 0))
            sw, kn, tilt = l
            outl = np.sign(head['thigh_' + s][0])
            d_th = mc.Rx(-sw) @ np.array([outl * 0.04, -1.0, 0])
            d_ca = mc.Rx(-(sw - kn)) @ np.array([outl * 0.02, -1.0, 0])
            W['thigh_' + s] = mc.align(rdir('thigh_' + s), d_th)
            W['calf_' + s] = mc.align(rdir('calf_' + s), d_ca)
            W['foot_' + s] = mc.Rx(tilt)
        return W

    out = []
    out.append(pose(arm={'l': (0, 10, 9), 'r': (0, 10, 9)}, leg={'l': (0, 2, 0), 'r': (0, 2, 0)}))
    for k in range(6):
        ph = 2 * np.pi * k / 6
        s = np.sin(ph)
        legl = (26 * s, 34 * max(0, -np.sin(ph + 0.7)), 18 * max(0, -s) * 0.6 - 6 * max(0, s) * 0.4 + 0)
        legr = (-26 * s, 34 * max(0, np.sin(ph + 0.7)), 18 * max(0, s) * 0.6 - 6 * max(0, -s) * 0.4)
        out.append(pose(spine_lean=3, twist=-6 * s, pelvis_t=4 * s,
                        arm={'l': (-24 * s, 16 + 12 * max(0, -s), 9), 'r': (24 * s, 16 + 12 * max(0, s), 9)},
                        leg={'l': legl, 'r': legr}))
    # ataque: braço direito
    twist_sgn = -np.sign(head['upperarm_r'][0])
    for k, (a, tw, lean) in enumerate([(150, -18, -6), (105, 22, 12), (45, 30, 16), (8, 8, 6)]):
        out.append(pose(spine_lean=lean, twist=twist_sgn * tw,
                        arm={'r': (a, 35 if k == 0 else 15, 6), 'l': (-12, 24, 12)},
                        leg={'l': (22 if k >= 1 else -8, 15, 0), 'r': (-18 if k >= 1 else 8, 12, 0)}))
    out.append(pose(spine_lean=-4, arm={'l': (95, 12, 14), 'r': (95, 12, 14)}, leg={'l': (4, 4, 0), 'r': (-4, 4, 0)}))
    out.append(pose(spine_lean=4, arm={'l': (70, 25, 20), 'r': (70, 25, 20)}, leg={'l': (35, 55, -20), 'r': (-10, 30, 10)}))
    return out


def fk_rots(base, W):
    """Converte rotações mundo absolutas em rotações locais (acumulativas) para mc.pose_matrices."""
    Rcum = {}; rots = {}
    for b in base.bones:
        p = base.parent[b]
        Rp = Rcum[p] if p in Rcum else np.eye(3)
        if b in W:
            rots[b] = Rp.T @ W[b]; Rcum[b] = W[b]
        else:
            Rcum[b] = Rp
    return rots


# ------------------------------------------------------------------------------------------ exportação RMB2
def write_rmb2(path, frames, uv, col, groups, dims_m):
    nv = len(uv); idx_all = np.concatenate([g['idx'] for g in groups]).astype(np.uint16)
    buf = io.BytesIO()
    buf.write(b'RMB2' + struct.pack('<IIII', nv, len(idx_all), len(frames), len(groups)) + struct.pack('<fff', *dims_m))
    first = 0
    for g in groups:
        buf.write(struct.pack('<IIiI', first, len(g['idx']), g['tex'], g['flags'])); first += len(g['idx'])
    buf.write(uv.astype('<f4').tobytes())
    buf.write(np.clip(np.round(col * 255), 0, 255).astype(np.uint8).tobytes())
    for fi, (p, n) in enumerate(frames):
        if fi == 0:
            buf.write(p.astype('<f4').tobytes())
        else:
            buf.write(np.clip(np.round(p * Q), -32767, 32767).astype('<i2').tobytes())
        buf.write(np.clip(np.round(n * 127), -127, 127).astype(np.int8).tobytes())
    buf.write(idx_all.astype('<u2').tobytes())
    open(path, 'wb').write(buf.getvalue())


def build_character(base, name, outdir, quick=False):
    sp = SPECS[name]
    seed = abs(hash(name)) % 1000 if False else sum(map(ord, name))
    t0 = time.time()
    geo = build_geometry(base, sp)
    pos_c = inflate_clothes(base, geo, sp)
    Nb = mc.vertex_normals(pos_c, base.tris)
    eyes, acc, info = build_extras(base, geo, sp, Nb)
    tex_body = paint_skin(base, geo, sp, seed)
    tex_eye = paint_eye(sp, sp['glow'], seed)
    h = sp['hair']
    hair_rgb = h['color']; hair_hi = h['hi']
    wing_rgb, wing_hi = ((246, 244, 240), (255, 255, 255)) if 'wings_feather' in sp['acc'] else ((70, 20, 26), (150, 40, 44))
    atlas = mp.atlas_texture(hair_rgb, hair_hi, wing_rgb, wing_hi, (150, 156, 164), seed)
    # ---- malha completa: corpo + olhos + acessórios
    P0 = [pos_c]; T0 = [base.tris]; UV = [base.uv]; C = [np.ones((base.n, 3))]
    BI = [base.bi[base.out_v]]; BW = [base.bw[base.out_v]]
    groups = [dict(tris=base.tris, tex=0, flags=0)]
    off = base.n
    gE = []; TNl = [base.tris]
    for p in eyes:
        P0.append(p['V']); UV.append(p['UV']); C.append(p['C']); BI.append(p['BI']); BW.append(p['BW'])
        gE.append(p['T'] + off); TNl.append(p['T'] + off); off += len(p['V'])
    groups.append(dict(tris=np.concatenate(gE), tex=1, flags=0))
    if acc:
        a = mp.merge(acc)
        P0.append(a['V']); UV.append(a['UV']); C.append(a['C']); BI.append(a['BI']); BW.append(a['BW'])
        groups.append(dict(tris=a['T'] + off, tex=2, flags=1)); TNl.append(a['TN'] + off); off += len(a['V'])
    P0 = np.concatenate(P0); UVa = np.concatenate(UV); Ca = np.concatenate(C)
    BIa = np.concatenate(BI); BWa = np.concatenate(BW)
    Ta = np.concatenate([g['tris'] for g in groups])
    N0 = mc.vertex_normals(P0, np.concatenate(TNl))
    # ---- poses (LBS)
    Pw = make_poses(base, geo)
    head = geo['head']
    frames = []
    for W in Pw:
        Pm = mc.pose_matrices(base.bones, base.parent, head, fk_rots(base, W))
        pp, nn = mc.skin(P0, N0, base.bones, Pm, BIa, BWa)
        frames.append((pp, nn))
    # ---- para o espaço do RMB2: frente=+x, cima=+y; (x,y,z)->(z,y,-x)
    rot = np.array([[0, 0, 1.0], [0, 1, 0], [-1.0, 0, 0]])
    frames = [(p @ rot.T, n @ rot.T) for p, n in frames]
    p0 = frames[0][0]
    lo, hi = p0.min(0), p0.max(0)      # quadro 0 inteiro (convenção RMB2: altura 1, base y=0)
    H = hi[1] - lo[1]
    cen = np.array([(lo[0] + hi[0]) / 2, lo[1], (lo[2] + hi[2]) / 2])
    fr = [((p - cen) / H, n) for p, n in frames]
    dims = ((hi - lo)[1] * 0.1, (hi - lo)[0] * 0.1, (hi - lo)[2] * 0.1)
    # grupos finais
    gl = []
    for g in groups:
        gl.append(dict(idx=g['tris'].reshape(-1), tex=g['tex'], flags=g['flags']))
    os.makedirs(outdir, exist_ok=True)
    write_rmb2(os.path.join(outdir, name + '.rmb'), fr, UVa, Ca, gl, dims)
    Image.fromarray(tex_body).save(os.path.join(outdir, name + '_0.jpg'), quality=86, optimize=True)
    Image.fromarray(tex_eye).save(os.path.join(outdir, name + '_1.jpg'), quality=90)
    Image.fromarray(atlas).resize((256, 256), Image.LANCZOS).save(os.path.join(outdir, name + '_2.png'), optimize=True)
    ntri = len(Ta) // 3 if Ta.ndim == 1 else len(Ta)
    print('%-18s verts=%5d tris=%5d  %.1fs  altura=%.2fm' % (name, len(P0), len(Ta), time.time() - t0, dims[0]))
    return len(Ta)


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith('char_') else os.path.join(ROOT, 'app/src/main/assets/rmb2')
    names = [a for a in sys.argv[1:] if a.startswith('char_')] or NAMES
    base = Base()
    for n in names:
        build_character(base, n, out)

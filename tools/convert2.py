#!/usr/bin/env python3
"""Conversor glb/vrm -> RMB2 (modelo com textura, UV e quadros de animação pré-calculados).

Formato RMB2 (little endian), lido por Renderer3D.loadRmb2():
  'RMB2' | u32 nv | u32 ni | u32 nframes | u32 ngroups | f32 altura, largura, profundidade (m, quadro 0)
  grupos[ngroups]: u32 primeiroIndice, u32 qtdIndices, i32 textura(-1 = sem), u32 flags(1 = recorte alfa)
  uv  f32[nv*2]            cor u8[nv*3] (baseColorFactor)
  quadro 0:  pos f32[nv*3] , nrm i8[nv*3]
  quadros 1..n-1: pos i16[nv*3] (escala 1/12000), nrm i8[nv*3]
  idx u16[ni]
Posição normalizada: altura do quadro 0 = 1, centro em xz, base em y=0, frente do personagem = +x.
Texturas são gravadas em <saida>/<nome>_<i>.png|jpg (reduzidas).

Personagens rigados (VRM) ganham poses geradas aqui (LBS em numpy): parado, andar, atacar, magia, pulo.
"""
import sys, os, io, json, struct
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert_glb as cg

Q = 12000.0
QUANT = False   # True: PNGs com alpha viram paleta de 256 cores e JPEG usa qualidade JPEG_Q (menor tamanho)
JPEG_Q = 88


def rodrigues(axis, deg):
    a = np.array(axis, dtype=np.float64)
    a = a / np.linalg.norm(a)
    t = np.radians(deg)
    K = np.array([[0, -a[2], a[1]], [a[2], 0, -a[0]], [-a[1], a[0], 0]])
    return np.eye(3) + np.sin(t) * K + (1 - np.cos(t)) * (K @ K)


def about(pivot, R3):
    M = np.eye(4)
    M[:3, :3] = R3
    M[:3, 3] = pivot - R3 @ pivot
    return M


class Rig:
    def __init__(self, j, d, bo):
        self.j, self.d, self.bo = j, d, bo
        self.nodes = j['nodes']
        n = len(self.nodes)
        self.parent = [-1] * n
        for i, nd in enumerate(self.nodes):
            for c in nd.get('children', []):
                self.parent[c] = i
        self.G = [None] * n

        def walk(i, M):
            self.G[i] = M @ cg.node_matrix(self.nodes[i])
            for c in self.nodes[i].get('children', []):
                walk(c, self.G[i])
        for r in j['scenes'][j.get('scene', 0)]['nodes']:
            walk(r, np.eye(4))
        hb = j.get('extensions', {}).get('VRM', {}).get('humanoid', {}).get('humanBones', [])
        self.bone = {b['bone']: b['node'] for b in hb}
        self.skin = j['skins'][0]
        self.joints = self.skin['joints']
        self.ibm = cg.accessor(j, d, bo, self.skin['inverseBindMatrices']).reshape(-1, 4, 4).astype(np.float64).transpose(0, 2, 1)

    def pos(self, name):
        return self.G[self.bone[name]][:3, 3].copy() if name in self.bone else None

    def axes(self):
        L = self.pos('leftUpperLeg') - self.pos('rightUpperLeg')
        L[1] = 0
        l = L / np.linalg.norm(L)
        up = np.array([0, 1.0, 0])
        f = np.cross(l, up)
        return l, f / np.linalg.norm(f), up

    def pose_matrices(self, rots):
        """rots: {osso: matriz 3x3 em eixos do mundo, em torno da articulação em repouso}"""
        n = len(self.nodes)
        P = [None] * n
        rotm = {self.bone[b]: about(self.G[self.bone[b]][:3, 3], R) for b, R in rots.items() if b in self.bone}

        def walk(i, Pp):
            P[i] = Pp @ rotm.get(i, np.eye(4))
            for c in self.nodes[i].get('children', []):
                walk(c, P[i])
        for r in self.j['scenes'][self.j.get('scene', 0)]['nodes']:
            walk(r, np.eye(4))
        return P

    def skin_mats(self, P):
        return np.array([P[jn] @ self.G[jn] @ self.ibm[k] for k, jn in enumerate(self.joints)])


def poses(rig):
    """Devolve lista de (nome, rots) com os quadros de animação."""
    l, f, up = rig.axes()
    have = lambda b: b in rig.bone
    # calibra sinais pelos efeitos reais na malha
    def tip(b):
        for cand in (b + 'Hand', b + 'Foot'):
            pass
    sA = {}
    for side in ('left', 'right'):
        ub, hb = side + 'UpperArm', side + 'Hand'
        if have(ub) and have(hb):
            pv = rig.pos(ub); h0 = rig.pos(hb)
            best = None
            for s in (1, -1):
                h1 = pv + rodrigues(f, s * 70) @ (h0 - pv)
                if best is None or h1[1] < best[1]:
                    best = (s, h1[1])
            sA[side] = best[0]
    # swing positivo = para frente (+f)
    def swing_sign(top, tip_):
        pv = rig.pos(top); t0 = rig.pos(tip_)
        v = t0 - pv
        a = rodrigues(l, 30) @ v
        return 1 if np.dot(a - v, f) > 0 else -1
    sw = {}
    for top, tp in (('leftUpperLeg', 'leftFoot'), ('rightUpperLeg', 'rightFoot')):
        if have(top) and have(tp):
            sw[top] = swing_sign(top, tp)
    sl = sw.get('leftUpperLeg', 1)

    def R(axis, deg):
        return rodrigues(axis, deg)

    def base(arm_down=70):
        r = {}
        for side in ('left', 'right'):
            if side in sA:
                r[side + 'UpperArm'] = R(f, sA[side] * arm_down)
        return r

    def combo(*Rs):
        M = np.eye(3)
        for x in Rs:
            M = x @ M
        return M

    def arm(r, side, swing_deg, bend=12, down=70):
        # primeiro abaixa o braço (eixo f), depois balança (eixo l)
        if side in sA:
            r[side + 'UpperArm'] = combo(R(f, sA[side] * down), R(l, sl * swing_deg))
            if have(side + 'LowerArm'):
                r[side + 'LowerArm'] = R(l, sl * bend)

    def leg(r, side, swing_deg, knee=0):
        top = side + 'UpperLeg'
        if top in sw:
            r[top] = R(l, sw[top] * swing_deg)
            if have(side + 'LowerLeg'):
                r[side + 'LowerLeg'] = R(l, -sw[top] * knee)

    out = []
    r = base(); arm(r, 'left', 0, 8); arm(r, 'right', 0, 8)
    out.append(('idle', r))
    for k in range(6):  # andar
        ph = 2 * np.pi * k / 6
        r = {}
        A = 30
        leg(r, 'left', A * np.sin(ph), 35 * max(0, -np.sin(ph + 0.6)))
        leg(r, 'right', -A * np.sin(ph), 35 * max(0, np.sin(ph + 0.6)))
        arm(r, 'left', -26 * np.sin(ph), 14 + 10 * max(0, -np.sin(ph)))
        arm(r, 'right', 26 * np.sin(ph), 14 + 10 * max(0, np.sin(ph)))
        if have('spine'):
            r['spine'] = R(l, sl * 5)
        out.append(('walk%d' % k, r))
    for k, (a, tw, lean) in enumerate([(150, -18, -6), (105, 22, 12), (45, 30, 16), (8, 8, 6)]):  # ataque (braço direito)
        r = {}
        arm(r, 'right', a, 35 if k == 0 else 15)
        arm(r, 'left', -10, 20)
        leg(r, 'left', 22 if k >= 1 else -8, 15)
        leg(r, 'right', -18 if k >= 1 else 8, 10)
        if have('spine'):
            r['spine'] = combo(R(l, sl * lean), R(up, tw))
        out.append(('atk%d' % k, r))
    r = {}
    arm(r, 'left', 95, 10, 50); arm(r, 'right', 95, 10, 50)
    if have('spine'):
        r['spine'] = R(l, sl * -4)
    out.append(('cast', r))
    r = {}
    arm(r, 'left', 70, 25); arm(r, 'right', 70, 25)
    leg(r, 'left', 35, 55); leg(r, 'right', -10, 30)
    out.append(('jump', r))
    return out, l, f, up


def convert_model(path, outdir, name, tex_max=256, rigged=False, rot=None, skip_mat=()):
    j, d, bo = cg.load(path)
    imgs = cg.images(j, d, bo)
    texs = j.get('textures', [])
    nodes = j['nodes']
    P, N, U, C, I, GR = [], [], [], [], [], []
    JNT, WGT = [], []
    base = 0
    tex_ids = {}
    skin_node_prims = []

    def tex_index(mt):
        if 'baseColorTexture' not in mt:
            return -1, 0
        t = texs[mt['baseColorTexture']['index']]
        src = t.get('source', 0)
        if imgs[src] is None:
            return -1, 0
        if src not in tex_ids:
            im = Image.fromarray((imgs[src] * 255).astype(np.uint8), 'RGBA')
            if max(im.size) > tex_max:
                s = tex_max / max(im.size)
                im = im.resize((max(1, int(im.width * s)), max(1, int(im.height * s))), Image.LANCZOS)
            a = np.asarray(im)[:, :, 3]
            cut = 1 if a.min() < 200 else 0
            tid = len(tex_ids)
            fn = '%s_%d.%s' % (name, tid, 'png' if cut else 'jpg')
            if cut:
                if QUANT:
                    im = im.quantize(256, method=Image.FASTOCTREE)
                im.save(os.path.join(outdir, fn), optimize=True)
            else:
                im.convert('RGB').save(os.path.join(outdir, fn), quality=JPEG_Q, optimize=True)
            tex_ids[src] = (tid, cut)
        return tex_ids[src]

    def walk(ni, M):
        nonlocal base
        n = nodes[ni]
        G = np.eye(4) if 'skin' in n else M @ cg.node_matrix(n)
        if 'mesh' in n and not (skip_mat and 'collider' in n.get('name', '').lower()):
            for pr in j['meshes'][n['mesh']]['primitives']:
                if pr.get('mode', 4) != 4 or 'indices' not in pr:
                    continue
                if skip_mat and 'material' not in pr:
                    continue  # malha de colisao sem material
                if skip_mat and 'material' in pr and any(k in j['materials'][pr['material']].get('name', '').lower() for k in skip_mat):
                    continue  # ex.: casca de contorno ('outline') invertida
                at = pr['attributes']
                pos = cg.accessor(j, d, bo, at['POSITION']).astype(np.float64)
                nrm = cg.accessor(j, d, bo, at['NORMAL']).astype(np.float64) if 'NORMAL' in at else np.tile([0, 1, 0], (len(pos), 1)).astype(np.float64)
                uv = cg.accessor(j, d, bo, at['TEXCOORD_0']).astype(np.float32) if 'TEXCOORD_0' in at else np.zeros((len(pos), 2), np.float32)
                p4 = np.c_[pos, np.ones(len(pos))] @ G.T
                nm = nrm @ np.linalg.inv(G[:3, :3]).T
                nm /= np.maximum(np.linalg.norm(nm, axis=1, keepdims=True), 1e-9)
                col = np.ones((len(pos), 3), np.float32)
                tid, cut = -1, 0
                if 'material' in pr:
                    mat = j['materials'][pr['material']]
                    mt = mat.get('pbrMetallicRoughness', {})
                    col = np.ones((len(pos), 3), np.float32) * np.array(mt.get('baseColorFactor', [1, 1, 1, 1])[:3], np.float32)
                    tid, cut = tex_index(mt)
                if 'COLOR_0' in at:
                    cc0 = cg.accessor(j, d, bo, at['COLOR_0']).astype(np.float32)[:, :3]
                    if cc0.mean() >= 0.1:  # COLOR_0 quase preto (AO quebrado em alguns glb) e ignorado
                        col = col * cc0
                if tid < 0 and col.mean() < 0.1:
                    col = np.ones_like(col) * np.array([0.80, 0.78, 0.74], np.float32)  # sem textura e preto: cor neutra
                idx = cg.accessor(j, d, bo, pr['indices']).reshape(-1).astype(np.int64)
                P.append(p4[:, :3]); N.append(nm); U.append(uv); C.append(col)
                GR.append((sum(len(x) for x in I), len(idx), tid, cut))
                I.append(idx + base)
                if 'JOINTS_0' in at:
                    JNT.append(cg.accessor(j, d, bo, at['JOINTS_0']).astype(np.int64))
                    WGT.append(cg.accessor(j, d, bo, at['WEIGHTS_0']).astype(np.float64))
                else:
                    JNT.append(np.zeros((len(pos), 4), np.int64)); WGT.append(np.zeros((len(pos), 4)))
                base += len(pos)
        for c in n.get('children', []):
            walk(c, G)

    for r in j['scenes'][j.get('scene', 0)]['nodes']:
        walk(r, np.eye(4))
    P = np.concatenate(P); N = np.concatenate(N); U = np.concatenate(U); C = np.concatenate(C); I = np.concatenate(I)
    JNT = np.concatenate(JNT); WGT = np.concatenate(WGT)
    nv = len(P)
    frames = [(P, N)]
    names = ['rest']
    rotf = None
    if rigged and 'skins' in j and len(j.get('skins', [])):
        rig = Rig(j, d, bo)
        plist, l, f, up = poses(rig)
        # rotação para frente = +x: x' = v.f, y' = v.up, z' = v.(f x up)
        rotf = np.array([f, up, np.cross(f, up)])
        frames = []
        names = []
        for nm_, rots in plist:
            S = rig.skin_mats(rig.pose_matrices(rots))
            Pn = np.zeros((nv, 3)); Nn = np.zeros((nv, 3))
            for k in range(4):
                Mk = S[JNT[:, k]]
                w = WGT[:, k:k + 1]
                Pn += w * np.einsum('nij,nj->ni', Mk[:, :3, :3], P) + w * Mk[:, :3, 3]
                Nn += w * np.einsum('nij,nj->ni', Mk[:, :3, :3], N)
            Nn /= np.maximum(np.linalg.norm(Nn, axis=1, keepdims=True), 1e-9)
            frames.append((Pn, Nn)); names.append(nm_)
    if rotf is not None:
        frames = [(p @ rotf.T, n @ rotf.T) for p, n in frames]
    if rot:  # lista de (eixo, graus) aplicada à malha antes de normalizar (ex.: [('y', 90)] gira a frente)
        Rm = np.eye(3)
        for ax, dg in rot:
            Rm = rodrigues({'x': [1, 0, 0], 'y': [0, 1, 0], 'z': [0, 0, 1]}[ax], dg) @ Rm
        frames = [(p @ Rm.T, n @ Rm.T) for p, n in frames]
    p0 = frames[0][0]
    lo, hi = p0.min(0), p0.max(0)
    H = max(hi[1] - lo[1], 1e-6)
    cen = np.array([(lo[0] + hi[0]) / 2, lo[1], (lo[2] + hi[2]) / 2])
    buf = io.BytesIO()
    buf.write(b'RMB2' + struct.pack('<IIII', nv, len(I), len(frames), len(GR)) + struct.pack('<fff', hi[1] - lo[1], hi[0] - lo[0], hi[2] - lo[2]))
    for g in GR:
        buf.write(struct.pack('<IIiI', *g))
    buf.write(U.astype('<f4').tobytes())
    buf.write(np.clip(np.round(C * 255), 0, 255).astype(np.uint8).tobytes())
    for fi, (p, n) in enumerate(frames):
        q = (p - cen) / H
        if fi == 0:
            buf.write(q.astype('<f4').tobytes())
        else:
            buf.write(np.clip(np.round(q * Q), -32767, 32767).astype('<i2').tobytes())
        buf.write(np.clip(np.round(n * 127), -127, 127).astype(np.int8).tobytes())
    buf.write(I.astype('<u2').tobytes())
    open(os.path.join(outdir, name + '.rmb'), 'wb').write(buf.getvalue())
    return nv, len(I) // 3, len(frames), len(tex_ids), hi - lo, names, (frames, cen, H, U, GR, tex_ids)


if __name__ == '__main__':
    od = sys.argv[1]
    os.makedirs(od, exist_ok=True)
    for a in sys.argv[2:]:
        rigged = a.startswith('+')
        a = a.lstrip('+')
        name, path = a.split('=', 1)
        try:
            nv, nt, nf, ntex, ext, names, _ = convert_model(path, od, name, 512 if rigged else 256, rigged)
            print('%-12s v=%5d tris=%5d frames=%2d tex=%d  %.2f x %.2f x %.2f' % (name, nv, nt, nf, ntex, ext[0], ext[1], ext[2]))
        except Exception as ex:
            import traceback
            print('FALHOU', name, repr(ex))
            traceback.print_exc()

#!/usr/bin/env python3
"""Valida todos os .rmb (formato RMB2) de um diretorio e opcionalmente gera INDEX.txt.
Uso: python3 -I tools/check_rmb2.py [DIR] [--index]
Confere: magica, tamanho do arquivo = tamanho calculado pelo cabecalho, indices < nv, grupos dentro de [0,ni),
textura referenciada existe (<nome>_<i>.jpg|png), flags validas, dimensoes finitas, triangulos <= 8000 (aviso)."""
import sys, os, struct, glob
import numpy as np

CATS = [('char_', 'char'), ('fauna_', 'fauna'), ('veg_', 'vegetacao'), ('rock_', 'rocha'), ('crystal_', 'cristal'),
        ('prop_', 'prop'), ('mount_', 'montanha'), ('isle_', 'ilha'), ('boss_', 'boss'), ('robot', 'robot')]


def categoria(n):
    for p, c in CATS:
        if n.startswith(p):
            return c
    return 'outro'


def parse(path, d):
    """Devolve (info, erros)."""
    err = []
    b = open(path, 'rb').read()
    name = os.path.basename(path)[:-4]
    if b[:4] != b'RMB2':
        return None, ['magica invalida']
    nv, ni, nf, ng = struct.unpack_from('<IIII', b, 4)
    h, w, p = struct.unpack_from('<fff', b, 20)
    exp = 32 + 16 * ng + 8 * nv + 3 * nv + (15 * nv) + (nf - 1) * 9 * nv + 2 * ni
    if nf < 1:
        err.append('nframes=0')
    if len(b) != exp:
        err.append('tamanho %d != esperado %d' % (len(b), exp))
        return None, err
    if not all(np.isfinite([h, w, p])) or h <= 0:
        err.append('dimensoes invalidas %s' % ((h, w, p),))
    if ni % 3 or ni == 0:
        err.append('ni nao multiplo de 3')
    off = 32
    for g in range(ng):
        first, cnt, tex, flags = struct.unpack_from('<IIiI', b, off)
        off += 16
        if first + cnt > ni or first % 3 or cnt % 3:
            err.append('grupo %d fora do intervalo' % g)
        if flags not in (0, 1):
            err.append('flags invalidas')
        if tex >= 0:
            if not any(os.path.exists(os.path.join(d, '%s_%d.%s' % (name, tex, e))) for e in ('jpg', 'png')):
                err.append('textura %d ausente' % tex)
    uvo = off
    uv = np.frombuffer(b, '<f4', nv * 2, uvo)
    if not np.all(np.isfinite(uv)):
        err.append('uv nao finito')
    idxo = len(b) - 2 * ni
    idx = np.frombuffer(b, '<u2', ni, idxo)
    if idx.max() >= nv:
        err.append('indice %d >= nv %d' % (idx.max(), nv))
    p0 = np.frombuffer(b, '<f4', nv * 3, uvo + 8 * nv + 3 * nv)
    if not np.all(np.isfinite(p0)):
        err.append('pos nao finita')
    elif abs(p0.reshape(-1, 3)[:, 1].min()) > 1e-3 or abs(p0.reshape(-1, 3)[:, 1].max() - 1) > 1e-3:
        err.append('quadro 0 nao normalizado (altura 1, base 0)')
    if ni // 3 > 8000 and not name.startswith('char_'):
        err.append('AVISO: %d triangulos' % (ni // 3))
    return dict(name=name, nv=nv, tris=ni // 3, nf=nf, h=h, w=w, p=p, ng=ng), err


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    d = args[0] if args else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'rmb2')
    files = sorted(glob.glob(os.path.join(d, '*.rmb')))
    bad = 0
    infos = []
    used = set()
    for f in files:
        info, err = parse(f, d)
        for e in err:
            print('%s: %s' % (os.path.basename(f), e))
        if [e for e in err if not e.startswith('AVISO')]:
            bad += 1
        if info:
            infos.append(info)
    names = {i['name'] for i in infos}
    for t in glob.glob(os.path.join(d, '*.jpg')) + glob.glob(os.path.join(d, '*.png')):
        stem = os.path.basename(t).rsplit('.', 1)[0].rsplit('_', 1)[0]
        if stem not in names:
            print('textura orfa:', os.path.basename(t))
    total = sum(os.path.getsize(f) for f in glob.glob(os.path.join(d, '*')))
    print('%d modelos, %d com erro, total %.2f MB' % (len(files), bad, total / 1e6))
    if '--index' in sys.argv and not bad:
        with open(os.path.join(d, 'INDEX.txt'), 'w') as o:
            for i in sorted(infos, key=lambda x: x['name']):
                o.write('%s %d %.3f %.3f %.3f %s\n' % (i['name'], i['nf'], i['h'], i['w'], i['p'], categoria(i['name'])))
        print('INDEX.txt gerado')
    sys.exit(1 if bad else 0)


if __name__ == '__main__':
    main()

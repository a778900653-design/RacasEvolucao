#!/usr/bin/env python3
"""Baixa modelos fotogramétricos CC0 do Poly Haven (api.polyhaven.com) e converte para RMB2 (ph_*.rmb).
Roda só na CI do GitHub (o sandbox de desenvolvimento não alcança esse site). Falha de forma suave:
qualquer erro de rede/conversão apenas pula o modelo e o jogo usa os modelos já embutidos.
Uso: python3 tools/fetch_polyhaven.py [SAIDA]
Crédito exigido pelo site: 'Powered by Poly Haven' (CC0)."""
import sys, os, json, struct, urllib.request, tempfile, shutil, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert2 as c2
c2.QUANT = False
c2.JPEG_Q = 85

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'rmb2')
UA = {'User-Agent': 'RacasEvolucao-asset-fetch/1.0 (github.com/a778900653-design/RacasEvolucao)'}
MAXTRIS = 45000
TARGET = {'tree': 14000, 'rock': 8000, 'plant': 5000}   # triangulos alvo apos reduzir (Blender)
MINH = {'tree': 2.0, 'rock': 0.4, 'plant': 0.15}         # altura minima real (m) para valer a pena
BAD = ('chair', 'seat', 'planter', 'pot', 'moon', 'rocking', 'street', 'modular', 'quiver', 'bench', 'table', 'lamp',
       'crystalline', 'moss', 'coast_land', 'cliff', 'boulder_01')
BLENDER = shutil.which('blender')
QUOTA = {'tree': 12, 'rock': 12, 'plant': 24}
KEYS = {'tree': ('tree', 'pine', 'birch', 'oak', 'stump', 'trunk', 'palm'),
        'rock': ('rock', 'boulder', 'stone', 'cliff'),
        'plant': ('fern', 'bush', 'shrub', 'plant', 'grass', 'flower', 'weed', 'clover', 'ivy', 'moss', 'bramble')}


def get(url, binary=False):
    for _ in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
                d = r.read()
                return d if binary else json.loads(d)
        except Exception as e:
            err = e
            time.sleep(2)
    raise err


def pack_glb(gltf_path, files):
    """Junta .gltf + .bin + imagens num .glb (o conversor só lê glb)."""
    j = json.load(open(gltf_path))
    blob = bytearray()
    views = j.setdefault('bufferViews', [])
    bufs = j['buffers']
    # buffer 0 externo
    b0 = open(os.path.join(os.path.dirname(gltf_path), bufs[0]['uri']), 'rb').read()
    assert len(bufs) == 1
    blob += b0
    while len(blob) % 4: blob.append(0)
    used = set()
    for m in j.get('materials', []):
        t = m.get('pbrMetallicRoughness', {}).get('baseColorTexture')
        if t is not None:
            used.add(j['textures'][t['index']].get('source', 0))
    for ii, im in enumerate(j.get('images', [])):
        uri = im.pop('uri', None)
        if uri is None or ii not in used:
            continue
        p = os.path.join(os.path.dirname(gltf_path), uri)
        if not os.path.exists(p):
            continue
        raw = open(p, 'rb').read()
        views.append({'buffer': 0, 'byteOffset': len(blob), 'byteLength': len(raw)})
        im['bufferView'] = len(views) - 1
        im['mimeType'] = 'image/png' if uri.lower().endswith('png') else 'image/jpeg'
        blob += raw
        while len(blob) % 4: blob.append(0)
    bufs[0] = {'byteLength': len(blob)}
    js = json.dumps(j).encode()
    while len(js) % 4: js += b' '
    out = b'glTF' + struct.pack('<II', 2, 12 + 8 + len(js) + 8 + len(blob))
    out += struct.pack('<I', len(js)) + b'JSON' + js + struct.pack('<I', len(blob)) + b'BIN\0' + bytes(blob)
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    allm = get('https://api.polyhaven.com/assets?t=models')
    print('modelos no catalogo:', len(allm))
    done = {k: 0 for k in QUOTA}
    credits = []
    for aid, meta in sorted(allm.items()):
        low = (aid + ' ' + ' '.join(meta.get('tags', [])) + ' ' + ' '.join(meta.get('categories', []))).lower()
        if 'nature' not in meta.get('categories', []) and 'plants' not in low and 'rock' not in low and 'tree' not in low:
            continue
        if any(b in aid.lower() for b in BAD):
            continue
        kind = next((k for k, ks in KEYS.items() if any(x in aid.lower() for x in ks)), None)
        if kind is None or done[kind] >= QUOTA[kind]:
            continue
        tmp = tempfile.mkdtemp()
        try:
            fl = get('https://api.polyhaven.com/files/' + aid)['gltf']['1k']['gltf']
            gp = os.path.join(tmp, aid + '.gltf')
            open(gp, 'wb').write(get(fl['url'], True))
            for rel, inc in fl.get('include', {}).items():
                dst = os.path.join(tmp, rel)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                if rel.lower().endswith(('.bin', '.jpg', '.png')) and ('diff' in rel.lower() or 'col' in rel.lower() or rel.endswith('.bin') or 'alb' in rel.lower()):
                    open(dst, 'wb').write(get(inc['url'], True))
            glb = os.path.join(tmp, aid + '.glb')
            name = 'ph_%s_%s' % (kind, aid.lower().replace('-', '_'))
            if BLENDER:
                dec = os.path.join(tmp, aid + '_dec.glb')
                import subprocess
                pr = subprocess.run([BLENDER, '-b', '--python-exit-code', '1', '-P', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'blender_decimate.py'),
                                '--', gp, dec, str(TARGET[kind])], capture_output=True, text=True, timeout=600)
                if pr.returncode != 0 or not os.path.exists(dec):
                    print('BLENDER ERRO', aid, pr.returncode, (pr.stdout + pr.stderr)[-700:])
                    raise RuntimeError('blender')
                glb = dec
            else:
                open(glb, 'wb').write(pack_glb(gp, None))
            nv, nt, nf, ntex, ext, names, _ = c2.convert_model(glb, OUT, name, 1024, False, None, ())
            if ext[0] < MINH[kind] or nt > MAXTRIS or nv > 65000:
                for f in os.listdir(OUT):
                    if f.startswith(name + '.') or f.startswith(name + '_'):
                        os.remove(os.path.join(OUT, f))
                print('PULADO (tris=%d)' % nt, aid)
                continue
            done[kind] += 1
            credits.append('%s: Poly Haven CC0 (%s)' % (name, aid))
            print('OK %-40s tris=%6d tex=%d h=%.2f' % (name, nt, ntex, ext[0]))
        except Exception as e:
            print('FALHOU', aid, repr(e))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    open(os.path.join(OUT, 'CREDITS_polyhaven.txt'), 'w').write(
        'Powered by Poly Haven (polyhaven.com) - modelos CC0\n' + '\n'.join(credits) + '\n')
    print('resumo', done)


if __name__ == '__main__':
    try:
        main()
    except Exception as e:
        print('fetch_polyhaven abortado (sem rede?):', repr(e))

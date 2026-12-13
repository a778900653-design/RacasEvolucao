#!/usr/bin/env python3
"""Gera os modelos de cenario/fauna (RMB2 texturizado) em app/src/main/assets/rmb2 a partir dos modelos CC0
do repositorio Polygonal Mind clonado em /home/claude/toxsam/cc0-models-polygonal-mind/projects.
Uso: python3 -I tools/build_scenery.py [REPO_PROJECTS] [SAIDA]
Cada entrada do MANIFEST: nome -> (pasta/arquivo, opcoes). Opcoes: rot=[(eixo,graus)] para orientar (fauna: frente = +x)."""
import sys, os, glob
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert2 as c2
c2.QUANT = True
c2.JPEG_Q = 80

SRC = '/home/claude/toxsam/cc0-models-polygonal-mind/projects'
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'rmb2')
MAXTRIS = 8000
SKIP = ('outline',)   # cascas de contorno invertidas (toon) sao descartadas

M = {}
def add(prefix, items, start=1):
    for i, it in enumerate(items):
        opts = {}
        if isinstance(it, tuple):
            it, opts = it
        M['%s%d' % (prefix, start + i)] = (it, opts)
def one(name, it, **opts):
    M[name] = (it, opts)

P = 'MomusPark/'; A = 'avatar-garden/'; T = 'towers/'; L = 'lunar-year/'; MF = 'medieval-fair/'
CR = 'crystal-crossroads/'; TC1 = 'tomb-chaser-1/'; TC2 = 'tomb-chaser-2/'; CA = 'ca-world/'
# ---- vegetacao
add('veg_tree', [P+'Tree_01_Art', P+'Tree_02_Art', P+'Tree_03_Art', P+'Tree_04_Art', A+'Tree01', A+'Tree02', A+'Tree03',
                 A+'Tree04', T+'Spooky_Tree_Art', 'aero-system/Tree_01_Art', 'abm/Sakura01_Art'])
add('veg_pine', [T+'LoveDeath_Pine_Art', T+'LoveDeath_BigPine_Art', 'christmas/XmasTree'])
add('veg_palm', [A+'BasePalmTree01', A+'PalmTree02', A+'PalmTree03', A+'PalmTree04', TC1+'PalmTree_Art'])
add('veg_bush', [P+'Bush_01_Art', P+'Bush_02_Art', P+'Bush_03_art'] + [A+'Bush%02d' % i for i in range(1, 10)] +
    ['transit/Plant_01_Art', 'transit/Plant_02_Art', T+'LoveDeath_Plant_Art'])
add('veg_grass', [A+'Grass01', A+'Grass02', A+'Grass03', A+'Grass04', A+'SmallGrass01', P+'Grass_01_a', P+'Grass_01_b',
                  TC2+'Reed_Art', TC2+'Grass01_Art'])
add('veg_flower', [P+'Flower_01_a', P+'Flower_01_b', P+'Flower_02_a_Art', P+'Flower_02_b_Art', P+'Flower_03_a', P+'Flower_03_b'] +
    [(A+'Flower%02d' % i, {'rot': [('x', 90)]}) for i in range(1, 9)])
add('veg_mushroom', [P+'Mushroom_01_Art', P+'Mushroom_02_Art', T+'Colony_Mushroom_Art'])
add('veg_log', [P+'Log_01_Art', P+'Tree_Trunk_01_Art', A+'Trunk01', T+'LoveDeath_Log_Art', 'christmas/WoodChunks'])
add('veg_root', [P+'Root_01_Art', P+'Root_02_Art'])
# ---- rochas e cristais
add('rock_', [P+'Rock_01_Art', P+'Rock_02_Art', P+'Rock_03_Art', P+'Rock_04_Art', P+'Rock_05_Art'] +
    [A+'Stone%02d' % i for i in range(1, 6)] + [L+'Rock01', L+'Rock02', 'transit/Rock_01', 
    CA+'Rock_01', CA+'Rock_02', CA+'Rock_03', CR+'Dune_Sand', 'tomb-chaser-1/SandMount_Art'])
add('crystal_', [CR+'Crystal_Small_01', CR+'Crystal_Small_02', CR+'Crystal_Small_03', CR+'Crystal_Small_04',
                 CR+'Crystal_Cluster', CR+'Crystal_ClusterSurrounded', CR+'Crystal_Base', T+'Colony_Monolith_Art',
                 T+'Colony_Monolith_02_Art', TC1+'Gem03_Art'])
# ---- props
one('prop_tavern', MF+'Tabern')
add('prop_barrel', [MF+'Barrel', MF+'SmallBarrel_Art', MF+'Barrel_Beer_Mountain'])
add('prop_cart', [MF+'Cart', T+'LoveDeath_MineCart_Art'])
add('prop_lamp', [MF+'Lamp', L+'Lamp01', L+'Lamp02', L+'Lamp03', L+'Lamp04', L+'OutterLamp', 'christmas/Lamp01',
                  T+'Spooky_Tower_Lantern_Art', CA+'Light_Streetlight_01', 'aero-system/Aero_Lampost_01', TC1+'Torch_Art'])
add('prop_sign', [MF+'SignPost', MF+'Signbook', P+'Signal_01_Art', P+'Signal_02_Art', A+'SignArrow01', A+'SignArrow02',
                  A+'SignArrow03', 'transit/Tower_Station_Sign_Art', MF+'EntranceBoard'])
add('prop_ruins', [P+'Str_Ruins_01_Art', P+'Str_Ruins_02_Art', P+'Str_Ruins_03_Art', P+'Str_Ruins_05_Art', CR+'Wall_Broken_01',
                   CR+'Wall_CornerBroken', CR+'Wall_01', CR+'Wall_Small_01'])
add('prop_column', [CR+'Column_Regular', CR+'Column_SmallBroken_01', L+'Column', P+'Str_Column_04_Art', TC1+'Column_Art',
                    TC2+'Column01_Art', T+'Tower_Base_Column_Art', 'christmas/WoodColumn', A+'StandColumn01', TC1+'Obelisk_Art'])
add('prop_statue', [TC1+'GodAnubis_Art', TC1+'GodBastet_Art', TC1+'GodRa_Art'])
one('prop_fountain', P+'Str_Fountain_01_Art')
add('prop_fence', [P+'Fence_01_Art', P+'Fence_01_Post_Art', L+'Fence01', 'christmas/Fence', T+'Spooky_Fence_Art',
                   'transit/Tower_Ornamental_Fence_Art', T+'LoveDeath_Fence_Art', 'transit/Tower_Station_Fence_Art'])
add('prop_arc', [CR+'Arc', L+'ArchBanner', A+'StandArc01', A+'StandArc02', 'cryptoavatars-retro-booth/Japanese_Arch',
                 'christmas/WoodArc', TC1+'TempleArch01_Art'])
add('prop_bench', [P+'Bench_01_Art', 'transit/Bench_01', CA+'Bench_01', CA+'Bench_02', CA+'Bench_03', CA+'Stool_01'])
add('prop_booth', [MF+'Booth_Food01', MF+'Booth_Food02', MF+'OutdoorBathroom'])
add('prop_table', [MF+'Table_Dinner', MF+'Table_Dessert', L+'Table01', L+'Table02'])
add('prop_vase', [CR+'Vase_Large', CR+'Vase_Mid', CR+'Vase_Small', CR+'Vase_Broken', TC1+'Jar01_Art', TC1+'Jar02_Art', T+'Tower_Pot_Art'] +
    [CR+'FlowerPot_Small_0%d' % i for i in (1, 2, 3)] + [])
add('prop_bridge', [A+'Bridge01', A+'Dock01', T+'MemeFactory_BridgeSection_Art',
                    T+'LoveDeath_Bridge_Fragment_Art',
                    ])
add('prop_house', [T+'Spooky_Tower_Floating_Cabin_01_Art', T+'Spooky_Tower_Floating_Cabin_02_Art', T+'Spooky_Tower_Floating_Cabin_03_Art',
                   P+'Shelter_Art', TC2+'Shrine_Art', MF+'FairSecondaryEntrance'])
add('prop_stairs', [CR+'Stairs', CR+'Platform_Stairs_02', CR+'Platform_Stairs_01',
                    ])
add('prop_plank', [A+'WoodenPlank01', A+'WoodenPlank05'])
add('prop_misc', [MF+'Beer', MF+'Pretzel', MF+'Sausage', MF+'Balloon_Interactible_Red', MF+'Balloon_Interactible_Yellow',
                  MF+'Fair_Flags_Line', L+'Bell', L+'BellStructure', L+'Drum',
                  L+'Banner', L+'MainAltar', L+'Portal', L+'Cushion', 'christmas/Candle', 'christmas/CandyCane',
                  'christmas/Present01', 'christmas/Present02', 'christmas/Present03', 'christmas/PresentSackXmas01',
                  'christmas/SnowBall', 'christmas/Star', 'christmas/Fireplace', 'christmas/Wreath01',
                  A+'PaintEasel01', A+'PaintEasel02', A+'PaintEasel03', A+'StandPedestal01', A+'Shell01', A+'Star01',
                  T+'Colony_Rocket_Art',
                  CR+'SciFi_Drone',
                  ])
# ---- montanhas e ilhas
add('mount_', [A+'Mountain01', A+'Mountain02', A+'Mountain03', A+'Mountain04', A+'Mountain05'])
add('isle_', [P+'Floating_Island_01_Art', P+'Floating_Island_02_Art', P+'Floating_Island_3_Art', P+'Floating_Island_4_Art',
              'aero-system/Floating_Island_01_Art'])
# ---- fauna (frente = +x; rot a calibrar na pre-visualizacao)
FY = {}  # rotacoes de orientacao por nome (preenchido abaixo / via fauna_rot.json)
one('fauna_deer', P+'DeerArmature'); one('fauna_pig', P+'PigArmature'); one('fauna_owl', P+'Owl')
one('fauna_lion', P+'MountainLion'); one('fauna_butterfly', P+'Butterfly'); one('fauna_horse', 'xyz/057_Horsely_Art')
one('fauna_bird', 'xyz/005_Pentachick_Art'); one('fauna_tribird', 'xyz/026_Tribird_Art'); one('fauna_ghost', TC1+'GhostArmature')
for f in sorted(glob.glob(SRC + '/xyz/*.glb')):
    b = os.path.basename(f)[:-4].replace(' ', '')
    num, nm = b.split('_')[0], b.split('_')[1].lower()
    if num in ('032', '033', '036', '026', '057', '005'):
        continue
    one('fauna_' + nm, 'xyz/' + os.path.basename(f)[:-4])
one('boss_dragon', L+'Dragon'); one('robot', 'trash-polka/Robot')

ROT = {}
try:
    import json
    ROT = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'fauna_rot.json')))
except Exception:
    pass


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else SRC
    out = os.path.abspath(sys.argv[2] if len(sys.argv) > 2 else OUT)
    os.makedirs(out, exist_ok=True)
    only = set(sys.argv[3:])
    ok = 0
    for name, (path, o) in M.items():
        if only and name not in only:
            continue
        rot = ROT.get(name, o.get('rot'))
        if rot is None and name.startswith('fauna_'):
            rot = [('y', 90)]   # todos os modelos de fauna da fonte olham para +z; a frente do contrato e +x
        # remove saidas antigas deste nome
        for old in glob.glob(os.path.join(out, name + '.rmb')) + glob.glob(os.path.join(out, name + '_[0-9]*.*')):
            os.remove(old)
        try:
            r = c2.convert_model(os.path.join(src, path + '.glb'), out, name, 512, False, rot, SKIP)
            if r[3] >= 3 or (r[1] > 3000 and r[3] >= 2):  # muitas texturas: reduz para 256 px
                r = c2.convert_model(os.path.join(src, path + '.glb'), out, name, 256, False, rot, SKIP)
            nv, nt, nf, ntex, ext, names, _ = r
        except Exception as ex:
            print('FALHOU', name, path, repr(ex)); continue
        if nt > MAXTRIS:
            print('PULADO (tris=%d)' % nt, name)
            for old in glob.glob(os.path.join(out, name + '.rmb')) + glob.glob(os.path.join(out, name + '_[0-9]*.*')):
                os.remove(old)
            continue
        ok += 1
        print('%-22s tris=%5d tex=%d %s' % (name, nt, ntex, path))
    print('ok', ok)


if __name__ == '__main__':
    main()

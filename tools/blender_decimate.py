"""Roda dentro do Blender (blender -b -P tools/blender_decimate.py -- entrada.gltf saida.glb alvo_tris).
Reduz a malha preservando UVs (colapso de arestas) e exporta GLB com texturas JPEG."""
import bpy, sys
a = sys.argv[sys.argv.index('--') + 1:]
src, dst, target = a[0], a[1], int(a[2])
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=src)
objs = [o for o in bpy.context.scene.objects if o.type == 'MESH']
tot = sum(len(o.data.polygons) for o in objs)
print('tris antes', tot)
if tot > target:
    r = target / float(tot)
    for o in objs:
        bpy.context.view_layer.objects.active = o
        m = o.modifiers.new('d', 'DECIMATE')
        m.ratio = max(0.002, r)
        m.use_collapse_triangulate = True
        bpy.ops.object.modifier_apply(modifier=m.name)
print('tris depois', sum(len(o.data.polygons) for o in objs))
bpy.ops.export_scene.gltf(filepath=dst, export_format='GLB', export_image_format='JPEG', export_apply=True)

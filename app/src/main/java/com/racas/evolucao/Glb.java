package com.racas.evolucao;

import android.content.res.AssetManager;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Leitor mínimo de .glb: lê a geometria e troca a textura por cor de vértice (a cor do pixel no UV).
 * Funciona bem com modelos de paleta (estilo Kenney). Só entende translação nos nós.
 */
final class Glb {
    static final class Part {
        float[] v = new float[9 * 256]; // posição, normal, cor
        short[] idx = new short[3 * 256];
        int vc, ic;
        float tx, ty, tz;
    }

    static final class Model {
        final ArrayList<Part> parts = new ArrayList<>();
        float minY = 1e9f, maxY = -1e9f;
    }

    private Glb() {}

    static Model load(AssetManager am, String path, Bitmap tex) throws Exception {
        byte[] all;
        try (InputStream is = am.open(path)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            all = bo.toByteArray();
        }
        ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (bb.getInt(0) != 0x46546C67) throw new IOException("não é glb: " + path);
        int jl = bb.getInt(12);
        JSONObject j = new JSONObject(new String(all, 20, jl, "UTF-8"));
        int bin = 20 + jl + 8;
        Model m = new Model();
        JSONArray roots = j.getJSONArray("scenes").getJSONObject(j.optInt("scene", 0)).getJSONArray("nodes");
        for (int i = 0; i < roots.length(); i++) walk(j, bb, bin, tex, roots.getInt(i), 0f, 0f, 0f, m);
        if (m.parts.isEmpty()) throw new IOException("sem malha: " + path);
        return m;
    }

    private static void walk(JSONObject j, ByteBuffer bb, int bin, Bitmap tex, int ni,
                             float px, float py, float pz, Model m) throws Exception {
        JSONObject n = j.getJSONArray("nodes").getJSONObject(ni);
        JSONArray t = n.optJSONArray("translation");
        float x = px + (t != null ? (float) t.getDouble(0) : 0f);
        float y = py + (t != null ? (float) t.getDouble(1) : 0f);
        float z = pz + (t != null ? (float) t.getDouble(2) : 0f);
        if (n.has("mesh")) {
            Part p = new Part();
            p.tx = x;
            p.ty = y;
            p.tz = z;
            JSONArray prims = j.getJSONArray("meshes").getJSONObject(n.getInt("mesh")).getJSONArray("primitives");
            for (int k = 0; k < prims.length(); k++) addPrim(j, bb, bin, tex, prims.getJSONObject(k), p, m);
            m.parts.add(p);
        }
        JSONArray ch = n.optJSONArray("children");
        if (ch != null) {
            for (int i = 0; i < ch.length(); i++) walk(j, bb, bin, tex, ch.getInt(i), x, y, z, m);
        }
    }

    private static void addPrim(JSONObject j, ByteBuffer bb, int bin, Bitmap tex, JSONObject prim,
                                Part p, Model m) throws Exception {
        JSONObject at = prim.getJSONObject("attributes");
        float[] pos = floats(j, bb, bin, at.getInt("POSITION"), 3);
        float[] nrm = at.has("NORMAL") ? floats(j, bb, bin, at.getInt("NORMAL"), 3) : null;
        float[] uv = at.has("TEXCOORD_0") ? floats(j, bb, bin, at.getInt("TEXCOORD_0"), 2) : null;
        int count = pos.length / 3, base = p.vc;
        for (int i = 0; i < count; i++) {
            float r = 0.8f, g = 0.8f, b = 0.8f;
            if (uv != null && tex != null) {
                float u = uv[i * 2] - (float) Math.floor(uv[i * 2]), v = uv[i * 2 + 1] - (float) Math.floor(uv[i * 2 + 1]);
                int c = tex.getPixel(Math.min(tex.getWidth() - 1, (int) (u * tex.getWidth())),
                        Math.min(tex.getHeight() - 1, (int) (v * tex.getHeight())));
                r = ((c >> 16) & 255) / 255f;
                g = ((c >> 8) & 255) / 255f;
                b = (c & 255) / 255f;
            }
            if ((p.vc + 1) * 9 > p.v.length) p.v = Arrays.copyOf(p.v, p.v.length * 2);
            int o = p.vc++ * 9;
            p.v[o] = pos[i * 3]; p.v[o + 1] = pos[i * 3 + 1]; p.v[o + 2] = pos[i * 3 + 2];
            p.v[o + 3] = nrm != null ? nrm[i * 3] : 0f;
            p.v[o + 4] = nrm != null ? nrm[i * 3 + 1] : 1f;
            p.v[o + 5] = nrm != null ? nrm[i * 3 + 2] : 0f;
            p.v[o + 6] = r; p.v[o + 7] = g; p.v[o + 8] = b;
            float wy = pos[i * 3 + 1] + p.ty;
            if (wy < m.minY) m.minY = wy;
            if (wy > m.maxY) m.maxY = wy;
        }
        int[] ids = prim.has("indices") ? indices(j, bb, bin, prim.getInt("indices")) : null;
        int n = ids != null ? ids.length : count;
        for (int i = 0; i < n; i++) {
            if (p.ic >= p.idx.length) p.idx = Arrays.copyOf(p.idx, p.idx.length * 2);
            p.idx[p.ic++] = (short) (base + (ids != null ? ids[i] : i));
        }
    }

    private static int offsetOf(JSONObject j, JSONObject a, int[] strideOut, int defStride) throws Exception {
        JSONObject bv = j.getJSONArray("bufferViews").getJSONObject(a.getInt("bufferView"));
        strideOut[0] = bv.optInt("byteStride", defStride);
        return bv.optInt("byteOffset", 0) + a.optInt("byteOffset", 0);
    }

    private static float[] floats(JSONObject j, ByteBuffer bb, int bin, int acc, int comps) throws Exception {
        JSONObject a = j.getJSONArray("accessors").getJSONObject(acc);
        int[] st = new int[1];
        int off = bin + offsetOf(j, a, st, comps * 4);
        int count = a.getInt("count");
        float[] out = new float[count * comps];
        for (int i = 0; i < count; i++) {
            for (int c = 0; c < comps; c++) out[i * comps + c] = bb.getFloat(off + i * st[0] + c * 4);
        }
        return out;
    }

    private static int[] indices(JSONObject j, ByteBuffer bb, int bin, int acc) throws Exception {
        JSONObject a = j.getJSONArray("accessors").getJSONObject(acc);
        int ct = a.getInt("componentType");
        int size = ct == 5125 ? 4 : ct == 5123 ? 2 : 1;
        int[] st = new int[1];
        int off = bin + offsetOf(j, a, st, size);
        int count = a.getInt("count");
        int[] out = new int[count];
        for (int i = 0; i < count; i++) {
            int o = off + i * st[0];
            out[i] = ct == 5125 ? bb.getInt(o) : ct == 5123 ? (bb.getShort(o) & 0xFFFF) : (bb.get(o) & 0xFF);
        }
        return out;
    }
}

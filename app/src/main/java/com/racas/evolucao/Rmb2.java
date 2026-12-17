package com.racas.evolucao;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Modelo texturizado no formato RMB2 (gerado por {@code tools/convert2.py}).
 *
 * <p>Cada modelo tem 1 ou mais quadros de animação pré-calculados (personagens têm 13: parado, andar x6,
 * ataque x4, magia, pulo), uma malha comum (UV, cor, índices) dividida em grupos por textura e uma lista de
 * instâncias por quadro. O desenho usa instanciamento: 12 floats por instância (x,y,z,yaw, sx,sy,sz, r,g,b,
 * emissivo, alfa), igual ao programa principal do {@link Renderer3D}.
 *
 * <p>Todos os métodos GL devem ser chamados na thread do GLSurfaceView.
 */
final class Rmb2 {
    /** Faixa de índices que usa uma textura. */
    private static final class Group {
        int first, count, tex;
    }

    /** Nome do modelo (sem extensão). */
    final String name;
    /** Altura, largura e profundidade originais em metros (o mesh tem altura 1). */
    float h, w, d;
    /** Quantidade de quadros de animação. */
    int frames;
    /** Se as instâncias são refeitas a cada quadro de vídeo (personagens, fauna, chefes). */
    boolean dynamic;
    /** Se a cor verde da textura recebe a tinta de folhagem do mundo. */
    boolean leafy;
    /** Se o modelo balança com o vento. */
    boolean sway;

    private Group[] groups;
    private int[] vao;
    private int[] vbo;
    private int ibo, inst;
    private int[] tex;
    private float[][] il;
    private int[] cnt;
    private FloatBuffer tmp;

    private Rmb2(String name) {
        this.name = name;
    }

    /** Carrega {@code assets/rmb2/<name>.rmb} e as texturas; devolve null se faltar ou estiver inválido. */
    static Rmb2 load(AssetManager am, String name) {
        try {
            byte[] all = readAll(am, "rmb2/" + name + ".rmb");
            ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            if (bb.getInt(0) != 0x32424D52) return null; // "RMB2"
            int nv = bb.getInt(4), ni = bb.getInt(8), nf = bb.getInt(12), ng = bb.getInt(16);
            Rmb2 m = new Rmb2(name);
            m.h = bb.getFloat(20);
            m.w = bb.getFloat(24);
            m.d = bb.getFloat(28);
            m.frames = nf;
            int off = 32;
            m.groups = new Group[ng];
            int maxTex = -1;
            for (int g = 0; g < ng; g++) {
                Group gr = new Group();
                gr.first = bb.getInt(off);
                gr.count = bb.getInt(off + 4);
                gr.tex = bb.getInt(off + 8);
                off += 16;
                maxTex = Math.max(maxTex, gr.tex);
                m.groups[g] = gr;
            }
            int uvo = off, colo = uvo + nv * 8, po = colo + nv * 3;
            int frameBytes0 = nv * 12 + nv * 3, frameBytes = nv * 6 + nv * 3;
            int idxo = po + frameBytes0 + (nf - 1) * frameBytes;

            // índices (compartilhados por todos os quadros)
            ShortBuffer ib = ByteBuffer.allocateDirect(ni * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for (int i = 0; i < ni; i++) ib.put(bb.getShort(idxo + i * 2));
            ib.position(0);
            int[] b = new int[2];
            GLES30.glGenBuffers(2, b, 0);
            m.ibo = b[0];
            m.inst = b[1];
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, m.ibo);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, ni * 2, ib, GLES30.GL_STATIC_DRAW);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.inst);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 48, null, GLES30.GL_STREAM_DRAW);

            m.vao = new int[nf];
            m.vbo = new int[nf];
            GLES30.glGenVertexArrays(nf, m.vao, 0);
            GLES30.glGenBuffers(nf, m.vbo, 0);
            FloatBuffer vb = ByteBuffer.allocateDirect(nv * 44).order(ByteOrder.nativeOrder()).asFloatBuffer();
            int fo = po;
            for (int f = 0; f < nf; f++) {
                int posOff = fo, nrmOff = fo + (f == 0 ? nv * 12 : nv * 6);
                vb.clear();
                for (int i = 0; i < nv; i++) {
                    if (f == 0) {
                        vb.put(bb.getFloat(posOff + i * 12)).put(bb.getFloat(posOff + i * 12 + 4)).put(bb.getFloat(posOff + i * 12 + 8));
                    } else {
                        vb.put(bb.getShort(posOff + i * 6) / 12000f).put(bb.getShort(posOff + i * 6 + 2) / 12000f)
                                .put(bb.getShort(posOff + i * 6 + 4) / 12000f);
                    }
                    vb.put(bb.get(nrmOff + i * 3) / 127f).put(bb.get(nrmOff + i * 3 + 1) / 127f).put(bb.get(nrmOff + i * 3 + 2) / 127f);
                    vb.put((bb.get(colo + i * 3) & 255) / 255f).put((bb.get(colo + i * 3 + 1) & 255) / 255f)
                            .put((bb.get(colo + i * 3 + 2) & 255) / 255f);
                    vb.put(bb.getFloat(uvo + i * 8)).put(bb.getFloat(uvo + i * 8 + 4));
                }
                vb.flip();
                fo = nrmOff + nv * 3;
                GLES30.glBindVertexArray(m.vao[f]);
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.vbo[f]);
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, nv * 44, vb, GLES30.GL_STATIC_DRAW);
                for (int a = 0; a < 3; a++) {
                    GLES30.glEnableVertexAttribArray(a);
                    GLES30.glVertexAttribPointer(a, 3, GLES30.GL_FLOAT, false, 44, a * 12);
                }
                GLES30.glEnableVertexAttribArray(7);
                GLES30.glVertexAttribPointer(7, 2, GLES30.GL_FLOAT, false, 44, 36);
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, m.ibo);
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.inst);
                int[] sizes = {4, 3, 4, 1}, offs = {0, 16, 28, 44};
                for (int a = 0; a < 4; a++) {
                    GLES30.glEnableVertexAttribArray(3 + a);
                    GLES30.glVertexAttribPointer(3 + a, sizes[a], GLES30.GL_FLOAT, false, 48, offs[a]);
                    GLES30.glVertexAttribDivisor(3 + a, 1);
                }
            }
            GLES30.glBindVertexArray(0);

            m.tex = new int[maxTex + 1];
            for (int t = 0; t <= maxTex; t++) m.tex[t] = loadTexture(am, name, t);
            m.il = new float[nf][];
            m.cnt = new int[nf];
            for (int f = 0; f < nf; f++) m.il[f] = new float[12 * 16];
            boolean veg = name.startsWith("veg_") || name.startsWith("ph_tree") || name.startsWith("ph_plant");
            m.leafy = veg && !name.startsWith("veg_mushroom") && !name.startsWith("veg_log") && !name.startsWith("veg_root");
            m.sway = m.leafy;
            m.dynamic = name.startsWith("char_") || name.startsWith("fauna_") || name.startsWith("boss_")
                    || name.equals("robot") || name.startsWith("mount_");
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(AssetManager am, String path) throws Exception {
        try (InputStream is = am.open(path)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(Math.max(4096, is.available()));
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    /** Cria a textura GL de {@code <name>_<i>.jpg|png}; 0 se não existir. */
    private static int loadTexture(AssetManager am, String name, int i) {
        for (String ext : new String[]{"jpg", "png"}) {
            try (InputStream is = am.open("rmb2/" + name + "_" + i + "." + ext)) {
                Bitmap bm = BitmapFactory.decodeStream(is);
                if (bm == null) continue;
                int[] t = new int[1];
                GLES30.glGenTextures(1, t, 0);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0]);
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bm, 0);
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
                bm.recycle();
                return t[0];
            } catch (Exception e) {
                // tenta a próxima extensão
            }
        }
        return 0;
    }

    /** Descarta as instâncias de todos os quadros. */
    void clear() {
        Arrays.fill(cnt, 0);
    }

    /** Adiciona uma instância no quadro {@code f} (limitado ao intervalo válido). */
    void add(int f, float x, float y, float z, float yaw, float sx, float sy, float sz,
             float r, float g, float b, float e, float a) {
        if (f < 0 || f >= frames) f = 0;
        float[] arr = il[f];
        int n = cnt[f];
        if ((n + 1) * 12 > arr.length) {
            arr = Arrays.copyOf(arr, arr.length * 2);
            il[f] = arr;
        }
        int o = n * 12;
        arr[o] = x; arr[o + 1] = y; arr[o + 2] = z; arr[o + 3] = yaw;
        arr[o + 4] = sx; arr[o + 5] = sy; arr[o + 6] = sz;
        arr[o + 7] = r; arr[o + 8] = g; arr[o + 9] = b; arr[o + 10] = e; arr[o + 11] = a;
        cnt[f] = n + 1;
    }

    /** Desenha todas as instâncias; {@code white} é a textura 1x1 branca para grupos sem textura. */
    void draw(int white) {
        for (int f = 0; f < frames; f++) {
            int n = cnt[f];
            if (n == 0) continue;
            if (tmp == null || tmp.capacity() < n * 12) {
                tmp = ByteBuffer.allocateDirect(Math.max(n * 12, 1024) * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            }
            tmp.clear();
            tmp.put(il[f], 0, n * 12);
            tmp.flip();
            GLES30.glBindVertexArray(vao[f]);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, inst);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 48, tmp, GLES30.GL_STREAM_DRAW);
            for (Group g : groups) {
                int t = g.tex >= 0 && g.tex < tex.length && tex[g.tex] != 0 ? tex[g.tex] : white;
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t);
                GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, g.count, GLES30.GL_UNSIGNED_SHORT, g.first * 2, n);
            }
        }
        GLES30.glBindVertexArray(0);
    }
}

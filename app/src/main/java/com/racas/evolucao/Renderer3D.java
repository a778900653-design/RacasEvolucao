package com.racas.evolucao;

import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.racas.evolucao.game.Enemy;
import com.racas.evolucao.game.Fx;
import com.racas.evolucao.game.FloatText;
import com.racas.evolucao.game.GameState;
import com.racas.evolucao.game.Player;
import com.racas.evolucao.game.Projectile;
import com.racas.evolucao.game.Race;
import com.racas.evolucao.game.Terrain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.Calendar;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Mundo 3D aberto em OpenGL ES 3: terreno procedural, céu, água, props instanciados e personagens. */
public final class Renderer3D implements GLSurfaceView.Renderer {
    private static final int SPHERE = 0, CYL = 1, CONE = 2, DISC = 3, PINE = 4, TREE = 5, ROCK = 6,
            CACTUS = 7, SPIRE = 8, CRYSTAL = 9, NM = 10;
    private static final float K = Terrain.K;
    private static final int N = 128;
    private static final float TCELL = 2.5f;
    private static final float CELL = 9f;
    private static final int CR = 16;

    private static final String VS = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNrm;
            layout(location=2) in vec3 aCol;
            layout(location=3) in vec4 iPY;
            layout(location=4) in vec3 iSc;
            layout(location=5) in vec4 iCE;
            layout(location=6) in float iA;
            uniform mat4 uVP;
            out vec3 vN; out vec3 vC; out vec3 vW; out float vE; out float vA;
            void main(){
              float c=cos(iPY.w), s=sin(iPY.w);
              vec3 p=aPos*iSc; vec3 n=normalize(aNrm/iSc);
              p=vec3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);
              n=vec3(c*n.x+s*n.z,n.y,-s*n.x+c*n.z);
              vec3 w=p+iPY.xyz;
              gl_Position=uVP*vec4(w,1.0);
              vN=n; vC=aCol*iCE.rgb; vW=w; vE=iCE.a; vA=iA;
            }
            """;
    private static final String FS = """
            #version 300 es
            precision highp float;
            in vec3 vN; in vec3 vC; in vec3 vW; in float vE; in float vA;
            uniform vec3 uL, uLC, uAT, uAB, uFC, uEye;
            uniform float uFD;
            out vec4 o;
            void main(){
              vec3 n=normalize(vN);
              float d=max(dot(n,uL),0.0);
              vec3 amb=mix(uAB,uAT,n.y*0.5+0.5);
              vec3 lit=vC*(amb+uLC*d);
              lit=mix(lit,vC*1.6,vE);
              float dist=length(vW-uEye);
              float f=1.0-exp(-pow(dist*uFD,1.5));
              lit=mix(lit,uFC,clamp(f,0.0,1.0));
              o=vec4(lit,vA);
            }
            """;
    private static final String SKY_VS = """
            #version 300 es
            const vec2 P[4]=vec2[4](vec2(-1.,-1.),vec2(1.,-1.),vec2(-1.,1.),vec2(1.,1.));
            uniform vec3 uFwd,uRight,uUp; uniform vec2 uTan; out vec3 vDir;
            void main(){ vec2 p=P[gl_VertexID]; gl_Position=vec4(p,1.0,1.0);
              vDir=uFwd+uRight*(p.x*uTan.x)+uUp*(p.y*uTan.y); }
            """;
    private static final String SKY_FS = """
            #version 300 es
            precision highp float;
            in vec3 vDir; out vec4 o;
            uniform vec3 uSun,uZen,uHor,uSunCol; uniform float uCloud,uTime,uDay;
            float h(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
            float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
              return mix(mix(h(i),h(i+vec2(1.,0.)),f.x),mix(h(i+vec2(0.,1.)),h(i+vec2(1.,1.)),f.x),f.y);}
            void main(){
              vec3 d=normalize(vDir); float y=d.y;
              vec3 col=mix(uHor,uZen,pow(clamp(y,0.,1.),0.45));
              if(y<0.) col=uHor*0.9;
              float s=max(dot(d,uSun),0.);
              col+=uSunCol*(pow(s,600.)*3.0+pow(s,8.)*0.25);
              if(uDay<0.5&&y>0.){ vec2 sp=d.xz/(y+0.3)*60.; float st=step(0.985,h(floor(sp))); col+=vec3(st)*(1.-uDay*2.); }
              if(y>0.01){
                vec2 q=d.xz/(y+0.15)*2.2+vec2(uTime*0.01,0.);
                float c=n(q)*0.55+n(q*2.1)*0.3+n(q*4.3)*0.15;
                float cov=smoothstep(1.0-uCloud*0.95-0.05,1.0-uCloud*0.95+0.25,c);
                vec3 cc=mix(vec3(0.9),vec3(0.35,0.38,0.42),uCloud)*(0.15+0.85*uDay);
                col=mix(col,cc,cov*smoothstep(0.01,0.2,y)*0.85);
              }
              o=vec4(col,1.);
            }
            """;
    private static final String RAIN_VS = """
            #version 300 es
            uniform mat4 uVP; uniform vec3 uEye; uniform float uTime;
            float hh(float n){return fract(sin(n*12.9898)*43758.5453);}
            void main(){
              float fi=float(gl_VertexID>>1);
              float sp=18.+hh(fi+3.3)*6.;
              float ph=fract(hh(fi+1.7)+uTime*sp/30.);
              vec3 b=uEye+vec3((hh(fi)-0.5)*40.,15.-ph*30.,(hh(fi+7.1)-0.5)*40.);
              b+=vec3(0.4,1.2,0.2)*float(gl_VertexID&1);
              gl_Position=uVP*vec4(b,1.);
            }
            """;
    private static final String RAIN_FS = """
            #version 300 es
            precision mediump float; uniform float uA; out vec4 o;
            void main(){ o=vec4(0.75,0.82,0.95,uA); }
            """;

    // ------------------------------------------------------------------ estruturas

    private static final class Mesh {
        int vao, vbo, ibo, inst, count;
    }

    private static final class Lst {
        float[] a = new float[12 * 128];
        int n;

        void add(float x, float y, float z, float yaw, float sx, float sy, float sz,
                 float r, float g, float b, float e, float al) {
            if ((n + 1) * 12 > a.length) a = Arrays.copyOf(a, a.length * 2);
            int o = n++ * 12;
            a[o] = x; a[o + 1] = y; a[o + 2] = z; a[o + 3] = yaw;
            a[o + 4] = sx; a[o + 5] = sy; a[o + 6] = sz;
            a[o + 7] = r; a[o + 8] = g; a[o + 9] = b; a[o + 10] = e; a[o + 11] = al;
        }
    }

    /** Construtor de malhas por revolução (cada ponto do perfil tem sua normal). */
    private static final class MB {
        float[] v = new float[9 * 2048];
        short[] idx = new short[6 * 2048];
        int vc, ic;

        void vert(float x, float y, float z, float nx, float ny, float nz, float r, float g, float b) {
            if ((vc + 1) * 9 > v.length) v = Arrays.copyOf(v, v.length * 2);
            int o = vc++ * 9;
            v[o] = x; v[o + 1] = y; v[o + 2] = z; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz;
            v[o + 6] = r; v[o + 7] = g; v[o + 8] = b;
        }

        void tri(int a, int b, int c) {
            if (ic + 3 > idx.length) idx = Arrays.copyOf(idx, idx.length * 2);
            idx[ic++] = (short) a; idx[ic++] = (short) b; idx[ic++] = (short) c;
        }

        void lathe(float[] pr, float[] py, float[] nr, float[] ny, int segs,
                   float cr, float cg, float cb, float ox, float oy, float oz) {
            int base = vc, P = pr.length;
            for (int i = 0; i < P; i++) {
                for (int s = 0; s <= segs; s++) {
                    double th = Math.PI * 2.0 * s / segs;
                    float c = (float) Math.cos(th), sn = (float) Math.sin(th);
                    vert(ox + pr[i] * c, oy + py[i], oz + pr[i] * sn, nr[i] * c, ny[i], nr[i] * sn, cr, cg, cb);
                }
            }
            for (int i = 0; i < P - 1; i++) {
                for (int s = 0; s < segs; s++) {
                    int a = base + i * (segs + 1) + s, c = a + segs + 1;
                    tri(a, c, a + 1);
                    tri(a + 1, c, c + 1);
                }
            }
        }

        void ball(float R, float cy, float cr, float cg, float cb, float ox, float oz, int segs, int stacks) {
            float[] pr = new float[stacks + 1], py = new float[stacks + 1];
            float[] nr = new float[stacks + 1], ny = new float[stacks + 1];
            for (int i = 0; i <= stacks; i++) {
                double a = -Math.PI / 2 + Math.PI * i / stacks;
                nr[i] = (float) Math.cos(a); ny[i] = (float) Math.sin(a);
                pr[i] = R * nr[i]; py[i] = R * ny[i];
            }
            lathe(pr, py, nr, ny, segs, cr, cg, cb, ox, cy, oz);
        }

        void cyl(float R, float H, float y0, float cr, float cg, float cb, float ox, float oz, int segs) {
            lathe(new float[]{0, R, R, R, R, 0}, new float[]{0, 0, 0, H, H, H},
                    new float[]{0, 0, 1, 1, 0, 0}, new float[]{-1, -1, 0, 0, 1, 1},
                    segs, cr, cg, cb, ox, y0, oz);
        }

        void cone(float R, float H, float y0, float cr, float cg, float cb, float ox, float oz, int segs) {
            float l = (float) Math.sqrt(R * R + H * H), nr = H / l, ny = R / l;
            lathe(new float[]{R, 0}, new float[]{0, H}, new float[]{nr, nr}, new float[]{ny, ny},
                    segs, cr, cg, cb, ox, y0, oz);
        }
    }

    // ------------------------------------------------------------------ estado

    private final GameView hud;
    private final GameState gs;
    private int w = 1, h = 1;
    private long last;
    private float time;
    private int progMain, progSky, progRain, emptyVao;
    private final Mesh[] mesh = new Mesh[NM];
    private Mesh terrain;
    private final float[] tv = new float[9 * (N + 1) * (N + 1)];
    private final float[] hh = new float[(N + 1) * (N + 1)];
    private final Lst[] op = new Lst[NM], tr = new Lst[NM];
    private FloatBuffer tmp;
    private int terrOx = Integer.MIN_VALUE, terrOz, propCx = Integer.MIN_VALUE, propCz;
    private final float[] view = new float[16], proj = new float[16], vp = new float[16];
    private final float[] eye = new float[3], fwd = new float[3], rgt = new float[3], upv = new float[3];
    private final float[] tmpv = new float[4], tmpo = new float[4], col3 = new float[3];
    private float lpx, lpz, animT;
    private boolean moving;

    private final float[] sunL = new float[3], sunCol = new float[3], ambTop = new float[3], ambBot = new float[3],
            fogCol = new float[3], zen = new float[3], hor = new float[3], skySun = new float[3], skySunCol = new float[3];
    private float fogDen, dayF;

    // base de um personagem em montagem
    private float bx, by, bz, byaw, bs;

    public Renderer3D(GameView hud) {
        this.hud = hud;
        this.gs = hud.gs;
        for (int i = 0; i < NM; i++) {
            op[i] = new Lst();
            tr[i] = new Lst();
        }
    }

    // ------------------------------------------------------------------ GL: criação

    private static int compile(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("shader: " + GLES30.glGetShaderInfoLog(s));
        return s;
    }

    private static int program(String vs, String fs) {
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs));
        GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs));
        GLES30.glLinkProgram(p);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("link: " + GLES30.glGetProgramInfoLog(p));
        return p;
    }

    private static FloatBuffer fbuf(float[] a, int n) {
        FloatBuffer f = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        f.put(a, 0, n).position(0);
        return f;
    }

    private static ShortBuffer sbuf(short[] a, int n) {
        ShortBuffer f = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        f.put(a, 0, n).position(0);
        return f;
    }

    private Mesh makeMesh(float[] v, int vn, short[] idx, int in, boolean dynamic) {
        Mesh m = new Mesh();
        int[] b = new int[4];
        GLES30.glGenVertexArrays(1, b, 0);
        m.vao = b[0];
        GLES30.glGenBuffers(3, b, 1);
        m.vbo = b[1]; m.ibo = b[2]; m.inst = b[3];
        m.count = in;
        GLES30.glBindVertexArray(m.vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vn * 4, fbuf(v, vn),
                dynamic ? GLES30.GL_DYNAMIC_DRAW : GLES30.GL_STATIC_DRAW);
        for (int a = 0; a < 3; a++) {
            GLES30.glEnableVertexAttribArray(a);
            GLES30.glVertexAttribPointer(a, 3, GLES30.GL_FLOAT, false, 36, a * 12);
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, m.ibo);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, in * 2, sbuf(idx, in), GLES30.GL_STATIC_DRAW);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.inst);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 48, null, GLES30.GL_STREAM_DRAW);
        int[] sizes = {4, 3, 4, 1}, offs = {0, 16, 28, 44};
        for (int a = 0; a < 4; a++) {
            GLES30.glEnableVertexAttribArray(3 + a);
            GLES30.glVertexAttribPointer(3 + a, sizes[a], GLES30.GL_FLOAT, false, 48, offs[a]);
            GLES30.glVertexAttribDivisor(3 + a, 1);
        }
        GLES30.glBindVertexArray(0);
        return m;
    }

    private Mesh fromMB(MB b) {
        return makeMesh(b.v, b.vc * 9, b.idx, b.ic, false);
    }

    @Override
    public void onSurfaceCreated(GL10 g, EGLConfig c) {
        progMain = program(VS, FS);
        progSky = program(SKY_VS, SKY_FS);
        progRain = program(RAIN_VS, RAIN_FS);
        int[] b = new int[1];
        GLES30.glGenVertexArrays(1, b, 0);
        emptyVao = b[0];

        MB m = new MB();
        m.ball(1f, 0f, 1, 1, 1, 0, 0, 14, 8);
        mesh[SPHERE] = fromMB(m);
        m = new MB();
        m.cyl(1f, 1f, 0f, 1, 1, 1, 0, 0, 12);
        mesh[CYL] = fromMB(m);
        m = new MB();
        m.cone(1f, 1f, 0f, 1, 1, 1, 0, 0, 12);
        mesh[CONE] = fromMB(m);
        m = new MB();
        m.vert(-1, 0, -1, 0, 1, 0, 1, 1, 1);
        m.vert(1, 0, -1, 0, 1, 0, 1, 1, 1);
        m.vert(1, 0, 1, 0, 1, 0, 1, 1, 1);
        m.vert(-1, 0, 1, 0, 1, 0, 1, 1, 1);
        m.tri(0, 1, 2);
        m.tri(0, 2, 3);
        mesh[DISC] = fromMB(m);

        m = new MB(); // pinheiro
        m.cyl(0.25f, 2.2f, 0f, 0.35f, 0.22f, 0.12f, 0, 0, 8);
        m.cone(2.0f, 3.0f, 1.2f, 0.10f, 0.30f, 0.14f, 0, 0, 10);
        m.cone(1.5f, 2.6f, 2.6f, 0.12f, 0.34f, 0.16f, 0, 0, 10);
        m.cone(1.0f, 2.2f, 4.0f, 0.14f, 0.38f, 0.18f, 0, 0, 10);
        mesh[PINE] = fromMB(m);
        m = new MB(); // árvore de copa redonda
        m.cyl(0.3f, 2.6f, 0f, 0.38f, 0.25f, 0.14f, 0, 0, 8);
        m.ball(2.2f, 3.7f, 0.28f, 0.55f, 0.20f, 0, 0, 10, 6);
        m.ball(1.5f, 4.6f, 0.34f, 0.62f, 0.22f, 0.8f, 0.4f, 8, 5);
        mesh[TREE] = fromMB(m);
        m = new MB(); // rocha
        m.ball(1f, 0.45f, 0.52f, 0.50f, 0.48f, 0, 0, 6, 4);
        mesh[ROCK] = fromMB(m);
        m = new MB(); // cacto
        m.cyl(0.4f, 3.2f, 0f, 0.20f, 0.45f, 0.20f, 0, 0, 8);
        m.cyl(0.22f, 1.3f, 1.4f, 0.22f, 0.48f, 0.22f, 0.75f, 0, 8);
        m.cyl(0.22f, 1.0f, 1.8f, 0.22f, 0.48f, 0.22f, -0.7f, 0, 8);
        mesh[CACTUS] = fromMB(m);
        m = new MB(); // espeto de rocha vulcânica
        m.cone(1.3f, 6.5f, 0f, 0.20f, 0.12f, 0.10f, 0, 0, 7);
        m.cone(0.7f, 3.5f, 0f, 0.55f, 0.18f, 0.06f, 0.9f, 0.3f, 6);
        mesh[SPIRE] = fromMB(m);
        m = new MB(); // cristal do abismo
        m.cone(0.6f, 3.6f, 0f, 0.60f, 0.35f, 0.95f, 0, 0, 5);
        m.cone(0.4f, 2.4f, 0f, 0.45f, 0.25f, 0.85f, 0.7f, 0.2f, 5);
        mesh[CRYSTAL] = fromMB(m);

        // terreno: índices estáticos, vértices dinâmicos
        short[] idx = new short[N * N * 6];
        int k = 0;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int a = j * (N + 1) + i, bb = a + 1, cc = a + N + 1, d = cc + 1;
                idx[k++] = (short) a; idx[k++] = (short) cc; idx[k++] = (short) bb;
                idx[k++] = (short) bb; idx[k++] = (short) cc; idx[k++] = (short) d;
            }
        }
        terrain = makeMesh(tv, tv.length, idx, idx.length, true);
        float[] ident = {0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 1};
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrain.inst);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 48, fbuf(ident, 12), GLES30.GL_STATIC_DRAW);

        terrOx = Integer.MIN_VALUE;
        propCx = Integer.MIN_VALUE;
        last = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 g, int width, int height) {
        w = Math.max(1, width);
        h = Math.max(1, height);
        GLES30.glViewport(0, 0, w, h);
    }

    // ------------------------------------------------------------------ cena

    private void buildTerrain(int ox, int oz) {
        int S = N + 1;
        for (int j = 0; j < S; j++) {
            for (int i = 0; i < S; i++) hh[j * S + i] = Terrain.height((ox + i) * TCELL, (oz + j) * TCELL);
        }
        for (int j = 0; j < S; j++) {
            for (int i = 0; i < S; i++) {
                float hl = hh[j * S + Math.max(0, i - 1)], hr = hh[j * S + Math.min(N, i + 1)];
                float hu = hh[Math.max(0, j - 1) * S + i], hd = hh[Math.min(N, j + 1) * S + i];
                float nx = hl - hr, ny = 2f * TCELL, nz = hu - hd;
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                nx /= l; ny /= l; nz /= l;
                float x = (ox + i) * TCELL, z = (oz + j) * TCELL, y = hh[j * S + i];
                Terrain.color(x, z, y, ny, col3);
                int o = (j * S + i) * 9;
                tv[o] = x; tv[o + 1] = y; tv[o + 2] = z;
                tv[o + 3] = nx; tv[o + 4] = ny; tv[o + 5] = nz;
                tv[o + 6] = col3[0]; tv[o + 7] = col3[1]; tv[o + 8] = col3[2];
            }
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrain.vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, tv.length * 4, fbuf(tv, tv.length));
    }

    private void rebuildProps(float px, float pz) {
        for (int t = PINE; t < NM; t++) op[t].n = 0;
        int cx = (int) Math.floor(px / CELL), cz = (int) Math.floor(pz / CELL);
        propCx = cx;
        propCz = cz;
        for (int dx = -CR; dx <= CR; dx++) {
            for (int dz = -CR; dz <= CR; dz++) {
                int ci = cx + dx, cj = cz + dz;
                float wx = (ci + Terrain.rand(ci, cj, 1)) * CELL, wz = (cj + Terrain.rand(ci, cj, 2)) * CELL;
                if (wx * wx + wz * wz < 1600f) continue;
                float y = Terrain.height(wx, wz);
                if (y < 0.4f) continue;
                float r = Terrain.rand(ci, cj, 3), sc = 0.8f + Terrain.rand(ci, cj, 4) * 0.9f;
                float yaw = Terrain.rand(ci, cj, 5) * 6.2832f, tint = 0.85f + Terrain.rand(ci, cj, 6) * 0.3f;
                switch (Terrain.zoneAt(wx, wz)) {
                    case 0:
                        if (r < 0.10f) op[TREE].add(wx, y, wz, yaw, sc, sc, sc, tint, tint, tint, 0f, 1f);
                        else if (r < 0.14f) rock(wx, y, wz, yaw, sc, 1f, 1f, 1f);
                        break;
                    case 1:
                        if (r < 0.55f) op[PINE].add(wx, y, wz, yaw, sc, sc * 1.2f, sc, tint, tint, tint, 0f, 1f);
                        else if (r < 0.62f) rock(wx, y, wz, yaw, sc, 0.9f, 1f, 0.9f);
                        break;
                    case 2:
                        if (r < 0.10f) op[CACTUS].add(wx, y, wz, yaw, sc, sc, sc, tint, tint, tint, 0f, 1f);
                        else if (r < 0.18f) rock(wx, y, wz, yaw, sc, 1.5f, 1.2f, 0.8f);
                        break;
                    case 3:
                        if (r < 0.22f) rock(wx, y, wz, yaw, sc * 1.2f, 0.45f, 0.38f, 0.36f);
                        else if (r < 0.30f) op[SPIRE].add(wx, y, wz, yaw, sc, sc, sc, 1f, 1f, 1f, 0.35f, 1f);
                        break;
                    default:
                        if (r < 0.14f) op[CRYSTAL].add(wx, y, wz, yaw, sc, sc * 1.3f, sc, 1f, 1f, 1f, 0.7f, 1f);
                        else if (r < 0.22f) rock(wx, y, wz, yaw, sc, 0.5f, 0.45f, 0.6f);
                        break;
                }
            }
        }
    }

    private void rock(float x, float y, float z, float yaw, float s, float r, float g, float b) {
        op[ROCK].add(x, y, z, yaw, s * 1.3f, s * 0.9f, s * 1.1f, r, g, b, 0f, 1f);
    }

    private static float cl(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static void mix(float[] o, float[] a, float[] b, float t) {
        for (int i = 0; i < 3; i++) o[i] = a[i] + (b[i] - a[i]) * t;
    }

    private void atmosphere(float px, float pz) {
        Calendar cal = Calendar.getInstance();
        float hour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f;
        float t = ((hour + 18f) % 24f) / 12f;
        float elev = t <= 1f ? (float) Math.sin(t * Math.PI) : -(float) Math.sin((t - 1f) * Math.PI);
        float el = (float) Math.asin(elev * 0.95f), az = (float) (Math.PI * t);
        float[] sd = {(float) (Math.cos(az) * Math.cos(el)), (float) Math.sin(el), (float) (Math.sin(az) * Math.cos(el))};
        dayF = Terrain.sstep(-0.12f, 0.22f, elev);
        float tw = cl(1f - Math.abs(elev) / 0.35f);
        float over = cl(Weather.cloud * 0.8f + Weather.rain * 0.6f);
        float zt = Terrain.zoneT(px, pz);

        float[] zDay = {0.22f, 0.42f, 0.80f}, zNight = {0.01f, 0.015f, 0.05f};
        float[] hDay = {0.68f, 0.80f, 0.93f}, hNight = {0.03f, 0.04f, 0.09f}, warm = {1.0f, 0.55f, 0.30f};
        mix(zen, zNight, zDay, dayF);
        mix(hor, hNight, hDay, dayF);
        float[] tmp3 = new float[3];
        mix(tmp3, hor, warm, tw * 0.6f * (1f - over));
        System.arraycopy(tmp3, 0, hor, 0, 3);
        float gl = 0.15f + 0.85f * dayF;
        float[] gray = {0.62f * gl, 0.66f * gl, 0.72f * gl};
        float[] grayZ = {gray[0] * 0.8f, gray[1] * 0.8f, gray[2] * 0.8f};
        mix(tmp3, zen, grayZ, over);
        System.arraycopy(tmp3, 0, zen, 0, 3);
        mix(tmp3, hor, gray, over);
        System.arraycopy(tmp3, 0, hor, 0, 3);
        float[] tint = new float[3];
        for (int i = 0; i < 3; i++) tint[i] = Terrain.lerpZone(new float[]{Terrain.TINT[0][i], Terrain.TINT[1][i],
                Terrain.TINT[2][i], Terrain.TINT[3][i], Terrain.TINT[4][i]}, zt) * (0.2f + 0.8f * dayF);
        mix(tmp3, hor, tint, 0.35f);
        System.arraycopy(tmp3, 0, hor, 0, 3);
        mix(tmp3, zen, tint, 0.25f);
        System.arraycopy(tmp3, 0, zen, 0, 3);
        System.arraycopy(hor, 0, fogCol, 0, 3);

        boolean sun = elev >= -0.05f;
        for (int i = 0; i < 3; i++) sunL[i] = sun ? sd[i] : -sd[i];
        System.arraycopy(sunL, 0, skySun, 0, 3);
        if (sun) {
            float wmix = cl(elev * 3f);
            float k = dayF * (1f - 0.75f * over) * 0.95f;
            sunCol[0] = (warm[0] + (1.0f - warm[0]) * wmix) * k;
            sunCol[1] = (warm[1] + (0.96f - warm[1]) * wmix) * k;
            sunCol[2] = (warm[2] + (0.88f - warm[2]) * wmix) * k;
            skySunCol[0] = 1.0f * dayF; skySunCol[1] = 0.9f * dayF; skySunCol[2] = 0.7f * dayF;
        } else {
            sunCol[0] = 0.10f; sunCol[1] = 0.13f; sunCol[2] = 0.22f;
            skySunCol[0] = 0.7f; skySunCol[1] = 0.75f; skySunCol[2] = 0.9f;
        }
        float[] atN = {0.04f, 0.05f, 0.11f}, atD = {0.38f, 0.46f, 0.60f};
        mix(ambTop, atN, atD, dayF);
        for (int i = 0; i < 3; i++) ambTop[i] *= 1f - 0.35f * over;
        float[] abN = {0.02f, 0.02f, 0.03f}, abD = {0.20f, 0.17f, 0.12f};
        mix(ambBot, abN, abD, dayF);
        fogDen = 0.01f * (1f + 1.2f * Weather.fog + 0.6f * Weather.rain + 0.15f * over);
    }

    private boolean project(float x, float y, float z, float[] out) {
        tmpv[0] = x; tmpv[1] = y; tmpv[2] = z; tmpv[3] = 1f;
        Matrix.multiplyMV(tmpo, 0, vp, 0, tmpv, 0);
        if (tmpo[3] <= 0.1f) return false;
        out[0] = (tmpo[0] / tmpo[3] * 0.5f + 0.5f) * w;
        out[1] = (1f - (tmpo[1] / tmpo[3] * 0.5f + 0.5f)) * h;
        return true;
    }

    private void part(int m, float ox, float oy, float oz, float sx, float sy, float sz,
                      float r, float g, float b, float e, float a) {
        float c = (float) Math.cos(byaw), s = (float) Math.sin(byaw);
        float wx = bx + (c * ox + s * oz) * bs, wz = bz + (-s * ox + c * oz) * bs, wy = by + oy * bs;
        (a < 0.99f ? tr : op)[m].add(wx, wy, wz, byaw, sx * bs, sy * bs, sz * bs, r, g, b, e, a);
    }

    private static float rc(int argb, int shift) {
        return ((argb >> shift) & 255) / 255f;
    }

    private void buildScene(float dt) {
        Player p = gs.p;
        hud.labels.clear();
        for (int i = 0; i < 4; i++) {
            op[i].n = 0;
            tr[i].n = 0;
        }
        boolean has = p.hasRace();
        float px = has ? p.x * K : 0f, pz = has ? p.y * K : 0f;
        float py = Terrain.height(px, pz);
        float yaw = has ? hud.camYaw : time * 0.08f - 1.57f;

        float sp = (float) Math.hypot(px - lpx, pz - lpz) / Math.max(dt, 0.001f);
        moving = sp > 0.5f && sp < 60f;
        if (moving) animT += dt * 9f;
        lpx = px;
        lpz = pz;

        float fx = (float) Math.cos(yaw), fz = (float) Math.sin(yaw);
        float tx = px, ty = py + 1.6f, tz = pz;
        eye[0] = tx - fx * 9f;
        eye[2] = tz - fz * 9f;
        eye[1] = Math.max(ty + 4.5f, Terrain.height(eye[0], eye[2]) + 1.5f);
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], tx, ty, tz, 0f, 1f, 0f);
        Matrix.perspectiveM(proj, 0, 60f, (float) w / h, 0.5f, 700f);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        float dx = tx - eye[0], dy = ty - eye[1], dz = tz - eye[2], dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        fwd[0] = dx / dl; fwd[1] = dy / dl; fwd[2] = dz / dl;
        float rl = (float) Math.sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]);
        rgt[0] = -fwd[2] / rl; rgt[1] = 0f; rgt[2] = fwd[0] / rl;
        upv[0] = rgt[1] * fwd[2] - rgt[2] * fwd[1];
        upv[1] = rgt[2] * fwd[0] - rgt[0] * fwd[2];
        upv[2] = rgt[0] * fwd[1] - rgt[1] * fwd[0];

        atmosphere(px, pz);

        int ox = (int) Math.floor(px / (TCELL * 4f)) * 4 - N / 2, oz = (int) Math.floor(pz / (TCELL * 4f)) * 4 - N / 2;
        if (ox != terrOx || oz != terrOz) {
            terrOx = ox;
            terrOz = oz;
            buildTerrain(ox, oz);
        }
        if ((int) Math.floor(px / CELL) != propCx || (int) Math.floor(pz / CELL) != propCz) rebuildProps(px, pz);
        if (!has) return;

        drawPlayer(p, px, py, pz);
        float[] sc = new float[2];
        for (Enemy e : gs.enemies) {
            if (e.dead) continue;
            float ex = e.x * K, ez = e.y * K, ey = Terrain.height(ex, ez);
            drawEnemy(e, ex, ey, ez, p);
            if (project(ex, ey + e.radius * K * 2.8f + 0.9f, ez, sc)) {
                hud.labels.add(new GameView.Label(sc[0], sc[1], Math.max(0f, e.hp / e.maxHp), null, e.boss ? 0xFFFF3030 : 0xFFE04040));
                if (e.boss) hud.labels.add(new GameView.Label(sc[0], sc[1] - 6f, 0f, e.name, 0xFFFFFFFF));
            }
        }
        for (Projectile s : gs.shots) {
            float sx = s.x * K, sz = s.y * K;
            tr[SPHERE].add(sx, Terrain.height(sx, sz) + 1.2f, sz, 0f, 0.35f, 0.35f, 0.35f,
                    rc(s.color, 16), rc(s.color, 8), rc(s.color, 0), 1f, 0.9f);
        }
        for (Fx f : gs.fx) {
            float fxm = f.x * K, fzm = f.y * K;
            float a = Math.max(0f, f.life / f.maxLife) * 0.55f;
            float rr = Math.max(0.1f, f.radius * K);
            tr[DISC].add(fxm, Terrain.height(fxm, fzm) + 0.25f, fzm, 0f, rr, 1f, rr,
                    rc(f.color, 16), rc(f.color, 8), rc(f.color, 0), 1f, a);
        }
        for (FloatText t : gs.texts) {
            float age = 0.9f - t.life;
            float tx2 = t.x * K, tz2 = (t.y + 40f * age) * K;
            if (project(tx2, Terrain.height(tx2, tz2) + 2.4f + age * 2f, tz2, sc)) {
                hud.labels.add(new GameView.Label(sc[0], sc[1], 0f, t.text, t.color));
            }
        }
    }

    private void drawPlayer(Player p, float px, float py, float pz) {
        bx = px; by = py; bz = pz; bs = 1f;
        byaw = (float) Math.atan2(-p.faceY, p.faceX);
        float cr = rc(p.race.color, 16), cg = rc(p.race.color, 8), cb = rc(p.race.color, 0);
        float sw = moving ? (float) Math.sin(animT) * 0.25f : 0f;
        part(DISC, 0, 0.06f, 0, 0.8f, 1f, 0.8f, 0f, 0f, 0f, 0f, 0.35f);
        part(CYL, sw, 0f, 0.2f, 0.15f, 0.85f, 0.15f, 0.15f, 0.15f, 0.22f, 0f, 1f);
        part(CYL, -sw, 0f, -0.2f, 0.15f, 0.85f, 0.15f, 0.15f, 0.15f, 0.22f, 0f, 1f);
        part(CYL, 0, 0.8f, 0, 0.40f, 0.95f, 0.30f, cr, cg, cb, 0f, 1f);
        part(CYL, -sw, 0.85f, 0.5f, 0.10f, 0.75f, 0.10f, cr * 0.8f, cg * 0.8f, cb * 0.8f, 0f, 1f);
        part(CYL, sw, 0.85f, -0.5f, 0.10f, 0.75f, 0.10f, cr * 0.8f, cg * 0.8f, cb * 0.8f, 0f, 1f);
        part(SPHERE, 0, 1.95f, 0, 0.30f, 0.30f, 0.30f, 0.95f, 0.78f, 0.62f, 0f, 1f);
        part(SPHERE, 0.26f, 2.0f, 0.11f, 0.05f, 0.05f, 0.05f, 0.05f, 0.05f, 0.05f, 0f, 1f);
        part(SPHERE, 0.26f, 2.0f, -0.11f, 0.05f, 0.05f, 0.05f, 0.05f, 0.05f, 0.05f, 0f, 1f);
        switch (p.race.id) {
            case Race.AVAREZA:
                part(CONE, 0, 2.2f, 0, 0.24f, 0.32f, 0.24f, 1f, 0.8f, 0.2f, 0.6f, 1f);
                break;
            case Race.DIAMANTE:
                part(CONE, 0, 1.55f, 0.52f, 0.14f, 0.40f, 0.14f, 0.4f, 0.9f, 1f, 0.7f, 1f);
                part(CONE, 0, 1.55f, -0.52f, 0.14f, 0.40f, 0.14f, 0.4f, 0.9f, 1f, 0.7f, 1f);
                break;
            case Race.TRITAO:
                part(CONE, -0.35f, 0.9f, 0, 0.12f, 0.8f, 0.12f, 0.2f, 0.6f, 1f, 0.4f, 1f);
                break;
            case Race.ANJO:
                part(SPHERE, -0.3f, 1.5f, 0.6f, 0.08f, 0.7f, 0.4f, 1f, 1f, 1f, 0.4f, 1f);
                part(SPHERE, -0.3f, 1.5f, -0.6f, 0.08f, 0.7f, 0.4f, 1f, 1f, 1f, 0.4f, 1f);
                part(SPHERE, 0, 2.5f, 0, 0.3f, 0.04f, 0.3f, 1f, 0.95f, 0.5f, 1f, 1f);
                break;
            case Race.CYBORGUE:
                part(SPHERE, 0.27f, 2.0f, 0, 0.06f, 0.06f, 0.2f, 1f, 0.1f, 0.1f, 1f, 1f);
                break;
            case Race.DEMONIO:
                part(CONE, 0, 2.2f, 0.16f, 0.07f, 0.32f, 0.07f, 0.8f, 0.1f, 0.1f, 0.5f, 1f);
                part(CONE, 0, 2.2f, -0.16f, 0.07f, 0.32f, 0.07f, 0.8f, 0.1f, 0.1f, 0.5f, 1f);
                part(CONE, -0.4f, 0.5f, 0, 0.08f, 0.7f, 0.08f, 0.7f, 0.1f, 0.1f, 0.3f, 1f);
                break;
            default:
                break;
        }
        if (p.awakened()) {
            float a = 0.18f + 0.06f * (float) Math.sin(time * 8f);
            part(SPHERE, 0, 1.1f, 0, 1.3f, 1.7f, 1.3f, cr, cg, cb, 1f, a);
        }
        if (p.shieldTime > 0f) part(SPHERE, 0, 1.1f, 0, 1.1f, 1.5f, 1.1f, 0.4f, 0.8f, 1f, 1f, 0.2f);
    }

    private void drawEnemy(Enemy e, float ex, float ey, float ez, Player p) {
        bx = ex; by = ey; bz = ez; bs = e.radius / 16f;
        byaw = (float) Math.atan2(-(p.y - e.y), p.x - e.x);
        float sw = (float) Math.sin(time * 7f + e.x * 0.01f) * 0.25f;
        float bob = 0.05f * (float) Math.sin(time * 6f + e.y * 0.01f);
        part(DISC, 0, 0.06f, 0, 0.9f, 1f, 0.9f, 0f, 0f, 0f, 0f, 0.35f);
        switch (e.zone) {
            case 0: // slime
                part(SPHERE, 0, 0.5f + bob, 0, 0.75f, 0.5f - bob, 0.75f, 0.45f, 0.88f, 0.38f, 0.1f, 1f);
                part(SPHERE, 0.55f, 0.65f, 0.2f, 0.12f, 0.12f, 0.12f, 0.05f, 0.05f, 0.05f, 0f, 1f);
                part(SPHERE, 0.55f, 0.65f, -0.2f, 0.12f, 0.12f, 0.12f, 0.05f, 0.05f, 0.05f, 0f, 1f);
                break;
            case 1: // lobo
                part(SPHERE, 0, 0.8f, 0, 0.8f, 0.4f, 0.38f, 0.55f, 0.55f, 0.58f, 0f, 1f);
                part(SPHERE, 0.85f, 1.0f, 0, 0.3f, 0.28f, 0.28f, 0.55f, 0.55f, 0.58f, 0f, 1f);
                part(CONE, 0.85f, 1.2f, 0.15f, 0.08f, 0.25f, 0.08f, 0.4f, 0.4f, 0.42f, 0f, 1f);
                part(CONE, 0.85f, 1.2f, -0.15f, 0.08f, 0.25f, 0.08f, 0.4f, 0.4f, 0.42f, 0f, 1f);
                part(CYL, 0.45f + sw, 0f, 0.2f, 0.08f, 0.7f, 0.08f, 0.45f, 0.45f, 0.48f, 0f, 1f);
                part(CYL, 0.45f - sw, 0f, -0.2f, 0.08f, 0.7f, 0.08f, 0.45f, 0.45f, 0.48f, 0f, 1f);
                part(CYL, -0.45f - sw, 0f, 0.2f, 0.08f, 0.7f, 0.08f, 0.45f, 0.45f, 0.48f, 0f, 1f);
                part(CYL, -0.45f + sw, 0f, -0.2f, 0.08f, 0.7f, 0.08f, 0.45f, 0.45f, 0.48f, 0f, 1f);
                part(CONE, -0.9f, 0.7f, 0, 0.1f, 0.7f, 0.1f, 0.5f, 0.5f, 0.52f, 0f, 1f);
                part(SPHERE, 1.1f, 1.05f, 0.1f, 0.05f, 0.05f, 0.05f, 1f, 0.8f, 0.1f, 1f, 1f);
                part(SPHERE, 1.1f, 1.05f, -0.1f, 0.05f, 0.05f, 0.05f, 1f, 0.8f, 0.1f, 1f, 1f);
                break;
            case 2: // escorpião
                part(SPHERE, 0, 0.45f, 0, 0.75f, 0.3f, 0.48f, 0.85f, 0.65f, 0.2f, 0f, 1f);
                part(SPHERE, 0.85f, 0.45f, 0.5f, 0.3f, 0.15f, 0.2f, 0.75f, 0.5f, 0.15f, 0f, 1f);
                part(SPHERE, 0.85f, 0.45f, -0.5f, 0.3f, 0.15f, 0.2f, 0.75f, 0.5f, 0.15f, 0f, 1f);
                part(SPHERE, -0.7f, 0.7f, 0, 0.2f, 0.2f, 0.2f, 0.85f, 0.65f, 0.2f, 0f, 1f);
                part(SPHERE, -0.9f, 1.05f, 0, 0.18f, 0.18f, 0.18f, 0.85f, 0.65f, 0.2f, 0f, 1f);
                part(SPHERE, -0.8f, 1.4f, 0, 0.17f, 0.17f, 0.17f, 0.85f, 0.65f, 0.2f, 0f, 1f);
                part(CONE, -0.6f, 1.45f, 0, 0.08f, 0.35f, 0.08f, 1f, 0.2f, 0.1f, 0.5f, 1f);
                break;
            case 3: // golem de lava
                part(CYL, sw * 0.5f, 0f, 0.3f, 0.2f, 0.8f, 0.2f, 0.22f, 0.18f, 0.17f, 0f, 1f);
                part(CYL, -sw * 0.5f, 0f, -0.3f, 0.2f, 0.8f, 0.2f, 0.22f, 0.18f, 0.17f, 0f, 1f);
                part(CYL, 0, 0.7f, 0, 0.6f, 1.1f, 0.5f, 0.25f, 0.2f, 0.2f, 0f, 1f);
                part(SPHERE, 0, 2.1f, 0, 0.35f, 0.35f, 0.35f, 0.25f, 0.2f, 0.2f, 0f, 1f);
                part(CYL, -sw, 0.7f, 0.8f, 0.2f, 1.0f, 0.2f, 0.28f, 0.22f, 0.2f, 0f, 1f);
                part(CYL, sw, 0.7f, -0.8f, 0.2f, 1.0f, 0.2f, 0.28f, 0.22f, 0.2f, 0f, 1f);
                part(SPHERE, 0.5f, 1.3f, 0, 0.2f, 0.2f, 0.2f, 1f, 0.45f, 0.1f, 1f, 1f);
                part(SPHERE, 0.3f, 2.15f, 0.12f, 0.06f, 0.06f, 0.06f, 1f, 0.5f, 0.1f, 1f, 1f);
                part(SPHERE, 0.3f, 2.15f, -0.12f, 0.06f, 0.06f, 0.06f, 1f, 0.5f, 0.1f, 1f, 1f);
                break;
            default: // sombra
                part(CONE, 0, 0.1f + bob, 0, 0.65f, 1.9f, 0.65f, 0.35f, 0.2f, 0.5f, 0.3f, 0.85f);
                part(SPHERE, 0.4f, 1.4f, 0.16f, 0.09f, 0.09f, 0.09f, 1f, 0.2f, 0.9f, 1f, 1f);
                part(SPHERE, 0.4f, 1.4f, -0.16f, 0.09f, 0.09f, 0.09f, 1f, 0.2f, 0.9f, 1f, 1f);
                break;
        }
        if (e.boss) {
            part(CONE, 0, 2.3f, 0.3f, 0.12f, 0.6f, 0.12f, 0.9f, 0.1f, 0.1f, 0.6f, 1f);
            part(CONE, 0, 2.3f, -0.3f, 0.12f, 0.6f, 0.12f, 0.9f, 0.1f, 0.1f, 0.6f, 1f);
        }
    }

    // ------------------------------------------------------------------ desenho

    private void drawInst(Mesh m, float[] a, int n) {
        if (n == 0) return;
        if (tmp == null || tmp.capacity() < n * 12) {
            tmp = ByteBuffer.allocateDirect(Math.max(n * 12, 4096) * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        }
        tmp.clear();
        tmp.put(a, 0, n * 12);
        tmp.flip();
        GLES30.glBindVertexArray(m.vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, m.inst);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 48, tmp, GLES30.GL_STREAM_DRAW);
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, m.count, GLES30.GL_UNSIGNED_SHORT, 0, n);
    }

    @Override
    public void onDrawFrame(GL10 g) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, (now - last) / 1e9f);
        last = now;
        time += dt;
        Weather.refresh();
        synchronized (hud.lock) {
            hud.step(dt);
            buildScene(dt);
        }

        GLES30.glClearColor(fogCol[0], fogCol[1], fogCol[2], 1f);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glDisable(GLES30.GL_CULL_FACE);

        // céu
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glUseProgram(progSky);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uFwd"), 1, fwd, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uRight"), 1, rgt, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uUp"), 1, upv, 0);
        float th = (float) Math.tan(Math.toRadians(30.0));
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progSky, "uTan"), th * w / h, th);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uSun"), 1, skySun, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uZen"), 1, zen, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uHor"), 1, hor, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progSky, "uSunCol"), 1, skySunCol, 0);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progSky, "uCloud"), Math.max(Weather.cloud, Weather.rain * 0.9f));
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progSky, "uTime"), time);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progSky, "uDay"), dayF);
        GLES30.glBindVertexArray(emptyVao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);

        // mundo opaco
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);
        GLES30.glUseProgram(progMain);
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progMain, "uVP"), 1, false, vp, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uL"), 1, sunL, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uLC"), 1, sunCol, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uAT"), 1, ambTop, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uAB"), 1, ambBot, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uFC"), 1, fogCol, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progMain, "uEye"), 1, eye, 0);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMain, "uFD"), fogDen);
        GLES30.glBindVertexArray(terrain.vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrain.inst);
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, terrain.count, GLES30.GL_UNSIGNED_SHORT, 0, 1);
        for (int i = 0; i < NM; i++) drawInst(mesh[i], op[i].a, op[i].n);

        // transparentes: água, sombras, auras, efeitos
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        Lst water = new Lst();
        water.add(eye[0], 0f, eye[2], 0f, 600f, 1f, 600f, 0.06f, 0.30f, 0.38f, 0f, 0.72f);
        drawInst(mesh[DISC], water.a, water.n);
        for (int i = 0; i < NM; i++) drawInst(mesh[i], tr[i].a, tr[i].n);
        GLES30.glDepthMask(true);

        // chuva
        if (Weather.rain > 0f) {
            GLES30.glUseProgram(progRain);
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progRain, "uVP"), 1, false, vp, 0);
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(progRain, "uEye"), 1, eye, 0);
            GLES30.glUniform1f(GLES30.glGetUniformLocation(progRain, "uTime"), time);
            GLES30.glUniform1f(GLES30.glGetUniformLocation(progRain, "uA"), 0.35f * Weather.rain);
            GLES30.glBindVertexArray(emptyVao);
            GLES30.glDrawArrays(GLES30.GL_LINES, 0, 1600);
        }
        GLES30.glDisable(GLES30.GL_BLEND);
    }
}

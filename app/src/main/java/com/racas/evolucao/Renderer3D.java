package com.racas.evolucao;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.racas.evolucao.game.Enemy;
import com.racas.evolucao.game.Fx;
import com.racas.evolucao.game.FloatText;
import com.racas.evolucao.game.GameState;
import com.racas.evolucao.game.Player;
import com.racas.evolucao.game.Npc;
import com.racas.evolucao.game.Projectile;
import com.racas.evolucao.game.Race;
import com.racas.evolucao.game.Terrain;
import com.racas.evolucao.game.Worlds;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.io.DataInputStream;
import java.io.InputStream;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Mundo 3D aberto em OpenGL ES 3: terreno procedural, céu, água, props instanciados e personagens. */
public final class Renderer3D implements GLSurfaceView.Renderer {
    private static final int SPHERE = 0, CYL = 1, CONE = 2, DISC = 3, PINE = 4, TREE = 5, ROCK = 6,
            CACTUS = 7, SPIRE = 8, CRYSTAL = 9, BUSH = 10, FLOWER = 11, PALM = 12, DEAD = 13, BIRCH = 14,
            G_CHAR = 15, G_CLOUD = 16, G_GRASS = 17, G_COIN = 18, G_FLAG = 19, G_ISLE = 20, MB0 = 21;
    // modelos reais CC0 (assets/rmb/*.rmb): ver tools/convert_glb.py
    private static final String[] RN = {"tree1", "tree2", "tree3", "tree4", "pine", "treeb", "bush1", "bush2", "bush3",
            "rock1", "rock2", "rock3", "rock4", "stone1", "stone2", "flower1", "flower2", "flower3", "mush1", "log1",
            "ruins1", "ruins2", "column", "statue", "fountain", "fence", "deer", "pig", "owl", "lion", "butterfly",
            "isle1", "isle3", "palm2", "palm3", "palm4", "mount1", "mount3", "tavern", "barrel", "cart", "lamp", "sign",
            "crystal1", "crystal2", "crystal3", "arc", "colm", "dragon", "robot", "horse", "bird", "tribird"};
    private static final String[] FACE_FIX = {"deer", "pig", "owl", "lion", "horse", "dragon", "robot", "bird", "tribird"};
    private static final int NM = MB0 + RN.length;
    private static final HashMap<String, Integer> MIDX = new HashMap<>();
    static {
        for (int i = 0; i < RN.length; i++) MIDX.put(RN[i], MB0 + i);
    }
    private final float[] rH = new float[RN.length];
    // modelos desenhados a cada quadro (os outros só mudam quando o cenário é refeito)
    private static final String[] DYN = {"deer", "pig", "horse", "dragon", "robot", "bird", "owl", "butterfly", "mount1", "mount3"};
    private static int mi(String n) {
        Integer i = MIDX.get(n);
        return i == null ? -1 : i;
    }
    // vegetação [mundo][zona] = nomes e probabilidades acumuladas (por célula de 9 m)
    private static final String[][][] VN = {
        {{"tree1", "tree2", "treeb", "tree3", "bush1", "bush2", "bush3", "rock", "mush1", "log1", "ruins1"},
         {"pine", "pine", "tree4", "treeb", "tree1", "bush1", "bush3", "rock", "log1", "mush1"},
         {"cactus", "cactus", "dead", "rock", "ruins1", "ruins2", "stone1"},
         {"rock", "spire", "dead", "stone2", "crystal3"},
         {"crystal2", "crystal3", "crystal1", "rock", "crystalP"}},
        {{"pine", "pine", "rock", "stone1", "dead"},
         {"pine", "pine", "tree4", "rock", "log1"},
         {"rock", "crystal2", "stone2", "statue", "ruins2"},
         {"rock", "crystal3", "crystal2"},
         {"crystal1", "crystal2", "crystal3", "rock"}},
        {{"dead", "rock", "spire", "stone1", "ruins1"},
         {"dead", "tree1", "treeb", "rock", "log1"},
         {"cactus", "dead", "rock", "ruins2"},
         {"spire", "rock", "stone2"},
         {"crystal2", "crystal1", "spire", "rock"}}};
    private static final float[][][] VP = {
        {{.025f, .05f, .09f, .115f, .15f, .18f, .20f, .215f, .225f, .232f, .234f},
         {.18f, .30f, .34f, .38f, .41f, .45f, .49f, .52f, .54f, .56f},
         {.04f, .07f, .11f, .19f, .195f, .20f, .24f},
         {.18f, .26f, .31f, .36f, .37f},
         {.06f, .12f, .135f, .20f, .26f}},
        {{.08f, .15f, .20f, .24f, .27f},
         {.25f, .45f, .50f, .56f, .58f},
         {.12f, .18f, .24f, .245f, .25f},
         {.2f, .27f, .34f},
         {.02f, .10f, .18f, .26f}},
        {{.07f, .14f, .17f, .21f, .215f},
         {.1f, .13f, .17f, .24f, .26f},
         {.05f, .10f, .20f, .21f},
         {.12f, .32f, .38f},
         {.08f, .10f, .18f, .26f}}};
    // tintura das folhas por mundo (esmeralda, gelo, rubro)
    private static final float[][] LEAF = {{1f, 1f, 1f}, {3f, 2f, 3f}, {4.2f, 0.5f, 0.4f}};
    // cor do inimigo por mundo
    private static final float[][] WT = {{1f, 1f, 1f}, {0.65f, 0.9f, 1.3f}, {1.4f, 0.7f, 0.65f}};
    // água: r,g,b,emissivo,alpha
    private static final float[][] WATERC = {{0.06f, 0.30f, 0.38f, 0f, 0.72f}, {0.35f, 0.58f, 0.72f, 0.1f, 0.85f},
            {0.95f, 0.28f, 0.05f, 0.9f, 0.95f}};
    private static final float[][] ROCKT = {{0.52f, 0.50f, 0.48f}, {0.62f, 0.72f, 0.85f}, {0.34f, 0.18f, 0.14f}};
    // tabelas de props: [mundo][zona] = {tipo, probabilidade acumulada}; tipo -1 = rocha
    private static final float[][][][] PT = {
        {{{TREE, .09f}, {BIRCH, .14f}, {BUSH, .22f}, {-1, .25f}},
         {{PINE, .40f}, {TREE, .52f}, {BUSH, .60f}, {-1, .65f}},
         {{CACTUS, .07f}, {DEAD, .12f}, {-1, .20f}},
         {{-1, .20f}, {SPIRE, .28f}, {DEAD, .34f}},
         {{CRYSTAL, .14f}, {-1, .22f}, {DEAD, .25f}}},
        {{{PINE, .14f}, {-1, .20f}, {DEAD, .23f}},
         {{PINE, .45f}, {BIRCH, .50f}, {-1, .55f}},
         {{-1, .12f}, {CRYSTAL, .18f}},
         {{-1, .20f}, {CRYSTAL, .28f}},
         {{CRYSTAL, .16f}, {-1, .24f}}},
        {{{DEAD, .08f}, {-1, .16f}, {SPIRE, .19f}},
         {{DEAD, .12f}, {TREE, .17f}, {-1, .25f}},
         {{CACTUS, .06f}, {DEAD, .11f}, {-1, .21f}},
         {{SPIRE, .12f}, {-1, .32f}},
         {{CRYSTAL, .10f}, {SPIRE, .18f}, {-1, .28f}}}};
    private static final float[] GRASSP = {0.60f, 0.35f, 0f, 0.05f, 0f};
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
            uniform mat4 uVP; uniform vec3 uLeaf;
            out vec3 vN; out vec3 vC; out vec3 vW; out float vE; out float vA;
            void main(){
              float c=cos(iPY.w), s=sin(iPY.w);
              vec3 p=aPos*iSc; vec3 n=normalize(aNrm/iSc);
              p=vec3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);
              n=vec3(c*n.x+s*n.z,n.y,-s*n.x+c*n.z);
              vec3 w=p+iPY.xyz;
              gl_Position=uVP*vec4(w,1.0);
              vec3 gain=mix(vec3(1.0),uLeaf,step(aCol.r*1.05,aCol.g));
              vN=n; vC=aCol*iCE.rgb*gain; vW=w; vE=iCE.a; vA=iA;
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

    /** Programa texturizado (modelos RMB2): mesmo modelo de luz do principal, textura com recorte alfa e vento. */
    private static final String TVS = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNrm;
            layout(location=2) in vec3 aCol;
            layout(location=3) in vec4 iPY;
            layout(location=4) in vec3 iSc;
            layout(location=5) in vec4 iCE;
            layout(location=6) in float iA;
            layout(location=7) in vec2 aUV;
            uniform mat4 uVP; uniform float uTime; uniform float uSway;
            out vec3 vN; out vec3 vC; out vec3 vW; out float vE; out vec2 vUV;
            void main(){
              float c=cos(iPY.w), s=sin(iPY.w);
              vec3 p=aPos*iSc; vec3 n=normalize(aNrm/iSc);
              p=vec3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);
              n=vec3(c*n.x+s*n.z,n.y,-s*n.x+c*n.z);
              vec3 w=p+iPY.xyz;
              float k=uSway*aPos.y*aPos.y*iSc.y*0.035;
              w.x+=sin(uTime*1.7+w.x*0.35+w.z*0.2)*k;
              w.z+=cos(uTime*1.3+w.z*0.3)*k*0.7;
              gl_Position=uVP*vec4(w,1.0);
              vN=n; vC=aCol*iCE.rgb; vW=w; vE=iCE.a; vUV=aUV;
            }
            """;
    private static final String TFS = """
            #version 300 es
            precision highp float;
            in vec3 vN; in vec3 vC; in vec3 vW; in float vE; in vec2 vUV;
            uniform sampler2D uTex;
            uniform vec3 uL, uLC, uAT, uAB, uFC, uEye, uLeaf;
            uniform float uFD, uLeafOn;
            out vec4 o;
            void main(){
              vec4 t=texture(uTex,vUV);
              if(t.a<0.5) discard;
              vec3 alb=t.rgb*vC;
              alb*=mix(vec3(1.0),uLeaf,step(t.r*1.05,t.g)*uLeafOn);
              vec3 n=normalize(vN);
              if(!gl_FrontFacing) n=-n;
              float d=max(dot(n,uL),0.0);
              vec3 amb=mix(uAB,uAT,n.y*0.5+0.5);
              vec3 lit=alb*(amb+uLC*d);
              lit=mix(lit,alb*1.6,vE);
              float dist=length(vW-uEye);
              float f=1.0-exp(-pow(dist*uFD,1.5));
              lit=mix(lit,uFC,clamp(f,0.0,1.0));
              o=vec4(lit,1.0);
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

        void ellip(float cx, float cy, float cz, float sx, float sy, float sz, float yaw,
                   float cr, float cg, float cb, int segs, int stacks) {
            int base = vc;
            float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
            for (int i = 0; i <= stacks; i++) {
                double a = -Math.PI / 2 + Math.PI * i / stacks;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                for (int k = 0; k <= segs; k++) {
                    double th = Math.PI * 2.0 * k / segs;
                    float nx = ca * (float) Math.cos(th), nz = ca * (float) Math.sin(th), ny = sa;
                    float px = nx * sx, py = ny * sy, pz = nz * sz;
                    float qx = nx / sx, qy = ny / sy, qz = nz / sz;
                    float ql = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
                    qx /= ql; qy /= ql; qz /= ql;
                    vert(cx + c * px + s * pz, cy + py, cz - s * px + c * pz,
                            c * qx + s * qz, qy, -s * qx + c * qz, cr, cg, cb);
                }
            }
            for (int i = 0; i < stacks; i++) {
                for (int k = 0; k < segs; k++) {
                    int a = base + i * (segs + 1) + k, d = a + segs + 1;
                    tri(a, d, a + 1);
                    tri(a + 1, d, d + 1);
                }
            }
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
    private boolean moving, firstPerson;
    private float tR = 1f, tG = 1f, tB = 1f;

    // ---- modelos texturizados RMB2 (assets/rmb2) ----
    private int progTex, whiteTex;
    private final HashMap<String, Rmb2> r2 = new HashMap<>();
    private final java.util.ArrayList<Rmb2> r2list = new java.util.ArrayList<>();
    /** Nome antigo (RMB1) -> modelo RMB2 equivalente. */
    private static final String[][] MAP2 = {
        {"tree1", "veg_tree1"}, {"tree2", "veg_tree2"}, {"tree3", "veg_tree3"}, {"tree4", "veg_tree4"},
        {"pine", "veg_pine1"}, {"treeb", "veg_tree5"}, {"bush1", "veg_bush1"}, {"bush2", "veg_bush2"},
        {"bush3", "veg_bush3"}, {"rock1", "rock_1"}, {"rock2", "rock_2"}, {"rock3", "rock_3"}, {"rock4", "rock_4"},
        {"stone1", "rock_5"}, {"stone2", "rock_6"}, {"flower1", "veg_flower1"}, {"flower2", "veg_flower2"},
        {"flower3", "veg_flower3"}, {"mush1", "veg_mushroom1"}, {"log1", "veg_log1"}, {"ruins1", "prop_ruins1"},
        {"ruins2", "prop_ruins2"}, {"column", "prop_column1"}, {"colm", "prop_column2"}, {"statue", "prop_statue1"},
        {"fountain", "prop_fountain"}, {"fence", "prop_fence"}, {"deer", "fauna_deer"}, {"pig", "fauna_pig"},
        {"owl", "fauna_owl"}, {"lion", "fauna_lion"}, {"butterfly", "fauna_butterfly"}, {"isle1", "isle_1"},
        {"isle3", "isle_3"}, {"palm2", "veg_palm2"}, {"palm3", "veg_palm3"}, {"palm4", "veg_palm4"},
        {"mount1", "mount_1"}, {"mount3", "mount_3"}, {"tavern", "prop_tavern"}, {"barrel", "prop_barrel"},
        {"cart", "prop_cart"}, {"lamp", "prop_lamp"}, {"sign", "prop_sign"}, {"crystal1", "crystal_1"},
        {"crystal2", "crystal_2"}, {"crystal3", "crystal_3"}, {"arc", "prop_arc1"}, {"dragon", "boss_dragon"},
        {"grass1", "veg_grass1"}, {"grass2", "veg_grass2"}, {"grass3", "veg_grass3"}, {"grass4", "veg_grass4"},
        {"grass5", "veg_grass5"}, {"robot", "robot"}, {"horse", "fauna_horse"}, {"bird", "fauna_bird"}, {"tribird", "fauna_tribird"}};
    private static final String[] UG = {"grass1", "grass2", "grass3", "grass4", "grass5", "bush2", "bush3", "flower1", "flower2", "flower3"};
    private static final String[] NPC_CH = {"char_npc_aldeao", "char_npc_mercador", "char_npc_guarda", "char_npc_ancia"};

    /** Modelos fotogramétricos baixados do Poly Haven na CI (ph_tree*, ph_rock*, ph_plant*), se existirem. */
    private final java.util.ArrayList<Rmb2> phTree = new java.util.ArrayList<>(), phRock = new java.util.ArrayList<>(),
            phPlant = new java.util.ArrayList<>();

    private static Rmb2 pick(java.util.ArrayList<Rmb2> l, int ci, int cj, int salt) {
        return l.get((int) (Terrain.rand(ci, cj, salt) * l.size()) % l.size());
    }

    private static void addR(Rmb2 m, float x, float y, float z, float yaw, float h, float t, float e) {
        m.add(0, x, y, z, yaw, h, h, h, t, t, t, e, 1f);
    }

    private Rmb2 r2(String oldName) {
        return r2.get(oldName);
    }

    /** Carrega (na thread GL) todos os modelos RMB2 usados pelo jogo; os que faltarem usam o RMB1 antigo. */
    private void loadRmb2(AssetManager am) {
        HashMap<String, Rmb2> byNew = new HashMap<>();
        for (String[] m : MAP2) {
            Rmb2 x = byNew.get(m[1]);
            if (x == null) {
                x = Rmb2.load(am, m[1]);
                if (x != null) {
                    r2list.add(x);
                    byNew.put(m[1], x);
                }
            }
            if (x != null) r2.put(m[0], x);
        }
        for (int i = 0; i < 7; i++) {
            Rmb2 x = Rmb2.load(am, "char_race" + i);
            if (x != null) { r2list.add(x); r2.put("char_race" + i, x); }
        }
        for (String n : NPC_CH) {
            Rmb2 x = Rmb2.load(am, n);
            if (x != null) { r2list.add(x); r2.put(n, x); }
        }
        phTree.clear(); phRock.clear(); phPlant.clear();
        try {
            String[] fs = am.list("rmb2");
            if (fs != null) {
                for (String f : fs) {
                    if (!f.startsWith("ph_") || !f.endsWith(".rmb")) continue;
                    Rmb2 x = Rmb2.load(am, f.substring(0, f.length() - 4));
                    if (x == null) continue;
                    r2list.add(x);
                    (f.startsWith("ph_tree") ? phTree : f.startsWith("ph_rock") ? phRock : phPlant).add(x);
                }
            }
        } catch (Exception ignored) {
            // sem modelos Poly Haven: usa os embutidos
        }
        int[] t = new int[1];
        GLES30.glGenTextures(1, t, 0);
        whiteTex = t[0];
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, whiteTex);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE,
                ByteBuffer.wrap(new byte[]{-1, -1, -1, -1}));
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
    }

    /** Desenha todos os modelos RMB2 (opaco, com recorte alfa). */
    private void drawRmb2(float[] lf) {
        GLES30.glUseProgram(progTex);
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progTex, "uVP"), 1, false, vp, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uL"), 1, sunL, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uLC"), 1, sunCol, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uAT"), 1, ambTop, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uAB"), 1, ambBot, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uFC"), 1, fogCol, 0);
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(progTex, "uEye"), 1, eye, 0);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progTex, "uFD"), fogDen);
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progTex, "uTime"), time);
        GLES30.glUniform3f(GLES30.glGetUniformLocation(progTex, "uLeaf"), lf[0], lf[1], lf[2]);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progTex, "uTex"), 0);
        int sw = GLES30.glGetUniformLocation(progTex, "uSway");
        int lo = GLES30.glGetUniformLocation(progTex, "uLeafOn");
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        for (Rmb2 m : r2list) {
            GLES30.glUniform1f(sw, m.sway ? 1f + Math.min(2f, Weather.wind / 15f) : 0f);
            GLES30.glUniform1f(lo, m.leafy ? 1f : 0f);
            m.draw(whiteTex);
        }
        GLES30.glBindVertexArray(0);
    }

    private int uLeafLoc;
    private int lastWorld = -1;
    private final ArrayList<float[]> isles = new ArrayList<>();
    private final HashMap<Enemy, Float> yawMap = new HashMap<>();
    private final HashMap<Npc, Float> npcYaw = new HashMap<>();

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

    /** Carrega um .glb de assets/models (null se falhar). mode 0: altura vira 1; mode 1: maior largura vira 1. */
    private Mesh loadGlb(AssetManager am, String name, Bitmap tex, int mode, boolean faceFix) {
        try {
            Glb.Model gm = Glb.load(am, "models/" + name + ".glb", tex);
            float x0 = 1e9f, x1 = -1e9f, y0 = 1e9f, y1 = -1e9f, z0 = 1e9f, z1 = -1e9f;
            for (Glb.Part pt : gm.parts) {
                for (int i = 0; i < pt.vc; i++) {
                    float x = pt.v[i * 9] + pt.tx, y = pt.v[i * 9 + 1] + pt.ty, z = pt.v[i * 9 + 2] + pt.tz;
                    if (faceFix) {
                        float t = x;
                        x = z;
                        z = -t;
                    }
                    x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                    y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                    z0 = Math.min(z0, z); z1 = Math.max(z1, z);
                }
            }
            float ref = mode == 0 ? (y1 - y0) : Math.max(x1 - x0, z1 - z0);
            float k = 1f / Math.max(ref, 1e-4f), cx = (x0 + x1) / 2f, cz = (z0 + z1) / 2f;
            MB b = new MB();
            for (Glb.Part pt : gm.parts) {
                int base = b.vc;
                for (int i = 0; i < pt.vc; i++) {
                    float x = pt.v[i * 9] + pt.tx, y = pt.v[i * 9 + 1] + pt.ty, z = pt.v[i * 9 + 2] + pt.tz;
                    float nx = pt.v[i * 9 + 3], ny = pt.v[i * 9 + 4], nz = pt.v[i * 9 + 5];
                    if (faceFix) {
                        float t = x;
                        x = z;
                        z = -t;
                        t = nx;
                        nx = nz;
                        nz = -t;
                    }
                    b.vert((x - cx) * k, (y - y0) * k, (z - cz) * k, nx, ny, nz,
                            pt.v[i * 9 + 6], pt.v[i * 9 + 7], pt.v[i * 9 + 8]);
                }
                for (int i = 0; i + 2 < pt.ic; i += 3) {
                    b.tri(base + (pt.idx[i] & 0xFFFF), base + (pt.idx[i + 1] & 0xFFFF), base + (pt.idx[i + 2] & 0xFFFF));
                }
            }
            if (b.vc > 65000) return null;
            return fromMB(b);
        } catch (Exception ex) {
            return null;
        }
    }

    /** Lê um .rmb de assets/rmb (null se faltar). faceFix gira o modelo para a frente ser +x. */
    private Mesh loadRmb(AssetManager am, int slot, boolean faceFix) {
        try (InputStream is = am.open("rmb/" + RN[slot] + ".rmb")) {
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(is, 65536));
            byte[] all;
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            int n;
            byte[] buf = new byte[16384];
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            all = bo.toByteArray();
            ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            if (bb.getInt(0) != 0x31424D52) return null; // "RMB1"
            int nv = bb.getInt(4), ni = bb.getInt(8);
            rH[slot] = bb.getFloat(12);
            int po = 24, no = po + nv * 12, co = no + nv * 3, io = co + nv * 3;
            MB b = new MB();
            for (int i = 0; i < nv; i++) {
                float x = bb.getFloat(po + i * 12), y = bb.getFloat(po + i * 12 + 4), z = bb.getFloat(po + i * 12 + 8);
                float nx = bb.get(no + i * 3) / 127f, ny = bb.get(no + i * 3 + 1) / 127f, nz = bb.get(no + i * 3 + 2) / 127f;
                if (faceFix) {
                    float t = x; x = z; z = -t;
                    t = nx; nx = nz; nz = -t;
                }
                b.vert(x, y, z, nx, ny, nz, (bb.get(co + i * 3) & 255) / 255f, (bb.get(co + i * 3 + 1) & 255) / 255f,
                        (bb.get(co + i * 3 + 2) & 255) / 255f);
            }
            for (int i = 0; i + 2 < ni; i += 3) {
                b.tri(bb.getShort(io + i * 2) & 0xFFFF, bb.getShort(io + i * 2 + 2) & 0xFFFF, bb.getShort(io + i * 2 + 4) & 0xFFFF);
            }
            return fromMB(b);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean leafyIdx(int i) {
        if ((i >= PINE && i <= BIRCH && i != ROCK && i != SPIRE && i != CRYSTAL) || i == G_GRASS) return true;
        if (i < MB0) return false;
        String n = RN[i - MB0];
        return n.startsWith("tree") || n.startsWith("pine") || n.startsWith("bush") || n.startsWith("palm")
                || n.startsWith("flower") || n.startsWith("isle");
    }

    /** Instancia um modelo CC0 com altura em metros. */
    private void addM(String name, float x, float y, float z, float yaw, float h, float r, float g, float b, float e) {
        Rmb2 m2 = r2(name);
        if (m2 != null) {
            m2.add(0, x, y, z, yaw, h, h, h, r, g, b, e, 1f);
            return;
        }
        int i = mi(name);
        if (i < 0) return;
        op[i].add(x, y, z, yaw, h, h, h, r, g, b, e, 1f);
    }

    private float hm(String name) {
        Rmb2 m2 = r2(name);
        if (m2 != null) return m2.h;
        int i = mi(name);
        return i < 0 ? 1f : rH[i - MB0];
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
        m = new MB(); // arbusto
        m.ellip(0f, 0.45f, 0f, 0.9f, 0.6f, 0.9f, 0f, 0.20f, 0.45f, 0.16f, 8, 5);
        m.ellip(0.6f, 0.35f, 0.3f, 0.6f, 0.45f, 0.6f, 0f, 0.25f, 0.52f, 0.18f, 8, 4);
        m.ellip(-0.5f, 0.3f, -0.4f, 0.55f, 0.4f, 0.55f, 0f, 0.18f, 0.40f, 0.14f, 8, 4);
        mesh[BUSH] = fromMB(m);
        m = new MB(); // flor
        m.cyl(0.03f, 0.5f, 0f, 0.20f, 0.50f, 0.20f, 0, 0, 5);
        m.ball(0.13f, 0.58f, 1f, 1f, 1f, 0, 0, 6, 4);
        mesh[FLOWER] = fromMB(m);
        m = new MB(); // palmeira
        m.ellip(0f, 1.6f, 0f, 0.28f, 1.7f, 0.28f, 0f, 0.55f, 0.42f, 0.25f, 6, 5);
        m.ellip(0.35f, 4.2f, 0f, 0.26f, 1.3f, 0.26f, 0f, 0.55f, 0.42f, 0.25f, 6, 5);
        for (int i = 0; i < 7; i++) {
            float an = i * 0.8976f;
            m.ellip(0.7f + (float) Math.cos(an) * 1.3f, 5.3f, (float) Math.sin(an) * 1.3f,
                    1.5f, 0.10f, 0.32f, -an, 0.18f, 0.52f, 0.16f, 6, 3);
        }
        mesh[PALM] = fromMB(m);
        m = new MB(); // árvore morta
        m.cyl(0.25f, 3.6f, 0f, 0.34f, 0.28f, 0.22f, 0, 0, 6);
        m.ellip(0.7f, 2.7f, 0f, 0.9f, 0.10f, 0.10f, 0f, 0.34f, 0.28f, 0.22f, 5, 3);
        m.ellip(-0.6f, 3.1f, 0.3f, 0.8f, 0.10f, 0.10f, 0.8f, 0.34f, 0.28f, 0.22f, 5, 3);
        m.ellip(0.1f, 3.9f, -0.5f, 0.7f, 0.09f, 0.09f, -1.0f, 0.34f, 0.28f, 0.22f, 5, 3);
        mesh[DEAD] = fromMB(m);
        m = new MB(); // vidoeiro
        m.cyl(0.22f, 3.4f, 0f, 0.86f, 0.85f, 0.80f, 0, 0, 7);
        m.ball(1.6f, 3.9f, 0.50f, 0.70f, 0.28f, 0, 0, 9, 5);
        m.ball(1.1f, 4.8f, 0.55f, 0.75f, 0.30f, 0.5f, 0.3f, 8, 5);
        mesh[BIRCH] = fromMB(m);
        AssetManager am = hud.getContext().getAssets();
        Bitmap tex = null;
        try (InputStream is = am.open("models/colormap.png")) {
            tex = BitmapFactory.decodeStream(is);
        } catch (Exception ex) {
            tex = null;
        }
        mesh[G_CHAR] = loadGlb(am, "character", tex, 0, true);
        mesh[G_CLOUD] = loadGlb(am, "cloud", tex, 1, false);
        mesh[G_GRASS] = loadGlb(am, "grass", tex, 0, false);
        mesh[G_COIN] = loadGlb(am, "coin", tex, 0, false);
        mesh[G_FLAG] = loadGlb(am, "flag", tex, 0, false);
        mesh[G_ISLE] = loadGlb(am, "platform-grass-large-round", tex, 1, false);
        for (int i = 0; i < RN.length; i++) {
            boolean ff = false;
            for (String q : FACE_FIX) if (q.equals(RN[i])) ff = true;
            mesh[MB0 + i] = loadRmb(am, i, ff);
        }
        progTex = program(TVS, TFS);
        r2.clear();
        r2list.clear();
        loadRmb2(am);
        uLeafLoc = GLES30.glGetUniformLocation(progMain, "uLeaf");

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
        for (int t = PINE; t <= BIRCH; t++) op[t].n = 0;
        op[G_GRASS].n = 0;
        op[G_ISLE].n = 0;
        for (int t = MB0; t < NM; t++) op[t].n = 0;
        for (Rmb2 q : r2list) if (!q.dynamic) q.clear();
        isles.clear();
        buildVillage(px, pz);
        int wd = Terrain.world;
        int cx = (int) Math.floor(px / CELL), cz = (int) Math.floor(pz / CELL);
        propCx = cx;
        propCz = cz;
        for (int dx = -CR; dx <= CR; dx++) {
            for (int dz = -CR; dz <= CR; dz++) {
                int ci = cx + dx, cj = cz + dz;
                float wx = (ci + Terrain.rand(ci, cj, 1)) * CELL, wz = (cj + Terrain.rand(ci, cj, 2)) * CELL;
                if (wx * wx + wz * wz < 1600f) continue;
                float y = Terrain.height(wx, wz);
                float r = Terrain.rand(ci, cj, 3), sc = 0.8f + Terrain.rand(ci, cj, 4) * 0.9f;
                float yaw = Terrain.rand(ci, cj, 5) * 6.2832f, tint = 0.85f + Terrain.rand(ci, cj, 6) * 0.3f;
                if (y < 0.4f) continue;
                int zn = Terrain.zoneAt(wx, wz);
                if (zn <= 1 && y > 0.6f) { // sub-bosque denso: capim, samambaias, flores e arbustos
                    int nUg = (wd == 0 ? 4 : 2) + (phPlant.isEmpty() ? 0 : 3);
                    for (int u = 0; u < nUg; u++) {
                        float ux = wx + (Terrain.rand(ci, cj, 20 + u) - 0.5f) * CELL * 1.6f;
                        float uz = wz + (Terrain.rand(ci, cj, 30 + u) - 0.5f) * CELL * 1.6f;
                        String un = UG[(int) (Terrain.rand(ci, cj, 40 + u) * UG.length) % UG.length];
                        float uy = Terrain.height(ux, uz);
                        float ut = 0.8f + Terrain.rand(ci, cj, 50 + u) * 0.35f;
                        if (!phPlant.isEmpty() && Terrain.rand(ci, cj, 90 + u) < 0.65f) {
                            if (uy < 0.5f) continue;
                            Rmb2 pp = pick(phPlant, ci, cj, 100 + u);
                            addR(pp, ux, uy - 0.03f, uz, Terrain.rand(ci, cj, 60 + u) * 6.28f,
                                    Math.min(pp.h, 3f) * (0.8f + Terrain.rand(ci, cj, 70 + u) * 0.5f), ut, 0f);
                            continue;
                        }
                        if (r2(un) == null) continue;
                        if (uy < 0.5f) continue;
                        addM(un, ux, uy - 0.03f, uz, Terrain.rand(ci, cj, 60 + u) * 6.28f,
                                hm(un) * (un.startsWith("grass") ? 0.3f : 0.7f) * (0.7f + Terrain.rand(ci, cj, 70 + u) * 0.7f), ut, ut, ut, 0f);
                    }
                }
                if (wd == 0 && zn == 0 && y < 2.2f && r < 0.18f) {
                    String pn = r < 0.09f ? "palm2" : "palm3";
                    if (mi(pn) >= 0) addM(pn, wx, y - 0.1f, wz, yaw, hm(pn) * (0.8f + 0.3f * sc * 0.5f), tint, tint, tint, 0f);
                    else op[PALM].add(wx, y, wz, yaw, sc, sc, sc, tint, tint, tint, 0f, 1f);
                    continue;
                }
                String[] vn = VN[wd][zn];
                float[] vp = VP[wd][zn];
                for (int k = 0; k < vp.length; k++) {
                    if (r >= vp[k]) continue;
                    String t = vn[k];
                    float v = 0.75f + Terrain.rand(ci, cj, 7) * 0.5f;
                    switch (t) {
                        case "rock": {
                            float[] rt = ROCKT[wd];
                            if (!phRock.isEmpty() && Terrain.rand(ci, cj, 81) < 0.75f) {
                                Rmb2 pr = pick(phRock, ci, cj, 82);
                                addR(pr, wx, y - 0.1f, wz, yaw, Math.min(pr.h, 6f) * v, tint, 0f);
                                break;
                            }
                            String rn = "rock" + (1 + (int) (Terrain.rand(ci, cj, 8) * 4f));
                            float hh2 = hm(rn) * v;
                            if (mi(rn) >= 0) addM(rn, wx, y - 0.1f, wz, yaw, hh2, rt[0] * tint, rt[1] * tint, rt[2] * tint, 0f);
                            else rock(wx, y, wz, yaw, sc, rt[0] * tint, rt[1] * tint, rt[2] * tint);
                            break;
                        }
                        case "cactus":
                            op[CACTUS].add(wx, y, wz, yaw, sc, sc, sc, tint, tint, tint, 0f, 1f);
                            break;
                        case "dead":
                            op[DEAD].add(wx, y, wz, yaw, sc, sc, sc, tint, tint, tint, 0f, 1f);
                            break;
                        case "spire":
                            op[SPIRE].add(wx, y, wz, yaw, sc, sc, sc, 1f, 1f, 1f, 0.35f, 1f);
                            break;
                        case "crystalP":
                            op[CRYSTAL].add(wx, y, wz, yaw, sc, sc * 1.3f, sc, 1f, 1f, 1f, 0.7f, 1f);
                            break;
                        default: {
                            if (!phTree.isEmpty() && (t.startsWith("tree") || t.startsWith("pine")) && Terrain.rand(ci, cj, 83) < 0.8f) {
                                Rmb2 pt = pick(phTree, ci, cj, 84);
                                addR(pt, wx, y - 0.1f, wz, yaw, Math.min(pt.h, 18f) * v, tint, 0f);
                                break;
                            }
                            float hh2 = hm(t) * v;
                            float em = t.startsWith("crystal") ? 0.55f : 0f;
                            if (t.equals("crystal1")) hh2 *= 0.4f;
                            if (t.equals("statue")) hh2 *= 1.7f;
                            if (t.equals("mush1")) hh2 *= 2.2f;
                            if (mi(t) < 0) break;
                            addM(t, wx, y - 0.05f, wz, yaw, hh2, tint, tint, tint, em);
                        }
                    }
                    break;
                }
                // ilhas flutuantes raras (decoração) – sempre acima das nuvens baixas
                if (Terrain.rand(ci, cj, 9) < 0.012f && y > 0.5f) {
                    float iy = y + 16f + Terrain.rand(ci, cj, 10) * 14f, isz = 5f + Terrain.rand(ci, cj, 11) * 5f;
                    String in2 = r < 0.5f ? "isle1" : "isle3";
                    if (mi(in2) >= 0) {
                        float ih = hm(in2) * (0.9f + isz * 0.05f);
                        addM(in2, wx, iy, wz, yaw, ih, 1f, 1f, 1f, 0f);
                        isles.add(new float[]{wx, iy + ih * 0.95f, wz});
                    } else {
                        op[G_ISLE].add(wx, iy, wz, yaw, isz, isz * 0.7f, isz, 1f, 1f, 1f, 0f, 1f);
                        isles.add(new float[]{wx, iy + isz * 0.35f, wz});
                    }
                }
            }
        }
        // grama e flores (grade mais densa)
        final float GC = 3f;
        int gx = (int) Math.floor(px / GC), gz = (int) Math.floor(pz / GC);
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                int ci = gx + dx, cj = gz + dz;
                float r = Terrain.rand(ci, cj, 21);
                float wx = (ci + Terrain.rand(ci, cj, 22)) * GC, wz = (cj + Terrain.rand(ci, cj, 23)) * GC;
                float prob;
                int zn = Terrain.zoneAt(wx, wz);
                prob = wd == 1 ? 0f : GRASSP[zn] * (wd == 2 ? 0.3f : 1f);
                if (prob <= 0f || r > prob) continue;
                float y = Terrain.height(wx, wz);
                if (y < 0.5f) continue;
                float sc = 0.7f + Terrain.rand(ci, cj, 24) * 0.9f, yaw = Terrain.rand(ci, cj, 25) * 6.2832f;
                if (wd == 0 && zn == 0 && Terrain.rand(ci, cj, 26) < 0.25f) {
                    int c = (int) (Terrain.rand(ci, cj, 27) * 4f);
                    float[][] fc = {{1f, 0.9f, 0.3f}, {1f, 0.45f, 0.65f}, {0.8f, 0.7f, 1f}, {1f, 1f, 1f}};
                    op[FLOWER].add(wx, y, wz, yaw, 1.2f, 1.2f, 1.2f, fc[c][0], fc[c][1], fc[c][2], 0.15f, 1f);
                } else {
                    op[G_GRASS].add(wx, y, wz, yaw, sc * 0.6f, sc * 0.9f, sc * 0.6f, 1f, 1f, 1f, 0f, 1f);
                }
            }
        }
    }

    /** Vila fixa ao redor do ponto de partida e cordilheira distante. */
    private void buildVillage(float px, float pz) {
        if (Math.abs(px) > 160f || Math.abs(pz) > 160f) return;
        addAt("tavern", 0f, 32f, 0.0f, 9f, 1f);
        addAt("barrel", 16f, 12f, 0.4f, 1.1f, 1f);
        addAt("barrel", 17.2f, 10.8f, 1.1f, 1.1f, 1f);
        addAt("cart", 18f, 6f, 1.9f, 2.4f, 1f);
        addAt("fountain", 10f, -9f, 0f, 1.6f, 1f);
        addAt("statue", -18f, -2f, 0.6f, 3.2f, 1f);
        addAt("sign", 0f, -7f, 3.14f, 2.6f, 1f);
        addAt("sign", 28f, 0f, 1.57f, 2.6f, 1f);
        addAt("sign", -28f, 0f, -1.57f, 2.6f, 1f);
        float[][] lamps = {{-8f, 14f}, {8f, 14f}, {-8f, -14f}, {8f, -14f}, {20f, 0f}, {-20f, 0f}};
        for (float[] l : lamps) addAt("lamp", l[0], l[1], 0f, 3.4f, 1f);
        addAt("arc", 35f, 0f, 1.57f, 6.2f, 1f);
        addAt("arc", -35f, 0f, 1.57f, 6.2f, 1f);
    }

    private void addAt(String n, float x, float z, float yaw, float h, float tint) {
        if (mi(n) < 0) return;
        addM(n, x, Terrain.height(x, z) - 0.05f, z, yaw, h, tint, tint, tint, n.equals("lamp") ? 0.35f : 0f);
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
        float hour = gs.hour;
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
        for (int i = 0; i < 3; i++) tint[i] = Terrain.tintAt(zt, i) * (0.2f + 0.8f * dayF);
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
        fogDen = 0.0075f * (1f + 1.2f * Weather.fog + 0.6f * Weather.rain + 0.15f * over) * (Terrain.world == 2 ? 1.3f : 1f);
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
        (a < 0.99f ? tr : op)[m].add(wx, wy, wz, byaw, sx * bs, sy * bs, sz * bs, r * tR, g * tG, b * tB, e, a);
    }

    private static float rc(int argb, int shift) {
        return ((argb >> shift) & 255) / 255f;
    }

    private void buildScene(float dt) {
        Player p = gs.p;
        hud.labels.clear();
        tR = 1f; tG = 1f; tB = 1f;
        for (int i = 0; i < 4; i++) {
            op[i].n = 0;
            tr[i].n = 0;
        }
        op[G_CHAR].n = 0;
        for (Rmb2 q : r2list) if (q.dynamic) q.clear();
        for (String dn : DYN) {
            int di = mi(dn);
            if (di >= 0) op[di].n = 0;
        }
        op[G_CLOUD].n = 0;
        op[G_COIN].n = 0;
        op[G_FLAG].n = 0;
        if (lastWorld != gs.world) {
            lastWorld = gs.world;
            Terrain.world = gs.world;
            terrOx = Integer.MIN_VALUE;
            propCx = Integer.MIN_VALUE;
        }
        boolean has = p.hasRace();
        float px = has ? p.x * K : 0f, pz = has ? p.y * K : 0f;
        float py = Terrain.height(px, pz) + (has ? p.jumpY : 0f);
        float yaw = has ? hud.camYaw : time * 0.08f - 1.57f;

        float sp = (float) Math.hypot(px - lpx, pz - lpz) / Math.max(dt, 0.001f);
        moving = sp > 0.5f && sp < 60f;
        if (moving) animT += dt * 9f;
        lpx = px;
        lpz = pz;

        float fx = (float) Math.cos(yaw), fz = (float) Math.sin(yaw);
        float pit = hud.camPitch;
        float dist = has ? GameView.VIEW_D[hud.viewMode] : 9f;
        if (!has) pit = 0.35f;
        float tx, ty, tz;
        float tgx = px, tgy = py + 1.6f, tgz = pz;
        firstPerson = has && dist < 0.1f;
        if (firstPerson) {
            eye[0] = px + fx * 0.25f;
            eye[2] = pz + fz * 0.25f;
            eye[1] = py + 1.75f;
            float ch = (float) Math.cos(pit), sh = (float) Math.sin(pit);
            tx = eye[0] + fx * ch * 6f;
            tz = eye[2] + fz * ch * 6f;
            ty = eye[1] - sh * 6f;
        } else {
            tx = tgx; ty = tgy; tz = tgz;
            float ch = (float) Math.cos(pit), sh = (float) Math.sin(pit);
            eye[0] = tgx - fx * dist * ch;
            eye[2] = tgz - fz * dist * ch;
            eye[1] = Math.max(tgy + sh * dist, Terrain.height(eye[0], eye[2]) + 0.8f);
        }
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], tx, ty, tz, 0f, 1f, 0f);
        Matrix.perspectiveM(proj, 0, 62f, (float) w / h, 0.3f, 900f);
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

        if (!firstPerson) drawPlayer(p, px, py, pz);
        float[] sc = new float[2];
        drawSkyStuff(px, pz);
        for (Npc n : gs.npcs) {
            float nx = n.x * K, nz = n.y * K, ny = Terrain.height(nx, nz);
            drawNpc(n, nx, ny, nz, p);
            if (project(nx, ny + 2.7f, nz, sc)) {
                hud.labels.add(new GameView.Label(sc[0], sc[1], 0f, n.name, 0xFFFFF080));
                if (gs.nearNpc == n) hud.labels.add(new GameView.Label(sc[0], sc[1] - 14f, 0f, "[FALAR]", 0xFF80FF80));
            }
        }
        drawPortals(p, sc);
        for (Enemy e : gs.enemies) {
            if (e.dead) continue;
            float ex = e.x * K, ez = e.y * K, ey = Terrain.height(ex, ez);
            if (e.kind >= 10) {
                drawAnimal(e, ex, ey, ez);
            } else {
                tR = WT[gs.world][0]; tG = WT[gs.world][1]; tB = WT[gs.world][2];
                if (e.boss && e.zone >= 3 && mi("dragon") >= 0) {
                    float dy2 = (float) Math.atan2(-(p.y - e.y), p.x - e.x);
                    part(DISC, 0, 0.06f, 0, 3.2f, 1f, 3.2f, 0f, 0f, 0f, 0f, 0.4f);
                    addM("dragon", ex, ey, ez, dy2, 6.5f, tR, tG, tB, 0.1f);
                } else {
                    drawEnemy(e, ex, ey, ez, p);
                }
                tR = 1f; tG = 1f; tB = 1f;
            }
            if (e.peaceful && e.hp >= e.maxHp) continue;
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
        part(DISC, 0, 0.06f - p.jumpY, 0, 0.8f, 1f, 0.8f, 0f, 0f, 0f, 0f, 0.35f);
        Rmb2 ch = r2("char_race" + p.race.id);
        if (ch != null) {
            int fr = 0;
            if (p.jumpY > 0.05f) fr = 12;
            else if (p.atkCd > 0.05f) fr = 7 + Math.min(3, (int) ((0.35f - p.atkCd) / 0.35f * 4f));
            else if (moving) fr = 1 + ((int) (time * 10f)) % 6;
            ch.add(fr, bx, by, bz, byaw, 2.0f * bs, 2.0f * bs, 2.0f * bs, 1f, 1f, 1f, 0f, 1f);
            if (p.awakened()) {
                float a = 0.18f + 0.06f * (float) Math.sin(time * 8f);
                part(SPHERE, 0, 1.1f, 0, 1.3f, 1.7f, 1.3f, cr, cg, cb, 1f, a);
            }
            if (p.shieldTime > 0f) part(SPHERE, 0, 1.1f, 0, 1.1f, 1.5f, 1.1f, 0.4f, 0.8f, 1f, 1f, 0.2f);
            return;
        }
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

    private static float hash1(int i, int k) {
        float v = (float) Math.sin(i * 12.9898 + k * 78.233) * 43758.5453f;
        return v - (float) Math.floor(v);
    }

    /** Nuvens (modelo Kenney), pássaros e moedas flutuantes sobre as ilhas. */
    private void drawSkyStuff(float px, float pz) {
        float over = Math.max(Weather.cloud, Weather.rain);
        int nc = 5 + (int) (14 * over);
        float span = 500f, wdrift = time * (2f + Weather.wind * 0.25f);
        float lum = 0.30f + 0.70f * dayF, dark = 1f - 0.45f * over;
        for (int i = 0; i < nc; i++) {
            float bx0 = hash1(i, 1) * span, bz0 = hash1(i, 2) * span;
            float x = ((bx0 + wdrift - px) % span + span) % span - span / 2f + px;
            float z = ((bz0 - pz) % span + span) % span - span / 2f + pz;
            float sz = 38f + hash1(i, 3) * 40f;
            float c = lum * dark;
            op[G_CLOUD].add(x, 80f + hash1(i, 4) * 25f, z, hash1(i, 5) * 6.28f, sz, sz * 0.45f, sz * 0.8f,
                    c, c, Math.min(1f, c * 1.05f), 0.35f, 1f);
        }
        // pássaros em círculo (só de dia)
        if (dayF > 0.35f && Terrain.world != 2 && mi("bird") >= 0) {
            for (int i = 0; i < 5; i++) {
                float an = time * (0.2f + 0.04f * i) + i * 1.3f, rad = 25f + 8f * i;
                float x = px + (float) Math.cos(an) * rad, z = pz + (float) Math.sin(an) * rad;
                addM("bird", x, Terrain.height(x, z) + 16f + 3f * (float) Math.sin(time * 0.7f + i), z, -(an + 1.57f), 1.1f, 1f, 1f, 1f, 0f);
            }
        } else if (dayF > 0.35f && Terrain.world != 2) {
            for (int i = 0; i < 6; i++) {
                float an = time * (0.25f + 0.05f * i) + i * 1.05f, rad = 22f + 7f * i;
                float x = px + (float) Math.cos(an) * rad, z = pz + (float) Math.sin(an) * rad;
                float y = Terrain.height(x, z) + 14f + 3f * (float) Math.sin(time * 0.7f + i);
                bx = x; by = y; bz = z; bs = 1f;
                byaw = -(an + 1.5708f);
                float flap = (float) Math.sin(time * 9f + i) * 0.5f;
                part(SPHERE, 0, 0, 0, 0.35f, 0.12f, 0.12f, 0.12f, 0.12f, 0.14f, 0f, 1f);
                part(SPHERE, 0, 0.1f + flap * 0.3f, 0.45f, 0.12f, 0.04f, 0.6f, 0.15f, 0.15f, 0.17f, 0f, 1f);
                part(SPHERE, 0, 0.1f - flap * 0.3f, -0.45f, 0.12f, 0.04f, 0.6f, 0.15f, 0.15f, 0.17f, 0f, 1f);
            }
        }
        // cordilheira distante (segue o jogador como um cenário de fundo)
        for (int i = 0; i < 16; i++) {
            float an = i * 0.3927f + hash1(i, 31) * 0.2f, rad = 190f + hash1(i, 32) * 45f;
            String mn = (i & 1) == 0 ? "mount1" : "mount3";
            if (mi(mn) < 0) break;
            float mh = 60f + hash1(i, 33) * 70f, tn = 0.75f + hash1(i, 34) * 0.25f;
            float zr = Terrain.world == 1 ? 1.15f : 1f;
            addM(mn, px + (float) Math.cos(an) * rad, -6f, pz + (float) Math.sin(an) * rad, hash1(i, 35) * 6.28f, mh,
                    tn * (Terrain.world == 2 ? 1.5f : 1f), tn * (Terrain.world == 1 ? 1.1f : 0.95f) * zr,
                    tn * (Terrain.world == 1 ? 1.2f : 0.9f), 0f);
        }
        // borboletas de dia, corujas à noite
        if (Terrain.world == 0 && dayF > 0.4f) {
            for (int i = 0; i < 8; i++) {
                float an = time * 0.3f + i * 0.8f, rad = 5f + 3f * i;
                float x = px + (float) Math.cos(an * 1.3f) * rad, z = pz + (float) Math.sin(an) * rad;
                addM("butterfly", x, Terrain.height(x, z) + 1.3f + 0.6f * (float) Math.sin(time * 2f + i), z,
                        an + 1.5f + 0.5f * (float) Math.sin(time * 9f + i), 0.45f,
                        1f, 0.6f + 0.4f * hash1(i, 40), 0.3f + 0.7f * hash1(i, 41), 0.25f);
            }
        } else if (dayF < 0.3f) {
            for (int i = 0; i < 3; i++) {
                float an = time * 0.22f + i * 2.1f, rad = 18f + 6f * i;
                float x = px + (float) Math.cos(an) * rad, z = pz + (float) Math.sin(an) * rad;
                addM("owl", x, Terrain.height(x, z) + 9f + (float) Math.sin(time + i), z, -an - 1.57f, 1.0f, 1f, 1f, 1f, 0.1f);
            }
        }
        // moedas girando sobre as ilhas flutuantes
        for (float[] is : isles) {
            if (Math.abs(is[0] - px) > 120f || Math.abs(is[2] - pz) > 120f) continue;
            for (int k = 0; k < 3; k++) {
                float an = time * 2f + k * 2.09f;
                op[G_COIN].add(is[0] + (float) Math.cos(an) * 1.6f, is[1] + 1.4f + 0.25f * (float) Math.sin(time * 3f + k),
                        is[2] + (float) Math.sin(an) * 1.6f, time * 3f, 0.7f, 0.7f, 0.7f, 1f, 1f, 1f, 0.6f, 1f);
            }
        }
    }

    private void drawHumanBase(float skinR, float skinG, float skinB, float shirtR, float shirtG, float shirtB,
                               float legR, float legG, float legB, float sw) {
        part(DISC, 0, 0.06f, 0, 0.7f, 1f, 0.7f, 0f, 0f, 0f, 0f, 0.35f);
        part(CYL, sw, 0f, 0.14f, 0.13f, 0.85f, 0.13f, legR, legG, legB, 0f, 1f);
        part(CYL, -sw, 0f, -0.14f, 0.13f, 0.85f, 0.13f, legR, legG, legB, 0f, 1f);
        part(CYL, 0, 0.8f, 0, 0.30f, 0.80f, 0.25f, shirtR, shirtG, shirtB, 0f, 1f);
        part(CYL, -sw, 0.82f, 0.38f, 0.08f, 0.65f, 0.08f, skinR, skinG, skinB, 0f, 1f);
        part(CYL, sw, 0.82f, -0.38f, 0.08f, 0.65f, 0.08f, skinR, skinG, skinB, 0f, 1f);
        part(SPHERE, 0, 1.78f, 0, 0.24f, 0.26f, 0.24f, skinR, skinG, skinB, 0f, 1f);
        part(SPHERE, 0.2f, 1.82f, 0.09f, 0.04f, 0.04f, 0.04f, 0.05f, 0.05f, 0.05f, 0f, 1f);
        part(SPHERE, 0.2f, 1.82f, -0.09f, 0.04f, 0.04f, 0.04f, 0.05f, 0.05f, 0.05f, 0f, 1f);
    }

    private void drawNpc(Npc n, float nx, float ny, float nz, Player p) {
        float dxn = n.tx - n.x, dyn = n.ty - n.y;
        boolean walk = Math.hypot(dxn, dyn) > 6f;
        Float prev = npcYaw.get(n);
        float want;
        if (walk) want = (float) Math.atan2(-dyn, dxn);
        else if (gs.nearNpc == n) want = (float) Math.atan2(-(p.y - n.y), p.x - n.x);
        else want = prev != null ? prev : 0f;
        npcYaw.put(n, want);
        float sw = walk ? (float) Math.sin(time * 6f + (n.name.length() * 1.7f)) * 0.22f : 0f;
        bx = nx; by = ny + (walk ? 0.04f * (float) Math.abs(Math.sin(time * 6f)) : 0f); bz = nz; bs = 1f;
        byaw = want;
        Rmb2 nc = r2(NPC_CH[n.type == Npc.ALDEAO ? 0 : n.type == Npc.MERCADOR ? 1 : n.type == Npc.GUARDA ? 2 : 3]);
        if (nc != null) {
            float hh = n.type == Npc.GUARDA ? 1.9f : n.type == Npc.ALDEAO ? 1.75f : n.type == Npc.MERCADOR ? 1.7f : 1.55f;
            part(DISC, 0, 0.06f, 0, 0.7f, 1f, 0.7f, 0f, 0f, 0f, 0f, 0.35f);
            int fr = walk ? 1 + ((int) (time * 8f + n.name.length())) % 6 : 0;
            nc.add(fr, nx, by, nz, byaw, hh, hh, hh, 1f, 1f, 1f, 0f, 1f);
            return;
        }
        switch (n.type) {
            case Npc.GUARDA:
                if (mi("robot") >= 0) {
                    part(DISC, 0, 0.06f, 0, 0.7f, 1f, 0.7f, 0f, 0f, 0f, 0f, 0.35f);
                    addM("robot", nx, by, nz, byaw, 2.0f, 1f, 1f, 1f, 0f);
                    part(CYL, 0.6f, 0f, 0.55f, 0.05f, 2.4f, 0.05f, 0.5f, 0.4f, 0.3f, 0f, 1f);
                    break;
                }
                // fallthrough
            case Npc.ALDEAO: // modelo Kenney
                if (mesh[G_CHAR] != null) {
                    boolean g = n.type == Npc.GUARDA;
                    float h = g ? 2.1f : 1.7f;
                    part(DISC, 0, 0.06f, 0, 0.7f, 1f, 0.7f, 0f, 0f, 0f, 0f, 0.35f);
                    op[G_CHAR].add(nx, by, nz, byaw, h, h, h, g ? 0.55f : 1f, g ? 0.7f : 1f, g ? 1.4f : 1f, 0f, 1f);
                    if (g) part(CYL, 0.5f, 0f, 0.55f, 0.05f, 2.2f, 0.05f, 0.5f, 0.4f, 0.3f, 0f, 1f); // lança
                    break;
                }
                drawHumanBase(0.9f, 0.72f, 0.58f, 0.3f, 0.5f, 0.3f, 0.3f, 0.25f, 0.2f, sw);
                break;
            case Npc.MERCADOR:
                drawHumanBase(0.85f, 0.65f, 0.5f, 0.75f, 0.25f, 0.2f, 0.25f, 0.22f, 0.3f, sw);
                part(CYL, 0, 1.95f, 0, 0.42f, 0.05f, 0.42f, 0.55f, 0.35f, 0.15f, 0f, 1f);
                part(CYL, 0, 1.98f, 0, 0.26f, 0.28f, 0.26f, 0.55f, 0.35f, 0.15f, 0f, 1f);
                part(CYL, -0.3f, 0.8f, -0.45f, 0.22f, 0.35f, 0.18f, 0.5f, 0.35f, 0.2f, 0f, 1f); // sacola
                part(G_COIN, 0.5f, 1.9f + 0.1f * (float) Math.sin(time * 2f), 0f, 0.5f, 0.5f, 0.5f, 1f, 1f, 1f, 0.6f, 1f);
                break;
            default: // anciã
                drawHumanBase(0.88f, 0.72f, 0.62f, 0.45f, 0.30f, 0.55f, 0.35f, 0.25f, 0.45f, sw * 0.5f);
                part(SPHERE, -0.05f, 1.86f, 0, 0.27f, 0.22f, 0.27f, 0.85f, 0.85f, 0.88f, 0f, 1f);
                part(SPHERE, -0.2f, 2.0f, 0, 0.12f, 0.12f, 0.12f, 0.85f, 0.85f, 0.88f, 0f, 1f);
                part(CYL, 0.5f, 0f, 0.5f, 0.04f, 1.5f, 0.04f, 0.45f, 0.3f, 0.15f, 0f, 1f); // cajado
                part(SPHERE, 0.5f, 1.55f, 0.5f, 0.1f, 0.1f, 0.1f, 0.6f, 0.9f, 1f, 1f, 1f);
                break;
        }
    }

    private void drawAnimal(Enemy e, float ex, float ey, float ez) {
        bx = ex; by = ey; bz = ez; bs = e.radius / 12f;
        if (e.wx != 0f || e.wy != 0f) yawMap.put(e, (float) Math.atan2(-e.wy, e.wx));
        if (yawMap.size() > 200) yawMap.clear();
        Float yw = yawMap.get(e);
        byaw = yw != null ? yw : 0f;
        boolean mv = e.wx != 0f || e.wy != 0f;
        float sw = mv ? (float) Math.sin(time * 9f + e.x) * 0.25f : 0f;
        part(DISC, 0, 0.06f, 0, 0.8f, 1f, 0.8f, 0f, 0f, 0f, 0f, 0.3f);
        String mn = e.kind == 10 ? "deer" : e.kind == 12 ? "pig" : e.kind == 13 ? "horse" : null;
        if (mn != null && mi(mn) >= 0) {
            float hgt = e.kind == 10 ? 1.7f : e.kind == 12 ? 0.85f : 1.7f;
            float bob2 = mv ? 0.06f * (float) Math.abs(Math.sin(time * 8f + e.x)) : 0f;
            addM(mn, ex, ey + bob2, ez, byaw, hgt, 1f, 1f, 1f, 0f);
            return;
        }
        if (e.kind == 10) { // cervo
            float r = 0.60f, g = 0.42f, b = 0.25f;
            part(SPHERE, 0, 1.15f, 0, 0.8f, 0.4f, 0.32f, r, g, b, 0f, 1f);
            part(CYL, 0.65f, 1.2f, 0, 0.14f, 0.75f, 0.14f, r, g, b, 0f, 1f);
            part(SPHERE, 0.9f, 1.95f, 0, 0.26f, 0.2f, 0.18f, r, g, b, 0f, 1f);
            part(CONE, 0.85f, 2.1f, 0.12f, 0.05f, 0.5f, 0.05f, 0.4f, 0.3f, 0.2f, 0f, 1f);
            part(CONE, 0.85f, 2.1f, -0.12f, 0.05f, 0.5f, 0.05f, 0.4f, 0.3f, 0.2f, 0f, 1f);
            part(CYL, 0.5f + sw, 0f, 0.15f, 0.06f, 0.95f, 0.06f, r * 0.8f, g * 0.8f, b * 0.8f, 0f, 1f);
            part(CYL, 0.5f - sw, 0f, -0.15f, 0.06f, 0.95f, 0.06f, r * 0.8f, g * 0.8f, b * 0.8f, 0f, 1f);
            part(CYL, -0.5f - sw, 0f, 0.15f, 0.06f, 0.95f, 0.06f, r * 0.8f, g * 0.8f, b * 0.8f, 0f, 1f);
            part(CYL, -0.5f + sw, 0f, -0.15f, 0.06f, 0.95f, 0.06f, r * 0.8f, g * 0.8f, b * 0.8f, 0f, 1f);
            part(SPHERE, -0.8f, 1.25f, 0, 0.14f, 0.12f, 0.12f, 0.95f, 0.95f, 0.9f, 0f, 1f);
        } else if (e.kind == 11) { // coelho
            float hop = mv ? 0.25f * (float) Math.abs(Math.sin(time * 9f + e.x)) : 0f;
            part(SPHERE, 0, 0.45f + hop, 0, 0.55f, 0.4f, 0.35f, 0.85f, 0.82f, 0.78f, 0f, 1f);
            part(SPHERE, 0.5f, 0.75f + hop, 0, 0.25f, 0.22f, 0.2f, 0.85f, 0.82f, 0.78f, 0f, 1f);
            part(CYL, 0.5f, 0.85f + hop, 0.1f, 0.06f, 0.55f, 0.04f, 0.9f, 0.85f, 0.85f, 0f, 1f);
            part(CYL, 0.5f, 0.85f + hop, -0.1f, 0.06f, 0.55f, 0.04f, 0.9f, 0.85f, 0.85f, 0f, 1f);
            part(SPHERE, -0.55f, 0.5f + hop, 0, 0.16f, 0.16f, 0.16f, 1f, 1f, 1f, 0f, 1f);
        } else { // raposa
            float r = 0.92f, g = 0.46f, b = 0.12f;
            part(SPHERE, 0, 0.75f, 0, 0.7f, 0.3f, 0.28f, r, g, b, 0f, 1f);
            part(SPHERE, 0.75f, 0.9f, 0, 0.28f, 0.22f, 0.2f, r, g, b, 0f, 1f);
            part(CONE, 0.75f, 1.05f, 0.12f, 0.07f, 0.28f, 0.07f, r * 0.8f, g * 0.7f, b, 0f, 1f);
            part(CONE, 0.75f, 1.05f, -0.12f, 0.07f, 0.28f, 0.07f, r * 0.8f, g * 0.7f, b, 0f, 1f);
            part(SPHERE, 1.0f, 0.88f, 0, 0.08f, 0.06f, 0.06f, 0.05f, 0.05f, 0.05f, 0f, 1f);
            part(CYL, 0.4f + sw, 0f, 0.12f, 0.06f, 0.7f, 0.06f, 0.25f, 0.15f, 0.1f, 0f, 1f);
            part(CYL, 0.4f - sw, 0f, -0.12f, 0.06f, 0.7f, 0.06f, 0.25f, 0.15f, 0.1f, 0f, 1f);
            part(CYL, -0.4f - sw, 0f, 0.12f, 0.06f, 0.7f, 0.06f, 0.25f, 0.15f, 0.1f, 0f, 1f);
            part(CYL, -0.4f + sw, 0f, -0.12f, 0.06f, 0.7f, 0.06f, 0.25f, 0.15f, 0.1f, 0f, 1f);
            part(SPHERE, -0.95f, 0.8f, 0, 0.45f, 0.2f, 0.18f, r, g, b, 0f, 1f);
            part(SPHERE, -1.3f, 0.8f, 0, 0.16f, 0.16f, 0.16f, 1f, 1f, 1f, 0f, 1f);
        }
    }

    private void drawPortals(Player p, float[] sc) {
        float pxm = GameStatePortalX() * K;
        if (gs.world < Worlds.COUNT - 1) portal(pxm, 0.45f, 0.65f, 1f, "Portal: " + Worlds.NAMES[gs.world + 1] + " (Nv "
                + Worlds.REQ_LEVEL[gs.world + 1] + ")", sc);
        if (gs.world > 0) portal(-pxm, 0.4f, 1f, 0.55f, "Portal: " + Worlds.NAMES[gs.world - 1], sc);
    }

    private static float GameStatePortalX() {
        return GameState.PORTAL_X;
    }

    private void portal(float x, float r, float g, float b, String label, float[] sc) {
        float y = Terrain.height(x, 0f);
        bx = x; by = y; bz = 0f; bs = 1f; byaw = 0f;
        part(CYL, 0, 0f, 2.1f, 0.35f, 4.4f, 0.35f, 0.35f, 0.33f, 0.38f, 0f, 1f);
        part(CYL, 0, 0f, -2.1f, 0.35f, 4.4f, 0.35f, 0.35f, 0.33f, 0.38f, 0f, 1f);
        part(CYL, 0, 4.2f, 0f, 0.35f, 0.35f, 2.6f, 0.35f, 0.33f, 0.38f, 0f, 1f);
        part(SPHERE, 0, 2.3f, 0, 0.08f, 2.0f, 1.9f, r, g, b, 1f, 0.45f + 0.1f * (float) Math.sin(time * 3f));
        for (int i = 0; i < 8; i++) {
            float an = time * 1.6f + i * 0.785f;
            part(SPHERE, 0.1f, 2.3f + (float) Math.sin(an) * 1.7f, (float) Math.cos(an) * 1.6f,
                    0.12f, 0.12f, 0.12f, r, g, b, 1f, 1f);
        }
        if (mesh[G_FLAG] != null) {
            op[G_FLAG].add(x, y + 4.4f, 2.1f, 0f, 1.8f, 1.8f, 1.8f, 1f, 1f, 1f, 0f, 1f);
            op[G_FLAG].add(x, y + 4.4f, -2.1f, 0f, 1.8f, 1.8f, 1.8f, 1f, 1f, 1f, 0f, 1f);
        }
        if (project(x, y + 5.5f, 0f, sc)) hud.labels.add(new GameView.Label(sc[0], sc[1], 0f, label, 0xFFFFFFFF));
    }

    // ------------------------------------------------------------------ desenho

    private void drawInst(Mesh m, float[] a, int n) {
        if (n == 0 || m == null) return;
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
        float th = (float) Math.tan(Math.toRadians(31.0));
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
        GLES30.glUniform3f(uLeafLoc, 1f, 1f, 1f);
        GLES30.glBindVertexArray(terrain.vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, terrain.inst);
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, terrain.count, GLES30.GL_UNSIGNED_SHORT, 0, 1);
        float[] lf = LEAF[Math.max(0, Math.min(2, Terrain.world))];
        for (int i = 0; i < NM; i++) {
            boolean leafy = leafyIdx(i);
            if (leafy) GLES30.glUniform3f(uLeafLoc, lf[0], lf[1], lf[2]);
            else GLES30.glUniform3f(uLeafLoc, 1f, 1f, 1f);
            drawInst(mesh[i], op[i].a, op[i].n);
        }
        GLES30.glUniform3f(uLeafLoc, 1f, 1f, 1f);
        drawRmb2(lf);

        // transparentes: água, sombras, auras, efeitos
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        Lst water = new Lst();
        float[] wc = WATERC[Math.max(0, Math.min(2, Terrain.world))];
        water.add(eye[0], 0f, eye[2], 0f, 600f, 1f, 600f, wc[0], wc[1], wc[2], wc[3], wc[4]);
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

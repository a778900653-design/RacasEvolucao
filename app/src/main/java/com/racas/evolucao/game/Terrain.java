package com.racas.evolucao.game;

/** Terreno procedural 3D (em metros), com paleta própria por mundo. Sem dependência de Android. */
public final class Terrain {
    public static final float K = 0.05f;
    public static final float RING_M = Zones.RING * K;
    /** Mundo atual (0..2); definido pelo renderizador. */
    public static int world;

    private static final float[] AMP = {5f, 10f, 7f, 36f, 18f};
    private static final float[] BIAS = {2f, 4f, 4f, 16f, 8f};
    private static final float[] RIDGE = {0f, 2f, 0f, 18f, 8f};
    private static final float[] AMP_MUL = {1f, 1.3f, 1.6f};
    private static final float[][][] COL = {
        {{0.30f, 0.52f, 0.20f}, {0.14f, 0.32f, 0.14f}, {0.80f, 0.66f, 0.38f}, {0.22f, 0.17f, 0.15f}, {0.16f, 0.10f, 0.26f}},
        {{0.92f, 0.95f, 0.98f}, {0.55f, 0.70f, 0.75f}, {0.62f, 0.80f, 0.90f}, {0.45f, 0.50f, 0.58f}, {0.30f, 0.28f, 0.45f}},
        {{0.55f, 0.30f, 0.22f}, {0.45f, 0.12f, 0.12f}, {0.75f, 0.40f, 0.15f}, {0.20f, 0.06f, 0.05f}, {0.40f, 0.08f, 0.20f}}};
    private static final float[][][] TINT = {
        {{0.70f, 0.80f, 0.93f}, {0.45f, 0.60f, 0.50f}, {0.90f, 0.75f, 0.50f}, {0.60f, 0.25f, 0.15f}, {0.25f, 0.12f, 0.35f}},
        {{0.80f, 0.90f, 1.00f}, {0.60f, 0.75f, 0.85f}, {0.70f, 0.85f, 0.95f}, {0.55f, 0.60f, 0.75f}, {0.35f, 0.30f, 0.55f}},
        {{0.90f, 0.55f, 0.40f}, {0.60f, 0.25f, 0.25f}, {0.95f, 0.60f, 0.30f}, {0.50f, 0.15f, 0.10f}, {0.50f, 0.10f, 0.25f}}};
    private static final float[][] SEABED = {{0.14f, 0.24f, 0.26f}, {0.55f, 0.70f, 0.80f}, {0.15f, 0.04f, 0.03f}};

    private Terrain() {}

    public static int hash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    public static float rand(int x, int z, int salt) {
        return (hash(x + salt * 7919, z - salt * 104729) & 0xFFFFFF) / 16777215f;
    }

    public static float sstep(float a, float b, float x) {
        float t = Math.min(1f, Math.max(0f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    private static float vnoise(float x, float z) {
        int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
        float fx = x - xi, fz = z - zi;
        float u = fx * fx * (3f - 2f * fx), v = fz * fz * (3f - 2f * fz);
        float a = (hash(xi, zi) & 0xFFFF) / 65535f, b = (hash(xi + 1, zi) & 0xFFFF) / 65535f;
        float c = (hash(xi, zi + 1) & 0xFFFF) / 65535f, d = (hash(xi + 1, zi + 1) & 0xFFFF) / 65535f;
        float top = a + (b - a) * u, bot = c + (d - c) * u;
        return top + (bot - top) * v;
    }

    private static float fbm(float x, float z) {
        float s = 0f, a = 1f, f = 1f, tot = 0f;
        for (int o = 0; o < 5; o++) {
            s += a * vnoise(x * f, z * f);
            tot += a;
            a *= 0.5f;
            f *= 2.03f;
        }
        return s / tot;
    }

    /** Posição contínua entre zonas, de 0 a 4. */
    public static float zoneT(float x, float z) {
        float r = (float) Math.sqrt(x * x + z * z);
        return Math.min(4f, Math.max(0f, r / RING_M - 0.5f));
    }

    public static int zoneAt(float x, float z) {
        return Math.min(Zones.COUNT - 1, (int) ((float) Math.sqrt(x * x + z * z) / RING_M));
    }

    public static float lerpZone(float[] v, float t) {
        int i = (int) t;
        if (i >= 4) return v[4];
        float f = t - i;
        f = f * f * (3f - 2f * f);
        return v[i] + (v[i + 1] - v[i]) * f;
    }

    public static float tintAt(float t, int ch) {
        int i = (int) t;
        if (i >= 4) return TINT[world][4][ch];
        float f = t - i;
        f = f * f * (3f - 2f * f);
        return TINT[world][i][ch] + (TINT[world][i + 1][ch] - TINT[world][i][ch]) * f;
    }

    public static float height(float x, float z) {
        float t = zoneT(x, z);
        float mul = AMP_MUL[world];
        float h = (fbm(x * 0.007f, z * 0.007f) - 0.5f) * 3f * lerpZone(AMP, t) * mul + lerpZone(BIAS, t);
        float rd = 1f - Math.abs(2f * vnoise(x * 0.012f + 50f, z * 0.012f) - 1f);
        h += rd * rd * lerpZone(RIDGE, t) * mul;
        h += (vnoise(x * 0.06f, z * 0.06f) - 0.5f) * 1.6f + (vnoise(x * 0.25f, z * 0.25f) - 0.5f) * 0.35f;
        float r = (float) Math.sqrt(x * x + z * z);
        float s = sstep(10f, 60f, r);
        return 1.2f + (h - 1.2f) * s;
    }

    /** Cor do terreno no ponto (zona, declive, margem de água, variação). */
    public static void color(float x, float z, float h, float ny, float[] out) {
        float t = zoneT(x, z);
        int i = Math.min(3, (int) t);
        float f = t >= 4f ? 1f : t - i;
        f = f * f * (3f - 2f * f);
        float v = 0.82f + 0.36f * vnoise(x * 0.35f, z * 0.35f);
        float[][] pal = COL[world];
        for (int k = 0; k < 3; k++) out[k] = (pal[i][k] + (pal[i + 1][k] - pal[i][k]) * f) * v;
        if (t < 1.6f && world == 0) {
            float sand = sstep(0.9f, 0.2f, h);
            out[0] += (0.78f - out[0]) * sand;
            out[1] += (0.68f - out[1]) * sand;
            out[2] += (0.42f - out[2]) * sand;
        }
        if (h < 0f) {
            out[0] = SEABED[world][0];
            out[1] = SEABED[world][1];
            out[2] = SEABED[world][2];
        }
        float rock = sstep(0.82f, 0.55f, ny);
        out[0] += (0.36f - out[0]) * rock;
        out[1] += (0.34f - out[1]) * rock;
        out[2] += (0.32f - out[2]) * rock;
    }
}

package com.racas.evolucao.game;

/**
 * Cálculo de dano. Usa a biblioteca nativa (C/C++) quando disponível e cai para uma
 * implementação Java idêntica caso contrário (ex.: em testes na JVM).
 */
public final class Native {
    private static boolean loaded;

    static {
        try {
            System.loadLibrary("racas");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    private Native() {}

    public static boolean isNative() {
        return loaded;
    }

    private static native int nativeDamage(double atk, double mult, double def, double crit, long seed);

    public static int damage(double atk, double mult, double def, double crit, long seed) {
        if (loaded) {
            try {
                return nativeDamage(atk, mult, def, crit, seed);
            } catch (Throwable t) {
                loaded = false;
            }
        }
        return javaDamage(atk, mult, def, crit, seed);
    }

    // xorshift64 — precisa ser idêntico a rng.c
    private static long next(long[] st) {
        long x = st[0];
        x ^= x << 13;
        x ^= x >>> 7;
        x ^= x << 17;
        st[0] = x;
        return x;
    }

    private static double unit(long[] st) {
        return (double) (next(st) >>> 11) * (1.0 / 9007199254740992.0);
    }

    public static int javaDamage(double atk, double mult, double def, double crit, long seed) {
        long[] st = {seed == 0L ? 0x9E3779B97F4A7C15L : seed};
        double variance = 0.9 + 0.2 * unit(st);
        double critMul = unit(st) < crit ? 2.0 : 1.0;
        double base = atk * mult * (100.0 / (100.0 + def)) * variance * critMul;
        return (int) Math.max(1.0, Math.floor(base));
    }
}

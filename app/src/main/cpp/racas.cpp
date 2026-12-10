#include <jni.h>
#include <cmath>
#include <cstdint>

#include "rng.h"

// Mesma fórmula de Native.javaDamage (Java). Mantenha as duas em sincronia.
static int compute_damage(double atk, double mult, double def, double crit, uint64_t seed) {
    uint64_t st = seed == 0 ? 0x9E3779B97F4A7C15ULL : seed;
    double variance = 0.9 + 0.2 * rng_unit(&st);
    double critMul = rng_unit(&st) < crit ? 2.0 : 1.0;
    double base = atk * mult * (100.0 / (100.0 + def)) * variance * critMul;
    double fl = std::floor(base);
    return (int)(fl < 1.0 ? 1.0 : fl);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_racas_evolucao_game_Native_nativeDamage(JNIEnv *, jclass, jdouble atk, jdouble mult,
                                                 jdouble def, jdouble crit, jlong seed) {
    return (jint)compute_damage(atk, mult, def, crit, (uint64_t)seed);
}

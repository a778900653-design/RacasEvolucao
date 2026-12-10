#ifndef RACAS_RNG_H
#define RACAS_RNG_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* xorshift64 */
uint64_t rng_next(uint64_t *state);
/* número em [0,1) */
double rng_unit(uint64_t *state);

#ifdef __cplusplus
}
#endif

#endif

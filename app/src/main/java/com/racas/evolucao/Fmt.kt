package com.racas.evolucao

/** Formatação de números grandes para o HUD (ex.: 1.5k, 2.3M). */
object Fmt {
    @JvmStatic
    fun compact(n: Long): String = when {
        n >= 1_000_000L -> String.format("%.1fM", n / 1_000_000.0)
        n >= 1_000L -> String.format("%.1fk", n / 1_000.0)
        else -> n.toString()
    }
}

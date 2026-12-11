package com.racas.evolucao.game;

/** Entrada do jogador, preenchida pela interface (toque) ou por um bot nos testes. */
public final class Input {
    /** Direção de movimento, de -1 a 1. */
    public float mx, my;
    /** Ataque básico (mantido pressionado). */
    public boolean attack;
    /** Skills Z X C V (pressionadas; o jogo consome o flag). */
    public final boolean[] skill = new boolean[4];
    /** Despertar V4 (consumido). */
    public boolean awaken;
    /** Pulo e falar com NPC (consumidos). */
    public boolean jump, talk;
}

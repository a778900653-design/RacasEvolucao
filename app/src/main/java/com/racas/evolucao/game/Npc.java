package com.racas.evolucao.game;

/** NPC humano pacífico da vila (anda perto de casa e conversa quando o jogador chega perto). */
public final class Npc {
    public static final int ALDEAO = 0, MERCADOR = 1, GUARDA = 2, ANCIA = 3;

    public final int type;
    public final String name;
    public float x, y, tx, ty, wait;
    final float homeX, homeY;

    public Npc(int type, String name, float x, float y) {
        this.type = type;
        this.name = name;
        this.x = x;
        this.y = y;
        this.homeX = x;
        this.homeY = y;
        this.tx = x;
        this.ty = y;
    }
}

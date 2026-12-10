package com.racas.evolucao.game;

/** Efeito visual simples: anel que se expande e some. */
public final class Fx {
    public float x, y, radius, maxRadius, life, maxLife;
    public int color;

    public Fx(float x, float y, float maxRadius, float life, int color) {
        this.x = x;
        this.y = y;
        this.maxRadius = maxRadius;
        this.life = life;
        this.maxLife = life;
        this.color = color;
    }
}

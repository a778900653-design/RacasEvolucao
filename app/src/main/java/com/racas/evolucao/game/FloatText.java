package com.racas.evolucao.game;

/** Número de dano / ganho que sobe e some. */
public final class FloatText {
    public float x, y, life;
    public final String text;
    public final int color;

    public FloatText(float x, float y, String text, int color) {
        this.x = x;
        this.y = y;
        this.text = text;
        this.color = color;
        this.life = 0.9f;
    }
}

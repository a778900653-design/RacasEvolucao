package com.racas.evolucao.game;

import java.util.ArrayList;

public final class Projectile {
    public float x, y, vx, vy, life, radius, power;
    public int pierce, color;
    final ArrayList<Enemy> hit = new ArrayList<>();

    public Projectile(float x, float y, float vx, float vy, float power, int pierce, int color) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.power = power;
        this.pierce = pierce;
        this.color = color;
        this.life = 1.3f;
        this.radius = 14f;
    }
}

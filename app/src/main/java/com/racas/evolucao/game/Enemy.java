package com.racas.evolucao.game;

public final class Enemy {
    public final String name;
    public final int zone, level;
    public final boolean boss;
    public float x, y, hp, maxHp, atk, def, speed, radius, atkCd;
    public long xp, gold;
    public boolean dead;
    float wanderT, wx, wy;

    public Enemy(int zone, int level, boolean boss, float x, float y) {
        this.zone = zone;
        this.level = level;
        this.boss = boss;
        this.x = x;
        this.y = y;
        this.name = boss ? Zones.BOSS[zone] : Zones.ENEMY[zone];
        float hp0 = 20f + 14f * level;
        atk = 4f + 2.2f * level;
        def = 0.8f * level;
        speed = 70f + 8f * zone;
        radius = 16f;
        xp = 8 + 4L * level;
        gold = 3 + level;
        if (boss) {
            hp0 *= 10f;
            atk *= 1.6f;
            def *= 1.3f;
            speed *= 0.9f;
            radius = 34f;
            xp *= 8;
            gold *= 10;
        }
        maxHp = hp0;
        hp = hp0;
    }
}

package com.racas.evolucao.game;

public final class Enemy {
    public final String name;
    public final int zone, level;
    public final boolean boss;
    /** 0 = monstro da zona; 10 cervo, 11 coelho, 12 raposa (animais pacíficos, caçáveis). */
    public int kind;
    public boolean peaceful;
    public float x, y, hp, maxHp, atk, def, speed, radius, atkCd;
    public long xp, gold;
    public boolean dead;
    public float wanderT, wx, wy;

    public Enemy(int zone, int level, boolean boss, float x, float y, int world) {
        this.zone = zone;
        this.level = level;
        this.boss = boss;
        this.x = x;
        this.y = y;
        this.name = boss ? Worlds.BOSS[world][zone] : Worlds.ENEMY[world][zone];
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

    private Enemy(int kind, float x, float y, int level) {
        this.kind = kind;
        this.peaceful = true;
        this.zone = 0;
        this.level = level;
        this.boss = false;
        this.x = x;
        this.y = y;
        this.name = kind == 10 ? "Cervo" : kind == 11 ? "Coelho" : kind == 12 ? "Porco" : "Cavalo";
        float base = kind == 10 ? 40f : kind == 11 ? 10f : kind == 12 ? 25f : 60f;
        maxHp = base + level;
        hp = maxHp;
        atk = 0f;
        def = 0f;
        speed = kind == 11 ? 150f : kind == 13 ? 175f : 130f;
        radius = kind == 10 ? 18f : kind == 11 ? 9f : kind == 12 ? 12f : 20f;
        xp = 4 + level / 2;
        gold = 2 + level / 5;
    }

    public static Enemy animal(int kind, float x, float y, int level) {
        return new Enemy(kind, x, y, level);
    }
}

package com.racas.evolucao.game;

public final class Player {
    public static final int MAX_LEVEL = 100;
    /** Multiplicador de atributos por estágio (índice = estágio 1..4). */
    public static final float[] STAGE_MUL = {0f, 1f, 1.25f, 1.6f, 2.2f};

    public Race race;
    public int stage = 1, level = 1, kills, bossKills;
    public long xp, gold;
    public float x, y, hp, faceX = 1f, faceY = 0f;
    public final float[] cd = new float[4];
    public float atkCd, buffTime, atkBuff = 1f, shieldTime, shieldAmt, invuln;
    public float awakenCharge, awakenTime;
    /** Pulo: altura (m) e velocidade vertical (m/s). */
    public float jumpY, jumpV;

    public boolean hasRace() {
        return race != null;
    }

    /** Intensidade das passivas: cresce a cada evolução (1.0, 1.5, 2.0, 2.5). */
    public float scale() {
        return 1f + 0.5f * (stage - 1);
    }

    public boolean awakened() {
        return awakenTime > 0f;
    }

    public float maxHp() {
        return (100f + 18f * level) * race.hpMul * STAGE_MUL[stage];
    }

    public float atk() {
        float a = (10f + 3f * level) * race.atkMul * STAGE_MUL[stage];
        if (buffTime > 0f) a *= atkBuff;
        if (awakened()) a *= 2f;
        if (race.id == Race.AVAREZA) {
            a *= 1f + Math.min(0.30f, gold / 1000f * 0.01f) * scale();
        }
        return a;
    }

    public float def() {
        return (2f + 1.2f * level) * race.defMul * STAGE_MUL[stage];
    }

    public float speed() {
        float s = 170f * race.spdMul;
        if (awakened()) s *= 1.3f;
        return s;
    }

    public long xpToNext() {
        return (long) (70.0 * Math.pow(level, 1.55));
    }

    public boolean skillUnlocked(int i) {
        return race.skills[i].unlock <= stage;
    }
}

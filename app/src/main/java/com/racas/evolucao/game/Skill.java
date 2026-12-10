package com.racas.evolucao.game;

/** Uma habilidade de raça. Quatro tipos: projétil, área, investida e buff/cura. */
public final class Skill {
    public static final int PROJECTILE = 0, AOE = 1, DASH = 2, BUFF = 3;

    public final String name;
    public final int type;
    /** Multiplicador de dano (antes do bônus do estágio). */
    public final float power;
    public final float cooldown;
    /** Projétil: quantos inimigos atravessa. Área: raio. */
    public final float range;
    /** Buff: fração da vida máxima curada. */
    public final float heal;
    /** Buff: multiplicador de ataque durante a duração. */
    public final float atkBuff;
    /** Buff: redução de dano recebido (0..1) durante a duração. */
    public final float shield;
    public final float duration;
    /** Estágio (V1..V4) em que a skill é liberada. */
    public final int unlock;

    private Skill(String name, int type, float power, float cooldown, float range,
                  float heal, float atkBuff, float shield, float duration, int unlock) {
        this.name = name;
        this.type = type;
        this.power = power;
        this.cooldown = cooldown;
        this.range = range;
        this.heal = heal;
        this.atkBuff = atkBuff;
        this.shield = shield;
        this.duration = duration;
        this.unlock = unlock;
    }

    public static Skill proj(String name, float power, float cd, int pierce, int unlock) {
        return new Skill(name, PROJECTILE, power, cd, pierce, 0f, 1f, 0f, 0f, unlock);
    }

    public static Skill aoe(String name, float power, float cd, float radius, int unlock) {
        return new Skill(name, AOE, power, cd, radius, 0f, 1f, 0f, 0f, unlock);
    }

    public static Skill dash(String name, float power, float cd, int unlock) {
        return new Skill(name, DASH, power, cd, 0f, 0f, 1f, 0f, 0f, unlock);
    }

    public static Skill buff(String name, float cd, float heal, float atkBuff, float shield,
                             float duration, int unlock) {
        return new Skill(name, BUFF, 0f, cd, 0f, heal, atkBuff, shield, duration, unlock);
    }

    public String typeName() {
        switch (type) {
            case PROJECTILE: return "Projétil";
            case AOE: return "Área";
            case DASH: return "Investida";
            default: return "Buff";
        }
    }
}

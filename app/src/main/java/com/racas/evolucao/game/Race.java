package com.racas.evolucao.game;

/** As raças jogáveis. Cada uma tem multiplicadores, passiva, 4 skills e 4 estágios de evolução. */
public final class Race {
    public static final int HUMANO = 0, AVAREZA = 1, DIAMANTE = 2, TRITAO = 3,
            ANJO = 4, CYBORGUE = 5, DEMONIO = 6;

    public final int id;
    public final String name, tagline, passive;
    public final int color;
    public final float hpMul, atkMul, defMul, spdMul;
    public final String[] stageNames;
    public final Skill[] skills;

    public static final Race[] ALL = build();

    private Race(int id, String name, String tagline, String passive, int color,
                 float hp, float atk, float def, float spd, String[] stageNames, Skill[] skills) {
        this.id = id;
        this.name = name;
        this.tagline = tagline;
        this.passive = passive;
        this.color = color;
        this.hpMul = hp;
        this.atkMul = atk;
        this.defMul = def;
        this.spdMul = spd;
        this.stageNames = stageNames;
        this.skills = skills;
    }

    public static Race byId(int id) {
        return ALL[Math.max(0, Math.min(ALL.length - 1, id))];
    }

    private static Skill[] kit(Skill proj, Skill aoe, Skill dash, Skill buff) {
        return new Skill[]{proj, aoe, dash, buff};
    }

    private static Race[] build() {
        return new Race[]{
            new Race(HUMANO, "Humano", "Equilibrado e adaptável.",
                "+15% XP ganho",
                0xFFE8C9A0, 1.00f, 1.00f, 1.00f, 1.00f,
                new String[]{"Humano", "Humano Treinado", "Humano Mestre", "Humano Ascendido"},
                kit(Skill.proj("Golpe de Vento", 1.6f, 1.5f, 1, 1),
                    Skill.aoe("Onda de Vontade", 2.0f, 5.0f, 130f, 1),
                    Skill.dash("Investida", 2.4f, 6.0f, 2),
                    Skill.buff("Punho de Aço", 14f, 0.15f, 1.3f, 0f, 6f, 3))),

            new Race(AVAREZA, "Avareza", "Quanto mais ouro, mais poder.",
                "+50% ouro; ataque cresce com o ouro",
                0xFFFFC832, 0.95f, 1.10f, 0.90f, 1.00f,
                new String[]{"Avareza Faminta", "Avareza Dourada", "Avareza Insaciável", "Rei do Ouro"},
                kit(Skill.proj("Moeda Cortante", 1.7f, 1.4f, 2, 1),
                    Skill.aoe("Chuva de Ouro", 2.2f, 5.5f, 140f, 1),
                    Skill.dash("Saque Relâmpago", 2.5f, 6.5f, 2),
                    Skill.buff("Cofre Blindado", 15f, 0.10f, 1.2f, 0.5f, 6f, 3))),

            new Race(DIAMANTE, "Diamante", "Muralha cristalina que reflete dano.",
                "-20% dano recebido; reflete 15% do dano",
                0xFF6FE8FF, 1.25f, 0.90f, 1.50f, 0.90f,
                new String[]{"Diamante Bruto", "Diamante Lapidado", "Diamante Puro", "Diamante Eterno"},
                kit(Skill.proj("Estilhaço", 1.5f, 1.5f, 3, 1),
                    Skill.aoe("Prisma Explosivo", 2.1f, 5.5f, 150f, 1),
                    Skill.dash("Corte Cristalino", 2.3f, 6.0f, 2),
                    Skill.buff("Pele de Diamante", 16f, 0.10f, 1.0f, 0.6f, 8f, 3))),

            new Race(TRITAO, "Tritão", "Filho das marés, regenera sem parar.",
                "Regenera 1% da vida por segundo",
                0xFF3C8CFF, 1.10f, 1.00f, 1.00f, 1.05f,
                new String[]{"Tritão Raso", "Tritão das Marés", "Tritão Abissal", "Tritão Leviatã"},
                kit(Skill.proj("Jato d'Água", 1.6f, 1.3f, 2, 1),
                    Skill.aoe("Maremoto", 2.3f, 6.0f, 160f, 1),
                    Skill.dash("Mergulho", 2.2f, 5.5f, 2),
                    Skill.buff("Maré Vital", 14f, 0.35f, 1.1f, 0f, 5f, 3))),

            new Race(ANJO, "Anjo", "Veloz, abençoa e cura.",
                "+30% de cura nas skills; muito veloz",
                0xFFFFFFFF, 0.90f, 1.00f, 0.90f, 1.20f,
                new String[]{"Anjo Noviço", "Anjo Alado", "Arcanjo", "Serafim"},
                kit(Skill.proj("Lança de Luz", 1.7f, 1.4f, 2, 1),
                    Skill.aoe("Julgamento", 2.4f, 6.0f, 150f, 1),
                    Skill.dash("Voo Celeste", 2.0f, 5.0f, 2),
                    Skill.buff("Bênção", 14f, 0.40f, 1.2f, 0.2f, 6f, 3))),

            new Race(CYBORGUE, "Cyborgue", "Tecnologia letal e críticos.",
                "+10% de chance de crítico",
                0xFF9AA5B1, 1.00f, 1.20f, 1.10f, 0.95f,
                new String[]{"Cyborgue Beta", "Cyborgue Mk2", "Cyborgue Mk3", "Cyborgue Ômega"},
                kit(Skill.proj("Laser", 1.9f, 1.2f, 4, 1),
                    Skill.aoe("Míssil em Cacho", 2.5f, 6.0f, 140f, 1),
                    Skill.dash("Propulsor", 2.2f, 5.5f, 2),
                    Skill.buff("Overdrive", 15f, 0.05f, 1.6f, 0f, 7f, 3))),

            new Race(DEMONIO, "Demônio", "Poder sombrio que rouba vida.",
                "Rouba 8% do dano causado como vida",
                0xFFD2323C, 1.00f, 1.25f, 0.80f, 1.05f,
                new String[]{"Demônio Menor", "Demônio Ardente", "Lorde Demônio", "Rei Demônio"},
                kit(Skill.proj("Bola Sombria", 1.8f, 1.4f, 2, 1),
                    Skill.aoe("Inferno", 2.6f, 6.0f, 150f, 1),
                    Skill.dash("Passo Sombrio", 2.4f, 5.5f, 2),
                    Skill.buff("Pacto Sangrento", 16f, 0.10f, 1.5f, 0f, 7f, 3)))
        };
    }
}

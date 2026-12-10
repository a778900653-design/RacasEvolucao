package com.racas.evolucao.game;

/** O mundo é dividido em 5 anéis concêntricos (zonas) a partir do centro. */
public final class Zones {
    public static final int COUNT = 5;
    public static final float RING = 3000f;

    public static final String[] NAMES = {
        "Planície Verde", "Floresta Sombria", "Deserto Ardente", "Vulcão Rubro", "Abismo Eterno"
    };
    public static final String[] ENEMY = {
        "Slime", "Lobo", "Escorpião", "Golem de Lava", "Sombra"
    };
    public static final String[] BOSS = {
        "Rei Slime", "Alfa da Matilha", "Faraó Escorpião", "Titã de Magma", "Senhor do Abismo"
    };
    public static final int[] BG = {
        0xFF2E5E2E, 0xFF1F3B2A, 0xFF8A6A2F, 0xFF5A1F1A, 0xFF1A1030
    };
    public static final int[] ENEMY_COLOR = {
        0xFF7CE06B, 0xFF9AA0A6, 0xFFE0B040, 0xFFFF7A2E, 0xFFB06BFF
    };

    private Zones() {}

    public static int at(float x, float y) {
        float d = (float) Math.sqrt(x * x + y * y);
        return Math.min(COUNT - 1, (int) (d / RING));
    }
}

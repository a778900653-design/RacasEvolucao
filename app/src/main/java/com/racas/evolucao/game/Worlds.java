package com.racas.evolucao.game;

/** Dados dos mundos (como os "mares" de Blox Fruits): cada um tem zonas, inimigos e nível próprios. */
public final class Worlds {
    public static final int COUNT = 3;
    public static final String[] NAMES = {"Ilha Esmeralda", "Reino Gelado", "Terras Rubras"};
    /** Soma ao nível dos inimigos. */
    public static final int[] LEVEL_OFFSET = {0, 30, 60};
    /** Nível mínimo para entrar no mundo. */
    public static final int[] REQ_LEVEL = {0, 40, 75};
    public static final String[][] ZONE = {
        {"Planície Verde", "Floresta Sombria", "Deserto Ardente", "Vulcão Rubro", "Abismo Eterno"},
        {"Tundra Branca", "Floresta Congelada", "Lago de Gelo", "Montanha Gélida", "Cratera Polar"},
        {"Campos de Cinza", "Selva Carmesim", "Dunas de Brasa", "Rio de Magma", "Coração Rubro"}};
    public static final String[][] ENEMY = {
        {"Slime", "Lobo", "Escorpião", "Golem de Lava", "Sombra"},
        {"Slime Gelado", "Lobo Branco", "Yeti", "Golem de Gelo", "Espectro Polar"},
        {"Slime de Brasa", "Hiena Rubra", "Aranha de Fogo", "Golem Magmático", "Demônio Menor"}};
    public static final String[][] BOSS = {
        {"Rei Slime", "Alfa da Matilha", "Faraó Escorpião", "Titã de Magma", "Senhor do Abismo"},
        {"Rei do Gelo", "Alfa Polar", "Yeti Ancião", "Titã Glacial", "Imperatriz da Neve"},
        {"Rei Brasa", "Alfa Carmesim", "Rainha Aranha", "Titã Rubro", "Lorde do Inferno"}};

    private Worlds() {}
}

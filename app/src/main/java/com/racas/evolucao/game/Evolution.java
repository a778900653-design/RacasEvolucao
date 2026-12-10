package com.racas.evolucao.game;

import java.util.ArrayList;

/** Regras para evoluir a raça de V1 até V4 (Despertar). */
public final class Evolution {
    public static final int MAX_STAGE = 4;

    // índice = estágio alvo (2..4)
    private static final int[] LEVEL = {0, 0, 10, 25, 40};
    private static final int[] KILLS = {0, 0, 60, 300, 900};
    private static final int[] BOSSES = {0, 0, 0, 2, 5};
    private static final long[] GOLD = {0, 0, 800, 5000, 30000};

    private Evolution() {}

    public static int reqLevel(int target) { return LEVEL[target]; }
    public static int reqKills(int target) { return KILLS[target]; }
    public static int reqBosses(int target) { return BOSSES[target]; }
    public static long reqGold(int target) { return GOLD[target]; }

    public static boolean canEvolve(Player p) {
        if (!p.hasRace() || p.stage >= MAX_STAGE) return false;
        int t = p.stage + 1;
        return p.level >= LEVEL[t] && p.kills >= KILLS[t] && p.bossKills >= BOSSES[t] && p.gold >= GOLD[t];
    }

    private static String mark(boolean ok) {
        return ok ? "[v] " : "[ ] ";
    }

    public static String[] describe(Player p) {
        if (p.stage >= MAX_STAGE) {
            return new String[]{"Estágio máximo: " + p.race.stageNames[p.stage - 1],
                    "Despertar V4 liberado: encha a barra e use o botão D."};
        }
        int t = p.stage + 1;
        ArrayList<String> l = new ArrayList<>();
        l.add("Próximo: V" + t + " - " + p.race.stageNames[t - 1]);
        l.add(mark(p.level >= LEVEL[t]) + "Nível " + p.level + "/" + LEVEL[t]);
        l.add(mark(p.kills >= KILLS[t]) + "Inimigos derrotados " + p.kills + "/" + KILLS[t]);
        if (BOSSES[t] > 0) {
            l.add(mark(p.bossKills >= BOSSES[t]) + "Chefes derrotados " + p.bossKills + "/" + BOSSES[t]);
        }
        l.add(mark(p.gold >= GOLD[t]) + "Ouro " + p.gold + "/" + GOLD[t]);
        return l.toArray(new String[0]);
    }
}

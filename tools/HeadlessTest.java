import com.racas.evolucao.game.*;

import java.util.Random;

/**
 * Teste sem Android: confere a ponte nativa (se carregada) e simula um bot jogando cada raça,
 * para validar regras, balanceamento e evolução.
 *
 * Uso: tools/run_tests.sh
 */
public class HeadlessTest {
    public static void main(String[] args) {
        int minutes = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        parity();
        for (Race r : Race.ALL) simulate(r.id, minutes);
        saveLoad();
        phase2();
        System.out.println("TUDO OK");
    }

    static void parity() {
        Random rnd = new Random(7);
        int bad = 0, n = 200000;
        for (int i = 0; i < n; i++) {
            double atk = 5 + rnd.nextDouble() * 500, mult = 0.5 + rnd.nextDouble() * 4;
            double def = rnd.nextDouble() * 300, crit = rnd.nextDouble() * 0.5;
            long seed = rnd.nextLong();
            if (i % 1000 == 0) seed = 0;
            if (Native.damage(atk, mult, def, crit, seed) != Native.javaDamage(atk, mult, def, crit, seed)) bad++;
        }
        System.out.println("Native carregada: " + Native.isNative() + " | divergências Java x nativo: " + bad + "/" + n);
        if (bad > 0) throw new AssertionError("Java e nativo divergem");
    }

    static void saveLoad() {
        GameState a = new GameState(1);
        a.chooseRace(Race.DIAMANTE);
        a.p.level = 12; a.p.gold = 777; a.p.kills = 55; a.p.stage = 2;
        GameState b = new GameState(2);
        if (!b.load(a.save())) throw new AssertionError("load falhou");
        if (b.p.race.id != Race.DIAMANTE || b.p.level != 12 || b.p.gold != 777 || b.p.stage != 2)
            throw new AssertionError("save/load inconsistente: " + b.save());
        if (b.load("lixo") ) throw new AssertionError("load aceitou lixo");
        System.out.println("Save/load OK: " + b.save());
    }

    static void phase2() {
        GameState g = new GameState(5);
        g.chooseRace(Race.HUMANO);
        Input in = new Input();
        in.jump = true;
        g.update(0.016f, in);
        if (g.p.jumpY <= 0f) throw new AssertionError("pulo não saiu do chão");
        for (int i = 0; i < 60; i++) g.update(0.016f, in);
        if (g.p.jumpY != 0f) throw new AssertionError("pulo não terminou");
        if (g.npcs.size() != 4) throw new AssertionError("vila vazia");
        Npc n = g.npcs.get(0);
        g.p.x = n.x;
        g.p.y = n.y;
        in.talk = true;
        g.update(0.016f, in);
        if (g.dialogTime <= 0f || g.nearNpc == null) throw new AssertionError("NPC não falou");
        g.p.level = 45;
        g.p.x = GameState.PORTAL_X;
        g.p.y = 0f;
        g.update(0.016f, in);
        if (g.world != 1) throw new AssertionError("portal não funcionou");
        g.p.x = -GameState.PORTAL_X;
        g.p.y = 0f;
        g.update(0.016f, in);
        if (g.world != 0) throw new AssertionError("portal de volta falhou");
        for (int i = 0; i < 1200; i++) g.update(0.033f, in);
        int animals = 0;
        for (Enemy e : g.enemies) if (e.peaceful) animals++;
        GameState h = new GameState(9);
        if (!h.load(g.save())) throw new AssertionError("load falhou");
        System.out.println("Fase 2 OK: pulo, NPCs, portais; animais na tela: " + animals + " | save: " + g.save());
    }

    static void simulate(int raceId, int minutes) {
        GameState gs = new GameState(100 + raceId);
        gs.chooseRace(raceId);
        Input in = new Input();
        Player p = gs.p;
        float dt = 1f / 30f;
        int steps = minutes * 60 * 30;
        StringBuilder log = new StringBuilder();
        int[] stageAtMinute = new int[minutes + 1];
        int evoMin2 = -1, evoMin3 = -1, evoMin4 = -1;
        for (int s = 0; s < steps; s++) {
            int tz = Math.min(4, (p.level - 1) / 10);
            int zone = Zones.at(p.x, p.y);
            Enemy t = null;
            float bd = 1e9f;
            for (Enemy e : gs.enemies) {
                if (e.dead) continue;
                float d = (float) Math.hypot(e.x - p.x, e.y - p.y);
                if (d < bd) { bd = d; t = e; }
            }
            float tx, ty;
            if (zone != tz) {
                float r = tz * Zones.RING + Zones.RING / 2f;
                tx = (float) Math.cos(0.7) * r;
                ty = (float) Math.sin(0.7) * r;
            } else if (t != null && bd < 600f) {
                tx = t.x; ty = t.y;
            } else {
                float r = tz * Zones.RING + Zones.RING / 2f;
                tx = (float) Math.cos(0.7) * r;
                ty = (float) Math.sin(0.7) * r;
            }
            float dx = tx - p.x, dy = ty - p.y;
            float dl = (float) Math.hypot(dx, dy);
            if (dl > 40f) { in.mx = dx / dl; in.my = dy / dl; } else { in.mx = 0; in.my = 0; }
            in.attack = true;
            boolean near = t != null && bd < 220f;
            if (near) { in.skill[0] = true; in.skill[1] = true; in.skill[2] = bd > 120f; }
            if (p.hp < p.maxHp() * 0.6f) in.skill[3] = true;
            if (near) in.awaken = true;
            gs.update(dt, in);
            if (Evolution.canEvolve(p)) {
                gs.evolve();
                int m = s / 1800;
                if (p.stage == 2) evoMin2 = m;
                if (p.stage == 3) evoMin3 = m;
                if (p.stage == 4) evoMin4 = m;
            }
            if (s % (5 * 60 * 30) == 0 && s > 0) {
                log.append(String.format("   t=%2dmin Nv%2d V%d zona=%d abates=%d chefes=%d ouro=%d mortes=%d%n",
                        s / 1800, p.level, p.stage, Zones.at(p.x, p.y), p.kills, p.bossKills, p.gold, gs.deaths));
            }
            if (Float.isNaN(p.hp) || Float.isNaN(p.x)) throw new AssertionError("NaN no estado");
        }
        System.out.printf("%-9s -> Nv%2d V%d abates=%d chefes=%d ouro=%d mortes=%d | evoluiu V2@%dmin V3@%dmin V4@%dmin%n",
                p.race.name, p.level, p.stage, p.kills, p.bossKills, p.gold, gs.deaths, evoMin2, evoMin3, evoMin4);
        System.out.print(log);
    }
}

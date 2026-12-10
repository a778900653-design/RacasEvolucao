package com.racas.evolucao.game;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/** Todo o estado e as regras do jogo. Não usa nenhuma classe do Android. */
public final class GameState {
    public static final float WORLD_R = 15000f;
    public static final float PLAYER_R = 18f;
    public static final int RACE_CHANGE_COST = 2000;
    public static final int MAX_ENEMIES = 14;
    private static final float[] STAGE_POWER = {0f, 1f, 1.3f, 1.7f, 2.4f};

    public final Player p = new Player();
    public final ArrayList<Enemy> enemies = new ArrayList<>();
    public final ArrayList<Projectile> shots = new ArrayList<>();
    public final ArrayList<Fx> fx = new ArrayList<>();
    public final ArrayList<FloatText> texts = new ArrayList<>();
    public Enemy boss;
    public int deaths;
    public float time;
    public String toast = "";
    public float toastTime;

    private final int[] zoneKills = new int[Zones.COUNT];
    private final Random rnd;
    private long seedState;
    private float spawnTimer;

    public GameState(long seed) {
        rnd = new Random(seed);
        seedState = seed * 2654435761L + 1L;
    }

    // ------------------------------------------------------------------ utilidades

    private static float len(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    private long nextSeed() {
        seedState = seedState * 6364136223846793005L + 1442695040888963407L;
        return seedState ^ (seedState >>> 29);
    }

    public void toast(String s) {
        toast = s;
        toastTime = 2.5f;
    }

    private void text(float x, float y, String s, int color) {
        texts.add(new FloatText(x, y, s, color));
    }

    private void ring(float x, float y, float r, float life, int color) {
        fx.add(new Fx(x, y, r, life, color));
    }

    // ------------------------------------------------------------------ raça e evolução

    /** Escolhe a raça. A primeira escolha é grátis; trocar depois custa ouro e volta para V1. */
    public boolean chooseRace(int id) {
        if (id < 0 || id >= Race.ALL.length) return false;
        if (p.hasRace()) {
            if (p.race.id == id) return false;
            if (p.gold < RACE_CHANGE_COST) {
                toast("Ouro insuficiente (" + RACE_CHANGE_COST + ")");
                return false;
            }
            p.gold -= RACE_CHANGE_COST;
        }
        p.race = Race.ALL[id];
        p.stage = 1;
        p.hp = p.maxHp();
        for (int i = 0; i < 4; i++) p.cd[i] = 0f;
        p.buffTime = 0f;
        p.shieldTime = 0f;
        p.awakenCharge = 0f;
        p.awakenTime = 0f;
        enemies.clear();
        shots.clear();
        boss = null;
        toast("Raça: " + p.race.name);
        return true;
    }

    public boolean evolve() {
        if (!Evolution.canEvolve(p)) return false;
        int t = p.stage + 1;
        p.gold -= Evolution.reqGold(t);
        p.stage = t;
        p.hp = p.maxHp();
        toast("EVOLUÇÃO! " + p.race.stageNames[t - 1]);
        ring(p.x, p.y, 260f, 1.0f, p.race.color);
        return true;
    }

    // ------------------------------------------------------------------ atualização

    public void update(float dt, Input in) {
        if (!p.hasRace()) return;
        time += dt;
        if (toastTime > 0f) toastTime -= dt;

        updatePlayer(dt, in);
        handleSkills(in);
        handleBasicAttack(in);
        spawnLogic(dt);
        updateEnemies(dt);
        updateShots(dt);
        updateEffects(dt);

        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            Enemy e = it.next();
            if (e.dead) {
                it.remove();
            } else if (len(e.x - p.x, e.y - p.y) > (e.boss ? 1600f : 1300f)) {
                if (e.boss) {
                    boss = null;
                    zoneKills[e.zone] = 15;
                }
                it.remove();
            }
        }

        if (p.hp <= 0f) die();
    }

    private void updatePlayer(float dt, Input in) {
        float mx = in.mx, my = in.my;
        float m = len(mx, my);
        if (m > 1f) {
            mx /= m;
            my /= m;
            m = 1f;
        }
        if (m > 0.1f) {
            p.faceX = mx / m;
            p.faceY = my / m;
        }
        float sp = p.speed();
        p.x += mx * sp * dt;
        p.y += my * sp * dt;
        float r = len(p.x, p.y);
        if (r > WORLD_R - 20f) {
            float k = (WORLD_R - 20f) / r;
            p.x *= k;
            p.y *= k;
        }

        float cdRate = p.awakened() ? 2f : 1f;
        for (int i = 0; i < 4; i++) if (p.cd[i] > 0f) p.cd[i] -= dt * cdRate;
        if (p.atkCd > 0f) p.atkCd -= dt;
        if (p.buffTime > 0f) p.buffTime -= dt;
        if (p.shieldTime > 0f) p.shieldTime -= dt;
        if (p.invuln > 0f) p.invuln -= dt;
        if (p.awakenTime > 0f) {
            p.awakenTime -= dt;
            if (p.awakenTime <= 0f) toast("Despertar terminou");
        }

        float maxHp = p.maxHp();
        float regen = 0.005f;
        if (p.race.id == Race.TRITAO) regen += 0.01f * p.scale();
        p.hp = Math.min(maxHp, p.hp + maxHp * regen * dt);
    }

    private void handleSkills(Input in) {
        for (int i = 0; i < 4; i++) {
            if (!in.skill[i]) continue;
            in.skill[i] = false;
            if (p.skillUnlocked(i) && p.cd[i] <= 0f) {
                cast(i);
                p.cd[i] = p.race.skills[i].cooldown;
            }
        }
        if (in.awaken) {
            in.awaken = false;
            if (p.stage == 4 && p.awakenCharge >= 100f && p.awakenTime <= 0f) {
                p.awakenTime = 15f;
                p.awakenCharge = 0f;
                toast("DESPERTAR V4!");
                ring(p.x, p.y, 320f, 1.2f, p.race.color);
            }
        }
    }

    private Enemy nearest(float range) {
        Enemy best = null;
        float bd = range;
        for (Enemy e : enemies) {
            if (e.dead) continue;
            float d = len(e.x - p.x, e.y - p.y) - e.radius;
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    private void handleBasicAttack(Input in) {
        if (!in.attack || p.atkCd > 0f) return;
        Enemy t = nearest(80f);
        if (t == null) return;
        p.atkCd = 0.35f;
        hitEnemy(t, 1.0f);
        ring(t.x, t.y, 34f, 0.15f, 0xFFFFFFFF);
    }

    private void cast(int i) {
        Skill s = p.race.skills[i];
        float power = s.power * STAGE_POWER[p.stage];
        switch (s.type) {
            case Skill.PROJECTILE: {
                Enemy t = nearest(700f);
                float dx = p.faceX, dy = p.faceY;
                if (t != null) {
                    dx = t.x - p.x;
                    dy = t.y - p.y;
                    float l = len(dx, dy);
                    if (l > 0.001f) {
                        dx /= l;
                        dy /= l;
                    }
                }
                int count = p.stage >= 3 ? 3 : 1;
                double baseAng = Math.atan2(dy, dx);
                for (int k = 0; k < count; k++) {
                    double ang = baseAng + (k - (count - 1) / 2.0) * 0.25;
                    float vx = (float) Math.cos(ang) * 520f, vy = (float) Math.sin(ang) * 520f;
                    shots.add(new Projectile(p.x, p.y, vx, vy, power, (int) s.range, p.race.color));
                }
                break;
            }
            case Skill.AOE: {
                float radius = s.range * (1f + 0.1f * (p.stage - 1));
                for (Enemy e : enemies) {
                    if (e.dead) continue;
                    if (len(e.x - p.x, e.y - p.y) <= radius + e.radius) hitEnemy(e, power);
                }
                ring(p.x, p.y, radius, 0.45f, p.race.color);
                break;
            }
            case Skill.DASH: {
                float dx = p.faceX, dy = p.faceY;
                Enemy t = nearest(450f);
                if (t != null) {
                    dx = t.x - p.x;
                    dy = t.y - p.y;
                    float l = len(dx, dy);
                    if (l > 0.001f) {
                        dx /= l;
                        dy /= l;
                    }
                }
                float dist = 230f + 20f * p.stage;
                float ax = p.x, ay = p.y;
                float bx = ax + dx * dist, by = ay + dy * dist;
                float r = len(bx, by);
                if (r > WORLD_R - 20f) {
                    float k = (WORLD_R - 20f) / r;
                    bx *= k;
                    by *= k;
                }
                for (Enemy e : enemies) {
                    if (e.dead) continue;
                    if (distToSegment(e.x, e.y, ax, ay, bx, by) <= 60f + e.radius) hitEnemy(e, power);
                }
                p.x = bx;
                p.y = by;
                p.invuln = Math.max(p.invuln, 0.35f);
                ring(ax, ay, 40f, 0.3f, p.race.color);
                ring(bx, by, 60f, 0.3f, p.race.color);
                break;
            }
            default: {
                float healMul = p.race.id == Race.ANJO ? 1f + 0.3f * p.scale() : 1f;
                p.hp = Math.min(p.maxHp(), p.hp + p.maxHp() * s.heal * healMul);
                p.atkBuff = s.atkBuff;
                p.buffTime = s.duration;
                p.shieldAmt = s.shield;
                p.shieldTime = s.shield > 0f ? s.duration : 0f;
                ring(p.x, p.y, 90f, 0.6f, p.race.color);
                text(p.x, p.y - 36f, s.name + "!", p.race.color);
                break;
            }
        }
    }

    static float distToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float abx = bx - ax, aby = by - ay;
        float l2 = abx * abx + aby * aby;
        float t = l2 <= 0.0001f ? 0f : ((px - ax) * abx + (py - ay) * aby) / l2;
        t = Math.max(0f, Math.min(1f, t));
        return len(px - (ax + abx * t), py - (ay + aby * t));
    }

    // ------------------------------------------------------------------ combate

    private void hitEnemy(Enemy e, float mult) {
        if (e.dead) return;
        double crit = 0.10 + (p.race.id == Race.CYBORGUE ? 0.10 * p.scale() : 0.0);
        int dmg = Native.damage(p.atk(), mult, e.def, crit, nextSeed());
        e.hp -= dmg;
        text(e.x, e.y - e.radius - 6f, String.valueOf(dmg), 0xFFFFE066);

        if (p.race.id == Race.DEMONIO) {
            float ls = 0.08f * p.scale() + (p.buffTime > 0f ? 0.10f : 0f);
            p.hp = Math.min(p.maxHp(), p.hp + dmg * ls);
        }
        if (p.stage == 4 && p.awakenTime <= 0f) {
            p.awakenCharge = Math.min(100f, p.awakenCharge + 2.5f);
        }
        if (e.hp <= 0f) kill(e);
    }

    private void kill(Enemy e) {
        e.dead = true;
        float xpMul = 1f;
        if (p.race.id == Race.HUMANO) xpMul += 0.15f * p.scale();
        float goldMul = 1f;
        if (p.race.id == Race.AVAREZA) goldMul += 0.5f * p.scale();
        long gx = Math.round(e.xp * xpMul);
        long gg = Math.round(e.gold * goldMul);
        p.xp += gx;
        p.gold += gg;
        p.kills++;
        text(e.x, e.y, "+" + gx + " xp", 0xFF66FFAA);
        if (e.boss) {
            p.bossKills++;
            boss = null;
            toast("Chefe derrotado: " + e.name + "!");
        } else {
            zoneKills[e.zone]++;
        }
        while (p.level < Player.MAX_LEVEL && p.xp >= p.xpToNext()) {
            p.xp -= p.xpToNext();
            p.level++;
            p.hp = p.maxHp();
            toast("Nível " + p.level + "!");
            ring(p.x, p.y, 120f, 0.7f, 0xFFFFFFFF);
        }
        if (p.level >= Player.MAX_LEVEL) p.xp = 0;
    }

    private void hurtPlayer(Enemy e) {
        if (p.invuln > 0f) return;
        int dmg = Native.damage(e.atk, 1.0, p.def(), 0.05, nextSeed());
        float k = 1f;
        if (p.race.id == Race.DIAMANTE) k *= Math.max(0.4f, 1f - 0.2f * p.scale());
        if (p.shieldTime > 0f) k *= 1f - p.shieldAmt;
        int fin = Math.max(1, Math.round(dmg * k));
        p.hp -= fin;
        p.invuln = 0.25f;
        text(p.x, p.y - 30f, "-" + fin, 0xFFFF5555);
        if (p.race.id == Race.DIAMANTE && !e.dead) {
            int refl = Math.max(1, Math.round(fin * 0.15f * p.scale()));
            e.hp -= refl;
            if (e.hp <= 0f) kill(e);
        }
    }

    private void die() {
        deaths++;
        p.gold -= p.gold / 10;
        p.x = 0f;
        p.y = 0f;
        p.hp = p.maxHp();
        p.buffTime = 0f;
        p.shieldTime = 0f;
        p.awakenTime = 0f;
        p.invuln = 1.5f;
        enemies.clear();
        shots.clear();
        boss = null;
        toast("Você caiu! Perdeu 10% do ouro.");
    }

    // ------------------------------------------------------------------ inimigos

    private Enemy spawn(boolean asBoss) {
        double ang = rnd.nextDouble() * Math.PI * 2.0;
        float d = asBoss ? 420f : 350f + rnd.nextFloat() * 300f;
        float x = p.x + (float) Math.cos(ang) * d;
        float y = p.y + (float) Math.sin(ang) * d;
        float r = len(x, y);
        if (r > WORLD_R - 30f) {
            float k = (WORLD_R - 30f) / r;
            x *= k;
            y *= k;
        }
        int zone = asBoss ? Zones.at(p.x, p.y) : Zones.at(x, y);
        int lvl = asBoss ? zone * 10 + 10 : zone * 10 + 1 + rnd.nextInt(10);
        return new Enemy(zone, lvl, asBoss, x, y);
    }

    private void spawnLogic(float dt) {
        spawnTimer -= dt;
        if (spawnTimer > 0f) return;
        spawnTimer = 0.6f;
        int zone = Zones.at(p.x, p.y);
        if (boss == null && zoneKills[zone] >= 20) {
            boss = spawn(true);
            enemies.add(boss);
            zoneKills[zone] = 0;
            toast("Chefe: " + boss.name + " apareceu!");
            return;
        }
        if (enemies.size() < MAX_ENEMIES) enemies.add(spawn(false));
    }

    private void updateEnemies(float dt) {
        for (Enemy e : enemies) {
            if (e.dead) continue;
            float dx = p.x - e.x, dy = p.y - e.y;
            float d = len(dx, dy);
            float aggro = e.boss ? 700f : 380f;
            if (e.atkCd > 0f) e.atkCd -= dt;
            if (d < aggro && d > 0.001f) {
                e.x += dx / d * e.speed * dt;
                e.y += dy / d * e.speed * dt;
            } else {
                e.wanderT -= dt;
                if (e.wanderT <= 0f) {
                    double a = rnd.nextDouble() * Math.PI * 2.0;
                    e.wx = (float) Math.cos(a);
                    e.wy = (float) Math.sin(a);
                    e.wanderT = 1f + rnd.nextFloat() * 2f;
                }
                e.x += e.wx * e.speed * 0.4f * dt;
                e.y += e.wy * e.speed * 0.4f * dt;
            }
            if (d < e.radius + PLAYER_R && e.atkCd <= 0f) {
                e.atkCd = 1.0f;
                hurtPlayer(e);
            }
        }
    }

    private void updateShots(float dt) {
        for (Iterator<Projectile> it = shots.iterator(); it.hasNext(); ) {
            Projectile s = it.next();
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.life -= dt;
            for (Enemy e : enemies) {
                if (e.dead || s.hit.contains(e)) continue;
                float dx = e.x - s.x, dy = e.y - s.y;
                float rr = e.radius + s.radius;
                if (dx * dx + dy * dy <= rr * rr) {
                    s.hit.add(e);
                    hitEnemy(e, s.power);
                    s.pierce--;
                    if (s.pierce <= 0) break;
                }
            }
            if (s.life <= 0f || s.pierce <= 0) it.remove();
        }
    }

    private void updateEffects(float dt) {
        for (Iterator<Fx> it = fx.iterator(); it.hasNext(); ) {
            Fx f = it.next();
            f.life -= dt;
            float t = 1f - Math.max(0f, f.life) / f.maxLife;
            f.radius = f.maxRadius * t;
            if (f.life <= 0f) it.remove();
        }
        for (Iterator<FloatText> it = texts.iterator(); it.hasNext(); ) {
            FloatText t = it.next();
            t.life -= dt;
            t.y -= 40f * dt;
            if (t.life <= 0f) it.remove();
        }
    }

    // ------------------------------------------------------------------ save / load

    public String save() {
        return "v=1;race=" + p.race.id + ";stage=" + p.stage + ";level=" + p.level + ";xp=" + p.xp
                + ";gold=" + p.gold + ";kills=" + p.kills + ";boss=" + p.bossKills
                + ";deaths=" + deaths;
    }

    public boolean load(String s) {
        try {
            long race = -1, stage = 1, level = 1, xp = 0, gold = 0, kills = 0, bossK = 0, deathsV = 0;
            for (String part : s.split(";")) {
                String[] kv = part.split("=");
                if (kv.length != 2) continue;
                long v = Long.parseLong(kv[1]);
                switch (kv[0]) {
                    case "race": race = v; break;
                    case "stage": stage = v; break;
                    case "level": level = v; break;
                    case "xp": xp = v; break;
                    case "gold": gold = v; break;
                    case "kills": kills = v; break;
                    case "boss": bossK = v; break;
                    case "deaths": deathsV = v; break;
                    default: break;
                }
            }
            if (race < 0 || race >= Race.ALL.length) return false;
            p.race = Race.ALL[(int) race];
            p.stage = (int) Math.max(1, Math.min(Evolution.MAX_STAGE, stage));
            p.level = (int) Math.max(1, Math.min(Player.MAX_LEVEL, level));
            p.xp = Math.max(0, xp);
            p.gold = Math.max(0, gold);
            p.kills = (int) Math.max(0, kills);
            p.bossKills = (int) Math.max(0, bossK);
            deaths = (int) Math.max(0, deathsV);
            p.x = 0f;
            p.y = 0f;
            p.hp = p.maxHp();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }
}

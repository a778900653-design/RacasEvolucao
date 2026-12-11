package com.racas.evolucao;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import com.racas.evolucao.game.Enemy;
import com.racas.evolucao.game.Evolution;
import com.racas.evolucao.game.Fx;
import com.racas.evolucao.game.FloatText;
import com.racas.evolucao.game.GameState;
import com.racas.evolucao.game.Input;
import com.racas.evolucao.game.Player;
import com.racas.evolucao.game.Projectile;
import com.racas.evolucao.game.Race;
import com.racas.evolucao.game.Skill;
import com.racas.evolucao.game.Worlds;
import com.racas.evolucao.game.Zones;

/** Tela do jogo: desenha tudo no Canvas, trata toques e roda o laço principal numa thread. */
public class GameView extends View {
    private static final int S_RACE = 0, S_PLAY = 1, S_MENU = 2;
    private static final String[] KEYS = {"Z", "X", "C", "V"};

    final Object lock = new Object();
    final GameState gs = new GameState(System.nanoTime());
    volatile float camYaw = -1.5707964f;
    private float jx, jy, camLastX;
    private int camId = -1;
    final java.util.ArrayList<Label> labels = new java.util.ArrayList<>();

    /** Barra de vida (text == null) ou texto flutuante, em pixels de tela. */
    static final class Label {
        final float x, y, frac;
        final String text;
        final int color;

        Label(float x, float y, float frac, String text, int color) {
            this.x = x;
            this.y = y;
            this.frac = frac;
            this.text = text;
            this.color = color;
        }
    }
    private final Input in = new Input();
    private final SharedPreferences prefs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private Thread thread;
    private volatile boolean running;
    private int W = 1, H = 1;
    private float u = 1f; // unidade de tela: altura / 360

    private int screen = S_RACE;
    private boolean changing;
    private int selRace;
    private long lastSave;

    // joystick e botões
    private int joyId = -1, atkId = -1;
    private float joyCx, joyCy, joyX, joyY;
    private final float[] bx = new float[8], by = new float[8], br = new float[8]; // 0-3 skills, 4 ataque, 5 despertar, 6 pulo, 7 falar
    private final RectF[] cards = new RectF[Race.ALL.length];
    private final RectF menuBtn = new RectF(), startBtn = new RectF(), cancelBtn = new RectF();
    private final RectF panel = new RectF(), backBtn = new RectF(), evolveBtn = new RectF(), changeBtn = new RectF();

    public GameView(Context ctx) {
        super(ctx);
        prefs = ctx.getSharedPreferences("racas", Context.MODE_PRIVATE);
        for (int i = 0; i < cards.length; i++) cards[i] = new RectF();
        setFocusable(true);
        String s = prefs.getString("save", null);
        if (s != null && gs.load(s)) screen = S_PLAY;
    }

    // ------------------------------------------------------------------ ciclo de vida

    public void resumeGame() {
    }

    public void pauseGame() {
        saveGame();
    }

    private void saveGame() {
        synchronized (lock) {
            if (gs.p.hasRace()) prefs.edit().putString("save", gs.save()).apply();
        }
    }


    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        synchronized (lock) {
            W = Math.max(1, w);
            H = Math.max(1, h);
            u = H / 360f;
            layout();
        }
    }

    private void layout() {
        float gap = 10 * u;
        // seleção de raça
        float areaW = W * 0.64f, top = 44 * u, bottom = 12 * u;
        int cols = 4;
        float cw = (areaW - gap * (cols + 1)) / cols;
        float ch = (H - top - bottom - gap * 3) / 2f;
        for (int i = 0; i < cards.length; i++) {
            int col = i % cols, row = i / cols;
            float l = gap + col * (cw + gap), t = top + gap + row * (ch + gap);
            cards[i].set(l, t, l + cw, t + ch);
        }
        startBtn.set(W * 0.66f + gap, H - 56 * u, W - gap, H - gap);
        cancelBtn.set(W * 0.66f + gap, H - 104 * u, W - gap, H - 64 * u);

        // HUD
        bx[4] = W - 55 * u; by[4] = H - 55 * u; br[4] = 42 * u;
        bx[0] = W - 130 * u; by[0] = H - 40 * u; br[0] = 28 * u;
        bx[1] = W - 115 * u; by[1] = H - 100 * u; br[1] = 28 * u;
        bx[2] = W - 60 * u; by[2] = H - 135 * u; br[2] = 28 * u;
        bx[3] = W - 190 * u; by[3] = H - 70 * u; br[3] = 28 * u;
        bx[5] = W - 125 * u; by[5] = H - 170 * u; br[5] = 26 * u;
        bx[6] = W - 190 * u; by[6] = H - 130 * u; br[6] = 26 * u;
        bx[7] = W - 60 * u; by[7] = H - 200 * u; br[7] = 30 * u;
        menuBtn.set(W - 76 * u, 8 * u, W - 8 * u, 38 * u);

        // menu
        panel.set(W * 0.12f, H * 0.07f, W * 0.88f, H * 0.93f);
        float by0 = panel.bottom - 50 * u, bw = panel.width() * 0.29f;
        backBtn.set(panel.left + 12 * u, by0, panel.left + 12 * u + bw, by0 + 38 * u);
        evolveBtn.set(panel.centerX() - bw / 2, by0, panel.centerX() + bw / 2, by0 + 38 * u);
        changeBtn.set(panel.right - 12 * u - bw, by0, panel.right - 12 * u, by0 + 38 * u);
    }

    // ------------------------------------------------------------------ laço principal

    /** Chamado pela thread do GL (com o lock): anda o jogo um passo. */
    void step(float dt) {
        if (screen == S_PLAY) {
            float fx = (float) Math.cos(camYaw), fy = (float) Math.sin(camYaw);
            in.mx = -fy * jx - fx * jy;
            in.my = fx * jx - fy * jy;
            gs.update(dt, in);
        }
        long now = System.nanoTime();
        if (now - lastSave > 20_000_000_000L) {
            lastSave = now;
            saveGame();
        }
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        synchronized (lock) {
            if (W <= 1) return;
            if (screen == S_RACE) {
                drawRaceScreen(c);
                return;
            }
            drawHud(c);
            for (Label l : labels) {
                if (l.text == null) bar(c, l.x - 22 * u, l.y, 44 * u, 5 * u, l.frac, l.color);
                else text(c, l.text, l.x, l.y, 11, l.color, Paint.Align.CENTER);
            }
            if (screen == S_MENU) drawMenu(c);
        }
    }

    // ------------------------------------------------------------------ toque

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        synchronized (lock) {
            int a = e.getActionMasked();
            int idx = e.getActionIndex();
            switch (a) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    touchDown(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                    break;
                case MotionEvent.ACTION_MOVE:
                    for (int i = 0; i < e.getPointerCount(); i++) {
                        touchMove(e.getPointerId(i), e.getX(i), e.getY(i));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    touchUp(e.getPointerId(idx));
                    break;
                case MotionEvent.ACTION_CANCEL:
                    releaseAll();
                    break;
                default:
                    break;
            }
        }
        return true;
    }

    private void releaseAll() {
        joyId = -1;
        atkId = -1;
        in.mx = 0;
        in.my = 0;
        jx = 0;
        jy = 0;
        camId = -1;
        in.attack = false;
    }

    private boolean hitCircle(int i, float x, float y) {
        float dx = x - bx[i], dy = y - by[i];
        return dx * dx + dy * dy <= br[i] * br[i] * 1.3f;
    }

    private void touchDown(int id, float x, float y) {
        if (screen == S_RACE) {
            for (int i = 0; i < cards.length; i++) if (cards[i].contains(x, y)) selRace = i;
            if (startBtn.contains(x, y)) {
                if (gs.chooseRace(selRace)) {
                    screen = S_PLAY;
                    changing = false;
                    saveGame();
                }
            } else if (changing && cancelBtn.contains(x, y)) {
                screen = S_MENU;
                changing = false;
            }
            return;
        }
        if (screen == S_MENU) {
            if (backBtn.contains(x, y)) {
                screen = S_PLAY;
            } else if (evolveBtn.contains(x, y)) {
                if (gs.evolve()) saveGame();
            } else if (changeBtn.contains(x, y)) {
                changing = true;
                selRace = gs.p.race.id;
                screen = S_RACE;
            }
            return;
        }
        // jogando
        if (menuBtn.contains(x, y)) {
            releaseAll();
            screen = S_MENU;
            return;
        }
        for (int i = 0; i < 4; i++) {
            if (hitCircle(i, x, y)) {
                in.skill[i] = true;
                return;
            }
        }
        if (hitCircle(4, x, y)) {
            atkId = id;
            in.attack = true;
            return;
        }
        if (hitCircle(5, x, y)) {
            in.awaken = true;
            return;
        }
        if (hitCircle(6, x, y)) {
            in.jump = true;
            return;
        }
        if (gs.nearNpc != null && hitCircle(7, x, y)) {
            in.talk = true;
            return;
        }
        if (x < W * 0.5f && joyId == -1) {
            joyId = id;
            joyCx = x;
            joyCy = y;
            joyX = 0;
            joyY = 0;
        } else if (x >= W * 0.5f && camId == -1) {
            camId = id;
            camLastX = x;
        }
    }

    private void touchMove(int id, float x, float y) {
        if (screen == S_PLAY && id == camId) {
            camYaw += (x - camLastX) * 0.006f;
            camLastX = x;
            return;
        }
        if (screen != S_PLAY || id != joyId) return;
        float dx = x - joyCx, dy = y - joyCy;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        float r = 55 * u;
        if (d > r) {
            dx = dx / d * r;
            dy = dy / d * r;
        }
        joyX = dx;
        joyY = dy;
        jx = dx / r;
        jy = dy / r;
    }

    private void touchUp(int id) {
        if (id == joyId) {
            joyId = -1;
            jx = 0;
            jy = 0;
        }
        if (id == camId) camId = -1;
        if (id == atkId) {
            atkId = -1;
            in.attack = false;
        }
    }

    // ------------------------------------------------------------------ desenho

    private static int alpha(int color, int a) {
        return (a << 24) | (color & 0x00FFFFFF);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size * u);
        paint.setTextAlign(al);
        c.drawText(s, x, y, paint);
    }

    private void fillRect(Canvas c, RectF r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRoundRect(r, 8 * u, 8 * u, paint);
    }

    private void strokeRect(Canvas c, RectF r, int color, float w) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * u);
        paint.setColor(color);
        c.drawRoundRect(r, 8 * u, 8 * u, paint);
    }

    private void bar(Canvas c, float l, float t, float w, float h, float frac, int color) {
        rect.set(l, t, l + w, t + h);
        fillRect(c, rect, 0x88000000);
        rect.set(l, t, l + w * Math.max(0f, Math.min(1f, frac)), t + h);
        fillRect(c, rect, color);
    }

    private void render(Canvas c) {
        if (screen == S_RACE) {
            drawRaceScreen(c);
            return;
        }
        drawWorld(c);
        drawHud(c);
        if (screen == S_MENU) drawMenu(c);
    }

    private void drawWorld(Canvas c) {
        Player p = gs.p;
        c.drawColor(Zones.BG[Zones.at(p.x, p.y)]);
        float cx = p.x - W / 2f, cy = p.y - H / 2f;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(0x22FFFFFF);
        float g = 100f;
        for (float x = (float) Math.floor(cx / g) * g; x < cx + W; x += g) c.drawLine(x - cx, 0, x - cx, H, paint);
        for (float y = (float) Math.floor(cy / g) * g; y < cy + H; y += g) c.drawLine(0, y - cy, W, y - cy, paint);

        paint.setStrokeWidth(3f);
        for (int z = 1; z <= Zones.COUNT; z++) {
            paint.setColor(z == Zones.COUNT ? 0xAAFF4444 : 0x44FFFFFF);
            c.drawCircle(-cx, -cy, z * Zones.RING, paint);
        }

        for (Enemy e : gs.enemies) {
            float sx = e.x - cx, sy = e.y - cy;
            if (sx < -80 || sy < -80 || sx > W + 80 || sy > H + 80) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Zones.ENEMY_COLOR[e.zone]);
            c.drawCircle(sx, sy, e.radius, paint);
            if (e.boss) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4f);
                paint.setColor(0xFFFF3030);
                c.drawCircle(sx, sy, e.radius + 4f, paint);
            }
            float bw = e.radius * 2f;
            rect.set(sx - bw / 2, sy - e.radius - 10f, sx + bw / 2, sy - e.radius - 5f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xAA000000);
            c.drawRect(rect, paint);
            rect.set(sx - bw / 2, sy - e.radius - 10f, sx - bw / 2 + bw * Math.max(0f, e.hp / e.maxHp), sy - e.radius - 5f);
            paint.setColor(0xFFE04040);
            c.drawRect(rect, paint);
        }

        for (Projectile s : gs.shots) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(s.color);
            c.drawCircle(s.x - cx, s.y - cy, s.radius, paint);
        }

        float px = p.x - cx, py = p.y - cy;
        if (p.awakened()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(alpha(p.race.color, 70));
            c.drawCircle(px, py, GameState.PLAYER_R + 26f + (float) Math.sin(gs.time * 8) * 4f, paint);
        }
        if (p.shieldTime > 0f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f);
            paint.setColor(0xAA66CCFF);
            c.drawCircle(px, py, GameState.PLAYER_R + 8f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(p.invuln > 0f ? alpha(p.race.color, 130) : p.race.color);
        c.drawCircle(px, py, GameState.PLAYER_R, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(px, py, GameState.PLAYER_R, paint);
        // marcador de direção
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(px + p.faceX * 12f, py + p.faceY * 12f, 4f, paint);

        for (Fx f : gs.fx) {
            float a = Math.max(0f, f.life / f.maxLife);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            paint.setColor(alpha(f.color, (int) (200 * a)));
            c.drawCircle(f.x - cx, f.y - cy, f.radius, paint);
        }
        for (FloatText t : gs.texts) {
            int a = (int) (255 * Math.max(0f, Math.min(1f, t.life / 0.9f)));
            text(c, t.text, t.x - cx, t.y - cy, 12, alpha(t.color, a), Paint.Align.CENTER);
        }
    }

    private void drawHud(Canvas c) {
        Player p = gs.p;
        float l = 10 * u, w = W * 0.28f;
        bar(c, l, 8 * u, w, 14 * u, p.hp / p.maxHp(), 0xFFE04848);
        text(c, (int) p.hp + " / " + (int) p.maxHp(), l + 6 * u, 19 * u, 10, 0xFFFFFFFF, Paint.Align.LEFT);
        bar(c, l, 26 * u, w, 9 * u, p.level >= Player.MAX_LEVEL ? 1f : (float) p.xp / p.xpToNext(), 0xFF48A8E0);
        if (p.stage == 4) bar(c, l, 38 * u, w, 7 * u, p.awakened() ? p.awakenTime / 15f : p.awakenCharge / 100f, 0xFFFFD040);

        String line = "Nv " + p.level + "  " + p.race.stageNames[p.stage - 1] + " (V" + p.stage + ")";
        text(c, line, l, 60 * u, 12, 0xFFFFFFFF, Paint.Align.LEFT);
        text(c, "Ouro " + Fmt.compact(p.gold) + "   Abates " + p.kills + "   Chefes " + p.bossKills,
                l, 75 * u, 10, 0xFFFFE070, Paint.Align.LEFT);
        text(c, Worlds.ZONE[gs.world][Zones.at(p.x, p.y)] + "  |  " + Weather.label, l, 90 * u, 10, 0xFFCCDDFF, Paint.Align.LEFT);
        if (Evolution.canEvolve(p)) {
            text(c, "Pronto para evoluir! Abra o MENU.", l, 105 * u, 11, 0xFF80FF80, Paint.Align.LEFT);
        }

        fillRect(c, menuBtn, 0xAA000000);
        strokeRect(c, menuBtn, 0xFFFFFFFF, 1.5f);
        text(c, "MENU", menuBtn.centerX(), menuBtn.centerY() + 4 * u, 12, 0xFFFFFFFF, Paint.Align.CENTER);

        // botões de skill
        for (int i = 0; i < 4; i++) {
            Skill s = p.race.skills[i];
            boolean unlocked = p.skillUnlocked(i);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(unlocked ? alpha(p.race.color, 170) : 0x66444444);
            c.drawCircle(bx[i], by[i], br[i], paint);
            if (unlocked && p.cd[i] > 0f) {
                rect.set(bx[i] - br[i], by[i] - br[i], bx[i] + br[i], by[i] + br[i]);
                paint.setColor(0xAA000000);
                c.drawArc(rect, -90f, 360f * Math.min(1f, p.cd[i] / s.cooldown), true, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * u);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(bx[i], by[i], br[i], paint);
            text(c, unlocked ? KEYS[i] : "V" + s.unlock, bx[i], by[i] + 5 * u, 15, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, s.name, bx[i], by[i] + br[i] + 11 * u, 8, 0xCCFFFFFF, Paint.Align.CENTER);
        }
        // ataque
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(atkId != -1 ? 0xCCFF6060 : 0x99FF3030);
        c.drawCircle(bx[4], by[4], br[4], paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * u);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(bx[4], by[4], br[4], paint);
        text(c, "ATQ", bx[4], by[4] + 5 * u, 15, 0xFFFFFFFF, Paint.Align.CENTER);
        // despertar
        if (p.stage == 4) {
            boolean ready = p.awakenCharge >= 100f && !p.awakened();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ready ? 0xDDFFD040 : 0x66FFD040);
            c.drawCircle(bx[5], by[5], br[5], paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(bx[5], by[5], br[5], paint);
            text(c, "D", bx[5], by[5] + 5 * u, 14, 0xFF000000, Paint.Align.CENTER);
        }
        // pulo
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x9960C0FF);
        c.drawCircle(bx[6], by[6], br[6], paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * u);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(bx[6], by[6], br[6], paint);
        text(c, "PULO", bx[6], by[6] + 4 * u, 10, 0xFFFFFFFF, Paint.Align.CENTER);
        // falar
        if (gs.nearNpc != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC40C060);
            c.drawCircle(bx[7], by[7], br[7], paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(bx[7], by[7], br[7], paint);
            text(c, "FALAR", bx[7], by[7] + 4 * u, 10, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        // relógio e mundo
        int hh = (int) gs.hour, mm = (int) ((gs.hour - hh) * 60f);
        text(c, String.format("%02d:%02d  %s", hh, mm, hh >= 6 && hh < 18 ? "dia" : "noite"), W - 90 * u, 52 * u, 11, 0xFFFFFFFF, Paint.Align.RIGHT);
        text(c, Worlds.NAMES[gs.world], W - 90 * u, 66 * u, 10, 0xFFFFE070, Paint.Align.RIGHT);
        // diálogo
        if (gs.dialogTime > 0f && gs.dialog.length() > 0) {
            String[] ln = gs.dialog.split("\\|");
            float bw = W * 0.48f, bh = (20 + 14 * ln.length) * u, bl = W * 0.3f, bt = 100 * u;
            rect.set(bl, bt, bl + bw, bt + bh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC000000);
            c.drawRoundRect(rect, 8 * u, 8 * u, paint);
            text(c, gs.dialogWho, bl + 8 * u, bt + 14 * u, 11, 0xFFFFE070, Paint.Align.LEFT);
            for (int i = 0; i < ln.length; i++) text(c, ln[i], bl + 8 * u, bt + (28 + 13 * i) * u, 10, 0xFFFFFFFF, Paint.Align.LEFT);
        }
        // joystick
        if (joyId != -1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * u);
            paint.setColor(0x88FFFFFF);
            c.drawCircle(joyCx, joyCy, 55 * u, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x99FFFFFF);
            c.drawCircle(joyCx + joyX, joyCy + joyY, 22 * u, paint);
        }
        if (gs.toastTime > 0f && gs.toast.length() > 0) {
            text(c, gs.toast, W / 2f, 60 * u, 16, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        if (gs.p.level <= 1 && gs.p.kills < 3) {
            text(c, "Esquerda: andar. Direita (vazio): girar câmera. ATQ bate nos inimigos próximos.",
                    W / 2f, H - 14 * u, 10, 0xCCFFFFFF, Paint.Align.CENTER);
        }
    }

    private void drawRaceScreen(Canvas c) {
        c.drawColor(0xCC10131C);
        text(c, changing ? "TROCAR DE RAÇA (volta para V1)" : "ESCOLHA SUA RAÇA",
                14 * u, 30 * u, 20, 0xFFFFFFFF, Paint.Align.LEFT);
        for (int i = 0; i < cards.length; i++) {
            Race r = Race.ALL[i];
            RectF rc = cards[i];
            fillRect(c, rc, alpha(r.color, i == selRace ? 110 : 45));
            strokeRect(c, rc, i == selRace ? 0xFFFFFFFF : alpha(r.color, 160), i == selRace ? 3f : 1.5f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(r.color);
            c.drawCircle(rc.centerX(), rc.top + rc.height() * 0.38f, Math.min(rc.width(), rc.height()) * 0.24f, paint);
            text(c, r.name, rc.centerX(), rc.bottom - 16 * u, 14, 0xFFFFFFFF, Paint.Align.CENTER);
            if (changing && gs.p.hasRace() && gs.p.race.id == i) {
                text(c, "(atual)", rc.centerX(), rc.bottom - 4 * u, 9, 0xFFFFE070, Paint.Align.CENTER);
            }
        }

        Race r = Race.ALL[selRace];
        float x = W * 0.66f + 12 * u, y = 38 * u, ln = 14 * u;
        text(c, r.name, x, y, 20, r.color, Paint.Align.LEFT);
        y += ln;
        text(c, r.tagline, x, y, 10, 0xFFDDDDDD, Paint.Align.LEFT);
        y += ln;
        text(c, "Passiva: " + r.passive, x, y, 9, 0xFFFFE070, Paint.Align.LEFT);
        y += ln;
        text(c, "Vida x" + r.hpMul + "  Atq x" + r.atkMul + "  Def x" + r.defMul + "  Vel x" + r.spdMul,
                x, y, 9, 0xFFAAAAAA, Paint.Align.LEFT);
        y += ln * 1.3f;
        text(c, "Skills", x, y, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        y += ln;
        for (int i = 0; i < 4; i++) {
            Skill s = r.skills[i];
            text(c, KEYS[i] + "  " + s.name + " - " + s.typeName() + " (V" + s.unlock + ")",
                    x, y, 9, 0xFFDDDDDD, Paint.Align.LEFT);
            y += ln * 0.9f;
        }
        y += ln * 0.4f;
        text(c, "Evolução", x, y, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        y += ln;
        for (int i = 0; i < 4; i++) {
            text(c, "V" + (i + 1) + "  " + r.stageNames[i], x, y, 9, 0xFFDDDDDD, Paint.Align.LEFT);
            y += ln * 0.9f;
        }

        boolean free = !gs.p.hasRace();
        String label = free ? "COMEÇAR" : "TROCAR (" + GameState.RACE_CHANGE_COST + " ouro)";
        boolean can = free || (gs.p.race.id != selRace && gs.p.gold >= GameState.RACE_CHANGE_COST);
        fillRect(c, startBtn, can ? 0xFF2E9E4F : 0xFF444444);
        text(c, label, startBtn.centerX(), startBtn.centerY() + 5 * u, 14, 0xFFFFFFFF, Paint.Align.CENTER);
        if (changing) {
            fillRect(c, cancelBtn, 0xFF8A3030);
            text(c, "CANCELAR", cancelBtn.centerX(), cancelBtn.centerY() + 5 * u, 13, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        if (gs.toastTime > 0f) {
            text(c, gs.toast, W * 0.33f, H - 6 * u, 11, 0xFFFFA0A0, Paint.Align.CENTER);
            gs.toastTime -= 0.016f;
        }
    }

    private void drawMenu(Canvas c) {
        Player p = gs.p;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xAA000000);
        c.drawRect(0, 0, W, H, paint);
        fillRect(c, panel, 0xF0181C28);
        strokeRect(c, panel, p.race.color, 2.5f);

        float x = panel.left + 16 * u, y = panel.top + 28 * u, ln = 15 * u;
        text(c, p.race.stageNames[p.stage - 1] + "  (V" + p.stage + ")", x, y, 20, p.race.color, Paint.Align.LEFT);
        y += ln;
        text(c, "Nível " + p.level + "   Ouro " + p.gold + "   Mortes " + gs.deaths, x, y, 11, 0xFFFFE070, Paint.Align.LEFT);
        y += ln;
        text(c, "Passiva: " + p.race.passive, x, y, 10, 0xFFDDDDDD, Paint.Align.LEFT);
        y += ln * 1.4f;

        text(c, "EVOLUÇÃO", x, y, 13, 0xFFFFFFFF, Paint.Align.LEFT);
        y += ln;
        for (String s : Evolution.describe(p)) {
            text(c, s, x, y, 10, s.startsWith("[v]") ? 0xFF80FF80 : 0xFFDDDDDD, Paint.Align.LEFT);
            y += ln * 0.9f;
        }

        float rx = panel.centerX() + 10 * u, ry = panel.top + 28 * u;
        text(c, "SKILLS", rx, ry, 13, 0xFFFFFFFF, Paint.Align.LEFT);
        ry += ln;
        for (int i = 0; i < 4; i++) {
            Skill s = p.race.skills[i];
            boolean un = p.skillUnlocked(i);
            text(c, KEYS[i] + "  " + s.name + (un ? "" : "  (libera em V" + s.unlock + ")"),
                    rx, ry, 10, un ? 0xFFFFFFFF : 0xFF888888, Paint.Align.LEFT);
            ry += ln * 0.9f;
        }

        fillRect(c, backBtn, 0xFF3A4660);
        text(c, "VOLTAR", backBtn.centerX(), backBtn.centerY() + 5 * u, 13, 0xFFFFFFFF, Paint.Align.CENTER);
        boolean can = Evolution.canEvolve(p);
        fillRect(c, evolveBtn, can ? 0xFF2E9E4F : 0xFF444444);
        text(c, p.stage >= Evolution.MAX_STAGE ? "MÁXIMO" : "EVOLUIR", evolveBtn.centerX(), evolveBtn.centerY() + 5 * u,
                13, 0xFFFFFFFF, Paint.Align.CENTER);
        fillRect(c, changeBtn, 0xFF7A3FA0);
        text(c, "TROCAR RAÇA", changeBtn.centerX(), changeBtn.centerY() + 5 * u, 12, 0xFFFFFFFF, Paint.Align.CENTER);
        if (gs.toastTime > 0f) {
            text(c, gs.toast, panel.centerX(), panel.bottom - 58 * u, 12, 0xFFFFFFFF, Paint.Align.CENTER);
            gs.toastTime -= 0.016f;
        }
    }
}

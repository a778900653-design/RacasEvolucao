package com.racas.evolucao;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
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
    volatile float camPitch = 0.42f;
    volatile int viewMode = 1;
    static final float[] VIEW_D = {5.5f, 9f, 15f, 0f};
    static final String[] VIEW_NAMES = {"PERTO", "MÉDIO", "LONGE", "1ª PESSOA"};
    private final RectF viewBtn = new RectF();
    private float camLastY;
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
        menuBtn.set(W - 52 * u, 8 * u, W - 8 * u, 34 * u);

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
        if (viewBtn.contains(x, y)) {
            viewMode = (viewMode + 1) % VIEW_D.length;
            return;
        }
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
            camLastY = y;
        }
    }

    private void touchMove(int id, float x, float y) {
        if (screen == S_PLAY && id == camId) {
            camYaw += (x - camLastX) * 0.006f;
            camPitch = Math.max(-0.35f, Math.min(1.4f, camPitch + (y - camLastY) * 0.005f));
            camLastX = x;
            camLastY = y;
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

    // ------------------------------------------------------------------ estilo

    private static final int INK = 0xFFF4EEDF, MUTED = 0xFFA3AEC4, GOLD = 0xFFE9BE55, NAVY1 = 0xEE0C1220, NAVY2 = 0xEE1B2640;
    private final Path path = new Path();
    private final Typeface fBody = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface fBold = Typeface.create("sans-serif-medium", Typeface.BOLD);
    private final Typeface fTitle = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        text(c, s, x, y, size, color, al, fBody);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al, Typeface tf) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(tf);
        paint.setColor(color);
        paint.setTextSize(size * u);
        paint.setTextAlign(al);
        paint.setShadowLayer(2.2f * u, 0f, 1.2f * u, 0xB0000000);
        c.drawText(s, x, y, paint);
        paint.clearShadowLayer();
    }

    private void title(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setLetterSpacing(0.06f);
        text(c, s, x, y, size, color, al, fTitle);
        paint.setLetterSpacing(0f);
    }

    private void fillRect(Canvas c, RectF r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(color);
        c.drawRoundRect(r, 9 * u, 9 * u, paint);
    }

    private void strokeRect(Canvas c, RectF r, int color, float w) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * u);
        paint.setColor(color);
        c.drawRoundRect(r, 9 * u, 9 * u, paint);
    }

    /** Painel de vidro escuro com borda fina na cor de destaque e brilho no topo. */
    private void glass(Canvas c, RectF r, int accent) {
        float rad = 12 * u;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, r.top, 0, r.bottom, NAVY2, NAVY1, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * u);
        paint.setColor(alpha(accent, 150));
        c.drawRoundRect(r, rad, rad, paint);
        paint.setColor(0x22FFFFFF);
        paint.setStrokeWidth(1f * u);
        c.drawLine(r.left + rad, r.top + 1.5f * u, r.right - rad, r.top + 1.5f * u, paint);
    }

    /** Barra arredondada com degradê e reflexo. */
    private void pill(Canvas c, float l, float t, float w, float h, float frac, int c1, int c2) {
        rect.set(l, t, l + w, t + h);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(0xA0050810);
        c.drawRoundRect(rect, h / 2, h / 2, paint);
        float f = Math.max(0f, Math.min(1f, frac));
        if (f > 0.001f) {
            rect.set(l + 1 * u, t + 1 * u, l + 1 * u + Math.max(h - 2 * u, (w - 2 * u) * f), t + h - 1 * u);
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, c1, c2, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, h / 2, h / 2, paint);
            paint.setShader(null);
            paint.setColor(0x33FFFFFF);
            rect.set(rect.left + h * 0.3f, rect.top + h * 0.12f, rect.right - h * 0.3f, rect.top + h * 0.4f);
            c.drawRoundRect(rect, h / 4, h / 4, paint);
        }
    }

    private void bar(Canvas c, float l, float t, float w, float h, float frac, int color) {
        pill(c, l, t, w, h, frac, color, ((color >> 1) & 0x7F7F7F) | 0xFF000000);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(w * u);
        paint.setColor(col);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    /** Ícone da skill (0 projétil, 1 área, 2 investida, 3 buff). */
    private void glyph(Canvas c, int type, float cx, float cy, float r, int col) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1.4f, r * 0.14f));
        paint.setColor(col);
        switch (type) {
            case 0:
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx + r * 0.3f, cy, r * 0.32f, paint);
                paint.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - r * 0.1f, cy, cx - r * 0.8f, cy, paint);
                c.drawLine(cx - r * 0.05f, cy - r * 0.3f, cx - r * 0.6f, cy - r * 0.45f, paint);
                c.drawLine(cx - r * 0.05f, cy + r * 0.3f, cx - r * 0.6f, cy + r * 0.45f, paint);
                break;
            case 1:
                c.drawCircle(cx, cy, r * 0.35f, paint);
                for (int i = 0; i < 8; i++) {
                    float a = i * 0.7854f, ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    c.drawLine(cx + ca * r * 0.55f, cy + sa * r * 0.55f, cx + ca * r * 0.85f, cy + sa * r * 0.85f, paint);
                }
                break;
            case 2:
                for (int k = 0; k < 2; k++) {
                    float o = (k - 0.5f) * r * 0.6f;
                    path.reset();
                    path.moveTo(cx + o - r * 0.25f, cy - r * 0.55f);
                    path.lineTo(cx + o + r * 0.25f, cy);
                    path.lineTo(cx + o - r * 0.25f, cy + r * 0.55f);
                    c.drawPath(path, paint);
                }
                break;
            default:
                path.reset();
                path.moveTo(cx, cy - r * 0.75f);
                path.lineTo(cx + r * 0.6f, cy - r * 0.45f);
                path.lineTo(cx + r * 0.5f, cy + r * 0.2f);
                path.lineTo(cx, cy + r * 0.75f);
                path.lineTo(cx - r * 0.5f, cy + r * 0.2f);
                path.lineTo(cx - r * 0.6f, cy - r * 0.45f);
                path.close();
                c.drawPath(path, paint);
                c.drawLine(cx, cy - r * 0.25f, cx, cy + r * 0.25f, paint);
                c.drawLine(cx - r * 0.25f, cy, cx + r * 0.25f, cy, paint);
                break;
        }
    }

    /** Emblema vetorial de cada raça. */
    private void emblem(Canvas c, int id, float cx, float cy, float r, int col) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1.5f, r * 0.12f));
        paint.setColor(col);
        switch (id) {
            case Race.HUMANO:
                c.drawCircle(cx, cy - r * 0.35f, r * 0.28f, paint);
                rect.set(cx - r * 0.65f, cy + r * 0.05f, cx + r * 0.65f, cy + r * 1.2f);
                c.drawArc(rect, 180f, 180f, false, paint);
                break;
            case Race.AVAREZA:
                c.drawCircle(cx, cy, r * 0.75f, paint);
                c.drawCircle(cx, cy, r * 0.5f, paint);
                c.drawLine(cx, cy - r * 0.3f, cx, cy + r * 0.3f, paint);
                c.drawLine(cx - r * 0.2f, cy - r * 0.15f, cx + r * 0.2f, cy - r * 0.15f, paint);
                c.drawLine(cx - r * 0.2f, cy + r * 0.15f, cx + r * 0.2f, cy + r * 0.15f, paint);
                break;
            case Race.DIAMANTE:
                path.reset();
                path.moveTo(cx - r * 0.7f, cy - r * 0.2f);
                path.lineTo(cx - r * 0.4f, cy - r * 0.65f);
                path.lineTo(cx + r * 0.4f, cy - r * 0.65f);
                path.lineTo(cx + r * 0.7f, cy - r * 0.2f);
                path.lineTo(cx, cy + r * 0.8f);
                path.close();
                c.drawPath(path, paint);
                c.drawLine(cx - r * 0.7f, cy - r * 0.2f, cx + r * 0.7f, cy - r * 0.2f, paint);
                c.drawLine(cx - r * 0.2f, cy - r * 0.2f, cx, cy + r * 0.8f, paint);
                c.drawLine(cx + r * 0.2f, cy - r * 0.2f, cx, cy + r * 0.8f, paint);
                break;
            case Race.TRITAO:
                c.drawLine(cx, cy - r * 0.8f, cx, cy + r * 0.85f, paint);
                c.drawLine(cx - r * 0.5f, cy - r * 0.8f, cx - r * 0.5f, cy - r * 0.1f, paint);
                c.drawLine(cx + r * 0.5f, cy - r * 0.8f, cx + r * 0.5f, cy - r * 0.1f, paint);
                rect.set(cx - r * 0.5f, cy - r * 0.55f, cx + r * 0.5f, cy + r * 0.2f);
                c.drawArc(rect, 0f, 180f, false, paint);
                break;
            case Race.ANJO:
                rect.set(cx - r * 0.3f, cy - r * 0.85f, cx + r * 0.3f, cy - r * 0.55f);
                c.drawOval(rect, paint);
                for (int s = -1; s <= 1; s += 2) {
                    path.reset();
                    path.moveTo(cx + s * r * 0.15f, cy);
                    path.quadTo(cx + s * r * 0.9f, cy - r * 0.5f, cx + s * r * 0.85f, cy + r * 0.2f);
                    path.quadTo(cx + s * r * 0.6f, cy + r * 0.15f, cx + s * r * 0.55f, cy + r * 0.5f);
                    path.quadTo(cx + s * r * 0.3f, cy + r * 0.35f, cx + s * r * 0.15f, cy + r * 0.6f);
                    c.drawPath(path, paint);
                }
                break;
            case Race.CYBORGUE:
                path.reset();
                for (int i = 0; i < 6; i++) {
                    float a = i * 1.0472f + 0.5236f;
                    float px = cx + (float) Math.cos(a) * r * 0.8f, py = cy + (float) Math.sin(a) * r * 0.8f;
                    if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                }
                path.close();
                c.drawPath(path, paint);
                c.drawCircle(cx, cy, r * 0.28f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, r * 0.1f, paint);
                break;
            default:
                path.reset();
                path.moveTo(cx - r * 0.65f, cy - r * 0.85f);
                path.quadTo(cx - r * 0.75f, cy - r * 0.1f, cx - r * 0.3f, cy - r * 0.05f);
                path.moveTo(cx + r * 0.65f, cy - r * 0.85f);
                path.quadTo(cx + r * 0.75f, cy - r * 0.1f, cx + r * 0.3f, cy - r * 0.05f);
                c.drawPath(path, paint);
                c.drawCircle(cx, cy + r * 0.25f, r * 0.45f, paint);
                c.drawLine(cx - r * 0.2f, cy + r * 0.2f, cx - r * 0.08f, cy + r * 0.28f, paint);
                c.drawLine(cx + r * 0.2f, cy + r * 0.2f, cx + r * 0.08f, cy + r * 0.28f, paint);
                break;
        }
    }

    private void button(Canvas c, RectF r, String label, int c1, int c2, boolean on) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(on ? new LinearGradient(0, r.top, 0, r.bottom, c1, c2, Shader.TileMode.CLAMP) : null);
        paint.setColor(0xFF3A3F4C);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * u);
        paint.setColor(on ? 0x66FFFFFF : 0x33FFFFFF);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, paint);
        title(c, label, r.centerX(), r.centerY() + 4.5f * u, 13, on ? 0xFFFFFFFF : 0xFF9097A6, Paint.Align.CENTER);
    }

    private void roundBtn(Canvas c, int i, int col, boolean active, String label) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(bx[i], by[i] - br[i] * 0.3f, br[i] * 1.2f,
                alpha(col, active ? 230 : 110), alpha(col, active ? 120 : 60), Shader.TileMode.CLAMP));
        c.drawCircle(bx[i], by[i], br[i], paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f * u);
        paint.setColor(active ? 0xDDFFFFFF : 0x66FFFFFF);
        c.drawCircle(bx[i], by[i], br[i], paint);
        if (label != null) title(c, label, bx[i], by[i] + br[i] + 10 * u, 8, 0xCCFFFFFF, Paint.Align.CENTER);
    }

    private void minimap(Canvas c) {
        Player p = gs.p;
        float cx = W - 38 * u, cy = 78 * u, r = 32 * u, range = 900f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x99060A14);
        c.drawCircle(cx, cy, r, paint);
        c.save();
        path.reset();
        path.addCircle(cx, cy, r - 1 * u, Path.Direction.CW);
        c.clipPath(path);
        float fx = (float) Math.cos(camYaw), fy = (float) Math.sin(camYaw), rx = -fy, ry = fx;
        float sc = r / range;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f * u);
        paint.setColor(0x33FFFFFF);
        for (int z = 1; z <= Zones.COUNT; z++) {
            float zr = z * Zones.RING;
            float dx = -p.x, dy = -p.y;
            c.drawCircle(cx + (dx * rx + dy * ry) * sc, cy - (dx * fx + dy * fy) * sc, zr * sc, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        for (Enemy e : gs.enemies) {
            float dx = e.x - p.x, dy = e.y - p.y;
            if (dx * dx + dy * dy > range * range) continue;
            paint.setColor(e.peaceful ? 0xFF6AD08A : (e.boss ? 0xFFFF3030 : 0xFFE06060));
            c.drawCircle(cx + (dx * rx + dy * ry) * sc, cy - (dx * fx + dy * fy) * sc, (e.boss ? 3f : 1.8f) * u, paint);
        }
        paint.setColor(0xFFFFE070);
        for (com.racas.evolucao.game.Npc n : gs.npcs) {
            float dx = n.x - p.x, dy = n.y - p.y;
            c.drawCircle(cx + (dx * rx + dy * ry) * sc, cy - (dx * fx + dy * fy) * sc, 2.2f * u, paint);
        }
        float[] px = {GameState.PORTAL_X, -GameState.PORTAL_X};
        for (int k = 0; k < 2; k++) {
            if (k == 0 ? gs.world >= Worlds.COUNT - 1 : gs.world <= 0) continue;
            float dx = px[k] - p.x, dy = -p.y;
            paint.setColor(k == 0 ? 0xFF58B4FF : 0xFF70E090);
            c.drawCircle(cx + (dx * rx + dy * ry) * sc, cy - (dx * fx + dy * fy) * sc, 3f * u, paint);
        }
        c.restore();
        paint.setColor(0xFFFFFFFF);
        path.reset();
        path.moveTo(cx, cy - 4.5f * u);
        path.lineTo(cx + 3.2f * u, cy + 3.5f * u);
        path.lineTo(cx, cy + 1.5f * u);
        path.lineTo(cx - 3.2f * u, cy + 3.5f * u);
        path.close();
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f * u);
        paint.setColor(0xCCE9BE55);
        c.drawCircle(cx, cy, r, paint);
    }

    private void drawHud(Canvas c) {
        Player p = gs.p;
        float l = 10 * u, w = W * 0.26f;
        int rc = p.race.color;
        // retrato com nível
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(l + 22 * u, 24 * u, 26 * u, alpha(rc, 255), alpha(rc, 90), Shader.TileMode.CLAMP));
        c.drawCircle(l + 22 * u, 26 * u, 22 * u, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * u);
        paint.setColor(GOLD);
        c.drawCircle(l + 22 * u, 26 * u, 22 * u, paint);
        emblem(c, p.race.id, l + 22 * u, 24 * u, 11 * u, 0xFFFFFFFF);
        rect.set(l + 8 * u, 40 * u, l + 36 * u, 54 * u);
        fillRect(c, rect, 0xFF10182A);
        strokeRect(c, rect, GOLD, 1f);
        title(c, "Nv " + p.level, rect.centerX(), rect.centerY() + 3.6f * u, 10, GOLD, Paint.Align.CENTER);

        float bl = l + 50 * u;
        title(c, p.race.stageNames[p.stage - 1] + "  V" + p.stage, bl, 13 * u, 11, INK, Paint.Align.LEFT);
        pill(c, bl, 18 * u, w, 13 * u, p.hp / p.maxHp(), 0xFFFF6A5A, 0xFFB52238);
        text(c, (int) p.hp + " / " + (int) p.maxHp(), bl + w / 2, 28 * u, 9, 0xFFFFFFFF, Paint.Align.CENTER, fBold);
        pill(c, bl, 34 * u, w, 7 * u, p.level >= Player.MAX_LEVEL ? 1f : (float) p.xp / p.xpToNext(), 0xFF6EC8FF, 0xFF2A6FD0);
        if (p.stage == 4) {
            pill(c, bl, 44 * u, w, 6 * u, p.awakened() ? p.awakenTime / 15f : p.awakenCharge / 100f, 0xFFFFE070, 0xFFE08A20);
        }
        float ty = 66 * u;
        text(c, "Ouro " + Fmt.compact(p.gold) + "   Abates " + p.kills + "   Chefes " + p.bossKills, l, ty, 10, GOLD, Paint.Align.LEFT, fBold);
        text(c, Worlds.ZONE[gs.world][Zones.at(p.x, p.y)] + "  -  " + Worlds.NAMES[gs.world], l, ty + 13 * u, 9, INK, Paint.Align.LEFT);
        text(c, Weather.label, l, ty + 25 * u, 8, MUTED, Paint.Align.LEFT);
        if (Evolution.canEvolve(p)) {
            title(c, "PRONTO PARA EVOLUIR  (MENU)", l, ty + 40 * u, 10, 0xFF8CF0A0, Paint.Align.LEFT);
        }

        // topo direito: menu, visão, relógio, minimapa
        rect.set(W - 52 * u, 8 * u, W - 8 * u, 34 * u);
        glass(c, rect, GOLD);
        for (int i = 0; i < 3; i++) line(c, rect.centerX() - 7 * u, rect.centerY() + (i - 1) * 5 * u, rect.centerX() + 7 * u, rect.centerY() + (i - 1) * 5 * u, 1.6f, INK);
        viewBtn.set(W - 104 * u, 8 * u, W - 58 * u, 34 * u);
        glass(c, viewBtn, 0xFF7FB0FF);
        title(c, VIEW_NAMES[viewMode], viewBtn.centerX(), viewBtn.centerY() + 3.8f * u, 9, INK, Paint.Align.CENTER);
        int hh = (int) gs.hour, mm = (int) ((gs.hour - hh) * 60f);
        text(c, String.format("%02d:%02d", hh, mm), W - 8 * u, 118 * u, 11, INK, Paint.Align.RIGHT, fBold);
        text(c, hh >= 6 && hh < 18 ? "dia" : "noite", W - 8 * u, 129 * u, 8, MUTED, Paint.Align.RIGHT);
        minimap(c);

        // skills
        for (int i = 0; i < 4; i++) {
            Skill s = p.race.skills[i];
            boolean unlocked = p.skillUnlocked(i);
            roundBtn(c, i, unlocked ? p.race.color : 0xFF555A66, unlocked && p.cd[i] <= 0f, s.name);
            if (unlocked && p.cd[i] > 0f) {
                rect.set(bx[i] - br[i], by[i] - br[i], bx[i] + br[i], by[i] + br[i]);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xB0000000);
                c.drawArc(rect, -90f, 360f * Math.min(1f, p.cd[i] / s.cooldown), true, paint);
            }
            glyph(c, s.type, bx[i], by[i] - 2 * u, br[i] * 0.62f, unlocked ? 0xFFFFFFFF : 0x88FFFFFF);
            title(c, unlocked ? KEYS[i] : "V" + s.unlock, bx[i], by[i] + br[i] * 0.78f, 8, unlocked ? 0xDDFFFFFF : 0xAAFFFFFF, Paint.Align.CENTER);
        }
        roundBtn(c, 4, 0xFFE24848, atkId != -1, null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFFFFFFF);
        c.drawLine(bx[4] - 12 * u, by[4] + 12 * u, bx[4] + 12 * u, by[4] - 12 * u, paint);
        c.drawLine(bx[4] - 14 * u, by[4] + 6 * u, bx[4] - 6 * u, by[4] + 14 * u, paint);
        if (p.stage == 4) {
            boolean ready = p.awakenCharge >= 100f && !p.awakened();
            roundBtn(c, 5, 0xFFFFC840, ready, "Despertar");
            title(c, "D", bx[5], by[5] + 5 * u, 14, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        roundBtn(c, 6, 0xFF58A8F0, true, null);
        path.reset();
        path.moveTo(bx[6] - 8 * u, by[6] + 3 * u);
        path.lineTo(bx[6], by[6] - 6 * u);
        path.lineTo(bx[6] + 8 * u, by[6] + 3 * u);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f * u);
        paint.setColor(0xFFFFFFFF);
        c.drawPath(path, paint);
        c.drawLine(bx[6] - 6 * u, by[6] + 9 * u, bx[6] + 6 * u, by[6] + 9 * u, paint);
        if (gs.nearNpc != null) {
            roundBtn(c, 7, 0xFF3DBE68, true, null);
            title(c, "FALAR", bx[7], by[7] + 4 * u, 10, 0xFFFFFFFF, Paint.Align.CENTER);
        }

        // diálogo
        if (gs.dialogTime > 0f && gs.dialog.length() > 0) {
            String[] ln = gs.dialog.split("\\|");
            float bw = W * 0.46f, bh = (30 + 13 * ln.length) * u, bl2 = W * 0.27f, bt = 62 * u;
            rect.set(bl2, bt, bl2 + bw, bt + bh);
            glass(c, rect, GOLD);
            title(c, gs.dialogWho, bl2 + 12 * u, bt + 16 * u, 11, GOLD, Paint.Align.LEFT);
            for (int i = 0; i < ln.length; i++) text(c, ln[i], bl2 + 12 * u, bt + (31 + 13 * i) * u, 10, INK, Paint.Align.LEFT);
        }
        // joystick
        if (joyId != -1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * u);
            paint.setColor(0x66FFFFFF);
            c.drawCircle(joyCx, joyCy, 55 * u, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(joyCx + joyX, joyCy + joyY, 24 * u, 0xDDFFFFFF, 0x55FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(joyCx + joyX, joyCy + joyY, 22 * u, paint);
            paint.setShader(null);
        }
        if (gs.toastTime > 0f && gs.toast.length() > 0) {
            title(c, gs.toast, W / 2f, 52 * u, 16, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        if (gs.p.level <= 1 && gs.p.kills < 3) {
            text(c, "Esquerda: andar   |   Direita (vazio): girar e inclinar a câmera   |   VISÃO: troca a distância",
                    W / 2f, H - 12 * u, 9, 0xCCFFFFFF, Paint.Align.CENTER);
        }
    }

    private void statBar(Canvas c, String name, float v, float x, float y, float w, int col) {
        text(c, name, x, y + 6 * u, 8, MUTED, Paint.Align.LEFT);
        pill(c, x + 30 * u, y, w - 30 * u, 7 * u, (v - 0.5f) / 1.1f, col, ((col >> 1) & 0x7F7F7F) | 0xFF000000);
    }

    private void drawRaceScreen(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, H, 0xD0070B16, 0xE60F1830, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(null);
        title(c, changing ? "TROCAR DE RAÇA" : "ESCOLHA SUA RAÇA", 16 * u, 30 * u, 20, INK, Paint.Align.LEFT);
        text(c, changing ? "Você volta ao estágio V1." : "Cada raça tem passiva, skills e evolução próprias.", 16 * u, 42 * u, 9, MUTED, Paint.Align.LEFT);
        for (int i = 0; i < cards.length; i++) {
            Race r = Race.ALL[i];
            RectF rc = cards[i];
            boolean sel = i == selRace;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, rc.top, 0, rc.bottom, alpha(r.color, sel ? 190 : 80), 0xEE0C1220, Shader.TileMode.CLAMP));
            c.drawRoundRect(rc, 12 * u, 12 * u, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((sel ? 2.6f : 1.1f) * u);
            paint.setColor(sel ? GOLD : alpha(r.color, 140));
            c.drawRoundRect(rc, 12 * u, 12 * u, paint);
            emblem(c, r.id, rc.centerX(), rc.top + rc.height() * 0.4f, Math.min(rc.width(), rc.height()) * 0.26f, sel ? 0xFFFFFFFF : 0xCCFFFFFF);
            title(c, r.name, rc.centerX(), rc.bottom - 14 * u, 12, INK, Paint.Align.CENTER);
            if (changing && gs.p.hasRace() && gs.p.race.id == i) {
                text(c, "atual", rc.centerX(), rc.bottom - 4 * u, 8, GOLD, Paint.Align.CENTER);
            }
        }

        Race r = Race.ALL[selRace];
        rect.set(W * 0.66f, 8 * u, W - 8 * u, H - 112 * u);
        glass(c, rect, r.color);
        float x = rect.left + 14 * u, y = rect.top + 26 * u, ln = 13 * u;
        title(c, r.name.toUpperCase(), x, y, 19, r.color, Paint.Align.LEFT);
        y += ln;
        text(c, r.tagline, x, y, 9, INK, Paint.Align.LEFT);
        y += ln;
        text(c, "Passiva: " + r.passive, x, y, 8, GOLD, Paint.Align.LEFT);
        y += ln * 0.8f;
        float sw = rect.width() / 2f - 20 * u;
        statBar(c, "Vida", r.hpMul, x, y, sw, 0xFFE86A60);
        statBar(c, "Ataque", r.atkMul, x + sw + 14 * u, y, sw, 0xFFF0B050);
        y += ln * 0.8f;
        statBar(c, "Defesa", r.defMul, x, y, sw, 0xFF60A8F0);
        statBar(c, "Veloc.", r.spdMul, x + sw + 14 * u, y, sw, 0xFF70E090);
        y += ln * 1.3f;
        for (int i = 0; i < 4; i++) {
            Skill s = r.skills[i];
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(alpha(r.color, 90));
            c.drawCircle(x + 7 * u, y - 3 * u, 7.5f * u, paint);
            glyph(c, s.type, x + 7 * u, y - 3 * u, 5.5f * u, 0xFFFFFFFF);
            text(c, KEYS[i] + "  " + s.name + "  -  " + s.typeName() + "  (V" + s.unlock + ")", x + 20 * u, y, 8.5f, INK, Paint.Align.LEFT);
            y += ln * 0.95f;
        }
        y += ln * 0.2f;
        StringBuilder ev = new StringBuilder();
        for (int i = 0; i < 4; i++) ev.append(i == 0 ? "" : "  >  ").append(r.stageNames[i]);
        text(c, ev.toString(), x, y, 7.5f, MUTED, Paint.Align.LEFT);

        boolean free = !gs.p.hasRace();
        String label = free ? "COMEÇAR" : "TROCAR  " + GameState.RACE_CHANGE_COST + " ouro";
        boolean can = free || (gs.p.race.id != selRace && gs.p.gold >= GameState.RACE_CHANGE_COST);
        button(c, startBtn, label, 0xFF58D080, 0xFF1F8F4A, can);
        if (changing) button(c, cancelBtn, "CANCELAR", 0xFFD05858, 0xFF8F2A2A, true);
        if (gs.toastTime > 0f) {
            text(c, gs.toast, W * 0.33f, H - 6 * u, 11, 0xFFFFA0A0, Paint.Align.CENTER);
            gs.toastTime -= 0.016f;
        }
    }

    private void drawMenu(Canvas c) {
        Player p = gs.p;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xB0000208);
        c.drawRect(0, 0, W, H, paint);
        glass(c, panel, p.race.color);

        float x = panel.left + 18 * u, y = panel.top + 30 * u, ln = 14 * u;
        emblem(c, p.race.id, x + 14 * u, y - 7 * u, 14 * u, p.race.color);
        title(c, p.race.stageNames[p.stage - 1].toUpperCase(), x + 38 * u, y - 4 * u, 18, p.race.color, Paint.Align.LEFT);
        text(c, "V" + p.stage + "   Nível " + p.level + "   Ouro " + p.gold + "   Mortes " + gs.deaths, x + 38 * u, y + 9 * u, 9.5f, GOLD, Paint.Align.LEFT);
        y += ln * 1.9f;
        text(c, "Passiva: " + p.race.passive, x, y, 9, INK, Paint.Align.LEFT);
        y += ln * 1.4f;

        title(c, "EVOLUÇÃO", x, y, 12, INK, Paint.Align.LEFT);
        y += ln;
        for (String s : Evolution.describe(p)) {
            boolean ok = s.startsWith("[v]");
            boolean todo = s.startsWith("[ ]");
            String t = (ok || todo) ? s.substring(3).trim() : s;
            if (ok || todo) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ok ? 0xFF58D080 : 0x55FFFFFF);
                c.drawCircle(x + 4 * u, y - 3 * u, 3.4f * u, paint);
            }
            text(c, t, x + ((ok || todo) ? 14 * u : 0), y, 9, ok ? 0xFF9CF0B4 : INK, Paint.Align.LEFT);
            y += ln * 0.9f;
        }

        float rx = panel.centerX() + 14 * u, ry = panel.top + 30 * u;
        title(c, "SKILLS", rx, ry + 2 * u, 12, INK, Paint.Align.LEFT);
        ry += ln * 1.1f;
        for (int i = 0; i < 4; i++) {
            Skill s = p.race.skills[i];
            boolean un = p.skillUnlocked(i);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(un ? alpha(p.race.color, 120) : 0x44888888);
            c.drawCircle(rx + 9 * u, ry - 3 * u, 9 * u, paint);
            glyph(c, s.type, rx + 9 * u, ry - 3 * u, 7 * u, un ? 0xFFFFFFFF : 0x88FFFFFF);
            text(c, KEYS[i] + "   " + s.name, rx + 24 * u, ry - 3 * u, 10, un ? INK : 0xFF7A8296, Paint.Align.LEFT, fBold);
            text(c, un ? s.typeName() + "  -  recarga " + (int) s.cooldown + "s" : "libera no estágio V" + s.unlock, rx + 24 * u, ry + 7 * u, 8, MUTED, Paint.Align.LEFT);
            ry += ln * 1.55f;
        }

        button(c, backBtn, "VOLTAR", 0xFF5C6C90, 0xFF343F5C, true);
        boolean can = Evolution.canEvolve(p);
        button(c, evolveBtn, p.stage >= Evolution.MAX_STAGE ? "MÁXIMO" : "EVOLUIR", 0xFF58D080, 0xFF1F8F4A, can);
        button(c, changeBtn, "TROCAR RAÇA", 0xFFA868D8, 0xFF6A3A9A, true);
        if (gs.toastTime > 0f) {
            text(c, gs.toast, panel.centerX(), panel.bottom - 58 * u, 12, 0xFFFFFFFF, Paint.Align.CENTER);
            gs.toastTime -= 0.016f;
        }
    }
}

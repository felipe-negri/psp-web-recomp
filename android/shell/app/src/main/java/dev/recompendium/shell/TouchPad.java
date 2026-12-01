package dev.recompendium.shell;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import org.libsdl.app.RecompPad;

import java.util.ArrayList;
import java.util.List;

/**
 * Controle de toque desenhado por cima do jogo, com o layout do console (rc_pad). O estado vai para o SDL
 * como um gamepad Android (RecompPad), então o runtime lê igual a um controle físico. Cada dedo fica com
 * o controle que tocou primeiro; o analógico segue o dedo. Some quando um controle físico é usado.
 * Tamanho = menor lado da tela / 10, igual em retrato e paisagem; em retrato as fileiras descem.
 */
final class TouchPad extends View {
    private static final int BUTTON = 0, PILL = 1, DPAD = 2, STICK = 3, TRIGGER = 4;

    private static final class Control {
        final int type; final String label; final int key; final int axis; // key: KeyEvent, axis: 0 (esq) / 2 (dir) / 4,5 (gatilho)
        RectF box = new RectF(); float cx, cy, r;
        boolean on; float ax, ay;
        Control(int type, String label, int key, int axis) { this.type = type; this.label = label; this.key = key; this.axis = axis; }
    }

    private final List<Control> controls = new ArrayList<>();
    private final Control[] owner = new Control[16];
    private final float[] px = new float[16], py = new float[16];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String layout;
    private boolean visible = true;
    private Control dpad, lstick, rstick, start, select;
    private final List<Control> face = new ArrayList<>(), left = new ArrayList<>(), right = new ArrayList<>();

    TouchPad(Context c, String layout) {
        super(c);
        this.layout = layout;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3f);
        line.setColor(0xB0FFFFFF);
        text.setColor(0xD0FFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        build(layout);
    }

    private Control add(List<Control> into, int type, String label, int key, int axis) {
        Control c = new Control(type, label, key, axis);
        controls.add(c);
        if (into != null) into.add(c);
        return c;
    }

    // botões de face pela posição: norte, leste, sul, oeste (SDL: Y, B, A, X)
    private void diamond(String n, String e, String s, String w) {
        add(face, BUTTON, n, KeyEvent.KEYCODE_BUTTON_Y, -1);
        add(face, BUTTON, e, KeyEvent.KEYCODE_BUTTON_B, -1);
        add(face, BUTTON, s, KeyEvent.KEYCODE_BUTTON_A, -1);
        add(face, BUTTON, w, KeyEvent.KEYCODE_BUTTON_X, -1);
    }

    private void build(String l) {
        dpad = add(null, DPAD, "", 0, -1);
        String st = "START", se = "SELECT";
        switch (l) {
            case "gb": case "gbc": case "nes":
                add(face, BUTTON, "B", KeyEvent.KEYCODE_BUTTON_A, -1);
                add(face, BUTTON, "A", KeyEvent.KEYCODE_BUTTON_B, -1);
                break;
            case "gba":
                add(face, BUTTON, "B", KeyEvent.KEYCODE_BUTTON_A, -1);
                add(face, BUTTON, "A", KeyEvent.KEYCODE_BUTTON_B, -1);
                add(left, PILL, "L", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R", KeyEvent.KEYCODE_BUTTON_R1, -1);
                break;
            case "genesis":
                // A B C em fila; X Y Z em cima (controle de 6 botões); Mode = Select
                add(face, BUTTON, "A", KeyEvent.KEYCODE_BUTTON_X, -1);
                add(face, BUTTON, "B", KeyEvent.KEYCODE_BUTTON_A, -1);
                add(face, BUTTON, "C", KeyEvent.KEYCODE_BUTTON_B, -1);
                add(face, BUTTON, "X", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(face, BUTTON, "Y", KeyEvent.KEYCODE_BUTTON_Y, -1);
                add(face, BUTTON, "Z", KeyEvent.KEYCODE_BUTTON_R1, -1);
                se = "MODE";
                break;
            case "n64":
                lstick = add(null, STICK, "", 0, 0);
                rstick = add(null, STICK, "C", 0, 2); // botões C = analógico direito nos ports N64Recomp
                add(face, BUTTON, "B", KeyEvent.KEYCODE_BUTTON_X, -1);
                add(face, BUTTON, "A", KeyEvent.KEYCODE_BUTTON_A, -1);
                add(left, TRIGGER, "Z", 0, 4);
                add(left, PILL, "L", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R", KeyEvent.KEYCODE_BUTTON_R1, -1);
                se = null;
                break;
            case "gc": case "ngc":
                lstick = add(null, STICK, "", 0, 0);
                rstick = add(null, STICK, "C", 0, 2);
                diamond("Y", "A", "B", "X");
                add(left, TRIGGER, "L", 0, 4);
                add(right, TRIGGER, "R", 0, 5);
                add(right, PILL, "Z", KeyEvent.KEYCODE_BUTTON_R1, -1);
                se = null;
                break;
            case "dc":
                lstick = add(null, STICK, "", 0, 0);
                diamond("Y", "B", "A", "X");
                add(left, TRIGGER, "L", 0, 4);
                add(right, TRIGGER, "R", 0, 5);
                se = null;
                break;
            case "psp":
                lstick = add(null, STICK, "", 0, 0);
                diamond("△", "○", "×", "□");
                add(left, PILL, "L", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R", KeyEvent.KEYCODE_BUTTON_R1, -1);
                break;
            case "switch":
                lstick = add(null, STICK, "", 0, 0);
                rstick = add(null, STICK, "", 0, 2);
                diamond("X", "A", "B", "Y");
                add(left, TRIGGER, "ZL", 0, 4);
                add(left, PILL, "L", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R", KeyEvent.KEYCODE_BUTTON_R1, -1);
                add(right, TRIGGER, "ZR", 0, 5);
                st = "+"; se = "−";
                break;
            case "snes":
                diamond("X", "A", "B", "Y");
                add(left, PILL, "L", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R", KeyEvent.KEYCODE_BUTTON_R1, -1);
                break;
            default: // ps1, ps2, ps3, ps4
                lstick = add(null, STICK, "", 0, 0);
                rstick = add(null, STICK, "", 0, 2);
                diamond("△", "○", "×", "□");
                add(left, TRIGGER, "L2", 0, 4);
                add(left, PILL, "L1", KeyEvent.KEYCODE_BUTTON_L1, -1);
                add(right, PILL, "R1", KeyEvent.KEYCODE_BUTTON_R1, -1);
                add(right, TRIGGER, "R2", 0, 5);
                if (l.equals("ps4")) { st = "OPTIONS"; se = "SHARE"; }
                break;
        }
        start = add(null, PILL, st, KeyEvent.KEYCODE_BUTTON_START, -1);
        if (se != null) select = add(null, PILL, se, KeyEvent.KEYCODE_BUTTON_SELECT, -1);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float u = Math.min(w, h) / 10f;
        boolean portrait = h > w;
        boolean sticks = lstick != null;
        // linhas: analógicos embaixo; D-pad e botões de face acima deles (ou embaixo, sem analógico)
        float stickY = h - (portrait ? 2.0f : 2.4f) * u;
        float rowY = sticks ? h - (portrait ? 5.3f : 6.3f) * u : h - (portrait ? 2.6f : 2.8f) * u;
        float lx = 2.3f * u, rx = w - 2.3f * u;
        if (lstick != null) { lstick.cx = lx; lstick.cy = stickY; lstick.r = 1.6f * u; }
        if (rstick != null) { rstick.cx = rx; rstick.cy = stickY; rstick.r = (layout.equals("n64") || layout.equals("gc") || layout.equals("ngc") ? 1.2f : 1.6f) * u; }
        dpad.cx = lx; dpad.cy = rowY; dpad.r = 1.6f * u;
        float br = 0.55f * u, s = 1.15f * u;
        int n = face.size();
        for (int i = 0; i < n; i++) {
            Control c = face.get(i);
            c.r = br;
            if (n == 4) { // norte, leste, sul, oeste
                float[][] at = { { 0, -s }, { s, 0 }, { 0, s }, { -s, 0 } };
                c.cx = rx + at[i][0]; c.cy = rowY + at[i][1];
            } else if (n == 2) { // B embaixo à esquerda, A em cima à direita
                c.cx = rx + (i == 0 ? -0.8f : 0.8f) * u; c.cy = rowY + (i == 0 ? 0.5f : -0.5f) * u; c.r = 0.75f * u;
            } else { // Mega Drive: A B C embaixo, X Y Z em cima
                int col = i % 3, row = i / 3;
                // compacto e puxado pra borda: no retrato Start/Mode ficam logo à esquerda
                c.cx = rx + (col - 1) * 1.15f * u + 0.15f * u + row * 0.25f * u; c.cy = rowY + (row == 0 ? 0.6f : -0.75f) * u;
                c.r = row == 0 ? 0.55f * u : 0.42f * u;
            }
        }
        // ombros: da borda para dentro
        for (int i = 0; i < left.size(); i++) left.get(i).box.set((0.2f + 2.3f * i) * u, 0.3f * u, (2.1f + 2.3f * i) * u, 1.1f * u);
        for (int i = 0; i < right.size(); i++) right.get(right.size() - 1 - i).box.set(w - (2.1f + 2.3f * i) * u, 0.3f * u, w - (0.2f + 2.3f * i) * u, 1.1f * u);
        // Start/Select: paisagem = embaixo no meio; retrato = entre D-pad e botões, um sobre o outro
        Control[] center = select != null ? new Control[] { select, start } : new Control[] { start };
        for (int i = 0; i < center.length; i++) {
            Control c = center[i];
            if (portrait) {
                float top = center.length == 2 ? (i == 0 ? rowY - 1.0f * u : rowY + 0.2f * u) : rowY - 0.4f * u;
                c.box.set(w / 2 - 1.05f * u, top, w / 2 + 1.05f * u, top + 0.8f * u);
            } else {
                float x0 = center.length == 2 ? (i == 0 ? w / 2 - 2.6f * u : w / 2 + 0.4f * u) : w / 2 - 1.1f * u;
                c.box.set(x0, h - 1.1f * u, x0 + 2.2f * u, h - 0.4f * u);
            }
        }
        text.setTextSize(0.42f * u);
    }

    private Control hit(float x, float y) {
        for (Control c : controls) {
            if (c.type == PILL || c.type == TRIGGER) { if (c.box.contains(x, y)) return c; }
        }
        for (Control c : new Control[] { lstick, rstick, dpad }) {
            if (c != null && Math.hypot(x - c.cx, y - c.cy) < c.r * 1.35f) return c;
        }
        Control best = null; double bd = 0;
        for (Control c : face) {
            double d = Math.hypot(x - c.cx, y - c.cy);
            if (d < c.r * 1.7f && (best == null || d < bd)) { best = c; bd = d; }
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!visible) { visible = true; invalidate(); }
        int a = e.getActionMasked(), idx = e.getActionIndex();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            int id = e.getPointerId(idx);
            if (id < 16) owner[id] = hit(e.getX(idx), e.getY(idx));
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            int id = e.getPointerId(idx);
            if (id < 16) owner[id] = null;
        } else if (a == MotionEvent.ACTION_CANCEL) {
            java.util.Arrays.fill(owner, null);
        }
        for (int i = 0; i < e.getPointerCount(); i++) {
            int id = e.getPointerId(i);
            if (id < 16) { px[id] = e.getX(i); py[id] = e.getY(i); }
        }
        update();
        return true;
    }

    void hideForController() { if (visible) { visible = false; postInvalidate(); } }

    private static final int[] DIR = { KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT };
    private final boolean[] dirOn = new boolean[4];

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // o gamepad de toque já existe antes do primeiro toque (senão o runtime ainda não abriu o controle
        // quando o primeiro botão chega, e esse aperto se perde)
        postDelayed(RecompPad::ensure, 1500);
    }

    private void update() {
        // criado agora: espera o runtime abrir o controle antes de mandar os botões
        if (RecompPad.ensure()) { postDelayed(this::update, 300); return; }
        boolean[] dir = new boolean[4];
        for (Control c : controls) { c.ax = 0; c.ay = 0; }
        List<Control> pressed = new ArrayList<>();
        for (int id = 0; id < 16; id++) {
            Control c = owner[id];
            if (c == null) continue;
            float dx = px[id] - c.cx, dy = py[id] - c.cy;
            if (c.type == STICK) {
                c.ax = clamp(dx / c.r); c.ay = clamp(dy / c.r);
            } else if (c.type == DPAD) {
                float dead = 0.25f * c.r;
                if (dy < -dead) dir[0] = true;
                if (dx > dead) dir[1] = true;
                if (dy > dead) dir[2] = true;
                if (dx < -dead) dir[3] = true;
            } else pressed.add(c);
        }
        for (int i = 0; i < 4; i++) if (dir[i] != dirOn[i]) { dirOn[i] = dir[i]; RecompPad.button(DIR[i], dir[i]); }
        for (Control c : controls) {
            if (c.type == STICK) {
                RecompPad.axis(c.axis, c.ax);
                RecompPad.axis(c.axis + 1, c.ay);
                continue;
            }
            if (c.type == DPAD) continue;
            boolean on = pressed.contains(c);
            if (on == c.on) continue;
            c.on = on;
            if (c.type == TRIGGER) RecompPad.axis(c.axis, on ? 1f : -1f);
            else RecompPad.button(c.key, on);
        }
        invalidate();
    }

    private static float clamp(float v) { return Math.max(-1f, Math.min(1f, v)); }

    @Override
    protected void onDraw(Canvas cv) {
        if (!visible) return;
        for (Control c : controls) {
            switch (c.type) {
                case STICK: {
                    fill.setColor(0x24FFFFFF);
                    cv.drawCircle(c.cx, c.cy, c.r, fill);
                    cv.drawCircle(c.cx, c.cy, c.r, line);
                    fill.setColor(0x70FFFFFF);
                    cv.drawCircle(c.cx + c.ax * c.r, c.cy + c.ay * c.r, 0.6f * c.r, fill);
                    if (!c.label.isEmpty()) cv.drawText(c.label, c.cx, c.cy - c.r - 0.1f * text.getTextSize(), text);
                    break;
                }
                case DPAD: {
                    float a = 0.34f * c.r, o = 0.66f * c.r;
                    float[][] off = { { 0, -o }, { o, 0 }, { 0, o }, { -o, 0 } };
                    for (int i = 0; i < 4; i++) {
                        RectF r = new RectF(c.cx + off[i][0] - a, c.cy + off[i][1] - a, c.cx + off[i][0] + a, c.cy + off[i][1] + a);
                        fill.setColor(dirOn[i] ? 0x90FFFFFF : 0x30FFFFFF);
                        cv.drawRoundRect(r, 8, 8, fill);
                        cv.drawRoundRect(r, 8, 8, line);
                    }
                    break;
                }
                case BUTTON: {
                    fill.setColor(c.on ? 0x90FFFFFF : 0x30FFFFFF);
                    cv.drawCircle(c.cx, c.cy, c.r, fill);
                    cv.drawCircle(c.cx, c.cy, c.r, line);
                    cv.drawText(c.label, c.cx, c.cy + text.getTextSize() * 0.35f, text);
                    break;
                }
                default: { // PILL, TRIGGER
                    fill.setColor(c.on ? 0x90FFFFFF : 0x30FFFFFF);
                    float rr = c.box.height() / 2;
                    cv.drawRoundRect(c.box, rr, rr, fill);
                    cv.drawRoundRect(c.box, rr, rr, line);
                    cv.drawText(c.label, c.box.centerX(), c.box.centerY() + text.getTextSize() * 0.35f, text);
                }
            }
        }
    }
}

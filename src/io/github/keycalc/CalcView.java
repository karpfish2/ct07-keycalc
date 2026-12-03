package io.github.keycalc;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.view.View;

/**
 * Весь экран — один View: дисплей (выражение + результат), «крестовина» 3×3, повторяющая
 * D-pad телефона, бар софт-клавиш и выдвижная панель (меню/история). Никаких вложенных View.
 *
 * Ячейки 3×3:      AC  |  +  |  ⌫          (зелёная | вверх | правая софт)
 *                  ×   |  =  |  ÷          (влево   |  OK   | вправо)
 *                  ,   |  −  |  Fn         (*       | вниз  | #)
 */
final class CalcView extends View {
    static final int TL = 0, UP = 1, TR = 2, LEFT = 3, CENTER = 4, RIGHT = 5, BL = 6, DOWN = 7, BR = 8;

    private static final String[] MAIN = {"AC", "+", "⌫", "×", "=", "÷", ",", "−", "Fn"};
    private static final String[] FN = {"AC", "(", "⌫", "√", "±", "%", ",", ")", "Fn"};
    private static final int GREEN = 0xFF34A853;

    /** Выдвижная панель-список. */
    static final class Sheet {
        String title, empty;
        String[] main = new String[0], value, sub;
        boolean[] adjust;
        int sel, top, kind;

        int size() {
            return main.length;
        }
    }

    ThemeColors t;
    Calculator calc;
    boolean fn;
    Sheet sheet;

    private final float d, baseSp;
    private float sp, fontScale = 1f;
    private int pressed = -1;
    private String snack;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF r = new RectF();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path icon = new Path();

    private float pad, gap, softH, cellW, cellH, gridTop, dispBottom;

    private final Runnable unpress = new Runnable() {
        @Override
        public void run() {
            pressed = -1;
            invalidate();
        }
    };
    private final Runnable hideSnack = new Runnable() {
        @Override
        public void run() {
            snack = null;
            invalidate();
        }
    };

    CalcView(Context c) {
        super(c);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        d = dm.density;
        baseSp = dm.scaledDensity;
        sp = baseSp;
        text.setTextAlign(Paint.Align.LEFT);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void setFontScale(float s) {
        fontScale = s;
        sp = baseSp * s;
        relayout();
        invalidate();
    }

    /** Короткая «вспышка» ячейки — отклик на нажатие физической кнопки. */
    void flash(int cell) {
        pressed = cell;
        removeCallbacks(unpress);
        postDelayed(unpress, 150);
        invalidate();
    }

    void showSnack(String s) {
        snack = s;
        removeCallbacks(hideSnack);
        postDelayed(hideSnack, 1600);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        relayout();
    }

    private void relayout() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        pad = 8 * d;
        gap = 6 * d;
        softH = Math.max(28 * d, 15 * sp * 1.9f);
        cellW = (w - 2 * pad - 2 * gap) / 3;
        float avail = h - softH;
        cellH = (avail * 0.54f - pad - 2 * gap) / 3;
        cellH = Math.max(40 * d, Math.min(cellH, cellW));
        gridTop = avail - pad - 3 * cellH - 2 * gap;
        dispBottom = gridTop - gap * 1.5f;
    }

    // ---------------- отрисовка ----------------

    @Override
    protected void onDraw(Canvas c) {
        if (t == null || calc == null) return;
        int w = getWidth(), h = getHeight();
        c.drawColor(t.surface);
        drawDisplay(c, w);
        for (int i = 0; i < 9; i++) drawCell(c, i);
        if (sheet != null) {
            fill.setColor(t.scrim);
            c.drawRect(0, 0, w, h, fill);
            drawSheet(c, w, h);
        }
        drawSoftBar(c, w, h);
        if (snack != null) drawSnack(c, w, h);
    }

    private void drawDisplay(Canvas c, int w) {
        float rad = 24 * d;
        fill.setColor(t.surfaceContainer);
        r.set(0, -rad, w, dispBottom);
        c.drawRoundRect(r, rad, rad, fill);

        if (fn) {
            text.setTypeface(medium);
            text.setTextSize(13 * sp);
            float tw = text.measureText("Fn");
            float ch = 13 * sp * 1.6f;
            r.set(12 * d, 10 * d, 12 * d + tw + 20 * d, 10 * d + ch);
            fill.setColor(t.primary);
            c.drawRoundRect(r, ch / 2, ch / 2, fill);
            text.setColor(t.onPrimary);
            c.drawText("Fn", r.left + 10 * d, r.centerY() - (text.ascent() + text.descent()) / 2, text);
        }

        float right = w - 16 * d, maxW = w - 32 * d, bottom = dispBottom - 12 * d;
        boolean ev = calc.evaluated;
        String expr = Calculator.display(calc.e);
        String big, small;
        int bigColor, smallColor = t.onSurfaceVariant;
        boolean caret = false;
        if (ev) {
            small = expr + Calculator.THIN + "=";
            big = Calculator.formatResult(calc.result);
            bigColor = t.primary;
        } else {
            big = expr.isEmpty() ? "0" : expr;
            bigColor = expr.isEmpty() ? t.onSurfaceVariant : t.onSurface;
            caret = true;
            if (calc.error != null) {
                small = calc.error;
                smallColor = t.error;
            } else {
                String p = calc.preview();
                small = p == null ? "" : Calculator.formatResult(p);
            }
        }

        // Нижняя строка — результат (после «=» крупно) или предпросмотр/ошибка (мелко).
        TextPaint lower = text;
        String lowerStr;
        float lowerBase;
        if (ev) {
            lowerStr = fit(big, lower, 40 * sp, 20 * sp, maxW, light);
            lower.setColor(bigColor);
        } else {
            lowerStr = fit(small, lower, 20 * sp, 14 * sp, maxW, regular);
            lower.setColor(smallColor);
        }
        lowerBase = bottom - lower.descent();
        float lowerTop = lowerBase + lower.ascent();
        c.drawText(lowerStr, right - lower.measureText(lowerStr), lowerBase, lower);

        // Верхняя строка — выражение (крупно, пока набираем) или «выражение =» (мелко).
        String upperStr;
        float caretW = caret ? 3 * d : 0;
        if (ev) {
            upperStr = fit(small, text, 20 * sp, 14 * sp, maxW, regular);
            text.setColor(smallColor);
        } else {
            upperStr = fit(big, text, 40 * sp, 20 * sp, maxW - caretW, light);
            text.setColor(bigColor);
        }
        float upperBase = lowerTop - 4 * d - text.descent();
        float x = right - caretW - text.measureText(upperStr);
        c.drawText(upperStr, x, upperBase, text);
        if (caret && !expr.isEmpty()) {
            fill.setColor(t.primary);
            c.drawRect(right - 2 * d, upperBase + text.ascent() * 0.85f, right, upperBase + text.descent() * 0.6f, fill);
        }
    }

    /**
     * Подбирает размер шрифта, чтобы строка влезла в ширину; если не влезает и на минимальном —
     * обрезает начало (важен конец выражения, который сейчас набирается).
     */
    private String fit(String s, TextPaint p, float max, float min, float width, Typeface tf) {
        p.setTypeface(tf);
        p.setTextSize(max);
        float tw = p.measureText(s);
        if (tw <= width) return s;
        float size = Math.max(min, max * width / tw);
        p.setTextSize(size);
        while (size > min && p.measureText(s) > width) {
            size = Math.max(min, size - sp);
            p.setTextSize(size);
        }
        if (p.measureText(s) <= width) return s;
        int start = 1;
        while (start < s.length() && p.measureText("…" + s.substring(start)) > width) start++;
        return "…" + s.substring(start);
    }

    private void drawCell(Canvas c, int i) {
        int row = i / 3, col = i % 3;
        float x = pad + col * (cellW + gap), y = gridTop + row * (cellH + gap);
        r.set(x, y, x + cellW, y + cellH);
        boolean arrow = i == UP || i == DOWN || i == LEFT || i == RIGHT;
        int bg, fg;
        if (i == CENTER) {
            bg = t.primary;
            fg = t.onPrimary;
        } else if (arrow) {
            bg = fn ? t.primaryContainer : t.secondaryContainer;
            fg = fn ? t.onPrimaryContainer : t.onSecondaryContainer;
        } else if (i == BR && fn) {
            bg = t.primary;
            fg = t.onPrimary;
        } else {
            bg = t.surfaceContainerHigh;
            fg = i == TL ? t.primary : t.onSurface;
        }
        boolean down = pressed == i;
        float rad = down ? 12 * d : cellH / 2;
        fill.setColor(bg);
        c.drawRoundRect(r, rad, rad, fill);
        if (down) {
            fill.setColor(ThemeColors.withAlpha(fg, 0x30));
            c.drawRoundRect(r, rad, rad, fill);
        }

        String label = (fn ? FN : MAIN)[i];
        boolean corner = !arrow && i != CENTER;
        text.setTypeface(i == CENTER || arrow ? regular : medium);
        text.setTextSize((corner ? 18 : 26) * sp);
        if (label.equals("AC") || label.equals("Fn")) text.setTextSize(16 * sp);
        text.setColor(fg);
        if (i == TR) {
            drawBackspace(c, r.centerX(), r.centerY(), fg);
        } else {
            float tw = text.measureText(label);
            float base = r.centerY() - (text.ascent() + text.descent()) / 2;
            c.drawText(label, r.centerX() - tw / 2, base, text);
        }

        if (!corner) return;
        // Подсказка, какая физическая кнопка: зелёная точка, черта софт-клавиши, «*», «#».
        float cx = r.left + 14 * d, cy = r.centerY();
        int hint = ThemeColors.withAlpha(t.onSurfaceVariant, 0xC0);
        if (i == TL) {
            fill.setColor(GREEN);
            c.drawCircle(cx, cy, 4 * d, fill);
        } else if (i == TR) {
            fill.setColor(hint);
            r.set(cx - 6 * d, cy - 2 * d, cx + 6 * d, cy + 2 * d);
            c.drawRoundRect(r, 2 * d, 2 * d, fill);
        } else {
            text.setTypeface(medium);
            text.setTextSize(13 * sp);
            text.setColor(i == BR && fn ? ThemeColors.withAlpha(t.onPrimary, 0xC0) : hint);
            String k = i == BL ? "*" : "#";
            c.drawText(k, cx - text.measureText(k) / 2, cy - (text.ascent() + text.descent()) / 2, text);
        }
    }

    /** Значок «стереть»: стрелка-ярлык с крестиком (глифа U+232B в шрифтах Android 6 может не быть). */
    private void drawBackspace(Canvas c, float cx, float cy, int color) {
        float u = 1.15f * sp; // ~20×14 «sp»
        icon.reset();
        icon.moveTo(cx - 10 * u, cy);
        icon.lineTo(cx - 4 * u, cy - 7 * u);
        icon.lineTo(cx + 10 * u, cy - 7 * u);
        icon.lineTo(cx + 10 * u, cy + 7 * u);
        icon.lineTo(cx - 4 * u, cy + 7 * u);
        icon.close();
        icon.moveTo(cx - 0.5f * u, cy - 3.5f * u);
        icon.lineTo(cx + 6.5f * u, cy + 3.5f * u);
        icon.moveTo(cx + 6.5f * u, cy - 3.5f * u);
        icon.lineTo(cx - 0.5f * u, cy + 3.5f * u);
        stroke.setColor(color);
        stroke.setStrokeWidth(1.8f * u);
        c.drawPath(icon, stroke);
    }

    private void drawSoftBar(Canvas c, int w, int h) {
        float top = h - softH;
        fill.setColor(sheet != null ? t.surfaceContainerHigh : t.surface);
        c.drawRect(0, top, w, h, fill);
        String left, mid, right;
        if (sheet != null) {
            left = "";
            mid = sheet.size() > 0 ? "Выбрать" : "";
            right = "Назад";
        } else {
            left = "Меню";
            mid = fn ? "±" : "=";
            right = calc.isEmpty() ? "Выход" : "Стереть";
        }
        text.setTypeface(medium);
        text.setTextSize(15 * sp);
        float base = top + softH / 2 - (text.ascent() + text.descent()) / 2;
        text.setColor(t.onSurface);
        c.drawText(left, 10 * d, base, text);
        c.drawText(right, w - 10 * d - text.measureText(right), base, text);
        text.setColor(t.primary);
        c.drawText(mid, (w - text.measureText(mid)) / 2, base, text);
    }

    private void drawSheet(Canvas c, int w, int h) {
        Sheet s = sheet;
        boolean two = s.sub != null;
        float rowH = (two ? 46 : 34) * sp / baseSp * d;
        float titleH = 40 * d * fontScale;
        float bottom = h - softH;
        float maxList = h * 0.82f - softH - titleH;
        int visible = Math.max(1, (int) (maxList / rowH));
        int rows = Math.min(visible, Math.max(1, s.size()));
        if (s.sel < s.top) s.top = s.sel;
        if (s.sel >= s.top + visible) s.top = s.sel - visible + 1;
        float top = bottom - titleH - rows * rowH - 8 * d;
        float rad = 24 * d;

        fill.setColor(t.surfaceContainerHigh);
        r.set(0, top, w, bottom + rad);
        c.drawRoundRect(r, rad, rad, fill);

        text.setTypeface(medium);
        text.setTextSize(17 * sp);
        text.setColor(t.onSurface);
        c.drawText(s.title, 20 * d, top + titleH / 2 - (text.ascent() + text.descent()) / 2 + 2 * d, text);
        if (s.size() > visible) { // положение в списке
            text.setTypeface(regular);
            text.setTextSize(13 * sp);
            text.setColor(t.onSurfaceVariant);
            String pos = (s.sel + 1) + "/" + s.size();
            c.drawText(pos, w - 20 * d - text.measureText(pos),
                    top + titleH / 2 - (text.ascent() + text.descent()) / 2 + 2 * d, text);
        }

        float y = top + titleH;
        if (s.size() == 0) {
            text.setTypeface(regular);
            text.setTextSize(15 * sp);
            text.setColor(t.onSurfaceVariant);
            c.drawText(s.empty, (w - text.measureText(s.empty)) / 2,
                    y + rowH / 2 - (text.ascent() + text.descent()) / 2, text);
            return;
        }
        for (int k = s.top; k < Math.min(s.size(), s.top + visible); k++, y += rowH) {
            boolean sel = k == s.sel;
            if (sel) {
                fill.setColor(t.primaryContainer);
                r.set(8 * d, y + 2 * d, w - 8 * d, y + rowH - 2 * d);
                c.drawRoundRect(r, (rowH - 4 * d) / 2, (rowH - 4 * d) / 2, fill);
            }
            int fg = sel ? t.onPrimaryContainer : t.onSurface;
            float left = 20 * d, right = w - 20 * d;
            String val = s.value != null ? s.value[k] : null;
            if (val != null) {
                if (sel && s.adjust != null && s.adjust[k]) val = "‹ " + val + " ›";
                text.setTypeface(regular);
                text.setTextSize(15 * sp);
                text.setColor(sel ? t.onPrimaryContainer : t.onSurfaceVariant);
                float vw = text.measureText(val);
                c.drawText(val, right - vw, y + rowH / 2 - (text.ascent() + text.descent()) / 2, text);
                right -= vw + 8 * d;
            }
            if (two && s.sub[k] != null) {
                text.setTypeface(regular);
                text.setTextSize(13 * sp);
                text.setColor(sel ? t.onPrimaryContainer : t.onSurfaceVariant);
                String sub = fit(s.sub[k], text, 13 * sp, 11 * sp, right - left, regular);
                c.drawText(sub, right - text.measureText(sub), y + rowH * 0.42f, text);
                text.setTypeface(medium);
                text.setTextSize(17 * sp);
                text.setColor(fg);
                String m = fit(s.main[k], text, 17 * sp, 12 * sp, right - left, medium);
                c.drawText(m, right - text.measureText(m), y + rowH * 0.86f, text);
            } else {
                text.setTypeface(sel ? medium : regular);
                text.setTextSize(16 * sp);
                text.setColor(fg);
                c.drawText(s.main[k], left, y + rowH / 2 - (text.ascent() + text.descent()) / 2, text);
            }
        }
    }

    private void drawSnack(Canvas c, int w, int h) {
        text.setTypeface(regular);
        text.setTextSize(14 * sp);
        float tw = text.measureText(snack);
        float ch = 14 * sp * 2.2f;
        float bottom = h - softH - 8 * d;
        r.set((w - tw) / 2 - 16 * d, bottom - ch, (w + tw) / 2 + 16 * d, bottom);
        fill.setColor(t.onSurface);
        c.drawRoundRect(r, ch / 2, ch / 2, fill);
        text.setColor(t.surface);
        c.drawText(snack, (w - tw) / 2, r.centerY() - (text.ascent() + text.descent()) / 2, text);
    }
}

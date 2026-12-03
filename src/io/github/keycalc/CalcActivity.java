package io.github.keycalc;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;

/**
 * Калькулятор для кнопочного CT07. Всё управление — физическими кнопками:
 *   0–9 — цифры, * — запятая, # — второй слой (Fn),
 *   D-pad: ↑ +, ↓ −, ← ×, → ÷, OK =;  в слое Fn: ↑ (, ↓ ), ← √, → %, OK ±,
 *   зелёная — AC, правая софт — стереть (долго — AC; на пустом — выход), левая софт — меню.
 */
public final class CalcActivity extends Activity {
    private static final float[] FONT = {0.88f, 1f, 1.12f, 1.25f};
    private static final int SHEET_MENU = 1, SHEET_HISTORY = 2;
    private static final int M_HISTORY = 0, M_COPY = 1, M_COLOR = 2, M_THEME = 3, M_FONT = 4, M_EXIT = 5;

    private CalcView view;
    private final Calculator calc = new Calculator();
    private SharedPreferences prefs;
    private int seed, font;
    private boolean dark;

    private final ContentObserver mouseObserver = new ContentObserver(new Handler()) {
        @Override
        public void onChange(boolean self) {
            MouseMode.removeSelf(CalcActivity.this);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        MouseMode.removeSelf(this);
        super.onCreate(b);
        prefs = getSharedPreferences("calc", MODE_PRIVATE);
        seed = Math.max(0, Math.min(ThemeColors.SEEDS.length - 1, prefs.getInt("seed", ThemeColors.defaultSeed(this, 0))));
        dark = prefs.getBoolean("dark", true);
        font = Math.max(0, Math.min(FONT.length - 1, prefs.getInt("font", 1)));
        calc.e.append(prefs.getString("expr", ""));
        calc.result = prefs.getString("result", null);
        calc.evaluated = prefs.getBoolean("evaluated", false) && calc.result != null;
        calc.loadHistory(prefs.getString("history", null));

        view = new CalcView(this);
        view.calc = calc;
        view.setFocusable(false); // все клавиши приходят в onKeyDown активити
        setContentView(view);
        view.setFontScale(FONT[font]);
        applyTheme();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MouseMode.removeSelf(this);
        getContentResolver().registerContentObserver(MouseMode.URI, false, mouseObserver);
    }

    @Override
    protected void onPause() {
        super.onPause();
        getContentResolver().unregisterContentObserver(mouseObserver);
        save();
    }

    private void save() {
        prefs.edit()
                .putString("expr", calc.e.toString())
                .putString("result", calc.result)
                .putBoolean("evaluated", calc.evaluated)
                .putString("history", calc.historyString())
                .apply();
    }

    private void applyTheme() {
        ThemeColors t = ThemeColors.from(ThemeColors.SEEDS[seed], dark);
        view.t = t;
        Window w = getWindow();
        w.setStatusBarColor(t.surfaceContainer);
        w.setNavigationBarColor(t.surface);
        w.getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        view.invalidate();
    }

    // ---------------- клавиши ----------------

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (view.sheet != null) return sheetKeyDown(code, e) || super.onKeyDown(code, e);
        boolean first = e.getRepeatCount() == 0;
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            if (first) {
                view.fn = false;
                calc.digit(code - KeyEvent.KEYCODE_0);
                view.invalidate();
            }
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (first) press(cellFor(code));
                return true;
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_PERIOD:
            case KeyEvent.KEYCODE_COMMA:
                if (first) press(CalcView.BL);
                return true;
            case KeyEvent.KEYCODE_POUND:
                if (first) press(CalcView.BR);
                return true;
            case KeyEvent.KEYCODE_CALL:
                if (first) press(CalcView.TL);
                return true;
            // Клавиатура эмулятора/USB — для отладки.
            case KeyEvent.KEYCODE_PLUS:
            case KeyEvent.KEYCODE_NUMPAD_ADD:
                if (first) typed('+', CalcView.UP);
                return true;
            case KeyEvent.KEYCODE_MINUS:
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
                if (first) typed('-', CalcView.DOWN);
                return true;
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY:
                if (first) typed('*', CalcView.LEFT);
                return true;
            case KeyEvent.KEYCODE_SLASH:
            case KeyEvent.KEYCODE_NUMPAD_DIVIDE:
                if (first) typed('/', CalcView.RIGHT);
                return true;
            case KeyEvent.KEYCODE_EQUALS:
                if (first) typed('=', CalcView.CENTER);
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
            case KeyEvent.KEYCODE_DEL:
                e.startTracking(); // для долгого нажатия = AC
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyLongPress(int code, KeyEvent e) {
        if (view.sheet == null && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_SOFT_RIGHT
                || code == KeyEvent.KEYCODE_DEL)) {
            calc.clear();
            view.fn = false;
            view.flash(CalcView.TL);
            return true;
        }
        return super.onKeyLongPress(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
            case KeyEvent.KEYCODE_DEL:
                if (e.isCanceled() || (e.getFlags() & KeyEvent.FLAG_CANCELED_LONG_PRESS) != 0) return true;
                if (view.sheet != null) {
                    closeSheet();
                } else if (view.fn) {
                    view.fn = false;
                    view.invalidate();
                } else if (calc.backspace()) {
                    view.flash(CalcView.TR);
                } else {
                    finish();
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                if (view.sheet == null) openMenu(0);
                else closeAll();
                return true;
            case KeyEvent.KEYCODE_CALL:
                return true; // иначе PhoneWindow откроет звонилку
        }
        return super.onKeyUp(code, e);
    }

    private static int cellFor(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return CalcView.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return CalcView.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return CalcView.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return CalcView.RIGHT;
            default: return CalcView.CENTER;
        }
    }

    /** Нажатие ячейки «крестовины» с учётом слоя Fn. */
    private void press(int cell) {
        boolean fn = view.fn;
        switch (cell) {
            case CalcView.TL: calc.clear(); fn = false; break;
            case CalcView.BL: calc.dot(); break;
            case CalcView.BR: fn = !fn; break;
            case CalcView.UP: if (fn) calc.openParen(); else calc.op('+'); fn = false; break;
            case CalcView.DOWN: if (fn) calc.closeParen(); else calc.op('-'); fn = false; break;
            case CalcView.LEFT: if (fn) calc.sqrt(); else calc.op('*'); fn = false; break;
            case CalcView.RIGHT: if (fn) calc.percent(); else calc.op('/'); fn = false; break;
            case CalcView.CENTER: if (fn) calc.negate(); else calc.equals(); fn = false; break;
        }
        view.fn = fn;
        view.flash(cell);
    }

    private void typed(char c, int cell) {
        view.fn = false;
        if (c == '=') calc.equals();
        else calc.op(c);
        view.flash(cell);
    }

    // ---------------- меню и история ----------------

    private void openMenu(int sel) {
        CalcView.Sheet s = new CalcView.Sheet();
        s.kind = SHEET_MENU;
        s.title = "Меню";
        s.main = new String[]{"История", "Копировать", "Цвет", "Тема", "Шрифт", "Выход"};
        s.value = new String[]{
                calc.history.isEmpty() ? null : String.valueOf(calc.history.size()),
                null,
                ThemeColors.SEED_NAMES[seed],
                dark ? "Тёмная" : "Светлая",
                Math.round(FONT[font] * 100) + " %",
                null};
        s.adjust = new boolean[]{false, false, true, true, true, false};
        s.sel = sel;
        view.sheet = s;
        view.invalidate();
    }

    private void openHistory() {
        CalcView.Sheet s = new CalcView.Sheet();
        s.kind = SHEET_HISTORY;
        s.title = "История";
        s.empty = "Пока пусто";
        int n = calc.history.size();
        if (n > 0) {
            s.main = new String[n + 1];
            s.sub = new String[n + 1];
            for (int k = 0; k < n; k++) {
                String[] h = calc.history.get(k);
                s.sub[k] = Calculator.display(h[0]) + Calculator.THIN + "=";
                s.main[k] = Calculator.formatResult(h[1]);
            }
            s.main[n] = "Очистить историю";
        }
        view.sheet = s;
        view.invalidate();
    }

    private boolean sheetKeyDown(int code, KeyEvent e) {
        CalcView.Sheet s = view.sheet;
        int n = s.size();
        boolean first = e.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (n > 0) s.sel = (s.sel - 1 + n) % n;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (n > 0) s.sel = (s.sel + 1) % n;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (s.kind == SHEET_MENU && first) adjust(s.sel, -1);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (s.kind == SHEET_MENU && first) adjust(s.sel, 1);
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_CALL:
                if (first && n > 0) select(s);
                break;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
                return true; // действие на onKeyUp
            default:
                if (code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9 && first
                        && code - KeyEvent.KEYCODE_1 < n) { // цифра = номер пункта
                    s.sel = code - KeyEvent.KEYCODE_1;
                    select(s);
                    break;
                }
                return code == KeyEvent.KEYCODE_STAR || code == KeyEvent.KEYCODE_POUND
                        || (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9);
        }
        view.invalidate();
        return true;
    }

    private void select(CalcView.Sheet s) {
        if (s.kind == SHEET_HISTORY) {
            int n = calc.history.size();
            if (s.sel == n) {
                calc.history.clear();
                save();
                closeAll();
                view.showSnack("История очищена");
            } else {
                calc.insert(calc.history.get(s.sel)[1]);
                closeAll();
            }
            return;
        }
        switch (s.sel) {
            case M_HISTORY: openHistory(); break;
            case M_COPY: copy(); break;
            case M_EXIT: closeAll(); finish(); break;
            default: adjust(s.sel, 1);
        }
    }

    private void adjust(int item, int dir) {
        switch (item) {
            case M_COLOR:
                seed = (seed + dir + ThemeColors.SEEDS.length) % ThemeColors.SEEDS.length;
                prefs.edit().putInt("seed", seed).apply();
                applyTheme();
                break;
            case M_THEME:
                dark = !dark;
                prefs.edit().putBoolean("dark", dark).apply();
                applyTheme();
                break;
            case M_FONT:
                font = Math.max(0, Math.min(FONT.length - 1, font + dir));
                prefs.edit().putInt("font", font).apply();
                view.setFontScale(FONT[font]);
                break;
            default:
                return;
        }
        openMenu(item);
    }

    private void copy() {
        String v = calc.valueToCopy();
        closeAll();
        if (v == null) {
            view.showSnack("Нечего копировать");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Калькулятор", Calculator.plain(v)));
        view.showSnack("Скопировано: " + Calculator.formatResult(v));
    }

    private void closeSheet() {
        if (view.sheet != null && view.sheet.kind == SHEET_HISTORY) openMenu(M_HISTORY);
        else closeAll();
    }

    private void closeAll() {
        view.sheet = null;
        view.invalidate();
    }
}

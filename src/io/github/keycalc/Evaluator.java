package io.github.keycalc;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Рекурсивный спуск по внутренней записи выражения:
 * цифры и '.', бинарные + - * /, унарный '-', 's' — квадратный корень (префикс),
 * '%' — постфикс, скобки. Считает в BigDecimal (34 знака), поэтому 0,1 + 0,2 = 0,3.
 *
 * Проценты как на карманных калькуляторах: «a + b%» = a + a·b/100, «a × b%» = a·b/100.
 */
final class Evaluator {
    static final MathContext MC = MathContext.DECIMAL128;
    private static final MathContext OUT = new MathContext(15, RoundingMode.HALF_EVEN);

    static final class CalcException extends Exception {
        CalcException(String m) {
            super(m);
        }
    }

    private final String s;
    private final int n;
    private int i;
    /** Последний разобранный множитель имел постфикс '%'. */
    private boolean factorPct;
    /** Последнее слагаемое — одиночный множитель с '%' (для «a + b%»). */
    private boolean termPct;

    private Evaluator(String s) {
        this.s = s;
        this.n = s.length();
    }

    static BigDecimal eval(String expr) throws CalcException {
        Evaluator e = new Evaluator(expr);
        BigDecimal v = e.expr();
        if (e.i != e.n) throw new CalcException("Ошибка");
        return v;
    }

    private BigDecimal expr() throws CalcException {
        BigDecimal v = term();
        while (i < n) {
            char c = s.charAt(i);
            if (c != '+' && c != '-') break;
            i++;
            BigDecimal r = term();
            if (termPct) r = v.multiply(r, MC);
            v = c == '+' ? v.add(r, MC) : v.subtract(r, MC);
        }
        termPct = false;
        return v;
    }

    private BigDecimal term() throws CalcException {
        BigDecimal v = factor();
        boolean onlyPct = factorPct;
        while (i < n) {
            char c = s.charAt(i);
            if (c != '*' && c != '/') break;
            i++;
            BigDecimal r = factor();
            onlyPct = false;
            if (c == '*') {
                v = v.multiply(r, MC);
            } else {
                if (r.signum() == 0) throw new CalcException("Деление на ноль");
                v = v.divide(r, MC);
            }
            check(v);
        }
        termPct = onlyPct;
        return v;
    }

    private BigDecimal factor() throws CalcException {
        if (i >= n) throw new CalcException("Ошибка");
        char c = s.charAt(i);
        if (c == '-') {
            i++;
            return factor().negate();
        }
        if (c == 's') {
            i++;
            BigDecimal v = factor();
            factorPct = false;
            if (v.signum() < 0) throw new CalcException("Корень из отрицательного");
            return sqrt(v);
        }
        BigDecimal v;
        if (c == '(') {
            i++;
            v = expr();
            if (i < n && s.charAt(i) == ')') i++; // незакрытые скобки в конце допускаем
        } else {
            int st = i;
            while (i < n && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
            if (st == i) throw new CalcException("Ошибка");
            try {
                v = new BigDecimal(s.substring(st, i));
            } catch (NumberFormatException e) {
                throw new CalcException("Ошибка");
            }
        }
        factorPct = false;
        while (i < n && s.charAt(i) == '%') {
            i++;
            v = v.movePointLeft(2);
            factorPct = true;
        }
        return v;
    }

    private static void check(BigDecimal v) throws CalcException {
        if (v.signum() != 0 && v.precision() - v.scale() > 1000) {
            throw new CalcException("Слишком большое число");
        }
    }

    private static BigDecimal sqrt(BigDecimal v) throws CalcException {
        if (v.signum() == 0) return BigDecimal.ZERO;
        double dv = v.doubleValue();
        if (Double.isInfinite(dv)) throw new CalcException("Слишком большое число");
        BigDecimal x = dv > 0 ? new BigDecimal(Math.sqrt(dv)) : v;
        BigDecimal two = BigDecimal.valueOf(2);
        for (int k = 0; k < 6; k++) {
            x = x.add(v.divide(x, MC), MC).divide(two, MC);
        }
        return x;
    }

    /** Десятичный порядок старшей цифры (для 123 — 2, для 0,05 — −2). */
    static int exponent(BigDecimal v) {
        return v.precision() - v.scale() - 1;
    }

    /** Результат во внутренней записи: 15 значащих цифр, без экспоненты. */
    static String toInternal(BigDecimal v) throws CalcException {
        if (v.signum() == 0) return "0";
        v = v.round(OUT);
        if (v.signum() == 0) return "0";
        v = v.stripTrailingZeros();
        int e = exponent(v);
        if (e >= 100) throw new CalcException("Слишком большое число");
        if (e < -99) return "0";
        return v.toPlainString();
    }
}

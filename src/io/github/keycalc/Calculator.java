package io.github.keycalc;

import java.math.BigDecimal;
import java.util.ArrayList;

/**
 * Состояние ввода. Внутренняя запись выражения: цифры, '.', + - * /, '(', ')', '%', 's' (корень).
 * На экран она выводится через {@link #display(CharSequence)}: «×», «÷», «−», «√», запятая,
 * разбивка разрядов.
 */
final class Calculator {
    static final int MAX_LEN = 160, MAX_DIGITS = 15, MAX_HISTORY = 30;
    static final char THIN = ' ';

    final StringBuilder e = new StringBuilder();
    /** true — в e вычисленное выражение, в result его значение (показывается крупно). */
    boolean evaluated;
    /** Последний результат во внутренней записи (null — нет). */
    String result;
    /** Текст ошибки последнего «=» (null — нет). */
    String error;
    /** {выражение, результат}, новые сверху. */
    final ArrayList<String[]> history = new ArrayList<>();

    // ---------------- ввод ----------------

    void digit(int d) {
        error = null;
        if (evaluated) reset();
        if (e.length() >= MAX_LEN) return;
        char l = last();
        if (l == ')' || l == '%') e.append('*');
        String num = e.substring(numberStart());
        if (num.equals("0")) {
            e.setLength(e.length() - 1);
        } else if (digits(num) >= MAX_DIGITS) {
            return;
        }
        e.append((char) ('0' + d));
    }

    void dot() {
        error = null;
        if (evaluated) reset();
        if (e.length() >= MAX_LEN) return;
        char l = last();
        if (isDigit(l)) {
            if (e.indexOf(".", numberStart()) < 0) e.append('.');
        } else if (l != '.') {
            if (l == ')' || l == '%') e.append('*');
            e.append("0.");
        }
    }

    /** Бинарный оператор: + - * /. */
    void op(char c) {
        error = null;
        if (evaluated) continueFromResult();
        if (e.length() >= MAX_LEN) return;
        if (e.length() == 0) {
            if (c == '-') e.append('-');
            else if (result != null) e.append(result).append(c);
            return;
        }
        char l = last();
        if (isOp(l)) {
            if (c == '-' && (l == '*' || l == '/')) { // 5 × −3
                e.append('-');
                return;
            }
            while (e.length() > 0 && isOp(last())) e.setLength(e.length() - 1);
            char p = last();
            if (e.length() == 0 || p == '(' || p == 's') {
                if (c == '-') e.append('-');
                return;
            }
            e.append(c);
            return;
        }
        if (l == '(' || l == 's') {
            if (c == '-') e.append('-');
            return;
        }
        e.append(c);
    }

    void openParen() {
        error = null;
        if (evaluated) reset();
        if (e.length() >= MAX_LEN) return;
        if (endsOperand(last())) e.append('*');
        e.append('(');
    }

    void closeParen() {
        error = null;
        if (evaluated) return;
        if (openCount(e) > 0 && endsOperand(last())) e.append(')');
    }

    void percent() {
        error = null;
        if (evaluated) continueFromResult();
        char l = last();
        if (isDigit(l) || l == '.' || l == ')') e.append('%');
    }

    void sqrt() {
        error = null;
        if (evaluated) continueFromResult();
        if (e.length() >= MAX_LEN) return;
        // После числа или скобки √ берётся из последнего операнда: «9 √» → √9, «5 + 9 √» → 5 + √9.
        if (e.length() > 0 && endsOperand(last())) e.insert(operandStart(), 's');
        else e.append('s');
    }

    /** ± — сменить знак последнего операнда. */
    void negate() {
        error = null;
        if (evaluated) continueFromResult();
        int n = e.length();
        char l = last();
        if (n == 0 || isOp(l) || l == '(' || l == 's') {
            if (l == '-' && isUnaryAt(n - 1)) e.setLength(n - 1);
            else if (n < MAX_LEN) e.append('-');
            return;
        }
        int p = operandStart();
        if (p > 0) {
            char b = e.charAt(p - 1);
            if (b == '-' && isUnaryAt(p - 1)) {
                e.deleteCharAt(p - 1);
                return;
            }
            if (b == '-') {
                e.setCharAt(p - 1, '+');
                return;
            }
            if (b == '+') {
                e.setCharAt(p - 1, '-');
                return;
            }
        }
        e.insert(p, '-');
    }

    /** @return false — стирать нечего (можно выходить). */
    boolean backspace() {
        if (error != null) {
            error = null;
            return true;
        }
        if (evaluated) {
            clear();
            return true;
        }
        if (e.length() == 0) return false;
        e.setLength(e.length() - 1);
        return true;
    }

    void clear() {
        e.setLength(0);
        evaluated = false;
        error = null;
        result = null;
    }

    boolean isEmpty() {
        return e.length() == 0 && !evaluated && error == null;
    }

    void equals() {
        if (evaluated || e.length() == 0) return;
        String x = trimmed();
        if (x.isEmpty()) return;
        StringBuilder full = new StringBuilder(x);
        for (int k = openCount(full); k > 0; k--) full.append(')');
        try {
            String r = Evaluator.toInternal(Evaluator.eval(full.toString()));
            e.setLength(0);
            e.append(full);
            evaluated = true;
            result = r;
            error = null;
            history.add(0, new String[]{full.toString(), r});
            while (history.size() > MAX_HISTORY) history.remove(history.size() - 1);
        } catch (Evaluator.CalcException ex) {
            error = ex.getMessage();
        }
    }

    /** Вставить число (из истории): продолжить выражение или начать новое. */
    void insert(String value) {
        error = null;
        char l = last();
        boolean neg = value.startsWith("-");
        if (!evaluated && e.length() > 0 && (isOp(l) || l == '(' || l == 's')) {
            if (neg && !(l == '(' || l == '*' || l == '/')) e.append('(').append(value).append(')');
            else e.append(value);
        } else {
            e.setLength(0);
            e.append(value);
            evaluated = false;
        }
    }

    /** Предварительный результат пока набирается выражение (null — нечего показать). */
    String preview() {
        if (evaluated || error != null) return null;
        String x = trimmed();
        if (x.isEmpty() || isPlainNumber(x)) return null;
        StringBuilder full = new StringBuilder(x);
        for (int k = openCount(full); k > 0; k--) full.append(')');
        try {
            return Evaluator.toInternal(Evaluator.eval(full.toString()));
        } catch (Evaluator.CalcException ex) {
            return null;
        }
    }

    /** Что копировать в буфер: результат, иначе предварительный результат, иначе число. */
    String valueToCopy() {
        if (evaluated) return result;
        String p = preview();
        if (p != null) return p;
        String x = trimmed();
        return isPlainNumber(x) && !x.isEmpty() ? x : null;
    }

    // ---------------- сохранение ----------------

    String historyString() {
        StringBuilder sb = new StringBuilder();
        for (String[] h : history) sb.append(h[0]).append('\t').append(h[1]).append('\n');
        return sb.toString();
    }

    void loadHistory(String s) {
        history.clear();
        if (s == null) return;
        for (String line : s.split("\n")) {
            int t = line.indexOf('\t');
            if (t > 0) history.add(new String[]{line.substring(0, t), line.substring(t + 1)});
        }
    }

    // ---------------- форматирование ----------------

    static String display(CharSequence s) {
        StringBuilder o = new StringBuilder(s.length() + 16);
        int n = s.length(), i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (isDigit(c) || c == '.') {
                int j = i;
                while (j < n && (isDigit(s.charAt(j)) || s.charAt(j) == '.')) j++;
                group(o, s.subSequence(i, j).toString());
                i = j;
                continue;
            }
            switch (c) {
                case '+': o.append(THIN).append('+').append(THIN); break;
                case '-':
                    if (isUnaryAt(s, i)) o.append('−');
                    else o.append(THIN).append('−').append(THIN);
                    break;
                case '*': o.append(THIN).append('×').append(THIN); break;
                case '/': o.append(THIN).append('÷').append(THIN); break;
                case 's': o.append('√'); break;
                default: o.append(c);
            }
            i++;
        }
        return o.toString();
    }

    /** Результат для крупной строки: разряды, запятая; очень большие/малые — в виде 1,23E20. */
    static String formatResult(String internal) {
        BigDecimal v;
        try {
            v = new BigDecimal(internal);
        } catch (NumberFormatException ex) {
            return internal;
        }
        if (v.signum() == 0) return "0";
        int exp = Evaluator.exponent(v);
        String sign = v.signum() < 0 ? "−" : "";
        v = v.abs();
        StringBuilder o = new StringBuilder(sign);
        if (exp >= MAX_DIGITS || exp < -8) {
            BigDecimal m = v.movePointLeft(exp).stripTrailingZeros();
            group(o, m.toPlainString());
            o.append('E').append(exp < 0 ? "\u2212" + (-exp) : String.valueOf(exp));
        } else {
            group(o, v.toPlainString());
        }
        return o.toString();
    }

    /** Число без разрядов, с запятой — для буфера обмена. */
    static String plain(String internal) {
        return internal.replace('.', ',').replace('-', '−');
    }

    private static void group(StringBuilder o, String num) {
        int dot = num.indexOf('.');
        String ip = dot < 0 ? num : num.substring(0, dot);
        int len = ip.length();
        for (int k = 0; k < len; k++) {
            if (k > 0 && len >= 4 && (len - k) % 3 == 0) o.append(THIN);
            o.append(ip.charAt(k));
        }
        if (dot >= 0) o.append(',').append(num, dot + 1, num.length());
    }

    // ---------------- помощники ----------------

    private void reset() {
        e.setLength(0);
        evaluated = false;
    }

    private void continueFromResult() {
        e.setLength(0);
        if (result != null) e.append(result);
        evaluated = false;
    }

    private char last() {
        return e.length() == 0 ? 0 : e.charAt(e.length() - 1);
    }

    private int numberStart() {
        int i = e.length();
        while (i > 0 && (isDigit(e.charAt(i - 1)) || e.charAt(i - 1) == '.')) i--;
        return i;
    }

    /** Начало последнего операнда: число, скобка целиком, с '%' после и '√' перед. */
    private int operandStart() {
        int i = e.length();
        while (i > 0 && e.charAt(i - 1) == '%') i--;
        if (i > 0 && e.charAt(i - 1) == ')') {
            int depth = 0;
            while (i > 0) {
                char c = e.charAt(--i);
                if (c == ')') depth++;
                else if (c == '(' && --depth == 0) break;
            }
        } else {
            while (i > 0 && (isDigit(e.charAt(i - 1)) || e.charAt(i - 1) == '.')) i--;
        }
        while (i > 0 && e.charAt(i - 1) == 's') i--;
        return i;
    }

    /** Выражение без «висящих» операторов в конце. */
    private String trimmed() {
        int n = e.length();
        while (n > 0 && "+-*/(s".indexOf(e.charAt(n - 1)) >= 0) n--;
        return e.substring(0, n);
    }

    private boolean isUnaryAt(int i) {
        return isUnaryAt(e, i);
    }

    private static boolean isUnaryAt(CharSequence s, int i) {
        return i == 0 || "(*/+-s".indexOf(s.charAt(i - 1)) >= 0;
    }

    private static boolean isPlainNumber(String x) {
        for (int k = 0; k < x.length(); k++) {
            char c = x.charAt(k);
            if (!(isDigit(c) || c == '.' || (c == '-' && k == 0))) return false;
        }
        return true;
    }

    private static int openCount(CharSequence s) {
        int o = 0;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '(') o++;
            else if (c == ')') o--;
        }
        return Math.max(0, o);
    }

    private static int digits(String num) {
        int c = 0;
        for (int k = 0; k < num.length(); k++) if (isDigit(num.charAt(k))) c++;
        return c;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isOp(char c) {
        return c == '+' || c == '-' || c == '*' || c == '/';
    }

    private static boolean endsOperand(char c) {
        return isDigit(c) || c == '.' || c == ')' || c == '%';
    }
}

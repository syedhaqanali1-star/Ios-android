// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

/** Works out a sum such as 12.5*(3+4)^2 or 15% of 80. No Android here, so that a test can run it. */
final class Sum {
    private final String s;
    private int i;

    private Sum(String s) {
        this.s = s;
    }

    /** The answer, or null where the text is no sum. */
    static String of(String typed) {
        String s = typed.toLowerCase(java.util.Locale.ROOT).replace("% of ", "%*").replace('\u00D7', '*').replace('x', '*').replace('\u00F7', '/').replace(',', '.').replace(" ", "");
        if (s.endsWith("=")) s = s.substring(0, s.length() - 1);
        if (!s.matches("[0-9.+\\-*/^%()]+") || !s.matches(".*[0-9)%][+\\-*/^%].*") || s.matches("[0-9.]+-[0-9.]+(-[0-9.]+)+")) return null;
        try {
            Sum sum = new Sum(s);
            double v = sum.plus();
            if (sum.i < s.length() || Double.isNaN(v) || Double.isInfinite(v)) return null;
            return new java.math.BigDecimal(v).round(new java.math.MathContext(12)).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            return null;
        }
    }

    private boolean take(char c) {
        if (i >= s.length() || s.charAt(i) != c) return false;
        i++;
        return true;
    }

    private double plus() {
        double v = times();
        while (true) {
            if (take('+')) v += times();
            else if (take('-')) v -= times();
            else return v;
        }
    }

    private double times() {
        double v = sign();
        while (true) {
            if (take('*')) v *= sign();
            else if (take('/')) v /= sign();
            else return v;
        }
    }

    private double sign() {
        if (take('-')) return -sign();
        if (take('+')) return sign();
        double v = one();
        while (take('%')) v /= 100;
        return take('^') ? Math.pow(v, sign()) : v;
    }

    private double one() {
        if (take('(')) {
            double v = plus();
            if (!take(')')) throw new NumberFormatException();
            return v;
        }
        int from = i;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        return Double.parseDouble(s.substring(from, i));
    }
}

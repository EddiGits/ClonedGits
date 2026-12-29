package com.edwin.phonesearch;

import java.math.BigDecimal;
import java.math.MathContext;

/** Quick sums: 25*4, (1200+350)/3, 18% of 2499, 500+10%, 2^10, sqrt(144). */
final class Sum {
    private final String s;
    private int at;
    private boolean worked;
    /** True right after a number with a % sign, for "500 + 10%". */
    private boolean percent;

    private Sum(String s) {
        this.s = s;
    }

    /** The answer, or null if this isn't a sum. */
    static String solve(String typed) {
        String t = typed.toLowerCase(java.util.Locale.ROOT).replace('×', '*').replace('÷', '/').replace('−', '-')
                .replaceAll("(?<=\\d),(?=\\d)", "").replaceAll("(?<=[\\d)%])\\s*x\\s*(?=[\\d(])", "*")
                .replaceAll("%\\s*of\\s", "%*").replaceAll("=\\s*$", "").replace("√", "sqrt").trim();
        if (t.isEmpty() || t.length() > 200 || !t.matches("[\\d.+\\-*/^%()\\s a-z]+")) return null;
        Sum p = new Sum(t);
        try {
            double v = p.sums();
            p.space();
            if (p.at != t.length() || !p.worked || Double.isNaN(v) || Double.isInfinite(v)) return null;
            BigDecimal d = new BigDecimal(v).round(new MathContext(12)).stripTrailingZeros();
            return d.signum() == 0 ? "0" : d.abs().compareTo(new BigDecimal("1e15")) >= 0 ? d.toString() : d.toPlainString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private double sums() {
        double v = products();
        while (true) {
            if (take('+')) {
                double r = products();
                v += percent ? v * r : r;
            } else if (take('-')) {
                double r = products();
                v -= percent ? v * r : r;
            } else {
                return v;
            }
            percent = false;
            worked = true;
        }
    }

    private double products() {
        double v = sign();
        while (true) {
            if (take('*')) v *= sign();
            else if (take('/')) v /= sign();
            else return v;
            percent = false;
            worked = true;
        }
    }

    private double sign() {
        if (take('-')) return -sign();
        if (take('+')) return sign();
        double v = value();
        if (take('^')) {
            v = Math.pow(v, sign());
            percent = false;
            worked = true;
        }
        return v;
    }

    private double value() {
        double v;
        space();
        if (s.startsWith("sqrt", at)) {
            at += 4;
            v = Math.sqrt(value());
            worked = true;
        } else if (take('(')) {
            v = sums();
            if (!take(')')) throw new IllegalArgumentException();
        } else {
            int from = at;
            while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.')) at++;
            v = Double.parseDouble(s.substring(from, at));
        }
        percent = false;
        if (take('%')) {
            v /= 100;
            percent = true;
        }
        return v;
    }

    private void space() {
        while (at < s.length() && s.charAt(at) == ' ') at++;
    }

    private boolean take(char c) {
        space();
        if (at >= s.length() || s.charAt(at) != c) return false;
        at++;
        return true;
    }
}

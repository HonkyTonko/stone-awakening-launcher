package com.stoneawakening.launcher.util;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Сравнение версий вида 1.0.0, 1.0.10, 1.2.0-beta.1. */
public final class VersionComparator {

    private VersionComparator() {
    }

    /** Возвращает отрицательное число, 0 или положительное, если a < b, a == b или a > b. */
    public static int compare(String a, String b) {
        List<Part> left = parse(a);
        List<Part> right = parse(b);
        int max = Math.max(left.size(), right.size());
        for (int i = 0; i < max; i++) {
            Part l = i < left.size() ? left.get(i) : null;
            Part r = i < right.size() ? right.get(i) : null;
            if (l == null && r == null) {
                return 0;
            }
            if (l == null) {
                // отсутствующий числовой сегмент = 0; отсутствующий буквенный = релиз (новее pre-release)
                return r.numeric ? -BigInteger.valueOf(r.number).signum() : 1;
            }
            if (r == null) {
                return l.numeric ? BigInteger.valueOf(l.number).signum() : -1;
            }
            int cmp;
            if (l.numeric && r.numeric) {
                cmp = Long.compare(l.number, r.number);
            } else if (l.numeric) {
                cmp = 1; // 1.0.1 > 1.0.beta
            } else if (r.numeric) {
                cmp = -1;
            } else {
                cmp = l.text.compareTo(r.text);
            }
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    public static boolean isNewer(String current, String remote) {
        return compare(remote, current) > 0;
    }

    private static List<Part> parse(String version) {
        List<Part> parts = new ArrayList<>();
        if (version == null) {
            return parts;
        }
        String cleaned = version.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1);
        }
        cleaned = cleaned.toLowerCase(Locale.ROOT);
        StringBuilder token = new StringBuilder();
        Boolean digit = null;
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            if (c == '.' || c == '-' || c == '_' || c == '+') {
                flush(token, digit, parts);
                digit = null;
                continue;
            }
            boolean isDigit = Character.isDigit(c);
            if (digit != null && digit != isDigit) {
                flush(token, digit, parts);
            }
            digit = isDigit;
            token.append(c);
        }
        flush(token, digit, parts);
        return parts;
    }

    private static void flush(StringBuilder token, Boolean digit, List<Part> parts) {
        if (token.isEmpty() || digit == null) {
            token.setLength(0);
            return;
        }
        if (digit) {
            try {
                parts.add(new Part(true, Long.parseLong(token.toString()), ""));
            } catch (NumberFormatException e) {
                parts.add(new Part(true, Long.MAX_VALUE, ""));
            }
        } else {
            parts.add(new Part(false, 0, token.toString()));
        }
        token.setLength(0);
    }

    private record Part(boolean numeric, long number, String text) {
    }
}

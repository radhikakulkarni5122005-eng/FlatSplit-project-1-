package com.billsplitter.web;

import java.math.BigDecimal;
import java.util.*;

/** Minimal JSON reader/writer so the project needs no third-party libraries. Numbers parse to BigDecimal (exact money). */
public final class Json {
    private Json() {}

    public static Object parse(String s) {
        P p = new P(s);
        Object v = p.val();
        p.ws();
        if (p.i != s.length()) throw new IllegalArgumentException("Invalid JSON");
        return v;
    }

    public static String write(Object o) {
        StringBuilder sb = new StringBuilder();
        w(sb, o);
        return sb.toString();
    }

    private static void w(StringBuilder sb, Object o) {
        if (o == null) sb.append("null");
        else if (o instanceof BigDecimal b) sb.append(b.toPlainString());
        else if (o instanceof Number || o instanceof Boolean) sb.append(o);
        else if (o instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (var e : m.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                q(sb, String.valueOf(e.getKey()));
                sb.append(':');
                w(sb, e.getValue());
            }
            sb.append('}');
        } else if (o instanceof Collection<?> c) {
            sb.append('[');
            boolean first = true;
            for (Object x : c) {
                if (!first) sb.append(',');
                first = false;
                w(sb, x);
            }
            sb.append(']');
        } else q(sb, o.toString());   // String, enums, LocalDate ...
    }

    private static void q(StringBuilder sb, String s) {
        sb.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> { if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c); }
            }
        }
        sb.append('"');
    }

    private static final class P {
        final String s; int i;
        P(String s) { this.s = s; }

        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        char peek() { if (i >= s.length()) throw bad(); return s.charAt(i); }
        IllegalArgumentException bad() { return new IllegalArgumentException("Invalid JSON"); }
        void expect(char c) { if (peek() != c) throw bad(); i++; }
        void lit(String l) { if (!s.startsWith(l, i)) throw bad(); i += l.length(); }

        Object val() {
            ws();
            return switch (peek()) {
                case '{' -> obj();
                case '[' -> arr();
                case '"' -> str();
                case 't' -> { lit("true"); yield Boolean.TRUE; }
                case 'f' -> { lit("false"); yield Boolean.FALSE; }
                case 'n' -> { lit("null"); yield null; }
                default -> num();
            };
        }

        Map<String, Object> obj() {
            Map<String, Object> m = new LinkedHashMap<>();
            expect('{'); ws();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws(); String k = str(); ws(); expect(':');
                m.put(k, val()); ws();
                char c = peek(); i++;
                if (c == '}') return m;
                if (c != ',') throw bad();
            }
        }

        List<Object> arr() {
            List<Object> l = new ArrayList<>();
            expect('['); ws();
            if (peek() == ']') { i++; return l; }
            while (true) {
                l.add(val()); ws();
                char c = peek(); i++;
                if (c == ']') return l;
                if (c != ',') throw bad();
            }
        }

        String str() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = peek(); i++;
                if (c == '"') return sb.toString();
                if (c != '\\') { sb.append(c); continue; }
                char e = peek(); i++;
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    default -> sb.append(e);
                }
            }
        }

        BigDecimal num() {
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw bad();
            return new BigDecimal(s.substring(st, i));
        }
    }
}

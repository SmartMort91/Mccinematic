package dev.reverie.core.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal dependency-free JSON reader/writer used for all REVERIE persistence.
 *
 * <p>Values are plain Java objects: {@code Map<String,Object>} (insertion ordered), {@code List<Object>},
 * {@code String}, {@code Long}, {@code Double}, {@code Boolean} and {@code null}. Keeping this in the core
 * package (no Gson, no Minecraft) means the persistence layer can be compiled and tested outside the game.
 */
public final class Json {

    private static final int MAX_DEPTH = 64;

    private Json() {
    }

    /** Thrown for malformed JSON input or unserialisable values. */
    public static final class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public JsonException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------ parsing

    public static Object parse(String text) {
        if (text == null) {
            throw new JsonException("null input");
        }
        Parser p = new Parser(text);
        p.skipWs();
        Object v = p.value(0);
        p.skipWs();
        if (p.i != text.length()) {
            throw new JsonException("Trailing data at offset " + p.i);
        }
        return v;
    }

    private static final class Parser {
        final String s;
        int i;

        Parser(String s) {
            this.s = s;
        }

        void skipWs() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '﻿') {
                    i++;
                } else {
                    break;
                }
            }
        }

        JsonException err(String msg) {
            return new JsonException(msg + " at offset " + i);
        }

        Object value(int depth) {
            if (depth > MAX_DEPTH) {
                throw err("Nesting too deep");
            }
            if (i >= s.length()) {
                throw err("Unexpected end of input");
            }
            char c = s.charAt(i);
            switch (c) {
                case '{':
                    return object(depth);
                case '[':
                    return array(depth);
                case '"':
                    return string();
                case 't':
                    return literal("true", Boolean.TRUE);
                case 'f':
                    return literal("false", Boolean.FALSE);
                case 'n':
                    return literal("null", null);
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return number();
                    }
                    throw err("Unexpected character '" + c + "'");
            }
        }

        Object literal(String word, Object value) {
            if (!s.startsWith(word, i)) {
                throw err("Invalid literal");
            }
            i += word.length();
            return value;
        }

        Object number() {
            int start = i;
            boolean floating = false;
            if (s.charAt(i) == '-') {
                i++;
            }
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') {
                    i++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    floating = true;
                    i++;
                } else {
                    break;
                }
            }
            String num = s.substring(start, i);
            try {
                if (!floating) {
                    try {
                        return Long.parseLong(num);
                    } catch (NumberFormatException overflow) {
                        return Double.parseDouble(num);
                    }
                }
                return Double.parseDouble(num);
            } catch (NumberFormatException e) {
                i = start;
                throw err("Invalid number '" + num + "'");
            }
        }

        String string() {
            i++; // opening quote
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) {
                    throw err("Unterminated string");
                }
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (i >= s.length()) {
                        throw err("Unterminated escape");
                    }
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (i + 4 > s.length()) {
                                throw err("Bad unicode escape");
                            }
                            try {
                                sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw err("Bad unicode escape");
                            }
                            i += 4;
                        }
                        default -> throw err("Bad escape '\\" + e + "'");
                    }
                } else if (c < 0x20) {
                    throw err("Control character in string");
                } else {
                    sb.append(c);
                }
            }
        }

        List<Object> array(int depth) {
            i++;
            List<Object> out = new ArrayList<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return out;
            }
            while (true) {
                skipWs();
                out.add(value(depth + 1));
                skipWs();
                if (i >= s.length()) {
                    throw err("Unterminated array");
                }
                char c = s.charAt(i++);
                if (c == ']') {
                    return out;
                }
                if (c != ',') {
                    i--;
                    throw err("Expected ',' or ']'");
                }
            }
        }

        Map<String, Object> object(int depth) {
            i++;
            Map<String, Object> out = new LinkedHashMap<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return out;
            }
            while (true) {
                skipWs();
                if (i >= s.length() || s.charAt(i) != '"') {
                    throw err("Expected string key");
                }
                String key = string();
                skipWs();
                if (i >= s.length() || s.charAt(i) != ':') {
                    throw err("Expected ':'");
                }
                i++;
                skipWs();
                out.put(key, value(depth + 1));
                skipWs();
                if (i >= s.length()) {
                    throw err("Unterminated object");
                }
                char c = s.charAt(i++);
                if (c == '}') {
                    return out;
                }
                if (c != ',') {
                    i--;
                    throw err("Expected ',' or '}'");
                }
            }
        }
    }

    // ------------------------------------------------------------------ writing

    /** Pretty-printed output (2-space indent). */
    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value, 0, true);
        return sb.toString();
    }

    public static String writeCompact(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value, 0, false);
        return sb.toString();
    }

    private static void indent(StringBuilder sb, int level) {
        sb.append('\n');
        for (int i = 0; i < level; i++) {
            sb.append("  ");
        }
    }

    private static void write(StringBuilder sb, Object v, int level, boolean pretty) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String str) {
            quote(sb, str);
        } else if (v instanceof Boolean b) {
            sb.append(b ? "true" : "false");
        } else if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new JsonException("Cannot serialise non-finite number");
            }
            if (d == Math.rint(d) && Math.abs(d) < 1e15) {
                sb.append((long) d).append(".0");
            } else {
                sb.append(d);
            }
        } else if (v instanceof Number n) {
            sb.append(n.longValue());
        } else if (v instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                sb.append("{}");
                return;
            }
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                if (pretty) {
                    indent(sb, level + 1);
                }
                quote(sb, String.valueOf(e.getKey()));
                sb.append(pretty ? ": " : ":");
                write(sb, e.getValue(), level + 1, pretty);
            }
            if (pretty) {
                indent(sb, level);
            }
            sb.append('}');
        } else if (v instanceof Iterable<?> it) {
            boolean any = false;
            sb.append('[');
            for (Object o : it) {
                if (any) {
                    sb.append(',');
                }
                any = true;
                if (pretty) {
                    indent(sb, level + 1);
                }
                write(sb, o, level + 1, pretty);
            }
            if (any && pretty) {
                indent(sb, level);
            }
            sb.append(']');
        } else {
            throw new JsonException("Unsupported JSON value type " + v.getClass().getName());
        }
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------ typed access helpers

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asList(Object o) {
        return o instanceof List ? (List<Object>) o : null;
    }

    public static String str(Map<String, Object> m, String key, String def) {
        Object o = m == null ? null : m.get(key);
        return o instanceof String s ? s : def;
    }

    public static double num(Map<String, Object> m, String key, double def) {
        Object o = m == null ? null : m.get(key);
        if (o instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? d : def;
        }
        return def;
    }

    public static int integer(Map<String, Object> m, String key, int def) {
        Object o = m == null ? null : m.get(key);
        return o instanceof Number n ? n.intValue() : def;
    }

    public static long lng(Map<String, Object> m, String key, long def) {
        Object o = m == null ? null : m.get(key);
        return o instanceof Number n ? n.longValue() : def;
    }

    public static boolean bool(Map<String, Object> m, String key, boolean def) {
        Object o = m == null ? null : m.get(key);
        return o instanceof Boolean b ? b : def;
    }

    public static Map<String, Object> obj(Map<String, Object> m, String key) {
        return m == null ? null : asMap(m.get(key));
    }

    /** Never null: returns an empty list when the key is missing or not an array. */
    public static List<Object> list(Map<String, Object> m, String key) {
        List<Object> l = m == null ? null : asList(m.get(key));
        return l == null ? new ArrayList<>() : l;
    }
}

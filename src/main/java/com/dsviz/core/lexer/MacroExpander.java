/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.lexer;

import com.dsviz.core.check.DsvizError;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 极简预处理器：只处理<b>无参</b> {@code #define}、白名单 {@code #include}，其余预处理指令一律报错。
 *
 * <p>设计（DESIGN §8.1.2）：
 * <ul>
 *   <li>白名单头 {@code stdio.h/stdlib.h/string.h/math.h/limits.h/...} —— <b>静默忽略</b>（本工具内置提供）</li>
 *   <li>其他 {@code #include} —— 编译期报错</li>
 *   <li>{@code #ifdef/#if/#pragma/#undef} 等 —— 报错「本工具不支持」</li>
 *   <li>后续 {@code #define} 覆盖先前的（教材预置头先注入，用户同名宏自然生效）</li>
 * </ul>
 *
 * <p>指令行被替换为空行，因此<b>行号不变</b>。
 */
public final class MacroExpander {

    private static final Set<String> WHITELIST_HEADERS = Set.of(
            "stdio.h", "stdlib.h", "string.h", "math.h", "stddef.h", "stdbool.h", "time.h",
            "ctype.h", "limits.h");

    private MacroExpander() {
    }

    /** 带参宏：#define NAME(params) body */
    private record FnMacro(java.util.List<String> params, String body) {
    }

    /**
     * @param src        已注入预置头的完整源码
     * @param lineOffset 预置头行数（用于把行号换算成用户视角）
     */
    public static String expand(String src, int lineOffset) {
        String[] lines = src.split("\n", -1);
        Map<String, String> macros = new LinkedHashMap<>();
        Map<String, FnMacro> fnMacros = new LinkedHashMap<>();

        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String trimmed = raw.stripLeading();
            int userLine = (i + 1) - lineOffset;
            if (!trimmed.startsWith("#")) {
                continue;
            }
            // 记录指令所在列（1 起）
            int col = raw.length() - trimmed.length() + 1;
            String directive = trimmed.substring(1).stripLeading();
            String name = directive.split("[^A-Za-z_]", 2)[0];
            String rest = directive.length() > name.length()
                    ? directive.substring(name.length()).strip() : "";

            switch (name) {
                case "define" -> {
                    String body = rest;
                    // 无参宏：define NAME value
                    int sp = 0;
                    while (sp < body.length() && (body.charAt(sp) == '_'
                            || Character.isLetterOrDigit(body.charAt(sp)))) {
                        sp++;
                    }
                    if (sp == 0) {
                        throw DsvizError.compile(userLine, col + 8, "#define 缺少宏名",
                                "写法：#define MAXSIZE 20");
                    }
                    String macroName = body.substring(0, sp);
                    if (sp < body.length() && body.charAt(sp) == '(') {
                        // 带参宏：#define MAX(a,b) ((a)>(b)?(a):(b))
                        int close = body.indexOf(')', sp);
                        if (close < 0) {
                            throw DsvizError.compile(userLine, col + 8,
                                    "#define " + macroName + "( 缺少右括号", "写法：#define MAX(a,b) ((a)>(b)?(a):(b))");
                        }
                        String[] rawParams = body.substring(sp + 1, close).split(",");
                        java.util.List<String> ps = new ArrayList<>();
                        for (String rp : rawParams) {
                            String t = rp.trim();
                            if (!t.isEmpty()) {
                                ps.add(t);
                            }
                        }
                        String value = body.substring(close + 1).strip();
                        int cm2 = value.indexOf("//");
                        if (cm2 >= 0) {
                            value = value.substring(0, cm2).strip();
                        }
                        fnMacros.put(macroName, new FnMacro(ps, value));
                        lines[i] = "";
                        continue;
                    }
                    String macroValue = body.substring(sp).strip();
                    // 教材里的定义常带行尾注释：#define MAXSIZE 8   // 演示用…
                    // 注释必须从宏值里去掉，否则代入后会把这行后半段全注释掉。
                    int cm = macroValue.indexOf("//");
                    if (cm >= 0) {
                        macroValue = macroValue.substring(0, cm).strip();
                    }
                    int bc = macroValue.indexOf("/*");
                    if (bc >= 0) {
                        macroValue = macroValue.substring(0, bc).strip();
                    }
                    macros.put(macroName, macroValue);
                    lines[i] = "";
                }
                case "include" -> {
                    String target = rest.trim();
                    if (target.startsWith("<") && target.endsWith(">")) {
                        target = target.substring(1, target.length() - 1).trim();
                    } else if (target.startsWith("\"") && target.endsWith("\"")) {
                        target = target.substring(1, target.length() - 1).trim();
                    }
                    if (!WHITELIST_HEADERS.contains(target)) {
                        throw DsvizError.unsupported(userLine, col, "#include <" + target + ">");
                    }
                    lines[i] = ""; // 白名单：静默忽略，但保留空行以维持行号
                }
                case "ifdef", "ifndef", "if", "elif", "else", "endif", "undef", "pragma",
                        "error", "line" -> throw DsvizError.unsupported(userLine, col,
                        "预处理指令 #" + name);
                case "" -> { /* 单独的 # 行，忽略 */ }
                default -> {
                    if (macros.containsKey(name) || name.isEmpty()) {
                        lines[i] = "";
                    } else {
                        throw DsvizError.unsupported(userLine, col, "预处理指令 #" + name);
                    }
                }
            }
        }

        String joined = String.join("\n", lines);
        if (macros.isEmpty() && fnMacros.isEmpty()) {
            return joined;
        }
        String once = fnMacros.isEmpty() ? joined : expandFnMacros(joined, fnMacros);
        return macros.isEmpty() ? once : substitute(once, macros);
    }

    /** 在跳过注释与字面量的前提下，替换标识符。 */
    static String substitute(String src, Map<String, String> macros) {
        StringBuilder out = new StringBuilder(src.length() + 64);
        int i = 0;
        int n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') {
                    out.append(src.charAt(i++));
                }
                continue;
            }
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                int end = src.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                out.append(src, i, end);
                i = end;
                continue;
            }
            if (c == '"' || c == '\'') {
                char quote = c;
                out.append(c);
                i++;
                while (i < n) {
                    char d = src.charAt(i);
                    out.append(d);
                    if (d == '\\' && i + 1 < n) {
                        out.append(src.charAt(i + 1));
                        i += 2;
                        continue;
                    }
                    i++;
                    if (d == quote) {
                        break;
                    }
                }
                continue;
            }
            if (c == '_' || Character.isLetter(c)) {
                int start = i;
                while (i < n && (src.charAt(i) == '_' || Character.isLetterOrDigit(src.charAt(i)))) {
                    i++;
                }
                String word = src.substring(start, i);
                String val = macros.get(word);
                out.append(val != null ? expandOnce(val, macros, 0) : word);
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /**
     * 展开带参宏：找 {@code NAME(} 并配对括号取实参，按参数名替换 body。
     *
     * <p>实参本身先用中性括号包起来（{@code MAX(a+1,b)} 展开成 {@code ((a+1)>(b)?(a+1):(b))}），
     * 避免优先级问题；替换时按"整词"匹配，{@code a} 不会把 {@code abc} 里的 a 换掉。
     */
    static String expandFnMacros(String src, Map<String, FnMacro> macros) {
        StringBuilder out = new StringBuilder(src.length() + 64);
        int i = 0;
        int n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && (src.charAt(i + 1) == '/' || src.charAt(i + 1) == '*')) {
                int end;
                if (src.charAt(i + 1) == '/') {
                    end = src.indexOf('\n', i);
                    end = end < 0 ? n : end;
                } else {
                    int e2 = src.indexOf("*/", i + 2);
                    end = e2 < 0 ? n : e2 + 2;
                }
                out.append(src, i, end);
                i = end;
                continue;
            }
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < n) {
                    char d = src.charAt(j);
                    if (d == '\\' && j + 1 < n) {
                        j += 2;
                        continue;
                    }
                    j++;
                    if (d == c) {
                        break;
                    }
                }
                out.append(src, i, Math.min(j, n));
                i = Math.min(j, n);
                continue;
            }
            if (c == '_' || Character.isLetter(c)) {
                int start = i;
                while (i < n && (src.charAt(i) == '_' || Character.isLetterOrDigit(src.charAt(i)))) {
                    i++;
                }
                String word = src.substring(start, i);
                FnMacro fm = macros.get(word);
                if (fm != null && i < n && src.charAt(i) == '(') {
                    int depth = 0;
                    int j = i;
                    while (j < n) {
                        char d = src.charAt(j);
                        if (d == '(') {
                            depth++;
                        } else if (d == ')') {
                            depth--;
                            if (depth == 0) {
                                break;
                            }
                        }
                        j++;
                    }
                    String argText = src.substring(i + 1, Math.min(j, n));
                    java.util.List<String> args = splitArgs(argText);
                    StringBuilder body = new StringBuilder(fm.body());
                    for (int k = 0; k < fm.params().size(); k++) {
                        String actual = k < args.size() ? "(" + args.get(k).trim() + ")" : "";
                        replaceWord(body, fm.params().get(k), actual);
                    }
                    out.append(expandFnMacros(body.toString(), macros));
                    i = Math.min(j + 1, n);
                    continue;
                }
                out.append(word);
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static java.util.List<String> splitArgs(String text) {
        java.util.List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(text.substring(start, i));
                start = i + 1;
            }
        }
        if (!text.isEmpty()) {
            out.add(text.substring(start));
        }
        return out;
    }

    private static void replaceWord(StringBuilder sb, String word, String value) {
        int i = 0;
        while (i <= sb.length() - word.length()) {
            int at = sb.indexOf(word, i);
            if (at < 0) {
                return;
            }
            boolean leftOk = at == 0 || !(Character.isLetterOrDigit(sb.charAt(at - 1)) || sb.charAt(at - 1) == '_');
            int after = at + word.length();
            boolean rightOk = after >= sb.length()
                    || !(Character.isLetterOrDigit(sb.charAt(after)) || sb.charAt(after) == '_');
            if (leftOk && rightOk) {
                sb.replace(at, after, value);
                i = at + value.length();
            } else {
                i = at + word.length();
            }
        }
    }

    private static String expandOnce(String text, Map<String, String> macros, int depth) {
        if (depth > 16) {
            return text;
        }
        String next = substitute(text, macros);
        return next.equals(text) ? next : expandOnce(next, macros, depth + 1);
    }

    public static List<String> whitelist() {
        return new ArrayList<>(WHITELIST_HEADERS);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.parser.ast.Ast;

/**
 * 内置库函数（DESIGN §8「库函数」）：{@code printf} / {@code malloc} / {@code free}。
 *
 * <p>只这三个。其余一律拒绝（{@code system}/{@code fopen}/{@code exit} 等在 TypeChecker 就报错）。
 * 格式串仅支持 {@code %d %c %s %f %%}；宽度/精度/其它转换符报「本工具暂不支持」。
 */
final class Builtins {

    private Builtins() {
    }

    /** 内建函数名（含 TASK-0005 扩充的输入/随机/字符串）。 */
    private static final java.util.Set<String> NAMES = java.util.Set.of(
            "printf", "sprintf", "malloc", "free", "exit",
            "scanf", "rand", "srand", "time",
            "strlen", "strcpy", "strcmp", "strcat", "memset",
            "getchar", "putchar",
            "isdigit", "isalpha", "isspace", "isupper", "islower", "toupper", "tolower");

    static boolean isName(String name) {
        return NAMES.contains(name);
    }

    static Value call(Interpreter interp, String name, Ast.Call c) {
        return switch (name) {
            case "printf" -> interp.doPrintf(c);
            case "sprintf" -> interp.doSprintf(c);
            case "malloc" -> interp.doMalloc(c);
            case "free" -> interp.doFree(c);
            case "exit" -> interp.doExit(c);
            case "scanf" -> interp.doScanf(c);
            case "rand" -> interp.doRand(c);
            case "srand" -> interp.doSrand(c);
            case "time" -> interp.doTime(c);
            case "strlen" -> interp.doStrlen(c);
            case "strcpy" -> interp.doStrcpy(c);
            case "strcmp" -> interp.doStrcmp(c);
            case "strcat" -> interp.doStrcat(c);
            case "memset" -> interp.doMemset(c);
            case "isdigit" -> interp.doCtype(c, "isdigit");
            case "isalpha" -> interp.doCtype(c, "isalpha");
            case "isspace" -> interp.doCtype(c, "isspace");
            case "isupper" -> interp.doCtype(c, "isupper");
            case "islower" -> interp.doCtype(c, "islower");
            case "toupper" -> interp.doCtype(c, "toupper");
            case "tolower" -> interp.doCtype(c, "tolower");
            case "getchar" -> interp.doGetchar(c);
            case "putchar" -> interp.doPutchar(c);
            default -> throw new IllegalStateException("未知内建函数 " + name);
        };
    }
}

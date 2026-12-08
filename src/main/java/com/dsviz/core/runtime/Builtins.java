/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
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

    static boolean isName(String name) {
        return name.equals("printf") || name.equals("malloc") || name.equals("free");
    }

    static Value call(Interpreter interp, String name, Ast.Call c) {
        return switch (name) {
            case "printf" -> interp.doPrintf(c);
            case "malloc" -> interp.doMalloc(c);
            case "free" -> interp.doFree(c);
            default -> throw new IllegalStateException("未知内建函数 " + name);
        };
    }
}

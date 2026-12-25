/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.check;

/**
 * 全工具唯一的异常类型：编译期错误与运行期中止都用它抛出。
 *
 * <p>行号是<b>用户视角</b>：用户代码第 1 行 = 1。注入的教材预置头位于用户代码之前，
 * 其行号用 {@code line <= 0} 表示（见 {@link #where()}）。
 */
public final class DsvizError extends RuntimeException {

    public enum Kind {
        /** 语法 / 语义错误（编译期） */
        COMPILE,
        /** 运行期中止（预算 / 越界写 / 空指针 / 除零） */
        RUNTIME,
        /** 明确不支持的语法或库函数 */
        UNSUPPORTED
    }

    private final Kind kind;
    private final int line;
    private final int col;
    private final String hint;

    public DsvizError(Kind kind, int line, int col, String message, String hint) {
        super(message);
        this.kind = kind;
        this.line = line;
        this.col = col;
        this.hint = hint;
    }

    public static DsvizError compile(int line, int col, String msg, String hint) {
        return new DsvizError(Kind.COMPILE, line, col, msg, hint);
    }

    public static DsvizError runtime(int line, int col, String msg, String hint) {
        return new DsvizError(Kind.RUNTIME, line, col, msg, hint);
    }

    public static DsvizError unsupported(int line, int col, String what) {
        return new DsvizError(Kind.UNSUPPORTED, line, col,
                "本工具不支持 " + what,
                "支持范围见 README / PROJECT.md 的「教学子集」一节；" +
                        "若这是教材必备写法，请把它记下来反馈给开发者。");
    }

    /** 换一条更贴切的改写建议（保留类型与位置）。 */
    public DsvizError withHint(String newHint) {
        return new DsvizError(kind, line, col, getMessage(), newHint);
    }

    public Kind kind() {
        return kind;
    }

    public int line() {
        return line;
    }

    public int col() {
        return col;
    }

    public String hint() {
        return hint;
    }

    /** 人话形式：{@code 第 9 行第 12 列：缺少分号}；预置头则标 {@code （教材预置头）} */
    public String where() {
        if (line <= 0) {
            return "（教材预置头）第 " + (-line + 1) + " 行第 " + col + " 列";
        }
        return "第 " + line + " 行第 " + col + " 列";
    }

    public String format() {
        StringBuilder sb = new StringBuilder();
        sb.append(where()).append('：').append(getMessage());
        if (hint != null && !hint.isEmpty()) {
            sb.append('\n').append("  提示：").append(hint);
        }
        return sb.toString();
    }
}

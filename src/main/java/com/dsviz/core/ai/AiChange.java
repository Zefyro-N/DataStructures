/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

/**
 * 一处改动（TASK-0011 §三-1 输出 JSON 的 {@code changes} 元素）。
 *
 * @param line   改动所在的原始行号（1 起；模型可能给 0，表示"整段替换"）
 * @param before 原文这一行（用于 diff 的删除行/红底）
 * @param after  改写后这一行（用于 diff 的新增行/绿底）
 * @param why    为什么这么改
 */
public record AiChange(int line, String before, String after, String why) {

    public AiChange {
        before = before == null ? "" : before;
        after = after == null ? "" : after;
        why = why == null ? "" : why;
    }

    /** 一句话摘要（列表里显示）。 */
    public String summary() {
        String b = before.trim();
        String a = after.trim();
        if (b.length() > 60) {
            b = b.substring(0, 60) + "…";
        }
        if (a.length() > 60) {
            a = a.substring(0, 60) + "…";
        }
        return (line > 0 ? "第 " + line + " 行  " : "") + b + "  →  " + a;
    }
}

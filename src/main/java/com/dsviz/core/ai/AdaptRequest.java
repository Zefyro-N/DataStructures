/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次"代码适配"的输入（TASK-0011 §三-1）。
 *
 * <p>刻意<b>不引用</b> {@code InputVerdict.Issue}：问题列表在这里只是"已经写好的几行人话"，
 * 这样 {@code core.ai} 不依赖 {@code core.driver}，Owner 换判定逻辑时这边不用动。
 *
 * @param code       用户原始代码全文（不截断、不改一字）
 * @param issues     三档判定给出的问题（每条形如"第 12 行：… 建议：…"）
 * @param problems   上一轮自审给出的问题（第一次生成时为空；重生成时非空）
 * @param forceOptimize 用户是否显式点了"强制优化"（①档代码默认拒绝适配）
 * @param sourceReady   三档判定是不是 ① 档（"可直接演示"）。为 true 且没点强制优化时，
 *                      流水线<b>不发任何请求</b>——这就是 ①档保护（TASK-0011 §三-4 ③）
 */
public record AdaptRequest(String code, List<String> issues, List<String> problems,
                           boolean forceOptimize, boolean sourceReady) {

    public AdaptRequest {
        code = code == null ? "" : code;
        issues = issues == null ? List.of() : List.copyOf(issues);
        problems = problems == null ? List.of() : List.copyOf(problems);
    }

    public static AdaptRequest of(String code, List<String> issues) {
        return new AdaptRequest(code, issues, List.of(), false, false);
    }

    public static AdaptRequest of(String code, List<String> issues, boolean sourceReady) {
        return new AdaptRequest(code, issues, List.of(), false, sourceReady);
    }

    /** 带上一轮自审问题的新请求（重生成用）。 */
    public AdaptRequest withProblems(List<String> next) {
        return new AdaptRequest(code, issues, next, forceOptimize, sourceReady);
    }

    /** 输入行数（决定 max_tokens，见 {@link Prompt#tokenBudget(int)}）。 */
    public int lines() {
        int n = 1;
        for (int i = 0; i < code.length(); i++) {
            if (code.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    /** 问题列表拼成文本（发给模型）。 */
    public String issuesText() {
        if (issues.isEmpty()) {
            return "(三档判定没有给出具体问题)";
        }
        StringBuilder sb = new StringBuilder();
        for (String s : issues) {
            sb.append("- ").append(s).append('\n');
        }
        return sb.toString();
    }

    public String problemsText() {
        if (problems.isEmpty()) {
            return "(无)";
        }
        StringBuilder sb = new StringBuilder();
        for (String s : problems) {
            sb.append("- ").append(s).append('\n');
        }
        return sb.toString();
    }

    /** 供诊断/测试使用：把输入压成一行摘要。 */
    public String summary() {
        List<String> bits = new ArrayList<>();
        bits.add("lines=" + lines());
        bits.add("issues=" + issues.size());
        bits.add("problems=" + problems.size());
        bits.add("force=" + forceOptimize);
        bits.add("ready=" + sourceReady);
        return String.join(" ", bits);
    }
}

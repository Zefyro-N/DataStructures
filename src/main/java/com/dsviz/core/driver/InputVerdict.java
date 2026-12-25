/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.driver;

import com.dsviz.core.check.CodeSniffer;
import com.dsviz.core.check.DsvizError;

import java.util.ArrayList;
import java.util.List;

/**
 * 三档判定（TASK-0005 §三-6）：一份贴进来的代码，是<b>能直接演示</b>、<b>需要少量适配</b>、
 * 还是<b>超出范围</b>。
 *
 * <p><b>判据建立在真实能力上</b>，不是正则猜：
 * <ol>
 *   <li>先跑真正的编译前置（词法 → 嗅探 → 语法 → 类型检查），拿到真实的行列与原因</li>
 *   <li>编译通过 ⇒ ①档（`scanf` 需要输入不算问题，交互/预填都能给）</li>
 *   <li>失败但被嗅探判定为 C++ / 文件 IO ⇒ ③档</li>
 *   <li>其余失败 ⇒ ②档，带上行号与改写建议</li>
 * </ol>
 *
 * <p>纯静态：<b>不执行</b>用户代码，因此不会卡住 UI，也不会因为程序死循环而判不出来。
 */
public final class InputVerdict {

    /** 三档。 */
    public enum Tier {
        /** ① 可直接演示 */
        READY,
        /** ② 需少量适配 */
        NEEDS_ADAPT,
        /** ③ 超出范围 */
        OUT_OF_SCOPE
    }

    /** 一条问题（行号、原因、改写建议）。 */
    public record Issue(int line, int col, String reason, String advice) {
        @Override
        public String toString() {
            return "第 " + line + " 行：" + reason;
        }
    }

    /** 判定结果。 */
    public record Verdict(Tier tier, List<Issue> issues, String summary) {

        public boolean ready() {
            return tier == Tier.READY;
        }

        /** 一句话结论（给界面角标用）。 */
        public String badge() {
            return switch (tier) {
                case READY -> "① 可直接演示";
                case NEEDS_ADAPT -> "② 需少量适配";
                case OUT_OF_SCOPE -> "③ 超出范围";
            };
        }
    }

    private InputVerdict() {
    }

    /**
     * 判定一份代码。
     *
     * @param code          用户代码（未注入预置头）
     * @param injectPreamble 是否注入教材预置头（与运行时保持一致）
     */
    public static Verdict judge(String code, boolean injectPreamble) {
        if (code == null || code.isBlank()) {
            return new Verdict(Tier.NEEDS_ADAPT, List.of(),
                    "代码是空的：先粘贴一段 C 代码再检查。");
        }
        // 先嗅探：C++ / 文件 IO 这类"一眼越界"的写法必须优先判出来（附具体改写建议）
        CodeSniffer.Hit hit = Driver.sniff(code);
        if (hit != null) {
            Issue issue = new Issue(hit.line(), hit.col(), hit.reason(), hit.advice());
            return hit.outOfScope()
                    ? new Verdict(Tier.OUT_OF_SCOPE, List.of(issue), "超出范围：" + hit.reason())
                    : new Verdict(Tier.NEEDS_ADAPT, List.of(issue), "改一处就能演示：" + hit.reason());
        }
        try {
            Driver.compile(code, injectPreamble);
            return new Verdict(Tier.READY, List.of(),
                    "可以直接演示（有 main 就从 main 开始，没有 main 就用启动器指定入口）。");
        } catch (DsvizError e) {
            return classify(code, injectPreamble, e);
        } catch (RuntimeException e) {
            return new Verdict(Tier.NEEDS_ADAPT,
                    List.of(new Issue(0, 0, "检查时出现内部错误：" + e.getMessage(),
                            "请把这段代码反馈给开发者。")),
                    "无法判定（引擎内部错误）。");
        }
    }

    /** 默认注入预置头（与界面「运行」的默认行为一致）。 */
    public static Verdict judge(String code) {
        return judge(code, true);
    }

    private static Verdict classify(String code, boolean injectPreamble, DsvizError e) {
        Issue issue = new Issue(e.line(), e.col(), e.getMessage(),
                e.hint() == null ? "" : e.hint());
        String msg = e.getMessage() == null ? "" : e.getMessage();
        // 嗅探给出的 C++ / 文件 IO 结论（消息里已含"这是 C++ 代码"或"本工具不做文件 IO"）
        if (msg.contains("这是 C++ 代码") || msg.contains("文件 IO")
                || e.kind() == DsvizError.Kind.UNSUPPORTED) {
            return new Verdict(Tier.OUT_OF_SCOPE, List.of(issue),
                    "超出范围：" + msg);
        }
        // 剩下的都是"改一改就能跑"的语法/类型问题
        return new Verdict(Tier.NEEDS_ADAPT, List.of(issue),
                "改一处就能演示：" + msg);
    }

    /** 便捷：只取档位。 */
    public static Tier tierOf(String code) {
        return judge(code).tier();
    }

    /** 便捷：把一次判定的问题列表压成多行文本（界面/日志用）。 */
    public static String describe(Verdict v) {
        StringBuilder sb = new StringBuilder(v.badge());
        if (!v.summary().isBlank()) {
            sb.append("　").append(v.summary());
        }
        List<Issue> issues = new ArrayList<>(v.issues());
        for (Issue i : issues) {
            sb.append('\n').append("  第 ").append(i.line()).append(" 行：").append(i.reason());
            if (!i.advice().isBlank()) {
                sb.append("\n    建议：").append(i.advice());
            }
        }
        return sb.toString();
    }
}

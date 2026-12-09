/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import java.util.List;

/**
 * 一次"两阶段适配"的完整结果（TASK-0011 §三-2）。
 *
 * <p>它同时承担两件事：把<b>网络层的事实</b>（finish_reason、调用次数、失败原因）
 * 交给 {@code VerifyGate} 判 G0/G1，以及把<b>候选代码与改动清单</b>交给 UI 做 diff。
 *
 * @param failure        失败原因（成功时为空）
 * @param finishReason   第一段回答的 finish_reason（G0 的判据：必须是 {@code stop}）
 * @param calls          实际发出的模型调用次数（1 = 一次生成 + 一次自审；2 = 多一次重生成）
 * @param reviewPassed   自审是否通过（未跑到自审时为 false）
 * @param reviewProblems 自审提出的问题（用于展示与重生成）
 * @param reviewRejected 自审本身不合格（没按 JSON 回答）
 */
public record AdaptOutcome(boolean ok, String code, List<AiChange> changes, String failure,
                           String finishReason, int calls, boolean reviewPassed,
                           List<String> reviewProblems, boolean reviewRejected,
                           String rawFirstAnswer) {

    public AdaptOutcome {
        code = code == null ? "" : code;
        changes = changes == null ? List.of() : List.copyOf(changes);
        failure = failure == null ? "" : failure;
        finishReason = finishReason == null ? "" : finishReason;
        reviewProblems = reviewProblems == null ? List.of() : List.copyOf(reviewProblems);
        rawFirstAnswer = rawFirstAnswer == null ? "" : rawFirstAnswer;
    }

    public static AdaptOutcome fail(String failure, String finishReason, int calls) {
        return new AdaptOutcome(false, "", List.of(), failure, finishReason, calls, false,
                List.of(), false, "");
    }

    /** 被截断（G0 拦截）。 */
    public boolean truncated() {
        return !finishReason.isBlank() && !"stop".equals(finishReason);
    }
}

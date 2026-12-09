/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

/**
 * 一次 AI 调用的结果（TASK-0010 §四-2）。UI 只读这个对象，不解析模型 JSON。
 *
 * @param ok        是否成功
 * @param text      模型回答原文（成功时）
 * @param errorKind 失败类型（成功时为 null）
 * @param message   给人看的一句话（失败时）
 * @param modelName 服务端返回的模型名（成功时可能有）
 * @param latencyMs    往返耗时（毫秒）
 * @param finishReason 服务端的 {@code finish_reason}（TASK-0011 §三-4 ① 的 G0 判据）：
 *                     {@code stop} 才算"完整回答"，{@code length} 表示被 max_tokens 截断
 */
public record AiResult(boolean ok, String text, AiErrorKind errorKind, String message,
                       String modelName, long latencyMs, String finishReason) {

    /** 兼容旧调用（解释任务不关心 finish_reason 时用）。 */
    public AiResult(boolean ok, String text, AiErrorKind errorKind, String message,
                    String modelName, long latencyMs) {
        this(ok, text, errorKind, message, modelName, latencyMs, "");
    }

    public static AiResult ok(String text, String modelName, long latencyMs) {
        return new AiResult(true, text, null, "", modelName, latencyMs, "");
    }

    public static AiResult ok(String text, String modelName, long latencyMs, String finishReason) {
        return new AiResult(true, text, null, "", modelName, latencyMs, finishReason);
    }

    public static AiResult fail(AiErrorKind kind, String detail, long latencyMs) {
        String msg = kind.humanMessage();
        if (detail != null && !detail.isBlank()) {
            msg = msg + "（" + detail + "）";
        }
        return new AiResult(false, "", kind, msg, "", latencyMs, "");
    }

    public boolean cancelled() {
        return errorKind == AiErrorKind.CANCELLED;
    }
}

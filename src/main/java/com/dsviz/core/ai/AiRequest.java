/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

/**
 * 一次"解释报错"的输入（TASK-0010 §四-3 上下文）。
 *
 * @param code      用户代码全文（不截断）
 * @param errorText 引擎原始报错（{@code DsvizError.format()} 的原文，一个字都不改）
 * @param line      出错行（1 起；未知则 0）
 * @param col       出错列（1 起；未知则 0）
 * @param question  用户额外补充的问题（可为空）
 */
public record AiRequest(String code, String errorText, int line, int col, String question) {

    public AiRequest {
        code = code == null ? "" : code;
        errorText = errorText == null ? "" : errorText;
        question = question == null ? "" : question;
    }

    public static AiRequest ofError(String code, String errorText, int line, int col) {
        return new AiRequest(code, errorText, line, col, "");
    }

    /** 发给模型的第一条 user 消息（纯文本，不含 JSON——JSON 由 AiClient 拼）。 */
    public String userMessage() {
        StringBuilder sb = new StringBuilder();
        sb.append("【引擎原始报错】\n").append(errorText.isBlank() ? "(无)" : errorText).append("\n\n");
        sb.append("【出错位置】第 ").append(line > 0 ? line : '?').append(" 行，第 ")
                .append(col > 0 ? col : '?').append(" 列\n\n");
        if (!question.isBlank()) {
            sb.append("【用户补充】\n").append(question).append("\n\n");
        }
        sb.append("【完整代码】\n```c\n").append(code).append("\n```\n");
        return sb.toString();
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

/**
 * AI 任务的三种类型（TASK-0011 §三-1）。
 *
 * <p>任务类型决定<b>用哪份 system prompt、输出什么形状</b>：
 * <ul>
 *   <li>{@link #EXPLAIN_ERROR}：四段中文说明（TASK-0010）</li>
 *   <li>{@link #ADAPT_CODE}：严格 JSON {@code {code, changes}}（TASK-0011 第一段）</li>
 *   <li>{@link #ADAPT_REVIEW}：严格 JSON {@code {pass, problems}}（TASK-0011 第二段）</li>
 * </ul>
 *
 * <p>任务类型只影响提示词与解析；<b>不影响</b>"模型能改什么"——能不能进编辑器永远由
 * {@code core.verify.VerifyGate} 决定。
 */
public enum AiTask {

    EXPLAIN_ERROR("explain"),
    ADAPT_CODE("adapt"),
    ADAPT_REVIEW("review");

    private final String slug;

    AiTask(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    /** 是否是"要改代码"的任务（只有这两个受 ①档保护 / Gate 约束）。 */
    public boolean isCodeTask() {
        return this == ADAPT_CODE;
    }
}

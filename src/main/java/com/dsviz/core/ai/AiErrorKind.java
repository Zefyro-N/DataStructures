/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

/**
 * AI 请求失败的类型（TASK-0010 §四-2）。
 *
 * <p>每一类都配一句人话——学生看到"401"是没有任何帮助的。
 * 这些文案是 <b>core</b> 的一部分（不是 UI 文案），因为"怎么解释失败"属于客户端契约。
 */
public enum AiErrorKind {

    /** 域名解析不了：地址写错、或没联网。 */
    DNS("连不上服务器", "检查服务地址是否写对（例如 https://api.deepseek.com），以及本机网络是否正常。"),
    /** 超时。 */
    TIMEOUT("请求超时", "网络慢或服务端没响应；稍后再试，或换一个更近的服务地址。"),
    /** 401 / 403。 */
    UNAUTHORIZED("密钥无效或没有权限", "检查 API Key 是否填对、是否已过期、是否属于这个服务商。"),
    /** 404：地址或模型名不对。 */
    NOT_FOUND("地址或模型不存在", "服务地址应该是 https://<服务商域名>（本工具会自动补 /v1/chat/completions）；"
            + "模型名请填服务商文档里的名字，例如 deepseek-chat。"),
    /** 429。 */
    RATE_LIMIT("请求太频繁或被限流", "稍等几十秒再试；免费额度用尽时也会这样。"),
    /** 5xx。 */
    SERVER("服务端出错", "这是服务商那边的问题；稍后重试，或换个服务商。"),
    /** 返回的不是预期 JSON。 */
    BAD_RESPONSE("返回内容无法解析", "服务可能不是 OpenAI 兼容接口；换用兼容 /v1/chat/completions 的服务。"),
    /** 用户点了取消。 */
    CANCELLED("已取消", "请求已中止，不影响其他功能。"),
    /** 其他。 */
    OTHER("请求失败", "查看下面的详细信息；这不影响本工具的其他功能。");

    private final String title;
    private final String advice;

    AiErrorKind(String title, String advice) {
        this.title = title;
        this.advice = advice;
    }

    public String title() {
        return title;
    }

    public String advice() {
        return advice;
    }

    /** 给界面用的一句话（标题 + 建议）。 */
    public String humanMessage() {
        return title + "：" + advice;
    }

    /** HTTP 状态码 → 类型。 */
    public static AiErrorKind fromStatus(int status) {
        if (status == 401 || status == 403) {
            return UNAUTHORIZED;
        }
        if (status == 404) {
            return NOT_FOUND;
        }
        if (status == 429) {
            return RATE_LIMIT;
        }
        if (status >= 500) {
            return SERVER;
        }
        return OTHER;
    }
}

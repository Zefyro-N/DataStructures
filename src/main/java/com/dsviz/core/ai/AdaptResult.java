/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link AiTask#ADAPT_CODE} 的回答解析结果（TASK-0011 §三-1）。
 *
 * <p><b>严格</b>：只认 JSON 对象里的 {@code code} 字段，且必须是非空字符串；
 * <b>不接受裸文本</b>（"下面是改好的代码：…"这种一律判失败），因为裸文本意味着模型没有
 * 遵守输出契约，后续的 {@code changes} 也就无从校验。
 *
 * <p>唯一容忍的是 Markdown 代码围栏（{@code ```json … ```}）——那是运输层的包装，
 * 剥掉之后仍然是 JSON 对象；这不是放宽结构要求。
 */
public record AdaptResult(boolean ok, String code, List<AiChange> changes, String problem) {

    public AdaptResult {
        code = code == null ? "" : code;
        changes = changes == null ? List.of() : List.copyOf(changes);
        problem = problem == null ? "" : problem;
    }

    public static AdaptResult fail(String problem) {
        return new AdaptResult(false, "", List.of(), problem);
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 解析一段模型回答。 */
    public static AdaptResult parse(String text) {
        String body = stripFence(text);
        if (body.isBlank()) {
            return fail("回答是空的");
        }
        if (!body.startsWith("{")) {
            return fail("回答不是 JSON 对象（模型给了裸文本；本任务要求严格 JSON）");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(body);
        } catch (Exception e) {
            return fail("JSON 解析失败：" + shortMsg(e));
        }
        if (root == null || !root.isObject()) {
            return fail("JSON 顶层不是对象");
        }
        JsonNode codeNode = root.get("code");
        if (codeNode == null) {
            return fail("JSON 里没有 code 字段");
        }
        if (!codeNode.isTextual()) {
            return fail("code 字段不是字符串（实际类型 " + codeNode.getNodeType() + "）");
        }
        String code = codeNode.asText("");
        if (code.isBlank()) {
            return fail("code 字段是空的");
        }
        List<AiChange> changes = new ArrayList<>();
        JsonNode arr = root.get("changes");
        if (arr != null && arr.isArray()) {
            for (JsonNode c : arr) {
                if (!c.isObject()) {
                    continue;
                }
                changes.add(new AiChange(
                        c.path("line").asInt(0),
                        c.path("before").asText(""),
                        c.path("after").asText(""),
                        c.path("why").asText("")));
            }
        }
        // changes 缺失只记录不失败：diff 仍可由"原文 vs 改写"整体算出；
        // 但"有了 changes 却一条都不合法"要算失败，否则模型在敷衍。
        if (arr != null && arr.isArray() && arr.size() > 0 && changes.isEmpty()) {
            return fail("changes 数组里没有合法元素");
        }
        return new AdaptResult(true, code, changes, "");
    }

    /** 自审回答的解析结果。 */
    public record Review(boolean ok, boolean pass, List<String> problems, String problem) {
    }

    /** 解析 {@link AiTask#ADAPT_REVIEW} 的回答。 */
    public static Review parseReview(String text) {
        String body = stripFence(text);
        if (!body.startsWith("{")) {
            return new Review(false, false, List.of(), "自审回答不是 JSON 对象");
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            JsonNode pass = root.get("pass");
            if (pass == null || !pass.isBoolean()) {
                return new Review(false, false, List.of(), "自审 JSON 里没有布尔 pass 字段");
            }
            List<String> problems = new ArrayList<>();
            JsonNode arr = root.get("problems");
            if (arr != null && arr.isArray()) {
                for (JsonNode p : arr) {
                    String s = p.asText("");
                    if (!s.isBlank()) {
                        problems.add(s);
                    }
                }
            }
            return new Review(true, pass.asBoolean(), problems, "");
        } catch (Exception e) {
            return new Review(false, false, List.of(), "自审 JSON 解析失败：" + shortMsg(e));
        }
    }

    /** 剥掉 Markdown 代码围栏（```json / ```c / ```）。 */
    static String stripFence(String text) {
        String s = text == null ? "" : text.trim();
        if (!s.startsWith("```")) {
            return s;
        }
        int nl = s.indexOf('\n');
        if (nl < 0) {
            return s;
        }
        s = s.substring(nl + 1);
        int end = s.lastIndexOf("```");
        if (end >= 0) {
            s = s.substring(0, end);
        }
        return s.trim();
    }

    private static String shortMsg(Exception e) {
        String m = e.getMessage();
        if (m == null) {
            return e.getClass().getSimpleName();
        }
        return m.length() > 120 ? m.substring(0, 120) + "…" : m;
    }
}

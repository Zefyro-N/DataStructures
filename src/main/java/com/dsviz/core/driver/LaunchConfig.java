/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.driver;

import com.dsviz.core.check.DsvizError;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 启动配置（DESIGN §7.4 / PROJECT.md §6）：示例或用户代码「没有 main」时，用它指定入口与实参。
 *
 * <p>格式：
 * <pre>{@code
 * { "entry": "ListInsert",
 *   "args": { "L": { "init": "seq", "params": { "elem": ["a","b"], "length": 2 } },
 *             "i": 3, "e": "x" } }
 * }</pre>
 */
public final class LaunchConfig {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public final String entry;
    private final Map<String, JsonNode> args;
    private final String raw;
    /** 逻辑视图布局提示（LIST/VLIST/TREE/GRAPH/GRID），可为 null 表示自动推断。 */
    public final String viewLayout;
    /** 逻辑视图的根变量名（如 T、L、G），可为 null。 */
    public final String viewRoot;
    /** {@code "view": {"directed": true}} —— 强制按有向图绘制（null = 自动判定）。 */
    public final Boolean viewDirected;
    /** 预填输入（{@code "input": ["1","30"]}）：按序消费，一项 = 一次 scanf 读入。 */
    public final List<String> inputValues;
    /** 预填输入（{@code "inputText": "1 30 5"}）：整段文本按空白切分。 */
    public final String inputText;

    public LaunchConfig(String entry, Map<String, JsonNode> args, String raw) {
        this(entry, args, raw, null, null);
    }

    public LaunchConfig(String entry, Map<String, JsonNode> args, String raw,
                        String viewLayout, String viewRoot) {
        this(entry, args, raw, viewLayout, viewRoot, List.of(), null, null);
    }

    public LaunchConfig(String entry, Map<String, JsonNode> args, String raw,
                        String viewLayout, String viewRoot,
                        List<String> inputValues, String inputText) {
        this(entry, args, raw, viewLayout, viewRoot, inputValues, inputText, null);
    }

    public LaunchConfig(String entry, Map<String, JsonNode> args, String raw,
                        String viewLayout, String viewRoot,
                        List<String> inputValues, String inputText, Boolean viewDirected) {
        this.entry = entry;
        this.args = args;
        this.raw = raw;
        this.viewLayout = viewLayout;
        this.viewRoot = viewRoot;
        this.inputValues = inputValues == null ? List.of() : List.copyOf(inputValues);
        this.inputText = inputText;
        this.viewDirected = viewDirected;
    }

    /** 有没有预填输入。 */
    public boolean hasInput() {
        return !inputValues.isEmpty() || (inputText != null && !inputText.isBlank());
    }

    public static LaunchConfig parse(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            String entry = root.path("entry").asText(null);
            if (entry == null || entry.isBlank()) {
                throw DsvizError.compile(0, 0,
                        "启动配置缺少 entry（要调用的函数名）",
                        "示例：{\"entry\":\"ListInsert\",\"args\":{...}}");
            }
            Map<String, JsonNode> args = new LinkedHashMap<>();
            JsonNode argsNode = root.path("args");
            if (argsNode.isObject()) {
                argsNode.fields().forEachRemaining(e -> args.put(e.getKey(), e.getValue()));
            }
            // view 提示：{"layout":"TREE","root":"T"}
            String layout = null;
            String rootVar = null;
            Boolean directed = null;
            JsonNode view = root.path("view");
            if (view.isObject()) {
                layout = view.path("layout").asText(null);
                rootVar = view.path("root").asText(null);
                if (view.has("directed")) {
                    directed = view.path("directed").asBoolean();
                }
            } else if (view.isTextual()) {
                layout = view.asText();
            }
            // 预填输入：input 是数组（一项 = 一次读入），inputText 是整段文本
            List<String> inputValues = new ArrayList<>();
            JsonNode in = root.path("input");
            if (in.isArray()) {
                in.forEach(n -> inputValues.add(n.isTextual() ? n.asText() : n.asText()));
            } else if (in.isTextual()) {
                inputValues.add(in.asText());
            }
            String inputText = root.path("inputText").asText(null);
            return new LaunchConfig(entry, args, json, layout, rootVar, inputValues, inputText,
                    directed);
        } catch (IOException e) {
            throw DsvizError.compile(0, 0, "启动配置不是合法 JSON：" + e.getMessage(),
                    "检查逗号、引号与大括号是否配对。");
        }
    }

    public static LaunchConfig load(Path path) {
        try {
            return parse(Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw DsvizError.compile(0, 0, "读不到启动配置：" + path, e.getMessage());
        }
    }

    /** 全部实参（界面重新拼配置时要带上，否则示例的实参会被丢成 0）。 */
    public Map<String, JsonNode> args() {
        return args;
    }

    public JsonNode arg(String name) {
        return args.get(name);
    }

    public boolean has(String name) {
        return args.containsKey(name);
    }

    public List<String> argNames() {
        return new ArrayList<>(args.keySet());
    }

    public String raw() {
        return raw;
    }

    /** 空配置：只用于「有 main」的情形。 */
    public static LaunchConfig none() {
        return new LaunchConfig(null, Map.of(), "{}", null, null);
    }

    /** 带预填输入的配置（测试与无人值守截图用）。 */
    public static LaunchConfig withInput(String entry, List<String> values) {
        return new LaunchConfig(entry, Map.of(), "{}", null, null, values, null, null);
    }

    /** 强制有向/无向（测试与截图用）。 */
    public static LaunchConfig withDirected(String entry, List<String> values, Boolean directed) {
        return new LaunchConfig(entry, Map.of(), "{}", null, null, values, null, directed);
    }
}

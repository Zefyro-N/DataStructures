/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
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

    public LaunchConfig(String entry, Map<String, JsonNode> args, String raw) {
        this.entry = entry;
        this.args = args;
        this.raw = raw;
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
            return new LaunchConfig(entry, args, json);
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
        return new LaunchConfig(null, Map.of(), "{}");
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 非几何类设置（TASK-0016 §三-3 / UI-DESIGN §7）：常规（恢复上次示例 / 字号）。
 *
 * <p>AI 相关字段已在 TASK-0018 彻底移除；旧文件里若还留着未知字段，
 * Jackson 默认忽略，不影响启动。
 */
public final class SettingsStore {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 设置快照（AI 相关字段已随 TASK-0018 移除；旧文件里多余字段会被自动忽略）。 */
    public record Settings(boolean restoreSample, double fontSize) {

        public static Settings defaults() {
            return new Settings(false, 13.0);
        }
    }

    private final Path file = path();

    public static Path path() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData, "StructView", "settings.json");
        }
        return Path.of(System.getProperty("user.home"), ".structview", "settings.json");
    }

    public Path file() {
        return file;
    }

    public Settings load() {
        Settings def = Settings.defaults();
        try {
            if (!Files.isRegularFile(file)) {
                return def;
            }
            JsonNode n = MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8));
            if (n == null || !n.isObject()) {
                return def;
            }
            return new Settings(
                    n.path("restoreSample").isBoolean() ? n.path("restoreSample").asBoolean()
                            : def.restoreSample(),
                    n.path("fontSize").isNumber() ? n.path("fontSize").asDouble()
                            : def.fontSize());
        } catch (Exception e) {
            System.err.println("[settings] 读取失败，回落默认值：" + e);
            return def;
        }
    }

    public boolean save(Settings s) {
        try {
            Files.createDirectories(file.getParent());
            ObjectNode n = MAPPER.createObjectNode();
            n.put("restoreSample", s.restoreSample());
            n.put("fontSize", s.fontSize());
            // 明确不写 apiKey：从字段层面就不存在
            Files.writeString(file, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(n),
                    StandardCharsets.UTF_8);
            return true;
        } catch (Exception e) {
            System.err.println("[settings] 写盘失败（忽略）：" + e);
            return false;
        }
    }
}

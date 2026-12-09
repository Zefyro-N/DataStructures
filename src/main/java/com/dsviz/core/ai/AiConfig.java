/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * AI 助手的配置（TASK-0010 §四-1）。
 *
 * <p><b>密钥不落盘</b>：{@link #apiKey} 只存在于本次运行的进程内存里；写盘的只有
 * {@code baseUrl} 与 {@code model}。
 *
 * <p><b>地址规范化</b>：用户可能填 {@code https://api.deepseek.com}、{@code .../v1}、
 * {@code .../v1/chat/completions} 三种写法，统一归一到 {@code {root}/v1}，
 * 对外只暴露 {@link #endpoint()}。
 */
public final class AiConfig {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 环境变量优先级低：面板里填的 key 会覆盖它。 */
    public static final String ENV_KEY = "DSVIZ_AI_KEY";

    public final String baseUrl;
    public final String model;
    /** 仅内存：不写盘、不进日志、异常信息里只出现打码形式。 */
    private final String apiKeyInMemory;

    public AiConfig(String baseUrl, String model, String apiKeyInMemory) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.model = model == null ? "" : model.trim();
        this.apiKeyInMemory = apiKeyInMemory == null ? "" : apiKeyInMemory.trim();
    }

    /** 归一后的根地址（不含 {@code /v1}）。 */
    public String root() {
        String r = baseUrl;
        while (r.endsWith("/")) {
            r = r.substring(0, r.length() - 1);
        }
        if (r.endsWith("/v1/chat/completions")) {
            r = r.substring(0, r.length() - "/v1/chat/completions".length());
        } else if (r.endsWith("/v1")) {
            r = r.substring(0, r.length() - "/v1".length());
        }
        while (r.endsWith("/")) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    /** 实际请求地址：{@code {root}/v1/chat/completions}。 */
    public String endpoint() {
        return root() + "/v1/chat/completions";
    }

    /** 只取主机名（隐私提示用：「将把代码发送到 xxx」）。 */
    public String host() {
        String r = root();
        int i = r.indexOf("://");
        if (i >= 0) {
            r = r.substring(i + 3);
        }
        int slash = r.indexOf('/');
        return slash >= 0 ? r.substring(0, slash) : r;
    }

    /** 有效密钥：面板输入优先，其次环境变量；都没有就是空。 */
    public String apiKey() {
        if (!apiKeyInMemory.isBlank()) {
            return apiKeyInMemory;
        }
        String env = System.getenv(ENV_KEY);
        return env == null ? "" : env.trim();
    }

    public boolean hasKey() {
        return !apiKey().isBlank();
    }

    /** 三项齐了才算配置完成。 */
    public boolean configured() {
        return !root().isBlank() && !model.isBlank() && hasKey();
    }

    /** 打码：{@code sk-abcd1234} → {@code sk-a****234}。 */
    public static String mask(String key) {
        if (key == null || key.isBlank()) {
            return "(空)";
        }
        if (key.length() <= 6) {
            return "****";
        }
        String head = key.substring(0, Math.min(4, key.length()));
        String tail = key.substring(key.length() - Math.min(3, key.length()));
        return head + "****" + tail;
    }

    public String maskedKey() {
        return mask(apiKey());
    }

    // ============================ 持久化（不含 key） ============================

    /** 配置文件位置：{@code %APPDATA%/DSViz/ai.json}（非 Windows 退到 {@code ~/.dsviz/ai.json}）。 */
    public static Path configPath() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData, "DSViz", "ai.json");
        }
        return Path.of(System.getProperty("user.home"), ".dsviz", "ai.json");
    }

    /** 读盘；文件不存在返回只有默认值的配置（不报错）。 */
    public static AiConfig load() {
        Path p = configPath();
        if (!Files.isRegularFile(p)) {
            return new AiConfig("", "", "");
        }
        try {
            JsonNode root = MAPPER.readTree(Files.readString(p, StandardCharsets.UTF_8));
            return new AiConfig(root.path("baseUrl").asText(""),
                    root.path("model").asText(""), "");
        } catch (IOException | RuntimeException e) {
            return new AiConfig("", "", "");
        }
    }

    /**
     * 写盘：<b>只写 baseUrl 与 model</b>。
     *
     * <p>这里刻意不接受 key 参数——从签名上就杜绝"顺手把 key 存了"。
     */
    public void save() {
        try {
            Path p = configPath();
            Files.createDirectories(p.getParent());
            var node = MAPPER.createObjectNode();
            node.put("baseUrl", root());
            node.put("model", model);
            Files.writeString(p, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            // 存不下就算了：不影响本次运行
        }
    }

    /** 换一份 key（仅内存）。 */
    public AiConfig withKey(String key) {
        return new AiConfig(baseUrl, model, key);
    }

    public AiConfig withBaseUrlAndModel(String url, String mdl) {
        return new AiConfig(url, mdl, apiKeyInMemory);
    }
}

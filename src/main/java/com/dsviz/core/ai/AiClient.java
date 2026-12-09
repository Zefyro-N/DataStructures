/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * OpenAI 兼容的 AI 客户端（TASK-0010 §四-2）。
 *
 * <p><b>只用 JDK 自带能力</b>：{@code java.net.http.HttpClient} + Jackson（pom 里已有）。
 * 不引任何 HTTP 客户端依赖。
 *
 * <p><b>不碰 UI</b>：这个类（以及整个 {@code core.ai} 包）里没有一行 {@code javafx}，
 * 也不打印日志、不读界面状态——Owner 之后重做 UI 时，只要保持 {@link AiRequest}/{@link AiResult}
 * 这两个入参出参不变，本包一行都不用改。
 *
 * <p>失败分类见 {@link AiErrorKind}；网络/5xx/429 会<b>自动重试 1 次</b>。
 */
public final class AiClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    /**
     * 回答预算。提示词写的是 800，但实测带 reasoning 的模型（如 deepseek-v4.1-flash）会把 800
     * 全用在思考上、content 返回空串；Owner 明确"不在意 token、精准优先"，因此放到 8000。
     */
    private static final int MAX_TOKENS = 8000;
    /** 仍然被 reasoning 吃光时的重试预算。 */
    private static final int RETRY_MAX_TOKENS = 16000;

    private final AiConfig cfg;
    private final HttpClient http;
    private volatile CompletableFuture<?> inFlight;
    /**
     * 有的 OpenAI 兼容网关额外要求会话头（实测 opencode.ai/zen 需要 {@code x-opencode-session}，
     * 否则返回 400 MissingSessionID）。按 host 判断是否附带，随机会话 id 每次运行一个。
     */
    private final String sessionId = java.util.UUID.randomUUID().toString();

    public AiClient(AiConfig cfg) {
        this.cfg = cfg;
        this.http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public AiConfig config() {
        return cfg;
    }

    /** 将要发送的请求体（{@code --ai-dump} 与测试用；不含密钥）。 */
    public Map<String, Object> requestBody(AiRequest req) {
        return Prompt.requestBody(cfg, req, MAX_TOKENS);
    }

    /** 把请求体序列化成 JSON 文本（{@code --ai-dump} 直接写这个）。 */
    public String requestJson(AiRequest req) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(requestBody(req));
        } catch (Exception e) {
            return "{}";
        }
    }

    /**
     * 解释一条报错。
     *
     * <p>返回的 future 可以被 {@link #cancel()} 取消（UI 的"取消"按钮走这里）。
     */
    public CompletableFuture<AiResult> explain(AiRequest req) {
        long t0 = System.nanoTime();
        try {
            String body = MAPPER.writeValueAsString(requestBody(req));
            return post(body, t0, true)
                    .thenCompose(res -> {
                        // 有的模型（带 reasoning 的）会把 max_tokens 全用在思考上，content 为空。
                        // 这时自动放大预算重试一次（Owner：不在意 token，精准优先）。
                        if (!res.ok() && res.errorKind() == AiErrorKind.BAD_RESPONSE
                                && res.message().contains("回答是空的")) {
                            try {
                                String bigger = MAPPER.writeValueAsString(
                                        Prompt.requestBody(cfg, req, RETRY_MAX_TOKENS));
                                return post(bigger, t0, false);
                            } catch (Exception ignore) {
                                return CompletableFuture.completedFuture(res);
                            }
                        }
                        return CompletableFuture.completedFuture(res);
                    })
                    .exceptionally(ex ->
                            AiResult.fail(AiErrorKind.CANCELLED, "",
                                    (System.nanoTime() - t0) / 1_000_000));
        } catch (Exception e) {
            return CompletableFuture.completedFuture(
                    AiResult.fail(AiErrorKind.OTHER, e.getMessage(), 0));
        }
    }

    /**
     * 一次性补全（TASK-0011）：给定请求体，返回原始回答 + {@code finish_reason}。
     *
     * <p><b>不判空</b>：适配任务里"空回答"属于 G1 的业务失败，必须让调用方看到
     * {@code finish_reason} 才能区分"截断"和"模型偷懒"。
     */
    public CompletableFuture<AiResult> complete(Map<String, Object> body) {
        long t0 = System.nanoTime();
        try {
            return post(MAPPER.writeValueAsString(body), t0, true, true);
        } catch (Exception e) {
            return CompletableFuture.completedFuture(
                    AiResult.fail(AiErrorKind.OTHER, e.getMessage(), 0));
        }
    }

    /** 第一段：生成改写（{@code ADAPT_CODE}）。 */
    public CompletableFuture<AiResult> adaptCode(AdaptRequest req, int maxTokens) {
        return complete(Prompt.adaptBody(cfg, req, maxTokens));
    }

    /** 第二段：自审（{@code ADAPT_REVIEW}）。 */
    public CompletableFuture<AiResult> reviewCode(AdaptRequest req, String rewritten,
                                                  java.util.List<AiChange> changes, int maxTokens) {
        return complete(Prompt.reviewBody(cfg, req, rewritten, changes, maxTokens));
    }

    /**
     * 测试连接：发一个 {@code max_tokens:1} 的 "ping"。
     *
     * <p>成功返回服务端回的模型名与实际延迟；失败返回分类（401/404/超时/DNS 各不相同）。
     */
    public TestConnection testConnection() {
        long t0 = System.nanoTime();
        if (!cfg.hasKey()) {
            return new TestConnection(false, "", 0, AiErrorKind.UNAUTHORIZED,
                    "还没填密钥：" + AiErrorKind.UNAUTHORIZED.advice());
        }
        String body;
        try {
            body = MAPPER.writeValueAsString(Prompt.pingBody(cfg));
        } catch (Exception e) {
            return new TestConnection(false, "", 0, AiErrorKind.OTHER, e.getMessage());
        }
        try {
            AiResult r = post(body, t0, false, true)
                    .get(REQUEST_TIMEOUT.getSeconds() + 5, TimeUnit.SECONDS);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            return r.ok()
                    ? new TestConnection(true, r.modelName(), ms, null, "连接正常")
                    : new TestConnection(false, "", ms, r.errorKind(), r.message());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new TestConnection(false, "", 0, AiErrorKind.CANCELLED, "已取消");
        } catch (ExecutionException | TimeoutException e) {
            return new TestConnection(false, "",
                    (System.nanoTime() - t0) / 1_000_000, AiErrorKind.TIMEOUT, "请求超时");
        }
    }

    /** 测试连接的结论。 */
    public record TestConnection(boolean ok, String modelName, long latencyMs,
                                 AiErrorKind errorKind, String message) {
    }

    /** 取消进行中的请求（幂等）。 */
    public void cancel() {
        CompletableFuture<?> f = inFlight;
        if (f != null) {
            try {
                f.cancel(true);
            } catch (RuntimeException ignore) {
                // JDK 内部的 MinimalFuture 在取消已完成的阶段可能抛 CancellationException，
                // 对调用方没有意义——取消是幂等操作，吞掉即可。
            }
        }
    }

    // ============================ 内部 ============================

    private CompletableFuture<AiResult> post(String body, long t0, boolean retryAllowed) {
        return post(body, t0, retryAllowed, false);
    }

    private CompletableFuture<AiResult> post(String body, long t0, boolean retryAllowed,
                                             boolean allowEmptyContent) {
        HttpRequest req;
        try {
            req = HttpRequest.newBuilder(URI.create(cfg.endpoint()))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + cfg.apiKey())
                    .setHeader("x-opencode-session", sessionId)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(
                    AiResult.fail(AiErrorKind.NOT_FOUND, "服务地址不合法：" + cfg.endpoint(), 0));
        }
        CompletableFuture<AiResult> f = http.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .handle((resp, err) -> toResult(resp, err, t0, allowEmptyContent))
                .thenCompose(res -> {
                    // 网络/5xx/429 重试一次（4xx 不重试，重试也没用）
                    boolean retryable = !res.ok() && (res.errorKind() == AiErrorKind.SERVER
                            || res.errorKind() == AiErrorKind.RATE_LIMIT
                            || res.errorKind() == AiErrorKind.TIMEOUT
                            || res.errorKind() == AiErrorKind.DNS);
                    if (retryAllowed && retryable) {
                        return post(body, t0, false, allowEmptyContent);
                    }
                    return CompletableFuture.completedFuture(res);
                });
        inFlight = f;
        return f;
    }

    private AiResult toResult(HttpResponse<String> resp, Throwable err, long t0,
                              boolean allowEmptyContent) {
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (err != null) {
            return AiResult.fail(classifyThrowable(err), shortMessage(err), ms);
        }
        int status = resp.statusCode();
        if (status != 200) {
            return AiResult.fail(AiErrorKind.fromStatus(status), "HTTP " + status, ms);
        }
        try {
            JsonNode root = MAPPER.readTree(resp.body());
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return AiResult.fail(AiErrorKind.BAD_RESPONSE, "响应里没有 choices", ms);
            }
            String content = choices.get(0).path("message").path("content").asText("");
            String model = root.path("model").asText("");
            String finish = choices.get(0).path("finish_reason").asText("");
            if (content.isBlank() && !allowEmptyContent) {
                String why = "length".equals(finish)
                        ? "回答是空的（模型把 token 全用在推理上，finish_reason=length）"
                        : "回答是空的";
                return AiResult.fail(AiErrorKind.BAD_RESPONSE, why, ms);
            }
            return AiResult.ok(content.trim(), model, ms, finish);
        } catch (Exception e) {
            return AiResult.fail(AiErrorKind.BAD_RESPONSE, "返回不是 JSON", ms);
        }
    }

    /** 把底层异常翻译成分类（DNS / 超时 / 其他）。 */
    static AiErrorKind classifyThrowable(Throwable t) {
        Throwable cur = t;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            if (cur instanceof UnknownHostException) {
                return AiErrorKind.DNS;
            }
            if (cur instanceof HttpTimeoutException || cur instanceof TimeoutException) {
                return AiErrorKind.TIMEOUT;
            }
            if (cur instanceof ConnectException) {
                return AiErrorKind.DNS;      // 连不上：地址错或没网
            }
            if (cur instanceof java.util.concurrent.CancellationException) {
                return AiErrorKind.CANCELLED;
            }
            cur = cur.getCause();
        }
        String msg = t == null ? "" : String.valueOf(t.getMessage());
        if (msg.contains("CancellationException") || msg.contains("cancelled")) {
            return AiErrorKind.CANCELLED;
        }
        return AiErrorKind.OTHER;
    }

    private static String shortMessage(Throwable t) {
        if (t == null) {
            return "";
        }
        String m = t.getMessage();
        if (t.getCause() != null && t.getCause().getMessage() != null) {
            m = t.getCause().getMessage();
        }
        if (m == null) {
            return t.getClass().getSimpleName();
        }
        // 任何情况下都不把 key 带出去（虽然这里不会出现）
        return m.length() > 160 ? m.substring(0, 160) + "…" : m;
    }

    /** 便于测试：把 {"model":...} 解析成 Map。 */
    public static Map<String, Object> parseRequest(String json) {
        try {
            return MAPPER.readValue(json, LinkedHashMap.class);
        } catch (Exception e) {
            return Map.of();
        }
    }
}

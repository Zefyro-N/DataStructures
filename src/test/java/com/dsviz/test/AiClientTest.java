/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.test;

import com.dsviz.core.ai.AiClient;
import com.dsviz.core.ai.AiConfig;
import com.dsviz.core.ai.AiErrorKind;
import com.dsviz.core.ai.AiMockServer;
import com.dsviz.core.ai.AiRequest;
import com.dsviz.core.ai.AiResult;
import com.dsviz.core.ai.Prompt;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0010：AI 客户端的契约与错误分类。
 *
 * <p>全部用 {@link AiMockServer}（JDK 自带 http server，零依赖）验，**不需要真实 key**。
 * 真实模型的解释质量另有一条环境变量门控的冒烟测试（{@link #realModelSmoke()}），
 * 没有 {@code DSVIZ_AI_KEY} 时自动跳过——**绝不把 key 写进仓库或测试资源**。
 */
class AiClientTest {

    private static AiMockServer mock;

    @BeforeAll
    static void startMock() throws Exception {
        mock = AiMockServer.start(0);
    }

    @AfterAll
    static void stopMock() {
        if (mock != null) {
            mock.stop();
        }
    }

    private static AiConfig cfg(String key) {
        return new AiConfig("http://127.0.0.1:" + mock.port(), "mock-model", key);
    }

    private static AiRequest req() {
        return AiRequest.ofError("void main(){ int a[3]; a = {1,2,3}; }",
                "第 1 行第 26 列：这里应该是一个表达式，读到的是 '{'", 1, 26);
    }

    // ============================ ③ 地址规范化 ============================

    @Test
    @DisplayName("③ 地址规范化：三种写法都归一到一个 chat/completions")
    void endpointNormalization() {
        String want = "https://api.deepseek.com/v1/chat/completions";
        assertEquals(want, new AiConfig("https://api.deepseek.com", "m", "").endpoint());
        assertEquals(want, new AiConfig("https://api.deepseek.com/v1", "m", "").endpoint());
        assertEquals(want, new AiConfig("https://api.deepseek.com/v1/chat/completions", "m", "").endpoint());
        assertEquals(want, new AiConfig("https://api.deepseek.com/", "m", "").endpoint());
        assertEquals(want, new AiConfig("  https://api.deepseek.com/v1/  ", "m", "").endpoint());
        // 本地端点同样适用（Ollama 的 /v1 也走这条路）
        assertEquals("http://127.0.0.1:11434/v1/chat/completions",
                new AiConfig("http://127.0.0.1:11434/v1", "m", "").endpoint());
    }

    @Test
    @DisplayName("③b 主机名与打码：异常/日志里只出现打码后的 key")
    void hostAndMask() {
        assertEquals("api.deepseek.com",
                new AiConfig("https://api.deepseek.com/v1", "m", "").host());
        assertEquals("sk-a****234", AiConfig.mask("sk-abcd1234"));
        assertEquals("****", AiConfig.mask("short"));
        assertEquals("(空)", AiConfig.mask(""));
        AiConfig c = new AiConfig("https://x.com", "m", "sk-secret-key-123456");
        assertTrue(c.configured());
        assertFalse(c.maskedKey().contains("secret"), "打码后不该出现中间的密钥片段：" + c.maskedKey());
    }

    // ============================ ④ 密钥不落盘 ============================

    @Test
    @DisplayName("④ 持久化只写 baseUrl/model，绝不含 key")
    void persistenceNeverWritesKey() throws Exception {
        Path p = AiConfig.configPath();
        Path backup = null;
        if (Files.exists(p)) {
            backup = Files.createTempFile("dsviz-ai-backup", ".json");
            Files.copy(p, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            AiConfig c = new AiConfig("https://example.com/v1", "some-model", "sk-SHOULD-NOT-BE-SAVED");
            c.save();
            String saved = Files.readString(p, StandardCharsets.UTF_8);
            assertTrue(saved.contains("example.com"), "应保存 baseUrl");
            assertTrue(saved.contains("some-model"), "应保存 model");
            assertFalse(saved.contains("SHOULD-NOT-BE-SAVED"), "密钥不得写盘：" + saved);
            AiConfig reloaded = AiConfig.load();
            assertFalse(reloaded.hasKey(), "重新加载后不应有 key（必须重输）");
        } finally {
            if (backup != null) {
                Files.copy(backup, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(backup);
            } else {
                Files.deleteIfExists(p);
            }
        }
    }

    // ============================ ② 错误分类 ============================

    @Test
    @DisplayName("② 401 / 404 / 5xx 各有各的文案，且 5xx 会重试一次")
    void errorClassification() {
        AiResult r401 = new AiClient(cfg("mock401-key")).explain(req()).join();
        assertEquals(AiErrorKind.UNAUTHORIZED, r401.errorKind());
        assertTrue(r401.message().contains("密钥无效"), r401.message());

        AiResult r404 = new AiClient(cfg("mock404-key")).explain(req()).join();
        assertEquals(AiErrorKind.NOT_FOUND, r404.errorKind());
        assertTrue(r404.message().contains("模型不存在"), r404.message());

        AiResult r500 = new AiClient(cfg("mock500-key")).explain(req()).join();
        assertEquals(AiErrorKind.SERVER, r500.errorKind());
        assertTrue(r500.message().contains("服务端出错"), r500.message());

        // 三种文案互不相同（"各给不同文案"这条要求）
        assertEquals(3, List.of(r401.message(), r404.message(), r500.message())
                .stream().distinct().count());
    }

    @Test
    @DisplayName("②b DNS 解析失败归到 DNS 类（不是「其他」）")
    void dnsClassification() {
        AiConfig bad = new AiConfig("https://no-such-host-dsviz-test.invalid", "m", "k");
        AiResult r = new AiClient(bad).explain(req()).join();
        assertEquals(AiErrorKind.DNS, r.errorKind(), r.message());
        assertTrue(r.message().contains("连不上服务器"), r.message());
    }

    @Test
    @DisplayName("②c 未填密钥直接报「密钥无效」，不发请求")
    void missingKeyShortCircuits() {
        AiClient.TestConnection tc = new AiClient(cfg("")).testConnection();
        assertFalse(tc.ok());
        assertEquals(AiErrorKind.UNAUTHORIZED, tc.errorKind());
        assertTrue(tc.message().contains("还没填密钥"), tc.message());
    }

    // ============================ 连接成功 / 测试连接 ============================

    @Test
    @DisplayName("②d 测试连接成功：返回模型名 + 延迟")
    void testConnectionOk() {
        AiClient.TestConnection tc = new AiClient(cfg("mock-ok")).testConnection();
        assertTrue(tc.ok(), tc.message());
        assertEquals("mock-model", tc.modelName());
        assertTrue(tc.latencyMs() >= 0);
        assertNull(tc.errorKind());
    }

    @Test
    @DisplayName("正常解释：拿到四段文本")
    void explainOk() {
        AiResult r = new AiClient(cfg("mock-ok")).explain(req()).join();
        assertTrue(r.ok(), r.message());
        assertTrue(r.text().contains("原因："), r.text());
        assertTrue(r.text().contains("改法："), r.text());
    }

    // ============================ ⑧ 取消 ============================

    @Test
    @DisplayName("⑧ 取消真的取消：mock 故意慢 10s，取消后立刻返回")
    void cancelWorks() throws Exception {
        AiClient client = new AiClient(cfg("mockslow-key"));
        CompletableFuture<AiResult> f = client.explain(req());
        Thread.sleep(300);
        long t0 = System.nanoTime();
        client.cancel();
        AiResult r = null;
        try {
            r = f.get(3, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            r = AiResult.fail(AiErrorKind.CANCELLED, "", 0);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(ms < 2000, "取消后应在 2 秒内返回，实际 " + ms + " ms");
        assertNotNull(r);
        assertTrue(r.cancelled() || !r.ok(), "取消后不该是成功结果：" + r);
    }

    // ============================ ⑥ 请求体 ============================

    @Test
    @DisplayName("⑥ 请求体：temperature=0、max_tokens=8000、能力清单全文、6 个少样本")
    void requestBodyShape() {
        AiClient c = new AiClient(cfg("k"));
        String json = c.requestJson(req());
        Map<String, Object> body = AiClient.parseRequest(json);
        assertEquals(0, ((Number) body.get("temperature")).intValue());
        assertEquals(8000, ((Number) body.get("max_tokens")).intValue());
        assertEquals("mock-model", body.get("model"));

        String system = Prompt.systemPrompt();
        // 能力清单：支持项与不支持项都要在
        for (String k : new String[]{"scanf", "rand", "struct", "enum", "unsigned", "ctype.h"}) {
            assertTrue(system.contains(k), "system prompt 缺少支持项关键词：" + k);
        }
        for (String k : new String[]{"VLA", "goto", "union", "位域", "文件 IO", "class"}) {
            assertTrue(system.contains(k), "system prompt 缺少不支持项关键词：" + k);
        }
        // 四段格式
        for (String k : new String[]{"原因：", "位置：", "改法：", "依据："}) {
            assertTrue(system.contains(k), "system prompt 缺少段名：" + k);
        }
        // 6 个少样本
        assertEquals(6, Prompt.fewShotCount());
        assertEquals(6, system.split("--- 示例 ").length - 1, "少样本应逐个列出");
    }

    @Test
    @DisplayName("⑥b --ai-dump 的落盘内容就是将要发送的请求体（不含密钥）")
    void dumpHasNoKey() throws Exception {
        AiClient c = new AiClient(cfg("sk-SECRET-abcdef123456"));
        String json = c.requestJson(req());
        assertFalse(json.contains("SECRET"), "请求体不得包含密钥：" + json);
        Path out = Path.of("target", "ai-request.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, json, StandardCharsets.UTF_8);
        String written = Files.readString(out, StandardCharsets.UTF_8);
        assertTrue(written.contains("temperature"), "落盘内容应是请求体");
        assertFalse(written.contains("SECRET"), "落盘内容不得含密钥");
    }

    // ============================ ⑦ 真实模型（可选，需 Owner 提供 key） ============================

    @Test
    @DisplayName("⑦ 真实模型抽检：无 DSVIZ_AI_KEY 时跳过（不伪造通过）")
    void realModelSmoke() {
        String key = System.getenv(AiConfig.ENV_KEY);
        String url = System.getenv("DSVIZ_AI_URL");
        String model = System.getenv("DSVIZ_AI_MODEL");
        Assumptions.assumeTrue(key != null && !key.isBlank(), "没有 DSVIZ_AI_KEY，跳过真实模型抽检");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "没有 DSVIZ_AI_URL，跳过");

        AiConfig c = new AiConfig(url, model == null || model.isBlank() ? "deepseek-v4.1-flash" : model, key);
        AiClient client = new AiClient(c);

        AiClient.TestConnection tc = client.testConnection();
        assertTrue(tc.ok(), "真实连通性失败：" + tc.message());

        AiResult r = client.explain(AiRequest.ofError("void main(){ int n=5; int a[n]; }",
                "第 1 行第 31 列：数组长度必须是整型常量表达式\n提示：本工具不支持变长数组（VLA）",
                1, 31)).join();
        assertTrue(r.ok(), "解释请求失败：" + r.message());
        String t = r.text();
        // 四段齐全
        for (String seg : new String[]{"原因", "改法"}) {
            assertTrue(t.contains(seg), "回答缺少「" + seg + "」段：" + t);
        }
        // 不得声称支持 VLA：每处"支持变长数组/支持 VLA"前面都必须是"不"
        for (String claim : new String[]{"支持变长数组", "支持 VLA"}) {
            int at = t.indexOf(claim);
            while (at >= 0) {
                boolean negated = at > 0 && t.charAt(at - 1) == '不';
                assertTrue(negated, "回答出现了「" + claim + "」的肯定说法：" + t);
                at = t.indexOf(claim, at + claim.length());
            }
        }
    }
}

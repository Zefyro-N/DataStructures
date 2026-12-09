/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.test;

import com.dsviz.core.ai.AiAdaptPipeline;
import com.dsviz.core.ai.AiClient;
import com.dsviz.core.ai.AiConfig;
import com.dsviz.core.ai.AiMockServer;
import com.dsviz.core.ai.AiChange;
import com.dsviz.core.ai.AdaptOutcome;
import com.dsviz.core.ai.AdaptRequest;
import com.dsviz.core.ai.AdaptResult;
import com.dsviz.core.ai.Prompt;
import com.dsviz.core.verify.LineDiff;
import com.dsviz.core.verify.VerifyGate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0011 验收：适配两阶段 + VerifyGate（对应提示词 §五 的第 1–7、10 条）。
 *
 * <p>全部用本地 mock 服务跑，<b>不需要真实 key</b>；真实模型抽检见汇报 §9。
 */
class AiAdaptTest {

    /** 待适配的"原代码"：VLA 在编译期就会被引擎拒绝。 */
    private static final String ORIGINAL = """
            int main() {
                int n = 3; int i;
                int a[n];
                for (i = 0; i < n; i++) a[i] = i + 1;
                printf("%d", a[2]);
                return 0;
            }
            """;

    private interface Body {
        void run(AiMockServer mock) throws Exception;
    }

    /** 起一个 mock、配好 client、跑一段，最后关服务。 */
    private void withMock(String scenario, Body body) throws Exception {
        AiMockServer mock = AiMockServer.start(0);
        try {
            AiConfig cfg = new AiConfig("http://127.0.0.1:" + mock.port(), "mock-model",
                    "mockadapt-" + scenario);
            body.run(mock);
        } finally {
            mock.stop();
        }
    }

    private static AiConfig cfgOf(AiMockServer mock, String scenario) {
        return new AiConfig("http://127.0.0.1:" + mock.port(), "mock-model",
                "mockadapt-" + scenario);
    }

    // ============ 验收 1：四种坏 JSON 一律判失败 ============

    @Test
    @DisplayName("① 严格 JSON：code 是数字 / 没有 code / code 为空 / 裸文本 —— 四种都判失败")
    void fourKindsOfBadJsonAreRejected() {
        String[] bad = {
                "{\"code\": 123, \"changes\": []}",
                "{\"changes\": []}",
                "{\"code\": \"   \", \"changes\": []}",
                "下面是改好的代码：\nint main() { return 0; }",
                "{\"code\": \"int main(){} \", \"changes\": [\"x\"]}",   // changes 元素不合法
        };
        for (String text : bad) {
            AdaptResult r = AdaptResult.parse(text);
            assertFalse(r.ok(), "应该判失败：" + text);
            assertFalse(r.problem().isBlank(), "应给出失败原因：" + text);
        }
        // 正确的 JSON 要能过
        AdaptResult good = AdaptResult.parse("{\"code\": \"int main(){return 0;}\","
                + " \"changes\": [{\"line\": 1, \"before\": \"a\", \"after\": \"b\", \"why\": \"c\"}]}");
        assertTrue(good.ok());
        assertEquals(1, good.changes().size());
        // Markdown 围栏只是运输层包装，剥掉后仍是 JSON
        AdaptResult fenced = AdaptResult.parse("```json\n{\"code\": \"int main(){return 0;}\"}\n```");
        assertTrue(fenced.ok(), "代码围栏应当被剥掉");
    }

    // ============ 验收 2：截断拦截（G0） ============

    @Test
    @DisplayName("② finish_reason=length ⇒ 停在 G0，且没有任何一关放行")
    void truncatedIsBlockedAtG0() throws Exception {
        withMock("truncated", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "truncated"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            assertFalse(out.ok(), "截断的回答不能算成功");
            assertEquals("length", out.finishReason());
            assertEquals(2, out.calls(), "截断后会放大预算重试一次（共 2 次生成），仍不发自审");

            VerifyGate.Report report = VerifyGate.check(out, ORIGINAL, true);
            assertEquals(VerifyGate.Status.FAIL, report.of(VerifyGate.Level.G0).status(),
                    "G0 必须失败");
            assertFalse(report.allPassed(), "只要 G0 失败就不能出现可应用的结论");
            assertEquals(0, mock.reviewHits(), "截断后不该继续调用自审（实际 " + mock.reviewHits() + "）");
            assertEquals(2, mock.adaptHits(), "生成被调用 2 次（原始预算 + 放大预算的重试）");
        });
    }

    // ============ 验收 3：编译拦截（G2） ============

    @Test
    @DisplayName("③ 语法错的代码 ⇒ 停在 G2，并带出引擎原始报错")
    void syntaxErrorIsBlockedAtG2() throws Exception {
        withMock("badsyntax", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "badsyntax"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            assertTrue(out.ok(), "流水线本身成功（模型按 JSON 回答了）");

            VerifyGate.Report report = VerifyGate.check(out, ORIGINAL, true);
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G0).status());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G1).status());
            VerifyGate.Gate g2 = report.of(VerifyGate.Level.G2);
            assertEquals(VerifyGate.Status.FAIL, g2.status(), "G2 必须失败");
            assertTrue(g2.detail().contains("行"), "失败说明里应带行号（引擎原始报错）：" + g2.detail());
            assertEquals(VerifyGate.Status.SKIP, report.of(VerifyGate.Level.G3).status(),
                    "G2 失败后 G3 应跳过");
            assertFalse(report.allPassed());
        });
    }

    // ============ 验收 4：试运行拦截（G3） ============

    @Test
    @DisplayName("④ 死循环代码 ⇒ 停在 G3（限额中止）")
    void infiniteLoopIsBlockedAtG3() throws Exception {
        withMock("loop", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "loop"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            VerifyGate.Report report = VerifyGate.check(out, ORIGINAL, true);
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G2).status(),
                    "死循环代码语法是对的，G2 应通过：" + report.of(VerifyGate.Level.G2).detail());
            VerifyGate.Gate g3 = report.of(VerifyGate.Level.G3);
            assertEquals(VerifyGate.Status.FAIL, g3.status(), "G3 必须失败");
            assertTrue(g3.detail().contains("死循环") || g3.detail().contains("超时"),
                    "应说明是限额中止：" + g3.detail());
            assertFalse(report.allPassed());
        });
    }

    // ============ 验收 5：自审生效且只重生成一次 ============

    @Test
    @DisplayName("⑤ 自审 pass=false ⇒ 触发一次重生成；再失败即终止（共 4 次调用，不循环）")
    void reviewFailureRegeneratesExactlyOnce() throws Exception {
        withMock("reviewfail", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "reviewfail"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            assertFalse(out.ok(), "两轮自审都没过，不能算成功");
            assertEquals(4, out.calls(), "生成+自审 各两轮 = 4 次调用（实际 " + out.calls() + "）");
            assertEquals(2, mock.adaptHits(), "生成应被调用 2 次");
            assertEquals(2, mock.reviewHits(), "自审应被调用 2 次");
            assertFalse(out.reviewPassed());
            assertEquals(1, out.reviewProblems().size(), "自审问题应带回来展示");
            assertTrue(out.failure().contains("自审"), out.failure());
        });
    }

    // ============ 验收 6：①档保护（一个请求都不发） ============

    @Test
    @DisplayName("⑥ ①档代码 ⇒ 直接拒绝且**零请求**（mock 计数为 0）")
    void readyCodeIsRejectedWithoutAnyRequest() throws Exception {
        withMock("ok", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "ok"));
            AdaptRequest req = AdaptRequest.of(ORIGINAL, List.of(), true);   // sourceReady = true
            AdaptOutcome out = AiAdaptPipeline.run(client, req);
            assertFalse(out.ok());
            assertEquals(0, out.calls(), "①档保护下不应有任何模型调用");
            assertEquals(0, mock.hits(), "一个 HTTP 请求都不能发出去（实际 " + mock.hits() + "）");
            assertTrue(out.failure().contains("无需改写"), out.failure());
        });
    }

    @Test
    @DisplayName("⑥b 显式「强制优化」才放行：同一份 ①档代码，force=true 时正常发请求")
    void forceOptimizeBypassesReadyGuard() throws Exception {
        withMock("ok", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "ok"));
            AdaptRequest req = new AdaptRequest(ORIGINAL, List.of(), List.of(), true, true);
            AdaptOutcome out = AiAdaptPipeline.run(client, req);
            assertTrue(out.ok(), out.failure());
            assertEquals(2, out.calls());
            assertEquals(1, mock.adaptHits());
        });
    }

    // ============ 验收 7：动态 max_tokens ============

    @Test
    @DisplayName("⑦ max_tokens 按输入行数动态算：下限 4000、每行 40、上限 16000")
    void tokenBudgetIsDynamic() {
        assertEquals(4000, Prompt.tokenBudget(1));
        assertEquals(4000, Prompt.tokenBudget(60));
        assertEquals(4000, Prompt.tokenBudget(100));
        assertEquals(4800, Prompt.tokenBudget(120));
        assertEquals(16000, Prompt.tokenBudget(400));
        assertEquals(16000, Prompt.tokenBudget(9999));
        // 请求体里真的带上了这个数
        AiConfig cfg = new AiConfig("https://x.example", "m", "k");
        AdaptRequest req = AdaptRequest.of(ORIGINAL, List.of("第 4 行：VLA"));
        var body = Prompt.adaptBody(cfg, req, Prompt.tokenBudget(req.lines()));
        assertEquals(4000, ((Number) body.get("max_tokens")).intValue());
        assertEquals(0, ((Number) body.get("temperature")).intValue());
    }

    // ============ 验收 10：算法行守卫（G6） ============

    @Test
    @DisplayName("⑩ 改动碰了 if/for/while/return 且没说明 ⇒ G6 失败；说明了不支持的写法则放行")
    void algorithmLinesAreProtected() {
        VerifyGate.Gate bad = VerifyGate.g6(List.of(
                new AiChange(5, "    if (i < n) a[i] = 1;", "    if (i <= n) a[i] = 1;", "看起来更整齐")));
        assertEquals(VerifyGate.Status.FAIL, bad.status());
        assertTrue(bad.detail().contains("第 5 行"), bad.detail());

        VerifyGate.Gate excused = VerifyGate.g6(List.of(
                new AiChange(5, "    while (i < n) { }", "    for (i = 0; i < n; i++) { }",
                        "while 里用了 goto 跳出，本工具不支持 goto，改成 for")));
        assertEquals(VerifyGate.Status.PASS, excused.status(),
                "why 里说明了不支持项（goto）时应放行：" + excused.detail());

        // 删除型改动：整批里说明了"文件 IO 不支持"⇒ 删掉 if/return 分支算合理
        VerifyGate.Gate deletedWithBatchReason = VerifyGate.g6(List.of(
                new AiChange(12, "    fp = fopen(\"data.txt\", \"r\");", "", "fopen 属于文件 IO，本平台不支持"),
                new AiChange(13, "    if (fp == NULL) {", "", "没有文件句柄可判空，对应分支一并删除"),
                new AiChange(15, "        return 1;", "", "随打开失败分支删除")));
        assertEquals(VerifyGate.Status.PASS, deletedWithBatchReason.status(),
                "删掉不支持分支里的 if/return 应当放行：" + deletedWithBatchReason.detail());

        // 改写型改动（after 非空）的 if/for 仍然不许动
        VerifyGate.Gate rewritten = VerifyGate.g6(List.of(
                new AiChange(12, "    fp = fopen(\"a\", \"r\");", "", "fopen 属于文件 IO，不支持"),
                new AiChange(17, "    while (x < n) {", "    while (x <= n) {", "顺手改一下")));
        assertEquals(VerifyGate.Status.FAIL, rewritten.status(),
                "改了循环边界必须拦下：" + rewritten.detail());

        VerifyGate.Gate untouched = VerifyGate.g6(List.of(
                new AiChange(4, "    int a[n];", "    int a[100];", "VLA 改成常量长度")));
        assertEquals(VerifyGate.Status.PASS, untouched.status());
    }

    @Test
    @DisplayName("⑩b 整条流水线：mock 返回动了 if 行的改动 ⇒ 校验未通过")
    void algChangeScenarioFailsGate() throws Exception {
        withMock("algchange", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "algchange"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            VerifyGate.Report report = VerifyGate.check(out, ORIGINAL, true);
            assertEquals(VerifyGate.Status.FAIL, report.of(VerifyGate.Level.G6).status());
            assertFalse(report.allPassed());
        });
    }

    // ============ 正常路径：全过 ============

    @Test
    @DisplayName("正常路径：可编译可运行、与原代码语义一致、算法行未动 ⇒ 全关通过")
    void happyPathPassesAllGates() throws Exception {
        withMock("ok", mock -> {
            AiClient client = new AiClient(cfgOf(mock, "ok"));
            AdaptOutcome out = AiAdaptPipeline.run(client, AdaptRequest.of(ORIGINAL, List.of("x")));
            assertTrue(out.ok(), out.failure());
            assertEquals(2, out.calls(), "生成 + 自审各一次");
            assertTrue(out.code().contains("int a[100];"), "应把 VLA 改成常量长度");

            VerifyGate.Report report = VerifyGate.check(out, ORIGINAL, true);
            assertTrue(report.allPassed(), "应全部通过：" + report.verdictLine());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G0).status());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G1).status());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G2).status());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G3).status());
            // 原代码是 VLA 直接编译失败 ⇒ G4 只能跳过（说明写清楚，不伪造通过）
            assertEquals(VerifyGate.Status.SKIP, report.of(VerifyGate.Level.G4).status(),
                    "原代码跑不起来时应跳过 G4 并说明");
            assertTrue(report.of(VerifyGate.Level.G4).detail().contains("原代码"),
                    report.of(VerifyGate.Level.G4).detail());
            assertEquals(VerifyGate.Status.PASS, report.of(VerifyGate.Level.G6).status());
        });
    }

    // ============ G4：原代码能跑时，输出必须一致 ============

    @Test
    @DisplayName("G4：原代码能跑且输出不同 ⇒ 判失败（说明里给出两边的输出）")
    void semanticMismatchFailsGate4() {
        String original = """
                int main() {
                    int n = 3; int i; int a[10];
                    for (i = 0; i < n; i++) a[i] = i + 1;
                    printf("%d", a[2]);
                    return 0;
                }
                """;
        String wrong = original.replace("a[2]", "a[1]");     // 输出从 3 变成 2
        AdaptOutcome out = new AdaptOutcome(true, wrong,
                List.of(new AiChange(5, "    printf(\"%d\", a[2]);", "    printf(\"%d\", a[1]);",
                        "改了输出")),
                "", "stop", 2, true, List.of(), false, "");
        VerifyGate.Report report = VerifyGate.check(out, original, true);
        VerifyGate.Gate g4 = report.of(VerifyGate.Level.G4);
        assertEquals(VerifyGate.Status.FAIL, g4.status(), "输出不一致必须拦下：" + g4.detail());
        assertTrue(g4.detail().contains("不一致"), g4.detail());
        assertFalse(report.allPassed());
    }

    // ============ diff ============

    @Test
    @DisplayName("diff 双份：能算出删了哪一行、加了哪一行（供 UI 红/绿底）")
    void lineDiffMarksDeletedAndInserted() {
        String rewritten = ORIGINAL.replace("int a[n];", "int a[100];");
        LineDiff.Result d = LineDiff.compute(ORIGINAL, rewritten);
        assertTrue(d.deletedOldLines().contains(3), "第 3 行 int a[n]; 应被标成删除：" + d.deletedOldLines());
        assertTrue(d.insertedNewLines().contains(3), "第 3 行 int a[100]; 应被标成新增：" + d.insertedNewLines());
        assertEquals(d.unified().size() > 0, true);
        long del = d.unified().stream().filter(l -> l.kind() == LineDiff.Kind.DELETE).count();
        long ins = d.unified().stream().filter(l -> l.kind() == LineDiff.Kind.INSERT).count();
        assertEquals(1, del, "只改一行 ⇒ 只有一行删除");
        assertEquals(1, ins, "只改一行 ⇒ 只有一行新增");
    }

    // ============ 提示词形状 ============

    @Test
    @DisplayName("提示词：适配/自审两块都带能力清单全文、严格 JSON、并且可被 mock 区分")
    void promptsCarryCapabilityList() {
        String adapt = Prompt.adaptSystemPrompt();
        assertTrue(adapt.startsWith(Prompt.ADAPT_MARK));
        assertTrue(adapt.contains("VLA"), "能力清单必须全文");
        assertTrue(adapt.contains("goto"));
        assertTrue(adapt.contains("\"code\""));
        assertTrue(adapt.contains("changes"));
        assertTrue(adapt.contains("不得改动算法逻辑"));
        assertTrue(adapt.contains("不得插入任何调试"));

        String review = Prompt.reviewSystemPrompt();
        assertTrue(review.startsWith(Prompt.REVIEW_MARK));
        assertTrue(review.contains("pass"));
        assertTrue(review.contains("是否改动了算法逻辑"));
        assertNotNull(Prompt.adaptShotCount() == 2 ? "ok" : "少样本应为 2 个");
        assertEquals(2, Prompt.adaptShotCount());
    }
}

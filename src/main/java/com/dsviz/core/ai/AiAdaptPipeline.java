/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 两阶段适配：<b>生成 → 自审</b>（TASK-0011 §三-2）。
 *
 * <p>为什么花两次调用：模型一次就写对的概率不高，而"改坏算法"的代价远大于多花一次 token
 * （Owner：精准优先、不在意 token）。自审让模型站在审查者位置上重看一遍自己的改动。
 *
 * <p><b>最多重生成 1 轮</b>（{@link #MAX_ROUNDS}）：自审永远说"有问题"时也不能无限烧钱。
 *
 * <p>本类只做编排与解析，<b>不做任何"能不能跑"的判断</b>——那是
 * {@code core.verify.VerifyGate} 的事。这里拿到的代码一律只是"候选人"。
 */
public final class AiAdaptPipeline {

    /** 生成轮数上限（1 = 只重生成一次）。 */
    public static final int MAX_ROUNDS = 1;
    /** 单次调用等待上限（模型带 reasoning 时一次可能要几十秒）。 */
    private static final int CALL_TIMEOUT_SECONDS = 120;

    private AiAdaptPipeline() {
    }

    /**
     * 跑完整条流水线（阻塞；UI 必须在后台线程调用）。
     *
     * <p>失败一律返回 {@link AdaptOutcome#ok()} 为 false 的结果，<b>不抛异常</b>：
     * 界面需要的是"停在哪一步、为什么"，不是调用栈。
     */
    public static AdaptOutcome run(AiClient client, AdaptRequest req) {
        // ①档保护（TASK-0011 §三-4 ③）：已能直接演示的代码，AI 不该抢戏。
        // 这里必须在发请求之前拦住 —— calls=0 就是"一个字节都没发出去"的证据。
        if (req.sourceReady() && !req.forceOptimize()) {
            return AdaptOutcome.fail("这段代码已可直接演示，无需改写（未发送任何请求）", "", 0);
        }
        int tokens = Prompt.tokenBudget(req.lines());
        // —— 注：tokens 在"截断重试"里会被放大（见下面的 retriedBudget）
        int calls = 0;
        AdaptRequest current = req;
        String firstFinish = "";
        String firstRaw = "";
        AdaptResult best = null;
        boolean retriedBudget = false;

        for (int round = 0; round <= MAX_ROUNDS; round++) {
            // ---------- 第一段：生成 ----------
            final AdaptRequest thisRound = current;
            final int roundTokens = tokens;
            Step gen = call(client, () -> client.adaptCode(thisRound, roundTokens), ++calls);
            calls = gen.calls;
            if (!gen.ok) {
                return new AdaptOutcome(false, "", List.of(), gen.failure, firstFinish, calls,
                        false, List.of(), false, firstRaw);
            }
            if (round == 0) {
                firstFinish = gen.result.finishReason();
                firstRaw = gen.result.text();
            }
            // G0：截断的回答绝不能往下走（半份代码比没有更坏）
            if (!"stop".equals(gen.result.finishReason()) && !gen.result.finishReason().isBlank()) {
                if (!retriedBudget) {
                    // 带 reasoning 的模型会把预算花在思考上（实测 deepseek 一次约 3k token），
                    // 于是整份代码没写完就撞上限。放宽到上限再试一次——闸门仍然守在这里，
                    // 第二次还截断就照旧判失败。
                    retriedBudget = true;
                    tokens = Math.min(16000, tokens * 2 + 3000);
                    round--;                 // 预算重试不算"重生成一轮"
                    continue;
                }
                return new AdaptOutcome(false, "", List.of(),
                        "回答被截断（finish_reason=" + gen.result.finishReason()
                                + "）：模型没写完，不能用于改写", gen.result.finishReason(), calls,
                        false, List.of(), false, firstRaw);
            }
            // G1：严格 JSON + code 非空
            AdaptResult parsed = AdaptResult.parse(gen.result.text());
            if (!parsed.ok()) {
                return new AdaptOutcome(false, "", List.of(), parsed.problem(), firstFinish, calls,
                        false, List.of(), false, firstRaw);
            }
            best = parsed;

            // ---------- 第二段：自审 ----------
            // 自审也可能被截断、也可能没按 JSON 回答（带 reasoning 的模型尤其容易）。
            // 这两种都是"运输层"问题，重发一次即可；不做无限重试。
            final AdaptRequest reviewReq = thisRound;
            final AdaptResult candidate = parsed;
            AdaptResult.Review r = null;
            int reviewTokens = roundTokens;
            for (int attempt = 0; attempt < 2; attempt++) {
                final int rt = reviewTokens;
                Step rev = call(client,
                        () -> client.reviewCode(reviewReq, candidate.code(), candidate.changes(), rt),
                        ++calls);
                calls = rev.calls;
                if (!rev.ok) {
                    if (attempt == 0) {
                        reviewTokens = Math.min(16000, reviewTokens * 2 + 2000);
                        continue;               // 网络/HTTP 问题：重发一次
                    }
                    return new AdaptOutcome(false, "", List.of(),
                            "自审请求失败：" + rev.failure, firstFinish, calls, false,
                            List.of(), false, firstRaw);
                }
                if (!"stop".equals(rev.result.finishReason())
                        && !rev.result.finishReason().isBlank()) {
                    if (attempt == 0) {
                        reviewTokens = Math.min(16000, reviewTokens * 2 + 2000);
                        continue;               // 被截断：放大预算再来
                    }
                    return new AdaptOutcome(false, "", List.of(),
                            "自审回答被截断（finish_reason=" + rev.result.finishReason() + "）",
                            firstFinish, calls, false, List.of(), false, firstRaw);
                }
                r = AdaptResult.parseReview(rev.result.text());
                if (r.ok()) {
                    break;
                }
                if (attempt == 0) {
                    continue;                   // 不是 JSON：重发一次
                }
            }
            if (r == null || !r.ok()) {
                // 自审自己没按契约回答：不放行（默认怀疑），但说清是自审的问题
                return new AdaptOutcome(false, candidate.code(), candidate.changes(),
                        "自审没有按 JSON 回答：" + (r == null ? "无回答" : r.problem()),
                        firstFinish, calls, false, List.of(), true, firstRaw);
            }
            if (r.pass()) {
                return new AdaptOutcome(true, candidate.code(), candidate.changes(), "",
                        firstFinish, calls, true, List.of(), false, firstRaw);
            }
            // 自审不通过：把问题带回去重生成一次
            if (round == MAX_ROUNDS) {
                return new AdaptOutcome(false, candidate.code(), candidate.changes(),
                        "自审两次都没通过（改动不可接受）", firstFinish, calls, false,
                        r.problems(), false, firstRaw);
            }
            current = current.withProblems(r.problems());
        }
        return new AdaptOutcome(false, "", List.of(), "流水线异常终止", firstFinish, calls, false,
                List.of(), false, firstRaw);
    }

    /** 一次调用的结果包装。 */
    private static final class Step {
        final boolean ok;
        final AiResult result;
        final String failure;
        final int calls;

        Step(boolean ok, AiResult result, String failure, int calls) {
            this.ok = ok;
            this.result = result;
            this.failure = failure;
            this.calls = calls;
        }
    }

    private interface Call {
        java.util.concurrent.CompletableFuture<AiResult> get();
    }

    private static Step call(AiClient client, Call c, int calls) {
        try {
            AiResult r = c.get().get(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (r == null) {
                return new Step(false, null, "没有返回", calls);
            }
            if (!r.ok()) {
                return new Step(false, r, r.message(), calls);
            }
            return new Step(true, r, "", calls);
        } catch (TimeoutException e) {
            client.cancel();
            return new Step(false, null, "等待超过 " + CALL_TIMEOUT_SECONDS + " 秒", calls);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            client.cancel();
            return new Step(false, null, "已取消", calls);
        } catch (ExecutionException e) {
            Throwable c2 = e.getCause();
            return new Step(false, null, "调用失败：" + (c2 == null ? e.getMessage() : c2.getMessage()),
                    calls);
        }
    }

    /** 方便测试：把问题列表拼成可读文本。 */
    public static List<String> joined(AdaptResult.Review r) {
        return new ArrayList<>(r.problems());
    }
}

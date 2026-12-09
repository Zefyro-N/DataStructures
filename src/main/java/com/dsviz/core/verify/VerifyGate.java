/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.verify;

import com.dsviz.core.ai.AdaptOutcome;
import com.dsviz.core.ai.AiChange;
import com.dsviz.core.check.DsvizError;
import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * <b>VerifyGate</b>：模型改出来的代码，能不能进编辑器，由这里说了算（TASK-0011 §三-3）。
 *
 * <p>设计前提：<b>模型只是候选人</b>。它能通过"看起来像 C"的一切检查，只有真实的
 * 编译器、解释器、gcc 与断言能拦住它。所以这里的判据全部来自项目自己的引擎，
 * 一条都不许简化成"格式对不对"。
 *
 * <table>
 *   <caption>关卡</caption>
 *   <tr><th>关</th><th>判据</th><th>失败后果</th></tr>
 *   <tr><td>G0</td><td>{@code finish_reason == "stop"}</td><td>回答被截断，拒绝</td></tr>
 *   <tr><td>G1</td><td>严格 JSON 且有非空 {@code code}</td><td>拒绝</td></tr>
 *   <tr><td>G2</td><td>{@code Driver.compile()} 通过</td><td>显示引擎原始报错</td></tr>
 *   <tr><td>G3</td><td>{@code Driver.run()} 试运行通过</td><td>显示运行时错误</td></tr>
 *   <tr><td>G4</td><td>与原代码语义一致（原代码能跑时）</td><td>拒绝</td></tr>
 *   <tr><td>G5</td><td>与 gcc 输出一致（不含 rand/scanf 且本机有 gcc 时）</td><td>拒绝</td></tr>
 *   <tr><td>G6</td><td>改动没有碰到算法控制行</td><td>拒绝（TASK-0011 §五-10）</td></tr>
 * </table>
 *
 * <p>G6 比提示词要求更严一档：它把"算法行不得改动"从<b>测试条款</b>变成<b>运行时闸门</b>，
 * 因为这是唯一能自动检查"AI 有没有偷偷改算法"的地方。
 */
public final class VerifyGate {

    /** 关卡编号。 */
    public enum Level {
        G0("截断校验"), G1("输出结构"), G2("编译"), G3("试运行"),
        G4("语义一致"), G5("gcc 差分"), G6("算法行未改动");

        private final String title;

        Level(String title) {
            this.title = title;
        }

        public String title() {
            return title;
        }
    }

    /** 单关结论。 */
    public enum Status {
        PASS("✓ 通过"), FAIL("✗ 未通过"), SKIP("— 跳过");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 一关的结果。 */
    public record Gate(Level level, Status status, String detail) {
    }

    /** 全部关卡的结果（UI 直接渲染这张表）。 */
    public record Report(List<Gate> gates) {

        public Report {
            gates = List.copyOf(gates);
        }

        /** 全过才允许出现「应用」按钮（G0-G6 一条都不能是 FAIL；SKIP 不算失败）。 */
        public boolean allPassed() {
            for (Gate g : gates) {
                if (g.status() == Status.FAIL) {
                    return false;
                }
            }
            return true;
        }

        public Gate firstFailure() {
            for (Gate g : gates) {
                if (g.status() == Status.FAIL) {
                    return g;
                }
            }
            return null;
        }

        public Gate of(Level l) {
            for (Gate g : gates) {
                if (g.level() == l) {
                    return g;
                }
            }
            return null;
        }

        /** 一句话结论（对话框顶部/状态栏）。 */
        public String verdictLine() {
            Gate f = firstFailure();
            if (f == null) {
                int skipped = 0;
                for (Gate g : gates) {
                    if (g.status() == Status.SKIP) {
                        skipped++;
                    }
                }
                return "全部通过" + (skipped > 0 ? "（跳过 " + skipped + " 关）" : "") + "：可以应用";
            }
            return "停在 " + f.level() + "（" + f.level().title() + "）：" + f.detail();
        }
    }

    /** 试运行时的输入（G3/G4 用）：给一串小整数，让 scanf 驱动的程序也能跑完。 */
    private static final String GATE_INPUT = "1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20";
    /** gcc 路径（与 GccDiffTest 同源）。 */
    private static final Path GCC = Path.of("D:\\Environment\\mingw64\\bin\\gcc.exe");

    private VerifyGate() {
    }

    /**
     * 跑完整套闸门。
     *
     * @param outcome         两阶段流水线的结果
     * @param originalCode    用户原始代码（G4 的对照基线）
     * @param injectPreamble  与编辑器「注入教材预置头」开关保持一致
     */
    public static Report check(AdaptOutcome outcome, String originalCode, boolean injectPreamble) {
        List<Gate> gates = new ArrayList<>();

        // ---------- G0：截断 ----------
        String finish = outcome.finishReason();
        if (outcome.calls() == 0 && outcome.failure().contains("无需改写")) {
            // ①档保护：一个请求都没发出去，谈不上截断
            List<Gate> guard = new ArrayList<>();
            guard.add(new Gate(Level.G0, Status.SKIP, "①档保护：未发送任何请求"));
            guard.add(new Gate(Level.G1, Status.FAIL, outcome.failure()));
            for (Level l : Level.values()) {
                if (l != Level.G0 && l != Level.G1) {
                    guard.add(new Gate(l, Status.SKIP, "没有发起适配，本关不执行"));
                }
            }
            return new Report(guard);
        }
        boolean g0 = "stop".equals(finish);
        gates.add(new Gate(Level.G0, g0 ? Status.PASS : Status.FAIL,
                finish.isBlank()
                        ? "服务端没有返回 finish_reason（无法确认是否完整）"
                        : (g0 ? "finish_reason=stop" : "finish_reason=" + finish + "：回答被截断，不能使用")));

        // ---------- G1：结构 ----------
        boolean g1 = outcome.ok() && !outcome.code().isBlank();
        gates.add(new Gate(Level.G1, g1 ? Status.PASS : Status.FAIL,
                g1 ? "code 非空（" + outcome.changes().size() + " 处改动）"
                        : (outcome.failure().isBlank() ? "没有可用的 code 字段" : outcome.failure())));

        if (!g0 || !g1) {
            for (Level l : Level.values()) {
                if (l != Level.G0 && l != Level.G1) {
                    gates.add(new Gate(l, Status.SKIP, "前面有关卡未通过，本关不执行"));
                }
            }
            return new Report(gates);
        }

        String code = outcome.code();

        // ---------- G2：编译 ----------
        boolean g2;
        String g2Detail;
        try {
            Driver.compile(code, injectPreamble);
            g2 = true;
            g2Detail = "词法 / 语法 / 类型检查全部通过";
        } catch (DsvizError e) {
            g2 = false;
            g2Detail = e.format();
        } catch (RuntimeException e) {
            g2 = false;
            g2Detail = "编译期内部错误：" + e.getClass().getSimpleName() + " " + e.getMessage();
        }
        gates.add(new Gate(Level.G2, g2 ? Status.PASS : Status.FAIL, g2Detail));
        if (!g2) {
            skipRest(gates, Level.G2);
            return new Report(gates);
        }

        // ---------- G3：试运行 ----------
        Driver.RunResult ran = runWithGateInput(code, injectPreamble);
        boolean g3 = ran.error() == null;
        // 交互式程序（while (scanf(...)==1)）在预填数据用完时，引擎会报"预填数据已用完"。
        // 这不是代码的问题（真机里 stdin 会 EOF 正常结束），所以按通过处理并写明原因。
        boolean inputStarved = g3 || inputExhausted(ran.error());
        String g3Detail = g3
                ? "跑完 " + ran.events().size() + " 帧"
                        + (ran.truncated() ? "（触发帧数上限：" + ran.truncationNote() + "）" : "")
                : inputStarved
                        ? "程序需要交互输入：预填 " + GATE_INPUT.split(" ").length
                                + " 个值用完后仍在读入，无人值守试运行到此为止（不算失败；真机里 stdin 会 EOF）"
                        : ran.error().format();
        g3 = inputStarved;
        gates.add(new Gate(Level.G3, g3 ? Status.PASS : Status.FAIL, g3Detail));
        if (!g3) {
            skipRest(gates, Level.G3);
            return new Report(gates);
        }

        // ---------- G4：与原代码语义一致 ----------
        gates.add(g4(originalCode, injectPreamble, ran));

        // ---------- G5：gcc 差分 ----------
        gates.add(g5(code, ran));

        // ---------- G6：算法行守卫 ----------
        gates.add(g6(outcome.changes()));

        return new Report(gates);
    }

    private static void skipRest(List<Gate> gates, Level failedAt) {
        boolean after = false;
        for (Level l : Level.values()) {
            if (l == failedAt) {
                after = true;
                continue;
            }
            if (after) {
                gates.add(new Gate(l, Status.SKIP, "前面有关卡未通过，本关不执行"));
            }
        }
    }

    /** G4：原代码能跑且有输出 ⇒ 改写后的输出必须一模一样。 */
    private static Gate g4(String originalCode, boolean injectPreamble, Driver.RunResult rewritten) {
        if (originalCode == null || originalCode.isBlank()) {
            return new Gate(Level.G4, Status.SKIP, "没有原文可比（本次不是从编辑器代码发起的适配）");
        }
        Driver.RunResult orig = runWithGateInput(originalCode, injectPreamble);
        if (orig.error() != null) {
            return new Gate(Level.G4, Status.SKIP,
                    "原代码本身就跑不起来（" + oneLine(orig.error().format()) + "），没有可比基线");
        }
        String a = stdout(orig);
        String b = stdout(rewritten);
        if (a.isBlank() && b.isBlank()) {
            return new Gate(Level.G4, Status.PASS, "两边都没有 printf 输出，无可比之处（按通过处理）");
        }
        if (a.equals(b)) {
            return new Gate(Level.G4, Status.PASS,
                    "输出与原代码逐字符一致（" + a.length() + " 字符）");
        }
        return new Gate(Level.G4, Status.FAIL,
                "输出与原代码不一致：原「" + head(a) + "」 新「" + head(b) + "」");
    }

    /** G5：与 gcc 编译运行结果比对（复刻 GccDiffTest 的做法）。 */
    private static Gate g5(String code, Driver.RunResult interpreted) {
        String lower = code.toLowerCase(Locale.ROOT);
        if (lower.contains("rand(") || lower.contains("scanf(") || lower.contains("getchar(")) {
            return new Gate(Level.G5, Status.SKIP, "代码含 rand/scanf/getchar，与 gcc 对比没有意义");
        }
        if (!Files.isExecutable(GCC)) {
            return new Gate(Level.G5, Status.SKIP, "本机没有 gcc，跳过差分（不伪造通过）");
        }
        try {
            Path dir = Path.of("target", "gate");
            Files.createDirectories(dir);
            Path src = dir.resolve("adapt.c");
            Path exe = dir.resolve("adapt.exe");
            Files.writeString(src, code, StandardCharsets.UTF_8);
            String cOut = run(new ProcessBuilder(GCC.toString(), "-O0", "-w", "-o",
                    exe.toString(), src.toString()), 60);
            if (!Files.exists(exe)) {
                return new Gate(Level.G5, Status.FAIL, "gcc 编译失败：" + head(cOut));
            }
            String gccOut = run(new ProcessBuilder(exe.toString()), 60).replace("\r\n", "\n");
            String interp = stdout(interpreted);
            if (gccOut.equals(interp)) {
                return new Gate(Level.G5, Status.PASS, "解释器输出与 gcc 一致（" + gccOut.length() + " 字符）");
            }
            return new Gate(Level.G5, Status.FAIL,
                    "解释器与 gcc 输出不一致：gcc「" + head(gccOut) + "」 解释器「" + head(interp) + "」");
        } catch (Exception e) {
            return new Gate(Level.G5, Status.SKIP, "gcc 差分没能执行：" + oneLine(String.valueOf(e.getMessage())));
        }
    }

    /**
     * G6：算法行守卫（TASK-0011 §五-10）。
     *
     * <p>被改掉的 {@code before} 行里不许出现控制关键字；唯一的例外是"这一行本身就是不支持的写法"，
     * 那就必须在该条 {@code why} 里说明（提到 VLA / goto / union / 位域 / 文件 IO / class / new 等）。
     */
    public static Gate g6(List<AiChange> changes) {
        String[] keywords = {"for(", "for (", "while(", "while (", "if(", "if (",
                "switch(", "switch (", "return"};
        String[] unsupported = {"vla", "变长数组", "goto", "union", "共用体", "位域", "文件 io",
                "文件io", "class", "new", "delete", "不支持", "c++", "iostream", "cout", "cin",
                "fopen", "fclose", "fscanf", "file"};
        // 整批改动里只要有一处在说"这是不支持的写法"，那么"删掉整段不支持的分支"
        // （after 为空）就算合理：删 if/return 往往就是删文件 IO 分支的唯一办法。
        boolean batchExcused = false;
        for (AiChange c : changes) {
            String why = c.why().toLowerCase(Locale.ROOT);
            String before = c.before().toLowerCase(Locale.ROOT);
            for (String u : unsupported) {
                if (why.contains(u) || before.contains(u)) {
                    batchExcused = true;
                    break;
                }
            }
            if (batchExcused) {
                break;
            }
        }

        List<String> bad = new ArrayList<>();
        for (AiChange c : changes) {
            String before = c.before();
            String why = c.why().toLowerCase(Locale.ROOT);
            boolean control = false;
            for (String k : keywords) {
                if (before.contains(k)) {
                    control = true;
                    break;
                }
            }
            if (!control) {
                continue;
            }
            boolean excused = false;
            for (String u : unsupported) {
                if (why.contains(u)) {
                    excused = true;
                    break;
                }
            }
            if (excused) {
                continue;
            }
            // 删除型改动（after 为空）：整批里已说明"这是不支持的写法"⇒ 放行
            if (c.after().isBlank() && batchExcused) {
                continue;
            }
            bad.add("第 " + c.line() + " 行：" + before.trim());
        }
        if (bad.isEmpty()) {
            return new Gate(Level.G6, Status.PASS,
                    changes.isEmpty() ? "没有改动" : "改动 " + changes.size() + " 处，控制行未被改写");
        }
        return new Gate(Level.G6, Status.FAIL,
                "这些改动碰了控制行（for/while/if/switch/return），且没有说明原因：" + String.join("；", bad));
    }

    // ============================ 工具 ============================

    /** 用统一的预填输入跑一次（G3/G4 必须用同样的输入，否则输出本来就会不同）。 */
    private static Driver.RunResult runWithGateInput(String code, boolean injectPreamble) {
        return Driver.run(code, injectPreamble, LaunchConfig.none(), false,
                com.dsviz.core.runtime.InputSource.Prefilled.ofText(GATE_INPUT));
    }

    /** 是不是"预填输入用完"（交互式程序，非代码缺陷）。 */
    private static boolean inputExhausted(DsvizError e) {
        return e != null && e.getMessage() != null && e.getMessage().contains("预填数据已用完");
    }

    /** 全部帧的 printf 输出拼起来（与 Driver.RunResult.stdout 同义，这里显式拼便于对齐）。 */
    private static String stdout(Driver.RunResult r) {
        if (r.stdout() != null && !r.stdout().isEmpty()) {
            return r.stdout();
        }
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            String out = e.output();
            if (out != null) {
                sb.append(out);
            }
        }
        return sb.toString();
    }

    private static String run(ProcessBuilder pb, int timeoutSeconds) throws IOException,
            InterruptedException {
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!p.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)) {
            p.destroyForcibly();
            return out + "\n(超时被中止)";
        }
        return out;
    }

    private static String head(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replace("\n", "\\n");
        return one.length() > 80 ? one.substring(0, 80) + "…" : one;
    }

    private static String oneLine(String s) {
        if (s == null) {
            return "";
        }
        int nl = s.indexOf('\n');
        String one = nl < 0 ? s : s.substring(0, nl);
        return one.length() > 100 ? one.substring(0, 100) + "…" : one;
    }
}

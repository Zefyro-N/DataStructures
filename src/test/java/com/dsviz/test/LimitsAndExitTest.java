/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0025：{@code <limits.h>} + {@code INT_MAX/INT_MIN/UINT_MAX} 与 {@code exit()} 支持。
 */
class LimitsAndExitTest {

    private static String out(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    private static String lastNote(Driver.RunResult r) {
        return r.events().isEmpty() ? "" : r.events().get(r.events().size() - 1).note();
    }

    @Test
    @DisplayName("① limits.h：INT_MAX/INT_MIN/UINT_MAX 32 位值正确，三档判 ①")
    void limitsValuesAre32Bit() {
        String code = """
                #include <limits.h>
                #include <stdio.h>
                int main() {
                    printf("%d %d %u\\n", INT_MAX, INT_MIN, UINT_MAX);
                    return 0;
                }
                """;
        InputVerdict.Verdict v = InputVerdict.judge(code, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), InputVerdict.describe(v));
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        assertEquals("2147483647 -2147483648 4294967295\n", out(r));
    }

    @Test
    @DisplayName("② limits.h 白名单：含/不含 #include <limits.h> 都可编译；INT_MAX 进表达式正常")
    void limitsHeaderWhitelistedAndMacroUsable() {
        String withHeader = """
                #include <limits.h>
                int main() { int x = INT_MAX; return x > 0 ? 10 : 20; }
                """;
        String withoutHeader = """
                int main() { int min1 = INT_MAX; if (5 < min1) { min1 = 5; } return min1 == 5 ? 30 : 40; }
                """;
        Driver.RunResult a = Driver.run(withHeader, true, LaunchConfig.none());
        InputVerdict.Verdict va = InputVerdict.judge(withHeader, true);
        assertEquals(InputVerdict.Tier.READY, va.tier(), "带 limits.h 应 ①档：" + InputVerdict.describe(va));
        assertNull(a.error(), a.error() == null ? "" : a.error().format());
        // 返回值经 printf 看更直观
        Driver.RunResult a2 = Driver.run("""
                #include <limits.h>
                #include <stdio.h>
                int main() {
                    int x = INT_MAX;
                    int min1 = INT_MAX;
                    if (5 < min1) min1 = 5;
                    printf("%d %d\\n", x, min1);
                    return 0;
                }
                """, true, LaunchConfig.none());
        assertNull(a2.error());
        assertEquals("2147483647 5\n", out(a2));
        Driver.RunResult b = Driver.run(withoutHeader, true, LaunchConfig.none());
        assertNull(b.error(), "不写 limits.h 也能用预置的 INT_MAX：" + (b.error() == null ? "" : b.error().format()));
    }

    @Test
    @DisplayName("③ exit(1) 在 main 中途：正常结束（不是错误）、之后语句不执行、note 含 exit(1)")
    void exitInMainStopsProgramNormally() {
        String code = """
                #include <stdio.h>
                #include <stdlib.h>
                int main() {
                    printf("BEFORE\\n");
                    exit(1);
                    printf("AFTER\\n");
                    return 0;
                }
                """;
        InputVerdict.Verdict v = InputVerdict.judge(code, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), "exit 不再判 ③档：" + InputVerdict.describe(v));
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), "exit 是正常结束，不能有 DsvizError：" + (r.error() == null ? "" : r.error().format()));
        String o = out(r);
        assertEquals("BEFORE\n", o, "exit 之前的输出保留、之后的语句一条都不执行");
        assertFalse(o.contains("AFTER"), "exit 之后不执行");
        Event last = r.events().get(r.events().size() - 1);
        assertEquals(Kind.SYSCALL, last.kind(), "最后一条事件应是 exit 的 SYSCALL 帧");
        assertTrue(last.note().contains("exit(1)"), "note 应含退出码，实际：" + last.note());
        assertTrue(last.note().contains("程序结束"), "note 应说明程序结束，实际：" + last.note());
    }

    @Test
    @DisplayName("④ exit(0) 正常结束；子函数里 exit(2) 终止整个程序（不回 main、后续调用不执行）")
    void exitZeroAndFromSubfunction() {
        Driver.RunResult zero = Driver.run("""
                #include <stdio.h>
                #include <stdlib.h>
                int main() { printf("Z\\n"); exit(0); printf("NO\\n"); return 0; }
                """, true, LaunchConfig.none());
        assertNull(zero.error());
        assertEquals("Z\n", out(zero));
        assertTrue(lastNote(zero).contains("exit(0)"), "实际：" + lastNote(zero));

        Driver.RunResult sub = Driver.run("""
                #include <stdio.h>
                #include <stdlib.h>
                void f(void) {
                    printf("in f\\n");
                    exit(2);
                    printf("never f\\n");
                }
                int main() {
                    printf("A\\n");
                    f();
                    printf("B\\n");
                    return 0;
                }
                """, true, LaunchConfig.none());
        assertNull(sub.error(), "子函数 exit 也是正常结束");
        assertEquals("A\nin f\n", out(sub), "exit(2) 后既不回 main 也不打 B");
        assertTrue(lastNote(sub).contains("exit(2)"), "实际：" + lastNote(sub));
    }

    @Test
    @DisplayName("⑤ exit 不再被 Sniffer/TypeChecker 拦：InputVerdict 判 ①；无 limits.h 也能用 INT_MAX")
    void exitAndLimitsNoLongerRejected() {
        InputVerdict.Verdict v = InputVerdict.judge("""
                #include <limits.h>
                #include <stdlib.h>
                int main() { int x = INT_MAX; if (x < 0) exit(1); return 0; }
                """, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), InputVerdict.describe(v));
        assertTrue(v.issues().isEmpty(), "不应再报问题：" + v.issues());
    }

    @Test
    @DisplayName("⑥ Owner 哈夫曼代码原样（limits.h + exit(1)）：①档，模式 1/4/2/3 帧数与 WPL 正确")
    void ownerHuffmanCodeRunsVerbatim() {
        String code;
        try (InputStream in = LimitsAndExitTest.class.getResourceAsStream("/huffman-user.c")) {
            assertNotNull(in, "缺少 test 资源 huffman-user.c");
            code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        assertTrue(code.contains("#include <limits.h>") && code.contains("exit(1)"),
                "Owner 原代码应含 limits.h 与 exit(1)（一字不改）");
        InputVerdict.Verdict v = InputVerdict.judge(code, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), "Owner 原样应 ① 档：" + InputVerdict.describe(v));
        assertTrue(v.issues().isEmpty(), "不应有问题：" + v.issues());

        // 模式 1：默认用例 H1 {5,7,2,4}
        Driver.RunResult m1 = Driver.run(code, true, LaunchConfig.withInput("main", List.of("1")));
        assertNull(m1.error(), m1.error() == null ? "" : m1.error().format());
        assertEquals(542, m1.events().size(), "模式 1 帧数");
        assertTrue(out(m1).contains("WPL = 35"), "模式 1 WPL 应为 35");
        long trees = m1.events().stream().filter(e -> e.logic() != null
                && e.logic().layout() == Event.Layout.TREE && !e.logic().nodes().isEmpty()).count();
        assertTrue(trees >= 1, "应出 TREE 视图");

        // 模式 4：大权值 H7
        Driver.RunResult m4 = Driver.run(code, true, LaunchConfig.withInput("main", List.of("4")));
        assertNull(m4.error(), m4.error() == null ? "" : m4.error().format());
        assertEquals(537, m4.events().size(), "模式 4 帧数");
        assertTrue(out(m4).contains("WPL = 190000"), "模式 4 WPL 应为 190000");

        // 模式 2：手工输入 n=5, 权值 3 5 2 7
        Driver.RunResult m2 = Driver.run(code, true,
                LaunchConfig.withInput("main", List.of("2", "3", "5", "2", "7")));
        assertNull(m2.error(), m2.error() == null ? "" : m2.error().format());
        assertEquals(386, m2.events().size(), "模式 2 帧数");
        assertTrue(out(m2).contains("WPL = 21"), "模式 2 WPL 应为 21");

        // 模式 3：H1~H9 全跑
        Driver.RunResult m3 = Driver.run(code, true, LaunchConfig.withInput("main", List.of("3")));
        assertNull(m3.error(), m3.error() == null ? "" : m3.error().format());
        assertTrue(m3.events().size() >= 3900, "模式 3 应 ≥3900 帧，实际 " + m3.events().size());
        assertTrue(out(m3).contains("WPL = 35") && out(m3).contains("WPL = 190000"),
                "模式 3 应包含各用例 WPL");
    }
}

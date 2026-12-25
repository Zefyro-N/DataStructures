/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0005 的引擎能力与诊断质量断言。
 *
 * <p>分四组：① 语法扩容（≥10 条）② 输入模型 ③ 确定性与随机 ④ 诊断文案。
 * 每一条都对应验收标准里的一项，失败即说明能力没做到。
 */
class TeachingSubsetTest {

    private static String out(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    private static Driver.RunResult ok(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        if (r.error() != null) {
            throw new AssertionError("期望成功但失败：" + r.error().format());
        }
        return r;
    }

    private static String run(String code) {
        return out(ok(code));
    }

    private static String withInput(String code, String... values) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.withInput("main", List.of(values)));
        if (r.error() != null) {
            throw new AssertionError("期望成功但失败：" + r.error().format());
        }
        return out(r);
    }

    // ============================ ① 语法扩容（10 条） ============================

    @Test
    @DisplayName("①-1 花括号初始化：一维 / 二维 / 短于长度 / 末尾逗号")
    void initLists() {
        assertEquals("1 2 3 0 0 |1 2 3 4 5 6 \n", run("""
                void main() {
                    int a[5] = {1, 2, 3};
                    int m[2][3] = {{1, 2, 3}, {4, 5, 6},};
                    int i, j;
                    for (i = 0; i < 5; i++) printf("%d ", a[i]);
                    printf("|");
                    for (i = 0; i < 2; i++) for (j = 0; j < 3; j++) printf("%d ", m[i][j]);
                    printf("\\n");
                }
                """));
    }

    @Test
    @DisplayName("①-2 初始化列表元素过多必须报准确原因")
    void initListTooMany() {
        Driver.RunResult r = Driver.run("void main() { int a[2] = {1,2,3}; }", true, LaunchConfig.none());
        assertNotNull(r.error());
        assertTrue(r.error().getMessage().contains("超过数组长度"),
                "应提示元素个数超过长度，实际：" + r.error().format());
    }

    @Test
    @DisplayName("①-3 带参宏：参数替换 + 括号保护（MAX(a+1,b) 不被优先级坑）")
    void functionMacros() {
        assertEquals("7 16 4 6\n", run("""
                #define MAX(a,b) ((a)>(b)?(a):(b))
                #define SQ(x) ((x)*(x))
                void main() {
                    int i = 3, j = 7;
                    printf("%d %d %d %d\\n", MAX(i, j), SQ(i + 1), MAX(SQ(2), i), MAX(i + 1, j - 1));
                }
                """));
    }

    @Test
    @DisplayName("①-4 enum：常量值、自增、显式赋值、sizeof 4")
    void enums() {
        assertEquals("1 1 2 7 4\n", run("""
                typedef enum { False, True } boolean;
                enum Color { RED = 1, GREEN, BLUE = 7 };
                void main() {
                    boolean ok = True;
                    printf("%d %d %d %d %d\\n", ok, RED, GREEN, BLUE, sizeof(boolean));
                }
                """));
    }

    @Test
    @DisplayName("①-5 复合赋值：<<= >>= &= |= ^= %=")
    void compoundAssign() {
        assertEquals("20 10 2 11 8 1\n", run("""
                void main() {
                    int x = 5;
                    x <<= 2; printf("%d ", x);
                    x >>= 1; printf("%d ", x);
                    x &= 6;  printf("%d ", x);
                    x |= 9;  printf("%d ", x);
                    x ^= 3;  printf("%d ", x);
                    int y = 7; y %= 3; printf("%d\\n", y);
                }
                """));
    }

    @Test
    @DisplayName("①-6 位运算：& | ^ ~ 与优先级")
    void bitwise() {
        assertEquals("8 14 6 -13 3\n", run("""
                void main() {
                    int a = 12, b = 10;
                    printf("%d %d %d %d %d\\n", a & b, a | b, a ^ b, ~a, 1 | 2 ^ 3 & 1);
                }
                """));
    }

    @Test
    @DisplayName("①-7 unsigned：4 字节、无符号回绕、%u/%x 正确")
    void unsignedArithmetic() {
        assertEquals("4 4294967295 ffffffff 4294967294\n", run("""
                void main() {
                    unsigned u = 0;
                    u = u - 1;
                    printf("%d %u %x %u\\n", sizeof(unsigned), u, u, u - 1);
                }
                """));
    }

    @Test
    @DisplayName("①-8 string.h：strlen / strcpy / strcat / strcmp / memset")
    void stringFunctions() {
        assertEquals("11 hello world|1 0|AAA\n", run("""
                #include <string.h>
                void main() {
                    char a[20];
                    char b[20];
                    strcpy(a, "hello");
                    strcat(a, " world");
                    printf("%d %s|", strlen(a), a);
                    printf("%d %d|", strcmp("abc", "abd") < 0, strcmp("z", "z"));
                    memset(b, 65, 3); b[3] = 0;
                    printf("%s\\n", b);
                }
                """));
    }

    @Test
    @DisplayName("①-9 UTF-8 BOM：带 BOM 的源码可以正常解析")
    void bomIsIgnored() {
        assertEquals("ok\n", run("\uFEFFvoid main() { printf(\"ok\\n\"); }\n"));
    }

    @Test
    @DisplayName("①-10 NULL：可赋给指针、可比较、可作返回值")
    void nullConstant() {
        assertEquals("1 1 null\n", run("""
                int *find(int k) { if (k > 0) return NULL; return NULL; }
                void main() {
                    int *p = find(1);
                    printf("%d %d ", p == NULL, NULL == 0);
                    if (p == NULL) printf("null\\n");
                }
                """));
    }

    @Test
    @DisplayName("①-11 位域 / goto / VLA 的报错必须准确（不含“缺少分号”）")
    void unsupportedDiagnostics() {
        String[][] cases = {
                {"struct S { int a : 3; }; void main() { }", "位域"},
                {"void main() { int i = 0; loop: i++; if (i < 3) goto loop; }", "goto"},
                {"void main() { int n = 5; int a[n]; }", "变长数组"},
        };
        for (String[] c : cases) {
            Driver.RunResult r = Driver.run(c[0], true, LaunchConfig.none());
            assertNotNull(r.error(), c[0] + " 应该报错");
            String msg = r.error().format();
            assertTrue(msg.contains(c[1]), "应点名 " + c[1] + "，实际：" + msg);
            assertFalse(msg.contains("缺少分号"), "不能再用“缺少分号”兜底，实际：" + msg);
        }
    }

    // ============================ ② 输入模型 ============================

    @Test
    @DisplayName("②-1 scanf 按序消费预填数据，且每读一次发一帧")
    void scanfConsumesPrefilled() {
        Driver.RunResult r = Driver.run("""
                #include <stdio.h>
                void main() {
                    int a, b;
                    char s[8];
                    scanf("%d %d", &a, &b);
                    scanf("%s", s);
                    printf("%d %d %s\\n", a, b, s);
                }
                """, true, LaunchConfig.withInput("main", List.of("3", "4", "hi")));
        assertNull(r.error());
        assertTrue(out(r).contains("3 4 hi"), "读入的值不对：" + out(r));
        long reads = r.events().stream()
                .filter(e -> e.note() != null && e.note().startsWith("读入")).count();
        assertEquals(3, reads, "3 次读入应各发一帧（Kind.SYSCALL）");
    }

    @Test
    @DisplayName("②-2 预填数据用完：报清楚缺第几项、格式是什么")
    void scanfExhausted() {
        Driver.RunResult r = Driver.run("""
                void main() { int a, b; scanf("%d %d", &a, &b); }
                """, true, LaunchConfig.withInput("main", List.of("1")));
        assertNotNull(r.error());
        String msg = r.error().format();
        assertTrue(msg.contains("预填数据已用完"), "应提示预填数据用完，实际：" + msg);
        assertTrue(msg.contains("%d"), "应说明需要什么格式，实际：" + msg);
    }

    @Test
    @DisplayName("②-3 %d 收到非整数：报清楚实际值")
    void scanfTypeMismatch() {
        Driver.RunResult r = Driver.run("""
                void main() { int a; scanf("%d", &a); }
                """, true, LaunchConfig.withInput("main", List.of("abc")));
        assertNotNull(r.error());
        String msg = r.error().format();
        assertTrue(msg.contains("abc") && msg.contains("不是整数"), "应说明实际值与原因，实际：" + msg);
    }

    @Test
    @DisplayName("②-4 交互模式可中止：等待中的 read 能被 abort 唤醒")
    void interactiveCanBeAborted() throws Exception {
        com.dsviz.core.runtime.InputSource.Interactive src =
                new com.dsviz.core.runtime.InputSource.Interactive();
        Thread t = new Thread(() -> src.next("%d", 7));
        t.setDaemon(true);
        t.start();
        Thread.sleep(150);
        src.abort();                      // 模拟点「中止」
        t.join(2000);
        assertFalse(t.isAlive(), "中止后等待线程必须退出，不能挂住引擎线程");

        // 交互模式正常喂值也能走通
        com.dsviz.core.runtime.InputSource.Interactive src2 =
                new com.dsviz.core.runtime.InputSource.Interactive();
        src2.feed("42");
        assertEquals("42", src2.next("%d", 7));
    }

    // ============================ ③ 确定性与随机 ============================

    @Test
    @DisplayName("③-1 同一代码同一输入跑两遍：事件序列逐帧相同（seq/line/kind/note/output）")
    void deterministicRuns() {
        String code = """
                #include <stdlib.h>
                #include <time.h>
                void main() {
                    srand((unsigned) time(NULL));
                    int i;
                    for (i = 0; i < 5; i++) printf("%d ", rand() % 100);
                    printf("\\n");
                }
                """;
        Driver.RunResult a = Driver.run(code, true, LaunchConfig.none());
        Driver.RunResult b = Driver.run(code, true, LaunchConfig.none());
        assertNull(a.error());
        assertEquals(a.events().size(), b.events().size(), "两次运行的帧数必须相同");
        for (int i = 0; i < a.events().size(); i++) {
            Event x = a.events().get(i);
            Event y = b.events().get(i);
            assertEquals(x.seq(), y.seq(), "第 " + i + " 帧 seq 不同");
            assertEquals(x.line(), y.line(), "第 " + i + " 帧行号不同");
            assertEquals(x.kind(), y.kind(), "第 " + i + " 帧类型不同");
            assertEquals(x.note(), y.note(), "第 " + i + " 帧说明不同");
            assertEquals(x.output(), y.output(), "第 " + i + " 帧输出不同");
        }
        assertEquals(out(a), out(b), "两次运行的输出必须完全一致");
    }

    @Test
    @DisplayName("③-2 srand(2) 之后序列改变（种子确实生效）")
    void seedChangesSequence() {
        String tpl = """
                #include <stdlib.h>
                void main() {
                    srand(SEED);
                    int i;
                    for (i = 0; i < 6; i++) printf("%d ", rand() %% 1000);
                }
                """;
        String s1 = run(tpl.replace("SEED", "1").replace("%%", "%"));
        String s2 = run(tpl.replace("SEED", "2").replace("%%", "%"));
        assertFalse(s1.equals(s2), "换了种子序列就该变：" + s1 + " / " + s2);
        assertEquals(s1, run(tpl.replace("SEED", "1").replace("%%", "%")), "同一种子必须得到同一序列");
    }

    @Test
    @DisplayName("③-3 time(NULL) 是运行内恒定值，不读真实时钟")
    void timeIsConstant() {
        String out = run("""
                #include <time.h>
                void main() {
                    printf("%d\\n", time(NULL) == time(NULL));
                }
                """);
        assertTrue(out.trim().equals("1"), "time(NULL) 两次调用必须相同，实际：" + out);
    }

    // ============================ ④ 三档判定 ============================

    @Test
    @DisplayName("④-1 空代码判②档并给提示")
    void emptyCode() {
        InputVerdict.Verdict v = InputVerdict.judge("   ");
        assertEquals(InputVerdict.Tier.NEEDS_ADAPT, v.tier());
        assertTrue(v.summary().contains("空"), "应说明代码为空，实际：" + v.summary());
    }

    @Test
    @DisplayName("④-2 能跑的示例代码判①档")
    void readyCode() {
        InputVerdict.Verdict v = InputVerdict.judge("""
                #include <stdio.h>
                int main() { printf("hi\\n"); return 0; }
                """, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), InputVerdict.describe(v));
    }

    @Test
    @DisplayName("④-3 需要小改的代码判②档，且带行号")
    void needsAdapt() {
        InputVerdict.Verdict v = InputVerdict.judge("""
                void main() {
                    int a[3] = {1, 2, 3, 4};
                }
                """, true);
        assertEquals(InputVerdict.Tier.NEEDS_ADAPT, v.tier(), InputVerdict.describe(v));
        assertFalse(v.issues().isEmpty(), "②档必须给出问题清单");
        assertTrue(v.issues().get(0).line() >= 1, "问题必须带行号");
    }

    @Test
    @DisplayName("④-4 文件 IO 判③档并点名")
    void fileIoOutOfScope() {
        InputVerdict.Verdict v = InputVerdict.judge("""
                #include <stdio.h>
                void main() { FILE *fp = fopen("a.txt", "r"); }
                """, true);
        assertEquals(InputVerdict.Tier.OUT_OF_SCOPE, v.tier(), InputVerdict.describe(v));
        assertTrue(InputVerdict.describe(v).contains("文件 IO"), InputVerdict.describe(v));
    }
}

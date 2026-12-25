/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.runtime.InputSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0023：scanf 格式空白语义 + sprintf + 交互输入端到端（onWaiting 每次等待都通知）。
 */
class ScanfWsSprintfTest {

    private static String out(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    private static Driver.RunResult runP(String code, List<String> input) {
        return Driver.run(code, true, LaunchConfig.withInput("main", input));
    }

    private static void waitUntil(BooleanSupplier cond, String what) {
        long deadline = System.currentTimeMillis() + 8000;
        while (!cond.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("超时等待：" + what);
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("被中断");
            }
        }
    }

    /** 跑一段交互输入代码：每出现一次「等待」就喂下一个值；返回结果 + onWaiting 次数。 */
    private static Driver.RunResult runInteractive(String code, AtomicInteger waits, String... feeds) {
        InputSource.Interactive src = new InputSource.Interactive();
        AtomicInteger idx = new AtomicInteger();
        src.setOnWaiting(() -> {
            int n = waits.incrementAndGet();
            int k = idx.getAndIncrement();
            if (k < feeds.length) {
                src.feed(feeds[k]);
            }
            if (n > 50) {
                src.abort();
            }
        });
        AtomicReference<Driver.RunResult> ref = new AtomicReference<>();
        Thread t = new Thread(() -> ref.set(Driver.run(code, true, LaunchConfig.none(), false, src)),
                "interactive-test");
        t.setDaemon(true);
        t.start();
        try {
            t.join(8000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assertFalse(t.isAlive(), "交互运行没有结束（引擎线程悬挂）");
        return ref.get();
    }

    // ============================ ① scanf 格式空白 ============================

    private static final String INT_THEN_WS_CHAR = """
            #include <stdio.h>
            void main() {
                int m;
                char k;
                scanf("%d", &m);
                scanf(" %c", &k);
                printf("m=%d k=[%c] code=%d\\n", m, k, k);
            }
            """;

    @Test
    @DisplayName("①-1 预填：%d + \" %c\"，[\"1\",\"A\"] → k='A'(65)")
    void prefilledWhitespaceBeforeChar() {
        Driver.RunResult r = runP(INT_THEN_WS_CHAR, List.of("1", "A"));
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(out(r).contains("m=1 k=[A] code=65"), "实际输出：" + out(r));
    }

    @Test
    @DisplayName("①-2 交互：喂 \"1\"、\"A\" → k='A'，onWaiting 恰好 2 次（%d 一次、\" %c\" 一次）")
    void interactiveWhitespaceBeforeChar() {
        AtomicInteger waits = new AtomicInteger();
        Driver.RunResult r = runInteractive(INT_THEN_WS_CHAR, waits, "1", "A");
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(out(r).contains("m=1 k=[A] code=65"), "实际输出：" + out(r));
        assertEquals(2, waits.get(), "两次输入请求必须通知 UI 两次（旧 bug 只通知 1 次）");
    }

    @Test
    @DisplayName("①-3 不变式：无前导空格的 \"%c\" 仍读到分隔符（预填 ' '(32) / 交互 '\\n'(10)）")
    void noSpaceCharStillReadsDelimiter() {
        String code = """
                #include <stdio.h>
                void main() {
                    int m;
                    char k;
                    scanf("%d", &m);
                    scanf("%c", &k);
                    printf("m=%d code=%d\\n", m, k);
                }
                """;
        Driver.RunResult p = runP(code, List.of("1", "A"));
        assertNull(p.error());
        assertTrue(out(p).contains("m=1 code=32"), "预填应读到空格(32)，实际：" + out(p));

        AtomicInteger waits = new AtomicInteger();
        Driver.RunResult i = runInteractive(code, waits, "1");
        assertNull(i.error(), "交互不该报错：" + (i.error() == null ? "" : i.error().format()));
        assertTrue(out(i).contains("m=1 code=10"), "交互应读到换行(10)，实际：" + out(i));
        assertEquals(1, waits.get(), "\"%c\" 直接吃掉缓冲里的换行，不该再等一次输入");
    }

    @Test
    @DisplayName("①-4 含空白格式 \"%d %d\" / \" %d\" / \"%d\\n%c\" 正常")
    void whitespaceFormatsWork() {
        Driver.RunResult r = runP("""
                #include <stdio.h>
                void main() {
                    int a, b, c;
                    char ch;
                    scanf(" %d %d", &a, &b);
                    scanf("%d\\n%c", &c, &ch);
                    printf("%d,%d,%d,%c\\n", a, b, c, ch);
                }
                """, List.of("3", "4", "5", "Z"));
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(out(r).contains("3,4,5,Z"), "实际输出：" + out(r));
    }

    @Test
    @DisplayName("①-5 交互多输入：两连 scanf(\"%d\")，onWaiting 被调 2 次，喂 11/22 → 11 22")
    void interactiveTwoIntsWaitTwice() {
        AtomicInteger waits = new AtomicInteger();
        Driver.RunResult r = runInteractive("""
                #include <stdio.h>
                void main() {
                    int x, y;
                    scanf("%d", &x);
                    scanf("%d", &y);
                    printf("x=%d y=%d\\n", x, y);
                }
                """, waits, "11", "22");
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(out(r).contains("x=11 y=22"), "实际输出：" + out(r));
        assertEquals(2, waits.get(), "两连 scanf 必须通知 UI 2 次（旧 bug 只 1 次）");
    }

    @Test
    @DisplayName("①-6 交互：\" %c\" 前一行只输入空白 → 继续等下一行，最终读到 'A'")
    void interactiveWhitespaceOnlyLineKeepsWaiting() {
        InputSource.Interactive src = new InputSource.Interactive();
        AtomicInteger waits = new AtomicInteger();
        src.setOnWaiting(() -> {
            int n = waits.incrementAndGet();
            if (n == 1) {
                src.feed("   ");
            } else if (n == 2) {
                src.feed("A");
            } else if (n > 10) {
                src.abort();
            }
        });
        AtomicReference<Driver.RunResult> ref = new AtomicReference<>();
        Thread t = new Thread(() -> ref.set(Driver.run("""
                #include <stdio.h>
                void main() {
                    char k;
                    scanf(" %c", &k);
                    printf("k=[%c]\\n", k);
                }
                """, true, LaunchConfig.none(), false, src)));
        t.setDaemon(true);
        t.start();
        try {
            t.join(8000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assertFalse(t.isAlive(), "线程不应悬挂");
        assertNotNull(ref.get());
        assertNull(ref.get().error());
        assertTrue(out(ref.get()).contains("k=[A]"), "实际：" + out(ref.get()));
        assertEquals(2, waits.get(), "只输入空白的那一次应继续等下一行");
    }

    // ============================ ② sprintf ============================

    @Test
    @DisplayName("②-1 sprintf 基本：写入 buf、返回长度 13、无 stdout 泄漏、后续 printf 读到 buf")
    void sprintfBasic() {
        Driver.RunResult r = runP("""
                #include <stdio.h>
                void main() {
                    char buf[64];
                    int n;
                    n = sprintf(buf, "x=%d c=%c s=%s", 42, 'Z', "hi");
                    printf("[%s] n=%d\\n", buf, n);
                }
                """, List.of());
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        // "x=42 c=Z s=hi" 长度为 13（提示词 §三-7 写 15 是笔误，逐字数=13）
        assertEquals(13, "x=42 c=Z s=hi".length());
        assertEquals("[x=42 c=Z s=hi] n=13\n", out(r),
                "sprintf 不得产生 stdout，只有 printf 那一行；实际：" + out(r));
    }

    @Test
    @DisplayName("②-2 sprintf 到 malloc 指针正常；到数组指针同样正常")
    void sprintfToMallocPointer() {
        Driver.RunResult r = runP("""
                #include <stdio.h>
                #include <stdlib.h>
                void main() {
                    char *p;
                    char arr[32];
                    char *q;
                    p = (char *)malloc(32);
                    sprintf(p, "heap:%d", 7);
                    q = arr;
                    sprintf(q, "arr:%s", "ok");
                    printf("%s / %s\\n", p, arr);
                }
                """, List.of());
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(out(r).contains("heap:7 / arr:ok"), "实际输出：" + out(r));
    }

    @Test
    @DisplayName("②-3 sprintf 越界：数组 / malloc 都报「缓冲区太小（需要 X 字节，只有 Y）」")
    void sprintfOverflowReportsClearError() {
        Driver.RunResult a = runP("""
                #include <stdio.h>
                void main() {
                    char buf[8];
                    sprintf(buf, "%s", "hello world");
                    printf("%s\\n", buf);
                }
                """, List.of());
        assertNotNull(a.error(), "越界必须报错而不是静默截断");
        String msg = a.error().format();
        assertTrue(msg.contains("sprintf 目标缓冲区太小"), "实际：" + msg);
        assertTrue(msg.contains("需要 12 字节") && msg.contains("只有 8"), "应说明需要/实际容量：" + msg);
        assertFalse(out(a).contains("hello world"), "不得把越界内容写出来");

        Driver.RunResult b = runP("""
                #include <stdio.h>
                #include <stdlib.h>
                void main() {
                    char *p = (char *)malloc(8);
                    sprintf(p, "%s", "0123456789");
                }
                """, List.of());
        assertNotNull(b.error(), "malloc 块越界也要报错");
        assertTrue(b.error().format().contains("缓冲区太小"), "实际：" + b.error().format());
    }

    @Test
    @DisplayName("②-4 sprintf 目标不是 char 数组/char * 时给出清楚错误")
    void sprintfBadTarget() {
        Driver.RunResult r = runP("""
                #include <stdio.h>
                void main() {
                    int x;
                    sprintf(x, "%d", 1);
                }
                """, List.of());
        assertNotNull(r.error());
        assertTrue(r.error().format().contains("char 数组或 char *"), "实际：" + r.error().format());
    }

    // ============================ ③ Owner 代码端到端 ============================

    @Test
    @DisplayName("③-1 Owner 中序线索二叉树：①档、0 error、TREE 有效帧、喂 1/A 输出前驱 E 后继 F")
    void ownerCodeEndToEnd() throws Exception {
        String code;
        try (InputStream in = getClass().getResourceAsStream("/thr-user.c")) {
            assertNotNull(in, "缺少 test 资源 thr-user.c");
            code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        InputVerdict.Verdict v = InputVerdict.judge(code, true);
        assertEquals(InputVerdict.Tier.READY, v.tier(), "应判 ① 档，问题：" + v.issues());

        AtomicInteger waits = new AtomicInteger();
        Driver.RunResult r = runInteractive(code, waits, "1", "A");
        assertNull(r.error(), "运行不该报错：" + (r.error() == null ? "" : r.error().format()));

        long treeFrames = r.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() == Event.Layout.TREE
                        && !e.logic().nodes().isEmpty())
                .count();
        assertTrue(treeFrames >= 1, "应有 TREE 有效帧，实际 " + treeFrames);

        String o = out(r);
        assertTrue(o.contains("节点 A(id=1) 的前驱/后继"), "缺少前驱/后继查询输出");
        assertTrue(o.contains("直接前驱(左子树最右): E(id=4)"), "缺少前驱 E");
        assertTrue(o.contains("直接后继(右子树最左): F(id=6)"), "缺少后继 F");
        assertEquals(2, waits.get(), "两次 scanf（%d / \" %c\"）各等一次");
    }

    // ============================ ④ 交互源中止 ============================

    @Test
    @DisplayName("④-1 run 层面：旧 Interactive 被 abort 后等待线程干净退出（不悬挂）")
    void abortedInteractiveUnblocksEngineThread() throws Exception {
        InputSource.Interactive src = new InputSource.Interactive();
        AtomicReference<Throwable> err = new AtomicReference<>();
        Thread t = new Thread(() -> {
            try {
                src.next("%d", 7);
            } catch (Throwable ex) {
                err.set(ex);
            }
        });
        t.setDaemon(true);
        t.start();
        Thread.sleep(200);
        assertTrue(t.isAlive(), "没喂值时应阻塞等待");
        src.abort();
        t.join(3000);
        assertFalse(t.isAlive(), "abort 后必须退出");
        assertNotNull(err.get(), "应抛 DsvizError(已中止)");
        assertTrue(err.get().getMessage().contains("已中止") || String.valueOf(err.get()).contains("已中止"),
                "实际：" + err.get());
    }

    @Test
    @DisplayName("④-3 等输入期间墙钟暂停：等待远超 3s 也不报「执行超时」")
    void waitingForInputDoesNotCountAsExecutionTimeout() throws Exception {
        com.dsviz.core.check.Budget b =
                new com.dsviz.core.check.Budget(1000, 100, 1 << 20, 200_000_000L);
        b.pauseWall();                    // 模拟用户在输入条上慢慢打字
        Thread.sleep(260);
        b.resumeWall();
        b.tick(1, 1);                     // 暂停的时间不算 → 不该超时
        // 没暂停、真的跑了 260ms 才超限（上限 200ms）
        Thread.sleep(260);
        com.dsviz.core.check.DsvizError err = null;
        try {
            b.tick(1, 1);
        } catch (com.dsviz.core.check.DsvizError e) {
            err = e;
        }
        assertNotNull(err, "不暂停时超时仍应生效");
        assertTrue(err.format().contains("执行超时"), "实际：" + err.format());
    }

    @Test
    @DisplayName("④-2 Interactive 每次等待都回调 onWaiting（可重复，不再是一次性）")
    void onWaitingFiresOnEveryWait() {
        InputSource.Interactive src = new InputSource.Interactive();
        AtomicInteger waits = new AtomicInteger();
        src.setOnWaiting(waits::incrementAndGet);
        AtomicInteger done = new AtomicInteger();
        Thread t = new Thread(() -> {
            src.next("%d", 1);
            src.next("%d", 2);
            src.next("%d", 3);
            done.set(1);
        });
        t.setDaemon(true);
        t.start();
        waitUntil(() -> waits.get() >= 1, "第 1 次等待");
        src.feed("1");
        waitUntil(() -> waits.get() >= 2, "第 2 次等待");
        src.feed("2");
        waitUntil(() -> waits.get() >= 3, "第 3 次等待");
        src.feed("3");
        waitUntil(() -> done.get() == 1, "全部读完");
        assertEquals(3, waits.get(), "3 次等待 = 3 次通知");
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.TraceRecorder;
import com.dsviz.core.runtime.InputSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0026：非 ASCII 字符串字面量 = UTF-8 字节（C 语义）+ 合法长程序不再被录制上限截断。
 */
class Utf8StringsAndBudgetTest {

    private static String out(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    private static Driver.RunResult ok(String code) {
        Driver.RunResult r = T.run(code);
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        return r;
    }

    private static Driver.RunResult withIn(String code, String... values) {
        return Driver.run(code, true, LaunchConfig.withInput("main", List.of(values)));
    }

    @Test
    @DisplayName("① printf(\"%s\", \"中文字符\") 原样输出中文（UTF-8 字节 + 解码）")
    void printfLiteralUtf8() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                int main() { printf("[%s]\\n", "中文字符"); return 0; }
                """);
        assertEquals("[中文字符]\n", r.stdout());
    }

    @Test
    @DisplayName("② char s[] = \"中文\"：sizeof=7、strlen=6、s[0]=0xE4(228)、s[6]=0；定长 char s[20] 也可用")
    void charArrayInitSizeAndBytes() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                #include <string.h>
                int main() {
                    char s[] = "中文";
                    char t[20] = "中文字符";
                    char a[20] = "hello";
                    printf("size=%d len=%d b0=%d b6=%d\\n", (int)sizeof(s), (int)strlen(s), s[0] & 0xFF, s[6]);
                    printf("[%s][%s]\\n", t, a);
                    printf("asciiSize=%d\\n", (int)sizeof("hello"));
                    return 0;
                }
                """);
        assertEquals("size=7 len=6 b0=228 b6=0\n[中文字符][hello]\nasciiSize=6\n", r.stdout());
    }

    @Test
    @DisplayName("③ strcpy/strcat/strcmp 中文按字节（strcmp 无符号字节比较，与 gcc 一致）")
    void stringFunctionsAreByteBased() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                #include <string.h>
                int main() {
                    char a[64];
                    char b[64];
                    strcpy(a, "中文");
                    strcat(a, "abc");
                    strcpy(b, "中文");
                    strcat(b, "abd");
                    printf("%s len=%d\\n", a, (int)strlen(a));
                    printf("lt=%d eq=%d gt=%d\\n",
                           strcmp(a, b) < 0, strcmp("中文", "中文"), strcmp("中文", "中") > 0);
                    return 0;
                }
                """);
        assertEquals("中文abc len=9\nlt=1 eq=0 gt=1\n", r.stdout());
    }

    @Test
    @DisplayName("④ sprintf(buf, \"x=%s\", \"中文\") → x=中文，返回长度按字节 = 8")
    void sprintfBytesAndReturn() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                int main() {
                    char buf[64];
                    int n = sprintf(buf, "x=%s", "中文");
                    printf("[%s] n=%d\\n", buf, n);
                    return 0;
                }
                """);
        assertEquals("[x=中文] n=8\n", r.stdout());
    }

    @Test
    @DisplayName("④b sprintf 越界按字节算：char buf[6] 放 \"中文\"+NUL 需 7 字节 → 报错")
    void sprintfUtf8OverflowCountsBytes() {
        Driver.RunResult r = T.raw("""
                #include <stdio.h>
                int main() {
                    char buf[6];
                    sprintf(buf, "%s", "中文");
                    return 0;
                }
                """);
        assertNotNull(r.error(), "UTF-8 6 字节 + NUL 放不进 buf[6]，必须报错");
        String msg = r.error().format();
        assertTrue(msg.contains("sprintf 目标缓冲区太小"), msg);
        assertTrue(msg.contains("需要 7 字节") && msg.contains("只有 6"), msg);
    }

    @Test
    @DisplayName("⑤ scanf(\"%s\") 预填 \"中文\"：写入 UTF-8 字节、strlen=6、%s 原样回显")
    void scanfStringPrefilledUtf8() {
        Driver.RunResult r = withIn("""
                #include <stdio.h>
                #include <string.h>
                int main() {
                    char s[32];
                    scanf("%s", s);
                    printf("[%s] len=%d b0=%d\\n", s, (int)strlen(s), s[0] & 0xFF);
                    return 0;
                }
                """, "中文");
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        assertEquals("[中文] len=6 b0=228\n", r.stdout());
    }

    @Test
    @DisplayName("⑤b scanf(\"%s\") 交互喂 \"中文\"：同样写入 UTF-8 字节并原样回显")
    void scanfStringInteractiveUtf8() {
        InputSource.Interactive src = new InputSource.Interactive();
        src.setOnWaiting(() -> src.feed("中文"));
        AtomicReference<Driver.RunResult> ref = new AtomicReference<>();
        Thread t = new Thread(() -> ref.set(Driver.run("""
                #include <stdio.h>
                #include <string.h>
                int main() {
                    char s[32];
                    scanf("%s", s);
                    printf("[%s] len=%d\\n", s, (int)strlen(s));
                    return 0;
                }
                """, true, LaunchConfig.none(), false, src)));
        t.setDaemon(true);
        t.start();
        try {
            t.join(8000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assertFalse(t.isAlive(), "交互输入不应悬挂");
        assertNotNull(ref.get());
        assertNull(ref.get().error());
        assertEquals("[中文] len=6\n", out(ref.get()));
    }

    @Test
    @DisplayName("⑥ scanf(\"%c\") 对中文输入读首字节 0xE4（228）：单字节语义，多字节字符分多次读")
    void scanfCharReadsFirstByte() {
        Driver.RunResult r = withIn("""
                #include <stdio.h>
                int main() {
                    char c;
                    scanf("%c", &c);
                    printf("code=%d\\n", c & 0xFF);
                    return 0;
                }
                """, "中文");
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        assertEquals("code=228\n", r.stdout());
    }

    @Test
    @DisplayName("⑦ 全局初始化 / 传参 / 返回值 / const char* / 指针下标：全部同一套 UTF-8 字节")
    void globalsParamsReturnsPointersUtf8() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                #include <string.h>
                char g[] = "默认值";
                const char *gp = "指针默认";
                const char *pick(int k) { return k ? "甲" : "乙"; }
                void show(const char *s) { printf("[%s]", s); }
                int main() {
                    const char *p = "默认";
                    printf("[%s][%s]", g, gp);
                    show(pick(1));
                    show(pick(0));
                    printf(" p0=%d g0=%d\\n", p[0] & 0xFF, g[0] & 0xFF);
                    return 0;
                }
                """);
        // "默" = E9 BB 98, "指" = E6 8C 87, "甲" = E7 94 B2, "乙" = E4 B9 99
        assertEquals("[默认值][指针默认][甲][乙] p0=233 g0=233\n", r.stdout());
    }

    @Test
    @DisplayName("⑦b printf %s 的宽度/精度按字节算（%8s → 前补 2 空格；%.3s → 取第一个汉字 3 字节）")
    void printfWidthPrecisionBytes() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                int main() {
                    printf("[%8s][%.3s]\\n", "中文", "中文字符");
                    return 0;
                }
                """);
        assertEquals("[  中文][中]\n", r.stdout());
    }

    @Test
    @DisplayName("⑧ MemView 字节单元格：UTF-8 字节（0xE4）显示 xE4 / 228，不出现乱码/负数字符")
    void memViewShowsNonAsciiBytesReadably() {
        Driver.RunResult r = ok("""
                #include <stdio.h>
                int main() { printf("%s\\n", "中文"); return 0; }
                """);
        boolean found = false;
        for (Event e : r.events()) {
            for (Event.BlockView b : e.blocks()) {
                for (Event.CellView c : b.cells()) {
                    if ("xE4".equals(c.flag()) || "xE5".equals(c.flag())) {
                        if ("228".equals(c.v()) || "229".equals(c.v())) {
                            found = true;
                        }
                    }
                    assertFalse(c.flag() != null && c.flag().contains("\uFFFD"), "单元格角标不能是乱码");
                    assertFalse(c.flag() != null && c.flag().contains("\uFFE4"), "不能把负 byte 当字符打印");
                }
            }
        }
        assertTrue(found, "应能在 MemView 单元格里看到 xE4 / 228（UTF-8 首字节可读显示）");
    }

    @Test
    @DisplayName("⑨ 多字节字符常量 '中'：清楚报错（不支持多字节字符常量），不是糊成语法错误")
    void multiByteCharLiteralRejected() {
        DsvizError e = assertThrows(DsvizError.class,
                () -> Driver.compile("int main() { char c = '中'; return 0; }", true));
        assertTrue(e.getMessage().contains("多字节字符常量"), e.getMessage());
        assertTrue(e.hint() != null && e.hint().contains("UTF-8"), e.hint());
    }

    // ============================ 录制上限 ============================

    private static final Path GCC = Path.of("D:\\Environment\\mingw64\\bin\\gcc.exe");

    private static String ownerHuffman() {
        try (InputStream in = Utf8StringsAndBudgetTest.class.getResourceAsStream("/huffman-user.c")) {
            assertNotNull(in, "缺少 test 资源 huffman-user.c");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String gccOutput(String code, String name, String stdin) throws Exception {
        Assumptions.assumeTrue(Files.isExecutable(GCC), "本机没有 gcc，跳过差分测试（不伪造通过）");
        Path dir = Path.of("target", "gcc-diff");
        Files.createDirectories(dir);
        Path src = dir.resolve(name + ".c");
        Path exe = dir.resolve(name + ".exe");
        Files.writeString(src, code, StandardCharsets.UTF_8);
        Process compile = new ProcessBuilder(GCC.toString(), "-O0", "-w",
                "-finput-charset=UTF-8", "-fexec-charset=UTF-8",
                "-o", exe.toString(), src.toString()).redirectErrorStream(true).start();
        String compileOut = new String(compile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assumptions.assumeTrue(compile.waitFor() == 0, "gcc 编译失败（跳过）：" + compileOut);
        Process run = new ProcessBuilder(exe.toString()).redirectErrorStream(true).start();
        try (OutputStream os = run.getOutputStream()) {
            os.write(stdin.getBytes(StandardCharsets.UTF_8));
        }
        String out = new String(run.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        run.waitFor();
        return out.replace("\r\n", "\n");
    }

    @Test
    @DisplayName("⑩ gcc 差分：Owner 哈夫曼代码 模式 1 / 4 / 2 / 3 输出逐字符一致（0 行差异）")
    void gccDiffHuffmanAllModes() throws Exception {
        String code = ownerHuffman();
        String[][] modes = {
                {"1"}, {"4"}, {"2", "3", "5", "2", "7"}, {"3"}};
        String[] stdins = {"1\n", "4\n", "2\n3\n5 2 7\n", "3\n"};
        for (int i = 0; i < modes.length; i++) {
            Driver.RunResult r = Driver.run(code, true, LaunchConfig.withInput("main", List.of(modes[i])));
            assertNull(r.error(), r.error() == null ? "" : r.error().format());
            String gcc = gccOutput(code, "huffman-mode" + (i + 1), stdins[i]);
            assertEquals(gcc, r.stdout(),
                    "模式 " + String.join(",", modes[i]) + " 输出与 gcc 不一致");
        }
    }

    @Test
    @DisplayName("⑪ mode 3 完整：truncated=false、9 个 WPL 行、含「全部执行完成」、events ≥ 3930、stdout 完整")
    void mode3CompleteNotTruncated() {
        Driver.RunResult r = Driver.run(ownerHuffman(), true,
                LaunchConfig.withInput("main", List.of("3")));
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        assertFalse(r.truncated(), "合法长程序不该再被录制上限截断：" + r.truncationNote());
        assertNull(r.truncationNote());
        int wpl = 0;
        for (String line : r.stdout().split("\n")) {
            if (line.contains("WPL =")) {
                wpl++;
            }
        }
        assertEquals(9, wpl, "H1~H9 共 9 个 WPL 行");
        assertTrue(r.stdout().contains("全部执行完成"), "输出尾部不能缺");
        assertTrue(r.events().size() >= 3930, "应保留全部帧（原先是 3930 被截），实际 " + r.events().size());
        assertEquals(r.stdout(), out(r), "stdout 应等于录制事件里的输出（无截断时）");
    }

    @Test
    @DisplayName("⑪b 人为触发截断（>20000 帧）：truncated=true + note 非空，但 RunResult.stdout 仍完整")
    void truncationStillKeepsCompleteStdout() {
        Driver.RunResult r = T.run("""
                #include <stdio.h>
                int main() {
                    int i = 0;
                    while (i < 12000) {
                        printf("x");
                        i = i + 1;
                    }
                    return 0;
                }
                """);
        assertTrue(r.truncated(), "超过 20,000 帧上限必须截断（上限没被删）");
        assertEquals(TraceRecorder.MAX_EVENTS, r.events().size(), "事件保留前 20000 帧");
        assertNotNull(r.truncationNote(), "截断提示不能为空");
        assertEquals(12000, r.stdout().length(),
                "截断只影响可回放帧数，完整 stdout 必须保留（12000 个 x）");
        assertFalse(r.stdout().chars().anyMatch(c -> c != 'x'), "stdout 内容应全是 x");
    }
}

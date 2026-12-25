/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 差分测试：同一段 C 代码，解释器的 {@code printf} 输出必须与真实 gcc 编译运行的输出一致。
 *
 * <p>只比「打印出来的数据值」，不打印任何地址 —— 否则自建模拟堆与真实内存必然不同。
 * 这能抓出运算符优先级、整数除法、char 提升、负数取模等纯语义错误。
 *
 * <p>gcc 缺失时本测试自动跳过（不伪造通过）。
 */
class GccDiffTest {

    private static final Path GCC = Path.of("D:\\Environment\\mingw64\\bin\\gcc.exe");

    private void diff(String name, String code) throws IOException, InterruptedException {
        Assumptions.assumeTrue(Files.isExecutable(GCC), "本机没有 gcc，跳过差分测试（不伪造通过）");

        Path dir = Path.of("target", "gcc-diff");
        Files.createDirectories(dir);
        Path src = dir.resolve(name + ".c");
        Path exe = dir.resolve(name + ".exe");
        Files.writeString(src, code, StandardCharsets.UTF_8);

        Process compile = new ProcessBuilder(GCC.toString(), "-O0", "-w", "-o", exe.toString(), src.toString())
                .redirectErrorStream(true).start();
        String compileOut = new String(compile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int rc = compile.waitFor();
        Assumptions.assumeTrue(rc == 0, "gcc 编译失败（跳过）：" + compileOut);

        Process run = new ProcessBuilder(exe.toString()).redirectErrorStream(true).start();
        String gccOut = new String(run.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        run.waitFor();
        // Windows 的 CRT 会把 "\n" 输出成 "\r\n"；解释器统一给 "\n"，比对前先归一化
        gccOut = gccOut.replace("\r\n", "\n");

        Driver.RunResult r = T.run(code);
        assertEquals(gccOut, r.stdout(), "解释器输出与 gcc 不一致（" + name + "）");
    }

    @Test
    @DisplayName("差分 1：数组 + 循环 + 整数乘法")
    void arrayLoop() throws Exception {
        diff("diff1", """
                #include <stdio.h>
                int a[5];
                int main() {
                    int i, s = 0;
                    for (i = 0; i < 5; i++) a[i] = (i + 1) * 3;
                    for (i = 0; i < 5; i++) s = s + a[i];
                    printf("%d %d %d\\n", a[0], a[4], s);
                    return 0;
                }
                """);
    }

    @Test
    @DisplayName("差分 2：递归 + 字符 + 整数除法与取模")
    void recursionAndModulo() throws Exception {
        diff("diff2", """
                #include <stdio.h>
                int Fib(int n) {
                    if (n <= 2) return 1;
                    return Fib(n - 1) + Fib(n - 2);
                }
                int main() {
                    int i;
                    for (i = 1; i <= 8; i++) printf("%d ", Fib(i));
                    printf("\\n");
                    printf("%d %d %d\\n", 7 / 2, 7 % 3, -7 / 2);
                    printf("%c%c\\n", 'O', 'K');
                    return 0;
                }
                """);
    }

    @Test
    @DisplayName("差分 3：逗号表达式（教材 for (p = HT+1, i = 1; …; ++i, ++p, ++w) 的写法）")
    void commaExpression() throws Exception {
        diff("diff3", """
                #include <stdio.h>
                int w[4] = {5, 7, 2, 3};
                int ht[8];
                void fill() {
                    int *p;
                    int *wp = &w[0];
                    int i;
                    for (p = &ht[1], i = 1; i <= 4; ++i, ++p, ++wp) {
                        *p = *wp * 2;
                    }
                }
                int main() {
                    int i;
                    int sum = 0;
                    fill();
                    for (i = 1; i <= 4; i++) sum = sum + ht[i];
                    printf("%d %d %d %d %d\\n", ht[1], ht[2], ht[3], ht[4], sum);
                    int k = 0, j = 0;
                    for (i = 0, j = 10; i < 3; ++i, --j, k++) { }
                    printf("%d %d %d\\n", i, j, k);
                    return 0;
                }
                """);
    }

    @Test
    @DisplayName("差分 4：printf 格式矩阵（flags/width/precision/各转换符）与 gcc 逐字符相同")
    void printfFormatMatrix() throws Exception {
        diff("diff4", """
                #include <stdio.h>
                int main() {
                    int x = 42, n = -7;
                    char s[8];
                    s[0] = 'a'; s[1] = 'b'; s[2] = 0;
                    printf("[%3d][%-3d][%05d][%+d][% d][%.3d]\\n", x, x, x, n, x, x);
                    printf("[%.2f][%8.3f][%-8.2f][%+.1f]\\n", 3.14159, 2.5, 2.5, 2.5);
                    printf("[%u][%x][%X][%o][%5u]\\n", n, 255, 255, 8, 7);
                    printf("[%s][%.1s][%5s][%-5s][%c][%%]\\n", s, s, s, s, 'Z');
                    printf("[%d][%i][%2c]\\n", 0, -1, 'Q');
                    return 0;
                }
                """);
    }
}

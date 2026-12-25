/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0006：条形图<b>自动推断</b>、视图不误判、长度上限、确定性，以及 {@code getchar} 真读输入。
 *
 * <p>最关键的是一条：**没有 json、没有 view 提示的"粘贴式"代码也必须出条形图**。
 * 用示例自带的 view 提示去验证等于没验（那会掩盖推断缺陷）。
 */
class BarsInferenceTest {

    /** Owner 那份排序作业的源码（不带任何 json / view / args）。 */
    private static String sortDemoSource() {
        return Driver.resource("/samples/sort-demo-interactive.c");
    }

    private static Map<String, Long> layoutCounts(Driver.RunResult r) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Event e : r.events()) {
            String k = e.logic() == null ? "null" : String.valueOf(e.logic().layout());
            m.merge(k, 1L, Long::sum);
        }
        return m;
    }

    // ============================ ① 无 json 的粘贴路径 ============================

    @Test
    @DisplayName("① 无 json / 无 view 的粘贴代码也能出条形图（核心项）")
    void barsAppearsWithoutAnyConfig() {
        Driver.RunResult r = Driver.run(sortDemoSource(), true,
                LaunchConfig.withInput("main", List.of("1", "42")));
        assertNull(r.error(), "这份代码应当能跑完：" + (r.error() == null ? "" : r.error().format()));
        long bars = r.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() == Event.Layout.BARS)
                .count();
        assertTrue(bars > 0, "没有 json 也必须出现 BARS 帧，实际布局分布：" + layoutCounts(r));
        // 8901 帧里几乎每一帧都该是条形图
        assertTrue(bars > r.events().size() * 0.9,
                "绝大多数帧都应是 BARS，实际 " + bars + " / " + r.events().size());
    }

    @Test
    @DisplayName("①b 全局数组（a[N] / b[N] 都在文件作用域）也能被选中")
    void globalArrayIsPicked() {
        Driver.RunResult r = Driver.run(sortDemoSource(), true,
                LaunchConfig.withInput("main", List.of("1", "42")));
        Event bars = r.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() == Event.Layout.BARS)
                .findFirst().orElseThrow();
        assertEquals(30, bars.logic().nodes().size(), "应画出 30 根柱子（N=30）");
        assertTrue(bars.logic().caption().contains("a[0..29]"), "caption 应写清范围：" + bars.logic().caption());
    }

    // ============================ ③ 42 个既有示例不回归 ============================

    /** 必须是 BARS 的示例（排序 / 顺序查找 / 粘贴样板）。 */
    private static final List<String> MUST_BE_BARS = List.of(
            "sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
            "sort-select", "sort-heap", "sort-merge", "seq-search",
            "sort-demo-interactive");

    /** 绝不能出现 BARS 的示例（链表 / 树 / 图 / 矩阵 / 栈 / 其他）。 */
    private static final List<String> MUST_NOT_BE_BARS = List.of(
            "seqlist-insert", "seqlist-delete", "singly-build", "singly-build-head",
            "singly-insert", "singly-delete", "circular", "double-insert", "static-list",
            "seqstack", "cirqueue", "linkqueue",
            "matrix2d", "symmatrix", "sparse", "sparse-transpose",
            "bitree-preorder", "bitree-inorder", "bitree-postorder", "bitree-level",
            "bitree-visit", "threaded", "trilist", "seqtree", "huffman",
            "mgraph-dfs", "mgraph-bfs", "algraph-dfs", "algraph-bfs",
            "bst-create", "bst-search", "bst-delete", "avl-rotate",
            "hash-linear", "hash-chain", "getchar-echo");

    @Test
    @DisplayName("③ 排序类示例必须仍是 BARS；链表/树/图/矩阵/栈一律不得变成 BARS")
    void noLayoutRegression() {
        for (String name : MUST_BE_BARS) {
            Driver.RunResult r = runSample(name);
            assertTrue(layoutCounts(r).getOrDefault("BARS", 0L) > 0,
                    name + " 应该出现 BARS，实际：" + layoutCounts(r));
        }
        for (String name : MUST_NOT_BE_BARS) {
            Driver.RunResult r = runSample(name);
            assertEquals(0L, layoutCounts(r).getOrDefault("BARS", 0L),
                    name + " 不该被判成条形图，实际：" + layoutCounts(r));
        }
    }

    @Test
    @DisplayName("③b 结构类示例保持原布局（LIST / TREE / GRAPH / GRID / VLIST 各自不变）")
    void structuralLayoutsUnchanged() {
        assertEquals("LIST", dominant(runSample("seqlist-insert")));
        assertEquals("LIST", dominant(runSample("singly-build")));
        assertEquals("LIST", dominant(runSample("seqstack")));
        assertEquals("TREE", dominant(runSample("bitree-inorder")));
        assertEquals("TREE", dominant(runSample("bst-create")));
        assertEquals("TREE", dominant(runSample("avl-rotate")));
        assertEquals("GRAPH", dominant(runSample("mgraph-dfs")));
        assertEquals("GRAPH", dominant(runSample("algraph-bfs")));
        assertEquals("GRID", dominant(runSample("matrix2d")));
        assertEquals("GRID", dominant(runSample("sparse-transpose")));
    }

    // ============================ ④ 确定性 ============================

    @Test
    @DisplayName("④ 多数组选择是确定的：两次运行的布局序列完全相同")
    void inferenceIsDeterministic() {
        Driver.RunResult a = Driver.run(sortDemoSource(), true,
                LaunchConfig.withInput("main", List.of("1", "42")));
        Driver.RunResult b = Driver.run(sortDemoSource(), true,
                LaunchConfig.withInput("main", List.of("1", "42")));
        assertEquals(a.events().size(), b.events().size());
        for (int i = 0; i < a.events().size(); i++) {
            String la = a.events().get(i).logic() == null ? "null"
                    : String.valueOf(a.events().get(i).logic().layout());
            String lb = b.events().get(i).logic() == null ? "null"
                    : String.valueOf(b.events().get(i).logic().layout());
            assertEquals(la, lb, "第 " + (i + 1) + " 帧布局不同");
        }
    }

    // ============================ ⑤ 长度上限 ============================

    @Test
    @DisplayName("⑤ 长度 > 64 的数组：只画前 64 根，caption 注明总长")
    void tooLongArrayIsCapped() {
        // 造一个 100 元素的数组并做点交换，确保走的是自动推断（没有 view 提示）
        StringBuilder sb = new StringBuilder();
        sb.append("void main() {\n    int a[100];\n    int i, t;\n");
        sb.append("    for (i = 0; i < 100; i++) a[i] = 100 - i;\n");
        sb.append("    for (i = 0; i < 99; i++) { t = a[i]; a[i] = a[i + 1]; a[i + 1] = t; }\n");
        sb.append("}\n");
        Driver.RunResult r = Driver.run(sb.toString(), true, LaunchConfig.none());
        assertNull(r.error());
        Event bars = r.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() == Event.Layout.BARS)
                .findFirst().orElseThrow(() -> new AssertionError(
                        "100 个元素的数组也要能自动画成条形图，实际：" + layoutCounts(r)));
        assertEquals(64, bars.logic().nodes().size(), "最多画 64 根");
        assertTrue(bars.logic().caption().contains("共 n=100"),
                "caption 要注明总长：" + bars.logic().caption());
    }

    // ============================ ⑨ getchar 真读 ============================

    @Test
    @DisplayName("⑨ getchar 逐字符读入 + putchar 回显（都进 Event.output）")
    void getcharReadsCharacters() {
        Driver.RunResult r = Driver.run("""
                #include <stdio.h>
                void main() {
                    int c;
                    int n = 0;
                    while ((c = getchar()) != EOF) {
                        if (c == '\\n') break;
                        putchar(c);
                        n++;
                    }
                    printf("|%d\\n", n);
                }
                """, true, LaunchConfig.withInput("main", List.of("abc")));
        assertNull(r.error());
        String out = r.events().stream().map(e -> e.output() == null ? "" : e.output())
                .reduce("", String::concat);
        assertEquals("abc|3\n", out, "应按顺序读入 a/b/c 并回显");
    }

    @Test
    @DisplayName("⑨b 输入耗尽返回 EOF：while ((c=getchar()) != EOF) 能正常结束（不死循环）")
    void getcharReturnsEof() {
        Driver.RunResult r = Driver.run("""
                #include <stdio.h>
                void main() {
                    int c, n = 0;
                    while ((c = getchar()) != EOF) n++;
                    printf("%d\\n", n);
                }
                """, true, LaunchConfig.withInput("main", List.of("hi")));
        assertNull(r.error(), "读到结尾必须返回 EOF 并结束循环");
        String out = r.events().stream().map(e -> e.output() == null ? "" : e.output())
                .reduce("", String::concat);
        // 预填文本就是 "hi" 两个字符，读完返回 EOF ⇒ 计数 2（与 C 读一条两字符的流一致）
        assertEquals("2", out.trim());
    }

    @Test
    @DisplayName("⑨c 完全没有输入源时，getchar 给出与 scanf 同样精确的报错")
    void getcharWithoutInputReportsClearly() {
        Driver.RunResult r = Driver.run("""
                void main() { int c = getchar(); }
                """, true, LaunchConfig.none());
        assertNotNull(r.error());
        String msg = r.error().format();
        assertTrue(msg.contains("getchar") && msg.contains("没有提供输入数据"),
                "应点名 getchar 且说明没给输入，实际：" + msg);
        assertTrue(msg.matches("(?s).*第 \\d+ 行.*"), "应带行号，实际：" + msg);
    }

    // ============================ 工具 ============================

    private static Driver.RunResult runSample(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        assertNull(r.error(), name + " 运行失败：" + (r.error() == null ? "" : r.error().format()));
        return r;
    }

    /** 出现最多的布局（忽略 NONE 与首帧空图）。 */
    private static String dominant(Driver.RunResult r) {
        Map<String, Long> counts = r.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() != Event.Layout.NONE)
                .collect(Collectors.groupingBy(e -> String.valueOf(e.logic().layout()),
                        LinkedHashMap::new, Collectors.counting()));
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("NONE");
    }

    @Test
    @DisplayName("语料目录里的样例源码可读（防止 sortDemoSource 被改坏）")
    void sourceIsReadable() throws Exception {
        String src = sortDemoSource();
        assertTrue(src.contains("#define N 30"), "示例应当是 Owner 那份 N=30 的排序代码");
        assertFalse(src.contains("view"), "源码里不该出现 view 提示");
        assertTrue(Files.exists(Path.of("src", "test", "resources", "corpus",
                "sort-demo-interactive.c")), "语料副本应当存在");
        assertEquals(src.length(), new String(Files.readAllBytes(Path.of("src", "test", "resources",
                        "corpus", "sort-demo-interactive.c")), StandardCharsets.UTF_8).length(),
                "示例与语料副本的长度应一致（同一份代码）");
    }
}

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

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0008：数组省略长度的推断（DESIGN v1.3 §B）与 {@code Edge.state}（§A）。
 *
 * <p>数组那条是"能编译、运行时崩"的缺陷（`sizeof` 返回 4、`a[0]` 把首元素值当指针解引用），
 * 所以断言直接盯 {@code sizeof} 与下标取值，而不是"能跑"。
 */
class ArrayInitEdgeStateTest {

    private static String run(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        return r.stdout();
    }

    private static String errOf(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNotNull(r.error(), "应当报错但没报：" + code);
        return r.error().format();
    }

    // ============================ ⑤ 数组省略长度 ============================

    @Test
    @DisplayName("① 局部 int a[] = {1,2,3}：sizeof = 12，a[0..2] = 1,2,3")
    void localUnsizedArray() {
        assertEquals("12 1 2 3\n", run("""
                #include <stdio.h>
                void main() {
                    int a[] = {1, 2, 3};
                    printf("%d %d %d %d\\n", sizeof(a), a[0], a[1], a[2]);
                }
                """));
    }

    @Test
    @DisplayName("①b 全局 int g[] = {…}：sizeof 正确、下标能取到")
    void globalUnsizedArray() {
        assertEquals("16 5 4\n", run("""
                #include <stdio.h>
                int g[] = {5, 7, 2, 4};
                void main() { printf("%d %d %d\\n", sizeof(g), g[0], g[3]); }
                """));
    }

    @Test
    @DisplayName("② int m[][3] = {{1,2,3},{4,5,6}}：外层长度 2，m[1][2] = 6")
    void twoDimUnsizedOuter() {
        assertEquals("24 12 6\n", run("""
                #include <stdio.h>
                void main() {
                    int m[][3] = {{1, 2, 3}, {4, 5, 6}};
                    printf("%d %d %d\\n", sizeof(m), sizeof(m[0]), m[1][2]);
                }
                """));
    }

    @Test
    @DisplayName("②b char s[] = \"abc\" 长度仍是 4（含 '\\0'）")
    void charUnsized() {
        assertEquals("4 abc\n", run("""
                #include <stdio.h>
                void main() { char s[] = "abc"; printf("%d %s\\n", sizeof(s), s); }
                """));
    }

    @Test
    @DisplayName("③ int a[] = {} 与 int a[]; 都给出准确错误（不是「缺少分号」，也不崩）")
    void unsizedWithoutElements() {
        String empty = errOf("void main() { int a[] = {}; }");
        assertTrue(empty.contains("初始化列表是空的"), "空初始化列表应点名原因，实际：" + empty);
        assertFalse(empty.contains("缺少分号"), "不能再用「缺少分号」兜底：" + empty);

        String none = errOf("void main() { int a[]; }");
        assertTrue(none.contains("既没有长度也没有初值"), "无长度无初值应点名原因，实际：" + none);
        assertFalse(none.contains("缺少分号"), "不能再用「缺少分号」兜底：" + none);
    }

    @Test
    @DisplayName("④ 既有行为不回退：显式长度、形参数组、字符串都照旧")
    void existingFormsUnchanged() {
        assertEquals("20 0\n", run("""
                #include <stdio.h>
                void main() { int a[5] = {1, 2, 3}; printf("%d %d\\n", sizeof(a), a[4]); }
                """));
        assertEquals("10\n", run("""
                #include <stdio.h>
                int sum(int a[], int n) { int i, s = 0; for (i = 0; i < n; i++) s += a[i]; return s; }
                void main() { int x[] = {1, 2, 3, 4}; printf("%d\\n", sum(x, 4)); }
                """));
    }

    // ============================ ⑤ Edge.state：Kruskal ============================

    private static Map<String, Integer> edgeStateTally(String sample) {
        Driver.RunResult r = Driver.run(Driver.resource("/samples/" + sample + ".c"), true,
                LaunchConfig.parse(Driver.resource("/samples/" + sample + ".json")));
        assertNull(r.error(), sample + " 运行失败：" + (r.error() == null ? "" : r.error().format()));
        Map<String, Integer> tally = new LinkedHashMap<>();
        for (Event e : r.events()) {
            if (e.logic() == null || e.logic().layout() != Event.Layout.GRAPH) {
                continue;
            }
            for (Event.Edge ed : e.logic().edges()) {
                tally.merge(ed.state() == null ? "null" : ed.state(), 1, Integer::sum);
            }
        }
        return tally;
    }

    @Test
    @DisplayName("⑤ Kruskal：被拒边 dim、选中边 done、判定中 active 三种状态都出现")
    void kruskalEdgeStates() {
        Map<String, Integer> t = edgeStateTally("graph-kruskal");
        assertTrue(t.getOrDefault("done", 0) > 0, "应有被选中（done）的边，实际：" + t);
        assertTrue(t.getOrDefault("dim", 0) > 0, "应有被拒（dim）的边，实际：" + t);
        assertTrue(t.getOrDefault("active", 0) > 0, "应有正在判定（active）的边，实际：" + t);
    }

    @Test
    @DisplayName("⑤b Kruskal：存在某一帧同时出现 done（刚选中）与 dim（已连通/被拒）")
    void kruskalFrameHasDoneAndDim() {
        Driver.RunResult r = Driver.run(Driver.resource("/samples/graph-kruskal.c"), true,
                LaunchConfig.parse(Driver.resource("/samples/graph-kruskal.json")));
        boolean found = false;
        for (Event e : r.events()) {
            if (e.logic() == null || e.logic().layout() != Event.Layout.GRAPH) {
                continue;
            }
            long done = e.logic().edges().stream().filter(x -> "done".equals(x.state())).count();
            long dim = e.logic().edges().stream().filter(x -> "dim".equals(x.state())).count();
            if (done > 0 && dim > 0) {
                found = true;
                break;
            }
        }
        assertTrue(found, "应存在一帧同时有 done 与 dim 的边（选中/被拒同屏可见）");
    }

    // ============================ ⑥ Edge.state：Dijkstra ============================

    @Test
    @DisplayName("⑥ Dijkstra：松弛中的边 active、最短路树上的边 done")
    void dijkstraEdgeStates() {
        Map<String, Integer> t = edgeStateTally("graph-dijkstra");
        assertTrue(t.getOrDefault("active", 0) > 0, "应有松弛中（active）的边，实际：" + t);
        assertTrue(t.getOrDefault("done", 0) > 0, "应有最短路树上（done）的边，实际：" + t);
    }

    // ============================ ⑦ 状态不依赖插桩 ============================

    /** 把所有 {@code printf(...)} 调用删掉（只做文本级删除，不动算法）。 */
    private static String stripPrintf(String code) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < code.length()) {
            int at = code.indexOf("printf(", i);
            if (at < 0) {
                out.append(code.substring(i));
                break;
            }
            out.append(code, i, at);
            int depth = 0;
            int j = at + 6;
            while (j < code.length()) {
                char c = code.charAt(j);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        j++;
                        break;
                    }
                }
                j++;
            }
            while (j < code.length() && code.charAt(j) == ';') {
                j++;
            }
            i = j;
        }
        return out.toString();
    }

    @Test
    @DisplayName("⑦ 删掉示例里所有 printf，边状态仍然正确（证明来自数组而不是插桩）")
    void statesSurvivePrintfRemoval() {
        for (String name : new String[]{"graph-kruskal", "graph-dijkstra"}) {
            String code = stripPrintf(Driver.resource("/samples/" + name + ".c"));
            Driver.RunResult r = Driver.run(code, true,
                    LaunchConfig.parse(Driver.resource("/samples/" + name + ".json")));
            assertNull(r.error(), name + " 删 printf 后跑不动：" + (r.error() == null ? "" : r.error().format()));
            Map<String, Integer> tally = new LinkedHashMap<>();
            for (Event e : r.events()) {
                if (e.logic() == null || e.logic().layout() != Event.Layout.GRAPH) {
                    continue;
                }
                for (Event.Edge ed : e.logic().edges()) {
                    tally.merge(ed.state() == null ? "null" : ed.state(), 1, Integer::sum);
                }
            }
            assertTrue(tally.getOrDefault("done", 0) > 0,
                    name + " 删 printf 后没有 done 状态：" + tally);
            if (name.equals("graph-kruskal")) {
                assertTrue(tally.getOrDefault("dim", 0) > 0,
                        name + " 删 printf 后没有 dim 状态：" + tally);
            }
        }
    }

    // ============================ ⑧ 契约便捷构造 ============================

    @Test
    @DisplayName("⑧ Edge 的 4 参便捷构造默认 state = normal（既有调用点不用改）")
    void edgeConvenienceConstructor() {
        Event.Edge e = new Event.Edge("v0", "v1", "graph", "5");
        assertEquals("normal", e.state());
        assertEquals("5", e.label());
        assertEquals("done", new Event.Edge("v0", "v1", "graph", "5", "done").state());
    }
}

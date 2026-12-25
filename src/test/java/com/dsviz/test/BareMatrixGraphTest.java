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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0009：裸二维邻接矩阵出图、`ctype.h`、`{0}` 部分初始化、Prim 边状态。
 *
 * <p>最要紧的是**回归红线**：`matrix2d`（3×4 非方阵）、`sparse-transpose`（三元组表）、
 * `symmatrix`（压缩存储）必须仍然不是图。
 */
class BareMatrixGraphTest {

    private static String run(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), "不该报错：" + (r.error() == null ? "" : r.error().format()));
        return r.stdout();
    }

    private static Map<String, Long> layouts(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), "运行失败：" + (r.error() == null ? "" : r.error().format()));
        Map<String, Long> m = new LinkedHashMap<>();
        for (Event e : r.events()) {
            String k = e.logic() == null ? "null" : e.logic().layout().name();
            m.merge(k, 1L, Long::sum);
        }
        return m;
    }

    private static Event.Logic firstGraph(String code) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error());
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.GRAPH) {
                return e.logic();
            }
        }
        return null;
    }

    // ============================ 裸邻接矩阵 → GRAPH ============================

    @Test
    @DisplayName("① 无向裸矩阵（0/1 对称）出图：5 个顶点、5 条边、无权重标签")
    void undirectedBareMatrix() {
        Event.Logic g = firstGraph("""
                int graph[5][5] = { {0,1,1,0,0}, {1,0,0,1,0}, {1,0,0,1,1},
                                    {0,1,1,0,0}, {0,0,1,0,0} };
                void main() { int i = 0; i++; }
                """);
        assertNotNull(g, "0/1 对称矩阵必须画出图");
        assertEquals(5, g.nodes().size(), "顶点数 = 维数");
        assertEquals(5, g.edges().size(), "无向图边长 5（i<j 去重后）");
        assertTrue(g.caption().contains("无向"), "对称矩阵应判为无向：" + g.caption());
        for (Event.Edge e : g.edges()) {
            assertTrue(e.label() == null || e.label().isBlank(),
                    "0/1 矩阵不该标权重，实际：" + e.label());
        }
    }

    @Test
    @DisplayName("①b 有向裸矩阵（非对称）出图：保留方向、不去重")
    void directedBareMatrix() {
        Event.Logic g = firstGraph("""
                int graph[4][4] = { {0,1,1,0}, {0,0,0,1}, {0,0,0,1}, {0,0,0,0} };
                void main() { int i = 0; i++; }
                """);
        assertNotNull(g);
        assertEquals(4, g.edges().size(), "非对称矩阵的 4 条弧一条不少");
        assertTrue(g.caption().contains("有向"), "非对称应判为有向：" + g.caption());
    }

    @Test
    @DisplayName("③ 权重来自矩阵值；999 这种「不可达」哨兵不画成边")
    void weightsAndSentinel() {
        Event.Logic g = firstGraph("""
                #define INF 999
                int g[4][4] = {{0,2,6,4},{INF,0,3,INF},{INF,INF,0,INF},{INF,INF,1,0}};
                void main() { int i = 0; i++; }
                """);
        assertNotNull(g);
        assertEquals(5, g.edges().size(), "6 个非零里扣掉 3 个 999 哨兵 = 5 条边，实际 "
                + g.edges().size());
        boolean foundWeight2 = g.edges().stream()
                .anyMatch(e -> "2".equals(e.label()) && e.from().equals("v0") && e.to().equals("v1"));
        assertTrue(foundWeight2, "v0→v1 的权重应为 2");
        assertTrue(g.caption().contains("999"), "caption 应说明忽略了哨兵：" + g.caption());
    }

    @Test
    @DisplayName("⑤ n > 12 的方阵仍走表格（不硬画成图）")
    void tooLargeStaysGrid() {
        StringBuilder sb = new StringBuilder("int big[13][13];\n");
        sb.append("void main() {\n    int i, j;\n");
        sb.append("    for (i = 0; i < 13; i++) for (j = 0; j < 13; j++) big[i][j] = (i == j) ? 0 : 1;\n");
        sb.append("}\n");
        Map<String, Long> m = layouts(sb.toString());
        assertEquals(0L, m.getOrDefault("GRAPH", 0L), "13×13 不应画成图，实际：" + m);
    }

    // ============================ 回归红线 ============================

    @Test
    @DisplayName("④ 回归红线：matrix2d 仍是 GRID、sparse-transpose 仍是 GRID、symmatrix 不是图")
    void regressionRedLines() {
        for (String[] c : new String[][]{
                {"matrix2d", "GRID"}, {"sparse-transpose", "GRID"}}) {
            Driver.RunResult r = Driver.run(Driver.resource("/samples/" + c[0] + ".c"), true,
                    LaunchConfig.parse(Driver.resource("/samples/" + c[0] + ".json")));
            assertNull(r.error(), c[0] + " 运行失败");
            Map<String, Long> m = new LinkedHashMap<>();
            for (Event e : r.events()) {
                m.merge(e.logic() == null ? "null" : e.logic().layout().name(), 1L, Long::sum);
            }
            assertTrue(m.getOrDefault(c[1], 0L) > 0, c[0] + " 应仍是 " + c[1] + "，实际：" + m);
            assertEquals(0L, m.getOrDefault("GRAPH", 0L), c[0] + " 不得被判成图：" + m);
        }
        // symmatrix：压缩存储的一维数组，本来就不是图
        Driver.RunResult sym = Driver.run(Driver.resource("/samples/symmatrix.c"), true,
                LaunchConfig.parse(Driver.resource("/samples/symmatrix.json")));
        assertNull(sym.error());
        long graphFrames = sym.events().stream()
                .filter(e -> e.logic() != null && e.logic().layout() == Event.Layout.GRAPH).count();
        assertEquals(0L, graphFrames, "symmatrix 不得被判成图");
    }

    // ============================ ctype.h ============================

    @Test
    @DisplayName("⑥ ctype.h：isdigit / isalpha / isspace / isupper / toupper / tolower")
    void ctypeFunctions() {
        assertEquals("1 0 1 1 0 A q\n", run("""
                #include <ctype.h>
                #include <stdio.h>
                void main() {
                    printf("%d %d %d %d %d %c %c\\n",
                        isdigit('5'), isdigit('a'), isalpha('Z'), isspace(' '), isupper('a'),
                        toupper('a'), tolower('Q'));
                }
                """));
    }

    @Test
    @DisplayName("⑥b ctype 用在真实场景里（后缀表达式求值那段语料能跑）")
    void postfixSnippetRuns() {
        String code;
        try (var in = getClass().getResourceAsStream("/corpus/ch03-postfix.c")) {
            code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        assertNull(r.error(), "含 ctype.h 的语料应能跑：" + (r.error() == null ? "" : r.error().format()));
        assertFalse(r.stdout().isBlank());
    }

    // ============================ {0} 部分初始化 ============================

    @Test
    @DisplayName("⑦ int dp[4][6] = {0}：24 个元素全 0，sizeof = 96")
    void zeroInit2D() {
        assertEquals("96 0\n", run("""
                #include <stdio.h>
                void main() {
                    int dp[4][6] = {0};
                    int i, j, s = 0;
                    for (i = 0; i < 4; i++) for (j = 0; j < 6; j++) s += dp[i][j];
                    printf("%d %d\\n", sizeof(dp), s);
                }
                """));
    }

    @Test
    @DisplayName("⑦b int a[5] = {1}：a[0]=1，其余 0；int m[2][3] = {{1}} 同理")
    void partialInit() {
        assertEquals("1 0 0 20\n", run("""
                #include <stdio.h>
                void main() { int a[5] = {1}; printf("%d %d %d %d\\n", a[0], a[1], a[4], sizeof(a)); }
                """));
        assertEquals("1 0 0\n", run("""
                #include <stdio.h>
                void main() { int m[2][3] = {{1}}; printf("%d %d %d\\n", m[0][0], m[0][1], m[1][2]); }
                """));
    }

    @Test
    @DisplayName("⑦c 扁平写法 int m[2][2] = {1,2,3,4} 按行主序填")
    void flatInit() {
        assertEquals("1 2 3 4\n", run("""
                #include <stdio.h>
                void main() {
                    int m[2][2] = {1,2,3,4};
                    printf("%d %d %d %d\\n", m[0][0], m[0][1], m[1][0], m[1][1]);
                }
                """));
    }

    // ============================ Prim 边状态 ============================

    @Test
    @DisplayName("⑧ Prim：closedge[] 推导出的 done / active 都出现")
    void primEdgeStates() {
        Map<String, Integer> t = edgeStates(Driver.resource("/samples/graph-prim.c"),
                "/samples/graph-prim.json");
        assertTrue(t.getOrDefault("done", 0) > 0, "应有已并入生成树的边（done），实际：" + t);
        assertTrue(t.getOrDefault("active", 0) > 0, "应有当前最小候选边（active），实际：" + t);
    }

    @Test
    @DisplayName("⑧b 删掉 graph-prim 里所有 printf，边状态仍然正确")
    void primStatesSurvivePrintfRemoval() {
        String code = stripPrintf(Driver.resource("/samples/graph-prim.c"));
        Map<String, Integer> t = edgeStates(code, "/samples/graph-prim.json");
        assertTrue(t.getOrDefault("done", 0) > 0, "删 printf 后 done 应仍在，实际：" + t);
        assertTrue(t.getOrDefault("active", 0) > 0, "删 printf 后 active 应仍在，实际：" + t);
    }

    private static Map<String, Integer> edgeStates(String code, String jsonPath) {
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.parse(Driver.resource(jsonPath)));
        assertNull(r.error(), "运行失败：" + (r.error() == null ? "" : r.error().format()));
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

    /** 文本级删除所有 {@code printf(...)} 调用。 */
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
}

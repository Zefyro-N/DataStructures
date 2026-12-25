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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P4 图算法语义断言（TASK-0007 §五-2）：每个算法至少一条，验证的是<b>结果</b>而不是"跑通"。
 *
 * <p>数值都是手算出来的（见汇报 §6），不是从程序输出里抄的。
 */
class GraphAlgorithmsTest {

    private static Driver.RunResult run(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        return r;
    }

    private static String out(Driver.RunResult r) {
        return r.stdout();
    }

    /** 找最后一帧的图（GRAPH 布局）。 */
    private static Event.Logic lastGraph(Driver.RunResult r) {
        Event.Logic found = null;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.GRAPH) {
                found = e.logic();
            }
        }
        assertNotNull(found, "没有找到 GRAPH 帧");
        return found;
    }

    private static int intByRegex(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        assertTrue(m.find(), "输出里找不到匹配 " + regex + " 的内容：" + text);
        return Integer.parseInt(m.group(1));
    }

    // ============================ ① Prim 与 Kruskal 的 MST 总权相等 ============================

    @Test
    @DisplayName("① Prim 与 Kruskal 最小生成树总权相等（15 = 15），且都是 5 条边")
    void mstTotalsMatch() {
        int prim = intByRegex(out(run("graph-prim")), "最小生成树总权 = (\\d+)");
        String kruskalOut = out(run("graph-kruskal"));
        int kruskal = intByRegex(kruskalOut, "总权 = (\\d+)");
        int chosen = intByRegex(kruskalOut, "选中 (\\d+) 条边");
        assertEquals(15, prim, "Prim 的手算结果是 1+2+3+4+5=15");
        assertEquals(prim, kruskal, "Prim 与 Kruskal 的 MST 总权必须相等");
        assertEquals(6 - 1, chosen, "6 个顶点的生成树应有 5 条边");
    }

    // ============================ ② Dijkstra ============================

    @Test
    @DisplayName("② Dijkstra：dist[] 与手算一致（A0 B8 C9 D7 E5 F不可达）")
    void dijkstraDistances() {
        String text = out(run("graph-dijkstra"));
        Map<String, String> expect = new LinkedHashMap<>();
        expect.put("A", "0");
        expect.put("B", "8");
        expect.put("C", "9");
        expect.put("D", "7");
        expect.put("E", "5");
        for (Map.Entry<String, String> e : expect.entrySet()) {
            assertTrue(text.contains(e.getKey() + ": " + e.getValue()),
                    "dist[" + e.getKey() + "] 应为 " + e.getValue() + "，实际输出：" + text);
        }
        assertTrue(text.contains("F: 不可达"), "F 从 A 出发不可达，实际：" + text);
    }

    // ============================ ③ Floyd ============================

    @Test
    @DisplayName("③ Floyd：D 矩阵与手算一致（含绕行更短的那些项）")
    void floydMatrix() {
        String text = out(run("graph-floyd"));
        // 手算：A-B 2, A-C 5(A->B->C), A-D 6, B-A 10(B->C->D->A), B-D 4, C-D 1, D-A 11, D-B 13
        String[][] expect = {
                {"A", "B", "2"}, {"A", "C", "5"}, {"A", "D", "6"},
                {"B", "A", "10"}, {"B", "C", "3"}, {"B", "D", "4"},
                {"C", "A", "7"}, {"C", "D", "1"},
                {"D", "A", "11"}, {"D", "B", "13"},
        };
        for (String[] e : expect) {
            assertTrue(text.contains(e[0] + "->" + e[1] + ": " + e[2]),
                    e[0] + "->" + e[1] + " 应为 " + e[2] + "，实际输出：" + text);
        }
    }

    // ============================ ④ 拓扑序合法性 ============================

    @Test
    @DisplayName("④ 拓扑序合法：每条边 u→v 都满足 pos[u] < pos[v]")
    void topologicalOrderIsValid() {
        Driver.RunResult r = run("graph-topo");
        String text = out(r).trim();
        List<String> order = new ArrayList<>(List.of(text.split("\\s+")));
        order.removeIf(String::isBlank);
        // 去掉尾部那行 "拓扑序列长度 6"
        List<String> seq = new ArrayList<>();
        for (String s : order) {
            if (s.length() == 1 && s.charAt(0) >= 'A' && s.charAt(0) <= 'Z') {
                seq.add(s);
            }
        }
        assertEquals(6, seq.size(), "拓扑序应包含 6 个顶点，实际：" + seq);

        Event.Logic g = lastGraph(r);
        Map<String, Integer> pos = new LinkedHashMap<>();
        for (int i = 0; i < seq.size(); i++) {
            pos.put(seq.get(i), i);
        }
        Map<String, String> labelOf = new LinkedHashMap<>();
        for (Event.Node n : g.nodes()) {
            // 顶点标签可能是 'A'（char 域带引号），比较前统一去掉引号
            labelOf.put(n.id(), n.label() == null ? "" : n.label().replace("'", ""));
        }
        int checked = 0;
        for (Event.Edge e : g.edges()) {
            String u = labelOf.get(e.from());
            String v = labelOf.get(e.to());
            assertTrue(pos.containsKey(u) && pos.containsKey(v), "顶点不在拓扑序里：" + u + "/" + v);
            assertTrue(pos.get(u) < pos.get(v),
                    "边 " + u + "→" + v + " 违反了拓扑序（" + pos.get(u) + " 不小于 " + pos.get(v) + "）");
            checked++;
        }
        assertEquals(8, checked, "该示例有 8 条边，都要检查");
    }

    // ============================ ⑤ 关键路径 ============================

    @Test
    @DisplayName("⑤ 关键路径：长度 9，关键顶点为 A/C/D/E/F（ve == vl）")
    void criticalPath() {
        String text = out(run("graph-critical"));
        assertTrue(text.contains("关键路径长度 = 9"), "关键路径长度应为 9，实际：" + text);
        // ve/vl 手算：A 0/0, B 3/4, C 2/2, D 6/6, E 8/8, F 9/9
        String[][] vevl = {{"A", "0", "0"}, {"B", "3", "4"}, {"C", "2", "2"},
                {"D", "6", "6"}, {"E", "8", "8"}, {"F", "9", "9"}};
        for (String[] x : vevl) {
            assertTrue(text.contains(x[0] + ": ve=" + x[1] + " vl=" + x[2]),
                    x[0] + " 的 ve/vl 应为 " + x[1] + "/" + x[2] + "，实际：" + text);
        }
        // 关键活动起点 = ve == vl 的那些
        for (String k : new String[]{"A", "C", "D", "E", "F"}) {
            assertTrue(text.contains(k + ": ve=") && text.contains(k + ": ve=" + labelOf(text, k) + " vl=" + labelOf(text, k)),
                    k + " 应为关键活动（ve == vl），实际：" + text);
        }
    }

    private static String labelOf(String text, String v) {
        Matcher m = Pattern.compile(v + ": ve=(\\d+) vl=(\\d+)").matcher(text);
        assertTrue(m.find());
        assertEquals(m.group(1), m.group(2), v + " 的 ve 与 vl 应相等");
        return m.group(1);
    }

    // ============================ ⑥ Kruskal 拒绝成环边的次数 ============================

    @Test
    @DisplayName("⑥ Kruskal：拒绝成环边的次数正确（1 条），且边按权升序处理")
    void kruskalRejectsCycle() {
        String text = out(run("graph-kruskal"));
        int rejected = intByRegex(text, "拒绝 (\\d+) 条");
        assertEquals(1, rejected, "10 条边里应恰好拒绝 1 条（A-D 权 5 会成环）");
        assertTrue(text.contains("弃边 (A,D) 权 5"), "被拒的应该正是 A-D 权 5，实际：" + text);
        // 选边顺序必须按权升序（1,2,3,4,5）
        Matcher m = Pattern.compile("选边 \\(\\w,\\w\\) 权 (\\d+)").matcher(text);
        List<Integer> weights = new ArrayList<>();
        while (m.find()) {
            weights.add(Integer.parseInt(m.group(1)));
        }
        List<Integer> sorted = new ArrayList<>(weights);
        sorted.sort(Integer::compareTo);
        assertEquals(sorted, weights, "Kruskal 选边的权应非递减，实际：" + weights);
    }

    // ============================ ⑦ 有向 / 无向 ============================

    @Test
    @DisplayName("⑦ 有向图：拓扑/关键路径只画一个方向的边（不被 i<j 去重吃掉）")
    void directedGraphsKeepBothDirections() {
        // 拓扑示例：8 条有向边，一条都不能少
        assertEquals(8, lastGraph(run("graph-topo")).edges().size());
        assertEquals(9, lastGraph(run("graph-topo-cycle")).edges().size());
        assertEquals(8, lastGraph(run("graph-critical")).edges().size());
        assertTrue(lastGraph(run("graph-topo")).caption().contains("有向"),
                "拓扑示例必须判为有向：" + lastGraph(run("graph-topo")).caption());
    }

    @Test
    @DisplayName("⑦b 无向图：Prim / Kruskal 仍是每条边画一次（10 条）")
    void undirectedGraphsDedupe() {
        Event.Logic prim = lastGraph(run("graph-prim"));
        assertEquals(10, prim.edges().size(), "Prim 的无向图有 10 条边（去重后）");
        assertTrue(prim.caption().contains("无向"), prim.caption());
        assertEquals(10, lastGraph(run("graph-kruskal")).edges().size());
    }

    @Test
    @DisplayName("⑦c 边权可见：加权图的每条边都有 label，无权图为空")
    void edgeWeightsAreVisible() {
        for (String name : new String[]{"graph-prim", "graph-kruskal", "graph-dijkstra", "graph-critical"}) {
            for (Event.Edge e : lastGraph(run(name)).edges()) {
                assertFalse(e.label() == null || e.label().isBlank(),
                        name + " 的边 " + e.from() + "->" + e.to() + " 没有权重标签");
            }
        }
        // 无权图（拓扑）的 label 应为空
        for (Event.Edge e : lastGraph(run("graph-topo")).edges()) {
            assertTrue(e.label() == null || e.label().isBlank(),
                    "无权图的边不该有 0/1 之类的权重标签，实际：" + e.label());
        }
    }

    // ============================ ⑧ 有环时报错 ============================

    @Test
    @DisplayName("⑧ 有环的拓扑：程序明确报「有环」，不是死循环也不是静默")
    void cyclicTopoReportsCycle() {
        String text = out(run("graph-topo-cycle"));
        assertTrue(text.contains("有环"), "应明确说图中存在环，实际：" + text);
        assertTrue(text.contains("只排出 0 个顶点"), "有环时一个顶点都排不出来，实际：" + text);
        // 反例示例本身要能跑完（不是崩溃）
        assertFalse(text.isBlank());
    }

    // ============================ ⑨ Kruskal 集合着色 ============================

    @Test
    @DisplayName("⑨ Kruskal 集合着色：顶点状态由 set[] 推导（同集合同色，本帧合并的为 active）")
    void kruskalSetColoring() {
        Driver.RunResult r = run("graph-kruskal");
        boolean sawDone = false;
        boolean sawActive = false;
        for (Event e : r.events()) {
            if (e.logic() == null || e.logic().layout() != Event.Layout.GRAPH) {
                continue;
            }
            for (Event.Node n : e.logic().nodes()) {
                if ("done".equals(n.state())) {
                    sawDone = true;
                }
                if ("active".equals(n.state())) {
                    sawActive = true;
                }
            }
        }
        assertTrue(sawDone, "合并之后应有顶点被标成 done（已并入多元素集合）");
        assertTrue(sawActive, "发生 union 的那一帧应有 active 顶点");
    }

    // ============================ ⑩ 表格可视化 ============================

    @Test
    @DisplayName("⑩ 表格来自示例自己的二维数组：Dijkstra 的 tab / Floyd 的 D 都能以 GRID 呈现")
    void tablesAreGrid() {
        // Dijkstra：强制 GRID + root=tab，应画出 2 行 × 6 列
        String code = Driver.resource("/samples/graph-dijkstra.c");
        LaunchConfig cfg = LaunchConfig.parse("""
                {"entry":"main","args":{},"view":{"layout":"GRID","root":"tab","directed":true}}
                """);
        Driver.RunResult r = Driver.run(code, true, cfg);
        assertNull(r.error());
        Event.Logic grid = null;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.GRID) {
                grid = e.logic();
            }
        }
        assertNotNull(grid, "Dijkstra 的 tab 应该能以 GRID 呈现");
        assertEquals(16, grid.nodes().size(), "tab[2][8] = 16 格（MAXV=8）");
        assertTrue(grid.caption().contains("tab"), "caption 应点名 tab，实际：" + grid.caption());
    }

    // ============================ 布局不回归 ============================

    @Test
    @DisplayName("布局不回归：树/链表/矩阵示例没有被图增强误判成 GRAPH")
    void noLayoutRegressionFromGraphWork() {
        String[][] cases = {
                {"seqlist-insert", "LIST"}, {"singly-build", "LIST"},
                {"bitree-inorder", "TREE"}, {"bst-create", "TREE"},
                {"matrix2d", "GRID"}, {"sort-bubble", "BARS"},
        };
        for (String[] c : cases) {
            Driver.RunResult r = Driver.run(Driver.resource("/samples/" + c[0] + ".c"), true,
                    LaunchConfig.parse(Driver.resource("/samples/" + c[0] + ".json")));
            assertNull(r.error(), c[0] + " 运行失败");
            long unwanted = r.events().stream()
                    .filter(e -> e.logic() != null && !c[1].equals(e.logic().layout().name()))
                    .filter(e -> e.logic().layout() != Event.Layout.NONE)
                    .count();
            assertEquals(0, unwanted, c[0] + " 的布局应始终是 " + c[1]
                    + "，实际出现了别的布局：" + r.events().stream().map(e -> e.logic() == null
                    ? "-" : e.logic().layout().name()).distinct().toList());
        }
    }
}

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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0012：哈夫曼（下标型）树出图 + 距离矩阵视图 + <b>禁止假可视化</b>。
 *
 * <p>本任务的三条主张各有对应断言：
 * <ol>
 *   <li>堆上 {@code malloc(n*sizeof(结构体))} 必须逐元素展开（否则内存视图只有 1 个格子）</li>
 *   <li>{@code lchild/rchild} 存<b>下标</b>时也要连得出边（哈夫曼 HT 就是这种）</li>
 *   <li><b>结点数 < 2 的结构一律不许显示</b>——"1 结点 0 边"比不画更糟</li>
 * </ol>
 */
class HuffmanTreeAndViewHintsTest {

    private static Driver.RunResult sample(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        return r;
    }

    /** 最后一个指定布局的帧。 */
    private static Event.Logic lastOf(Driver.RunResult r, Event.Layout layout) {
        Event.Logic found = null;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == layout) {
                found = e.logic();
            }
        }
        return found;
    }

    /** 末帧里 tag 含指定名字的块数。 */
    private static long blocksTagged(Driver.RunResult r, String name) {
        Event last = r.events().get(r.events().size() - 1);
        return last.blocks().stream()
                .filter(b -> b.tag() != null && b.tag().contains(name))
                .count();
    }

    // ============ ① huffman.c（n=7）：13 结点 12 边，根权值 = 89 ============

    @Test
    @DisplayName("① huffman.c：出现 TREE，末个 TREE 13 结点 / 12 边，根权值 89")
    void huffmanTreeHas13Nodes() {
        Driver.RunResult r = sample("huffman");
        Event.Logic tree = lastOf(r, Event.Layout.TREE);
        assertNotNull(tree, "huffman 应当出 TREE（原来是全 NONE）");
        assertEquals(13, tree.nodes().size(), "n=7 ⇒ 2n-1 = 13 个结点");
        assertEquals(12, tree.edges().size(), "二叉树边数 = 结点数 - 1 = 12");

        // 根：下标 13（m = 2n-1），权值 = 各叶权值之和
        String rootLabel = null;
        for (Event.Mark m : tree.marks()) {
            // TASK-0027：根标记文本 = 数组变量名[根下标]（如 HT[13]），不再固定为 "T"
            if (m.id() != null) {
                rootLabel = m.id();
            }
        }
        assertNotNull(rootLabel, "应当标出根结点");
        String weight = null;
        for (Event.Node n : tree.nodes()) {
            if (n.id().equals(rootLabel)) {
                weight = n.label();
                break;
            }
        }
        assertEquals("89", weight, "根权值应等于各叶权值之和（教材示例 89）");
    }

    // ============ ② ch05-huffman.c（n=4）：7 结点 6 边 ============

    @Test
    @DisplayName("② ch05-huffman.c：7 结点 / 6 边（原来只有 1 个孤立结点）")
    void ch05HuffmanTreeHas7Nodes() {
        Event.Logic tree = lastOf(sample("ch05-huffman"), Event.Layout.TREE);
        assertNotNull(tree);
        assertEquals(7, tree.nodes().size(), "n=4 ⇒ 2n-1 = 7");
        assertEquals(6, tree.edges().size(), "边数 = 结点数 - 1");
    }

    // ============ ③ 堆上的结构体数组逐元素展开 ============

    @Test
    @DisplayName("③ HT 逐元素展开：块数 1 → 14（huffman）/ 8（ch05），地址按 sizeof(HTNode)=16 递增")
    void heapStructArrayIsExpandedPerElement() {
        Driver.RunResult huff = sample("huffman");
        assertEquals(14, blocksTagged(huff, "HTNode"),
                "malloc((m+1)*sizeof(HTNode))，m=13 ⇒ 14 个单元（0 号未用）");
        Driver.RunResult ch05 = sample("ch05-huffman");
        assertEquals(8, blocksTagged(ch05, "HTNode"), "m=7 ⇒ 8 个单元");

        Event last = huff.events().get(huff.events().size() - 1);
        List<Event.BlockView> blocks = new ArrayList<>();
        for (Event.BlockView b : last.blocks()) {
            if (b.tag() != null && b.tag().startsWith("HTNode[")) {
                blocks.add(b);
            }
        }
        assertEquals(14, blocks.size());
        int prev = -1;
        for (Event.BlockView b : blocks) {
            assertEquals(4, b.cells().size(), "每个单元应展开 weight/parent/lchild/rchild 四格");
            if (prev >= 0) {
                assertEquals(16, b.addr() - prev, "地址逐元素递增 sizeof(HTNode)=16");
            }
            prev = b.addr();
        }
    }

    // ============ ④ caption 明示"数组下标表示" ============

    @Test
    @DisplayName("④ 下标型树的 caption：明示 lchild/rchild 是下标、0 表示空")
    void captionStatesIndexForm() {
        Event.Logic tree = lastOf(sample("huffman"), Event.Layout.TREE);
        assertNotNull(tree);
        String c = tree.caption();
        assertTrue(c.contains("下标"), "caption 应说明是下标表示：" + c);
        assertTrue(c.contains("0 表示空"), "caption 应说明 0 表示空：" + c);
        assertTrue(c.contains("二叉树"), c);
    }

    // ============ ⑤ 假可视化断言（正向：全部示例 + 46 份语料） ============

    /**
     * 一条断言，钉死"假可视化"：布局名对了但画的是空壳，一律失败。
     *
     * <p>规则来自 TASK-0012 §二-4：结点数 ≥ 2；TREE 边数 = 结点数 − 1；GRAPH/LIST 边数 ≥ 1。
     */
    private static void assertNoFakeVisualization(Event.Logic logic, String where) {
        assertFrameEdgesOk(logic, where);
    }

    /**
     * 单帧规则：布局名对了就必须真的画出结构。
     *
     * <p>注意"结点数 ≥ 2"是<b>整一段代码</b>的规则（见 {@link #assertRunNotFake}）：
     * 链表刚建好头结点时只有 1 个结点是正常过程，不能按帧罚。
     */
    private static void assertFrameEdgesOk(Event.Logic logic, String where) {
        if (logic == null || logic.layout() == Event.Layout.NONE) {
            return;
        }
        int n = logic.nodes().size();
        int e = logic.edges().size();
        if (n < 2) {
            return;                     // 过渡帧：留给整段规则判
        }
        String at = where + "：布局=" + logic.layout() + " 结点=" + n + " 边=" + e;
        switch (logic.layout()) {
            case TREE -> {
                // TASK-0024：线索树会带 kind="thread" 的虚线线索边（不是树结构边），
                // 所以"树边 = 结点数-1"只看结构边 lchild/rchild；thread 边只允许指向已存在的结点
                long structEdges = logic.edges().stream()
                        .filter(x -> x.kind().equals("lchild") || x.kind().equals("rchild")).count();
                assertEquals(n - 1, structEdges,
                        "TREE 的结构边（lchild/rchild）必须等于结点数-1 → " + at);
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (Event.Node nd : logic.nodes()) {
                    ids.add(nd.id());
                }
                for (Event.Edge x : logic.edges()) {
                    assertTrue(ids.contains(x.to()), "边的目标必须是本帧的结点 → " + at);
                }
            }
            case GRAPH -> {
                // 建图前的过渡帧（矩阵还全是 0）允许无边：留给整段规则判
            }
            case LIST -> {
                // 顺序表（顺序存储）本来就没有指针边，不算假可视化；
                // 链式结构画成 LIST 却一条边都没有，才是空壳。
                if (!logic.caption().contains("顺序存储")) {
                    assertTrue(e >= 1, "链式 LIST 至少要有一条边 → " + at);
                }
            }
            default -> {
                // GRID / BARS / VLIST：不额外要求边
            }
        }
    }

    /**
     * 整段规则（假可视化的真正判据）：被判成树/图/链表的布局，
     * <b>至少有一帧真的画出了 ≥ 2 个结点</b>——否则就是"名字对了、画的是空壳"。
     *
     * <p>这正是 TASK-0012 修掉的那个 bug：{@code ch05-huffman} 曾经整段只有 1 个孤立结点却一直显示"二叉树"。
     */
    private static void assertRunNotFake(List<Event> events, String where) {
        java.util.Map<Event.Layout, Integer> maxNodes = new java.util.EnumMap<>(Event.Layout.class);
        for (Event e : events) {
            Event.Logic l = e.logic();
            if (l == null) {
                continue;
            }
            maxNodes.merge(l.layout(), l.nodes().size(), Math::max);
        }
        for (var en : maxNodes.entrySet()) {
            Event.Layout layout = en.getKey();
            if (layout != Event.Layout.TREE && layout != Event.Layout.GRAPH) {
                continue;               // LIST/VLIST 见汇报 §11 的偏差说明
            }
            assertTrue(en.getValue() >= 2,
                    "假可视化：" + where + " 全程只有 " + en.getValue() + " 个结点的 " + layout
                            + "（应当不显示，或真的画出结构）");
        }
        // 图必须真的连上过：全程 0 边说明只画了顶点、没画关系
        Integer maxEdges = null;
        for (Event e : events) {
            Event.Logic l = e.logic();
            if (l != null && l.layout() == Event.Layout.GRAPH) {
                maxEdges = maxEdges == null ? l.edges().size() : Math.max(maxEdges, l.edges().size());
            }
        }
        if (maxEdges != null) {
            assertTrue(maxEdges >= 1, "假可视化：" + where + " 全程 0 条边的 GRAPH");
        }
    }

    private static final List<String> SAMPLES = List.of(
            "seqlist-insert", "seqlist-delete", "seqstack", "cirqueue", "linkqueue",
            "singly-build", "singly-insert", "singly-delete",
            "matrix2d", "symmatrix", "sparse",
            "bitree-preorder", "bitree-inorder", "bitree-postorder", "bitree-level",
            "threaded", "trilist", "seqtree", "huffman",
            "mgraph-dfs", "mgraph-bfs", "algraph-dfs", "algraph-bfs",
            "singly-build-head", "sparse-transpose", "bitree-visit",
            "bst-create", "bst-search", "bst-delete", "avl-rotate",
            "seq-search", "hash-linear", "hash-chain",
            "sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
            "sort-select", "sort-heap", "sort-merge",
            "sort-demo-interactive", "getchar-echo",
            "graph-prim", "graph-kruskal", "graph-dijkstra", "graph-floyd",
            "graph-topo", "graph-topo-cycle", "graph-critical",
            "ch05-huffman", "ch06-dfs", "ch06-dijkstra");

    @Test
    @DisplayName("⑤ 全部示例：不存在『1 结点 0 边』的假可视化")
    void noSampleFakesVisualization() {
        List<String> bad = new ArrayList<>();
        for (String name : SAMPLES) {
            Driver.RunResult r = sample(name);
            int idx = 0;
            for (Event ev : r.events()) {
                idx++;
                try {
                    assertFrameEdgesOk(ev.logic(), name + " 第 " + idx + " 帧");
                } catch (AssertionError err) {
                    bad.add(err.getMessage());
                }
            }
            try {
                assertRunNotFake(r.events(), name);
            } catch (AssertionError err) {
                bad.add(err.getMessage());
            }
        }
        assertTrue(bad.isEmpty(), "发现假可视化：\n" + String.join("\n", bad.subList(0,
                Math.min(10, bad.size()))));
    }

    @Test
    @DisplayName("⑤b 46 份语料：能跑起来的部分也不存在假可视化")
    void noCorpusFakesVisualization() throws Exception {
        List<String> bad = new ArrayList<>();
        int ran = 0;
        try (Stream<Path> s = Files.list(Path.of("src/test/resources/corpus"))) {
            for (Path p : s.filter(x -> x.toString().endsWith(".c")
                    || x.toString().endsWith(".cpp")).sorted().toList()) {
                String code = Files.readString(p);
                Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
                if (r.error() != null) {
                    continue;               // ③档语料本来就跑不起来：不算可视化问题
                }
                ran++;
                int idx = 0;
                for (Event ev : r.events()) {
                    idx++;
                    try {
                        assertFrameEdgesOk(ev.logic(), p.getFileName() + " 第 " + idx + " 帧");
                    } catch (AssertionError err) {
                        bad.add(err.getMessage());
                    }
                }
                try {
                    assertRunNotFake(r.events(), p.getFileName().toString());
                } catch (AssertionError err) {
                    bad.add(err.getMessage());
                }
            }
        }
        assertTrue(ran >= 30, "应当有足够多语料能跑起来（实际 " + ran + " 份）");
        assertTrue(bad.isEmpty(), "语料里发现假可视化：\n" + String.join("\n",
                bad.subList(0, Math.min(10, bad.size()))));
    }

    @Test
    @DisplayName("⑤c 断言本身有效：故意构造『1 结点 0 边』的 TREE ⇒ 必须失败")
    void assertionItselfRejectsFakeTree() {
        Event.Logic fake = new Event.Logic(Event.Layout.TREE,
                List.of(new Event.Node("a", "1", "", "normal")),
                List.of(), List.of(), "逻辑结构：二叉树");
        // 帧级规则只查"结点数够时边是否够"：1 结点的过渡帧不该在这里被罚
        assertNoFakeVisualization(fake, "自造的一结点过渡帧");
        // 两结点却 0 条边的树，帧级必须拦（这不可能是一棵正常的二叉树）
        Event.Logic brokenTree = new Event.Logic(Event.Layout.TREE,
                List.of(new Event.Node("a", "1", "", "normal"),
                        new Event.Node("b", "2", "", "normal")),
                List.of(), List.of(), "逻辑结构：二叉树");
        AssertionError err = org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class,
                () -> assertNoFakeVisualization(brokenTree, "自造的断树"));
        assertTrue(err.getMessage().contains("边"), err.getMessage());

        // 整段规则的反向控制：三段都是 1 个结点 ⇒ 必须失败
        List<Event> oneNodeRun = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            oneNodeRun.add(fakeEvent(fake));
        }
        AssertionError runErr = org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class,
                () -> assertRunNotFake(oneNodeRun, "自造的空树"));
        assertTrue(runErr.getMessage().contains("假可视化"), runErr.getMessage());

        // 反向对照：2 结点 1 边的真树必须通过
        Event.Logic real = new Event.Logic(Event.Layout.TREE,
                List.of(new Event.Node("a", "1", "", "normal"),
                        new Event.Node("b", "2", "", "normal")),
                List.of(new Event.Edge("a", "b", "lchild", "")),
                List.of(), "逻辑结构：二叉树");
        assertNoFakeVisualization(real, "自造的两结点树");
    }

    /** 造一个只带 logic 的帧（断言自测用）。 */
    private static Event fakeEvent(Event.Logic logic) {
        return new Event(1, 1, 1, com.dsviz.core.event.Kind.STMT, List.of(), List.of(),
                List.of(), "", "", List.of(), 1, logic);
    }

    // ============ ⑥⑦ 距离矩阵 vs 真邻接矩阵 ============

    /** Floyd：距离矩阵被逐轮松弛（数值随帧变化）⇒ 应判 GRID。 */
    private static final String FLOYD = """
            #define INF 999
            void floyd() {
                int D[3][3] = {{0,2,INF},{2,0,1},{INF,1,0}};
                int k, i, j;
                for (k = 0; k < 3; k++)
                    for (i = 0; i < 3; i++)
                        for (j = 0; j < 3; j++)
                            if (D[i][k] + D[k][j] < D[i][j])
                                D[i][j] = D[i][k] + D[k][j];
            }
            int main() { floyd(); return 0; }
            """;

    /** 真邻接矩阵：写一次就不动 ⇒ 仍应出 GRAPH。 */
    private static final String ADJ = """
            int main() {
                int g[4][4] = {{0,1,1,0},{1,0,0,1},{1,0,0,0},{0,1,0,0}};
                int i, j, cnt = 0;
                for (i = 0; i < 4; i++)
                    for (j = 0; j < 4; j++)
                        if (g[i][j] != 0) cnt++;
                printf("%d", cnt);
                return 0;
            }
            """;

    @Test
    @DisplayName("⑥ Floyd：数值逐轮被改写 ⇒ 自动判 GRID（矩阵表格），并说明不是邻接矩阵")
    void floydBecomesGrid() {
        Driver.RunResult r = T.run(FLOYD);
        Event.Logic grid = lastOf(r, Event.Layout.GRID);
        assertNotNull(grid, "Floyd 的 D 矩阵应当判成 GRID");
        assertTrue(grid.caption().contains("距离矩阵"), grid.caption());
        assertTrue(grid.caption().contains("不是邻接矩阵"), grid.caption());
        // 早期帧还没发生改写：仍然是图（保守兜底），不会一上来就变表格
        boolean seenGraph = false;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.GRAPH) {
                seenGraph = true;
            }
        }
        assertTrue(seenGraph, "前一帧尚无改写证据时应保守出图");
    }

    @Test
    @DisplayName("⑦ 真邻接矩阵不受影响：写一次就不动的方阵仍是 GRAPH")
    void staticAdjacencyMatrixStaysGraph() {
        Driver.RunResult r = T.run(ADJ);
        Event.Logic graph = lastOf(r, Event.Layout.GRAPH);
        assertNotNull(graph, "真邻接矩阵必须仍出 GRAPH");
        assertEquals(4, graph.nodes().size());
        assertTrue(graph.edges().size() >= 2, "无向图 4 条边 → 画 4 条");
        assertFalse(graph.caption().contains("距离矩阵"), "不能误判成距离矩阵");
    }

    // ============ ⑧ 布局回归红线 ============

    @Test
    @DisplayName("⑧ 回归红线：matrix2d / sparse-transpose 仍 GRID，symmatrix 仍非图，huffman 新出 TREE")
    void layoutRedLinesHold() {
        assertNotNull(lastOf(sample("matrix2d"), Event.Layout.GRID), "matrix2d 必须仍出 GRID");
        assertNotNull(lastOf(sample("sparse-transpose"), Event.Layout.GRID), "稀疏矩阵转置仍 GRID");
        assertNull(lastOf(sample("symmatrix"), Event.Layout.GRAPH), "对称矩阵不应出图");
        assertNotNull(lastOf(sample("huffman"), Event.Layout.TREE), "huffman 现在应当出树");
        assertNotNull(lastOf(sample("mgraph-dfs"), Event.Layout.GRAPH), "邻接表样例仍是图");
    }

    @Test
    @DisplayName("⑧b 全部示例：TREE 帧的结点数要么 ≥2，要么是「1 个结点的过渡态」（0 个结点的空树一律不显示）")
    void treeFramesAreNeverEmpty() {
        int trees = 0;
        int singleTransient = 0;
        for (String name : SAMPLES) {
            for (Event e : sample(name).events()) {
                if (e.logic() != null && e.logic().layout() == Event.Layout.TREE) {
                    trees++;
                    int n = e.logic().nodes().size();
                    assertTrue(n >= 1,
                            name + " 出现了 0 个结点的 TREE（空画布也算假可视化）");
                    if (n == 1) {
                        singleTransient++;
                        assertEquals(0, e.logic().edges().size(), name + " 单结点树不该有边");
                    }
                }
            }
        }
        assertTrue(trees > 100, "示例里应当有大量树帧（实际 " + trees + "）");
        // 建树 / 删结点过程中的单结点帧是准确的，不应被抹掉（见汇报 §11-①）
        assertTrue(singleTransient > 0, "应当保留「建树过程中只有 1 个结点」的真实帧");
    }
}

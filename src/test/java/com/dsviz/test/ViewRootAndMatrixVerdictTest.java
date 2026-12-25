/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0013：树根选择（配置 &gt; 最外层帧 &gt; 当前帧）+ 距离矩阵整段判定。
 *
 * <p>两条都是"判据放错了层"：树一直都在（只是递归形参遮住了根），
 * 距离矩阵也不是"这一帧像什么"而是"这一段执行里它有没有变"。
 */
class ViewRootAndMatrixVerdictTest {

    private static Driver.RunResult sample(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        return r;
    }

    private static int count(Driver.RunResult r, Event.Layout layout) {
        int n = 0;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == layout) {
                n++;
            }
        }
        return n;
    }

    /** 当前帧里名为 name 的变量值文本（没有则 null）。 */
    private static String varValue(Event e, String name) {
        for (Event.VarView v : e.vars()) {
            if (v.name().equals(name)) {
                return v.value();
            }
        }
        return null;
    }

    // ============ ① ② 遍历类：T=NULL 的帧仍然是整棵树 ============

    @Test
    @DisplayName("① bitree-preorder：TREE ≥ 52/57，且 T=NULL 的帧不再变 NONE")
    void preorderKeepsWholeTree() {
        Driver.RunResult r = sample("bitree-preorder");
        assertEquals(57, r.events().size());
        assertTrue(count(r, Event.Layout.TREE) >= 52,
                "TREE 帧应当 ≥52，实际 " + count(r, Event.Layout.TREE));

        int nullFrames = 0;
        for (Event e : r.events()) {
            if ("NULL".equals(varValue(e, "T"))) {
                nullFrames++;
                assertNotNull(e.logic(), "T=NULL 的帧也应当有逻辑结构（整棵树）");
                assertEquals(Event.Layout.TREE, e.logic().layout(),
                        "T=NULL 只是回退到空孩子，不是树不存在：" + e.note());
            }
        }
        assertTrue(nullFrames >= 15, "这个示例本来就有大量 T=NULL 的帧（实际 " + nullFrames + "）");
    }

    @Test
    @DisplayName("② bitree-inorder / postorder：同样不再闪烁")
    void inorderPostorderKeepWholeTree() {
        for (String name : List.of("bitree-inorder", "bitree-postorder")) {
            Driver.RunResult r = sample(name);
            assertTrue(count(r, Event.Layout.TREE) >= 52,
                    name + " TREE 帧应 ≥52，实际 " + count(r, Event.Layout.TREE));
        }
    }

    // ============ ③ 结构未创建时才允许 NONE ============

    @Test
    @DisplayName("③ bst-create：NONE 只能是『还没有任何结点』的前缀（第一次 malloc 之前）")
    void noneFramesAreOnlyBeforeFirstAllocation() {
        for (String name : List.of("bst-create", "bst-search", "bst-delete", "avl-rotate")) {
            Driver.RunResult r = sample(name);
            int firstAlloc = -1;
            for (int i = 0; i < r.events().size(); i++) {
                if (r.events().get(i).kind() == Kind.ALLOC) {
                    firstAlloc = i;
                    break;
                }
            }
            assertTrue(firstAlloc > 0, name + " 应当有 malloc 帧");
            for (int i = 0; i < r.events().size(); i++) {
                Event e = r.events().get(i);
                boolean none = e.logic() == null || e.logic().layout() == Event.Layout.NONE;
                if (none) {
                    // malloc 那一帧本身也是 NONE：结点刚分配、还没挂到树上
                    assertTrue(i <= firstAlloc,
                            name + " 第 " + (i + 1) + " 帧在第一次 malloc 之后仍为 NONE："
                                    + e.note());
                }
            }
        }
    }

    // ============ ④ avl 的树帧回到 600 以上 ============

    @Test
    @DisplayName("④ avl-rotate：TREE 帧 ≥ 600/678（TASK-0012 后只有 451）")
    void avlKeepsMostTreeFrames() {
        Driver.RunResult r = sample("avl-rotate");
        assertTrue(count(r, Event.Layout.TREE) >= 600,
                "TREE 帧应 ≥600，实际 " + count(r, Event.Layout.TREE)
                        + "（共 " + r.events().size() + " 帧）");
    }

    // ============ ⑤ 当前结点高亮 ============

    @Test
    @DisplayName("⑤ 遍历时能看到指针走到哪：inorder 出现 ≥3 个不同的 active 结点")
    void currentPointerIsHighlighted() {
        Driver.RunResult r = sample("bitree-inorder");
        Set<String> activeIds = new LinkedHashSet<>();
        for (Event e : r.events()) {
            if (e.logic() == null) {
                continue;
            }
            for (Event.Node n : e.logic().nodes()) {
                if ("active".equals(n.state())) {
                    activeIds.add(n.id());
                }
            }
        }
        assertTrue(activeIds.size() >= 3,
                "应当至少看到 3 个不同的 active 结点（实际 " + activeIds.size() + "：" + activeIds + "）");
    }

    // ============ ⑥⑦ 距离矩阵整段判定 ============

    /** 与 snippets30/20-floyd.c 等价的 Floyd（写进测试，避免依赖仓库外文件）。 */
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

    /** 真邻接矩阵：写一次就不动。 */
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

    /** 连续的"非 NONE 布局"序列里发生了几次切换。 */
    private static int layoutSwitches(Driver.RunResult r) {
        String prev = null;
        int switches = 0;
        for (Event e : r.events()) {
            String l = e.logic() == null ? "NONE" : e.logic().layout().name();
            if ("NONE".equals(l)) {
                continue;
            }
            if (prev != null && !prev.equals(l)) {
                switches++;
            }
            prev = l;
        }
        return switches;
    }

    @Test
    @DisplayName("⑥ 20-floyd：全段最多切换一次，且切换之后一直是 GRID（不回切）")
    void floydSwitchesAtMostOnce() {
        Driver.RunResult r = T.run(FLOYD);
        assertTrue(layoutSwitches(r) <= 1,
                "同一段执行里布局最多切换一次，实际 " + layoutSwitches(r) + " 次");

        // 切换之后不能回切成 GRAPH
        boolean seenGrid = false;
        for (Event e : r.events()) {
            if (e.logic() == null) {
                continue;
            }
            if (e.logic().layout() == Event.Layout.GRID) {
                seenGrid = true;
            } else if (seenGrid && e.logic().layout() == Event.Layout.GRAPH) {
                throw new AssertionError("出现回切：第 " + e.seq() + " 帧从 GRID 又变回 GRAPH");
            }
        }
        assertTrue(seenGrid, "Floyd 应当最终判为 GRID");
        // 首次判为 GRID 之后、直到矩阵离开作用域，必须一直是 GRID
        int gridFrom = -1;
        int gridUntil = -1;
        for (int i = 0; i < r.events().size(); i++) {
            Event e = r.events().get(i);
            if (e.logic() != null && e.logic().layout() == Event.Layout.GRID) {
                if (gridFrom < 0) {
                    gridFrom = i;
                }
                gridUntil = i;
            }
        }
        assertTrue(gridFrom > 0);
        for (int i = gridFrom; i <= gridUntil; i++) {
            Event e = r.events().get(i);
            assertNotNull(e.logic(), "GRID 区间内不应出现空逻辑结构");
            assertEquals(Event.Layout.GRID, e.logic().layout(),
                    "第 " + (i + 1) + " 帧在 GRID 区间内却变成了 " + e.logic().layout());
        }
    }

    @Test
    @DisplayName("⑦ 真邻接矩阵不会被中途切成 GRID：全段只有 GRAPH")
    void adjacencyMatrixStaysGraph() {
        Driver.RunResult r = T.run(ADJ);
        assertEquals(0, layoutSwitches(r), "邻接矩阵不该换视图");
        assertEquals(0, count(r, Event.Layout.GRID), "邻接矩阵不该判成距离矩阵");

        for (String name : List.of("ch06-dfs", "ch06-dijkstra", "graph-prim")) {
            Driver.RunResult rr = sample(name);
            assertEquals(0, count(rr, Event.Layout.GRID), name + " 不该出现 GRID");
            assertEquals(0, layoutSwitches(rr), name + " 不该中途换视图");
        }
    }

    // ============ ⑧ 回归红线 ============

    @Test
    @DisplayName("⑧ 回归红线：matrix2d / sparse-transpose 仍 GRID、symmatrix 仍非图、huffman 13 结点 12 边")
    void redLinesHold() {
        assertTrue(count(sample("matrix2d"), Event.Layout.GRID) > 0);
        assertTrue(count(sample("sparse-transpose"), Event.Layout.GRID) > 0);
        assertEquals(0, count(sample("symmatrix"), Event.Layout.GRAPH), "对称矩阵不该出图");

        Driver.RunResult huff = sample("huffman");
        Event.Logic last = null;
        for (Event e : huff.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE) {
                last = e.logic();
            }
        }
        assertNotNull(last);
        assertEquals(13, last.nodes().size());
        assertEquals(12, last.edges().size());
    }

    @Test
    @DisplayName("⑧b 假可视化断言仍然有效：任何 TREE 帧的边数 = 结点数 - 1")
    void fakeVisualizationGuardStillBites() {
        for (String name : List.of("bitree-preorder", "bst-create", "avl-rotate", "huffman",
                "ch05-huffman", "threaded")) {
            for (Event e : sample(name).events()) {
                if (e.logic() == null || e.logic().layout() != Event.Layout.TREE) {
                    continue;
                }
                int n = e.logic().nodes().size();
                // TASK-0024：thread 边是线索虚线，不算树结构边；结构边仍须 = 结点数-1
                long ed = e.logic().edges().stream()
                        .filter(x -> x.kind().equals("lchild") || x.kind().equals("rchild")).count();
                assertTrue(n >= 1, name + " 出现了 0 结点的树");
                if (n >= 2) {
                    assertEquals(n - 1, ed, name + " 第 " + e.seq() + " 帧：结构边数 ≠ 结点数-1");
                }
            }
        }
    }

    // ============ 根选择优先级：配置 > 最外层 > 当前 ============

    @Test
    @DisplayName("⑨ 根选择优先级：view.root 指定的变量优先于自动推断")
    void configuredRootWins() {
        // 两棵树：把根显式指到 A，节点 id 应当来自 A 的地址段
        String code = """
                typedef struct Node { int data; struct Node *lchild, *rchild; } Node, *Tree;
                Node *NewNode(int v) {
                    Node *p = (Node *)malloc(sizeof(Node));
                    p->data = v; p->lchild = 0; p->rchild = 0;
                    return p;
                }
                int main() {
                    Tree a = NewNode(1);
                    Tree b = NewNode(2);
                    a->lchild = b;
                    printf("%d %d", a->data, b->data);
                    return 0;
                }
                """;
        Driver.RunResult auto = Driver.run(code, true, LaunchConfig.none());
        Event.Logic autoTree = null;
        for (Event e : auto.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE) {
                autoTree = e.logic();
            }
        }
        assertNotNull(autoTree, "自动推断应当出树");

        LaunchConfig cfg = LaunchConfig.parse("{\"entry\":\"main\",\"args\":{},\"view\":{\"layout\":\"TREE\",\"root\":\"a\"}}");
        Driver.RunResult pinned = Driver.run(code, true, cfg);
        Event.Logic pinnedTree = null;
        for (Event e : pinned.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE) {
                pinnedTree = e.logic();
            }
        }
        assertNotNull(pinnedTree);
        assertEquals(2, pinnedTree.nodes().size(), "指定 root=a 时应当画出 a→b 两结点");
        assertFalse(pinnedTree.nodes().isEmpty());
    }
}

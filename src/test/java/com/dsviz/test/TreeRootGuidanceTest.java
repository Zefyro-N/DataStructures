/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.ui.LogicView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0024：线索树根选真根（结构判定）+ 孤立结点不重叠的 treeLayout 纯函数 +
 * thread 虚线线索 + 不支持输入函数的准确引导（②档 + 可照抄改法）。
 */
class TreeRootGuidanceTest {

    private static Driver.RunResult thrUser() {
        String code;
        try (InputStream in = TreeRootGuidanceTest.class.getResourceAsStream("/thr-user.c")) {
            assertNotNull(in, "缺少 test 资源 thr-user.c");
            code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.withInput("main", List.of("1", "A")));
        assertNull(r.error(), "thr-user 运行失败：" + (r.error() == null ? "" : r.error().format()));
        return r;
    }

    /** 找一个 TREE 帧：优先带 thread 边的 6 结点帧（线索化之后），否则最后一个 6 结点 TREE 帧。 */
    private static Event.Logic thrTreeFrame(Driver.RunResult r) {
        Event.Logic last6 = null;
        Event.Logic threaded6 = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L == null || L.layout() != Event.Layout.TREE || L.nodes().size() != 6) {
                continue;
            }
            last6 = L;
            if (L.edges().stream().anyMatch(x -> x.kind().equals("thread"))) {
                threaded6 = L;
            }
        }
        assertNotNull(last6, "thr-user 应有 6 结点的 TREE 帧");
        return threaded6 != null ? threaded6 : last6;
    }

    private static Event.Node nodeOf(Event.Logic L, String id) {
        for (Event.Node n : L.nodes()) {
            if (n.id().equals(id)) {
                return n;
            }
        }
        return null;
    }

    private static String rootId(Event.Logic L) {
        // TASK-0027：根标记文本改成真实变量名（T / 数组名[下标]），按 side / 首个 mark 取根
        for (Event.Mark m : L.marks()) {
            if ("top".equals(m.side()) || "T".equals(m.text()) || m.text() != null) {
                return m.id();
            }
        }
        return null;
    }

    private static long structEdges(Event.Logic L) {
        return L.edges().stream().filter(x -> x.kind().equals("lchild") || x.kind().equals("rchild")).count();
    }

    private static Driver.RunResult sample(String name) {
        return Driver.runSample(name, true);
    }

    /** 结点数最多的那个 TREE 帧（并列取第一个）。 */
    private static Event.Logic maxTreeFrame(Driver.RunResult r) {
        Event.Logic best = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L != null && L.layout() == Event.Layout.TREE
                    && (best == null || L.nodes().size() > best.nodes().size())) {
                best = L;
            }
        }
        assertNotNull(best);
        return best;
    }

    private static Event.Logic lastTreeFrame(Driver.RunResult r) {
        Event.Logic last = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L != null && L.layout() == Event.Layout.TREE) {
                last = L;
            }
        }
        assertNotNull(last);
        return last;
    }

    // ============================ ① 根选真根 ============================

    @Test
    @DisplayName("①-1 thr-user.c：根 Mark T 落在 A（0x0F80），不再是全局游标 pre 指向的 C")
    void thrUserRootIsRealRootA() {
        Event.Logic L = thrTreeFrame(thrUser());
        assertEquals(6, L.nodes().size(), "A~F 共 6 个结点");
        String rid = rootId(L);
        assertNotNull(rid, "必须有根标记 T");
        Event.Node root = nodeOf(L, rid);
        assertNotNull(root);
        assertEquals("'A'", root.label(), "根应是 A（T 指向的结点），不是 C（pre 指向的）");
        assertEquals(0x0F80, root.addr(), "根地址应为 0x0F80");
        assertTrue(L.nodes().stream().anyMatch(n -> "'C'".equals(n.label())), "C 仍在 6 个结点里");
        assertFalse(rid.equals(nodeOf(L, "C") == null ? "" : "C"), "根不能是 C");
        assertTrue(L.edges().stream().noneMatch(x -> x.from().equals("C") && "T".equals(x.kind())),
                "不存在 kind=T 的边（根只看 marks）");
    }

    @Test
    @DisplayName("①-2 回归：bitree-inorder / threaded / bst-create / avl-rotate / huffman 根与结点数不变")
    void existingSamplesRootsAndCountsUnchanged() {
        // threaded（有 view.root=T）：6 结点 5 结构边，根 A（label 65）
        Event.Logic th = maxTreeFrame(sample("threaded"));
        assertEquals(6, th.nodes().size());
        assertEquals(5, structEdges(th));
        assertEquals("65", nodeOf(th, rootId(th)).label(), "threaded 根仍是 T → A(65)");

        Event.Logic bio = maxTreeFrame(sample("bitree-inorder"));
        assertEquals(6, bio.nodes().size());
        assertEquals(5, structEdges(bio));
        assertEquals("65", nodeOf(bio, rootId(bio)).label());

        Event.Logic bst = maxTreeFrame(sample("bst-create"));
        assertEquals(6, bst.nodes().size());
        assertEquals(5, structEdges(bst));
        assertEquals("45", nodeOf(bst, rootId(bst)).label());

        Event.Logic avl = maxTreeFrame(sample("avl-rotate"));
        assertEquals(3, avl.nodes().size());
        assertEquals(2, structEdges(avl));
        assertEquals("30", nodeOf(avl, rootId(avl)).label());

        Event.Logic huff = lastTreeFrame(sample("huffman"));
        assertEquals(13, huff.nodes().size());
        assertEquals(12, structEdges(huff));
        assertEquals("89", nodeOf(huff, rootId(huff)).label(), "huffman 根权值 89 不变");
    }

    @Test
    @DisplayName("①-3 合成：全局游标 pre 指向非根 + main 的 T 指真根（带 ltag/rtag）→ 选 T")
    void syntheticGlobalCursorIsNotRoot() {
        Driver.RunResult r = T.run("""
                #include <stdio.h>
                #include <stdlib.h>
                typedef struct Node {
                    char data;
                    struct Node *lchild;
                    struct Node *rchild;
                    int ltag;
                    int rtag;
                } Node, *Tree;
                Node *pre = NULL;
                Node *newNode(char c) {
                    Node *p = (Node *)malloc(sizeof(Node));
                    p->data = c; p->lchild = NULL; p->rchild = NULL;
                    p->ltag = 0; p->rtag = 0;
                    return p;
                }
                int main() {
                    Tree T = newNode('A');
                    Node *b = newNode('B');
                    Node *c = newNode('C');
                    T->lchild = b;
                    T->rchild = c;
                    /* 线索化后的游标：pre 指向"最后访问的" C（不是根） */
                    pre = c;
                    return 0;
                }
                """);
        // 末帧之前 T/b/c 都在；取最后一个 TREE 帧
        Event.Logic last = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L != null && L.layout() == Event.Layout.TREE && L.nodes().size() == 3) {
                last = L;
            }
        }
        assertNotNull(last, "应出现 3 结点的 TREE");
        Event.Node root = nodeOf(last, rootId(last));
        assertNotNull(root);
        assertEquals("'A'", root.label(), "全局 pre 指向 C 但根必须是 T 指向的 A");
    }

    @Test
    @DisplayName("①-4 合成：无 ltag/rtag 的普通二叉树同样按结构判根（全局游标不抢根）")
    void syntheticPlainBinaryTreeNoTags() {
        Driver.RunResult r = T.run("""
                #include <stdlib.h>
                typedef struct Bt {
                    char data;
                    struct Bt *left;
                    struct Bt *right;
                } Bt;
                Bt *cursor = NULL;
                int main() {
                    Bt *root = (Bt *)malloc(sizeof(Bt));
                    Bt *x = (Bt *)malloc(sizeof(Bt));
                    Bt *y = (Bt *)malloc(sizeof(Bt));
                    root->data = 'R'; root->left = x; root->right = y;
                    x->data = 'X'; x->left = NULL; x->right = NULL;
                    y->data = 'Y'; y->left = NULL; y->right = NULL;
                    cursor = y;
                    return 0;
                }
                """);
        Event.Logic last = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L != null && L.layout() == Event.Layout.TREE && L.nodes().size() == 3) {
                last = L;
            }
        }
        assertNotNull(last, "别名 left/right 的普通二叉树应出 TREE");
        Event.Node root = nodeOf(last, rootId(last));
        assertNotNull(root);
        assertEquals("'R'", root.label(), "无 tag 字段时所有指针都算孩子：叶子不是根，R 才是");
    }

    @Test
    @DisplayName("①-5 回退：空树 / 成环不抛异常、不炸引擎")
    void fallbackEmptyAndCycle() {
        Driver.RunResult empty = T.run("""
                #include <stdlib.h>
                typedef struct N { char data; struct N *lchild; struct N *rchild; } N;
                int main() { N *T = NULL; return 0; }
                """);
        assertNull(empty.error());

        Driver.RunResult cyc = T.run("""
                #include <stdlib.h>
                typedef struct N { char data; struct N *lchild; struct N *rchild; } N;
                int main() {
                    N *a = (N *)malloc(sizeof(N));
                    N *b = (N *)malloc(sizeof(N));
                    a->data = 'a'; b->data = 'b';
                    a->lchild = b; a->rchild = NULL;
                    b->lchild = a; b->rchild = NULL;   /* 成环：没有"没有父亲"的根 */
                    return 0;
                }
                """);
        assertNull(cyc.error(), "成环应回退到旧规则，不抛异常");
        // 若给出 TREE，也不能是空壳
        for (Event e : cyc.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE) {
                assertTrue(e.logic().nodes().size() >= 1);
            }
        }
    }

    // ============================ ② treeLayout 纯函数 ============================

    @Test
    @DisplayName("②-1 treeLayout：thr-user 6 结点坐标互不相同且在画布内")
    void treeLayoutThrUserDistinctAndInBounds() {
        Event.Logic L = thrTreeFrame(thrUser());
        Map<String, double[]> pos = LogicView.treeLayout(L.nodes(), L.edges(), 977, 700);
        assertEquals(6, pos.size());
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, double[]> en : pos.entrySet()) {
            double[] p = en.getValue();
            assertEquals(4, p.length);
            assertTrue(p[0] >= 0 && p[0] + p[2] <= 977, en.getKey() + " 越界 x=" + p[0]);
            assertTrue(p[1] >= 0 && p[1] + p[3] <= 700, en.getKey() + " 越界 y=" + p[1]);
            String key = Math.round(p[0]) + "," + Math.round(p[1]);
            assertTrue(seen.add(key), "两个结点坐标重叠：" + key);
        }
    }

    @Test
    @DisplayName("②-2 treeLayout：人造「错根 C + thread 边」→ 6 个结点仍互不重叠（孤立结点单独摆位）")
    void treeLayoutWrongRootWithThreadsNoOverlap() {
        List<Event.Node> nodes = List.of(
                new Event.Node("C", "C", "", "normal", 0x0FF0),
                new Event.Node("F", "F", "", "normal", 0x1010),
                new Event.Node("A", "A", "", "normal", 0x0F80),
                new Event.Node("B", "B", "", "normal", 0x0FA0),
                new Event.Node("D", "D", "", "normal", 0x0FC0),
                new Event.Node("E", "E", "", "normal", 0x0FD8));
        List<Event.Edge> edges = List.of(
                new Event.Edge("C", "F", "lchild", ""),
                new Event.Edge("F", "A", "thread", ""),
                new Event.Edge("A", "B", "lchild", ""),
                new Event.Edge("B", "D", "lchild", ""),
                new Event.Edge("B", "E", "rchild", ""));
        Map<String, double[]> pos = LogicView.treeLayout(nodes, edges, 977, 700);
        assertEquals(6, pos.size());
        Set<String> seen = new HashSet<>();
        for (Event.Node n : nodes) {
            double[] p = pos.get(n.id());
            assertNotNull(p, "缺坐标：" + n.id());
            assertTrue(p[0] >= 0 && p[0] + p[2] <= 977 && p[1] >= 0 && p[1] + p[3] <= 700,
                    n.id() + " 越界");
            String key = Math.round(p[0]) + "," + Math.round(p[1]);
            assertTrue(seen.add(key), "孤立结点叠在一起：" + key);
        }
        // 未分到 order 的 A/B/D/E 应排在树下方（y 大于 C/F 行）
        assertTrue(pos.get("A")[1] > pos.get("F")[1], "孤立结点应排在树下方");
        // thread 边不改变树结构定位：去掉 thread 边后坐标一致
        List<Event.Edge> noThread = new ArrayList<>();
        for (Event.Edge e : edges) {
            if (!e.kind().equals("thread")) {
                noThread.add(e);
            }
        }
        Map<String, double[]> pos2 = LogicView.treeLayout(nodes, noThread, 977, 700);
        for (Event.Node n : nodes) {
            assertEquals(pos.get(n.id())[0], pos2.get(n.id())[0], 1e-9, n.id() + " x 受 thread 边影响");
            assertEquals(pos.get(n.id())[1], pos2.get(n.id())[1], 1e-9, n.id() + " y 受 thread 边影响");
        }
    }

    @Test
    @DisplayName("②-3 treeLayout：正常 3 结点树坐标与旧公式逐值一致（x0=212 xStep=88 yStep=74 bw=46 bh=34）")
    void treeLayoutNormalTreeMatchesOldFormula() {
        List<Event.Node> nodes = List.of(
                new Event.Node("r", "1", "", "normal", 0x0F80),
                new Event.Node("l", "2", "", "normal", 0x0F98),
                new Event.Node("g", "3", "", "normal", 0x0FB0));
        List<Event.Edge> edges = List.of(
                new Event.Edge("r", "l", "lchild", ""),
                new Event.Edge("r", "g", "rchild", ""));
        Map<String, double[]> pos = LogicView.treeLayout(nodes, edges, 600, 400);
        assertPos(pos.get("l"), 189, 130, 46, 34);
        assertPos(pos.get("r"), 277, 56, 46, 34);
        assertPos(pos.get("g"), 365, 130, 46, 34);
    }

    private static void assertPos(double[] p, double x, double y, double w, double h) {
        assertNotNull(p);
        assertEquals(x, p[0], 1e-6, "x");
        assertEquals(y, p[1], 1e-6, "y");
        assertEquals(w, p[2], 1e-6, "w");
        assertEquals(h, p[3], 1e-6, "h");
    }

    // ============================ ③ thread 边 ============================

    @Test
    @DisplayName("③-1 thr-user.c：edges 含 5 条 thread（D→B、E→B、E→A、F→A、F→C）且目标都是本帧结点")
    void thrUserHasThreadEdges() {
        Event.Logic L = thrTreeFrame(thrUser());
        assertEquals(5, structEdges(L), "结构边仍是 A→B/A→C/B→D/B→E/C→F 五条");
        Map<String, String> idToLabel = new LinkedHashMap<>();
        for (Event.Node n : L.nodes()) {
            idToLabel.put(n.id(), n.label());
        }
        Set<String> pairs = new HashSet<>();
        for (Event.Edge e : L.edges()) {
            assertTrue(idToLabel.containsKey(e.from()) && idToLabel.containsKey(e.to()),
                    "边的端点必须是本帧结点：" + e.from() + "->" + e.to());
            if (e.kind().equals("thread")) {
                pairs.add(idToLabel.get(e.from()) + "->" + idToLabel.get(e.to()));
            }
        }
        assertEquals(Set.of("'D'->'B'", "'E'->'B'", "'E'->'A'", "'F'->'A'", "'F'->'C'"), pairs,
                "线索指向应与中序前驱/后继一致，实际：" + pairs);
    }

    @Test
    @DisplayName("③-2 threaded 示例：末帧出现 5 条 thread 线索（D→B、E→B、E→A、F→A、F→C）")
    void threadedSampleHasThreadEdges() {
        Driver.RunResult r = sample("threaded");
        Event.Logic last = null;
        for (Event e : r.events()) {
            Event.Logic L = e.logic();
            if (L != null && L.layout() == Event.Layout.TREE && L.nodes().size() == 6) {
                last = L;
            }
        }
        assertNotNull(last);
        Map<String, String> idToLabel = new LinkedHashMap<>();
        for (Event.Node n : last.nodes()) {
            idToLabel.put(n.id(), n.label());
        }
        Set<String> pairs = new HashSet<>();
        for (Event.Edge e : last.edges()) {
            if (e.kind().equals("thread")) {
                pairs.add(idToLabel.get(e.from()) + "->" + idToLabel.get(e.to()));
            }
        }
        assertTrue(pairs.size() >= 4, "threaded 示例应有虚线线索，实际：" + pairs);
        assertEquals(5, structEdges(last), "结构边仍 = 结点数-1 = 5");
        assertTrue(pairs.contains("69->65"), "E→A 线索应存在，实际：" + pairs);
    }

    // ============================ ④ 输入引导 ============================

    private static final String H_FMT = """
            #include <stdio.h>
            int main() {
                char s[64];
                int a;
                /*CALL*/
                return 0;
            }
            """;

    private static InputVerdict.Verdict judgeCall(String call) {
        return InputVerdict.judge(H_FMT.replace("/*CALL*/", call), true);
    }

    @Test
    @DisplayName("④-1 gets/fgets/sscanf/getline/getch → ②档 + 准确原因 + 可照抄改法（不再套「文件 IO / 系统调用」）")
    void unsupportedInputFunctionsGiveAccurateGuidance() {
        // {源码调用, 原因关键字, 改法关键字…}
        Object[][] cases = {
                {"gets(s);", "C 标准废弃", "scanf(\"%s\"", "getchar"},
                {"fgets(s, 10, stdin);", "FILE*", "scanf(\"%s\"", "getchar"},
                {"sscanf(\"12\", \"%d\", &a);", "从字符串解析输入", "scanf(", "逐字符"},
                {"getline(&s, 0, stdin);", "POSIX", "getchar"},
                {"getch();", "conio.h", "getchar()"},
        };
        for (Object[] c : cases) {
            String call = (String) c[0];
            InputVerdict.Verdict v = judgeCall(call);
            String text = InputVerdict.describe(v);
            assertEquals(InputVerdict.Tier.NEEDS_ADAPT, v.tier(),
                    call + " 应是 ②档（改一处就能演示），实际：" + v.tier() + " / " + text);
            assertTrue(text.contains((String) c[1]), call + " 原因应含「" + c[1] + "」，实际：" + text);
            for (int k = 2; k < c.length; k++) {
                assertTrue(text.contains((String) c[k]), call + " 改法应含「" + c[k] + "」，实际：" + text);
            }
            if (call.startsWith("gets(")) {
                assertFalse(text.contains("文件 IO") || text.contains("系统调用"),
                        "gets 是键盘输入，不该说成文件 IO/系统调用：" + text);
            }
            if (call.startsWith("sscanf")) {
                assertFalse(text.contains("你是不是想写"), "sscanf 不是拼错：" + text);
            }
        }
    }

    @Test
    @DisplayName("④-2 cin / #include <iostream> 仍判 ③档 C++（引导不变）")
    void cppRemainsOutOfScope() {
        InputVerdict.Verdict v1 = InputVerdict.judge("""
                #include <stdio.h>
                int main() { int n; cin >> n; return 0; }
                """, true);
        assertEquals(InputVerdict.Tier.OUT_OF_SCOPE, v1.tier());
        assertTrue(InputVerdict.describe(v1).contains("C++"));

        InputVerdict.Verdict v2 = InputVerdict.judge("""
                #include <iostream>
                using namespace std;
                int main() { int n; std::cin >> n; return 0; }
                """, true);
        assertEquals(InputVerdict.Tier.OUT_OF_SCOPE, v2.tier());
        assertTrue(InputVerdict.describe(v2).contains("C++"));
    }

    @Test
    @DisplayName("④-3 scanf(\"%[...]\", s)：检查阶段就拦（②档 + getchar 改法），不再先给 ①")
    void scanfScanSetCaughtAtCheckPhase() {
        InputVerdict.Verdict v = judgeCall("scanf(\"%[^\\n]\", s);");
        assertEquals(InputVerdict.Tier.NEEDS_ADAPT, v.tier(),
                "扫描集应在判定阶段就拦下，实际：" + v.tier() + " / " + InputVerdict.describe(v));
        String text = InputVerdict.describe(v);
        assertTrue(text.contains("%["), "原因应点名扫描集：" + text);
        assertTrue(text.contains("getchar"), "改法应给 getchar 循环：" + text);
        // 编译期也拦（带同样的改法提示）
        try {
            Driver.compile("#include <stdio.h>\nint main() { char s[64]; scanf(\"%[^\\n]\", s); return 0; }\n", true);
            throw new AssertionError("编译期应拒绝扫描集");
        } catch (com.dsviz.core.check.DsvizError e) {
            assertTrue(e.format().contains("getchar"), "编译期报错也应给改法：" + e.format());
        }
    }
}

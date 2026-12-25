/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.Kind;
import com.dsviz.ui.FrameDiff;
import com.dsviz.ui.MemModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0027：{@code CellView.state} 读写高亮、结构体数组表格模型、帧间 diff、根 Mark 正名、折叠模型。
 */
class ViewClarityTest {

    private static Driver.RunResult huffman() {
        String code;
        try (InputStream in = ViewClarityTest.class.getResourceAsStream("/huffman-user.c")) {
            assertNotNull(in, "缺少 test 资源 huffman-user.c");
            code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.withInput("main", List.of("1")));
        assertNull(r.error(), r.error() == null ? "" : r.error().format());
        return r;
    }

    private static Event.BlockView htNode(Event e, int idx) {
        String tag = "HTNode[" + idx + "]";
        for (Event.BlockView b : e.blocks()) {
            if (tag.equals(b.tag())) {
                return b;
            }
        }
        throw new AssertionError("找不到块 " + tag);
    }

    private static Event.CellView cell(Event.BlockView b, String field) {
        for (Event.CellView c : b.cells()) {
            if (field.equals(c.k())) {
                return c;
            }
        }
        throw new AssertionError("找不到字段 " + field);
    }

    private static Event firstTreeWithNodes(Driver.RunResult r, int minNodes) {
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE
                    && e.logic().nodes().size() >= minNodes) {
                return e;
            }
        }
        throw new AssertionError("没有 ≥" + minNodes + " 结点的树帧");
    }

    // ============================ CellView.state ============================

    @Test
    @DisplayName("① 合并帧（HT[i].weight = HT[s1].weight + HT[s2].weight）：写 weight → swap，读两个 weight → active")
    void cellStateOnMergeWeightFrame() {
        Driver.RunResult r = huffman();
        Event e = r.events().get(142);
        assertTrue(e.note().contains("HT[i].weight"), "第 142 帧应是合并权值语句，实际：" + e.note());
        Event.BlockView n5 = htNode(e, 5);
        assertEquals("swap", cell(n5, "weight").state(), "HT[5].weight 本帧被写 → swap");
        assertEquals("6", cell(n5, "weight").v());
        assertEquals("active", cell(htNode(e, 3), "weight").state(), "HT[3].weight 本帧被读 → active");
        assertEquals("active", cell(htNode(e, 4), "weight").state(), "HT[4].weight 本帧被读 → active");
        assertEquals("normal", cell(htNode(e, 1), "parent").state(), "没动过的格仍 normal");
        // 其它块照常：栈变量块写参 → swap 或 active（不依赖 huffman 命名，只查有 swap/active 存在）
        long sw = e.blocks().stream().flatMap(b -> b.cells().stream())
                .filter(c -> "swap".equals(c.state())).count();
        long ac = e.blocks().stream().flatMap(b -> b.cells().stream())
                .filter(c -> "active".equals(c.state())).count();
        assertTrue(sw >= 1 && ac >= 2, "swap=" + sw + " active=" + ac);
    }

    @Test
    @DisplayName("② 合并帧（HT[s1].parent = i）：写 parent → swap，读同结点 weight → active")
    void cellStateOnParentAssignFrame() {
        Driver.RunResult r = huffman();
        Event e = r.events().get(138);
        assertTrue(e.note().contains("parent = i"), e.note());
        Event.BlockView n3 = htNode(e, 3);
        assertEquals("swap", cell(n3, "parent").state(), "HT[3].parent 本帧被写 → swap");
        assertEquals("active", cell(n3, "weight").state(), "HT[3].weight 本帧被读 → active");
        assertEquals("normal", cell(n3, "lchild").state());
    }

    // ============================ 表格模型 ============================

    @Test
    @DisplayName("③ 表格模型：HTNode 8 行 × 4 列（weight/parent/lchild/rchild），行有真实地址与真实 state")
    void tableModelHuffman() {
        Driver.RunResult r = huffman();
        Event e = r.events().get(142);
        List<MemModel.Table> tabs = MemModel.tables(e);
        assertEquals(1, tabs.size(), "应有 1 张结构体数组表");
        MemModel.Table t = tabs.get(0);
        assertEquals("HTNode", t.base());
        assertEquals(List.of("weight", "parent", "lchild", "rchild"), t.fields());
        assertEquals(8, t.rows().size(), "m=7 ⇒ HT[0..7] 共 8 行");
        for (int i = 0; i < 8; i++) {
            assertEquals(i, t.rows().get(i).index());
            assertEquals(0x0F80 + i * 16, t.rows().get(i).addr(), "真实地址按 sizeof(HTNode)=16 递增");
        }
        // 第 5 行 weight 的 state 来自引擎（swap）；第 3 行 weight active
        MemModel.Row row5 = t.rows().get(5);
        assertEquals(0x0FD0, row5.addr());
        Event.CellView w5 = null;
        for (Event.CellView c : row5.cells()) {
            if ("weight".equals(c.k())) {
                w5 = c;
            }
        }
        assertNotNull(w5);
        assertEquals("swap", w5.state());
        assertEquals("6", w5.v());
        assertTrue(MemModel.hasTableChoice(e));
        assertEquals(0, MemModel.structCards(e).size(), "HTNode 元素都进了表格，不再重复出卡片");
    }

    @Test
    @DisplayName("④ 表格模型通用：struct Edge es[3]（非 huffman 字段名）→ 3 行 × 3 列 from/to/w")
    void tableModelIsGeneric() {
        Driver.RunResult r = T.run("""
                #include <stdio.h>
                struct Edge { int from; int to; int w; };
                struct Edge es[3];
                int main() {
                    es[0].from = 0; es[0].to = 1; es[0].w = 5;
                    es[1].from = 1; es[1].to = 2; es[1].w = 7;
                    es[2].from = 2; es[2].to = 0; es[2].w = 3;
                    printf("%d\\n", es[1].w);
                    return 0;
                }
                """);
        Event e = r.events().get(r.events().size() - 3);   // 赋值语句帧（有 marks）
        List<MemModel.Table> tabs = MemModel.tables(e);
        assertEquals(1, tabs.size(), "struct Edge es[3] 应被认成一张表");
        MemModel.Table t = tabs.get(0);
        assertEquals("es", t.base());
        assertEquals(List.of("from", "to", "w"), t.fields());
        assertEquals(3, t.rows().size());
        assertEquals(0x100, t.rows().get(0).addr());
        assertEquals(0x10C, t.rows().get(1).addr(), "行地址 = 元素基址（0x100 + 12）");
    }

    @Test
    @DisplayName("⑤ 非结构体数组不出表：bitree 有 6 张结构体卡片无表；matrix2d 整数数组无表无卡片")
    void nonStructArraysHaveNoTable() {
        Driver.RunResult tree = Driver.runSample("bitree-inorder", true);
        Event te = tree.events().get(tree.events().size() - 1);
        assertTrue(MemModel.tables(te).isEmpty(), "树的单结构体结点不该出数组表");
        assertEquals(6, MemModel.structCards(te).size(), "6 个结点块 = 6 张结构体卡片");
        assertTrue(MemModel.hasStructContent(te));

        Driver.RunResult mat = Driver.runSample("matrix2d", true);
        Event me = mat.events().get(mat.events().size() - 1);
        assertTrue(MemModel.tables(me).isEmpty());
        assertTrue(MemModel.structCards(me).isEmpty());
        assertFalse(MemModel.hasTableChoice(me));
        assertFalse(MemModel.hasStructContent(me), "纯数组帧不该把原始块折叠");
        assertEquals(me.blocks().size(), MemModel.rawBlocks(me).size(), "无结构体时所有块都是可读原始块");
    }

    // ============================ 帧间 diff ============================

    @Test
    @DisplayName("⑥ diff：huffman 首个新增结点的 TREE 帧 → newNodes/newEdges 非空且都在本帧结构里")
    void diffNewNodesAndEdges() {
        Driver.RunResult r = huffman();
        boolean found = false;
        for (int i = 1; i < r.events().size(); i++) {
            Event prev = r.events().get(i - 1);
            Event cur = r.events().get(i);
            FrameDiff.Result d = FrameDiff.compute(prev, cur);
            if (d.newNodes().isEmpty() || cur.logic() == null
                    || cur.logic().layout() != Event.Layout.TREE) {
                continue;
            }
            Set<String> prevNodes = new HashSet<>();
            if (prev.logic() != null) {
                for (Event.Node n : prev.logic().nodes()) {
                    prevNodes.add(n.id());
                }
            }
            Set<String> curNodes = new HashSet<>();
            for (Event.Node n : cur.logic().nodes()) {
                curNodes.add(n.id());
            }
            for (String id : d.newNodes()) {
                assertTrue(curNodes.contains(id), "newNodes 必须是本帧结点：" + id);
                assertFalse(prevNodes.contains(id), "newNodes 不该在上一帧出现：" + id);
            }
            Set<String> curEdges = new HashSet<>();
            for (Event.Edge e : cur.logic().edges()) {
                curEdges.add(FrameDiff.edgeKey(e));
            }
            for (String k : d.newEdges()) {
                assertTrue(curEdges.contains(k), "newEdges 必须是本帧边：" + k);
            }
            found = true;
            break;
        }
        assertTrue(found, "huffman 建树过程中应有一帧出现新增结点/边");
    }

    @Test
    @DisplayName("⑦ diff：合并帧 HT[5].weight 0→6 → changedCells 含该格键；纯变化帧不产生 newNodes")
    void diffChangedCellsOnMergeFrame() {
        Driver.RunResult r = huffman();
        Event prev = r.events().get(141);
        Event cur = r.events().get(142);
        FrameDiff.Result d = FrameDiff.compute(prev, cur);
        Event.BlockView n5 = htNode(cur, 5);
        String key = FrameDiff.cellKey(n5.id(), cell(n5, "weight"));
        assertTrue(d.changedCells().contains(key), "HT[5].weight 值 0→6 应进 changedCells：" + d.changedCells());
        assertTrue(d.newNodes().isEmpty(), "已存在的树结点不算新增结点");
    }

    @Test
    @DisplayName("⑦b diff 纯函数：首帧无 diff；无变化两帧无标记；变量/格值变化可报；seq 相同不重复算")
    void diffPureFunctionEdges() {
        Event e1 = fakeEvent(1, "1", "1");
        Event e2 = fakeEvent(2, "2", "2");
        Event e3 = fakeEvent(3, "2", "2");
        assertTrue(FrameDiff.compute(null, e1).isEmpty(), "首帧没有上一帧 → 无 diff");
        FrameDiff.Result d12 = FrameDiff.compute(e1, e2);
        assertTrue(d12.changedVars().contains("x"), "变量 x 1→2 应标记");
        assertTrue(d12.changedCells().contains("b1@256#x"), "块 b1 的 x 格 1→2 应标记：" + d12.changedCells());
        assertTrue(FrameDiff.compute(e2, e3).isEmpty(), "连续两帧完全相同 → 无标记");
        assertTrue(FrameDiff.compute(e2, e2).isEmpty(), "同一帧不自比");
    }

    private static Event fakeEvent(int seq, String varV, String cellV) {
        Event.VarView v = new Event.VarView("x", "int", varV, 0x100, null, "LOCAL", "normal");
        Event.CellView c = new Event.CellView("x", cellV, null, "normal", "", 0x100);
        Event.BlockView b = new Event.BlockView("b1", 0x100, 4, List.of(c), "normal", "struct", "x");
        return new Event(seq, 1, 1, Kind.STMT, List.of(), List.of(v), List.of(b),
                "n", "", List.of(), 1, Event.Logic.EMPTY);
    }

    // ============================ 折叠模型 ============================

    @Test
    @DisplayName("⑧ 折叠模型：huffman 结构体数组帧 hasStructContent=true 且原始块非空（可折叠）；bitree 有卡片")
    void rawFoldingModel() {
        Driver.RunResult r = huffman();
        Event e = r.events().get(142);
        List<Event.BlockView> raw = MemModel.rawBlocks(e);
        assertTrue(MemModel.hasStructContent(e), "有 HTNode 表 → 结构体可读");
        assertFalse(raw.isEmpty(), "原始字节块应非空（字符串字面量/栈变量/局部数组）");
        assertTrue(MemModel.rawBytes(raw) > 0);
        assertFalse(raw.stream().anyMatch(b -> b.tag() != null && b.tag().startsWith("HTNode[")),
                "表格元素不该出现在原始块列表里");
    }

    // ============================ 根 Mark 正名 ============================

    @Test
    @DisplayName("⑨ 根 Mark 正名：huffman → HT[13]、ch05-huffman → HT[7]、bitree/threaded → T、avl → a")
    void rootMarkTexts() {
        assertEquals("HT[13]", markText(Driver.runSample("huffman", true)), "索引树根标记 = 数组名[根下标]");
        assertEquals("HT[7]", markText(Driver.runSample("ch05-huffman", true)));
        assertEquals("T", markText(Driver.runSample("bitree-inorder", true)), "指针树根标记 = 变量名");
        assertEquals("T", markText(Driver.runSample("threaded", true)));
        assertEquals("a", markText(Driver.runSample("avl-rotate", true)), "view.root=a → 标记就是 a");
        Driver.RunResult h = huffman();
        Event t = firstTreeWithNodes(h, 7);
        assertEquals("HT[7]", t.logic().marks().get(0).text(), "huffman-user 索引树根标记应为 HT[7]");
    }

    private static String markText(Driver.RunResult r) {
        for (int i = r.events().size() - 1; i >= 0; i--) {
            Event e = r.events().get(i);
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE
                    && !e.logic().marks().isEmpty()) {
                return e.logic().marks().get(0).text();
            }
        }
        throw new AssertionError("没有 TREE 帧");
    }

    @Test
    @DisplayName("⑩ 指针树根标记用真实变量名（变量叫 root → 标记 root；仍然是结构判真根）")
    void rootMarkUsesVariableName() {
        Driver.RunResult r = T.run("""
                #include <stdlib.h>
                typedef struct N { int data; struct N *lchild; struct N *rchild; } N;
                N *cursor = 0;
                int main() {
                    N *root = (N *)malloc(sizeof(N));
                    N *kid = (N *)malloc(sizeof(N));
                    root->data = 1; root->lchild = kid; root->rchild = 0;
                    kid->data = 2; kid->lchild = 0; kid->rchild = 0;
                    cursor = kid;
                    return 0;
                }
                """);
        Event last = null;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == Event.Layout.TREE
                    && e.logic().nodes().size() == 2) {
                last = e;
            }
        }
        assertNotNull(last, "应出 2 结点树");
        String txt = last.logic().marks().get(0).text();
        assertTrue("root".equals(txt) || "cursor".equals(txt), "根标记应是变量名，实际：" + txt);
        assertEquals("root", txt, "结构判真根应选 root（cursor 指向孩子，不是根）");
    }
}

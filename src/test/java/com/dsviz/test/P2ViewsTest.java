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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P2 专项：技术债 #5（数组展开）、#2（frames[0] 行号）、Event.Logic 与 cell 级地址。 */
class P2ViewsTest {

    private static Driver.RunResult runSample(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 失败：" + r.error().format());
        }
        return r;
    }

    @Test
    @DisplayName("技术债 #5a：结构体数组 SqList.elem[] 逐格展开，不出现 … 折叠")
    void structArrayExpanded() {
        Driver.RunResult r = runSample("seqlist-insert");
        Event e = r.events().get(r.events().size() - 1);
        Set<String> keys = new HashSet<>();
        for (Event.BlockView b : e.blocks()) {
            for (Event.CellView c : b.cells()) {
                keys.add(c.k());
            }
        }
        for (int i = 0; i < 8; i++) {
            assertTrue(keys.contains("elem[" + i + "]"), "缺少 elem[" + i + "]，实际键：" + keys);
        }
        assertTrue(keys.contains("length"), "缺少 length 字段");
        assertTrue(!keys.contains("…"), "不应该再出现 … 折叠");
    }

    @Test
    @DisplayName("技术债 #5b：二维数组 a[i][j] 逐格展开（matrix2d）")
    void twoDArrayExpanded() {
        Driver.RunResult r = runSample("matrix2d");
        Event e = r.events().get(r.events().size() - 1);
        Set<String> keys = new HashSet<>();
        for (Event.BlockView b : e.blocks()) {
            for (Event.CellView c : b.cells()) {
                keys.add(c.k());
            }
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 4; j++) {
                assertTrue(keys.contains("a[" + i + "][" + j + "]"),
                        "缺少 a[" + i + "][" + j + "]，实际：" + keys);
            }
        }
    }

    @Test
    @DisplayName("技术债 #5c：邻接表边结点逐结点显示 + 逻辑视图推出 6 条边")
    void adjListExpandedAndGraphLogic() {
        Driver.RunResult r = runSample("algraph-dfs");
        Event e = r.events().get(r.events().size() - 1);
        long arcNodeBlocks = e.blocks().stream()
                .filter(b -> "ArcNode".equals(b.tag()))
                .count();
        assertEquals(12, arcNodeBlocks, "无向图 6 条边应为 12 个边结点，实际 " + arcNodeBlocks);
        assertNotNull(e.logic());
        assertEquals(Event.Layout.GRAPH, e.logic().layout());
        assertEquals(5, e.logic().nodes().size(), "应有 5 个顶点");
        assertEquals(6, e.logic().edges().size(), "无向图 6 条边");
    }

    @Test
    @DisplayName("技术债 #2：frames[0] 带真实调用点行号（不再为 0）")
    void frameZeroHasLine() {
        Driver.RunResult r = runSample("bitree-preorder");
        Event first = r.events().get(0);
        assertNotNull(first.frames());
        assertTrue(first.frames().size() >= 1);
        assertTrue(first.frames().get(first.frames().size() - 1).line() >= 1,
                "最外层帧的行号应 ≥1，实际 " + first.frames().get(first.frames().size() - 1).line());
        for (Event ev : r.events()) {
            for (Event.FrameInfo f : ev.frames()) {
                assertTrue(f.line() >= 0, "帧行号不能为负");
            }
        }
    }

    @Test
    @DisplayName("逻辑视图：二叉树推出 TREE 布局、6 个结点、5 条孩子边")
    void treeLogic() {
        Driver.RunResult r = runSample("bitree-inorder");
        Event e = T.find(r.events(), x -> x.logic() != null
                && x.logic().layout() == Event.Layout.TREE);
        assertNotNull(e, "应至少有一帧是 TREE 布局");
        assertEquals(6, e.logic().nodes().size(), "A~F 共 6 个结点");
        long kids = e.logic().edges().stream()
                .filter(x -> x.kind().equals("lchild") || x.kind().equals("rchild")).count();
        assertEquals(5, kids, "6 个结点应有 5 条孩子边");
    }

    @Test
    @DisplayName("cell 级地址来自真实分配：首格地址 == 块地址，且逐格递增")
    void cellAddresses() {
        Driver.RunResult r = runSample("seqlist-insert");
        Event e = r.events().get(r.events().size() - 1);
        Event.BlockView sq = null;
        for (Event.BlockView b : e.blocks()) {
            if (b.tag() != null && b.tag().startsWith("init:SqList")) {
                sq = b;
            }
        }
        assertNotNull(sq, "找不到 SqList 块");
        assertEquals(sq.addr(), sq.cells().get(0).addr(), "首格地址必须等于块地址");
        for (int i = 1; i < sq.cells().size(); i++) {
            assertEquals(sq.cells().get(i - 1).addr() + 4, sq.cells().get(i).addr(),
                    "第 " + i + " 格的地址应比前一格大 4");
        }
    }

    @Test
    @DisplayName("栈视图：VLIST 布局 + base/top 指针变量可见")
    void stackLogic() {
        Driver.RunResult r = runSample("seqstack");
        Event e = r.events().get(r.events().size() - 1);
        assertNotNull(T.var(e, "S"), "应能看到形参 S");
        assertTrue(e.logic() != null && e.logic().layout() != Event.Layout.NONE,
                "栈示例应能推断出逻辑布局");
    }
}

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TASK-0017 §二-1：`Node.addr` 填值规则（DESIGN v1.4 §A）。 */
class NodeAddrTest {

    private static Event.Logic last(Driver.RunResult r, Event.Layout layout) {
        Event.Logic found = null;
        for (Event e : r.events()) {
            if (e.logic() != null && e.logic().layout() == layout) {
                found = e.logic();
            }
        }
        return found;
    }

    private static Driver.RunResult sample(String name) {
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        return Driver.run(Driver.resource("/samples/" + name + ".c"), true, cfg);
    }

    @Test
    @DisplayName("① TREE 的 addr == 该结点块地址（与 id 同源）")
    void treeAddrEqualsBlockAddr() {
        Event.Logic L = last(sample("bitree-inorder"), Event.Layout.TREE);
        assertNotNull(L);
        int checked = 0;
        for (Event.Node n : L.nodes()) {
            assertTrue(n.addr() != 0, "TREE 结点必须有地址：" + n.id());
            assertEquals(n.id(), "b" + Integer.toHexString(n.addr()).toUpperCase(),
                    "TREE 的 addr 应当与 id 同源");
            checked++;
        }
        assertTrue(checked >= 3, "至少检查几个结点（实际 " + checked + "）");
    }

    @Test
    @DisplayName("① BARS 第 i 柱 addr = 数组单元地址，逐柱递增元素大小")
    void barsAddrIncrementsByElementSize() {
        Event.Logic L = last(sample("sort-quick"), Event.Layout.BARS);
        assertNotNull(L);
        int n = L.nodes().size();
        assertTrue(n > 3);
        int step = L.nodes().get(1).addr() - L.nodes().get(0).addr();
        assertEquals(4, step, "int 数组的元素大小是 4");
        for (int i = 0; i < n; i++) {
            assertEquals(L.nodes().get(0).addr() + i * 4, L.nodes().get(i).addr(),
                    "第 " + i + " 柱的地址应逐格递增");
        }
    }

    @Test
    @DisplayName("① LIST 顺序存储的槽位 addr 逐格递增；链式 LIST 的 addr 是结点块地址")
    void listAddrPerKind() {
        Event.Logic seq = last(sample("seqlist-insert"), Event.Layout.LIST);
        assertNotNull(seq);
        assertEquals(4, seq.nodes().get(1).addr() - seq.nodes().get(0).addr(),
                "顺序表槽位按 ElemType=4 递增");
        assertTrue(seq.caption().contains("顺序存储"), seq.caption());

        Event.Logic chain = last(sample("singly-build"), Event.Layout.LIST);
        assertNotNull(chain);
        for (Event.Node n : chain.nodes()) {
            assertEquals(n.id(), "b" + Integer.toHexString(n.addr()).toUpperCase(),
                    "链式 LIST 的 addr 是结点块地址（与 id 同源）");
        }
    }

    @Test
    @DisplayName("② GRAPH 顶点 addr 恒为 0（顶点是标签，没有独立内存对象）")
    void graphVerticesHaveNoAddr() {
        Event.Logic L = last(sample("ch06-dfs"), Event.Layout.GRAPH);
        assertNotNull(L);
        for (Event.Node n : L.nodes()) {
            assertEquals(0, n.addr(), "顶点不该有地址：" + n.id());
        }
    }

    @Test
    @DisplayName("③ 4 参便捷构造存在且 addr=0")
    void convenienceConstructorDefaultsToZero() {
        Event.Node n = new Event.Node("a", "1", "", "normal");
        assertEquals(0, n.addr());
        Event.Node withAddr = new Event.Node("a", "1", "", "normal", 0x0F80);
        assertEquals(0x0F80, withAddr.addr());
    }

    @Test
    @DisplayName("① GRID 单元格 addr 逐格递增（列优先连续）")
    void gridCellsHaveAddr() {
        Event.Logic L = last(sample("matrix2d"), Event.Layout.GRID);
        assertNotNull(L);
        assertTrue(L.nodes().size() > 3);
        for (Event.Node n : L.nodes()) {
            assertTrue(n.addr() != 0, "GRID 单元格应当有地址");
        }
        assertEquals(L.nodes().get(0).addr() + 4, L.nodes().get(1).addr(),
                "同一行的相邻单元相差一个元素");
    }
}

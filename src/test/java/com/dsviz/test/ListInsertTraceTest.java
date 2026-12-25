/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.event.Event;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 里程碑（TASK-0001 §四）：粘贴 legacy 的 {@code ListInsert} 原文 + 一条启动配置
 * → ≥6 帧事件，且能看到 {@code length} 5→6、{@code elem[2] == 'x'}、{@code elem[3..5]} 后移。
 */
class ListInsertTraceTest {

    private static final String BLOCK = "init:SqList";

    @Test
    @DisplayName("里程碑：ListInsert 原样代码产出 ≥6 帧，且第 7 帧左右 length 5→6、elem[2]='x'")
    void milestone() {
        Driver.RunResult r = Driver.runSample("seqlist-insert", true);
        T.assertOk(r);
        List<Event> events = r.events();

        assertTrue(events.size() >= 6,
                "期望 ≥6 帧，实际 " + events.size() + " 帧");

        // 初始状态：length = 5
        Event first = events.get(0);
        assertEquals(5, T.cellInt(first, BLOCK, "length", 0), "第一帧 length 应为 5");

        // 找到 length 变 6 的那一帧
        Event grown = T.find(events, e -> Integer.valueOf(6).equals(T.cellInt(e, BLOCK, "length", 0)));
        assertNotNull(grown, "没有任何一帧的 length 变成 6 —— 插入没有生效");

        int idx = events.indexOf(grown);
        assertTrue(idx >= 1, "length 变化应发生在插入语句执行之后");

        // elem[2] = 'x' (120)
        assertEquals(120, T.cellInt(grown, BLOCK, "elem", 2), "elem[2] 应该是 'x'");
        // 后移结果：elem[3]='c'(99) elem[4]='d'(100) elem[5]='e'(101)
        assertEquals(99, T.cellInt(grown, BLOCK, "elem", 3), "elem[3] 应该是 'c'");
        assertEquals(100, T.cellInt(grown, BLOCK, "elem", 4), "elem[4] 应该是 'd'");
        assertEquals(101, T.cellInt(grown, BLOCK, "elem", 5), "elem[5] 应该是 'e'");

        // 每一帧都必须带行号（用户视角，第 1 行起）
        for (Event e : events) {
            assertTrue(e.line() >= 1, "帧 " + e.seq() + " 的行号非法：" + e.line());
            assertNotNull(e.note(), "帧 " + e.seq() + " 缺少教学说明");
        }

        // 引用参数生效：L 是堆上那个对象，地址不是栈地址
        Event.VarView l = T.var(grown, "L");
        assertNotNull(l, "事件里应能看到形参 L");
        assertEquals("LOCAL", l.scope());
        assertTrue(l.value().startsWith("0x"), "L 应该绑定到一个对象地址，实际：" + l.value());
    }
}

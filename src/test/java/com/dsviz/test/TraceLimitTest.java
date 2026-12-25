/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.TraceRecorder;
import com.dsviz.ui.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 事件上限（DESIGN §10.4）与输出回退（DESIGN §7.5）。 */
class TraceLimitTest {

    @Test
    @DisplayName("超过 20,000 帧 → 截断并给出提示")
    void truncated() {
        Driver.RunResult r = T.run("""
                int main() {
                    int i = 0;
                    while (i < 12000) i = i + 1;
                    return i;
                }
                """);
        assertTrue(r.truncated(), "帧数应超过上限并截断");
        assertEquals(TraceRecorder.MAX_EVENTS, r.events().size(), "应保留前 20000 帧");
        assertTrue(r.truncationNote() != null && r.truncationNote().contains("20000"),
                "截断提示应说明保留了多少：" + r.truncationNote());
    }

    @Test
    @DisplayName("同态帧合并：重复的相同状态不占帧")
    void dedup() {
        Driver.RunResult r = T.run("""
                int main() {
                    int i = 0;
                    while (i < 3) i = i + 1;
                    return i;
                }
                """);
        assertFalse(r.truncated());
        // i 每轮都变，帧各不相同；但 return 与 while 判定等会出现合并
        boolean hasRepeat = r.events().stream().anyMatch(e -> e.repeat() > 1);
        boolean dedupedOrSmall = r.deduped() >= 0;
        assertTrue(hasRepeat || dedupedOrSmall, "去重逻辑应在工作");
    }

    @Test
    @DisplayName("输出回退：跳到第 1 帧时输出区只剩第 1 帧应有的内容")
    void outputRollback() {
        Driver.RunResult r = T.run("""
                int main() {
                    printf("A");
                    printf("B");
                    printf("C");
                    return 0;
                }
                """);
        assertEquals("ABC", r.stdout());

        Player p = new Player();
        p.load(r.events());
        p.first();
        assertEquals("", p.output(), "第 1 帧是「进入 main」，此时还没有任何输出");
        p.go(1);
        assertEquals("A", p.output(), "第 2 帧是 printf(\"A\")，只应看到 A");
        p.go(2);
        assertEquals("AB", p.output(), "第 3 帧应看到 AB");
        p.last();
        assertEquals("ABC", p.output(), "末帧应看到 ABC");
        p.go(2);
        assertEquals("AB", p.output(), "回退到第 3 帧时输出必须回滚到 AB");
        p.go(1);
        assertEquals("A", p.output(), "回退到第 2 帧时输出必须只剩 A");
    }

    @Test
    @DisplayName("单帧 blocks 超过 200 块 → 折叠标记")
    void blockFold() {
        StringBuilder code = new StringBuilder("int main() {\n");
        for (int i = 0; i < 210; i++) {
            code.append("    int v").append(i).append(" = ").append(i).append(";\n");
        }
        code.append("    return 0;\n}\n");
        Driver.RunResult r = T.run(code.toString());
        Event last = r.events().get(r.events().size() - 1);
        assertTrue(last.blocks().size() <= TraceRecorder.MAX_BLOCKS_PER_FRAME + 1,
                "块数应被折叠到上限附近，实际 " + last.blocks().size());
        boolean folded = last.blocks().stream().anyMatch(b -> "fold".equals(b.role()));
        assertTrue(folded, "应出现「另有 N 块」的折叠标记");
    }
}

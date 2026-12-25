/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.event.Event;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 引用参数：{@code &L} 必须是别名（写回调用者），不是拷贝。 */
class RefParamTest {

    @Test
    @DisplayName("&x 形参写回调用者的局部变量（证明是别名而非拷贝）")
    void refWritesBack() {
        String code = """
                void Inc(int &x) {
                    x = x + 1;
                }
                int main() {
                    int a = 10;
                    Inc(a);
                    return a;
                }
                """;
        Driver.RunResult r = T.run(code);
        T.assertOk(r);
        Event last = r.events().get(r.events().size() - 1);
        Event.VarView a = T.var(last, "a");
        assertNotNull(a, "最后一帧应能看到 main 的局部变量 a");
        assertEquals("11", a.value(), "a 应该被 Inc 改成 11（若为 10 说明是按值拷贝）");
    }

    @Test
    @DisplayName("&L 结构体形参：结构体字段的修改回传（ListDelete 的 e 是出参）")
    void structRefOutParam() {
        Driver.RunResult r = Driver.runSample("seqlist-delete", true);
        T.assertOk(r);
        // 删除后长度应变 5
        Event shrunk = T.find(r.events(),
                e -> Integer.valueOf(5).equals(T.cellInt(e, "init:SqList", "length", 0)));
        assertNotNull(shrunk, "删除没有生效（length 没变成 5）");
        // 出参 e 在函数内部写回了被删元素 'b'(98)
        Event withE = T.find(r.events(), e -> {
            Event.VarView v = T.var(e, "e");
            return v != null && "98".equals(v.value());
        });
        assertNotNull(withE, "出参 e 应该拿到被删的 'b'(98)");
    }

    @Test
    @DisplayName("非引用形参不会被写回（对照组）")
    void valueParamDoesNotWriteBack() {
        String code = """
                void Inc(int x) {
                    x = x + 1;
                }
                int main() {
                    int a = 10;
                    Inc(a);
                    return a;
                }
                """;
        Driver.RunResult r = T.run(code);
        T.assertOk(r);
        Event last = r.events().get(r.events().size() - 1);
        assertEquals("10", T.var(last, "a").value(), "值形参的修改不应影响调用者");
        assertTrue(r.events().size() > 3);
    }
}

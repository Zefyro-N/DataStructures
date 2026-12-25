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

/**
 * 求值顺序：{@code *top++ = e} 与 {@code e = *--top}。
 *
 * <p>这是 DESIGN §17 列的「写错一格则地址整体错位，且界面上看不出来」的风险点，
 * 因此把结果落在数组内容上验证：如果先自增再解引用，写进去的位置会整体偏移。
 */
class EvalOrderTest {

    @Test
    @DisplayName("*top++ = e：先取旧地址写入，再自增")
    void postfixDerefAssign() {
        String code = """
                int main() {
                    int arr[4];
                    int *top = arr;
                    *top++ = 7;
                    *top++ = 9;
                    return arr[0];
                }
                """;
        Driver.RunResult r = T.run(code);
        T.assertOk(r);
        // arr 是栈上的数组：找叫 arr 的块（tag = arr）
        Event last = r.events().get(r.events().size() - 1);
        Event.BlockView arr = null;
        for (Event.BlockView b : last.blocks()) {
            if ("arr".equals(b.tag())) {
                arr = b;
            }
        }
        assertNotNull(arr, "找不到栈上的数组 arr");
        assertEquals("7", arr.cells().get(0).v(), "arr[0] 应该是 7（先写入再自增）");
        assertEquals("9", arr.cells().get(1).v(), "arr[1] 应该是 9");
        assertEquals("0", arr.cells().get(2).v(), "arr[2] 不该被写");
    }

    @Test
    @DisplayName("e = *--top：先自减再取值（栈顶元素）")
    void prefixDecrementDeref() {
        String code = """
                int main() {
                    int arr[4];
                    int *top = arr;
                    *top++ = 11;
                    *top++ = 22;
                    int e = *--top;
                    return e;
                }
                """;
        Driver.RunResult r = T.run(code);
        T.assertOk(r);
        Event last = r.events().get(r.events().size() - 1);
        Event.VarView e = T.var(last, "e");
        assertNotNull(e, "找不到局部变量 e");
        assertEquals("22", e.value(), "e 应该是 22（先自减到 arr[1] 再取值）");
    }

    @Test
    @DisplayName("(*p)++ 与 *p++ 的语义差异")
    void derefIncrementVsPointerIncrement() {
        String code = """
                int main() {
                    int a = 5;
                    int b = 5;
                    int *p = &a;
                    int *q = &b;
                    (*p)++;
                    *q++;
                    return a * 100 + b;
                }
                """;
        Driver.RunResult r = T.run(code);
        T.assertOk(r);
        Event last = r.events().get(r.events().size() - 1);
        assertEquals("6", T.var(last, "a").value(), "(*p)++ 应该让 a 变成 6");
        assertEquals("5", T.var(last, "b").value(), "*q++ 只移动指针，b 不变");
    }
}

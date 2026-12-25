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

/** 入口规则（DESIGN §7.4）：有 main 用 main；没有 main 用启动配置。 */
class EntryTest {

    @Test
    @DisplayName("有 main → 直接执行 main，不需要启动配置")
    void mainWins() {
        String code = """
                int helper(int x) {
                    return x * 2;
                }
                int main() {
                    int a = 41;
                    return a + 1;
                }
                """;
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.none());
        T.assertOk(r);
        assertEquals("main", r.entry());
        Event last = r.events().get(r.events().size() - 1);
        assertTrue(last.note().contains("42"), "main 应返回 42，实际说明：" + last.note());
    }

    @Test
    @DisplayName("没有 main + 启动配置 → 按配置调用指定函数")
    void configEntry() {
        String code = """
                int helper(int x) {
                    return x * 2;
                }
                """;
        Driver.RunResult r = T.ok(code, "{\"entry\":\"helper\",\"args\":{\"x\":21}}");
        assertEquals("helper", r.entry());
        Event last = r.events().get(r.events().size() - 1);
        assertTrue(last.note().contains("42"), last.note());
    }

    @Test
    @DisplayName("没有 main 也没有启动配置 → 明确报错并提示两种办法")
    void noEntry() {
        Driver.RunResult r = Driver.run("int helper(int x) { return x; }", true, LaunchConfig.none());
        assertNotNull(r.error());
        assertTrue(r.error().format().contains("没有 main"), r.error().format());
        assertTrue(r.error().hint() != null && r.error().hint().contains("启动器"), r.error().hint());
    }

    @Test
    @DisplayName("全局变量出现在 vars 里且 scope=GLOBAL（DESIGN §7.2 契约 2）")
    void globalScope() {
        String code = """
                int g = 7;
                int main() {
                    int l = 1;
                    g = g + l;
                    return g;
                }
                """;
        Driver.RunResult r = T.run(code);
        Event e = T.find(r.events(), x -> T.var(x, "g") != null && "8".equals(T.var(x, "g").value()));
        assertNotNull(e, "应有一帧看到全局 g 变成 8");
        assertEquals("GLOBAL", T.var(e, "g").scope());
        Event both = T.find(r.events(), x -> T.var(x, "l") != null);
        assertNotNull(both, "局部 l 也应出现在 vars 里");
        assertEquals("LOCAL", T.var(both, "l").scope());
    }

    @Test
    @DisplayName("printf 的输出进 output（本帧增量），且暂停在相应帧")
    void printfGoesToOutput() {
        Driver.RunResult r = T.run("""
                int main() {
                    printf("x=%d\\n", 3);
                    return 0;
                }
                """);
        Event withOut = T.find(r.events(), e -> e.output() != null && !e.output().isEmpty());
        assertNotNull(withOut, "应有一帧携带 printf 的输出");
        assertEquals("x=3\n", withOut.output());
        assertEquals("x=3\n", r.stdout());
    }
}

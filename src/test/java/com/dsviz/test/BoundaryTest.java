/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.driver.Driver;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 第二层检查（运行期沙箱）与编译期错误定位。 */
class BoundaryTest {

    @Test
    @DisplayName("while(1); → 3 秒内中止 + 中文提示")
    void deadLoop() {
        long t0 = System.currentTimeMillis();
        Driver.RunResult r = T.raw("int main() { while (1) ; return 0; }");
        long ms = System.currentTimeMillis() - t0;
        assertNotNull(r.error(), "死循环必须被中止");
        assertTrue(r.error().getMessage().contains("死循环")
                        || r.error().getMessage().contains("超时"),
                "错误信息应说明死循环/超时，实际：" + r.error().getMessage());
        assertTrue(ms < 3000, "应在 3 秒内中止，实际 " + ms + " ms");
    }

    @Test
    @DisplayName("越界读 → 标红（ERROR 帧）+ 继续执行，不中止")
    void outOfRangeReadContinues() {
        String code = """
                int main() {
                    int a[3];
                    int i;
                    int s = 0;
                    a[0] = 1; a[1] = 2; a[2] = 3;
                    for (i = 0; i < 5; i++) s = s + a[i];
                    return s;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNull(r.error(), () -> "越界读不应该中止，实际：" + (r.error() == null ? "" : r.error().format()));
        Event warn = T.find(r.events(), e -> e.kind() == Kind.ERROR
                && e.note() != null && e.note().contains("越界"));
        assertNotNull(warn, "应有一帧把越界读标出来");
        assertTrue(warn.note().contains("合法范围"), "越界提示里应给出合法范围：" + warn.note());
    }

    @Test
    @DisplayName("越界写 → 中止 + 定位")
    void outOfRangeWriteAborts() {
        String code = """
                int main() {
                    int a[3];
                    int i;
                    for (i = 0; i < 5; i++) a[i] = i;
                    return 0;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error(), "越界写必须中止");
        assertTrue(r.error().getMessage().contains("越界"), r.error().format());
        assertTrue(r.error().line() >= 1, "错误应带行号");
    }

    @Test
    @DisplayName("NULL->next → 中止 + 指出是空指针")
    void nullDeref() {
        String code = """
                typedef struct LNode { ElemType data; struct LNode *next; } LNode;
                int main() {
                    LNode *p = 0;
                    return p->data;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error(), "空指针解引用必须中止");
        assertTrue(r.error().getMessage().contains("空指针")
                || r.error().getMessage().contains("NULL"), r.error().format());
    }

    @Test
    @DisplayName("递归 600 层 → 深度上限中止（500 层）")
    void recursionTooDeep() {
        String code = """
                int f(int n) {
                    return f(n + 1);
                }
                int main() {
                    return f(0);
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error(), "无限递归必须被中止");
        assertTrue(r.error().getMessage().contains("递归"), r.error().format());
    }

    @Test
    @DisplayName("malloc 超过 4 MB → 堆上限中止")
    void heapLimit() {
        String code = """
                int main() {
                    char *p = (char *)malloc(5000000);
                    return p != 0;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error(), "堆超限必须中止");
        assertTrue(r.error().getMessage().contains("内存耗尽"), r.error().format());
    }

    @Test
    @DisplayName("缺分号 → 报上一行行尾的行:列 + 中文说明")
    void missingSemicolonPointsAtLineEnd() {
        String code = """
                int main() {
                    int a = 1
                    return a;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error(), "缺分号必须报错");
        DsvizError e = r.error();
        assertTrue(e.getMessage().contains("分号"), e.format());
        assertTrue(e.line() == 2, "应指向缺分号的那一行（第 2 行），实际第 " + e.line() + " 行");
        assertTrue(e.format().startsWith("第 2 行第 "), e.format());
    }

    @Test
    @DisplayName("未声明标识符 → 带「你是不是想写 xxx」建议")
    void undeclaredWithSuggestion() {
        String code = """
                int main() {
                    int len = 3;
                    return leng;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error());
        assertTrue(r.error().format().contains("未声明"), r.error().format());
        assertTrue(r.error().hint() != null && r.error().hint().contains("len"),
                "应给出拼写建议，实际：" + r.error().hint());
    }

    @Test
    @DisplayName("结构体字段不存在 → 列出可用字段")
    void missingField() {
        String code = """
                typedef struct { int data; int next; } Node;
                int main() {
                    Node n;
                    return n.nxt;
                }
                """;
        Driver.RunResult r = T.raw(code);
        assertNotNull(r.error());
        assertTrue(r.error().format().contains("没有字段"), r.error().format());
        assertTrue(r.error().hint() != null && r.error().hint().contains("data"), r.error().hint());
    }

    @Test
    @DisplayName("白名单外调用（system）→ 拒绝执行")
    void bannedCall() {
        Driver.RunResult r = T.raw("int main() { return system(1); }");
        assertNotNull(r.error());
        assertTrue(r.error().format().contains("不支持") || r.error().format().contains("白名单"),
                r.error().format());
    }
}

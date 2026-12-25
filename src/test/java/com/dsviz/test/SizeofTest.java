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

/** {@code sizeof} 与结构体布局：答辩时会被追问的一张表（DESIGN §9.2）。 */
class SizeofTest {

    private static final String CODE = """
            typedef struct {
                ElemType elem[MAXSIZE];
                int      length;
            } SqList;

            typedef struct LNode {
                ElemType data;
                struct LNode *next;
            } LNode;

            typedef struct BiTNode {
                ElemType data;
                struct BiTNode *lchild, *rchild;
            } BiTNode;

            typedef struct TriTNode {
                ElemType data;
                struct TriTNode *lchild, *rchild, *parent;
            } TriTNode;

            struct A {
                char c;
                int i;
            };

            int main() {
                printf("%d %d %d %d %d\\n",
                       sizeof(SqList), sizeof(LNode), sizeof(BiTNode),
                       sizeof(TriTNode), sizeof(struct A));
                return 0;
            }
            """;

    @Test
    @DisplayName("SqList=84 / LNode=8 / BiTNode=12 / TriTNode=16 / struct{char;int}=8")
    void sizes() {
        Driver.RunResult r = T.run(CODE);
        assertEquals("84 8 12 16 8\n", r.stdout(),
                "sizeof 表与设计不一致 —— 指针 4 字节、int 4 字节、char 1 字节、自然对齐");
    }

    @Test
    @DisplayName("结构体布局：字段偏移按自然对齐，含 padding")
    void layoutOffsets() {
        Driver.RunResult r = T.run("""
                struct A { char c; int i; };
                int main() {
                    struct A a;
                    a.c = 1;
                    a.i = 2;
                    return a.i;
                }
                """);
        Event last = r.events().get(r.events().size() - 1);
        Event.BlockView a = null;
        for (Event.BlockView b : last.blocks()) {
            if ("a".equals(b.tag())) {
                a = b;
            }
        }
        assertNotNull(a, "应能在存储里看到结构体 a");
        assertEquals(8, a.size(), "struct{char;int} 应该是 8 字节（1 + 3 padding + 4）");
        assertEquals("c", a.cells().get(0).k());
        assertEquals("i", a.cells().get(1).k());
    }

    @Test
    @DisplayName("sizeof 是编译期常量表达式，可用于数组长度之外的地方")
    void sizeofInExpression() {
        Driver.RunResult r = T.run("""
                int main() {
                    int a[6];
                    return sizeof(a) / sizeof(a[0]);
                }
                """);
        Event last = r.events().get(r.events().size() - 1);
        assertTrue(last.note().contains("6"), "sizeof(a)/sizeof(a[0]) 应该等于 6，实际说明：" + last.note());
    }
}

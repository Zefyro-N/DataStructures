/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.parser.Parser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * golden AST：4 份固定输入的语法树 + 类型表快照。
 *
 * <p>目的：改动解析器（尤其声明符）时能立刻看出影响面。
 * 需要更新基线时运行 {@code mvn test -Dtest=GoldenAstTest -Dgolden.update=true}。
 */
class GoldenAstTest {

    private static final Path DIR = Path.of("src/test/resources/ast");

    static Stream<String> cases() {
        return CASES.keySet().stream();
    }

    private static final Map<String, String> CASES = new TreeMap<>(Map.of(
            "seqlist", """
                    typedef struct {
                        ElemType elem[MAXSIZE];
                        int      length;
                    } SqList;

                    Status ListInsert(SqList &L, int i, ElemType e) {
                        if (i < 1 || i > L.length + 1) return ERROR;
                        for (int j = L.length - 1; j >= i - 1; j--)
                            L.elem[j + 1] = L.elem[j];
                        L.elem[i - 1] = e;
                        L.length++;
                        return OK;
                    }
                    """,
            "linkedlist", """
                    typedef struct LNode {
                        ElemType data;
                        struct LNode *next;
                    } LNode, *LinkList;

                    Status ListInsert(LinkList &L, int i, ElemType e) {
                        LNode *p = L;
                        int j = 0;
                        while (p && j < i - 1) { p = p->next; j++; }
                        if (!p || j > i - 1) return ERROR;
                        LNode *s = (LNode *)malloc(sizeof(LNode));
                        s->data = e;
                        s->next = p->next;
                        p->next = s;
                        return OK;
                    }
                    """,
            "declarators", """
                    void f(int *a[3], int (*b)[3], int (*visit)(int)) {
                        a[0] = 0;
                        b[0] = a[1];
                        return visit(1);
                    }
                    """,
            "control", """
                    int g(int n) {
                        int s = 0;
                        int i;
                        for (i = 0; i < n; i++) {
                            if (i % 2 == 0) s = s + i;
                            else s = s - i;
                        }
                        while (s > 100) s = s / 2;
                        do { s++; } while (s < 0);
                        switch (n) {
                            case 1: s = 10; break;
                            default: s = s + 1;
                        }
                        return n > 0 ? s << 1 : s & 3;
                    }
                    """));

    @ParameterizedTest
    @MethodSource("cases")
    @DisplayName("golden AST：语法树与类型表与基线逐字一致")
    void golden(String name) throws IOException {
        Driver.CompileResult c = Driver.compile(CASES.get(name), true);
        String actual = AstPrinter.dump(c.parsed().unit()) + typeTable(c.parsed());

        if (Boolean.getBoolean("golden.update")) {
            Files.createDirectories(DIR);
            Files.writeString(DIR.resolve(name + ".golden"), actual, StandardCharsets.UTF_8);
            System.out.println("[golden.update] 已写入 " + name + ".golden");
            return;
        }
        assertEquals(readResource("/ast/" + name + ".golden"), actual,
                "AST 与基线不一致（若改动是有意的，用 -Dgolden.update=true 重新生成并审阅 diff）");
    }

    @Test
    @DisplayName("类型表：typedef / 结构体布局（含 self-reference 指针）")
    void typeTableShapes() {
        Driver.CompileResult c = Driver.compile(CASES.get("linkedlist"), true);
        String table = typeTable(c.parsed());
        org.junit.jupiter.api.Assertions.assertTrue(table.contains("LNode = LNode size=8"), table);
        org.junit.jupiter.api.Assertions.assertTrue(table.contains("LinkList = LNode *"), table);
        org.junit.jupiter.api.Assertions.assertTrue(table.contains("struct LNode size=8 align=4 fields=data, next"), table);
    }

    private static String typeTable(Parser.Result parsed) {
        StringBuilder sb = new StringBuilder("Types:\n");
        List<String> names = new ArrayList<>(parsed.typedefs().keySet());
        names.sort(String::compareTo);
        for (String n : names) {
            sb.append("  ").append(n).append(" = ").append(parsed.typedefs().get(n).display())
                    .append(" size=").append(parsed.typedefs().get(n).size()).append('\n');
        }
        List<String> tags = new ArrayList<>(parsed.structs().keySet());
        tags.sort(String::compareTo);
        for (String t : tags) {
            var def = parsed.structs().get(t);
            sb.append("  struct ").append(t).append(" size=").append(def.size)
                    .append(" align=").append(def.align)
                    .append(" fields=").append(def.fieldList()).append('\n');
        }
        return sb.toString();
    }

    private static String readResource(String path) throws IOException {
        try (InputStream in = GoldenAstTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new AssertionError("缺少基线文件：" + path
                        + "（先跑 mvn test -Dtest=GoldenAstTest -Dgolden.update=true 生成）");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}

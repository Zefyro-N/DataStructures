/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.runtime.Terms;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0020：数据结构<b>类型名称</b>的中/英切换。
 *
 * <p>两条红线：
 * <ol>
 *   <li>中文模式与之前<b>一字不差</b>（下面写死的期望串就是之前的原样）</li>
 *   <li>英文模式<b>只换类型名</b>，括号解释 / 数量词 / note / 报错文本仍中文</li>
 * </ol>
 */
class StructureTermsTest {

    @AfterEach
    void restore() {
        Terms.setLang("zh");
    }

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

    private static String caption(String sample, Event.Layout layout) {
        Event.Logic L = last(sample(sample), layout);
        assertNotNull(L, sample + " 没有 " + layout);
        return L.caption();
    }

    // ============ 中文模式：一字不差（6 个布局） ============

    @Test
    @DisplayName("中文模式：6 种布局的 caption 与改动前逐字符相同")
    void chineseCaptionsUnchanged() {
        Terms.setLang("zh");
        assertEquals("逻辑结构：二叉树（lchild / rchild 是父子关系的唯一来源）",
                caption("bitree-inorder", Event.Layout.TREE));
        assertEquals("逻辑结构：链表（逻辑相邻、物理不必相邻）",
                caption("singly-build", Event.Layout.LIST));
        assertEquals("逻辑结构：线性表（顺序存储，6 / 8）",
                caption("seqlist-insert", Event.Layout.LIST));
        assertEquals("逻辑结构：二维数组 a [3][4]（内存里是行主序的一维连续空间）",
                caption("matrix2d", Event.Layout.GRID));
        assertEquals("逻辑结构：图（无向，6 个顶点，10 条边）",
                caption("graph-prim", Event.Layout.GRAPH));
        assertTrue(caption("bitree-inorder", Event.Layout.TREE).contains("二叉树"));
        assertTrue(last(sample("huffman"), Event.Layout.TREE).caption()
                .equals("逻辑结构：二叉树（数组下标表示：lchild/rchild 存的是下标，0 表示空）"));
        assertTrue(last(sample("graph-prim"), Event.Layout.GRAPH).caption()
                .startsWith("逻辑结构：图（无向，6 个顶点"));
        assertTrue(caption("sort-quick", Event.Layout.BARS).startsWith("条形图 a[0..31]"));
        assertTrue(caption("sparse-transpose", Event.Layout.GRID).startsWith("三元组表 i / j / e"));
    }

    // ============ 英文模式：类型名换掉，其余仍中文 ============

    @Test
    @DisplayName("英文模式：二叉树 / 链表 / 顺序表 的 caption")
    void englishTreeAndLists() {
        Terms.setLang("en");
        assertEquals("逻辑结构：Binary tree（lchild / rchild 是父子关系的唯一来源）",
                caption("bitree-inorder", Event.Layout.TREE));
        assertEquals("逻辑结构：Linked list（逻辑相邻、物理不必相邻）",
                caption("singly-build", Event.Layout.LIST));
        assertEquals("逻辑结构：Linear list (sequential storage, 6 / 8)",
                caption("seqlist-insert", Event.Layout.LIST));
        assertEquals("逻辑结构：Binary tree (array-indexed: lchild/rchild 存的是下标，0 表示空)",
                last(sample("huffman"), Event.Layout.TREE).caption());
    }

    @Test
    @DisplayName("英文模式：图 / 二维数组 的 caption（数量词仍中文）")
    void englishGraphAndArray() {
        Terms.setLang("en");
        String g = caption("graph-prim", Event.Layout.GRAPH);
        assertEquals("逻辑结构：Graph（undirected，6 个顶点，10 条边）", g);
        assertEquals("逻辑结构：2-D array a [3][4]（内存里是行主序的一维连续空间）",
                caption("matrix2d", Event.Layout.GRID));
        // 条形图 / 三元组表 / 裸邻接矩阵图
        assertTrue(caption("sort-quick", Event.Layout.BARS).startsWith("Bar chart a[0..31]"),
                caption("sort-quick", Event.Layout.BARS));
        assertTrue(caption("sparse-transpose", Event.Layout.GRID).startsWith("Triple table (sparse matrix) i / j / e"),
                caption("sparse-transpose", Event.Layout.GRID));
        assertTrue(caption("ch06-dfs", Event.Layout.GRAPH).startsWith("逻辑结构：Graph（undirected，裸邻接矩阵 "),
                caption("ch06-dfs", Event.Layout.GRAPH));
    }

    @Test
    @DisplayName("英文模式：只换类型名 —— note / 报错 / 三档判定文案 两种模式完全相同")
    void onlyTypeNamesChange() {
        Driver.RunResult zh = sample("bitree-inorder");
        StringBuilder zhNotes = new StringBuilder();
        for (Event e : zh.events()) {
            zhNotes.append(e.note()).append('\n');
        }
        String zhErrors = Driver.run("int main() { int x = ; }", true, LaunchConfig.none())
                .error().format();

        Terms.setLang("en");
        Driver.RunResult en = sample("bitree-inorder");
        StringBuilder enNotes = new StringBuilder();
        for (Event e : en.events()) {
            enNotes.append(e.note()).append('\n');
        }
        String enErrors = Driver.run("int main() { int x = ; }", true, LaunchConfig.none())
                .error().format();

        assertEquals(zhNotes.toString(), enNotes.toString(), "note 不该因语言设置变化");
        assertEquals(zhErrors, enErrors, "报错文本不该因语言设置变化");
        // 三档判定也不受语言影响
        Terms.setLang("zh");
        String zhBadge = com.dsviz.core.driver.InputVerdict.judge("class A { };", true).badge();
        Terms.setLang("en");
        String enBadge = com.dsviz.core.driver.InputVerdict.judge("class A { };", true).badge();
        assertEquals(zhBadge, enBadge, "三档判定角标不该变");
    }

    @Test
    @DisplayName("括号配对（TASK-0021）：en 的括号/冒号/逗号都是半角且成对；zh 仍全角成对")
    void bracketsPairInBothLanguages() {
        for (String lang : new String[]{"zh", "en"}) {
            Terms.setLang(lang);
            String a = last(sample("huffman"), Event.Layout.TREE).caption();
            String b = caption("seqlist-insert", Event.Layout.LIST);
            for (String c : new String[]{a, b}) {
                if ("en".equals(lang)) {
                    assertEquals(count(c, '('), count(c, ')'), "en 半角括号必须成对：" + c);
                    assertEquals(0, count(c, '（'), "en 不该出现全角左括号：" + c);
                    assertEquals(0, count(c, '）'), "en 不该出现全角右括号：" + c);
                } else {
                    assertEquals(count(c, '（'), count(c, '）'), "zh 全角括号必须成对：" + c);
                }
            }
        }
    }

    private static int count(String s, char ch) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ch) {
                n++;
            }
        }
        return n;
    }

    @Test
    @DisplayName("开关语义：默认 zh；非 en 的值一律按 zh；改后下一次运行生效")
    void switcherSemantics() {
        assertEquals("zh", Terms.lang());
        Terms.setLang("en");
        assertTrue(Terms.isEnglish());
        Terms.setLang("fr");
        assertEquals("zh", Terms.lang(), "不认识的值按中文（旧配置缺字段也走默认）");
        Terms.setLang(null);
        assertEquals("zh", Terms.lang());
    }
}

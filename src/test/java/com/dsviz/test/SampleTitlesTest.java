/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.ui.SampleCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TASK-0022：示例下拉框的「id（英文 slug）→ 中文标题」。
 *
 * <p>三条口径：55 条全覆盖且都有中文名、标题互不重复、未知 id 原样返回不抛异常。
 */
class SampleTitlesTest {

    /** 与 MainApp.SAMPLES 同一份顺序（id 一个都不能变）。 */
    private static final List<String> IDS = List.of(
            "seqlist-insert", "seqlist-delete", "singly-build", "singly-build-head",
            "singly-insert", "singly-delete",
            "circular", "double-insert", "static-list",
            "seqstack", "cirqueue", "linkqueue",
            "matrix2d", "symmatrix", "sparse", "sparse-transpose",
            "bitree-preorder", "bitree-inorder", "bitree-postorder", "bitree-level",
            "bitree-visit", "threaded", "trilist", "seqtree", "huffman",
            "mgraph-dfs", "mgraph-bfs", "algraph-dfs", "algraph-bfs",
            "bst-create", "bst-search", "bst-delete", "avl-rotate",
            "seq-search", "hash-linear", "hash-chain",
            "sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
            "sort-select", "sort-heap", "sort-merge",
            "sort-demo-interactive", "getchar-echo",
            "graph-prim", "graph-kruskal", "graph-dijkstra", "graph-floyd",
            "graph-topo", "graph-topo-cycle", "graph-critical", "ch05-huffman", "ch06-dfs", "ch06-dijkstra");

    @Test
    @DisplayName("① 全覆盖：55 个 id 都有中文标题、不是英文 slug、且与 samples/*.c 对得上")
    void allHaveChineseTitle() {
        assertEquals(55, IDS.size(), "示例数应为 55");
        assertEquals(55, SampleCatalog.count(), "SampleCatalog 条数应为 55");
        int found = 0;
        for (String id : IDS) {
            String t = SampleCatalog.titleOf(id);
            assertTrue(t != null && !t.isBlank(), "缺少标题：" + id);
            assertTrue(t.matches(".*[\\u4e00-\\u9fff].*"), "标题应含中文：" + id + " → " + t);
            assertTrue(!t.matches("^[A-Za-z].*[a-zA-Z-].*") || t.matches(".*[\\u4e00-\\u9fff].*"),
                    "标题不该只是英文 slug：" + t);
            assertTrue(Files.exists(Path.of("src/main/resources/samples/" + id + ".c")),
                    "样本文件不存在：" + id + ".c");
            found++;
        }
        assertEquals(55, found);
        // SampleCatalog 的 id 与 SAMPLES 顺序完全一致
        assertEquals(IDS, SampleCatalog.ids());
    }

    @Test
    @DisplayName("② 不重名；未知 id 原样返回；idOfTitle 能反查")
    void titlesAreUniqueAndUnknownSafe() {
        Set<String> seen = new HashSet<>();
        for (String id : IDS) {
            String t = SampleCatalog.titleOf(id);
            assertTrue(seen.add(t), "标题重复：" + t);
            // 反查必须回到同一个 slug
            assertEquals(id, SampleCatalog.idOfTitle(t), "反查失败：" + t);
        }
        assertEquals(55, seen.size());
        assertEquals("no-such", SampleCatalog.titleOf("no-such"), "未知 id 原样返回");
        assertEquals("不存在的标题", SampleCatalog.idOfTitle("不存在的标题"), "未知标题原样返回");
        assertEquals("", SampleCatalog.titleOf(null));
    }

    @Test
    @DisplayName("③ 标题长度 ≤ 18（最长一条是「裸矩阵 Dijkstra（ch06）」；下拉框已加宽到 200）")
    void titlesFitInDropdown() {
        for (String id : IDS) {
            String t = SampleCatalog.titleOf(id);
            assertTrue(t.length() <= 18, "标题过长（>18）：" + t + " len=" + t.length());
        }
        int max = 0;
        for (String t : SampleCatalog.titles()) {
            max = Math.max(max, t.length());
        }
        System.out.println("[sample-titles] max title length = " + max);
    }
}

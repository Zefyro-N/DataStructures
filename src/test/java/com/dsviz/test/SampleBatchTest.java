/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P2 批量验收（TASK-0002 §五-5）：23 个示例<b>全部跑通</b>（无 error、帧数 &gt; 0）。
 *
 * <p>这份清单即 UI 下拉框里的全部示例（26 个文件覆盖 23 个算法编号）。
 */
class SampleBatchTest {

    static final List<String> SAMPLES = List.of(
            "seqlist-insert", "seqlist-delete", "singly-build", "singly-insert", "singly-delete",
            "circular", "double-insert", "static-list",
            "seqstack", "cirqueue", "linkqueue",
            "matrix2d", "symmatrix", "sparse",
            "bitree-preorder", "bitree-inorder", "bitree-postorder", "bitree-level",
            "threaded", "trilist", "seqtree", "huffman",
            "mgraph-dfs", "mgraph-bfs", "algraph-dfs", "algraph-bfs",
            "singly-build-head", "sparse-transpose", "bitree-visit",
            "bst-create", "bst-search", "bst-delete", "avl-rotate",
            "seq-search", "hash-linear", "hash-chain",
            "sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
            "sort-select", "sort-heap", "sort-merge",
            "sort-demo-interactive", "getchar-echo",
            "graph-prim", "graph-kruskal", "graph-dijkstra", "graph-floyd",
            "graph-topo", "graph-topo-cycle", "graph-critical", "ch05-huffman", "ch06-dfs", "ch06-dijkstra");

    static Stream<String> samples() {
        return SAMPLES.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    @DisplayName("示例跑通：无 error、帧数 > 0、每帧有行号与说明")
    void runs(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        assertNull(r.error());
        assertTrue(r.events().size() > 0, name + " 没有产出任何帧");
        assertNotNull(r.entry(), name + " 没有入口");
        r.events().forEach(e -> {
            assertTrue(e.line() >= 1, name + " 第 " + e.seq() + " 帧行号非法");
            assertNotNull(e.note());
        });
    }
}

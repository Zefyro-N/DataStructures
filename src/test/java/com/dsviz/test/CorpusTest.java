/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.driver.LaunchConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 语料回归（TASK-0005 §三-6 / §五-2）：7 份真实作业，判定准确率必须 100%，
 * 其中 4 份①档必须<b>真跑完</b>（不只是判定为①档）。
 *
 * <p>语料是<b>只读</b>的：包括 `ex3/ex4/ex5` 的 UTF-8 BOM 都原样保留。
 * 判定器不许靠后缀判（`.cpp` 里也有纯 C 代码）。
 */
class CorpusTest {

    /** 语料 → 期望档位（16 份：7 份早期 + 9 份 Owner 提供的 AI 生成代码）。 */
    private static final Object[][] CORPUS = {
            // ---- 早期 7 份 ----
            {"ex3-bintree.cpp", InputVerdict.Tier.READY},
            {"ex4-graph.cpp", InputVerdict.Tier.READY},
            {"ex5-sortsearch.cpp", InputVerdict.Tier.READY},
            {"sort-demo-interactive.c", InputVerdict.Tier.READY},
            {"legacy-seqlist.cpp", InputVerdict.Tier.NEEDS_ADAPT},
            {"oop-cat.cpp", InputVerdict.Tier.OUT_OF_SCOPE},
            {"out-of-scope-file-io.c", InputVerdict.Tier.OUT_OF_SCOPE},
            // ---- TASK-0008 新增 9 份（第 2–8 章） ----
            {"ch02-linklist-delete.c", InputVerdict.Tier.READY},
            {"ch03-bracket-stack.c", InputVerdict.Tier.READY},
            {"ch03-circular-queue.c", InputVerdict.Tier.READY},
            {"ch04-kmp.c", InputVerdict.Tier.READY},
            {"ch05-bitree.c", InputVerdict.Tier.READY},
            {"ch05-huffman.c", InputVerdict.Tier.READY},
            {"ch06-bfs.c", InputVerdict.Tier.READY},
            {"ch07-bst.c", InputVerdict.Tier.READY},
            {"ch08-heapsort.c", InputVerdict.Tier.READY},
            // ---- TASK-0009 新增 30 份（第 2–8 章 + 综合） ----
            {"ch02-seqlist-ops.c", InputVerdict.Tier.READY},
            {"ch02-head-insert.c", InputVerdict.Tier.READY},
            {"ch02-dlist-insert.c", InputVerdict.Tier.READY},
            {"ch02-merge-list.c", InputVerdict.Tier.READY},
            {"ch02-josephus.c", InputVerdict.Tier.READY},
            {"ch03-postfix.c", InputVerdict.Tier.READY},
            {"ch03-pascal-queue.c", InputVerdict.Tier.READY},
            {"ch03-deque.c", InputVerdict.Tier.READY},
            {"ch05-inorder-nr.c", InputVerdict.Tier.READY},
            {"ch05-postorder-nr.c", InputVerdict.Tier.READY},
            {"ch05-count-leaves.c", InputVerdict.Tier.READY},
            {"ch05-swap-tree.c", InputVerdict.Tier.READY},
            {"ch05-thread-tree.c", InputVerdict.Tier.READY},
            {"ch05-tree-width.c", InputVerdict.Tier.READY},
            {"ch05-leftchild-rightsibling.c", InputVerdict.Tier.READY},
            {"ch06-dfs.c", InputVerdict.Tier.READY},
            {"ch06-topo.c", InputVerdict.Tier.READY},
            {"ch06-prim.c", InputVerdict.Tier.READY},
            {"ch06-dijkstra.c", InputVerdict.Tier.READY},
            {"ch06-floyd.c", InputVerdict.Tier.READY},
            {"ch06-union-find-cycle.c", InputVerdict.Tier.READY},
            {"ch07-hash-probe.c", InputVerdict.Tier.READY},
            {"ch07-seq-search-sentinel.c", InputVerdict.Tier.READY},
            {"ch07-avl-text.c", InputVerdict.Tier.READY},
            {"ch08-select-sort.c", InputVerdict.Tier.READY},
            {"ch08-bininsert-sort.c", InputVerdict.Tier.READY},
            {"ch08-radix-text.c", InputVerdict.Tier.READY},
            {"ch08-bubble-opt.c", InputVerdict.Tier.READY},
            {"ch08-loser-tree-text.c", InputVerdict.Tier.READY},
            {"misc-knapsack.c", InputVerdict.Tier.READY},
    };

    static String load(String name) {
        try (InputStream in = CorpusTest.class.getResourceAsStream("/corpus/" + name)) {
            assertNotNull(in, "语料缺失：" + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError("读不到语料 " + name, e);
        }
    }

    @Test
    @DisplayName("46 份语料判定准确率 100%（档位与期望一一对应）")
    void tiersAreCorrect() {
        StringBuilder report = new StringBuilder();
        int ok = 0;
        for (Object[] row : CORPUS) {
            String name = (String) row[0];
            InputVerdict.Tier expect = (InputVerdict.Tier) row[1];
            InputVerdict.Verdict v = InputVerdict.judge(load(name), true);
            report.append(name).append(" → ").append(v.badge()).append("（期望 ")
                  .append(expect).append("）  ").append(v.summary()).append('\n');
            assertEquals(expect, v.tier(), name + " 档位判错：\n" + InputVerdict.describe(v));
            ok++;
        }
        assertEquals(46, ok, "语料份数必须是 46");
    }

    @Test
    @DisplayName("①档 43 份必须真跑完（无错误、帧数 > 0、stdout 非空）")
    void readyTierActuallyRuns() {
        // TASK-0008 新增的 9 份：第 2–8 章，全部无输入、直接跑完
        for (String n : new String[]{"ch02-linklist-delete", "ch03-bracket-stack",
                "ch03-circular-queue", "ch04-kmp", "ch05-bitree", "ch05-huffman",
                "ch06-bfs", "ch07-bst", "ch08-heapsort"}) {
            assertRuns(n + ".c", List.of());
        }
        // TASK-0009 新增 30 份（都是无输入、直接跑完）
        for (String n : new String[]{"ch02-seqlist-ops", "ch02-head-insert", "ch02-dlist-insert",
                "ch02-merge-list", "ch02-josephus", "ch03-postfix", "ch03-pascal-queue",
                "ch03-deque", "ch05-inorder-nr", "ch05-postorder-nr", "ch05-count-leaves",
                "ch05-swap-tree", "ch05-thread-tree", "ch05-tree-width",
                "ch05-leftchild-rightsibling", "ch06-dfs", "ch06-topo", "ch06-prim",
                "ch06-dijkstra", "ch06-floyd", "ch06-union-find-cycle", "ch07-hash-probe",
                "ch07-seq-search-sentinel", "ch07-avl-text", "ch08-select-sort",
                "ch08-bininsert-sort", "ch08-radix-text", "ch08-bubble-opt",
                "ch08-loser-tree-text", "misc-knapsack"}) {
            assertRuns(n + ".c", List.of());
        }
        // 输入：ex3 一棵树、ex4 5 点 4 边、ex5 与样板示例用菜单 1 + 关键字 42
        assertRuns("ex3-bintree.cpp", List.of("AB#D##C##"));
        assertRuns("ex4-graph.cpp", List.of("5", "4", "A", "B", "C", "D", "E",
                "0", "1", "0", "2", "1", "3", "2", "4"));
        assertRuns("ex5-sortsearch.cpp", List.of("1", "42"));
        assertRuns("sort-demo-interactive.c", List.of("1", "42"));
    }

    private void assertRuns(String name, List<String> input) {
        String code = load(name);
        Driver.RunResult r = Driver.run(code, true, LaunchConfig.withInput("main", input));
        assertNull(r.error(), name + " 应该能跑完，但报错：" + (r.error() == null ? "" : r.error().format()));
        assertTrue(r.events().size() > 0, name + " 没有产出任何帧");
        assertTrue(r.stdout().length() > 0, name + " 没有任何程序输出（说明 main 提前退出了）");
    }

    @Test
    @DisplayName("③档文案必须点名 C++，不能建议用 typedef")
    void cppMessageNamesCpp() {
        InputVerdict.Verdict v = InputVerdict.judge(load("oop-cat.cpp"), true);
        String text = InputVerdict.describe(v);
        assertTrue(text.contains("C++"), "③档文案必须点明这是 C++，实际：" + text);
        assertTrue(!text.contains("用 typedef"), "不能给出「用 typedef」这种误导建议，实际：" + text);
    }

    @Test
    @DisplayName("②档（new/delete）给出的建议里必须出现 malloc/free")
    void nearMissAdviceIsConcrete() {
        InputVerdict.Verdict v = InputVerdict.judge(load("legacy-seqlist.cpp"), true);
        String text = InputVerdict.describe(v);
        assertTrue(text.contains("malloc"), "②档建议必须给出 malloc 写法，实际：" + text);
    }

    @Test
    @DisplayName("后缀不是判据：.cpp 的纯 C 代码判①档")
    void suffixIsNotEvidence() {
        assertTrue(load("ex3-bintree.cpp").contains("typedef struct"),
                "ex3 确实是 C 风格（typedef struct + malloc）");
        assertEquals(InputVerdict.Tier.READY, InputVerdict.judge(load("ex3-bintree.cpp"), true).tier());
    }

    @Test
    @DisplayName("判定耗时 ≤ 300 ms/份（不执行用户代码）")
    void judgeIsFast() {
        long worst = 0;
        for (Object[] row : CORPUS) {
            String code = load((String) row[0]);
            InputVerdict.judge(code, true);                  // 预热
            long t0 = System.nanoTime();
            InputVerdict.judge(code, true);
            worst = Math.max(worst, (System.nanoTime() - t0) / 1_000_000);
        }
        assertTrue(worst <= 300, "最慢一份判定用了 " + worst + " ms（上限 300 ms）");
    }
}

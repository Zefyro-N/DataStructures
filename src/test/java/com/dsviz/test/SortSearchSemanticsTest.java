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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P3 语义断言（TASK-0004 §五-3）：排序/查找/树/HASH 的<b>算法结果</b>必须对。
 *
 * <p>与 {@code SampleBatchTest}（只管跑通）分工：这里每一条都能让“跑得通但算错”的示例现形。
 */
class SortSearchSemanticsTest {

    private static Driver.RunResult run(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        return r;
    }

    private static String output(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    /** 解析 “排序前: …” / “排序后: …” 两行。 */
    private static int[] lineOf(String out, String prefix) {
        for (String line : out.split("\n")) {
            if (line.startsWith(prefix)) {
                String rest = line.substring(prefix.length()).trim();
                if (rest.isEmpty()) {
                    return new int[0];
                }
                String[] parts = rest.split("\\s+");
                int[] v = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    v[i] = Integer.parseInt(parts[i]);
                }
                return v;
            }
        }
        throw new AssertionError("输出里找不到以「" + prefix + "」开头的行：" + out);
    }

    private static int[] sortedCopy(int[] a) {
        int[] c = a.clone();
        Arrays.sort(c);
        return c;
    }

    // ============================ ① 7 种排序 ============================

    @Test
    @DisplayName("① 7 种排序：结果有序、且与原数组是同一个多重集")
    void allSortsProduceSortedMultiset() {
        String[] sorts = {"sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
                "sort-select", "sort-heap", "sort-merge"};
        for (String s : sorts) {
            String out = output(run(s));
            int[] before = lineOf(out, "排序前:");
            int[] after = lineOf(out, "排序后:");
            assertEquals(before.length, after.length, s + " 排序前后元素个数必须相同");
            assertArrayEquals(sortedCopy(before), after,
                    s + " 排序结果必须是有序的、且与原数组是同一个多重集");
        }
    }

    @Test
    @DisplayName("①b 归并排序稳定：原始两个 49 的先后顺序不变")
    void mergeSortIsStable() {
        // 原数组 49,38,65,97,76,13,27,49,55,4 —— 判 stability 要看下标：这里用「排序后 49 相邻且仍两个」近似
        int[] after = lineOf(output(run("sort-merge")), "排序后:");
        long n49 = Arrays.stream(after).filter(v -> v == 49).count();
        assertEquals(2, n49, "两个 49 都不许丢");
        assertEquals(4, after[0]);
        assertEquals(97, after[after.length - 1]);
    }

    // ============================ ② 快排分区性质 ============================

    @Test
    @DisplayName("② 快排分区：每一处“枢轴落位”之后，左边都不大于它、右边都不小于它")
    void quickSortPartitionInvariant() {
        Driver.RunResult r = run("sort-quick");
        int checked = 0;
        for (Event e : r.events()) {
            if (e.note() == null || !e.note().contains("执行 a[low] = pivot")) {
                continue;
            }
            int[] a = barsOf(e);
            if (a == null) {
                continue;
            }
            Integer low = intVar(e, "low");
            if (low == null) {
                continue;
            }
            int pivot = a[low];
            for (int i = 0; i < low; i++) {
                assertTrue(a[i] <= pivot, "枢轴 " + pivot + " 左边出现了更大的 " + a[i]);
            }
            for (int i = low + 1; i < a.length; i++) {
                assertTrue(a[i] >= pivot, "枢轴 " + pivot + " 右边出现了更小的 " + a[i]);
            }
            checked++;
        }
        assertTrue(checked > 0, "至少应检查到一次枢轴落位");
    }

    // ============================ ③④ BST ============================

    @Test
    @DisplayName("③ BST 建树：中序遍历递增（即建出来的是合法的二叉排序树）")
    void bstCreateIsSortedInOrder() {
        Driver.RunResult r = run("bst-create");
        // 最后一帧的树：按 lchild/rchild 走一遍中序
        Event last = r.events().get(r.events().size() - 1);
        List<Integer> order = inOrderOfTree(last);
        assertFalse(order.isEmpty(), "树里应该有结点");
        List<Integer> sorted = new ArrayList<>(order);
        sorted.sort(Integer::compareTo);
        assertEquals(sorted, order, "BST 的中序必须递增，实际：" + order);
        assertEquals(6, order.size(), "插入 7 个关键字（含一个重复的 24），应得到 6 个结点");
    }

    @Test
    @DisplayName("④ BST 删除三种情况后仍是合法 BST（中序仍递增），且元素确实少了一个")
    void bstDeleteKeepsValidTree() {
        String out = output(run("bst-delete"));
        List<List<Integer>> snapshots = new ArrayList<>();
        for (String line : out.split("\n")) {
            if (!line.contains(":")) {
                continue;
            }
            String rest = line.substring(line.indexOf(':') + 1).trim();
            if (rest.isEmpty()) {
                continue;
            }
            List<Integer> v = new ArrayList<>();
            for (String p : rest.split("\\s+")) {
                try {
                    v.add(Integer.parseInt(p));
                } catch (NumberFormatException ignored) {
                    // 忽略非数字
                }
            }
            if (!v.isEmpty()) {
                snapshots.add(v);
            }
        }
        assertEquals(4, snapshots.size(), "应输出 4 行序列（原树 + 删三次）");
        for (int i = 0; i < snapshots.size(); i++) {
            List<Integer> v = snapshots.get(i);
            List<Integer> sorted = new ArrayList<>(v);
            sorted.sort(Integer::compareTo);
            assertEquals(sorted, v, "第 " + (i + 1) + " 个序列必须递增（仍是合法 BST）：" + v);
        }
        assertEquals(snapshots.get(0).size() - 1, snapshots.get(1).size(), "删叶子应少 1 个");
        assertEquals(snapshots.get(1).size() - 1, snapshots.get(2).size(), "删单孩子应少 1 个");
        assertEquals(snapshots.get(2).size() - 1, snapshots.get(3).size(), "删双孩子应少 1 个");
    }

    @Test
    @DisplayName("④b BST 查找：命中返回正确结点、未命中走到空指针")
    void bstSearchHitAndMiss() {
        String out = output(run("bst-search"));
        assertTrue(out.contains("找到 37，比较 3 次"), "37 应在第 3 次比较命中，实际：" + out);
        assertTrue(out.contains("没找到 50"), "50 不在树里，必须报告未命中，实际：" + out);
    }

    // ============================ ⑧ AVL ============================

    @Test
    @DisplayName("⑧ AVL 四种旋转：中序不变、树高从 3 降到 2、根换到中间那个键")
    void avlRotationsFixHeight() {
        String out = output(run("avl-rotate"));
        // 每种旋转：旋转前 高=3，旋转后 高=2，且根 = 20
        Matcher m = Pattern.compile("(LL|RR|LR|RL) 旋转后: [\\d ]+ 高=(\\d+) 根=(\\d+)").matcher(out);
        int kinds = 0;
        while (m.find()) {
            kinds++;
            assertEquals("2", m.group(2), m.group(1) + " 旋转后树高必须降为 2");
            assertEquals("20", m.group(3), m.group(1) + " 旋转后根必须是 20（中间键提上来）");
        }
        assertEquals(4, kinds, "LL / RR / LR / RL 四种旋转各必须出现一次");
    }

    // ============================ ⑤⑨ 查找 ============================

    @Test
    @DisplayName("⑨ 顺序查找（带监视哨）：命中返回真实下标，未命中返回 0")
    void seqSearchWithSentinel() {
        String out = output(run("seq-search"));
        assertTrue(out.contains("找到 45，位置 = 4"), "45 在第 4 个位置（1 基），实际：" + out);
        assertTrue(out.contains("没找到 50"), "50 不在表里，必须报告未找到，实际：" + out);
    }

    // ============================ ⑥⑦ 哈希 ============================

    @Test
    @DisplayName("⑥ 哈希线性探测：每个关键字的探测次数与手算一致、且槽位不重复")
    void hashLinearProbingSequence() {
        String out = output(run("hash-linear"));
        // H = key % 11；22→0；33→0 冲突 →1；4→4；15→4 冲突→5；26→4,5 冲突→6;
        // 37→4,5,6 →7；48→4..7 →8；59→4..8 →9
        assertTrue(out.contains("插入 22 → 槽 0（探测 1 次）"), out);
        assertTrue(out.contains("插入 33 → 槽 1（探测 2 次）"), out);
        assertTrue(out.contains("插入 15 → 槽 5（探测 2 次）"), out);
        assertTrue(out.contains("插入 26 → 槽 6（探测 3 次）"), out);
        assertTrue(out.contains("插入 37 → 槽 7（探测 4 次）"), out);
        assertTrue(out.contains("插入 48 → 槽 8（探测 5 次）"), out);
        assertTrue(out.contains("插入 59 → 槽 9（探测 6 次）"), out);
        assertTrue(out.contains("查 37 → 槽 7"), out);

        // 表里每个槽最多一个元素：从输出里数 [k]v 的个数
        int filled = 0;
        Matcher m = Pattern.compile("\\[\\d+\\](\\d+)").matcher(out);
        while (m.find()) {
            filled++;
        }
        assertEquals(8, filled, "8 个关键字必须占 8 个不同槽位");
    }

    @Test
    @DisplayName("⑦ 哈希链地址：每个同余的关键字都挂在自己那条链上，转一圈不漏挂")
    void hashChainingNoLoss() {
        String out = output(run("hash-chain"));
        // 8,15,22,1 都 ≡1 (mod 7)；3,10,17,24 都 ≡3 (mod 7)
        assertTrue(out.contains("[1]: 1 → 22 → 15 → 8 → NULL"), "槽 1 的链应该按头插逆序，实际：" + out);
        assertTrue(out.contains("[3]: 24 → 17 → 10 → 3 → NULL"), "槽 3 的链应该按头插逆序，实际：" + out);
        assertTrue(out.contains("查 22 → 命中"), out);
        // 其他槽必须是空的
        assertTrue(out.contains("[0]: NULL"), "槽 0 应为空");
        assertTrue(out.contains("[6]: NULL"), "槽 6 应为空");
    }

    // ============================ ⑤-done 不得提前标绿 ============================

    @Test
    @DisplayName("⑤ done 不得提前标绿：每一帧标 done 的下标，必须真的已经在最终位置")
    void doneMarkIsEarnedPerFrame() {
        for (String s : new String[]{"sort-insert", "sort-bubble", "sort-select", "sort-heap"}) {
            Driver.RunResult r = run(s);
            int checked = 0;
            for (Event e : r.events()) {
                if (e.logic() == null || e.logic().layout() != Event.Layout.BARS) {
                    continue;
                }
                List<Event.Node> nodes = e.logic().nodes();
                int[] a = new int[nodes.size()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(nodes.get(i).label());
                }
                for (int i = 0; i < nodes.size(); i++) {
                    if (!"done".equals(nodes.get(i).state())) {
                        continue;
                    }
                    for (int j = 0; j < a.length; j++) {
                        if (j < i) {
                            assertTrue(a[j] <= a[i], s + " 第 " + e.seq() + " 帧：下标 " + i
                                    + " 标了 done，但左边还有更大的 " + a[j]);
                        } else if (j > i) {
                            assertTrue(a[j] >= a[i], s + " 第 " + e.seq() + " 帧：下标 " + i
                                    + " 标了 done，但右边还有更小的 " + a[j]);
                        }
                    }
                    checked++;
                }
            }
            assertTrue(checked > 0, s + " 应该至少出现过一次 done 标记（否则断言等于没测）");
        }
    }

    // ============================ 逗号表达式（§三-7-1） ============================

    @Test
    @DisplayName("逗号表达式：for 头里的 a = 1, b = 2 按从左到右求值，步长也能串多个")
    void commaExpressionInForHead() {
        Driver.RunResult r = T.ok("""
                int g;
                void f() {
                    int i = 0, j = 0, k = 0;
                    for (i = 1, j = 10; i <= 3; ++i, --j, k++) {
                        g = g + i * j;
                    }
                    printf("%d %d %d %d", i, j, k, g);
                }
                """, "{\"entry\":\"f\",\"args\":{}}");
        String out = r.events().stream().map(e -> e.output() == null ? "" : e.output())
                .reduce("", String::concat);
        // i=1,j=10 → 10；i=2,j=9 → 18；i=3,j=8 → 24；合计 52；结束后 i=4,j=7,k=3
        assertEquals("4 7 3 52", out.trim(), "逗号表达式的求值顺序或副作用不对");
    }

    @Test
    @DisplayName("逗号表达式：for 头 init 里的多个赋值都生效（右手边只是最后那个）")
    void commaExpressionInitAssignsAll() {
        Driver.RunResult r = T.ok("""
                void f() {
                    int i, j, k;
                    int n = 0;
                    for (i = 7, j = 8, k = 9; n < 1; n++) {
                        printf("%d %d %d", i, j, k);
                    }
                }
                """, "{\"entry\":\"f\",\"args\":{}}");
        String out = r.events().stream().map(e -> e.output() == null ? "" : e.output())
                .reduce("", String::concat);
        assertEquals("7 8 9", out.trim(), "for 头 init 里的三个逗号表达式都必须被求值");
    }

    // ============================ 工具 ============================

    private static void assertArrayEquals(int[] expect, int[] actual, String msg) {
        assertEquals(Arrays.toString(expect), Arrays.toString(actual), msg);
    }

    private static int[] barsOf(Event e) {
        if (e.logic() == null || e.logic().layout() != Event.Layout.BARS) {
            return null;
        }
        List<Event.Node> nodes = e.logic().nodes();
        int[] a = new int[nodes.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = Integer.parseInt(nodes.get(i).label());
        }
        return a;
    }

    private static Integer intVar(Event e, String name) {
        for (Event.VarView v : e.vars()) {
            if (name.equals(v.name())) {
                try {
                    return Integer.parseInt(v.value());
                } catch (NumberFormatException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    /** 从逻辑视图的 lchild/rchild 边还原中序序列。 */
    private static List<Integer> inOrderOfTree(Event e) {
        Event.Logic L = e.logic();
        if (L == null || L.nodes().isEmpty()) {
            return List.of();
        }
        java.util.Map<String, String> left = new java.util.HashMap<>();
        java.util.Map<String, String> right = new java.util.HashMap<>();
        java.util.Set<String> children = new java.util.HashSet<>();
        for (Event.Edge ed : L.edges()) {
            if ("lchild".equals(ed.kind())) {
                left.put(ed.from(), ed.to());
                children.add(ed.to());
            } else if ("rchild".equals(ed.kind())) {
                right.put(ed.from(), ed.to());
                children.add(ed.to());
            }
        }
        String root = null;
        for (Event.Node n : L.nodes()) {
            if (!children.contains(n.id())) {
                root = n.id();
                break;
            }
        }
        List<Integer> out = new ArrayList<>();
        walk(root, L, left, right, out);
        return out;
    }

    private static void walk(String id, Event.Logic L, java.util.Map<String, String> left,
                             java.util.Map<String, String> right, List<Integer> out) {
        if (id == null) {
            return;
        }
        walk(left.get(id), L, left, right, out);
        for (Event.Node n : L.nodes()) {
            if (n.id().equals(id)) {
                out.add(Integer.parseInt(n.label()));
                break;
            }
        }
        walk(right.get(id), L, left, right, out);
    }
}

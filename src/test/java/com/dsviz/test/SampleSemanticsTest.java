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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 示例<b>算法结果</b>断言（TASK-0003 §五-2）。
 *
 * <p>与 {@link SampleBatchTest} 的分工：那边只保证「能跑完、没报错」，
 * 这边保证「跑出来的东西是对的」——头插法必须真的逆序、转置必须真的把 (i,j) 换成 (j,i)、
 * 哈夫曼编码必须真的两两不互为前缀。空壳示例在这边会立刻现形。
 */
class SampleSemanticsTest {

    private static Driver.RunResult run(String name) {
        String code = Driver.resource("/samples/" + name + ".c");
        LaunchConfig cfg = LaunchConfig.parse(Driver.resource("/samples/" + name + ".json"));
        Driver.RunResult r = Driver.run(code, true, cfg);
        if (r.error() != null) {
            throw new AssertionError(name + " 运行失败：" + r.error().format());
        }
        return r;
    }

    /** 全部帧的 printf 输出拼起来。 */
    private static String output(Driver.RunResult r) {
        StringBuilder sb = new StringBuilder();
        for (Event e : r.events()) {
            sb.append(e.output() == null ? "" : e.output());
        }
        return sb.toString();
    }

    /**
     * 链表逻辑视图里的数据序列：跳过带主结点（数据为 0 的伪结点），按逻辑顺序取 label。
     */
    private static List<String> listLabels(String sample) {
        Driver.RunResult r = run(sample);
        Event last = r.events().get(r.events().size() - 1);
        assertNotNull(last.logic(), sample + " 最后一帧没有逻辑结构");
        assertEquals(Event.Layout.LIST, last.logic().layout(), sample + " 应该是 LIST 布局");
        List<String> out = new ArrayList<>();
        List<Event.Node> nodes = last.logic().nodes();
        for (int i = 0; i < nodes.size(); i++) {
            String label = nodes.get(i).label();
            if (i == 0 && "0".equals(label)) {
                continue;                       // 头结点：数据域是 0
            }
            out.add(label);
        }
        return out;
    }

    @Test
    @DisplayName("① 头插法建表：最终序列是输入的反序（4,3,2,1）")
    void headInsertIsReversed() {
        assertEquals(List.of("4", "3", "2", "1"), listLabels("singly-build-head"),
                "头插法应该把每个新结点插在表头，所以 1..4 最后是 4,3,2,1");
    }

    @Test
    @DisplayName("② 尾插法建表（对照）：最终序列是输入顺序（1,2,3,4）")
    void tailInsertIsInOrder() {
        assertEquals(List.of("1", "2", "3", "4"), listLabels("singly-build"),
                "尾插法应该把每个新结点接在表尾，所以 1..4 最后是 1,2,3,4");
    }

    @Test
    @DisplayName("③ 快速转置：T.tu == M.tu、行列数互换、每个 (i,j,e) 变成 (j,i,e)")
    void transposeSwapsIndices() {
        String out = output(run("sparse-transpose"));
        List<int[]> m = triples(out, "转置前");
        List<int[]> t = triples(out, "转置后");
        assertEquals(4, m.size(), "转置前应有 4 个非零元");
        assertEquals(m.size(), t.size(), "转置前后的非零元个数必须相同（tu 相等）");

        for (int[] mt : m) {
            boolean found = false;
            for (int[] tt : t) {
                if (tt[0] == mt[1] && tt[1] == mt[0] && tt[2] == mt[2]) {
                    found = true;
                    break;
                }
            }
            assertTrue(found, "M 的 (" + mt[0] + "," + mt[1] + "," + mt[2]
                    + ") 转置后应该出现 (" + mt[1] + "," + mt[0] + "," + mt[2] + ")");
        }
        assertTrue(out.contains("Transpose") || out.contains("转置后 T(5 x 4"),
                "行列数应该互换：4x5 → 5x4，实际输出：" + out);
    }

    @Test
    @DisplayName("④ 转置确实用了教材的 num[] / cpot[] 辅助数组，且 cpot 按列累计后逐列后移")
    void transposeUsesNumAndCpot() {
        Driver.RunResult r = run("sparse-transpose");
        Event withNum = null;
        Event firstCpot = null;
        Event lastCpot = null;
        for (Event e : r.events()) {
            Event.BlockView num = block(e, "num");
            Event.BlockView cpot = block(e, "cpot");
            if (num != null && withNum == null) {
                withNum = e;
            }
            if (cpot != null) {
                if (firstCpot == null && cell(cpot, "cpot[4]") != null && cell(cpot, "cpot[4]") == 4) {
                    firstCpot = e;      // 累计值算完的那一帧：1,2,3,4
                }
                lastCpot = e;           // FastTransposeSMatrix 里最后一帧
            }
        }
        assertNotNull(withNum, "内存里应该有 num[] 辅助数组（教材 4.3 快速转置的列计数）");
        assertNotNull(firstCpot, "cpot[] 累计到 cpot[4]=4 的那一帧应该存在（cpot[col]=cpot[col-1]+num[col-1]）");
        assertNotNull(lastCpot, "内存里应该有 cpot[] 辅助数组（每列首个非零元的存放位置）");

        // num[1..4]：M 的 4 列各有 1 个非零元 —— 列计数与教材算法一致
        // （在 cpot 累计完成的那一帧读：此时计数循环已经跑完）
        Event.BlockView num = block(firstCpot, "num");
        assertNotNull(num, "cpot 累计完成时 num[] 应该还在作用域里");
        assertEquals(1, cell(num, "num[1]"));
        assertEquals(1, cell(num, "num[2]"));
        assertEquals(1, cell(num, "num[3]"));
        assertEquals(1, cell(num, "num[4]"));

        // 累计完成后：cpot = 1,2,3,4（每列首个非零元的存放位置）
        Event.BlockView cp0 = block(firstCpot, "cpot");
        assertEquals(1, cell(cp0, "cpot[1]"));
        assertEquals(2, cell(cp0, "cpot[2]"));
        assertEquals(3, cell(cp0, "cpot[3]"));
        assertEquals(4, cell(cp0, "cpot[4]"));

        // 扫描完全部非零元后：每列位置都被 ++cpot[col] 推后一位，变成 2,3,4,5
        Event.BlockView cp1 = block(lastCpot, "cpot");
        assertEquals(2, cell(cp1, "cpot[1]"), "每列插一个元素后 cpot[1] 应后移一位");
        assertEquals(3, cell(cp1, "cpot[2]"));
        assertEquals(4, cell(cp1, "cpot[3]"));
        assertEquals(5, cell(cp1, "cpot[4]"));
    }

    @Test
    @DisplayName("⑤ 哈夫曼：7 个叶子每个都有一个非空编码串，且根权值 = 各权值之和")
    void huffmanEveryLeafHasCode() {
        String out = output(run("huffman"));
        List<String> codes = codes(out);
        assertEquals(7, codes.size(), "7 个叶子应该有 7 个编码，实际输出：\n" + out);
        codes.forEach(c -> assertFalse(c.isEmpty(), "编码不能为空"));
        assertTrue(out.contains("根结点 HT[13].weight = 89"),
                "根权值应为 5+29+7+8+14+23+3 = 89，实际输出：\n" + out);
    }

    @Test
    @DisplayName("⑥ 哈夫曼编码满足前缀性质：没有任何一个编码是另一个的前缀")
    void huffmanCodesArePrefixFree() {
        List<String> codes = codes(output(run("huffman")));
        assertTrue(codes.size() >= 2, "至少要有两个编码才能谈前缀性质");
        for (String a : codes) {
            for (String b : codes) {
                if (a.equals(b)) {
                    continue;
                }
                assertFalse(b.startsWith(a),
                        "编码 '" + a + "' 是 '" + b + "' 的前缀 —— 哈夫曼编码必须前缀无关");
            }
        }
    }

    @Test
    @DisplayName("⑦ 函数指针：PreOrderTraverse + PrintElement 的输出与直接递归的先序完全一致")
    void visitFunctionPointerMatchesPreorder() {
        String viaPtr = output(run("bitree-visit")).trim();
        String direct = output(run("bitree-preorder")).trim();
        assertEquals(direct, viaPtr,
                "用函数指针 visit 遍历的结果必须和直接 printf 的先序一致");
    }

    // ============================ 小工具 ============================

    private static List<int[]> triples(String out, String after) {
        int at = out.indexOf(after);
        assertTrue(at >= 0, "输出里找不到「" + after + "」，实际：" + out);
        int end = out.indexOf('\n', at);
        String line = end < 0 ? out.substring(at) : out.substring(at, end);
        List<int[]> list = new ArrayList<>();
        Matcher m = Pattern.compile("\\((\\d+),(\\d+),(\\d+)\\)").matcher(line);
        while (m.find()) {
            list.add(new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3))});
        }
        return list;
    }

    private static List<String> codes(String out) {
        List<String> list = new ArrayList<>();
        Matcher m = Pattern.compile("code=(\\S+)").matcher(out);
        while (m.find()) {
            list.add(m.group(1));
        }
        return list;
    }

    private static Event.BlockView block(Event e, String tag) {
        for (Event.BlockView b : e.blocks()) {
            if (tag.equals(b.tag())) {
                return b;
            }
        }
        return null;
    }

    private static Integer cell(Event.BlockView b, String key) {
        for (Event.CellView c : b.cells()) {
            if (key.equals(c.k())) {
                return Integer.parseInt(c.v());
            }
        }
        return null;
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

/**
 * 数据结构<b>类型名称</b>的中/英对照表（TASK-0020）。
 *
 * <p><b>范围刻意做到最小</b>（Owner 裁决）：只翻"类型名"本身，括号里的解释、
 * 顶点数/边数、数量词、`note`、报错文本、三档判定文案**一律保持中文**——
 * 不是双语界面，也不引资源包 / I18n 框架。
 *
 * <p><b>中文模式下输出必须与之前一字不差</b>：下面每个条目的 {@code zh} 文本
 * 就是原来 caption 里的原样字符串（所以既有断言仍绿）。
 *
 * <p>生效时机：{@link #setLang(String)} 后，<b>下一次运行</b>生成 caption 时生效；
 * 已经生成的帧的 caption 不变（那是当时生成的文本）。
 */
public final class Terms {

    /** 术语条目：key + 中文 + English。 */
    public enum Term {
        LINKED_LIST("term.list.linked", "链表", "Linked list"),
        BINARY_TREE("term.tree.binary", "二叉树", "Binary tree"),
        /** caption 里"（数组下标表示：…）"与说明文字共用一个左括号，只替到说明词为止。 */
        BINARY_TREE_INDEXED("term.tree.binary.indexed",
                "二叉树（数组下标表示", "Binary tree (array-indexed"),
        /** 同上：caption 形如「线性表（顺序存储，5 / 20）」。 */
        SEQUENTIAL_LIST("term.list.sequential",
                "线性表（顺序存储", "Linear list (sequential storage"),
        BARS("term.bars", "条形图", "Bar chart"),
        TRIPLE_TABLE("term.triple", "三元组表", "Triple table (sparse matrix)"),
        GRAPH("term.graph", "图", "Graph"),
        GRAPH_ADJLIST("term.graph.adjlist", "图的邻接表", "Graph (adjacency list)"),
        EDGE_ARRAY("term.graph.edgelist", "边集数组", "edge list"),
        MATRIX_TABLE("term.matrix", "矩阵表格", "Matrix table"),
        DISTANCE_MATRIX("term.distance", "距离矩阵", "Distance matrix"),
        ARRAY_2D("term.array.2d", "二维数组", "2-D array"),
        DIRECTED("term.directed", "有向", "directed"),
        UNDIRECTED("term.undirected", "无向", "undirected");

        private final String key;
        private final String zh;
        private final String en;

        Term(String key, String zh, String en) {
            this.key = key;
            this.zh = zh;
            this.en = en;
        }

        public String key() {
            return key;
        }

        public String zh() {
            return zh;
        }

        public String en() {
            return en;
        }
    }

    /** 当前显示语言：{@code "zh"}（默认）或 {@code "en"}。 */
    private static volatile String lang = "zh";

    private Terms() {
    }

    /** 设置语言；任何非 {@code "en"} 的值都按中文处理（旧配置缺字段也走这里）。 */
    public static void setLang(String code) {
        lang = "en".equalsIgnoreCase(code) ? "en" : "zh";
    }

    public static String lang() {
        return lang;
    }

    public static boolean isEnglish() {
        return "en".equals(lang);
    }

    /** 按当前语言取术语文本。 */
    public static String t(Term term) {
        return isEnglish() ? term.en() : term.zh();
    }

    // ---- 标点（TASK-0021 §三-1：带括号的术语要能配成对） ----
    // 中文用全角（：，） ，英文用半角（: , )）。被拼接的"说明文字"本身保持中文不变。

    /** 术语后面接说明时的冒号：中文「：」，英文 ": "。 */
    public static String colon() {
        return isEnglish() ? ": " : "：";
    }

    /** 两项之间的逗号：中文「，」，英文 ", "。 */
    public static String comma() {
        return isEnglish() ? ", " : "，";
    }

    /** 闭合括号：中文「）」，英文 ")"。 */
    public static String rparen() {
        return isEnglish() ? ")" : "）";
    }
}

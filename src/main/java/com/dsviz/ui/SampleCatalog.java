/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 示例下拉框的<b>显示标题</b>（TASK-0022）：id（英文 slug）→ 中文名称。
 *
 * <p><b>只改显示，不改机制</b>：下拉的值仍是 slug（`seqlist-insert`、`sort-quick` …），
 * `--sample=<slug>`、`loadSample(name)`、`sampleBox.getValue()` 全部原样可用；
 * 这里只负责"把 slug 画成哪个中文名字"。
 *
 * <p>属于界面文案 ⇒ <b>不受</b>「数据结构名称：中文 / English」的开关影响（始终中文）。
 */
public final class SampleCatalog {

    /** 顺序与 {@code MainApp.SAMPLES} 一致（下拉顺序就是 SAMPLES 的顺序）。 */
    private static final Map<String, String> TITLES;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("seqlist-insert", "顺序表插入");
        m.put("seqlist-delete", "顺序表删除");
        m.put("singly-build", "单链表建表（尾插法）");
        m.put("singly-build-head", "单链表建表（头插法）");
        m.put("singly-insert", "单链表插入");
        m.put("singly-delete", "单链表删除");
        m.put("circular", "循环链表");
        m.put("double-insert", "双向链表插入");
        m.put("static-list", "静态链表");
        m.put("seqstack", "顺序栈");
        m.put("cirqueue", "循环队列");
        m.put("linkqueue", "链队列");
        m.put("matrix2d", "二维数组");
        m.put("symmatrix", "对称矩阵压缩存储");
        m.put("sparse", "稀疏矩阵三元组表");
        m.put("sparse-transpose", "稀疏矩阵转置");
        m.put("bitree-preorder", "二叉树先序遍历");
        m.put("bitree-inorder", "二叉树中序遍历");
        m.put("bitree-postorder", "二叉树后序遍历");
        m.put("bitree-level", "二叉树层序遍历");
        m.put("bitree-visit", "二叉树遍历");
        m.put("threaded", "中序线索二叉树");
        m.put("trilist", "三叉链表");
        m.put("seqtree", "顺序存储二叉树");
        m.put("huffman", "哈夫曼树");
        m.put("mgraph-dfs", "邻接矩阵深度优先遍历");
        m.put("mgraph-bfs", "邻接矩阵广度优先遍历");
        m.put("algraph-dfs", "邻接表深度优先遍历");
        m.put("algraph-bfs", "邻接表广度优先遍历");
        m.put("bst-create", "二叉排序树创建");
        m.put("bst-search", "二叉排序树查找");
        m.put("bst-delete", "二叉排序树删除");
        m.put("avl-rotate", "平衡二叉树旋转（AVL）");
        m.put("seq-search", "顺序查找");
        m.put("hash-linear", "哈希表（线性探测）");
        m.put("hash-chain", "哈希表（链地址法）");
        m.put("sort-insert", "直接插入排序");
        m.put("sort-bininsert", "折半插入排序");
        m.put("sort-bubble", "冒泡排序");
        m.put("sort-quick", "快速排序");
        m.put("sort-select", "简单选择排序");
        m.put("sort-heap", "堆排序");
        m.put("sort-merge", "归并排序");
        m.put("sort-demo-interactive", "排序演示（交互）");
        m.put("getchar-echo", "getchar 字符回显");
        m.put("graph-prim", "Prim 最小生成树");
        m.put("graph-kruskal", "Kruskal 最小生成树");
        m.put("graph-dijkstra", "Dijkstra 单源最短路径");
        m.put("graph-floyd", "Floyd 最短路径");
        m.put("graph-topo", "拓扑排序");
        m.put("graph-topo-cycle", "拓扑排序（有环反例）");
        m.put("graph-critical", "关键路径");
        m.put("ch05-huffman", "哈夫曼树（ch05）");
        m.put("ch06-dfs", "裸邻接矩阵 DFS（ch06）");
        m.put("ch06-dijkstra", "裸矩阵 Dijkstra（ch06）");
        TITLES = Collections.unmodifiableMap(m);
    }

    private SampleCatalog() {
    }

    /**
     * slug → 中文标题。未知 id（或 null）一律<b>原样返回</b>，不抛异常
     * （`--sample=` 传了未收录的名字时界面不能崩）。
     */
    public static String titleOf(String id) {
        if (id == null) {
            return "";
        }
        return TITLES.getOrDefault(id, id);
    }

    /** 反查：中文标题 → slug（ComboBox 的 StringConverter.fromString 用）；查不到原样返回。 */
    public static String idOfTitle(String title) {
        if (title == null) {
            return "";
        }
        for (Map.Entry<String, String> e : TITLES.entrySet()) {
            if (e.getValue().equals(title)) {
                return e.getKey();
            }
        }
        return title;
    }

    /** 全部条数（= 下拉框示例数）。 */
    public static int count() {
        return TITLES.size();
    }

    /** 全部 id（按下拉顺序）。 */
    public static java.util.List<String> ids() {
        return new java.util.ArrayList<>(TITLES.keySet());
    }

    /** 全部标题（按下拉顺序）。 */
    public static java.util.List<String> titles() {
        return new java.util.ArrayList<>(TITLES.values());
    }
}

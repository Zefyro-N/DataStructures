/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.event;

import java.util.List;

/**
 * <b>唯一的跨层契约</b>（DESIGN §7.2）：引擎不知道视图存在，视图不知道 C 语言存在。
 *
 * <p>三条契约要求（v1.1 补强）：
 * <ol>
 *   <li>{@code blocks.addr} 必须是 {@code Allocator} 真实分配的地址，不是伪造常量；</li>
 *   <li>{@code vars} 同时包含全局变量与当前帧局部变量，用 {@link VarView#scope} 区分；</li>
 *   <li>{@code output} 只放<b>本帧增量</b>，回放时按帧累加（否则回退时输出对不上）。</li>
 * </ol>
 *
 * @param seq    帧序号（从 1 开始，去重合并后保持首个帧的序号）
 * @param repeat 同态合并次数（1 = 没有合并）
 */
public record Event(int seq, int line, int col, Kind kind,
                    List<FrameInfo> frames, List<VarView> vars, List<BlockView> blocks,
                    String note, String output, List<StatView> stats, int repeat,
                    Logic logic) {

    /** 逻辑结构视图的布局形态（DESIGN §6.1）。 */
    public enum Layout {
        /** 横向链表 / 数组序列 */
        LIST,
        /** 垂直结构（栈） */
        VLIST,
        /** 树 */
        TREE,
        /** 图 */
        GRAPH,
        /** 二维表格（矩阵 / 邻接矩阵 / 二维数组 / 三元组表） */
        GRID,
        /** 条形图（排序 / 查找用的一维数组，柱高 = 数值） */
        BARS,
        /** 无法推断，不画 */
        NONE
    }

    /**
     * 逻辑结构快照。
     *
     * <p><b>为什么由引擎提供而不是让视图去猜</b>：「逻辑结构」是程序数据的事实（哪两个结点有边），
     * 不是渲染细节。引擎手里有类型信息，能从一个真实的内存块集合中安全地推导出结点与边；
     * 让视图用启发式去猜，一定会在邻接表/线索树这类地方猜错。视图仍<b>只依赖 Event</b>。
     */
    public record Logic(Layout layout, List<Node> nodes, List<Edge> edges,
                        List<Mark> marks, String caption) {

        public static final Logic EMPTY = new Logic(Layout.NONE, List.of(), List.of(), List.of(), "");
    }

    /**
     * 逻辑结点。
     *
     * <p>{@code state} 取值：{@code normal}（未处理）/ {@code active}（当前正在看它，如比较中）/
     * {@code swap}（本帧刚被写入，如交换中）/ {@code done}（已在最终位置，仅 BARS 与 visited 用）/ {@code dim}。
     * 所有取值都来自执行事实（写入/读取/位置判定），视图不得自行推断。
     */
    /**
     * @param addr 该结点对应的<b>内存地址</b>；{@code 0} 表示"没有对应内存对象"
     *             （如 GRAPH 的顶点，它只是一个标签）。由<b>引擎</b>填，视图不得自行推算
     *             （TASK-0017 / DESIGN v1.4 §A，Owner 已批准）。
     */
    public record Node(String id, String label, String sub, String state, int addr) {

        /** 4 参便捷构造：{@code addr = 0}（既有调用点不用改）。 */
        public Node(String id, String label, String sub, String state) {
            this(id, label, sub, state, 0);
        }
    }

    /**
     * 逻辑边。{@code kind}: next / prior / lchild / rchild / thread / link / graph。
     *
     * <p>{@code state}（DESIGN v1.3 §A，Owner 批准）：{@code normal} / {@code active}（正在判定或松弛）/
     * {@code done}（已选中：MST 边、已确定最短路的边）/ {@code dim}（被拒）/ {@code dead}。
     * 与 {@code Node.state} 同一套语义：**由引擎从真实数组值推导，视图不得自行推断**。
     */
    public record Edge(String from, String to, String kind, String label, String state) {

        /** 便捷构造：默认 {@code normal}，让既有调用点不必逐个改造。 */
        public Edge(String from, String to, String kind, String label) {
            this(from, to, kind, label, "normal");
        }
    }

    /** 指针标注（如 head / top / front / rear / p）。{@code side}: top / bottom / left / right。 */
    public record Mark(String id, String text, String side) {
    }

    /** 调用栈的一层。 */
    public record FrameInfo(String func, int line, int col, int depth) {
    }

    /** 变量（栈区 / 全局区）。{@code scope} 取值 {@code GLOBAL} 或 {@code LOCAL}。 */
    public record VarView(String name, String type, String value, int addr,
                          String ref, String scope, String state) {
    }

    /** 内存块。{@code role} 取值 {@code struct}/{@code array}/{@code node}/{@code fold}。 */
    public record BlockView(String id, int addr, int size, List<CellView> cells,
                            String state, String role, String tag) {
    }

    /** 内存块里的一个单元格。{@code ref} 指向另一个块的 id（指针域）。 */
    public record CellView(String k, String v, String ref, String state, String flag, int addr) {
    }

    /** 统计项（n / 移动次数 / 比较次数 …）。 */
    public record StatView(String k, String v) {
    }

    /** 给人看的单行摘要（事件调试面板用，P2 由四视图取代）。 */
    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append('#').append(seq)
                .append(" L").append(line).append(':').append(col)
                .append(' ').append(kind);
        if (repeat > 1) {
            sb.append(" ×").append(repeat);
        }
        if (note != null && !note.isEmpty()) {
            sb.append(" — ").append(note);
        }
        if (output != null && !output.isEmpty()) {
            sb.append("  [输出] ").append(output.replace("\n", "\\n"));
        }
        return sb.toString();
    }

    /** 找某个变量（按名字），找不到返回 null。 */
    public VarView var(String name) {
        for (VarView v : vars) {
            if (v.name().equals(name)) {
                return v;
            }
        }
        return null;
    }

    /** 找某个单元格：块 id + 字段名（+ 序号）。 */
    public CellView cell(String blockId, String field, int index) {
        for (BlockView b : blocks) {
            if (!b.id().equals(blockId)) {
                continue;
            }
            int seen = 0;
            for (CellView c : b.cells()) {
                if (c.k().equals(field)) {
                    if (seen == index) {
                        return c;
                    }
                    seen++;
                }
            }
        }
        return null;
    }
}

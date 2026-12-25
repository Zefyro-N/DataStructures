/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 帧间变化 diff（TASK-0027 §二-3，纯函数、只读 {@code Event}）。
 *
 * <p>基准是「当前帧 vs 上一条 Event」：步进、回退、跳帧后都按新的上一帧重算。
 * 只产出"哪里变了"的 id 集合（叠加标记用），<b>不改</b>任何 {@code state} 取值或布局坐标。
 * 首帧 / 上一帧为空 / seq 不连续 → 空结果（无 diff）。
 */
public final class FrameDiff {

    private FrameDiff() {
    }

    /**
     * @param newNodes     本帧新增的逻辑结点 id
     * @param newEdges     本帧新增的逻辑边（{@link #edgeKey}）
     * @param changedCells 值发生变化的单元格（{@link #cellKey}）
     * @param changedVars  值发生变化的变量名
     */
    public record Result(Set<String> newNodes, Set<String> newEdges,
                         Set<String> changedCells, Set<String> changedVars) {
        public static final Result EMPTY = new Result(Set.of(), Set.of(), Set.of(), Set.of());

        public boolean isEmpty() {
            return newNodes.isEmpty() && newEdges.isEmpty()
                    && changedCells.isEmpty() && changedVars.isEmpty();
        }
    }

    /** 逻辑边身份：from→to#kind。 */
    public static String edgeKey(Event.Edge e) {
        return e.from() + "->" + e.to() + "#" + e.kind();
    }

    /** 单元格身份：块 id @ 单元格地址 # 键名（同一块同一地址同一字段）。 */
    public static String cellKey(String blockId, Event.CellView c) {
        return blockId + "@" + c.addr() + "#" + c.k();
    }

    private static boolean valEq(String a, String b) {
        String x = a == null ? "" : a;
        String y = b == null ? "" : b;
        return x.equals(y);
    }

    private static boolean sameKeysInOrder(List<Event.CellView> a, List<Event.CellView> b) {
        for (int i = 0; i < a.size(); i++) {
            Event.CellView x = a.get(i);
            Event.CellView y = b.get(i);
            if (x.addr() != y.addr() || !valEq(x.k(), y.k())) {
                return false;
            }
        }
        return true;
    }

    /** 计算 prev → cur 的差异。prev 为 null 或 seq 不连续时返回 {@link Result#EMPTY}。 */
    public static Result compute(Event prev, Event cur) {
        if (prev == null || cur == null) {
            return Result.EMPTY;
        }
        if (cur.seq() <= prev.seq()) {
            return Result.EMPTY;
        }
        // ---- 逻辑：新增结点 / 新增边 ----
        Set<String> newNodes = new HashSet<>();
        Set<String> prevNodes = new HashSet<>();
        for (Event.Node n : prev.logic() == null ? java.util.List.<Event.Node>of() : prev.logic().nodes()) {
            prevNodes.add(n.id());
        }
        if (cur.logic() != null) {
            for (Event.Node n : cur.logic().nodes()) {
                if (!prevNodes.contains(n.id())) {
                    newNodes.add(n.id());
                }
            }
        }
        Set<String> newEdges = new HashSet<>();
        Set<String> prevEdges = new HashSet<>();
        for (Event.Edge e : prev.logic() == null ? java.util.List.<Event.Edge>of() : prev.logic().edges()) {
            prevEdges.add(edgeKey(e));
        }
        if (cur.logic() != null) {
            for (Event.Edge e : cur.logic().edges()) {
                String k = edgeKey(e);
                if (!prevEdges.contains(k)) {
                    newEdges.add(k);
                }
            }
        }
        // ---- 内存：值发生变化的格 ----
        // 快路径：同 id 的块先按「同序同键」逐格比（绝大多数帧如此）——只有真变的格才拼 cellKey 字符串
        Set<String> changedCells = new HashSet<>();
        Map<String, Event.BlockView> prevBlocks = new HashMap<>();
        for (Event.BlockView b : prev.blocks()) {
            prevBlocks.put(b.id(), b);
        }
        for (Event.BlockView b : cur.blocks()) {
            Event.BlockView pb = prevBlocks.get(b.id());
            if (pb == null) {
                continue;                       // 新块：不是「值变化」
            }
            List<Event.CellView> pcs = pb.cells();
            List<Event.CellView> ccs = b.cells();
            if (pcs.size() == ccs.size() && sameKeysInOrder(pcs, ccs)) {
                for (int i = 0; i < ccs.size(); i++) {
                    if (!valEq(pcs.get(i).v(), ccs.get(i).v())) {
                        changedCells.add(cellKey(b.id(), ccs.get(i)));
                    }
                }
            } else {
                Map<String, String> prevCells = new LinkedHashMap<>();
                for (Event.CellView c : pcs) {
                    prevCells.put(cellKey(pb.id(), c), c.v() == null ? "" : c.v());
                }
                for (Event.CellView c : ccs) {
                    String k = cellKey(b.id(), c);
                    if (prevCells.containsKey(k) && !prevCells.get(k).equals(c.v() == null ? "" : c.v())) {
                        changedCells.add(k);
                    }
                }
            }
        }
        // ---- 变量：值变化的变量名 ----
        Map<String, String> prevVars = new LinkedHashMap<>();
        for (Event.VarView v : prev.vars()) {
            prevVars.put(v.name(), v.value() == null ? "" : v.value());
        }
        Set<String> changedVars = new HashSet<>();
        for (Event.VarView v : cur.vars()) {
            String old = prevVars.get(v.name());
            if (old != null && !old.equals(v.value() == null ? "" : v.value())) {
                changedVars.add(v.name());
            }
        }
        if (newNodes.isEmpty() && newEdges.isEmpty() && changedCells.isEmpty() && changedVars.isEmpty()) {
            return Result.EMPTY;
        }
        return new Result(Set.copyOf(newNodes), Set.copyOf(newEdges),
                Set.copyOf(changedCells), Set.copyOf(changedVars));
    }
}

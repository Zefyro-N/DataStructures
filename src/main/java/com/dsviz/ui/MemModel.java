/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 内存视图的<b>纯模型</b>（TASK-0027 §二-2）：只吃 {@code Event}，不碰 JavaFX，可单测。
 *
 * <p>把一帧的 {@code BlockView} 分成三类（通用，不认任何字段名/算法名）：
 * <ul>
 *   <li><b>结构体数组表</b>（{@link Table}）：同一结构体类型的数组块，元素数 ≥ 2。
 *       两种来源都支持：
 *       a) malloc 的 {@code 结构体[n]} —— 引擎已拆成 {@code tag = "Name[i]"} 的多个 {@code role=struct} 块；
 *       b) 全局/局部 {@code struct X a[N]} / 二维结构体数组 —— 一个 {@code role=array} 块，
 *          单元格键形如 {@code a[i].field}。</li>
 *   <li><b>结构体卡片</b>（{@link #structCards(Event)}）：单个结构体块（{@code role=struct}，≥2 个字段名格，如 {@code node:A}）。</li>
 *   <li><b>原始字节块</b>（{@link #rawBlocks(Event)}）：其余（标量变量块、字符串字面量、普通数组…）。</li>
 * </ul>
 * 字段级读写高亮直接用引擎填好的 {@code CellView.state}（{@code swap}/{@code active}/{@code normal}）。
 */
public final class MemModel {

    private MemModel() {
    }

    /** 表格里的一行 = 一个数组元素（真实地址 + 该元素的全部字段格）。 */
    public record Row(int index, int addr, String blockId, List<Event.CellView> cells) {
    }

    /** 一张结构体数组表：{@code base} 为结构体/数组名，{@code fields} 为列名（按字段定义顺序）。 */
    public record Table(String base, List<String> fields, List<Row> rows) {
        public int addrOf(int row) {
            return rows.get(row).addr();
        }
    }

    private static final Pattern ELEM_TAG = Pattern.compile("^(.+)\\[(\\d+)]$");
    /** 单元格键：{@code arr[i].field} / {@code arr[i][j].field}。 */
    private static final Pattern ARR_FIELD = Pattern.compile("^([A-Za-z_]\\w*)\\[(\\d+)].*\\.([A-Za-z_]\\w*)$");

    /** 一帧内存模型的一次性分析结果（缓存进 MemView，避免每帧/每次重绘重复扫块）。 */
    public record Analysis(List<Table> tables, List<Event.BlockView> cards,
                           List<Event.BlockView> raw, boolean hasStruct) {
    }

    /** 一次扫描得到：表格 / 结构体卡片 / 原始块 / 是否有结构体可读内容。 */
    public static Analysis analyze(Event e) {
        if (e == null) {
            return new Analysis(List.of(), List.of(), List.of(), false);
        }
        List<Table> tables = computeTables(e);
        List<Event.BlockView> cards = computeCards(e, tables);
        List<Event.BlockView> raw = computeRaw(e, tables, cards);
        return new Analysis(tables, cards, raw, !tables.isEmpty() || !cards.isEmpty());
    }

    /**
     * 识别本帧的「结构体数组表」（通用）。
     *
     * <p>规则：
     * <ol>
     *   <li>多个 {@code role=struct} 块，{@code tag} 形如 {@code Name[i]}，同名的元素数 ≥ 2 ⇒ 一张表；</li>
     *   <li>一个 {@code role=array} 块，单元格键形如 {@code name[i].field} 且不同下标数 ≥ 2 ⇒ 一张表。</li>
     * </ol>
     */
    public static List<Table> tables(Event e) {
        return e == null ? List.of() : computeTables(e);
    }

    private static List<Table> computeTables(Event e) {
        List<Table> out = new ArrayList<>();
        // ---- a) malloc 拆出的 struct 块（tag = "HTNode[0]" ...） ----
        Map<String, TreeMap<Integer, Event.BlockView>> groups = new LinkedHashMap<>();
        for (Event.BlockView b : e.blocks()) {
            if (!"struct".equals(b.role()) || b.tag() == null) {
                continue;
            }
            Matcher m = ELEM_TAG.matcher(b.tag());
            if (!m.matches()) {
                continue;
            }
            String base = m.group(1);
            int idx;
            try {
                idx = Integer.parseInt(m.group(2));
            } catch (NumberFormatException ex) {
                continue;
            }
            if (b.cells().size() < 2 || !simpleFields(b.cells())) {
                continue;
            }
            groups.computeIfAbsent(base, k -> new TreeMap<>()).put(idx, b);
        }
        for (Map.Entry<String, TreeMap<Integer, Event.BlockView>> en : groups.entrySet()) {
            TreeMap<Integer, Event.BlockView> rows = en.getValue();
            if (rows.size() < 2) {
                continue;                       // 单元素不算数组（按卡片）
            }
            List<String> fields = new ArrayList<>();
            for (Event.CellView c : rows.firstEntry().getValue().cells()) {
                fields.add(c.k());
            }
            List<Row> outRows = new ArrayList<>();
            for (Map.Entry<Integer, Event.BlockView> r : rows.entrySet()) {
                Event.BlockView b = r.getValue();
                outRows.add(new Row(r.getKey(), b.addr(), b.id(), b.cells()));
            }
            out.add(new Table(en.getKey(), fields, outRows));
        }

        // ---- b) 单个 array 块里的 a[i].field ----
        for (Event.BlockView b : e.blocks()) {
            if (!"array".equals(b.role())) {
                continue;
            }
            Map<Integer, List<Event.CellView>> rows = new TreeMap<>();
            String base = null;
            List<String> fields = new ArrayList<>();
            Set<String> fieldSeen = new LinkedHashSet<>();
            boolean ok = true;
            boolean anyFieldKey = false;
            for (Event.CellView c : b.cells()) {
                String k = c.k();
                // 快筛：a[i].field 一定有 '.' 与 '['（普通 int 数组 a[i] 直接跳过，避免每格跑正则）
                if (k == null || k.indexOf('.') < 0 || k.indexOf('[') < 0) {
                    continue;
                }
                Matcher m = ARR_FIELD.matcher(k);
                if (!m.matches()) {
                    continue;
                }
                anyFieldKey = true;
                if (base == null) {
                    base = m.group(1);
                }
                if (!base.equals(m.group(1))) {
                    ok = false;
                    break;
                }
                int idx;
                try {
                    idx = Integer.parseInt(m.group(2));
                } catch (NumberFormatException ex) {
                    ok = false;
                    break;
                }
                String field = m.group(3);
                if (fieldSeen.add(field)) {
                    fields.add(field);
                }
                rows.computeIfAbsent(idx, kk -> new ArrayList<>()).add(c);
            }
            if (!anyFieldKey || !ok || base == null || rows.size() < 2 || fields.isEmpty()) {
                continue;
            }
            List<Row> outRows = new ArrayList<>();
            for (Map.Entry<Integer, List<Event.CellView>> r : rows.entrySet()) {
                List<Event.CellView> cs = r.getValue();
                int addr = cs.isEmpty() ? 0 : cs.get(0).addr();
                outRows.add(new Row(r.getKey(), addr, b.id(), cs));
            }
            out.add(new Table(base, fields, outRows));
        }
        return out;
    }

    /** 单元格键都是"简单字段名"（无下标/点路径）—— 结构体展开的特征。 */
    private static boolean simpleFields(List<Event.CellView> cells) {
        for (Event.CellView c : cells) {
            String k = c.k();
            if (k == null || k.isEmpty() || k.indexOf('.') >= 0 || k.indexOf('[') >= 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * 单个结构体块（卡片可读）：{@code role=struct}、≥2 个简单字段格、不在任何结构体数组表里。
     */
    public static List<Event.BlockView> structCards(Event e) {
        return e == null ? List.of() : computeCards(e, computeTables(e));
    }

    private static List<Event.BlockView> computeCards(Event e, List<Table> tables) {
        List<Event.BlockView> out = new ArrayList<>();
        Set<String> tableIds = new HashSet<>();
        for (Table t : tables) {
            for (Row r : t.rows()) {
                if (r.blockId() != null) {
                    tableIds.add(r.blockId());
                }
            }
        }
        for (Event.BlockView b : e.blocks()) {
            if (!"struct".equals(b.role()) || tableIds.contains(b.id())) {
                continue;
            }
            if (b.tag() != null && ELEM_TAG.matcher(b.tag()).matches()) {
                continue;                        // 数组元素（单元素时也归原始块，不冒充卡片）
            }
            if (b.cells().size() >= 2 && simpleFields(b.cells())) {
                out.add(b);
            }
        }
        return out;
    }

    /** 非结构化（原始字节/普通数组/标量变量）块：既不是表格元素也不是结构体卡片。 */
    public static List<Event.BlockView> rawBlocks(Event e) {
        if (e == null) {
            return List.of();
        }
        List<Table> tables = computeTables(e);
        return computeRaw(e, tables, computeCards(e, tables));
    }

    private static List<Event.BlockView> computeRaw(Event e, List<Table> tables,
                                                    List<Event.BlockView> cards) {
        List<Event.BlockView> out = new ArrayList<>();
        Set<String> structured = new HashSet<>();
        for (Table t : tables) {
            for (Row r : t.rows()) {
                structured.add(r.blockId());
            }
        }
        for (Event.BlockView b : cards) {
            structured.add(b.id());
        }
        for (Event.BlockView b : e.blocks()) {
            if (!structured.contains(b.id()) && !"fold".equals(b.role())) {
                out.add(b);
            }
        }
        return out;
    }

    /** 原始块总字节数（用于折叠行文案）。 */
    public static long rawBytes(List<Event.BlockView> raw) {
        long n = 0;
        for (Event.BlockView b : raw) {
            n += Math.max(0, b.size());
        }
        return n;
    }

    /** 本帧是否存在结构体可读内容（表格或卡片）→ 决定是否把原始字节折叠。 */
    public static boolean hasStructContent(Event e) {
        if (e == null) {
            return false;
        }
        for (Event.BlockView b : e.blocks()) {
            if ("struct".equals(b.role()) && b.cells().size() >= 2 && simpleFields(b.cells())) {
                return true;
            }
        }
        return !computeTables(e).isEmpty();
    }

    /** 本帧是否应显示 卡片|表格 切换（存在结构体数组表）。 */
    public static boolean hasTableChoice(Event e) {
        return !tables(e).isEmpty();
    }
}

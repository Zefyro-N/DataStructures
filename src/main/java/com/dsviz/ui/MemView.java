/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 物理存储视图（DESIGN §6 ③）—— 本项目最强的教学点。
 *
 * <p>五项信息一个都不能少（DESIGN §6.2）：块起始地址、cell 级地址、块间空隙、指针箭头、结点状态色。
 * 地址全部来自 {@code Allocator} 的真实分配，这里不做任何"为了好看"的偏移。
 *
 * <p><b>TASK-0027 可读性改造</b>（全部通用，不认算法名/字段名）：
 * <ul>
 *   <li><b>降噪</b>：默认不画跨块指针长曲线；选中一个逻辑结点/内存格（{@code highlightAddr}）时
 *       才画「它指出的 + 指向它的」箭头并高亮目标；全局变量折叠成一行「全局变量 N 个 ▸」；
 *       本帧存在结构体块（表格/卡片可读）时，其余块折叠成「原始字节（N 块，M 字节）▸」；
 *       栈区胶囊按文字宽度自适应、多行排布，不重叠压字，太多时截断「…还有 N 个」。
 *       折叠/切换状态在会话内保持（切帧不重置）。</li>
 *   <li><b>结构体数组表格</b>（{@link MemModel#tables}）：存在结构体数组（元素数 ≥2）时
 *       顶部出现 {@code 表格 | 卡片} 切换（默认表格）；表格 = 行（元素下标 + 真实地址）× 列（字段名），
 *       单元格底色用引擎给的 {@code CellView.state}（本帧写过 = 红/粉 swap，只读过 = 黄 active）。</li>
 *   <li><b>帧间变化</b>：{@link #setFrameDiff} 给出"值变化的格"，卡片/表格对应格叠金色角标 ●。</li>
 * </ul>
 */
public final class MemView extends Pane {

    private static final Color BG = Color.web("#FFFFFF");
    private static final Color CELL_DATA = Color.web("#E5EDFF");
    private static final Color CELL_DATA_TXT = Color.web("#1C3F8F");
    private static final Color CELL_PTR = Color.web("#FFF2D4");
    private static final Color CELL_PTR_TXT = Color.web("#8A5600");
    private static final Color CELL_META = Color.web("#E8EEF8");
    private static final Color CELL_META_TXT = Color.web("#33496A");
    private static final Color CELL_NULL = Color.web("#EEF2F7");
    private static final Color CELL_SWAP = Color.web("#FAD1D6");
    private static final Color CELL_SWAP_TXT = Color.web("#9B1C2C");
    private static final Color CELL_READ = Color.web("#FFF3C4");
    private static final Color CELL_READ_TXT = Color.web("#7A5A00");
    private static final Color BORDER = Color.web("#B9C9DD");
    private static final Color BORDER_ACTIVE = Color.web("#D92B4B");
    private static final Color ADDR = Color.web("#93A3B8");
    private static final Color KEY = Color.web("#AEBBCB");
    private static final Color GAP = Color.web("#C3CEDA");
    private static final Color VAR_BG = Color.web("#FBFDFF");
    private static final Color VAR_LINE = Color.web("#C8D5E6");
    private static final Color VAR_ACTIVE = Color.web("#D92B4B");
    private static final Color VAL_PTR = Color.web("#C47A00");
    private static final Color ARROW_VAR = Color.web("#D92B4B");
    private static final Color ARROW_NEXT = Color.web("#3B6EF0");
    private static final Color ARROW_PRIOR = Color.web("#D1477A");
    private static final Color ARROW_TREE = Color.web("#0F8F74");
    private static final Color ARROW_THREAD = Color.web("#7C4DD6");
    private static final Color CHIP_BG = Color.web("#F1F5FB");
    private static final Color CHIP_ON = Color.web("#2257C7");
    private static final Color TITLE = Color.web("#5B6B80");
    private static final Color DIFF = Color.web("#E0A100");
    private static final Color LINK = Color.web("#1A4AA8");
    private static final Color TH_SWAP = Color.web("#FAD1D6");
    private static final Color TH_READ = Color.web("#FFF3C4");
    private static final Color ROW_LINE = Color.web("#E2EAF4");

    private static final Font F_VAL = Font.font("Consolas", 11);
    private static final Font F_ADDR = Font.font("Consolas", 8.5);
    private static final Font F_KEY = Font.font("Consolas", 8);
    private static final Font F_VAR = Font.font("Consolas", 10.5);
    private static final Font F_EMPTY = Font.font("Microsoft YaHei", 11);
    private static final Font F_TITLE = Font.font("Microsoft YaHei", 10.5);
    private static final Font F_TBL = Font.font("Microsoft YaHei", 10);
    private static final Font F_TBL_HDR = Font.font("Microsoft YaHei", 9.5);

    private static final double CELL_W = 54;
    private static final double CELL_H = 26;
    private static final double ADDR_H = 12;
    private static final double BLOCK_TAG_H = 12;
    private static final double BLOCK_GAP = 10;

    private final Canvas canvas = new Canvas();
    private Event event;
    private String placeholder;

    public MemView() {
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        widthProperty().addListener((o, a, b) -> redraw());
        heightProperty().addListener((o, a, b) -> redraw());
        setStyle("-fx-background-color: white;");
        setOnMouseClicked(ev -> onClick(ev.getX(), ev.getY()));
    }

    // ---- TASK-0017：命中测试与"逻辑 → 内存"高亮 ----
    private final Map<String, double[]> lastBlockRects = new HashMap<>();
    private final Map<String, double[]> lastCellRects = new HashMap<>();
    private final Map<String, Event.BlockView> blockById = new HashMap<>();
    /** 当前帧的内存模型分析缓存（Event 是不可变记录，按引用命中）。 */
    private Event analyzedEvent;
    private MemModel.Analysis analysis = new MemModel.Analysis(
            List.of(), List.of(), List.of(), false);
    /** 要高亮的地址（0 = 不高亮）与"包含它"的块的字节范围。 */
    private int highlightAddr;
    private int highlightLen;
    private java.util.function.IntConsumer onAddrSelected;

    // ---- TASK-0027：会话内保持的折叠/切换状态 ----
    private boolean tableMode = true;           // 有结构体数组时默认表格
    private boolean globalsExpanded = false;    // 全局变量默认折叠
    private boolean rawExpanded = false;        // 原始字节默认折叠
    private boolean rawFoldVisible = false;
    private double[] globalToggleRect;
    private double[] rawToggleRect;
    private double[] tableChipRect;
    private double[] cardChipRect;
    /** 帧间值变化的单元格（{@link FrameDiff#cellKey}）。 */
    private Set<String> changedCells = Set.of();

    public void setOnAddrSelected(java.util.function.IntConsumer c) {
        this.onAddrSelected = c;
    }

    /** 帧间变化：值发生变化的格（卡片/表格叠金色角标）。 */
    public void setFrameDiff(Set<String> changed) {
        this.changedCells = changed == null ? Set.of() : changed;
    }

    /** 由逻辑视图点结点触发：高亮 addr 所在的块与单元，并显示与之相关的指针线。 */
    public void setHighlight(int addr, int len) {
        this.highlightAddr = addr;
        this.highlightLen = len;
        redraw();
    }

    public void clearHighlight() {
        this.highlightAddr = 0;
        this.highlightLen = 0;
        redraw();
    }

    // 会话状态读写（诊断/取证用；切帧不重置）
    public void setTableMode(boolean table) {
        this.tableMode = table;
        redraw();
    }

    public void setGlobalsExpanded(boolean on) {
        this.globalsExpanded = on;
        redraw();
    }

    public void setRawExpanded(boolean on) {
        this.rawExpanded = on;
        redraw();
    }

    public boolean tableMode() {
        return tableMode;
    }

    public void render(Event e) {
        this.placeholder = null;
        this.event = e;
        redraw();
    }

    /** 清空并显示占位文字（新一次运行开始时用）。折叠/切换状态保留（会话内保持）。 */
    public void clear(String text) {
        this.placeholder = text;
        this.event = null;
        redraw();
    }

    // ============================ 点击 ============================

    private static boolean inRect(double[] r, double x, double y) {
        return r != null && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3];
    }

    private void onClick(double x, double y) {
        if (event == null) {
            return;
        }
        if (inRect(globalToggleRect, x, y)) {
            globalsExpanded = !globalsExpanded;
            redraw();
            return;
        }
        if (inRect(rawToggleRect, x, y)) {
            rawExpanded = !rawExpanded;
            redraw();
            return;
        }
        if (inRect(tableChipRect, x, y)) {
            tableMode = true;
            redraw();
            return;
        }
        if (inRect(cardChipRect, x, y)) {
            tableMode = false;
            redraw();
            return;
        }
        int addr = hitTest(x, y);
        if (addr != 0 && onAddrSelected != null) {
            onAddrSelected.accept(addr);
        }
    }

    // ============================ 主体绘制 ============================

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w < 10 || h < 10) {
            return;
        }
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setFill(BG);
        g.fillRect(0, 0, w, h);

        lastCellRects.clear();
        lastBlockRects.clear();
        blockById.clear();
        globalToggleRect = null;
        rawToggleRect = null;
        tableChipRect = null;
        cardChipRect = null;
        rawFoldVisible = false;

        if (event == null) {
            hint(g, w, h, placeholder != null ? placeholder : "运行后这里显示内存中的真实字节布局");
            return;
        }
        List<Event.VarView> vars = event.vars();
        List<Event.BlockView> blocks = new ArrayList<>(event.blocks());
        if (vars.isEmpty() && blocks.isEmpty()) {
            hint(g, w, h, "（本帧没有可显示的存储块）");
            return;
        }
        for (Event.BlockView b : blocks) {
            blockById.put(b.id(), b);
        }
        List<Event.VarView> locals = new ArrayList<>();
        List<Event.VarView> globals = new ArrayList<>();
        for (Event.VarView v : vars) {
            if ("GLOBAL".equals(v.scope())) {
                globals.add(v);
            } else {
                locals.add(v);
            }
        }

        // 分析结果按 Event 实例缓存：同一帧的重绘（选中/展开/切表格）不重复扫块
        if (analyzedEvent != event) {
            analyzedEvent = event;
            analysis = MemModel.analyze(event);
        }
        List<MemModel.Table> tables = analysis.tables();
        List<Event.BlockView> cards = analysis.cards();
        List<Event.BlockView> raw = analysis.raw();
        boolean hasStruct = analysis.hasStruct();

        Map<String, double[]> varRects = new HashMap<>();
        Map<String, double[]> blockRects = new HashMap<>();
        Map<String, double[]> cellRects = new HashMap<>();

        // ---- 顶部条：标题 + 表格|卡片切换（有结构体数组表才出） ----
        double y = 4;
        g.setFont(F_TITLE);
        g.setFill(TITLE);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("存储区", 8, y + 12);
        if (!tables.isEmpty()) {
            double cw = 40;
            double ch = 16;
            double x2 = w - 10 - cw;
            double x1 = x2 - 4 - cw;
            tableChipRect = new double[]{x1, y, cw, ch};
            cardChipRect = new double[]{x2, y, cw, ch};
            drawChip(g, tableChipRect, "表格", tableMode);
            drawChip(g, cardChipRect, "卡片", !tableMode);
        }
        y += 18;

        // ---- 栈区 / 全局变量 ----
        g.setFont(F_TITLE);
        g.setFill(TITLE);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("栈区（当前帧局部变量）", 8, y + 10);
        y += 15;
        if (!globals.isEmpty()) {
            String gl = "全局变量 " + globals.size() + " 个 " + (globalsExpanded ? "▾" : "▸");
            g.setFont(F_TITLE);
            g.setFill(LINK);
            g.fillText(gl, 10, y + 11);
            double gw = 10 + gl.length() * 8.0;
            globalToggleRect = new double[]{4, y, Math.max(90, gw), 17};
            y += 19;
            if (globalsExpanded) {
                y = drawVarCapsules(g, globals, 10, y, w - 20, varRects, 2) + 2;
            }
        }
        if (!locals.isEmpty()) {
            y = drawVarCapsules(g, locals, 10, y, w - 20, varRects, 2) + 4;
        } else {
            g.setFont(F_KEY);
            g.setFill(ADDR);
            g.fillText("（无局部变量）", 10, y + 9);
            y += 14;
        }

        // ---- 数据区 ----
        g.setFont(F_TITLE);
        g.setFill(TITLE);
        g.fillText("数据区 · 按地址升序（块间空隙 = 未被本结构占用）", 8, y + 10);
        y += 15;

        // 1) 结构体数组表格（默认表格；卡片模式下列表元素作为卡片画）
        List<Event.BlockView> cardBlocks = new ArrayList<>(cards);
        if (!tables.isEmpty() && tableMode) {
            for (MemModel.Table t : tables) {
                double need = 16 + 16 + t.rows().size() * 18;
                if (y + Math.min(need, 70) > h - 12) {
                    break;
                }
                y = drawTable(g, t, 8, y, w - 16, blockRects, cellRects, h) + 5;
            }
        } else if (!tables.isEmpty()) {
            for (MemModel.Table t : tables) {
                for (MemModel.Row r : t.rows()) {
                    Event.BlockView b = blockById.get(r.blockId());
                    if (b != null) {
                        cardBlocks.add(b);
                    }
                }
            }
        }

        // 2) 原始字节块：有结构体可读内容 → 折叠成一行；否则直接画（BARS 纯数组帧可读）
        if (hasStruct && !raw.isEmpty()) {
            rawFoldVisible = true;
            long rb = MemModel.rawBytes(raw);
            String txt = "原始字节（" + raw.size() + " 块，" + rb + " 字节）" + (rawExpanded ? "▾" : "▸");
            g.setFont(F_TITLE);
            g.setFill(LINK);
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(txt, 10, y + 11);
            rawToggleRect = new double[]{4, y, Math.max(170, 10 + txt.length() * 8.0), 17};
            y += 19;
            if (rawExpanded) {
                y = drawBlockList(g, raw, y, w, h, blockRects, cellRects);
            }
        } else if (!raw.isEmpty()) {
            y = drawBlockList(g, raw, y, w, h, blockRects, cellRects);
        }

        // 3) 结构体卡片（单结构体块；卡片模式下列表元素也在这里）
        if (!cardBlocks.isEmpty()) {
            y = drawBlockList(g, cardBlocks, y, w, h, blockRects, cellRects);
        }

        // ---- 箭头（TASK-0027：默认不画；选中时才画相关的） ----
        drawHighlightArrows(g, varRects, blockRects, cellRects, blocks);

        lastBlockRects.putAll(blockRects);
        lastCellRects.putAll(cellRects);
        highlightRect(g);
    }

    private void drawChip(GraphicsContext g, double[] r, String text, boolean on) {
        g.setFill(on ? CHIP_ON : CHIP_BG);
        g.fillRoundRect(r[0], r[1], r[2], r[3], 8, 8);
        g.setStroke(on ? CHIP_ON : BORDER);
        g.setLineWidth(1);
        g.strokeRoundRect(r[0], r[1], r[2], r[3], 8, 8);
        g.setFont(F_TBL_HDR);
        g.setFill(on ? Color.WHITE : Color.web("#33475F"));
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(text, r[0] + r[2] / 2, r[1] + r[3] - 4);
    }

    private double drawBlockList(GraphicsContext g, List<Event.BlockView> list, double y,
                                 double w, double h, Map<String, double[]> blockRects,
                                 Map<String, double[]> cellRects) {
        for (Event.BlockView b : list) {
            if (y > h - 18) {
                g.setFont(F_KEY);
                g.setFill(ADDR);
                g.setTextAlign(TextAlignment.LEFT);
                g.fillText("…还有 " + (list.size() - list.indexOf(b)) + " 块（窗口高度不够）", 10, y + 8);
                break;
            }
            double bh = drawBlockCard(g, b, 8, y, w - 16, blockRects, cellRects);
            y += bh + BLOCK_GAP;
        }
        return y;
    }

    // ============================ 表格 ============================

    private static int indexInBlock(Event.BlockView b, Event.CellView c) {
        for (int i = 0; i < b.cells().size(); i++) {
            if (b.cells().get(i) == c) {
                return i;
            }
        }
        for (int i = 0; i < b.cells().size(); i++) {
            if (b.cells().get(i).addr() == c.addr() && b.cells().get(i).k().equals(c.k())) {
                return i;
            }
        }
        return -1;
    }

    /** 画一张结构体数组表：行 = 元素下标 + 真实地址；列 = 字段名；cell 底色/角标来自 state 与 diff。 */
    private double drawTable(GraphicsContext g, MemModel.Table t, double x, double y, double avail,
                             Map<String, double[]> blockRects, Map<String, double[]> cellRects,
                             double h) {
        List<MemModel.Row> rows = t.rows();
        List<String> fields = t.fields();
        int first = rows.get(0).index();
        int last = rows.get(rows.size() - 1).index();
        String title = t.base() + "[" + first + ".." + last + "]  ·  " + rows.size() + " 行 × "
                + fields.size() + " 列  @0x" + String.format("%04X", rows.get(0).addr());
        g.setFont(F_TITLE);
        g.setFill(TITLE);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(title, x, y + 11);
        y += 15;

        // 列宽：元素列（tag 最长）+ 地址列 + 各字段
        double elemW = 0;
        for (MemModel.Row r : rows) {
            elemW = Math.max(elemW, rowLabel(t, r).length() * 6.2);
        }
        elemW = Math.max(56, Math.min(120, elemW + 12));
        double addrW = 52;
        double[] colW = new double[fields.size()];
        double total = elemW + addrW;
        for (int i = 0; i < fields.size(); i++) {
            colW[i] = Math.max(48, Math.min(96, fields.get(i).length() * 6.4 + 14));
            total += colW[i];
        }
        if (total > avail) {
            double k = avail / total;
            elemW *= k;
            addrW *= k;
            for (int i = 0; i < colW.length; i++) {
                colW[i] *= k;
            }
            total = avail;
        }

        // 表头
        g.setFill(Color.web("#EDF3FB"));
        g.fillRect(x, y, total, 16);
        g.setStroke(ROW_LINE);
        g.setLineWidth(1);
        g.strokeRect(x + 0.5, y + 0.5, total, 16);
        g.setFont(F_TBL_HDR);
        g.setFill(Color.web("#33475F"));
        double cx = x;
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("元素", cx + 4, y + 11.5);
        cx += elemW;
        g.fillText("地址", cx + 4, y + 11.5);
        cx += addrW;
        for (int i = 0; i < fields.size(); i++) {
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(trunc(fields.get(i), (int) Math.max(3, (colW[i] - 4) / 6.2)), cx + colW[i] / 2, y + 11.5);
            cx += colW[i];
        }
        y += 16;

        double rowH = 18;
        double bodyTop = y;
        for (int ri = 0; ri < rows.size(); ri++) {
            if (y + rowH > h - 6) {
                g.setFont(F_KEY);
                g.setFill(ADDR);
                g.setTextAlign(TextAlignment.LEFT);
                g.fillText("…还有 " + (rows.size() - ri) + " 行", x + 4, y + 10);
                break;
            }
            MemModel.Row r = rows.get(ri);
            Event.BlockView blk = blockById.get(r.blockId());
            double rx = x;
            // 行底
            g.setFill(ri % 2 == 0 ? Color.web("#FBFDFF") : Color.web("#F5F9FE"));
            g.fillRect(rx, y, total, rowH);
            g.setFont(F_TBL);
            g.setFill(Color.web("#243447"));
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(trunc(rowLabel(t, r), (int) Math.max(4, (elemW - 6) / 6.2)), rx + 4, y + 12.5);
            rx += elemW;
            g.setFont(F_ADDR);
            g.setFill(ADDR);
            g.fillText(String.format("0x%04X", r.addr()), rx + 4, y + 12.5);
            rx += addrW;
            for (int ci = 0; ci < fields.size(); ci++) {
                Event.CellView cell = cellOfField(r, fields.get(ci));
                String v = cell == null || cell.v() == null ? "" : cell.v();
                Color fill = Color.web(ri % 2 == 0 ? "#FBFDFF" : "#F5F9FE");
                Color txt = Color.web("#243447");
                String st = cell == null ? "normal" : cell.state();
                if ("swap".equals(st)) {
                    fill = TH_SWAP;
                    txt = CELL_SWAP_TXT;
                } else if ("active".equals(st)) {
                    fill = TH_READ;
                    txt = CELL_READ_TXT;
                }
                g.setFill(fill);
                g.fillRect(rx + 0.5, y + 0.5, colW[ci] - 1, rowH - 1);
                g.setStroke(ROW_LINE);
                g.setLineWidth(0.8);
                g.strokeRect(rx + 0.5, y + 0.5, colW[ci] - 1, rowH - 1);
                g.setFill(txt);
                g.setFont(F_VAL);
                g.setTextAlign(TextAlignment.CENTER);
                g.fillText(trunc(v, (int) Math.max(3, (colW[ci] - 6) / 6.2)), rx + colW[ci] / 2, y + 13);
                // 帧间变化：金色角标 ●（叠加，不改底色/状态）
                if (cell != null && blk != null && !changedCells.isEmpty()
                        && changedCells.contains(FrameDiff.cellKey(blk.id(), cell))) {
                    g.setFill(DIFF);
                    g.fillOval(rx + colW[ci] - 8, y + 3, 5, 5);
                }
                // 命中区（键与 hitTest 约定一致：blockId:原名内下标）
                if (cell != null && blk != null) {
                    int idx = indexInBlock(blk, cell);
                    if (idx >= 0) {
                        cellRects.put(blk.id() + ":" + idx,
                                new double[]{rx, y, colW[ci], rowH});
                    }
                }
                rx += colW[ci];
            }
            // 行命中（block 级高亮用）
            if (blk != null) {
                blockRects.put(blk.id(), new double[]{x, y, total, rowH});
            }
            y += rowH;
        }
        // 外框
        g.setStroke(BORDER);
        g.setLineWidth(1);
        g.strokeRect(x + 0.5, bodyTop - 16 + 0.5, total, y - (bodyTop - 16));
        return y;
    }

    private static String rowLabel(MemModel.Table t, MemModel.Row r) {
        return t.base() + "[" + r.index() + "]";
    }

    private static Event.CellView cellOfField(MemModel.Row r, String field) {
        for (Event.CellView c : r.cells()) {
            if (field.equals(c.k())) {
                return c;
            }
        }
        // arr[i].field 路径式键
        for (Event.CellView c : r.cells()) {
            String k = c.k();
            if (k != null && k.endsWith("." + field)) {
                return c;
            }
        }
        return null;
    }

    // ============================ 单元格高亮 ============================

    /** 联动高亮：命中的块描蓝框，命中的那一格再叠一层更粗的红框。 */
    private void highlightRect(GraphicsContext g) {
        if (highlightAddr == 0 || event == null) {
            return;
        }
        g.setStroke(LINK);
        g.setLineWidth(2.2);
        for (Map.Entry<String, double[]> en : lastBlockRects.entrySet()) {
            Event.BlockView b = blockById.get(en.getKey());
            if (b == null) {
                continue;
            }
            int end = b.addr() + b.size();
            if (highlightAddr >= b.addr() && highlightAddr < end) {
                double[] r = en.getValue();
                g.strokeRoundRect(r[0] - 1.5, r[1] - 1.5, r[2] + 3, r[3] + 3, 4, 4);
            }
        }
        for (Event.BlockView b : event.blocks()) {
            for (int i = 0; i < b.cells().size(); i++) {
                Event.CellView c = b.cells().get(i);
                if (c.addr() == 0 || c.addr() != highlightAddr) {
                    continue;
                }
                double[] r = lastCellRects.get(b.id() + ":" + i);
                if (r != null) {
                    g.setLineWidth(2.6);
                    g.setStroke(Color.web("#D92B4B"));
                    g.strokeRect(r[0] + 1, r[1] + 1, r[2] - 2, r[3] - 2);
                }
            }
        }
    }

    /** 命中测试：返回点中的单元地址（没有命中返回 0）。只认当前实际画出的格（折叠后无残留命中）。 */
    public int hitTest(double x, double y) {
        if (event == null) {
            return 0;
        }
        for (Map.Entry<String, double[]> en : lastCellRects.entrySet()) {
            double[] r = en.getValue();
            if (x < r[0] || x > r[0] + r[2] || y < r[1] || y > r[1] + r[3]) {
                continue;
            }
            String[] parts = en.getKey().split(":");
            if (parts.length != 2) {
                continue;
            }
            int idx;
            try {
                idx = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ex) {
                continue;
            }
            for (Event.BlockView b : event.blocks()) {
                if (b.id().equals(parts[0]) && idx < b.cells().size()) {
                    return b.cells().get(idx).addr();
                }
            }
        }
        return 0;
    }

    private void hint(GraphicsContext g, double w, double h, String text) {
        g.setFont(F_EMPTY);
        g.setFill(Color.web("#8496AB"));
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(text, w / 2, h / 2);
    }

    // ============================ 卡片（结构体 / 原始块） ============================

    /** 一个块占多宽：单元格多则折行（卡片模式，结构体/数组都逐格可读）。 */
    private double[] blockSize(Event.BlockView b, double avail) {
        int n = Math.max(1, b.cells().size());
        double perRow = Math.max(1, Math.floor((avail - 8) / CELL_W));
        int rows = (int) Math.ceil(n / perRow);
        double cols = Math.min(n, perRow);
        return new double[]{cols * CELL_W + 2, rows * (CELL_H + ADDR_H) + BLOCK_TAG_H};
    }

    private double drawBlockCard(GraphicsContext g, Event.BlockView b, double x, double y, double avail,
                                 Map<String, double[]> blockRects, Map<String, double[]> cellRects) {
        int n = b.cells().size();
        boolean compact = n > 40;
        double cw = compact ? 15 : CELL_W;
        double chOff = compact ? 15 : CELL_H + ADDR_H;
        double perRow = Math.max(1, Math.floor(avail / cw));
        for (int i = 0; i < n; i++) {
            Event.CellView c = b.cells().get(i);
            int row = (int) (i / perRow);
            int col = (int) (i % perRow);
            double cx = x + col * cw;
            double cy = y + row * chOff;
            if (compact) {
                drawCompactCell(g, c, cx, cy, cw, b);
            } else {
                drawCell(g, c, cx, cy, cw, b);
                if (!changedCells.isEmpty() && changedCells.contains(FrameDiff.cellKey(b.id(), c))) {
                    g.setFill(DIFF);
                    g.fillOval(cx + cw - 8, cy + 2, 5, 5);
                }
            }
            cellRects.put(b.id() + ":" + i, new double[]{cx, cy, cw, compact ? 13 : CELL_H});
        }
        double rows = Math.max(1, (int) Math.ceil(n / Math.max(1, perRow)));
        double totalW = Math.min(n, perRow) * cw;
        double totalH = rows * chOff;
        g.setFont(F_KEY);
        g.setFill(KEY);
        g.setTextAlign(TextAlignment.LEFT);
        String tag = (b.tag() == null ? "" : b.tag()) + "  @" + String.format("0x%04X", b.addr())
                + "  " + b.size() + "B" + (compact ? "  （紧凑模式，共 " + n + " 格）" : "");
        g.fillText(tag, x + 1, y + totalH + 10);
        blockRects.put(b.id(), new double[]{x, y, Math.max(24, totalW), totalH});
        return totalH + BLOCK_TAG_H + 2;
    }

    private void drawCompactCell(GraphicsContext g, Event.CellView c, double x, double y,
                                 double cw, Event.BlockView b) {
        String v = c.v() == null ? "" : c.v();
        Color fill = CELL_DATA;
        if ("swap".equals(c.state())) {
            fill = CELL_SWAP;
        } else if ("active".equals(c.state())) {
            fill = CELL_READ;
        } else if (v.startsWith("0x") || v.equals("NULL")) {
            fill = v.equals("NULL") ? CELL_NULL : CELL_PTR;
        } else if (v.equals("0")) {
            fill = CELL_NULL;
        }
        g.setFill(fill);
        g.fillRect(x + 0.5, y + 0.5, cw - 1, 13);
        g.setStroke("swap".equals(c.state()) ? Color.web("#C0261C")
                : "active".equals(c.state()) ? Color.web("#B8860B") : BORDER);
        g.setLineWidth("normal".equals(c.state()) ? 0.7 : 1.4);
        g.strokeRect(x + 0.5, y + 0.5, cw - 1, 13);
    }

    private void drawCell(GraphicsContext g, Event.CellView c, double x, double y, double cw,
                          Event.BlockView b) {
        String v = c.v() == null ? "" : c.v();
        boolean isPtr = v.startsWith("0x") || v.equals("NULL");
        boolean isMeta = v.equals("NULL") || v.startsWith("0x") || c.k().endsWith("index");
        Color fill = CELL_DATA;
        Color txt = CELL_DATA_TXT;
        if (isPtr) {
            fill = v.equals("NULL") ? CELL_NULL : CELL_PTR;
            txt = CELL_PTR_TXT;
        }
        if (isMeta && !isPtr) {
            fill = CELL_META;
            txt = CELL_META_TXT;
        }
        // 引擎给的读写状态（TASK-0027）：写 → 红/粉 swap；只读 → 黄 active
        String st = c.state() == null ? "normal" : c.state();
        if ("swap".equals(st)) {
            fill = CELL_SWAP;
            txt = CELL_SWAP_TXT;
        } else if ("active".equals(st)) {
            fill = CELL_READ;
            txt = CELL_READ_TXT;
        }
        g.setFill(fill);
        g.fillRect(x + 0.5, y + 0.5, cw - 1, CELL_H - 1);
        g.setStroke("swap".equals(st) ? Color.web("#C0261C")
                : "active".equals(st) ? Color.web("#B8860B")
                : "active".equals(b.state()) ? BORDER_ACTIVE : BORDER);
        g.setLineWidth("normal".equals(st) ? ("active".equals(b.state()) ? 1.8 : 1) : 1.5);
        g.strokeRect(x + 0.5, y + 0.5, cw - 1, CELL_H - 1);

        g.setFont(F_KEY);
        g.setFill("swap".equals(st) || "active".equals(st) ? txt.interpolate(Color.WHITE, 0.25) : KEY);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(shortKey(c.k()), x + 3, y + 9);

        g.setFont(F_VAL);
        g.setFill(txt);
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(trunc(v, (int) ((cw - 4) / 6.2)), x + cw / 2, y + CELL_H - 7);

        g.setFont(F_ADDR);
        g.setFill(ADDR);
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(String.format("0x%04X", c.addr()), x + cw / 2, y + CELL_H + 9);
    }

    private static String shortKey(String k) {
        if (k == null) {
            return "";
        }
        String s = k;
        int dot = s.lastIndexOf('.');
        if (dot >= 0) {
            s = s.substring(dot + 1);
        }
        return trunc(s, 7);
    }

    private static String trunc(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, Math.max(1, max - 1)) + "…";
    }

    // ============================ 变量胶囊 ============================

    private static double textW(String s, double charW) {
        if (s == null) {
            return 0;
        }
        double w = 0;
        for (int i = 0; i < s.length(); i++) {
            w += s.charAt(i) > 0x7F ? charW * 1.7 : charW;
        }
        return w;
    }

    /**
     * 画变量胶囊：按文字宽度自适应、超宽换行；最多 {@code maxRows} 行，余下截断为「…还有 N 个」。
     * 胶囊之间留 6px 间距，绝不重叠压字。
     */
    private double drawVarCapsules(GraphicsContext g, List<Event.VarView> vars, double x0, double y0,
                                   double avail, Map<String, double[]> rects, int maxRows) {
        double x = x0;
        double y = y0;
        double rowH = 18;
        double gapX = 6;
        double gapY = 4;
        int row = 0;
        int drawn = 0;
        for (int i = 0; i < vars.size(); i++) {
            Event.VarView v = vars.get(i);
            String val = v.value() == null ? "" : v.value();
            String valShow = trunc(val, 12);
            String nameShow = trunc(v.name(), 14);
            double nameW = textW(nameShow, 6.4);
            double valW = textW(valShow, 6.2);
            double addrW = 32;
            double bw = Math.min(avail, 8 + nameW + 6 + valW + 6 + addrW + 4);
            if (x > x0 && x + bw > x0 + avail) {
                x = x0;
                y += rowH + gapY;
                row++;
            }
            if (row >= maxRows) {
                int rest = vars.size() - drawn;
                g.setFont(F_TITLE);
                g.setFill(TITLE);
                g.setTextAlign(TextAlignment.LEFT);
                g.fillText("…还有 " + rest + " 个变量", x, y + 12);
                break;
            }
            boolean active = "active".equals(v.state()) || "ref".equals(v.state());
            g.setFill(VAR_BG);
            g.fillRoundRect(x, y, bw, rowH, 6, 6);
            g.setStroke(active ? VAR_ACTIVE : VAR_LINE);
            g.setLineWidth(active ? 1.5 : 1);
            g.strokeRoundRect(x, y, bw, rowH, 6, 6);
            g.setFont(F_VAR);
            g.setTextAlign(TextAlignment.LEFT);
            g.setFill(Color.web("#243447"));
            g.fillText(nameShow, x + 4, y + 12.5);
            g.setFill(VAL_PTR);
            g.fillText(valShow, x + 4 + nameW + 5, y + 12.5);
            g.setFont(F_ADDR);
            g.setFill(ADDR);
            g.fillText(String.format("0x%04X", v.addr()), x + bw - addrW - 2, y + 12.5);
            rects.put(v.name(), new double[]{x, y, bw, rowH});
            x += bw + gapX;
            drawn++;
        }
        return y + rowH;
    }

    // ============================ 箭头（仅选中时画相关线） ============================

    private void drawHighlightArrows(GraphicsContext g, Map<String, double[]> varRects,
                                     Map<String, double[]> blockRects, Map<String, double[]> cellRects,
                                     List<Event.BlockView> blocks) {
        if (highlightAddr == 0 || event == null) {
            return;                              // 默认不画跨块长曲线（TASK-0027 §二-1-1）
        }
        g.setLineDashes();
        int h = highlightAddr;
        // 变量 -> 块
        for (Event.VarView v : event.vars()) {
            if (v.ref() == null) {
                continue;
            }
            double[] from = varRects.get(v.name());
            double[] to = blockRects.get(v.ref());
            if (from == null || to == null) {
                continue;
            }
            Event.BlockView tb = blockById.get(v.ref());
            boolean srcHit = h >= v.addr() && h < v.addr() + 4;
            boolean dstHit = tb != null && h >= tb.addr() && h < tb.addr() + tb.size();
            if (srcHit || dstHit) {
                arrow(g, from[0] + from[2] / 2, from[1] + from[3], to[0] + to[2] / 2, to[1], ARROW_VAR);
                g.setStroke(LINK);
                g.setLineWidth(2);
                g.strokeRoundRect(to[0] - 2, to[1] - 2, to[2] + 4, to[3] + 4, 6, 6);
            }
        }
        // 单元格 -> 块
        for (Event.BlockView b : blocks) {
            for (int i = 0; i < b.cells().size(); i++) {
                Event.CellView c = b.cells().get(i);
                if (c.ref() == null) {
                    continue;
                }
                double[] from = cellRects.get(b.id() + ":" + i);
                double[] to = blockRects.get(c.ref());
                if (from == null || to == null) {
                    continue;
                }
                Event.BlockView tb = blockById.get(c.ref());
                // 「它指出的」：选中块（整块范围）里的指针域都算；或直接选中了这个格
                boolean srcHit = (h >= b.addr() && h < b.addr() + b.size())
                        || (h >= c.addr() && h < c.addr() + 4);
                boolean dstHit = tb != null && h >= tb.addr() && h < tb.addr() + tb.size();
                if (srcHit || dstHit) {
                    arrow(g, from[0] + from[2] / 2, from[1] + from[3],
                            to[0] + to[2] / 2, to[1], arrowColor(c.k()));
                    g.setStroke(LINK);
                    g.setLineWidth(2);
                    g.strokeRoundRect(to[0] - 2, to[1] - 2, to[2] + 4, to[3] + 4, 6, 6);
                }
            }
        }
    }

    private static Color arrowColor(String kind) {
        String k = kind == null ? "" : kind;
        if (k.endsWith("prior")) {
            return ARROW_PRIOR;
        }
        if (k.endsWith("lchild") || k.endsWith("rchild")) {
            return ARROW_TREE;
        }
        if (k.contains("tag") || k.contains("thread")) {
            return ARROW_THREAD;
        }
        return ARROW_NEXT;
    }

    private void arrow(GraphicsContext g, double x1, double y1, double x2, double y2, Color color) {
        g.setStroke(color);
        g.setLineWidth(1.8);
        double my = (y1 + y2) / 2;
        g.beginPath();
        g.moveTo(x1, y1);
        g.bezierCurveTo(x1, my, x2, my, x2, y2 - 3);
        g.stroke();
        g.setFill(color);
        g.fillPolygon(new double[]{x2, x2 - 4, x2 + 4}, new double[]{y2, y2 - 8, y2 - 8}, 3);
    }
}

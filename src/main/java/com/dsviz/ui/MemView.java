/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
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
import java.util.List;
import java.util.Map;

/**
 * 物理存储视图（DESIGN §6 ③）—— 本项目最强的教学点。
 *
 * <p>五项信息一个都不能少（DESIGN §6.2）：
 * <ol>
 *   <li>块的起始地址（{@code 0x0F80}）</li>
 *   <li>每个单元格的地址（cell 级）</li>
 *   <li>块与块之间的<b>空闲</b>字节数</li>
 *   <li>指针域指向目标的<b>箭头</b></li>
 *   <li>结点状态色（active / done / dead）</li>
 * </ol>
 * 地址全部来自 {@code Allocator} 的真实分配，这里不做任何"为了好看"的偏移。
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
    private static final Color BORDER = Color.web("#B9C9DD");
    private static final Color BORDER_ACTIVE = Color.web("#D92B4B");
    private static final Color BORDER_DONE = Color.web("#17864F");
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

    private static final Font F_VAL = Font.font("Consolas", 11);
    private static final Font F_ADDR = Font.font("Consolas", 8.5);
    private static final Font F_KEY = Font.font("Consolas", 8);
    private static final Font F_VAR = Font.font("Consolas", 10.5);
    private static final Font F_EMPTY = Font.font("Microsoft YaHei", 11);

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
    }

    // ---- TASK-0017：命中测试与"逻辑 → 内存"高亮 ----
    private final Map<String, double[]> lastBlockRects = new HashMap<>();
    private final Map<String, double[]> lastCellRects = new HashMap<>();
    /** 要高亮的地址（0 = 不高亮）与"包含它"的块的字节范围。 */
    private int highlightAddr;
    private int highlightLen;
    private java.util.function.IntConsumer onAddrSelected;

    public void setOnAddrSelected(java.util.function.IntConsumer c) {
        this.onAddrSelected = c;
    }

    /** 由逻辑视图点结点触发：高亮 addr 所在的块与单元。 */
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

    public void render(Event e) {
        this.placeholder = null;
        this.event = e;
        redraw();
    }

    /** 清空并显示占位文字（新一次运行开始时用）。 */
    public void clear(String text) {
        this.placeholder = text;
        this.event = null;
        redraw();
    }

    // ============================ 布局与绘制 ============================

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w < 10 || h < 10) {
            return;
        }
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setFill(BG);
        g.fillRect(0, 0, w, h);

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

        // ---- 变量区 ----
        double y = 8;
        g.setFont(F_VAR);
        g.setTextAlign(TextAlignment.LEFT);
        g.setFill(KEY);
        g.fillText("栈区 / 全局变量", 8, y + 9);
        y += 18;
        Map<String, double[]> varRects = drawVars(g, vars, 8, y, w - 16);

        // ---- 数据区 ----
        y += 26;
        g.setFill(KEY);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("数据区 · 按地址升序（块间空隙 = 未被本结构占用）", 8, y + 9);
        y += 18;

        Map<String, double[]> blockRects = new HashMap<>();
        Map<String, double[]> cellRects = new HashMap<>();
        lastBlockRects.clear();
        lastCellRects.clear();

        long prevEnd = -1;
        double x = 8;
        for (Event.BlockView b : blocks) {
            double blockH = drawBlock(g, b, 8, y, w - 16, blockRects, cellRects);
            if (prevEnd >= 0 && b.addr() > prevEnd) {
                long gap = b.addr() - prevEnd;
                g.setFont(F_ADDR);
                g.setFill(GAP);
                g.setTextAlign(TextAlignment.RIGHT);
                // 跨区域（栈区 0x7FFC… ↔ 全局/堆区 0x0F80…）的「空隙」不是一个结构体的闲置空间，
                // 写字节数会让人以为“这里有 8 MB 可以被这个结构体用”，所以只标区域分隔。
                if (gap > 65536) {
                    g.fillText("— 区域分隔 —", w - 12, y + 10);
                } else {
                    g.fillText("↑ " + gap + "B 空闲", w - 12, y + 10);
                }
            }
            y += blockH + BLOCK_GAP;
            prevEnd = Math.max(prevEnd, (long) b.addr() + b.size());
            if (y > h - 20) {
                break;
            }
        }

        // ---- 箭头（最后画，压在块上面） ----
        drawArrows(g, varRects, blockRects, cellRects, blocks);
        lastBlockRects.putAll(blockRects);
        lastCellRects.putAll(cellRects);
        highlightRect(g);
    }

    /** 联动高亮：命中的块描蓝框，命中的那一格再叠一层更粗的框。 */
    private void highlightRect(GraphicsContext g) {
        if (highlightAddr == 0) {
            return;
        }
        g.setStroke(Color.web("#1A4AA8"));
        g.setLineWidth(2.2);
        for (Map.Entry<String, double[]> en : lastBlockRects.entrySet()) {
            for (Event.BlockView b : event.blocks()) {
                if (!b.id().equals(en.getKey())) {
                    continue;
                }
                int end = b.addr() + b.size();
                boolean inside = highlightAddr >= b.addr() && highlightAddr < end;
                if (b.addr() == highlightAddr || inside) {
                    double[] r = en.getValue();
                    g.strokeRoundRect(r[0] - 1.5, r[1] - 1.5, r[2] + 3, r[3] + 3, 4, 4);
                }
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
                    g.setLineWidth(3.0);
                    g.setStroke(Color.web("#D92B4B"));
                    g.strokeRect(r[0], r[1], r[2], r[3]);
                    g.setLineWidth(2.2);
                    g.setStroke(Color.web("#1A4AA8"));
                }
            }
        }
    }

    /** 命中测试：返回点中的单元地址（没有命中返回 0）。 */
    public int hitTest(double x, double y) {
        for (Map.Entry<String, double[]> en : lastCellRects.entrySet()) {
            double[] r = en.getValue();
            if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) {
                String[] parts = en.getKey().split(":");
                int idx = Integer.parseInt(parts[1]);
                for (Event.BlockView b : event.blocks()) {
                    if (b.id().equals(parts[0]) && idx < b.cells().size()) {
                        return b.cells().get(idx).addr();
                    }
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

    /** 一个块占多宽：单元格多则折行（保证"展开"，不折叠）。 */
    private double[] blockSize(Event.BlockView b, double avail) {
        int n = Math.max(1, b.cells().size());
        double perRow = Math.max(1, Math.floor((avail - 8) / CELL_W));
        int rows = (int) Math.ceil(n / perRow);
        double cols = Math.min(n, perRow);
        return new double[]{cols * CELL_W + 2, rows * (CELL_H + ADDR_H) + BLOCK_TAG_H};
    }

    /**
     * 画一个内存块，返回它的高度。
     *
     * <p>两种模式：单元格少（≤ 40）用「完整模式」逐格显示值/键/地址；
     * 单元格多（矩阵、长数组）用「紧凑模式」画成小方块，否则 20×20 的邻接矩阵会把画布撑爆
     * （矩阵的具体数值由逻辑视图的 GRID 展示，两者分工）。
     */
    private double drawBlock(GraphicsContext g, Event.BlockView b, double x, double y, double avail,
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
            }
            cellRects.put(b.id() + ":" + i, new double[]{cx, cy, cw, compact ? 13 : CELL_H});
        }
        double rows = Math.max(1, (int) Math.ceil(n / perRow));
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

    /** 紧凑模式：只画颜色与状态，不写字（矩阵数值看逻辑视图的 GRID）。 */
    private void drawCompactCell(GraphicsContext g, Event.CellView c, double x, double y,
                                 double cw, Event.BlockView b) {
        String v = c.v() == null ? "" : c.v();
        Color fill = CELL_DATA;
        if (v.startsWith("0x") || v.equals("NULL")) {
            fill = v.equals("NULL") ? CELL_NULL : CELL_PTR;
        } else if (v.equals("0")) {
            fill = CELL_NULL;
        }
        g.setFill(fill);
        g.fillRect(x + 0.5, y + 0.5, cw - 1, 13);
        g.setStroke(BORDER);
        g.setLineWidth(0.7);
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
        g.setFill(fill);
        g.fillRect(x + 0.5, y + 0.5, cw - 1, CELL_H - 1);
        g.setStroke("active".equals(b.state()) ? BORDER_ACTIVE : BORDER);
        g.setLineWidth("active".equals(b.state()) ? 1.8 : 1);
        g.strokeRect(x + 0.5, y + 0.5, cw - 1, CELL_H - 1);

        // 键（左上，截断）
        g.setFont(F_KEY);
        g.setFill(KEY);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(shortKey(c.k()), x + 3, y + 9);

        // 值（居中）
        g.setFont(F_VAL);
        g.setFill(txt);
        g.setTextAlign(TextAlignment.CENTER);
        g.fillText(trunc(v, (int) ((cw - 4) / 6.2)), x + cw / 2, y + CELL_H - 7);

        // cell 级地址（正下方）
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

    // ============================ 变量区 ============================

    private Map<String, double[]> drawVars(GraphicsContext g, List<Event.VarView> vars,
                                           double x0, double y0, double avail) {
        Map<String, double[]> rects = new HashMap<>();
        double x = x0;
        double y = y0;
        double bw;
        for (Event.VarView v : vars) {
            bw = Math.min(150, 26 + v.name().length() * 7 + v.value().length() * 7);
            if (x + bw > x0 + avail) {
                x = x0;
                y += 22;
            }
            boolean active = "active".equals(v.state()) || "ref".equals(v.state());
            g.setFill(VAR_BG);
            g.fillRoundRect(x, y, bw, 18, 6, 6);
            g.setStroke(active ? VAR_ACTIVE : VAR_LINE);
            g.setLineWidth(active ? 1.6 : 1);
            g.strokeRoundRect(x, y, bw, 18, 6, 6);
            g.setFont(F_VAR);
            g.setTextAlign(TextAlignment.LEFT);
            g.setFill(Color.web("#243447"));
            g.fillText(v.name(), x + 4, y + 12.5);
            g.setFill(VAL_PTR);
            g.fillText(trunc(v.value(), 8), x + 4 + v.name().length() * 7, y + 12.5);
            g.setFont(F_ADDR);
            g.setFill(ADDR);
            g.fillText(String.format("0x%04X", v.addr()), x + bw - 34, y + 12.5);
            rects.put(v.name(), new double[]{x, y, bw, 18});
            x += bw + 6;
        }
        return rects;
    }

    // ============================ 箭头 ============================

    private void drawArrows(GraphicsContext g, Map<String, double[]> varRects,
                            Map<String, double[]> blockRects, Map<String, double[]> cellRects,
                            List<Event.BlockView> blocks) {
        g.setLineDashes();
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
            arrow(g, from[0] + from[2] / 2, from[1] + from[3], to[0] + to[2] / 2, to[1], ARROW_VAR);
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
                arrow(g, from[0] + from[2] / 2, from[1] + from[3],
                        to[0] + to[2] / 2, to[1], arrowColor(c.k()));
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
        g.setLineWidth(1.5);
        double my = (y1 + y2) / 2;
        g.beginPath();
        g.moveTo(x1, y1);
        g.bezierCurveTo(x1, my, x2, my, x2, y2 - 3);
        g.stroke();
        g.setFill(color);
        g.fillPolygon(new double[]{x2, x2 - 4, x2 + 4}, new double[]{y2, y2 - 8, y2 - 8}, 3);
    }
}

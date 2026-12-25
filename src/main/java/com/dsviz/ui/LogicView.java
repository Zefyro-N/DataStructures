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
import java.util.List;
import java.util.Map;

/**
 * 逻辑结构视图（DESIGN §6 ②）：LIST / VLIST / TREE / GRAPH / GRID 五种布局。
 *
 * <p><b>只依赖 {@code Event}</b>：结点与边由引擎推导好（{@code Event.Logic}），这里只负责画。
 */
public final class LogicView extends Pane {

    private static final Color BG = Color.web("#FFFFFF");
    private static final Color BOX_BG = Color.web("#FFFFFF");
    private static final Color BOX_LINE = Color.web("#9DB3CF");
    private static final Color BOX_LINE_ACTIVE = Color.web("#D92B4B");
    private static final Color BOX_BG_ACTIVE = Color.web("#FFE4E9");
    private static final Color BOX_BG_DONE = Color.web("#DCF5E7");
    private static final Color BOX_LINE_DONE = Color.web("#17864F");
    private static final Color BOX_BG_DIM = Color.web("#F3F6FA");
    private static final Color BOX_LINE_SWAP = Color.web("#C0261C");
    private static final Color BOX_BG_SWAP = Color.web("#FFDFDC");
    private static final Color TEXT = Color.web("#1F2C3D");
    private static final Color TEXT_DIM = Color.web("#9AA7B8");
    private static final Color SUB = Color.web("#93A3B8");
    private static final Color EDGE_NEXT = Color.web("#3B6EF0");
    private static final Color EDGE_PRIOR = Color.web("#D1477A");
    private static final Color EDGE_LCHILD = Color.web("#0F8F74");
    private static final Color EDGE_RCHILD = Color.web("#D97706");
    private static final Color EDGE_THREAD = Color.web("#7C4DD6");
    private static final Color EDGE_GRAPH = Color.web("#6B7D94");
    private static final Color EDGE_WEIGHT = Color.web("#243447");
    private static final Color MARK = Color.web("#C21F3E");
    private static final Color CAPTION = Color.web("#8496AB");
    private static final Color GRID_LINE = Color.web("#CDD9E8");
    private static final Color GRID_HDR = Color.web("#8496AB");
    private static final Color BAR_NORMAL = Color.web("#B9C7D8");
    private static final Color BAR_ACTIVE = Color.web("#F2C230");
    private static final Color BAR_SWAP = Color.web("#E2453C");
    private static final Color BAR_DONE = Color.web("#35A46A");
    private static final Color BAR_EDGE = Color.web("#7C8CA0");

    private static final Font F_MAIN = Font.font("Consolas", 13);
    private static final Font F_SUB = Font.font("Consolas", 9);
    private static final Font F_MARK = Font.font("Consolas", 11);
    private static final Font F_CAP = Font.font("Microsoft YaHei", 11);
    private static final Font F_HDR = Font.font("Microsoft YaHei", 10.5);

    private final Canvas canvas = new Canvas();
    private Event.Logic logic = Event.Logic.EMPTY;
    private List<Event.StatView> stats = List.of();
    private String placeholder;

    // ---- TASK-0017：命中测试与"内存 → 逻辑"联动 ----
    private final Map<String, double[]> hitRects = new HashMap<>();
    private final Map<String, Event.Node> nodesById = new HashMap<>();
    /** 被选中的结点 id（null = 未选中）。 */
    private String selectedId;
    /** 被高亮的地址（由内存视图点选触发，0 = 无）。 */
    private int highlightAddr;
    private int highlightLen;
    private java.util.function.Consumer<Event.Node> onNodeSelected;
    private Runnable onClearSelection;

    public void setOnNodeSelected(java.util.function.Consumer<Event.Node> c) {
        this.onNodeSelected = c;
    }

    public void setOnClearSelection(Runnable r) {
        this.onClearSelection = r;
    }

    /** 由内存视图点单元触发：高亮 addr 命中的结点（或落在 [addr, addr+len) 的结点）。 */
    public void setHighlightAddr(int addr, int len) {
        this.highlightAddr = addr;
        this.highlightLen = len;
        redraw();
    }

    public void clearSelection() {
        selectedId = null;
        highlightAddr = 0;
        highlightLen = 0;
        redraw();
    }

    public String selectedId() {
        return selectedId;
    }

    /** 命中测试：返回点中的结点（没有命中返回 null）。 */
    public Event.Node hitTest(double x, double y) {
        for (Map.Entry<String, double[]> en : hitRects.entrySet()) {
            double[] r = en.getValue();
            if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) {
                return nodesById.get(en.getKey());
            }
        }
        return null;
    }

    /** 选中某个结点并回调（MainApp 负责联动内存与详情页）。 */
    public void select(Event.Node nd) {
        selectedId = nd == null ? null : nd.id();
        if (nd != null && onNodeSelected != null) {
            onNodeSelected.accept(nd);
        }
        redraw();
    }

    public void selectById(String id) {
        Event.Node nd = nodesById.get(id);
        if (nd != null) {
            select(nd);
        }
    }
    /** 当前图是否为有向图（由引擎的 caption 指明）。 */
    private boolean directed;

    /** 帧间变化（TASK-0027 §二-3）：本帧新增结点 id / 新增边（FrameDiff.edgeKey）。 */
    private java.util.Set<String> diffNodes = java.util.Set.of();
    private java.util.Set<String> diffEdges = java.util.Set.of();
    private static final Color DIFF = Color.web("#E0A100");

    /** 由 MainApp 在 render 前设置本帧相对上一帧的「新增结点 / 新增边」。 */
    public void setFrameDiff(java.util.Set<String> newNodes, java.util.Set<String> newEdges) {
        this.diffNodes = newNodes == null ? java.util.Set.of() : newNodes;
        this.diffEdges = newEdges == null ? java.util.Set.of() : newEdges;
    }

    public LogicView() {
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        widthProperty().addListener((o, a, b) -> redraw());
        heightProperty().addListener((o, a, b) -> redraw());
        setStyle("-fx-background-color: white;");
        setOnMouseClicked(ev -> {
            Event.Node nd = hitTest(ev.getX(), ev.getY());
            if (nd != null) {
                select(nd);
            } else {
                selectedId = null;
                if (onClearSelection != null) {
                    onClearSelection.run();
                }
                redraw();
            }
        });
    }

    /** Esc 取消选中（由 MainApp 统一转发场景级按键）。 */
    public void escape() {
        selectedId = null;
        if (onClearSelection != null) {
            onClearSelection.run();
        }
        redraw();
    }

    public void render(Event e) {
        this.placeholder = null;
        this.logic = e == null ? Event.Logic.EMPTY : e.logic();
        this.stats = e == null || e.stats() == null ? List.of() : e.stats();
        redraw();
    }

    /**
     * 清空并显示占位文字（新一次运行开始时用）。
     *
     * <p>不清空的话，切到新示例时右侧还挂着上一个程序的图——答辩时最容易被当成"状态没洗干净"。
     */
    public void clear(String text) {
        this.placeholder = text;
        this.logic = Event.Logic.EMPTY;
        this.stats = List.of();
        redraw();
    }

    // ============================ 绘制入口 ============================

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w < 10 || h < 10) {
            return;
        }
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setFill(BG);
        g.fillRect(0, 0, w, h);
        Event.Logic L = logic;
        if (L == null || L.layout() == null || L.layout() == Event.Layout.NONE
                || L.nodes().isEmpty()) {
            g.setFont(F_CAP);
            g.setFill(CAPTION);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(placeholder != null ? placeholder : "（本帧没有可绘制的逻辑结构）", w / 2, h / 2);
            return;
        }
        hitRects.clear();
        nodesById.clear();
        for (Event.Node nd : L.nodes()) {
            nodesById.put(nd.id(), nd);
        }
        if (L.caption() != null && !L.caption().isBlank()) {
            g.setFont(F_CAP);
            g.setFill(CAPTION);
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(L.caption(), 10, 18);
        }
        switch (L.layout()) {
            case TREE -> drawTree(g, L, w, h);
            case GRAPH -> drawGraph(g, L, w, h);
            case GRID -> drawGrid(g, L, w, h);
            case BARS -> drawBars(g, L, w, h);
            case VLIST -> drawList(g, L, w, h, true);
            default -> drawList(g, L, w, h, false);
        }
        drawDiffOverlay(g, L);
    }

    /**
     * 帧间变化叠加（TASK-0027 §二-3）：新增结点 → 金色外圈 + 左上角 ●；新增边 → 金色虚线。
     * <b>叠加</b>在既有绘制之上：不改任何 state 颜色语义、不改布局坐标。
     */
    private void drawDiffOverlay(GraphicsContext g, Event.Logic L) {
        if (diffNodes.isEmpty() && diffEdges.isEmpty()) {
            return;
        }
        for (Event.Edge e : L.edges()) {
            if (!diffEdges.contains(FrameDiff.edgeKey(e))) {
                continue;
            }
            double[] s = hitRects.get(e.from());
            double[] t = hitRects.get(e.to());
            if (s == null || t == null) {
                continue;
            }
            g.setStroke(DIFF);
            g.setLineWidth(2.4);
            g.setLineDashes(5, 4);
            g.strokeLine(s[0] + s[2] / 2, s[1] + s[3] / 2, t[0] + t[2] / 2, t[1] + t[3] / 2);
        }
        g.setLineDashes();
        for (Event.Node n : L.nodes()) {
            if (!diffNodes.contains(n.id())) {
                continue;
            }
            double[] p = hitRects.get(n.id());
            if (p == null) {
                continue;
            }
            g.setStroke(DIFF);
            g.setLineWidth(2.4);
            g.strokeRoundRect(p[0] - 3, p[1] - 3, p[2] + 6, p[3] + 6, 10, 10);
            g.setFill(DIFF);
            g.fillOval(p[0] - 5, p[1] - 5, 8, 8);
        }
    }

    // ============================ LIST / VLIST ============================

    private void drawList(GraphicsContext g, Event.Logic L, double w, double h, boolean vertical) {
        List<Event.Node> nodes = L.nodes();
        int n = nodes.size();
        double bw = vertical ? 64 : Math.min(56, Math.max(34, (w - 40) / Math.max(1, n) - 10));
        double bh = vertical ? 30 : 38;
        double gap = vertical ? 8 : Math.max(8, (w - 40 - n * bw) / Math.max(1, n));

        Map<String, double[]> pos = new HashMap<>();
        for (int i = 0; i < n; i++) {
            double x;
            double y;
            if (vertical) {
                x = 34;
                y = h - 26 - (i + 1) * (bh + gap);
            } else {
                x = 20 + i * (bw + gap);
                y = 52;
            }
            pos.put(nodes.get(i).id(), new double[]{x, y, bw, bh});
            hitRects.put(nodes.get(i).id(), new double[]{x, y, bw, bh});
        }
        // 边
        for (Event.Edge ed : L.edges()) {
            double[] s = pos.get(ed.from());
            double[] t = pos.get(ed.to());
            if (s == null || t == null) {
                continue;
            }
            g.setStroke(edgeColor(ed.kind()));
            g.setLineWidth(1.6);
            arrowEdge(g, s, t, ed.kind());
        }
        // 结点
        for (Event.Node nd : nodes) {
            double[] p = pos.get(nd.id());
            if (p == null) {
                continue;
            }
            drawBox(g, p[0], p[1], p[2], p[3], nd);
        }
        // 标记
        drawMarks(g, L.marks(), pos);
    }

    private void arrowEdge(GraphicsContext g, double[] s, double[] t, String kind) {
        boolean toRight = t[0] >= s[0] + s[2];
        double sx;
        double sy;
        double ex;
        double ey;
        if (toRight) {
            sx = s[0] + s[2];
            sy = s[1] + s[3] / 2;
            ex = t[0];
            ey = t[1] + t[3] / 2;
            if (kind.equals("link")) {
                g.strokeLine(sx, sy, ex, ey);
                return;
            }
            double mx = (sx + ex) / 2;
            strokeBezier(g, sx, sy, mx, sy, mx, ey, ex, ey);
            arrowHead(g, ex, ey, 0);
        } else {
            // 回指（循环链表 / prior）
            sx = s[0] + s[2] * 0.7;
            sy = s[1] + s[3];
            ex = t[0] + t[2] * 0.3;
            ey = t[1] + t[3];
            strokeBezier(g, sx, sy, sx, sy + 34, ex, ey + 34, ex, ey + 3);
            arrowHead(g, ex, ey + 3, -90);
        }
    }

    private void strokeBezier(GraphicsContext g, double x1, double y1, double c1x, double c1y,
                              double c2x, double c2y, double x2, double y2) {
        g.beginPath();
        g.moveTo(x1, y1);
        g.bezierCurveTo(c1x, c1y, c2x, c2y, x2, y2);
        g.stroke();
    }

    private void arrowHead(GraphicsContext g, double x, double y, double angleDeg) {
        double a = Math.toRadians(angleDeg);
        double len = 7;
        double w = 3.4;
        double x1 = x - len * Math.cos(a) + w * Math.sin(a);
        double y1 = y - len * Math.sin(a) - w * Math.cos(a);
        double x2 = x - len * Math.cos(a) - w * Math.sin(a);
        double y2 = y - len * Math.sin(a) + w * Math.cos(a);
        g.setFill(g.getStroke());
        g.fillPolygon(new double[]{x, x1, x2}, new double[]{y, y1, y2}, 3);
    }

    private void drawBox(GraphicsContext g, double x, double y, double w, double h, Event.Node nd) {
        String st = nd.state() == null ? "normal" : nd.state();
        Color line = BOX_LINE;
        Color fill = BOX_BG;
        Color txt = TEXT;
        double lw = 1.3;
        switch (st) {
            case "active" -> {
                line = BOX_LINE_ACTIVE;
                fill = BOX_BG_ACTIVE;
                lw = 2.2;
            }
            case "done" -> {
                line = BOX_LINE_DONE;
                fill = BOX_BG_DONE;
            }
            case "swap" -> {
                line = BOX_LINE_SWAP;
                fill = BOX_BG_SWAP;
                lw = 2.2;
            }
            case "dim" -> {
                fill = BOX_BG_DIM;
                txt = TEXT_DIM;
            }
            default -> {
            }
        }
        boolean selected = nd.id().equals(selectedId);
        boolean linked = highlightAddr != 0 && nd.addr() != 0
                && (nd.addr() == highlightAddr
                    || (nd.addr() >= highlightAddr && nd.addr() < highlightAddr + Math.max(1, highlightLen)));
        g.setFill(fill);
        g.fillRoundRect(x, y, w, h, 7, 7);
        g.setStroke(line);
        g.setLineWidth(lw);
        g.strokeRoundRect(x, y, w, h, 7, 7);
        if (linked) {
            g.setStroke(Color.web("#1A4AA8"));
            g.setLineWidth(2.6);
            g.strokeRoundRect(x - 1.5, y - 1.5, w + 3, h + 3, 8, 8);
        }
        if (selected) {
            g.setStroke(Color.web("#D92B4B"));
            g.setLineWidth(3.2);
            g.strokeRoundRect(x - 3, y - 3, w + 6, h + 6, 10, 10);
        }
        g.setFill(txt);
        g.setFont(F_MAIN);
        g.setTextAlign(TextAlignment.CENTER);
        boolean hasSub = nd.sub() != null && !nd.sub().isBlank();
        g.fillText(nd.label() == null ? "" : nd.label(), x + w / 2, y + h / 2 + (hasSub ? -3 : 5));
        if (hasSub) {
            g.setFont(F_SUB);
            g.setFill(SUB);
            g.fillText(nd.sub(), x + w / 2, y + h / 2 + 9);
        }
    }

    private void drawMarks(GraphicsContext g, List<Event.Mark> marks, Map<String, double[]> pos) {
        g.setFont(F_MARK);
        g.setTextAlign(TextAlignment.CENTER);
        for (Event.Mark m : marks) {
            double[] p = pos.get(m.id());
            if (p == null) {
                continue;
            }
            String side = m.side() == null ? "top" : m.side();
            // 根标记正名后可能是 HT[13] / bithrtree 之类：绘制时 token 截到 6 字符（TASK-0027 §二-4-3）
            String tok = m.text() == null ? "" : m.text();
            if (tok.length() > 6) {
                tok = tok.substring(0, 6);
            }
            g.setFill(MARK);
            g.setStroke(MARK);
            g.setLineWidth(1.3);
            double cx = p[0] + p[2] / 2;
            if ("bottom".equals(side)) {
                double y0 = p[1] + p[3] + 3;
                g.strokeLine(cx, y0, cx, y0 + 11);
                arrowHead(g, cx, y0 + 11, 90);
                g.fillText(tok, cx, y0 + 24);
            } else {
                double y0 = p[1] - 3;
                g.strokeLine(cx, y0 - 11, cx, y0);
                arrowHead(g, cx, y0, 90);
                g.fillText(tok, cx, y0 - 15);
            }
        }
    }

    // ============================ BARS（排序 / 查找） ============================

    /**
     * 条形图：柱高 = 数值线性映射，柱上数值、柱下下标，四色状态 + 游标标注 + 角上计数。
     *
     * <p>状态色与引擎给的 {@code Node.state} 一一对应，视图不改判任何状态。
     */
    private void drawBars(GraphicsContext g, Event.Logic L, double w, double h) {
        List<Event.Node> nodes = L.nodes();
        int n = nodes.size();
        if (n == 0) {
            g.setFont(F_CAP);
            g.setFill(CAPTION);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText("（还没有可画的数组）", w / 2, h / 2);
            return;
        }
        int max = Integer.MIN_VALUE;
        int min = Integer.MAX_VALUE;
        int[] vals = new int[n];
        for (int i = 0; i < n; i++) {
            int v = parseInt(nodes.get(i).label());
            vals[i] = v;
            max = Math.max(max, v);
            min = Math.min(min, v);
        }
        double top = 62;                 // 给游标标注留出位置
        double bottom = 34;              // 下标标签
        double plotH = Math.max(40, h - top - bottom - 12);
        double slot = (w - 24) / n;
        double bw = Math.max(6, Math.min(48, slot * 0.62));
        double baseY = top + plotH;
        int span = Math.max(1, max - Math.min(0, min));

        // 基线
        g.setStroke(GRID_LINE);
        g.setLineWidth(1);
        g.strokeLine(12, baseY, w - 12, baseY);

        Map<String, double[]> pos = new HashMap<>();
        for (int i = 0; i < n; i++) {
            Event.Node nd = nodes.get(i);
            double cx = 12 + slot * (i + 0.5);
            double ratio = (vals[i] - Math.min(0, min)) / (double) span;
            double bh = Math.max(3, ratio * plotH);          // 0 值也给最小可见高度
            double x = cx - bw / 2;
            double y = baseY - bh;
            g.setFill(barColor(nd.state()));
            g.fillRect(x, y, bw, bh);
            g.setStroke(BAR_EDGE);
            g.setLineWidth(1);
            g.strokeRect(x, y, bw, bh);
            boolean sel = nd.id().equals(selectedId);
            boolean linkedBar = highlightAddr != 0 && nd.addr() == highlightAddr;
            if (linkedBar) {
                g.setStroke(Color.web("#1A4AA8"));
                g.setLineWidth(2.6);
                g.strokeRect(x - 1.5, y - 1.5, bw + 3, bh + 3);
            }
            if (sel) {
                g.setStroke(Color.web("#D92B4B"));
                g.setLineWidth(3.0);
                g.strokeRect(x - 3, y - 3, bw + 6, bh + 6);
            }
            // 柱上数值
            g.setFont(F_SUB);
            g.setFill(TEXT);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(String.valueOf(vals[i]), cx, y - 4);
            // 柱下下标
            g.setFont(F_SUB);
            g.setFill(SUB);
            g.fillText(nd.sub() == null ? String.valueOf(i) : nd.sub(), cx, baseY + 13);
            pos.put(nd.id(), new double[]{x, y, bw, bh});
            hitRects.put(nd.id(), new double[]{x, y, bw, bh});
        }
        // 游标（i / j / pivot / min …）
        g.setFont(F_MARK);
        for (Event.Mark m : L.marks()) {
            double[] p = pos.get(m.id());
            if (p == null) {
                continue;
            }
            double cx = p[0] + p[2] / 2;
            g.setFill(MARK);
            g.setStroke(MARK);
            g.setLineWidth(1.3);
            double y0 = p[1] - 16;
            g.strokeLine(cx, y0, cx, p[1] - 4);
            arrowHead(g, cx, p[1] - 4, 90);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(m.text(), cx, y0 - 4);
        }
        // 角上计数（来自引擎 stats，不是视图自己数的）
        StringBuilder sb = new StringBuilder();
        for (Event.StatView st : stats) {
            if (sb.length() > 0) {
                sb.append("　");
            }
            sb.append(st.k()).append(" = ").append(st.v());
        }
        if (sb.length() > 0) {
            g.setFont(F_HDR);
            g.setFill(GRID_HDR);
            g.setTextAlign(TextAlignment.RIGHT);
            g.fillText(sb.toString(), w - 12, h - 10);
        }
    }

    /** 边的状态色：active 红（正在判定/松弛）、done 绿（已选中）、dim 灰（被拒）。 */
    private static Color edgeStateColor(String state) {
        return switch (state) {
            case "active" -> BOX_LINE_ACTIVE;
            case "done" -> BOX_LINE_DONE;
            case "dim" -> Color.web("#C3CBD6");
            default -> EDGE_GRAPH;
        };
    }

    private static Color barColor(String state) {
        if (state == null) {
            return BAR_NORMAL;
        }
        return switch (state) {
            case "active" -> BAR_ACTIVE;
            case "swap" -> BAR_SWAP;
            case "done" -> BAR_DONE;
            default -> BAR_NORMAL;
        };
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s == null ? "0" : s.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    // ============================ TREE ============================

    private void drawTree(GraphicsContext g, Event.Logic L, double w, double h) {
        List<Event.Node> nodes = L.nodes();
        Map<String, List<String>> children = new HashMap<>();
        Map<String, String> parent = new HashMap<>();
        for (Event.Edge e : L.edges()) {
            if (e.kind().equals("lchild") || e.kind().equals("rchild")) {
                children.computeIfAbsent(e.from(), k -> new ArrayList<>()).add(e.to());
                parent.put(e.to(), e.from());
            }
        }
        String root = null;
        for (Event.Node n : nodes) {
            if (!parent.containsKey(n.id())) {
                root = n.id();
                break;
            }
        }
        if (root == null) {
            root = nodes.get(0).id();
        }
        Map<String, double[]> pos = treeLayout(nodes, L.edges(), w, h, children, root);
        for (Map.Entry<String, double[]> en : pos.entrySet()) {
            hitRects.put(en.getKey(), en.getValue());
        }
        // 先画孩子边，再画线索（虚线），最后画结点
        for (Event.Edge e : L.edges()) {
            double[] s = pos.get(e.from());
            double[] t = pos.get(e.to());
            if (s == null || t == null) {
                continue;
            }
            g.setStroke(edgeColor(e.kind()));
            g.setLineWidth(1.5);
            if (e.kind().equals("thread")) {
                g.setLineDashes(5, 4);
            } else {
                g.setLineDashes();
            }
            boolean left = e.kind().equals("lchild");
            double sx = s[0] + s[2] * (left ? 0.34 : 0.66);
            double sy = s[1] + s[3];
            double ex = t[0] + t[2] / 2;
            double ey = t[1];
            double my = (sy + ey) / 2;
            strokeBezier(g, sx, sy, sx, my, ex, my, ex, ey);
            arrowHead(g, ex, ey, -90);
        }
        g.setLineDashes();
        for (Event.Node n : nodes) {
            double[] p = pos.get(n.id());
            if (p != null) {
                drawBox(g, p[0], p[1], p[2], p[3], n);
            }
        }
        drawMarks(g, L.marks(), pos);
    }

    /**
     * 树布局的<b>纯函数</b>（TASK-0024 §二-2，可单测）：id → {x, y, w, h}。
     *
     * <p>坐标公式与旧实现逐字一致（正常遍历的树坐标不变）：
     * 横坐标按中序序号、纵坐标按深度，位宽随步长收缩、整棵树居中。
     *
     * <p>新增：有结点没被孩子边覆盖（根选错 / 线索边 / 多于一个连通片）时，
     * 旧代码给它们默认 order=0/depth=0 ⇒ 全部叠在根的位置（只剩一个可见框）。
     * 现在把这些**孤立结点**单独排在树下方的一行/网格里（居中、等距），
     * 任意两个结点坐标不相等、且限制在画布内。
     */
    public static Map<String, double[]> treeLayout(List<Event.Node> nodes, List<Event.Edge> edges,
                                                   double w, double h) {
        Map<String, List<String>> children = new HashMap<>();
        for (Event.Edge e : edges) {
            if (e.kind().equals("lchild") || e.kind().equals("rchild")) {
                children.computeIfAbsent(e.from(), k -> new ArrayList<>()).add(e.to());
            }
        }
        Map<String, String> parent = new HashMap<>();
        for (Event.Edge e : edges) {
            if (e.kind().equals("lchild") || e.kind().equals("rchild")) {
                parent.put(e.to(), e.from());
            }
        }
        String root = null;
        for (Event.Node n : nodes) {
            if (!parent.containsKey(n.id())) {
                root = n.id();
                break;
            }
        }
        if (root == null && !nodes.isEmpty()) {
            root = nodes.get(0).id();
        }
        return treeLayout(nodes, edges, w, h, children, root);
    }

    /** 同上（children/root 已算好时的内部版本；抽出来只为少遍历一遍边）。 */
    private static Map<String, double[]> treeLayout(List<Event.Node> nodes, List<Event.Edge> edges,
                                                    double w, double h,
                                                    Map<String, List<String>> children, String root) {
        Map<String, Integer> order = new HashMap<>();
        Map<String, Integer> depth = new HashMap<>();
        int[] counter = {0};
        if (root != null) {
            assignTree(root, 0, children, edges, order, depth, counter);
        }
        // 防重叠（TASK-0004 §三-6-1）：横坐标按“中序序号”排，同一层不会撞车；
        // 位宽随步长收缩，保证 box 之间永远留缝；整棵树在画布内居中。
        int maxOrder = Math.max(1, counter[0]);
        int maxDepth = depth.values().stream().max(Integer::compareTo).orElse(1);
        double xStep = Math.min(88, Math.max(26, (w - 40) / Math.max(1, maxOrder)));
        double bw = Math.max(16, Math.min(46, xStep - 8));
        double bh = Math.max(20, Math.min(34, bw * 0.74));
        double yStep = Math.min(74, Math.max(bh + 14, (h - 110) / Math.max(1, maxDepth)));
        double x0 = (w - (maxOrder - 1) * xStep) / 2;
        x0 = Math.max(bw / 2 + 6, x0);

        Map<String, double[]> pos = new HashMap<>();
        List<Event.Node> orphans = new ArrayList<>();
        for (Event.Node n : nodes) {
            Integer o = order.get(n.id());
            Integer d = depth.get(n.id());
            if (o == null || d == null) {
                orphans.add(n);             // 没被孩子边走到：不能默认 (0,0) 叠到根上
                continue;
            }
            pos.put(n.id(), new double[]{x0 + o * xStep - bw / 2, 56 + d * yStep, bw, bh});
        }
        if (!orphans.isEmpty()) {
            // 孤立结点：排在树下方的一行/网格，居中、等距，夹在画布内
            int m = orphans.size();
            double gapX = 8;
            double gapY = 10;
            double margin = 12;
            int perRow = Math.max(1, (int) Math.floor((w - 2 * margin + gapX) / (bw + gapX)));
            perRow = Math.min(perRow, m);
            int rows = (m + perRow - 1) / perRow;
            double totalW = perRow * bw + (perRow - 1) * gapX;
            double startX = Math.max(margin, (w - totalW) / 2);
            double top = 56 + (maxDepth + 1) * yStep;
            double availH = Math.max(0, h - 4 - top - bh);
            double dy = rows > 1 ? Math.min(bh + gapY, availH / (rows - 1)) : 0;
            if (rows > 1 && dy < 1) {
                // 竖直空间不够：按单行铺（perRow 调大）
                perRow = m;
                rows = 1;
                totalW = perRow * bw + (perRow - 1) * gapX;
                startX = Math.max(margin, (w - totalW) / 2);
                dy = 0;
            }
            for (int i = 0; i < m; i++) {
                int col = i % perRow;
                int row = i / perRow;
                double x = startX + col * (bw + gapX);
                double y = top + row * dy;
                if (y + bh > h - 4) {
                    y = Math.max(4, h - 4 - bh);
                }
                if (x + bw > w - 4) {
                    x = Math.max(4, w - 4 - bw);
                }
                pos.put(orphans.get(i).id(), new double[]{x, y, bw, bh});
            }
        }
        return pos;
    }

    private static void assignTree(String id, int d, Map<String, List<String>> children,
                            List<Event.Edge> edges, Map<String, Integer> order,
                            Map<String, Integer> depth, int[] counter) {
        List<String> kids = children.getOrDefault(id, List.of());
        String lc = null;
        String rc = null;
        for (String k : kids) {
            boolean isLeft = edges.stream().anyMatch(e -> e.from().equals(id) && e.to().equals(k)
                    && e.kind().equals("lchild"));
            if (isLeft) {
                lc = k;
            } else {
                rc = k;
            }
        }
        if (lc != null) {
            assignTree(lc, d + 1, children, edges, order, depth, counter);
        }
        order.put(id, counter[0]++);
        depth.put(id, d);
        if (rc != null) {
            assignTree(rc, d + 1, children, edges, order, depth, counter);
        }
    }

    // ============================ GRAPH ============================

    private void drawGraph(GraphicsContext g, Event.Logic L, double w, double h) {
        // 有向与否写在引擎给的 caption 里（"有向"/"无向"），视图不自行推断
        this.directed = L.caption() != null && L.caption().contains("有向")
                && !L.caption().contains("无向");
        int n = L.nodes().size();
        double cx = w / 2;
        double cy = h / 2 + 10;
        double r = Math.max(60, Math.min(w, h) / 2 - 46);
        Map<String, double[]> pos = new HashMap<>();
        for (int i = 0; i < n; i++) {
            double ang = -Math.PI / 2 + i * 2 * Math.PI / Math.max(1, n);
            double[] rect = new double[]{
                    cx + r * Math.cos(ang) - 17, cy + r * Math.sin(ang) - 17, 34, 34};
            pos.put(L.nodes().get(i).id(), rect);
            hitRects.put(L.nodes().get(i).id(), rect);
        }
        for (Event.Edge e : L.edges()) {
            double[] s = pos.get(e.from());
            double[] t = pos.get(e.to());
            if (s == null || t == null) {
                continue;
            }
            // 边状态由引擎给（DESIGN v1.3 §A）：视图只按 state 上色，不自行推断
            String est = e.state() == null ? "normal" : e.state();
            g.setStroke(edgeStateColor(est));
            g.setLineWidth("normal".equals(est) ? 1.6 : 2.4);
            double x1 = s[0] + s[2] / 2;
            double y1 = s[1] + s[3] / 2;
            double x2 = t[0] + t[2] / 2;
            double y2 = t[1] + t[3] / 2;
            double dx = x2 - x1;
            double dy = y2 - y1;
            double len = Math.max(1, Math.hypot(dx, dy));
            double ux = dx / len;
            double uy = dy / len;
            g.strokeLine(x1 + ux * 17, y1 + uy * 17, x2 - ux * 17, y2 - uy * 17);
            // 有向图：在终点前画箭头（TASK-0007 §二-2）
            if (this.directed) {
                double ax = x2 - ux * 19;
                double ay = y2 - uy * 19;
                double a = Math.atan2(dy, dx);
                double size = 9;
                g.strokeLine(ax, ay, ax - size * Math.cos(a - 0.42), ay - size * Math.sin(a - 0.42));
                g.strokeLine(ax, ay, ax - size * Math.cos(a + 0.42), ay - size * Math.sin(a + 0.42));
            }
            // 边权：画在边中点（略微沿法线偏移，避免压在线上）
            if (e.label() != null && !e.label().isBlank()) {
                double mx = (x1 + x2) / 2;
                double my = (y1 + y2) / 2;
                g.setFont(F_SUB);
                g.setTextAlign(TextAlignment.CENTER);
                g.setFill(Color.web("#FFFFFF"));
                double tw = 6 + e.label().length() * 4.2;
                g.fillRect(mx - tw / 2, my - 7.5, tw, 13);
                g.setFill(EDGE_WEIGHT);
                g.fillText(e.label(), mx, my + 3.5);
                g.setStroke(edgeStateColor(est));
                g.setLineWidth("normal".equals(est) ? 1.6 : 2.4);
            }
        }
        for (Event.Node nd : L.nodes()) {
            double[] p = pos.get(nd.id());
            if (p == null) {
                continue;
            }
            String st = nd.state() == null ? "normal" : nd.state();
            g.setFill("done".equals(st) ? BOX_BG_DONE : "active".equals(st) ? BOX_BG_ACTIVE : BOX_BG);
            g.fillOval(p[0], p[1], p[2], p[3]);
            g.setStroke("done".equals(st) ? BOX_LINE_DONE
                    : "active".equals(st) ? BOX_LINE_ACTIVE : BOX_LINE);
            g.setLineWidth("normal".equals(st) ? 1.3 : 2.2);
            g.strokeOval(p[0], p[1], p[2], p[3]);
            g.setFill(TEXT);
            g.setFont(F_MAIN);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(nd.label(), p[0] + p[2] / 2, p[1] + p[3] / 2 + 5);
        }
    }

    // ============================ GRID ============================

    private void drawGrid(GraphicsContext g, Event.Logic L, double w, double h) {
        int n = L.nodes().size();
        if (n == 0) {
            return;
        }
        // 列头：三元组表用 hdr* 标记给出字段名（i / j / e），矩阵用 j=0..n
        Map<Integer, String> hdr = new HashMap<>();
        for (Event.Mark m : L.marks()) {
            if (m.id() != null && m.id().startsWith("hdr")) {
                try {
                    hdr.put(Integer.parseInt(m.id().substring(3)), m.text());
                } catch (NumberFormatException ignore) {
                    // 忽略
                }
            }
        }
        boolean isTriple = !hdr.isEmpty();

        // 列数必须取 sub 里"第二个"数字（"[行][列]" 的列）——
        // 以前取第一个，于是 tab[2][8] 会被画成 8 行 2 列（转置了）
        int cols = 0;
        int rowsFromSub = 0;
        if (isTriple) {
            cols = hdr.size();                     // 三元组表：列数 = 字段数（i/j/e）
        } else {
            for (Event.Node nd : L.nodes()) {
                String sub = nd.sub();
                if (sub == null || !sub.startsWith("[")) {
                    continue;
                }
                int close = sub.indexOf(']', 1);
                int open2 = sub.indexOf('[', 1);
                int close2 = open2 > 0 ? sub.indexOf(']', open2 + 1) : -1;
                try {
                    if (close > 1) {
                        rowsFromSub = Math.max(rowsFromSub, Integer.parseInt(sub.substring(1, close)) + 1);
                    }
                    if (open2 > 0 && close2 > open2) {
                        cols = Math.max(cols, Integer.parseInt(sub.substring(open2 + 1, close2)) + 1);
                    }
                } catch (NumberFormatException ignore) {
                    // 忽略
                }
            }
        }
        if (cols == 0) {
            cols = (int) Math.ceil(Math.sqrt(n));
        }
        int rows = rowsFromSub > 0 && cols > 0 && rowsFromSub * cols == n
                ? rowsFromSub : (int) Math.ceil(n / (double) cols);
        double cw = Math.min(46, (w - 70) / Math.max(1, cols));
        double ch = Math.min(34, (h - 90) / Math.max(1, rows));
        double x0 = 52;
        double y0 = 52;

        g.setFont(F_HDR);
        g.setTextAlign(TextAlignment.CENTER);
        g.setFill(GRID_HDR);
        for (int j = 0; j < cols; j++) {
            g.fillText(hdr.getOrDefault(j, "j=" + j), x0 + j * cw + cw / 2, y0 - 8);
        }
        for (int i = 0; i < rows; i++) {
            g.setTextAlign(TextAlignment.RIGHT);
            g.fillText(isTriple ? String.valueOf(i + 1) : "i=" + i, x0 - 6, y0 + i * ch + ch / 2 + 4);
        }
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                int idx = i * cols + j;
                if (idx >= n) {
                    continue;
                }
                Event.Node nd = L.nodes().get(idx);
                double x = x0 + j * cw;
                double y = y0 + i * ch;
                g.setFill(BOX_BG);
                g.fillRect(x, y, cw, ch);
                g.setStroke(GRID_LINE);
                g.setLineWidth(1);
                g.strokeRect(x, y, cw, ch);
                // TASK-0021 §三-2：GRID 单元格进命中表（B3 已给 TREE/LIST/BARS 做过），
                // 并画出选中（红粗框）/ 被内存联动高亮（蓝框）
                hitRects.put(nd.id(), new double[]{x, y, cw, ch});
                boolean selCell = nd.id().equals(selectedId);
                // 单元格是"一格一个地址"：只认精确命中（用范围会把整块全点亮）
                boolean linkedCell = highlightAddr != 0 && nd.addr() == highlightAddr;
                if (linkedCell || selCell) {
                    g.setFill(linkedCell ? Color.web("#E8F0FE") : Color.web("#FFE4E9"));
                    g.fillRect(x + 0.5, y + 0.5, cw - 1, ch - 1);
                }
                if (linkedCell) {
                    g.setStroke(Color.web("#1A4AA8"));
                    g.setLineWidth(2.4);
                    g.strokeRect(x + 1, y + 1, cw - 2, ch - 2);
                    g.setStroke(GRID_LINE);
                    g.setLineWidth(1);
                }
                if (selCell) {
                    g.setStroke(Color.web("#D92B4B"));
                    g.setLineWidth(3.0);
                    g.strokeRect(x - 1.5, y - 1.5, cw + 3, ch + 3);
                    g.setStroke(GRID_LINE);
                    g.setLineWidth(1);
                }
                g.setFill(TEXT);
                g.setFont(F_MAIN);
                g.setTextAlign(TextAlignment.CENTER);
                g.fillText(nd.label(), x + cw / 2, y + ch / 2 + 5);
            }
        }
    }

    private static Color edgeColor(String kind) {
        return switch (kind == null ? "" : kind) {
            case "prior" -> EDGE_PRIOR;
            case "lchild" -> EDGE_LCHILD;
            case "rchild" -> EDGE_RCHILD;
            case "thread" -> EDGE_THREAD;
            case "graph" -> EDGE_GRAPH;
            case "link" -> GRID_LINE;
            default -> EDGE_NEXT;
        };
    }
}

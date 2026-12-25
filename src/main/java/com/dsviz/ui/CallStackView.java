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

import java.util.List;

/**
 * 调用栈视图（DESIGN §6 ④）：递归时帧逐层压入/弹出 + 当前帧高亮 + 递归深度。
 *
 * <p>只画 {@code Event.frames()}。栈顶（depth=0，当前正在执行的帧）在最上方并高亮。
 */
public final class CallStackView extends Pane {

    private static final Color BG = Color.web("#FFFFFF");
    private static final Color FRAME_BG = Color.web("#F6F9FE");
    private static final Color FRAME_BG_TOP = Color.web("#E7EFFF");
    private static final Color FRAME_LINE = Color.web("#C8D5E6");
    private static final Color FRAME_LINE_TOP = Color.web("#2257C7");
    private static final Color TEXT = Color.web("#243447");
    private static final Color TEXT_TOP = Color.web("#1A4AA8");
    private static final Color SUB = Color.web("#93A3B8");

    private static final Font F_NAME = Font.font("Consolas", 11.5);
    private static final Font F_SUB = Font.font("Consolas", 9);

    private final Canvas canvas = new Canvas();
    private List<Event.FrameInfo> frames = List.of();
    private String placeholder;

    /** 每帧的固定行高：不随帧数压缩，深递归时靠外层滚动条，绝不裁帧（TASK-0004 §三-6-2）。 */
    private static final double ROW_H = 26;
    private static final double HEAD_H = 22;

    public CallStackView() {
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        widthProperty().addListener((o, a, b) -> redraw());
        heightProperty().addListener((o, a, b) -> redraw());
        setStyle("-fx-background-color: white;");
    }

    public void render(Event e) {
        this.placeholder = null;
        this.frames = e == null ? List.of() : e.frames();
        redraw();
    }

    /** 清空并显示占位文字（新一次运行开始时用）。 */
    public void clear(String text) {
        this.placeholder = text;
        this.frames = List.of();
        redraw();
    }

    private void redraw() {
        double w = getWidth();
        double need = HEAD_H + frames.size() * ROW_H + 6;
        if (Math.abs(canvas.getHeight() - need) > 0.5) {
            canvas.setHeight(need);
            setPrefHeight(need);
        }
        double h = Math.max(getHeight(), need);
        if (w < 10) {
            return;
        }
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setFill(BG);
        g.fillRect(0, 0, w, Math.max(h, need));

        g.setFont(F_SUB);
        g.setFill(SUB);
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("调用栈（深度 " + frames.size() + "）", 8, 14);

        if (frames.isEmpty()) {
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(placeholder != null ? placeholder : "（无调用帧）", w / 2, h / 2);
            return;
        }
        double y = HEAD_H;
        double boxH = ROW_H;
        for (int i = 0; i < frames.size(); i++) {
            Event.FrameInfo f = frames.get(i);
            boolean top = i == 0;
            g.setFill(top ? FRAME_BG_TOP : FRAME_BG);
            g.fillRoundRect(6, y, w - 12, boxH - 3, 6, 6);
            g.setStroke(top ? FRAME_LINE_TOP : FRAME_LINE);
            g.setLineWidth(top ? 1.8 : 1);
            g.strokeRoundRect(6, y, w - 12, boxH - 3, 6, 6);

            g.setFont(F_NAME);
            g.setFill(top ? TEXT_TOP : TEXT);
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(f.func() + "()", 12, y + boxH / 2 + 2);

            g.setFont(F_SUB);
            g.setFill(SUB);
            g.setTextAlign(TextAlignment.RIGHT);
            g.fillText("L" + f.line() + "  d=" + f.depth(), w - 14, y + boxH / 2 + 2);
            y += boxH;
        }
    }
}

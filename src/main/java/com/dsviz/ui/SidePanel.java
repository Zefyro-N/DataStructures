/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * 右侧辅助面板的<b>骨架</b>（TASK-0015 §三-1）。
 *
 * <p>本批只做"位置 + 开合 + 占位"：覆盖式 380px、默认收起，内容（AI / 详情 / 日志三个 Tab）
 * 归 B2。这里刻意不放任何业务控件——B2 填内容时不需要动 B1 的布局代码。
 */
public final class SidePanel extends BorderPane {

    private final Runnable onClose;

    public SidePanel() {
        this(null);
    }

    public SidePanel(Runnable onClose) {
        this.onClose = onClose;

        Label title = new Label("辅助面板");
        title.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #33475F;");
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        Button close = new Button("✕");
        close.setStyle("-fx-font-size: 11px; -fx-padding: 0 4 0 4;");
        close.setOnAction(e -> {
            if (this.onClose != null) {
                this.onClose.run();
            }
        });

        HBox header = new HBox(6, title, grow, close);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(6, 8, 6, 10));
        header.setStyle("-fx-background-color: #F5F8FD; -fx-border-color: transparent transparent #DDE5F0 transparent;");

        Label placeholder = new Label("""
                内容在 B2 提供：
                  · AI 助手（检查 + 执行状态解释）
                  · 详情（选中结点的 id / 地址 / 字段）
                  · 日志（完整 printf 与诊断记录）

                本批只做骨架与开合（覆盖 / 停靠 / 隐藏）。
                """);
        placeholder.setWrapText(true);
        placeholder.setStyle("-fx-font-size: 12px; -fx-text-fill: #7A8798;");
        VBox body = new VBox(10, placeholder);
        body.setPadding(new Insets(12));

        setTop(header);
        setCenter(body);
        setPrefWidth(380);
        setStyle("-fx-background-color: #FBFDFF;"
                + " -fx-border-color: #DDE5F0 transparent #DDE5F0 #DDE5F0;");
        setEffect(new javafx.scene.effect.DropShadow(12, 0, 0,
                javafx.scene.paint.Color.rgb(0, 0, 0, 0.18)));
    }
}

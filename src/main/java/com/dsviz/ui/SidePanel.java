/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * 右侧辅助面板（TASK-0016 §三-1）：<b>详情 / 日志</b> 两个 Tab，覆盖式 380px
 * （AI 助手 Tab 已随 TASK-0018 彻底移除）。
 *
 * <p>三条边界（UI-DESIGN §3.4）：
 * <ol>
 *   <li>覆盖态<b>不改变</b>中央宽度（overlay，不参与宽度竞争）</li>
 *   <li>面板内的操作<b>不改变</b>执行帧 / 播放状态 / 当前选择（只读联动）</li>
 * </ol>
 */
public final class SidePanel extends BorderPane {

    private final TabPane tabs = new TabPane();
    private final DetailView detail = new DetailView();
    private final LogView log = new LogView();
    private Tab detailTab;
    private Tab logTab;

    public SidePanel(Runnable onClose) {
        Label title = new Label("辅助面板");
        title.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #33475F;");
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        Button close = new Button("✕");
        close.setStyle("-fx-font-size: 11px; -fx-padding: 0 4 0 4;");
        close.setTooltip(new javafx.scene.control.Tooltip("收起面板"));
        close.setOnAction(e -> {
            if (onClose != null) {
                onClose.run();
            }
        });

        HBox header = new HBox(6, title, grow, close);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(6, 8, 6, 10));
        header.setStyle("-fx-background-color: #F5F8FD;"
                + " -fx-border-color: transparent transparent #DDE5F0 transparent;");

        detailTab = new Tab("详情", detail);
        logTab = new Tab("日志", log);
        tabs.getTabs().addAll(detailTab, logTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        setTop(header);
        setCenter(tabs);
        setPrefWidth(380);
        setMinWidth(320);
        setMaxWidth(460);
        setStyle("-fx-background-color: #FBFDFF;"
                + " -fx-border-color: #DDE5F0 transparent #DDE5F0 #DDE5F0;");
        setEffect(new javafx.scene.effect.DropShadow(12, 0, 0,
                javafx.scene.paint.Color.rgb(0, 0, 0, 0.18)));
    }

    public DetailView detail() {
        return detail;
    }

    public LogView log() {
        return log;
    }

    public void selectDetail() {
        tabs.getSelectionModel().select(detailTab);
    }

    public void selectLog() {
        tabs.getSelectionModel().select(logTab);
    }

    /** 面板请求的宽度（停靠态用）：夹在 320–460。 */
    public double requestedWidth() {
        return Math.max(320, Math.min(460, getPrefWidth()));
    }
}

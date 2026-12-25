/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * 中央区右侧的<b>调用栈竖条</b>（TASK-0015 §三-2）：把原来的窄栏变成"可折叠的竖条"。
 *
 * <p>折叠后<b>不丢信息</b>：边缘保留一个纵向「深度 N」徽标，点一下就展开。
 *
 * <p>渲染逻辑仍然全部在 {@link CallStackView} 里——本类只负责"放在哪、多宽、折不折"，
 * 不碰一行帧的绘制（TASK-0015 §五-4）。
 */
public final class CallStackStrip extends BorderPane {

    private final CallStackView view = new CallStackView();
    private final ScrollPane scroll;
    private final Label depthBadge = new Label("深度 0");
    private final Button collapseBtn = new Button("›");
    private final VBox collapsedRail = new VBox();
    private final Label depthDigits = new Label("0");
    private final HBox header;

    private boolean collapsed;
    private double expandedWidth = 180;
    private int depth;

    public CallStackStrip() {
        view.setPrefWidth(expandedWidth - 8);
        view.setMinWidth(120);

        scroll = new ScrollPane(view);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setStyle("-fx-background-color: white;");

        Label title = new Label("调用栈");
        title.setStyle("-fx-font-size: 11.5px; -fx-font-weight: bold; -fx-text-fill: #33475F;");
        depthBadge.setStyle("-fx-font-size: 11px; -fx-text-fill: #5B6B80;");
        collapseBtn.setStyle("-fx-font-size: 11px; -fx-padding: 0 4 0 4;");
        collapseBtn.setTooltip(new javafx.scene.control.Tooltip("折叠调用栈（留「深度 N」徽标）"));
        collapseBtn.setOnAction(e -> setCollapsed(!collapsed));

        HBox titleRow = new HBox(6, title, depthBadge);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(titleRow, Priority.ALWAYS);
        header = new HBox(4, titleRow, collapseBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(4, 4, 4, 8));
        header.setStyle("-fx-background-color: #F5F8FD; -fx-border-color: transparent transparent #DDE5F0 transparent;");

        // 折叠态：竖排的「深度 N」徽标 + 点开（用逐字竖排，旋转文本在窄条里会被裁掉）
        depthDigits.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #1A4AA8;");
        Label d1 = new Label("深");
        Label d2 = new Label("度");
        String st = "-fx-font-size: 11.5px; -fx-text-fill: #1A4AA8;";
        d1.setStyle(st);
        d2.setStyle(st);
        Button open = new Button("‹");
        open.setStyle("-fx-font-size: 11px; -fx-padding: 0 2 0 2;");
        open.setTooltip(new javafx.scene.control.Tooltip("展开调用栈"));
        open.setOnAction(e -> setCollapsed(false));
        collapsedRail.getChildren().addAll(open, d1, d2, depthDigits);
        collapsedRail.setAlignment(Pos.CENTER);
        collapsedRail.setSpacing(2);
        collapsedRail.setPadding(new Insets(6, 0, 6, 0));
        collapsedRail.setStyle("-fx-background-color: #F5F8FD;"
                + " -fx-border-color: transparent #C8D5E6 transparent #C8D5E6;");
        collapsedRail.setPrefWidth(34);

        setTop(header);
        setCenter(scroll);
        setPrefWidth(expandedWidth);
        setMinWidth(expandedWidth * 0.75);
        setStyle("-fx-border-color: transparent transparent transparent #DDE5F0;");
        this.depthBadge.setText("深度 0");
    }

    /** 渲染一帧（与 {@code CallStackView.render} 同源，只是多更新一次深度徽标）。 */
    public void render(Event e) {
        view.render(e);
        if (e != null && e.frames() != null) {
            depth = e.frames().size();
        } else if (e == null) {
            depth = 0;
        }
        depthBadge.setText("深度 " + depth);
        depthDigits.setText(String.valueOf(depth));
    }

    public int depth() {
        return depth;
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    /** 折叠/展开。折叠时宽度缩到 28px 的徽标条。 */
    public void setCollapsed(boolean on) {
        if (collapsed == on) {
            return;
        }
        collapsed = on;
        if (on) {
            setTop(null);
            setCenter(null);
            setCenter(collapsedRail);
            setPrefWidth(34);
            setMinWidth(34);
            setMaxWidth(34);
        } else {
            setCenter(null);
            setTop(header);
            setCenter(scroll);
            setPrefWidth(expandedWidth);
            setMinWidth(expandedWidth * 0.75);
            setMaxWidth(Double.MAX_VALUE);
        }
    }

    /** 宽度档位：宽屏 180，1280–1600 档 150（UI-DESIGN §2.2）。 */
    public void setExpandedWidth(double w) {
        this.expandedWidth = w;
        view.setPrefWidth(Math.max(120, w - 8));
        if (!collapsed) {
            setPrefWidth(w);
            setMinWidth(w * 0.75);
        }
        header.setPrefWidth(Region.USE_COMPUTED_SIZE);
    }

    /** 供外部直接拿到底层视图（渲染逻辑不变，见类注释）。 */
    public CallStackView view() {
        return view;
    }
}

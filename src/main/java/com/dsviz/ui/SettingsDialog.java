/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Optional;

/**
 * 设置页（TASK-0016 §三-3 / UI-DESIGN §7）：<b>常规 / 工作区布局 / 关于与帮助</b> 三类。
 *
 * <p>没有"演示设置"（Owner 裁决：不预留任何演示模式相关内容）；
 * AI 分类已随 TASK-0018 彻底移除。
 */
public final class SettingsDialog {

    private SettingsDialog() {
    }

    /**
     * 弹出设置页。
     *
     * @param current 当前设置（读不到就是默认值）
     * @param onResetLayout 恢复默认布局
     * @return 用户点「确定」时返回新设置
     */
    public static Optional<SettingsStore.Settings> show(Window owner,
                                                        SettingsStore.Settings current,
                                                        Runnable onResetLayout) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("设置 — 构序 StructView");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        // ---------- 常规 ----------
        CheckBox restoreSample = new CheckBox("启动时恢复上次打开的示例");
        restoreSample.setSelected(current.restoreSample());
        Slider font = new Slider(10, 20, current.fontSize());
        font.setShowTickMarks(true);
        font.setShowTickLabels(true);
        font.setMajorTickUnit(2);
        font.setBlockIncrement(1);
        Label fontVal = new Label(String.format("%.0f px", current.fontSize()));
        font.valueProperty().addListener((o, a, b) -> fontVal.setText(String.format("%.0f px", b)));
        ComboBox<String> lang = new ComboBox<>();
        lang.getItems().addAll("中文");
        lang.setValue("中文");
        lang.setDisable(true);
        // TASK-0020：只切"数据结构类型名称"（其余界面文案仍中文）
        ComboBox<String> termLang = new ComboBox<>();
        termLang.getItems().addAll("中文", "English");
        termLang.setValue("en".equalsIgnoreCase(current.termLang()) ? "English" : "中文");

        GridPane general = grid();
        add(general, 0, "启动", restoreSample);
        add(general, 1, "编辑器字号", new HBox(8, font, fontVal));
        add(general, 2, "语言", lang);
        add(general, 3, "数据结构名称", termLang);
        tabs.getTabs().add(new Tab("常规", pad(general)));

        // ---------- 工作区布局 ----------
        Label layoutNote = new Label("""
                左栏宽 / 折叠、调用栈竖条宽 / 折叠、底部三态、右侧面板模式与宽度
                都会自动记到 %APPDATA%\\StructView\\layout.json，下次启动恢复。
                """);
        layoutNote.setWrapText(true);
        layoutNote.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");
        Button reset = new Button("恢复默认布局");
        reset.setOnAction(e -> {
            if (onResetLayout != null) {
                onResetLayout.run();
            }
        });
        GridPane layout = grid();
        add(layout, 0, "持久化", layoutNote);
        add(layout, 1, "重置", reset);
        tabs.getTabs().add(new Tab("工作区布局", pad(layout)));

        // ---------- 关于与帮助 ----------
        Label about = new Label("""
                构序 StructView
                数据结构虚拟实验演示平台 · 版本 0.1.0 · 作者 Zefyro-N

                第三方许可：
                  JavaFX（GPL v2 + Classpath Exception）
                  RichTextFX（BSD-2-Clause）
                  Jackson（Apache-2.0）
                """);
        about.setStyle("-fx-font-size: 12px;");
        ListView<String> keys = new ListView<>();
        keys.getItems().addAll(
                "F5            运行",
                "空格          播放 / 暂停",
                "← / →         上一帧 / 下一帧",
                "Ctrl+B        折叠 / 展开代码栏",
                "Ctrl+J        展开 / 紧凑 / 折叠底栏");
        keys.setPrefHeight(140);
        VBox aboutBox = new VBox(8, about, new Label("快捷键："), keys);
        tabs.getTabs().add(new Tab("关于与帮助", pad(aboutBox)));

        Button ok = new Button("确定");
        Button cancel = new Button("取消");
        ok.setDefaultButton(true);
        final SettingsStore.Settings[] result = {null};
        ok.setOnAction(e -> {
            result[0] = new SettingsStore.Settings(restoreSample.isSelected(),
                    Math.round(font.getValue()),
                    "English".equals(termLang.getValue()) ? "en" : "zh");
            stage.close();
        });
        cancel.setOnAction(e -> stage.close());
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        HBox buttons = new HBox(8, grow, cancel, ok);
        buttons.setPadding(new Insets(8, 0, 0, 0));

        BorderPane root = new BorderPane();
        root.setCenter(tabs);
        root.setBottom(buttons);
        root.setPadding(new Insets(10));

        Scene scene = new Scene(root, 720, 560);
        var css = SettingsDialog.class.getResource("/dsviz.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        stage.setScene(scene);
        stage.showAndWait();
        return Optional.ofNullable(result[0]);
    }

    private static GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(12);
        g.setPadding(new Insets(14));
        return g;
    }

    private static void add(GridPane g, int row, String label, javafx.scene.Node node) {
        Label l = new Label(label);
        l.setStyle("-fx-font-size: 12px; -fx-text-fill: #33475F;");
        l.setMinWidth(90);
        g.add(l, 0, row);
        g.add(node, 1, row);
    }

    private static BorderPane pad(javafx.scene.Node node) {
        BorderPane p = new BorderPane(node);
        p.setPadding(new Insets(6));
        return p;
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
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
 * 设置页（TASK-0016 §三-3 / UI-DESIGN §7）：五个分类，<b>没有"演示设置"</b>
 * （Owner 裁决：不预留任何演示模式相关内容）。
 *
 * <p>纯 UI：不碰 {@code core/**}。AI 的服务地址/模型/密钥仍走既有的 {@link AiSettingsDialog}
 * （密钥只存内存），这里只放"模块开关"等非敏感项。
 */
public final class SettingsDialog {

    private SettingsDialog() {
    }

    /**
     * 弹出设置页。
     *
     * @param current 当前设置（读不到就是默认值）
     * @param aiHost  打开 AI 配置对话框的回调（复用既有 AiSettingsDialog）
     * @param onResetLayout 恢复默认布局
     * @return 用户点「确定」时返回新设置
     */
    public static Optional<SettingsStore.Settings> show(Window owner,
                                                        SettingsStore.Settings current,
                                                        Runnable aiHost,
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

        GridPane general = grid();
        add(general, 0, "启动", restoreSample);
        add(general, 1, "编辑器字号", new HBox(8, font, fontVal));
        add(general, 2, "语言", lang);
        tabs.getTabs().add(new Tab("常规", pad(general)));

        // ---------- AI 助手 ----------
        CheckBox aiCheck = new CheckBox("代码与结构检查（本地三档 + 手动「检查」）");
        aiCheck.setSelected(current.aiCheck());
        CheckBox aiExplain = new CheckBox("执行状态解释（仅手动触发）");
        aiExplain.setSelected(current.aiExplain());
        Button aiConfig = new Button("服务地址 / 模型 / 密钥…");
        aiConfig.setOnAction(e -> {
            if (aiHost != null) {
                aiHost.run();
            }
        });
        Label keyNote = new Label("密钥只存在本次运行的进程内存里，关闭程序即失效；"
                + "settings.json 里没有 apiKey 字段。");
        keyNote.setWrapText(true);
        keyNote.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");

        GridPane ai = grid();
        add(ai, 0, "模块开关", new VBox(4, aiCheck, aiExplain));
        add(ai, 1, "连接配置", aiConfig);
        add(ai, 2, "隐私", keyNote);
        tabs.getTabs().add(new Tab("AI 助手", pad(ai)));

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
                    Math.round(font.getValue()), aiCheck.isSelected(), aiExplain.isSelected());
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

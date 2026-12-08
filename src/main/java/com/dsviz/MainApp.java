/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/**
 * 应用主窗口。
 *
 * <p>阶段 B 只搭最小骨架（窗口 + 标题），用于验证 JavaFX 运行时与 fat jar 链路；
 * 编辑器 / 事件调试面板 / 播放器在阶段 D 接入（见 {@code ui} 包）。
 */
public class MainApp extends Application {

    public static final String APP_TITLE = "DSViz — 数据结构虚拟实验演示平台";

    @Override
    public void start(Stage stage) {
        Label hint = new Label("DSViz 骨架已启动（阶段 B）\n编辑器与事件面板在阶段 D 接入");
        hint.setStyle("-fx-font-size: 14px; -fx-text-alignment: center;");
        StackPane root = new StackPane(hint);
        Scene scene = new Scene(root, 1280, 800);
        stage.setTitle(APP_TITLE);
        stage.setScene(scene);
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}

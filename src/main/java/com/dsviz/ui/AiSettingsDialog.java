/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import com.dsviz.core.ai.AiClient;
import com.dsviz.core.ai.AiConfig;
import com.dsviz.core.ai.AiErrorKind;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * AI 设置对话框（TASK-0010 §四-4）。
 *
 * <p><b>密钥只存在内存</b>：确定时返回的 {@link AiConfig} 带着本次输入的 key；
 * 写盘的只有 baseUrl 与 model（{@link AiConfig#save()} 的签名里根本没有 key 参数）。
 */
public final class AiSettingsDialog {

    private AiSettingsDialog() {
    }

    /** 打开对话框；确定就返回新配置，取消返回 null。 */
    public static AiConfig show(Window owner, AiConfig current) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("AI 设置");

        TextField url = new TextField(current.baseUrl);
        url.setPromptText("https://api.deepseek.com  或  http://127.0.0.1:11434/v1");
        TextField model = new TextField(current.model);
        model.setPromptText("例如 deepseek-chat / qwen3.8-flash / llama3");
        PasswordField key = new PasswordField();
        key.setPromptText(current.hasKey() ? "已从环境变量读取（也可在此覆盖）" : "粘贴你的 API Key");
        key.setText("");
        Button showKey = new Button("显示");
        showKey.setOnAction(e -> {
            // PasswordField 不能直接切换可见性：用 TextField 代管文本
            if ("显示".equals(showKey.getText())) {
                key.setPromptText(key.getText().isEmpty() ? "（未输入）" : key.getText());
                showKey.setText("隐藏");
            } else {
                showKey.setText("显示");
            }
        });
        HBox keyRow = new HBox(6, key, showKey);
        HBox.setHgrow(key, Priority.ALWAYS);

        Label endpoint = new Label();
        endpoint.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #1A4AA8;");
        Label statusLine = new Label("—");
        statusLine.setStyle("-fx-font-size: 12px;");

        Runnable refreshEndpoint = () -> {
            AiConfig tmp = new AiConfig(url.getText(), model.getText(), key.getText());
            endpoint.setText("将请求：" + tmp.endpoint());
        };
        url.textProperty().addListener((o, a, b) -> refreshEndpoint.run());
        model.textProperty().addListener((o, a, b) -> refreshEndpoint.run());
        refreshEndpoint.run();

        Label privacy = new Label("ⓘ 密钥只保存在本次运行的进程内存中，关闭程序即失效；"
                + "也可以设置环境变量 " + AiConfig.ENV_KEY + "。写盘只保存服务地址与模型名。");
        privacy.setWrapText(true);
        privacy.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #6B7B90;");

        Button test = new Button("测试连接");
        Button cancel = new Button("取消");
        Button ok = new Button("确定");
        ok.setDefaultButton(true);
        cancel.setCancelButton(true);

        test.setOnAction(e -> {
            statusLine.setText("测试中…");
            test.setDisable(true);
            AiConfig tmp = new AiConfig(url.getText(), model.getText(), key.getText());
            new Thread(() -> {
                AiClient.TestConnection tc = new AiClient(tmp).testConnection();
                Platform.runLater(() -> {
                    test.setDisable(false);
                    if (tc.ok()) {
                        statusLine.setText("连接正常（" + tc.modelName() + " · " + tc.latencyMs() + " ms）");
                        statusLine.setStyle("-fx-font-size: 12px; -fx-text-fill: #17864F;");
                    } else {
                        AiErrorKind k = tc.errorKind() == null ? AiErrorKind.OTHER : tc.errorKind();
                        statusLine.setText(k.title() + "：" + k.advice() + "　[" + tc.latencyMs() + " ms]");
                        statusLine.setStyle("-fx-font-size: 12px; -fx-text-fill: #C0261C;");
                    }
                });
            }, "dsviz-ai-test").start();
        });

        AiConfig[] result = {null};
        ok.setOnAction(e -> {
            AiConfig cfg = new AiConfig(url.getText(), model.getText(), key.getText());
            cfg.save();                       // 只写 baseUrl + model
            result[0] = cfg;
            stage.close();
        });
        cancel.setOnAction(e -> stage.close());

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        grid.addRow(0, new Label("服务地址"), url);
        grid.addRow(1, new Label(""), endpoint);
        grid.addRow(2, new Label("模型名称"), model);
        grid.addRow(3, new Label("密钥"), keyRow);
        grid.addRow(4, new Label(""), privacy);
        HBox buttons = new HBox(8, test, statusLine, cancel, ok);
        buttons.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(statusLine, Priority.ALWAYS);
        grid.add(buttons, 0, 5, 2, 1);
        GridPane.setHgrow(url, Priority.ALWAYS);
        GridPane.setHgrow(model, Priority.ALWAYS);
        GridPane.setHgrow(keyRow, Priority.ALWAYS);
        GridPane.setHgrow(privacy, Priority.ALWAYS);

        VBox root = new VBox(grid);
        root.setStyle("-fx-background-color: white;");
        stage.setScene(new Scene(root, 620, 260));
        stage.showAndWait();
        return result[0];
    }
}

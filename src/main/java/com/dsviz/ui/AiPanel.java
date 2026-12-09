/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import com.dsviz.core.ai.AiClient;
import com.dsviz.core.ai.AiConfig;
import com.dsviz.core.ai.AiErrorKind;
import com.dsviz.core.ai.AiRequest;
import com.dsviz.core.ai.AiResult;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * 底部「AI 助手」Tab（TASK-0010 §四-5）：<b>只收集输入、显示结果、转发事件</b>。
 *
 * <p>本类<b>不拼提示词、不解析模型返回、不判断"能不能跑"</b>——那些都在 {@code core.ai}
 * 和 {@code InputVerdict} 里。Owner 之后重做 UI 时，只要保持 {@link #setError} 与
 * {@link #setConfig} 两个入口，{@code core.ai} 一行都不用改。
 */
public final class AiPanel extends BorderPane {

    /** 五态（§四-5 状态要求）。 */
    public enum State {
        UNCONFIGURED, IDLE, BUSY, DONE, FAILED
    }

    private final TextArea result = new TextArea();
    private final TextField question = new TextField();
    private final Button explainBtn = new Button("解释这条错误");
    private final Button cancelBtn = new Button("取消");
    private final Button settingsBtn = new Button("设置");
    private final Label status = new Label();

    private AiConfig config = new AiConfig("", "", "");
    private AiClient client;
    private String code = "";
    private String errorText = "";
    private int line;
    private int col;
    private State state = State.UNCONFIGURED;
    private Runnable onOpenSettings;

    public AiPanel() {
        result.setEditable(false);
        result.setWrapText(true);
        result.setStyle("-fx-font-family: Consolas; -fx-font-size: 12.5px;");
        result.setPromptText("这里显示 AI 对报错的解释（四段：原因 / 位置 / 改法 / 依据）");

        question.setPromptText("可选：补充你的问题（例如「这里能不能改成 while 循环？」）");
        HBox.setHgrow(question, Priority.ALWAYS);

        explainBtn.setOnAction(e -> explain());
        cancelBtn.setOnAction(e -> cancel());
        settingsBtn.setOnAction(e -> {
            if (onOpenSettings != null) {
                onOpenSettings.run();
            }
        });
        status.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");

        HBox bottom = new HBox(8, question, explainBtn, cancelBtn, settingsBtn);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.setPadding(new Insets(6, 0, 0, 0));

        setCenter(result);
        setBottom(new VBox(4, status, bottom));
        setPadding(new Insets(6, 8, 6, 8));
        refreshState();
    }

    /** 主界面注入"打开设置"的动作（面板自己不弹窗，方便 Owner 重做 UI）。 */
    public void setOnOpenSettings(Runnable r) {
        this.onOpenSettings = r;
    }

    /** 每次运行前把当前代码喂进来（解释时要把全文发给模型）。 */
    public void setCode(String code) {
        this.code = code == null ? "" : code;
    }

    /** 预填一条报错（编辑器错误行 / 运行失败时调用）。 */
    public void setError(String errorText, int line, int col) {
        this.errorText = errorText == null ? "" : errorText;
        this.line = line;
        this.col = col;
        refreshState();
    }

    public void setConfig(AiConfig cfg) {
        this.config = cfg;
        this.client = null;
        refreshState();
    }

    public AiConfig config() {
        return config;
    }

    public State state() {
        return state;
    }

    /** 界面上"未配置模型"时置灰。 */
    private void refreshState() {
        boolean configured = config.configured();
        state = configured ? (result.getText().isBlank() ? State.IDLE : State.DONE) : State.UNCONFIGURED;
        explainBtn.setDisable(!configured || state == State.BUSY);
        cancelBtn.setDisable(state != State.BUSY);
        explainBtn.setText(configured ? "解释这条错误" : "未配置模型");
        if (state == State.UNCONFIGURED) {
            status.setText("未配置模型：点「设置」填服务地址 / 模型名 / 密钥（密钥只存在内存里）");
        } else if (errorText.isBlank()) {
            status.setText("就绪。运行一次代码，出错后再点「解释这条错误」；也可以在上面补充问题。");
        } else {
            status.setText("就绪。将解释：" + firstLine(errorText));
        }
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        String one = nl < 0 ? s : s.substring(0, nl);
        return one.length() > 90 ? one.substring(0, 90) + "…" : one;
    }

    private void cancel() {
        if (client != null) {
            client.cancel();
        }
        state = State.IDLE;
        applyBusy(false);
        status.setText("已取消。");
    }

    private void explain() {
        if (!config.configured()) {
            status.setText("未配置模型：点「设置」先填服务地址 / 模型名 / 密钥。");
            return;
        }
        if (errorText.isBlank() && question.getText().isBlank()) {
            status.setText("还没有可解释的报错：先运行代码，或在下面输入你的问题。");
            return;
        }
        client = new AiClient(config);
        state = State.BUSY;
        applyBusy(true);
        status.setText("请求中…（点「取消」可中止）");
        AiRequest req = new AiRequest(code, errorText, line, col, question.getText());
        client.explain(req).thenAccept(res -> Platform.runLater(() -> showResult(res)));
    }

    private void showResult(AiResult res) {
        applyBusy(false);
        if (res.ok()) {
            state = State.DONE;
            result.setText(res.text());
            status.setText("完成" + (res.modelName().isBlank() ? "" : "（" + res.modelName() + "）")
                    + "　" + res.latencyMs() + " ms");
        } else {
            state = res.cancelled() ? State.IDLE : State.FAILED;
            String head = res.errorKind() == null ? "" : res.errorKind().title();
            String advice = res.errorKind() == null ? "" : res.errorKind().advice();
            result.setText("【" + head + "】\n" + advice + "\n\n（这只影响 AI 解释；编辑器、运行、四视图、播放都照常可用。）");
            status.setText(res.message());
        }
        explainBtn.setDisable(false);
        cancelBtn.setDisable(true);
    }

    private void applyBusy(boolean busy) {
        explainBtn.setDisable(busy || !config.configured());
        cancelBtn.setDisable(!busy);
    }

    /** 诊断开关用：直接发起一次解释（正常路径是用户点按钮）。 */
    public void askForTest(String question) {
        if (question != null && !question.isBlank()) {
            this.question.setText(question);
        }
        explain();
    }

    /** 供外部（MainApp）在切到本 Tab 时刷新按钮文案。 */
    public void refresh() {
        refreshState();
    }
}

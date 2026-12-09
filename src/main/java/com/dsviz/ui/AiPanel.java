/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import com.dsviz.core.ai.AiAdaptPipeline;
import com.dsviz.core.ai.AiClient;
import com.dsviz.core.ai.AiConfig;
import com.dsviz.core.ai.AiErrorKind;
import com.dsviz.core.ai.AiRequest;
import com.dsviz.core.ai.AiResult;
import com.dsviz.core.ai.AdaptOutcome;
import com.dsviz.core.ai.AdaptRequest;
import com.dsviz.core.driver.InputVerdict;
import com.dsviz.core.verify.VerifyGate;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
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
    private final Button adaptBtn = new Button("改写为可演示代码");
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
    /** 三档判定来源（主界面注入；面板不自己判"能不能跑"，只转交）。 */
    private java.util.function.Supplier<InputVerdict.Verdict> verdictSupplier;
    /** 是否注入教材预置头（Gate 的 G2/G3 必须与编辑器的开关一致）。 */
    private java.util.function.BooleanSupplier injectPreamble = () -> true;
    /** 应用改写后的代码（主界面注入：写编辑器 + 重跑三档判定）。 */
    private java.util.function.Consumer<String> onApply;

    public AiPanel() {
        result.setEditable(false);
        result.setWrapText(true);
        result.setStyle("-fx-font-family: Consolas; -fx-font-size: 12.5px;");
        result.setPromptText("这里显示 AI 对报错的解释（四段：原因 / 位置 / 改法 / 依据）");

        question.setPromptText("可选：补充你的问题（例如「这里能不能改成 while 循环？」）");
        HBox.setHgrow(question, Priority.ALWAYS);

        explainBtn.setOnAction(e -> explain());
        adaptBtn.setOnAction(e -> adapt());
        cancelBtn.setOnAction(e -> cancel());
        settingsBtn.setOnAction(e -> {
            if (onOpenSettings != null) {
                onOpenSettings.run();
            }
        });
        status.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");

        HBox bottom = new HBox(8, question, explainBtn, adaptBtn, cancelBtn, settingsBtn);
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
        adaptBtn.setDisable(!configured || state == State.BUSY);
        cancelBtn.setDisable(state != State.BUSY);
        explainBtn.setText(configured ? "解释这条错误" : "未配置模型");
        adaptBtn.setText(configured ? "改写为可演示代码" : "改写（未配置）");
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
        adaptBtn.setDisable(busy || !config.configured());
        cancelBtn.setDisable(!busy);
    }

    // ===================== 代码适配（TASK-0011） =====================

    /** 主界面注入：给三档判定、取注入开关、接收应用结果。 */
    public void setAdaptHooks(java.util.function.Supplier<InputVerdict.Verdict> verdict,
                              java.util.function.BooleanSupplier injectPreamble,
                              java.util.function.Consumer<String> onApply) {
        this.verdictSupplier = verdict;
        if (injectPreamble != null) {
            this.injectPreamble = injectPreamble;
        }
        this.onApply = onApply;
    }

    /**
     * 「改写为可演示代码」。
     *
     * <p><b>①档保护</b>：代码已可直接演示时，默认<b>不发请求</b>，只提示"无需改写"；
     * 用户必须再点一次"强制优化"才放行，并在文案里写明"算法可能被改动"。
     */
    private void adapt() {
        if (!config.configured()) {
            status.setText("未配置模型：点「设置」先填服务地址 / 模型名 / 密钥。");
            return;
        }
        if (code.isBlank()) {
            status.setText("编辑器里没有代码：先粘贴一段 C 代码。");
            return;
        }
        InputVerdict.Verdict v = verdictSupplier == null
                ? InputVerdict.judge(code, injectPreamble.getAsBoolean())
                : verdictSupplier.get();
        boolean ready = v.tier() == InputVerdict.Tier.READY;
        boolean force = false;
        if (ready) {
            Alert a = new Alert(Alert.AlertType.CONFIRMATION);
            a.setTitle("无需改写");
            a.setHeaderText("这段代码已可直接演示，无需改写");
            javafx.scene.control.Label body = new javafx.scene.control.Label(
                    "AI 改写有一定概率改动算法（循环边界、比较条件），而这段代码本来就能演示。"
                            + "\n\n仍要改写吗？改写后请务必用右侧四视图对比运行过程。");
            body.setWrapText(true);
            body.setPrefWidth(430);
            a.getDialogPane().setContent(body);
            a.getDialogPane().setPrefWidth(470);
            ButtonType forceBtn = new ButtonType("强制优化（算法可能被改动）",
                    javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            ButtonType cancelType = new ButtonType("取消", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            a.getButtonTypes().setAll(cancelType, forceBtn);
            var picked = a.showAndWait();
            if (picked.isEmpty() || picked.get() != forceBtn) {
                state = State.IDLE;
                status.setText("已取消：这段代码已可直接演示（未发送任何请求）。");
                return;
            }
            force = true;
        }

        java.util.List<String> issues = new java.util.ArrayList<>();
        for (InputVerdict.Issue i : v.issues()) {
            issues.add("第 " + i.line() + " 行：" + i.reason()
                    + (i.advice() == null || i.advice().isBlank() ? "" : "（建议：" + i.advice() + "）"));
        }
        final AdaptRequest req = new AdaptRequest(code, issues, java.util.List.of(), force, ready);
        final boolean inject = injectPreamble.getAsBoolean();

        client = new AiClient(config);
        state = State.BUSY;
        applyBusy(true);
        status.setText("改写中…（生成 + 自审共两次调用，点「取消」可中止）");

        var task = new javafx.concurrent.Task<Object[]>() {
            @Override
            protected Object[] call() {
                AdaptOutcome outcome = AiAdaptPipeline.run(client, req);
                VerifyGate.Report report = VerifyGate.check(outcome, code, inject);
                return new Object[]{outcome, report};
            }
        };
        task.setOnSucceeded(e -> {
            applyBusy(false);
            state = State.DONE;
            AdaptOutcome outcome = (AdaptOutcome) task.getValue()[0];
            VerifyGate.Report report = (VerifyGate.Report) task.getValue()[1];
            result.setText(describeAdapt(outcome, report));
            status.setText(report.allPassed()
                    ? "校验全部通过（" + outcome.calls() + " 次调用）：确认 diff 后可应用"
                    : "校验未通过：" + report.verdictLine());
            var picked = AdaptDialog.show(getScene() == null ? null : getScene().getWindow(),
                    code, outcome, report);
            if (picked.isPresent() && onApply != null) {
                onApply.accept(picked.get());
                status.setText("已应用改写（原文已变为新代码，三档判定已重跑）。");
            } else if (picked.isEmpty()) {
                status.setText(status.getText() + "　—　已放弃，原文未改动。");
            }
        });
        task.setOnFailed(e -> {
            applyBusy(false);
            state = State.FAILED;
            status.setText("改写失败：" + task.getException());
        });
        Thread th = new Thread(task, "dsviz-ai-adapt");
        th.setDaemon(true);
        th.start();
    }

    /** 把适配结果压成面板文字（对话框里还有完整表格，这里只留摘要）。 */
    private static String describeAdapt(AdaptOutcome o, VerifyGate.Report report) {
        StringBuilder sb = new StringBuilder();
        sb.append(report.allPassed() ? "【校验通过】" : "【校验未通过】").append('\n');
        sb.append(report.verdictLine()).append('\n').append('\n');
        for (VerifyGate.Gate g : report.gates()) {
            sb.append(g.level()).append(' ').append(g.level().title()).append("　")
                    .append(g.status().label()).append("　").append(g.detail()).append('\n');
        }
        if (!o.reviewProblems().isEmpty()) {
            sb.append('\n').append("【自审提出的问题】").append('\n');
            for (String p : o.reviewProblems()) {
                sb.append("- ").append(p).append('\n');
            }
        }
        return sb.toString().trim();
    }

    /** 诊断开关用：直接发起一次适配（跳过 ①档确认弹窗由主界面控制）。 */
    public void adaptForTest() {
        adapt();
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

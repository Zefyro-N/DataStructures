/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 右侧面板的「日志」Tab（TASK-0016 §三-1）：
 * <ol>
 *   <li><b>完整 printf 输出历史</b>（底部只显示最近若干行，这里给全量）</li>
 *   <li><b>诊断记录</b>：三档判定结果、AI 校验结论（时间 + 摘要，<b>不含密钥</b>）</li>
 * </ol>
 */
public final class LogView extends BorderPane {

    private final TextArea output = new TextArea();
    private final TextArea diag = new TextArea();

    public LogView() {
        output.setEditable(false);
        output.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px;");
        output.setPromptText("完整的 printf 输出历史会出现在这里");
        diag.setEditable(false);
        diag.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 11.5px;");
        diag.setPromptText("三档判定 / AI 校验结论（时间 + 摘要，不含密钥）");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab out = new Tab("输出历史", output);
        Tab d = new Tab("诊断记录", diag);
        tabs.getTabs().addAll(out, d);
        setCenter(tabs);
    }

    /** 完整输出（由 MainApp 在每帧后调用）。 */
    public void setOutput(String text) {
        String t = text == null ? "" : text;
        if (!t.equals(output.getText())) {
            output.setText(t);
            output.positionCaret(t.length());
        }
    }

    /** 追加一条诊断记录（时间 + 摘要）。 */
    public void addDiagnostic(String summary) {
        diag.appendText(LocalTime.now().withNano(0) + "  " + summary + "\n");
    }

    public List<String> diagnostics() {
        List<String> out = new ArrayList<>();
        for (String line : diag.getText().split("\n")) {
            if (!line.isBlank()) {
                out.add(line);
            }
        }
        return out;
    }
}

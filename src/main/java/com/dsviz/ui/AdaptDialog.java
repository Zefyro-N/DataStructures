/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.ui;

import com.dsviz.core.ai.AiChange;
import com.dsviz.core.ai.AdaptOutcome;
import com.dsviz.core.verify.LineDiff;
import com.dsviz.core.verify.VerifyGate;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 适配结果对话框（TASK-0011 §三-5）：<b>只显示，不判断</b>。
 *
 * <p>三条不可妥协的界面约束：
 * <ol>
 *   <li>diff <b>必须双份</b>：能看原文、能看改写、能并排——不允许只显示改写结果</li>
 *   <li>「应用」按钮<b>只有</b> {@link VerifyGate.Report#allPassed()} 为真时才可点；
 *       未通过时按钮存在但禁用，并写明停在哪个关卡（不隐藏，隐藏等于骗人）</li>
 *   <li>关闭对话框 = 放弃，原文逐字不动</li>
 * </ol>
 */
public final class AdaptDialog {

    private AdaptDialog() {
    }

    /**
     * 弹出结果窗口。
     *
     * @return 用户点了「应用」时返回新代码；否则 {@code Optional.empty()}
     */
    public static Optional<String> show(Window owner, String original, AdaptOutcome outcome,
                                       VerifyGate.Report report) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("AI 代码适配 — 结果与校验（" + (report.allPassed() ? "可应用" : "未通过") + "）");

        boolean allPassed = report.allPassed();
        String newCode = outcome.code() == null ? "" : outcome.code();
        LineDiff.Result diff = LineDiff.compute(original, newCode);

        // ---------- 顶部：结论 + 关卡表 ----------
        Label headline = new Label(report.verdictLine());
        headline.setWrapText(true);
        headline.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: "
                + (allPassed ? "#17864F" : "#C0261C") + ";");
        Label meta = new Label("模型调用 " + outcome.calls() + " 次　·　自审"
                + (outcome.reviewPassed() ? "通过" : "未通过")
                + (outcome.reviewProblems().isEmpty() ? "" : "（" + outcome.reviewProblems().size() + " 个问题）")
                + (outcome.finishReason().isBlank() ? "" : "　·　finish_reason=" + outcome.finishReason()));
        meta.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");

        TableView<VerifyGate.Gate> gateTable = buildGateTable(report);
        gateTable.setPrefHeight(248);
        gateTable.setMinHeight(200);

        // ---------- 中部：改动清单 ----------
        ListView<AiChange> changeList = buildChangeList(outcome.changes());
        changeList.setPrefHeight(96);
        changeList.setMinHeight(72);
        changeList.setMaxHeight(112);
        VBox changeBox = new VBox(2, sectionTitle("改动清单（模型自述，可被下面的 diff 推翻）"), changeList);

        // ---------- 主体：diff 双份 ----------
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab unified = new Tab("统一 diff（− 红底 = 删除，+ 绿底 = 新增）", unifiedView(diff));
        Tab side = new Tab("并排对照（左=原文，右=改写）", sideBySide(original, newCode, diff));
        tabs.getTabs().addAll(unified, side);
        // 诊断用：DSVIZ_ADAPT_TAB=side 时直接打开"并排对照"页（截图取证用；正常用户自己点）
        if ("side".equalsIgnoreCase(System.getenv("DSVIZ_ADAPT_TAB"))) {
            tabs.getSelectionModel().select(side);
        }

        // ---------- 底部 ----------
        Label hint = new Label(allPassed
                ? "点「应用到编辑器」后会自动重跑三档判定；不满意可以点「放弃」，原文不动。"
                : "未通过校验，不能应用。原文保持不变；可以「放弃」或换个模型重试。");
        hint.setWrapText(true);
        hint.setStyle("-fx-font-size: 11.5px; -fx-text-fill: " + (allPassed ? "#17864F" : "#C0261C") + ";");

        Button apply = new Button("应用到编辑器");
        apply.setDefaultButton(allPassed);
        apply.setDisable(!allPassed);
        apply.setTooltip(new Tooltip(allPassed
                ? "把改写后的代码写入编辑器（会再判一次三档）"
                : "校验未通过，不允许应用"));
        Button discard = new Button("放弃");
        discard.setCancelButton(true);

        final String[] result = {null};
        apply.setOnAction(e -> {
            result[0] = newCode;
            stage.close();
        });
        discard.setOnAction(e -> stage.close());

        HBox buttons = new HBox(8, hint, spacer(), discard, apply);
        buttons.setAlignment(Pos.CENTER_LEFT);
        buttons.setPadding(new Insets(8, 0, 0, 0));

        SplitPane center = new SplitPane();
        center.setOrientation(Orientation.VERTICAL);
        center.getItems().addAll(gateAndChanges(gateTable, changeBox), tabs);
        center.setDividerPositions(0.40);

        BorderPane root = new BorderPane();
        root.setTop(new VBox(4, headline, meta));
        root.setCenter(center);
        root.setBottom(buttons);
        root.setPadding(new Insets(10));

        Scene scene = new Scene(root, 1120, 880);
        var css = AdaptDialog.class.getResource("/dsviz.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        stage.setScene(scene);
        stage.showAndWait();
        return Optional.ofNullable(result[0]);
    }

    private static VBox gateAndChanges(TableView<VerifyGate.Gate> table, VBox changes) {
        VBox box = new VBox(6, sectionTitle("校验关卡（任何一关未通过都不能应用）"), table, changes);
        box.setPadding(new Insets(0, 0, 6, 0));
        return box;
    }

    private static Label sectionTitle(String s) {
        Label l = new Label(s);
        l.setStyle("-fx-font-size: 11.5px; -fx-font-weight: bold; -fx-text-fill: #33475F;");
        return l;
    }

    private static HBox spacer() {
        HBox s = new HBox();
        HBox.setHgrow(s, Priority.ALWAYS);
        return s;
    }

    // ============================ 关卡表 ============================

    private static TableView<VerifyGate.Gate> buildGateTable(VerifyGate.Report report) {
        TableView<VerifyGate.Gate> t = new TableView<>(FXCollections.observableArrayList(report.gates()));
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<VerifyGate.Gate, String> level = new TableColumn<>("关卡");
        level.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().level() + " " + c.getValue().level().title()));
        level.setPrefWidth(150);
        level.setMaxWidth(190);

        TableColumn<VerifyGate.Gate, String> status = new TableColumn<>("结果");
        status.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().status().label()));
        status.setPrefWidth(96);
        status.setMaxWidth(120);
        status.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                if (empty || item == null) {
                    setStyle("");
                } else if (item.startsWith("✓")) {
                    setStyle("-fx-text-fill: #17864F; -fx-font-weight: bold;");
                } else if (item.startsWith("✗")) {
                    setStyle("-fx-text-fill: #C0261C; -fx-font-weight: bold;");
                } else {
                    setStyle("-fx-text-fill: #7A8798;");
                }
            }
        });

        TableColumn<VerifyGate.Gate, String> detail = new TableColumn<>("说明");
        detail.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().detail()));

        t.getColumns().addAll(level, status, detail);
        return t;
    }

    // ============================ 改动清单 ============================

    private static ListView<AiChange> buildChangeList(List<AiChange> changes) {
        ListView<AiChange> list = new ListView<>(FXCollections.observableArrayList(changes));
        list.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(AiChange c, boolean empty) {
                super.updateItem(c, empty);
                if (empty || c == null) {
                    setText(null);
                    setStyle("");
                } else {
                    String why = c.why().isBlank() ? "" : "\n    " + c.why();
                    setText(c.summary() + why);
                    setStyle("-fx-font-family: Consolas; -fx-font-size: 11.5px;");
                }
            }
        });
        if (changes.isEmpty()) {
            Label none = new Label("模型没有列出改动（下面的 diff 仍然会显示它到底改了什么）");
            none.setStyle("-fx-text-fill: #7A8798; -fx-font-size: 11.5px;");
            list.setPlaceholder(none);
        }
        return list;
    }

    // ============================ 统一 diff ============================

    private static ListView<LineDiff.Line> unifiedView(LineDiff.Result diff) {
        ListView<LineDiff.Line> list = new ListView<>(FXCollections.observableArrayList(diff.unified()));
        list.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(LineDiff.Line line, boolean empty) {
                super.updateItem(line, empty);
                if (empty || line == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                String no = switch (line.kind()) {
                    case SAME -> String.format("%4d %4d ", line.oldLine(), line.newLine());
                    case DELETE -> String.format("%4d      ", line.oldLine());
                    case INSERT -> String.format("     %4d ", line.newLine());
                };
                String mark = switch (line.kind()) {
                    case SAME -> "  ";
                    case DELETE -> "− ";
                    case INSERT -> "+ ";
                };
                setText(no + mark + line.text());
                setStyle("-fx-font-family: Consolas; -fx-font-size: 12px;" + switch (line.kind()) {
                    case SAME -> "";
                    case DELETE -> "-fx-background-color: #FDE7E5; -fx-text-fill: #8B1A12;";
                    case INSERT -> "-fx-background-color: #E4F6EA; -fx-text-fill: #14622F;";
                });
            }
        });
        return list;
    }

    // ============================ 并排 ============================

    private static SplitPane sideBySide(String original, String rewritten, LineDiff.Result diff) {
        CodeArea left = codePane(original, diff.deletedOldLines(), "diff-del");
        CodeArea right = codePane(rewritten, diff.insertedNewLines(), "diff-ins");

        VBox leftBox = new VBox(3, sectionTitle("原文（红底 = 被删掉的行）"),
                new VirtualizedScrollPane<>(left));
        VBox rightBox = new VBox(3, sectionTitle("改写后（绿底 = 新增/替换的行）"),
                new VirtualizedScrollPane<>(right));
        VBox.setVgrow(leftBox.getChildren().get(1), Priority.ALWAYS);
        VBox.setVgrow(rightBox.getChildren().get(1), Priority.ALWAYS);
        leftBox.setPadding(new Insets(0, 4, 0, 0));
        rightBox.setPadding(new Insets(0, 0, 0, 4));

        SplitPane sp = new SplitPane(leftBox, rightBox);
        sp.setDividerPositions(0.5);
        return sp;
    }

    private static CodeArea codePane(String text, List<Integer> markedLines, String styleClass) {
        CodeArea area = new CodeArea(text == null ? "" : text);
        area.setEditable(false);
        area.setStyle("-fx-font-family: Consolas; -fx-font-size: 12.5px;");
        area.moveTo(0);
        applyMarks(area, markedLines, styleClass);
        return area;
    }

    /** 给指定行（1 起）打上段落样式（RichTextFX 的 {@code -rtfx-background-color}）。 */
    private static void applyMarks(CodeArea area, List<Integer> marked, String styleClass) {
        String text = area.getText();
        if (text == null || text.isEmpty() || marked.isEmpty()) {
            return;
        }
        int count = area.getParagraphs().size();
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        for (int i = 0; i < count; i++) {
            int len = area.getParagraph(i).length();
            boolean hit = marked.contains(i + 1);
            if (len > 0) {
                builder.add(hit ? List.of(styleClass) : List.of(), len);
            }
            if (i < count - 1) {
                builder.add(hit ? List.of(styleClass) : List.of(), 1);   // 换行符也算进这一行
            }
        }
        area.setStyleSpans(0, builder.create());
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.driver.Driver;
import com.dsviz.core.driver.LaunchConfig;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.Kind;
import com.dsviz.ui.EditorPane;
import com.dsviz.ui.Player;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/**
 * 主窗口。
 *
 * <p>布局：顶部工具栏；中部左侧编辑器 + 右侧（事件调试面板 / 程序输出 / 启动器）；
 * 底部「当前步骤说明 + 播放控制条」。
 *
 * <p><b>事件调试面板是 P1 的临时设施</b> —— P2 会被 LogicView / MemView / CallStackView 取代，
 * 因此这里刻意保持最简单，见代码中的 {@code TODO(P2)}。
 */
public class MainApp extends javafx.application.Application {

    public static final String APP_TITLE = "DSViz — 数据结构虚拟实验演示平台";

    private static final List<String> SAMPLES =
            List.of("seqlist-insert", "seqlist-delete", "recursion-fact");

    private final Player player = new Player();
    private final Timeline ticker = new Timeline();

    private EditorPane editor;
    private TableView<Event> eventTable;
    private TextArea outputArea;
    private TextArea argsArea;
    private ComboBox<String> entryBox;
    private ComboBox<String> sampleBox;
    private CheckBox injectHeader;
    private CheckBox strictBounds;
    private Label noteIndex;
    private Label noteText;
    private Label status;
    private Slider seek;
    private Label counter;
    private Button playBtn;
    private Label errorBanner;

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.setTop(buildToolbar());
        root.setCenter(buildCenter());
        root.setBottom(buildBottom());

        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.getKeyFrames().add(new KeyFrame(Duration.millis(700), e -> {
            if (!player.next()) {
                stopPlay();
            }
            renderCurrent();
        }));

        Scene scene = new Scene(root, fitWidth(), fitHeight());
        scene.getStylesheets().add(getClass().getResource("/dsviz.css").toExternalForm());
        stage.setTitle(APP_TITLE);
        stage.setScene(scene);
        stage.setMinWidth(1000);
        stage.setMinHeight(660);

        loadSample(SAMPLES.get(0));
        sampleBox.setValue(SAMPLES.get(0));
        stage.setMaximized(true);
        stage.show();
        Platform.runLater(this::run);

        if (getParameters().getRaw().contains("--dump")) {
            Platform.runLater(() -> {
                try (var w = new java.io.PrintWriter(
                        new java.io.FileWriter("target/layout-dump.txt"))) {
                    w.println("scene=" + scene.getWidth() + "x" + scene.getHeight());
                    w.println("stage=" + stage.getWidth() + "x" + stage.getHeight());
                    dump(w, "top", root.getTop());
                    dump(w, "center", root.getCenter());
                    dump(w, "bottom", root.getBottom());
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
        }
    }

    private static void dump(java.io.PrintWriter w, String name, javafx.scene.Node n) {
        if (n == null) {
            w.println(name + " = null");
            return;
        }
        var b = n.getBoundsInParent();
        w.println(name + " = " + n.getClass().getSimpleName()
                + " bounds=" + Math.round(b.getMinX()) + "," + Math.round(b.getMinY())
                + " " + Math.round(b.getWidth()) + "x" + Math.round(b.getHeight())
                + " visible=" + n.isVisible() + " managed=" + n.isManaged()
                + " prefH=" + Math.round(((javafx.scene.layout.Region) n).prefHeight(-1)));
    }

    /** 窗口尺寸按屏幕可用区取，避免在高 DPI 屏上超出屏幕把底部控制条裁掉。 */
    private static double fitWidth() {
        var vb = javafx.stage.Screen.getPrimary().getVisualBounds();
        return Math.max(1000, Math.min(1560, vb.getWidth() * 0.94));
    }

    private static double fitHeight() {
        var vb = javafx.stage.Screen.getPrimary().getVisualBounds();
        return Math.max(660, Math.min(920, vb.getHeight() * 0.94));
    }

    // ============================ 工具栏 ============================

    private Region buildToolbar() {
        sampleBox = new ComboBox<>(FXCollections.observableArrayList(SAMPLES));
        sampleBox.setPrefWidth(190);
        sampleBox.valueProperty().addListener((o, a, b) -> {
            if (b != null) {
                loadSample(b);
            }
        });

        Button run = new Button("▶ 运行");
        run.setDefaultButton(true);
        run.setOnAction(e -> run());
        run.setStyle("-fx-base: #2257c7; -fx-text-fill: white; -fx-font-weight: bold;");

        Button parse = new Button("解析并列出函数");
        parse.setOnAction(e -> parseOnly());

        injectHeader = new CheckBox("注入教材预置头");
        injectHeader.setSelected(true);
        injectHeader.setOnAction(e -> syncPreambleView());

        strictBounds = new CheckBox("严格模式（越界读也中止）");
        strictBounds.setOnAction(e -> {
        });

        Label sp = new Label("   ");
        ToolBar bar = new ToolBar(sampleBox, run, parse, sep(), injectHeader, strictBounds);
        bar.getStyleClass().add("toolbar");
        return bar;
    }

    private Region sep() {
        return new javafx.scene.control.Separator(Orientation.VERTICAL);
    }

    // ============================ 中部 ============================

    private Region buildCenter() {
        editor = new EditorPane();

        TitledPane preamble = new TitledPane();
        TextArea pre = new TextArea(Driver.preamble());
        pre.setEditable(false);
        pre.getStyleClass().add("preamble-area");
        pre.setPrefRowCount(9);
        preamble.setText("教材预置头（自动注入，可关闭）");
        preamble.setContent(pre);
        preamble.setExpanded(false);
        preamble.setId("preamblePane");

        BorderPane left = new BorderPane();
        left.setCenter(editor.node());
        left.setTop(preamble);

        TabPane right = new TabPane();
        right.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        // TODO(P2): 由 LogicView / MemView / CallStackView 取代，勿在此投入设计
        Tab tEvents = new Tab("事件（P1 临时面板）", buildEventTable());
        Tab tOutput = new Tab("程序输出", buildOutput());
        Tab tLauncher = new Tab("启动器", buildLauncher());
        right.getTabs().addAll(tEvents, tOutput, tLauncher);

        SplitPane split = new SplitPane(left, right);
        split.setDividerPositions(0.48);
        return split;
    }

    private Region buildEventTable() {
        eventTable = new TableView<>();
        eventTable.getStyleClass().add("event-table");

        TableColumn<Event, String> cSeq = new TableColumn<>("帧");
        cSeq.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().seq())));
        cSeq.setPrefWidth(48);
        cSeq.setMinWidth(42);

        TableColumn<Event, String> cPos = new TableColumn<>("行:列");
        cPos.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().line() + ":" + c.getValue().col()));
        cPos.setPrefWidth(60);
        cPos.setMinWidth(52);

        TableColumn<Event, String> cKind = new TableColumn<>("类型");
        cKind.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().kind().name()));
        cKind.setPrefWidth(66);
        cKind.setMinWidth(58);

        TableColumn<Event, String> cNote = new TableColumn<>("说明（引擎生成）");
        cNote.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().note() == null ? "" : c.getValue().note()));
        cNote.setPrefWidth(360);

        TableColumn<Event, String> cOut = new TableColumn<>("输出");
        cOut.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().output() == null ? "" : c.getValue().output().replace("\n", "\\n")));
        cOut.setPrefWidth(80);
        cOut.setMinWidth(60);

        eventTable.getColumns().addAll(List.of(cSeq, cPos, cKind, cNote, cOut));
        eventTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        eventTable.setPlaceholder(new Label("按「运行」后这里会列出引擎产出的每一帧"));
        eventTable.getSelectionModel().selectedIndexProperty().addListener((o, a, b) -> {
            if (b != null && b.intValue() >= 0 && b.intValue() != player.index()) {
                player.go(b.intValue());
                renderCurrent();
            }
        });
        return eventTable;
    }

    private Region buildOutput() {
        outputArea = new TextArea();
        outputArea.setEditable(false);
        outputArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 13px;");
        outputArea.setPromptText("printf 的输出会出现在这里");
        return outputArea;
    }

    private Region buildLauncher() {
        VBox box = new VBox(8);
        box.setPadding(new Insets(10));
        Label tip = new Label("代码里**没有 main** 时，用这里指定入口函数与实参（JSON）。\n"
                + "有 main 时这段配置会被忽略 —— 直接执行 main。");
        tip.setWrapText(true);
        tip.setStyle("-fx-text-fill: #5a6b80; -fx-font-size: 12px;");

        entryBox = new ComboBox<>();
        entryBox.setEditable(true);
        entryBox.setPromptText("入口函数（如 ListInsert）");
        HBox entryRow = new HBox(8, new Label("entry"), entryBox);
        entryRow.setAlignment(Pos.CENTER_LEFT);

        argsArea = new TextArea();
        argsArea.setPrefRowCount(14);
        argsArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12.5px;");
        argsArea.setPromptText("""
                {
                  "L": { "init": "seq", "params": { "elem": ["a","b","c"], "length": 3 } },
                  "i": 2,
                  "e": "x"
                }""");

        Button apply = new Button("用这份配置运行");
        apply.setOnAction(e -> {
            loadConfigIntoLauncher();
            run();
        });
        box.getChildren().addAll(tip, entryRow, new Label("args（JSON）"), argsArea, apply);
        VBox.setVgrow(argsArea, Priority.ALWAYS);
        return box;
    }

    // ============================ 底部 ============================

    private Region buildBottom() {
        noteIndex = new Label("#0");
        noteIndex.getStyleClass().add("note-index");
        noteText = new Label("—");
        noteText.setWrapText(true);
        noteText.setStyle("-fx-font-size: 12.5px;");
        errorBanner = new Label();
        errorBanner.getStyleClass().add("note-error");
        errorBanner.setWrapText(true);
        HBox noteBar = new HBox(8, noteIndex, noteText);
        noteBar.setAlignment(Pos.CENTER_LEFT);
        noteBar.getStyleClass().add("note-bar");
        HBox.setHgrow(noteText, Priority.ALWAYS);

        Button first = new Button("⏮");
        first.setOnAction(e -> {
            player.first();
            renderCurrent();
        });
        Button prev = new Button("◀ 上一步");
        prev.setOnAction(e -> {
            player.prev();
            renderCurrent();
        });
        playBtn = new Button("▶ 播放");
        playBtn.setOnAction(e -> {
            if (ticker.getStatus() == Animation.Status.RUNNING) {
                stopPlay();
            } else {
                ticker.play();
                playBtn.setText("⏸ 暂停");
            }
        });
        Button next = new Button("下一步 ▶");
        next.setOnAction(e -> {
            player.next();
            renderCurrent();
        });
        Button last = new Button("⏭");
        last.setOnAction(e -> {
            player.last();
            renderCurrent();
        });

        seek = new Slider(0, 1, 0);
        seek.setBlockIncrement(1);
        seek.setMajorTickUnit(1);
        seek.setDisable(true);
        seek.valueProperty().addListener((o, a, b) -> {
            if (seek.isValueChanging() || seek.isPressed()) {
                player.go(b.intValue());
                renderCurrent();
            }
        });

        counter = new Label("0 / 0");
        counter.setStyle("-fx-font-family: Consolas; -fx-font-size: 12px;");

        HBox controls = new HBox(8, first, prev, playBtn, next, last, seek, counter);
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(6, 12, 6, 12));
        HBox.setHgrow(seek, Priority.ALWAYS);

        status = new Label("就绪");
        status.getStyleClass().add("status-bar");

        VBox bottom = new VBox(noteBar, controls, status);
        return bottom;
    }

    // ============================ 运行 ============================

    private void loadSample(String name) {
        try {
            editor.setText(Driver.resource("/samples/" + name + ".c"));
            String json = Driver.resource("/samples/" + name + ".json");
            LaunchConfig cfg = LaunchConfig.parse(json);
            entryBox.setValue(cfg.entry);
            argsArea.setText(cfg.raw().replaceFirst("\\{", "{\n  \"entry\": \"" + cfg.entry + "\",")
                    .replace("\"entry\": \"" + cfg.entry + "\",", ""));
            // 重新序列化更好读：把入口单独放
            argsArea.setText(prettyArgs(cfg));
            setStatus("已载入示例 " + name);
        } catch (RuntimeException ex) {
            setStatus("示例载入失败：" + ex.getMessage());
        }
    }

    private String prettyArgs(LaunchConfig cfg) {
        String raw = cfg.raw();
        int i = raw.indexOf("\"args\"");
        if (i < 0) {
            return raw;
        }
        int b = raw.indexOf('{', i);
        int e = raw.lastIndexOf('}');
        if (b < 0 || e <= b) {
            return raw;
        }
        return raw.substring(b, e).trim();
    }

    private void loadConfigIntoLauncher() {
        // 启动器面板已是「entry + args」，这里只做一次一致性检查
        if (entryBox.getValue() == null || entryBox.getValue().isBlank()) {
            setStatus("请先在「启动器」里选择入口函数");
        }
    }

    private void parseOnly() {
        try {
            Driver.CompileResult c = Driver.compile(editor.getText(), injectHeader.isSelected());
            List<String> names = new ArrayList<>(c.checked().funcs().keySet());
            entryBox.setItems(FXCollections.observableArrayList(names));
            if (!names.isEmpty() && (entryBox.getValue() == null || entryBox.getValue().isBlank())) {
                entryBox.setValue(names.get(0));
            }
            editor.clearErrorLine();
            setStatus("解析通过：共 " + names.size() + " 个函数（" + String.join(", ", names) + "）");
        } catch (DsvizError e) {
            editor.markErrorLine(e.line());
            setStatus(e.format());
        }
    }

    private void run() {
        stopPlay();
        String code = editor.getText();
        boolean inject = injectHeader.isSelected();
        LaunchConfig cfg = null;
        String entry = entryBox == null ? null : entryBox.getValue();
        String args = argsArea == null ? null : argsArea.getText();

        try {
            if (entry != null && !entry.isBlank()) {
                String json = "{\"entry\":\"" + entry + "\",\"args\":"
                        + (args == null || args.isBlank() ? "{}" : args.trim()) + "}";
                cfg = LaunchConfig.parse(json);
            } else {
                cfg = LaunchConfig.none();
            }
        } catch (DsvizError e) {
            showError(e);
            return;
        }

        LaunchConfig finalCfg = cfg;
        var task = new javafx.concurrent.Task<Driver.RunResult>() {
            @Override
            protected Driver.RunResult call() {
                return Driver.run(code, inject, finalCfg, strictBounds.isSelected());
            }
        };
        task.setOnSucceeded(e -> {
            showResult(task.getValue());
        });
        task.setOnFailed(e -> setStatus("运行失败：" + task.getException()));
        Thread th = new Thread(task, "dsviz-engine");
        th.setDaemon(true);
        th.start();
        setStatus("正在执行…（引擎在后台线程，界面不会冻结）");
    }

    private void showResult(Driver.RunResult r) {
        player.load(r.events());
        eventTable.setItems(FXCollections.observableArrayList(r.events()));
        seek.setDisable(r.events().isEmpty());
        seek.setMax(Math.max(1, r.events().size() - 1));

        if (r.error() != null) {
            showError(r.error());
        } else {
            editor.clearErrorLine();
            errorBanner.setText("");
            String extra = r.truncated() ? "  ⚠ " + r.truncationNote() : "";
            setStatus("执行完成：入口 " + r.entry() + "，共 " + r.events().size() + " 帧"
                    + (r.deduped() > 0 ? "（同态合并 " + r.deduped() + " 次）" : "") + extra);
        }
        renderCurrent();
    }

    private void showError(DsvizError e) {
        editor.markErrorLine(e.line());
        errorBanner.setText(e.format());
        noteText.setText(e.format());
        noteText.getStyleClass().add("note-error");
        setStatus("出错：" + (e.kind() == DsvizError.Kind.COMPILE ? "编译期" : "运行期"));
        renderCurrent();
    }

    private void renderCurrent() {
        Event e = player.current();
        if (e == null) {
            noteIndex.setText("#0");
            noteText.setText("—");
            counter.setText("0 / 0");
            outputArea.setText("");
            eventTable.getSelectionModel().clearSelection();
            return;
        }
        noteIndex.setText("#" + e.seq());
        noteText.getStyleClass().remove("note-error");
        noteText.setText(e.note() == null ? "" : e.note());
        if (e.repeat() > 1) {
            noteText.setText(noteText.getText() + "   （同态 ×" + e.repeat() + "）");
        }
        counter.setText((player.index() + 1) + " / " + player.size());
        seek.setValue(player.index());
        if (eventTable.getSelectionModel().getSelectedIndex() != player.index()) {
            eventTable.getSelectionModel().select(player.index());
            eventTable.scrollTo(player.index());
        }
        // 代码高亮：当前语句行；ERROR 帧同时标红
        if (e.line() >= 1) {
            editor.markCurrentLine(e.line());
        }
        if (e.kind() == Kind.ERROR) {
            editor.markErrorLine(e.line());
        }
        outputArea.setText(player.output());
        outputArea.positionCaret(outputArea.getText().length());
    }

    private void stopPlay() {
        if (ticker.getStatus() == Animation.Status.RUNNING) {
            ticker.stop();
        }
        playBtn.setText("▶ 播放");
    }

    private void syncPreambleView() {
        var node = ((javafx.scene.Parent) editor.node()).lookup("#preamblePane");
        if (node instanceof TitledPane tp) {
            tp.setDisable(!injectHeader.isSelected());
            tp.setText(injectHeader.isSelected() ? "教材预置头（已自动注入）" : "教材预置头（已关闭）");
        }
    }

    private void setStatus(String s) {
        status.setText(s);
    }

    @Override
    public void stop() {
        ticker.stop();
    }
}

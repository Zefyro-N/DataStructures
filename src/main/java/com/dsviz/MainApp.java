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
import com.dsviz.ui.CallStackView;
import com.dsviz.ui.EditorPane;
import com.dsviz.ui.LogicView;
import com.dsviz.ui.MemView;
import com.dsviz.ui.Player;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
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
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 主窗口（P2）：编辑器 + <b>三块画布</b>（逻辑结构 / 物理存储 / 调用栈）。
 *
 * <p>P1 的「事件调试面板」已按 TASK-0002 §2.1-4 删除。
 * 布局：左＝代码编辑器（含预置头、启动器、程序输出三个可折叠面板）；
 * 右＝逻辑结构 + 物理存储（上下分栏），最右窄栏＝调用栈。
 */
public class MainApp extends javafx.application.Application {

    public static final String APP_TITLE = "构序 StructView — 数据结构虚拟实验演示平台";

    private static final List<String> SAMPLES = List.of(
            "seqlist-insert", "seqlist-delete", "singly-build", "singly-build-head",
            "singly-insert", "singly-delete",
            "circular", "double-insert", "static-list",
            "seqstack", "cirqueue", "linkqueue",
            "matrix2d", "symmatrix", "sparse", "sparse-transpose",
            "bitree-preorder", "bitree-inorder", "bitree-postorder", "bitree-level",
            "bitree-visit", "threaded", "trilist", "seqtree", "huffman",
            "mgraph-dfs", "mgraph-bfs", "algraph-dfs", "algraph-bfs",
            "bst-create", "bst-search", "bst-delete", "avl-rotate",
            "seq-search", "hash-linear", "hash-chain",
            "sort-insert", "sort-bininsert", "sort-bubble", "sort-quick",
            "sort-select", "sort-heap", "sort-merge",
            "sort-demo-interactive", "getchar-echo",
            "graph-prim", "graph-kruskal", "graph-dijkstra", "graph-floyd",
            "graph-topo", "graph-topo-cycle", "graph-critical", "ch05-huffman", "ch06-dfs", "ch06-dijkstra");

    private final Player player = new Player();
    private int pendingFrame = 0;   // --frame=N 指定的目标帧（结果回来后再跳）
    private final Timeline ticker = new Timeline();

    private EditorPane editor;
    private LogicView logicView;
    private MemView memView;
    private CallStackView callView;
    private TextArea outputArea;
    private TextArea argsArea;
    private ComboBox<String> entryBox;
    private ComboBox<String> sampleBox;
    private CheckBox injectHeader;
    private CheckBox strictBounds;
    private CheckBox perfLog;
    private Label noteIndex;
    private Label noteText;
    private Label status;
    private Slider seek;
    private Label counter;
    /** 底部 Tab 与 AI 面板（TASK-0010）。 */
    private Region outputHolder;
    private Label spaceLabel;
    private Event currentEvent;
    private int lastSeq = -1;
    private final com.dsviz.ui.LayoutStore layoutStore = new com.dsviz.ui.LayoutStore();
    private final com.dsviz.ui.SettingsStore settingsStore = new com.dsviz.ui.SettingsStore();
    private com.dsviz.ui.SettingsStore.Settings settings =
            com.dsviz.ui.SettingsStore.Settings.defaults();
    private com.dsviz.ui.AiPanel aiPanel;
    private javafx.scene.control.Button aiButton;
    private com.dsviz.core.ai.AiConfig aiConfig = com.dsviz.core.ai.AiConfig.load();
    /** --ai-mock=<port> 起的本地 mock 服务（验收用）。 */
    private com.dsviz.core.ai.AiMockServer aiMock;
    /** 交互输入条：引擎在等 scanf 时出现。 */
    private javafx.scene.layout.HBox inputBar;
    private Label inputPrompt;
    private javafx.scene.control.TextField inputField;
    private Button inputAbort;
    private com.dsviz.core.runtime.InputSource.Interactive liveInput;
    /** --interactive：忽略配置里的预填数据，强制走交互输入（截图/演示用）。 */
    private boolean forceInteractive;
    /** --paste-mode：假装是"粘贴进来的代码"——不带 entry、不带 view 提示（验证自动推断）。 */
    private boolean pasteMode;
    /** --view=LAYOUT[:root]：强制这一轮用某个布局（截图取证用，如 --view=GRID:tab）。 */
    private String forcedView;
    private String forcedRoot;
    /** 最近一次载入的示例/配置里带的预填输入（run() 重建配置时要带上，否则会丢）。 */
    private java.util.List<String> sampleInput = java.util.List.of();
    private String sampleInputText;
    /** 载入示例时的源码 + 视图提示：只有"编辑器内容仍是这个示例"时才沿用视图提示。 */
    private String loadedSampleCode = "";
    private String sampleViewLayout;
    private String sampleViewRoot;
    /** 三档判定角标。 */
    private Label verdictLabel;
    private final javafx.animation.PauseTransition verdictDebounce =
            new javafx.animation.PauseTransition(javafx.util.Duration.millis(500));
    private Button playBtn;
    private BorderPane root;

    // ---- TASK-0015 三列骨架 ----
    private SplitPane mainSplit;
    private SplitPane centerSplit;
    private SplitPane vertSplit;
    private StackPane centerStack;
    private StackPane leftHolder;
    private BorderPane codeColumn;
    private VBox leftRail;
    private com.dsviz.ui.SidePanel sidePanel;
    private com.dsviz.ui.CallStackStrip callStrip;
    private Button leftToggle;
    private Button settingsBtn;
    private Button runBtn;
    private String sidePanelMode = "HIDDEN";
    private boolean leftCollapsed;
    private boolean leftCollapsedByAuto;
    private boolean callStackManual;
    private boolean stripManual;

    // ---- TASK-0015 底部三态 ----
    private enum BottomState { EXPANDED, COMPACT, COLLAPSED }

    private BottomState bottomState = BottomState.EXPANDED;
    private VBox bottomBox;
    private HBox noteBar;
    private HBox controls;
    private Label oneLineOutput;
    private Button bottomToggle;
    private HBox statusRow;

    private final List<Long> renderNanos = new ArrayList<>();

    @Override
    public void start(Stage stage) {
        root = new BorderPane();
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
        loadAppIcon(stage);
        stage.setScene(scene);
        installShortcuts(scene);
        // 最小窗口 1280×800 是硬线（UI-DESIGN §2.3）：低于此宁可拒绝缩小
        stage.setMinWidth(1280);
        stage.setMinHeight(800);

        settings = settingsStore.load();
        applySettings();
        var savedLayout = layoutStore.load();
        javafx.application.Platform.runLater(() -> applyLayout(savedLayout));

        loadSample(SAMPLES.get(0));
        sampleBox.setValue(SAMPLES.get(0));
        forceInteractive = getParameters().getRaw().contains("--interactive");
        pasteMode = getParameters().getRaw().contains("--paste-mode");
        for (String a : getParameters().getRaw()) {
            if (a.startsWith("--ai-config=")) {
                aiConfig = new com.dsviz.core.ai.AiConfig(
                        a.substring("--ai-config=".length()), aiConfig.model, aiConfig.apiKey());
            }
            if (a.startsWith("--ai-model=")) {
                aiConfig = new com.dsviz.core.ai.AiConfig(
                        aiConfig.baseUrl, a.substring("--ai-model=".length()), aiConfig.apiKey());
            }
            if (a.startsWith("--ai-mock=")) {
                try {
                    int port = Integer.parseInt(a.substring("--ai-mock=".length()));
                    aiMock = com.dsviz.core.ai.AiMockServer.start(port);
                    setStatus("AI mock 已启动：http://127.0.0.1:" + aiMock.port()
                            + "（把服务地址填这里即可）");
                } catch (Exception ex) {
                    setStatus("AI mock 启动失败：" + ex.getMessage());
                }
            }
        }
        for (String a : getParameters().getRaw()) {
            if (a.startsWith("--view=")) {
                String v = a.substring("--view=".length());
                int colon = v.indexOf(':');
                forcedView = colon < 0 ? v : v.substring(0, colon);
                forcedRoot = colon < 0 ? null : v.substring(colon + 1);
            }
        }
        // 参数解析可能改了 AI 配置，但面板早在 buildBottom 时就建好了 —— 这里同步一次
        if (aiPanel != null) {
            aiPanel.setConfig(aiConfig);
        }
        if (aiButton != null) {
            aiButton.setText(aiConfig.configured() ? "问 AI" : "未配置模型");
        }
        // --sample=bitree-inorder 之类的参数：方便截图取证 / 批量验证
        for (String a : getParameters().getRaw()) {
            if (a.startsWith("--code-file=")) {
                try {
                    String path = a.substring("--code-file=".length());
                    editor.setText(java.nio.file.Files.readString(java.nio.file.Path.of(path)));
                } catch (Exception ex) {
                    setStatus("--code-file 读取失败：" + ex.getMessage());
                }
            }
            if (a.startsWith("--sample=")) {
                String name = a.substring("--sample=".length());
                if (SAMPLES.contains(name)) {
                    loadSample(name);
                    sampleBox.setValue(name);
                    if (pasteMode) {
                        // 模拟粘贴：清掉入口与视图提示，只剩源码 + 预填输入
                        entryBox.setValue("");
                        argsArea.setText("");
                    }
                }
            }
        }
        // --size=1710x1040：截图取证用（默认最大化铺满屏幕）
        String sizeArg = null;
        for (String a : getParameters().getRaw()) {
            if (a.startsWith("--size=")) {
                sizeArg = a.substring("--size=".length());
            }
        }
        if (sizeArg != null && sizeArg.contains("x")) {
            String[] wh = sizeArg.split("x");
            try {
                stage.setMaximized(false);
                stage.setWidth(Math.max(1280, Integer.parseInt(wh[0].trim())));
                stage.setHeight(Math.max(800, Integer.parseInt(wh[1].trim())));
            } catch (NumberFormatException ignore) {
                stage.setMaximized(true);
            }
        } else {
            stage.setMaximized(true);
        }
        stage.setOnCloseRequest(ev -> {
            layoutStore.save(snapshotLayout());
            settingsStore.save(settings);
        });
        stage.show();
        Platform.runLater(() -> {
            run();
            if (getParameters().getRaw().contains("--perf")) {
                waitForFramesThen(this::runPerfProbe);
            }
            if (getParameters().getRaw().contains("--dump")) {
                waitForFramesThen(this::dumpLayout);
            }
            if (getParameters().getRaw().contains("--ai-dump")) {
                dumpAiRequest();
            }
            for (String a : getParameters().getRaw()) {
                if (a.startsWith("--ai-ask")) {
                    String q = a.contains("=") ? a.substring("--ai-ask=".length()) : "";
                    Platform.runLater(() -> triggerAiAsk(q));
                }
                if (a.equals("--ai-settings")) {
                    Platform.runLater(this::openAiSettings);
                }
                if (a.equals("--ai-adapt")) {
                    Platform.runLater(this::triggerAiAdapt);
                }
                if (a.equals("--ai-adapt-autoapply")) {
                    Platform.runLater(this::triggerAiAdaptAutoApply);
                }
            }
            // --ui=left-collapsed,call-collapsed,panel-overlay,bottom-compact,...（截图取证用）
            for (String a : getParameters().getRaw()) {
                if (a.startsWith("--ui=")) {
                    applyUiState(a.substring("--ui=".length()));
                }
            }
            if (getParameters().getRaw().contains("--layout-probe")) {
                javafx.animation.PauseTransition delay =
                        new javafx.animation.PauseTransition(javafx.util.Duration.millis(1500));
                delay.setOnFinished(ev2 -> printLayoutProbe());
                delay.play();
            }
            if (getParameters().getRaw().contains("--freeze-probe")) {
                Platform.runLater(this::runFreezeProbe);
            }
            for (String a : getParameters().getRaw()) {
                if (a.startsWith("--frame=")) {
                    jumpToFrame(Integer.parseInt(a.substring("--frame=".length())));
                }
                if (a.equals("--abort-probe")) {
                    javafx.application.Platform.runLater(this::runAbortProbe);
                }
            }
        });
    }

    /**
     * 键盘快捷键（TASK-0015 §五-9）：F5 运行、空格 播放/暂停、←/→ 单帧步进。
     *
     * <p>只在"焦点不在文本输入控件里"时响应，否则会抢走编辑器里的空格与方向键。
     */
    private void installShortcuts(Scene scene) {
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, ev -> {
            javafx.scene.Node focus = scene.getFocusOwner();
            boolean typing = focus instanceof javafx.scene.control.TextInputControl;
            switch (ev.getCode()) {
                case F5 -> {
                    run();
                    ev.consume();
                }
                case SPACE -> {
                    if (!typing) {
                        togglePlay();
                        ev.consume();
                    }
                }
                case LEFT, RIGHT -> {
                    if (!typing) {
                        if (ev.getCode() == javafx.scene.input.KeyCode.LEFT) {
                            player.prev();
                        } else {
                            player.next();
                        }
                        renderCurrent();
                        ev.consume();
                    }
                }
                case B -> {
                    if (ev.isControlDown()) {
                        setLeftCollapsed(!leftCollapsed);
                        ev.consume();
                    }
                }
                case J -> {
                    if (ev.isControlDown()) {
                        cycleBottomState();
                        ev.consume();
                    }
                }
                case ESCAPE -> {
                    logicView.escape();
                    memView.clearHighlight();
                    ev.consume();
                }
                default -> {
                }
            }
        });
    }

    /** {@code --ui=...}：把界面摆到指定状态（截图取证用，逗号分隔）。 */
    private void applyUiState(String spec) {
        for (String raw : spec.split(",")) {
            String st = raw.trim();
            if (st.startsWith("tab-")) {
                st = "ui-" + st;
            }
            switch (st) {
                case "left-collapsed" -> javafx.application.Platform.runLater(
                        () -> setLeftCollapsed(true));
                case "call-collapsed" -> javafx.application.Platform.runLater(() -> {
                    callStackManual = true;
                    callStrip.setCollapsed(true);
                });
                case "call-open" -> javafx.application.Platform.runLater(() -> {
                    callStackManual = true;
                    callStrip.setCollapsed(false);
                });
                case "panel-overlay" -> javafx.application.Platform.runLater(
                        () -> setSidePanelMode("OVERLAY"));
                case "ui-tab-detail" -> javafx.application.Platform.runLater(
                        () -> sidePanel.selectDetail());
                case "ui-tab-log" -> javafx.application.Platform.runLater(
                        () -> sidePanel.selectLog());
                case "ui-tab-ai" -> javafx.application.Platform.runLater(
                        () -> sidePanel.selectAi());
                case "panel-docked" -> javafx.application.Platform.runLater(
                        () -> setSidePanelMode("DOCKED"));
                case "bottom-compact" -> javafx.application.Platform.runLater(
                        () -> applyBottomState(BottomState.COMPACT));
                case "bottom-collapsed" -> javafx.application.Platform.runLater(
                        () -> applyBottomState(BottomState.COLLAPSED));
                case "settings" -> javafx.application.Platform.runLater(this::openSettings);
                case "select-node" -> waitForFramesThen(() -> {
                    if (currentEvent != null && currentEvent.logic() != null
                            && !currentEvent.logic().nodes().isEmpty()) {
                        logicView.select(currentEvent.logic().nodes().get(0));
                    }
                });
                case "select-addr" -> waitForFramesThen(() -> {
                    int a = 0;
                    if (currentEvent != null) {
                        for (Event.BlockView b : currentEvent.blocks()) {
                            if (a == 0) {
                                a = b.addr();
                            }
                        }
                    }
                    if (a != 0) {
                        memView.setHighlight(a, blockLenAt(a));
                        if (sidePanel != null) {
                            sidePanel.selectDetail();
                            sidePanel.detail().showBlock(blockAt(a), a, nodesAt(a, blockLenAt(a)));
                        }
                    }
                });
                case "save-layout" -> javafx.application.Platform.runLater(() -> {
                    javafx.application.Platform.runLater(() -> {
                        layoutStore.save(snapshotLayout());
                        settingsStore.save(settings);
                        System.out.println("[layout] saved -> " + layoutStore.file());
                        javafx.application.Platform.exit();
                        System.exit(0);
                    });
                });
                default -> {
                }
            }
        }
    }

    /** {@code --layout-probe}：把三列骨架的实际像素打出来（验收取证用）。 */
    private void printLayoutProbe() {
        double total = mainSplit.getWidth();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("window=%.0fx%.0f (scene %.0fx%.0f)%n",
                stageWidth(), stageHeight(),
                root.getScene() == null ? 0 : root.getScene().getWidth(),
                root.getScene() == null ? 0 : root.getScene().getHeight()));
        sb.append(String.format("mainSplit width=%.0f dividers=%s%n",
                total, java.util.Arrays.toString(mainSplit.getDividerPositions())));
        sb.append(String.format("left(rail=%s) width=%.0f%n", leftCollapsed, leftHolder.getWidth()));
        sb.append(String.format("centerStack x=%.0f width=%.0f%n",
                centerStack.getLayoutX(), centerStack.getWidth()));
        sb.append(String.format("centerSplit x=%.0f width=%.0f%n",
                centerSplit.getLayoutX(), centerSplit.getWidth()));
        sb.append(String.format("vertSplit x=%.0f width=%.0f%n",
                vertSplit.getLayoutX(), vertSplit.getWidth()));
        sb.append(String.format("callStrip x=%.0f width=%.0f%n",
                callStrip.getLayoutX(), callStrip.getWidth()));
        sb.append(String.format("centerSplit width=%.0f dividers=%s%n", centerSplit.getWidth(),
                java.util.Arrays.toString(centerSplit.getDividerPositions())));
        sb.append(String.format("vertSplit width=%.0f height=%.0f%n",
                vertSplit.getWidth(), vertSplit.getHeight()));
        sb.append(String.format("callStrip collapsed=%s width=%.0f depth=%d%n",
                callStrip.isCollapsed(), callStrip.getWidth(), callStrip.depth()));
        sb.append(String.format("sidePanel mode=%s visible=%s width=%.0f%n",
                sidePanelMode, sidePanel.isVisible(), sidePanel.getWidth()));
        sb.append(String.format("bottom state=%s height=%.0f%n", bottomState, bottomBox.getHeight()));
        sb.append(String.format("toolbar height=%.0f%n", root.getTop() == null ? 0
                : ((javafx.scene.layout.Region) root.getTop()).getHeight()));
        System.out.println("[layout] " + sb.toString().replace("\n", " | "));
        try {
            java.nio.file.Files.writeString(java.nio.file.Path.of("target", "layout-probe.txt"),
                    sb.toString());
        } catch (Exception ignore) {
            // 写不出来就算了
        }
        javafx.application.Platform.exit();
        System.exit(0);
    }

    private double stageWidth() {
        var w = root.getScene() == null ? null : root.getScene().getWindow();
        return w == null ? 0 : w.getWidth();
    }

    private double stageHeight() {
        var w = root.getScene() == null ? null : root.getScene().getWindow();
        return w == null ? 0 : w.getHeight();
    }

    /** {@code --frame=N}：等这一轮执行结束后直接跳到第 N 帧（截图取证用，可重复）。 */
    private void jumpToFrame(int target) {
        pendingFrame = target;
        if (player.size() > 0) {
            int idx = Math.max(1, Math.min(player.size(), target));
            player.go(idx - 1);
            seek.setValue(idx);
            renderCurrent();
        }
    }

    /** 窗口尺寸按屏幕可用区取，避免高 DPI 屏上超出屏幕把底部控制条裁掉。 */
    /** 默认窗口 1710×1040（UI-DESIGN §2.1 的演示尺寸）；屏幕更小时退到可用区。 */
    private static double fitWidth() {
        var vb = javafx.stage.Screen.getPrimary().getVisualBounds();
        return Math.min(1710, Math.max(1280, vb.getWidth() * 0.99));
    }

    private static double fitHeight() {
        var vb = javafx.stage.Screen.getPrimary().getVisualBounds();
        return Math.min(1040, Math.max(800, vb.getHeight() * 0.99));
    }

    // ============================ 工具栏 ============================

    /**
     * 顶部工具栏（TASK-0015 §三-1）：高 40，一级控件 ≤ 6 个。
     *
     * <p>低频项（注入预置头 / 严格模式 / 渲染耗时）全部收进 {@code ⚙诊断▾}，
     * 不再平铺——这是 UI-DESIGN §3.1 的硬要求。
     */
    private Region buildToolbar() {
        sampleBox = new ComboBox<>(javafx.collections.FXCollections.observableArrayList(SAMPLES));
        sampleBox.setPrefWidth(180);
        sampleBox.valueProperty().addListener((o, a, b) -> {
            if (b != null) {
                loadSample(b);
                run();
            }
        });

        runBtn = new Button("▶ 运行");
        runBtn.setDefaultButton(true);
        runBtn.setOnAction(e -> run());
        runBtn.setStyle("-fx-base: #2257c7; -fx-text-fill: white; -fx-font-weight: bold;");

        Button check = new Button("检查");
        check.setOnAction(e -> {
            parseOnly();
            runVerdict();
        });
        check.setTooltip(new javafx.scene.control.Tooltip(
                "解析并列出函数，同时重跑三档判定（① 可直接演示 / ② 需少量适配 / ③ 超出范围）"));

        // 三档角标：贴在「检查」右侧（UI-DESIGN §3.1）
        verdictLabel = new Label("");
        verdictLabel.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #1A4AA8; -fx-padding: 0 0 0 6;");
        verdictLabel.setMinWidth(110);

        injectHeader = new CheckBox("注入教材预置头");
        injectHeader.setSelected(true);
        injectHeader.setOnAction(e -> syncPreambleView());
        strictBounds = new CheckBox("严格模式（越界读也中止）");
        perfLog = new CheckBox("渲染耗时日志");

        javafx.scene.control.MenuButton diag = new javafx.scene.control.MenuButton("⚙ 诊断");
        diag.getStyleClass().add("flat-menu");
        diag.getItems().addAll(customItem(injectHeader), customItem(strictBounds),
                customItem(perfLog));
        diag.setTooltip(new javafx.scene.control.Tooltip("低频选项：预置头 / 严格模式 / 耗时日志"));

        javafx.scene.control.MenuButton panelMenu = new javafx.scene.control.MenuButton("面板");
        panelMenu.getStyleClass().add("flat-menu");
        javafx.scene.control.ToggleGroup panelGroup = new javafx.scene.control.ToggleGroup();
        for (String[] opt : new String[][]{{"隐藏", "HIDDEN"}, {"覆盖", "OVERLAY"}, {"停靠", "DOCKED"}}) {
            javafx.scene.control.RadioMenuItem mi = new javafx.scene.control.RadioMenuItem(opt[0]);
            mi.setToggleGroup(panelGroup);
            mi.setSelected("HIDDEN".equals(opt[1]));
            mi.setUserData(opt[1]);
            mi.setOnAction(e -> setSidePanelMode(opt[1]));
            panelMenu.getItems().add(mi);
        }

        javafx.scene.control.MenuItem resetItem = new javafx.scene.control.MenuItem("恢复默认布局");
        resetItem.setOnAction(e -> resetLayout());
        panelMenu.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        panelMenu.getItems().add(resetItem);

        settingsBtn = new Button("⚙ 设置");
        settingsBtn.setTooltip(new javafx.scene.control.Tooltip("设置页在 B2 提供（本批先占位）"));
        settingsBtn.setOnAction(e -> openSettings());

        leftToggle = new Button("◀");
        leftToggle.setTooltip(new javafx.scene.control.Tooltip("折叠 / 展开代码栏（Ctrl+B）"));
        leftToggle.setOnAction(e -> setLeftCollapsed(!leftCollapsed));

        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);

        HBox bar = new HBox(8, sampleBox, runBtn, check, verdictLabel, diag, grow,
                leftToggle, panelMenu, settingsBtn);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(4, 10, 4, 10));
        bar.setPrefHeight(40);
        bar.setMinHeight(40);
        bar.setMaxHeight(40);
        bar.getStyleClass().add("toolbar");
        return bar;
    }

    /** 把已有的 CheckBox 塞进下拉菜单（保持字段与既有调用点不变）。 */
    private javafx.scene.control.CustomMenuItem customItem(CheckBox box) {
        javafx.scene.control.CustomMenuItem item =
                new javafx.scene.control.CustomMenuItem(box, false);
        item.setHideOnClick(false);
        return item;
    }

    /**
     * 三列骨架（TASK-0015 §三-1 / UI-DESIGN §2）：
     *
     * <pre>
     * [ 代码区 720，可折叠 44 ] | [ 逻辑结构 / 物理存储（上下） | 调用栈竖条 180 ]
     *                                                  ↑ 右侧覆盖面板 380（不占宽度）
     * </pre>
     *
     * <p>中央变大的唯一来源是"右面板覆盖式"：它不参与宽度竞争（UI-DESIGN §1.2）。
     */
    private Region buildCenter() {
        editor = new EditorPane();
        verdictDebounce.setOnFinished(e -> runVerdict());
        editor.codeArea().textProperty().addListener((o, a, b) -> verdictDebounce.playFromStart());

        TitledPane preamble = new TitledPane("教材预置头（自动注入，可关闭）", readonly(Driver.preamble(), 9));
        preamble.setExpanded(false);
        preamble.setId("preamblePane");

        TitledPane launcher = new TitledPane("启动器（代码里没有 main 时用）", buildLauncher());
        launcher.setExpanded(false);

        aiPanel = new com.dsviz.ui.AiPanel();
        aiPanel.setConfig(aiConfig);
        aiPanel.setOnOpenSettings(this::openAiSettings);
        aiPanel.setAdaptHooks(this::currentVerdict, injectHeader::isSelected, this::applyAdaptedCode);

        // 底部只放输出（TASK-0016 §三-2：去掉 Tab 栏，AI/详情/日志都归右侧面板）
        outputHolder = outputPane();

        // ---------- 左列：代码区（可折叠为 44px 图标条） ----------
        VBox leftTop = new VBox(preamble, launcher);
        codeColumn = new BorderPane();
        codeColumn.setCenter(editor.node());
        codeColumn.setTop(leftTop);
        codeColumn.setPrefWidth(720);
        codeColumn.setMinWidth(560);
        codeColumn.setMaxWidth(900);

        Label railText = new Label("代 码");
        railText.setRotate(-90);
        railText.setStyle("-fx-font-size: 12px; -fx-text-fill: #1A4AA8; -fx-font-weight: bold;");
        Button railOpen = new Button("▶");
        railOpen.setStyle("-fx-font-size: 11px; -fx-padding: 0 2 0 2;");
        railOpen.setTooltip(new javafx.scene.control.Tooltip("展开代码栏（Ctrl+B）"));
        railOpen.setOnAction(e -> setLeftCollapsed(false));
        leftRail = new VBox(8, railOpen, new StackPane(railText));
        leftRail.setAlignment(Pos.CENTER);
        leftRail.setPadding(new Insets(6, 0, 6, 0));
        leftRail.setPrefWidth(44);
        leftRail.setMinWidth(44);
        leftRail.setMaxWidth(44);
        leftRail.setStyle("-fx-background-color: #F5F8FD; -fx-border-color: transparent #DDE5F0 transparent transparent;");
        leftHolder = new StackPane(codeColumn);

        // ---------- 中央：逻辑 / 存储（上下可拖）+ 调用栈竖条 ----------
        logicView = new LogicView();
        memView = new MemView();
        vertSplit = new SplitPane(logicView, memView);
        vertSplit.setOrientation(Orientation.VERTICAL);
        vertSplit.setDividerPositions(0.55);

        wireLinking();
        callStrip = new com.dsviz.ui.CallStackStrip();
        callView = callStrip.view();

        centerSplit = new SplitPane(vertSplit, callStrip);
        centerSplit.setOrientation(Orientation.HORIZONTAL);
        centerSplit.setDividerPositions(0.86);
        SplitPane.setResizableWithParent(callStrip, Boolean.FALSE);

        // ---------- 右侧辅助面板（B1 只做骨架，内容留空，B2 填） ----------
        sidePanel = new com.dsviz.ui.SidePanel(() -> setSidePanelMode("HIDDEN"));
        sidePanel.setPrefWidth(380);
        sidePanel.mountAi(aiPanel);
        sidePanel.setVisible(false);
        sidePanel.setManaged(false);

        centerStack = new StackPane(centerSplit);

        mainSplit = new SplitPane(leftHolder, centerStack);
        mainSplit.setDividerPositions(720.0 / 1710.0);

        mainSplit.widthProperty().addListener((o, a, b) -> applyResponsive(b.doubleValue()));
        leftHolder.widthProperty().addListener((o, a, b) -> applyResponsive(mainSplit.getWidth()));
        centerSplit.widthProperty().addListener((o, a, b) -> applyResponsive(mainSplit.getWidth()));
        javafx.application.Platform.runLater(() -> applyResponsive(mainSplit.getWidth()));
        // 布局完全落定后再来一次：分隔条第一次算的时候子项宽度还是 0
        javafx.animation.PauseTransition settle =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(400));
        settle.setOnFinished(e -> applyResponsive(mainSplit.getWidth()));
        settle.play();
        return mainSplit;
    }

    /**
     * 响应式降级（UI-DESIGN §4，顺序不可换）：
     * <pre>
     * 中央 &lt; 700 → 调用栈条自动折叠（保留深度徽标）
     * 中央 &lt; 560 → 左栏自动折叠为图标条
     * </pre>
     * 只做"自动折叠"；用户手动展开后不再自动折叠（{@code callStackManual}）。
     */
    private void applyResponsive(double totalWidth) {
        // 只在窗口真正有尺寸后判断：布局过程中会传来很小的宽度，那会把左栏/调用栈误折叠
        if (totalWidth < 1200) {
            return;
        }
        // 用"实测宽度"而不是分隔条比例：SplitPane 会按子项 prefWidth 自行调整比例
        double leftW = leftCollapsed ? 44 : Math.max(0, leftHolder.getWidth());
        if (leftW <= 0) {
            leftW = 720;
        }
        double centerW = totalWidth - leftW - 8;
        if (callStrip != null) {
            callStrip.setExpandedWidth(totalWidth < 1600 ? 150 : 180);
            if (!callStackManual) {
                callStrip.setCollapsed(centerW < 700);
            }
            // 主区/竖条的分隔条：把竖条钉在 180（窄屏 150）
            double stripW = totalWidth < 1600 ? 150 : 180;
            if (centerSplit.getWidth() > stripW + 200 && !stripManual) {
                // 直接把竖条的宽度钉死：只靠 divider 比例会被"上一次的宽度"带偏
                if (!callStrip.isCollapsed()) {
                    callStrip.setPrefWidth(stripW);
                    callStrip.setMinWidth(stripW);
                    callStrip.setMaxWidth(stripW);
                }
                centerSplit.setDividerPositions(1.0);
            }
        }
        // B2 §三-5：窗口 < 1360 时自动折叠左栏（"靠折叠拿空间"的落地），>=1360 且是自动折的则恢复
        if (totalWidth < 1360 && !leftCollapsed) {
            leftCollapsedByAuto = true;
            setLeftCollapsed(true);
        } else if (totalWidth >= 1360 && leftCollapsed && leftCollapsedByAuto) {
            setLeftCollapsed(false);
        } else if (centerW < 560 && !leftCollapsed) {
            leftCollapsedByAuto = true;
            setLeftCollapsed(true);
        }
        updateSpaceStatus();
    }

    /** 状态栏右侧的空间状态（TASK-0016 §三-5）：中央 797 · 左栏折叠 · 底部紧凑。 */
    private void updateSpaceStatus() {
        if (spaceLabel == null) {
            return;
        }
        double total = mainSplit == null ? 0 : mainSplit.getWidth();
        double left = leftCollapsed ? 44 : Math.max(0, leftHolder.getWidth());
        double center = Math.max(0, total - left - 8);
        String bottom = switch (bottomState) {
            case EXPANDED -> "展开";
            case COMPACT -> "紧凑";
            default -> "折叠";
        };
        // 口径分开（TASK-0017 §二-4②）：内容区与调用栈条不再混成一个"中央"
        double content = vertSplit == null ? center : vertSplit.getWidth();
        double strip = callStrip == null ? 0 : callStrip.getWidth();
        spaceLabel.setText(String.format("内容 %.0f · 调用栈 %.0f · 左栏%s · 底部%s%s",
                content, strip, leftCollapsed ? "折叠" : "展开", bottom,
                "DOCKED".equals(sidePanelMode) ? " · 面板停靠" : ""));
    }

    /**
     * 逻辑 ↔ 内存双向联动（TASK-0017 §二-2）：地址一律来自 {@code Node.addr}，视图不算地址。
     */
    private void wireLinking() {
        logicView.setOnNodeSelected(nd -> {
            int addr = nd.addr();
            if (currentEvent != null && addr == 0) {
                memView.clearHighlight();
            } else if (currentEvent != null) {
                memView.setHighlight(addr, blockLenAt(addr));
            }
            if (sidePanel != null) {
                sidePanel.selectDetail();
                sidePanel.detail().showNode(nd, blockAt(addr));
            }
        });
        logicView.setOnClearSelection(() -> {
            memView.clearHighlight();
            if (sidePanel != null && currentEvent != null) {
                sidePanel.detail().render(currentEvent);
            }
        });
        memView.setOnAddrSelected(addr -> {
            if (addr == 0) {
                return;
            }
            Event.BlockView b = blockAt(addr);
            int len = b == null ? 4 : b.size();
            logicView.setHighlightAddr(addr, len);
            if (sidePanel != null) {
                sidePanel.selectDetail();
                sidePanel.detail().showBlock(b, addr, nodesAt(addr, len));
            }
        });
    }

    /** 当前帧里包含该地址的块。 */
    private Event.BlockView blockAt(int addr) {
        if (currentEvent == null || addr == 0) {
            return null;
        }
        for (Event.BlockView b : currentEvent.blocks()) {
            if (addr >= b.addr() && addr < b.addr() + b.size()) {
                return b;
            }
        }
        return null;
    }

    private int blockLenAt(int addr) {
        Event.BlockView b = blockAt(addr);
        return b == null ? 4 : b.size();
    }

    /** 地址落在 [addr, addr+len) 的逻辑结点。 */
    private java.util.List<Event.Node> nodesAt(int addr, int len) {
        java.util.List<Event.Node> out = new java.util.ArrayList<>();
        if (currentEvent == null || currentEvent.logic() == null) {
            return out;
        }
        for (Event.Node n : currentEvent.logic().nodes()) {
            if (n.addr() != 0 && n.addr() >= addr && n.addr() < addr + Math.max(1, len)) {
                out.add(n);
            }
        }
        return out;
    }

    /** 折叠/展开左栏（44px 图标条 ↔ 原宽度）。 */
    private void setLeftCollapsed(boolean on) {
        if (leftCollapsed == on || codeColumn == null) {
            return;
        }
        leftCollapsed = on;
        leftHolder.getChildren().clear();
        if (on) {
            leftHolder.getChildren().add(leftRail);
            leftHolder.setPrefWidth(44);
            leftHolder.setMinWidth(44);
            leftHolder.setMaxWidth(44);
        } else {
            leftHolder.getChildren().add(codeColumn);
            leftHolder.setPrefWidth(720);
            leftHolder.setMinWidth(560);
            leftHolder.setMaxWidth(900);
            leftCollapsedByAuto = false;
        }
        // 分隔条必须跟着走：只换子节点不调 divider 的话，"折叠"后仍占 720 宽
        applyLeftDivider(on ? 44 : 720);
        if (leftToggle != null) {
            leftToggle.setText(on ? "▶" : "◀");
        }
        setStatus(on ? "代码区已折叠（44px）；点 ▶ 展开" : "代码区已展开");
    }

    /** 让分隔条真正落到左栏目标宽度（布局未就绪时延后一帧再试）。 */
    private void applyLeftDivider(double want) {
        if (mainSplit == null) {
            return;
        }
        if (mainSplit.getWidth() <= 0) {
            javafx.application.Platform.runLater(() -> applyLeftDivider(want));
            return;
        }
        mainSplit.setDividerPositions(want / mainSplit.getWidth());
    }

    /** 面板三态：隐藏 / 覆盖（不占宽度）/ 停靠（占一列）。B1 只做骨架。 */
    private void setSidePanelMode(String mode) {
        sidePanelMode = mode;
        if ("DOCKED".equals(mode)) {
            centerStack.getChildren().remove(sidePanel);
            sidePanel.setVisible(true);
            sidePanel.setManaged(true);
            if (!mainSplit.getItems().contains(sidePanel)) {
                mainSplit.getItems().add(sidePanel);
            }
        } else if ("OVERLAY".equals(mode)) {
            mainSplit.getItems().remove(sidePanel);
            if (!centerStack.getChildren().contains(sidePanel)) {
                centerStack.getChildren().add(sidePanel);
            }
            StackPane.setAlignment(sidePanel, Pos.CENTER_RIGHT);
            sidePanel.setVisible(true);
            sidePanel.setManaged(true);
            sidePanel.toFront();
        } else {
            mainSplit.getItems().remove(sidePanel);
            centerStack.getChildren().remove(sidePanel);
            sidePanel.setVisible(false);
            sidePanel.setManaged(false);
        }
        setStatus("右侧面板：" + switch (mode) {
            case "DOCKED" -> "停靠（占一列）";
            case "OVERLAY" -> "覆盖（不改变中央宽度）";
            default -> "隐藏";
        });
    }

    private TextArea readonly(String text, int rows) {
        TextArea ta = new TextArea(text);
        ta.setEditable(false);
        ta.getStyleClass().add("preamble-area");
        ta.setPrefRowCount(rows);
        return ta;
    }

    private Region outputPane() {
        outputArea = new TextArea();
        outputArea.setEditable(false);
        outputArea.setPrefRowCount(4);
        outputArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12.5px;");
        outputArea.setPromptText("printf 的输出会出现在这里（随帧回退）");
        return outputArea;
    }

    private Region buildLauncher() {
        VBox box = new VBox(6);
        box.setPadding(new Insets(8));
        Label tip = new Label("代码里有 main 时这段配置被忽略；没有 main 时用它指定入口与实参。");
        tip.setWrapText(true);
        tip.setStyle("-fx-text-fill: #5a6b80; -fx-font-size: 11.5px;");

        entryBox = new ComboBox<>();
        entryBox.setEditable(true);
        entryBox.setPromptText("入口函数（如 ListInsert）");
        entryBox.setPrefWidth(220);
        HBox entryRow = new HBox(6, new Label("entry"), entryBox);
        entryRow.setAlignment(Pos.CENTER_LEFT);

        argsArea = new TextArea();
        argsArea.setPrefRowCount(8);
        argsArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px;");

        Button apply = new Button("用这份配置运行");
        apply.setOnAction(e -> run());
        box.getChildren().addAll(tip, entryRow, argsArea, apply);
        return box;
    }

    // ============================ 底部 ============================

    /**
     * 底部三态（TASK-0015 §三-3 / UI-DESIGN §3.5）：展开 220 / 紧凑 108 / 折叠 44。
     *
     * <p><b>硬约束</b>：{@code scanf} 等待输入时输入条必须可见 —— 折叠态下若进入"等待输入"，
     * 自动展开到紧凑态并让输入框取得焦点（TASK-0006 验收过，不允许因折叠而破坏）。
     */
    private Region buildBottom() {
        noteIndex = new Label("#0");
        noteIndex.getStyleClass().add("note-index");
        noteText = new Label("—");
        noteText.setWrapText(true);
        noteText.setStyle("-fx-font-size: 12.5px;");
        HBox.setHgrow(noteText, Priority.ALWAYS);

        HBox noteBar = new HBox(8, noteIndex, noteText);
        noteBar.setAlignment(Pos.CENTER_LEFT);
        noteBar.getStyleClass().add("note-bar");
        this.noteBar = noteBar;

        // 交互输入条（默认不占位）：引擎等 scanf 时出现
        inputPrompt = new Label("等待输入");
        inputPrompt.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1A4AA8;");
        inputField = new javafx.scene.control.TextField();
        inputField.setPrefWidth(180);
        Button inputSend = new Button("提交");
        inputSend.setDefaultButton(false);
        inputAbort = new Button("中止");
        inputBar = new javafx.scene.layout.HBox(8, inputPrompt, inputField, inputSend, inputAbort);
        inputBar.setAlignment(Pos.CENTER_LEFT);
        inputBar.setPadding(new javafx.geometry.Insets(4, 8, 4, 8));
        inputBar.setStyle("-fx-background-color: #EAF1FE; -fx-border-color: #C8D5E6;");
        inputBar.setVisible(false);
        inputBar.setManaged(false);
        javafx.scene.layout.HBox.setHgrow(inputField, Priority.ALWAYS);
        Runnable submit = () -> {
            if (liveInput == null) {
                return;
            }
            String v = inputField.getText();
            inputField.clear();
            hideInputBar();
            liveInput.feed(v);
        };
        inputSend.setOnAction(e -> submit.run());
        inputField.setOnAction(e -> submit.run());
        inputAbort.setOnAction(e -> {
            if (liveInput != null) {
                liveInput.abort();
            }
            hideInputBar();
            setStatus("已中止");
        });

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
        playBtn.setOnAction(e -> togglePlay());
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
        seek.setDisable(true);
        seek.valueProperty().addListener((o, a, b) -> {
            player.go(b.intValue());
            renderCurrent();
        });
        counter = new Label("0 / 0");
        counter.setStyle("-fx-font-family: Consolas; -fx-font-size: 12px;");

        HBox controls = new HBox(8, first, prev, playBtn, next, last, seek, counter);
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(4, 12, 2, 12));
        HBox.setHgrow(seek, Priority.ALWAYS);
        this.controls = controls;

        status = new Label("就绪");
        status.getStyleClass().add("status-bar");

        // 紧凑态的一行输出摘要
        oneLineOutput = new Label("");
        oneLineOutput.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 11.5px;"
                + " -fx-text-fill: #33475F; -fx-padding: 0 12 0 12;");
        oneLineOutput.setMaxWidth(Double.MAX_VALUE);
        oneLineOutput.setVisible(false);
        oneLineOutput.setManaged(false);

        // 三态切换按钮（放在状态栏右侧）
        bottomToggle = new Button("▾");
        bottomToggle.setStyle("-fx-font-size: 11px; -fx-padding: 0 6 0 6;");
        bottomToggle.setTooltip(new javafx.scene.control.Tooltip("展开 / 紧凑 / 折叠"));
        bottomToggle.setOnAction(e -> cycleBottomState());
        Region statusGrow = new Region();
        HBox.setHgrow(statusGrow, Priority.ALWAYS);
        spaceLabel = new Label("");
        spaceLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #5B6B80; -fx-padding: 0 10 0 0;");
        HBox statusRow = new HBox(6, status, statusGrow, spaceLabel, bottomToggle);
        this.statusRow = statusRow;
        statusRow.setAlignment(Pos.CENTER_LEFT);
        statusRow.setPadding(new Insets(0, 6, 0, 0));

        VBox box = new VBox(noteBar, oneLineOutput, outputHolder, inputBar, controls, statusRow);
        VBox.setVgrow(outputHolder, Priority.ALWAYS);
        this.bottomBox = box;
        applyBottomState(BottomState.EXPANDED);
        return box;
    }

    /** 三态：展开 220 / 紧凑 108 / 折叠 44。 */
    private void applyBottomState(BottomState st) {
        if (bottomBox == null) {
            return;
        }
        bottomState = st;
        boolean expanded = st == BottomState.EXPANDED;
        boolean compact = st == BottomState.COMPACT;
        boolean collapsed = st == BottomState.COLLAPSED;

        double h = collapsed ? 44 : (compact ? 108 : 220);
        bottomBox.setPrefHeight(h);
        bottomBox.setMinHeight(h);
        bottomBox.setMaxHeight(h);

        if (this.noteBar != null) {
            this.noteBar.setVisible(expanded);
            this.noteBar.setManaged(expanded);
        }
        if (outputHolder != null) {
            outputHolder.setVisible(expanded);
            outputHolder.setManaged(expanded);
        }
        if (oneLineOutput != null) {
            oneLineOutput.setVisible(compact);
            oneLineOutput.setManaged(compact);
        }
        // 折叠态只留：进度条 + 帧号 + 播放/暂停（其他按钮隐藏）
        for (javafx.scene.Node n : controls.getChildren()) {
            boolean keep = !collapsed || n == playBtn || n == counter || n == seek;
            n.setVisible(keep);
            n.setManaged(keep);
        }
        if (bottomToggle != null) {
            bottomToggle.setText(collapsed ? "▴" : (compact ? "▾" : "▾"));
        }
        // 折叠态压紧行高，保证 44px 里同时容下播放条与状态栏
        controls.setPadding(collapsed ? new Insets(1, 12, 0, 12) : new Insets(4, 12, 2, 12));
        if (statusRow != null) {
            statusRow.setPadding(collapsed ? new Insets(0, 6, 0, 0) : new Insets(0, 6, 0, 0));
        }
        if (status != null) {
            status.setStyle(collapsed ? "-fx-font-size: 10.5px;" : "");
            status.getStyleClass().removeAll("status-bar");
            status.getStyleClass().add("status-bar");
        }
        // 折叠不吞输入条：等待输入时必须可见（见 showInputBar 的自动展开）
        if (inputBar != null && inputBar.isVisible() && collapsed) {
            applyBottomState(BottomState.COMPACT);
        }
    }

    private void cycleBottomState() {
        applyBottomState(switch (bottomState) {
            case EXPANDED -> BottomState.COMPACT;
            case COMPACT -> BottomState.COLLAPSED;
            case COLLAPSED -> BottomState.EXPANDED;
        });
    }

    /** 等待输入时至少要露出一行 + 输入条：折叠态 → 自动升到紧凑态。 */
    private void ensureBottomShowsInput() {
        if (bottomState == BottomState.COLLAPSED) {
            applyBottomState(BottomState.COMPACT);
        }
    }

    private void togglePlay() {
        if (ticker.getStatus() == Animation.Status.RUNNING) {
            stopPlay();
        } else {
            ticker.play();
            playBtn.setText("⏸ 暂停");
        }
    }

    // ============================ 示例与运行 ============================

    private void loadSample(String name) {
        try {
            editor.setText(Driver.resource("/samples/" + name + ".c"));
            String json = Driver.resource("/samples/" + name + ".json");
            LaunchConfig cfg = LaunchConfig.parse(json);
            entryBox.setValue(cfg.entry);
            argsArea.setText(prettyArgs(cfg));
            sampleInput = cfg.inputValues;
            sampleInputText = cfg.inputText;
            loadedSampleCode = editor.getText();
            sampleViewLayout = cfg.viewLayout;
            sampleViewRoot = cfg.viewRoot;
            setStatus("已载入示例 " + name);
        } catch (RuntimeException ex) {
            setStatus("示例载入失败：" + ex.getMessage());
        }
    }

    /**
     * 只截出 {@code "args"} 对应的那个对象（大括号配平）。
     *
     * <p>以前用「从 args 的 <code>{</code> 到全文最后一个 <code>}</code>」，会把 {@code view} /
     * {@code input} 这些键也带进来；而启动器面板的值又会被 {@code run()} 拼回
     * {@code {"entry":..,"args":..}}，于是<b>上一个示例的视图提示会跟着泄漏到下一段代码</b>
     * （实测：载入 seqlist 示例后再粘贴 Floyd 代码，本该出矩阵表格却一片空白）。
     */
    private String prettyArgs(LaunchConfig cfg) {
        String raw = cfg.raw();
        int i = raw.indexOf("\"args\"");
        if (i < 0) {
            return raw;
        }
        int b = raw.indexOf('{', i);
        if (b < 0) {
            return "{}";
        }
        int depth = 0;
        for (int k = b; k < raw.length(); k++) {
            char c = raw.charAt(k);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return raw.substring(b, k + 1).trim();
                }
            }
        }
        return raw.substring(b).trim();
    }

    private void parseOnly() {
        try {
            Driver.CompileResult c = Driver.compile(editor.getText(), injectHeader.isSelected());
            List<String> names = new ArrayList<>(c.checked().funcs().keySet());
            entryBox.setItems(javafx.collections.FXCollections.observableArrayList(names));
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
        // 清空上一次运行的残留：换示例/重跑时右侧不能还挂着上一个程序的图（TASK-0006 §三-2）
        clearViewsForRun();
        String code = editor.getText();
        boolean inject = injectHeader.isSelected();
        LaunchConfig cfg;
        String entry = entryBox == null ? null : entryBox.getValue();
        String args = argsArea == null ? null : argsArea.getText();
        try {
            if (entry != null && !entry.isBlank()) {
                String json = "{\"entry\":\"" + entry + "\",\"args\":"
                        + (args == null || args.isBlank() ? "{}" : args.trim()) + "}";
                LaunchConfig base = LaunchConfig.parse(json);
                // 视图提示只在"编辑器内容仍是这个示例"时沿用：粘了自己的代码还挂着
                // 上一个示例的 TREE/LIST，就会把新代码画成错的结构（实测踩过）。
                boolean sameAsSample = loadedSampleCode != null && !loadedSampleCode.isBlank()
                        && code.strip().equals(loadedSampleCode.strip());
                // 把示例自带的预填输入带上（rand/scanf 的示例多半靠它无人值守跑完）
                // 注意：这里必须把 base 的 args 带上（TASK-0013 附带修复：原来传 Map.of()，
                // 界面上跑示例时所有实参都被丢成 0 —— bitree-inorder 因此只剩 3 帧、
                // seqlist-insert 的 i/e 一直是 0。与引擎无关，纯粹是界面拼配置时漏了）。
                cfg = new LaunchConfig(base.entry, base.args(), base.raw(),
                        forcedView != null ? forcedView : (sameAsSample ? sampleViewLayout : null),
                        forcedRoot != null ? forcedRoot : (sameAsSample ? sampleViewRoot : null),
                        sampleInput, sampleInputText, base.viewDirected);
            } else if (!sampleInput.isEmpty() || (sampleInputText != null && !sampleInputText.isBlank())) {
                // 没有入口但有预填输入：粘贴场景下 main 自己会跑，输入仍要按序喂进去
                cfg = new LaunchConfig(null, java.util.Map.of(), "{}", null, null,
                        sampleInput, sampleInputText);
            } else {
                cfg = LaunchConfig.none();
            }
        } catch (DsvizError e) {
            showError(e);
            return;
        }
        if (forceInteractive && cfg != null) {
            // 强制交互：把预填数据清掉，让引擎真的去等输入
            cfg = new LaunchConfig(cfg.entry, java.util.Map.of(), cfg.raw(),
                    cfg.viewLayout, cfg.viewRoot, java.util.List.of(), null);
        }
        LaunchConfig finalCfg = cfg;
        // 交互输入：引擎线程在 scanf 处阻塞，UI 这里显示输入条（TASK-0005 §三-1 模式 1）
        final com.dsviz.core.runtime.InputSource.Interactive interactive =
                new com.dsviz.core.runtime.InputSource.Interactive();
        liveInput = interactive;
        interactive.setOnWaiting(() -> javafx.application.Platform.runLater(() -> {
            showPartialFrames(interactive.partialFrames());
            showInputBar("等待输入（第 " + interactive.pendingLine()
                    + " 行，格式 " + interactive.pendingWhat() + "）");
        }));
        // 有预填数据就交给引擎按序消费（无人值守可复现）；没有才走交互等待
        final com.dsviz.core.runtime.InputSource inputForRun =
                (!forceInteractive && finalCfg != null && finalCfg.hasInput()) ? null : interactive;
        var task = new javafx.concurrent.Task<Driver.RunResult>() {
            @Override
            protected Driver.RunResult call() {
                return Driver.run(code, inject, finalCfg, strictBounds.isSelected(), inputForRun);
            }
        };
        task.setOnSucceeded(e -> {
            hideInputBar();
            liveInput = null;
            showResult(task.getValue());
        });
        task.setOnFailed(e -> {
            hideInputBar();
            liveInput = null;
            setStatus("运行失败：" + task.getException());
        });
        Thread th = new Thread(task, "dsviz-engine");
        th.setDaemon(true);
        th.start();
        setStatus("正在执行…（引擎在后台线程，界面不会冻结）");
    }

    /**
     * 三档判定（TASK-0005 §三-6）：粘入/改成什么就判什么，500 ms 防抖，后台线程算。
     *
     * <p>纯静态、不执行用户代码，所以不会因为示例死循环而卡住界面。
     */
    private void runVerdict() {
        String code = editor.getText();
        if (code == null || code.isBlank()) {
            verdictLabel.setText("");
            return;
        }
        var task = new javafx.concurrent.Task<com.dsviz.core.driver.InputVerdict.Verdict>() {
            @Override
            protected com.dsviz.core.driver.InputVerdict.Verdict call() {
                return com.dsviz.core.driver.InputVerdict.judge(code, injectHeader.isSelected());
            }
        };
        task.setOnSucceeded(e -> {
            var v = task.getValue();
            verdictLabel.setText(v.badge());
            if (sidePanel != null) {
                java.util.List<String> probs = new java.util.ArrayList<>();
                for (var i : v.issues()) {
                    probs.add("第 " + i.line() + " 行：" + i.reason());
                }
                sidePanel.detail().setVerdict(v.badge(), probs);
                sidePanel.log().addDiagnostic("三档判定 " + v.badge()
                        + "（问题 " + v.issues().size() + " 条）");
            }
            verdictLabel.setTooltip(new javafx.scene.control.Tooltip(
                    com.dsviz.core.driver.InputVerdict.describe(v)));
            verdictLabel.setStyle("-fx-font-size: 11.5px; -fx-padding: 0 0 0 12; -fx-text-fill: "
                    + switch (v.tier()) {
                        case READY -> "#17864F";
                        case NEEDS_ADAPT -> "#B06B00";
                        case OUT_OF_SCOPE -> "#C0261C";
                    } + ";");
        });
        Thread th = new Thread(task, "dsviz-verdict");
        th.setDaemon(true);
        th.start();
    }

    /**
     * {@code --abort-probe}：界面级验证「等输入时点中止，引擎线程干净退出、界面不僵死」。
     *
     * <p>做法：等 1.2 s（此时引擎肯定卡在 scanf 上），调用与「中止」按钮完全相同的方法，
     * 再等 1 s 检查界面是否还能正常刷新，最后把结论写到 target/abort.txt。
     */
    private void runAbortProbe() {
        StringBuilder log = new StringBuilder();
        new Thread(() -> {
            try {
                Thread.sleep(1200);
                javafx.application.Platform.runLater(() -> {
                    log.append("inputBarVisible=").append(inputBar.isVisible()).append('\n');
                    log.append("status=").append(status.getText()).append('\n');
                    if (liveInput != null) {
                        liveInput.abort();      // 与「中止」按钮同一条路径
                    }
                    hideInputBar();
                });
                Thread.sleep(1000);
                javafx.application.Platform.runLater(() -> {
                    log.append("afterAbort_inputBarVisible=").append(inputBar.isVisible()).append('\n');
                    log.append("afterAbort_status=").append(status.getText()).append('\n');
                    // 界面还活着：能继续渲染
                    renderCurrent();
                    log.append("ui_alive=true\n");
                    try {
                        java.nio.file.Files.writeString(
                                java.nio.file.Path.of("target", "abort.txt"), log.toString());
                    } catch (java.io.IOException ignore) {
                        // 写不出来就算了
                    }
                });
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }, "dsviz-abort-probe").start();
    }

    /**
     * 等这一轮运行结束（引擎在后台线程，帧是异步填进来的）再做诊断动作。
     *
     * <p>以前 `--perf` 直接 Platform.runLater 就测，靠运气赶上；加了"运行开始时清空"之后
     * 它经常测到 0 帧。这里改成轮询：最多等 60 秒，帧数稳定后再执行。
     */
    private void waitForFramesThen(Runnable action) {
        int[] ticks = {0};
        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            int n = player.size();
            if (n == 0 && ++ticks[0] < 600) {
                javafx.application.Platform.runLater(poll[0]);
                return;
            }
            if (liveInput != null && inputBar != null && inputBar.isVisible()) {
                return;                     // 还在等输入，诊断动作没法做
            }
            action.run();
        };
        javafx.application.Platform.runLater(poll[0]);
    }

    /** 新一次运行开始：三块画布 + 输出 + 进度条 + 状态栏全部重置为「运行中…」占位。 */
    private void clearViewsForRun() {
        String ph = "运行中…";
        if (logicView != null) {
            logicView.clear(ph);
        }
        if (memView != null) {
            memView.clear(ph);
        }
        if (callView != null) {
            callView.clear(ph);
        }
        if (outputArea != null) {
            outputArea.setText("");
        }
        if (noteIndex != null) {
            noteIndex.setText("#0");
        }
        if (noteText != null) {
            noteText.setText("—");
        }
        // 关键顺序：先把播放器的帧列表清空，再动滑块 ——
        // 滑块的监听器会调 renderCurrent()，如果 player 里还留着上一个程序的帧，
        // 视图会立刻被"重画回"旧内容（这正是之前残留的原因）。
        player.load(java.util.List.of());
        if (seek != null) {
            seek.setValue(0);
            seek.setMax(1);
            seek.setDisable(true);
        }
        if (counter != null) {
            counter.setText("0 / 0");
        }
        hideInputBar();
    }

    /**
     * 等待输入期间：把"引擎已经产生的帧"渲染出来（TASK-0006 §三-2 第 8 条）。
     *
     * <p>只显示、不改变播放器语义：仍要等整次运行结束才能拖动回放，
     * 这里只是把游标停在最后一帧让用户看见进度。
     */
    private void showPartialFrames(java.util.List<com.dsviz.core.event.Event> frames) {
        if (frames == null || frames.isEmpty()) {
            return;
        }
        player.load(frames);
        seek.setDisable(true);
        seek.setMax(Math.max(1, frames.size() - 1));
        player.last();
        seek.setValue(frames.size());
        renderCurrent();
        setStatus("运行中 / 等待输入…（已执行 " + frames.size() + " 帧）");
    }

    /**
     * {@code --ai-dump}：把<b>将要发送的请求 JSON 原文</b>写到 {@code target/ai-request.json}，
     * <b>不发送</b>，然后退出（TASK-0010 §四-6，验收用：没有 key 也能看提示词全文）。
     */
    private void dumpAiRequest() {
        String code = editor.getText();
        String err = "第 1 行第 26 列：这里应该是一个表达式，读到的是 '{'\n"
                + "提示：常见原因：缺少运算符、多了逗号、或上一行没写完。";
        com.dsviz.core.ai.AiConfig probe = aiConfig.configured()
                ? aiConfig : new com.dsviz.core.ai.AiConfig(
                        aiConfig.root().isBlank() ? "https://example.com" : aiConfig.root(),
                        aiConfig.model.isBlank() ? "example-model" : aiConfig.model, "placeholder");
        String json = new com.dsviz.core.ai.AiClient(probe)
                .requestJson(com.dsviz.core.ai.AiRequest.ofError(code, err, 1, 26));
        try {
            java.nio.file.Path out = java.nio.file.Path.of("target", "ai-request.json");
            java.nio.file.Files.createDirectories(out.getParent());
            java.nio.file.Files.writeString(out, json, java.nio.charset.StandardCharsets.UTF_8);
            setStatus("已写出 " + out.toAbsolutePath() + "（未发送）");
            System.out.println("[ai-dump] " + out.toAbsolutePath() + " bytes=" + json.length());
        } catch (java.io.IOException e) {
            setStatus("写 ai-request.json 失败：" + e.getMessage());
        }
        // TASK-0011：同时把"适配"请求体写出来，验收要看动态 max_tokens（§五-7）
        var v = currentVerdict();
        java.util.List<String> issues = new java.util.ArrayList<>();
        for (var i : v.issues()) {
            issues.add("第 " + i.line() + " 行：" + i.reason());
        }
        var adaptReq = new com.dsviz.core.ai.AdaptRequest(code, issues, java.util.List.of(),
                false, false);
        var adaptBody = com.dsviz.core.ai.Prompt.adaptBody(probe, adaptReq,
                com.dsviz.core.ai.Prompt.tokenBudget(adaptReq.lines()));
        try {
            String adaptJson = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter().writeValueAsString(adaptBody);
            java.nio.file.Path out2 = java.nio.file.Path.of("target", "ai-request-adapt.json");
            java.nio.file.Files.writeString(out2, adaptJson, java.nio.charset.StandardCharsets.UTF_8);
            System.out.println("[ai-dump] " + out2.toAbsolutePath() + " bytes=" + adaptJson.length()
                    + " max_tokens=" + adaptBody.get("max_tokens")
                    + " lines=" + adaptReq.lines());
        } catch (Exception e) {
            System.out.println("[ai-dump] adapt 写盘失败：" + e.getMessage());
        }
        javafx.application.Platform.runLater(() -> {
            javafx.application.Platform.exit();
            System.exit(0);
        });
    }

    /**
     * {@code --ai-ask}：启动后自动把一条示例报错喂给 AI 并切换到底部 AI Tab。
     *
     * <p>只用于截图取证（TASK-0010 §四-6 的诊断族）；正常使用是点「问 AI」。
     */
    private void triggerAiAsk(String question) {
        if (editor.getText().isBlank()) {
            loadSample(SAMPLES.get(0));
        }
        if (aiPanel != null) {
            aiPanel.setCode(editor.getText());
            aiPanel.setError("第 1 行第 31 列：数组长度必须是整型常量表达式\n"
                    + "提示：本工具不支持变长数组（VLA）；教材里的数组长度都是常量。", 1, 31);
        }
        setSidePanelMode("OVERLAY");
        sidePanel.selectAi();
        if (aiPanel != null) {
            aiPanel.askForTest(question);
        }
    }

    /** 点「问 AI」：未配置就弹设置；已配置就切到 AI Tab 并带上当前报错。 */
    private void askAi() {
        if (!aiConfig.configured()) {
            openAiSettings();
            if (!aiConfig.configured()) {
                return;
            }
        }
        setSidePanelMode("OVERLAY");
        sidePanel.selectAi();
        if (aiPanel != null) {
            aiPanel.setCode(editor.getText());
            aiPanel.refresh();
        }
    }

    /** 切到右侧面板的「AI 助手」Tab（TASK-0016：AI 已从底部迁入右侧）。 */
    private void selectAiTab() {
        setSidePanelMode("OVERLAY");
        sidePanel.selectAi();
    }

    /**
     * 任务栏/窗口图标（TASK-0014 §三-2）。
     *
     * <p><b>加载失败必须降级</b>：图标只是装饰，缺了它程序照样要能打开
     * （历史上就有"资源路径写错导致启动直接崩"的坑）。所以这里吞掉一切异常，
     * 只在 stderr 留一行提示。
     */
    private void loadAppIcon(javafx.stage.Stage stage) {
        try (var in = getClass().getResourceAsStream("/app-icon.png")) {
            if (in == null) {
                System.err.println("[icon] 没找到 /app-icon.png，使用系统默认图标");
                return;
            }
            javafx.scene.image.Image img = new javafx.scene.image.Image(in);
            if (img.isError()) {
                System.err.println("[icon] app-icon.png 读取失败：" + img.getException());
                return;
            }
            stage.getIcons().add(img);
        } catch (Exception e) {
            System.err.println("[icon] 图标加载失败（已降级，不影响使用）：" + e);
        }
    }

    /** 设置页（TASK-0016 §三-3）：五分类，没有"演示设置"。 */
    private void openSettings() {
        var picked = com.dsviz.ui.SettingsDialog.show(getWindow(), settings,
                this::openAiSettings, this::resetLayout);
        if (picked.isEmpty()) {
            return;
        }
        settings = picked.get();
        settingsStore.save(settings);
        applySettings();
        setStatus("设置已保存");
    }

    /** 设置里能立即生效的项（字号、恢复示例；其余下次启动生效）。 */
    private void applySettings() {
        if (editor != null && editor.codeArea() != null) {
            editor.codeArea().setStyle("-fx-font-size: " + settings.fontSize() + "px;");
        }
        if (outputArea != null) {
            outputArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: "
                    + Math.max(10, settings.fontSize() - 1) + "px;");
        }
    }

    /** 恢复默认布局（设置页与 [面板▾] 都有入口）。 */
    private void resetLayout() {
        var def = com.dsviz.ui.LayoutStore.Layout.defaults();
        applyLayout(def);
        layoutStore.save(def);
        setStatus("已恢复默认布局");
    }

    /** 按布局快照摆放（窗口、左栏、竖条、底部三态、右面板）。 */
    private void applyLayout(com.dsviz.ui.LayoutStore.Layout l) {
        if (mainSplit == null) {
            return;
        }
        if (!leftCollapsed) {
            leftHolder.setPrefWidth(l.leftWidth());
            mainSplit.setDividerPositions(l.leftWidth()
                    / Math.max(1280, mainSplit.getWidth() > 0 ? mainSplit.getWidth() : 1710));
        }
        if (l.leftCollapsed() != leftCollapsed) {
            setLeftCollapsed(l.leftCollapsed());
        }
        callStackManual = true;
        callStrip.setCollapsed(l.stripCollapsed());
        callStrip.setExpandedWidth(l.stripWidth());
        applyBottomState(switch (l.bottomState()) {
            case "COMPACT" -> BottomState.COMPACT;
            case "COLLAPSED" -> BottomState.COLLAPSED;
            default -> BottomState.EXPANDED;
        });
        setSidePanelMode(l.panelMode());
        sidePanel.setPrefWidth(l.panelWidth());
    }

    /** 当前布局快照（关窗时写盘）。 */
    private com.dsviz.ui.LayoutStore.Layout snapshotLayout() {
        var w = getWindow();
        return new com.dsviz.ui.LayoutStore.Layout(
                leftCollapsed ? 720 : Math.max(560, leftHolder.getWidth()),
                leftCollapsed,
                callStrip == null ? 180 : Math.max(150, callStrip.getWidth()),
                callStrip != null && callStrip.isCollapsed(),
                switch (bottomState) {
                    case COMPACT -> "COMPACT";
                    case COLLAPSED -> "COLLAPSED";
                    default -> "EXPANDED";
                },
                sidePanelMode,
                sidePanel == null ? 380 : sidePanel.requestedWidth(),
                w == null ? 1710 : w.getWidth(),
                w == null ? 1040 : w.getHeight());
    }

    /** 打开 AI 设置对话框（确定后写盘只存地址与模型名，key 仅在内存）。 */
    private void openAiSettings() {
        var got = com.dsviz.ui.AiSettingsDialog.show(getWindow(), aiConfig);
        if (got != null) {
            aiConfig = got;
            if (aiPanel != null) {
                aiPanel.setConfig(aiConfig);
            }
            if (aiButton != null) {
                aiButton.setText("问 AI");
            }
            setStatus("AI 已配置：" + aiConfig.host() + " · " + aiConfig.model);
        }
    }

    private javafx.stage.Window getWindow() {
        return editor == null || editor.node().getScene() == null
                ? null : editor.node().getScene().getWindow();
    }

    /** 显示输入条（在 FX 线程调用）。 */
    private void showInputBar(String prompt) {
        // 硬约束（TASK-0015 §三-3）：折叠态遇 scanf 等待 → 自动展开到紧凑态 + 输入框取焦点
        ensureBottomShowsInput();
        inputPrompt.setText(prompt);
        inputBar.setVisible(true);
        inputBar.setManaged(true);
        inputField.requestFocus();
        setStatus("运行中 / 等待输入…");
    }

    private void hideInputBar() {
        inputBar.setVisible(false);
        inputBar.setManaged(false);
    }

    // ===================== AI 代码适配（TASK-0011） =====================

    /** 当前编辑器内容的三档判定（面板用它做 ①档保护；判定本身仍由 core 完成）。 */
    private com.dsviz.core.driver.InputVerdict.Verdict currentVerdict() {
        return com.dsviz.core.driver.InputVerdict.judge(editor.getText(),
                injectHeader.isSelected());
    }

    /** 应用改写：写进编辑器，并**立刻重跑三档判定**（§三-5：界面要显示"改写后：①"）。 */
    private void applyAdaptedCode(String code) {
        editor.setText(code);
        runVerdict();
        setStatus("已应用 AI 改写（已重跑三档判定，见右下角角标）");
    }

    /** {@code --ai-adapt}：启动后自动走一次适配（跳过 ①档确认弹窗，仅供取证）。 */
    private void triggerAiAdapt() {
        if (aiPanel == null) {
            return;
        }
        if (!aiConfig.configured()) {
            setStatus("未配置模型：先用 --ai-config / --ai-model 与环境变量 DSVIZ_AI_KEY 配好");
            return;
        }
        selectAiTab();
        aiPanel.setCode(editor.getText());
        aiPanel.adaptForTest();
    }

    /**
     * {@code --ai-adapt-autoapply}：与界面同一条流水线，但**跳过对话框**直接应用（仅取证用）。
     *
     * <p>用途：证明"应用之后自动重跑三档判定"这条路径真的跑通；正常用户路径仍然是
     * 对话框里点「应用到编辑器」。
     */
    private void triggerAiAdaptAutoApply() {
        if (!aiConfig.configured() || aiPanel == null) {
            setStatus("未配置模型，无法自动适配");
            return;
        }
        selectAiTab();
        String code = editor.getText();
        var v = currentVerdict();
        java.util.List<String> issues = new java.util.ArrayList<>();
        for (var i : v.issues()) {
            issues.add("第 " + i.line() + " 行：" + i.reason());
        }
        boolean ready = v.tier() == com.dsviz.core.driver.InputVerdict.Tier.READY;
        if (ready) {
            setStatus("这段代码已是①档，自动适配被拒（与界面「无需改写」一致）");
            return;
        }
        var client = new com.dsviz.core.ai.AiClient(aiConfig);
        var req = new com.dsviz.core.ai.AdaptRequest(code, issues, java.util.List.of(),
                false, false);
        Thread th = new Thread(() -> {
            var outcome = com.dsviz.core.ai.AiAdaptPipeline.run(client, req);
            var report = com.dsviz.core.verify.VerifyGate.check(outcome, code,
                    injectHeader.isSelected());
            javafx.application.Platform.runLater(() -> {
                if (report.allPassed()) {
                    editor.setText(outcome.code());
                    runVerdict();
                    setStatus("AI 适配：七关全过 → 已应用并重跑三档判定（"
                            + outcome.calls() + " 次调用）");
                } else {
                    setStatus("AI 适配：未通过校验 → " + report.verdictLine());
                }
            });
        }, "dsviz-ai-adapt-auto");
        th.setDaemon(true);
        th.start();
        setStatus("AI 适配中…（生成 + 自审）");
    }

    private void showResult(Driver.RunResult r) {
        player.load(r.events());
        seek.setDisable(r.events().isEmpty());
        seek.setMax(Math.max(1, r.events().size() - 1));
        renderNanos.clear();
        if (r.error() != null) {
            showError(r.error());
            logicView.render(null);
            memView.render(null);
            callStrip.render(null);
        } else {
            editor.clearErrorLine();
            String extra = r.truncated() ? "  ⚠ " + r.truncationNote() : "";
            setStatus("执行完成：入口 " + r.entry() + "，共 " + r.events().size() + " 帧"
                    + (r.deduped() > 0 ? "（同态合并 " + r.deduped() + " 次）" : "") + extra);
            renderCurrent();
            if (pendingFrame > 0 && player.size() > 0) {
                int idx = Math.max(1, Math.min(player.size(), pendingFrame));
                player.go(idx - 1);
                seek.setValue(idx);
                renderCurrent();
            }
        }
    }

    private void showError(DsvizError e) {
        if (aiPanel != null) {
            aiPanel.setCode(editor.getText());
            aiPanel.setError(e.format(), e.line(), e.col());
        }
        editor.markErrorLine(e.line());
        noteText.setText(e.format());
        noteText.getStyleClass().add("note-error");
        setStatus("出错：" + (e.kind() == DsvizError.Kind.COMPILE ? "编译期" : "运行期"));
    }

    // ============================ 渲染 ============================

    private void renderCurrent() {
        Event e = player.current();
        if (e == null) {
            noteIndex.setText("#0");
            noteText.setText("—");
            counter.setText("0 / 0");
            outputArea.setText("");
            return;
        }
        long t0 = System.nanoTime();
        // 切帧必须清选中（跨帧映射是陈旧的）；同一帧的重绘不清
        if (e.seq() != lastSeq) {
            logicView.clearSelection();
            memView.clearHighlight();
            lastSeq = e.seq();
        }
        logicView.render(e);
        memView.render(e);
        callStrip.render(e);
        long dt = System.nanoTime() - t0;
        if (perfLog != null && perfLog.isSelected()) {
            renderNanos.add(dt);
        }

        currentEvent = e;
        noteIndex.setText("#" + e.seq());
        noteText.getStyleClass().remove("note-error");
        noteText.setText(e.note() == null ? "" : e.note());
        if (e.repeat() > 1) {
            noteText.setText(noteText.getText() + "   （同态 ×" + e.repeat() + "）");
        }
        counter.setText((player.index() + 1) + " / " + player.size());
        seek.setValue(player.index());
        if (e.line() >= 1) {
            editor.markCurrentLine(e.line());
        }
        if (e.kind() == Kind.ERROR) {
            editor.markErrorLine(e.line());
        }
        outputArea.setText(player.output());
        outputArea.positionCaret(outputArea.getText().length());
        if (sidePanel != null) {
            // 有选中对象时详情页跟随选中，不被帧摘要覆盖
            if (logicView == null || logicView.selectedId() == null) {
                sidePanel.detail().render(e);
            }
            sidePanel.log().setOutput(player.output());
        }
        if (oneLineOutput != null) {
            String all = player.output();
            int nl = all.lastIndexOf('\n', Math.max(0, all.length() - 2));
            oneLineOutput.setText(nl < 0 ? all : all.substring(nl + 1));
        }
        if (perfLog != null && perfLog.isSelected()) {
            setStatus("渲染 " + String.format("%.2f", dt / 1e6) + " ms/帧");
        }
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

    // ============================ 自检开关 ============================

    /**
     * {@code --perf}：把所有帧各渲染一遍并统计耗时，写到 {@code target/perf.txt}。
     * 这是 DESIGN §四"单帧渲染 ≤16 ms"的实测手段（用真实 Canvas 绘制，不是估算）。
     */
    private void runPerfProbe() {
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < player.size(); i++) {
            events.add(player.at(i));
        }
        StringBuilder sb = new StringBuilder();
        long max = 0;
        long total = 0;
        int n = 0;
        List<Long> all = new ArrayList<>();
        for (Event e : events) {
            long t0 = System.nanoTime();
            logicView.render(e);
            memView.render(e);
            callStrip.render(e);
            long dt = System.nanoTime() - t0;
            all.add(dt);
            total += dt;
            max = Math.max(max, dt);
            n++;
        }
        all.sort(Long::compareTo);
        long p95 = all.isEmpty() ? 0 : all.get((int) (all.size() * 0.95));
        sb.append("frames=").append(n).append('\n');
        sb.append("avg_ms=").append(String.format("%.2f", total / 1e6 / Math.max(1, n))).append('\n');
        sb.append("p95_ms=").append(String.format("%.2f", p95 / 1e6)).append('\n');
        sb.append("max_ms=").append(String.format("%.2f", max / 1e6)).append('\n');
        try {
            Files.writeString(Path.of("target/perf.txt"), sb.toString());
        } catch (IOException ex) {
            sb.append("write-failed: ").append(ex.getMessage());
        }
        System.out.println("[perf] " + sb.toString().replace("\n", " "));
        Platform.exit();
    }

    /**
     * {@code --freeze-probe}：<b>界面级</b>验证「死循环时 UI 不冻结」。
     *
     * <p>做法：往编辑器里放一个 {@code while(1);}，点运行后在 FX 线程上挂一个 50ms 的
     * 脉冲计时器，记录两次脉冲之间的最大间隔。若引擎阻塞了 FX 线程，这个间隔会接近执行时长；
     * 若引擎在后台线程，间隔应保持在几十毫秒量级。结果写 {@code target/freeze.txt}。
     */
    private void runFreezeProbe() {
        entryBox.setValue("");
        argsArea.setText("{}");
        editor.setText("int main() {\n    while (1) ;\n    return 0;\n}\n");
        long[] last = {System.nanoTime()};
        long[] maxGap = {0};
        int[] pulses = {0};
        long t0 = System.nanoTime();
        Timeline pulse = new Timeline(new KeyFrame(Duration.millis(50), ev -> {
            long now = System.nanoTime();
            long gap = (now - last[0]) / 1_000_000L;
            last[0] = now;
            maxGap[0] = Math.max(maxGap[0], gap);
            pulses[0]++;
        }));
        pulse.setCycleCount(Animation.INDEFINITE);
        pulse.play();
        run();
        Timeline stop = new Timeline(new KeyFrame(Duration.millis(3600), ev -> {
            pulse.stop();
            long total = (System.nanoTime() - t0) / 1_000_000L;
            StringBuilder sb = new StringBuilder();
            sb.append("pulses=").append(pulses[0]).append('\n');
            sb.append("max_gap_ms=").append(maxGap[0]).append('\n');
            sb.append("total_ms=").append(total).append('\n');
            sb.append("status=").append(status.getText()).append('\n');
            sb.append("ui_frozen=").append(maxGap[0] > 500).append('\n');
            try {
                Files.writeString(Path.of("target/freeze.txt"), sb.toString());
            } catch (IOException ex) {
                sb.append("write-failed: ").append(ex.getMessage());
            }
            System.out.println("[freeze] " + sb.toString().replace("\n", " "));
            Platform.exit();
        }));
        stop.play();
    }

    /** {@code --dump}：把关键子面板的布局尺寸写到 target/layout-dump.txt（排查高 DPI 裁切用）。 */
    private void dumpLayout() {
        try (var w = new java.io.PrintWriter(new java.io.FileWriter("target/layout-dump.txt"))) {
            w.println("screen=" + javafx.stage.Screen.getPrimary().getVisualBounds());
            w.println("scene=" + root.getScene().getWidth() + "x" + root.getScene().getHeight());
            dump(w, "logicView", logicView);
            dump(w, "memView", memView);
            dump(w, "callStack", callView);
            dump(w, "bottom", root.getBottom());
            // TASK-0017 §二-4③：存与测必须一致——这里给的就是布局里真正用的那几个数
            w.println("leftColumn = " + (leftCollapsed ? 44 : (int) leftHolder.getWidth()));
            w.println("callStackWidth = " + (int) callStrip.getWidth()
                    + "（保存值 " + (int) Math.max(150, callStrip.getWidth()) + "）");
            w.println("contentWidth = " + (int) vertSplit.getWidth());
            w.println("centerRegion = " + (int) centerStack.getWidth());
            w.println("splitterTotal = "
                    + (int) Math.max(0, centerStack.getWidth() - vertSplit.getWidth()
                            - callStrip.getWidth()));
            w.flush();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        // 诊断开关写完就退出（否则自动化只能强杀进程）
        javafx.application.Platform.runLater(() -> {
            javafx.application.Platform.exit();
            System.exit(0);
        });
    }

    private static void dump(java.io.PrintWriter w, String name, javafx.scene.Node n) {
        if (n == null) {
            w.println(name + " = null");
            return;
        }
        var b = n.getBoundsInParent();
        w.println(name + " = " + Math.round(b.getWidth()) + "x" + Math.round(b.getHeight())
                + " at " + Math.round(b.getMinX()) + "," + Math.round(b.getMinY()));
    }

    @Override
    public void stop() {
        ticker.stop();
    }
}

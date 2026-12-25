/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

/**
 * 右侧面板的「详情」Tab（TASK-0016 §三-1）：<b>当前帧的派生视图</b>。
 *
 * <p>只读：显示当前帧摘要、变量表、三档判定的问题列表。它<b>不改变</b>执行帧、播放状态或选择
 * （UI-DESIGN §3.4 的边界）。所有数据都来自已有的 {@code Event} 与 {@code InputVerdict}，
 * 不新增任何契约。
 */
public final class DetailView extends BorderPane {

    private final Label frameLine = new Label("（还没有运行）");
    private final Label frameNote = new Label("");
    private final Label counts = new Label("");
    private final ListView<String> vars = new ListView<>();
    private final ListView<String> issues = new ListView<>();
    /** 帧间值变化的变量名（TASK-0027 §二-3-4）：行前加 ●。 */
    private java.util.Set<String> changedVars = java.util.Set.of();

    public void setChangedVars(java.util.Set<String> names) {
        this.changedVars = names == null ? java.util.Set.of() : names;
    }

    public DetailView() {
        frameLine.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #243447;");
        frameNote.setWrapText(true);
        frameNote.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");
        counts.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #5B6B80;");
        vars.setPrefHeight(220);
        issues.setPrefHeight(90);

        VBox head = new VBox(3, sectionTitle("当前帧"), frameLine, frameNote, counts);
        head.setPadding(new Insets(8, 10, 6, 10));
        VBox varBox = new VBox(2, sectionTitle("变量（名 / 类型 / 值 / 地址 / 作用域）"), vars);
        varBox.setPadding(new Insets(0, 10, 0, 10));
        VBox issueBox = new VBox(2, sectionTitle("三档判定"), issues);
        issueBox.setPadding(new Insets(6, 10, 10, 10));

        VBox all = new VBox(head, varBox, issueBox);
        ScrollPane sp = new ScrollPane(all);
        sp.setFitToWidth(true);
        setCenter(sp);
    }

    private static Label sectionTitle(String s) {
        Label l = new Label(s);
        l.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #33475F;");
        return l;
    }

    /** 渲染一帧（由 MainApp 的 renderCurrent 调用）。 */
    public void render(Event e) {
        if (e == null) {
            frameLine.setText("（还没有运行）");
            frameNote.setText("");
            counts.setText("");
            vars.getItems().clear();
            return;
        }
        String kind = switch (e.kind()) {
            case CALL -> "调用";
            case STMT -> "语句";
            case RETURN -> "返回";
            case ERROR -> "错误";
            case ALLOC -> "分配";
            default -> e.kind().name();
        };
        frameLine.setText("#" + e.seq() + "　第 " + e.line() + " 行 : " + e.col()
                + " 列　" + kind);
        frameNote.setText(e.note() == null || e.note().isBlank() ? "" : e.note());
        int cells = 0;
        for (Event.BlockView b : e.blocks()) {
            cells += b.cells().size();
        }
        counts.setText("变量 " + e.vars().size() + " 个　·　内存块 " + e.blocks().size()
                + " 个（" + cells + " 格）　·　布局 " + (e.logic() == null
                ? "NONE" : e.logic().layout().name())
                + "　·　调用深度 " + e.frames().size());

        List<String> lines = new ArrayList<>();
        for (Event.VarView v : e.vars()) {
            String mark = changedVars.contains(v.name()) ? "● " : "  ";
            lines.add(mark + String.format("%-14s %-10s %-14s %s  [%s]",
                    v.name(), v.type(), oneLine(v.value()),
                    String.format("0x%04X", v.addr()), v.scope()));
        }
        vars.getItems().setAll(lines);
    }

    private static String oneLine(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 14 ? s.substring(0, 14) + "…" : s;
    }

    /** 选中结点时的详情（TASK-0017 §二-3）：id / label / sub / state / addr + 所在块摘要。 */
    public void showNode(Event.Node nd, Event.BlockView block) {
        if (nd == null) {
            return;
        }
        frameLine.setText("选中结点　" + nd.id());
        StringBuilder sb = new StringBuilder();
        sb.append("label = ").append(nd.label() == null ? "" : nd.label());
        sb.append("　sub = ").append(nd.sub() == null ? "" : nd.sub());
        sb.append("　state = ").append(nd.state() == null ? "normal" : nd.state());
        sb.append("　addr = ").append(nd.addr() == 0 ? "无对应内存（如顶点标签）"
                : String.format("0x%04X", nd.addr()));
        frameNote.setText(sb.toString());
        if (block == null) {
            counts.setText(nd.addr() == 0 ? "该对象没有对应的内存块" : "（当前帧里找不到该地址所在的块）");
            vars.getItems().setAll("—");
        } else {
            counts.setText("所在块 " + block.id() + "　@" + String.format("0x%04X", block.addr())
                    + "　" + block.size() + "B　" + block.cells().size() + " 格　" + block.role());
            List<String> cells = new ArrayList<>();
            for (Event.CellView c : block.cells()) {
                cells.add(String.format("%-18s %-14s %s", c.k(), oneLine(c.v()),
                        c.addr() == 0 ? "" : String.format("0x%04X", c.addr())));
            }
            vars.getItems().setAll(cells);
        }
    }

    /** 选中内存单元/块时的详情：块信息 + 与之关联的逻辑结点。 */
    public void showBlock(Event.BlockView block, int addr, List<Event.Node> linked) {
        if (block == null) {
            frameLine.setText("选中内存 " + String.format("0x%04X", addr));
            frameNote.setText("当前帧里没有包含该地址的块");
            counts.setText("");
            vars.getItems().setAll("—");
            return;
        }
        frameLine.setText("选中内存 " + String.format("0x%04X", addr) + "　（块 " + block.id() + "）");
        frameNote.setText("块地址 " + String.format("0x%04X", block.addr()) + "　大小 " + block.size()
                + "B　" + block.cells().size() + " 格　字段 " + block.role()
                + (block.tag() == null ? "" : "　tag " + block.tag()));
        counts.setText("关联逻辑结点 " + linked.size() + " 个");
        List<String> lines = new ArrayList<>();
        for (Event.Node n : linked) {
            lines.add(n.id() + "　label=" + n.label() + "　sub=" + n.sub()
                    + "　" + String.format("0x%04X", n.addr()));
        }
        vars.getItems().setAll(lines.isEmpty() ? List.of("（没有逻辑结点指向这块内存）") : lines);
    }

    /** 三档判定的问题列表（由 MainApp 在判定完成时调用）。 */
    public void setVerdict(String badge, List<String> problems) {
        if (problems == null || problems.isEmpty()) {
            issues.getItems().setAll(badge + "　（没有需要改写的问题）");
        } else {
            issues.getItems().setAll(problems);
        }
    }
}

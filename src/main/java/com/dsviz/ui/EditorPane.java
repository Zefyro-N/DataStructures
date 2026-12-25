/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import javafx.scene.control.IndexRange;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 代码编辑器：行号栏 + 语法高亮 + 当前执行行高亮 + 错误行标红。
 *
 * <p>行号由编辑器自己的段落序号给出；<b>执行行号来自引擎事件</b>（不是字符串匹配），
 * 这是相对 legacy 版本最关键的一处升级。
 */
public final class EditorPane {

    private static final Pattern TOKEN = Pattern.compile(
            "(?<COMMENT>//[^\\n]*|/\\*[\\s\\S]*?\\*/)"
                    + "|(?<STRING>\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*')"
                    + "|(?<KEYWORD>\\b(?:typedef|struct|int|char|double|float|void|if|else|for|while|do|"
                    + "switch|case|default|break|continue|return|sizeof|const|static|extern|"
                    + "unsigned|signed|long|short)\\b)"
                    + "|(?<NUMBER>\\b\\d+(?:\\.\\d+)?\\b)"
                    + "|(?<TYPE>\\b(?:ElemType|Status|LinkList|SqList|LNode|BiTNode|BiTree|DuLinkList|"
                    + "SLinkList|SqStack|SqQueue|LinkQueue|AMGraph|ALGraph)\\b)"
    );

    private final CodeArea area = new CodeArea();
    private final org.fxmisc.flowless.VirtualizedScrollPane<CodeArea> scroll =
            new org.fxmisc.flowless.VirtualizedScrollPane<>(area);

    private final java.util.Map<Integer, java.util.List<String>> applied = new java.util.HashMap<>();
    private boolean suppressRestyle;

    public EditorPane() {
        area.getStyleClass().add("code-area");
        var factory = LineNumberFactory.get(area);
        area.setParagraphGraphicFactory(paragraph -> {
            javafx.scene.Node lineNo = factory.apply(paragraph);
            if (lineNo != null) {
                lineNo.getStyleClass().add("lineno");
            }
            return lineNo;
        });
        area.textProperty().addListener((obs, old, now) -> {
            if (!suppressRestyle) {
                restyle();
            }
        });
    }

    public javafx.scene.Node node() {
        return scroll;
    }

    public CodeArea codeArea() {
        return area;
    }

    public String getText() {
        return area.getText();
    }

    public void setText(String text) {
        suppressRestyle = true;
        area.replaceText(text == null ? "" : text);
        suppressRestyle = false;
        applied.clear();
        restyle();
        clearParagraphMarks();
    }

    /** 高亮当前执行行（1 起；0 表示取消）。 */
    public void markCurrentLine(int line) {
        if (currentLine == line) {
            return;
        }
        setMark(currentLine, "current-line", false);
        currentLine = line;
        setMark(currentLine, "current-line", true);
        scrollToLine(line);
    }

    /** 标红出错行。 */
    public void markErrorLine(int line) {
        setMark(errorLine, "error-line", false);
        errorLine = line;
        setMark(errorLine, "error-line", true);
        scrollToLine(line);
    }

    public void clearErrorLine() {
        setMark(errorLine, "error-line", false);
        errorLine = -1;
    }

    private int currentLine = -1;
    private int errorLine = -1;

    /** 只维护自己加过的样式，不依赖 RichTextFX 的读取 API。 */
    private void setMark(int line, String cls, boolean on) {
        int idx = line - 1;
        if (idx < 0 || idx >= area.getParagraphs().size()) {
            return;
        }
        java.util.List<String> cur = new java.util.ArrayList<>(
                applied.getOrDefault(idx, java.util.List.of()));
        if (on) {
            if (!cur.contains(cls)) {
                cur.add(cls);
            }
        } else {
            cur.remove(cls);
        }
        if (cur.isEmpty()) {
            area.setParagraphStyle(idx, java.util.List.of());
            applied.remove(idx);
        } else {
            area.setParagraphStyle(idx, cur);
            applied.put(idx, cur);
        }
    }

    private void clearParagraphMarks() {
        for (Integer idx : new java.util.ArrayList<>(applied.keySet())) {
            if (idx >= 0 && idx < area.getParagraphs().size()) {
                area.setParagraphStyle(idx, java.util.List.of());
            }
        }
        applied.clear();
        currentLine = -1;
        errorLine = -1;
    }

    private void scrollToLine(int line) {
        int idx = line - 1;
        if (idx >= 0 && idx < area.getParagraphs().size()) {
            area.moveTo(idx, 0);
            area.requestFollowCaret();
        }
    }

    // ---------------- 语法高亮 ----------------

    private void restyle() {
        String text = area.getText();
        if (text.isEmpty()) {
            return;
        }
        try {
            StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
            Matcher m = TOKEN.matcher(text);
            int last = 0;
            while (m.find()) {
                if (m.start() > last) {
                    builder.add(Collections.emptyList(), m.start() - last);
                }
                builder.add(Collections.singleton(styleOf(m)), m.end() - m.start());
                last = m.end();
            }
            if (last < text.length()) {
                builder.add(Collections.emptyList(), text.length() - last);
            }
            area.setStyleSpans(0, builder.create());
        } catch (RuntimeException ex) {
            // 文本正在变化时可能长度不一致，忽略这一次即可
        }
    }

    private static String styleOf(Matcher m) {
        if (m.group("COMMENT") != null) {
            return "comment";
        }
        if (m.group("STRING") != null) {
            return "string";
        }
        if (m.group("KEYWORD") != null) {
            return "keyword";
        }
        if (m.group("NUMBER") != null) {
            return "number";
        }
        return "type";
    }

    /** 当前选区（供未来「求值」用，目前只用于状态栏显示）。 */
    public IndexRange selection() {
        return area.getSelection();
    }
}

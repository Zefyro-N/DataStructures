/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.runtime;

import com.dsviz.core.check.DsvizError;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * {@code scanf} 的数据来源（TASK-0005 §三-1）。
 *
 * <p>三种实现：
 * <ol>
 *   <li>{@link Prefilled} —— 启动配置里的 {@code "input": [...]} / {@code "inputText": "..."}，按序消费；
 *       用完了就报「预填数据已用完」，绝不静默补 0</li>
 *   <li>{@link Interactive} —— 引擎线程在这里阻塞，等 UI 输入一个值；期间可以中止</li>
 *   <li>{@link None} —— 没有提供任何输入（命令行/单测场景）；直接报清楚该怎么给</li>
 * </ol>
 *
 * <p><b>确定性</b>：预填模式下同一份输入必然得到同一串帧；交互模式的结果取决于人，这是它的本性。
 */
public interface InputSource {

    /**
     * 取下一个记号。
     *
     * @param what 给用户看的说明（如 {@code "%d"}、变量名）
     * @return 一个不含空白的记号
     */
    String next(String what, int line) throws DsvizError;

    /** 运行结束/中止时清理（交互实现负责唤醒等待线程）。 */
    default void close() {
    }

    /** 启动配置里预填的数据。 */
    final class Prefilled implements InputSource {

        private final Deque<String> tokens = new ArrayDeque<>();
        private final boolean fromJson;

        public Prefilled(List<String> items) {
            this(items, false);
        }

        public Prefilled(List<String> items, boolean asWholeText) {
            this.fromJson = asWholeText;
            for (String it : items) {
                addItem(it, asWholeText);
            }
        }

        private void addItem(String it, boolean split) {
            if (it == null) {
                return;
            }
            if (split) {
                for (String part : it.trim().split("\\s+")) {
                    if (!part.isEmpty()) {
                        tokens.add(part);
                    }
                }
            } else {
                tokens.add(it);
            }
        }

        /** 整段文本（{@code inputText}）：按空白切成记号。 */
        public static Prefilled ofText(String text) {
            return new Prefilled(List.of(text == null ? "" : text), true);
        }

        public static Prefilled ofValues(List<String> values) {
            return new Prefilled(values, false);
        }

        public boolean isEmpty() {
            return tokens.isEmpty();
        }

        @Override
        public String next(String what, int line) {
            if (tokens.isEmpty()) {
                throw DsvizError.runtime(line, 1,
                        "第 " + line + " 行：程序还需要输入（" + what + "），但预填数据已用完",
                        "在启动配置里补足 \"input\"（或 \"inputText\"），也可以改用交互模式手动输入。");
            }
            return tokens.poll();
        }

        @Override
        public String toString() {
            return "Prefilled" + (fromJson ? "" : "") + tokens;
        }
    }

    /** 引擎阻塞等 UI 输入。 */
    final class Interactive implements InputSource {

        private final java.util.concurrent.BlockingQueue<String> queue =
                new java.util.concurrent.LinkedBlockingQueue<>();
        private volatile boolean aborted;
        private volatile boolean closed;
        private volatile Runnable onWaiting;   // 通知界面"我在等输入"
        private volatile String pendingWhat = "";
        private volatile int pendingLine = 0;

        /** 界面用：正在等什么格式、在第几行等。 */
        public String pendingWhat() {
            return pendingWhat;
        }

        public int pendingLine() {
            return pendingLine;
        }

        public void setOnWaiting(Runnable r) {
            this.onWaiting = r;
        }

        /** UI 交上来一个值。 */
        public void feed(String text) {
            queue.offer(text == null ? "" : text);
        }

        /** 中止：唤醒等待方，引擎线程干净退出。 */
        public void abort() {
            aborted = true;
            queue.offer("\u0000ABORT");
        }

        @Override
        public String next(String what, int line) {
            pendingWhat = what;
            pendingLine = line;
            if (aborted) {
                throw DsvizError.runtime(0, 0, "已中止", null);
            }
            if (onWaiting != null) {
                onWaiting.run();
            }
            while (true) {
                try {
                    String v = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (v == null) {
                        if (aborted || closed) {
                            throw DsvizError.runtime(0, 0, "已中止", null);
                        }
                        continue;
                    }
                    if ("\u0000ABORT".equals(v)) {
                        throw DsvizError.runtime(0, 0, "已中止", null);
                    }
                    if (onWaiting != null) {
                        onWaiting = null;
                    }
                    return v.trim();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw DsvizError.runtime(0, 0, "已中止", null);
                }
            }
        }

        @Override
        public void close() {
            closed = true;
            aborted = true;
            queue.offer("\u0000ABORT");
        }
    }

    /** 没有输入源可用。 */
    final class None implements InputSource {

        @Override
        public String next(String what, int line) {
            throw DsvizError.runtime(line, 1,
                    "第 " + line + " 行：程序要读输入（" + what + "），但这次运行没有提供输入数据",
                    "在「启动器 → 输入」里预填数据，或直接点「运行」用交互方式逐个输入。");
        }
    }
}

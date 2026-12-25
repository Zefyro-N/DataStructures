/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.runtime;

import com.dsviz.core.check.DsvizError;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * {@code scanf} / {@code getchar} 的数据来源（TASK-0005 §三-1、TASK-0006 §三-3）。
 *
 * <p>模型是**一条字符流 + 一个游标**（与 C 的 stdin 一致）：
 * <ul>
 *   <li>{@link #next(String, int)} 跳过前导空白后取一个"记号"（给 {@code %d %s} 用）</li>
 *   <li>{@link #nextChar(int)} 取**一个字符**（给 {@code %c} 与 {@code getchar} 用），
 *       不跳空白、也不吃掉后面的记号</li>
 * </ul>
 * 这样 {@code scanf("%d"); getchar(); scanf("%c");} 这种真实写法（先读数字、吃掉换行/空格、再读一个字符）
 * 才能像在 C 里一样工作 —— 早期"getchar 自己吞掉整个记号队列"的写法会把后续 scanf 的数据吃掉。
 *
 * <p>三种实现：{@link Prefilled}（预填、可复现）、{@link Interactive}（阻塞等 UI、可中止）、
 * {@link None}（没给输入，报清楚怎么给）。
 */
public interface InputSource {

    /**
     * 取下一个记号（跳过前导空白）。
     *
     * @param what 给用户看的格式说明（如 {@code "%d"}）
     * @param line 当前行号（用于报错文案）
     */
    String next(String what, int line) throws DsvizError;

    /**
     * 取下一个字符（不跳过空白）。
     *
     * @return 0..255；{@code -1} 表示输入已耗尽（EOF）
     */
    int nextChar(int line) throws DsvizError;

    /**
     * 格式串里的空白指令（C 语义，TASK-0023）：<b>读入并丢弃输入中的空白</b>，
     * 直到下一个非空白字符或 EOF。
     *
     * <p>这条指令本身不产出字符 —— 它只是在下一个转换（{@code %c} 之类）之前把空白吃掉；
     * 所以 {@code scanf("%d", &m); scanf(" %c", &k)} 才能读到 {@code 'A'} 而不是分隔空格。
     *
     * <p>{@link #nextChar} 仍<b>不</b>跳空白（那是 {@code %c}/{@code getchar} 的语义，不许变）。
     */
    default void skipWhitespace(int line) throws DsvizError {
        skipWhitespace("空白", line);
    }

    /** 同上，带「正在等什么格式」的提示（交互模式用于输入条文案）。 */
    default void skipWhitespace(String what, int line) throws DsvizError {
    }

    /** 运行结束/中止时清理（交互实现负责唤醒等待线程）。 */
    default void close() {
    }

    /** 启动配置里预填的数据：一整段文本 + 游标。 */
    final class Prefilled implements InputSource {

        private final String text;
        private int pos;

        private Prefilled(String text) {
            this.text = text == null ? "" : text;
        }

        /** {@code "input": ["1","30"]} —— 各项按空格拼成一条流。 */
        public static Prefilled ofValues(List<String> values) {
            return new Prefilled(String.join(" ", values == null ? List.of() : values));
        }

        /** {@code "inputText": "1 30 5"} —— 整段文本当作流。 */
        public static Prefilled ofText(String text) {
            return new Prefilled(text);
        }

        public boolean isEmpty() {
            return text.isBlank();
        }

        @Override
        public String next(String what, int line) {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
            if (pos >= text.length()) {
                throw DsvizError.runtime(line, 1,
                        "第 " + line + " 行：程序还需要输入（" + what + "），但预填数据已用完",
                        "在启动配置里补足 \"input\"（或 \"inputText\"），也可以改用交互模式手动输入。");
            }
            int start = pos;
            while (pos < text.length() && !Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
            return text.substring(start, pos);
        }

        @Override
        public int nextChar(int line) {
            if (pos >= text.length()) {
                return -1;                     // EOF：让 while ((c=getchar()) != EOF) 正常结束
            }
            return text.charAt(pos++);
        }

        /** 格式串空白：游标越过文本里的空白（到下一个非空白或文本尾）。 */
        @Override
        public void skipWhitespace(String what, int line) {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }
    }

    /** 引擎阻塞等 UI 输入。 */
    final class Interactive implements InputSource {

        private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        private final Deque<Character> buffer = new ArrayDeque<>();
        private volatile boolean aborted;
        private volatile boolean closed;
        private volatile Runnable onWaiting;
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

        /**
         * 「到目前为止已经产生的帧」的取数口子（由 Driver 接上）。
         *
         * <p>用途：等待输入时视图要显示"已经执行到哪儿了"，而不是一片空白（TASK-0006 §三-2）。
         * 此刻引擎线程正阻塞在 {@link #fill} 里，不会继续追加帧，所以这份快照是稳定的。
         */
        private volatile java.util.function.Supplier<java.util.List<com.dsviz.core.event.Event>>
                partialFrames;

        public void setPartialFrames(
                java.util.function.Supplier<java.util.List<com.dsviz.core.event.Event>> s) {
            this.partialFrames = s;
        }

        public java.util.List<com.dsviz.core.event.Event> partialFrames() {
            return partialFrames == null ? java.util.List.of() : partialFrames.get();
        }

        /** UI 交上来一行。 */
        public void feed(String text) {
            queue.offer(text == null ? "" : text);
        }

        /** 中止：唤醒等待方，引擎线程干净退出。 */
        public void abort() {
            aborted = true;
            queue.offer("\u0000ABORT");
        }

        /** 缓冲区空时等用户输入一行，把它塞进字符缓冲。 */
        private void fill(String what, int line) {
            pendingWhat = what;
            pendingLine = line;
            if (aborted) {
                throw DsvizError.runtime(line, 1, "已中止", null);
            }
            if (onWaiting != null) {
                onWaiting.run();
            }
            while (true) {
                try {
                    String v = queue.poll(100, TimeUnit.MILLISECONDS);
                    if (v == null) {
                        if (aborted || closed) {
                            throw DsvizError.runtime(line, 1, "已中止", null);
                        }
                        continue;
                    }
                    if ("\u0000ABORT".equals(v)) {
                        throw DsvizError.runtime(line, 1, "已中止", null);
                    }
                    // 注意：**不能**把 onWaiting 清成 null（TASK-0023 修）——
                    // 它是一次性回调的写法，第 2 次等待输入时 UI 就再也收不到通知，
                    // 输入条永远不出现，程序看起来卡死。每次 fill 都要通知。
                    for (char c : v.toCharArray()) {
                        buffer.add(c);
                    }
                    buffer.add('\n');
                    return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw DsvizError.runtime(line, 1, "已中止", null);
                }
            }
        }

        @Override
        public String next(String what, int line) {
            while (true) {
                while (!buffer.isEmpty() && Character.isWhitespace(buffer.peek())) {
                    buffer.poll();
                }
                if (buffer.isEmpty()) {
                    fill(what, line);
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                while (!buffer.isEmpty() && !Character.isWhitespace(buffer.peek())) {
                    sb.append(buffer.poll());
                }
                if (sb.length() > 0) {
                    return sb.toString();
                }
            }
        }

        @Override
        public int nextChar(int line) {
            if (buffer.isEmpty()) {
                fill("getchar()", line);
            }
            Character c = buffer.poll();
            return c == null ? -1 : c;
        }

        /**
         * 格式串空白：把缓冲里的空白丢掉；缓冲空了就等下一行输入（C 也得等到看见非空白才停）。
         * 每等一次都经 {@link #fill} 通知 UI —— 所以 {@code " %c"} 也会弹输入条。
         */
        @Override
        public void skipWhitespace(String what, int line) {
            while (true) {
                if (aborted) {
                    throw DsvizError.runtime(line, 1, "已中止", null);
                }
                while (!buffer.isEmpty() && Character.isWhitespace(buffer.peek())) {
                    buffer.poll();
                }
                if (!buffer.isEmpty()) {
                    return;                     // 下一个字符不是空白 → 空白指令结束
                }
                fill(what, line);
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
        public int nextChar(int line) {
            throw DsvizError.runtime(line, 1,
                    "第 " + line + " 行：程序要读字符（getchar），但这次运行没有提供输入数据",
                    "在「启动器 → 输入」里预填数据，或直接点「运行」用交互方式输入。");
        }

        @Override
        public String next(String what, int line) {
            throw DsvizError.runtime(line, 1,
                    "第 " + line + " 行：程序要读输入（" + what + "），但这次运行没有提供输入数据",
                    "在「启动器 → 输入」里预填数据，或直接点「运行」用交互方式输入。");
        }
    }
}

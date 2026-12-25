/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.check;

import com.dsviz.core.type.CType;

/**
 * 运行期沙箱：语句预算 / 递归深度 / 堆上限 / 墙钟时间。
 *
 * <p>它是「执行安全阀」，目的是防死循环与爆内存，不是内存优化手段
 * （录制上限见 {@code TraceRecorder}）。
 */
public final class Budget {

    public static final int MAX_STATEMENTS = 200_000;
    public static final int MAX_DEPTH = 500;
    public static final int MAX_HEAP_BYTES = 4 * 1024 * 1024;
    public static final long MAX_WALL_NANOS = 3_000_000_000L;

    private final int maxStatements;
    private final int maxDepth;
    private final int maxHeapBytes;
    private final long maxWallNanos;

    private int statements;
    private int heapBytes;
    private final long startNanos;
    /** 等用户输入（交互）期间不计入墙钟（TASK-0023）：用户打字慢不能算代码"执行超时"。 */
    private long pausedNanos;
    private long pauseStart = -1;

    public Budget() {
        this(MAX_STATEMENTS, MAX_DEPTH, MAX_HEAP_BYTES, MAX_WALL_NANOS);
    }

    public Budget(int maxStatements, int maxDepth, int maxHeapBytes, long maxWallNanos) {
        this.maxStatements = maxStatements;
        this.maxDepth = maxDepth;
        this.maxHeapBytes = maxHeapBytes;
        this.maxWallNanos = maxWallNanos;
        this.startNanos = System.nanoTime();
    }

    /** 每执行一条语句调用一次。超限即中止（抛出 RUNTIME 错误）。 */
    public void tick(int line, int col) {
        statements++;
        if (statements > maxStatements) {
            throw DsvizError.runtime(line, col,
                    "疑似死循环：已执行 " + maxStatements + " 条语句仍未结束，已强制中止",
                    "检查循环条件与终止条件是否写错；递归请确认 base case 可达。");
        }
        long now = System.nanoTime();
        long paused = pausedNanos + (pauseStart >= 0 ? now - pauseStart : 0);
        if (now - startNanos - paused > maxWallNanos) {
            throw DsvizError.runtime(line, col,
                    "执行超时（超过 " + (maxWallNanos / 1_000_000L) + " 毫秒），已强制中止",
                    "这段代码本身就在耗时，或循环次数过大；先缩小数据规模。");
        }
    }

    public void checkDepth(int depth, int line, int col) {
        if (depth > maxDepth) {
            throw DsvizError.runtime(line, col,
                    "递归层数超过 " + maxDepth + " 层，已强制中止",
                    "递归未终止（缺 base case？），或递归深度超出本工具的演示上限。");
        }
    }

    public void chargeHeap(int bytes, int line, int col) {
        heapBytes += bytes;
        if (heapBytes > maxHeapBytes) {
            throw DsvizError.runtime(line, col,
                    "内存耗尽：本次运行累计申请 " + heapBytes + " 字节，超过上限 "
                            + maxHeapBytes + " 字节（4 MB）",
                    "检查 malloc 是否写在循环里没有 free，或数组开得过大。");
        }
    }

    public int statements() {
        return statements;
    }

    public int heapBytes() {
        return heapBytes;
    }

    public long elapsedMillis() {
        long now = System.nanoTime();
        long paused = pausedNanos + (pauseStart >= 0 ? now - pauseStart : 0);
        return (now - startNanos - paused) / 1_000_000L;
    }

    /** 开始等用户输入（交互模式）：墙钟暂停计时。 */
    public void pauseWall() {
        if (pauseStart < 0) {
            pauseStart = System.nanoTime();
        }
    }

    /** 用户输入到达、继续执行：把这期间的等待时间从墙钟里扣掉。 */
    public void resumeWall() {
        if (pauseStart >= 0) {
            pausedNanos += System.nanoTime() - pauseStart;
            pauseStart = -1;
        }
    }

    /** 便于测试：把上限压到很小。 */
    public static Budget tight(int maxStatements) {
        return new Budget(maxStatements, MAX_DEPTH, MAX_HEAP_BYTES, MAX_WALL_NANOS);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 事件录制器：实现 DESIGN §10.4 的三道上限 + 同态去重。
 *
 * <ol>
 *   <li><b>同态去重</b>：与上一帧 {@code line/col/kind/blocks/vars/output} 全同 → 合并为 {@code repeat} 计数，
 *       播放器一步跳过（否则 10 次循环里有一半是「j++」这类无信息帧）。</li>
 *   <li><b>帧数上限</b> 20,000：超出则停止录制并置 {@code truncated}。</li>
 *   <li><b>单帧块数上限</b> 200：超出折叠成一行「…另有 N 块」。</li>
 *   <li><b>录制总量</b> 64 MB（按<b>实际新增内容</b>估算）：跨帧共享内容相同的不可变
 *       {@code BlockView} 快照（复用同一引用）；新块按 64B + 每格 64B 计，复用块只计 16B 引用
 *       （TASK-0026：合法长程序不再因为"每帧把同样的块重算一遍"被卡断）。</li>
 * </ol>
 */
public final class TraceRecorder implements EventSink {

    public static final int MAX_EVENTS = 20_000;
    public static final int MAX_BLOCKS_PER_FRAME = 200;
    public static final long MAX_BYTES = 64L * 1024 * 1024;

    private final List<Event> events = new ArrayList<>();
    private String lastSignature;
    private boolean truncated;
    private String truncationNote;
    private long estimatedBytes;
    private int deduped;
    /** 跨帧共享的块快照池：内容相同（record 结构等）就复用同一个不可变实例。 */
    private final java.util.HashMap<Event.BlockView, Event.BlockView> blockPool =
            new java.util.HashMap<>();
    /** 已经计过费的块实例（IdentityHashMap：按对象身份，复用块不再按内容重量）。 */
    private final java.util.IdentityHashMap<Event.BlockView, Boolean> counted =
            new java.util.IdentityHashMap<>();

    @Override
    public void emit(Event e) {
        if (truncated) {
            return;
        }
        Event folded = e;
        if (e.blocks().size() > MAX_BLOCKS_PER_FRAME) {
            int hidden = e.blocks().size() - MAX_BLOCKS_PER_FRAME;
            List<Event.BlockView> keep = new ArrayList<>(e.blocks().subList(0, MAX_BLOCKS_PER_FRAME));
            keep.add(new Event.BlockView("fold", 0, 0, List.of(),
                    "dim", "fold", "…另有 " + hidden + " 块未显示"));
            folded = new Event(e.seq(), e.line(), e.col(), e.kind(), e.frames(), e.vars(),
                    keep, e.note(), e.output(), e.stats(), e.repeat(), e.logic());
        }

        // 跨帧共享：块快照内容相同则复用同一个 BlockView（不可变 record；cells 列表也复用）
        boolean shared = false;
        if (!folded.blocks().isEmpty()) {
            List<Event.BlockView> canon = new ArrayList<>(folded.blocks().size());
            for (Event.BlockView b : folded.blocks()) {
                Event.BlockView old = blockPool.putIfAbsent(b, b);
                if (old != null) {
                    canon.add(old);
                    shared = true;
                } else {
                    canon.add(b);
                }
            }
            if (shared) {
                folded = new Event(folded.seq(), folded.line(), folded.col(), folded.kind(),
                        folded.frames(), folded.vars(), canon, folded.note(), folded.output(),
                        folded.stats(), folded.repeat(), folded.logic());
            }
        }

        String sig = signature(folded);
        if (sig.equals(lastSignature)) {
            // 同态合并：只累加 repeat，不新增帧
            Event last = events.get(events.size() - 1);
            events.set(events.size() - 1, new Event(last.seq(), last.line(), last.col(), last.kind(),
                    last.frames(), last.vars(), last.blocks(), last.note(), last.output(),
                    last.stats(), last.repeat() + 1, last.logic()));
            deduped++;
            return;
        }
        lastSignature = sig;

        if (events.size() >= MAX_EVENTS) {
            truncated = true;
            truncationNote = "演示过长，已保留前 " + MAX_EVENTS + " 步（后续 " + deduped + " 帧同态已合并）";
            return;
        }
        estimatedBytes += estimate(folded);
        if (estimatedBytes > MAX_BYTES) {
            truncated = true;
            truncationNote = "录制数据超过 64 MB，已停止录制（保留前 " + events.size() + " 步）";
            return;
        }
        events.add(folded);
    }

    /**
     * 按「实际新增内容」计费（TASK-0026）：同一不可变块快照只按内容计一次（64 + 每格 64），
     * 之后各帧对它的引用只计 16 字节指针开销；变量/说明/输出仍按帧计。
     */
    private long estimate(Event e) {
        long n = 120;
        n += (long) e.vars().size() * 96;
        for (Event.BlockView b : e.blocks()) {
            if (counted.put(b, Boolean.TRUE) == null) {
                n += 64 + (long) b.cells().size() * 64;
            } else {
                n += 16;
            }
        }
        n += (e.note() == null ? 0 : e.note().length() * 2L);
        n += (e.output() == null ? 0 : e.output().length() * 2L);
        return n;
    }

    private static String signature(Event e) {
        StringBuilder sb = new StringBuilder(256);
        sb.append(e.line()).append(':').append(e.col()).append(':').append(e.kind()).append('|');
        sb.append(e.output() == null ? "" : e.output()).append('|');
        for (Event.VarView v : e.vars()) {
            sb.append(v.name()).append('=').append(v.value()).append(v.state()).append(';');
        }
        sb.append('|');
        for (Event.BlockView b : e.blocks()) {
            sb.append(b.id()).append('@').append(b.addr()).append(b.state()).append('[');
            for (Event.CellView c : b.cells()) {
                sb.append(c.k()).append('=').append(c.v()).append(c.state()).append(',');
            }
            sb.append(']');
        }
        return sb.toString();
    }

    public List<Event> events() {
        return Collections.unmodifiableList(events);
    }

    public boolean truncated() {
        return truncated;
    }

    public String truncationNote() {
        return truncationNote;
    }

    public int deduped() {
        return deduped;
    }

    public long estimatedBytes() {
        return estimatedBytes;
    }
}

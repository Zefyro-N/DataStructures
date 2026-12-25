/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.dsviz.core.event.Event;

import java.util.Collections;
import java.util.List;

/**
 * 播放器：在一维事件流上移动游标。契约移植自 legacy {@code js/core/player.js}
 * （首/上一步/下一步/尾/拖动定位 + 按帧累加输出）。
 *
 * <p><b>输出回退</b>：{@link #outputAt(int)} 按「第 0..i 帧的 output 累加」重算，
 * 保证跳到第 3 帧时不会显示第 5 帧才打印的内容（DESIGN §7.5）。
 */
public final class Player {

    private List<Event> events = List.of();
    private int index;

    public void load(List<Event> events) {
        this.events = events == null ? List.of() : Collections.unmodifiableList(events);
        this.index = this.events.isEmpty() ? -1 : 0;
    }

    public int size() {
        return events.size();
    }

    public int index() {
        return index;
    }

    public boolean isEmpty() {
        return events.isEmpty();
    }

    public Event current() {
        return index < 0 || index >= events.size() ? null : events.get(index);
    }

    public Event at(int i) {
        return i < 0 || i >= events.size() ? null : events.get(i);
    }

    public void go(int i) {
        if (events.isEmpty()) {
            index = -1;
            return;
        }
        index = Math.max(0, Math.min(events.size() - 1, i));
    }

    public boolean next() {
        if (index >= events.size() - 1) {
            return false;
        }
        index++;
        return true;
    }

    public boolean prev() {
        if (index <= 0) {
            return false;
        }
        index--;
        return true;
    }

    public void first() {
        go(0);
    }

    public void last() {
        go(events.size() - 1);
    }

    /** 到第 i 帧为止的累计输出（回退时用它重算输出区）。 */
    public String outputAt(int i) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k <= i && k < events.size(); k++) {
            String o = events.get(k).output();
            if (o != null && !o.isEmpty()) {
                sb.append(o);
            }
        }
        return sb.toString();
    }

    public String output() {
        return outputAt(index);
    }
}

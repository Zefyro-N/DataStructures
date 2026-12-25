/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.event;

/** 事件消费端。引擎只认这个接口，不知道有 UI。 */
@FunctionalInterface
public interface EventSink {

    void emit(Event event);

    /** 丢弃所有事件的实现。 */
    static EventSink discarding() {
        return e -> {
        };
    }
}

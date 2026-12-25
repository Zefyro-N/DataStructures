/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.driver.Driver;
import com.dsviz.core.event.Event;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 测试公用小工具：跑代码、取帧、找块/单元格。 */
public final class T {

    private T() {
    }

    public static Driver.RunResult run(String code) {
        Driver.RunResult r = Driver.run(code, true, com.dsviz.core.driver.LaunchConfig.none());
        if (r.error() != null) {
            throw new AssertionError("编译/运行失败：" + r.error().format());
        }
        return r;
    }

    /** 不抛异常地跑：用于「预期会报错」的边界用例。 */
    public static Driver.RunResult raw(String code) {
        return Driver.run(code, true, com.dsviz.core.driver.LaunchConfig.none());
    }

    public static Driver.RunResult run(String code, String json) {
        return Driver.run(code, true, com.dsviz.core.driver.LaunchConfig.parse(json));
    }

    public static Driver.RunResult ok(String code, String json) {
        Driver.RunResult r = run(code, json);
        if (r.error() != null) {
            throw new AssertionError("期望成功但失败：" + r.error().format());
        }
        return r;
    }

    /** 找第一个满足条件的帧。 */
    public static Event find(List<Event> events, java.util.function.Predicate<Event> p) {
        for (Event e : events) {
            if (p.test(e)) {
                return e;
            }
        }
        return null;
    }

    /**
     * 读取某帧里某个块某个字段的值。
     *
     * <p>P2 起单元格键采用路径式命名（{@code elem[2]}、{@code elem[1][2]}、{@code vertices[4].firstarc}），
     * 因此先按 {@code field[index]} 精确查；若没命中再退回旧语义（同名 cell 的第 index 个）。
     */
    public static Integer cellInt(Event e, String blockTag, String field, int index) {
        String pathKey = field + "[" + index + "]";
        for (Event.BlockView b : e.blocks()) {
            if (blockTag != null && !blockTag.equals(b.tag())) {
                continue;
            }
            for (Event.CellView c : b.cells()) {
                if (c.k().equals(pathKey)) {
                    return parse(c.v());
                }
            }
        }
        for (Event.BlockView b : e.blocks()) {
            if (blockTag != null && !blockTag.equals(b.tag())) {
                continue;
            }
            int seen = 0;
            for (Event.CellView c : b.cells()) {
                if (c.k().equals(field)) {
                    if (seen == index) {
                        return parse(c.v());
                    }
                    seen++;
                }
            }
        }
        return null;
    }

    private static Integer parse(String v) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static Event.VarView var(Event e, String name) {
        for (Event.VarView v : e.vars()) {
            if (v.name().equals(name)) {
                return v;
            }
        }
        return null;
    }

    public static void assertOk(Driver.RunResult r) {
        assertNull(r.error(), () -> "期望无错，实际：" + (r.error() == null ? "" : r.error().format()));
        assertNotNull(r.events());
    }
}

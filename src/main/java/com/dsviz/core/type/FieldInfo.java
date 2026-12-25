/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.type;

/** 结构体字段：名字 + 类型 + 偏移。 */
public final class FieldInfo {

    public final String name;
    public final CType type;
    public int offset;

    public FieldInfo(String name, CType type, int offset) {
        this.name = name;
        this.type = type;
        this.offset = offset;
    }
}

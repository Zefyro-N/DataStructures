/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.type;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 结构体定义（含真实布局）。
 *
 * <p>布局规则：字段按<b>声明顺序</b>依次放置，每个字段的偏移向上对齐到自身对齐数；
 * 结构体总大小为最大对齐数的整数倍（DESIGN §9.2）。
 */
public final class StructDef {

    public final String tag;
    public final Map<String, FieldInfo> fields = new LinkedHashMap<>();
    public String alias;
    public int size;
    public int align = 1;
    public boolean complete;

    public StructDef(String tag) {
        this.tag = tag;
    }

    public void addField(String name, CType type) {
        fields.put(name, new FieldInfo(name, type, 0));
    }

    /**
     * 计算布局。允许结构体自引用（{@code struct LNode *next}），
     * 因为解析阶段已经能拿到 {@code StructDef} 本体，此时 size 还是 0，
     * 但指针大小与目标类型无关，因此不影响布局。
     */
    public void complete() {
        int offset = 0;
        int maxAlign = 1;
        for (FieldInfo f : fields.values()) {
            int a = Math.max(1, f.type.align());
            offset = CType.alignUp(offset, a);
            f.offset = offset;
            offset += f.type.size();
            maxAlign = Math.max(maxAlign, a);
        }
        this.align = maxAlign;
        this.size = CType.alignUp(offset, maxAlign);
        this.complete = true;
    }

    public String displayName() {
        return alias != null ? alias : ("struct " + tag);
    }

    public String fieldList() {
        return String.join(", ", fields.keySet());
    }
}

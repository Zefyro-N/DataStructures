/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.check.Budget;
import com.dsviz.core.type.CType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 模拟堆分配器（PROJECT.md §5 约定 5）。
 *
 * <p>策略：<b>首次适配 + 8 字节对齐 + 基址 {@value #HEAP_BASE_HEX} + 固定种子</b>。
 *
 * <p>为什么要"故意留下空隙"：真实 malloc 为了复用会尽量挤在一起，但教学需要让学生
 * <b>看见</b>「链表的两个逻辑相邻结点在物理上相隔多远」。因此每次分配之后，
 * 用一个<b>固定种子</b>的伪随机数插入 0/8/16 字节的空隙 —— 地址序列每次运行完全一致
 * （课堂上可以重复讲解），而块与块之间会留下真实的"空闲"字节。
 */
public final class Allocator {

    public static final String HEAP_BASE_HEX = "0x0F80";

    private static final class FreeBlock {
        int addr;
        int size;

        FreeBlock(int addr, int size) {
            this.addr = addr;
            this.size = size;
        }
    }

    private final List<FreeBlock> free = new ArrayList<>();
    private final Random rng = new Random(12345L);
    private int next = Mem.HEAP_BASE;

    /** 分配 {@code size} 字节（向上对齐 8），返回起始地址。 */
    public int malloc(Mem mem, Budget budget, int size, CType type, String tag, int line, int col) {
        int need = CType.alignUp(Math.max(1, size), 8);
        budget.chargeHeap(need, line, col);

        // 首次适配
        for (int i = 0; i < free.size(); i++) {
            FreeBlock f = free.get(i);
            if (f.size >= need) {
                int addr = f.addr;
                if (f.size == need) {
                    free.remove(i);
                } else {
                    f.addr += need;
                    f.size -= need;
                }
                mem.create(addr, size, type, tag);
                return addr;
            }
        }

        int addr = CType.alignUp(next, 8);
        mem.create(addr, size, type, tag);
        // 固定种子的"故意空隙"：0 / 8 / 16 字节
        int gap = rng.nextInt(3) * 8;
        next = addr + need + gap;
        return addr;
    }

    /** 尝试免费回收一块空间（教材里的 free）。 */
    public void free(int addr, int size) {
        if (addr <= 0) {
            return;
        }
        free.add(new FreeBlock(addr, CType.alignUp(Math.max(1, size), 8)));
        free.sort((a, b) -> Integer.compare(a.addr, b.addr));
    }

    public int nextAddress() {
        return next;
    }
}

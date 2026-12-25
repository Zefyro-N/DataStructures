/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.type.CType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 模拟内存：按<b>真实字节地址</b>存放所有对象（全局变量 / 栈上局部变量 / 堆对象）。
 *
 * <p>三个地址区（PROJECT.md §5，答辩要能讲清）：
 * <ul>
 *   <li>全局数据区 {@code 0x0100} 向上（容量上限到 {@code 0x0F00}）</li>
 *   <li>堆 {@code 0x0F80} 向上（{@link Allocator} 分配）</li>
 *   <li>栈 {@code 0x7FFD00} 向下</li>
 * </ul>
 * 这些都是<b>本工具自建的地址</b>，不来自 JVM —— 只有这样才能让「一个结点 12 字节」看得懂。
 */
public final class Mem {

    public static final int GLOBAL_BASE = 0x0100;
    public static final int GLOBAL_LIMIT = 0x0F00;
    public static final int HEAP_BASE = 0x0F80;
    public static final int STACK_BASE = 0x7FFD00;
    public static final int STACK_LIMIT = 0x7FFD00 - 0x10000;

    /** 一块内存。{@code data} 是真实字节。 */
    public static final class Block {
        public final int addr;
        public int size;
        public final byte[] data;
        public CType type;      // malloc 出来的块可由强转目标「补上」真实类型（见 Interpreter 的 Cast 分支）
        public final String tag;
        /**
         * 这块内存里装了几个「元素」（TASK-0012 §二-1）。
         *
         * <p>默认 1；当 {@code malloc(n * sizeof(结构体))} 且 {@code n >= 2} 时由 Cast/赋值路径
         * 补成 n —— 这样内存视图能<b>逐元素</b>展开，逻辑推断也能按下标连边（哈夫曼的 HT 就是这种）。
         */
        public int count = 1;
        public boolean alive = true;

        Block(int addr, int size, CType type, String tag) {
            this.addr = addr;
            this.size = size;
            this.data = new byte[size];
            this.type = type;
            this.tag = tag;
        }

        public int end() {
            return addr + size;
        }

        @Override
        public String toString() {
            return String.format("Block@0x%04X[%d]%s", addr, size, tag == null ? "" : " " + tag);
        }
    }

    private final TreeMap<Integer, Block> blocks = new TreeMap<>();
    private int globalNext = GLOBAL_BASE;
    private int stackNext = STACK_BASE;

    /**
     * 函数指针单元格「指向哪个函数」——内存里只存了 4 字节地址位（这里是 0），
     * 名字必须另外记着，否则 {@code visit(...)} 这种调用无法知道调谁。
     */
    private final java.util.Map<Integer, String> funcNames = new java.util.HashMap<>();

    // ---- 本帧的读/写痕迹（BARS 的“比较中/交换中”色就从这里来，是执行事实不是猜测）----

    private final java.util.Set<Integer> reads = new java.util.LinkedHashSet<>();
    private final java.util.Set<Integer> writes = new java.util.LinkedHashSet<>();
    private boolean marking = true;
    /** 写进数组元素的次数（排序的“移动次数”）。 */
    public int arrayWrites = 0;

    /** 每个地址累计被写的次数（跨帧；距离矩阵判据用）。 */
    private final java.util.Map<Integer, Integer> writeCounts = new java.util.HashMap<>();

    /** 临时关掉痕迹记录：渲染快照时会大量读单元格，那不是程序行为。 */
    public void setMarking(boolean on) {
        this.marking = on;
    }

    public void noteRead(int addr) {
        if (marking) {
            reads.add(addr);
        }
    }

    public void noteWrite(int addr) {
        if (marking) {
            writes.add(addr);
            writeCounts.merge(addr, 1, Integer::sum);
        }
    }

    /**
     * 某个地址<b>累计</b>被写过多少次（跨帧、含当前帧）。
     *
     * <p>用途：区分"真邻接矩阵"（写完一次就不动）与"距离矩阵"（Floyd 的 D 会被反复更新）
     * ——TASK-0012 §二-3 的判据就是"数值在同一示例的不同帧之间发生变化"。
     */
    public int writeCount(int addr) {
        return writeCounts.getOrDefault(addr, 0);
    }

    /** 取走本帧的读/写痕迹并清空。 */
    public Set<Integer> takeMarks(boolean writeSide) {
        Set<Integer> src = writeSide ? writes : reads;
        Set<Integer> copy = new java.util.LinkedHashSet<>(src);
        src.clear();
        return copy;
    }

    public void markArrayWrite() {
        if (marking) {
            arrayWrites++;
        }
    }

    /** 该地址所在的块（用于判断“是不是数组元素”）。 */
    public Block blockOf(int addr) {
        Block b = null;
        for (Block cur : blocks.values()) {
            if (addr >= cur.addr && addr < cur.addr + cur.size) {
                b = cur;
            } else if (cur.addr > addr) {
                break;
            }
        }
        return b;
    }

    /** 记住某个 4 字节单元里存的是哪个函数（值为 null 表示清除）。 */
    public void setFuncName(int addr, String name) {
        if (name == null) {
            funcNames.remove(addr);
        } else {
            funcNames.put(addr, name);
        }
    }

    /** 该单元里存的函数名；不是函数指针则为 null。 */
    public String funcNameAt(int addr) {
        return funcNames.get(addr);
    }

    public Block create(int addr, int size, CType type, String tag) {
        int s = Math.max(1, size);
        Block b = new Block(addr, s, type, tag);
        blocks.put(addr, b);
        return b;
    }

    /** 在全局数据区顺序分配。 */
    public Block allocGlobal(int size, CType type, String tag) {
        int addr = globalNext;
        if (addr + size > GLOBAL_LIMIT) {
            throw new IllegalStateException("全局数据区已满（超过 0x0F00），请减少全局数组规模");
        }
        globalNext = CType.alignUp(addr + size, 4);
        return create(addr, size, type, tag);
    }

    /** 在栈区向下分配。 */
    /**
     * 在栈区分配（向下生长）。
     *
     * <p><b>必须把大小先对齐再减</b>：以前把 {@code stackNext - size} 向上对齐，
     * 于是 {@code char ch}（1 字节）会落到上一个变量（如 {@code BinTree *p}，4 字节）的同一地址，
     * 把它的块覆盖掉 —— 表现是「p 明明是 malloc 出来的，读出来却是 NULL」。
     * 这个坑在真实作业里极易触发（{@code BinTree *p; char ch;} 这种声明顺序）。
     */
    public Block allocStack(int size, CType type, String tag) {
        int need = CType.alignUp(Math.max(1, size), 4);
        int addr = stackNext - need;
        if (addr < STACK_LIMIT) {
            throw new IllegalStateException("栈区已满（递归太深或局部变量过大）");
        }
        stackNext = addr;
        return create(addr, size, type, tag);
    }

    public void restoreStack(int mark) {
        stackNext = mark;
        // 栈向下生长：属于被调帧的块地址 < mark；归属调用者的块地址 >= mark，必须保留。
        List<Integer> drop = new ArrayList<>();
        for (Map.Entry<Integer, Block> e : blocks.entrySet()) {
            int addr = e.getKey();
            if (addr < mark && addr >= STACK_LIMIT && addr < STACK_BASE) {
                drop.add(addr);
            }
        }
        for (Integer k : drop) {
            blocks.remove(k);
        }
    }

    public int stackMark() {
        return stackNext;
    }

    /** 找到包含该地址的块（不检查偏移是否在语义范围内）。 */
    public Block find(int addr) {
        Map.Entry<Integer, Block> e = blocks.floorEntry(addr);
        if (e == null) {
            return null;
        }
        Block b = e.getValue();
        return addr < b.end() ? b : null;
    }

    public int indexIn(Block b, int addr) {
        return addr - b.addr;
    }

    public Collection<Block> blocks() {
        return blocks.values();
    }

    public void free(int addr) {
        Block b = blocks.get(addr);
        if (b != null) {
            b.alive = false;
            blocks.remove(addr);
        }
    }

    // ---------------- 读写 ----------------

    private Block need(int addr, int width) {
        Block b = find(addr);
        if (b == null || addr + width > b.end()) {
            return null;
        }
        return b;
    }

    public int readInt(int addr) {
        Block b = need(addr, 4);
        if (b == null) {
            return 0;
        }
        int i = addr - b.addr;
        return (b.data[i] & 0xFF)
                | ((b.data[i + 1] & 0xFF) << 8)
                | ((b.data[i + 2] & 0xFF) << 16)
                | ((b.data[i + 3] & 0xFF) << 24);
    }

    public void writeInt(int addr, int v) {
        Block b = need(addr, 4);
        if (b == null) {
            return;
        }
        int i = addr - b.addr;
        b.data[i] = (byte) v;
        b.data[i + 1] = (byte) (v >>> 8);
        b.data[i + 2] = (byte) (v >>> 16);
        b.data[i + 3] = (byte) (v >>> 24);
    }

    public byte readByte(int addr) {
        Block b = need(addr, 1);
        return b == null ? 0 : b.data[addr - b.addr];
    }

    public void writeByte(int addr, byte v) {
        Block b = need(addr, 1);
        if (b != null) {
            b.data[addr - b.addr] = v;
        }
    }

    public double readDouble(int addr) {
        Block b = need(addr, 8);
        if (b == null) {
            return 0;
        }
        int i = addr - b.addr;
        long bits = 0;
        for (int k = 7; k >= 0; k--) {
            bits = (bits << 8) | (b.data[i + k] & 0xFFL);
        }
        return Double.longBitsToDouble(bits);
    }

    public void writeDouble(int addr, double v) {
        Block b = need(addr, 8);
        if (b == null) {
            return;
        }
        long bits = Double.doubleToRawLongBits(v);
        int i = addr - b.addr;
        for (int k = 0; k < 8; k++) {
            b.data[i + k] = (byte) (bits >>> (8 * k));
        }
    }

    /** 结构体/数组按字节拷贝（C 的聚合赋值语义）。 */
    public void writeBytes(int addr, byte[] src, int len) {
        Block b = need(addr, len);
        if (b == null) {
            return;
        }
        System.arraycopy(src, 0, b.data, addr - b.addr, Math.min(len, b.size - (addr - b.addr)));
    }

    public byte[] readBytes(int addr, int len) {
        Block b = need(addr, len);
        if (b == null) {
            return new byte[len];
        }
        byte[] out = new byte[len];
        System.arraycopy(b.data, addr - b.addr, out, 0, len);
        return out;
    }
}

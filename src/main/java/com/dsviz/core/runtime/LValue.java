/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.runtime;

import com.dsviz.core.type.CType;

/**
 * <b>左值</b>抽象 —— 全项目最关键的一层（DESIGN §17 列为高风险）。
 *
 * <p>赋值、{@code ++/--}、{@code ->}、{@code []}、引用参数 {@code &L} 都必须落到同一个 LValue 上，
 * 否则 {@code *S.top++ = e} 这种写法会因为"先自增还是先解引用"的顺序差异，
 * 让画出来的地址整体错一位 —— 而这种错误在界面上<b>看不出来</b>。
 */
public interface LValue {

    CType type();

    Value get();

    void set(Value v);

    /** 该左值所在的字节地址（引用别名返回目标地址）。 */
    int addr();

    /** 是否是引用别名（{@code &L} 形参）。 */
    boolean isRef();

    /** 真正的内存左值（Cell = 一块模拟内存里的存储单元）。 */
    final class Cell implements LValue {
        private final Mem mem;
        private final int addr;
        private final CType type;

        public Cell(Mem mem, int addr, CType type) {
            this.mem = mem;
            this.addr = addr;
            this.type = type;
        }

        @Override
        public CType type() {
            return type;
        }

        @Override
        public Value get() {
            mem.noteRead(addr);
            if (type instanceof CType.Struct || type instanceof CType.Arr) {
                return Value.ofAggregate(type, addr);
            }
            if (type == CType.DOUBLE || type == CType.FLOAT) {
                return Value.ofDouble(mem.readDouble(addr));
            }
            if (type == CType.CHAR) {
                return Value.ofChar(mem.readByte(addr));
            }
            if (type instanceof CType.Ptr || type instanceof CType.Ref) {
                String fn = mem.funcNameAt(addr);
                Value pv = Value.ofPtr(type.pointee(), mem.readInt(addr)).asType(type);
                return fn == null ? pv : Value.ofFunc(type, fn);
            }
            return Value.ofInt(mem.readInt(addr));
        }

        @Override
        public void set(Value v) {
            mem.noteWrite(addr);
            Mem.Block host = mem.blockOf(addr);
            if (host != null && host.type instanceof CType.Arr) {
                mem.markArrayWrite();          // 写到了数组元素：算一次“移动”
            }
            if (type instanceof CType.Struct || type instanceof CType.Arr) {
                // 聚合赋值 = 按字节拷贝
                int srcAddr = (int) v.bits;
                mem.writeBytes(addr, mem.readBytes(srcAddr, Math.min(type.size(), v.type.size())),
                        Math.min(type.size(), v.type.size()));
                return;
            }
            if (type == CType.DOUBLE || type == CType.FLOAT) {
                mem.writeDouble(addr, v.asDouble());
                return;
            }
            if (type == CType.CHAR) {
                mem.writeByte(addr, (byte) v.asInt());
                return;
            }
            mem.writeInt(addr, v.asInt());
            mem.setFuncName(addr, v.funcRef);   // 函数指针的「指向谁」要另外记着
        }

        @Override
        public int addr() {
            return addr;
        }

        @Override
        public boolean isRef() {
            return false;
        }
    }

    /** 引用别名：教材方言 {@code SqList &L} 的形参。读写直接穿透到调用者的那块内存。 */
    final class Alias implements LValue {
        private final LValue target;

        public Alias(LValue target) {
            this.target = target;
        }

        public LValue target() {
            return target;
        }

        @Override
        public CType type() {
            return target.type();
        }

        @Override
        public Value get() {
            return target.get();
        }

        @Override
        public void set(Value v) {
            target.set(v);
        }

        @Override
        public int addr() {
            return target.addr();
        }

        @Override
        public boolean isRef() {
            return true;
        }
    }
}

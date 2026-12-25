/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.type.CType;

/**
 * 运行时值。
 *
 * <p>统一存放：整数/字符/指针用 {@code bits}（32 位回绕语义）；{@code double} 用 IEEE 位模式；
 * 结构体/数组的值就是它在模拟内存里的<b>起始地址</b>；函数引用用 {@code funcRef} 记名字。
 */
public final class Value {

    public final CType type;
    public final long bits;
    public final String funcRef;

    private Value(CType type, long bits, String funcRef) {
        this.type = type;
        this.bits = bits;
        this.funcRef = funcRef;
    }

    public static Value ofInt(int v) {
        return new Value(CType.INT, v, null);
    }

    public static Value ofChar(int v) {
        return new Value(CType.CHAR, (byte) v, null);
    }

    public static Value ofDouble(double v) {
        return new Value(CType.DOUBLE, Double.doubleToRawLongBits(v), null);
    }

    public static Value ofPtr(CType pointeeType, int addr) {
        return new Value(new CType.Ptr(pointeeType), addr, null);
    }

    public static Value ofAggregate(CType type, int addr) {
        return new Value(type, addr, null);
    }

    public static Value ofFunc(CType type, String name) {
        return new Value(type, 0, name);
    }

    public static Value zero(CType t) {
        if (t == CType.DOUBLE || t == CType.FLOAT) {
            return ofDouble(0);
        }
        if (t == CType.CHAR) {
            return ofChar(0);
        }
        if (t instanceof CType.Ptr || t instanceof CType.Ref) {
            return new Value(t instanceof CType.Ref r ? r.base : t, 0, null).asType(t);
        }
        if (t instanceof CType.Func) {
            return ofFunc(t, null);
        }
        return ofInt(0);
    }

    /** 只改静态类型（不做数值转换）。 */
    public Value asType(CType t) {
        return new Value(t, bits, funcRef);
    }

    public int asInt() {
        return (int) bits;
    }

    public double asDouble() {
        if (type == CType.DOUBLE || type == CType.FLOAT) {
            return Double.longBitsToDouble(bits);
        }
        return (int) bits;
    }

    public boolean truthy() {
        if (type == CType.DOUBLE || type == CType.FLOAT) {
            return asDouble() != 0;
        }
        return bits != 0;
    }

    public boolean isFuncRef() {
        return funcRef != null;
    }

    public boolean isNullPtr() {
        return (type instanceof CType.Ptr) && bits == 0;
    }

    public DsvizError err(int line, int col, String what) {
        return DsvizError.runtime(line, col, what, null);
    }

    @Override
    public String toString() {
        if (funcRef != null) {
            return "'" + funcRef + "'()";
        }
        if (type instanceof CType.Struct || type instanceof CType.Arr) {
            return String.format("0x%04X", (int) bits);
        }
        if (type instanceof CType.Ptr) {
            return ((int) bits) == 0 ? "NULL" : String.format("0x%04X", (int) bits);
        }
        if (type == CType.DOUBLE || type == CType.FLOAT) {
            return String.valueOf(asDouble());
        }
        if (type == CType.CHAR) {
            int c = (int) bits;
            return (c >= 32 && c < 127) ? ("'" + (char) c + "'(" + c + ")") : String.valueOf(c);
        }
        return String.valueOf((int) bits);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.type;

import java.util.List;

/**
 * C 类型模型（教学子集）。
 *
 * <p><b>实现约定</b>（PROJECT.md §5）：指针 4 字节、{@code int}/{@code float} 4 字节、
 * {@code char} 1 字节且有符号、{@code double} 8 字节；结构体自然对齐。
 */
public abstract class CType {

    public static final int PTR_SIZE = 4;

    public static final CType INT = new Prim("int", 4, 4);
    public static final CType CHAR = new Prim("char", 1, 1);
    public static final CType DOUBLE = new Prim("double", 8, 8);
    public static final CType FLOAT = new Prim("float", 4, 4);
    public static final CType VOID = new Prim("void", 0, 1);

    public abstract int size();

    public abstract int align();

    /** 用于事件与界面显示的类型名，如 {@code LNode *}、{@code SqList}。 */
    public abstract String display();

    public boolean isVoid() {
        return this == VOID;
    }

    public boolean isNumeric() {
        return this == INT || this == CHAR || this == DOUBLE || this == FLOAT;
    }

    public boolean isInteger() {
        return this == INT || this == CHAR;
    }

    public boolean isPointer() {
        return this instanceof Ptr || this instanceof Ref;
    }

    /** 指针/引用的目标类型；非指针返回 null。 */
    public CType pointee() {
        if (this instanceof Ptr p) {
            return p.base;
        }
        if (this instanceof Ref r) {
            return r.base;
        }
        return null;
    }

    public static int alignUp(int offset, int align) {
        if (align <= 1) {
            return offset;
        }
        int rem = offset % align;
        return rem == 0 ? offset : offset + (align - rem);
    }

    // ---------------- 具体类型 ----------------

    public static final class Prim extends CType {
        private final String name;
        private final int size;
        private final int align;

        public Prim(String name, int size, int align) {
            this.name = name;
            this.size = size;
            this.align = align;
        }

        @Override
        public int size() {
            return size;
        }

        @Override
        public int align() {
            return align;
        }

        @Override
        public String display() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public static final class Ptr extends CType {
        public final CType base;

        public Ptr(CType base) {
            this.base = base;
        }

        @Override
        public int size() {
            return PTR_SIZE;
        }

        @Override
        public int align() {
            return PTR_SIZE;
        }

        @Override
        public String display() {
            return base.display() + " *";
        }

        @Override
        public String toString() {
            return display();
        }
    }

    /** C++ 教材方言里的引用参数（{@code SqList &L}）。只在形参上出现。 */
    public static final class Ref extends CType {
        public final CType base;

        public Ref(CType base) {
            this.base = base;
        }

        @Override
        public int size() {
            return PTR_SIZE;
        }

        @Override
        public int align() {
            return PTR_SIZE;
        }

        @Override
        public String display() {
            return base.display() + " &";
        }

        @Override
        public String toString() {
            return display();
        }
    }

    public static final class Arr extends CType {
        public final CType elem;
        public final int len;

        public Arr(CType elem, int len) {
            this.elem = elem;
            this.len = len;
        }

        @Override
        public int size() {
            return elem.size() * len;
        }

        @Override
        public int align() {
            return elem.align();
        }

        @Override
        public String display() {
            return elem.display() + "[" + len + "]";
        }

        @Override
        public String toString() {
            return display();
        }
    }

    public static final class Struct extends CType {
        public final StructDef def;

        public Struct(String tag, int line, int col) {
            this.def = new StructDef(tag);
        }

        public Struct(StructDef def) {
            this.def = def;
        }

        @Override
        public int size() {
            return def.size;
        }

        @Override
        public int align() {
            return def.align;
        }

        @Override
        public String display() {
            return def.displayName();
        }

        @Override
        public String toString() {
            return "struct " + def.tag;
        }
    }

    /** 函数类型（也用于「窄支持」的函数指针形参与全局函数指针变量）。 */
    public static final class Func extends CType {
        public final CType ret;
        public final List<CType> params;
        public final boolean variadic;

        public Func(CType ret, List<CType> params, boolean variadic) {
            this.ret = ret;
            this.params = List.copyOf(params);
            this.variadic = variadic;
        }

        @Override
        public int size() {
            return PTR_SIZE;
        }

        @Override
        public int align() {
            return PTR_SIZE;
        }

        @Override
        public String display() {
            StringBuilder sb = new StringBuilder();
            sb.append(ret.display()).append(" (*)(");
            for (int i = 0; i < params.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(params.get(i).display());
            }
            if (variadic) {
                sb.append(params.isEmpty() ? "..." : ", ...");
            }
            return sb.append(')').toString();
        }

        @Override
        public String toString() {
            return display();
        }
    }
}

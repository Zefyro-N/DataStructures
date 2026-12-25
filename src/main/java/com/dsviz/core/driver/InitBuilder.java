/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.driver;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.runtime.Interpreter;
import com.dsviz.core.runtime.LValue;
import com.dsviz.core.runtime.Mem;
import com.dsviz.core.runtime.Value;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.FieldInfo;
import com.dsviz.core.type.StructDef;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动配置里的"初始结构构造"：全部通过 {@link Interpreter#allocateHeapObject} 在模拟堆上
 * <b>真实分配</b>，因此视图看到的地址就是 Allocator 给的那一个（DESIGN §7.2 契约 1）。
 *
 * <p>支持的 {@code init}：
 * <table>
 *   <tr><th>init</th><th>适用类型</th><th>params</th></tr>
 *   <tr><td>seq</td><td>SqList 类结构体</td><td>elem / length</td></tr>
 *   <tr><td>seqstack</td><td>SqStack(base/top/stacksize)</td><td>elem</td></tr>
 *   <tr><td>cirqueue</td><td>SqQueue(base/front/rear)</td><td>elem / capacity</td></tr>
 *   <tr><td>linklist</td><td>LNode* （带头结点）</td><td>elem</td></tr>
 *   <tr><td>dulist</td><td>DuLNode* （带头结点）</td><td>elem</td></tr>
 *   <tr><td>bitree</td><td>BiTNode* （层序数组，null 表示空位）</td><td>elem</td></tr>
 *   <tr><td>mgraph</td><td>AMGraph(vexs/arcs)</td><td>n / edges</td></tr>
 *   <tr><td>adjlist</td><td>ALGraph(vertices)</td><td>n / edges</td></tr>
 *   <tr><td>int / array</td><td>标量 / 一维数组</td><td>value / elem</td></tr>
 * </table>
 */
final class InitBuilder {

    private final Interpreter interp;
    private final Mem mem;

    private InitBuilder(Interpreter interp) {
        this.interp = interp;
        this.mem = interp.mem();
    }

    static Value build(Interpreter interp, CType type, JsonNode node, String name) {
        return new InitBuilder(interp).make(type, node, name);
    }

    private Value make(CType type, JsonNode node, String name) {
        String init = initOf(node);
        if (type instanceof CType.Struct st) {
            return buildStruct(st, init, node, name);
        }
        if (type instanceof CType.Arr arr) {
            LValue lv = interp.allocateHeapObject(arr, "init:array");
            fillSimpleArray(lv.addr(), arr, params(node).path("elem"));
            return Value.ofAggregate(arr, lv.addr());
        }
        if (type instanceof CType.Ptr p) {
            return buildPtr(p, init, node, name);
        }
        return scalar(type, node, name);
    }

    private String initOf(JsonNode node) {
        if (node == null || !node.isObject()) {
            return "";
        }
        return node.path("init").asText("");
    }

    private JsonNode params(JsonNode node) {
        return node == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance()
                : node.path("params");
    }

    // ============================ 结构体 ============================

    private Value buildStruct(CType.Struct st, String init, JsonNode node, String name) {
        LValue lv = interp.allocateHeapObject(st, "init:" + st.display());
        int base = lv.addr();
        switch (init) {
            case "seqstack" -> fillSeqStack(st, base, node);
            case "cirqueue" -> fillCirQueue(st, base, node);
            case "mgraph" -> fillMatrixGraph(st, base, node);
            case "adjlist" -> fillAdjGraph(st, base, node);
            case "linkqueue" -> fillLinkQueue(st, base, node);
            case "seq", "struct" -> fillSeqLike(st, base, node);
            default -> {
                // 没有 init 提示：能填 elem/length 就填
                fillSeqLike(st, base, node);
            }
        }
        return Value.ofAggregate(st, base);
    }

    /** 顺序表 / 栈（elem[] + length|top） */
    private void fillSeqLike(CType.Struct st, int base, JsonNode node) {
        FieldInfo elemF = field(st, "elem");
        if (elemF == null) {
            elemF = field(st, "data");
        }
        JsonNode params = params(node);
        if (elemF != null && elemF.type instanceof CType.Arr arr && params.has("elem")) {
            fillSimpleArray(base + elemF.offset, arr, params.path("elem"));
        }
        FieldInfo lenF = field(st, "length");
        if (lenF != null) {
            int len = params.has("length") ? params.path("length").asInt() : params.path("elem").size();
            mem.writeInt(base + lenF.offset, len);
        }
    }

    /** 顺序栈：base 指向一块真实 malloc 出来的数组，top = base + n*4 */
    private void fillSeqStack(CType.Struct st, int base, JsonNode node) {
        JsonNode params = params(node);
        int cap = Math.max(4, params.path("capacity").asInt(8));
        int n = params.path("elem").size();
        int arrAddr = interp.allocateHeapObject(new CType.Arr(CType.INT, cap), "stack-base").addr();
        int i = 0;
        for (JsonNode e : params.path("elem")) {
            if (i >= cap) {
                break;
            }
            mem.writeInt(arrAddr + i * 4, asInt(e));
            i++;
        }
        FieldInfo baseF = field(st, "base");
        FieldInfo topF = field(st, "top");
        FieldInfo sizeF = field(st, "stacksize");
        if (baseF != null) {
            mem.writeInt(base + baseF.offset, arrAddr);
        }
        if (topF != null) {
            mem.writeInt(base + topF.offset, arrAddr + n * 4);
        }
        if (sizeF != null) {
            mem.writeInt(base + sizeF.offset, cap);
        }
    }

    /** 循环队列：base 指向容量数组，front/rear 为下标 */
    private void fillCirQueue(CType.Struct st, int base, JsonNode node) {
        JsonNode params = params(node);
        int cap = Math.max(4, params.path("capacity").asInt(8));
        int arrAddr = interp.allocateHeapObject(new CType.Arr(CType.INT, cap), "queue-base").addr();
        int i = 0;
        for (JsonNode e : params.path("elem")) {
            if (i >= cap) {
                break;
            }
            mem.writeInt(arrAddr + i * 4, asInt(e));
            i++;
        }
        FieldInfo baseF = field(st, "base");
        FieldInfo frontF = field(st, "front");
        FieldInfo rearF = field(st, "rear");
        if (baseF != null) {
            mem.writeInt(base + baseF.offset, arrAddr);
        }
        if (frontF != null) {
            mem.writeInt(base + frontF.offset, 0);
        }
        if (rearF != null) {
            mem.writeInt(base + rearF.offset, i % cap);
        }
    }

    /** 链队列：front / rear 都指向 malloc 出来的头结点。 */
    private void fillLinkQueue(CType.Struct st, int base, JsonNode node) {
        JsonNode params = params(node);
        FieldInfo frontF = field(st, "front");
        FieldInfo rearF = field(st, "rear");
        CType nodeType = frontF != null ? frontF.type.pointee() : null;
        if (nodeType == null) {
            return;
        }
        LValue head = interp.allocateHeapObject(nodeType, "QNode-head");
        LValue tail = head;
        if (nodeType instanceof CType.Struct nst) {
            FieldInfo dataF = field(nst, "data");
            FieldInfo nextF = field(nst, "next");
            for (JsonNode v : params.path("elem")) {
                LValue q = interp.allocateHeapObject(nodeType, "QNode");
                if (dataF != null) {
                    writeScalar(q.addr() + dataF.offset, dataF.type, asInt(v));
                }
                if (nextF != null) {
                    mem.writeInt(tail.addr() + nextF.offset, q.addr());
                }
                tail = q;
            }
        }
        if (frontF != null) {
            mem.writeInt(base + frontF.offset, head.addr());
        }
        if (rearF != null) {
            mem.writeInt(base + rearF.offset, tail.addr());
        }
    }

    /** 邻接矩阵：vexs[i] = 'A'+i，arcs[i][j] = 1 */
    private void fillMatrixGraph(CType.Struct st, int base, JsonNode node) {
        JsonNode params = params(node);
        int n = params.path("n").asInt(5);
        FieldInfo vexs = field(st, "vexs");
        FieldInfo arcs = field(st, "arcs");
        if (vexs != null && vexs.type instanceof CType.Arr va) {
            for (int i = 0; i < Math.min(n, va.len); i++) {
                writeScalar(base + vexs.offset + i * va.elem.size(), va.elem, (int) ('A' + i));
            }
        }
        if (arcs != null && arcs.type instanceof CType.Arr rows && rows.elem instanceof CType.Arr cols) {
            int m = cols.len;
            for (JsonNode e : params.path("edges")) {
                if (!e.isArray() || e.size() < 2) {
                    continue;
                }
                int i = e.get(0).asInt();
                int j = e.get(1).asInt();
                if (i >= 0 && i < rows.len && j >= 0 && j < m) {
                    mem.writeInt(base + arcs.offset + (i * m + j) * 4, 1);
                    mem.writeInt(base + arcs.offset + (j * m + i) * 4, 1);
                }
            }
        }
        FieldInfo vn = field(st, "vexnum");
        FieldInfo an = field(st, "arcnum");
        if (vn != null) {
            mem.writeInt(base + vn.offset, n);
        }
        if (an != null) {
            mem.writeInt(base + an.offset, params.path("edges").size());
        }
    }

    /** 邻接表：vertices[i].firstarc 指向 malloc 出来的边结点链 */
    private void fillAdjGraph(CType.Struct st, int base, JsonNode node) {
        JsonNode params = params(node);
        int n = params.path("n").asInt(5);
        FieldInfo verts = field(st, "vertices");
        if (verts == null || !(verts.type instanceof CType.Arr va)
                || !(va.elem instanceof CType.Struct vst)) {
            return;
        }
        // 先把边按顶点分组（无向图双向）
        List<List<int[]>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            adj.add(new ArrayList<>());
        }
        for (JsonNode e : params.path("edges")) {
            if (!e.isArray() || e.size() < 2) {
                continue;
            }
            int i = e.get(0).asInt();
            int j = e.get(1).asInt();
            if (i >= 0 && i < n && j >= 0 && j < n) {
                adj.get(i).add(new int[]{j});
                adj.get(j).add(new int[]{i});
            }
        }
        FieldInfo dataF = field(vst, "data");
        FieldInfo firstF = field(vst, "firstarc");
        for (int i = 0; i < Math.min(n, va.len); i++) {
            int vb = base + verts.offset + i * vst.size();
            if (dataF != null) {
                writeScalar(vb + dataF.offset, dataF.type, (int) ('A' + i));
            }
            if (firstF == null) {
                continue;
            }
            CType arcType = firstF.type.pointee();
            if (arcType == null) {
                continue;
            }
            int prev = 0;
            // 逆序建链，保持与教材"头插"一致
            for (int k = adj.get(i).size() - 1; k >= 0; k--) {
                int j = adj.get(i).get(k)[0];
                LValue arcNode = interp.allocateHeapObject(arcType, "ArcNode");
                int nb = arcNode.addr();
                CType.Struct ast = arcType instanceof CType.Struct s2 ? s2 : vst;
                FieldInfo adjF = field(ast, "adjvex");
                FieldInfo nxtF = field(ast, "nextarc");
                if (adjF != null) {
                    mem.writeInt(nb + adjF.offset, j);
                }
                if (nxtF != null) {
                    mem.writeInt(nb + nxtF.offset, prev);
                }
                prev = nb;
            }
            mem.writeInt(vb + firstF.offset, prev);
        }
        FieldInfo vn = field(st, "vexnum");
        FieldInfo an = field(st, "arcnum");
        if (vn != null) {
            mem.writeInt(base + vn.offset, n);
        }
        if (an != null) {
            mem.writeInt(base + an.offset, params.path("edges").size());
        }
    }

    // ============================ 指针类型 ============================

    private Value buildPtr(CType.Ptr p, String init, JsonNode node, String name) {
        CType base = p.base;
        if (!(base instanceof CType.Struct st)) {
            return Value.zero(p);
        }
        JsonNode params = params(node);
        switch (init) {
            case "linklist" -> {
                return Value.ofPtr(base, buildLinkedList(st, params.path("elem"), false));
            }
            case "dulist" -> {
                return Value.ofPtr(base, buildLinkedList(st, params.path("elem"), true));
            }
            case "bitree" -> {
                return Value.ofPtr(base, buildTree(st, params.path("elem")));
            }
            default -> {
                return Value.zero(p);
            }
        }
    }

    /** 带头结点的单/双向链表；返回头结点地址。 */
    private int buildLinkedList(CType.Struct st, JsonNode values, boolean doubly) {
        LValue head = interp.allocateHeapObject(st, "head");
        int prev = head.addr();
        FieldInfo dataF = field(st, "data");
        FieldInfo nextF = field(st, "next");
        FieldInfo priorF = field(st, "prior");
        for (JsonNode v : values) {
            LValue node = interp.allocateHeapObject(st, "node");
            if (dataF != null) {
                writeScalar(node.addr() + dataF.offset, dataF.type, asInt(v));
            }
            if (priorF != null) {
                mem.writeInt(node.addr() + priorF.offset, prev);
            }
            if (nextF != null) {
                mem.writeInt(prev + nextF.offset, node.addr());
            }
            prev = node.addr();
        }
        return head.addr();
    }

    /** 层序数组建二叉树（null 表示空位）。 */
    private int buildTree(CType.Struct st, JsonNode values) {
        List<JsonNode> vals = new ArrayList<>();
        for (JsonNode v : values) {
            vals.add(v);
        }
        if (vals.isEmpty()) {
            return 0;
        }
        List<Integer> addrs = new ArrayList<>();
        FieldInfo dataF = field(st, "data");
        for (JsonNode v : vals) {
            if (v == null || v.isNull()) {
                addrs.add(0);
                continue;
            }
            LValue node = interp.allocateHeapObject(st, "node:" + v.asText());
            if (dataF != null) {
                writeScalar(node.addr() + dataF.offset, dataF.type, asInt(v));
            }
            addrs.add(node.addr());
        }
        FieldInfo lF = field(st, "lchild");
        FieldInfo rF = field(st, "rchild");
        FieldInfo pF = field(st, "parent");
        for (int i = 0; i < addrs.size(); i++) {
            int a = addrs.get(i);
            if (a == 0) {
                continue;
            }
            int li = 2 * i + 1;
            int ri = 2 * i + 2;
            if (lF != null && li < addrs.size()) {
                mem.writeInt(a + lF.offset, addrs.get(li));
                if (pF != null && addrs.get(li) != 0) {
                    mem.writeInt(addrs.get(li) + pF.offset, a);
                }
            }
            if (rF != null && ri < addrs.size()) {
                mem.writeInt(a + rF.offset, addrs.get(ri));
                if (pF != null && addrs.get(ri) != 0) {
                    mem.writeInt(addrs.get(ri) + pF.offset, a);
                }
            }
        }
        return addrs.get(0);
    }

    // ============================ 基础 ============================

    private static FieldInfo field(CType.Struct st, String name) {
        return st.def.fields.get(name);
    }

    private void fillSimpleArray(int addr, CType.Arr arr, JsonNode elems) {
        int i = 0;
        for (JsonNode e : elems) {
            if (i >= arr.len) {
                break;
            }
            writeScalar(addr + i * Math.max(1, arr.elem.size()), arr.elem, asInt(e));
            i++;
        }
    }

    private void writeScalar(int addr, CType type, int v) {
        if (type == CType.CHAR) {
            mem.writeByte(addr, (byte) v);
        } else if (type == CType.DOUBLE || type == CType.FLOAT) {
            mem.writeDouble(addr, v);
        } else {
            mem.writeInt(addr, v);
        }
    }

    /** "x" → 字符码；"97" → 97；数字 → 数字。 */
    static int asInt(JsonNode node) {
        if (node == null || node.isNull()) {
            return 0;
        }
        if (node.isTextual()) {
            String s = node.asText();
            if (s.isEmpty()) {
                return 0;
            }
            if (s.length() == 1) {
                return s.charAt(0);
            }
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException ex) {
                return s.charAt(0);
            }
        }
        return node.asInt();
    }

    private Value scalar(CType type, JsonNode node, String name) {
        if (node == null || node.isNull()) {
            return Value.zero(type);
        }
        if (type == CType.CHAR) {
            return Value.ofChar(asInt(node));
        }
        if (type == CType.DOUBLE || type == CType.FLOAT) {
            double d = node.isTextual() ? Double.parseDouble(node.asText()) : node.asDouble();
            return Value.ofDouble(d);
        }
        if (type instanceof CType.Ptr || type instanceof CType.Arr) {
            int a = node.isObject() ? 0 : node.asInt(0);
            if (a == 0) {
                return Value.zero(type);
            }
            return Value.ofPtr(type.pointee(), a).asType(type);
        }
        return Value.ofInt(asInt(node));
    }

    @SuppressWarnings("unused")
    private static DsvizError bad(String name, String init) {
        return DsvizError.compile(0, 0, "启动配置里 '" + name + "' 的 init=\"" + init + "\" 无法识别",
                "支持的 init 见 PROJECT.md §6。");
    }

    private static StructDef unused(StructDef d) {
        return d;
    }
}

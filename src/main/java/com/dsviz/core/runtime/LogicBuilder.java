/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.runtime;

import com.dsviz.core.event.Event;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.FieldInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 从<b>真实内存</b>里推导出「逻辑结构」（结点 + 边）交给视图。
 *
 * <p><b>为什么放在引擎侧</b>：逻辑结构是程序数据的事实（哪两个结点有边），不是渲染细节。
 * 引擎手里有类型信息与指针值，能安全推导；让视图用启发式去猜，邻接表/线索树一定猜错。
 * 视图因此仍然<b>只依赖 {@code Event}</b>（{@code Event.Logic}）。
 *
 * <p>推断规则（均可被启动配置的 {@code view} 覆盖）：
 * <ol>
 *   <li>结构体含 {@code lchild/rchild} → TREE（根 = 该变量）</li>
 *   <li>结构体含 {@code next} → LIST（沿 next 链走）</li>
 *   <li>结构体含 {@code vexs} + {@code arcs} → GRAPH（邻接矩阵）</li>
 *   <li>结构体含 {@code vertices}（元素含 {@code firstarc}）→ GRAPH（邻接表）</li>
 *   <li>二维数组（{@code Arr(Arr)}）→ GRID</li>
 *   <li>结构体含数组字段 {@code elem/data} + 计数字段 {@code length/top} → LIST / VLIST</li>
 *   <li>兜底：按地址列出全部块（LIST）</li>
 * </ol>
 */
public final class LogicBuilder {

    private static final int MAX_NODES = 64;

    private final Mem mem;
    private final Map<String, LValue> vars;
    private final Function<Integer, String> idOf;
    private final java.util.function.IntPredicate isDone;

    private LogicBuilder(Mem mem, Map<String, LValue> vars, Function<Integer, String> idOf,
                        java.util.function.IntPredicate isDone) {
        this.mem = mem;
        this.vars = vars;
        this.idOf = idOf;
        this.isDone = isDone;
    }

    /**
     * @param hint 启动配置里显式指定的布局（可为 null = 自动推断）
     * @param root 启动配置里指定的根变量名（可为 null）
     * @param isDone 该地址所属的帧是否已返回（树的“已完成子树”着色；可为 null）
     */
    public static Event.Logic build(Mem mem, Map<String, LValue> vars,
                                    Event.Layout hint, String root,
                                    Function<Integer, String> idOf,
                                    java.util.function.IntPredicate isDone) {
        try {
            return new LogicBuilder(mem, vars, idOf, isDone).doBuild(hint, root);
        } catch (RuntimeException ex) {
            return Event.Logic.EMPTY;
        }
    }

    private Event.Logic doBuild(Event.Layout hint, String root) {
        if (hint == Event.Layout.TREE || (hint == null && anyVarHas("lchild"))) {
            return tree(findVar(hint == Event.Layout.TREE ? root : null, "lchild"));
        }
        if (hint == Event.Layout.GRAPH || (hint == null && anyVarHas("arcs"))) {
            LValue lv = findVar(hint == Event.Layout.GRAPH ? root : null, "arcs", "vexs", "vertices");
            if (lv != null) {
                CType.Struct st = asStruct(lv.type());
                if (st != null && st.def.fields.containsKey("vertices")) {
                    return graphAdjoint(lv);
                }
                return graphMatrix(lv);
            }
        }
        if (hint == null && anyVarHas("vertices", "firstarc")) {
            return graphAdjoint(findVar(null, "vertices"));
        }
        if (hint == Event.Layout.GRID || (hint == null && anyVar2DArray())) {
            return grid(findVar2D());
        }
        if (hint == Event.Layout.LIST || hint == Event.Layout.VLIST || hint == null) {
            LValue lv = findVar(root, "next");
            if (lv != null) {
                return linkedList(lv);
            }
            LValue seq = findSeqStruct();
            if (seq != null) {
                return seqList(seq, hint == Event.Layout.VLIST);
            }
        }
        return blockList();
    }

    // ============================ 变量查找 ============================

    private LValue findVar(String preferred, String... fieldNames) {
        if (preferred != null && vars.containsKey(preferred)) {
            return vars.get(preferred);
        }
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            CType.Struct st = asStruct(e.getValue().type());
            if (st == null) {
                continue;
            }
            for (String f : fieldNames) {
                if (st.def.fields.containsKey(f)) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    private boolean anyVarHas(String... fieldNames) {
        for (LValue lv : vars.values()) {
            CType.Struct st = asStruct(lv.type());
            if (st == null) {
                continue;
            }
            for (String f : fieldNames) {
                if (!st.def.fields.containsKey(f)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private LValue findSeqStruct() {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            CType.Struct st = asStruct(e.getValue().type());
            if (st == null) {
                continue;
            }
            boolean hasArray = st.def.fields.values().stream().anyMatch(f ->
                    (f.name.equals("elem") || f.name.equals("data")) && f.type instanceof CType.Arr);
            boolean hasCount = st.def.fields.containsKey("length") || st.def.fields.containsKey("top");
            if (hasArray && hasCount) {
                return e.getValue();
            }
        }
        return null;
    }

    private boolean anyVar2DArray() {
        return findVar2D() != null;
    }

    private LValue findVar2D() {
        for (LValue lv : vars.values()) {
            if (is2D(lv.type())) {
                return lv;
            }
            CType.Struct st = asStruct(lv.type());
            if (st != null) {
                for (FieldInfo f : st.def.fields.values()) {
                    if (is2D(f.type)) {
                        return lv;
                    }
                }
            }
        }
        return null;
    }

    private static boolean is2D(CType t) {
        return t instanceof CType.Arr a && a.elem instanceof CType.Arr;
    }

    private static CType.Struct asStruct(CType t) {
        if (t instanceof CType.Struct s) {
            return s;
        }
        if (t instanceof CType.Ptr p && p.base instanceof CType.Struct s) {
            return s;
        }
        if (t instanceof CType.Ref r && r.base instanceof CType.Struct s) {
            return s;
        }
        return null;
    }

    // ============================ 工具 ============================

    private int baseOf(LValue lv) {
        CType t = lv.type();
        if (t instanceof CType.Ptr || t instanceof CType.Ref) {
            return lv.get().asInt();
        }
        if (t instanceof CType.Arr) {
            return lv.get().asInt();
        }
        return lv.addr();
    }

    private int fieldOffset(CType.Struct st, String name) {
        FieldInfo f = st.def.fields.get(name);
        return f == null ? -1 : f.offset;
    }

    private String labelAt(int addr, CType t) {
        if (t == CType.CHAR) {
            return "'" + (char) (mem.readByte(addr) & 0xFF) + "'";
        }
        if (t == CType.DOUBLE || t == CType.FLOAT) {
            double d = mem.readDouble(addr);
            return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        int v = mem.readInt(addr);
        if (t instanceof CType.Ptr) {
            return v == 0 ? "NULL" : hex(v);
        }
        return String.valueOf(v);
    }

    /** 某个指针变量是否指向该地址（用于把"当前正在访问的结点"点亮）。 */
    private boolean pointedBy(Set<Integer> pointers, int addr) {
        return pointers.contains(addr);
    }

    private Set<Integer> pointerValues() {
        Set<Integer> out = new LinkedHashSet<>();
        for (LValue lv : vars.values()) {
            CType t = lv.type();
            if (t instanceof CType.Ptr) {
                int v = lv.get().asInt();
                if (v != 0) {
                    out.add(v);
                }
            }
            if (t instanceof CType.Ref) {
                continue;
            }
        }
        return out;
    }

    private String stateOf(int addr, Set<Integer> pointers, boolean visited) {
        if (visited) {
            return "done";
        }
        if (pointedBy(pointers, addr)) {
            return "active";        // 当前正在看它（红）优先于已完成
        }
        if (isDone != null && isDone.test(addr)) {
            return "done";           // 拥有它的那个帧已经返回（绿）
        }
        return "normal";
    }

    static String hex(int v) {
        return String.format("0x%04X", v);
    }

    // ============================ 链表 ============================

    private Event.Logic linkedList(LValue head) {
        CType.Struct st = asStruct(head.type());
        if (st == null) {
            return blockList();
        }
        boolean isPtr = head.type() instanceof CType.Ptr || head.type() instanceof CType.Ref;
        int addr = isPtr ? head.get().asInt() : head.addr();
        Set<Integer> ptrs = pointerValues();

        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();

        // 头结点（若有 head 变量指向它）
        String firstId = null;
        int guard = 0;
        int cur = addr;
        int prev = -1;
        while (cur != 0 && guard++ < MAX_NODES) {
            String id = idOf.apply(cur);
            if (id == null) {
                break;
            }
            String label = nodeLabel(st, cur);
            nodes.add(new Event.Node(id, label, hex(cur), stateOf(cur, ptrs, false)));
            if (firstId == null) {
                firstId = id;
            }
            if (prev >= 0) {
                edges.add(new Event.Edge(idOf.apply(prev), id, "next", ""));
            }
            int nextOff = fieldOffset(st, "next");
            if (nextOff < 0) {
                break;
            }
            prev = cur;
            cur = mem.readInt(cur + nextOff);
        }
        if (firstId != null) {
            marks.add(new Event.Mark(firstId, headName(head), "top"));
        }
        return new Event.Logic(Event.Layout.LIST, nodes, edges, marks,
                "逻辑结构：链表（逻辑相邻、物理不必相邻）");
    }

    private String headName(LValue lv) {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            if (e.getValue() == lv) {
                return e.getKey();
            }
        }
        return "head";
    }

    private String nodeLabel(CType.Struct st, int addr) {
        int off = fieldOffset(st, "data");
        if (off >= 0) {
            FieldInfo f = st.def.fields.get("data");
            return labelAt(addr + off, f.type);
        }
        return hex(addr);
    }

    // ============================ 树 ============================

    private Event.Logic tree(LValue rootLv) {
        if (rootLv == null) {
            return blockList();
        }
        CType.Struct st = asStruct(rootLv.type());
        if (st == null) {
            return blockList();
        }
        boolean isPtr = rootLv.type() instanceof CType.Ptr || rootLv.type() instanceof CType.Ref;
        int rootAddr = isPtr ? rootLv.get().asInt() : rootLv.addr();
        Set<Integer> ptrs = pointerValues();

        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();
        String rootId = walkTree(st, rootAddr, nodes, edges, ptrs, 0);
        if (rootId != null) {
            marks.add(new Event.Mark(rootId, "T", "top"));
        }
        return new Event.Logic(Event.Layout.TREE, nodes, edges, marks,
                "逻辑结构：二叉树（lchild / rchild 是父子关系的唯一来源）");
    }

    private final Set<Integer> seen = new LinkedHashSet<>();

    private String walkTree(CType.Struct st, int addr, List<Event.Node> nodes,
                            List<Event.Edge> edges, Set<Integer> ptrs, int depth) {
        if (addr == 0 || depth > 20 || seen.contains(addr) || nodes.size() > MAX_NODES) {
            return null;
        }
        String id = idOf.apply(addr);
        if (id == null) {
            return null;
        }
        seen.add(addr);
        nodes.add(new Event.Node(id, nodeLabel(st, addr), hex(addr), stateOf(addr, ptrs, false)));
        int lOff = fieldOffset(st, "lchild");
        int rOff = fieldOffset(st, "rchild");
        int ltagOff = fieldOffset(st, "ltag");
        int rtagOff = fieldOffset(st, "rtag");
        if (lOff >= 0) {
            int la = mem.readInt(addr + lOff);
            boolean lThread = ltagOff >= 0 && mem.readInt(addr + ltagOff) == 1;
            String lid = walkTree(st, la, nodes, edges, ptrs, depth + 1);
            if (lid != null) {
                edges.add(new Event.Edge(id, lid, lThread ? "thread" : "lchild", ""));
            }
        }
        if (rOff >= 0) {
            int ra = mem.readInt(addr + rOff);
            boolean rThread = rtagOff >= 0 && mem.readInt(addr + rtagOff) == 1;
            String rid = walkTree(st, ra, nodes, edges, ptrs, depth + 1);
            if (rid != null) {
                edges.add(new Event.Edge(id, rid, rThread ? "thread" : "rchild", ""));
            }
        }
        return id;
    }

    // ============================ 图（邻接矩阵） ============================

    private Event.Logic graphMatrix(LValue lv) {
        CType.Struct st = asStruct(lv.type());
        if (st == null) {
            return blockList();
        }
        int base = baseOf(lv);
        FieldInfo vexs = st.def.fields.get("vexs");
        FieldInfo arcs = st.def.fields.get("arcs");
        if (arcs == null || !(arcs.type instanceof CType.Arr rows) || !(rows.elem instanceof CType.Arr cols)) {
            return blockList();
        }
        int n = rows.len;
        int m = cols.len;
        int stride = cols.len;
        FieldInfo vnF = st.def.fields.get("vexnum");
        if (vnF != null) {
            int declared = mem.readInt(base + vnF.offset);
            if (declared > 0) {
                n = Math.min(n, declared);
                m = Math.min(m, declared);
            }
        }
        Set<Integer> ptrs = pointerValues();
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        boolean[] visited = visitedFlags(n);

        for (int i = 0; i < n && i < MAX_NODES; i++) {
            String label = String.valueOf((char) ('A' + i));
            if (vexs != null && vexs.type instanceof CType.Arr va) {
                label = labelAt(base + vexs.offset + i * va.elem.size(), va.elem);
            }
            nodes.add(new Event.Node("v" + i, label, "[" + i + "]", visited[i] ? "done" : "normal"));
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < m; j++) {
                int v = mem.readInt(base + arcs.offset + (i * stride + j) * 4);
                if (v != 0) {
                    edges.add(new Event.Edge("v" + i, "v" + j, "graph", ""));
                }
            }
        }
        return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                "逻辑结构：图（" + n + " 个顶点，" + edges.size() + " 条边）");
    }

    /** 读取全局 {@code visited[]} 数组（教材的图遍历/搜索都会用它）。 */
    private boolean[] visitedFlags(int n) {
        boolean[] out = new boolean[n];
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            if (!e.getKey().equals("visited") && !e.getKey().startsWith("visited")) {
                continue;
            }
            LValue lv = e.getValue();
            if (lv.type() instanceof CType.Arr a) {
                int base = lv.get().asInt();
                for (int i = 0; i < Math.min(n, a.len); i++) {
                    out[i] = mem.readInt(base + i * a.elem.size()) != 0;
                }
            }
        }
        return out;
    }

    // ============================ 图（邻接表） ============================

    private Event.Logic graphAdjoint(LValue lv) {
        CType.Struct st = asStruct(lv.type());
        if (st == null) {
            return blockList();
        }
        FieldInfo verts = st.def.fields.get("vertices");
        if (verts == null || !(verts.type instanceof CType.Arr va) || !(va.elem instanceof CType.Struct vst)) {
            return blockList();
        }
        int base = baseOf(lv);
        int n = va.len;
        FieldInfo vnF = st.def.fields.get("vexnum");
        if (vnF != null) {
            int declared = mem.readInt(base + vnF.offset);
            if (declared > 0) {
                n = Math.min(n, declared);
            }
        }
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        boolean[] visited = visitedFlags(n);
        for (int i = 0; i < n && i < MAX_NODES; i++) {
            nodes.add(new Event.Node("v" + i,
                    labelAt(base + verts.offset + i * vst.size(), vst.def.fields.get("data") == null
                            ? CType.INT : vst.def.fields.get("data").type),
                    "[" + i + "]", visited[i] ? "done" : "normal"));
            FieldInfo first = vst.def.fields.get("firstarc");
            if (first == null) {
                continue;
            }
            int p = mem.readInt(base + verts.offset + i * vst.size() + first.offset);
            int guard = 0;
            while (p != 0 && guard++ < MAX_NODES) {
                Mem.Block b = mem.find(p);
                if (b == null || !(b.type instanceof CType.Struct ast)) {
                    break;
                }
                FieldInfo adj = ast.def.fields.get("adjvex");
                FieldInfo nxt = ast.def.fields.get("nextarc");
                if (adj == null || nxt == null) {
                    break;
                }
                int j = mem.readInt(p + adj.offset);
                // 无向图：每条边在两个顶点的链上各出现一次，这里按 i<j 去重
                if (j >= 0 && j < n && i < j) {
                    edges.add(new Event.Edge("v" + i, "v" + j, "graph", ""));
                }
                p = mem.readInt(p + nxt.offset);
            }
        }
        return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                "逻辑结构：图的邻接表（顶点表 + 边结点链）");
    }

    // ============================ 二维表格 ============================

    private Event.Logic grid(LValue lv) {
        CType t = lv.type();
        int base = baseOf(lv);
        int rows = 0;
        int cols = 0;
        CType elem = CType.INT;
        int elemSize = 4;

        if (t instanceof CType.Arr r && r.elem instanceof CType.Arr c) {
            rows = r.len;
            cols = c.len;
            elem = c.elem;
            elemSize = c.elem.size();
        } else {
            CType.Struct st = asStruct(t);
            if (st == null) {
                return blockList();
            }
            for (FieldInfo f : st.def.fields.values()) {
                if (is2D(f.type)) {
                    CType.Arr r = (CType.Arr) f.type;
                    CType.Arr c = (CType.Arr) r.elem;
                    base = baseOf(lv) + f.offset;
                    rows = r.len;
                    cols = c.len;
                    elem = c.elem;
                    elemSize = c.elem.size();
                    break;
                }
            }
        }
        if (rows == 0) {
            return blockList();
        }
        List<Event.Mark> marks = new ArrayList<>();
        List<Event.Node> nodes = new ArrayList<>();
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                String lb = labelAt(base + (i * cols + j) * Math.max(1, elemSize), elem);
                nodes.add(new Event.Node("g" + i + "_" + j, lb, "[" + i + "][" + j + "]", "normal"));
            }
        }
        return new Event.Logic(Event.Layout.GRID, nodes, List.of(), marks,
                "逻辑结构：二维数组 a[" + rows + "][" + cols + "]（内存里是行主序的一维连续空间）");
    }

    // ============================ 顺序结构 ============================

    private Event.Logic seqList(LValue lv, boolean vertical) {
        CType.Struct st = asStruct(lv.type());
        if (st == null) {
            return blockList();
        }
        int base = baseOf(lv);
        FieldInfo arrF = st.def.fields.get("elem");
        if (arrF == null) {
            arrF = st.def.fields.get("data");
        }
        if (arrF == null || !(arrF.type instanceof CType.Arr arr)) {
            return blockList();
        }
        int n = 0;
        FieldInfo lenF = st.def.fields.get("length");
        FieldInfo topF = st.def.fields.get("top");
        if (lenF != null) {
            n = mem.readInt(base + lenF.offset);
        } else if (topF != null) {
            n = mem.readInt(base + topF.offset);
        } else {
            n = arr.len;
        }
        n = Math.max(0, Math.min(n, arr.len));
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();
        for (int i = 0; i < n && i < MAX_NODES; i++) {
            nodes.add(new Event.Node("s" + i,
                    labelAt(base + arrF.offset + i * arr.elem.size(), arr.elem),
                    "[" + i + "]", "normal"));
        }
        return new Event.Logic(vertical ? Event.Layout.VLIST : Event.Layout.LIST, nodes, List.of(), marks,
                "逻辑结构：线性表（" + n + " / " + arr.len + "）");
    }

    // ============================ 兜底 ============================

    private Event.Logic blockList() {
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        List<Mem.Block> bs = new ArrayList<>(mem.blocks());
        bs.sort((a, b) -> Integer.compare(a.addr, b.addr));
        for (Mem.Block b : bs) {
            if (nodes.size() >= MAX_NODES) {
                break;
            }
            String id = idOf.apply(b.addr);
            if (id == null) {
                continue;
            }
            nodes.add(new Event.Node(id, b.tag == null ? "" : b.tag, hex(b.addr), "normal"));
        }
        return new Event.Logic(Event.Layout.NONE, nodes, edges, List.of(), "");
    }

    private Map<String, LValue> unused() {
        return new LinkedHashMap<>();
    }
}
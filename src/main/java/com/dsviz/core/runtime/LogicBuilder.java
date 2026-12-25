/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.runtime.Terms.Term;
import com.dsviz.core.event.Event;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.FieldInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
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

    /** 术语取值（TASK-0020：按当前"数据结构名称语言"设置返回中文或 English）。 */
    private static String T(Terms.Term t) {
        return Terms.t(t);
    }

    private static final int MAX_NODES = 64;
    /** 条形图最多画多少根柱子（超过只画前面这些，caption 注明总长）。 */
    private static final int MAX_BARS = 64;

    private final Mem mem;
    private final Map<String, LValue> vars;
    private final Function<Integer, String> idOf;
    private final java.util.function.IntPredicate isDone;
    /** 本帧被读/写过的地址（BARS 的“比较中/交换中”由此而来）。 */
    private final Set<Integer> readAddrs;
    private final Set<Integer> wroteAddrs;
    /** 所有帧里的数组变量（含外层），条形图靠它找数组长度。 */
    private final Map<String, LValue> arrays;
    /** 全局 + 所有帧的变量（内层覆盖外层），用于找外层帧里的循环下标。 */
    private final Map<String, LValue> outer;

    private LogicBuilder(Mem mem, Map<String, LValue> vars,
                        Map<String, LValue> arrays, Map<String, LValue> outer,
                        Function<Integer, String> idOf,
                        java.util.function.IntPredicate isDone,
                        Set<Integer> readAddrs, Set<Integer> wroteAddrs) {
        this.mem = mem;
        this.vars = vars;
        this.arrays = arrays == null ? Map.of() : arrays;
        this.outer = outer == null ? Map.of() : outer;
        this.idOf = idOf;
        this.isDone = isDone;
        this.readAddrs = readAddrs == null ? Set.of() : readAddrs;
        this.wroteAddrs = wroteAddrs == null ? Set.of() : wroteAddrs;
    }

    /**
     * @param hint 启动配置里显式指定的布局（可为 null = 自动推断）
     * @param root 启动配置里指定的根变量名（可为 null）
     * @param isDone 该地址所属的帧是否已返回（树的“已完成子树”着色；可为 null）
     * @param readAddrs 本帧读过的地址（碎石，可为 null）
     * @param wroteAddrs 本帧写过的地址（碎石，可为 null）
     */
    public static Event.Logic build(Mem mem, Map<String, LValue> vars,
                                    Map<String, LValue> arrays,
                                    Map<String, LValue> outer,
                                    Event.Layout hint, String root,
                                    Boolean directed,
                                    Function<Integer, String> idOf,
                                    java.util.function.IntPredicate isDone,
                                    Set<Integer> readAddrs, Set<Integer> wroteAddrs) {
        return build(mem, vars, arrays, outer, hint, root, directed, idOf, isDone,
                readAddrs, wroteAddrs, true, Map.of(), new boolean[]{false});
    }

    /**
     * @param treeGrown 保留参数位（本任务最终未用它做逐帧门控）。
     *
     * <p>取舍记录：按提示词字面"1 结点 0 边判 NONE"逐帧执行时，实测 bitree/bst/avl/threaded
     * 会丢掉 20–51% 的树帧（建树过程中本来就只有 1 个结点，那是准确而非假）。
     * 因此改为<b>整段断言</b>：某个示例/语料全程从未出现 ≥2 结点的树 ⇒ 判为假可视化。
     * 详见 TASK-0012 汇报 §11-①。
     */
    public static Event.Logic build(Mem mem, Map<String, LValue> vars,
                                    Map<String, LValue> arrays,
                                    Map<String, LValue> outer,
                                    Event.Layout hint, String root,
                                    Boolean directed,
                                    Function<Integer, String> idOf,
                                    java.util.function.IntPredicate isDone,
                                    Set<Integer> readAddrs, Set<Integer> wroteAddrs,
                                    boolean treeGrown, Map<String, LValue> outerRoots,
                                    boolean[] distanceLock) {
        try {
            LogicBuilder b = new LogicBuilder(mem, vars, arrays, outer, idOf, isDone,
                    readAddrs, wroteAddrs);
            b.treeGrown = treeGrown;
            b.outerRoots = outerRoots == null ? Map.of() : outerRoots;
            b.rootHint = root;
            b.distanceLock = distanceLock == null ? new boolean[]{false} : distanceLock;
            return b.doBuild(hint, root, directed);
        } catch (RuntimeException ex) {
            return Event.Logic.EMPTY;
        }
    }

    /** 本次运行是否已经出现过 ≥2 结点的树（见 build 的重载）。 */
    private boolean treeGrown = true;
    /** 外层优先的变量链（找"整棵树的根"用，见 tree()）。 */
    private Map<String, LValue> outerRoots = Map.of();
    /** 启动配置里的 {@code view.root}（最高优先级）。 */
    private String rootHint;
    /** 距离矩阵整段判定锁（见 bareMatrixGraph）。 */
    private boolean[] distanceLock = {false};

    private Event.Logic doBuild(Event.Layout hint, String root, Boolean directedOverride) {
        if (hint == Event.Layout.BARS) {
            return bars(root);
        }
        // 下标型二叉树（TASK-0012 §二-2）：lchild/rchild 是 int 下标。指针型优先，这里只兜底。
        // 也覆盖 hint=LIST/VLIST 的情形：示例 json 里写着 LIST 但数据其实是下标树时，
        // 数据事实优先于过时的配置（huffman.json 就是这种情况）。
        if (hint == null || hint == Event.Layout.LIST || hint == Event.Layout.VLIST) {
            Event.Logic indexTree = indexTreeAuto();
            if (indexTree != null) {
                return indexTree;
            }
        }
        if (hint == Event.Layout.TREE || (hint == null
                && (anyVarHas("lchild") || anyVarHas("left")
                    || anyVarHasIn(outerRoots, "lchild") || anyVarHasIn(outerRoots, "left")))) {
            return tree(findVar(hint == Event.Layout.TREE ? root : null, "lchild", "left", "lc"));
        }
        if (hint == Event.Layout.GRAPH || (hint == null
                && (anyVarHas("arcs") || anyVarHas("vertices", "firstarc")))) {
            LValue lv = findVar(hint == Event.Layout.GRAPH ? root : null,
                    "arcs", "vexs", "vertices", "edges");
            if (lv != null && asStruct(lv.type()) != null) {
                CType.Struct st = asStruct(lv.type());
                if (st.def.fields.containsKey("vertices")) {
                    return graphAdjoint(lv, directedOverride);
                }
                if (st.def.fields.containsKey("arcs")) {
                    return graphMatrix(lv, directedOverride);
                }
                if (st.def.fields.containsKey("edges")
                        && st.def.fields.get("edges").type instanceof CType.Arr ea
                        && asStruct(ea.elem) != null) {
                    return graphEdgeSet(lv, directedOverride);
                }
            }
        }
        // 裸二维邻接矩阵（学生最常写的 int g[N][N]）→ 出图（TASK-0009 §二-1）
        if (hint == null) {
            Event.Logic bare = bareMatrixGraph();
            if (bare != null) {
                return bare;
            }
        }
        if (hint == Event.Layout.GRID) {
            // 先看 root 指定的是不是二维数组（Dijkstra 的 dist 表 / Floyd 的 D 矩阵都靠它）
            if (root != null) {
                LValue named = vars.get(root);
                if (named == null) {
                    named = arrays.get(root);
                }
                if (named != null && (is2D(named.type())
                        || (asStruct(named.type()) != null && has2DField(asStruct(named.type()))))) {
                    return grid(named);
                }
            }
            LValue twoD = findVar2D();
            if (twoD != null) {
                return grid(twoD);
            }
            return tripleTable();          // 三元组表也走 GRID（三列表格）
        }
        if (hint == null) {
            if (anyVar2DArray()) {
                return grid(findVar2D());
            }
            if (anyTripleTable()) {
                return tripleTable();
            }
        }
        if (hint == Event.Layout.LIST || hint == Event.Layout.VLIST || hint == null) {
            LValue lv = findVar(root, "next", "nxt", "link");
            if (lv != null) {
                return linkedList(lv);
            }
            LValue seq = findSeqStruct();
            if (seq != null) {
                return seqList(seq, hint == Event.Layout.VLIST);
            }
        }
        // 兜底之前：没有任何更强结构信号时，一维 int 数组就画成条形图。
        // 这一条是"粘自己的排序代码"的主路径——用户没有 json、没有 view 提示，
        // 排序过程也必须看得见（TASK-0006 §三-1）。放在所有结构判定之后，
        // 保证树/图/矩阵/链表永远不会被误判成柱子。
        if (hint == null) {
            Event.Logic barsAuto = bars(null);
            if (barsAuto != null && barsAuto.layout() == Event.Layout.BARS) {
                return barsAuto;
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

    /** 同 {@link #anyVarHas}，但在指定作用域里查（外层帧的树根也算）。 */
    private static boolean anyVarHasIn(Map<String, LValue> scope, String... fieldNames) {
        if (scope == null) {
            return false;
        }
        for (LValue lv : scope.values()) {
            CType.Struct st = asStructDeep(lv.type());
            if (st == null) {
                continue;
            }
            boolean all = true;
            for (String f : fieldNames) {
                if (!hasField(st, f)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    private boolean anyVarHas(String... fieldNames) {
        for (LValue lv : vars.values()) {
            CType.Struct st = asStruct(lv.type());
            if (st == null) {
                continue;
            }
            boolean all = true;
            for (String f : fieldNames) {
                if (!hasField(st, f)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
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

    /** 某结构体是否有二维数组字段。 */
    private static boolean has2DField(CType.Struct st) {
        for (FieldInfo f : st.def.fields.values()) {
            if (is2D(f.type)) {
                return true;
            }
        }
        return false;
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

    /** 字段别名：教材与学生代码对同一种指针域的叫法不同（P3 §三-6-3）。 */
    private static final String[][] FIELD_ALIASES = {
            {"next", "nxt", "link", "succ"},
            {"prior", "prev", "prv", "pred"},
            {"lchild", "left", "lc", "llink"},
            {"rchild", "right", "rc", "rlink"},
    };

    /** 按别名组查找字段偏移（先查正名，再查别名）。 */
    private int aliasOffset(CType.Struct st, String canonical) {
        for (String[] group : FIELD_ALIASES) {
            if (!group[0].equals(canonical)) {
                continue;
            }
            for (String name : group) {
                FieldInfo f = st.def.fields.get(name);
                if (f != null) {
                    return f.offset;
                }
            }
        }
        return -1;
    }

    /** 该结构体是否具备某类字段（含别名）。 */
    private static boolean hasField(CType.Struct st, String canonical) {
        for (String[] group : FIELD_ALIASES) {
            if (!group[0].equals(canonical)) {
                continue;
            }
            for (String name : group) {
                if (st.def.fields.containsKey(name)) {
                    return true;
                }
            }
        }
        return st.def.fields.containsKey(canonical);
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
            nodes.add(new Event.Node(id, label, hex(cur), stateOf(cur, ptrs, false), cur));
            if (firstId == null) {
                firstId = id;
            }
            if (prev >= 0) {
                edges.add(new Event.Edge(idOf.apply(prev), id, "next", ""));
            }
            int nextOff = aliasOffset(st, "next");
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
                "逻辑结构：" + T(Term.LINKED_LIST) + "（逻辑相邻、物理不必相邻）");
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

    /**
     * 画树（TASK-0013 §三-1 的根选择）。
     *
     * <p>根按优先级取：<b>① 启动配置 {@code view.root} → ② 最外层帧里符合条件的变量 → ③ 当前帧</b>。
     * 这一条是递归遍历不闪的关键：{@code PreOrder(T)} 里的形参 {@code T} 会遮蔽整棵树的根，
     * {@code T=NULL} 只是"回退到空孩子"，不是"树不存在"。
     *
     * <p>同时把<b>当前帧</b>那个指针指向的结点标 {@code active} —— 遍历时能看到"指针走到哪"。
     */
    private Event.Logic tree(LValue currentLv) {
        Cand cand = pickTreeCand(currentLv);
        if (cand == null) {
            return blockList();
        }
        CType.Struct st = cand.st;
        int rootAddr = cand.addr;
        // 下标型树（TASK-0012 §二-2）：lchild/rchild 是 int 下标而不是指针。
        if (isIndexTree(st)) {
            Event.Logic idx = treeByIndex(st, rootAddr, cand.hiAddr, cand.name());
            if (idx != null) {
                return idx;
            }
            if (rootAddr == 0) {
                return Event.Logic.EMPTY;       // 结构确实还没创建
            }
        }
        if (rootAddr == 0) {
            return Event.Logic.EMPTY;           // 结构确实还没创建（如 bst-create 前几帧）
        }
        Set<Integer> ptrs = pointerValues();

        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();
        String rootId = walkTree(st, rootAddr, nodes, edges, ptrs, 0);
        if (rootId == null) {
            return Event.Logic.EMPTY;
        }
        highlight(nodes, cand.hiAddr);
        // 根标记正名（TASK-0027 §二-4）：写真实候选变量名（拿不到名字用「根」）
        marks.add(new Event.Mark(rootId, rootMarkName(cand.name()), "top"));
        return new Event.Logic(Event.Layout.TREE, nodes, edges, marks,
                "逻辑结构：" + T(Term.BINARY_TREE) + "（lchild / rchild 是父子关系的唯一来源）");
    }

    /** 一个"树根候选"：结构体类型 + 根地址 + 当前帧指针地址（高亮用，0 = 无）。 */
    private record Cand(CType.Struct st, int addr, int hiAddr, String name) {
    }

    /** 名字像"树根"的变量只在多个真根时作加分（不得只靠名字）。 */
    private static final Set<String> ROOT_LIKE_NAMES = Set.of(
            "t", "root", "bt", "tree", "bitree", "btree", "bithrtree", "thrtree", "rt");

    /**
     * 根选择（TASK-0024 §二-1）：<b>view.root → 结构判定的真根 → 原优先序回退</b>。
     *
     * <p>真根 = 「全树没有任何孩子指针（lchild/ltag≠1、rchild/rtag≠1）指向它」的结点。
     * 线索化后全局游标 {@code pre} 指向中序最后一个结点（C），它被线索指到但不是根；
     * 按结构排除被孩子指向的候选，真正的根 {@code T}（A）才选得出来。
     *
     * <p>回退（候选为空 / 树还没建 / 成环或森林没有真根）：沿用旧规则
     * 「最外层帧优先 → 当前帧」，不抛异常。
     */
    private Cand pickTreeCand(LValue currentLv) {
        String preferred = rootHint;
        // ① view.root（启动配置）始终最高优先
        if (preferred != null) {
            LValue lv = outerRoots.get(preferred);
            if (lv == null) {
                lv = vars.get(preferred);
            }
            if (lv != null) {
                Cand pc = toCand(lv, preferred);
                if (pc != null) {
                    if (pc.addr() != 0) {
                        return new Cand(pc.st(), pc.addr(), curHi(), preferred);
                    }
                    // 配置指定的根当前为 NULL：树还没建，交给调用方判 NONE
                    return new Cand(pc.st(), 0, 0, pc.name());
                }
            }
        }
        // 候选按原优先序收集：最外层帧在前、当前帧在后（顺序只在"多个真根"时做平分）
        List<Cand> cands = new ArrayList<>();
        collectCands(outerRoots, cands);
        collectCands(vars, cands);
        if (cands.isEmpty()) {
            if (currentLv != null) {
                CType.Struct st = asStructDeep(currentLv.type());
                if (st != null) {
                    return new Cand(st, baseOf(currentLv), 0, nameOf(currentLv));
                }
            }
            return null;
        }
        // ② 结构判真根：没有任何"真孩子指针"指向它
        Set<Integer> hasParent = new HashSet<>();
        for (Cand c : cands) {
            if (c.addr() != 0) {
                collectChildTargets(c.st(), c.addr(), hasParent);
            }
        }
        List<Cand> roots = new ArrayList<>();
        for (Cand c : cands) {
            if (c.addr() != 0 && !hasParent.contains(c.addr())) {
                roots.add(c);
            }
        }
        int curHi = curHi();
        if (!roots.isEmpty()) {
            Cand pick = null;
            for (Cand c : roots) {
                if (isRootLikeName(c.name())) {
                    pick = c;
                    break;
                }
            }
            if (pick == null) {
                pick = roots.get(0);
            }
            return new Cand(pick.st(), pick.addr(), curHi, pick.name());
        }
        // ③ 回退：空树 / 成环 / 森林没有真根 → 原来的 outer → 当前帧
        Cand outer = firstCand(outerRoots);
        Cand cur = firstCand(vars);
        if (outer == null && cur == null) {
            return null;
        }
        int curAddr = cur == null ? 0 : cur.addr();
        if (outer != null && outer.addr() != 0) {
            return new Cand(outer.st(), outer.addr(), curAddr, outer.name());
        }
        if (cur != null && cur.addr() != 0) {
            return new Cand(cur.st(), cur.addr(), curAddr, cur.name());
        }
        Cand base = outer != null ? outer : cur;
        return new Cand(base.st(), 0, 0, base.name());
    }

    /** 当前帧里第一个候选的值（highlight 的"当前帧指针"口径，与旧实现一致）。 */
    private int curHi() {
        Cand c = firstCand(vars);
        return c == null ? 0 : c.addr();
    }

    private void collectCands(Map<String, LValue> map, List<Cand> out) {
        if (map == null) {
            return;
        }
        for (Map.Entry<String, LValue> e : map.entrySet()) {
            Cand c = toCand(e.getValue(), e.getKey());
            if (c != null) {
                out.add(c);
            }
        }
    }

    private Cand firstCand(Map<String, LValue> map) {
        if (map == null) {
            return null;
        }
        for (Map.Entry<String, LValue> e : map.entrySet()) {
            Cand c = toCand(e.getValue(), e.getKey());
            if (c != null) {
                return c;
            }
        }
        return null;
    }

    /**
     * 从候选树出发沿"真孩子"走一遍，记录被当作孩子指向的地址（被指向的都不是根）。
     * 线索（ltag/rtag=1）不算孩子；无 ltag/rtag 字段的普通二叉树按"所有指针都是孩子"。
     */
    private void collectChildTargets(CType.Struct st, int root, Set<Integer> hasParent) {
        int lOff = aliasOffset(st, "lchild");
        int rOff = aliasOffset(st, "rchild");
        if (lOff < 0 || rOff < 0) {
            return;
        }
        int ltagOff = fieldOffset(st, "ltag");
        int rtagOff = fieldOffset(st, "rtag");
        Set<Integer> seen = new HashSet<>();
        ArrayDeque<Integer> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty() && seen.size() < MAX_NODES * 4) {
            int a = stack.pop();
            if (a == 0 || !seen.add(a)) {
                continue;
            }
            int l = mem.readInt(a + lOff);
            if (l != 0 && !(ltagOff >= 0 && mem.readInt(a + ltagOff) == 1)) {
                hasParent.add(l);
                stack.push(l);
            }
            int r = mem.readInt(a + rOff);
            if (r != 0 && !(rtagOff >= 0 && mem.readInt(a + rtagOff) == 1)) {
                hasParent.add(r);
                stack.push(r);
            }
        }
    }

    /** 根标记文字（TASK-0027 §二-4）：真实变量名；拿不到名字回退「根」。 */
    private static String rootMarkName(String name) {
        return name == null || name.isBlank() ? "根" : name;
    }

    private static boolean isRootLikeName(String name) {
        return name != null && ROOT_LIKE_NAMES.contains(name.toLowerCase(java.util.Locale.ROOT));
    }

    private Cand toCand(LValue lv, String name) {
        if (lv == null) {
            return null;
        }
        CType.Struct st = asStructDeep(lv.type());
        if (st == null) {
            return null;
        }
        int lo = aliasOffset(st, "lchild");
        int ro = aliasOffset(st, "rchild");
        if (lo < 0 || ro < 0) {
            return null;
        }
        return new Cand(st, baseOf(lv), 0, name != null ? name : nameOf(lv));
    }

    /** 把"当前帧指针指向的结点"标成 active（遍历时能看见指针走到哪）。 */
    private void highlight(List<Event.Node> nodes, int hiAddr) {
        if (hiAddr == 0 || nodes.isEmpty()) {
            return;
        }
        String hid = idOf.apply(hiAddr);
        if (hid == null) {
            return;
        }
        for (int i = 0; i < nodes.size(); i++) {
            Event.Node n = nodes.get(i);
            if (n.id().equals(hid) && !"active".equals(n.state())) {
                nodes.set(i, new Event.Node(n.id(), n.label(), n.sub(), "active", n.addr()));
                return;
            }
        }
    }

    // ======================= 下标型二叉树（哈夫曼 / 教材顺序存储） =======================

    /**
     * 在作用域里找一个"用下标表示孩子的结构体"，并把它的数组画成树。
     *
     * <p>会看 {@code Ref(Ptr(结构体))} 这种二重包装——教材的
     * {@code void HuffmanCoding(HuffmanTree &HT, ...)} 就是这个形状，而 {@link #asStruct}
     * 只认一层，所以这里单独放宽，避免改动全局判定（那样会影响别的示例布局）。
     */
    private Event.Logic indexTreeAuto() {
        // 外层帧优先（TASK-0013 §三-1）：递归/被调用函数里的同名形参不能遮住整棵树的根
        for (Map<String, LValue> scope : List.of(outerRoots, vars)) {
            for (Map.Entry<String, LValue> en : scope.entrySet()) {
                LValue lv = en.getValue();
                CType.Struct st = asStructDeep(lv.type());
                if (st == null || !isIndexTree(st)) {
                    continue;
                }
                int base = baseOf(lv);
                if (base == 0) {
                    continue;               // 这一层还没拿到指针，换下一层
                }
                Event.Logic got = treeByIndex(st, base, baseOfCur(st), en.getKey());
                if (got != null) {
                    return got;
                }
            }
        }
        return null;
    }

    /** 当前帧里同名字段指针的地址（下标型树的高亮目标）；找不到或为空返回 0。 */
    private int baseOfCur(CType.Struct st) {
        for (LValue lv : vars.values()) {
            CType.Struct s2 = asStructDeep(lv.type());
            if (s2 != null && s2.def == st.def) {
                int v = baseOf(lv);
                if (v != 0) {
                    return v;
                }
            }
        }
        return 0;
    }

    /** 比 {@link #asStruct} 多解一层：{@code Ref(Ptr(Struct))}。 */
    private static CType.Struct asStructDeep(CType t) {
        if (t instanceof CType.Ref r) {
            return asStruct(r.base);
        }
        return asStruct(t);
    }

    /** 结构体是否"用 int 下标表示孩子"（lchild/rchild 或别名，且类型是整型而不是指针）。 */
    private boolean isIndexTree(CType.Struct st) {
        int l = aliasOffset(st, "lchild");
        int r = aliasOffset(st, "rchild");
        if (l < 0 || r < 0) {
            return false;
        }
        CType lt = fieldTypeOf(st, "lchild");
        CType rt = fieldTypeOf(st, "rchild");
        return isIntLike(lt) && isIntLike(rt);
    }

    private static boolean isIntLike(CType t) {
        return t == CType.INT || (t instanceof CType.Prim && t.size() == 4);
    }

    /** 按别名组取字段的<b>真实类型</b>（aliasOffset 只给偏移）。 */
    private static CType fieldTypeOf(CType.Struct st, String canonical) {
        for (String[] group : FIELD_ALIASES) {
            if (!group[0].equals(canonical)) {
                continue;
            }
            for (String name : group) {
                FieldInfo f = st.def.fields.get(name);
                if (f != null) {
                    return f.type;
                }
            }
        }
        return null;
    }

    /**
     * 按下标连边：结点 i 在 {@code base + i*sizeof(结构体)}，孩子是 {@code lchild[i] / rchild[i]}，
     * {@code 0}（或 {@code -1}）表示空；{@code parent[i]} 为 {@code 0/-1} 且有孩子者即根。
     *
     * @return 判不出（元素数 < 2、找不到根、结点数 < 2）时返回 {@code null}，由调用方退回指针型/块列表
     */
    private Event.Logic treeByIndex(CType.Struct st, int base, int hiAddr, String varName) {
        if (base == 0) {
            return null;
        }
        Mem.Block b = mem.find(base);
        int count = b == null ? 0 : b.count;
        if (count < 2 || st.size() <= 0) {
            return null;
        }
        int es = st.size();
        int lOff = aliasOffset(st, "lchild");
        int rOff = aliasOffset(st, "rchild");
        int pOff = fieldOffset(st, "parent");
        int wOff = weightOffset(st);

        int root = -1;
        for (int i = 0; i < count; i++) {
            int a = base + i * es;
            int parent = pOff < 0 ? 0 : mem.readInt(a + pOff);
            boolean noParent = parent == 0 || parent == -1;
            int l = mem.readInt(a + lOff);
            int r = mem.readInt(a + rOff);
            boolean hasChild = (l != 0 && l != -1) || (r != 0 && r != -1);
            if (noParent && hasChild) {
                root = i;               // 多个候选时取下标最大的（最近合并出来的那个）
            }
        }
        if (root < 0) {
            return null;
        }
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();
        Set<Integer> visited = new LinkedHashSet<>();
        String rootId = walkIndex(st, base, es, count, root, lOff, rOff, wOff,
                nodes, edges, visited, 0);
        if (rootId == null) {
            return null;
        }
        // 索引树没有名为 T 的变量：根标记写「数组变量名[根下标]」（拿不到数组名用「根[下标]」）
        marks.add(new Event.Mark(rootId, rootMarkName(varName) + "[" + root + "]", "top"));
        return new Event.Logic(Event.Layout.TREE, nodes, edges, marks,
                "逻辑结构：" + T(Term.BINARY_TREE_INDEXED) + Terms.colon()
                        + "lchild/rchild 存的是下标，0 表示空" + Terms.rparen());
    }

    private String walkIndex(CType.Struct st, int base, int es, int count, int idx,
                             int lOff, int rOff, int wOff,
                             List<Event.Node> nodes, List<Event.Edge> edges,
                             Set<Integer> visited, int depth) {
        if (idx <= 0 || idx >= count || depth > 20 || visited.contains(idx)
                || nodes.size() > MAX_NODES) {
            return null;
        }
        visited.add(idx);
        int addr = base + idx * es;
        String id = idOf.apply(addr);
        if (id == null) {
            return null;
        }
        String label = wOff >= 0 ? String.valueOf(mem.readInt(addr + wOff))
                : nodeLabel(st, addr);
        nodes.add(new Event.Node(id, label, "[" + idx + "]"
                , stateOf(addr, pointerValues(), false), addr));
        int l = mem.readInt(addr + lOff);
        if (l != 0 && l != -1) {
            String lid = walkIndex(st, base, es, count, l, lOff, rOff, wOff,
                    nodes, edges, visited, depth + 1);
            if (lid != null) {
                edges.add(new Event.Edge(id, lid, "lchild", ""));
            }
        }
        int r = mem.readInt(addr + rOff);
        if (r != 0 && r != -1) {
            String rid = walkIndex(st, base, es, count, r, lOff, rOff, wOff,
                    nodes, edges, visited, depth + 1);
            if (rid != null) {
                edges.add(new Event.Edge(id, rid, "rchild", ""));
            }
        }
        return id;
    }

    /** 权值字段（哈夫曼的 weight）——用于结点标签。 */
    private static int weightOffset(CType.Struct st) {
        for (String n : new String[]{"weight", "w", "freq"}) {
            FieldInfo f = st.def.fields.get(n);
            if (f != null && isIntLike(f.type)) {
                return f.offset;
            }
        }
        return -1;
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
        nodes.add(new Event.Node(id, nodeLabel(st, addr), hex(addr), stateOf(addr, ptrs, false), addr));
        int lOff = aliasOffset(st, "lchild");
        int rOff = aliasOffset(st, "rchild");
        int ltagOff = fieldOffset(st, "ltag");
        int rtagOff = fieldOffset(st, "rtag");
        if (lOff >= 0) {
            int la = mem.readInt(addr + lOff);
            boolean lThread = ltagOff >= 0 && mem.readInt(addr + ltagOff) == 1;
            if (lThread) {
                // 线索（TASK-0024 §二-3）：指向的结点可能已访问（甚至祖先）——照样补一条 thread 边，
                // 视图画虚线；不参与递归/父子结构（根本不进 children）
                addThreadEdge(id, la, edges);
            } else {
                String lid = walkTree(st, la, nodes, edges, ptrs, depth + 1);
                if (lid != null) {
                    edges.add(new Event.Edge(id, lid, "lchild", ""));
                }
            }
        }
        if (rOff >= 0) {
            int ra = mem.readInt(addr + rOff);
            boolean rThread = rtagOff >= 0 && mem.readInt(addr + rtagOff) == 1;
            if (rThread) {
                addThreadEdge(id, ra, edges);
            } else {
                String rid = walkTree(st, ra, nodes, edges, ptrs, depth + 1);
                if (rid != null) {
                    edges.add(new Event.Edge(id, rid, "rchild", ""));
                }
            }
        }
        return id;
    }

    /** 线索边：目标地址有对应结点才画（NULL 线索 0 不画）。 */
    private void addThreadEdge(String fromId, int targetAddr, List<Event.Edge> edges) {
        if (targetAddr == 0) {
            return;
        }
        String tid = idOf.apply(targetAddr);
        if (tid != null) {
            edges.add(new Event.Edge(fromId, tid, "thread", ""));
        }
    }

    // ============================ 条形图（排序 / 查找） ============================

    /** 游标变量名：这些整数变量的值被标在柱子头顶（i / j / pivot / min …）。 */
    private static final Set<String> CURSORS =
            Set.of("i", "j", "k", "p", "q", "min", "pivot", "low", "high", "mid", "left", "right");

    /**
     * 一维整型数组 → 条形图。
     *
     * <p>四种状态全部来自执行事实，没有一个是“为了让画面好看”编出来的：
     * <ul>
     *   <li>{@code swap}：本帧刚被写入（红）</li>
     *   <li>{@code active}：本帧刚被读取，即正在比较（黄）</li>
     *   <li>{@code done}：<b>已经在最终位置</b>（绿）——判据是
     *       {@code 左边全部 ≤ a[k] ≤ 右边全部}。排序算法只做置换，满足这条的元素
     *       此后不可能再动，所以它是“已就位”的充分条件，不是估计</li>
     *   <li>{@code normal}：其余（灰）</li>
     * </ul>
     */
    private Event.Logic bars(String preferredRoot) {
        LValue arr = findIntArray(preferredRoot);
        if (arr == null) {
            return Event.Logic.EMPTY;
        }
        CType.Arr at = (CType.Arr) arr.type();
        int total = at.len;
        // 柱子太多会糊成一片：只画前 MAX_BARS 个，并在 caption 里写清总长
        int n = Math.min(total, MAX_BARS);
        int base = arr.addr();
        int es = Math.max(1, at.elem.size());
        int[] v = new int[n];
        for (int i = 0; i < n; i++) {
            v[i] = mem.readInt(base + i * es);
        }
        // 前缀最大 / 后缀最小：O(n) 判定“已在最终位置”
        int[] pre = new int[n];
        int[] suf = new int[n];
        int mx = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            mx = Math.max(mx, v[i]);
            pre[i] = mx;
        }
        int mn = Integer.MAX_VALUE;
        for (int i = n - 1; i >= 0; i--) {
            mn = Math.min(mn, v[i]);
            suf[i] = mn;
        }
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Mark> marks = new ArrayList<>();
        for (int i = 0; i < n && i < MAX_NODES; i++) {
            int addr = base + i * es;
            String state;
            if (wroteAddrs.contains(addr)) {
                state = "swap";
            } else if (readAddrs.contains(addr)) {
                state = "active";
            } else if ((i == 0 || pre[i - 1] <= v[i]) && (i == n - 1 || v[i] <= suf[i + 1])) {
                state = "done";
            } else {
                state = "normal";
            }
            String id = String.valueOf(i);
            nodes.add(new Event.Node(id, String.valueOf(v[i]), String.valueOf(i), state, addr));
        }
        // 游标：可见的整数变量里，名字像游标且值落在下标范围内
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            if (!CURSORS.contains(e.getKey())) {
                continue;
            }
            if (e.getValue().type() != CType.INT) {
                continue;
            }
            int idx = e.getValue().get().asInt();
            if (idx >= 0 && idx < n) {
                marks.add(new Event.Mark(String.valueOf(idx), e.getKey(), "top"));
            }
        }
        String span = total > n
                ? "a[0.." + (n - 1) + "]（共 n=" + total + "，显示前 " + n + "）"
                : "a[0.." + (n - 1) + "]";
        return new Event.Logic(Event.Layout.BARS, nodes, List.of(), marks,
                T(Term.BARS) + " " + span + "　灰=未处理 黄=比较中 红=本帧写入 绿=已在最终位置");
    }

    /** 找一维整型数组变量：优先启动配置指定的名字，其次“本帧写过”的那个，最后取最长的一个。 */
    private LValue findIntArray(String preferred) {
        if (preferred != null && arrays.get(preferred) != null
                && arrays.get(preferred).type() instanceof CType.Arr a && a.elem == CType.INT) {
            return arrays.get(preferred);
        }
        LValue best = null;
        for (Map.Entry<String, LValue> e : arrays.entrySet()) {
            if (!(e.getValue().type() instanceof CType.Arr a) || a.elem != CType.INT) {
                continue;
            }
            if (best == null) {
                best = e.getValue();
                continue;
            }
            int curLen = ((CType.Arr) best.type()).len;
            boolean curTouched = touched(best);
            if (touched(e.getValue()) && !curTouched) {
                best = e.getValue();
            } else if (touched(e.getValue()) == curTouched && a.len > curLen) {
                best = e.getValue();
            }
        }
        return best;
    }

    private boolean touched(LValue lv) {
        int base = lv.addr();
        for (int a : wroteAddrs) {
            if (a >= base && a < base + Math.max(1, lv.type().size())) {
                return true;
            }
        }
        return false;
    }

    // ============================ 三元组表（教材 4.3） ============================

    /** 结构体里含「三元组数组」字段：元素结构体有 i / j / e 之类的三个字段。 */
    private boolean anyTripleTable() {
        return findTripleArray() != null;
    }

    private LValue findTripleArray() {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            CType.Struct st = asStruct(e.getValue().type());
            if (st == null) {
                continue;
            }
            for (FieldInfo f : st.def.fields.values()) {
                if (f.type instanceof CType.Arr a && asStruct(a.elem) != null && isTriple(a.elem)) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    private static boolean isTriple(CType t) {
        CType.Struct st = asStruct(t);
        return st != null && st.def.fields.containsKey("i") && st.def.fields.containsKey("j")
                && st.def.fields.containsKey("e");
    }

    /**
     * 三元组表 → GRID 表格（i / j / e 三列）。
     *
     * <p>复用 GRID 而<b>不</b>新开布局：行 = 第几个非零元，列 = 三个字段，
     * 这样示例 11 的逻辑视图不再是空的（TASK-0003 验收 §5-①）。
     */
    private Event.Logic tripleTable() {
        LValue lv = findTripleArray();
        if (lv == null) {
            return Event.Logic.EMPTY;
        }
        CType.Struct host = asStruct(lv.type());
        if (host == null) {
            return Event.Logic.EMPTY;
        }
        FieldInfo dataF = null;
        for (FieldInfo f : host.def.fields.values()) {
            if (f.type instanceof CType.Arr a && asStruct(a.elem) != null && isTriple(a.elem)) {
                dataF = f;
                break;
            }
        }
        if (dataF == null) {
            return Event.Logic.EMPTY;
        }
        CType.Arr arr = (CType.Arr) dataF.type;
        CType.Struct tri = asStruct(arr.elem);
        int base = lv.addr() + dataF.offset;
        int es = Math.max(1, arr.elem.size());
        int tu = arr.len;
        FieldInfo tuF = host.def.fields.get("tu");
        if (tuF != null) {
            int declared = mem.readInt(lv.addr() + tuF.offset);
            if (declared > 0) {
                tu = Math.min(tu, declared);
            }
        }
        FieldInfo iF = tri.def.fields.get("i");
        FieldInfo jF = tri.def.fields.get("j");
        FieldInfo eF = tri.def.fields.get("e");
        List<Event.Node> nodes = new ArrayList<>();
        String[] cols = {"i", "j", "e"};
        FieldInfo[] fs = {iF, jF, eF};
        for (int r = 1; r <= tu && r < MAX_NODES; r++) {
            for (int c = 0; c < 3; c++) {
                int v = fs[c] == null ? 0 : (fs[c].type == CType.CHAR
                        ? mem.readByte(base + r * es + fs[c].offset) & 0xFF
                        : mem.readInt(base + r * es + fs[c].offset));
                int tAddr = fs[c] == null ? 0 : base + r * es + fs[c].offset;
                nodes.add(new Event.Node("t" + r + "_" + c, String.valueOf(v),
                        "[" + (r - 1) + "][" + c + "]", "normal", tAddr));
            }
        }
        List<Event.Mark> marks = new ArrayList<>();
        marks.add(new Event.Mark("hdr0", "i", "col"));
        marks.add(new Event.Mark("hdr1", "j", "col"));
        marks.add(new Event.Mark("hdr2", "e", "col"));
        return new Event.Logic(Event.Layout.GRID, nodes, List.of(), marks,
                T(Term.TRIPLE_TABLE) + " " + cols[0] + " / " + cols[1] + " / " + cols[2]
                        + "（共 " + tu + " 个非零元，行号 = 第几个非零元）");
    }

    // ============================ 图（邻接矩阵） ============================

    private Event.Logic graphMatrix(LValue lv, Boolean directedOverride) {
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
        int[][] w = new int[n][m];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                w[i][j] = mem.readInt(base + arcs.offset + (i * stride + j) * 4);
            }
        }
        boolean weighted = false;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                if (w[i][j] != 0 && w[i][j] != 1) {
                    weighted = true;
                }
            }
        }
        // 对称与否必须"填满之后再比"：边填边比会把还没读到的格子当成 0
        boolean symmetric = true;
        for (int i = 0; i < n && symmetric; i++) {
            for (int j = 0; j < m; j++) {
                if (w[i][j] != w[j][i]) {
                    symmetric = false;
                    break;
                }
            }
        }
        // 方向：显式配置优先；否则"矩阵不对称 ⇒ 有向"（技术债 #3 的偿还点）
        boolean directed = directedOverride != null ? directedOverride : !symmetric;

        Set<Integer> ptrs = pointerValues();
        List<Event.Node> nodes = new ArrayList<>();
        List<Event.Edge> edges = new ArrayList<>();
        boolean[] visited = visitedFlags(n);
        int[] comp = components(n);                 // 并查集/集合数组推导出的连通块（可选）
        int touchedV = touchedVertex();

        for (int i = 0; i < n && i < MAX_NODES; i++) {
            String label = String.valueOf((char) ('A' + i));
            if (vexs != null && vexs.type instanceof CType.Arr va) {
                label = labelAt(base + vexs.offset + i * va.elem.size(), va.elem);
            }
            String state = "normal";
            if (visited[i]) {
                state = "done";
            } else if (comp != null) {
                if (i == touchedV) {
                    state = "active";
                } else if (setSize(comp, comp[i]) > 1) {
                    state = "done";                 // 已经并进某个多元素集合
                }
            }
            nodes.add(new Event.Node("v" + i, label, "[" + i + "]", state));
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                if (i == j || w[i][j] == 0) {
                    continue;
                }
                if (!directed && j < i) {
                    continue;                        // 无向图：只画一次
                }
                String label = !weighted ? "" : String.valueOf(w[i][j]);
                // 边状态：有 closedge 的是 Prim，有 dist/path 的是 Dijkstra，都没有就 normal
                String est = lookup("closedge") != null
                        ? primEdgeState(i, j, w, 0)
                        : dijkstraEdgeState(i, j, n);
                edges.add(new Event.Edge("v" + i, "v" + j, "graph", label, est));
            }
        }
        return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                "逻辑结构：" + T(Term.GRAPH) + "（" + (directed ? T(Term.DIRECTED) : T(Term.UNDIRECTED)) + "，" + n + " 个顶点，"
                        + edges.size() + " 条边）");
    }

    /**
     * 从示例自己的并查集数组（{@code set[]} / {@code parent[]} / {@code uf[]}）算出连通块编号。
     *
     * <p>没有这类数组就返回 null（图仍然照画，只是不做集合着色）。
     */
    private int[] components(int n) {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            String name = e.getKey();
            if (!name.equals("set") && !name.equals("parent") && !name.equals("uf")
                    && !name.equals("father")) {
                continue;
            }
            if (!(e.getValue().type() instanceof CType.Arr a) || a.len < n || a.elem != CType.INT) {
                continue;
            }
            int base = e.getValue().addr();
            int[] out = new int[n];
            for (int i = 0; i < n; i++) {
                int p = mem.readInt(base + i * a.elem.size());
                int guard = 0;
                while (p >= 0 && p < n && p != i && guard++ < n) {
                    int np = mem.readInt(base + p * a.elem.size());
                    if (np == p) {
                        break;
                    }
                    i = i;
                    p = np;
                }
                out[i] = (p >= 0 && p < n) ? p : i;
            }
            return out;
        }
        return null;
    }

    /** 变量名（按对象身份找；找不到返回 null）。 */
    private String nameOf(LValue lv) {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            if (e.getValue() == lv) {
                return e.getKey();
            }
        }
        for (Map.Entry<String, LValue> e : arrays.entrySet()) {
            if (e.getValue() == lv) {
                return e.getKey();
            }
        }
        return null;
    }

    /** 某个集合里有多少个顶点（用于判断"已并入多元素集合"）。 */
    private static int setSize(int[] comp, int root) {
        int c = 0;
        for (int v : comp) {
            if (v == root) {
                c++;
            }
        }
        return c;
    }

    /** 本帧被写过的那个集合单元格对应的顶点下标（没有则 -1）。 */
    private int touchedVertex() {
        for (Map.Entry<String, LValue> e : vars.entrySet()) {
            String name = e.getKey();
            if (!name.equals("set") && !name.equals("parent") && !name.equals("uf")
                    && !name.equals("father")) {
                continue;
            }
            if (!(e.getValue().type() instanceof CType.Arr a) || a.elem != CType.INT) {
                continue;
            }
            int base = e.getValue().addr();
            for (int i = 0; i < a.len; i++) {
                if (wroteAddrs.contains(base + i * a.elem.size())) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * Kruskal 的边状态（从 {@code set[]} 推导，不看示例的 printf）。
     *
     * <ul>
     *   <li>本帧正在判定的那条边（当前帧局部变量 {@code i} 指向的边）+ 本帧写过 {@code set[]} ⇒ {@code done}（选中）</li>
     *   <li>正在判定、但本帧没写 set ⇒ {@code active}（这一帧正在判它）</li>
     *   <li>两端已经连通 ⇒ {@code dim}（Kruskal 不会再选它，等同"被拒"）</li>
     *   <li>其余 ⇒ {@code normal}</li>
     * </ul>
     */
    private String kruskalEdgeState(int edgeIndex, int u, int v, int[] comp, int touchedV) {
        if (comp == null) {
            return "normal";
        }
        boolean judged = localInt("i") == edgeIndex;
        boolean interior = u >= 0 && u < comp.length && v >= 0 && v < comp.length
                && comp[u] == comp[v];
        // 只有"真的发生了合并"才算选中：初始化时 set[i] = i 也是写 set[]，但那不是并集
        int[] raw = intArray("set", comp.length);
        boolean realUnion = touchedV >= 0 && raw != null && touchedV < raw.length
                && raw[touchedV] != touchedV;
        if (judged && realUnion) {
            return "done";                 // 本帧刚把它并进生成树
        }
        if (judged && !interior) {
            return "active";               // 正在判定（尚未决定）
        }
        if (interior) {
            return "dim";                  // 两端已连通：会被拒
        }
        return "normal";
    }

    /**
     * Dijkstra 的边状态（从 {@code dist[]} / {@code path[]} 推导）。
     *
     * <ul>
     *   <li>本帧写过的 {@code dist[j]} 且 {@code path[j] == i} ⇒ {@code active}（正在松弛这条边）</li>
     *   <li>{@code path[j] == i} 且 {@code dist[j] == dist[i] + w} ⇒ {@code done}（最短路树上的边）</li>
     *   <li>其余 ⇒ {@code normal}</li>
     * </ul>
     */
    private String dijkstraEdgeState(int i, int j, int n) {
        int[] dist = intArray("dist", n);
        int[] path = intArray("path", n);
        if (dist == null || path == null || j >= path.length) {
            return "normal";
        }
        if (path[j] != i) {
            return "normal";
        }
        int distBase = arrBase("dist");
        if (distBase > 0 && wroteAddrs.contains(distBase + j * 4)) {
            return "active";               // 本帧刚松弛了 j
        }
        return "done";                     // j 的前驱是 i：这条边在最短路树上
    }

    /** 读一个整型局部/全局变量的值（找不到返回 Integer.MIN_VALUE 这种不可能的下标）。 */
    private int localInt(String name) {
        LValue lv = lookup(name);
        if (lv == null || lv.type() != CType.INT) {
            return Integer.MIN_VALUE;
        }
        return lv.get().asInt();
    }

    /** 读一个 int 数组（长度至少 n），找不到返回 null。 */
    private int[] intArray(String name, int n) {
        LValue lv = lookup(name);
        if (lv == null || !(lv.type() instanceof CType.Arr a) || a.elem != CType.INT || a.len < n) {
            return null;
        }
        int base = lv.addr();
        int[] out = new int[a.len];
        for (int i = 0; i < a.len; i++) {
            out[i] = mem.readInt(base + i * Math.max(1, a.elem.size()));
        }
        return out;
    }

    /** int 数组的基址（找不到返回 -1）。 */
    private int arrBase(String name) {
        LValue lv = lookup(name);
        return lv == null ? -1 : lv.addr();
    }

    /** 先查可见变量，再查外层帧（UnionSet 里要用到 Kruskal 的 i）。 */
    private LValue lookup(String name) {
        LValue lv = vars.get(name);
        if (lv == null) {
            lv = outer.get(name);
        }
        if (lv == null) {
            lv = arrays.get(name);
        }
        return lv;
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

    private Event.Logic graphAdjoint(LValue lv, Boolean directedOverride) {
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
        int[] comp = components(n);
        int touchedV = touchedVertex();
        boolean[][] has = new boolean[n][n];
        int[][] weight = new int[n][n];

        for (int i = 0; i < n && i < MAX_NODES; i++) {
            String label = labelAt(base + verts.offset + i * vst.size(), vst.def.fields.get("data") == null
                    ? CType.INT : vst.def.fields.get("data").type);
            String state = "normal";
            if (visited[i]) {
                state = "done";
            } else if (comp != null) {
                if (i == touchedV) {
                    state = "active";
                } else if (setSize(comp, comp[i]) > 1) {
                    state = "done";
                }
            }
            nodes.add(new Event.Node("v" + i, label, "[" + i + "]", state));

            FieldInfo first = vst.def.fields.get("firstarc");
            if (first == null) {
                continue;
            }
            int p = mem.readInt(base + verts.offset + i * vst.size() + first.offset);
            int guard = 0;
            while (p != 0 && guard++ < MAX_NODES * 2) {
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
                FieldInfo wf = ast.def.fields.get("weight");
                int wt = wf == null ? 0 : mem.readInt(p + wf.offset);
                if (j >= 0 && j < n) {
                    has[i][j] = true;
                    weight[i][j] = wt;
                }
                p = mem.readInt(p + nxt.offset);
            }
        }

        boolean weighted = false;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (has[i][j] && weight[i][j] != 0 && weight[i][j] != 1) {
                    weighted = true;
                }
            }
        }
        // 方向：显式配置优先；否则"存在单向弧 ⇒ 有向"
        boolean symmetric = true;
        for (int i = 0; i < n && symmetric; i++) {
            for (int j = 0; j < n; j++) {
                if (has[i][j] != has[j][i]) {
                    symmetric = false;
                    break;
                }
            }
        }
        boolean directed = directedOverride != null ? directedOverride : !symmetric;

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (!has[i][j]) {
                    continue;
                }
                if (!directed && j < i) {
                    continue;                       // 无向图：一条边只画一次
                }
                String label = !weighted ? "" : String.valueOf(weight[i][j]);
                edges.add(new Event.Edge("v" + i, "v" + j, "graph", label));
            }
        }
        return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                "逻辑结构：" + T(Term.GRAPH_ADJLIST) + "（" + (directed ? T(Term.DIRECTED) : T(Term.UNDIRECTED)) + "，" + n + " 个顶点，"
                        + edges.size() + " 条边）");
    }

    /**
     * 边集数组形态的图（Kruskal 的 {@code EdgeGraph}）：{@code vexs[]} + {@code edges[]{u,v,w}}。
     *
     * <p>每条边只存一次，所以不需要像邻接矩阵那样去重。
     */
    private Event.Logic graphEdgeSet(LValue lv, Boolean directedOverride) {
        CType.Struct st = asStruct(lv.type());
        if (st == null) {
            return blockList();
        }
        int base = baseOf(lv);
        FieldInfo vexs = st.def.fields.get("vexs");
        FieldInfo efs = st.def.fields.get("edges");
        if (efs == null || !(efs.type instanceof CType.Arr ea) || asStruct(ea.elem) == null) {
            return blockList();
        }
        CType.Struct est = asStruct(ea.elem);
        FieldInfo fu = est.def.fields.get("u");
        FieldInfo fv = est.def.fields.get("v");
        FieldInfo fw = est.def.fields.get("w");
        if (fu == null || fv == null) {
            return blockList();
        }
        int n = 0;
        FieldInfo vnF = st.def.fields.get("vexnum");
        if (vnF != null) {
            n = mem.readInt(base + vnF.offset);
        }
        if (n <= 0 && vexs != null && vexs.type instanceof CType.Arr va) {
            n = va.len;
        }
        int m = ea.len;
        FieldInfo anF = st.def.fields.get("arcnum");
        if (anF != null) {
            int declared = mem.readInt(base + anF.offset);
            if (declared > 0) {
                m = Math.min(m, declared);
            }
        }
        List<Event.Node> nodes = new ArrayList<>();
        int[] comp = components(n);
        int touchedV = touchedVertex();
        int es = Math.max(1, ea.elem.size());
        int ebase = base + efs.offset;
        // 哪些顶点真的出现在边里（没出现的不画，避免 MAXV 的空位画一堆无名点）
        boolean[] used = new boolean[Math.max(1, n)];
        int[][] triple = new int[m][3];
        for (int i = 0; i < m; i++) {
            int u = mem.readInt(ebase + i * es + fu.offset);
            int v = mem.readInt(ebase + i * es + fv.offset);
            triple[i][0] = u;
            triple[i][1] = v;
            triple[i][2] = fw == null ? 0 : mem.readInt(ebase + i * es + fw.offset);
            if (u >= 0 && u < used.length) {
                used[u] = true;
            }
            if (v >= 0 && v < used.length) {
                used[v] = true;
            }
        }
        for (int i = 0; i < n && i < MAX_NODES; i++) {
            String label = String.valueOf((char) ('A' + i));
            if (vexs != null && vexs.type instanceof CType.Arr va) {
                label = labelAt(base + vexs.offset + i * va.elem.size(), va.elem);
            }
            String state = "normal";
            if (comp != null) {
                if (i == touchedV) {
                    state = "active";
                } else if (setSize(comp, comp[i]) > 1) {
                    state = "done";
                }
            }
            nodes.add(new Event.Node("v" + i, label, "[" + i + "]", state));
        }
        boolean weighted = false;
        for (int i = 0; i < m; i++) {
            if (triple[i][2] != 0 && triple[i][2] != 1) {
                weighted = true;
            }
        }
        List<Event.Edge> edges = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            int u = triple[i][0];
            int v = triple[i][1];
            if (u < 0 || v < 0 || u >= n || v >= n) {
                continue;
            }
            String label = !weighted ? "" : String.valueOf(triple[i][2]);
            edges.add(new Event.Edge("v" + u, "v" + v, "graph", label,
                    kruskalEdgeState(i, u, v, comp, touchedV)));
        }
        boolean directed = directedOverride != null && directedOverride;
        return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                "逻辑结构：" + T(Term.GRAPH) + "（" + (directed ? T(Term.DIRECTED) : T(Term.UNDIRECTED)) + "，" + T(Term.EDGE_ARRAY) + "，" + n + " 个顶点，"
                        + edges.size() + " 条边）");
    }

    /** 裸邻接矩阵最多多少个顶点出图（再大就挤成一团，仍画表格）。 */
    private static final int BARE_MATRIX_MAX = 12;

    /**
     * 裸二维邻接矩阵 {@code int g[N][N]} → 图（TASK-0009 §二-1）。
     *
     * <p>判定四条缺一不可：① 二维 int 数组；② 方阵且 n ≥ 2；③ 对角线全 0（邻接矩阵的定义）；
     * ④ 非对角非 0 的比例 ≥ 1/3（避免把"全 0 初始化"当图）。n > 12 不出图（仍走表格）。
     *
     * <p><b>哨兵值</b>：学生常用 999/9999 表示"不可达"。若最大值 ≥ 10× 次大值、且出现在
     * 至少 1/4 的非对角单元里，就把它当"无边"而非权重——否则整张图会变成人人相连的 999 边。
     *
     * <p>矩阵对称 ⇒ 无向（只画一次）；非对称 ⇒ 有向（保留方向）。
     */
    private Event.Logic bareMatrixGraph() {
        for (Map.Entry<String, LValue> e : arrays.entrySet()) {
            LValue lv = e.getValue();
            if (!(lv.type() instanceof CType.Arr rows) || !(rows.elem instanceof CType.Arr cols)
                    || cols.elem != CType.INT) {
                continue;
            }
            int n = rows.len;
            int m = cols.len;
            if (n != m || n < 2) {
                continue;                            // 非方阵不算邻接矩阵
            }
            if (n > BARE_MATRIX_MAX) {
                continue;                            // 太大仍走 GRID
            }
            int base = lv.addr();
            int stride = m;
            int[][] g = new int[n][n];
            boolean diagZero = true;
            int nonZero = 0;
            int offDiag = 0;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    g[i][j] = mem.readInt(base + (i * stride + j) * 4);
                    if (i == j) {
                        if (g[i][j] != 0) {
                            diagZero = false;
                        }
                    } else {
                        offDiag++;
                        if (g[i][j] != 0) {
                            nonZero++;
                        }
                    }
                }
            }
            if (!diagZero || offDiag == 0 || nonZero * 3 < offDiag) {
                continue;                            // 对角非 0 / 非 0 太少：不是邻接矩阵
            }
            // 距离矩阵（TASK-0012 §二-3）：方阵 + 对角全 0 + 有单元格被**反复改写**
            // ⇒ 这是 Floyd / 最短路在逐轮松弛，不是邻接关系，应看矩阵表格而不是图。
            // 距离矩阵判定按**整段**（TASK-0013 §三-2）：一旦某帧观察到数值变化，本段执行
            // 之后一律按表格显示；还没观察到时先按邻接矩阵出图。只允许切一次，不回切。
            if (distanceLock[0] || distanceMatrixEvidence(base, n, stride)) {
                distanceLock[0] = true;
                return grid(lv, "逻辑结构：" + T(Term.MATRIX_TABLE) + "（" + e.getKey() + "[" + n + "][" + n
                        + "]：数值随执行逐轮变化，判定为" + T(Term.DISTANCE_MATRIX) + "，不是邻接矩阵）");
            }
            int sentinel = sentinelValue(g, n);
            boolean symmetric = true;
            for (int i = 0; i < n && symmetric; i++) {
                for (int j = 0; j < n; j++) {
                    if (isEdgeVal(g[i][j], sentinel) != isEdgeVal(g[j][i], sentinel)) {
                        symmetric = false;
                        break;
                    }
                }
            }
            boolean directed = !symmetric;
            boolean weighted = false;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    if (i != j && isEdgeVal(g[i][j], sentinel) && g[i][j] != 1) {
                        weighted = true;
                    }
                }
            }
            List<Event.Node> nodes = new ArrayList<>();
            boolean[] visited = visitedFlags(n);
            int[] comp = components(n);
            int touchedV = touchedVertex();
            for (int i = 0; i < n; i++) {
                String state = "normal";
                if (visited[i]) {
                    state = "done";
                } else if (comp != null) {
                    if (i == touchedV) {
                        state = "active";
                    } else if (setSize(comp, comp[i]) > 1) {
                        state = "done";
                    }
                }
                nodes.add(new Event.Node("v" + i, String.valueOf(i), "[" + i + "]", state));
            }
            List<Event.Edge> edges = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    if (i == j || !isEdgeVal(g[i][j], sentinel)) {
                        continue;
                    }
                    if (!directed && j < i) {
                        continue;
                    }
                    String label = weighted ? String.valueOf(g[i][j]) : "";
                    edges.add(new Event.Edge("v" + i, "v" + j, "graph", label,
                            primEdgeState(i, j, g, sentinel)));
                }
            }
            String note = sentinel != 0 ? "，已忽略哨兵值 " + sentinel : "";
            return new Event.Logic(Event.Layout.GRAPH, nodes, edges, List.of(),
                    "逻辑结构：" + T(Term.GRAPH) + "（" + (directed ? T(Term.DIRECTED) : T(Term.UNDIRECTED)) + "，裸邻接矩阵 "
                            + e.getKey() + "[" + n + "][" + n + "]，" + edges.size()
                            + " 条边" + note + "）");
        }
        return null;
    }

    /** 有几个单元格被写过 2 次以上（>=1 就说明这个矩阵在被逐轮松弛）。 */
    private boolean distanceMatrixEvidence(int base, int n, int stride) {
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (mem.writeCount(base + (i * stride + j) * 4) >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 该值算不算"有边"：非 0 且不是哨兵。 */
    private static boolean isEdgeVal(int v, int sentinel) {
        return v != 0 && v != sentinel;
    }

    /**
     * 猜"不可达"哨兵：最大值 ≥ 10× 次大值，且出现在至少 1/4 的非对角单元里。
     * 常见写法 999 / 9999 / 32767 都能命中；0/1 或 2/3/5 这种正常权值不会命中。
     */
    private static int sentinelValue(int[][] g, int n) {
        int max = 0;
        int second = 0;
        int maxCount = 0;
        int offDiag = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (i == j) {
                    continue;
                }
                offDiag++;
                int v = g[i][j];
                if (v > max) {
                    second = max;
                    max = v;
                } else if (v > second && v < max) {
                    second = v;
                }
                if (v == max) {
                    maxCount++;
                }
            }
        }
        // 重新数一遍 max 的出现次数（上面的计数在 max 变化时不准）
        // 注意：1 绝不能当哨兵 —— 0/1 邻接矩阵里的 1 就是"有边"
        if (max <= 1 || offDiag == 0) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (i != j && g[i][j] == max) {
                    count++;
                }
            }
        }
        boolean bigGap = second == 0 || max >= 10L * second;
        boolean frequent = count * 4 >= offDiag;
        return bigGap && frequent ? max : 0;
    }

    /**
     * Prim 的边状态：从 {@code closedge[]}（{@code {adjvex, lowcost}}）推导。
     *
     * <ul>
     *   <li>{@code lowcost == 0} 的顶点已并入生成树 ⇒ 它那条边 {@code done}</li>
     *   <li>候选里 {@code lowcost} 最小的那条 ⇒ {@code active}（下一步就要选它）</li>
     * </ul>
     */
    private String primEdgeState(int i, int j, int[][] g, int sentinel) {
        LValue cd = lookup("closedge");
        if (cd == null || !(cd.type() instanceof CType.Arr arr) || !(arr.elem instanceof CType.Struct st)) {
            return "normal";
        }
        FieldInfo adjF = st.def.fields.get("adjvex");
        FieldInfo lowF = st.def.fields.get("lowcost");
        if (adjF == null || lowF == null) {
            return "normal";
        }
        int base = cd.addr();
        int es = Math.max(1, arr.elem.size());
        int n = Math.min(arr.len, g.length);
        int bestJ = -1;
        int bestLow = Integer.MAX_VALUE;
        boolean hasCandidate = false;
        for (int k = 0; k < n; k++) {
            int lowProbe = mem.readInt(base + k * es + lowF.offset);
            if (lowProbe > 0) {
                hasCandidate = true;
            }
        }
        if (!hasCandidate) {
            return "normal";               // closedge 还没初始化完：这时候的 0 不代表"已并入"
        }
        for (int k = 0; k < n; k++) {
            int low = mem.readInt(base + k * es + lowF.offset);
            int adj = st.def.fields.get("adjvex").type == CType.CHAR
                    ? mem.readByte(base + k * es + adjF.offset) & 0xFF
                    : mem.readInt(base + k * es + adjF.offset);
            if (low == 0) {
                // 已并入：adjvex 那一列字符 'A'+v 对应的下标
                int from = (st.def.fields.get("adjvex").type == CType.CHAR ? adj - 'A' : adj);
                if ((from == i && k == j) || (from == j && k == i)) {
                    return "done";
                }
            } else if (low > 0 && low < bestLow) {
                bestLow = low;
                bestJ = k;
            }
        }
        if (bestJ >= 0) {
            int adj = st.def.fields.get("adjvex").type == CType.CHAR
                    ? mem.readByte(base + bestJ * es + adjF.offset) & 0xFF
                    : mem.readInt(base + bestJ * es + adjF.offset);
            int from = st.def.fields.get("adjvex").type == CType.CHAR ? adj - 'A' : adj;
            if ((from == i && bestJ == j) || (from == j && bestJ == i)) {
                return "active";
            }
        }
        return "normal";
    }

    // ============================ 二维表格 ============================

    private Event.Logic grid(LValue lv) {
        return grid(lv, null);
    }

    /** @param captionOverride 非空时替换默认 caption（距离矩阵要说明"这不是邻接矩阵"）。 */
    private Event.Logic grid(LValue lv, String captionOverride) {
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
                int cellAddr = base + (i * cols + j) * Math.max(1, elemSize);
                String lb = labelAt(cellAddr, elem);
                nodes.add(new Event.Node("g" + i + "_" + j, lb, "[" + i + "][" + j + "]",
                        "normal", cellAddr));
            }
        }
        return new Event.Logic(Event.Layout.GRID, nodes, List.of(), marks,
                captionOverride != null ? captionOverride
                        : "逻辑结构：" + T(Term.ARRAY_2D) + " " + (nameOf(lv) == null ? "" : nameOf(lv) + " ")
                                + "[" + rows + "][" + cols + "]（内存里是行主序的一维连续空间）");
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
            int slotAddr = base + arrF.offset + i * arr.elem.size();
            nodes.add(new Event.Node("s" + i,
                    labelAt(slotAddr, arr.elem),
                    "[" + i + "]", "normal", slotAddr));
        }
        return new Event.Logic(vertical ? Event.Layout.VLIST : Event.Layout.LIST, nodes, List.of(), marks,
                "逻辑结构：" + T(Term.SEQUENTIAL_LIST) + Terms.comma()
                        + n + " / " + arr.len + Terms.rparen());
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
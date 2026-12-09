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

    private LogicBuilder(Mem mem, Map<String, LValue> vars,
                        Map<String, LValue> arrays, Function<Integer, String> idOf,
                        java.util.function.IntPredicate isDone,
                        Set<Integer> readAddrs, Set<Integer> wroteAddrs) {
        this.mem = mem;
        this.vars = vars;
        this.arrays = arrays == null ? Map.of() : arrays;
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
                                    Event.Layout hint, String root,
                                    Function<Integer, String> idOf,
                                    java.util.function.IntPredicate isDone,
                                    Set<Integer> readAddrs, Set<Integer> wroteAddrs) {
        try {
            return new LogicBuilder(mem, vars, arrays, idOf, isDone, readAddrs, wroteAddrs)
                    .doBuild(hint, root);
        } catch (RuntimeException ex) {
            return Event.Logic.EMPTY;
        }
    }

    private Event.Logic doBuild(Event.Layout hint, String root) {
        if (hint == Event.Layout.BARS) {
            return bars(root);
        }
        if (hint == Event.Layout.TREE || (hint == null && (anyVarHas("lchild") || anyVarHas("left")))) {
            return tree(findVar(hint == Event.Layout.TREE ? root : null, "lchild", "left", "lc"));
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
        if (hint == Event.Layout.GRID) {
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
            nodes.add(new Event.Node(id, label, hex(cur), stateOf(cur, ptrs, false)));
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
        int lOff = aliasOffset(st, "lchild");
        int rOff = aliasOffset(st, "rchild");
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
            nodes.add(new Event.Node(id, String.valueOf(v[i]), String.valueOf(i), state));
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
                "条形图 " + span + "　灰=未处理 黄=比较中 红=本帧写入 绿=已在最终位置");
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
                nodes.add(new Event.Node("t" + r + "_" + c, String.valueOf(v),
                        "[" + (r - 1) + "][" + c + "]", "normal"));
            }
        }
        List<Event.Mark> marks = new ArrayList<>();
        marks.add(new Event.Mark("hdr0", "i", "col"));
        marks.add(new Event.Mark("hdr1", "j", "col"));
        marks.add(new Event.Mark("hdr2", "e", "col"));
        return new Event.Logic(Event.Layout.GRID, nodes, List.of(), marks,
                "三元组表 " + cols[0] + " / " + cols[1] + " / " + cols[2]
                        + "（共 " + tu + " 个非零元，行号 = 第几个非零元）");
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
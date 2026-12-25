/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.runtime;

import com.dsviz.core.check.Budget;
import com.dsviz.core.check.DsvizError;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.EventSink;
import com.dsviz.core.event.Kind;
import com.dsviz.core.parser.ast.Ast;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.FieldInfo;
import com.dsviz.core.type.TypeChecker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 树遍历解释器：执行 AST 并发射事件流。
 *
 * <p>事件发射时机（本项目约定，写进 PROJECT.md）：
 * <ul>
 *   <li><b>简单语句</b>（赋值 / 表达式 / 声明 / return）：执行<b>之后</b>发 STMT —— 帧里看到的是"这一步做完后的状态"；
 *   <li><b>控制语句</b>（if / while / for / switch / do）：在<b>判断之前</b>发 STMT —— 帧里看到的是"接下来要判断什么"，
 *       for/while 每轮各发一次；
 *   <li>块语句本身不发帧（否则每一层 {} 都会多一帧噪声）。
 * </ul>
 */
public final class Interpreter {

    /** 调用的实参：值参数用 {@code value}，引用参数用 {@code lv}。 */
    public record Arg(Value value, LValue lv) {
        public static Arg of(Value v) {
            return new Arg(v, null);
        }

        public static Arg ref(LValue lv) {
            return new Arg(null, lv);
        }
    }

    private static final class Frame {
        final String func;
        final int callLine;
        final int callCol;
        final Map<String, LValue> locals = new LinkedHashMap<>();
        final int stackMark;
        final int id;

        Frame(String func, int callLine, int callCol, int stackMark, int id) {
            this.func = func;
            this.callLine = callLine;
            this.callCol = callCol;
            this.stackMark = stackMark;
            this.id = id;
        }
    }

    private static final class ReturnSignal extends RuntimeException {
        final Value value;

        ReturnSignal(Value value) {
            super(null, null, false, false);
            this.value = value;
        }
    }

    private static final class BreakSignal extends RuntimeException {
        BreakSignal() {
            super(null, null, false, false);
        }
    }

    private static final class ContinueSignal extends RuntimeException {
        ContinueSignal() {
            super(null, null, false, false);
        }
    }

    /** {@code exit(status)}（TASK-0025）：跳穿所有帧、正常结束整个程序（不是错误）。 */
    private static final class ExitSignal extends RuntimeException {
        final int status;

        ExitSignal(int status) {
            super(null, null, false, false);
            this.status = status;
        }
    }

    private final Mem mem = new Mem();
    private final Allocator allocator = new Allocator();
    private final Budget budget;
    private final EventSink sink;
    private final String preambleText;

    private final Map<String, Ast.FuncDecl> funcs = new LinkedHashMap<>();
    private final Map<String, LValue> globals = new LinkedHashMap<>();
    private final Deque<Frame> frames = new ArrayDeque<>();
    private int frameSeq = 0;

    /**
     * 「结点归属哪个帧」：某个帧的指针形参指向结点 X 时，把 X 记在它名下。
     *
     * <p>用途只是给视图一个<b>真实</b>的“已完成”信号 —— 帧返回后，它名下的结点就标 done。
     * 这是从执行事实推导出来的，不是为了让画面好看而编造的状态（TASK-0003 §3.1-9 要求不得改 Event 契约）。
     */
    private final Map<Integer, Integer> nodeOwner = new LinkedHashMap<>();
    private final Set<Integer> returnedFrames = new LinkedHashSet<>();
    /** 比较次数（BARS 角上的计数，只算真的执行过的比较运算）。 */
    private int cmps = 0;

    /** scanf 的数据来源（默认没有：需要输入时报清楚的错）。 */
    private InputSource input = new InputSource.None();
    /** 确定性伪随机（默认种子 1）。 */
    private java.util.Random rand;
    private int seed = 1;

    public void setInput(InputSource src) {
        this.input = src == null ? new InputSource.None() : src;
    }

    public InputSource input() {
        return input;
    }

    public int seed() {
        return seed;
    }

    private final StringBuilder output = new StringBuilder();
    private final Map<Integer, String> blockIds = new LinkedHashMap<>();

    private int seq;
    private int line;
    private int col;
    private boolean suppress;

    public Interpreter(Budget budget, EventSink sink, String preambleText) {
        this.budget = budget;
        this.sink = sink;
        this.preambleText = preambleText == null ? "" : preambleText;
    }

    /** 严格模式：越界读也中止（默认关，见 PROJECT.md §5）。 */
    public boolean strictBounds;

    /** 逻辑视图布局提示（来自启动配置的 view 字段，可为 null = 自动推断）。 */
    private Event.Layout viewHint;
    private String viewRoot;

    /** 供启动器/驱动器注入视图提示。 */
    public void configureView(Event.Layout layout, String root) {
        this.viewHint = layout;
        this.viewRoot = root;
    }

    public Mem mem() {
        return mem;
    }

    // ============================ 初始化 ============================

    public void init(TypeChecker.Checked checked) {
        funcs.clear();
        funcs.putAll(checked.funcs());
        for (Ast.VarDecl v : checked.globals()) {
            Mem.Block b = mem.allocGlobal(Math.max(1, v.type.size()), v.type, v.name);
            LValue lv = new LValue.Cell(mem, b.addr, v.type);
            globals.put(v.name, lv);
            if (v.init != null) {
                suppress = true;
                if (v.init instanceof Ast.InitList il) {
                    writeInitList(v.type, b.addr, il);
                } else {
                    lv.set(coerce(eval(v.init), v.type));
                }
                suppress = false;
            }
        }
    }

    public boolean hasFunction(String name) {
        Ast.FuncDecl f = funcs.get(name);
        return f != null && f.isDefinition();
    }

    /** 供启动器使用：在堆上分配一个真实对象并返回它的左值。 */
    public LValue allocateHeapObject(CType type, String tag) {
        int addr = allocator.malloc(mem, budget, Math.max(1, type.size()), type, tag, 0, 0);
        return new LValue.Cell(mem, addr, type);
    }

    /** 入口调用（main 或启动配置）。 */
    public Value invoke(String name, List<Arg> args) {
        Ast.FuncDecl f = funcs.get(name);
        if (f == null || !f.isDefinition()) {
            throw DsvizError.compile(0, 0, "找不到函数 '" + name + "' 的定义", "入口函数必须在用户代码里定义。");
        }
        try {
            return callUser(f, args, f.line, f.col);
        } catch (ExitSignal ex) {
            // exit(status)：立即结束整个程序，**不是错误**（不产生 DsvizError、不发 RETURN 帧）；
            // 最后一条事件就是 doExit 发出的 SYSCALL「调用 exit(n)，程序结束」。
            return Value.ofInt(ex.status);
        }
    }

    // ============================ 调用 ============================

    private Value callUser(Ast.FuncDecl f, List<Arg> args, int callLine, int callCol) {
        budget.checkDepth(frames.size() + 1, callLine, callCol);
        Frame fr = new Frame(f.name, callLine, callCol, mem.stackMark(), ++frameSeq);
        frames.push(fr);

        int saveLine = line;
        int saveCol = col;

        int i = 0;
        for (Ast.Param p : f.params) {
            if (p.isRef) {
                Arg a = i < args.size() ? args.get(i) : null;
                if (a == null || a.lv() == null) {
                    throw DsvizError.runtime(callLine, callCol,
                            "引用参数 '" + p.name + "' 需要一个变量实参",
                            "SqList &L 这样的形参，调用时必须传一个已存在的结构体变量（左值），不能传表达式。");
                }
                fr.locals.put(p.name, new LValue.Alias(a.lv()));
            } else {
                Mem.Block b = mem.allocStack(Math.max(1, p.type.size()), p.type, p.name);
                LValue.Cell lv = new LValue.Cell(mem, b.addr, p.type);
                Value v = i < args.size() ? args.get(i).value() : Value.zero(p.type);
                lv.set(coerce(v, p.type));
                // 指针形参指向的结点记在本帧名下：帧返回后，那些结点就是“已完成”
                if (p.type instanceof CType.Ptr && p.type.pointee() instanceof CType.Struct) {
                    int target = lv.get().asInt();
                    if (target != 0) {
                        nodeOwner.put(target, fr.id);
                    }
                }
                fr.locals.put(p.name, lv);
            }
            i++;
        }

        // CALL 帧在形参绑定之后发：这一帧要能看到实参、也要能画出逻辑结构（否则首帧永远是空图）
        emit(Kind.CALL, f.line, f.col, "进入函数 " + f.name + "(" + argSummary(f, args) + ")", null);

        Value ret = Value.ofInt(0);
        boolean normal = false;
        try {
            exec(f.body);
            normal = true;
        } catch (ReturnSignal rs) {
            ret = rs.value == null ? Value.ofInt(0) : rs.value;
            normal = true;
        }
        if (normal) {
            // RETURN 在弹栈之前发：这一帧要能看到“即将返回时的局部变量”。
            line = f.line;
            col = f.col;
            emit(Kind.RETURN, f.line, f.col, "从 " + f.name + " 返回 " + ret, null);
        }
        mem.restoreStack(fr.stackMark);
        frames.pop();
        returnedFrames.add(fr.id);   // 本帧已返回：它名下的结点从此可以标 done
        line = saveLine;
        col = saveCol;
        return coerce(ret, f.ret);
    }

    private String argSummary(Ast.FuncDecl f, List<Arg> args) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < f.params.size() && i < args.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Ast.Param p = f.params.get(i);
            Arg a = args.get(i);
            sb.append(p.name).append('=');
            if (a.lv() != null) {
                sb.append(a.lv().get());
            } else if (a.value() != null) {
                sb.append(a.value());
            } else {
                sb.append('?');
            }
        }
        return sb.toString();
    }

    // ============================ 语句 ============================

    private void exec(Ast.Stmt s) {
        if (s == null) {
            return;
        }
        budget.tick(s.line, s.col);
        line = s.line;
        col = s.col;

        if (s instanceof Ast.BlockStmt b) {
            for (Ast.Stmt x : b.stmts) {
                exec(x);
            }
            return;
        }
        if (s instanceof Ast.DeclStmt ds) {
            for (Ast.Decl d : ds.decls) {
                declareLocal((Ast.VarDecl) d);
            }
            emit(Kind.STMT, s.line, s.col, ds.decls.size() == 1
                    ? describe(ds.decls.get(0))
                    : "声明 " + ds.decls.size() + " 个变量", null);
            return;
        }
        if (s instanceof Ast.ExprStmt es) {
            if (es.expr != null) {
                eval(es.expr);
            }
            emit(Kind.STMT, s.line, s.col, es.expr == null ? "空语句 ;" : "执行 " + src(es.expr), null);
            return;
        }
        if (s instanceof Ast.IfStmt is) {
            Value c = eval(is.cond);
            emit(Kind.STMT, s.line, s.col, "if (" + src(is.cond) + ") → " + (c.truthy() ? "成立" : "不成立"), null);
            if (c.truthy()) {
                exec(is.then);
            } else {
                exec(is.otherwise);
            }
            return;
        }
        if (s instanceof Ast.WhileStmt ws) {
            while (true) {
                Value c = eval(ws.cond);
                emit(Kind.STMT, s.line, s.col, "while (" + src(ws.cond) + ") → " + (c.truthy() ? "成立，进入循环体" : "不成立，结束循环"), null);
                if (!c.truthy()) {
                    break;
                }
                try {
                    exec(ws.body);
                } catch (BreakSignal b) {
                    break;
                } catch (ContinueSignal c2) {
                    continue;
                }
            }
            return;
        }
        if (s instanceof Ast.DoWhileStmt dw) {
            while (true) {
                try {
                    exec(dw.body);
                } catch (BreakSignal b) {
                    break;
                } catch (ContinueSignal c) {
                    // 继续判断条件
                }
                Value c = eval(dw.cond);
                emit(Kind.STMT, s.line, s.col, "do-while 条件 (" + src(dw.cond) + ") → " + (c.truthy() ? "成立" : "不成立"), null);
                if (!c.truthy()) {
                    break;
                }
            }
            return;
        }
        if (s instanceof Ast.ForStmt fs) {
            if (fs.init != null) {
                exec(fs.init);
            }
            while (true) {
                boolean run = true;
                if (fs.cond != null) {
                    Value c = eval(fs.cond);
                    run = c.truthy();
                    emit(Kind.STMT, s.line, s.col, "for 条件 (" + src(fs.cond) + ") → " + (run ? "成立" : "不成立，结束循环"), null);
                } else {
                    emit(Kind.STMT, s.line, s.col, "for (;;) 无条件循环", null);
                }
                if (!run) {
                    break;
                }
                try {
                    exec(fs.body);
                } catch (BreakSignal b) {
                    break;
                } catch (ContinueSignal c) {
                    // 继续执行步长
                }
                if (fs.step != null) {
                    eval(fs.step);
                }
            }
            return;
        }
        if (s instanceof Ast.SwitchStmt sw) {
            Value subject = eval(sw.subject);
            emit(Kind.STMT, s.line, s.col, "switch (" + src(sw.subject) + ") = " + subject, null);
            int start = -1;
            int deflt = -1;
            for (int i = 0; i < sw.labels.size(); i++) {
                Ast.CaseLabel cl = sw.labels.get(i);
                if (cl.value == null) {
                    deflt = i;
                } else if (start < 0) {
                    Value cv = eval(cl.value);
                    if (cv.asInt() == subject.asInt()) {
                        start = i;
                    }
                }
            }
            if (start < 0) {
                start = deflt;
            }
            if (start < 0) {
                return;
            }
            try {
                for (int i = start; i < sw.labels.size(); i++) {
                    for (Ast.Stmt x : sw.labels.get(i).stmts) {
                        exec(x);
                    }
                }
            } catch (BreakSignal b) {
                // switch 结束
            }
            return;
        }
        if (s instanceof Ast.BreakStmt) {
            emit(Kind.STMT, s.line, s.col, "break", null);
            throw new BreakSignal();
        }
        if (s instanceof Ast.ContinueStmt) {
            emit(Kind.STMT, s.line, s.col, "continue", null);
            throw new ContinueSignal();
        }
        if (s instanceof Ast.ReturnStmt rs) {
            Value v = rs.value == null ? null : eval(rs.value);
            emit(Kind.STMT, s.line, s.col, rs.value == null ? "return" : "return " + v, null);
            throw new ReturnSignal(v);
        }
    }

    /**
     * 花括号初始化：按目标类型逐元素写入真实内存（数组按行主序，结构体按字段顺序）。
     * 列表比长度短时其余保持 0（与 C 一致）。
     */
    private void writeInitList(CType t, int addr, Ast.InitList il) {
        if (t instanceof CType.Arr a) {
            int es = Math.max(1, a.elem.size());
            // C 语义：标量项在"最内层元素"上依次填补。
            // 于是 int dp[4][6] = {0}; 会把 24 个 int 全填 0（第一个 0，其余按规则补 0），
            // int m[2][3] = {{1}}; 也等价于 m[0][0]=1、其余 0。
            boolean flatten = !il.items.isEmpty() && !(il.items.get(0) instanceof Ast.InitList);
            if (flatten) {
                List<CType> chain = new ArrayList<>();
                CType et = a;
                while (et instanceof CType.Arr inner) {
                    chain.add(inner.elem);
                    et = inner.elem;
                }
                CType leaf = et;
                int leafSize = Math.max(1, leaf.size());
                int total = Math.max(1, t.size() / leafSize);
                for (int i = 0; i < il.items.size() && i < total; i++) {
                    new LValue.Cell(mem, addr + i * leafSize, leaf)
                            .set(coerce(eval(il.items.get(i)), leaf));
                }
                return;
            }
            for (int i = 0; i < il.items.size() && i < a.len; i++) {
                Ast.Expr it = il.items.get(i);
                int at = addr + i * es;
                if (it instanceof Ast.InitList sub) {
                    writeInitList(a.elem, at, sub);
                } else {
                    new LValue.Cell(mem, at, a.elem).set(coerce(eval(it), a.elem));
                }
            }
            return;
        }
        if (t instanceof CType.Struct st) {
            int k = 0;
            for (FieldInfo f : st.def.fields.values()) {
                if (k >= il.items.size()) {
                    break;
                }
                Ast.Expr it = il.items.get(k++);
                int at = addr + f.offset;
                if (it instanceof Ast.InitList sub) {
                    writeInitList(f.type, at, sub);
                } else {
                    new LValue.Cell(mem, at, f.type).set(coerce(eval(it), f.type));
                }
            }
            return;
        }
        new LValue.Cell(mem, addr, t).set(coerce(eval(il.items.isEmpty() ? null : il.items.get(0)), t));
    }

    private void declareLocal(Ast.VarDecl v) {
        Frame fr = frames.peek();
        if (fr == null) {
            throw DsvizError.runtime(v.line, v.col, "局部变量 '" + v.name + "' 出现在函数之外", null);
        }
        Mem.Block b = mem.allocStack(Math.max(1, v.type.size()), v.type, v.name);
        LValue.Cell lv = new LValue.Cell(mem, b.addr, v.type);
        if (v.init != null) {
            if (v.init instanceof Ast.InitList il) {
                writeInitList(v.type, b.addr, il);
            } else {
                lv.set(coerce(eval(v.init), v.type));
            }
        }
        fr.locals.put(v.name, lv);
    }

    private String describe(Ast.Decl d) {
        if (d instanceof Ast.VarDecl v) {
            return "声明 " + v.type.display() + " " + v.name
                    + (v.init == null ? "" : " = " + src(v.init));
        }
        return "声明";
    }

    // ============================ 表达式 ============================

    private Value eval(Ast.Expr e) {
        if (e instanceof Ast.IntLit l) {
            return Value.ofInt(l.value);
        }
        if (e instanceof Ast.CharLit l) {
            return Value.ofChar(l.value);
        }
        if (e instanceof Ast.DoubleLit l) {
            return Value.ofDouble(l.value);
        }
        if (e instanceof Ast.StrLit l) {
            return Value.ofPtr(CType.CHAR, internString(l.value));
        }
        if (e instanceof Ast.Ident id) {
            LValue lv = lookup(id.name);
            if (lv != null) {
                return lv.get();
            }
            Ast.FuncDecl f = funcs.get(id.name);
            if (f != null) {
                CType ft = new CType.Func(f.ret, paramTypes(f), f.variadic);
                return Value.ofFunc(ft, id.name);
            }
            throw DsvizError.compile(id.line, id.col, "运行期找不到标识符 '" + id.name + "'", null);
        }
        if (e instanceof Ast.Comma c) {
            eval(c.left);
            return eval(c.right);
        }
        if (e instanceof Ast.Assign a) {
            LValue lv = lvalue(a.target);
            Value rhs = eval(a.value);
            if (a.op.equals("=")) {
                lv.set(coerce(rhs, lv.type()));
                return lv.get();
            }
            String bin = TypeChecker.compoundBinary(a.op);
            Value cur = lv.get();
            Value nv = binary(bin, cur, rhs, a.line, a.col);
            lv.set(coerce(nv, lv.type()));
            return lv.get();
        }
        if (e instanceof Ast.Binary b) {
            // 短路求值（C 语义，必须保持 —— 教材里常用于 while (p && p->next)）
            if (b.op.equals("&&")) {
                Value l = eval(b.left);
                return Value.ofInt(l.truthy() && eval(b.right).truthy() ? 1 : 0);
            }
            if (b.op.equals("||")) {
                Value l = eval(b.left);
                return Value.ofInt(l.truthy() || eval(b.right).truthy() ? 1 : 0);
            }
            Value l = eval(b.left);
            Value r = eval(b.right);
            return binary(b.op, l, r, b.line, b.col);
        }
        if (e instanceof Ast.Unary u) {
            switch (u.op) {
                case "!" -> {
                    return Value.ofInt(eval(u.operand).truthy() ? 0 : 1);
                }
                case "-" -> {
                    Value v = eval(u.operand);
                    return v.type == CType.DOUBLE ? Value.ofDouble(-v.asDouble()) : Value.ofInt(-v.asInt());
                }
                case "+" -> {
                    return eval(u.operand);
                }
                case "~" -> {
                    return Value.ofInt(~eval(u.operand).asInt());
                }
                case "&" -> {
                    LValue lv = lvalue(u.operand);
                    return Value.ofPtr(lv.type(), lv.addr());
                }
                case "*" -> {
                    Value p = eval(u.operand);
                    return deref(p, u.line, u.col, null).get();
                }
                case "++", "--", "p++", "p--" -> {
                    boolean prefix = u.op.equals("++") || u.op.equals("--");
                    boolean inc = u.op.endsWith("++");
                    LValue lv = lvalue(u.operand);
                    Value old = lv.get();
                    Value nv = step(old, inc, u.line, u.col);
                    lv.set(coerce(nv, lv.type()));
                    return prefix ? lv.get() : old;
                }
                default -> throw DsvizError.compile(u.line, u.col, "不支持的一元运算 " + u.op, null);
            }
        }
        if (e instanceof Ast.Call c) {
            return callExpr(c);
        }
        if (e instanceof Ast.Member m) {
            return memberLV(m).get();
        }
        if (e instanceof Ast.Index ix) {
            return indexedLV(ix, false).get();
        }
        if (e instanceof Ast.Cast c) {
            Value v = eval(c.value);
            // (LNode *)malloc(sizeof(LNode))：malloc 只能拿到字节数，堆块真实类型靠这个强转补上，
            // 否则内存视图只能把整个结点画成一个 0x… 单元（看不到 data / next）。
            if (c.target instanceof CType.Ptr p && p.base instanceof CType.Struct st) {
                Mem.Block b = mem.find(v.asInt());
                if (b != null && b.type instanceof CType.Ptr) {
                    if (st.size() == b.size) {
                        b.type = st;
                    } else if (st.size() > 0 && b.size % st.size() == 0 && b.size / st.size() >= 2) {
                        // (HuffmanTree)malloc((m+1)*sizeof(HTNode))：一块内存里装了 n 个结构体
                        // （TASK-0012 §二-1）。这里记下 n，内存视图逐元素展开、树推断按下标连边。
                        b.type = st;
                        b.count = b.size / st.size();
                    }
                }
            }
            return coerce(v, c.target);
        }
        if (e instanceof Ast.Sizeof sz) {
            if (sz.target == null && sz.value instanceof Ast.StrLit sl
                    && sz.value.type instanceof CType.Ptr) {
                // C 语义：sizeof("中文") 是数组长度 = UTF-8 字节数 + '\0'（不是指针 4 字节）
                return Value.ofInt(sl.value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1);
            }
            CType t = sz.target != null ? sz.target : sz.value.type;
            if (t == null) {
                throw DsvizError.compile(sz.line, sz.col, "sizeof 无法确定类型", null);
            }
            return Value.ofInt(t.size());
        }
        if (e instanceof Ast.Ternary t) {
            return eval(t.cond).truthy() ? eval(t.then) : eval(t.otherwise);
        }
        throw DsvizError.compile(e.line, e.col, "解释器不支持该表达式", null);
    }

    private List<CType> paramTypes(Ast.FuncDecl f) {
        List<CType> out = new ArrayList<>();
        for (Ast.Param p : f.params) {
            out.add(p.type);
        }
        return out;
    }

    private Value step(Value old, boolean inc, int line, int col) {
        if (old.type instanceof CType.Ptr p) {
            int elemSize = Math.max(1, p.base.size());
            return Value.ofPtr(p.base, old.asInt() + (inc ? elemSize : -elemSize));
        }
        if (old.type == CType.DOUBLE) {
            return Value.ofDouble(old.asDouble() + (inc ? 1 : -1));
        }
        return Value.ofInt(old.asInt() + (inc ? 1 : -1));
    }

    private Value binary(String op, Value l, Value r, int line, int col) {
        boolean dbl = l.type == CType.DOUBLE || r.type == CType.DOUBLE;
        if (op.equals("<") || op.equals(">") || op.equals("<=") || op.equals(">=")
                || op.equals("==") || op.equals("!=")) {
            cmps++;      // 统计口径：每执行一次比较运算算一次
        }
        if (l.type instanceof CType.Ptr && r.isNullPtr() || r.type instanceof CType.Ptr && l.isNullPtr()) {
            // 指针与 NULL 比较
        }
        if (l.type instanceof CType.Ptr p && r.type.isNumeric() && !dbl
                && (op.equals("+") || op.equals("-"))) {
            int elemSize = Math.max(1, p.base.size());
            int delta = r.asInt() * elemSize;
            return Value.ofPtr(p.base, l.asInt() + (op.equals("+") ? delta : -delta));
        }
        switch (op) {
            case "+" -> {
                return dbl ? Value.ofDouble(l.asDouble() + r.asDouble())
                        : Value.ofInt(l.asInt() + r.asInt());
            }
            case "-" -> {
                if (l.type instanceof CType.Ptr lp && r.type instanceof CType.Ptr) {
                    int elemSize = Math.max(1, lp.base.size());
                    return Value.ofInt((l.asInt() - r.asInt()) / elemSize);
                }
                return dbl ? Value.ofDouble(l.asDouble() - r.asDouble())
                        : Value.ofInt(l.asInt() - r.asInt());
            }
            case "*" -> {
                return dbl ? Value.ofDouble(l.asDouble() * r.asDouble())
                        : Value.ofInt(l.asInt() * r.asInt());
            }
            case "/" -> {
                if (dbl) {
                    if (r.asDouble() == 0) {
                        throw DsvizError.runtime(line, col, "除零：除数是 0", "检查除数是否可能为 0。");
                    }
                    return Value.ofDouble(l.asDouble() / r.asDouble());
                }
                if (r.asInt() == 0) {
                    throw DsvizError.runtime(line, col, "除零：除数是 0", "整数除法中除数不能为 0。");
                }
                return Value.ofInt(l.asInt() / r.asInt());
            }
            case "%" -> {
                if (r.asInt() == 0) {
                    throw DsvizError.runtime(line, col, "取模的除数是 0", null);
                }
                return Value.ofInt(l.asInt() % r.asInt());
            }
            case "<" -> {
                return Value.ofInt(cmp(l, r) < 0 ? 1 : 0);
            }
            case ">" -> {
                return Value.ofInt(cmp(l, r) > 0 ? 1 : 0);
            }
            case "<=" -> {
                return Value.ofInt(cmp(l, r) <= 0 ? 1 : 0);
            }
            case ">=" -> {
                return Value.ofInt(cmp(l, r) >= 0 ? 1 : 0);
            }
            case "==" -> {
                return Value.ofInt(l.bits == r.bits ? 1 : 0);
            }
            case "!=" -> {
                return Value.ofInt(l.bits != r.bits ? 1 : 0);
            }
            case "&" -> {
                return Value.ofInt(l.asInt() & r.asInt());
            }
            case "|" -> {
                return Value.ofInt(l.asInt() | r.asInt());
            }
            case "^" -> {
                return Value.ofInt(l.asInt() ^ r.asInt());
            }
            case "<<" -> {
                return Value.ofInt(l.asInt() << r.asInt());
            }
            case ">>" -> {
                return Value.ofInt(l.asInt() >> r.asInt());
            }
            default -> throw DsvizError.compile(line, col, "不支持的运算符 " + op, null);
        }
    }

    private int cmp(Value l, Value r) {
        if (l.type == CType.DOUBLE || r.type == CType.DOUBLE) {
            return Double.compare(l.asDouble(), r.asDouble());
        }
        if (l.type == CType.CHAR || r.type == CType.CHAR) {
            return Integer.compare(l.asInt(), r.asInt());
        }
        return Integer.compare(l.asInt(), r.asInt());
    }

    // ============================ 调用与内建 ============================

    private Value callExpr(Ast.Call c) {
        if (c.callee instanceof Ast.Ident id && !looksLikeUserFunction(id.name)) {
            if (Builtins.isName(id.name)) {
                return Builtins.call(this, id.name, c);
            }
        }
        Value callee = eval(c.callee);
        String fname = callee.funcRef;
        if (fname == null && c.callee instanceof Ast.Ident id2) {
            fname = id2.name;
        }
        if (fname == null) {
            throw DsvizError.runtime(c.line, c.col, "调用的对象不是函数", null);
        }
        Ast.FuncDecl f = funcs.get(fname);
        if (f == null) {
            throw DsvizError.compile(c.line, c.col, "找不到函数 '" + fname + "'", null);
        }
        List<Arg> args = new ArrayList<>();
        for (int i = 0; i < c.args.size(); i++) {
            Ast.Param p = i < f.params.size() ? f.params.get(i) : null;
            if (p != null && p.isRef) {
                args.add(Arg.ref(lvalue(c.args.get(i))));
            } else {
                args.add(Arg.of(eval(c.args.get(i))));
            }
        }
        return callUser(f, args, c.line, c.col);
    }

    private boolean looksLikeUserFunction(String name) {
        Ast.FuncDecl f = funcs.get(name);
        return f != null && f.isDefinition();
    }

    // 供 Builtins 使用
    void appendOutput(String s) {
        output.append(s);
    }

    String takeOutput() {
        String s = output.toString();
        output.setLength(0);
        return s;
    }

    /**
     * {@code printf}：完整实现 C 的 {@code %[flags][width][.prec]conv}（DESIGN §A）。
     *
     * <p>flags：{@code - + 0} 空格；width/prec：十进制字面量（不支持 {@code *}）；
     * conv：{@code d i u x X o c s f e g %}。语义与 gcc 8.1.0 逐字符一致（由 GccDiffTest 守着）。
     */
    Value doPrintf(Ast.Call c) {
        if (c.args.isEmpty()) {
            throw DsvizError.compile(c.line, c.col, "printf 缺少格式串", null);
        }
        Ast.Expr fmtExpr = c.args.get(0);
        if (!(fmtExpr instanceof Ast.StrLit lit)) {
            throw DsvizError.compile(fmtExpr.line, fmtExpr.col,
                    "printf 的第一个参数必须是字符串字面量",
                    "本工具不做运行期格式串拼接；请直接写 \"%d\\n\" 这样的字面量。");
        }
        String body = formatAll(c, fmtExpr, lit.value, 1, "printf");
        appendOutput(body);
        return Value.ofInt(body.length());
    }

    /**
     * {@code int sprintf(char *dst, const char *fmt, ...)}（TASK-0023 §二-2）。
     *
     * <p>格式串与 {@link #formatAll} 完全同一套（复用，不复制），结果写进内存（{@code '\0'} 结尾），
     * <b>不产生 stdout</b>，返回写入字符数（不含 {@code '\0'}）。
     * 写入前先算长度：装不下（长度+1 > 容量）就报错，绝不静默截断/写坏相邻内存。
     */
    Value doSprintf(Ast.Call c) {
        if (c.args.size() < 2) {
            throw DsvizError.compile(c.line, c.col,
                    "sprintf 需要至少两个参数：sprintf(目标缓冲区, \"格式串\", ...)",
                    "写法：char buf[64]; sprintf(buf, \"x=%d\", x);");
        }
        Ast.Expr dstExpr = c.args.get(0);
        Ast.Expr fmtExpr = c.args.get(1);
        if (!(fmtExpr instanceof Ast.StrLit lit)) {
            throw DsvizError.compile(fmtExpr.line, fmtExpr.col,
                    "sprintf 的格式串必须是字符串字面量",
                    "请直接写 \"x=%d\" 这样的字面量，不要用变量拼。");
        }
        LValue dstLv;
        try {
            dstLv = lvalue(dstExpr);
        } catch (DsvizError e) {
            throw DsvizError.compile(dstExpr.line, dstExpr.col,
                    "sprintf 的第一个参数必须是 char 数组名或 char * 变量（要能写入的目标）",
                    "写法：char buf[64]; sprintf(buf, ...); 或 char *p = malloc(64); sprintf(p, ...);");
        }
        CType dt = dstLv.type();
        int addr;
        int cap;
        if (dt instanceof CType.Arr arr) {
            if (!isCharType(arr.elem)) {
                throw DsvizError.compile(dstExpr.line, dstExpr.col,
                        "sprintf 的第一个参数必须是 char 数组或 char *（当前类型："
                                + dt.display() + "）",
                        "把缓冲区声明成 char buf[64]; 再传给 sprintf。");
            }
            addr = dstLv.addr();
            cap = arr.len;
        } else if (dt instanceof CType.Ptr ptr) {
            if (!isCharType(ptr.base)) {
                throw DsvizError.compile(dstExpr.line, dstExpr.col,
                        "sprintf 的第一个参数必须是 char 数组或 char *（当前类型："
                                + dt.display() + "）",
                        "把缓冲区声明成 char buf[64]; 再传给 sprintf。");
            }
            addr = dstLv.get().asInt();
            if (addr == 0) {
                throw DsvizError.runtime(c.line, c.col,
                        "sprintf 的目标指针是空指针（NULL），不能往里面写",
                        "先让指针指向已分配的缓冲区：char *p = malloc(64); 或 p = buf;");
            }
            Mem.Block blk = mem.find(addr);
            if (blk == null) {
                throw DsvizError.runtime(c.line, c.col,
                        "sprintf 的目标指针 " + hex(addr) + " 不在任何已分配的内存里",
                        "先让指针指向已分配的缓冲区：char *p = malloc(64); 或 p = buf;");
            }
            cap = blk.end() - addr;
        } else {
            throw DsvizError.compile(dstExpr.line, dstExpr.col,
                    "sprintf 的第一个参数必须是 char 数组或 char *（当前类型："
                            + dt.display() + "）",
                    "写法：char buf[64]; sprintf(buf, ...); 或 char *p = malloc(64); sprintf(p, ...);");
        }
        String body = formatAll(c, fmtExpr, lit.value, 2, "sprintf");
        // TASK-0026：写入 char 内存按 UTF-8 字节（长度/容量/返回值都按字节算）
        byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int need = bytes.length + 1;
        if (need > cap) {
            throw DsvizError.runtime(c.line, c.col,
                    "sprintf 目标缓冲区太小（需要 " + need + " 字节，只有 " + cap + "）",
                    "把目标数组开大一点（例如 char buf[" + Math.max(need, 64)
                            + "];），或者缩短要写入的内容。");
        }
        for (int k = 0; k < bytes.length; k++) {
            mem.writeByte(addr + k, bytes[k]);
        }
        mem.writeByte(addr + bytes.length, (byte) 0);
        return Value.ofInt(bytes.length);
    }

    private static boolean isCharType(CType t) {
        return t == CType.CHAR || (t != null && "char".equals(t.display()));
    }

    /**
     * 按 C 的 {@code %[flags][width][.prec]conv} 把一个格式串格式化出来（{@code printf} 与
     * {@code sprintf} 共用这一份）。
     *
     * @param argi0 第一个转换项对应的实参下标（printf 是 1，sprintf 是 2）
     * @param fnName 报错文案里的函数名（{@code printf} / {@code sprintf}）
     */
    private String formatAll(Ast.Call c, Ast.Expr fmtExpr, String fmt, int argi0, String fnName) {
        StringBuilder sb = new StringBuilder();
        int argi = argi0;
        int i = 0;
        while (i < fmt.length()) {
            char ch = fmt.charAt(i);
            if (ch != '%') {
                sb.append(ch);
                i++;
                continue;
            }
            int begin = i;
            i++;                                  // 跳到 % 之后
            boolean left = false;
            boolean zero = false;
            boolean plus = false;
            boolean space = false;
            while (i < fmt.length()) {
                char f = fmt.charAt(i);
                if (f == '-') {
                    left = true;
                } else if (f == '0') {
                    zero = true;
                } else if (f == '+') {
                    plus = true;
                } else if (f == ' ') {
                    space = true;
                } else if (f == '#') {
                    // '#' 只影响 %o/%x 的前缀，按 C 处理
                    plus = plus || false;
                    i++;
                    continue;
                } else {
                    break;
                }
                i++;
            }
            int width = -1;
            while (i < fmt.length() && Character.isDigit(fmt.charAt(i))) {
                width = (width < 0 ? 0 : width) * 10 + (fmt.charAt(i) - '0');
                i++;
            }
            int prec = -1;
            if (i < fmt.length() && fmt.charAt(i) == '.') {
                i++;
                prec = 0;
                while (i < fmt.length() && Character.isDigit(fmt.charAt(i))) {
                    prec = prec * 10 + (fmt.charAt(i) - '0');
                    i++;
                }
            }
            if (i < fmt.length() && (fmt.charAt(i) == '*' || fmt.charAt(i) == 'l'
                    || fmt.charAt(i) == 'h')) {
                throw DsvizError.compile(c.line, c.col,
                        fnName + " 不支持 '*' 或长度修饰符（%*d / %ld）",
                        "宽度请写成字面量（%5d），长度修饰符在 int 子集里不需要。");
            }
            if (i >= fmt.length()) {
                throw DsvizError.compile(c.line, c.col, fnName + " 格式串以 % 结尾",
                        "如果想输出百分号，请写 %%；格式符要写完整，例如 %d。");
            }
            char conv = fmt.charAt(i);
            i++;
            String body = formatOne(c, conv, argi, fmtExpr, left, zero, plus, space, width, prec,
                    begin, i, fnName);
            if (conv != '%') {
                argi++;
            }
            sb.append(body);
        }
        return sb.toString();
    }

    /** 格式化一个转换项。 */
    private String formatOne(Ast.Call c, char conv, int argi, Ast.Expr fmtExpr,
                             boolean left, boolean zero, boolean plus, boolean space,
                             int width, int prec, int begin, int end, String fnName) {
        if (conv == '%') {
            return "%";
        }
        requireArg(c, argi, fmtExpr, fnName);
        Value v = eval(c.args.get(argi));
        switch (conv) {
            case 'd', 'i' -> {
                int n = v.asInt();
                String digits = Long.toString(Math.abs((long) n));
                if (prec >= 0) {
                    digits = padLeft(digits, prec, '0');
                }
                String sign = n < 0 ? "-" : plus ? "+" : space ? " " : "";
                return pad(sign + digits, width, zero && !left ? '0' : ' ', left);
            }
            case 'u' -> {
                long u = (long) v.asInt() & 0xFFFFFFFFL;
                String digits = Long.toString(u);
                if (prec >= 0) {
                    digits = padLeft(digits, prec, '0');
                }
                return pad(digits, width, zero && !left ? '0' : ' ', left);
            }
            case 'x', 'X', 'o' -> {
                int n = v.asInt();
                String digits = conv == 'o' ? Integer.toOctalString(n)
                        : conv == 'x' ? Integer.toHexString(n) : Integer.toHexString(n).toUpperCase();
                if (prec >= 0) {
                    digits = padLeft(digits, prec, '0');
                }
                return pad(digits, width, zero && !left ? '0' : ' ', left);
            }
            case 'c' -> {
                return pad(String.valueOf((char) v.asInt()), width, ' ', left);
            }
            case 's' -> {
                // %s：先按字节读（到 NUL），精度/宽度按字节算（C 语义），再按 UTF-8 解码输出
                byte[] raw = readCBytes(v.asInt());
                if (prec >= 0 && raw.length > prec) {
                    raw = java.util.Arrays.copyOf(raw, prec);
                }
                String str = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
                int padN = width - raw.length;
                if (padN <= 0) {
                    return str;
                }
                String spaces = " ".repeat(padN);
                return left ? str + spaces : spaces + str;
            }
            case 'f', 'e', 'E', 'g', 'G' -> {
                double dv = v.asDouble();
                int p = prec >= 0 ? prec : 6;
                String body = switch (conv) {
                    case 'e' -> fixExp(String.format(java.util.Locale.ROOT, "%." + p + "e", dv));
                    case 'E' -> fixExp(String.format(java.util.Locale.ROOT, "%." + p + "e", dv))
                            .toUpperCase();
                    case 'g' -> trimG(String.format(java.util.Locale.ROOT, "%." + Math.max(0, p - 1)
                            + "e", dv), p);
                    case 'G' -> trimG(String.format(java.util.Locale.ROOT, "%." + Math.max(0, p - 1)
                            + "e", dv), p).toUpperCase();
                    default -> String.format(java.util.Locale.ROOT, "%." + p + "f", dv);
                };
                String sign = dv < 0 || body.startsWith("-") ? "" : plus ? "+" : space ? " " : "";
                String withSign = body.startsWith("-") ? body : sign + body;
                return pad(withSign, width, zero && !left ? '0' : ' ', left);
            }
            default -> throw DsvizError.compile(c.line, c.col,
                    fnName + " 格式符 %" + conv + "（当前支持 d i u x X o c s f e g %）",
                    "如果需要别的东西，请拆成多次 printf，用上面这些格式符拼出来。");
        }
    }

    /** 宽度填充：默认右对齐（左侧补），{@code left=true} 时左对齐（右侧补空格）。 */
    private static String pad(String s, int width, char fill, boolean left) {
        if (width <= s.length()) {
            return s;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) {
            sb.append(left ? ' ' : fill);
        }
        return left ? sb.insert(0, s).toString() : sb.append(s).toString();
    }

    private static String padLeft(String s, int width, char pad) {
        return pad(s, width, pad, false);
    }

    /** gcc 的 %e 是 "1.50e+00" 这种两位指数：Java 也是两位，这里只做兜底对齐。 */
    private static String fixExp(String s) {
        int e = s.indexOf('e');
        if (e < 0) {
            return s;
        }
        String mant = s.substring(0, e);
        String exp = s.substring(e + 1);
        boolean neg = exp.startsWith("-");
        String digits = exp.replace("-", "").replace("+", "");
        while (digits.length() < 2) {
            digits = "0" + digits;
        }
        return mant + "e" + (neg ? "-" : "+") + digits;
    }

    /** %g：去掉多余的 0 与小数点（够用于教学）。 */
    private static String trimG(String eStyle, int prec) {
        String s = String.format(java.util.Locale.ROOT, "%." + Math.max(0, prec - 1) + "f",
                Double.parseDouble(eStyle.substring(0, eStyle.indexOf('e'))));
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "");
            if (s.endsWith(".")) {
                s = s.substring(0, s.length() - 1);
            }
        }
        return s;
    }

    // ============================ 输入（scanf） ============================

    /**
     * {@code scanf}：格式符与 {@code printf} 同一子集（{@code %d %u %x %o %c %s %f}）。
     *
     * <p>每读入一个值发一帧（{@code Kind.SYSCALL}），note 形如 {@code 读入 x = 3}，
     * 这样"程序在等我输入"和"读到了什么"都能在时间轴上看到。
     */
    /**
     * 空白指令后面那个转换项的写法（{@code " %c"} 里的空白 → 提示 {@code "%c"}），
     * 只用于交互输入条上「正在等什么」的文案；后面没有 {@code %} 时返回 {@code "空白"}。
     */
    private static String nextConvHint(String fmt, int from) {
        int p = fmt.indexOf('%', from);
        if (p < 0 || p + 1 >= fmt.length()) {
            return "空白";
        }
        int q = p + 1;
        while (q < fmt.length() && (fmt.charAt(q) == '*' || Character.isDigit(fmt.charAt(q))
                || fmt.charAt(q) == 'l' || fmt.charAt(q) == 'h')) {
            q++;
        }
        if (q < fmt.length()) {
            return "%" + fmt.charAt(q);
        }
        return "空白";
    }

    Value doScanf(Ast.Call c) {
        if (c.args.isEmpty()) {
            throw DsvizError.compile(c.line, c.col, "scanf 缺少格式串", null);
        }
        Ast.Expr fmtExpr = c.args.get(0);
        if (!(fmtExpr instanceof Ast.StrLit lit)) {
            throw DsvizError.compile(fmtExpr.line, fmtExpr.col,
                    "scanf 的第一个参数必须是字符串字面量",
                    "请直接写 \"%d\" 这样的字面量，不要用变量拼。");
        }
        String fmt = lit.value;
        int argi = 1;
        int count = 0;
        int i = 0;
        while (i < fmt.length()) {
            char ch = fmt.charAt(i);
            if (Character.isWhitespace(ch)) {
                // C 语义（TASK-0023 §二-1）：格式串里的空白 = 读入并丢弃输入中的空白，
                // 直到下一个非空白字符或 EOF。连续空白合并成一次指令，只等一次输入。
                while (i < fmt.length() && Character.isWhitespace(fmt.charAt(i))) {
                    i++;
                }
                final int hintFrom = i;
                waitInput(() -> {
                    input.skipWhitespace(nextConvHint(fmt, hintFrom), c.line);
                    return "";
                });
                continue;
            }
            if (ch != '%') {
                i++;
                continue;
            }
            i++;
            if (i < fmt.length() && fmt.charAt(i) == '%') {   // "%%"
                i++;
                continue;
            }
            // 跳过宽度限制（%3d 之类）：教学子集里读到宽度就当整词读
            while (i < fmt.length() && Character.isDigit(fmt.charAt(i))) {
                i++;
            }
            if (i < fmt.length() && fmt.charAt(i) == '*') {
                throw DsvizError.compile(c.line, c.col, "scanf 不支持 %*（跳过输入）",
                        "把 %*d 去掉，逐个变量读进来。");
            }
            while (i < fmt.length() && (fmt.charAt(i) == 'l' || fmt.charAt(i) == 'h')) {
                i++;
            }
            if (i >= fmt.length()) {
                throw DsvizError.compile(c.line, c.col, "scanf 格式串以 % 结尾", "补上格式符，如 %d。");
            }
            char conv = fmt.charAt(i);
            i++;
            if (argi >= c.args.size()) {
                throw DsvizError.compile(fmtExpr.line, fmtExpr.col,
                        "scanf 的格式串需要的地址比实际给的多",
                        "数一数格式串里的格式符个数，每个都要配一个 &变量。");
            }
            Ast.Expr target = c.args.get(argi++);
            LValue lv = addressTarget(target);
            // %c 读“一个字符”（不跳空白），其余格式符读“一个记号”——与 C 的 stdin 语义一致
            String raw = conv == 'c'
                    ? waitInput(() -> charToken(input.nextChar(c.line), c))
                    : waitInput(() -> input.next("%" + conv, c.line));
            if (raw == null) {
                break;
            }
            String shown = writeScanned(lv, conv, raw, c);
            count++;
            emit(Kind.SYSCALL, c.line, c.col, "读入 " + shown, null);
        }
        return Value.ofInt(count);
    }

    /** 把一个字符值包装成 {@link #writeScanned} 需要的"记号"；EOF 时按 0 处理并提示。 */
    private String charToken(int code, Ast.Call c) {
        if (code < 0) {
            throw DsvizError.runtime(c.line, c.col,
                    "scanf(\"%c\") 读到输入结尾（EOF）",
                    "检查预填数据是否够用，或改用交互模式补充输入。");
        }
        return String.valueOf((char) code);
    }

    /** {@code &x} → x 的左值；{@code str}（数组）→ 数组本身。 */
    private LValue addressTarget(Ast.Expr e) {
        if (e instanceof Ast.Unary u && u.op.equals("&")) {
            return lvalue(u.operand);
        }
        return lvalue(e);
    }

    /** 把读到的记号按格式符写进内存，返回给人看的 "x = 3"。 */
    private String writeScanned(LValue lv, char conv, String raw, Ast.Call c) {
        CType t = lv.type();
        switch (conv) {
            case 'd', 'i' -> {
                int v = parseIntOr(raw, lv, c);
                lv.set(coerce(Value.ofInt(v), t));
                return nameOf(lv) + " = " + v;
            }
            case 'u', 'x', 'X', 'o' -> {
                int v;
                try {
                    v = conv == 'u' ? (int) Long.parseLong(raw)
                            : conv == 'o' ? Integer.parseInt(raw, 8) : Integer.parseInt(raw, 16);
                } catch (NumberFormatException ex) {
                    throw DsvizError.runtime(c.line, c.col,
                            "读入的值 \"" + raw + "\" 不是 " + conv + " 能接受的整数",
                            "检查预填数据，或重新输入。");
                }
                lv.set(coerce(Value.ofInt(v), t));
                return nameOf(lv) + " = " + v;
            }
            case 'c' -> {
                int v = raw.isEmpty() ? 0 : raw.charAt(0);
                if (t instanceof CType.Arr || t instanceof CType.Ptr) {
                    int addr = t instanceof CType.Arr ? lv.addr() : lv.get().asInt();
                    mem.writeByte(addr, (byte) v);
                } else {
                    lv.set(coerce(Value.ofChar(v), t));
                }
                return nameOf(lv) + " = '" + (char) v + "'";
            }
            case 's' -> {
                int addr = t instanceof CType.Arr ? lv.addr() : lv.get().asInt();
                byte[] bytes = raw.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if (t instanceof CType.Arr a && bytes.length + 1 > a.len) {
                    throw DsvizError.runtime(c.line, c.col,
                            "读入的字符串比目标数组长（需要 " + (bytes.length + 1)
                                    + " 字节，数组只有 " + a.len + "）",
                            "把数组开大一点，或者输入短一些。");
                }
                for (int k = 0; k < bytes.length; k++) {
                    mem.writeByte(addr + k, bytes[k]);
                }
                mem.writeByte(addr + bytes.length, (byte) 0);
                return nameOf(lv) + " = \"" + raw + "\"";
            }
            case 'f', 'e', 'g' -> {
                double d;
                try {
                    d = Double.parseDouble(raw);
                } catch (NumberFormatException ex) {
                    throw DsvizError.runtime(c.line, c.col,
                            "读入的值 \"" + raw + "\" 不是浮点数", "检查预填数据，或重新输入。");
                }
                lv.set(coerce(Value.ofDouble(d), t));
                return nameOf(lv) + " = " + d;
            }
            default -> throw DsvizError.compile(c.line, c.col,
                    "scanf 格式符 %" + conv + "（支持 %d %u %x %o %c %s %f）",
                    conv == '[' ? "扫描集 %[...] 不支持；改用 getchar 循环读到 '\\n' 或分隔符。" : null);
        }
    }

    private int parseIntOr(String raw, LValue lv, Ast.Call c) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw DsvizError.runtime(c.line, c.col,
                    "读入的值 \"" + raw + "\" 不是整数（%d 要求整数）",
                    "重新输入一个整数，或检查预填数据。");
        }
    }

    private String nameOf(LValue lv) {
        for (Map.Entry<String, LValue> e : visibleVars().entrySet()) {
            if (e.getValue() == lv) {
                return e.getKey();
            }
        }
        return "变量";
    }

    // ============================ 随机与时间（确定性） ============================

    /**
     * {@code rand()}：<b>不是</b> C 库的 rand 实现，而是本工具的确定性伪随机（DESIGN §C）。
     *
     * <p>默认种子 1，同一个示例演示两遍必然一样——教师第二遍讲不能变成另一组数。
     * 与 gcc 的 rand 不同属已知差异，差分测试排除含 rand 的用例。
     */
    Value doRand(Ast.Call c) {
        if (rand == null) {
            rand = new java.util.Random(1);
            seed = 1;
        }
        return Value.ofInt(rand.nextInt(32768));
    }

    Value doSrand(Ast.Call c) {
        int s = c.args.isEmpty() ? 0 : eval(c.args.get(0)).asInt();
        rand = new java.util.Random(s);
        seed = s;
        return Value.ofInt(0);
    }

    /** {@code time(NULL)}：运行内恒定的演示时间戳，绝不读真实时钟。 */
    Value doTime(Ast.Call c) {
        return Value.ofInt(DEMO_TIMESTAMP);
    }

    /** 演示用时间戳：固定值（2001-09-09 01:46:40 UTC），保证可复现。 */
    private static final int DEMO_TIMESTAMP = 1000000000;

    // ============================ string.h ============================

    Value doStrlen(Ast.Call c) {
        int addr = argAddr(c, 0, "strlen");
        return Value.ofInt(readCBytes(addr).length);       // 字节数（UTF-8：中文一个字 3 字节）
    }

    Value doStrcpy(Ast.Call c) {
        int dst = argAddr(c, 0, "strcpy");
        int src = argAddr(c, 1, "strcpy");
        byte[] bytes = readCBytes(src);
        for (int i = 0; i < bytes.length; i++) {
            mem.writeByte(dst + i, bytes[i]);
        }
        mem.writeByte(dst + bytes.length, (byte) 0);
        return Value.ofInt(dst);
    }

    Value doStrcat(Ast.Call c) {
        int dst = argAddr(c, 0, "strcat");
        int src = argAddr(c, 1, "strcat");
        byte[] a = readCBytes(dst);
        byte[] b = readCBytes(src);
        for (int i = 0; i < b.length; i++) {
            mem.writeByte(dst + a.length + i, b[i]);
        }
        mem.writeByte(dst + a.length + b.length, (byte) 0);
        return Value.ofInt(dst);
    }

    Value doStrcmp(Ast.Call c) {
        // 按无符号字节逐字节比较（与 gcc 一致；UTF-8 字节串也照字节比）
        byte[] a = readCBytes(argAddr(c, 0, "strcmp"));
        byte[] b = readCBytes(argAddr(c, 1, "strcmp"));
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int d = (a[i] & 0xFF) - (b[i] & 0xFF);
            if (d != 0) {
                return Value.ofInt(d);
            }
        }
        return Value.ofInt(Integer.compare(a.length, b.length));
    }

    Value doMemset(Ast.Call c) {
        int dst = argAddr(c, 0, "memset");
        int value = c.args.size() > 1 ? eval(c.args.get(1)).asInt() : 0;
        int len = c.args.size() > 2 ? eval(c.args.get(2)).asInt() : 0;
        for (int i = 0; i < len; i++) {
            mem.writeByte(dst + i, (byte) value);
        }
        return Value.ofInt(dst);
    }

    /** 取第 i 个实参当地址：数组取基址，指针取值。 */
    private int argAddr(Ast.Call c, int index, String fn) {
        if (index >= c.args.size()) {
            throw DsvizError.compile(c.line, c.col, fn + " 缺少参数", null);
        }
        Ast.Expr e = c.args.get(index);
        if (e instanceof Ast.StrLit sl) {
            return internString(sl.value);
        }
        Value v = eval(e);
        if (v.type instanceof CType.Arr) {
            return lvalueOrAddr(e, v);
        }
        return v.asInt();
    }

    private int lvalueOrAddr(Ast.Expr e, Value v) {
        try {
            return lvalue(e).addr();
        } catch (RuntimeException ex) {
            return v.asInt();
        }
    }

    /**
     * {@code getchar()}：从**同一个** {@link InputSource} 取一个字符（TASK-0006 §三-3）。
     *
     * <p>以前恒返回 {@code '\n'}，于是书上常见的 {@code while ((c = getchar()) != EOF)} 会死循环——
     * 那是"能跑但语义假"，比报错更危险。现在：预填模式按字符消费、交互模式等一行（同一条输入条、同样可中止），
     * 耗尽返回 {@code EOF(-1)}，让循环能正常结束。
     */
    Value doGetchar(Ast.Call c) {
        budget.pauseWall();
        try {
            return Value.ofInt(input.nextChar(c.line));
        } finally {
            budget.resumeWall();
        }
    }

    /** 等输入（交互模式会阻塞）期间暂停墙钟计时：用户打字的时间不能算成代码"执行超时"。 */
    private <T> T waitInput(java.util.function.Supplier<T> call) {
        budget.pauseWall();
        try {
            return call.get();
        } finally {
            budget.resumeWall();
        }
    }

    Value doPutchar(Ast.Call c) {
        int ch = c.args.isEmpty() ? 0 : eval(c.args.get(0)).asInt();
        appendOutput(String.valueOf((char) ch));
        return Value.ofChar(ch);
    }

    /**
     * {@code ctype.h} 的七个判断/转换函数（TASK-0009 §二-2）。
     *
     * <p>按 ASCII 语义实现，与 C 一致：判断类返回 1/0，{@code toupper/tolower} 返回字符值。
     * 参数按 {@code char} 的有符号值取（与 C 里 {@code (char)} 提升一致）。
     */
    Value doCtype(Ast.Call c, String fn) {
        if (c.args.isEmpty()) {
            throw DsvizError.compile(c.line, c.col, fn + " 缺少参数", null);
        }
        int ch = eval(c.args.get(0)).asInt() & 0xFF;
        return switch (fn) {
            case "isdigit" -> Value.ofInt(ch >= '0' && ch <= '9' ? 1 : 0);
            case "isalpha" -> Value.ofInt((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z') ? 1 : 0);
            case "isspace" -> Value.ofInt(ch == ' ' || ch == '\t' || ch == '\n'
                    || ch == '\r' || ch == '\f' || ch == 0x0B ? 1 : 0);
            case "isupper" -> Value.ofInt(ch >= 'A' && ch <= 'Z' ? 1 : 0);
            case "islower" -> Value.ofInt(ch >= 'a' && ch <= 'z' ? 1 : 0);
            case "toupper" -> Value.ofInt(ch >= 'a' && ch <= 'z' ? ch - 32 : ch);
            case "tolower" -> Value.ofInt(ch >= 'A' && ch <= 'Z' ? ch + 32 : ch);
            default -> throw DsvizError.compile(c.line, c.col, "未知的 ctype 函数 " + fn, null);
        };
    }

    /** 给需要地址的实参（数组名 → 基址）。 */
    private int addrOfExpr(Ast.Expr e) {
        return lvalue(e).addr();
    }

    private void requireArg(Ast.Call c, int index, Ast.Expr fmt, String fnName) {
        if (index >= c.args.size()) {
            throw DsvizError.compile(fmt.line, fmt.col,
                    fnName + " 的格式串需要的参数比实际给的多",
                    "数一数格式串里的 %d/%c/%s/%f 个数。");
        }
    }

    /**
     * 读 C 字符串的原始字节（直到 NUL；上限 4096 字节）。
     * <p>TASK-0026：字符串在内存里就是 UTF-8 字节；strlen/strcpy/strcat/strcmp/%s 都基于它。
     */
    private byte[] readCBytes(int addr) {
        byte[] tmp = new byte[4096];
        int n = 0;
        while (n < tmp.length) {
            byte b = mem.readByte(addr + n);
            if (b == 0) {
                break;
            }
            tmp[n++] = b;
        }
        return java.util.Arrays.copyOf(tmp, n);
    }

    /** 读 C 字符串并按 UTF-8 解码（%s 输出 / 展示用；与 gcc 输出逐字符一致）。 */
    private String readCString(int addr) {
        return new String(readCBytes(addr), java.nio.charset.StandardCharsets.UTF_8);
    }

    Value doMalloc(Ast.Call c) {
        if (c.args.isEmpty()) {
            throw DsvizError.compile(c.line, c.col, "malloc 缺少参数", "写法：malloc(sizeof(LNode))");
        }
        int size = eval(c.args.get(0)).asInt();
        int addr = allocator.malloc(mem, budget, size, new CType.Ptr(CType.CHAR), "malloc", c.line, c.col);
        emit(Kind.ALLOC, c.line, c.col, "malloc(" + size + ") → " + hex(addr), null);
        return Value.ofPtr(CType.CHAR, addr);
    }

    Value doFree(Ast.Call c) {
        if (c.args.isEmpty()) {
            return Value.ofInt(0);
        }
        Value p = eval(c.args.get(0));
        int addr = p.asInt();
        Mem.Block b = mem.find(addr);
        int size = b == null ? 0 : b.size;
        mem.free(addr);
        allocator.free(addr, size);
        emit(Kind.FREE, c.line, c.col, "free(" + hex(addr) + ")", null);
        return Value.ofInt(0);
    }

    /**
     * {@code void exit(int status)}（TASK-0025 §二-2）：<b>立即结束整个程序</b>（正常结束，不是错误）。
     *
     * <p>在调用处发一条 {@code Kind.SYSCALL} 帧（{@code note = 调用 exit(n)，程序结束}），
     * 然后抛 {@link ExitSignal} 跳穿所有帧 —— 之后的语句/调用一条都不再执行。
     * 与 {@code return} 的区别：{@code return} 只结束当前函数（发 RETURN 帧、回到调用者）；
     * {@code exit} 结束整个程序（不返回任何调用者）。
     */
    Value doExit(Ast.Call c) {
        int status = c.args.isEmpty() ? 0 : eval(c.args.get(0)).asInt();
        emit(Kind.SYSCALL, c.line, c.col, "调用 exit(" + status + ")，程序结束", null);
        throw new ExitSignal(status);
    }

    private int internString(String s) {
        // TASK-0026：字符串字面量按 UTF-8 字节写入 char 内存（中文 3 字节 + '\0'）
        byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Mem.Block b = mem.allocGlobal(bytes.length + 1,
                new CType.Arr(CType.CHAR, bytes.length + 1), "字符串字面量");
        for (int i = 0; i < bytes.length; i++) {
            mem.writeByte(b.addr + i, bytes[i]);
        }
        mem.writeByte(b.addr + bytes.length, (byte) 0);
        return b.addr;
    }

    // ============================ 左值 ============================

    private LValue lookup(String name) {
        Frame fr = frames.peek();
        if (fr != null) {
            LValue lv = fr.locals.get(name);
            if (lv != null) {
                return lv;
            }
        }
        return globals.get(name);
    }

    private LValue lvalue(Ast.Expr e) {
        if (e instanceof Ast.Ident id) {
            LValue lv = lookup(id.name);
            if (lv == null) {
                throw DsvizError.compile(id.line, id.col, "未声明的标识符 '" + id.name + "'", null);
            }
            return lv;
        }
        if (e instanceof Ast.Member m) {
            return memberLV(m);
        }
        if (e instanceof Ast.Index ix) {
            return indexedLV(ix, true);
        }
        if (e instanceof Ast.Unary u && u.op.equals("*")) {
            Value p = eval(u.operand);
            return deref(p, u.line, u.col, src(u.operand));
        }
        throw DsvizError.compile(e.line, e.col, "赋值左边必须是变量（不能是表达式）", null);
    }

    private LValue memberLV(Ast.Member m) {
        CType.Struct st;
        int baseAddr;
        if (m.arrow) {
            Value p = eval(m.target);
            if (p.asInt() == 0) {
                throw DsvizError.runtime(m.line, m.col,
                        "空指针解引用：" + (m.target instanceof Ast.Ident id ? id.name : "指针")
                                + " 是 NULL，访问 " + (m.target instanceof Ast.Ident id2 ? id2.name : "")
                                + "->" + m.name + " 非法",
                        "先判断指针是否为 NULL，或检查 malloc 是否成功。");
            }
            Mem.Block b = mem.find(p.asInt());
            if (b == null) {
                throw DsvizError.runtime(m.line, m.col,
                        "访问了未分配的内存（地址 " + hex(p.asInt()) + "）", "检查指针是否已被 free。");
            }
            CType t = p.type.pointee();
            if (t instanceof CType.Ref r) {
                t = r.base;
            }
            if (!(t instanceof CType.Struct s2)) {
                throw DsvizError.compile(m.line, m.col, "-> 左边不是结构体指针", null);
            }
            st = s2;
            baseAddr = p.asInt();
        } else {
            Value v = eval(m.target);
            if (v.type instanceof CType.Ref r) {
                st = (CType.Struct) r.base;
            } else if (v.type instanceof CType.Struct s2) {
                st = s2;
            } else {
                throw DsvizError.compile(m.line, m.col, ". 左边不是结构体", null);
            }
            baseAddr = v.asInt();
        }
        FieldInfo fi = st.def.fields.get(m.name);
        if (fi == null) {
            throw DsvizError.compile(m.line, m.col,
                    st.display() + " 里没有字段 '" + m.name + "'",
                    "可用字段：" + st.def.fieldList());
        }
        return new LValue.Cell(mem, baseAddr + fi.offset, fi.type);
    }

    private LValue indexedLV(Ast.Index ix, boolean forWrite) {
        CType at = ix.array.type;
        Value idxV = eval(ix.index);
        int index = idxV.asInt();

        CType elem;
        int baseAddr;
        if (at instanceof CType.Arr arr) {
            elem = arr.elem;
            Value base = eval(ix.array);
            baseAddr = base.asInt();
            if (index < 0 || index >= arr.len) {
                String what = "数组下标越界：下标 " + index + " 超出合法范围 [0, " + (arr.len - 1) + "]";
                // 分级策略（DESIGN §10.2）：读 → 标红继续；写 → 中止
                if (forWrite) {
                    throw DsvizError.runtime(ix.line, ix.col, what,
                            "越界写会覆盖别的数据，已中止；检查循环边界（教材里常见 j <= n 与 j < n 混淆）。");
                }
                if (strictBounds) {
                    throw DsvizError.runtime(ix.line, ix.col, what,
                            "严格模式已打开：越界读也会中止。");
                }
                emit(Kind.ERROR, ix.line, ix.col,
                        what + "（已按 C 的真实行为继续执行，读到的是相邻内存）",
                        null);
            }
        } else if (at instanceof CType.Ptr p) {
            elem = p.base;
            Value base = eval(ix.array);
            baseAddr = base.asInt();
            Mem.Block b = mem.find(baseAddr);
            if (b == null) {
                throw DsvizError.runtime(ix.line, ix.col,
                        "通过空指针或未分配内存做下标访问（地址 " + hex(baseAddr) + "）", null);
            }
        } else {
            throw DsvizError.compile(ix.line, ix.col, "对非数组/指针使用了下标", null);
        }
        return new LValue.Cell(mem, baseAddr + index * Math.max(1, elem.size()), elem);
    }

    private LValue deref(Value p, int line, int col, String name) {
        if (p.asInt() == 0) {
            throw DsvizError.runtime(line, col,
                    "空指针解引用：" + (name == null ? "指针" : name) + " 是 NULL",
                    "先判断是否为 NULL，或检查 malloc 是否成功。");
        }
        Mem.Block b = mem.find(p.asInt());
        if (b == null) {
            throw DsvizError.runtime(line, col,
                    "解引用了未分配的内存（地址 " + hex(p.asInt()) + "）",
                    "指针可能已被 free，或从未 malloc。");
        }
        CType t = p.type.pointee();
        if (t == null) {
            t = CType.INT;
        }
        return new LValue.Cell(mem, p.asInt(), t);
    }

    // ============================ 类型转换 ============================

    private Value coerce(Value v, CType target) {
        if (v == null) {
            return Value.zero(target);
        }
        if (target instanceof CType.Ref r) {
            return coerce(v, r.base);
        }
        // 函数值（函数名做实参）不能被转换成整数/指针而丢掉「叫什么名字」
        if (v.funcRef != null && (target instanceof CType.Func
                || (target instanceof CType.Ptr p && p.base instanceof CType.Func))) {
            return v.asType(target);
        }
        if (target == CType.DOUBLE || target == CType.FLOAT) {
            return v.type == CType.DOUBLE ? v.asType(target) : Value.ofDouble(v.asInt()).asType(target);
        }
        if (target == CType.CHAR) {
            return Value.ofChar(v.asInt());
        }
        if (target.isInteger()) {
            return Value.ofInt(v.type == CType.DOUBLE ? (int) v.asDouble() : v.asInt());
        }
        if (target instanceof CType.Ptr || target instanceof CType.Arr) {
            if (v.type instanceof CType.Ptr || v.type instanceof CType.Arr) {
                if (target instanceof CType.Arr && v.type instanceof CType.Ptr) {
                    // 字符串字面量 → char 数组初始化：保留"源是指针"的类型，
                    // 让 LValue.set 按源块可用字节拷贝并补零（TASK-0026：char s[20] = "中文";）
                    return v;
                }
                return v.asType(target);
            }
            return Value.ofPtr(target.pointee(), v.asInt()).asType(target);
        }
        return v.asType(target);
    }

    // ============================ 事件 ============================

    /** {@code "view": {"directed": …}} 的覆盖值（null = 让引擎按矩阵对称性自动判）。 */
    private Boolean viewDirected;

    public void configureDirected(Boolean directed) {
        this.viewDirected = directed;
    }

    private boolean isNodeDone(int addr) {
        Integer owner = nodeOwner.get(addr);
        return owner != null && returnedFrames.contains(owner);
    }

    private void emit(Kind kind, int line, int col, String note, List<Event.StatView> stats) {
        if (suppress) {
            return;
        }
        seq++;
        String out = takeOutput();
        // 快照会把每个单元格都读一遍，那不是程序行为；先把痕迹取走，再关掉记录
        Set<Integer> wrote = mem.takeMarks(true);
        Set<Integer> read = mem.takeMarks(false);
        mem.setMarking(false);
        Event.Logic logic = LogicBuilder.build(mem, visibleVars(), allArrayVars(), allVarChain(),
                viewHint, viewRoot, viewDirected, this::idOf, this::isNodeDone, read, wrote,
                treeGrown, outerVarChain(), distanceLock);
        if (logic != null && logic.layout() == Event.Layout.TREE && logic.nodes().size() >= 2) {
            treeGrown = true;       // 这次运行真的长出树了，之后单结点帧也照常显示
        }
        List<Event.StatView> st = stats != null ? stats : new java.util.ArrayList<>();
        if (logic != null && logic.layout() == Event.Layout.BARS) {
            st.add(new Event.StatView("比较", String.valueOf(cmps)));
            st.add(new Event.StatView("移动", String.valueOf(mem.arrayWrites)));
        }
        this.curRead = read;
        this.curWrote = wrote;
        Event e = new Event(seq, line, col, kind, snapshotFrames(), snapshotVars(),
                snapshotBlocks(), note, out.isEmpty() ? "" : out,
                st, 1, logic);
        this.curRead = Set.of();
        this.curWrote = Set.of();
        mem.setMarking(true);
        sink.emit(e);
    }

    /**
     * 全局 + 所有帧的局部变量（内层覆盖外层，不按类型过滤）。
     *
     * <p>为什么需要：Kruskal 在 {@code UnionSet(ru,rv)} 里写 set[]，此时栈顶帧是 UnionSet，
     * 而循环下标 {@code i} 在外层 Kruskal 帧里——只看栈顶就找不到它，边状态判不出来。
     */
    /**
     * 外层优先的变量链（TASK-0013 §三-1）：同名变量<b>保留最外层帧的绑定</b>。
     *
     * <p>用途：递归时形参 {@code T} 会遮蔽整棵树的根（{@code PreOrder(T)} 里的 {@code T=NULL}
     * 只是"回退到空孩子"，不是"树不存在"）。根选择要看到<b>调用者帧</b>里的那个 {@code T}。
     *
     * <p>注意与 {@link #allVarChain()} 的区别：那个是"内层覆盖外层"（BARS 取循环下标要用当前值），
     * 这里是"外层优先"（找根要用最初的绑定），两个语义都需要，不能合并。
     */
    private Map<String, LValue> outerVarChain() {
        Map<String, LValue> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, LValue> e : globals.entrySet()) {
            out.putIfAbsent(e.getKey(), e.getValue());
        }
        java.util.List<Frame> chain = new java.util.ArrayList<>(frames);
        java.util.Collections.reverse(chain);          // 外层 → 内层
        for (Frame fr : chain) {
            for (Map.Entry<String, LValue> e : fr.locals.entrySet()) {
                out.putIfAbsent(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    private Map<String, LValue> allVarChain() {
        Map<String, LValue> out = new java.util.LinkedHashMap<>(globals);
        java.util.List<Frame> chain = new java.util.ArrayList<>(frames);
        java.util.Collections.reverse(chain);          // 外层 → 内层
        for (Frame fr : chain) {
            out.putAll(fr.locals);
        }
        return out;
    }

    /**
     * 所有帧（含外层）里的数组变量。
     *
     * <p>为什么单拎出来：{@code sort(int a[], int n)} 里的 {@code a} 是<b>指针</b>，
     * 顶着外层那个真正的数组；只看当前帧就找不到“数组有多长”，条形图会整段时间是空的。
     */
    private Map<String, LValue> allArrayVars() {
        Map<String, LValue> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, LValue> e : globals.entrySet()) {
            if (e.getValue().type() instanceof CType.Arr) {
                out.put(e.getKey(), e.getValue());
            }
        }
        java.util.List<Frame> chain = new java.util.ArrayList<>(frames);
        java.util.Collections.reverse(chain);          // 外层 → 内层
        for (Frame fr : chain) {
            for (Map.Entry<String, LValue> e : fr.locals.entrySet()) {
                if (e.getValue().type() instanceof CType.Arr) {
                    out.put(e.getKey(), e.getValue());
                }
            }
        }
        return out;
    }

    /** 全局 + 当前帧局部（同名时局部覆盖全局），供逻辑推导使用。 */
    private Map<String, LValue> visibleVars() {
        Map<String, LValue> out = new java.util.LinkedHashMap<>(globals);
        Frame fr = frames.peek();
        if (fr != null) {
            out.putAll(fr.locals);
        }
        return out;
    }

    private List<Event.FrameInfo> snapshotFrames() {
        List<Event.FrameInfo> out = new ArrayList<>();
        int depth = 0;
        for (var it = frames.descendingIterator(); it.hasNext(); depth++) {
            Frame f = it.next();
            out.add(new Event.FrameInfo(f.func, f.callLine, f.callCol, depth));
        }
        return out;
    }

    private List<Event.VarView> snapshotVars() {
        List<Event.VarView> out = new ArrayList<>();
        Frame fr = frames.peek();
        for (Map.Entry<String, LValue> e : globals.entrySet()) {
            out.add(varView(e.getKey(), e.getValue(), "GLOBAL"));
        }
        if (fr != null) {
            for (Map.Entry<String, LValue> e : fr.locals.entrySet()) {
                out.add(varView(e.getKey(), e.getValue(), "LOCAL"));
            }
        }
        return out;
    }

    private Event.VarView varView(String name, LValue lv, String scope) {
        Value v;
        try {
            v = lv.get();
        } catch (RuntimeException ex) {
            v = null;
        }
        String ref = null;
        String val;
        if (v != null && (v.type instanceof CType.Ptr || v.type instanceof CType.Arr
                || v.type instanceof CType.Struct) && v.bits != 0) {
            ref = idOf((int) v.bits);
            val = hex((int) v.bits);
        } else if (v != null && v.type instanceof CType.Struct) {
            val = "{…}";
        } else {
            val = v == null ? "?" : v.toString();
        }
        return new Event.VarView(name, lv.type().display(), val, lv.addr(), ref, scope,
                lv.isRef() ? "ref" : "normal");
    }

    /** 结构体在界面上的名字：优先 struct 标签，匿名结构体退回 typedef 别名（HTNode）。 */
    private static String structName(CType.Struct st) {
        String tag = st.def.tag;
        if (tag != null && !tag.isBlank() && !"<anon>".equals(tag) && !"<anonymous>".equals(tag)) {
            return tag;
        }
        String alias = st.def.alias;
        if (alias != null && !alias.isBlank()) {
            return alias;
        }
        return "elem";
    }

    /** 一块内存里最多拆成多少个逻辑单元（防止超大结构体数组把内存视图拖垮）。 */
    private static final int MAX_ELEM_BLOCKS = 64;

    private List<Event.BlockView> snapshotBlocks() {
        List<Event.BlockView> out = new ArrayList<>();
        for (Mem.Block b : mem.blocks()) {
            if (!b.alive) {
                continue;
            }
            // 堆上的「结构体数组」：malloc(n*sizeof(结构体)) 且 n>=2（TASK-0012 §二-1）。
            // 逐元素拆成 n 个逻辑单元，地址按 sizeof 递增 —— 哈夫曼的 HT 就是这种。
            if (b.count > 1 && b.type instanceof CType.Struct st) {
                String name = structName(st);
                int shown = Math.min(b.count, MAX_ELEM_BLOCKS);
                for (int i = 0; i < shown; i++) {
                    int a = b.addr + i * st.size();
                    List<Event.CellView> cells = new ArrayList<>();
                    expandCells(st, a, "", cells, 0);
                    out.add(new Event.BlockView(idOf(a), a, st.size(), cells,
                            "normal", "struct", name + "[" + i + "]"));
                }
                if (b.count > shown) {
                    out.add(new Event.BlockView(idOf(b.addr + shown * st.size()),
                            b.addr + shown * st.size(), st.size(),
                            List.of(new Event.CellView("…", "还有 " + (b.count - shown) + " 个单元",
                                    null, "dim", "", b.addr + shown * st.size())),
                            "normal", "struct", name + "…"));
                }
                continue;
            }
            out.add(new Event.BlockView(idOf(b.addr), b.addr, b.size, cellsOf(b),
                    "normal", b.type instanceof CType.Arr ? "array" : "struct", b.tag));
        }
        return out;
    }

    /**
     * 把一块内存展开成单元格（P2 技术债 #5：结构体数组 / 二维数组 / 嵌入结构体<b>必须展开</b>，不得折叠成 …）。
     *
     * <p>单元格键用路径式命名：{@code elem[3]}、{@code elem[1][2]}、{@code vertices[4].firstarc}。
     */
    private List<Event.CellView> cellsOf(Mem.Block b) {
        List<Event.CellView> cells = new ArrayList<>();
        if (b.type instanceof CType.Struct) {
            // 结构体：字段名就是顶层键（elem[0]、length）
            expandCells(b.type, b.addr, "", cells, 0);
        } else if (b.type instanceof CType.Arr) {
            // 顶层数组：用变量名做前缀（a[0][0]），否则视图无法区分多个数组
            expandCells(b.type, b.addr, b.tag == null ? "elem" : b.tag, cells, 0);
        } else {
            cells.add(cellOf(b.tag == null ? "value" : b.tag, b.addr, b.type, ""));
        }
        return cells;
    }

    /** 单块最多展开多少格（超了才折叠，防止 20×20 以上的矩阵把内存拖垮）。 */
    private static final int MAX_CELLS_PER_BLOCK = 600;

    private void expandCells(CType t, int addr, String key, List<Event.CellView> out, int depth) {
        if (out.size() >= MAX_CELLS_PER_BLOCK) {
            if (out.size() == MAX_CELLS_PER_BLOCK) {
                out.add(new Event.CellView("…", "还有更多格", null, "dim", "", addr));
            }
            return;
        }
        if (t instanceof CType.Struct s) {
            for (FieldInfo f : s.def.fields.values()) {
                expandCells(f.type, addr + f.offset,
                        key.isEmpty() ? f.name : key + "." + f.name, out, depth + 1);
            }
            return;
        }
        if (t instanceof CType.Arr a) {
            int es = Math.max(1, a.elem.size());
            for (int i = 0; i < a.len; i++) {
                expandCells(a.elem, addr + i * es, key + "[" + i + "]", out, depth + 1);
            }
            return;
        }
        out.add(cellOf(key, addr, t, ""));
    }

    /**
     * 本帧该地址区间的读写状态（TASK-0027 §二-2-4）：字节区间 [addr, addr+size) 与 marks 地址有交集即命中。
     * 写过 → {@code swap}（红/粉）；只读过 → {@code active}（黄）；都没动 → {@code normal}。
     * 仅换 {@code CellView.state} 的取值，不改 Event 形状。
     */
    private String cellState(int addr, CType t) {
        int size = Math.max(1, t == null ? 4 : t.size());
        int end = addr + size;
        for (int m : curWrote) {
            if (m >= addr && m < end) {
                return "swap";
            }
        }
        for (int m : curRead) {
            if (m >= addr && m < end) {
                return "active";
            }
        }
        return "normal";
    }

    private Event.CellView cellOf(String k, int addr, CType t, String flag) {
        String st = cellState(addr, t);
        if (t instanceof CType.Struct || t instanceof CType.Arr) {
            return new Event.CellView(k, hex(addr), idOf(addr), st, flag, addr);
        }
        if (t == CType.CHAR) {
            int v = mem.readByte(addr);
            int u = v & 0xFF;
            if (u >= 0x80) {
                // 非 ASCII 字节（UTF-8 多字节的一部分）：显示 xE4 这种十六进制角标，不渲染乱码
                return new Event.CellView(k, String.valueOf(u), null, st,
                        "x" + String.format("%02X", u), addr);
            }
            return new Event.CellView(k, String.valueOf(v), null, st,
                    flag.isEmpty() ? "'" + (char) v + "'" : flag, addr);
        }
        if (t == CType.DOUBLE || t == CType.FLOAT) {
            return new Event.CellView(k, String.valueOf(mem.readDouble(addr)), null, st, flag, addr);
        }
        int v = mem.readInt(addr);
        if (t instanceof CType.Ptr || t instanceof CType.Ref) {
            if (v == 0) {
                return new Event.CellView(k, "NULL", null, st, flag, addr);
            }
            return new Event.CellView(k, hex(v), idOf(v), st, flag, addr);
        }
        // 整型数组里存的是字符码时，把字符显示在角标上（ElemType=int 的教学友好处理）
        String extra = flag;
        if (v >= 32 && v < 127) {
            extra = (flag.isEmpty() ? "" : flag + " ") + "'" + (char) v + "'";
        }
        return new Event.CellView(k, String.valueOf(v), null, st, extra, addr);
    }

    /** 本次运行是否已经出现过 ≥2 结点的树（单结点"树"不显示，见 LogicBuilder.build）。 */
    private boolean treeGrown = false;
    /**
     * 距离矩阵的"整段判定"锁（TASK-0013 §三-2）。
     *
     * <p>一旦某帧观察到"矩阵数值随执行变化"，本段执行从此一律按距离矩阵显示 ——
     * 演示中途从图突然变成表格比一直显示表格更糟，来回横跳更糟。
     */
    private final boolean[] distanceLock = {false};
    /** 本帧的读/写 marks（TASK-0027：CellView.state = swap/active/normal 由此判定）。 */
    private Set<Integer> curRead = Set.of();
    private Set<Integer> curWrote = Set.of();

    private String idOf(int addr) {
        Mem.Block b = mem.find(addr);
        if (b == null) {
            return null;
        }
        // 堆上的「结构体数组」逐元素给 id（TASK-0012 §二-1）：
        // 否则 13 个 HTNode 会共用一个 id，树节点互相覆盖、边全成了自环。
        if (b.count > 1 && b.type instanceof CType.Struct st && st.size() > 0
                && (addr - b.addr) % st.size() == 0 && addr < b.end()) {
            return blockIds.computeIfAbsent(addr, a -> "b" + Integer.toHexString(a).toUpperCase());
        }
        return blockIds.computeIfAbsent(b.addr, a -> "b" + Integer.toHexString(a).toUpperCase());
    }

    public static String hex(int v) {
        return String.format("0x%04X", v);
    }

    /** 把一次运行期错误也发成一帧，让 UI 能“停在出错的那一步”。 */
    public void reportError(DsvizError e) {
        int l = e.line() > 0 ? e.line() : line;
        int c = e.col() > 0 ? e.col() : col;
        suppress = false;
        emit(Kind.ERROR, l, c, e.format(), null);
    }

    // ============================ 表达式源码（供 note 用） ============================

    private String src(Ast.Expr e) {
        String s = print(e);
        return s.length() > 48 ? s.substring(0, 45) + "…" : s;
    }

    private String print(Ast.Expr e) {
        if (e instanceof Ast.IntLit l) {
            return String.valueOf(l.value);
        }
        if (e instanceof Ast.CharLit l) {
            return "'" + (char) l.value + "'";
        }
        if (e instanceof Ast.DoubleLit l) {
            return String.valueOf(l.value);
        }
        if (e instanceof Ast.StrLit l) {
            return "\"" + l.value + "\"";
        }
        if (e instanceof Ast.Ident id) {
            return id.name;
        }
        if (e instanceof Ast.Binary b) {
            return print(b.left) + " " + b.op + " " + print(b.right);
        }
        if (e instanceof Ast.Unary u) {
            if (u.op.endsWith("++") || u.op.endsWith("--")) {
                return print(u.operand) + u.op.substring(1);
            }
            return u.op + print(u.operand);
        }
        if (e instanceof Ast.Assign a) {
            return print(a.target) + " " + a.op + " " + print(a.value);
        }
        if (e instanceof Ast.Call c) {
            StringBuilder sb = new StringBuilder(print(c.callee)).append('(');
            for (int i = 0; i < c.args.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(print(c.args.get(i)));
            }
            return sb.append(')').toString();
        }
        if (e instanceof Ast.Member m) {
            return print(m.target) + (m.arrow ? "->" : ".") + m.name;
        }
        if (e instanceof Ast.Index ix) {
            return print(ix.array) + "[" + print(ix.index) + "]";
        }
        if (e instanceof Ast.Cast c) {
            return "(" + c.target.display() + ")" + print(c.value);
        }
        if (e instanceof Ast.Sizeof sz) {
            return "sizeof(" + (sz.target != null ? sz.target.display() : print(sz.value)) + ")";
        }
        if (e instanceof Ast.Ternary t) {
            return print(t.cond) + " ? " + print(t.then) + " : " + print(t.otherwise);
        }
        return "…";
    }
}

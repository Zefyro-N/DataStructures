/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.type;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.parser.Parser;
import com.dsviz.core.parser.ast.Ast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 编译期静态检查（DESIGN §10.1 的 9 类检查），并顺带把 {@code Expr.type} 填好供解释器直接使用。
 *
 * <p>检查项：语法错（解析器已报）、标识符未声明（带「你是不是想写 xxx」）、类型不匹配、
 * 函数未定义/实参不符、结构体字段不存在、数组下标常量越界、缺少 return、
 * 白名单外调用、不支持的语法。
 */
public final class TypeChecker {

    /** 检查结果：函数表 + 全局变量声明，交给解释器建运行时环境。 */
    public record Checked(Map<String, Ast.FuncDecl> funcs, List<Ast.VarDecl> globals) {
    }

    private static final class Sym {
        final CType type;       // 变量/函数指针的类型
        final Ast.FuncDecl fn;  // 顶层函数（type 为 null 时使用）

        Sym(CType type, Ast.FuncDecl fn) {
            this.type = type;
            this.fn = fn;
        }
    }

    private static final class Scope {
        final Scope parent;
        final Map<String, Sym> syms = new LinkedHashMap<>();

        Scope(Scope parent) {
            this.parent = parent;
        }

        Sym find(String name) {
            for (Scope s = this; s != null; s = s.parent) {
                Sym v = s.syms.get(name);
                if (v != null) {
                    return v;
                }
            }
            return null;
        }

        Set<String> visibleNames() {
            Set<String> out = new LinkedHashSet<>();
            for (Scope s = this; s != null; s = s.parent) {
                out.addAll(s.syms.keySet());
            }
            return out;
        }
    }

    /** 内建函数（TASK-0005 起含 scanf / rand / srand / time / string.h 五函数）。 */
    private static final Set<String> BUILTINS = Set.of(
            "printf", "sprintf", "malloc", "free", "sizeof", "exit",
            "scanf", "rand", "srand", "time",
            "strlen", "strcpy", "strcmp", "strcat", "memset",
            "getchar", "putchar",
            "isdigit", "isalpha", "isspace", "isupper", "islower", "toupper", "tolower");
    /**
     * 永久不支持、且要给出准确原因的库函数。
     *
     * <p>注意：{@code rand/srand/scanf/time} 已在 TASK-0005 转正，不再在这里。
     */
    private static final Set<String> BANNED = Set.of(
            "system", "fopen", "fclose", "fread", "fwrite", "fprintf", "fscanf",
            "puts", "exec", "fork", "remove", "rename");
    // 输入类不支持的函数（gets / fgets / sscanf / getline / getch / getche）由
    // CodeSniffer.ADAPT_INPUT_FN 给出准确原因 + 改法（TASK-0024：不在这里泛化成"文件 IO"）

    private final Map<String, Ast.FuncDecl> funcs = new LinkedHashMap<>();
    private final List<Ast.VarDecl> globals = new ArrayList<>();
    private Scope globalsScope;
    private Scope scope;
    private Ast.FuncDecl currentFunc;

    private TypeChecker() {
    }

    public static Checked check(Parser.Result result) {
        TypeChecker tc = new TypeChecker();
        return tc.run(result.unit());
    }

    private Checked run(Ast.Unit unit) {
        globalsScope = new Scope(null);
        scope = globalsScope;

        // 第一遍：登记所有函数与全局变量（支持函数互相调用与前置声明）
        for (Ast.Decl d : unit.decls) {
            if (d instanceof Ast.FuncDecl f) {
                if (f.isDefinition()) {
                    Ast.FuncDecl prev = funcs.get(f.name);
                    if (prev != null && prev.isDefinition()) {
                        throw DsvizError.compile(f.line, f.col,
                                "函数 '" + f.name + "' 重复定义",
                                "C 里同名函数只能定义一次；改个名字，或删掉重复的那份。");
                    }
                    funcs.put(f.name, f);
                } else if (!funcs.containsKey(f.name)) {
                    funcs.put(f.name, f);
                }
                CType ft = new CType.Func(f.ret, paramTypes(f), f.variadic);
                globalsScope.syms.put(f.name, new Sym(ft, f));
            } else if (d instanceof Ast.VarDecl v) {
                if (globalsScope.syms.containsKey(v.name)) {
                    throw DsvizError.compile(v.line, v.col,
                            "全局变量 '" + v.name + "' 重复定义", "同名全局变量只能定义一次。");
                }
                globalsScope.syms.put(v.name, new Sym(v.type, null));
                globals.add(v);
            }
        }

        // 第二遍：函数体与全局初始化表达式
        for (Ast.VarDecl v : globals) {
            if (v.init != null) {
                if (v.init instanceof Ast.InitList il) {
                    checkInitList(v.type, il, "全局变量 '" + v.name + "'");
                } else {
                    CType t = typeOf(v.init);
                    requireAssignable(v.type, t, v.init, "全局变量 '" + v.name + "' 的初始值类型不符");
                }
            }
        }
        for (Ast.FuncDecl f : funcs.values()) {
            if (!f.isDefinition()) {
                continue;
            }
            currentFunc = f;
            scope = new Scope(globalsScope);
            for (Ast.Param p : f.params) {
                scope.syms.put(p.name, new Sym(p.type, null));
            }
            walkStmt(f.body);
            checkMissingReturn(f);
        }
        scope = globalsScope;
        return new Checked(funcs, globals);
    }

    private static List<CType> paramTypes(Ast.FuncDecl f) {
        List<CType> out = new ArrayList<>();
        for (Ast.Param p : f.params) {
            out.add(p.type);
        }
        return out;
    }

    // ============================ 语句 ============================

    private void walkStmt(Ast.Stmt s) {
        if (s == null) {
            return;
        }
        if (s instanceof Ast.BlockStmt b) {
            Scope saved = scope;
            scope = new Scope(scope);
            for (Ast.Stmt x : b.stmts) {
                walkStmt(x);
            }
            scope = saved;
            return;
        }
        if (s instanceof Ast.DeclStmt ds) {
            for (Ast.Decl d : ds.decls) {
                declareLocal(d);
            }
            return;
        }
        if (s instanceof Ast.ExprStmt es) {
            if (es.expr != null) {
                typeOf(es.expr);
            }
            return;
        }
        if (s instanceof Ast.IfStmt is) {
            requireScalar(typeOf(is.cond), is.cond, "if 条件");
            walkStmt(is.then);
            walkStmt(is.otherwise);
            return;
        }
        if (s instanceof Ast.WhileStmt ws) {
            requireScalar(typeOf(ws.cond), ws.cond, "while 条件");
            walkStmt(ws.body);
            return;
        }
        if (s instanceof Ast.DoWhileStmt dw) {
            walkStmt(dw.body);
            requireScalar(typeOf(dw.cond), dw.cond, "do-while 条件");
            return;
        }
        if (s instanceof Ast.ForStmt fs) {
            Scope saved = scope;
            scope = new Scope(scope);
            if (fs.init != null) {
                walkStmt(fs.init);
            }
            if (fs.cond != null) {
                requireScalar(typeOf(fs.cond), fs.cond, "for 条件");
            }
            if (fs.step != null) {
                typeOf(fs.step);
            }
            walkStmt(fs.body);
            scope = saved;
            return;
        }
        if (s instanceof Ast.SwitchStmt sw) {
            requireScalar(typeOf(sw.subject), sw.subject, "switch 表达式");
            for (Ast.CaseLabel cl : sw.labels) {
                if (cl.value != null) {
                    typeOf(cl.value);
                }
                for (Ast.Stmt x : cl.stmts) {
                    walkStmt(x);
                }
            }
            return;
        }
        if (s instanceof Ast.ReturnStmt rs) {
            if (currentFunc != null) {
                if (rs.value == null && currentFunc.ret != CType.VOID) {
                    throw DsvizError.compile(rs.line, rs.col,
                            "函数 '" + currentFunc.name + "' 需要返回值，但这里 return 后面是空的",
                            "非 void 函数必须返回一个值；void 函数才允许 return;");
                }
                if (rs.value != null) {
                    CType t = typeOf(rs.value);
                    requireAssignable(currentFunc.ret, t, rs.value,
                            "返回值类型与函数 '" + currentFunc.name + "' 的返回类型不符");
                }
            }
            return;
        }
        // break / continue：只需保证在循环/switch 内（宽松处理，运行期自然处理）
    }

    private void declareLocal(Ast.Decl d) {
        if (!(d instanceof Ast.VarDecl v)) {
            return;
        }
        if (v.type instanceof CType.Func) {
            throw DsvizError.unsupported(v.line, v.col, "局部函数定义");
        }
        if (v.type instanceof CType.Ptr p && p.base instanceof CType.Func) {
            throw DsvizError.unsupported(v.line, v.col,
                    "局部函数指针变量（只支持全局函数指针变量与函数名作为实参）")
                    .withHint("把函数指针变量挪到全局，或者直接把函数名当实参传，"
                            + "例如 PreOrderTraverse(T, PrintElement);");
        }
        if (v.init != null) {
            if (v.init instanceof Ast.InitList il) {
                checkInitList(v.type, il, "变量 '" + v.name + "'");
            } else {
                CType t = typeOf(v.init);
                requireAssignable(v.type, t, v.init, "变量 '" + v.name + "' 的初始值类型不符");
            }
        }
        scope.syms.put(v.name, new Sym(v.type, null));
    }

    /** 花括号初始化：逐元素（或逐字段）检查与目标类型是否相容。 */
    private void checkInitList(CType target, Ast.InitList il, String where) {
        if (target instanceof CType.Arr a) {
            // C 语义：如果第一项是标量，后面都按"最内层元素"依次填补（int dp[4][6] = {0};）
            boolean flatten = !il.items.isEmpty() && !(il.items.get(0) instanceof Ast.InitList);
            if (flatten) {
                CType et = a;
                while (et instanceof CType.Arr inner) {
                    et = inner.elem;
                }
                CType leaf = et;
                int leafSize = Math.max(1, leaf.size());
                int total = Math.max(1, target.size() / leafSize);
                if (il.items.size() > total) {
                    throw DsvizError.compile(il.line, il.col,
                            where + " 的初始化列表有 " + il.items.size() + " 项，超过数组长度（元素总数）" + total,
                            "删掉多余项，或把数组写大一点。");
                }
                for (Ast.Expr it : il.items) {
                    if (it instanceof Ast.InitList sub) {
                        checkInitList(leaf, sub, where);
                    } else {
                        requireAssignable(leaf, typeOf(it), it, where + " 的元素初始值类型不符");
                    }
                }
                return;
            }
            if (il.items.size() > a.len) {
                throw DsvizError.compile(il.line, il.col,
                        where + " 的初始化列表有 " + il.items.size() + " 项，超过数组长度 " + a.len,
                        "删掉多余项，或把数组写长一点。");
            }
            for (Ast.Expr it : il.items) {
                if (it instanceof Ast.InitList sub) {
                    checkInitList(a.elem, sub, where);
                } else {
                    requireAssignable(a.elem, typeOf(it), it, where + " 的元素初始值类型不符");
                }
            }
            return;
        }
        if (target instanceof CType.Struct st) {
            int k = 0;
            for (java.util.Map.Entry<String, FieldInfo> f : st.def.fields.entrySet()) {
                if (k >= il.items.size()) {
                    break;
                }
                Ast.Expr it = il.items.get(k++);
                if (it instanceof Ast.InitList sub) {
                    checkInitList(f.getValue().type, sub, where);
                } else {
                    requireAssignable(f.getValue().type, typeOf(it), it,
                            where + " 的字段 '" + f.getKey() + "' 初始值类型不符");
                }
            }
            return;
        }
        if (!il.items.isEmpty()) {
            requireAssignable(target, typeOf(il.items.get(0)), il.items.get(0), where + " 的初始值类型不符");
        }
    }

    /** 复合赋值对应的二元运算符（{@code <<=} 要取两位，不能只取第一个字符）。 */
    public static String compoundBinary(String op) {
        return switch (op) {
            case "<<=" -> "<<";
            case ">>=" -> ">>";
            case "&=" -> "&";
            case "|=" -> "|";
            case "^=" -> "^";
            default -> op.substring(0, 1);
        };
    }

    private void checkMissingReturn(Ast.FuncDecl f) {
        if (f.ret == CType.VOID) {
            return;
        }
        if (!hasReturn(f.body)) {
            throw DsvizError.compile(f.line, f.col,
                    "函数 '" + f.name + "' 声明了返回类型 " + f.ret.display() + "，但函数体里没有任何 return",
                    "补一条 return 语句，或把返回类型改成 void。");
        }
    }

    private boolean hasReturn(Ast.Stmt s) {
        if (s == null) {
            return false;
        }
        if (s instanceof Ast.ReturnStmt) {
            return true;
        }
        if (s instanceof Ast.BlockStmt b) {
            for (Ast.Stmt x : b.stmts) {
                if (hasReturn(x)) {
                    return true;
                }
            }
            return false;
        }
        if (s instanceof Ast.IfStmt is) {
            return hasReturn(is.then) || hasReturn(is.otherwise);
        }
        if (s instanceof Ast.WhileStmt ws) {
            return hasReturn(ws.body);
        }
        if (s instanceof Ast.DoWhileStmt dw) {
            return hasReturn(dw.body);
        }
        if (s instanceof Ast.ForStmt fs) {
            return hasReturn(fs.body);
        }
        if (s instanceof Ast.SwitchStmt sw) {
            for (Ast.CaseLabel cl : sw.labels) {
                for (Ast.Stmt x : cl.stmts) {
                    if (hasReturn(x)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // ============================ 表达式 ============================

    public CType typeOf(Ast.Expr e) {
        if (e == null) {
            return CType.VOID;
        }
        if (e.type != null) {
            return e.type;
        }
        CType t = computeType(e);
        e.type = t;
        return t;
    }

    private CType computeType(Ast.Expr e) {
        if (e instanceof Ast.IntLit) {
            return CType.INT;
        }
        if (e instanceof Ast.DoubleLit) {
            return CType.DOUBLE;
        }
        if (e instanceof Ast.CharLit) {
            return CType.CHAR;
        }
        if (e instanceof Ast.StrLit) {
            return new CType.Ptr(CType.CHAR);
        }
        if (e instanceof Ast.Ident id) {
            Sym s = scope.find(id.name);
            if (s == null) {
                if (BUILTINS.contains(id.name)) {
                    return new CType.Func(CType.INT, List.of(), true);
                }
                throw DsvizError.compile(id.line, id.col,
                        "未声明的标识符 '" + id.name + "'",
                        suggest(id.name));
            }
            return s.type != null ? s.type : new CType.Func(((Ast.FuncDecl) s.fn).ret,
                    paramTypes(s.fn), s.fn.variadic);
        }
        if (e instanceof Ast.Binary b) {
            CType l = typeOf(b.left);
            CType r = typeOf(b.right);
            return switch (b.op) {
                case "+", "-", "*", "/", "%" -> {
                    if (b.op.equals("%") && (l == CType.DOUBLE || r == CType.DOUBLE)) {
                        throw DsvizError.compile(b.line, b.col,
                                "% 取模只能用于整数", "浮点取模请改用 fmod，本工具未提供。");
                    }
                    if (l.isNumeric() && r.isNumeric()) {
                        yield (l == CType.DOUBLE || r == CType.DOUBLE) ? CType.DOUBLE : CType.INT;
                    }
                    // 指针减法：两个指针相减得到元素个数（int），教材里 S.top - S.base 常用
                    if (b.op.equals("-") && l.isPointer() && r.isPointer()) {
                        yield CType.INT;
                    }
                    if (l instanceof CType.Ptr && r.isInteger()) {
                        yield l; // 指针 + 整数
                    }
                    if (r instanceof CType.Ptr && l.isInteger() && b.op.equals("+")) {
                        yield r;
                    }
                    throw DsvizError.compile(b.line, b.col,
                            "运算符 " + b.op + " 不能用于 " + l.display() + " 和 " + r.display(),
                            "指针相减才得到整数；指针不能与指针相乘。");
                }
                case "<", ">", "<=", ">=", "==", "!=", "&&", "||" -> CType.INT;
                case "&", "|", "^", "<<", ">>" -> {
                    if (!l.isInteger() || !r.isInteger()) {
                        throw DsvizError.compile(b.line, b.col,
                                "位运算符 " + b.op + " 只能用于整数", null);
                    }
                    yield CType.INT;
                }
                default -> CType.INT;
            };
        }
        if (e instanceof Ast.Unary u) {
            switch (u.op) {
                case "!" -> {
                    CType t = typeOf(u.operand);
                    requireScalar(t, u.operand, "! 的操作数");
                    return CType.INT;
                }
                case "&" -> {
                    CType t = typeOf(u.operand);
                    return new CType.Ptr(t);
                }
                case "*" -> {
                    CType t = typeOf(u.operand);
                    if (t instanceof CType.Ref r) {
                        return r.base;
                    }
                    CType p = t.pointee();
                    if (p == null) {
                        throw DsvizError.compile(u.line, u.col,
                                "对非指针类型 " + t.display() + " 使用了 *", "只有指针才能解引用。");
                    }
                    return p;
                }
                case "p++", "p--", "++", "--" -> {
                    CType t = typeOf(u.operand);
                    if (!(t instanceof CType.Ptr) && !t.isNumeric()) {
                        throw DsvizError.compile(u.line, u.col,
                                "自增/自减不能用于 " + t.display(), null);
                    }
                    return t;
                }
                default -> {
                    CType t = typeOf(u.operand);
                    if (!t.isNumeric()) {
                        throw DsvizError.compile(u.line, u.col,
                                "一元 " + u.op + " 不能用于 " + t.display(), null);
                    }
                    return t;
                }
            }
        }
        if (e instanceof Ast.Comma c) {
            typeOf(c.left);
            return typeOf(c.right);
        }
        if (e instanceof Ast.InitList il) {
            for (Ast.Expr it : il.items) {
                typeOf(it);
            }
            return CType.INT;      // 初始化列表的真正类型由目标决定，见 checkInitList
        }
        if (e instanceof Ast.Assign a) {
            CType target = typeOf(a.target);
            CType value = typeOf(a.value);
            if (!a.op.equals("=")) {
                String bin = compoundBinary(a.op);
                if (!target.isNumeric() && !(target instanceof CType.Ptr)) {
                    throw DsvizError.compile(a.line, a.col,
                            target.display() + " 不支持 " + a.op, null);
                }
                if (target instanceof CType.Ptr && !bin.equals("+") && !bin.equals("-")) {
                    throw DsvizError.compile(a.line, a.col,
                            "指针只支持 += / -= 的整数偏移", null);
                }
            }
            requireAssignable(target, value, a.value,
                    "赋值的类型不匹配（左边 " + target.display() + "，右边 " + value.display() + "）");
            return target;
        }
        if (e instanceof Ast.Call c) {
            // 先拦白名单（否则会先报“未声明”，看不出真正原因）
            if (c.callee instanceof Ast.Ident id) {
                if (BANNED.contains(id.name)) {
                    throw DsvizError.unsupported(id.line, id.col,
                            "调用 " + id.name + "()（本工具不做文件 IO / 系统调用）");
                }
                if (BUILTINS.contains(id.name) && scope.find(id.name) == null) {
                    for (Ast.Expr a : c.args) {
                        typeOf(a);
                    }
                    return CType.INT;
                }
            }
            CType ct = typeOf(c.callee);
            CType.Func fn = null;
            if (ct instanceof CType.Func f) {
                fn = f;
            } else if (ct instanceof CType.Ptr p && p.base instanceof CType.Func f) {
                fn = f;
            }
            if (fn == null) {
                throw DsvizError.compile(c.line, c.col,
                        "被调用的 " + ct.display() + " 不是函数",
                        "检查名字是否拼错，或该变量是否本应是函数。");
            }
            if (c.callee instanceof Ast.Ident id2 && BANNED.contains(id2.name)) {
                throw DsvizError.unsupported(c.line, c.col, "调用 " + id2.name + "()（不在白名单内）");
            }
            if (!fn.variadic && c.args.size() != fn.params.size()) {
                throw DsvizError.compile(c.line, c.col,
                        "实参个数不对：期望 " + fn.params.size() + " 个，实际 " + c.args.size() + " 个",
                        "对照函数定义数一数参数。");
            }
            for (int i = 0; i < c.args.size() && i < fn.params.size(); i++) {
                CType at = typeOf(c.args.get(i));
                CType pt = fn.params.get(i);
                if (!assignable(pt, at)) {
                    throw DsvizError.compile(c.args.get(i).line, c.args.get(i).col,
                            "第 " + (i + 1) + " 个实参类型不符：期望 " + pt.display()
                                    + "，实际 " + at.display(),
                            "检查这个参数的类型。");
                }
            }
            return fn.ret;
        }
        if (e instanceof Ast.Member m) {
            CType base = typeOf(m.target);
            CType.Struct st = structOf(base, m);
            FieldInfo fi = st.def.fields.get(m.name);
            if (fi == null) {
                throw DsvizError.compile(m.line, m.col,
                        st.display() + " 里没有字段 '" + m.name + "'",
                        "可用字段：" + st.def.fieldList() + "。检查是否把 -> 和 . 用错了"
                                + "（指针用 ->，结构体本身用 .）。");
            }
            return fi.type;
        }
        if (e instanceof Ast.Index ix) {
            CType at = typeOf(ix.array);
            CType elem = at instanceof CType.Arr arr ? arr.elem : at.pointee();
            if (elem == null) {
                throw DsvizError.compile(ix.line, ix.col,
                        "对 " + at.display() + " 使用了下标 []", "只有数组或指针才能下标访问。");
            }
            CType it = typeOf(ix.index);
            if (!it.isInteger()) {
                throw DsvizError.compile(ix.line, ix.col,
                        "下标必须是整数，实际是 " + it.display(), null);
            }
            if (at instanceof CType.Arr arr && ix.index instanceof Ast.IntLit lit) {
                if (lit.value < 0 || lit.value >= arr.len) {
                    throw DsvizError.compile(lit.line, lit.col,
                            "数组下标越界：这里是 " + lit.value + "，合法范围是 [0, " + (arr.len - 1) + "]",
                            "下标从 0 开始，长度为 " + arr.len + " 的数组最大下标是 " + (arr.len - 1) + "。");
                }
            }
            return elem;
        }
        if (e instanceof Ast.Cast c) {
            typeOf(c.value);
            return c.target;
        }
        if (e instanceof Ast.Sizeof sz) {
            if (sz.value != null) {
                typeOf(sz.value);
            }
            return CType.INT;
        }
        if (e instanceof Ast.Ternary t) {
            requireScalar(typeOf(t.cond), t.cond, "三目运算符的条件");
            CType a = typeOf(t.then);
            CType b = typeOf(t.otherwise);
            return a == CType.DOUBLE || b == CType.DOUBLE ? CType.DOUBLE : a;
        }
        throw DsvizError.compile(e.line, e.col, "不支持的表达式", null);
    }

    private CType.Struct structOf(CType base, Ast.Member m) {
        CType t = base;
        if (m.arrow) {
            CType p = t.pointee();
            if (p == null) {
                throw DsvizError.compile(m.line, m.col,
                        "对非指针类型 " + t.display() + " 使用了 ->",
                        "结构体变量用 .，结构体指针用 ->。");
            }
            t = p;
            // 允许 p->next->next 这类链式
            CType pp = t;
            if (pp instanceof CType.Ref r) {
                t = r.base;
            }
        }
        if (t instanceof CType.Ref r) {
            t = r.base;
        }
        if (t instanceof CType.Struct s) {
            return s;
        }
        throw DsvizError.compile(m.line, m.col,
                t.display() + " 不是结构体，不能用 " + (m.arrow ? "->" : ".") + " 取字段",
                null);
    }

    // ============================ 兼容性 ============================

    private void requireAssignable(CType target, CType actual, Ast.Expr at, String msg) {
        if (!assignable(target, actual)) {
            throw DsvizError.compile(at.line, at.col,
                    msg + "（左 " + target.display() + "，右 " + actual.display() + "）",
                    "整数/字符/浮点之间可以隐式转换；结构体之间必须是同一个类型。");
        }
    }

    /** 取出函数指针类型（{@code Func} 或 {@code Ptr(Func)}），不是则返回 null。 */
    private static CType.Func asFunc(CType t) {
        if (t instanceof CType.Func f) {
            return f;
        }
        if (t instanceof CType.Ptr p && p.base instanceof CType.Func f) {
            return f;
        }
        return null;
    }

    public static boolean assignable(CType target, CType actual) {
        if (target == actual) {
            return true;
        }
        if (target == CType.VOID || actual == CType.VOID) {
            return true;
        }
        if (target.isNumeric() && actual.isNumeric()) {
            return true;
        }
        if (target.isPointer() && actual.isPointer()) {
            return true;
        }
        if (target.isPointer() && actual.isInteger()) {
            return true; // NULL / 0
        }
        if (target instanceof CType.Arr ta && actual instanceof CType.Ptr ap) {
            return same(ta.elem, ap.base);
        }
        if (target instanceof CType.Ptr tp && actual instanceof CType.Arr aa) {
            return same(tp.base, aa.elem);
        }
        if (target instanceof CType.Ref tr) {
            return assignable(tr.base, actual);
        }
        if (actual instanceof CType.Ref ar) {
            return assignable(target, ar.base);
        }
        // 函数指针：CType.Func 本身就是「函数指针」类型，有时会被包一层 Ptr（声明符括号的残余），
        // 两者视为同一种，按签名比较
        CType.Func tf = asFunc(target);
        CType.Func af = asFunc(actual);
        if (tf != null && af != null) {
            return tf.display().equals(af.display());
        }
        return same(target, actual);
    }

    private static boolean same(CType a, CType b) {
        if (a == b) {
            return true;
        }
        if (a instanceof CType.Struct sa && b instanceof CType.Struct sb) {
            return sa.def == sb.def;
        }
        if (a instanceof CType.Ptr pa && b instanceof CType.Ptr pb) {
            return same(pa.base, pb.base);
        }
        if (a instanceof CType.Arr aa && b instanceof CType.Arr ab) {
            return aa.len == ab.len && same(aa.elem, ab.elem);
        }
        return false;
    }

    private void requireScalar(CType t, Ast.Expr at, String what) {
        if (!(t.isNumeric() || t.isPointer())) {
            throw DsvizError.compile(at.line, at.col,
                    what + "必须是标量（数字或指针），实际是 " + t.display(), null);
        }
    }

    private String suggest(String name) {
        String best = null;
        int bestDist = 3;
        for (String cand : scope.visibleNames()) {
            int d = distance(name, cand);
            if (d < bestDist) {
                bestDist = d;
                best = cand;
            }
        }
        if (best == null) {
            for (String cand : BUILTINS) {
                int d = distance(name, cand);
                if (d < bestDist) {
                    bestDist = d;
                    best = cand;
                }
            }
        }
        return best == null ? "检查拼写；本工具已自动注入 Status/ElemType/MAXSIZE/OK/ERROR 等教材预置定义。"
                : "你是不是想写 '" + best + "'？";
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}

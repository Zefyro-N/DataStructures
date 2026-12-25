/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.parser.ast;

import com.dsviz.core.type.CType;

import java.util.ArrayList;
import java.util.List;

/**
 * 抽象语法树（全部节点集中在本文件，便于查阅）。
 *
 * <p>约定：
 * <ul>
 *   <li>每个节点带 {@code line/col}（<b>用户视角</b>：用户代码第 1 行 = 1）</li>
 *   <li>{@link Decl} 与 {@link Expr} 由 {@code Parser} 完成类型解析；
 *       {@link Expr} 的 {@code type} 字段由 {@code TypeChecker} 填充，解释器直接读它</li>
 * </ul>
 */
public final class Ast {

    private Ast() {
    }

    /** 所有节点的公共基类。 */
    public abstract static class Node {
        public final int line;
        public final int col;

        protected Node(int line, int col) {
            this.line = line;
            this.col = col;
        }
    }

    // ============================ 编译单元 ============================

    public static final class Unit extends Node {
        public final List<Decl> decls = new ArrayList<>();

        public Unit(int line, int col) {
            super(line, col);
        }
    }

    // ============================ 声明 ============================

    public abstract static class Decl extends Node {
        protected Decl(int line, int col) {
            super(line, col);
        }
    }

    /** 变量声明（全局或局部）。 */
    public static final class VarDecl extends Decl {
        public final String name;
        public final CType type;
        public final Expr init;

        public VarDecl(int line, int col, String name, CType type, Expr init) {
            super(line, col);
            this.name = name;
            this.type = type;
            this.init = init;
        }
    }

    /** 函数声明 / 定义。{@code body == null} 表示仅前置声明。 */
    public static final class FuncDecl extends Decl {
        public final String name;
        public final CType ret;
        public final List<Param> params;
        public final boolean variadic;
        public final BlockStmt body;

        public FuncDecl(int line, int col, String name, CType ret, List<Param> params,
                        boolean variadic, BlockStmt body) {
            super(line, col);
            this.name = name;
            this.ret = ret;
            this.params = params;
            this.variadic = variadic;
            this.body = body;
        }

        public boolean isDefinition() {
            return body != null;
        }
    }

    /** 形参。{@code isRef} 表示教材方言里的 {@code &L}。 */
    public static final class Param extends Node {
        public final String name;
        public final CType type;
        public final boolean isRef;

        public Param(int line, int col, String name, CType type, boolean isRef) {
            super(line, col);
            this.name = name;
            this.type = type;
            this.isRef = isRef;
        }
    }

    // ============================ 语句 ============================

    public abstract static class Stmt extends Node {
        protected Stmt(int line, int col) {
            super(line, col);
        }
    }

    public static final class BlockStmt extends Stmt {
        public final List<Stmt> stmts = new ArrayList<>();

        public BlockStmt(int line, int col) {
            super(line, col);
        }
    }

    public static final class ExprStmt extends Stmt {
        public final Expr expr; // 可为 null（空语句 ;）

        public ExprStmt(int line, int col, Expr expr) {
            super(line, col);
            this.expr = expr;
        }
    }

    /** 局部声明作为语句出现（C 里声明本来就是语句）。一条语句可含多个声明符，且**不能引入新作用域**。 */
    public static final class DeclStmt extends Stmt {
        public final List<Decl> decls;

        public DeclStmt(int line, int col, List<Decl> decls) {
            super(line, col);
            this.decls = List.copyOf(decls);
        }

        public DeclStmt(int line, int col, Decl decl) {
            this(line, col, List.of(decl));
        }
    }

    public static final class IfStmt extends Stmt {
        public final Expr cond;
        public final Stmt then;
        public final Stmt otherwise; // 可为 null

        public IfStmt(int line, int col, Expr cond, Stmt then, Stmt otherwise) {
            super(line, col);
            this.cond = cond;
            this.then = then;
            this.otherwise = otherwise;
        }
    }

    public static final class WhileStmt extends Stmt {
        public final Expr cond;
        public final Stmt body;

        public WhileStmt(int line, int col, Expr cond, Stmt body) {
            super(line, col);
            this.cond = cond;
            this.body = body;
        }
    }

    public static final class DoWhileStmt extends Stmt {
        public final Stmt body;
        public final Expr cond;

        public DoWhileStmt(int line, int col, Stmt body, Expr cond) {
            super(line, col);
            this.body = body;
            this.cond = cond;
        }
    }

    /** {@code for} 的三段都可为空；{@code init} 可能是声明（{@code for (int j = ...)}）。 */
    public static final class ForStmt extends Stmt {
        public final Stmt init;      // VarDecl 或 ExprStmt，可为 null
        public final Expr cond;      // 可为 null（视为恒真）
        public final Expr step;      // 可为 null
        public final Stmt body;

        public ForStmt(int line, int col, Stmt init, Expr cond, Expr step, Stmt body) {
            super(line, col);
            this.init = init;
            this.cond = cond;
            this.step = step;
            this.body = body;
        }
    }

    public static final class SwitchStmt extends Stmt {
        public final Expr subject;
        public final List<CaseLabel> labels = new ArrayList<>();

        public SwitchStmt(int line, int col, Expr subject) {
            super(line, col);
            this.subject = subject;
        }
    }

    /** switch 的 case/default 标签；{@code value == null} 表示 default。 */
    public static final class CaseLabel extends Node {
        public final Expr value;
        public final List<Stmt> stmts = new ArrayList<>();

        public CaseLabel(int line, int col, Expr value) {
            super(line, col);
            this.value = value;
        }
    }

    public static final class BreakStmt extends Stmt {
        public BreakStmt(int line, int col) {
            super(line, col);
        }
    }

    public static final class ContinueStmt extends Stmt {
        public ContinueStmt(int line, int col) {
            super(line, col);
        }
    }

    public static final class ReturnStmt extends Stmt {
        public final Expr value; // 可为 null

        public ReturnStmt(int line, int col, Expr value) {
            super(line, col);
            this.value = value;
        }
    }

    // ============================ 表达式 ============================

    public abstract static class Expr extends Node {
        /** 由 {@code TypeChecker} 填充。 */
        public CType type;

        protected Expr(int line, int col) {
            super(line, col);
        }
    }

    public static final class IntLit extends Expr {
        public final int value;

        public IntLit(int line, int col, int value) {
            super(line, col);
            this.value = value;
        }
    }

    public static final class CharLit extends Expr {
        public final int value;

        public CharLit(int line, int col, int value) {
            super(line, col);
            this.value = value;
        }
    }

    public static final class DoubleLit extends Expr {
        public final double value;

        public DoubleLit(int line, int col, double value) {
            super(line, col);
            this.value = value;
        }
    }

    public static final class StrLit extends Expr {
        public final String value;

        public StrLit(int line, int col, String value) {
            super(line, col);
            this.value = value;
        }
    }

    public static final class Ident extends Expr {
        public final String name;

        public Ident(int line, int col, String name) {
            super(line, col);
            this.name = name;
        }
    }

    public static final class Binary extends Expr {
        public final String op;
        public final Expr left;
        public final Expr right;

        public Binary(int line, int col, String op, Expr left, Expr right) {
            super(line, col);
            this.op = op;
            this.left = left;
            this.right = right;
        }
    }

    public static final class Unary extends Expr {
        public final String op; // ! ~ - + * & ++ -- (前缀)
        public final Expr operand;

        public Unary(int line, int col, String op, Expr operand) {
            super(line, col);
            this.op = op;
            this.operand = operand;
        }
    }

    /**
     * 初始化列表 {@code {a, b, c}}（数组 / 结构体的花括号初值）。
     *
     * <p>不做“表达式求值”意义上的值：它只出现在声明里，由声明处按目标类型逐元素写入内存。
     * 支持嵌套（{@code {{1,2},{3,4}}}）、支持短于长度（其余补 0）。
     */
    public static final class InitList extends Expr {
        public final List<Expr> items;

        public InitList(int line, int col, List<Expr> items) {
            super(line, col);
            this.items = items;
        }
    }

    /**
     * 逗号表达式 {@code a, b}（教材的 for 头常用，例如
     * {@code for (p = HT + 1, i = 1; i <= n; ++i, ++p)}）。
     *
     * <p>求值顺序从左到右，结果取右边的值。
     */
    public static final class Comma extends Expr {
        public final Expr left;
        public final Expr right;

        public Comma(int line, int col, Expr left, Expr right) {
            super(line, col);
            this.left = left;
            this.right = right;
        }
    }

    public static final class Assign extends Expr {
        public final String op; // = += -= *= /= %=
        public final Expr target;
        public final Expr value;

        public Assign(int line, int col, String op, Expr target, Expr value) {
            super(line, col);
            this.op = op;
            this.target = target;
            this.value = value;
        }
    }

    public static final class Call extends Expr {
        public final Expr callee;
        public final List<Expr> args;

        public Call(int line, int col, Expr callee, List<Expr> args) {
            super(line, col);
            this.callee = callee;
            this.args = args;
        }
    }

    /** {@code p->next} / {@code L.length} / {@code p->next->next} */
    public static final class Member extends Expr {
        public final Expr target;
        public final String name;
        public final boolean arrow;

        public Member(int line, int col, Expr target, String name, boolean arrow) {
            super(line, col);
            this.target = target;
            this.name = name;
            this.arrow = arrow;
        }
    }

    public static final class Index extends Expr {
        public final Expr array;
        public final Expr index;

        public Index(int line, int col, Expr array, Expr index) {
            super(line, col);
            this.array = array;
            this.index = index;
        }
    }

    public static final class Cast extends Expr {
        public final CType target;
        public final Expr value;

        public Cast(int line, int col, CType target, Expr value) {
            super(line, col);
            this.target = target;
            this.value = value;
        }
    }

    public static final class Sizeof extends Expr {
        public final CType target;   // sizeof(类型)
        public final Expr value;     // sizeof(表达式)；target 非空时忽略

        public Sizeof(int line, int col, CType target, Expr value) {
            super(line, col);
            this.target = target;
            this.value = value;
        }
    }

    public static final class Ternary extends Expr {
        public final Expr cond;
        public final Expr then;
        public final Expr otherwise;

        public Ternary(int line, int col, Expr cond, Expr then, Expr otherwise) {
            super(line, col);
            this.cond = cond;
            this.then = then;
            this.otherwise = otherwise;
        }
    }
}

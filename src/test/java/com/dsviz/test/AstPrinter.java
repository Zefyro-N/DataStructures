/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.test;

import com.dsviz.core.parser.ast.Ast;

/** 把 AST 打印成稳定的规范化文本（golden AST 测试用）。 */
public final class AstPrinter {

    private AstPrinter() {
    }

    public static String dump(Ast.Unit unit) {
        StringBuilder sb = new StringBuilder();
        for (Ast.Decl d : unit.decls) {
            sb.append(decl(d, 0));
        }
        return sb.toString();
    }

    private static String pad(int n) {
        return "  ".repeat(n);
    }

    private static String decl(Ast.Decl d, int depth) {
        String p = pad(depth);
        if (d instanceof Ast.VarDecl v) {
            return p + "VarDecl " + v.name + " : " + v.type.display()
                    + (v.init == null ? "" : " = " + expr(v.init)) + "\n";
        }
        if (d instanceof Ast.FuncDecl f) {
            StringBuilder sb = new StringBuilder();
            sb.append(p).append("FuncDecl ").append(f.name).append(" : ").append(f.ret.display());
            if (f.variadic) {
                sb.append(" ...");
            }
            sb.append('\n');
            for (Ast.Param pa : f.params) {
                sb.append(pad(depth + 1)).append("Param ").append(pa.name).append(" : ")
                        .append(pa.isRef ? "&" : "").append(pa.type.display()).append('\n');
            }
            if (f.body != null) {
                sb.append(stmt(f.body, depth + 1));
            } else {
                sb.append(pad(depth + 1)).append("(declaration only)\n");
            }
            return sb.toString();
        }
        return p + "Decl?\n";
    }

    private static String stmt(Ast.Stmt s, int depth) {
        String p = pad(depth);
        if (s instanceof Ast.BlockStmt b) {
            StringBuilder sb = new StringBuilder(p).append("Block\n");
            for (Ast.Stmt x : b.stmts) {
                sb.append(stmt(x, depth + 1));
            }
            return sb.toString();
        }
        if (s instanceof Ast.DeclStmt ds) {
            StringBuilder sb = new StringBuilder();
            for (Ast.Decl d : ds.decls) {
                sb.append(pad(depth)).append(decl(d, 0).stripLeading());
            }
            return sb.toString();
        }
        if (s instanceof Ast.ExprStmt es) {
            return p + "ExprStmt " + (es.expr == null ? "(empty)" : expr(es.expr)) + "\n";
        }
        if (s instanceof Ast.IfStmt is) {
            StringBuilder sb = new StringBuilder(p).append("If ").append(expr(is.cond)).append('\n');
            sb.append(stmt(is.then, depth + 1));
            if (is.otherwise != null) {
                sb.append(p).append("Else\n");
                sb.append(stmt(is.otherwise, depth + 1));
            }
            return sb.toString();
        }
        if (s instanceof Ast.WhileStmt ws) {
            return p + "While " + expr(ws.cond) + "\n" + stmt(ws.body, depth + 1);
        }
        if (s instanceof Ast.DoWhileStmt dw) {
            return p + "DoWhile " + expr(dw.cond) + "\n" + stmt(dw.body, depth + 1);
        }
        if (s instanceof Ast.ForStmt fs) {
            StringBuilder sb = new StringBuilder(p).append("For\n");
            sb.append(pad(depth + 1)).append("init: ")
                    .append(fs.init == null ? "(none)" : stmt(fs.init, depth + 2).strip())
                    .append('\n');
            sb.append(pad(depth + 1)).append("cond: ")
                    .append(fs.cond == null ? "(none)" : expr(fs.cond)).append('\n');
            sb.append(pad(depth + 1)).append("step: ")
                    .append(fs.step == null ? "(none)" : expr(fs.step)).append('\n');
            sb.append(stmt(fs.body, depth + 1));
            return sb.toString();
        }
        if (s instanceof Ast.SwitchStmt sw) {
            StringBuilder sb = new StringBuilder(p).append("Switch ").append(expr(sw.subject)).append('\n');
            for (Ast.CaseLabel cl : sw.labels) {
                sb.append(pad(depth + 1)).append("Case ")
                        .append(cl.value == null ? "default" : expr(cl.value)).append('\n');
                for (Ast.Stmt x : cl.stmts) {
                    sb.append(stmt(x, depth + 2));
                }
            }
            return sb.toString();
        }
        if (s instanceof Ast.BreakStmt) {
            return p + "Break\n";
        }
        if (s instanceof Ast.ContinueStmt) {
            return p + "Continue\n";
        }
        if (s instanceof Ast.ReturnStmt rs) {
            return p + "Return " + (rs.value == null ? "(void)" : expr(rs.value)) + "\n";
        }
        return p + "Stmt?\n";
    }

    public static String expr(Ast.Expr e) {
        if (e instanceof Ast.IntLit l) {
            return "Int(" + l.value + ")";
        }
        if (e instanceof Ast.CharLit l) {
            return "Char(" + l.value + ")";
        }
        if (e instanceof Ast.DoubleLit l) {
            return "Double(" + l.value + ")";
        }
        if (e instanceof Ast.StrLit l) {
            return "Str(\"" + l.value + "\")";
        }
        if (e instanceof Ast.Ident id) {
            return "Ident(" + id.name + ")";
        }
        if (e instanceof Ast.Binary b) {
            return "Binary(" + b.op + " " + expr(b.left) + " " + expr(b.right) + ")";
        }
        if (e instanceof Ast.Unary u) {
            return "Unary(" + u.op + " " + expr(u.operand) + ")";
        }
        if (e instanceof Ast.Assign a) {
            return "Assign(" + a.op + " " + expr(a.target) + " " + expr(a.value) + ")";
        }
        if (e instanceof Ast.Call c) {
            StringBuilder sb = new StringBuilder("Call(").append(expr(c.callee));
            for (Ast.Expr a : c.args) {
                sb.append(' ').append(expr(a));
            }
            return sb.append(')').toString();
        }
        if (e instanceof Ast.Member m) {
            return "Member(" + (m.arrow ? "->" : ".") + m.name + " " + expr(m.target) + ")";
        }
        if (e instanceof Ast.Index ix) {
            return "Index(" + expr(ix.array) + " " + expr(ix.index) + ")";
        }
        if (e instanceof Ast.Cast c) {
            return "Cast(" + c.target.display() + " " + expr(c.value) + ")";
        }
        if (e instanceof Ast.Sizeof sz) {
            return "Sizeof(" + (sz.target != null ? sz.target.display() : expr(sz.value)) + ")";
        }
        if (e instanceof Ast.Ternary t) {
            return "Ternary(" + expr(t.cond) + " " + expr(t.then) + " " + expr(t.otherwise) + ")";
        }
        return "Expr?";
    }
}

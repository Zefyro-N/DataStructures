/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.parser;

import com.dsviz.core.check.DsvizError;
import com.dsviz.core.lexer.Token;
import com.dsviz.core.lexer.TokenKind;
import com.dsviz.core.parser.ast.Ast;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.StructDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 递归下降 + 优先级爬升的 C 子集语法分析器。
 *
 * <p>两个关键点（DESIGN §17 列为高风险）：
 * <ol>
 *   <li><b>声明符按「函数」的方式解析</b>：{@code declarator(base)} 返回 {@code (name, type)}，
 *       这样 {@code int *a[3]}（数组 of 指针）与 {@code int (*a)[3]}（指针 to 数组）自动区分，
 *       函数指针形参 {@code Status (*Visit)(TElemType)} 也一样能落在 {@code Ptr(Func)}。</li>
 *   <li><b>类型名靠符号表判定</b>：{@code X *y;} 究竟是声明还是乘法，取决于 {@code X}
 *       是否在 typedef 表里。因此解析器与类型表是耦合的（C 语言固有的 "lexer hack"）。</li>
 * </ol>
 */
public final class Parser {

    /** 解析结果：除 AST 外，还带出符号表，供 TypeChecker 与 Driver 使用。 */
    public record Result(Ast.Unit unit, Map<String, CType> typedefs, Map<String, StructDef> structs) {
    }

    /** 声明符解析结果。{@code params} 非空表示解析过参数表（函数或函数指针）。 */
    private static final class Declarator {
        String name;
        CType type;
        int ptrDepth;
        boolean isRef;
        List<Ast.Param> params;
        boolean variadic;
        int line;
        int col;
    }

    private final List<Token> tokens;
    private int pos;
    private final Map<String, CType> typedefs = new LinkedHashMap<>();
    /** enum 常量：解析完以全局 const 变量注入编译单元。 */
    private final List<Ast.VarDecl> enumConsts = new ArrayList<>();
    private final Map<String, StructDef> structs = new LinkedHashMap<>();

    private Parser(List<Token> tokens) {
        this.tokens = tokens;
    }

    public static Result parse(List<Token> tokens) {
        Parser p = new Parser(tokens);
        return p.parseUnit();
    }

    // ============================ 顶层 ============================

    private Result parseUnit() {
        Token first = peek();
        Ast.Unit unit = new Ast.Unit(first.line(), first.col());
        while (!check(TokenKind.EOF)) {
            parseExternalDecl(unit);
        }
        // enum 常量放在最前面：它们可能被任何函数用到
        if (!enumConsts.isEmpty()) {
            List<Ast.Decl> merged = new ArrayList<>(enumConsts);
            merged.addAll(unit.decls);
            Ast.Unit withEnums = new Ast.Unit(unit.line, unit.col);
            withEnums.decls.addAll(merged);
            return new Result(withEnums, typedefs, structs);
        }
        return new Result(unit, typedefs, structs);
    }

    private void parseExternalDecl(Ast.Unit unit) {
        if (match(TokenKind.KW_TYPEDEF)) {
            CType base = parseTypeSpec();
            do {
                Declarator d = parseDeclarator(base);
                typedefs.put(d.name, d.type);
                if (d.type instanceof CType.Struct s) {
                    s.def.alias = d.name;
                }
                // typedef 只进类型表，不进运行时声明的列表
            } while (match(TokenKind.COMMA));
            expect(TokenKind.SEMI, "typedef 声明末尾缺少分号 ;");
            return;
        }

        // 纯结构体定义：struct X { ... };
        if (check(TokenKind.KW_STRUCT)) {
            int save = pos;
            CType t = parseTypeSpec();
            if (check(TokenKind.SEMI)) {
                advance();
                if (t instanceof CType.Struct s) {
                    s.def.complete();
                }
                return;
            }
            pos = save;
        }

        CType base = parseTypeSpec();
        Declarator d = parseDeclarator(base);

        if (d.type instanceof CType.Func fn) {
            boolean definition = check(TokenKind.LBRACE);
            if (definition) {
                for (Ast.Param p : d.params == null ? List.<Ast.Param>of() : d.params) {
                    if (p.name == null || p.name.isEmpty()) {
                        throw DsvizError.compile(p.line, p.col,
                                "函数定义里的形参缺少名字",
                                "定义体里要用到形参，所以必须起名（如 int i）；前置声明里可以无名。");
                    }
                }
            }
            Ast.BlockStmt body = definition ? parseBlock() : null;
            unit.decls.add(new Ast.FuncDecl(d.line, d.col, d.name,
                    fn.ret, d.params == null ? List.of() : d.params, d.variadic, body));
            if (!definition) {
                expect(TokenKind.SEMI, "函数声明末尾缺少分号 ;");
            }
            return;
        }

        // 全局变量（可多个，逗号分隔）
        Ast.Expr init = null;
        if (match(TokenKind.ASSIGN)) {
            init = parseInitializer();
        }
        unit.decls.add(new Ast.VarDecl(d.line, d.col, d.name,
                inferUnsizedLength(d.type, init, Token.of(TokenKind.IDENT, d.name, d.line, d.col), d.name),
                init));
        while (match(TokenKind.COMMA)) {
            Declarator d2 = parseDeclarator(base);
            Ast.Expr init2 = null;
            if (match(TokenKind.ASSIGN)) {
                init2 = parseInitializer();
            }
            unit.decls.add(new Ast.VarDecl(d2.line, d2.col, d2.name,
                    inferUnsizedLength(d2.type, init2,
                            Token.of(TokenKind.IDENT, d2.name, d2.line, d2.col), d2.name),
                    init2));
        }
        expect(TokenKind.SEMI, "变量声明末尾缺少分号 ;");
    }

    // ============================ 类型 ============================

    private CType parseTypeSpec() {
        boolean sawUnsigned = false;
        while (check(TokenKind.KW_CONST) || check(TokenKind.KW_STATIC) || check(TokenKind.KW_EXTERN)
                || check(TokenKind.KW_VOLATILE) || check(TokenKind.KW_REGISTER)
                || check(TokenKind.KW_UNSIGNED) || check(TokenKind.KW_SIGNED)
                || check(TokenKind.KW_LONG) || check(TokenKind.KW_SHORT)) {
            if (check(TokenKind.KW_UNSIGNED)) {
                sawUnsigned = true;      // (unsigned) 这种单独出现的强转等价于 unsigned int
            }
            advance();
        }
        Token t = peek();
        if (sawUnsigned && !(check(TokenKind.KW_INT) || check(TokenKind.KW_CHAR)
                || check(TokenKind.KW_DOUBLE) || check(TokenKind.KW_FLOAT) || check(TokenKind.KW_VOID))) {
            return CType.INT;
        }
        if (match(TokenKind.KW_INT)) {
            return CType.INT;
        }
        if (match(TokenKind.KW_CHAR)) {
            return CType.CHAR;
        }
        if (match(TokenKind.KW_DOUBLE)) {
            return CType.DOUBLE;
        }
        if (match(TokenKind.KW_FLOAT)) {
            return CType.FLOAT;
        }
        if (match(TokenKind.KW_VOID)) {
            return CType.VOID;
        }
        if (check(TokenKind.KW_STRUCT)) {
            return parseStructSpec();
        }
        if (check(TokenKind.KW_UNION)) {
            throw DsvizError.unsupported(t.line(), t.col(), "union（共用体）");
        }
        if (check(TokenKind.KW_ENUM)) {
            return parseEnumSpec();
        }
        if (check(TokenKind.IDENT)) {
            CType td = typedefs.get(t.text());
            if (td != null) {
                advance();
                return td;
            }
            throw DsvizError.compile(t.line(), t.col(),
                    "未知的类型名 '" + t.text() + "'",
                    "若是自定义类型，请先 typedef；本工具会自动注入教材预置头"
                            + "（Status / ElemType / MAXSIZE / OK / ERROR）。");
        }
        throw DsvizError.compile(t.line(), t.col(), "这里应该是类型名，读到的是 '" + t.text() + "'",
                "常见原因：上一条语句缺少分号，导致声明与下一条粘在一起。");
    }

    /**
     * {@code enum [Tag] { A, B = 5, C }}：本质就是 int 常量。
     *
     * <p>常量以「全局 const 变量」的形式注入到编译单元（{@code enumConsts}），
     * 后面按普通标识符使用，不需要在解释器里新增一套符号表。
     */
    private CType parseEnumSpec() {
        Token kw = advance();                       // enum
        if (check(TokenKind.IDENT)) {
            advance();                              // 可选的 tag
        }
        if (!match(TokenKind.LBRACE)) {
            return CType.INT;                       // enum Color x; —— 只用类型，常量别处定义过
        }
        int next = 0;
        while (!check(TokenKind.RBRACE) && !check(TokenKind.EOF)) {
            Token nameTok = expect(TokenKind.IDENT, "enum 里应该是常量名");
            int value = next;
            if (match(TokenKind.ASSIGN)) {
                Ast.Expr e = parseExpr();
                Integer cv = constEval(e);
                if (cv == null) {
                    throw DsvizError.compile(nameTok.line(), nameTok.col(),
                            "enum 常量的初值必须是整型常量表达式", null);
                }
                value = cv;
            }
            enumConsts.add(new Ast.VarDecl(nameTok.line(), nameTok.col(), nameTok.text(),
                    CType.INT, new Ast.IntLit(nameTok.line(), nameTok.col(), value)));
            next = value + 1;
            if (!match(TokenKind.COMMA)) {
                break;
            }
        }
        expect(TokenKind.RBRACE, "enum 缺少 }");
        return CType.INT;
    }

    private CType parseStructSpec() {
        Token st = advance(); // struct
        String tag = null;
        if (check(TokenKind.IDENT)) {
            tag = advance().text();
        }
        if (match(TokenKind.LBRACE)) {
            StructDef def;
            if (tag != null && structs.containsKey(tag)) {
                def = structs.get(tag);
            } else {
                def = new StructDef(tag == null ? "<anon>" : tag);
                if (tag != null) {
                    structs.put(tag, def);
                }
            }
            while (!check(TokenKind.RBRACE) && !check(TokenKind.EOF)) {
                CType ft = parseTypeSpec();
                do {
                    Declarator fd = parseDeclarator(ft);
                    if (check(TokenKind.COLON)) {
                        Token colon = advance();
                        throw DsvizError.unsupported(fd.line, colon.col(),
                                "位域（" + fd.name + " : n）")
                                .withHint("位域在本工具里没有意义（教学关注的是结点与指针）；"
                                        + "改成一个普通的 int 字段即可。");
                    }
                    if (fd.type instanceof CType.Func) {
                        throw DsvizError.compile(fd.line, fd.col,
                                "结构体字段不能是函数（'" + fd.name + "'）",
                                "教材里的结构体只放数据域和指针域；函数请定义在结构体外。");
                    }
                    def.addField(fd.name, fd.type);
                } while (match(TokenKind.COMMA));
                expect(TokenKind.SEMI, "结构体字段声明末尾缺少分号 ;");
            }
            expect(TokenKind.RBRACE, "结构体定义缺少 }");
            def.complete();
            return new CType.Struct(def);
        }
        if (tag == null) {
            throw DsvizError.compile(st.line(), st.col(), "struct 后面既没有名字也没有定义体",
                    "写法：struct LNode { ... }; 或 struct LNode;");
        }
        StructDef def = structs.get(tag);
        if (def == null) {
            def = new StructDef(tag);
            structs.put(tag, def);
        }
        return new CType.Struct(def);
    }

    /** 解析中使用的占位基类型（只在嵌套声明符的内部使用） */
    private static final CType PLACEHOLDER = new CType.Prim("?", 1, 1);

    /**
     * 声明符：{@code declarator(base)}。返回名字与解析后的完整类型。
     *
     * <p>两种子情形（C 声明符的优先级）：
     * <ul>
     *   <li>{@code int *a[3]}：先加 {@code *} 再吃到后缀 → {@code Arr(Ptr(int),3)}（数组 of 指针）</li>
     *   <li>{@code int (*a)[3]}：括号嵌套 → 先算后缀再套内层 {@code *} → {@code Ptr(Arr(int,3))}（指针 to 数组）</li>
     * </ul>
     */
    private Declarator parseDeclarator(CType base) {
        Token start = peek();
        CType ty = base;
        boolean isRef = false;
        int ptrDepth = 0;
        while (true) {
            if (match(TokenKind.STAR)) {
                ty = new CType.Ptr(ty);
                ptrDepth++;
                continue;
            }
            if (match(TokenKind.AMP)) {
                // 只允许出现在形参上（C++ 教材方言）
                isRef = true;
                continue;
            }
            break;
        }

        if (check(TokenKind.LPAREN) && isNestedDeclaratorAt(pos)) {
            advance();                                   // 吞掉 '('
            Declarator inner = parseDeclarator(PLACEHOLDER);
            expect(TokenKind.RPAREN, "声明符的括号不配对，缺少 )");
            Declarator result = new Declarator();
            result.name = inner.name;
            result.ptrDepth = inner.ptrDepth;
            result.line = inner.line;
            result.col = inner.col;
            // 先对旧 ty 应用外层后缀，再重新套上内层的前缀
            CType suffixed = typeSuffix(ty, result);
            result.type = rebase(inner, suffixed);
            if (isRef || inner.isRef) {
                result.type = new CType.Ref(result.type);
            }
            return result;
        }

        Declarator d = new Declarator();
        d.ptrDepth = ptrDepth;
        d.isRef = isRef;
        d.line = start.line();
        d.col = start.col();
        if (check(TokenKind.IDENT)) {
            Token nameTok = advance();
            d.name = nameTok.text();
            d.line = nameTok.line();
            d.col = nameTok.col();
        } else {
            d.name = "";
        }

        CType withSuffix = typeSuffix(ty, d);
        d.type = isRef ? new CType.Ref(withSuffix) : withSuffix;
        return d;
    }

    /** 前缀是否以声明符开头：{@code ( * ...)} / {@code ( ( ...)} / {@code ( & ...)} */
    private boolean isNestedDeclaratorAt(int index) {
        if (index + 1 >= tokens.size()) {
            return false;
        }
        TokenKind k = tokens.get(index + 1).kind();
        return k == TokenKind.STAR || k == TokenKind.LPAREN || k == TokenKind.AMP;
    }

    /** 把内层声明符自己的前缀（{@code *}）重新套到后缀类型上。 */
    private static CType rebase(Declarator inner, CType suffixed) {
        CType t = suffixed;
        for (int i = 0; i < inner.ptrDepth; i++) {
            t = new CType.Ptr(t);
        }
        return t;
    }

    /** 后缀：{@code [n]} 与 {@code (params)}；可连续。 */
    private CType typeSuffix(CType ty, Declarator cx) {
        if (check(TokenKind.LBRACKET)) {
            Token lbr = advance();
            int len = -1;
            if (!check(TokenKind.RBRACKET)) {
                Ast.Expr lenExpr = parseExpr();
                Integer cval = constEval(lenExpr);
                if (cval != null) {
                    len = cval;
                } else {
                    throw DsvizError.compile(lbr.line(), lbr.col(),
                            "数组长度必须是整型常量表达式",
                            "本工具不支持变长数组（VLA）；教材里的数组长度都是常量。");
                }
            }
            expect(TokenKind.RBRACKET, "数组下标缺少 ]");
            if (len < 0) {
                // int a[]：长度待定。形参在 parseParam 里退化成指针；
                // 变量声明则由初始化列表推断长度（见 inferUnsizedLength）。
                CType inner = typeSuffix(ty, cx);
                return new CType.Arr(inner, -1);
            }
            CType inner = typeSuffix(ty, cx);
            return new CType.Arr(inner, len);
        }
        if (check(TokenKind.LPAREN)) {
            advance();
            List<Ast.Param> params = new ArrayList<>();
            boolean variadic = false;
            if (!check(TokenKind.RPAREN)) {
                // 特殊：f(void)
                if (check(TokenKind.KW_VOID) && peekAt(1).kind() == TokenKind.RPAREN) {
                    advance();
                } else {
                    while (true) {
                        if (match(TokenKind.ELLIPSIS)) {
                            variadic = true;
                            break;
                        }
                        params.add(parseParam());
                        if (!match(TokenKind.COMMA)) {
                            break;
                        }
                    }
                }
            }
            expect(TokenKind.RPAREN, "参数表缺少 )");
            cx.params = params;
            cx.variadic = variadic;
            List<CType> ptypes = new ArrayList<>();
            for (Ast.Param p : params) {
                ptypes.add(p.type);
            }
            return new CType.Func(ty, ptypes, variadic);
        }
        return ty;
    }

    /** 常量表达式求值（数组长度等）：字面量与四则运算；求不出返回 null。 */
    private static Integer constEval(Ast.Expr e) {
        if (e instanceof Ast.IntLit l) {
            return l.value;
        }
        if (e instanceof Ast.CharLit l) {
            return l.value;
        }
        if (e instanceof Ast.Unary u && u.op.equals("-")) {
            Integer v = constEval(u.operand);
            return v == null ? null : -v;
        }
        if (e instanceof Ast.Binary b) {
            Integer a = constEval(b.left);
            Integer c = constEval(b.right);
            if (a == null || c == null) {
                return null;
            }
            return switch (b.op) {
                case "+" -> a + c;
                case "-" -> a - c;
                case "*" -> a * c;
                case "/" -> c == 0 ? null : a / c;
                case "%" -> c == 0 ? null : a % c;
                case "<<" -> a << c;
                case ">>" -> a >> c;
                default -> null;
            };
        }
        return null;
    }

    private Ast.Param parseParam() {
        Token start = peek();
        CType base = parseTypeSpec();
        Declarator d = parseDeclarator(base);
        boolean isRef = d.type instanceof CType.Ref;
        CType ty = isRef ? ((CType.Ref) d.type).base : d.type;
        ty = decayUnsizedParam(ty);
        // 函数指针类型里的形参可以无名（如 int (*visit)(int)），
        // 但函数定义必须给形参起名 —— 在 parseExternalDecl 里检查。
        return new Ast.Param(d.line, d.col, d.name, ty, isRef);
    }

    // ============================ 语句 ============================

    private Ast.BlockStmt parseBlock() {
        Token lbr = expect(TokenKind.LBRACE, "这里应该是 {");
        Ast.BlockStmt block = new Ast.BlockStmt(lbr.line(), lbr.col());
        while (!check(TokenKind.RBRACE) && !check(TokenKind.EOF)) {
            Ast.Stmt s = parseBlockItem();
            if (s != null) {
                block.stmts.add(s);
            }
        }
        expect(TokenKind.RBRACE, "语句块缺少 }");
        return block;
    }

    /** 块内元素：声明或语句。 */
    private Ast.Stmt parseBlockItem() {
        if (isTypeStart()) {
            return parseLocalDecl();
        }
        return parseStmt();
    }

    /** 形参里的 {@code int a[]} / {@code int a[][3]} 退化成指针（与 C 一致）。 */
    private static CType decayUnsizedParam(CType t) {
        if (t instanceof CType.Arr a && a.len < 0) {
            CType inner = decayUnsizedParam(a.elem);
            return new CType.Ptr(inner);
        }
        if (t instanceof CType.Arr a) {
            return new CType.Arr(decayUnsizedParam(a.elem), a.len);
        }
        return t;
    }

    /**
     * 给"省略长度"的数组按初始化列表推断长度（DESIGN v1.3 §B）。
     *
     * <p>{@code int a[] = {1,2,3};} ⇒ {@code int[3]}；{@code int m[][3] = {{1,2,3},{4,5,6}};} ⇒
     * {@code int[2][3]}。长度必须写进类型，否则 {@code sizeof} 会算错（历史缺陷：sizeof 返回 4）。
     */
    private CType inferUnsizedLength(CType type, Ast.Expr init, Token at, String name) {
        if (!(type instanceof CType.Arr a) || a.len >= 0) {
            return type;
        }
        int len;
        if (init instanceof Ast.InitList il) {
            if (il.items.isEmpty()) {
                throw DsvizError.compile(at.line(), at.col(),
                        "数组 '" + name + "' 的初始化列表是空的，推不出长度",
                        "要么写清长度：int a[3] = {...}; 要么至少给一个初值：int a[] = {0};");
            }
            len = il.items.size();
        } else if (init instanceof Ast.StrLit sl) {
            // UTF-8 字节数 + 结尾的 '\0'（TASK-0026：中文一个字 3 字节）
            len = sl.value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
        } else if (init == null) {
            throw DsvizError.compile(at.line(), at.col(),
                    "数组 '" + name + "' 既没有长度也没有初值",
                    "C 里 int a[] 必须配初始化列表：int a[] = {1, 2, 3};");
        } else {
            throw DsvizError.compile(at.line(), at.col(),
                    "数组 '" + name + "' 省略了长度，但初值不是初始化列表",
                    "省略长度时右值要写花括号：int a[] = {1, 2, 3};");
        }
        return new CType.Arr(inferUnsizedLength(a.elem, null, at, name), len);
    }

    private Ast.Stmt parseLocalDecl() {
        CType base = parseTypeSpec();
        List<Ast.Decl> decls = new ArrayList<>();
        do {
            Declarator d = parseDeclarator(base);
            Ast.Expr init = null;
            if (match(TokenKind.ASSIGN)) {
                init = parseInitializer();
            }
            CType declType = inferUnsizedLength(d.type, init,
                    Token.of(TokenKind.IDENT, d.name, d.line, d.col), d.name);
            decls.add(new Ast.VarDecl(d.line, d.col, d.name, declType, init));
        } while (match(TokenKind.COMMA));
        expect(TokenKind.SEMI, "变量声明末尾缺少分号 ;");
        // 一条声明语句里的多个声明符属于同一个作用域，不能再包一层 Block
        return new Ast.DeclStmt(decls.get(0).line, decls.get(0).col, decls);
    }

    private Ast.Stmt parseStmt() {
        Token t = peek();
        switch (t.kind()) {
            case LBRACE:
                return parseBlock();
            case KW_IF: {
                advance();
                expect(TokenKind.LPAREN, "if 后面缺少 (");
                Ast.Expr cond = parseExpr();
                expect(TokenKind.RPAREN, "if 条件缺少 )");
                Ast.Stmt then = parseStmt();
                Ast.Stmt otherwise = null;
                if (match(TokenKind.KW_ELSE)) {
                    otherwise = parseStmt();
                }
                return new Ast.IfStmt(t.line(), t.col(), cond, then, otherwise);
            }
            case KW_WHILE: {
                advance();
                expect(TokenKind.LPAREN, "while 后面缺少 (");
                Ast.Expr cond = parseExpr();
                expect(TokenKind.RPAREN, "while 条件缺少 )");
                return new Ast.WhileStmt(t.line(), t.col(), cond, parseStmt());
            }
            case KW_DO: {
                advance();
                Ast.Stmt body = parseStmt();
                expect(TokenKind.KW_WHILE, "do 语句后面应该是 while");
                expect(TokenKind.LPAREN, "while 后面缺少 (");
                Ast.Expr cond = parseExpr();
                expect(TokenKind.RPAREN, "do-while 条件缺少 )");
                expect(TokenKind.SEMI, "do-while 末尾缺少分号 ;");
                return new Ast.DoWhileStmt(t.line(), t.col(), body, cond);
            }
            case KW_FOR: {
                advance();
                expect(TokenKind.LPAREN, "for 后面缺少 (");
                Ast.Stmt init = null;
                if (match(TokenKind.SEMI)) {
                    init = null;
                } else if (isTypeStart()) {
                    init = parseLocalDecl();
                } else {
                    Ast.Expr e = parseExprList();
                    expect(TokenKind.SEMI, "for 的第一个分号前语法有误");
                    init = new Ast.ExprStmt(e.line, e.col, e);
                }
                Ast.Expr cond = null;
                if (!check(TokenKind.SEMI)) {
                    cond = parseExpr();
                }
                expect(TokenKind.SEMI, "for 的第二个分号前语法有误");
                Ast.Expr step = null;
                if (!check(TokenKind.RPAREN)) {
                    step = parseExprList();
                }
                expect(TokenKind.RPAREN, "for 头部缺少 )");
                return new Ast.ForStmt(t.line(), t.col(), init, cond, step, parseStmt());
            }
            case KW_SWITCH: {
                advance();
                expect(TokenKind.LPAREN, "switch 后面缺少 (");
                Ast.Expr subject = parseExpr();
                expect(TokenKind.RPAREN, "switch 条件缺少 )");
                Ast.SwitchStmt sw = new Ast.SwitchStmt(t.line(), t.col(), subject);
                expect(TokenKind.LBRACE, "switch 后面应该是 {");
                while (!check(TokenKind.RBRACE) && !check(TokenKind.EOF)) {
                    Token ct = peek();
                    Ast.Expr value = null;
                    if (match(TokenKind.KW_CASE)) {
                        value = parseExpr();
                        expect(TokenKind.COLON, "case 标签后面缺少 :");
                    } else if (match(TokenKind.KW_DEFAULT)) {
                        expect(TokenKind.COLON, "default 标签后面缺少 :");
                    } else {
                        throw DsvizError.compile(ct.line(), ct.col(),
                                "switch 内部只能出现 case/default",
                                "本工具按教材风格要求：case 分支内直接写语句。");
                    }
                    Ast.CaseLabel label = new Ast.CaseLabel(ct.line(), ct.col(), value);
                    while (!check(TokenKind.KW_CASE) && !check(TokenKind.KW_DEFAULT)
                            && !check(TokenKind.RBRACE) && !check(TokenKind.EOF)) {
                        Ast.Stmt s = parseBlockItem();
                        if (s != null) {
                            label.stmts.add(s);
                        }
                    }
                    sw.labels.add(label);
                }
                expect(TokenKind.RBRACE, "switch 缺少 }");
                return sw;
            }
            case KW_BREAK: {
                advance();
                expect(TokenKind.SEMI, "break 末尾缺少分号 ;");
                return new Ast.BreakStmt(t.line(), t.col());
            }
            case KW_CONTINUE: {
                advance();
                expect(TokenKind.SEMI, "continue 末尾缺少分号 ;");
                return new Ast.ContinueStmt(t.line(), t.col());
            }
            case KW_RETURN: {
                advance();
                Ast.Expr v = null;
                if (!check(TokenKind.SEMI)) {
                    v = parseExpr();
                }
                expect(TokenKind.SEMI, "return 末尾缺少分号 ;");
                return new Ast.ReturnStmt(t.line(), t.col(), v);
            }
            case KW_GOTO:
                throw DsvizError.unsupported(t.line(), t.col(), "goto");
            case SEMI: {
                advance();
                return new Ast.ExprStmt(t.line(), t.col(), null);
            }
            default: {
                // goto 标签：标识符后面紧跟冒号（学生写 goto 时最先撞上的就是这里）
                if (t.kind() == TokenKind.IDENT && peekAt(1).kind() == TokenKind.COLON) {
                    throw DsvizError.unsupported(t.line(), t.col(), "goto 与标签（" + t.text() + ":）")
                            .withHint("改用 while / for 循环表达同样的跳转；标签语句在本工具里不执行。");
                }
                Ast.Expr e = parseExpr();
                expect(TokenKind.SEMI, "语句末尾缺少分号 ;");
                return new Ast.ExprStmt(t.line(), t.col(), e);
            }
        }
    }

    private boolean isTypeStart() {
        TokenKind k = peek().kind();
        if (k == TokenKind.KW_INT || k == TokenKind.KW_CHAR || k == TokenKind.KW_DOUBLE
                || k == TokenKind.KW_FLOAT || k == TokenKind.KW_VOID || k == TokenKind.KW_STRUCT
                || k == TokenKind.KW_CONST || k == TokenKind.KW_STATIC || k == TokenKind.KW_EXTERN
                || k == TokenKind.KW_UNSIGNED || k == TokenKind.KW_SIGNED
                || k == TokenKind.KW_LONG || k == TokenKind.KW_SHORT
                || k == TokenKind.KW_TYPEDEF || k == TokenKind.KW_UNION || k == TokenKind.KW_ENUM) {
            return true;
        }
        return k == TokenKind.IDENT && typedefs.containsKey(peek().text());
    }

    // ============================ 表达式 ============================

    public Ast.Expr parseExpr() {
        return parseAssign();
    }

    private Ast.Expr parseAssign() {
        Ast.Expr left = parseTernary();
        Token t = peek();
        String op = switch (t.kind()) {
            case ASSIGN -> "=";
            case PLUS_ASSIGN -> "+=";
            case MINUS_ASSIGN -> "-=";
            case STAR_ASSIGN -> "*=";
            case SLASH_ASSIGN -> "/=";
            case PERCENT_ASSIGN -> "%=";
            case SHL_ASSIGN -> "<<=";
            case SHR_ASSIGN -> ">>=";
            case AND_ASSIGN -> "&=";
            case OR_ASSIGN -> "|=";
            case XOR_ASSIGN -> "^=";
            default -> null;
        };
        if (op != null) {
            advance();
            Ast.Expr right = parseAssign();
            return new Ast.Assign(left.line, left.col, op, left, right);
        }
        return left;
    }

    private Ast.Expr parseTernary() {
        Ast.Expr cond = parseBinary(0);
        if (match(TokenKind.QUESTION)) {
            Token t = previous();
            Ast.Expr then = parseExpr();
            expect(TokenKind.COLON, "三目运算符缺少 :");
            Ast.Expr otherwise = parseTernary();
            return new Ast.Ternary(t.line(), t.col(), cond, then, otherwise);
        }
        return cond;
    }

    /** 二元运算优先级表（数值越大越紧）。 */
    private static final TokenKind[][] LEVELS = {
            {TokenKind.OR_OR},
            {TokenKind.AND_AND},
            {TokenKind.PIPE},
            {TokenKind.CARET},
            {TokenKind.AMP},
            {TokenKind.EQ, TokenKind.NE},
            {TokenKind.LT, TokenKind.GT, TokenKind.LE, TokenKind.GE},
            {TokenKind.SHL, TokenKind.SHR},
            {TokenKind.PLUS, TokenKind.MINUS},
            {TokenKind.STAR, TokenKind.SLASH, TokenKind.PERCENT},
    };

    private Ast.Expr parseBinary(int level) {
        if (level >= LEVELS.length) {
            return parseUnary();
        }
        Ast.Expr left = parseBinary(level + 1);
        while (true) {
            TokenKind match = null;
            for (TokenKind k : LEVELS[level]) {
                if (check(k)) {
                    match = k;
                    break;
                }
            }
            if (match == null) {
                return left;
            }
            Token t = advance();
            Ast.Expr right = parseBinary(level + 1);
            left = new Ast.Binary(t.line(), t.col(), t.text(), left, right);
        }
    }

    private Ast.Expr parseUnary() {
        Token t = peek();
        switch (t.kind()) {
            case NOT, TILDE, MINUS, PLUS, STAR, AMP, INC, DEC -> {
                advance();
                return new Ast.Unary(t.line(), t.col(), t.text(), parseUnary());
            }
            case KW_SIZEOF -> {
                advance();
                if (check(TokenKind.LPAREN) && isTypeStartAt(pos + 1)) {
                    advance();
                    CType ty = parseTypeName();
                    expect(TokenKind.RPAREN, "sizeof 缺少 )");
                    return new Ast.Sizeof(t.line(), t.col(), ty, null);
                }
                Ast.Expr v = parseUnary();
                return new Ast.Sizeof(t.line(), t.col(), null, v);
            }
            case LPAREN -> {
                if (isTypeStartAt(pos + 1)) {
                    advance();
                    CType ty = parseTypeName();
                    expect(TokenKind.RPAREN, "强制转换缺少 )");
                    return new Ast.Cast(t.line(), t.col(), ty, parseUnary());
                }
                return parsePostfix();
            }
            default -> {
                return parsePostfix();
            }
        }
    }

    /** 类型名（用于强制转换 / sizeof）：类型 + 若干 {@code *}。 */
    private CType parseTypeName() {
        CType t = parseTypeSpec();
        while (match(TokenKind.STAR)) {
            t = new CType.Ptr(t);
        }
        return t;
    }

    private boolean isTypeStartAt(int index) {
        if (index >= tokens.size()) {
            return false;
        }
        TokenKind k = tokens.get(index).kind();
        if (k == TokenKind.KW_INT || k == TokenKind.KW_CHAR || k == TokenKind.KW_DOUBLE
                || k == TokenKind.KW_FLOAT || k == TokenKind.KW_VOID || k == TokenKind.KW_STRUCT
                || k == TokenKind.KW_CONST || k == TokenKind.KW_UNSIGNED
                || k == TokenKind.KW_SIGNED || k == TokenKind.KW_LONG || k == TokenKind.KW_SHORT) {
            return true;
        }
        return k == TokenKind.IDENT && typedefs.containsKey(tokens.get(index).text());
    }

    private Ast.Expr parsePostfix() {
        Ast.Expr e = parsePrimary();
        while (true) {
            Token t = peek();
            if (match(TokenKind.LBRACKET)) {
                Ast.Expr idx = parseExpr();
                expect(TokenKind.RBRACKET, "下标缺少 ]");
                e = new Ast.Index(t.line(), t.col(), e, idx);
            } else if (match(TokenKind.LPAREN)) {
                List<Ast.Expr> args = new ArrayList<>();
                if (!check(TokenKind.RPAREN)) {
                    while (true) {
                        args.add(parseExpr());
                        if (!match(TokenKind.COMMA)) {
                            break;
                        }
                    }
                }
                expect(TokenKind.RPAREN, "函数调用的参数表缺少 )");
                e = new Ast.Call(t.line(), t.col(), e, args);
            } else if (match(TokenKind.DOT)) {
                Token name = expect(TokenKind.IDENT, ". 后面应该是字段名");
                e = new Ast.Member(t.line(), t.col(), e, name.text(), false);
            } else if (match(TokenKind.ARROW)) {
                Token name = expect(TokenKind.IDENT, "-> 后面应该是字段名");
                e = new Ast.Member(t.line(), t.col(), e, name.text(), true);
            } else if (match(TokenKind.INC)) {
                e = new Ast.Unary(t.line(), t.col(), "p++", e);
            } else if (match(TokenKind.DEC)) {
                e = new Ast.Unary(t.line(), t.col(), "p--", e);
            } else {
                return e;
            }
        }
    }

    /**
     * 初始化器：要么普通表达式，要么花括号列表 {@code {a, b, c}}（可嵌套）。
     *
     * <p>教材里的数组几乎都是 {@code int a[8] = {5, 2, 8, ...};} 这种写法，
     * 不认花括号就只能把示例写成逐条赋值。
     */
    private Ast.Expr parseInitializer() {
        if (!check(TokenKind.LBRACE)) {
            return parseExpr();
        }
        Token lb = advance();
        List<Ast.Expr> items = new ArrayList<>();
        if (!check(TokenKind.RBRACE)) {
            while (true) {
                items.add(parseInitializer());
                if (!match(TokenKind.COMMA)) {
                    break;
                }
                if (check(TokenKind.RBRACE)) {     // 允许末尾多余逗号
                    break;
                }
            }
        }
        expect(TokenKind.RBRACE, "初始化列表缺少 }");
        return new Ast.InitList(lb.line(), lb.col(), items);
    }

    /** 表达式序列（逗号表达式）：{@code a, b, c}。只在 for 头里使用。 */
    private Ast.Expr parseExprList() {
        Ast.Expr e = parseExpr();
        while (check(TokenKind.COMMA)) {
            Token c = advance();
            Ast.Expr right = parseExpr();
            e = new Ast.Comma(c.line(), c.col(), e, right);
        }
        return e;
    }

    private Ast.Expr parsePrimary() {
        Token t = peek();
        if (match(TokenKind.INT_LIT)) {
            return new Ast.IntLit(t.line(), t.col(), t.ival());
        }
        if (match(TokenKind.DOUBLE_LIT)) {
            return new Ast.DoubleLit(t.line(), t.col(), t.dval());
        }
        if (match(TokenKind.CHAR_LIT)) {
            return new Ast.CharLit(t.line(), t.col(), t.ival());
        }
        if (match(TokenKind.STR_LIT)) {
            return new Ast.StrLit(t.line(), t.col(), t.sval());
        }
        if (match(TokenKind.IDENT)) {
            return new Ast.Ident(t.line(), t.col(), t.text());
        }
        if (match(TokenKind.LPAREN)) {
            Ast.Expr e = parseExpr();
            expect(TokenKind.RPAREN, "括号不配对，缺少 )");
            return e;
        }
        if (t.kind() == TokenKind.LBRACE) {
            throw DsvizError.compile(t.line(), t.col(),
                    "这里出现了 '{'：花括号初始化只能写在变量声明里",
                    "正确写法：int a[3] = {1, 2, 3};（声明处一次性赋值）。"
                            + "如果是想整体赋值，请逐个元素赋值：a[0] = 1; a[1] = 2; …");
        }
        if (t.text().equals("class") || t.text().equals("using")
                || t.text().equals("namespace") || t.text().equals("template")) {
            throw DsvizError.compile(t.line(), t.col(),
                    "这是 C++ 语法（" + t.text() + "），本工具是 C 教学子集",
                    "如需演示，请改用 C 的 struct + 函数 + printf 写法。");
        }
        throw DsvizError.compile(t.line(), t.col(), "这里应该是一个表达式，读到的是 '" + t.text() + "'",
                "常见原因：缺少运算符、多了逗号、或上一行没写完。");
    }

    // ============================ 取词工具 ============================

    private Token peek() {
        return tokens.get(Math.min(pos, tokens.size() - 1));
    }

    private Token peekAt(int ahead) {
        return tokens.get(Math.min(pos + ahead, tokens.size() - 1));
    }

    private Token previous() {
        return tokens.get(Math.max(0, pos - 1));
    }

    private boolean check(TokenKind k) {
        return peek().kind() == k;
    }

    private boolean match(TokenKind k) {
        if (check(k)) {
            pos++;
            return true;
        }
        return false;
    }

    private Token advance() {
        Token t = peek();
        if (t.kind() != TokenKind.EOF) {
            pos++;
        }
        return t;
    }

    private Token expect(TokenKind k, String msg) {
        if (check(k)) {
            return advance();
        }
        Token t = peek();
        if (k == TokenKind.SEMI) {
            // 缺分号：指向上一行行尾（比指向下一行的第一个 token 更有用）
            Token prev = previous();
            int col = prev.col() + Math.max(1, prev.text().length());
            throw DsvizError.compile(prev.line(), col,
                    "这一行末尾缺少分号 ;（在 '" + prev.text() + "' 之后）",
                    "C 的语句必须以分号结束；检查是否漏写，或括号/大括号是否配对。");
        }
        throw DsvizError.compile(t.line(), t.col(),
                msg + "（读到的是 '" + t.text() + "'）",
                "检查上一行结尾是否漏了分号，或括号/大括号是否配对。");
    }
}

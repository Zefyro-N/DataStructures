/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.lexer;

import com.dsviz.core.check.DsvizError;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手写词法分析器（C 教学子集）。
 *
 * <p>行号采用<b>用户视角</b>：调用方传入 {@code lineOffset}（预置头行数），
 * 预置头里的 token 行号会 ≤ 0，报错时显示为「（教材预置头）」。
 */
public final class Lexer {

    private static final Map<String, TokenKind> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put("int", TokenKind.KW_INT);
        KEYWORDS.put("char", TokenKind.KW_CHAR);
        KEYWORDS.put("double", TokenKind.KW_DOUBLE);
        KEYWORDS.put("float", TokenKind.KW_FLOAT);
        KEYWORDS.put("void", TokenKind.KW_VOID);
        KEYWORDS.put("struct", TokenKind.KW_STRUCT);
        KEYWORDS.put("typedef", TokenKind.KW_TYPEDEF);
        KEYWORDS.put("if", TokenKind.KW_IF);
        KEYWORDS.put("else", TokenKind.KW_ELSE);
        KEYWORDS.put("for", TokenKind.KW_FOR);
        KEYWORDS.put("while", TokenKind.KW_WHILE);
        KEYWORDS.put("do", TokenKind.KW_DO);
        KEYWORDS.put("switch", TokenKind.KW_SWITCH);
        KEYWORDS.put("case", TokenKind.KW_CASE);
        KEYWORDS.put("default", TokenKind.KW_DEFAULT);
        KEYWORDS.put("break", TokenKind.KW_BREAK);
        KEYWORDS.put("continue", TokenKind.KW_CONTINUE);
        KEYWORDS.put("return", TokenKind.KW_RETURN);
        KEYWORDS.put("sizeof", TokenKind.KW_SIZEOF);
        KEYWORDS.put("const", TokenKind.KW_CONST);
        KEYWORDS.put("unsigned", TokenKind.KW_UNSIGNED);
        KEYWORDS.put("signed", TokenKind.KW_SIGNED);
        KEYWORDS.put("static", TokenKind.KW_STATIC);
        KEYWORDS.put("extern", TokenKind.KW_EXTERN);
        KEYWORDS.put("enum", TokenKind.KW_ENUM);
        KEYWORDS.put("union", TokenKind.KW_UNION);
        KEYWORDS.put("goto", TokenKind.KW_GOTO);
        KEYWORDS.put("volatile", TokenKind.KW_VOLATILE);
        KEYWORDS.put("register", TokenKind.KW_REGISTER);
        KEYWORDS.put("long", TokenKind.KW_LONG);
        KEYWORDS.put("short", TokenKind.KW_SHORT);
    }

    private final String src;
    private final int lineOffset;
    private int pos;
    private int line;
    private int col;

    private Lexer(String src, int lineOffset) {
        this.src = src;
        this.lineOffset = lineOffset;
        this.pos = 0;
        this.line = 1;
        this.col = 1;
    }

    /**
     * @param src        源码（已展开宏、已注入预置头）
     * @param lineOffset 预置头占用的行数（用户代码第 1 行 = src 的第 lineOffset+1 行）
     */
    public static List<Token> lex(String src, int lineOffset) {
        // 从 Visual Studio / 网页复制来的代码常带 UTF-8 BOM（U+FEFF）。
        // 它既不是空白也不是标识符，以前会报"无法识别的字符 '?'"——学生完全看不懂。
        if (!src.isEmpty() && src.charAt(0) == '\uFEFF') {
            src = src.substring(1);
        }
        return new Lexer(src, lineOffset).run();
    }

    private List<Token> run() {
        List<Token> out = new ArrayList<>();
        while (true) {
            skipSpaceAndComments();
            if (eof()) {
                out.add(Token.of(TokenKind.EOF, "<EOF>", uLine(), col));
                return out;
            }
            char c = peek();
            int l = uLine();
            int c0 = col;

            if (Character.isDigit(c)) {
                out.add(number());
                continue;
            }
            if (isIdentStart(c)) {
                out.add(identOrKeyword());
                continue;
            }
            if (c == '"') {
                out.add(stringLit());
                continue;
            }
            if (c == '\'') {
                out.add(charLit());
                continue;
            }
            out.add(punct());
        }
    }

    // ---------------- 基础 ----------------

    private boolean eof() {
        return pos >= src.length();
    }

    private char peek() {
        return src.charAt(pos);
    }

    private char peek(int ahead) {
        int i = pos + ahead;
        return i < src.length() ? src.charAt(i) : '\0';
    }

    private void advance() {
        char c = src.charAt(pos++);
        if (c == '\n') {
            line++;
            col = 1;
        } else {
            col++;
        }
    }

    private int uLine() {
        return line - lineOffset;
    }

    private void skipSpaceAndComments() {
        while (!eof()) {
            char c = peek();
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                advance();
            } else if (c == '/' && peek(1) == '/') {
                while (!eof() && peek() != '\n') {
                    advance();
                }
            } else if (c == '/' && peek(1) == '*') {
                int l = uLine();
                int c0 = col;
                advance();
                advance();
                boolean closed = false;
                while (!eof()) {
                    if (peek() == '*' && peek(1) == '/') {
                        advance();
                        advance();
                        closed = true;
                        break;
                    }
                    advance();
                }
                if (!closed) {
                    throw DsvizError.compile(l, c0, "注释 /* 没有闭合", "在文件末尾补上 */。");
                }
            } else {
                return;
            }
        }
    }

    private static boolean isIdentStart(char c) {
        return c == '_' || Character.isLetter(c);
    }

    private static boolean isIdentPart(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }

    // ---------------- 各类 token ----------------

    private Token identOrKeyword() {
        int l = uLine();
        int c0 = col;
        int start = pos;
        while (!eof() && isIdentPart(peek())) {
            advance();
        }
        String s = src.substring(start, pos);
        TokenKind kw = KEYWORDS.get(s);
        return Token.of(kw == null ? TokenKind.IDENT : kw, s, l, c0);
    }

    private Token number() {
        int l = uLine();
        int c0 = col;
        int start = pos;
        boolean hex = false;
        if (peek() == '0' && (peek(1) == 'x' || peek(1) == 'X')) {
            hex = true;
            advance();
            advance();
            while (!eof() && Character.digit(peek(), 16) >= 0) {
                advance();
            }
        } else {
            while (!eof() && Character.isDigit(peek())) {
                advance();
            }
        }
        String raw = src.substring(start, pos);
        if (!eof() && peek() == '.') {
            advance();
            while (!eof() && Character.isDigit(peek())) {
                advance();
            }
        }
        if (!eof() && (peek() == 'u' || peek() == 'U' || peek() == 'l' || peek() == 'L')) {
            advance();
        }
        String text = src.substring(start, pos);
        if (text.contains(".")) {
            return Token.doubleLit(text, Double.parseDouble(text), l, c0);
        }
        long v;
        if (hex) {
            v = Long.parseLong(text.substring(2), 16);
        } else {
            String t = text.replaceAll("[uUlL]+$", "");
            v = Long.parseLong(t);
        }
        return Token.intLit(text, (int) v, l, c0);
    }

    private Token charLit() {
        int l = uLine();
        int c0 = col;
        advance(); // '
        if (eof()) {
            throw DsvizError.compile(l, c0, "字符常量没有闭合", "补上结束的 '。");
        }
        int value;
        if (peek() == '\\') {
            advance();
            value = escapeValue(l, c0);
        } else {
            value = peek();
            advance();
        }
        if (eof() || peek() != '\'') {
            throw DsvizError.compile(l, c0, "字符常量没有闭合", "补上结束的 '。");
        }
        advance();
        if (value > 0xFF) {
            throw DsvizError.unsupported(l, c0,
                            "多字节字符常量 '" + new String(Character.toChars(value)) + "'")
                    .withHint("本工具只支持单字节字符 0..255；中文字符请写成字符串 \"中\"（按 UTF-8 字节存入 char 数组）。");
        }
        return Token.charLit("'", value, l, c0);
    }

    private int escapeValue(int l, int c0) {
        if (eof()) {
            throw DsvizError.compile(l, c0, "转义字符不完整", "反斜杠后必须有字符。");
        }
        char e = peek();
        advance();
        return switch (e) {
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case '0' -> 0;
            case '\\' -> '\\';
            case '\'' -> '\'';
            case '"' -> '"';
            case 'a' -> 7;
            case 'b' -> 8;
            case 'f' -> 12;
            case 'v' -> 11;
            default -> throw DsvizError.compile(l, c0, "不认识的转义字符 \\" + e,
                    "支持 \\n \\t \\r \\0 \\\\ \\' \\\"。");
        };
    }

    private Token stringLit() {
        int l = uLine();
        int c0 = col;
        advance(); // "
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (eof()) {
                throw DsvizError.compile(l, c0, "字符串没有闭合", "补上结束的 \"。");
            }
            char c = peek();
            if (c == '"') {
                advance();
                break;
            }
            if (c == '\\') {
                advance();
                sb.append((char) escapeValue(l, c0));
                continue;
            }
            sb.append(c);
            advance();
        }
        return Token.strLit("\"" + sb + "\"", sb.toString(), l, c0);
    }

    private Token punct() {
        int l = uLine();
        int c0 = col;
        char c = peek();
        char n = peek(1);
        switch (c) {
            case '+' -> {
                if (n == '+') { two(); return Token.of(TokenKind.INC, "++", l, c0); }
                if (n == '=') { two(); return Token.of(TokenKind.PLUS_ASSIGN, "+=", l, c0); }
                one(); return Token.of(TokenKind.PLUS, "+", l, c0);
            }
            case '-' -> {
                if (n == '-') { two(); return Token.of(TokenKind.DEC, "--", l, c0); }
                if (n == '=') { two(); return Token.of(TokenKind.MINUS_ASSIGN, "-=", l, c0); }
                if (n == '>') { two(); return Token.of(TokenKind.ARROW, "->", l, c0); }
                one(); return Token.of(TokenKind.MINUS, "-", l, c0);
            }
            case '*' -> {
                if (n == '=') { two(); return Token.of(TokenKind.STAR_ASSIGN, "*=", l, c0); }
                one(); return Token.of(TokenKind.STAR, "*", l, c0);
            }
            case '/' -> {
                if (n == '=') { two(); return Token.of(TokenKind.SLASH_ASSIGN, "/=", l, c0); }
                one(); return Token.of(TokenKind.SLASH, "/", l, c0);
            }
            case '%' -> {
                if (n == '=') { two(); return Token.of(TokenKind.PERCENT_ASSIGN, "%=", l, c0); }
                one(); return Token.of(TokenKind.PERCENT, "%", l, c0);
            }
            case '=' -> {
                if (n == '=') { two(); return Token.of(TokenKind.EQ, "==", l, c0); }
                one(); return Token.of(TokenKind.ASSIGN, "=", l, c0);
            }
            case '!' -> {
                if (n == '=') { two(); return Token.of(TokenKind.NE, "!=", l, c0); }
                one(); return Token.of(TokenKind.NOT, "!", l, c0);
            }
            case '<' -> {
                if (n == '=') { two(); return Token.of(TokenKind.LE, "<=", l, c0); }
                if (n == '<') {
                    if (peek(2) == '=') { twoPlus(); return Token.of(TokenKind.SHL_ASSIGN, "<<=", l, c0); }
                    two(); return Token.of(TokenKind.SHL, "<<", l, c0);
                }
                one(); return Token.of(TokenKind.LT, "<", l, c0);
            }
            case '>' -> {
                if (n == '=') { two(); return Token.of(TokenKind.GE, ">=", l, c0); }
                if (n == '>') {
                    if (peek(2) == '=') { twoPlus(); return Token.of(TokenKind.SHR_ASSIGN, ">>=", l, c0); }
                    two(); return Token.of(TokenKind.SHR, ">>", l, c0);
                }
                one(); return Token.of(TokenKind.GT, ">", l, c0);
            }
            case '&' -> {
                if (n == '&') { two(); return Token.of(TokenKind.AND_AND, "&&", l, c0); }
                if (n == '=') { two(); return Token.of(TokenKind.AND_ASSIGN, "&=", l, c0); }
                one(); return Token.of(TokenKind.AMP, "&", l, c0);
            }
            case '|' -> {
                if (n == '|') { two(); return Token.of(TokenKind.OR_OR, "||", l, c0); }
                if (n == '=') { two(); return Token.of(TokenKind.OR_ASSIGN, "|=", l, c0); }
                one(); return Token.of(TokenKind.PIPE, "|", l, c0);
            }
            case '^' -> {
                if (n == '=') { two(); return Token.of(TokenKind.XOR_ASSIGN, "^=", l, c0); }
                one(); return Token.of(TokenKind.CARET, "^", l, c0);
            }
            case '~' -> { one(); return Token.of(TokenKind.TILDE, "~", l, c0); }
            case '.' -> {
                if (n == '.' && peek(2) == '.') {
                    advance(); advance(); advance();
                    return Token.of(TokenKind.ELLIPSIS, "...", l, c0);
                }
                one(); return Token.of(TokenKind.DOT, ".", l, c0);
            }
            case ',' -> { one(); return Token.of(TokenKind.COMMA, ",", l, c0); }
            case ';' -> { one(); return Token.of(TokenKind.SEMI, ";", l, c0); }
            case ':' -> { one(); return Token.of(TokenKind.COLON, ":", l, c0); }
            case '?' -> { one(); return Token.of(TokenKind.QUESTION, "?", l, c0); }
            case '(' -> { one(); return Token.of(TokenKind.LPAREN, "(", l, c0); }
            case ')' -> { one(); return Token.of(TokenKind.RPAREN, ")", l, c0); }
            case '{' -> { one(); return Token.of(TokenKind.LBRACE, "{", l, c0); }
            case '}' -> { one(); return Token.of(TokenKind.RBRACE, "}", l, c0); }
            case '[' -> { one(); return Token.of(TokenKind.LBRACKET, "[", l, c0); }
            case ']' -> { one(); return Token.of(TokenKind.RBRACKET, "]", l, c0); }
            default -> throw DsvizError.compile(l, c0,
                    "不认识的字符 '" + c + "'",
                    "本工具只支持 C 教材子集；检查是否误输入了全角符号（如 （ ） ； ，）。");
        }
    }

    private void one() {
        advance();
    }

    private void twoPlus() {
        advance(); advance(); advance();
    }

    private void two() {
        advance();
        advance();
    }
}

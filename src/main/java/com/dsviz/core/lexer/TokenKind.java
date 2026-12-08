/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.lexer;

/** 词法单元种类（C 教学子集）。 */
public enum TokenKind {
    // 字面量与标识符
    IDENT, INT_LIT, DOUBLE_LIT, CHAR_LIT, STR_LIT,

    // 关键字
    KW_INT, KW_CHAR, KW_DOUBLE, KW_FLOAT, KW_VOID, KW_STRUCT, KW_TYPEDEF,
    KW_IF, KW_ELSE, KW_FOR, KW_WHILE, KW_DO, KW_SWITCH, KW_CASE, KW_DEFAULT,
    KW_BREAK, KW_CONTINUE, KW_RETURN, KW_SIZEOF, KW_CONST, KW_UNSIGNED, KW_SIGNED,
    KW_STATIC, KW_EXTERN, KW_ENUM, KW_UNION, KW_GOTO, KW_VOLATILE, KW_REGISTER,
    KW_LONG, KW_SHORT,

    // 运算符 / 分隔符
    PLUS, MINUS, STAR, SLASH, PERCENT,
    ASSIGN, EQ, NE, LT, GT, LE, GE,
    AND_AND, OR_OR, NOT,
    AMP, PIPE, CARET, TILDE, SHL, SHR,
    INC, DEC,
    PLUS_ASSIGN, MINUS_ASSIGN, STAR_ASSIGN, SLASH_ASSIGN, PERCENT_ASSIGN,
    ARROW, DOT, COMMA, SEMI, COLON, QUESTION,
    LPAREN, RPAREN, LBRACE, RBRACE, LBRACKET, RBRACKET,
    ELLIPSIS,

    EOF;

    public boolean isKeyword() {
        return name().startsWith("KW_");
    }
}

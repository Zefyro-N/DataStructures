/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.lexer;

/**
 * 词法单元。
 *
 * @param kind  种类
 * @param text  原文（用于报错时回显）
 * @param line  行号（<b>用户视角</b>：用户代码从 1 起；预置头行号 ≤ 0）
 * @param col   列号（1 起）
 * @param ival  整型/字符字面量的值（其余为 0）
 * @param dval  浮点字面量的值（其余为 0）
 * @param sval  字符串字面量内容（其余为 null）
 */
public record Token(TokenKind kind, String text, int line, int col, int ival, double dval, String sval) {

    public static Token of(TokenKind kind, String text, int line, int col) {
        return new Token(kind, text, line, col, 0, 0, null);
    }

    public static Token intLit(String text, int value, int line, int col) {
        return new Token(TokenKind.INT_LIT, text, line, col, value, 0, null);
    }

    public static Token doubleLit(String text, double value, int line, int col) {
        return new Token(TokenKind.DOUBLE_LIT, text, line, col, 0, value, null);
    }

    public static Token charLit(String text, int value, int line, int col) {
        return new Token(TokenKind.CHAR_LIT, text, line, col, value, 0, null);
    }

    public static Token strLit(String text, String value, int line, int col) {
        return new Token(TokenKind.STR_LIT, text, line, col, 0, 0, value);
    }

    public boolean is(TokenKind k) {
        return kind == k;
    }

    @Override
    public String toString() {
        return kind + "(" + text + ")@" + line + ":" + col;
    }
}

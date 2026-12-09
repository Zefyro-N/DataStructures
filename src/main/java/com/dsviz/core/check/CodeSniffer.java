/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.check;

import com.dsviz.core.lexer.Token;
import com.dsviz.core.lexer.TokenKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 语法分析<b>之前</b>先嗅一遍源码，把「一眼就知道超出范围」的写法判掉（TASK-0005 §三-5）。
 *
 * <p>为什么必须在 parse 之前：{@code using namespace std;} 这种行，解析器只会说
 * 「未知的声明 'using'」并建议用 typedef —— 对用户是误导。在这里先认出是 C++，
 * 才能给出「这是 C++ 代码」这种真正有用的结论。
 */
public final class CodeSniffer {

    private CodeSniffer() {
    }

    /** 命中一条特征。{@code outOfScope=false} 表示"只差一点、可改写"（②档）。 */
    public record Hit(String what, String reason, String advice, int line, int col, boolean outOfScope) {
    }

    private static final Map<String, String[]> CPP = new LinkedHashMap<>();
    private static final Map<String, String[]> NEAR_CPP = new LinkedHashMap<>();
    private static final Map<String, String[]> BANNED_FN = new LinkedHashMap<>();

    static {
        CPP.put("class", new String[]{"class（类定义）", "改用 struct + 一组函数"});
        CPP.put("namespace", new String[]{"namespace", "去掉命名空间，直接用函数名"});
        CPP.put("template", new String[]{"template（模板）", "改成具体类型的函数"});
        CPP.put("cout", new String[]{"cout（C++ 输出流）", "改用 printf"});
        CPP.put("cin", new String[]{"cin（C++ 输入流）", "改用 scanf"});
        CPP.put("public", new String[]{"public:（访问控制）", "C 的 struct 没有访问控制"});
        CPP.put("private", new String[]{"private:（访问控制）", "C 的 struct 没有访问控制"});
        CPP.put("protected", new String[]{"protected:（访问控制）", "C 的 struct 没有访问控制"});
        CPP.put("virtual", new String[]{"virtual（虚函数）", "C 没有虚函数"});
        CPP.put("operator", new String[]{"operator 重载", "改成普通函数"});
        CPP.put("iostream", new String[]{"<iostream>", "改用 <stdio.h> 的 printf"});
        CPP.put("vector", new String[]{"std::vector", "改用固定大小的数组"});
        CPP.put("std", new String[]{"std::", "去掉 std:: 前缀"});

        NEAR_CPP.put("new", new String[]{"new（C++ 的动态分配）",
                "改用 p = (T *)malloc(sizeof(T));，并把 delete 换成 free(p);"});
        NEAR_CPP.put("delete", new String[]{"delete（C++ 的释放）", "改用 free(p);"});
        NEAR_CPP.put("nullptr", new String[]{"nullptr", "改用 NULL（本工具已提供）"});

        BANNED_FN.put("fopen", new String[]{"fopen（打开文件）", "本工具不做文件 IO；把数据直接写在数组里"});
        BANNED_FN.put("fclose", new String[]{"fclose", "本工具不做文件 IO"});
        BANNED_FN.put("fprintf", new String[]{"fprintf", "改用 printf 输出到屏幕"});
        BANNED_FN.put("fscanf", new String[]{"fscanf", "改用 scanf 从键盘读"});
        BANNED_FN.put("ifstream", new String[]{"ifstream", "本工具不做文件 IO"});
        BANNED_FN.put("ofstream", new String[]{"ofstream", "本工具不做文件 IO"});
        BANNED_FN.put("system", new String[]{"system（调用外部命令）", "本工具不执行外部命令"});
        BANNED_FN.put("exit", new String[]{"exit()", "用 return 结束程序"});
    }

    /**
     * 嗅一遍 token 流。
     *
     * @return 第一条命中的特征；没有则返回 null
     */
    public static Hit sniff(List<Token> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.kind() != TokenKind.IDENT) {
                continue;
            }
            String text = t.text();
            boolean member = isMemberName(tokens, i);
            String[] cpp = CPP.get(text);
            if (cpp != null && !member) {
                return new Hit(text, "这是 C++ 代码（" + cpp[0] + "）。本工具定位是 C 教学子集；"
                        + "如需演示，可改用等价的 C 结构体 + printf 写法", cpp[1],
                        t.line(), t.col(), true);
            }
            String[] near = NEAR_CPP.get(text);
            if (near != null && !member) {
                return new Hit(text, near[0], near[1], t.line(), t.col(), false);
            }
            String[] banned = BANNED_FN.get(text);
            boolean called = i + 1 < tokens.size() && tokens.get(i + 1).kind() == TokenKind.LPAREN;
            if (banned != null && called) {
                return new Hit(text, banned[0], banned[1], t.line(), t.col(), true);
            }
        }
        return null;
    }

    /** 是否只是字段名（{@code s.class}）—— 避免误判。 */
    private static boolean isMemberName(List<Token> tokens, int i) {
        if (i == 0) {
            return false;
        }
        TokenKind prev = tokens.get(i - 1).kind();
        return prev == TokenKind.DOT || prev == TokenKind.ARROW;
    }
}

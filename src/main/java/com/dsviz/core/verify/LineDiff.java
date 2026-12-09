/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.verify;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 行级 diff（TASK-0011 §三-5）。
 *
 * <p>为什么手写而不引依赖：只需要"哪些行删了、哪些行加了、按顺序怎么排"，
 * 用 LCS 就够了；引一个 diff 库只为了这点事不值得（pom 必须 diff 为空）。
 *
 * <p>放在 {@code core.verify} 而不是 {@code ui}：这是纯算法，UI 只负责把它画成红/绿底。
 */
public final class LineDiff {

    /** 一行的角色。 */
    public enum Kind {
        SAME, DELETE, INSERT
    }

    /**
     * 一行差异。
     *
     * @param kind    SAME / DELETE / INSERT
     * @param text    行文本
     * @param oldLine 在原文件里的行号（1 起；INSERT 行为 0）
     * @param newLine 在新文件里的行号（1 起；DELETE 行为 0）
     */
    public record Line(Kind kind, String text, int oldLine, int newLine) {
    }

    /** 结果：统一 diff + 两张"要标色的行号表"（1 起）。 */
    public record Result(List<Line> unified, List<Integer> deletedOldLines,
                         List<Integer> insertedNewLines) {
    }

    /** 超过这个规模就不做 LCS（退化成"整块替换"），避免占内存。 */
    private static final int MAX_LCS_CELLS = 4_000_000;

    private LineDiff() {
    }

    public static Result compute(String original, String rewritten) {
        List<String> a = lines(original);
        List<String> b = lines(rewritten);
        // 先吃掉公共前缀/后缀：真实场景里 90% 的行是没动的，这样 LCS 只算中间那一小段
        int head = 0;
        while (head < a.size() && head < b.size() && a.get(head).equals(b.get(head))) {
            head++;
        }
        int tail = 0;
        while (tail < a.size() - head && tail < b.size() - head
                && a.get(a.size() - 1 - tail).equals(b.get(b.size() - 1 - tail))) {
            tail++;
        }
        List<String> am = a.subList(head, a.size() - tail);
        List<String> bm = b.subList(head, b.size() - tail);

        List<Line> out = new ArrayList<>();
        List<Integer> del = new ArrayList<>();
        List<Integer> ins = new ArrayList<>();
        for (int i = 0; i < head; i++) {
            out.add(new Line(Kind.SAME, a.get(i), i + 1, i + 1));
        }
        lcsDiff(am, bm, head, out, del, ins);
        for (int i = 0; i < tail; i++) {
            int oi = a.size() - tail + i;
            int ni = b.size() - tail + i;
            out.add(new Line(Kind.SAME, a.get(oi), oi + 1, ni + 1));
        }
        return new Result(out, del, ins);
    }

    private static void lcsDiff(List<String> a, List<String> b, int offset, List<Line> out,
                                List<Integer> del, List<Integer> ins) {
        int n = a.size();
        int m = b.size();
        if ((long) (n + 1) * (m + 1) > MAX_LCS_CELLS) {
            // 太大：整块"先删后插"，语义仍然正确，只是不够精细
            for (int i = 0; i < n; i++) {
                del.add(offset + i + 1);
                out.add(new Line(Kind.DELETE, a.get(i), offset + i + 1, 0));
            }
            for (int j = 0; j < m; j++) {
                ins.add(offset + j + 1);
                out.add(new Line(Kind.INSERT, b.get(j), 0, offset + j + 1));
            }
            return;
        }
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                dp[i][j] = a.get(i).equals(b.get(j))
                        ? dp[i + 1][j + 1] + 1
                        : Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) {
                out.add(new Line(Kind.SAME, a.get(i), offset + i + 1, offset + j + 1));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                del.add(offset + i + 1);
                out.add(new Line(Kind.DELETE, a.get(i), offset + i + 1, 0));
                i++;
            } else {
                ins.add(offset + j + 1);
                out.add(new Line(Kind.INSERT, b.get(j), 0, offset + j + 1));
                j++;
            }
        }
        while (i < n) {
            del.add(offset + i + 1);
            out.add(new Line(Kind.DELETE, a.get(i), offset + i + 1, 0));
            i++;
        }
        while (j < m) {
            ins.add(offset + j + 1);
            out.add(new Line(Kind.INSERT, b.get(j), 0, offset + j + 1));
            j++;
        }
    }

    private static List<String> lines(String s) {
        String text = s == null ? "" : s.replace("\r\n", "\n");
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.asList(text.split("\n", -1)));
    }
}

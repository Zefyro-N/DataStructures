#include <stdio.h>
#include <string.h>
void get_next(char *pat, int next[]) {
    int len = strlen(pat);
    int i = 0, j = -1;
    next[0] = -1;
    while (i < len - 1) {
        if (j == -1 || pat[i] == pat[j]) { i++; j++; next[i] = j; }
        else { j = next[j]; }
    }
}
void kmp_search(char *text, char *pat) {
    int next[100];
    get_next(pat, next);
    int i = 0, j = 0;
    printf("--- KMP 匹配 ---\n主串: %s\n模式: %s\n", text, pat);
    while (i < strlen(text) && j < (int)strlen(pat)) {
        printf("比较: text[%d]='%c' 与 pat[%d]='%c'\n", i, text[i], j, pat[j]);
        if (j == -1 || text[i] == pat[j]) { i++; j++; }
        else { printf("  -> 失配! j 回退到 next[%d]=%d\n", j, next[j]); j = next[j]; }
    }
    if (j >= strlen(pat)) printf("匹配成功，起始位置: %d\n", i - j);
    else printf("匹配失败\n");
}
int main() { kmp_search("ababcabcacbab", "abcac"); return 0; }

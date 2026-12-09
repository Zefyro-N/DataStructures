#include <stdio.h>
#include <string.h>
void bracket_match(char *str) {
    char stack[100];
    int top = -1;
    printf("--- 开始括号匹配: %s ---\n", str);
    for (int i = 0; i < strlen(str); i++) {
        char c = str[i];
        printf("读取字符 '%c': ", c);
        if (c == '(' || c == '[' || c == '{') {
            stack[++top] = c;
            printf("入栈 -> 栈顶指针 top=%d, 内容: ", top);
        } else if (c == ')' || c == ']' || c == '}') {
            if (top == -1) { printf("栈空，匹配失败！\n"); return; }
            printf("出栈 '%c' -> ", stack[top--]);
        } else { continue; }
        for(int j = 0; j <= top; j++) printf("%c ", stack[j]);
        printf("\n");
    }
    if (top == -1) printf("匹配成功！\n"); else printf("匹配失败，栈未清空！\n");
}
int main() { bracket_match("{a+[b*(c-d)]}"); return 0; }

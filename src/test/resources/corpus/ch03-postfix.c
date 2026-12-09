#include <stdio.h>
#include <stdlib.h>
#include <ctype.h>
void eval_postfix() {
    char exp[] = "35*2+";
    int stack[10], top = -1;
    printf("--- 后缀表达式求值: %s ---\n", exp);
    for(int i=0; exp[i]; i++) {
        char c = exp[i];
        if(isdigit(c)) {
            stack[++top] = c - '0';
            printf("数字 %c 入栈, top=%d\n", c, top);
        } else {
            int b = stack[top--], a = stack[top--];
            int res = (c=='+') ? a+b : (c=='-') ? a-b : (c=='*') ? a*b : a/b;
            stack[++top] = res;
            printf("遇到 %c, 弹出 %d 和 %d, 计算 %d%c%d=%d 入栈\n", c, b, a, a, c, b, res);
        }
    }
    printf("最终结果: %d\n", stack[top]);
}
int main() { eval_postfix(); return 0; }

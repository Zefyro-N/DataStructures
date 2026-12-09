/*
 * getchar / putchar 演示：把输入逐个字符回显，并统计字符数。
 *
 * 这两行循环就是学生从书上抄来的写法：`while ((c = getchar()) != EOF)`。
 * 本工具里 getchar 真的从输入源取字符（预填/交互），耗尽返回 EOF，循环能正常结束。
 */
#include <stdio.h>

int main() {
    int c;
    int n = 0;
    printf("请输入一行字符：");
    while ((c = getchar()) != EOF) {
        if (c == '\n') {
            break;
        }
        putchar(c);
        n++;
    }
    printf("\n共读入 %d 个字符\n", n);
    return 0;
}

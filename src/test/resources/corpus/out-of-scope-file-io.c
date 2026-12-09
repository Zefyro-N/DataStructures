/*
 * 手写片段：文件 IO。本工具永久不支持文件读写（DESIGN §8），
 * 用来验证判定器给出的是「文件 IO 不在范围内」而
 * 不是「未知的标识符 'FILE'」或「缺少分号」。
 */
#include <stdio.h>

int main() {
    FILE *fp;
    int n = 0, x;

    fp = fopen("data.txt", "r");
    if (fp == NULL) {
        printf("打不开 data.txt\n");
        return 1;
    }
    while (fscanf(fp, "%d", &x) == 1) {
        n = n + x;
    }
    fclose(fp);
    printf("总和 = %d\n", n);
    return 0;
}

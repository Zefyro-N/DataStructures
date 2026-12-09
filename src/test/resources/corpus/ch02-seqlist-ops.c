#include <stdio.h>
void seq_list_ops() {
    int a[10] = {10, 20, 30, 40, 50}, n = 5;
    int pos = 2, val = 99;
    printf("--- 顺序表插入元素 %d 到位置 %d ---\n", val, pos);
    for (int i = n; i > pos; i--) {
        printf("  元素 %d 从位置 %d 移动到 %d\n", a[i-1], i-1, i);
        a[i] = a[i-1];
    }
    a[pos] = val; n++;
    printf("  插入完毕, 当前长度 %d\n", n);
    printf("--- 顺序表删除位置 %d 的元素 ---\n", pos);
    int del = a[pos];
    for (int i = pos; i < n - 1; i++) {
        printf("  元素 %d 从位置 %d 移动到 %d\n", a[i+1], i+1, i);
        a[i] = a[i+1];
    }
    n--;
    printf("  删除的元素为 %d, 当前长度 %d\n", del, n);
}
int main() { seq_list_ops(); return 0; }

#include <stdio.h>
void seq_search_sentinel() {
    int a[6] = {0, 5, 8, 12, 3, 9};
    int key = 12; a[0] = key;
    printf("--- 顺序查找带哨兵 (查找 %d) ---\n", key);
    int i = 5;
    while(a[i] != key) {
        printf("比较位置 %d: %d != %d\n", i, a[i], key);
        i--;
    }
    if(i == 0) printf("查找失败\n");
    else printf("查找成功，位置: %d\n", i);
}
int main() { seq_search_sentinel(); return 0; }

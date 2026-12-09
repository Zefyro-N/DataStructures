#include <stdio.h>
void select_sort() {
    int a[] = {5, 2, 8, 1, 9};
    int n = 5;
    printf("--- 简单选择排序 ---\n");
    for(int i=0; i<n-1; i++) {
        int min_idx = i;
        for(int j=i+1; j<n; j++) {
            if(a[j] < a[min_idx]) min_idx = j;
        }
        if(min_idx != i) {
            printf("第 %d 趟: 将最小值 %d (位置 %d) 与 %d 交换\n", i+1, a[min_idx], min_idx, a[i]);
            int t = a[i]; a[i] = a[min_idx]; a[min_idx] = t;
        } else {
            printf("第 %d 趟: 无需交换\n", i+1);
        }
    }
}
int main() { select_sort(); return 0; }

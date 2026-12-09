#include <stdio.h>
void bubble_sort_opt() {
    int a[] = {3, 1, 5, 2, 4};
    int n = 5, last_exchange = n - 1;
    printf("--- 优化冒泡排序 ---\n");
    for(int i=0; i<n-1; i++) {
        int flag = 0;
        for(int j=0; j<last_exchange; j++) {
            if(a[j] > a[j+1]) {
                int t = a[j]; a[j] = a[j+1]; a[j+1] = t;
                flag = j;
            }
        }
        last_exchange = flag;
        if(flag == 0) break;
        printf("第 %d 趟后，最后交换位置 %d\n", i+1, flag);
    }
}
int main() { bubble_sort_opt(); return 0; }

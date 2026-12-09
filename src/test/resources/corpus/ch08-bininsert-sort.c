#include <stdio.h>
void binary_insert_sort() {
    int a[] = {12, 15, 9, 20, 6};
    int n = 5;
    printf("--- 折半插入排序 ---\n");
    for(int i=1; i<n; i++) {
        int key = a[i];
        int low = 0, high = i - 1;
        while(low <= high) {
            int mid = (low + high) / 2;
            if(a[mid] > key) high = mid - 1;
            else low = mid + 1;
        }
        printf("元素 %d 插入位置: %d\n", key, low);
        for(int j=i-1; j>=low; j--) a[j+1] = a[j];
        a[low] = key;
    }
}
int main() { binary_insert_sort(); return 0; }

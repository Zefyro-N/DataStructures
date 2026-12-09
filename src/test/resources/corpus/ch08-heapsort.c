#include <stdio.h>
void swap(int *a, int *b) { int temp = *a; *a = *b; *b = temp; }
void heapify(int arr[], int n, int i) {
    int largest = i;
    int left = 2 * i + 1;
    int right = 2 * i + 2;
    if (left < n && arr[left] > arr[largest]) largest = left;
    if (right < n && arr[right] > arr[largest]) largest = right;
    if (largest != i) {
        printf("  节点 %d (值 %d) 与 节点 %d (值 %d) 交换\n", i, arr[i], largest, arr[largest]);
        swap(&arr[i], &arr[largest]);
        heapify(arr, n, largest);
    }
}
void heap_sort(int arr[], int n) {
    printf("--- 1. 建初始大顶堆 ---\n");
    for (int i = n / 2 - 1; i >= 0; i--) { printf("调整以节点 %d 为根的子树:\n", i); heapify(arr, n, i); }
    printf("\n--- 2. 排序过程 ---\n");
    for (int i = n - 1; i > 0; i--) {
        printf("将当前堆顶(最大值) %d 移到末尾 (位置 %d)\n", arr[0], i);
        swap(&arr[0], &arr[i]);
        heapify(arr, i, 0);
    }
}
int main() { int arr[] = {4, 10, 3, 5, 1}; heap_sort(arr, 5); return 0; }

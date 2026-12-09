#define N 15

// 堆调整（教材 10.4.4 节 HeapAdjust）：把 a[s..m] 调成以 s 为根的大顶堆
void HeapAdjust(int a[], int s, int m) {
    int rc = a[s];                        // 暂存根
    int j;
    for (j = 2 * s + 1; j <= m; j = j * 2 + 1) {    // 沿较大的孩子往下走
        if (j < m && a[j] < a[j + 1]) j++;          // j 指向较大的孩子
        if (rc >= a[j]) break;                      // 根已经比孩子大，停止
        a[s] = a[j];                                // 孩子上移
        s = j;
    }
    a[s] = rc;                                      // 根落到最终位置
}

// 堆排序：先建大顶堆，再逐个把堆顶换到末尾
void HeapSort(int a[], int n) {
    int i, t;
    for (i = n / 2 - 1; i >= 0; i--)      // 从最后一个非叶结点开始建堆
        HeapAdjust(a, i, n - 1);
    for (i = n - 1; i > 0; i--) {
        t = a[0];                          // 堆顶（当前最大）换到末尾
        a[0] = a[i];
        a[i] = t;
        HeapAdjust(a, 0, i - 1);           // 剩下的重新调堆
    }
}

void Demo() {
    // 演示用：15 个元素
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4,
                83, 12, 91, 6, 30};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    HeapSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

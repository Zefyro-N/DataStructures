#define N 10

// 简单选择排序（教材 10.4 节）：每轮从无序区里挑最小的，换到无序区第一个位置
void SelectSort(int a[], int n) {
    int i, j, k, t;
    for (i = 0; i < n - 1; i++) {
        k = i;                           // k 记最小值的下标
        for (j = i + 1; j < n; j++)
            if (a[j] < a[k]) k = j;
        if (k != i) {                    // 换到 i 位置，a[i] 从此就位
            t = a[i];
            a[i] = a[k];
            a[k] = t;
        }
    }
}

void Demo() {
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    SelectSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

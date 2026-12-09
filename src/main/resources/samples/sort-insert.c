#define N 10

// 直接插入排序（教材 10.2 节）：把 a[i] 插进前面已经排好的有序区
void InsertSort(int a[], int n) {
    int i, j, t;
    for (i = 1; i < n; i++) {
        if (a[i] < a[i - 1]) {           // 比前一个小才需要挪
            t = a[i];                    // 暂存待插入的元素
            for (j = i - 1; j >= 0 && a[j] > t; j--)
                a[j + 1] = a[j];         // 比它大的都后移一格
            a[j + 1] = t;                // 空出来的位置放进去
        }
    }
}

void Demo() {
    // 演示用；教材 10.2 节的经典例子
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    InsertSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

#define N 10

// 折半插入排序（教材 10.2 节）：有序区里用折半查找定位，再整体后移
void BInsertSort(int a[], int n) {
    int i, j, low, high, mid, t;
    for (i = 1; i < n; i++) {
        t = a[i];
        low = 0;
        high = i - 1;
        while (low <= high) {                 // 折半找插入位置
            mid = (low + high) / 2;
            if (a[mid] > t) high = mid - 1;
            else low = mid + 1;
        }
        for (j = i - 1; j >= high + 1; j--)
            a[j + 1] = a[j];                  // 位置 high+1 空出来
        a[high + 1] = t;
    }
}

void Demo() {
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    BInsertSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

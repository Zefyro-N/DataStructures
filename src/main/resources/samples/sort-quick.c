#define N 32

// 快速排序（教材 10.4 节，挖坑填数 + 分治）：
// 取 a[low] 作枢轴，先从右往左找比它小的填到左边，再从左往右找比它大的填到右边
int Partition(int a[], int low, int high) {
    int pivot = a[low];                  // 枢轴（挖出一个坑在 low）
    while (low < high) {
        while (low < high && a[high] >= pivot) high--;
        a[low] = a[high];                // 右边的坑填到左边
        while (low < high && a[low] <= pivot) low++;
        a[high] = a[low];                // 左边的坑填到右边
    }
    a[low] = pivot;                      // 枢轴落位：左边都不大于它，右边都不小于它
    return low;
}

void QuickSort(int a[], int low, int high) {
    if (low < high) {
        int pivotpos = Partition(a, low, high);
        QuickSort(a, low, pivotpos - 1);       // 排左半
        QuickSort(a, pivotpos + 1, high);      // 排右半
    }
}

void Demo() {
    // 演示用：24 个"基本有序但最小的在末尾"的数据。
    // 取首元素当枢轴时这会退化成最坏情况（O(n²)、递归深度 32），正好用来观察调用栈
    int a[N] = {2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17,
                18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 1};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    QuickSort(a, 0, N - 1);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

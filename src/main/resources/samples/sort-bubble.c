#define N 10

// 冒泡排序（教材 10.3 节）：一轮下来最大的沉到末尾，下一轮少比一个
void BubbleSort(int a[], int n) {
    int i, j, t, swapped;
    for (i = 0; i < n - 1; i++) {
        swapped = 0;
        for (j = 0; j < n - 1 - i; j++) {
            if (a[j] > a[j + 1]) {           // 逆序就交换
                t = a[j];
                a[j] = a[j + 1];
                a[j + 1] = t;
                swapped = 1;
            }
        }
        if (swapped == 0) break;             // 一整轮没换过：已经有序
    }
}

void Demo() {
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    BubbleSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

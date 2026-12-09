#define N 10

// 归并（教材 10.5 节 Merge）：把有序的 SR[i..m] 与 SR[m+1..n] 并成有序的 TR[i..n]
void Merge(int SR[], int TR[], int i, int m, int n) {
    int j, k;
    for (j = m + 1, k = i; i <= m && j <= n; ++k) {
        if (SR[i] <= SR[j]) TR[k] = SR[i++];     // 相等时取左边：归并是稳定的
        else TR[k] = SR[j++];
    }
    while (i <= m) TR[k++] = SR[i++];            // 左半剩下的一并抄过去
    while (j <= n) TR[k++] = SR[j++];            // 右半剩下的一并抄过去
}

// 递归归并（教材 10.5 节的 MSort）：把 a[s..t] 排好放进 b[s..t]
// 每层临时开一块 scratch，先把左右两半排进 scratch 的两段，再并进 b —— 读写永远是两块不同的数组
void MSort(int a[], int b[], int s, int t) {
    if (s == t) {
        b[s] = a[s];                             // 只剩一个元素，直接抄
        return;
    }
    int m = (s + t) / 2;
    int scratch[N];
    MSort(a, scratch, s, m);                     // 左半排好 → scratch[s..m]
    MSort(a, scratch, m + 1, t);                 // 右半排好 → scratch[m+1..t]
    Merge(scratch, b, s, m, t);                  // 两段并进 b
}

void MergeSort(int a[], int n) {
    int b[N];
    MSort(a, b, 0, n - 1);
    int i;
    for (i = 0; i < n; i++) a[i] = b[i];         // 结果抄回原数组
}

void Demo() {
    int a[N] = {49, 38, 65, 97, 76, 13, 27, 49, 55, 4};
    int i;
    printf("排序前: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
    MergeSort(a, N);
    printf("排序后: ");
    for (i = 0; i < N; i++) printf("%d ", a[i]);
    printf("\n");
}

// 对称矩阵只存下三角：k = i(i-1)/2 + j
int GetValue(int i, int j) {
    ElemType sa[10];                     // sa[0] 不用，下标从 1 起
    int t;
    for (t = 1; t <= 10; t++) sa[t - 1] = t;
    if (i >= j)                          // 下三角：直接查表
        return sa[i * (i - 1) / 2 + j - 1];
    else                                 // 上三角：利用对称性
        return sa[j * (j - 1) / 2 + i - 1];
}
void Demo() {
    printf("a[3][2] = %d, a[2][3] = %d\n", GetValue(3, 2), GetValue(2, 3));
}

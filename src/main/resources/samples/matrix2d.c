// 二维数组在 C 里按"行主序"连续存放
// LOC(a[i][j]) = LOC(a[0][0]) + (i * N + j) * sizeof(int)
void Demo(int i, int j) {
    int a[3][4];
    int r, c, k = 0;
    for (r = 0; r < 3; r++)
        for (c = 0; c < 4; c++) { a[r][c] = k; k++; }
    k = i * 4 + j;                       // 线性下标
    printf("a[%d][%d] = %d, k = %d\n", i, j, a[i][j], k);
}

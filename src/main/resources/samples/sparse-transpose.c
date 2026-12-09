#define MAXSIZE 20
typedef struct {
    int      i, j;    // 非零元素的行下标、列下标
    ElemType e;       // 非零元素的值
} Triple;

typedef struct {
    Triple data[MAXSIZE];   // 非零元三元组表，data[0] 未用
    int mu, nu, tu;         // 矩阵的行数、列数、非零元个数
} TSMatrix;

// 快速转置：先统计每列的非零元个数，再直接算出每列在三元组表里的起点
// 教材 4.3 节，T 的行列数互换、i/j 互换、仍按行优先存放
void FastTransposeSMatrix(TSMatrix M, TSMatrix &T) {
    T.mu = M.nu; T.nu = M.mu; T.tu = M.tu;      // 行列互换
    int col, t, p, q;
    int num[21], cpot[21];                      // 辅助数组：每列非零元个数 / 每列首个非零元的存放位置
    if (T.tu != 0) {
        for (col = 1; col <= M.nu; ++col) num[col] = 0;
        for (t = 1; t <= M.tu; ++t) ++num[M.data[t].j];      // ① 求 M 中每一列含非零元的个数
        cpot[1] = 1;
        for (col = 2; col <= M.nu; ++col) cpot[col] = cpot[col - 1] + num[col - 1];
        for (p = 1; p <= M.tu; ++p) {           // ② 依次扫描 M 的三元组
            col = M.data[p].j;
            q = cpot[col];
            T.data[q].i = M.data[p].j;          // 行 = 原列
            T.data[q].j = M.data[p].i;          // 列 = 原行
            T.data[q].e = M.data[p].e;
            ++cpot[col];                        // 该列下一个非零元的存放位置
        }
    }
}

void TransposeDemo() {
    TSMatrix M, T;
    M.mu = 4; M.nu = 5; M.tu = 4;
    // 演示用；教材为三元组由 CreateSMatrix 从输入读入
    M.data[1].i = 1; M.data[1].j = 2; M.data[1].e = 3;
    M.data[2].i = 2; M.data[2].j = 4; M.data[2].e = 5;
    M.data[3].i = 3; M.data[3].j = 1; M.data[3].e = 6;
    M.data[4].i = 4; M.data[4].j = 3; M.data[4].e = 7;
    printf("转置前 M(%d x %d, tu=%d): ", M.mu, M.nu, M.tu);
    int t;
    for (t = 1; t <= M.tu; ++t)
        printf("(%d,%d,%d) ", M.data[t].i, M.data[t].j, M.data[t].e);
    printf("\n");
    FastTransposeSMatrix(M, T);
    printf("转置后 T(%d x %d, tu=%d): ", T.mu, T.nu, T.tu);
    for (t = 1; t <= T.tu; ++t)
        printf("(%d,%d,%d) ", T.data[t].i, T.data[t].j, T.data[t].e);
    printf("\n");
}

#define MAXSIZE 20
typedef struct {
    int      i, j;    // 非零元素的行下标、列下标
    ElemType e;       // 非零元素的值
} Triple;

typedef struct {
    Triple data[MAXSIZE];
    int mu, nu, tu;
} TSMatrix;

// 把三元组逐个填回矩阵（稀疏矩阵失去随机存取）
void Demo() {
    TSMatrix T;
    T.mu = 4; T.nu = 5; T.tu = 3;
    T.data[0].i = 1; T.data[0].j = 2; T.data[0].e = 3;
    T.data[1].i = 2; T.data[1].j = 4; T.data[1].e = 5;
    T.data[2].i = 4; T.data[2].j = 1; T.data[2].e = 7;
    int t;
    for (t = 0; t < T.tu; t++)
        printf("(%d,%d)=%d ", T.data[t].i, T.data[t].j, T.data[t].e);
    printf("\n");
}

#define MAXSIZE 8            // 演示用；教材中为 100
typedef struct {
    ElemType elem[MAXSIZE];   // 一整块连续空间
    int      length;          // 当前表长
} SqList;

// 在第 i 个位置插入 e（1 ≤ i ≤ n+1）
Status ListInsert(SqList &L, int i, ElemType e) {
    if (i < 1 || i > L.length + 1) return ERROR;  // i 非法
    if (L.length >= MAXSIZE) return OVERFLOW;     // 表已满
    for (int j = L.length - 1; j >= i - 1; j--)
        L.elem[j + 1] = L.elem[j];      // 元素后移一格
    L.elem[i - 1] = e;                            // 空位填入 e
    L.length++;                                   // 表长加 1
    return OK;
}

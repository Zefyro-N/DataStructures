typedef struct {
    ElemType elem[MAXSIZE];   // 一整块连续空间
    int      length;          // 当前表长
} SqList;

// 删除第 i 个元素，用 e 返回它的值
Status ListDelete(SqList &L, int i, ElemType &e) {
    if (i < 1 || i > L.length) return ERROR;      // i 非法
    e = L.elem[i - 1];                 // 先保存被删元素
    for (int j = i; j <= L.length - 1; j++)
        L.elem[j - 1] = L.elem[j];      // 元素前移一格
    L.length--;                                   // 表长减 1
    return OK;
}

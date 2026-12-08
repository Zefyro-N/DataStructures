typedef struct {
    ElemType *base;   // 栈底指针，指向连续空间起点
    ElemType *top;    // 栈顶指针，指向"栈顶元素的下一个"
    int       stacksize;
} SqStack;

Status Push(SqStack &S, ElemType e) {
    if (S.top - S.base >= S.stacksize) return OVERFLOW;
    *S.top = e;                          // 先存入
    S.top++;                             // 再让 top 上移一格
    return OK;
}

Status Pop(SqStack &S, ElemType &e) {
    if (S.top == S.base) return ERROR;
    S.top--;                             // 先让 top 下移
    e = *S.top;                          // 再取值
    return OK;
}

// 演示：连入两个元素，再弹出一个
void StackDemo(SqStack &S) {
    Push(S, 'x');
    Push(S, 'y');
    ElemType e = 0;
    Pop(S, e);
    printf("pop = %c, top - base = %d\n", (char) e, (int) (S.top - S.base));
}

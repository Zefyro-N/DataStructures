typedef struct LNode {
    ElemType      data;   // 数据域
    struct LNode *next;   // 指针域：存放"下一个结点的地址"
} LNode, *LinkList;

// 尾插法建表：每个新结点都接在表尾
void CreateList_T(LinkList &L, int n) {
    LNode *r = L;                       // r 始终指向表尾
    for (int i = 1; i <= n; i++) {
        LNode *s = (LNode *)malloc(sizeof(LNode));   // 申请空间
        s->data = i;                    // 这里用 1..n 当数据
        s->next = 0;
        r->next = s;                    // 挂到表尾
        r = s;                          // r 后移
    }
}

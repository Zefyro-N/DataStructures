typedef struct LNode {
    ElemType      data;   // 数据域
    struct LNode *next;   // 指针域
} LNode, *LinkList;

// 头插法建表：每个新结点都插在头结点之后（得到的序列与输入相反）
void CreateList_H(LinkList &L, int n) {
    for (int i = 1; i <= n; i++) {
        LNode *p = (LNode *)malloc(sizeof(LNode));   // 生成新结点
        p->data = i;                                 // 演示用；教材为 scanf(&p->data)
        p->next = L->next;                           // ① 新结点指向原首元结点
        L->next = p;                                 // ② 头结点指向新结点
    }
}

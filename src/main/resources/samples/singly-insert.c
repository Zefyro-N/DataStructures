typedef struct LNode {
    ElemType      data;
    struct LNode *next;
} LNode, *LinkList;

// 在第 i 个位置之前插入元素 e（带头结点）
Status ListInsert(LinkList &L, int i, ElemType e) {
    LNode *p = L; int j = 0;
    while (p && j < i - 1) { p = p->next; j++; }  // 走到第 i-1 个结点
    if (!p || j > i - 1) return ERROR;
    LNode *s = (LNode *)malloc(sizeof(LNode));
    s->data = e;
    s->next = p->next;                  // 先把 s 的后继接上
    p->next = s;                        // 再让 p 指向 s
    return OK;
}

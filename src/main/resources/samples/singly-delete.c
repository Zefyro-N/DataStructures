typedef struct LNode {
    ElemType      data;
    struct LNode *next;
} LNode, *LinkList;

// 删除第 i 个结点，并用 e 返回其值
Status ListDelete(LinkList &L, int i, ElemType &e) {
    LNode *p = L; int j = 0;
    while (p->next && j < i - 1) { p = p->next; ++j; }
    if (!(p->next) || j > i - 1) return ERROR;
    LNode *q = p->next;                 // q 指向被删结点
    p->next = q->next;                  // 越过 q，把链重新接上
    e = q->data;
    free(q);                            // 释放这块空间
    return OK;
}

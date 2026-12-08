typedef struct DuLNode {
    ElemType         data;
    struct DuLNode  *prior;
    struct DuLNode  *next;
} DuLNode, *DuLinkList;

// 在 p 所指结点之后插入 s（教材的四个指针改动）
Status InsertAfter(DuLinkList &L, int i, ElemType e) {
    DuLNode *p = L; int j = 0;
    while (p && j < i) { p = p->next; j++; }     // 走到第 i 个结点
    if (!p) return ERROR;
    DuLNode *s = (DuLNode *)malloc(sizeof(DuLNode));
    s->data = e;
    s->prior = p;                       // ①
    s->next  = p->next;                 // ②
    if (p->next) p->next->prior = s;    // ③
    p->next  = s;                       // ④
    return OK;
}

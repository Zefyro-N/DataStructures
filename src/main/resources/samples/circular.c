typedef struct LNode {
    ElemType      data;
    struct LNode *next;
} LNode, *LinkList;

// 循环链表：尾结点的 next 指回头结点
void BuildCircle(LinkList &L) {
    LNode *p = L;
    while (p->next) p = p->next;        // 找尾结点
    p->next = L;                        // 尾 -> 头，成环
    // 遍历：终止条件不再是 p != 0，而是 p != L
    LNode *q = L->next; int cnt = 0;
    while (q != L) { cnt++; q = q->next; }
    printf("cycle length = %d\n", cnt);
}

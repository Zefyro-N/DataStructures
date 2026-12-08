typedef struct TriTNode {
    ElemType           data;
    struct TriTNode   *lchild;
    struct TriTNode   *rchild;
    struct TriTNode   *parent;   // 三叉链表：多一个双亲域
} TriTNode, *TriTree;

// 求双亲：三叉链表 O(1)，二叉链表要 O(n)
void FindParent(TriTree T, int x) {
    TriTree p = T;
    if (p->lchild) if (p->lchild->data == x) {
        printf("%c 的双亲是 %c\n", (char) x, (char) p->data); return;
    }
    if (p->rchild) if (p->rchild->data == x) {
        printf("%c 的双亲是 %c\n", (char) x, (char) p->data); return;
    }
    if (p->lchild) FindParent(p->lchild, x);
    if (p->rchild) FindParent(p->rchild, x);
}

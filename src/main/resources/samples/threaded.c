typedef struct BiThrNode {
    ElemType            data;
    struct BiThrNode   *lchild;
    struct BiThrNode   *rchild;
    int                 ltag;   // 0: 指向孩子  1: 指向前驱线索
    int                 rtag;   // 0: 指向孩子  1: 指向后继线索
} BiThrNode, *BiThrTree;

BiThrNode *pre = 0;

// 中序线索化：把空指针域改造成线索
void InThreading(BiThrTree p) {
    if (p) {
        InThreading(p->lchild);
        if (!p->lchild) { p->ltag = 1; p->lchild = pre; }
        if (pre && !pre->rchild) { pre->rtag = 1; pre->rchild = p; }
        pre = p;
        InThreading(p->rchild);
    }
}

void ThreadDemo(BiThrTree T) {
    InThreading(T);
    printf("threaded, pre = %c\n", (char) pre->data);
}

typedef struct BiTNode {
    ElemType          data;    // 数据域
    struct BiTNode   *lchild;  // 指向左孩子
    struct BiTNode   *rchild;  // 指向右孩子
} BiTNode, *BiTree;

// 层序遍历：用一个数组当队列，一层一层访问
void LevelOrder(BiTree T) {
    BiTree q[20];
    int front = 0, rear = 0;
    if (T) { q[rear] = T; rear++; }
    while (front < rear) {
        BiTree p = q[front]; front++;
        printf("%c ", (char) p->data);
        if (p->lchild) { q[rear] = p->lchild; rear++; }
        if (p->rchild) { q[rear] = p->rchild; rear++; }
    }
    printf("\n");
}

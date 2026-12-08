typedef struct BiTNode {
    ElemType          data;    // 数据域
    struct BiTNode   *lchild;  // 指向左孩子
    struct BiTNode   *rchild;  // 指向右孩子
} BiTNode, *BiTree;

// 中序遍历：左 → 根 → 右
void InOrder(BiTree T) {
    if (T) {
        InOrder(T->lchild);
        printf("%c ", (char) T->data);
        InOrder(T->rchild);
    }
}

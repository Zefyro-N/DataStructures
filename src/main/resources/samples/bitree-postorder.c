typedef struct BiTNode {
    ElemType          data;    // 数据域
    struct BiTNode   *lchild;  // 指向左孩子
    struct BiTNode   *rchild;  // 指向右孩子
} BiTNode, *BiTree;

// 后序遍历：左 → 右 → 根
void PostOrder(BiTree T) {
    if (T) {
        PostOrder(T->lchild);
        PostOrder(T->rchild);
        printf("%c ", (char) T->data);
    }
}

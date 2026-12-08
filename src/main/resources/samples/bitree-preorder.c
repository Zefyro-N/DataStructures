typedef struct BiTNode {
    ElemType          data;    // 数据域
    struct BiTNode   *lchild;  // 指向左孩子
    struct BiTNode   *rchild;  // 指向右孩子
} BiTNode, *BiTree;

// 先序遍历：根 → 左 → 右
void PreOrder(BiTree T) {
    if (T) {
        printf("%c ", (char) T->data);       // 访问根结点
        PreOrder(T->lchild);                 // 递归左子树
        PreOrder(T->rchild);                 // 递归右子树
    }
}

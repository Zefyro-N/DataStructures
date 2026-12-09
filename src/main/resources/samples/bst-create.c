typedef struct BSTNode {
    ElemType          data;     // 关键字
    struct BSTNode   *lchild;   // 左孩子（小于）
    struct BSTNode   *rchild;   // 右孩子（大于）
} BSTNode, *BSTree;

// 二叉排序树插入（教材 9.1 节）：从根往下比，比它小往左、大往右，走到空处挂上
void InsertBST(BSTree &T, ElemType e) {
    if (T == 0) {                                   // 走到空：新结点就插在这里
        T = (BSTNode *)malloc(sizeof(BSTNode));
        T->data = e;
        T->lchild = 0;
        T->rchild = 0;
    } else if (e < T->data) {
        InsertBST(T->lchild, e);                    // 比根小 → 插左子树
    } else if (e > T->data) {
        InsertBST(T->rchild, e);                    // 比根大 → 插右子树
    }                                               // 相等则不插（集合里没有重复关键字）
}

// 建树：逐个插入（演示用；教材为由输入序列逐个读取）
void CreateBST(BSTree &T) {
    int keys[7];
    keys[0] = 45; keys[1] = 24; keys[2] = 53; keys[3] = 12;
    keys[4] = 37; keys[5] = 93; keys[6] = 24;    // 最后一个 24 是重复关键字，不会插入
    int i;
    T = 0;
    for (i = 0; i < 7; i++) {
        printf("插入 %d\n", keys[i]);
        InsertBST(T, keys[i]);
    }
}

void BSTDemo() {
    BSTree T = 0;
    CreateBST(T);
    printf("建树完成，根 = %d\n", T->data);
}

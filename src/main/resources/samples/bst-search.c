typedef struct BSTNode {
    ElemType          data;
    struct BSTNode   *lchild;
    struct BSTNode   *rchild;
} BSTNode, *BSTree;

int compareCount = 0;      // 比较次数（演示用，方便看出"折半"的效果）

// 二叉排序树查找（教材 9.1 节）：非递归写法，命中返回结点指针，未命中返回空
BSTree SearchBST(BSTree T, ElemType key) {
    while (T != 0) {
        compareCount++;
        if (key == T->data) return T;           // 命中
        else if (key < T->data) T = T->lchild;  // 往左找
        else T = T->rchild;                     // 往右找
    }
    return 0;                                   // 走到空指针：没找到
}

void InsertBST(BSTree &T, ElemType e) {
    if (T == 0) {
        T = (BSTNode *)malloc(sizeof(BSTNode));
        T->data = e; T->lchild = 0; T->rchild = 0;
    } else if (e < T->data) InsertBST(T->lchild, e);
    else if (e > T->data) InsertBST(T->rchild, e);
}

void SearchDemo() {
    BSTree T = 0;
    int keys[7];
    keys[0] = 45; keys[1] = 24; keys[2] = 53; keys[3] = 12;
    keys[4] = 37; keys[5] = 93; keys[6] = 61;
    int i;
    for (i = 0; i < 7; i++) InsertBST(T, keys[i]);

    BSTree p = SearchBST(T, 37);               // 命中
    if (p != 0) printf("找到 %d，比较 %d 次\n", p->data, compareCount);
    else printf("没找到 37\n");

    compareCount = 0;
    p = SearchBST(T, 50);                      // 未命中：会一路走到空指针
    if (p != 0) printf("找到 %d\n", p->data);
    else printf("没找到 50，比较 %d 次（走到空指针）\n", compareCount);
}

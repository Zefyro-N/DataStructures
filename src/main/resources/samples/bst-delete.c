typedef struct BSTNode {
    ElemType          data;
    struct BSTNode   *lchild;
    struct BSTNode   *rchild;
} BSTNode, *BSTree;

void InsertBST(BSTree &T, ElemType e) {
    if (T == 0) {
        T = (BSTNode *)malloc(sizeof(BSTNode));
        T->data = e; T->lchild = 0; T->rchild = 0;
    } else if (e < T->data) InsertBST(T->lchild, e);
    else if (e > T->data) InsertBST(T->rchild, e);
}

// 中序遍历（用来验证删除之后仍然是合法的二叉排序树：中序必须递增）
void InOrder(BSTree T) {
    if (T != 0) {
        InOrder(T->lchild);
        printf("%d ", T->data);
        InOrder(T->rchild);
    }
}

// 删除以 p 为根的子树里的结点 s，并用 s 的前驱顶替它（教材 9.2 节 Delete 的第二种情形）
void Delete(BSTree &p) {
    if (p->rchild == 0) {            // 右子树空：直接用左孩子顶替
        BSTNode *q = p;
        p = p->lchild;
        free(q);
    } else if (p->lchild == 0) {     // 左子树空：直接用右孩子顶替
        BSTNode *q = p;
        p = p->rchild;
        free(q);
    } else {                         // 左右都不空：找左子树里最大的（前驱）替换
        BSTNode *q = p;
        BSTNode *s = p->lchild;
        while (s->rchild != 0) {     // 一路向右，找到前驱
            q = s;
            s = s->rchild;
        }
        p->data = s->data;           // 前驱的值搬到被删结点上
        if (q != p) q->rchild = s->lchild;
        else q->lchild = s->lchild;
        free(s);
    }
}

// 删除关键字为 key 的结点；返回 1 表示删掉了
int DeleteBST(BSTree &T, ElemType key) {
    if (T == 0) return 0;                        // 没这个关键字
    else {
        if (key == T->data) { Delete(T); return 1; }
        else if (key < T->data) return DeleteBST(T->lchild, key);
        else return DeleteBST(T->rchild, key);
    }
}

void DeleteDemo() {
    BSTree T = 0;
    int keys[7];
    keys[0] = 45; keys[1] = 24; keys[2] = 53; keys[3] = 12;
    keys[4] = 37; keys[5] = 93; keys[6] = 61;
    int i;
    for (i = 0; i < 7; i++) InsertBST(T, keys[i]);
    printf("原树中序: "); InOrder(T); printf("\n");

    DeleteBST(T, 12);                 // ① 叶子结点
    printf("删 12（叶子）后: "); InOrder(T); printf("\n");

    DeleteBST(T, 24);                 // ② 只有一个孩子（只剩右孩子 37）
    printf("删 24（单孩子）后: "); InOrder(T); printf("\n");

    DeleteBST(T, 45);                 // ③ 两个孩子（用前驱 37 顶替）
    printf("删 45（双孩子）后: "); InOrder(T); printf("\n");
}

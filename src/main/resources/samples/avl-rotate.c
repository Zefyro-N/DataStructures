#define LH 1          // 左高
#define EH 0          // 等高
#define RH -1         // 右高

typedef struct AVLNode {
    ElemType           data;
    int                bf;       // 平衡因子 = 左子高 - 右子高
    struct AVLNode    *lchild;
    struct AVLNode    *rchild;
} AVLNode, *AVLTree;

// 右旋（LL）：以 p 为轴，左孩子提上来
void R_Rotate(AVLTree &p) {
    AVLTree lc = p->lchild;
    p->lchild = lc->rchild;
    lc->rchild = p;
    p = lc;
}

// 左旋（RR）：以 p 为轴，右孩子提上来
void L_Rotate(AVLTree &p) {
    AVLTree rc = p->rchild;
    p->rchild = rc->lchild;
    rc->lchild = p;
    p = rc;
}

// 先左后右（LR）
void LeftBalance_LR(AVLTree &T) {
    AVLTree lc = T->lchild;
    L_Rotate(lc);
    T->lchild = lc;
    R_Rotate(T);
    T->bf = 0; T->lchild->bf = 0;
}

// 先右后左（RL）
void RightBalance_RL(AVLTree &T) {
    AVLTree rc = T->rchild;
    R_Rotate(rc);
    T->rchild = rc;
    L_Rotate(T);
    T->bf = 0; T->rchild->bf = 0;
}

// 求树高
int Height(AVLTree T) {
    if (T == 0) return 0;
    int l = Height(T->lchild);
    int r = Height(T->rchild);
    return (l > r ? l : r) + 1;
}

void InOrder(AVLTree T) {
    if (T != 0) { InOrder(T->lchild); printf("%d ", T->data); InOrder(T->rchild); }
}

void RotateDemo() {
    // ① LL：插 30 之后 30 的左孩子的左孩子过高 → 右旋
    AVLTree a = 0, b = 0, c = 0;
    a = (AVLNode *)malloc(sizeof(AVLNode)); a->data = 30; a->bf = 0; a->lchild = 0; a->rchild = 0;
    b = (AVLNode *)malloc(sizeof(AVLNode)); b->data = 20; b->bf = 1; b->lchild = 0; b->rchild = 0;
    c = (AVLNode *)malloc(sizeof(AVLNode)); c->data = 10; c->bf = 0; c->lchild = 0; c->rchild = 0;
    a->lchild = b; b->lchild = c;                 // 30 ← 20 ← 10
    printf("LL 旋转前: "); InOrder(a); printf(" 高=%d\n", Height(a));
    R_Rotate(a);                                  // 右旋：20 变成根
    printf("LL 旋转后: "); InOrder(a); printf(" 高=%d 根=%d\n", Height(a), a->data);

    // ② RR：与 LL 对称
    AVLTree r = 0, s = 0, t = 0;
    r = (AVLNode *)malloc(sizeof(AVLNode)); r->data = 10; r->bf = 0; r->lchild = 0; r->rchild = 0;
    s = (AVLNode *)malloc(sizeof(AVLNode)); s->data = 20; s->bf = 0; s->lchild = 0; s->rchild = 0;
    t = (AVLNode *)malloc(sizeof(AVLNode)); t->data = 30; t->bf = 0; t->lchild = 0; t->rchild = 0;
    r->rchild = s; s->rchild = t;                 // 10 → 20 → 30
    printf("RR 旋转前: "); InOrder(r); printf(" 高=%d\n", Height(r));
    L_Rotate(r);                                  // 左旋：20 变成根
    printf("RR 旋转后: "); InOrder(r); printf(" 高=%d 根=%d\n", Height(r), r->data);

    // ③ LR：先对左孩子左旋，再对自己右旋
    AVLTree p = 0, q = 0, w = 0;
    p = (AVLNode *)malloc(sizeof(AVLNode)); p->data = 30; p->bf = 0; p->lchild = 0; p->rchild = 0;
    q = (AVLNode *)malloc(sizeof(AVLNode)); q->data = 10; q->bf = 0; q->lchild = 0; q->rchild = 0;
    w = (AVLNode *)malloc(sizeof(AVLNode)); w->data = 20; w->bf = 0; w->lchild = 0; w->rchild = 0;
    p->lchild = q; q->rchild = w;                 // 30 ← 10 → 20
    printf("LR 旋转前: "); InOrder(p); printf(" 高=%d\n", Height(p));
    LeftBalance_LR(p);                            // 先左旋左孩子，再右旋自己
    printf("LR 旋转后: "); InOrder(p); printf(" 高=%d 根=%d 左=%d 右=%d\n",
           Height(p), p->data, p->lchild->data, p->rchild->data);

    // ④ RL：先对右孩子右旋，再对自己左旋
    AVLTree u = 0, v = 0, x = 0;
    u = (AVLNode *)malloc(sizeof(AVLNode)); u->data = 10; u->bf = 0; u->lchild = 0; u->rchild = 0;
    v = (AVLNode *)malloc(sizeof(AVLNode)); v->data = 30; v->bf = 0; v->lchild = 0; v->rchild = 0;
    x = (AVLNode *)malloc(sizeof(AVLNode)); x->data = 20; x->bf = 0; x->lchild = 0; x->rchild = 0;
    u->rchild = v; v->lchild = x;                 // 10 → 30 ← 20
    printf("RL 旋转前: "); InOrder(u); printf(" 高=%d\n", Height(u));
    RightBalance_RL(u);                           // 先右旋右孩子，再左旋自己
    printf("RL 旋转后: "); InOrder(u); printf(" 高=%d 根=%d 左=%d 右=%d\n",
           Height(u), u->data, u->lchild->data, u->rchild->data);
}

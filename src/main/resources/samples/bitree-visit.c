typedef struct BiTNode {
    ElemType          data;    // 数据域
    struct BiTNode   *lchild;  // 指向左孩子
    struct BiTNode   *rchild;  // 指向右孩子
} BiTNode, *BiTree;

// 访问函数：由调用者提供，这里是"打印一个元素"
Status PrintElement(ElemType e) {
    printf("%c ", (char) e);
    return OK;
}

// 先序遍历（教材 6.3 节写法）：visit 是函数指针形参，
// 只有 visit 返回真才继续遍历左右子树（&& 短路，所以失败时会提前收工）
Status PreOrderTraverse(BiTree T, Status (*visit)(ElemType e)) {
    if (T) {
        if (visit(T->data))
            if (PreOrderTraverse(T->lchild, visit))
                if (PreOrderTraverse(T->rchild, visit)) return OK;
        return ERROR;
    } else return OK;
}

void VisitDemo(BiTree T) {
    PreOrderTraverse(T, PrintElement);   // 实参是函数名，不是调用，也不是返回值
    printf("\n");
}

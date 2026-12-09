/*
 * legacy 网页版的单链表示例（取自 legacy/js/modules/linear.js 的 NL_CODE），
 * 原样保留 C++ 的 new/delete —— 用来验证三档判定能把「只差 new/delete」判成②档，
 * 而不是误判成"未知的声明"或"C++ 代码，超出范围"。
 */
typedef struct LNode {
    ElemType      data;
    int           next;
} LNode, *LinkList;

// 在第 i 个位置之前插入元素 e（带头结点）
Status ListInsert(LinkList &L, int i, ElemType e) {
    LNode *p = L;
    int j = 0;
    while (p && j < i - 1) {
        p = p->next;
        j++;
    }
    if (!p || j > i - 1) return ERROR;
    LNode *s = new LNode;      // 申请空间，地址由系统定
    s->data = e;
    s->next = p->next;         // ① 先把 s 的后继接上
    p->next = s;               // ② 再让 p 指向 s
    return OK;
}

// 删除第 i 个结点，并用 e 返回其值
Status ListDelete(LinkList &L, int i, ElemType &e) {
    LNode *p = L;
    int j = 0;
    while (p->next && j < i - 1) {
        p = p->next;
        ++j;
    }
    if (!(p->next) || j > i - 1) return ERROR;
    LNode *q = p->next;
    p->next = q->next;
    e = q->data;
    delete q;                  // 释放这块空间
    return OK;
}

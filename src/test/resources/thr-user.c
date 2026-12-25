#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef char ElemType;

typedef struct BiThrNode {
    ElemType            data;
    struct BiThrNode   *lchild;
    struct BiThrNode   *rchild;
    int                 ltag;   /* 0: 指向孩子  1: 指向前驱线索 */
    int                 rtag;   /* 0: 指向孩子  1: 指向后继线索 */
    int                 id;
} BiThrNode, *BiThrTree;

BiThrNode *pre = NULL;
int nodeCnt = 0;
int preIdx  = 0;

/* ==================== 建树 ==================== */

BiThrNode *newNode(char c)
{
    BiThrNode *p;
    p = (BiThrNode*)malloc(sizeof(BiThrNode));
    p->data   = c;
    p->lchild = NULL;
    p->rchild = NULL;
    p->ltag   = 0;
    p->rtag   = 0;
    p->id     = ++nodeCnt;
    return p;
}

/* 修复点：把变量声明提前，符合 C89 规范 */
BiThrTree CreateByPreStr(const char *s)
{
    char       ch;
    BiThrTree  p;

    ch = s[preIdx++];
    if (ch == '#' || ch == '\0')
        return NULL;

    p = newNode(ch);
    p->lchild = CreateByPreStr(s);
    p->rchild = CreateByPreStr(s);
    return p;
}

/* ==================== 线索化前: 递归遍历验证 ==================== */

void ShowPreOrder(BiThrTree T)
{
    if (T) {
        printf("%c", T->data);
        ShowPreOrder(T->lchild);
        ShowPreOrder(T->rchild);
    } else {
        printf("#");
    }
}

void ShowInOrder(BiThrTree T)
{
    if (T) {
        ShowInOrder(T->lchild);
        printf("%c", T->data);
        ShowInOrder(T->rchild);
    }
}

void ShowTreeShape(BiThrTree T, int depth)
{
    int i;
    if (!T) return;
    ShowTreeShape(T->rchild, depth + 1);
    for (i = 0; i < depth; i++) printf("    ");
    printf("%c(id=%d)\n", T->data, T->id);
    ShowTreeShape(T->lchild, depth + 1);
}

/* ==================== 中序线索化 ==================== */

void InThreadingDemo(BiThrTree p)
{
    if (p) {
        InThreadingDemo(p->lchild);

        if (!p->lchild) {
            p->ltag   = 1;
            p->lchild = pre;
            if (pre)
                printf("  [线索化] %c(id=%2d): lchild 空 -> ltag=1, lchild -> 前驱 %c(id=%2d)\n",
                       p->data, p->id, pre->data, pre->id);
            else
                printf("  [线索化] %c(id=%2d): lchild 空 -> ltag=1, lchild -> NULL(无前驱)\n",
                       p->data, p->id);
        }

        if (pre && !pre->rchild) {
            pre->rtag   = 1;
            pre->rchild = p;
            printf("  [线索化] %c(id=%2d): rchild 空 -> rtag=1, rchild -> 后继 %c(id=%2d)\n",
                   pre->data, pre->id, p->data, p->id);
        }

        pre = p;
        InThreadingDemo(p->rchild);
    }
}

void ThreadDemo(BiThrTree T)
{
    if (!T) {
        printf("  空树, 无需线索化\n");
        return;
    }
    pre = NULL;
    InThreadingDemo(T);
    if (pre) {
        pre->rtag   = 1;
        pre->rchild = NULL;
        printf("  [收尾] %c(id=%2d): rtag=1, rchild -> NULL(无后继)\n",
               pre->data, pre->id);
        printf("  中序线索化完成, 最后一个被访问节点 = %c(id=%2d)\n",
               pre->data, pre->id);
    }
}

/* ==================== 利用线索进行中序遍历 ==================== */

BiThrNode *FirstNode(BiThrTree T)
{
    while (T && T->ltag == 0)
        T = T->lchild;
    return T;
}

BiThrNode *NextNode(BiThrNode *p)
{
    if (p->rtag == 1)
        return p->rchild;
    return FirstNode(p->rchild);
}

void InOrderTraverse_Thr(BiThrTree T)
{
    BiThrNode *p;
    if (!T) { printf("(空树)\n"); return; }
    p = FirstNode(T);
    while (p) {
        printf("%c ", p->data);
        p = NextNode(p);
    }
    printf("\n");
}

void InOrderWithId(BiThrTree T)
{
    BiThrNode *p;
    if (!T) return;
    p = FirstNode(T);
    while (p) {
        printf("%c(id=%d) ", p->data, p->id);
        p = NextNode(p);
    }
    printf("\n");
}

/* ==================== 节点线索信息表 ==================== */

void ShowThreadTable(BiThrTree T)
{
    BiThrNode *p;
    char       buf[64];

    if (!T) { printf("  空树\n"); return; }

    printf("  %-4s %-6s %-5s %-26s %-5s %-26s\n",
           "id", "data", "ltag", "lchild 指向", "rtag", "rchild 指向");

    p = FirstNode(T);
    while (p) {
        printf("  %-4d %-6c %-5d ", p->id, p->data, p->ltag);

        if (p->ltag == 1) {
            if (p->lchild)
                sprintf(buf, "线索->前驱 %c(id=%d)",
                        p->lchild->data, p->lchild->id);
            else
                strcpy(buf, "NULL(无前驱)");
        } else {
            if (p->lchild)
                sprintf(buf, "孩子->%c(id=%d)",
                        p->lchild->data, p->lchild->id);
            else
                strcpy(buf, "NULL");
        }
        printf("%-26s ", buf);

        printf("%-5d ", p->rtag);

        if (p->rtag == 1) {
            if (p->rchild)
                sprintf(buf, "线索->后继 %c(id=%d)",
                        p->rchild->data, p->rchild->id);
            else
                strcpy(buf, "NULL(无后继)");
        } else {
            if (p->rchild)
                sprintf(buf, "孩子->%c(id=%d)",
                        p->rchild->data, p->rchild->id);
            else
                strcpy(buf, "NULL");
        }
        printf("%-26s\n", buf);

        p = NextNode(p);
    }
}

/* ==================== 图形化数据输出 ==================== */

void ShowGraphData(BiThrTree T)
{
    BiThrNode *p;

    if (!T) { printf("(空树)\n"); return; }

    printf("--- NODES (id data ltag rtag) ---\n");
    p = FirstNode(T);
    while (p) {
        printf("%d %c %d %d\n", p->id, p->data, p->ltag, p->rtag);
        p = NextNode(p);
    }

    printf("--- EDGES (from_id to_id type) ---\n");
    p = FirstNode(T);
    while (p) {
        if (p->ltag == 0 && p->lchild)
            printf("%d %d L_CHILD\n", p->id, p->lchild->id);
        else if (p->ltag == 1 && p->lchild)
            printf("%d %d L_THREAD\n", p->id, p->lchild->id);

        if (p->rtag == 0 && p->rchild)
            printf("%d %d R_CHILD\n", p->id, p->rchild->id);
        else if (p->rtag == 1 && p->rchild)
            printf("%d %d R_THREAD\n", p->id, p->rchild->id);

        p = NextNode(p);
    }
}

/* ==================== 前驱 / 后继查询 ==================== */

void ShowPredSucc(BiThrTree T, char key)
{
    BiThrNode *p;
    BiThrNode *q;

    if (!T) { printf("  空树\n"); return; }

    p = FirstNode(T);
    while (p && p->data != key)
        p = NextNode(p);

    if (!p) {
        printf("  未找到节点 %c\n", key);
        return;
    }

    printf("  节点 %c(id=%d) 的前驱/后继:\n", p->data, p->id);

    /* 前驱 */
    if (p->ltag == 1) {
        if (p->lchild)
            printf("    直接前驱(线索): %c(id=%d)\n",
                   p->lchild->data, p->lchild->id);
        else
            printf("    无直接前驱(中序第一个节点)\n");
    } else {
        q = p->lchild;
        while (q && q->rtag == 0) q = q->rchild;
        if (q)
            printf("    直接前驱(左子树最右): %c(id=%d)\n", q->data, q->id);
        else
            printf("    无直接前驱\n");
    }

    /* 后继 */
    if (p->rtag == 1) {
        if (p->rchild)
            printf("    直接后继(线索): %c(id=%d)\n",
                   p->rchild->data, p->rchild->id);
        else
            printf("    无直接后继(中序最后一个节点)\n");
    } else {
        q = p->rchild;
        while (q && q->ltag == 0) q = q->lchild;
        if (q)
            printf("    直接后继(右子树最左): %c(id=%d)\n", q->data, q->id);
        else
            printf("    无直接后继\n");
    }
}

/* ==================== main ==================== */

int main(void)
{
    int        mode;
    char       preset[]  = "ABD##E##CF###";
    char       inputStr[256];
    char       key;
    BiThrTree  T;

    printf("请选择二叉树数据来源:\n");
    printf("  1 = 预设前序序列 \"%s\"\n", preset);
    printf("  2 = 手工输入前序序列 (用 '#' 表示空)\n");
    printf("请选择: ");
    if (scanf("%d", &mode) != 1)
        mode = 1;

    nodeCnt = 0;
    preIdx  = 0;
    if (mode == 2) {
        printf("请输入前序序列: ");
        if (scanf("%s", inputStr) == 1)
            T = CreateByPreStr(inputStr);
        else
            T = NULL;
    } else {
        T = CreateByPreStr(preset);
    }

    printf("\n========== 1. 原始二叉树 ==========\n");
    printf("前序序列: ");
    ShowPreOrder(T);
    printf("\n");
    printf("中序序列(递归): ");
    ShowInOrder(T);
    printf("\n");
    printf("树形结构(逆中序缩进):\n");
    ShowTreeShape(T, 0);

    printf("\n========== 2. 中序线索化(逐步输出) ==========\n");
    ThreadDemo(T);

    printf("\n========== 3. 中序线索遍历(不借助栈/递归) ==========\n");
    InOrderTraverse_Thr(T);
    printf("带 id 中序序列: ");
    InOrderWithId(T);

    printf("\n========== 4. 节点线索信息表 ==========\n");
    ShowThreadTable(T);

    printf("\n========== 5. 图形化数据输出 ==========\n");
    ShowGraphData(T);

    printf("\n========== 6. 前驱/后继查询 ==========\n");
    printf("请输入要查询的节点字符: ");
    if (scanf(" %c", &key) != 1)
        key = 'A';
    ShowPredSucc(T, key);

    printf("\n");
    return 0;
}

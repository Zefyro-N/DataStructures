#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <limits.h>

typedef struct HTNode {
    int weight;
    int parent;
    int lchild;
    int rchild;
} HTNode, *HuffmanTree;

/* 在 HT[1..n] 中选出 parent==0 且权值最小的两个节点 */
void select(HuffmanTree HT, int n, int *s1, int *s2)
{
    int i;
    int min1 = INT_MAX;
    int min2 = INT_MAX;

    *s1 = 0;
    *s2 = 0;

    for (i = 1; i <= n; i++) {
        if (HT[i].parent == 0) {
            if (HT[i].weight < min1) {
                min2 = min1;
                *s2  = *s1;
                min1 = HT[i].weight;
                *s1  = i;
            } else if (HT[i].weight < min2) {
                min2 = HT[i].weight;
                *s2  = i;
            }
        }
    }
}

/* 打印当前 HT 表 */
void show_ht_table(HuffmanTree HT, int m)
{
    int i;
    printf("  [HT表] 下标  weight  parent  lchild  rchild\n");
    for (i = 1; i <= m; i++) {
        printf("         %3d   %5d   %5d   %5d   %5d\n",
               i, HT[i].weight, HT[i].parent, HT[i].lchild, HT[i].rchild);
    }
}

/* 逆中序缩进打印哈夫曼树 */
void show_tree_shape(HuffmanTree HT, int root, int depth)
{
    int i;
    if (root == 0)
        return;

    show_tree_shape(HT, HT[root].rchild, depth + 1);

    for (i = 0; i < depth; i++)
        printf("    ");
    printf("节点%d(权%d)\n", root, HT[root].weight);

    show_tree_shape(HT, HT[root].lchild, depth + 1);
}

/* 从叶子回溯到根，生成每个叶子的哈夫曼编码并计算 WPL */
void show_huffman_codes(HuffmanTree HT, int n)
{
    int i, c, f, start, len;
    char cd[128];
    int wpl = 0;

    printf("\n--- 哈夫曼编码 ---\n");
    for (i = 1; i <= n; i++) {
        start = 127;
        cd[start] = '\0';
        c = i;
        f = HT[i].parent;

        while (f != 0) {
            if (HT[f].lchild == c)
                cd[--start] = '0';
            else
                cd[--start] = '1';
            c = f;
            f = HT[f].parent;
        }

        len = 127 - start;
        if (len == 0) {
            printf("  叶子节点 %d (权%3d): 编码=\"\" (根节点/无编码), 码长0\n",
                   i, HT[i].weight);
        } else {
            printf("  叶子节点 %d (权%3d): 编码=%-12s 码长=%d\n",
                   i, HT[i].weight, &cd[start], len);
            wpl += HT[i].weight * len;
        }
    }
    printf("  WPL = %d\n", wpl);
}

/* 构建哈夫曼树，返回 HT 数组 */
HuffmanTree create_huffman(int w[], int n, int *m_out)
{
    int m;
    int i;
    int s1, s2;
    HuffmanTree HT;

    m = 2 * n - 1;
    *m_out = m;

    HT = (HuffmanTree)malloc((m + 1) * sizeof(HTNode));
    if (HT == NULL) {
        printf("内存分配失败\n");
        exit(1);
    }

    HT[0].weight = HT[0].parent = HT[0].lchild = HT[0].rchild = 0;

    /* 初始化叶子节点 1..n */
    for (i = 1; i <= n; i++) {
        HT[i].weight = w[i - 1];
        HT[i].parent = 0;
        HT[i].lchild = 0;
        HT[i].rchild = 0;
    }

    /* 初始化非叶子节点 n+1..m */
    for (i = n + 1; i <= m; i++) {
        HT[i].weight = 0;
        HT[i].parent = 0;
        HT[i].lchild = 0;
        HT[i].rchild = 0;
    }

    printf("\n--- 哈夫曼树构建过程 (共 %d 个叶子, %d 个节点) ---\n", n, m);

    for (i = n + 1; i <= m; i++) {
        select(HT, i - 1, &s1, &s2);

        HT[s1].parent = i;
        HT[s2].parent = i;
        HT[i].lchild = s1;
        HT[i].rchild = s2;
        HT[i].weight = HT[s1].weight + HT[s2].weight;

        printf("第 %2d 步: 合并节点 %d(权%d) 和 节点 %d(权%d) -> 新节点 %d(权%d)\n",
               i - n, s1, HT[s1].weight, s2, HT[s2].weight, i, HT[i].weight);
        show_ht_table(HT, m);
    }

    return HT;
}

/* 单组用例完整演示 */
void run_case(const char *name, int w[], int n)
{
    int m;
    int i;
    HuffmanTree HT;

    printf("\n==================================================\n");
    printf("测试用例: %s  (n=%d, 权值序列: ", name, n);
    for (i = 0; i < n; i++) {
        if (i > 0) printf(", ");
        printf("%d", w[i]);
    }
    printf(")\n==================================================\n");

    HT = create_huffman(w, n, &m);

    printf("\n--- 最终 HT 表 ---\n");
    show_ht_table(HT, m);

    printf("\n--- 哈夫曼树形结构(逆中序缩进) ---\n");
    show_tree_shape(HT, m, 0);

    show_huffman_codes(HT, n);

    free(HT);
}

int main(void)
{
    int mode;
    int n;
    int i;
    int inputW[64];

    int w1[] = {5, 7, 2, 4};
    int w2[] = {3, 5};
    int w3[] = {10};
    int w4[] = {2, 2, 2, 2};
    int w5[] = {1, 2, 3, 4, 5};
    int w6[] = {5, 4, 3, 2, 1};
    int w7[] = {10000, 20000, 30000, 40000};
    int w8[] = {1, 1, 2, 3, 5, 8, 13, 21};
    int w9[] = {0, 0, 1, 2};

    printf("请选择测试方式:\n");
    printf("  1 = 默认用例 H1 {5,7,2,4}\n");
    printf("  2 = 手工输入 (先输入 n, 再输入 n 个整数)\n");
    printf("  3 = 一次运行全部内置用例 H1~H9\n");
    printf("  4 = 仅运行 H7 {10000,20000,30000,40000} (大权值回归测试)\n");
    printf("请输入选项: ");

    if (scanf("%d", &mode) != 1)
        mode = 1;

    if (mode == 2) {
        printf("请输入叶子个数 n (1~64): ");
        if (scanf("%d", &n) != 1 || n < 1 || n > 64) {
            printf("n 非法, 退出\n");
            return 1;
        }
        printf("请依次输入 %d 个权值: ", n);
        for (i = 0; i < n; i++) {
            if (scanf("%d", &inputW[i]) != 1) {
                printf("输入错误, 退出\n");
                return 1;
            }
        }
        run_case("手工输入", inputW, n);
    } else if (mode == 3) {
        run_case("H1 默认",         w1, 4);
        run_case("H2 最小合并",     w2, 2);
        run_case("H3 单节点",       w3, 1);
        run_case("H4 全等权",       w4, 4);
        run_case("H5 递增序列",     w5, 5);
        run_case("H6 递减序列",     w6, 5);
        run_case("H7 大权值",       w7, 4);
        run_case("H8 斐波那契压测", w8, 8);
        run_case("H9 零权值",       w9, 4);
    } else if (mode == 4) {
        run_case("H7 大权值回归", w7, 4);
    } else {
        run_case("H1 默认", w1, 4);
    }

    printf("\n全部执行完成。\n");
    return 0;
}

#define MAXN 8
typedef struct {
    int weight;                 // 权值
    int parent, lchild, rchild; // 双亲、左孩子、右孩子的下标（0 表示无）
} HTNode, *HuffmanTree;
typedef char **HuffmanCode;

// 在 HT[1..n] 中选出 parent 为 0 且权值最小的两个结点，用 s1、s2 带回它们的下标
void Select(HuffmanTree HT, int n, int &s1, int &s2) {
    int i;
    s1 = 0; s2 = 0;
    for (i = 1; i <= n; ++i) {
        if (HT[i].parent != 0) continue;
        if (s1 == 0 || HT[i].weight < HT[s1].weight) {
            s2 = s1; s1 = i;
        } else if (s2 == 0 || HT[i].weight < HT[s2].weight) {
            s2 = i;
        }
    }
}

// 构造哈夫曼树 HT，并从叶子到根逆向求出每个叶子的哈夫曼编码 HC
void HuffmanCoding(HuffmanTree &HT, HuffmanCode &HC, int *w, int n) {
    if (n <= 1) return;
    int m = 2 * n - 1;
    int i, s1, s2, start, c, f;
    HuffmanTree p;
    HT = (HuffmanTree)malloc((m + 1) * sizeof(HTNode));   // 0 号单元未用
    for (p = HT + 1, i = 1; i <= n; ++i, ++p, ++w) {      // 前 n 个是叶子
        (*p).weight = *w;
        (*p).parent = 0; (*p).lchild = 0; (*p).rchild = 0;
    }
    for (; i <= m; ++i, ++p) {                            // 后 m-n 个是非叶子
        (*p).weight = 0;
        (*p).parent = 0; (*p).lchild = 0; (*p).rchild = 0;
    }
    for (i = n + 1; i <= m; ++i) {
        Select(HT, i - 1, s1, s2);                        // 挑两个权值最小的
        HT[s1].parent = i; HT[s2].parent = i;
        HT[i].lchild = s1; HT[i].rchild = s2;
        HT[i].weight = HT[s1].weight + HT[s2].weight;
    }
    // 从叶子到根逆向求每个字符的哈夫曼编码
    HC = (HuffmanCode)malloc((n + 1) * sizeof(char *));
    char *cd = (char *)malloc(n * sizeof(char));
    cd[n - 1] = 0;
    for (i = 1; i <= n; ++i) {
        start = n - 1;
        for (c = i, f = HT[i].parent; f != 0; c = f, f = HT[f].parent) {
            if (HT[f].lchild == c) cd[--start] = '0';
            else cd[--start] = '1';
        }
        HC[i] = (char *)malloc((n - start) * sizeof(char));
        // 教材为 strcpy(HC[i], &cd[start])；本工具只内置 printf/malloc/free，逐字符复制等价
        for (c = start; c < n; ++c) HC[i][c - start] = cd[c];
    }
    free(cd);
}

void HuffmanDemo() {
    int w[7];
    // 演示用；教材为 scanf 逐个读入各字符的权值。这是教材例 6-2 的 7 个权值
    w[0] = 5; w[1] = 29; w[2] = 7; w[3] = 8; w[4] = 14; w[5] = 23; w[6] = 3;
    int n = 7;
    HuffmanTree HT;
    HuffmanCode HC;
    HuffmanCoding(HT, HC, w, n);
    printf("根结点 HT[%d].weight = %d\n", 2 * n - 1, HT[2 * n - 1].weight);
    int i;
    for (i = 1; i <= n; ++i)
        printf("w=%d  code=%s\n", HT[i].weight, HC[i]);
}

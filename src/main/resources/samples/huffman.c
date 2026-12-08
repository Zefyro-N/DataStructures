#define MAXN 8
typedef struct {
    int weight;
    int parent, lchild, rchild;
} HTNode;

// 哈夫曼树：每次挑两个权值最小的合并
void HuffmanDemo(int n) {
    HTNode ht[2 * MAXN];
    int w[4];
    w[0] = 5; w[1] = 7; w[2] = 2; w[3] = 3;
    int m = 2 * n - 1;
    int i, j;
    for (i = 0; i < m; i++) {
        ht[i].parent = -1; ht[i].lchild = -1; ht[i].rchild = -1;
        ht[i].weight = (i < n) ? w[i] : 0;
    }
    for (i = n; i < m; i++) {
        int a = -1, b = -1;
        for (j = 0; j < i; j++) {
            if (ht[j].parent != -1) continue;
            if (a == -1 || ht[j].weight < ht[a].weight) { b = a; a = j; }
            else if (b == -1 || ht[j].weight < ht[b].weight) { b = j; }
        }
        ht[i].weight = ht[a].weight + ht[b].weight;
        ht[i].lchild = a; ht[i].rchild = b;
        ht[a].parent = i; ht[b].parent = i;
    }
    printf("root weight = %d, n = %d\n", ht[m - 1].weight, n);
}

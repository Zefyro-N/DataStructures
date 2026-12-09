#include <stdio.h>
#include <stdlib.h>
typedef struct HTNode { int weight; int parent, lchild, rchild; } HTNode, *HuffmanTree;
void select(HuffmanTree HT, int n, int *s1, int *s2) {
    int min1 = 9999, min2 = 9999;
    *s1 = *s2 = 0;
    for (int i = 1; i <= n; i++) {
        if (HT[i].parent == 0) {
            if (HT[i].weight < min1) { min2 = min1; *s2 = *s1; min1 = HT[i].weight; *s1 = i; }
            else if (HT[i].weight < min2) { min2 = HT[i].weight; *s2 = i; }
        }
    }
}
void create_huffman(int w[], int n) {
    int m = 2 * n - 1;
    HuffmanTree HT = (HuffmanTree)malloc((m + 1) * sizeof(HTNode));
    for (int i = 1; i <= n; i++) { HT[i].weight = w[i-1]; HT[i].parent = HT[i].lchild = HT[i].rchild = 0; }
    for (int i = n + 1; i <= m; i++) { HT[i].parent = HT[i].lchild = HT[i].rchild = 0; }
    printf("--- 哈夫曼树构建过程 ---\n");
    for (int i = n + 1; i <= m; i++) {
        int s1, s2;
        select(HT, i - 1, &s1, &s2);
        HT[s1].parent = i; HT[s2].parent = i;
        HT[i].lchild = s1; HT[i].rchild = s2;
        HT[i].weight = HT[s1].weight + HT[s2].weight;
        printf("合并节点 %d(权%d) 和 %d(权%d) -> 新节点 %d(权%d)\n", s1, HT[s1].weight, s2, HT[s2].weight, i, HT[i].weight);
    }
}
int main() { int weights[] = {5, 7, 2, 4}; create_huffman(weights, 4); return 0; }

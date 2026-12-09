/*
 * Kruskal（克鲁斯卡尔）最小生成树 —— 教材 7.4.1 节算法（边集数组 + 并查集）
 *
 * 先把边按权排序，再逐条判定：两端不在同一集合就选它并合并，否则会成环、拒绝。
 * set[] 就是并查集，示例里真实参与运算（引擎从它推导顶点着色）。
 */
#define MAXV 10
#define MAXE 20

typedef struct {
    int  u, v;          // 两端顶点下标
    int  w;             // 权
} Edge;

typedef struct {
    char vexs[MAXV];
    Edge edges[MAXE];   // 边集数组
    int  vexnum, arcnum;
} EdgeGraph;

EdgeGraph G;
int set[MAXV];          // 并查集：set[i] 是 i 所在集合的代表

void CreateGraph() {
    int i;
    G.vexnum = 6;
    G.arcnum = 10;
    for (i = 0; i < G.vexnum; i++) {
        G.vexs[i] = 'A' + i;
        set[i] = i;
    }
    G.edges[0].u = 0; G.edges[0].v = 2; G.edges[0].w = 1;
    G.edges[1].u = 3; G.edges[1].v = 5; G.edges[1].w = 2;
    G.edges[2].u = 1; G.edges[2].v = 4; G.edges[2].w = 3;
    G.edges[3].u = 2; G.edges[3].v = 5; G.edges[3].w = 4;
    G.edges[4].u = 0; G.edges[4].v = 3; G.edges[4].w = 5;
    G.edges[5].u = 1; G.edges[5].v = 2; G.edges[5].w = 5;
    G.edges[6].u = 2; G.edges[6].v = 3; G.edges[6].w = 5;
    G.edges[7].u = 0; G.edges[7].v = 1; G.edges[7].w = 6;
    G.edges[8].u = 2; G.edges[8].v = 4; G.edges[8].w = 6;
    G.edges[9].u = 4; G.edges[9].v = 5; G.edges[9].w = 6;
}

// 按权从小到大排序（边只有 10 条，用插入排序，步骤看得清）
void SortEdges() {
    int i, j;
    Edge t;
    for (i = 1; i < G.arcnum; i++) {
        t = G.edges[i];
        j = i - 1;
        while (j >= 0 && G.edges[j].w > t.w) {
            G.edges[j + 1] = G.edges[j];
            j--;
        }
        G.edges[j + 1] = t;
    }
}

int FindSet(int x) {
    while (set[x] != x) {
        x = set[x];
    }
    return x;
}

void UnionSet(int a, int b) {
    set[a] = b;
}

void Kruskal() {
    int i, u, v, ru, rv, total = 0, chosen = 0, rejected = 0;
    for (i = 0; i < G.arcnum; i++) {
        u = G.edges[i].u;
        v = G.edges[i].v;
        ru = FindSet(u);
        rv = FindSet(v);
        if (ru != rv) {
            UnionSet(ru, rv);                 // 并进同一集合
            total = total + G.edges[i].w;
            chosen++;
            printf("选边 (%c,%c) 权 %d\n", G.vexs[u], G.vexs[v], G.edges[i].w);
        } else {
            rejected++;                       // 会成环：拒绝
            printf("弃边 (%c,%c) 权 %d（会成环）\n", G.vexs[u], G.vexs[v], G.edges[i].w);
        }
        if (chosen == G.vexnum - 1) {
            break;
        }
    }
    printf("选中 %d 条边，拒绝 %d 条，总权 = %d\n", chosen, rejected, total);
}

int main() {
    CreateGraph();
    SortEdges();
    Kruskal();
    return 0;
}

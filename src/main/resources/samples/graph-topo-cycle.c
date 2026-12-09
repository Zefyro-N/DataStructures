/*
 * 拓扑排序的【反例】：图里有环，算法必须报错而不是死循环或静默
 *
 * 与 graph-topo.c 只差一条边：额外加了 5 → 0，于是 0-1-4-5-0 构成环。
 * 用来验证"排不出来"时给出的是准确报错（点名有环），而不是崩溃。
 */
#define MAXV 10

typedef struct ArcNode {
    int            adjvex;
    int            weight;
    struct ArcNode *nextarc;
} ArcNode;

typedef struct VNode {
    char           data;
    ArcNode       *firstarc;
} VNode, AdjList[MAXV];

typedef struct {
    AdjList vertices;
    int     vexnum, arcnum;
} ALGraph;

ALGraph G;
int indegree[MAXV];
int tab[2][MAXV];           // 第 0 行：顶点编号；第 1 行：入度
int order[MAXV];            // 拓扑序列

void AddArc(int u, int v, int w) {
    ArcNode *p = (ArcNode *)malloc(sizeof(ArcNode));
    p->adjvex = v;
    p->weight = w;
    p->nextarc = G.vertices[u].firstarc;
    G.vertices[u].firstarc = p;
}

void CreateGraph() {
    int i;
    G.vexnum = 6;
    G.arcnum = 9;
    for (i = 0; i < G.vexnum; i++) {
        G.vertices[i].data = 'A' + i;
        G.vertices[i].firstarc = 0;
        indegree[i] = 0;
        tab[0][i] = i;
        tab[1][i] = 0;
    }
    AddArc(0, 1, 1);
    AddArc(0, 2, 1);
    AddArc(0, 3, 1);
    AddArc(2, 3, 1);
    AddArc(2, 4, 1);
    AddArc(3, 5, 1);
    AddArc(1, 4, 1);
    AddArc(4, 5, 1);
    AddArc(5, 0, 1);      // 回边：形成环
}

void CountIndegree() {
    int i;
    ArcNode *p;
    for (i = 0; i < G.vexnum; i++) {
        p = G.vertices[i].firstarc;
        while (p != 0) {
            indegree[p->adjvex]++;
            p = p->nextarc;
        }
    }
    for (i = 0; i < G.vexnum; i++) {
        tab[1][i] = indegree[i];
    }
}

void TopoSort() {
    int i, u, count = 0;
    ArcNode *p;
    int stack[MAXV];
    int top = -1;

    for (i = 0; i < G.vexnum; i++) {
        if (indegree[i] == 0) {
            stack[++top] = i;             // 入度为 0 的先进栈
        }
    }
    while (top >= 0) {
        u = stack[top--];
        order[count++] = u;
        printf("%c ", G.vertices[u].data);
        p = G.vertices[u].firstarc;
        while (p != 0) {
            indegree[p->adjvex]--;
            tab[1][p->adjvex] = indegree[p->adjvex];
            if (indegree[p->adjvex] == 0) {
                stack[++top] = p->adjvex;
            }
            p = p->nextarc;
        }
    }
    printf("\n");
    if (count < G.vexnum) {
        printf("拓扑排序失败：图中有环（只排出 %d 个顶点，共 %d 个）\n", count, G.vexnum);
    } else {
        printf("拓扑序列长度 %d\n", count);
    }
}

int main() {
    CreateGraph();
    CountIndegree();
    TopoSort();
    return 0;
}

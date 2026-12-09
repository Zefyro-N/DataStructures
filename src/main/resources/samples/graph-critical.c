/*
 * 关键路径 —— 教材 7.5.3 节算法（AOE 网，邻接表，有向带权）
 *
 * 两趟计算：正向求最早发生时间 ve[]，反向求最迟发生时间 vl[]；
 * 活动表 a 上的 e == l 即关键活动。tab[] 把 ve / vl 两张表摆出来供表格视图看。
 */
#define MAXV 10

typedef struct ArcNode {
    int             adjvex;
    int             weight;       // 活动持续时间
    struct ArcNode *nextarc;
} ArcNode;

typedef struct VNode {
    char            data;
    ArcNode        *firstarc;
} VNode, AdjList[MAXV];

typedef struct {
    AdjList vertices;
    int     vexnum, arcnum;
} ALGraph;

ALGraph G;
int ve[MAXV];                   // 最早发生时间
int vl[MAXV];                   // 最迟发生时间
int indegree[MAXV];
int tab[2][MAXV];               // 第 0 行 ve，第 1 行 vl，列是顶点

void AddArc(int u, int v, int w) {
    ArcNode *p = (ArcNode *)malloc(sizeof(ArcNode));
    p->adjvex = v;
    p->weight = w;
    p->nextarc = G.vertices[u].firstarc;
    G.vertices[u].firstarc = p;
    indegree[v]++;
}

void CreateGraph() {
    int i;
    G.vexnum = 6;
    G.arcnum = 8;
    for (i = 0; i < G.vexnum; i++) {
        G.vertices[i].data = 'A' + i;
        G.vertices[i].firstarc = 0;
        indegree[i] = 0;
        ve[i] = 0;
        vl[i] = 0;
        tab[0][i] = 0;
        tab[1][i] = 0;
    }
    AddArc(0, 1, 3);
    AddArc(0, 2, 2);
    AddArc(1, 3, 2);
    AddArc(1, 4, 3);
    AddArc(2, 3, 4);
    AddArc(2, 5, 3);
    AddArc(3, 4, 2);
    AddArc(4, 5, 1);
}

// 正向拓扑序，边算 ve
void TopoOrderVe() {
    int stack[MAXV], top = -1, i, u, count = 0;
    ArcNode *p;
    int ind[MAXV];
    for (i = 0; i < G.vexnum; i++) {
        ind[i] = indegree[i];
        if (ind[i] == 0) {
            stack[++top] = i;
        }
    }
    while (top >= 0) {
        u = stack[top--];
        count++;
        p = G.vertices[u].firstarc;
        while (p != 0) {
            if (ve[u] + p->weight > ve[p->adjvex]) {
                ve[p->adjvex] = ve[u] + p->weight;
            }
            ind[p->adjvex]--;
            if (ind[p->adjvex] == 0) {
                stack[++top] = p->adjvex;
            }
            p = p->nextarc;
        }
    }
    if (count < G.vexnum) {
        printf("关键路径失败：图中有环\n");
    }
}

// 反向求 vl：从汇点倒着推，取"最迟必须开始"的最小值
void ReverseVl() {
    int i, u, minv, first;
    ArcNode *p;
    for (i = 0; i < G.vexnum; i++) {
        vl[i] = ve[G.vexnum - 1];
        for (u = 0; u < G.vexnum; u++) {
            if (ve[u] > vl[i]) {
                vl[i] = ve[u];
            }
        }
    }
    for (i = G.vexnum - 1; i >= 0; i--) {
        p = G.vertices[i].firstarc;
        if (p == 0) {
            vl[i] = ve[i];                     // 汇点
            continue;
        }
        first = 1;
        minv = 0;
        while (p != 0) {
            u = vl[p->adjvex] - p->weight;
            if (first || u < minv) {
                minv = u;
                first = 0;
            }
            p = p->nextarc;
        }
        vl[i] = minv;
    }
}

void PrintTables() {
    int i;
    for (i = 0; i < G.vexnum; i++) {
        tab[0][i] = ve[i];
        tab[1][i] = vl[i];
    }
    for (i = 0; i < G.vexnum; i++) {
        if (ve[i] == vl[i]) {
            printf("%c: ve=%d vl=%d  <- 关键活动\n", G.vertices[i].data, ve[i], vl[i]);
        } else {
            printf("%c: ve=%d vl=%d\n", G.vertices[i].data, ve[i], vl[i]);
        }
    }
    printf("关键路径长度 = %d\n", ve[G.vexnum - 1]);
}

int main() {
    CreateGraph();
    TopoOrderVe();
    ReverseVl();
    PrintTables();
    return 0;
}

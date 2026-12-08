#define MVNum 20
typedef struct ArcNode {
    int             adjvex;    // 该边指向的顶点在顶点表中的下标
    struct ArcNode *nextarc;   // 指向下一条边
} ArcNode;

typedef struct VNode {
    char            data;
    ArcNode        *firstarc;
} VNode, AdjList[MVNum];

typedef struct {
    AdjList vertices;
    int     vexnum, arcnum;
} ALGraph;

int visited[MVNum];

void DFS_AL(ALGraph G, int v) {
    ArcNode *p;
    visited[v] = 1;
    printf("%c ", G.vertices[v].data);
    p = G.vertices[v].firstarc;         // 顺着边链走
    while (p) {
        if (!visited[p->adjvex]) DFS_AL(G, p->adjvex);
        p = p->nextarc;
    }
}

void DFSDemo(ALGraph G) {
    int i;
    for (i = 0; i < G.vexnum; i++) visited[i] = 0;
    DFS_AL(G, 0);
    printf("\n");
}

#define MVNum 20
typedef struct {
    char vexs[MVNum];              // 顶点表
    int  arcs[MVNum][MVNum];       // 邻接矩阵
    int  vexnum, arcnum;
} AMGraph;

int visited[MVNum];

void DFS(AMGraph G, int v) {
    int w;
    visited[v] = 1;
    printf("%c ", G.vexs[v]);
    for (w = 0; w < G.vexnum; w++)
        if (G.arcs[v][w] && !visited[w])
            DFS(G, w);                      // 递归深入
}

void DFSDemo(AMGraph G) {
    int i;
    for (i = 0; i < G.vexnum; i++) visited[i] = 0;
    DFS(G, 0);
    printf("\n");
}

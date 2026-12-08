#define MVNum 20
typedef struct {
    char vexs[MVNum];
    int  arcs[MVNum][MVNum];
    int  vexnum, arcnum;
} AMGraph;

int visited[MVNum];

void BFS(AMGraph G, int v) {
    int q[MVNum];
    int front = 0, rear = 0, w, u;
    for (w = 0; w < G.vexnum; w++) visited[w] = 0;
    visited[v] = 1;
    printf("%c ", G.vexs[v]);
    q[rear] = v; rear++;
    while (front < rear) {
        u = q[front]; front++;
        for (w = 0; w < G.vexnum; w++)
            if (G.arcs[u][w] && !visited[w]) {
                visited[w] = 1;
                printf("%c ", G.vexs[w]);
                q[rear] = w; rear++;
            }
    }
    printf("\n");
}

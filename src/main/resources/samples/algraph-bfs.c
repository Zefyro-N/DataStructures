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

void BFS_AL(ALGraph G, int v) {
    int q[MVNum];
    int front = 0, rear = 0, u;
    ArcNode *p;
    for (u = 0; u < G.vexnum; u++) visited[u] = 0;
    visited[v] = 1;
    printf("%c ", G.vertices[v].data);
    q[rear] = v; rear++;
    while (front < rear) {
        u = q[front]; front++;
        p = G.vertices[u].firstarc;
        while (p) {
            if (!visited[p->adjvex]) {
                visited[p->adjvex] = 1;
                printf("%c ", G.vertices[p->adjvex].data);
                q[rear] = p->adjvex; rear++;
            }
            p = p->nextarc;
        }
    }
    printf("\n");
}

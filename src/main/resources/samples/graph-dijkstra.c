/*
 * Dijkstra（迪杰斯特拉）单源最短路 —— 教材 7.4.2 节算法（邻接矩阵 + 有向带权图）
 *
 * dist[] 存"从源点到各点的当前最短距离"，path[] 存前驱。
 * tab[] 是把 dist 与 path 摆在一起的两行表，供表格视图直接看（不是给算法用的）。
 */
#define MAXV 8
#define INF  9999

typedef struct {
    char vexs[MAXV];
    int  arcs[MAXV][MAXV];      // 有向：arcs[i][j] 只表示 i→j
    int  vexnum, arcnum;
} DGraph;

DGraph G;
int dist[MAXV];
int path[MAXV];
int done[MAXV];                 // 1 = 已确定最短路
int tab[2][MAXV];               // 第 0 行 dist，第 1 行 path

void CreateGraph() {
    int i, j;
    G.vexnum = 6;
    G.arcnum = 9;
    for (i = 0; i < G.vexnum; i++) {
        G.vexs[i] = 'A' + i;
        for (j = 0; j < G.vexnum; j++) {
            G.arcs[i][j] = 0;
        }
    }
    // 有向边 u→v（只写一个方向，矩阵不对称）
    G.arcs[0][1] = 10; G.arcs[0][4] = 5;
    G.arcs[1][2] = 1;  G.arcs[1][4] = 2;
    G.arcs[2][3] = 4;
    G.arcs[3][0] = 7;  G.arcs[3][2] = 6;
    G.arcs[4][1] = 3;  G.arcs[4][2] = 9; G.arcs[4][3] = 2;
}

void RefreshTab() {
    int i;
    for (i = 0; i < G.vexnum; i++) {
        tab[0][i] = dist[i];
        tab[1][i] = path[i];
    }
}

void Dijkstra(int v0) {
    int i, j, k, min;
    for (i = 0; i < G.vexnum; i++) {
        dist[i] = G.arcs[v0][i] == 0 ? INF : G.arcs[v0][i];
        path[i] = G.arcs[v0][i] == 0 ? -1 : v0;
        done[i] = 0;
    }
    dist[v0] = 0;
    path[v0] = -1;
    done[v0] = 1;
    RefreshTab();

    for (i = 1; i < G.vexnum; i++) {
        // 选当前 dist 最小的未确定顶点
        k = -1;
        min = INF;
        for (j = 0; j < G.vexnum; j++) {
            if (done[j] == 0 && dist[j] < min) {
                min = dist[j];
                k = j;
            }
        }
        if (k < 0) {
            break;
        }
        done[k] = 1;
        // 松弛：经过 k 是不是更近
        for (j = 0; j < G.vexnum; j++) {
            if (done[j] == 0 && G.arcs[k][j] != 0 && dist[k] + G.arcs[k][j] < dist[j]) {
                dist[j] = dist[k] + G.arcs[k][j];
                path[j] = k;
            }
        }
        RefreshTab();
    }

    for (i = 0; i < G.vexnum; i++) {
        if (dist[i] >= INF) {
            printf("%c: 不可达\n", G.vexs[i]);
        } else {
            printf("%c: %d\n", G.vexs[i], dist[i]);
        }
    }
}

int main() {
    CreateGraph();
    Dijkstra(0);
    return 0;
}

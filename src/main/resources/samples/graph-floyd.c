/*
 * Floyd（弗洛伊德）每对顶点最短路 —— 教材 7.4.2 节算法（邻接矩阵，有向带权）
 *
 * 三重循环：每加入一个中间顶点 k，D 矩阵就整体"变小"一轮。
 */
#define MAXV 6
#define INF  9999

typedef struct {
    char vexs[MAXV];
    int  arcs[MAXV][MAXV];
    int  vexnum;
} FGraph;

FGraph G;
int D[MAXV][MAXV];      // 最短路长度矩阵
int P[MAXV][MAXV];      // 前驱矩阵

void CreateGraph() {
    int i, j;
    G.vexnum = 4;
    for (i = 0; i < G.vexnum; i++) {
        G.vexs[i] = 'A' + i;
        for (j = 0; j < G.vexnum; j++) {
            G.arcs[i][j] = 0;
        }
    }
    G.arcs[0][1] = 2; G.arcs[0][3] = 6;
    G.arcs[1][2] = 3; G.arcs[1][3] = 8;
    G.arcs[2][0] = 7; G.arcs[2][3] = 1;
    G.arcs[3][2] = 4;
}

void Floyd() {
    int i, j, k;
    for (i = 0; i < G.vexnum; i++) {
        for (j = 0; j < G.vexnum; j++) {
            if (i == j) {
                D[i][j] = 0;
            } else if (G.arcs[i][j] != 0) {
                D[i][j] = G.arcs[i][j];
            } else {
                D[i][j] = INF;
            }
            P[i][j] = i;
        }
    }
    for (k = 0; k < G.vexnum; k++) {
        for (i = 0; i < G.vexnum; i++) {
            for (j = 0; j < G.vexnum; j++) {
                if (D[i][k] + D[k][j] < D[i][j]) {
                    D[i][j] = D[i][k] + D[k][j];
                    P[i][j] = P[k][j];
                }
            }
        }
    }
    for (i = 0; i < G.vexnum; i++) {
        for (j = 0; j < G.vexnum; j++) {
            if (i != j) {
                printf("%c->%c: %d\n", G.vexs[i], G.vexs[j], D[i][j]);
            }
        }
    }
}

int main() {
    CreateGraph();
    Floyd();
    return 0;
}

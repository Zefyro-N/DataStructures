/*
 * Prim（普里姆）最小生成树 —— 教材 7.4.1 节算法（邻接矩阵，无向带权图）
 *
 * 每轮从 closedge[] 里挑"到已选集合代价最小"的顶点，把它并进来，然后更新 closedge。
 * 图：6 个顶点 A..F（0..5），边权见 CreateGraph 里的赋值。
 */
#define MAXV 10
#define INF  9999

typedef struct {
    char vexs[MAXV];            // 顶点表
    int  arcs[MAXV][MAXV];      // 邻接矩阵，存权值；0 表示无边
    int  vexnum, arcnum;
} AMGraph;

typedef struct {
    char adjvex;                // 已选集合里离它最近的那个顶点
    int  lowcost;               // 那条边的权值（0 表示已并入）
} Closedge;

AMGraph G;
Closedge closedge[MAXV];

void CreateGraph() {
    int i, j;
    G.vexnum = 6;
    G.arcnum = 10;
    for (i = 0; i < G.vexnum; i++) {
        G.vexs[i] = 'A' + i;
        for (j = 0; j < G.vexnum; j++) {
            G.arcs[i][j] = 0;
        }
    }
    // 边（无向，两个方向都要写）
    G.arcs[0][1] = 6;  G.arcs[1][0] = 6;
    G.arcs[0][2] = 1;  G.arcs[2][0] = 1;
    G.arcs[0][3] = 5;  G.arcs[3][0] = 5;
    G.arcs[1][2] = 5;  G.arcs[2][1] = 5;
    G.arcs[1][4] = 3;  G.arcs[4][1] = 3;
    G.arcs[2][3] = 5;  G.arcs[3][2] = 5;
    G.arcs[2][4] = 6;  G.arcs[4][2] = 6;
    G.arcs[2][5] = 4;  G.arcs[5][2] = 4;
    G.arcs[3][5] = 2;  G.arcs[5][3] = 2;
    G.arcs[4][5] = 6;  G.arcs[5][4] = 6;
}

// 把顶点 u 并进生成树，更新 closedge：谁能因为 u 的加入而变得更近
void UpdateClosedge(int u) {
    int j;
    for (j = 0; j < G.vexnum; j++) {
        if (closedge[j].lowcost != 0 && G.arcs[u][j] != 0 && G.arcs[u][j] < closedge[j].lowcost) {
            closedge[j].adjvex = G.vexs[u];
            closedge[j].lowcost = G.arcs[u][j];
        }
    }
}

int MiniClosedge() {
    int j, k = -1, min = INF;
    for (j = 0; j < G.vexnum; j++) {
        if (closedge[j].lowcost != 0 && closedge[j].lowcost < min) {
            min = closedge[j].lowcost;
            k = j;
        }
    }
    return k;
}

void Prim(int u0) {
    int i, k, total = 0, used = 0;
    for (i = 0; i < G.vexnum; i++) {
        closedge[i].adjvex = G.vexs[u0];
        // 没有边用 INF：0 在本算法里表示"已并入生成树"，不能拿来当"无边"
        closedge[i].lowcost = G.arcs[u0][i] == 0 ? INF : G.arcs[u0][i];
    }
    closedge[u0].lowcost = 0;          // 起点并入
    used = 1;
    while (used < G.vexnum) {
        k = MiniClosedge();            // 选代价最小的那一个
        if (k < 0) {
            break;
        }
        printf("选边 (%c,%c) 权 %d\n", closedge[k].adjvex, G.vexs[k], closedge[k].lowcost);
        total = total + closedge[k].lowcost;
        closedge[k].lowcost = 0;       // 并入
        used++;
        UpdateClosedge(k);
    }
    printf("最小生成树总权 = %d\n", total);
}

int main() {
    CreateGraph();
    Prim(0);
    return 0;
}

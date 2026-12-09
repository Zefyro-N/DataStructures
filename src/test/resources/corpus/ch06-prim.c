#include <stdio.h>
#define INF 999
void prim() {
    int graph[3][3] = { {0,2,3}, {2,0,1}, {3,1,0} };
    int lowcost[3] = {0, 2, 3}; int closest[3] = {0, 0, 0}; int visited[3] = {1, 0, 0};
    printf("--- Prim 算法 ---\n");
    for(int i=1; i<3; i++) {
        int min=INF, k=-1;
        for(int j=1; j<3; j++) if(!visited[j] && lowcost[j]<min) { min=lowcost[j]; k=j; }
        printf("选取节点 %d, 权值 %d, 连接节点 %d\n", k, min, closest[k]);
        visited[k]=1;
        for(int j=1; j<3; j++) if(!visited[j] && graph[k][j] < lowcost[j]) {
            lowcost[j] = graph[k][j]; closest[j] = k;
            printf("  更新节点 %d 的 lowcost 为 %d (来自 %d)\n", j, lowcost[j], k);
        }
    }
}
int main() { prim(); return 0; }

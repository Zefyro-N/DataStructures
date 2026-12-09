#include <stdio.h>
#define INF 999
void dijkstra() {
    int g[4][4] = {{0,2,6,4},{INF,0,3,INF},{INF,INF,0,INF},{INF,INF,1,0}};
    int dist[4] = {0, 2, 6, 4}; int vis[4] = {1,0,0,0};
    printf("--- Dijkstra 算法 ---\n");
    for(int i=1; i<4; i++) {
        int min=INF, u=-1;
        for(int j=1; j<4; j++) if(!vis[j] && dist[j]<min) { min=dist[j]; u=j; }
        vis[u]=1; printf("确定节点 %d 的最短距离为 %d\n", u, dist[u]);
        for(int v=1; v<4; v++) {
            if(!vis[v] && g[u][v]!=INF && dist[u]+g[u][v] < dist[v]) {
                dist[v] = dist[u]+g[u][v];
                printf("  松弛节点 %d, 更新距离为 %d\n", v, dist[v]);
            }
        }
    }
}
int main() { dijkstra(); return 0; }

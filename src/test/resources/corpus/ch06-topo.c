#include <stdio.h>
void topo_sort() {
    int in_degree[4] = {0, 1, 1, 2};
    int graph[4][4] = { {0,1,1,0}, {0,0,0,1}, {0,0,0,1}, {0,0,0,0} };
    int q[4], front=0, rear=0, count=0;
    printf("--- 拓扑排序 ---\n");
    for(int i=0; i<4; i++) if(in_degree[i]==0) { q[rear++]=i; printf("节点 %d 入度为0，入队\n", i); }
    while(front < rear) {
        int u = q[front++]; count++;
        printf("出队节点: %d\n", u);
        for(int v=0; v<4; v++) {
            if(graph[u][v]) {
                in_degree[v]--;
                printf("  节点 %d 入度减1，当前为 %d\n", v, in_degree[v]);
                if(in_degree[v] == 0) { q[rear++]=v; printf("  节点 %d 入队\n", v); }
            }
        }
    }
    if(count == 4) printf("拓扑排序成功\n"); else printf("有环\n");
}
int main() { topo_sort(); return 0; }

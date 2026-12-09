#include <stdio.h>
int graph[5][5] = { {0,1,1,0,0}, {1,0,0,1,0}, {1,0,0,1,1}, {0,1,1,0,0}, {0,0,1,0,0} };
int visited[5] = {0};
void dfs(int v) {
    printf("访问节点: %d\n", v);
    visited[v] = 1;
    for(int i=0; i<5; i++) {
        if(graph[v][i] && !visited[i]) {
            printf("  %d 走向 %d\n", v, i);
            dfs(i);
        }
    }
}
int main() { printf("--- DFS 遍历 ---\n"); dfs(0); return 0; }

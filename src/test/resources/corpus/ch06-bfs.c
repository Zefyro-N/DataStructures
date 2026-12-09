#include <stdio.h>
#define MAX_V 10
int graph[MAX_V][MAX_V] = {
    {0, 1, 1, 0, 0, 0},
    {1, 0, 0, 1, 1, 0},
    {1, 0, 0, 0, 1, 0},
    {0, 1, 0, 0, 0, 1},
    {0, 1, 1, 0, 0, 1},
    {0, 0, 0, 1, 1, 0}
};
int visited[MAX_V] = {0};
void bfs(int start) {
    int queue[MAX_V], front = 0, rear = 0;
    printf("--- BFS 遍历 (从节点 %d 开始) ---\n", start);
    visited[start] = 1; queue[rear++] = start;
    while (front < rear) {
        int curr = queue[front++];
        printf("出队访问节点: %d\n", curr);
        for (int i = 0; i < 6; i++) {
            if (graph[curr][i] == 1 && !visited[i]) {
                printf("  发现未访问邻接点 %d -> 标记并入队\n", i);
                visited[i] = 1; queue[rear++] = i;
            }
        }
    }
}
int main() { bfs(0); return 0; }

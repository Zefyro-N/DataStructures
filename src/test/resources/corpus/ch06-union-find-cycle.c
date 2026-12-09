#include <stdio.h>
int parent[5] = {-1,-1,-1,-1,-1};
int find(int i) {
    if(parent[i] == -1) return i;
    return find(parent[i]);
}
void union_set(int x, int y) {
    int xr = find(x), yr = find(y);
    parent[xr] = yr;
}
void has_cycle() {
    int edges[][2] = {{0,1},{1,2},{2,0}};
    printf("--- 并查集检测无向图环 ---\n");
    for(int i=0; i<3; i++) {
        int u = edges[i][0], v = edges[i][1];
        int ur = find(u), vr = find(v);
        if(ur == vr) { printf("检测到环！添加边 (%d, %d) 时闭环。\n", u, v); return; }
        union_set(ur, vr);
        printf("合并集合 %d 和 %d\n", u, v);
    }
    printf("无环\n");
}
int main() { has_cycle(); return 0; }

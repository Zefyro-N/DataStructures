#include <stdio.h>
#define INF 999
void floyd() {
    int D[3][3] = {{0,2,INF},{2,0,1},{INF,1,0}};
    printf("--- Floyd 算法 (多源最短路径) ---\n");
    for(int k=0; k<3; k++) {
        printf("以 %d 为中转点:\n", k);
        for(int i=0; i<3; i++)
            for(int j=0; j<3; j++)
                if(D[i][k] + D[k][j] < D[i][j]) {
                    printf("  D[%d][%d] 由 %d 更新为 %d\n", i, j, D[i][j], D[i][k]+D[k][j]);
                    D[i][j] = D[i][k] + D[k][j];
                }
    }
}
int main() { floyd(); return 0; }

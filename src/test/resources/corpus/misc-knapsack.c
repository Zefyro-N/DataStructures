#include <stdio.h>
#define MAX(a,b) ((a)>(b)?(a):(b))
void knapsack() {
    int w[] = {2, 3, 4};
    int v[] = {3, 4, 5};
    int n = 3, capacity = 5;
    int dp[4][6] = {0};
    printf("--- 0-1背包动态规划表格填充 ---\n");
    for(int i=1; i<=n; i++) {
        for(int j=1; j<=capacity; j++) {
            if(w[i-1] <= j) {
                dp[i][j] = MAX(dp[i-1][j], dp[i-1][j-w[i-1]] + v[i-1]);
            } else {
                dp[i][j] = dp[i-1][j];
            }
            printf("dp[%d][%d] = %d  ", i, j, dp[i][j]);
        }
        printf("\n");
    }
    printf("最大价值: %d\n", dp[n][capacity]);
}
int main() { knapsack(); return 0; }

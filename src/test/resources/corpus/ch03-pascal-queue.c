#include <stdio.h>
#define MAX 50
void pascal_triangle() {
    int q[MAX], front = 0, rear = 0;
    int n = 4;
    printf("--- 队列生成杨辉三角 (前%d行) ---\n", n);
    q[rear++] = 1;
    for(int i=1; i<=n; i++) {
        int last = 0;
        printf("第 %d 行: ", i);
        for(int j=1; j<=i; j++) {
            int curr = q[front++];
            printf("%d ", curr);
            q[rear++] = last + curr;
            last = curr;
        }
        q[rear++] = 1;
        printf("\n");
    }
}
int main() { pascal_triangle(); return 0; }

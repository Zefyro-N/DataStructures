#include <stdio.h>
#include <stdlib.h>
typedef struct Node { char data; struct Node *left, *right; } Node;
void tree_width(Node *root) {
    Node *q[20]; int front=0, rear=0;
    q[rear++] = root;
    int max_w = 0, level = 0;
    printf("--- 求二叉树宽度 ---\n");
    while(front < rear) {
        int len = rear - front;
        if(len > max_w) max_w = len;
        printf("第 %d 层节点数: %d\n", ++level, len);
        for(int i=0; i<len; i++) {
            Node *curr = q[front++];
            if(curr->left) q[rear++] = curr->left;
            if(curr->right) q[rear++] = curr->right;
        }
    }
    printf("最大宽度(最多节点层): %d\n", max_w);
}
int main() {
    Node a={'A'},b={'B'},c={'C'},d={'D'};
    a.left=&b; a.right=&c; b.left=&d; b.right=c.left=c.right=d.left=d.right=NULL;
    tree_width(&a); return 0;
}

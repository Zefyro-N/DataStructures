#include <stdio.h>
#include <stdlib.h>
typedef struct Node { char data; struct Node *left, *right; } Node;
void inorder_non_recursive(Node *root) {
    Node *stack[10]; int top = -1; Node *curr = root;
    printf("--- 中序遍历 (非递归) ---\n");
    while(curr || top != -1) {
        while(curr) {
            printf("节点 %c 进栈\n", curr->data);
            stack[++top] = curr; curr = curr->left;
        }
        curr = stack[top--];
        printf("出栈并访问: %c\n", curr->data);
        curr = curr->right;
    }
}
int main() {
    Node a={'A'},b={'B'},c={'C'};
    a.left=&b; a.right=&c; b.left=b.right=c.left=c.right=NULL;
    inorder_non_recursive(&a); return 0;
}
